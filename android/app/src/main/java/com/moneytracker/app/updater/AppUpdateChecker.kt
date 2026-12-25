package com.moneytracker.app.updater

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class AppUpdateChecker(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val allowInsecureHttp: Boolean = false
) {

    suspend fun fetchLatestRelease(
        githubOwner: String,
        githubRepo: String,
        apkAssetName: String,
        versionJsonUrlOverride: String? = null,
        githubApiUrlOverride: String? = null
    ): AppUpdateRelease = withContext(Dispatchers.IO) {
        val baseVersionUrl = versionJsonUrlOverride
            ?: "https://github.com/$githubOwner/$githubRepo/releases/latest/download/version.json"
        val separator = if ('?' in baseVersionUrl) "&" else "?"
        val primaryUrl = "$baseVersionUrl${separator}t=${System.currentTimeMillis()}"

        val primaryResult = try {
            val request = Request.Builder()
                .url(primaryUrl)
                .header("Cache-Control", "no-cache")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            executeCancellable(request) { response ->
                if (!response.isSuccessful) {
                    null
                } else {
                    val bodyText = response.body?.string()?.takeIf { it.isNotBlank() }
                    if (bodyText == null) {
                        null
                    } else {
                        parseVersionJson(
                            rawJson = bodyText,
                            githubOwner = githubOwner,
                            githubRepo = githubRepo,
                            apkAssetName = apkAssetName,
                            allowInsecureHttp = allowInsecureHttp
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        if (primaryResult != null) {
            return@withContext primaryResult
        }

        val fallbackUrl = githubApiUrlOverride
            ?: "https://api.github.com/repos/$githubOwner/$githubRepo/releases/latest"
        val fallbackRequest = Request.Builder()
            .url(fallbackUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        executeCancellable(fallbackRequest) { response ->
            if (response.code == 403 || response.code == 429) {
                throw IOException(
                    "GitHub API rate limit exceeded. Please try again later or download the update from the release page."
                )
            }
            if (!response.isSuccessful) {
                throw IOException("Unable to check for updates (HTTP ${response.code}).")
            }
            val bodyText = response.body?.string()
                ?: throw IOException("Update check returned an empty response.")
            parseGitHubReleaseJson(bodyText, githubOwner, githubRepo, apkAssetName)
        }
    }

    suspend fun downloadApkStreaming(
        url: String,
        destDir: File,
        targetFileName: String,
        expectedSha256: String? = null,
        expectedSizeBytes: Long? = null,
        onProgress: (Long, Long?) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Unable to create update cache directory: ${destDir.absolutePath}")
        }

        val trimmedUrl = url.trim()
        val isHttps = trimmedUrl.startsWith("https://", ignoreCase = true)
        val isAllowedHttp = allowInsecureHttp && trimmedUrl.startsWith("http://", ignoreCase = true)
        if (!isHttps && !isAllowedHttp) {
            throw IOException("Refusing insecure update download URL. HTTPS is required.")
        }

        val normalizedExpectedSha = expectedSha256
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
        val normalizedExpectedSize = expectedSizeBytes?.takeIf { it > 0L }

        val targetFile = File(destDir, targetFileName)
        if (targetFile.exists() && targetFile.isFile && hasValidZipMagic(targetFile)) {
            val sizeMatches = normalizedExpectedSize == null || targetFile.length() == normalizedExpectedSize
            val shaMatches = normalizedExpectedSha == null ||
                computeFileSha256(targetFile).equals(normalizedExpectedSha, ignoreCase = true)
            if (sizeMatches && shaMatches) {
                val cachedSize = targetFile.length()
                onProgress(cachedSize, cachedSize)
                return@withContext targetFile
            }
        }

        val partFile = File(destDir, "$targetFileName.part")
        if (partFile.exists()) {
            partFile.delete()
        }

        val request = Request.Builder()
            .url(trimmedUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        try {
            executeCancellable(request) { response ->
                if (!allowInsecureHttp && !response.request.url.isHttps) {
                    throw IOException("Refusing insecure update redirect. HTTPS is required.")
                }
                if (!response.isSuccessful) {
                    throw IOException("Download failed (HTTP ${response.code}).")
                }
                val body = response.body
                    ?: throw IOException("Download returned an empty response body.")
                val contentLength = body.contentLength().takeIf { it > 0L }
                val reportedTotal = contentLength ?: normalizedExpectedSize

                var bytesRead = 0L
                var lastProgressAt = 0L
                var lastReportedBytes = -1L
                val buffer = ByteArray(STREAM_BUFFER_SIZE)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            bytesRead += read

                            val now = System.currentTimeMillis()
                            if (now - lastProgressAt >= PROGRESS_THROTTLE_MS) {
                                lastProgressAt = now
                                lastReportedBytes = bytesRead
                                onProgress(bytesRead, reportedTotal)
                            }
                        }
                        output.flush()
                    }
                }

                if (bytesRead != lastReportedBytes) {
                    onProgress(bytesRead, reportedTotal ?: bytesRead)
                }

                if (bytesRead <= 0L) {
                    throw IOException("Downloaded update file is empty.")
                }

                if (contentLength != null && bytesRead != contentLength) {
                    throw IOException(
                        "Downloaded update file is incomplete (received $bytesRead of $contentLength bytes)."
                    )
                }

                if (!hasValidZipMagic(partFile)) {
                    throw IOException(
                        "Downloaded file is not a valid Android APK. Your network or captive portal may have returned a web page instead."
                    )
                }

                if (normalizedExpectedSha != null) {
                    val actualSha = computeFileSha256(partFile)
                    if (!actualSha.equals(normalizedExpectedSha, ignoreCase = true)) {
                        throw IOException(
                            "Downloaded APK failed SHA-256 verification. Expected $normalizedExpectedSha but got $actualSha."
                        )
                    }
                }

                if (!partFile.renameTo(targetFile)) {
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!partFile.renameTo(targetFile)) {
                        throw IOException("Unable to finalize downloaded APK file.")
                    }
                }

                targetFile
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Throwable) {
            partFile.delete()
            coroutineContext.ensureActive()
            throw e
        }
    }

    private suspend fun <T> executeCancellable(
        request: Request,
        block: suspend (okhttp3.Response) -> T
    ): T {
        val call = httpClient.newCall(request)
        val completionHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }
        return try {
            call.execute().use { response ->
                coroutineContext.ensureActive()
                block(response)
            }
        } finally {
            completionHandle?.dispose()
        }
    }

    companion object {
        private const val USER_AGENT = "MoneyTracker-Android"
        private const val STREAM_BUFFER_SIZE = 16 * 1024
        private const val PROGRESS_THROTTLE_MS = 100L

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        fun normalizeVersion(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("v", ignoreCase = true)) {
                trimmed.substring(1).trim()
            } else {
                trimmed
            }
        }

        fun compareSemver(remoteVersion: String, localVersion: String): Int {
            val remoteNorm = normalizeVersion(remoteVersion).substringBefore('+')
            val localNorm = normalizeVersion(localVersion).substringBefore('+')

            val remoteCore = remoteNorm.substringBefore('-')
            val localCore = localNorm.substringBefore('-')
            val remotePre = remoteNorm.substringAfter('-', "")
            val localPre = localNorm.substringAfter('-', "")

            val remoteParts = remoteCore.split('.').map { it.toIntOrNull() ?: 0 }
            val localParts = localCore.split('.').map { it.toIntOrNull() ?: 0 }
            val maxCoreLen = maxOf(remoteParts.size, localParts.size)

            for (i in 0 until maxCoreLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }

            if (remotePre.isEmpty() && localPre.isEmpty()) return 0
            if (remotePre.isEmpty()) return 1
            if (localPre.isEmpty()) return -1

            val remotePreParts = remotePre.split('.')
            val localPreParts = localPre.split('.')
            val maxPreLen = maxOf(remotePreParts.size, localPreParts.size)

            for (i in 0 until maxPreLen) {
                val rPart = remotePreParts.getOrNull(i)
                val lPart = localPreParts.getOrNull(i)
                if (rPart == null) return -1
                if (lPart == null) return 1

                val rNum = rPart.toIntOrNull()
                val lNum = lPart.toIntOrNull()
                val cmp = when {
                    rNum != null && lNum != null -> rNum.compareTo(lNum)
                    rNum != null -> -1
                    lNum != null -> 1
                    else -> rPart.compareTo(lPart)
                }
                if (cmp != 0) return cmp
            }
            return 0
        }

        fun isNewerRelease(
            remoteVersion: String,
            remoteBuild: Int?,
            localVersion: String,
            localBuild: Int
        ): Boolean {
            val cmp = compareSemver(remoteVersion, localVersion)
            if (cmp > 0) return true
            if (cmp < 0) return false
            return remoteBuild != null && remoteBuild > localBuild
        }

        fun parseVersionJson(
            rawJson: String,
            githubOwner: String,
            githubRepo: String,
            apkAssetName: String,
            allowInsecureHttp: Boolean = false
        ): AppUpdateRelease {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val rawVersion = obj.stringOrNull("version")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing version field in version.json")
            val cleanVersion = normalizeVersion(rawVersion)
            if (cleanVersion.isBlank()) {
                throw IllegalArgumentException("Blank version field in version.json")
            }

            val build = obj.intOrNull("build")
            val releasedAt = obj.stringOrNull("releasedAt")
                ?: obj.stringOrNull("publishedAt")
                ?: ""
            val releaseNotes = obj.stringOrNull("releaseNotes") ?: ""
            val resolvedAssetName = obj.stringOrNull("apkAssetName")
                ?.takeIf { it.isNotBlank() }
                ?: apkAssetName
            val explicitDownloadUrl = obj.stringOrNull("apkDownloadUrl")
                ?.trim()
                ?.takeIf { candidate ->
                    candidate.startsWith("https://", ignoreCase = true) ||
                        (allowInsecureHttp && candidate.startsWith("http://", ignoreCase = true))
                }
            val apkDownloadUrl = explicitDownloadUrl
                ?: "https://github.com/$githubOwner/$githubRepo/releases/download/v$cleanVersion/$resolvedAssetName"
            val releasePageUrl = "https://github.com/$githubOwner/$githubRepo/releases/tag/v$cleanVersion"
            val sha256 = obj.stringOrNull("sha256")
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotEmpty() }
            val expectedSizeBytes = (obj.longOrNull("apkSizeBytes") ?: obj.longOrNull("expectedSizeBytes"))
                ?.takeIf { it > 0L }

            return AppUpdateRelease(
                version = cleanVersion,
                build = build,
                releasedAt = releasedAt,
                releaseNotes = releaseNotes,
                apkDownloadUrl = apkDownloadUrl,
                releasePageUrl = releasePageUrl,
                sha256 = sha256,
                expectedSizeBytes = expectedSizeBytes
            )
        }

        fun parseGitHubReleaseJson(
            rawJson: String,
            githubOwner: String,
            githubRepo: String,
            apkAssetName: String
        ): AppUpdateRelease {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val rawTag = obj.stringOrNull("tag_name")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing tag_name in GitHub release response")
            val cleanVersion = normalizeVersion(rawTag)
            if (cleanVersion.isBlank()) {
                throw IllegalArgumentException("Blank tag_name in GitHub release response")
            }

            val releaseNotes = obj.stringOrNull("body") ?: ""
            val releasedAt = obj.stringOrNull("published_at") ?: ""
            val releasePageUrl = obj.stringOrNull("html_url")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "https://github.com/$githubOwner/$githubRepo/releases/tag/v$cleanVersion"

            val assets = (obj["assets"] as? JsonArray)?.mapNotNull { element ->
                element as? JsonObject
            }.orEmpty()

            val matchedAsset = assets.firstOrNull { asset ->
                asset.stringOrNull("name")?.equals(apkAssetName, ignoreCase = true) == true
            } ?: assets.firstOrNull { asset ->
                asset.stringOrNull("name")?.endsWith(".apk", ignoreCase = true) == true
            }

            val apkDownloadUrl = matchedAsset?.stringOrNull("browser_download_url")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "https://github.com/$githubOwner/$githubRepo/releases/download/v$cleanVersion/$apkAssetName"
            val expectedSizeBytes = matchedAsset?.longOrNull("size")?.takeIf { it > 0L }

            return AppUpdateRelease(
                version = cleanVersion,
                build = null,
                releasedAt = releasedAt,
                releaseNotes = releaseNotes,
                apkDownloadUrl = apkDownloadUrl,
                releasePageUrl = releasePageUrl,
                sha256 = null,
                expectedSizeBytes = expectedSizeBytes
            )
        }

        fun hasValidZipMagic(file: File): Boolean {
            if (!file.exists() || !file.isFile || file.length() < 4L) {
                return false
            }
            val header = ByteArray(4)
            return try {
                FileInputStream(file).use { input ->
                    val read = input.read(header)
                    read == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                }
            } catch (_: IOException) {
                false
            }
        }

        fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
                    }
                }
            }
            return digest.digest().joinToString("") { byte ->
                String.format(Locale.ROOT, "%02x", byte)
            }
        }

        private fun JsonObject.stringOrNull(key: String): String? {
            val primitive = this[key] as? JsonPrimitive ?: return null
            return primitive.contentOrNull
        }

        private fun JsonObject.intOrNull(key: String): Int? {
            val primitive = this[key] as? JsonPrimitive ?: return null
            return primitive.intOrNull
        }

        private fun JsonObject.longOrNull(key: String): Long? {
            val primitive = this[key] as? JsonPrimitive ?: return null
            return primitive.longOrNull
        }
    }
}
