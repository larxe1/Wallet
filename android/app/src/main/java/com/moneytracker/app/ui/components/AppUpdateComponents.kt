package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.updater.AppUpdatePhase
import com.moneytracker.app.updater.AppUpdateRelease
import com.moneytracker.app.updater.AppUpdateUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class UpdateBadgeSpec(
    val label: String,
    val accent: Color,
    val icon: ImageVector
)

private fun formatBytes(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0L)
    val mb = safeBytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = safeBytes / 1024.0
        String.format(Locale.US, "%.0f KB", kb)
    }
}

private fun formatVersionTag(release: AppUpdateRelease): String {
    return if (release.build != null) {
        "v${release.version} \u00B7 Build ${release.build}"
    } else {
        "v${release.version}"
    }
}

private fun formatCheckedTime(checkedAtMillis: Long): String? {
    if (checkedAtMillis <= 0L) return null
    return runCatching {
        SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(checkedAtMillis))
    }.getOrNull()
}

private fun summarizeReleaseNotes(notes: String, maxLines: Int = 2): String {
    val lines = notes
        .lineSequence()
        .map { line ->
            line.trim()
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("\u2022 ")
                .trim()
        }
        .filter { it.isNotEmpty() }
        .take(maxLines)
        .toList()
    return lines.joinToString(" \u00B7 ")
}

private fun cleanReleaseNotesBody(notes: String): String {
    return notes
        .lineSequence()
        .map { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("- ") -> trimmed.removePrefix("- ").trim()
                trimmed.startsWith("* ") -> trimmed.removePrefix("* ").trim()
                else -> trimmed
            }
        }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

