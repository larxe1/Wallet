package com.moneytracker.app.updater

import android.content.Intent

data class AppUpdateRelease(
    val version: String,          // Normalized without leading 'v', e.g. "2.0.2"
    val build: Int?,              // e.g. 18 (nullable if resolved from GitHub Releases API fallback)
    val releasedAt: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,   // Tag-pinned URL: https://github.com/larxe1/Wallet/releases/download/v2.0.2/Money-Tracker.apk
    val releasePageUrl: String,   // https://github.com/larxe1/Wallet/releases/tag/v2.0.2
    val sha256: String? = null,
    val expectedSizeBytes: Long? = null
)

sealed interface AppUpdatePhase {
    data object Idle : AppUpdatePhase
    data object Checking : AppUpdatePhase
    data class UpToDate(val checkedAtMillis: Long) : AppUpdatePhase
    data class Available(val release: AppUpdateRelease) : AppUpdatePhase
    data class Downloading(
        val release: AppUpdateRelease,
        val bytesRead: Long,
        val totalBytes: Long?
    ) : AppUpdatePhase
    data class ReadyToInstall(
        val release: AppUpdateRelease,
        val apkFilePath: String
    ) : AppUpdatePhase
    data class AwaitingUnknownSourcesPermission(
        val release: AppUpdateRelease,
        val apkFilePath: String
    ) : AppUpdatePhase
    data class Installing(
        val release: AppUpdateRelease,
        val apkFilePath: String
    ) : AppUpdatePhase
    data class UserConfirmationRequired(
        val release: AppUpdateRelease,
        val apkFilePath: String,
        val confirmIntent: Intent
    ) : AppUpdatePhase
    data class Failed(
        val message: String,
        val release: AppUpdateRelease? = null,
        val cachedApkFilePath: String? = null,
        val canUseFallbackInstaller: Boolean = false,
        val isSignatureConflict: Boolean = false
    ) : AppUpdatePhase
}

data class AppUpdateUiState(
    val installedVersionName: String,
    val installedVersionCode: Int,
    val phase: AppUpdatePhase = AppUpdatePhase.Idle,
    val dismissedBannerVersion: String? = null
)
