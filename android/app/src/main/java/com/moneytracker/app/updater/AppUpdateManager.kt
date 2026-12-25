package com.moneytracker.app.updater

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.moneytracker.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.lang.ref.WeakReference
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class AppUpdateManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val installedVersionName: String = BuildConfig.VERSION_NAME
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checker = AppUpdateChecker(allowInsecureHttp = BuildConfig.DEBUG)

    private val _uiState = MutableStateFlow(
        AppUpdateUiState(
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode
        )
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private val initialized = AtomicBoolean(false)

    @Volatile
    private var lastAutoCheckAtMillis: Long = 0L

    @Volatile
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var pendingInstallRelease: AppUpdateRelease? = null

    @Volatile
    private var pendingInstallApkPath: String? = null

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var installJob: Job? = null

    fun initialize(application: Application) {
        if (!initialized.compareAndSet(false, true)) return

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) {
                currentActivityRef = WeakReference(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                currentActivityRef = WeakReference(activity)
                when (val phase = _uiState.value.phase) {
                    is AppUpdatePhase.AwaitingUnknownSourcesPermission -> {
                        if (canRequestPackageInstalls()) {
                            installReadyUpdate()
                        }
                    }

                    is AppUpdatePhase.UserConfirmationRequired -> {
                        launchConfirmationFromActivity(
                            activity = activity,
                            confirmIntent = phase.confirmIntent,
                            release = phase.release,
                            apkFilePath = phase.apkFilePath
                        )
                    }

                    else -> Unit
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (currentActivityRef?.get() === activity) {
                    currentActivityRef = null
                }
            }

            override fun onActivityStopped(activity: Activity) {
                if (currentActivityRef?.get() === activity) {
                    currentActivityRef = null
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) {
                if (currentActivityRef?.get() === activity) {
                    currentActivityRef = null
                }
            }
        })

        scope.launch {
            cleanStaleCacheFiles()
        }

        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = false) {
        val currentPhase = _uiState.value.phase
        if (currentPhase is AppUpdatePhase.Downloading ||
            currentPhase is AppUpdatePhase.Installing ||
            currentPhase is AppUpdatePhase.UserConfirmationRequired
        ) {
            return
        }

        val now = System.currentTimeMillis()
        if (!manual) {
            if (checkJob?.isActive == true) return
            if (lastAutoCheckAtMillis > 0L && (now - lastAutoCheckAtMillis) < AUTO_CHECK_THROTTLE_MS) {
                return
            }
            lastAutoCheckAtMillis = now
        } else {
            checkJob?.cancel()
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Checking,
                    dismissedBannerVersion = null
                )
            }
        }

        checkJob = scope.launch {
            try {
                val debugManifestUrlOverride = if (BuildConfig.DEBUG) {
                    runCatching {
                        File(appContext.cacheDir, "debug_update_manifest_url.txt")
                            .takeIf { it.isFile }
                            ?.readText()
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    }.getOrNull()
                } else {
                    null
                }
                val latest = checker.fetchLatestRelease(
                    githubOwner = GITHUB_OWNER,
                    githubRepo = GITHUB_REPO,
                    apkAssetName = APK_ASSET_NAME,
                    versionJsonUrlOverride = debugManifestUrlOverride
                )
                lastAutoCheckAtMillis = System.currentTimeMillis()

                val isNewer = AppUpdateChecker.isNewerRelease(
                    remoteVersion = latest.version,
                    remoteBuild = latest.build,
                    localVersion = installedVersionName,
                    localBuild = installedVersionCode
                )

                if (isNewer) {
                    _uiState.update { state ->
                        state.copy(phase = AppUpdatePhase.Available(latest))
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(phase = AppUpdatePhase.UpToDate(System.currentTimeMillis()))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (manual) {
                    _uiState.update { state ->
                        state.copy(
                            phase = AppUpdatePhase.Failed(
                                message = formatUserErrorMessage(e)
                            )
                        )
                    }
                } else {
                    _uiState.update { state ->
                        if (state.phase is AppUpdatePhase.Checking) {
                            state.copy(phase = AppUpdatePhase.Idle)
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun startDownloadAndInstall() {
        val currentPhase = _uiState.value.phase
        when (currentPhase) {
            is AppUpdatePhase.Downloading,
            is AppUpdatePhase.Installing -> return

            is AppUpdatePhase.ReadyToInstall -> {
                val existing = File(currentPhase.apkFilePath)
                if (existing.exists() && existing.isFile) {
                    installReadyUpdate()
                    return
                }
            }

            is AppUpdatePhase.AwaitingUnknownSourcesPermission -> {
                if (canRequestPackageInstalls()) {
                    installReadyUpdate()
                } else {
                    openUnknownSourcesSettings()
                }
                return
            }

            is AppUpdatePhase.UserConfirmationRequired -> {
                confirmPendingUserAction()
                return
            }

            else -> Unit
        }

        val release = extractRelease(currentPhase) ?: return

        downloadJob?.cancel()
        downloadJob = scope.launch {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Downloading(
                        release = release,
                        bytesRead = 0L,
                        totalBytes = release.expectedSizeBytes
                    ),
                    dismissedBannerVersion = null
                )
            }

            try {
                val downloadedApk = checker.downloadApkStreaming(
                    url = release.apkDownloadUrl,
                    destDir = apkCacheDir(),
                    targetFileName = apkFileNameFor(release),
                    expectedSha256 = release.sha256,
                    expectedSizeBytes = release.expectedSizeBytes
                ) { bytesRead, totalBytes ->
                    _uiState.update { state ->
                        if (state.phase is AppUpdatePhase.Downloading) {
                            state.copy(
                                phase = AppUpdatePhase.Downloading(
                                    release = release,
                                    bytesRead = bytesRead,
                                    totalBytes = totalBytes
                                )
                            )
                        } else {
                            state
                        }
                    }
                }

                when (val verification = verifyDownloadedApkArchive(downloadedApk)) {
                    is ArchiveVerificationResult.Valid -> {
                        pendingInstallRelease = release
                        pendingInstallApkPath = downloadedApk.absolutePath
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.ReadyToInstall(
                                    release = release,
                                    apkFilePath = downloadedApk.absolutePath
                                )
                            )
                        }

                        if (canRequestPackageInstalls()) {
                            commitPackageInstallerSession(release, downloadedApk)
                        } else {
                            _uiState.update {
                                it.copy(
                                    phase = AppUpdatePhase.AwaitingUnknownSourcesPermission(
                                        release = release,
                                        apkFilePath = downloadedApk.absolutePath
                                    )
                                )
                            }
                            if (activeForegroundActivity() != null) {
                                openUnknownSourcesSettings()
                            }
                        }
                    }

                    is ArchiveVerificationResult.SignatureConflict -> {
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.Failed(
                                    message = verification.message,
                                    release = release,
                                    cachedApkFilePath = downloadedApk.absolutePath,
                                    canUseFallbackInstaller = false,
                                    isSignatureConflict = true
                                )
                            )
                        }
                    }

                    is ArchiveVerificationResult.Invalid -> {
                        downloadedApk.delete()
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.Failed(
                                    message = verification.message,
                                    release = release,
                                    cachedApkFilePath = null,
                                    canUseFallbackInstaller = false,
                                    isSignatureConflict = false
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { state ->
                    if (state.phase is AppUpdatePhase.Downloading) {
                        state.copy(phase = AppUpdatePhase.Available(release))
                    } else {
                        state
                    }
                }
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = formatUserErrorMessage(e),
                            release = release,
                            cachedApkFilePath = null,
                            canUseFallbackInstaller = false,
                            isSignatureConflict = false
                        )
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        val currentPhase = _uiState.value.phase
        downloadJob?.cancel()
        downloadJob = null
        if (currentPhase is AppUpdatePhase.Downloading) {
            _uiState.update {
                it.copy(phase = AppUpdatePhase.Available(currentPhase.release))
            }
        }
    }

    fun openUnknownSourcesSettings() {
        val currentPhase = _uiState.value.phase
        if (currentPhase is AppUpdatePhase.ReadyToInstall) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.AwaitingUnknownSourcesPermission(
                        release = currentPhase.release,
                        apkFilePath = currentPhase.apkFilePath
                    )
                )
            }
        }

        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        )
        try {
            launchActivityIntent(settingsIntent)
        } catch (e: Throwable) {
            val release = extractRelease(_uiState.value.phase) ?: pendingInstallRelease
            val apkPath = extractApkFilePath(_uiState.value.phase) ?: pendingInstallApkPath
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = "Unable to open unknown app sources settings: ${e.message ?: "unknown error"}.",
                        release = release,
                        cachedApkFilePath = apkPath,
                        canUseFallbackInstaller = apkPath != null && File(apkPath).exists(),
                        isSignatureConflict = false
                    )
                )
            }
        }
    }

    fun installReadyUpdate() {
        val currentPhase = _uiState.value.phase
        val release = extractRelease(currentPhase) ?: pendingInstallRelease ?: return
        val apkPath = extractApkFilePath(currentPhase) ?: pendingInstallApkPath ?: return
        val apkFile = File(apkPath)

        if (!apkFile.exists() || !apkFile.isFile) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = "The downloaded update file is no longer available. Please download the update again.",
                        release = release,
                        cachedApkFilePath = null,
                        canUseFallbackInstaller = false,
                        isSignatureConflict = false
                    )
                )
            }
            return
        }

        if (!canRequestPackageInstalls()) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.AwaitingUnknownSourcesPermission(
                        release = release,
                        apkFilePath = apkFile.absolutePath
                    )
                )
            }
            return
        }

        if (installJob?.isActive == true) return
        installJob = scope.launch {
            when (val verification = verifyDownloadedApkArchive(apkFile)) {
                is ArchiveVerificationResult.Valid -> {
                    commitPackageInstallerSession(release, apkFile)
                }

                is ArchiveVerificationResult.SignatureConflict -> {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.Failed(
                                message = verification.message,
                                release = release,
                                cachedApkFilePath = apkFile.absolutePath,
                                canUseFallbackInstaller = false,
                                isSignatureConflict = true
                            )
                        )
                    }
                }

                is ArchiveVerificationResult.Invalid -> {
                    apkFile.delete()
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.Failed(
                                message = verification.message,
                                release = release,
                                cachedApkFilePath = null,
                                canUseFallbackInstaller = false,
                                isSignatureConflict = false
                            )
                        )
                    }
                }
            }
        }
    }

    fun confirmPendingUserAction() {
        val phase = _uiState.value.phase
        if (phase !is AppUpdatePhase.UserConfirmationRequired) return

        val foregroundActivity = activeForegroundActivity()
        if (foregroundActivity != null) {
            launchConfirmationFromActivity(
                activity = foregroundActivity,
                confirmIntent = phase.confirmIntent,
                release = phase.release,
                apkFilePath = phase.apkFilePath
            )
        } else {
            try {
                val intentCopy = Intent(phase.confirmIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intentCopy)
                _uiState.update {
                    it.copy(phase = AppUpdatePhase.Installing(phase.release, phase.apkFilePath))
                }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = "Unable to open the Android install prompt: ${e.message ?: "unknown error"}.",
                            release = phase.release,
                            cachedApkFilePath = phase.apkFilePath,
                            canUseFallbackInstaller = File(phase.apkFilePath).exists(),
                            isSignatureConflict = false
                        )
                    )
                }
            }
        }
    }

    fun launchFallbackFileProviderInstaller() {
        val currentPhase = _uiState.value.phase
        val release = extractRelease(currentPhase) ?: pendingInstallRelease
        val apkPath = extractApkFilePath(currentPhase) ?: pendingInstallApkPath

        if (apkPath.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = "No downloaded APK is cached for installation. Please download the update again.",
                        release = release,
                        cachedApkFilePath = null,
                        canUseFallbackInstaller = false,
                        isSignatureConflict = false
                    )
                )
            }
            return
        }

        val apkFile = File(apkPath)
        if (!apkFile.exists() || !apkFile.isFile) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = "Cached APK file is missing. Please download the update again.",
                        release = release,
                        cachedApkFilePath = null,
                        canUseFallbackInstaller = false,
                        isSignatureConflict = false
                    )
                )
            }
            return
        }

        try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.apkupdater.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            launchActivityIntent(installIntent)
        } catch (e: Throwable) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = "Unable to launch the system package installer: ${e.message ?: "unknown error"}.",
                        release = release,
                        cachedApkFilePath = apkFile.absolutePath,
                        canUseFallbackInstaller = false,
                        isSignatureConflict = false
                    )
                )
            }
        }
    }

    fun openReleasePageInBrowser() {
        val currentPhase = _uiState.value.phase
        val release = extractRelease(currentPhase) ?: pendingInstallRelease
        val targetUrl = release?.releasePageUrl?.takeIf { it.isNotBlank() }
            ?: "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
        runCatching {
            launchActivityIntent(browserIntent)
        }
    }

    fun dismissBanner() {
        _uiState.update { state ->
            when (val phase = state.phase) {
                is AppUpdatePhase.Failed -> {
                    if (phase.release == null) {
                        state.copy(phase = AppUpdatePhase.Idle)
                    } else {
                        state.copy(dismissedBannerVersion = phase.release.version)
                    }
                }

                else -> {
                    val currentVersion = extractRelease(phase)?.version
                    if (currentVersion != null) {
                        state.copy(dismissedBannerVersion = currentVersion)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun onPackageInstallerStatus(
        context: Context,
        status: Int,
        statusMessage: String?,
        confirmIntent: Intent?
    ) {
        val currentPhase = _uiState.value.phase
        val release = extractRelease(currentPhase) ?: pendingInstallRelease
        val apkPath = extractApkFilePath(currentPhase) ?: pendingInstallApkPath
        val hasCachedApk = !apkPath.isNullOrBlank() && File(apkPath).exists()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirmIntent == null) {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.Failed(
                                message = "Android requested install confirmation, but no confirmation screen was supplied.",
                                release = release,
                                cachedApkFilePath = apkPath,
                                canUseFallbackInstaller = hasCachedApk,
                                isSignatureConflict = false
                            )
                        )
                    }
                    return
                }

                val foregroundActivity = activeForegroundActivity()
                if (foregroundActivity != null && release != null && apkPath != null) {
                    launchConfirmationFromActivity(
                        activity = foregroundActivity,
                        confirmIntent = confirmIntent,
                        release = release,
                        apkFilePath = apkPath
                    )
                } else if (foregroundActivity != null) {
                    runCatching { foregroundActivity.startActivity(confirmIntent) }
                } else if (release != null && apkPath != null) {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.UserConfirmationRequired(
                                release = release,
                                apkFilePath = apkPath,
                                confirmIntent = confirmIntent
                            )
                        )
                    }
                } else {
                    runCatching {
                        context.startActivity(Intent(confirmIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                _uiState.update {
                    it.copy(phase = AppUpdatePhase.UpToDate(System.currentTimeMillis()))
                }
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                if (release != null && hasCachedApk && apkPath != null) {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.ReadyToInstall(
                                release = release,
                                apkFilePath = apkPath
                            )
                        )
                    }
                } else if (release != null) {
                    _uiState.update {
                        it.copy(phase = AppUpdatePhase.Available(release))
                    }
                } else {
                    _uiState.update {
                        it.copy(phase = AppUpdatePhase.Idle)
                    }
                }
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = SIGNATURE_CONFLICT_MESSAGE,
                            release = release,
                            cachedApkFilePath = apkPath,
                            canUseFallbackInstaller = false,
                            isSignatureConflict = true
                        )
                    )
                }
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = "Not enough storage space to install the update. Free up space and try again.",
                            release = release,
                            cachedApkFilePath = apkPath,
                            canUseFallbackInstaller = hasCachedApk,
                            isSignatureConflict = false
                        )
                    )
                }
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = "This update APK is not compatible with your device.",
                            release = release,
                            cachedApkFilePath = apkPath,
                            canUseFallbackInstaller = false,
                            isSignatureConflict = false
                        )
                    )
                }
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = "Installation was blocked by Android security settings. You can retry with the system package installer.",
                            release = release,
                            cachedApkFilePath = apkPath,
                            canUseFallbackInstaller = hasCachedApk,
                            isSignatureConflict = false
                        )
                    )
                }
            }

            else -> {
                val detail = statusMessage?.trim()?.takeIf { it.isNotEmpty() }
                val message = if (detail != null) {
                    "Installation failed: $detail"
                } else {
                    "Installation failed (status $status). You can retry with the system package installer."
                }
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.Failed(
                            message = message,
                            release = release,
                            cachedApkFilePath = apkPath,
                            canUseFallbackInstaller = hasCachedApk,
                            isSignatureConflict = false
                        )
                    )
                }
            }
        }
    }

    private fun commitPackageInstallerSession(release: AppUpdateRelease, apkFile: File) {
        pendingInstallRelease = release
        pendingInstallApkPath = apkFile.absolutePath

        _uiState.update {
            it.copy(
                phase = AppUpdatePhase.Installing(
                    release = release,
                    apkFilePath = apkFile.absolutePath
                )
            )
        }

        val packageInstaller = appContext.packageManager.packageInstaller
        val mySessions = runCatching { packageInstaller.mySessions }.getOrDefault(emptyList())
        if (mySessions.size > MAX_RETAINED_SESSIONS) {
            mySessions.forEach { sessionInfo ->
                runCatching { packageInstaller.abandonSession(sessionInfo.sessionId) }
            }
        }

        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            setAppPackageName(appContext.packageName)
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
            }
        }

        var sessionId = -1
        var session: PackageInstaller.Session? = null
        try {
            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            session.openWrite("base.apk", 0L, apkFile.length()).use { out ->
                FileInputStream(apkFile).use { input ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            out.write(buffer, 0, read)
                        }
                    }
                }
                session.fsync(out)
            }

            val statusIntent = Intent(appContext, ApkUpdateStatusReceiver::class.java).apply {
                action = ACTION_INSTALL_STATUS
                setPackage(appContext.packageName)
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val statusPendingIntent = PendingIntent.getBroadcast(
                appContext,
                STATUS_PENDING_INTENT_REQUEST_CODE,
                statusIntent,
                pendingFlags
            )

            session.commit(statusPendingIntent.intentSender)
        } catch (e: CancellationException) {
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            throw e
        } catch (e: Throwable) {
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.Failed(
                        message = formatUserErrorMessage(e),
                        release = release,
                        cachedApkFilePath = apkFile.absolutePath,
                        canUseFallbackInstaller = apkFile.exists(),
                        isSignatureConflict = false
                    )
                )
            }
        } finally {
            runCatching { session?.close() }
        }
    }

    private fun verifyDownloadedApkArchive(apkFile: File): ArchiveVerificationResult {
        val pm = appContext.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return ArchiveVerificationResult.Invalid(
                "Downloaded file could not be parsed as a valid Android APK."
            )

        if (archiveInfo.packageName != appContext.packageName) {
            return ArchiveVerificationResult.Invalid(
                "Downloaded APK package (${archiveInfo.packageName}) does not match this app (${appContext.packageName})."
            )
        }

        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode < BuildConfig.VERSION_CODE.toLong()) {
            return ArchiveVerificationResult.Invalid(
                "Downloaded APK (build $archiveVersionCode) is older than the installed version (build ${BuildConfig.VERSION_CODE})."
            )
        }

        val installedInfo = getInstalledPackageInfoCompat(pm)
        if (installedInfo != null) {
            val installedCerts = extractCertSha256Digests(installedInfo)
            val archiveCerts = extractCertSha256Digests(archiveInfo)
            if (installedCerts.isNotEmpty() &&
                archiveCerts.isNotEmpty() &&
                installedCerts.intersect(archiveCerts).isEmpty()
            ) {
                return ArchiveVerificationResult.SignatureConflict(SIGNATURE_CONFLICT_MESSAGE)
            }
        }

        return ArchiveVerificationResult.Valid
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, apkPath: String): PackageInfo? {
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    pm.getPackageArchiveInfo(
                        apkPath,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
                }

                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun getInstalledPackageInfoCompat(pm: PackageManager): PackageInfo? {
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    pm.getPackageInfo(
                        appContext.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }

                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractCertSha256Digests(packageInfo: PackageInfo): Set<String> {
        val rawSignatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }

        if (rawSignatures.isNullOrEmpty()) return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return rawSignatures.mapNotNull { signature ->
            val bytes = signature.toByteArray()
            if (bytes.isEmpty()) return@mapNotNull null
            digest.reset()
            digest.digest(bytes).joinToString("") { byte ->
                String.format(Locale.ROOT, "%02x", byte)
            }
        }.toSet()
    }

    private fun launchConfirmationFromActivity(
        activity: Activity,
        confirmIntent: Intent,
        release: AppUpdateRelease,
        apkFilePath: String
    ) {
        try {
            activity.startActivity(confirmIntent)
            _uiState.update {
                it.copy(phase = AppUpdatePhase.Installing(release, apkFilePath))
            }
        } catch (_: Throwable) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.UserConfirmationRequired(
                        release = release,
                        apkFilePath = apkFilePath,
                        confirmIntent = confirmIntent
                    )
                )
            }
        }
    }

    private fun launchActivityIntent(intent: Intent) {
        val activity = activeForegroundActivity()
        if (activity != null) {
            activity.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    private fun activeForegroundActivity(): Activity? {
        return currentActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    private fun canRequestPackageInstalls(): Boolean {
        return appContext.packageManager.canRequestPackageInstalls()
    }

    private fun apkCacheDir(): File {
        return File(appContext.cacheDir, APK_CACHE_DIR_NAME).apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    private fun apkFileNameFor(release: AppUpdateRelease): String {
        val safeVersion = release.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (release.build != null) {
            "money-tracker-v${safeVersion}-b${release.build}.apk"
        } else {
            "money-tracker-v${safeVersion}.apk"
        }
    }

    private fun cleanStaleCacheFiles() {
        val dir = File(appContext.cacheDir, APK_CACHE_DIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return

        val now = System.currentTimeMillis()
        val files = dir.listFiles().orEmpty()
        for (file in files) {
            if (!file.isFile) continue
            val name = file.name
            if (name.endsWith(".part", ignoreCase = true)) {
                file.delete()
                continue
            }
            if (name.endsWith(".apk", ignoreCase = true)) {
                val ageMs = now - file.lastModified()
                if (ageMs > STALE_APK_MAX_AGE_MS || !isCachedApkNewerThanInstalled(file)) {
                    file.delete()
                }
            }
        }
    }

    private fun isCachedApkNewerThanInstalled(file: File): Boolean {
        val pm = appContext.packageManager
        val info = getPackageArchiveInfoCompat(pm, file.absolutePath) ?: return false
        if (info.packageName != appContext.packageName) return false
        val versionCode = PackageInfoCompat.getLongVersionCode(info)
        return versionCode > installedVersionCode.toLong()
    }

    private fun extractRelease(phase: AppUpdatePhase): AppUpdateRelease? {
        return when (phase) {
            is AppUpdatePhase.Available -> phase.release
            is AppUpdatePhase.Downloading -> phase.release
            is AppUpdatePhase.ReadyToInstall -> phase.release
            is AppUpdatePhase.AwaitingUnknownSourcesPermission -> phase.release
            is AppUpdatePhase.Installing -> phase.release
            is AppUpdatePhase.UserConfirmationRequired -> phase.release
            is AppUpdatePhase.Failed -> phase.release
            AppUpdatePhase.Idle,
            AppUpdatePhase.Checking,
            is AppUpdatePhase.UpToDate -> null
        }
    }

    private fun extractApkFilePath(phase: AppUpdatePhase): String? {
        return when (phase) {
            is AppUpdatePhase.ReadyToInstall -> phase.apkFilePath
            is AppUpdatePhase.AwaitingUnknownSourcesPermission -> phase.apkFilePath
            is AppUpdatePhase.Installing -> phase.apkFilePath
            is AppUpdatePhase.UserConfirmationRequired -> phase.apkFilePath
            is AppUpdatePhase.Failed -> phase.cachedApkFilePath
            AppUpdatePhase.Idle,
            AppUpdatePhase.Checking,
            is AppUpdatePhase.UpToDate,
            is AppUpdatePhase.Available,
            is AppUpdatePhase.Downloading -> null
        }
    }

    private fun formatUserErrorMessage(error: Throwable): String {
        return when (error) {
            is UnknownHostException -> "No internet connection. Please check your network and try again."
            is SocketTimeoutException -> "The connection timed out while contacting GitHub. Please try again."
            else -> error.message?.takeIf { it.isNotBlank() } ?: "Update failed. Please try again."
        }
    }

    private sealed interface ArchiveVerificationResult {
        data object Valid : ArchiveVerificationResult
        data class SignatureConflict(val message: String) : ArchiveVerificationResult
        data class Invalid(val message: String) : ArchiveVerificationResult
    }

    companion object {
        const val GITHUB_OWNER = "larxe1"
        const val GITHUB_REPO = "Wallet"
        const val APK_ASSET_NAME = "Money-Tracker.apk"
        const val ACTION_INSTALL_STATUS = "com.moneytracker.app.updater.ACTION_INSTALL_STATUS"

        private const val APK_CACHE_DIR_NAME = "apk_updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val AUTO_CHECK_THROTTLE_MS = 30L * 60L * 1000L
        private const val STALE_APK_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
        private const val STATUS_PENDING_INTENT_REQUEST_CODE = 4201
        private const val MAX_RETAINED_SESSIONS = 3
        private const val STREAM_BUFFER_SIZE = 16 * 1024

        private const val SIGNATURE_CONFLICT_MESSAGE =
            "This update was signed with a different certificate than the currently installed build. " +
                "To switch safely, make sure your data is synced or backed up, uninstall the current app once, " +
                "and install the new APK from the release page."
    }
}