private fun phaseRelease(phase: AppUpdatePhase): AppUpdateRelease? {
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

private fun shouldShowBanner(state: AppUpdateUiState): Boolean {
    return when (val phase = state.phase) {
        AppUpdatePhase.Idle,
        AppUpdatePhase.Checking,
        is AppUpdatePhase.UpToDate -> false
        is AppUpdatePhase.Available -> state.dismissedBannerVersion != phase.release.version
        is AppUpdatePhase.Downloading,
        is AppUpdatePhase.ReadyToInstall,
        is AppUpdatePhase.AwaitingUnknownSourcesPermission,
        is AppUpdatePhase.Installing,
        is AppUpdatePhase.UserConfirmationRequired -> true
        is AppUpdatePhase.Failed -> phase.release == null || state.dismissedBannerVersion != phase.release.version
    }
}

@Composable
private fun UpdateStatusBadge(
    spec: UpdateBadgeSpec,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = spec.accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, spec.accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = spec.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadProgressBlock(
    bytesRead: Long,
    totalBytes: Long?,
    modifier: Modifier = Modifier
) {
    val safeBytesRead = bytesRead.coerceAtLeast(0L)
    val validTotalBytes = totalBytes?.takeIf { it > 0L }
    val progress = validTotalBytes?.let { total ->
        (safeBytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    val readLabel = formatBytes(safeBytesRead)
    val metricText = if (validTotalBytes != null && progress != null) {
        val pct = (progress * 100f).toInt().coerceIn(0, 100)
        "$readLabel / ${formatBytes(validTotalBytes)} \u00B7 $pct%"
    } else {
        "$readLabel downloaded"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = ObsidianColors.EmeraldPrimary,
                trackColor = ObsidianColors.JadeMuted
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = ObsidianColors.EmeraldPrimary,
                trackColor = ObsidianColors.JadeMuted
            )
        }
        Text(
            text = metricText,
            style = MonoStyle.copy(fontSize = 12.sp),
            color = ObsidianColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateBanner(
    updateState: AppUpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onInstallReadyUpdate: () -> Unit,
    onConfirmPendingUserAction: () -> Unit,
    onLaunchFallbackInstaller: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!shouldShowBanner(updateState)) return

    val phase = updateState.phase
    val accent = when (phase) {
        is AppUpdatePhase.Failed -> if (phase.isSignatureConflict) ObsidianColors.Warning else ObsidianColors.Danger
        is AppUpdatePhase.AwaitingUnknownSourcesPermission,
        is AppUpdatePhase.UserConfirmationRequired -> ObsidianColors.Warning
        else -> ObsidianColors.EmeraldPrimary
    }
    val icon = when (phase) {
        is AppUpdatePhase.Failed -> if (phase.isSignatureConflict) Icons.Rounded.WarningAmber else Icons.Rounded.ErrorOutline
        is AppUpdatePhase.Downloading -> Icons.Rounded.Download
        is AppUpdatePhase.ReadyToInstall,
        is AppUpdatePhase.Installing -> Icons.Rounded.InstallMobile
        is AppUpdatePhase.AwaitingUnknownSourcesPermission -> Icons.Rounded.Security
        is AppUpdatePhase.UserConfirmationRequired -> Icons.Rounded.WarningAmber
        else -> Icons.Rounded.SystemUpdate
    }
    val title = when (phase) {
        is AppUpdatePhase.Available -> "Update available"
        is AppUpdatePhase.Downloading -> "Downloading update"
        is AppUpdatePhase.ReadyToInstall -> "Ready to install"
        is AppUpdatePhase.AwaitingUnknownSourcesPermission -> "Allow app installs"
        is AppUpdatePhase.Installing -> "Installing update"
        is AppUpdatePhase.UserConfirmationRequired -> "Confirm installation"
        is AppUpdatePhase.Failed -> if (phase.isSignatureConflict) "Signature mismatch" else "Update failed"
        else -> return
    }
    val release = phaseRelease(phase)
    val summary = remember(phase) {
        when (phase) {
            is AppUpdatePhase.Available -> summarizeReleaseNotes(phase.release.releaseNotes)
                .ifBlank { "A newer version of Money Tracker is ready to download." }
            is AppUpdatePhase.Downloading -> "Fetching ${formatVersionTag(phase.release)}."
            is AppUpdatePhase.ReadyToInstall -> "Downloaded and verified. Tap Install to finish."
            is AppUpdatePhase.AwaitingUnknownSourcesPermission ->
                "Enable Install unknown apps for Money Tracker to complete the update."
            is AppUpdatePhase.Installing -> "Applying ${formatVersionTag(phase.release)}."
            is AppUpdatePhase.UserConfirmationRequired ->
                "Android requires your confirmation to install this update."
            is AppUpdatePhase.Failed -> phase.message
            else -> ""
        }
    }
    val canDismiss = phase is AppUpdatePhase.Available || phase is AppUpdatePhase.Failed

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (canDismiss) 6.dp else 14.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (release != null) {
                            Text(
                                text = formatVersionTag(release),
                                style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (canDismiss) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss update banner",
                            tint = ObsidianColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (phase is AppUpdatePhase.Downloading) {
                DownloadProgressBlock(
                    bytesRead = phase.bytesRead,
                    totalBytes = phase.totalBytes,
                    modifier = Modifier.padding(end = if (canDismiss) 8.dp else 0.dp)
                )
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = if (canDismiss) 8.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (phase) {
                    is AppUpdatePhase.Available -> {
                        UpdatePrimaryActionButton(
                            label = "Update",
                            icon = Icons.Rounded.Download,
                            onClick = onDownloadAndInstall
                        )
                    }
                    is AppUpdatePhase.Downloading -> {
                        UpdateSecondaryActionButton(
                            label = "Cancel",
                            icon = Icons.Rounded.Close,
                            onClick = onCancelDownload
                        )
                    }
                    is AppUpdatePhase.ReadyToInstall -> {
                        UpdatePrimaryActionButton(
                            label = "Install",
                            icon = Icons.Rounded.InstallMobile,
                            onClick = onInstallReadyUpdate
                        )
                    }
                    is AppUpdatePhase.AwaitingUnknownSourcesPermission -> {
                        UpdatePrimaryActionButton(
                            label = "Allow Installs",
                            icon = Icons.Rounded.Security,
                            onClick = onOpenUnknownSourcesSettings
                        )
                    }
                    is AppUpdatePhase.Installing -> {
                        UpdateBusyButton(label = "Installing...")
                    }
                    is AppUpdatePhase.UserConfirmationRequired -> {
                        UpdatePrimaryActionButton(
                            label = "Confirm Install",
                            icon = Icons.Rounded.InstallMobile,
                            onClick = onConfirmPendingUserAction
                        )
                    }
                    is AppUpdatePhase.Failed -> {
                        UpdatePrimaryActionButton(
                            label = "Retry",
                            icon = Icons.Rounded.Refresh,
                            onClick = onRetry
                        )
                        if (phase.canUseFallbackInstaller) {
                            UpdateSecondaryActionButton(
                                label = "System Installer",
                                icon = Icons.Rounded.FolderOpen,
                                onClick = onLaunchFallbackInstaller
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateSettingsCard(
    updateState: AppUpdateUiState,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onInstallReadyUpdate: () -> Unit,
    onConfirmPendingUserAction: () -> Unit,
    onLaunchFallbackInstaller: () -> Unit,
    onOpenReleasePage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val phase = updateState.phase
    val release = phaseRelease(phase)
    val badge = when (phase) {
        AppUpdatePhase.Idle -> UpdateBadgeSpec(
            label = "Ready",
            accent = ObsidianColors.TextSecondary,
            icon = Icons.Rounded.SystemUpdate
        )
        AppUpdatePhase.Checking -> UpdateBadgeSpec(
            label = "Checking",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.Refresh
        )
        is AppUpdatePhase.UpToDate -> UpdateBadgeSpec(
            label = "Up to date",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.CheckCircle
        )
        is AppUpdatePhase.Available -> UpdateBadgeSpec(
            label = "Update available",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.Download
        )
        is AppUpdatePhase.Downloading -> UpdateBadgeSpec(
            label = "Downloading",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.Download
        )
        is AppUpdatePhase.ReadyToInstall -> UpdateBadgeSpec(
            label = "Ready to install",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.InstallMobile
        )
        is AppUpdatePhase.AwaitingUnknownSourcesPermission -> UpdateBadgeSpec(
            label = "Permission needed",
            accent = ObsidianColors.Warning,
            icon = Icons.Rounded.Security
        )
        is AppUpdatePhase.Installing -> UpdateBadgeSpec(
            label = "Installing",
            accent = ObsidianColors.EmeraldPrimary,
            icon = Icons.Rounded.InstallMobile
        )
        is AppUpdatePhase.UserConfirmationRequired -> UpdateBadgeSpec(
            label = "Confirm install",
            accent = ObsidianColors.Warning,
            icon = Icons.Rounded.WarningAmber
        )
        is AppUpdatePhase.Failed -> UpdateBadgeSpec(
            label = if (phase.isSignatureConflict) "Signature mismatch" else "Update failed",
            accent = if (phase.isSignatureConflict) ObsidianColors.Warning else ObsidianColors.Danger,
            icon = if (phase.isSignatureConflict) Icons.Rounded.WarningAmber else Icons.Rounded.ErrorOutline
        )
    }

    val statusDescription = when (phase) {
        AppUpdatePhase.Idle -> "Check GitHub Releases for a newer Android APK."
        AppUpdatePhase.Checking -> "Checking GitHub Releases for updates..."
        is AppUpdatePhase.UpToDate -> {
            val formattedTime = formatCheckedTime(phase.checkedAtMillis)
            if (formattedTime != null) {
                "You are running the latest version. Last checked $formattedTime."
            } else {
                "You are running the latest version."
            }
        }
        is AppUpdatePhase.Available -> "Version ${formatVersionTag(phase.release)} is ready to download and install."
        is AppUpdatePhase.Downloading -> "Downloading ${formatVersionTag(phase.release)}."
        is AppUpdatePhase.ReadyToInstall -> "Package ${formatVersionTag(phase.release)} is verified and ready to install."
        is AppUpdatePhase.AwaitingUnknownSourcesPermission ->
            "Allow Money Tracker to install unknown apps, then return here to complete installation."
        is AppUpdatePhase.Installing -> "Installing ${formatVersionTag(phase.release)}..."
        is AppUpdatePhase.UserConfirmationRequired ->
            "Android requires your confirmation to finish installing ${formatVersionTag(phase.release)}."
        is AppUpdatePhase.Failed -> phase.message
    }

    ObsidianSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        containerColor = ObsidianColors.JadeSurface,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Money Tracker",
                    style = MaterialTheme.typography.titleMedium,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${updateState.installedVersionName} \u00B7 Build ${updateState.installedVersionCode}",
                    style = MonoStyle.copy(fontSize = 13.sp),
                    color = ObsidianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            UpdateStatusBadge(spec = badge)
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = statusDescription,
            style = MaterialTheme.typography.bodySmall,
            color = if (phase is AppUpdatePhase.Failed && !phase.isSignatureConflict) {
                ObsidianColors.Danger
            } else {
                ObsidianColors.TextSecondary
            }
        )

        if (phase is AppUpdatePhase.Downloading) {
            Spacer(modifier = Modifier.height(12.dp))
            DownloadProgressBlock(
                bytesRead = phase.bytesRead,
                totalBytes = phase.totalBytes
            )
        }

        if (release != null) {
            val cleanedNotes = remember(release.releaseNotes) {
                cleanReleaseNotesBody(release.releaseNotes)
            }
            if (cleanedNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianColors.Hairline)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Release Notes",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextPrimary
                    )
                    Text(
                        text = formatVersionTag(release),
                        style = MonoStyle.copy(fontSize = 11.sp),
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = cleanedNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (phase) {
                AppUpdatePhase.Idle,
                is AppUpdatePhase.UpToDate -> {
                    UpdatePrimaryActionButton(
                        label = "Check for Updates",
                        icon = Icons.Rounded.Refresh,
                        onClick = onCheckForUpdates
                    )
                }
                AppUpdatePhase.Checking -> {
                    UpdateBusyButton(label = "Checking...")
                }
                is AppUpdatePhase.Available -> {
                    UpdatePrimaryActionButton(
                        label = "Update",
                        icon = Icons.Rounded.Download,
                        onClick = onDownloadAndInstall
                    )
                }
                is AppUpdatePhase.Downloading -> {
                    UpdateSecondaryActionButton(
                        label = "Cancel",
                        icon = Icons.Rounded.Close,
                        onClick = onCancelDownload
                    )
                }
                is AppUpdatePhase.ReadyToInstall -> {
                    UpdatePrimaryActionButton(
                        label = "Install",
                        icon = Icons.Rounded.InstallMobile,
                        onClick = onInstallReadyUpdate
                    )
                }
                is AppUpdatePhase.AwaitingUnknownSourcesPermission -> {
                    UpdatePrimaryActionButton(
                        label = "Allow Installs",
                        icon = Icons.Rounded.Security,
                        onClick = onOpenUnknownSourcesSettings
                    )
                }
                is AppUpdatePhase.Installing -> {
                    UpdateBusyButton(label = "Installing...")
                }
                is AppUpdatePhase.UserConfirmationRequired -> {
                    UpdatePrimaryActionButton(
                        label = "Confirm Install",
                        icon = Icons.Rounded.InstallMobile,
                        onClick = onConfirmPendingUserAction
                    )
                }
                is AppUpdatePhase.Failed -> {
                    UpdatePrimaryActionButton(
                        label = "Retry",
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            if (phase.release != null && !phase.isSignatureConflict) {
                                onDownloadAndInstall()
                            } else {
                                onCheckForUpdates()
                            }
                        }
                    )
                    if (phase.canUseFallbackInstaller) {
                        UpdateSecondaryActionButton(
                            label = "Use System File Installer",
                            icon = Icons.Rounded.FolderOpen,
                            onClick = onLaunchFallbackInstaller
                        )
                    }
                }
            }

            UpdateSecondaryActionButton(
                label = "GitHub Releases",
                icon = Icons.Rounded.OpenInNew,
                onClick = onOpenReleasePage
            )
        }
    }
}

@Composable
private fun UpdatePrimaryActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ObsidianColors.EmeraldPrimary,
            contentColor = ObsidianColors.TextOnAccent
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UpdateSecondaryActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = ObsidianColors.JadeElevated,
            contentColor = ObsidianColors.TextPrimary
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ObsidianColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UpdateBusyButton(
    label: String,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = {},
        enabled = false,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = ObsidianColors.JadeMuted,
            disabledContentColor = ObsidianColors.TextSecondary
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(15.dp),
            strokeWidth = 2.dp,
            color = ObsidianColors.EmeraldPrimary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
