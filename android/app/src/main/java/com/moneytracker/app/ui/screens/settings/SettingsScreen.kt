package com.moneytracker.app.ui.screens.settings

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.AiExportFormat
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.EntityUsageCount
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.AiExportSheet
import com.moneytracker.app.ui.components.AppUpdateSettingsCard
import com.moneytracker.app.ui.components.BackupRestoreSheet
import com.moneytracker.app.ui.components.CATEGORY_ICON_OPTIONS
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.CsvImportSheet
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.components.MonthSelectorPill
import com.moneytracker.app.ui.components.ObsidianSegmentedPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.updater.AppUpdateManager
import com.moneytracker.app.viewmodel.SettingsViewModel
import com.moneytracker.app.widget.WalletGlanceWidgetReceiver
import com.moneytracker.app.worker.BillReminderWorker
import java.time.LocalDate
import java.util.Locale

private val CARD_NETWORKS = listOf("Visa", "Mastercard", "Amex")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    appUpdateManager: AppUpdateManager,
    onSignOut: () -> Unit,
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by appUpdateManager.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pmType by remember { mutableStateOf("credit") }
    var pmBank by remember { mutableStateOf("") }
    var pmNetwork by remember { mutableStateOf("Visa") }
    var pmDetails by remember { mutableStateOf("") }
    var pmCutoffDay by remember { mutableStateOf("") }
    var pmDueDaysAfter by remember { mutableStateOf("25") }

    var settingsTab by remember { mutableStateOf("accounts") } // "accounts" | "reminders" | "backups"
    var showCategorySheet by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var mergingCategory by remember { mutableStateOf<Category?>(null) }
    var editingBillingCard by remember { mutableStateOf<PaymentMethod?>(null) }
    var showAiExportSheet by remember { mutableStateOf(false) }
    var showReminderTimeDialog by remember { mutableStateOf(false) }
    var showTemplateSheet by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<ExpenseTemplate?>(null) }
    var showRestoreSheet by remember { mutableStateOf(false) }
    var showCsvImportSheet by remember { mutableStateOf(false) }

    var pendingDeletePm by remember { mutableStateOf<PaymentMethod?>(null) }
    var pendingDeletePmUsage by remember { mutableStateOf<EntityUsageCount?>(null) }
    var pendingDeleteCategory by remember { mutableStateOf<Category?>(null) }
    var pendingDeleteCategoryUsage by remember { mutableStateOf<EntityUsageCount?>(null) }

    var pendingExportText by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.updateBillReminderSettings(state.billReminderSettings.copy(enabled = true))
        } else {
            onSnackbar("Notification permission denied — bill reminders remain paused")
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val content = pendingExportText
        pendingExportText = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onSnackbar("CSV backup saved")
            }.onFailure { err ->
                onSnackbar(err.message ?: "Failed to save CSV")
            }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingExportText
        pendingExportText = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onSnackbar("Full JSON backup saved")
            }.onFailure { err ->
                onSnackbar(err.message ?: "Failed to save JSON backup")
            }
        }
    }

    val saveAiReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val content = pendingExportText
        pendingExportText = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onSnackbar("AI report saved")
            }.onFailure { err ->
                onSnackbar(err.message ?: "Failed to save AI report")
            }
        }
    }

    val verifyBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: ""
            }.onSuccess { rawJson ->
                val result = viewModel.verifyBackupJson(rawJson)
                if (result.isValid) {
                    onSnackbar("Backup JSON is valid")
                } else {
                    onSnackbar("Backup JSON has ${result.errors.size} error(s)")
                }
            }.onFailure { err ->
                onSnackbar(err.message ?: "Failed to read backup file")
            }
        }
    }

    LaunchedEffect(state.message, state.error) {
        val msg = state.message ?: state.error
        if (msg != null) {
            onSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
    )

    PullToRefreshBox(
        isRefreshing = state.isLoading,
        onRefresh = { viewModel.refresh() },
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas)
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.isLoading) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = ObsidianColors.EmeraldPrimary,
                    trackColor = ObsidianColors.JadeElevated
                )
            }
        }

        // 0. 3-Tab Segmented Navigation (UI-3)
        item(key = "settings_tabs") {
            ObsidianSegmentedPill(
                options = listOf(
                    "accounts" to "Accounts",
                    "reminders" to "Reminders",
                    "backups" to "Backups"
                ),
                selected = settingsTab,
                onSelect = { settingsTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1. Home Screen Widget Card (Accounts tab)
        if (settingsTab == "accounts") {
        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        tint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Home Screen Widget",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                EmeraldPrimaryButton(
                    text = "Add Home Widget",
                    icon = Icons.Rounded.AddToHomeScreen,
                    onClick = {
                        val manager = AppWidgetManager.getInstance(context)
                        val provider = ComponentName(context, WalletGlanceWidgetReceiver::class.java)
                        if (manager.isRequestPinAppWidgetSupported) {
                            val accepted = manager.requestPinAppWidget(provider, null, null)
                            if (!accepted) {
                                onSnackbar("Launcher declined the widget request. Add it from your home screen.")
                            }
                        } else {
                            onSnackbar("Launcher does not support 1-tap pinning. Add it from your widget picker.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }

        // 1b. AI Finance Export Card (Backups tab)
        if (settingsTab == "backups") {
        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Finance Export",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val periodCaption = state.aiExportPeriodLabel.takeIf { it.isNotBlank() }
                            ?: "Current period snapshot"
                        Text(
                            text = "Complete Dashboard, recurring, statements, installments & ledger ($periodCaption)",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                MonthSelectorPill(
                    month = state.aiExportMonth,
                    year = state.aiExportYear,
                    onChange = { m, y -> viewModel.setAiExportMonthYear(y, m) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Export Format",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                ObsidianSegmentedPill(
                    options = listOf(
                        AiExportFormat.MARKDOWN to "Markdown",
                        AiExportFormat.JSON to "JSON",
                        AiExportFormat.PRINT_HTML to "HTML"
                    ),
                    selected = state.aiExportFormat,
                    onSelect = { viewModel.setAiExportFormat(it) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.aiExportFormat == AiExportFormat.MARKDOWN) {
                    OutlinedButton(
                        onClick = { showAiExportSheet = true },
                        enabled = !state.aiExportMarkdown.isNullOrBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.14f),
                            contentColor = ObsidianColors.TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.aiExportMarkdown.isNullOrBlank()) "Loading snapshot..." else "Preview Markdown Report",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val fmt = state.aiExportFormat
                            viewModel.exportAiReport(fmt) { content ->
                                if (!content.isNullOrBlank()) {
                                    pendingExportText = content
                                    val stamp = LocalDate.now().format(FinanceMath.ISO_DATE)
                                    val ext = when (fmt) {
                                        AiExportFormat.MARKDOWN -> "md"
                                        AiExportFormat.JSON -> "json"
                                        AiExportFormat.PRINT_HTML -> "html"
                                    }
                                    saveAiReportLauncher.launch("wallet-watch-ai-report-$stamp.$ext")
                                }
                            }
                        },
                        enabled = !state.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.12f),
                            contentColor = ObsidianColors.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save File", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            val fmt = state.aiExportFormat
                            viewModel.exportAiReport(fmt) { content ->
                                if (!content.isNullOrBlank()) {
                                    val mime = when (fmt) {
                                        AiExportFormat.MARKDOWN -> "text/markdown"
                                        AiExportFormat.JSON -> "application/json"
                                        AiExportFormat.PRINT_HTML -> "text/html"
                                    }
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = mime
                                        putExtra(Intent.EXTRA_SUBJECT, "Wallet Watch — AI Finance Report")
                                        putExtra(Intent.EXTRA_TEXT, content)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share AI Report"))
                                }
                            }
                        },
                        enabled = !state.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        }

        // 1c. Local Bill Reminders + Quick Expense Templates (Reminders tab)
        if (settingsTab == "reminders") {
        item {
            SectionHeader(
                icon = Icons.Rounded.NotificationsActive,
                tint = ObsidianColors.EmeraldPrimary,
                title = "Local Bill Reminders",
                count = null
            )
        }

        item {
            val reminderSettings = state.billReminderSettings
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Upcoming Bill & Card Alerts",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary
                        )
                        Text(
                            text = "Daily local notification for due recurring bills and credit card statements",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = reminderSettings.enabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                if (needsPermission) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.updateBillReminderSettings(reminderSettings.copy(enabled = true))
                                }
                            } else {
                                viewModel.updateBillReminderSettings(reminderSettings.copy(enabled = false))
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.TextOnAccent,
                            checkedTrackColor = ObsidianColors.EmeraldPrimary,
                            uncheckedThumbColor = ObsidianColors.TextSecondary,
                            uncheckedTrackColor = ObsidianColors.JadeElevated
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Remind me before due date",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1, 2, 3, 5).forEach { days ->
                        val selected = reminderSettings.leadDays == days
                        SelectPillButton(
                            label = "${days}d",
                            selected = selected,
                            accentColor = ObsidianColors.EmeraldPrimary,
                            onClick = {
                                viewModel.updateBillReminderSettings(reminderSettings.copy(leadDays = days))
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Include flexible monthly bills",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObsidianColors.TextPrimary
                        )
                        Text(
                            text = "Remind near month-end if flexible bills have not been logged yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = reminderSettings.includeFlexible,
                        onCheckedChange = { include ->
                            viewModel.updateBillReminderSettings(reminderSettings.copy(includeFlexible = include))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.TextOnAccent,
                            checkedTrackColor = ObsidianColors.ElectricViolet,
                            uncheckedThumbColor = ObsidianColors.TextSecondary,
                            uncheckedTrackColor = ObsidianColors.JadeElevated
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianColors.Hairline)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val formattedTime = remember(reminderSettings.hourOfDay, reminderSettings.minute) {
                        val h24 = reminderSettings.hourOfDay.coerceIn(0, 23)
                        val m = reminderSettings.minute.coerceIn(0, 59)
                        val amPm = if (h24 < 12) "AM" else "PM"
                        val h12 = when {
                            h24 == 0 -> 12
                            h24 > 12 -> h24 - 12
                            else -> h24
                        }
                        String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
                    }
                    OutlinedButton(
                        onClick = { showReminderTimeDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(formattedTime, style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            if (needsPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                BillReminderWorker.postTestNotification(context)
                                onSnackbar("Test bill reminder notification sent")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.1f),
                            contentColor = ObsidianColors.EmeraldBright
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .defaultMinSize(minHeight = 46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Notification", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Quick Expense Templates Manager (TS-1)
        item {
            SectionHeader(
                icon = Icons.Rounded.Bolt,
                tint = ObsidianColors.EmeraldPrimary,
                title = "Quick Expense Templates",
                count = state.templates.size
            )
        }

        item {
            val catMap = remember(state.categories) { state.categories.associateBy { it.id } }
            val pmMap = remember(state.paymentMethods) { state.paymentMethods.associateBy { it.id } }
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                EmeraldPrimaryButton(
                    text = "Add Template",
                    icon = Icons.Rounded.Add,
                    onClick = {
                        editingTemplate = null
                        showTemplateSheet = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (state.templates.isEmpty()) {
                    Text(
                        text = "No templates yet. Create one for 1-tap logging on the Expenses tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.templates.forEach { tpl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianColors.JadeElevated)
                                    .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tpl.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildList {
                                        add(FinanceMath.formatPhpCurrency(tpl.amount))
                                        tpl.categoryId?.let { catMap[it]?.name }?.let { add(it) }
                                        tpl.paymentMethodId?.let { pmMap[it]?.label }?.let { add(it) }
                                        add(if (tpl.expenseClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL) "Essential" else "Wants")
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingTemplate = tpl
                                        showTemplateSheet = true
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit template",
                                        tint = ObsidianColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteTemplate(tpl.id) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete template",
                                        tint = ObsidianColors.Danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // 2. Payment Methods (Accounts tab)
        if (settingsTab == "accounts") {
        item {
            SectionHeader(
                icon = Icons.Rounded.CreditCard,
                tint = ObsidianColors.ElectricViolet,
                title = "Payment Methods",
                count = state.paymentMethods.size
            )
        }

        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                if (state.paymentMethods.isEmpty()) {
                    Text(
                        text = "No payment methods configured.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.paymentMethods.forEachIndexed { idx, pm ->
                            PaymentMethodRow(
                                pm = pm,
                                canMoveUp = idx > 0,
                                canMoveDown = idx < state.paymentMethods.lastIndex,
                                onMoveUp = { viewModel.movePaymentMethod(idx, idx - 1) },
                                onMoveDown = { viewModel.movePaymentMethod(idx, idx + 1) },
                                onEditBilling = if (pm.type.equals("credit", ignoreCase = true)) {
                                    { editingBillingCard = pm }
                                } else null,
                                onDelete = {
                                    pendingDeletePmUsage = null
                                    pendingDeletePm = pm
                                    viewModel.getPaymentMethodUsageCount(pm.id) { count ->
                                        if (pendingDeletePm?.id == pm.id) {
                                            pendingDeletePmUsage = count
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianColors.Hairline)
                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "credit" to "Credit",
                            "debit" to "Debit",
                            "cash" to "Cash"
                        ).forEach { (typeKey, label) ->
                            val selected = pmType == typeKey
                            SelectPillButton(
                                label = label,
                                selected = selected,
                                accentColor = ObsidianColors.ElectricViolet,
                                onClick = { pmType = typeKey },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (pmType == "credit") {
                        OutlinedTextField(
                            value = pmBank,
                            onValueChange = { pmBank = it },
                            label = { Text("Bank (e.g. BPI)") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CARD_NETWORKS.forEach { net ->
                                SelectPillButton(
                                    label = net,
                                    selected = pmNetwork == net,
                                    accentColor = ObsidianColors.EmeraldPrimary,
                                    onClick = { pmNetwork = net },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = pmDetails,
                            onValueChange = { next ->
                                if (next.length <= 4) {
                                    pmDetails = next.filter { it.isDigit() }
                                }
                            },
                            label = { Text("Last 4 digits") },
                            textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = pmCutoffDay,
                                onValueChange = { next ->
                                    val digits = next.filter { it.isDigit() }.take(2)
                                    val parsed = digits.toIntOrNull()
                                    if (digits.isEmpty() || (parsed != null && parsed in 1..31)) {
                                        pmCutoffDay = digits
                                    }
                                },
                                label = { Text("Cut-off Day (1-31)") },
                                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = pmDueDaysAfter,
                                onValueChange = { next ->
                                    val digits = next.filter { it.isDigit() }.take(2)
                                    val parsed = digits.toIntOrNull()
                                    if (digits.isEmpty() || (parsed != null && parsed in 1..60)) {
                                        pmDueDaysAfter = digits
                                    }
                                },
                                label = { Text("Due Days (1-60)") },
                                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = pmDetails,
                            onValueChange = { pmDetails = it },
                            label = { Text("Bank or App Name") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    EmeraldPrimaryButton(
                        text = "Add Payment Method",
                        icon = Icons.Rounded.Add,
                        onClick = {
                            val trimmedDetails = pmDetails.trim()
                            val cutoff = if (pmType == "credit") pmCutoffDay.toIntOrNull()?.takeIf { it in 1..31 } else null
                            val dueAfter = if (pmType == "credit" && cutoff != null) {
                                pmDueDaysAfter.toIntOrNull()?.takeIf { it in 1..60 }
                            } else null
                            viewModel.addPaymentMethod(
                                type = pmType,
                                details = trimmedDetails,
                                bank = pmBank.trim(),
                                network = pmNetwork,
                                statementCutoffDay = cutoff,
                                dueDaysAfterCutoff = dueAfter,
                                paymentDueDay = null
                            )
                            if (trimmedDetails.isNotEmpty()) {
                                pmDetails = ""
                                pmBank = ""
                                pmCutoffDay = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 4. Categories
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    icon = Icons.Rounded.Tag,
                    tint = ObsidianColors.EmeraldPrimary,
                    title = "Categories",
                    count = state.categories.size,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-sort categories",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary
                        )
                        Text(
                            text = "Prioritize frequent categories and auto-suggest matches as you type",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = state.autoSortCategories,
                        onCheckedChange = { enabled -> viewModel.saveAutoSortCategories(enabled) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.TextOnAccent,
                            checkedTrackColor = ObsidianColors.EmeraldPrimary,
                            uncheckedThumbColor = ObsidianColors.TextSecondary,
                            uncheckedTrackColor = ObsidianColors.JadeElevated
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianColors.Hairline)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EmeraldPrimaryButton(
                        text = "Category",
                        icon = Icons.Rounded.Add,
                        onClick = {
                            editingCategory = null
                            showCategorySheet = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { viewModel.seedDefaultCategories() },
                        enabled = !state.isSeeding,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.Hairline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = ObsidianColors.TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlaylistAddCheck,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isSeeding) "Syncing..." else "Seed Defaults",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (state.categories.isEmpty()) {
                    Text(
                        text = "No categories yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.TextMuted
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.categories.forEach { cat ->
                            CategoryChipItem(
                                category = cat,
                                canMerge = state.categories.size > 1,
                                onEdit = {
                                    editingCategory = cat
                                    showCategorySheet = true
                                },
                                onMerge = { mergingCategory = cat },
                                onDelete = {
                                    pendingDeleteCategoryUsage = null
                                    pendingDeleteCategory = cat
                                    viewModel.getCategoryUsageCount(cat.id) { count ->
                                        if (pendingDeleteCategory?.id == cat.id) {
                                            pendingDeleteCategoryUsage = count
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        // 4b. Data Safety & Backups (Backups tab)
        if (settingsTab == "backups") {
        item {
            SectionHeader(
                icon = Icons.Rounded.Backup,
                tint = ObsidianColors.SkyBlue,
                title = "Data Safety & Backups",
                count = null
            )
        }

        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Export sanitized CSV spreadsheets or a full schema-versioned JSON backup of all wallets, transactions, recurring rules, and settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.exportTransactionsCsv { csv ->
                                if (csv != null) {
                                    pendingExportText = csv
                                    val stamp = LocalDate.now().format(FinanceMath.ISO_DATE)
                                    saveCsvLauncher.launch("wallet-watch-transactions-$stamp.csv")
                                }
                            }
                        },
                        enabled = !state.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f),
                            contentColor = ObsidianColors.EmeraldBright
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.exportTransactionsCsv { csv ->
                                if (csv != null) {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_SUBJECT, "Wallet Watch — Transactions CSV")
                                        putExtra(Intent.EXTRA_TEXT, csv)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share Transactions CSV"))
                                }
                            }
                        },
                        enabled = !state.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EmeraldPrimaryButton(
                        text = if (state.isExporting) "Preparing..." else "Save Full JSON",
                        icon = Icons.Rounded.Backup,
                        enabled = !state.isExporting,
                        onClick = {
                            viewModel.exportFullBackupJson { json ->
                                if (json != null) {
                                    pendingExportText = json
                                    val stamp = LocalDate.now().format(FinanceMath.ISO_DATE)
                                    saveJsonLauncher.launch("wallet-watch-backup-$stamp.json")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedButton(
                        onClick = {
                            viewModel.exportFullBackupJson { json ->
                                if (json != null) {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "Wallet Watch — Full JSON Backup")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share Full JSON Backup"))
                                }
                            }
                        },
                        enabled = !state.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.SkyBlue.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.SkyBlue),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ObsidianColors.Hairline)
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { verifyBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.08f),
                        contentColor = ObsidianColors.EmeraldBright
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verify Backup JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showRestoreSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.SkyBlue.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.SkyBlue.copy(alpha = 0.12f),
                            contentColor = ObsidianColors.SkyBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore Backup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { showCsvImportSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.12f),
                            contentColor = ObsidianColors.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TableChart,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                state.backupValidation?.let { validation ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (validation.isValid) {
                            ObsidianColors.EmeraldPrimary.copy(alpha = 0.1f)
                        } else {
                            ObsidianColors.Danger.copy(alpha = 0.1f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (validation.isValid) ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)
                            else ObsidianColors.Danger.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (validation.isValid) "Valid Backup" else "Invalid Backup",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (validation.isValid) ObsidianColors.EmeraldBright else ObsidianColors.Danger
                                )
                                TextButton(onClick = { viewModel.clearBackupValidation() }) {
                                    Text("Dismiss", color = ObsidianColors.TextSecondary)
                                }
                            }
                            val metaParts = buildList {
                                validation.schemaVersion?.takeIf { it.isNotBlank() }?.let { add("Schema $it") }
                                validation.appVersion?.takeIf { it.isNotBlank() }?.let { add("App v$it") }
                                validation.exportedAt?.takeIf { it.isNotBlank() }?.let { add(it.take(10)) }
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextSecondary
                                )
                            }
                            if (validation.counts.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    validation.counts.forEach { (key, count) ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = ObsidianColors.JadeElevated,
                                            border = BorderStroke(1.dp, ObsidianColors.Hairline)
                                        ) {
                                            Text(
                                                text = "$key: $count",
                                                style = MonoStyle.copy(fontSize = 11.sp),
                                                color = ObsidianColors.TextPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            validation.errors.forEach { err ->
                                Text(
                                    text = "Error: $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Danger
                                )
                            }
                            validation.warnings.forEach { warn ->
                                Text(
                                    text = "Warning: $warn",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Warning
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // 5. Account (Accounts tab)
        if (settingsTab == "accounts") {
        item {
            SectionHeader(
                icon = Icons.Rounded.Person,
                tint = ObsidianColors.TextSecondary,
                title = "Account",
                count = null
            )
        }

        item {
            ObsidianSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Signed in as",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted
                        )
                        Text(
                            text = state.userEmail ?: "Authenticated session",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.Danger.copy(alpha = 0.1f),
                            contentColor = ObsidianColors.Danger
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out", maxLines = 1)
                    }
                }
            }
        }
        }

        // App Updates (visible across all Settings tabs)
        item(key = "app_updates_section") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(
                    icon = Icons.Rounded.SystemUpdate,
                    tint = ObsidianColors.EmeraldPrimary,
                    title = "App Updates",
                    count = null
                )
                AppUpdateSettingsCard(
                    updateState = updateState,
                    onCheckForUpdates = { appUpdateManager.checkForUpdates(manual = true) },
                    onDownloadAndInstall = { appUpdateManager.startDownloadAndInstall() },
                    onCancelDownload = { appUpdateManager.cancelDownload() },
                    onOpenUnknownSourcesSettings = { appUpdateManager.openUnknownSourcesSettings() },
                    onInstallReadyUpdate = { appUpdateManager.installReadyUpdate() },
                    onConfirmPendingUserAction = { appUpdateManager.confirmPendingUserAction() },
                    onLaunchFallbackInstaller = { appUpdateManager.launchFallbackFileProviderInstaller() },
                    onOpenReleasePage = { appUpdateManager.openReleasePageInBrowser() }
                )
            }
        }
    }
    }

    if (showReminderTimeDialog) {
        val currentSettings = state.billReminderSettings
        var pickedHour by remember(currentSettings.hourOfDay) { mutableIntStateOf(currentSettings.hourOfDay.coerceIn(0, 23)) }
        var pickedMinute by remember(currentSettings.minute) { mutableIntStateOf(currentSettings.minute.coerceIn(0, 59)) }

        AlertDialog(
            onDismissRequest = { showReminderTimeDialog = false },
            containerColor = ObsidianColors.JadeElevated,
            title = {
                Text("Bill Reminder Time", color = ObsidianColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Hour", style = MaterialTheme.typography.labelSmall, color = ObsidianColors.TextSecondary)
                        IconButton(onClick = { pickedHour = (pickedHour + 1) % 24 }) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase hour", tint = ObsidianColors.EmeraldPrimary)
                        }
                        Text(
                            text = String.format(Locale.US, "%02d", pickedHour),
                            style = MonoStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            color = ObsidianColors.TextPrimary
                        )
                        IconButton(onClick = { pickedHour = (pickedHour + 23) % 24 }) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease hour", tint = ObsidianColors.EmeraldPrimary)
                        }
                    }
                    Text(
                        text = ":",
                        style = MonoStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        color = ObsidianColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Min", style = MaterialTheme.typography.labelSmall, color = ObsidianColors.TextSecondary)
                        IconButton(onClick = { pickedMinute = (pickedMinute + 5) % 60 }) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase minute", tint = ObsidianColors.EmeraldPrimary)
                        }
                        Text(
                            text = String.format(Locale.US, "%02d", pickedMinute),
                            style = MonoStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            color = ObsidianColors.TextPrimary
                        )
                        IconButton(onClick = { pickedMinute = (pickedMinute + 55) % 60 }) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease minute", tint = ObsidianColors.EmeraldPrimary)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showReminderTimeDialog = false }) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateBillReminderSettings(
                            currentSettings.copy(hourOfDay = pickedHour, minute = pickedMinute)
                        )
                        showReminderTimeDialog = false
                    }
                ) {
                    Text("Save", color = ObsidianColors.EmeraldPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showCategorySheet) {
        val currentEditingCat = editingCategory
        CategoryFormBottomSheet(
            editingCategory = currentEditingCat,
            onDismiss = {
                showCategorySheet = false
                editingCategory = null
            },
            onSave = { name, icon, monthlyCap, clearCap ->
                if (currentEditingCat != null) {
                    viewModel.updateCategory(
                        id = currentEditingCat.id,
                        name = name,
                        icon = icon,
                        monthlyCap = monthlyCap,
                        clearMonthlyCap = clearCap
                    ) { ok ->
                        if (ok) {
                            showCategorySheet = false
                            editingCategory = null
                        }
                    }
                } else {
                    viewModel.addCategory(
                        name = name,
                        icon = icon,
                        monthlyCap = monthlyCap
                    )
                    showCategorySheet = false
                }
            }
        )
    }

    if (showTemplateSheet) {
        val currentTpl = editingTemplate
        TemplateFormBottomSheet(
            editingTemplate = currentTpl,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            onDismiss = {
                showTemplateSheet = false
                editingTemplate = null
            },
            onSave = { name, amount, desc, catId, pmId, expClass ->
                if (currentTpl != null) {
                    viewModel.updateTemplate(
                        id = currentTpl.id,
                        name = name,
                        amount = amount,
                        description = desc,
                        categoryId = catId,
                        paymentMethodId = pmId,
                        expenseClass = expClass
                    ) { ok ->
                        if (ok) {
                            showTemplateSheet = false
                            editingTemplate = null
                        }
                    }
                } else {
                    viewModel.createTemplate(
                        name = name,
                        amount = amount,
                        description = desc,
                        categoryId = catId,
                        paymentMethodId = pmId,
                        expenseClass = expClass
                    ) { ok ->
                        if (ok) {
                            showTemplateSheet = false
                            editingTemplate = null
                        }
                    }
                }
            }
        )
    }

    if (showRestoreSheet) {
        BackupRestoreSheet(
            restoreInProgress = state.restoreInProgress,
            restoreResult = state.restoreResult,
            onExecuteRestore = { rawJson, mode, onResult ->
                viewModel.executeBackupRestore(rawJson, mode, onResult)
            },
            onClearRestoreResult = { viewModel.clearRestoreResult() },
            onDismiss = { showRestoreSheet = false }
        )
    }

    if (showCsvImportSheet) {
        CsvImportSheet(
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            importInProgress = state.csvImportInProgress,
            onParseAndDetect = { rawCsv, onResult ->
                viewModel.parseAndDetectCsvDuplicates(rawCsv, onResult)
            },
            onImportRows = { rows, defCatId, defPmId, onResult ->
                viewModel.importCsvRows(rows, defCatId, defPmId, onResult)
            },
            onDismiss = { showCsvImportSheet = false }
        )
    }

    mergingCategory?.let { sourceCat ->
        MergeCategoryDialog(
            source = sourceCat,
            candidates = state.categories.filter { it.id != sourceCat.id },
            onDismiss = { mergingCategory = null },
            onConfirm = { targetId ->
                viewModel.mergeCategories(sourceCat.id, targetId) { ok ->
                    if (ok) mergingCategory = null
                }
            }
        )
    }

    editingBillingCard?.let { card ->
        EditCardBillingDialog(
            card = card,
            onDismiss = { editingBillingCard = null },
            onSave = { cutoff, dueDaysAfter, fixedDueDay ->
                viewModel.savePaymentMethodBilling(
                    cardId = card.id,
                    statementCutoffDay = cutoff,
                    dueDaysAfterCutoff = dueDaysAfter,
                    paymentDueDay = fixedDueDay,
                    statementDueOverrides = card.statementDueOverrides
                ) { ok ->
                    if (ok) editingBillingCard = null
                }
            }
        )
    }

    val aiMarkdown = state.aiExportMarkdown
    if (showAiExportSheet && !aiMarkdown.isNullOrBlank()) {
        AiExportSheet(
            periodLabel = state.aiExportPeriodLabel.ifBlank { "Current Period" },
            markdown = aiMarkdown,
            sectionCount = state.aiExportSectionCount,
            lineCount = state.aiExportLineCount,
            recordCount = state.aiExportRecordCount,
            includeAllTimeHistory = state.aiExportIncludeAllTime,
            onToggleIncludeAllTime = { viewModel.setAiExportIncludeAllTime(it) },
            onDismiss = { showAiExportSheet = false },
            onCopied = { onSnackbar("AI financial report copied to clipboard") }
        )
    }

    pendingDeletePm?.let { pm ->
        val usage = pendingDeletePmUsage
        val message = when {
            usage == null -> "Checking linked transactions for \"${pm.label}\"..."
            usage.totalCount > 0 ->
                "Warning: \"${pm.label}\" is referenced by ${usage.expensesCount} expense(s) and ${usage.recurringCount} recurring rule(s). Deleting it will unlink those records. Delete anyway?"
            else -> "Remove \"${pm.label}\"? It has 0 linked records."
        }
        AlertDialog(
            onDismissRequest = {
                pendingDeletePm = null
                pendingDeletePmUsage = null
            },
            containerColor = ObsidianColors.JadeElevated,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("Delete Payment Method", style = MaterialTheme.typography.titleLarge, color = ObsidianColors.TextPrimary)
            },
            text = {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = ObsidianColors.TextSecondary)
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDeletePm = null
                        pendingDeletePmUsage = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePaymentMethod(pm)
                        pendingDeletePm = null
                        pendingDeletePmUsage = null
                    },
                    enabled = usage != null,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianColors.Danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    pendingDeleteCategory?.let { cat ->
        val usage = pendingDeleteCategoryUsage
        val message = when {
            usage == null -> "Checking linked transactions for \"${cat.name}\"..."
            usage.totalCount > 0 ->
                "Warning: \"${cat.name}\" is used by ${usage.expensesCount} expense(s) and ${usage.recurringCount} recurring rule(s). Consider merging into another category instead, or delete anyway?"
            else -> "Remove category \"${cat.name}\"? It has 0 linked records."
        }
        AlertDialog(
            onDismissRequest = {
                pendingDeleteCategory = null
                pendingDeleteCategoryUsage = null
            },
            containerColor = ObsidianColors.JadeElevated,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("Delete Category", style = MaterialTheme.typography.titleLarge, color = ObsidianColors.TextPrimary)
            },
            text = {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = ObsidianColors.TextSecondary)
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (usage != null && usage.totalCount > 0 && state.categories.size > 1) {
                        TextButton(
                            onClick = {
                                val src = cat
                                pendingDeleteCategory = null
                                pendingDeleteCategoryUsage = null
                                mergingCategory = src
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Merge Instead", color = ObsidianColors.EmeraldBright)
                        }
                    }
                    TextButton(
                        onClick = {
                            pendingDeleteCategory = null
                            pendingDeleteCategoryUsage = null
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = ObsidianColors.TextSecondary)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCategory(cat)
                        pendingDeleteCategory = null
                        pendingDeleteCategoryUsage = null
                    },
                    enabled = usage != null,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianColors.Danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    tint: Color,
    title: String,
    count: Int?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionIconBadge(icon = icon, tint = tint)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = ObsidianColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (count != null) {
            Surface(
                color = ObsidianColors.JadeElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ObsidianColors.Hairline)
            ) {
                Text(
                    text = count.toString(),
                    style = MonoStyle.copy(fontSize = 11.sp),
                    color = ObsidianColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SectionIconBadge(icon: ImageVector, tint: Color) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp)
    )
}

@Composable
private fun SelectPillButton(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accentColor.copy(alpha = 0.18f) else ObsidianColors.JadeElevated)
            .border(
                width = 1.dp,
                color = if (selected) accentColor.copy(alpha = 0.65f) else ObsidianColors.Hairline,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) accentColor else ObsidianColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PaymentMethodRow(
    pm: PaymentMethod,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEditBilling: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val typeLower = pm.type.lowercase(Locale.US)
    val badgeColor = when (typeLower) {
        "credit" -> ObsidianColors.ElectricViolet
        "debit" -> ObsidianColors.EmeraldPrimary
        else -> ObsidianColors.Warning
    }
    val typeIcon = when (typeLower) {
        "credit" -> Icons.Rounded.CreditCard
        "debit" -> Icons.Rounded.AccountBalance
        else -> Icons.Rounded.Payments
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianColors.JadeElevated)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = badgeColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = typeLower,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pm.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (typeLower == "credit") {
                    val cycleHint = when {
                        pm.statementCutoffDay != null && pm.dueDaysAfterCutoff != null ->
                            "Cut-off day ${pm.statementCutoffDay} · Due +${pm.dueDaysAfterCutoff}d"
                        pm.statementCutoffDay != null && pm.paymentDueDay != null ->
                            "Cut-off day ${pm.statementCutoffDay} · Due day ${pm.paymentDueDay}"
                        pm.statementCutoffDay != null ->
                            "Cut-off day ${pm.statementCutoffDay}"
                        else -> "Billing cycle not configured"
                    }
                    Text(
                        text = cycleHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pm.statementCutoffDay != null) ObsidianColors.EmeraldBright else ObsidianColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onEditBilling != null) {
                IconButton(
                    onClick = onEditBilling,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditCalendar,
                        contentDescription = "Edit billing cycle",
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Move up",
                    tint = if (canMoveUp) ObsidianColors.TextSecondary else ObsidianColors.TextMuted.copy(alpha = 0.35f)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Move down",
                    tint = if (canMoveDown) ObsidianColors.TextSecondary else ObsidianColors.TextMuted.copy(alpha = 0.35f)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete ${pm.label}",
                    tint = ObsidianColors.Danger,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryChipItem(
    category: Category,
    canMerge: Boolean,
    onEdit: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianColors.JadeElevated)
            .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CategoryIcon(
            categoryName = category.name,
            storedIcon = category.icon,
            tint = ObsidianColors.TextSecondary,
            size = 16.dp
        )
        Text(
            text = category.name,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = ObsidianColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (category.isDefault) {
            Surface(
                color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "Default",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
        }
        val cap = category.monthlyCap
        if (cap != null && cap > 0.0) {
            Surface(
                color = ObsidianColors.ElectricViolet.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "Cap ${FinanceMath.formatPhpCurrency(cap, compact = true)}",
                    style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.ElectricViolet,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
        }
        IconButton(
            onClick = onEdit,
            modifier = Modifier.size(42.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit category ${category.name}",
                tint = ObsidianColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        if (canMerge) {
            IconButton(
                onClick = onMerge,
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CallMerge,
                    contentDescription = "Merge category ${category.name}",
                    tint = ObsidianColors.ElectricViolet,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        if (!category.isDefault) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete category ${category.name}",
                    tint = ObsidianColors.Danger,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategoryFormBottomSheet(
    editingCategory: Category?,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, monthlyCap: Double?, clearMonthlyCap: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(editingCategory?.id) { mutableStateOf(editingCategory?.name.orEmpty()) }
    var iconKey by remember(editingCategory?.id) {
        mutableStateOf(editingCategory?.icon?.takeIf { it.isNotBlank() } ?: CATEGORY_ICON_OPTIONS.first().key)
    }
    var monthlyCapText by remember(editingCategory?.id) {
        mutableStateOf(
            editingCategory?.monthlyCap?.takeIf { it > 0.0 }?.let { cap ->
                if (cap % 1.0 == 0.0) cap.toLong().toString() else String.format(Locale.US, "%.2f", cap)
            }.orEmpty()
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeElevated,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingCategory != null) "Edit Category" else "Add Category",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianColors.JadeSurface)
                    .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategoryIcon(
                    categoryName = name,
                    storedIcon = iconKey,
                    tint = ObsidianColors.EmeraldPrimary,
                    size = 18.dp
                )
                Text(
                    text = name.trim().ifEmpty { "Category Preview" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorMsg = null
                },
                label = { Text("Name") },
                placeholder = { Text("e.g. Groceries", color = ObsidianColors.TextMuted) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = monthlyCapText,
                onValueChange = { raw ->
                    val cleaned = buildString {
                        var dot = false
                        for (ch in raw) {
                            if (ch.isDigit()) append(ch)
                            else if (ch == '.' && !dot) {
                                dot = true
                                append(ch)
                            }
                        }
                    }
                    monthlyCapText = cleaned
                    errorMsg = null
                },
                label = { Text("Monthly Cap (₱, optional)") },
                placeholder = { Text("e.g. 5000", color = ObsidianColors.TextMuted) },
                singleLine = true,
                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Icon",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.TextSecondary
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CATEGORY_ICON_OPTIONS.forEach { option ->
                    val selected = option.key == iconKey
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) {
                                    ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f)
                                } else {
                                    ObsidianColors.JadeSurface
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.Hairline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { iconKey = option.key },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = option.label,
                            tint = if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ObsidianColors.TextSecondary
                    )
                ) {
                    Text("Cancel", maxLines = 1)
                }

                EmeraldPrimaryButton(
                    text = if (editingCategory != null) "Update Category" else "Save Category",
                    onClick = {
                        val trimmed = name.trim()
                        val rawCap = monthlyCapText.trim()
                        val parsedCap = if (rawCap.isEmpty()) null else rawCap.toDoubleOrNull()
                        val clearCap = editingCategory != null && rawCap.isEmpty() && editingCategory.monthlyCap != null
                        when {
                            trimmed.isEmpty() -> errorMsg = "Enter a category name."
                            rawCap.isNotEmpty() && (parsedCap == null || parsedCap <= 0.0) ->
                                errorMsg = "Monthly cap must be greater than 0."
                            else -> onSave(trimmed, iconKey, parsedCap, clearCap)
                        }
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

@Composable
private fun EditCardBillingDialog(
    card: PaymentMethod,
    onDismiss: () -> Unit,
    onSave: (cutoffDay: Int?, dueDaysAfterCutoff: Int?, fixedDueDay: Int?) -> Unit
) {
    var cutoffText by remember(card.id) {
        mutableStateOf(card.statementCutoffDay?.toString().orEmpty())
    }
    var dueMode by remember(card.id) {
        mutableStateOf(
            if (card.paymentDueDay != null && card.dueDaysAfterCutoff == null) "fixed_day" else "after_cutoff"
        )
    }
    var dueDaysAfterText by remember(card.id) {
        mutableStateOf((card.dueDaysAfterCutoff ?: 25).toString())
    }
    var fixedDueDayText by remember(card.id) {
        mutableStateOf((card.paymentDueDay ?: 5).toString())
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
    )

    val previewStatement = remember(cutoffText, dueMode, dueDaysAfterText, fixedDueDayText) {
        val cutoff = cutoffText.toIntOrNull()?.takeIf { it in 1..31 }
        if (cutoff == null) null else {
            val today = LocalDate.now()
            val previewCard = card.copy(
                statementCutoffDay = cutoff,
                dueDaysAfterCutoff = if (dueMode == "after_cutoff") dueDaysAfterText.toIntOrNull()?.takeIf { it in 1..60 } else null,
                paymentDueDay = if (dueMode == "fixed_day") fixedDueDayText.toIntOrNull()?.takeIf { it in 1..31 } else null
            )
            FinanceMath.computeCreditCardStatement(
                card = previewCard,
                statementYear = today.year,
                statementMonth = today.monthValue,
                expenses = emptyList(),
                today = today
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianColors.JadeElevated,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Billing Cycle · ${card.label}",
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = cutoffText,
                    onValueChange = { next ->
                        val digits = next.filter { it.isDigit() }.take(2)
                        val parsed = digits.toIntOrNull()
                        if (digits.isEmpty() || (parsed != null && parsed in 1..31)) {
                            cutoffText = digits
                            errorMsg = null
                        }
                    },
                    label = { Text("Statement Cut-Off Day (1–31)") },
                    textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                ObsidianSegmentedPill(
                    options = listOf(
                        "after_cutoff" to "After Cut-Off",
                        "fixed_day" to "Fixed Due Day"
                    ),
                    selected = dueMode,
                    onSelect = {
                        dueMode = it
                        errorMsg = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (dueMode == "after_cutoff") {
                    OutlinedTextField(
                        value = dueDaysAfterText,
                        onValueChange = { next ->
                            val digits = next.filter { it.isDigit() }.take(2)
                            val parsed = digits.toIntOrNull()
                            if (digits.isEmpty() || (parsed != null && parsed in 1..60)) {
                                dueDaysAfterText = digits
                                errorMsg = null
                            }
                        },
                        label = { Text("Due Days After Cut-Off (1–60)") },
                        textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = fixedDueDayText,
                        onValueChange = { next ->
                            val digits = next.filter { it.isDigit() }.take(2)
                            val parsed = digits.toIntOrNull()
                            if (digits.isEmpty() || (parsed != null && parsed in 1..31)) {
                                fixedDueDayText = digits
                                errorMsg = null
                            }
                        },
                        label = { Text("Fixed Payment Due Day (1–31)") },
                        textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (previewStatement != null && previewStatement.hasBillingCycle) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianColors.JadeSurface,
                        border = BorderStroke(1.dp, ObsidianColors.Hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Preview (${previewStatement.label})",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextMuted
                            )
                            Text(
                                text = "Cycle: ${FinanceMath.formatDateDisplay(previewStatement.coverageStartYmd, "MMM d")} – ${FinanceMath.formatDateDisplay(previewStatement.cutoffYmd, "MMM d")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.TextPrimary
                            )
                            Text(
                                text = "Est. Due: ${previewStatement.dueDateYmd?.let { FinanceMath.formatDateDisplay(it, "MMM dd, yyyy") } ?: "Not set"}",
                                style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldBright
                            )
                        }
                    }
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Danger
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (card.statementCutoffDay != null) {
                    TextButton(
                        onClick = { onSave(null, null, null) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Clear", color = ObsidianColors.Danger)
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            EmeraldPrimaryButton(
                text = "Save",
                onClick = {
                    val cutoff = cutoffText.toIntOrNull()
                    if (cutoff == null || cutoff !in 1..31) {
                        errorMsg = "Enter a cut-off day between 1 and 31."
                        return@EmeraldPrimaryButton
                    }
                    if (dueMode == "after_cutoff") {
                        val after = dueDaysAfterText.toIntOrNull()
                        if (after == null || after !in 1..60) {
                            errorMsg = "Enter due days after cut-off between 1 and 60."
                            return@EmeraldPrimaryButton
                        }
                        onSave(cutoff, after, null)
                    } else {
                        val fixed = fixedDueDayText.toIntOrNull()
                        if (fixed == null || fixed !in 1..31) {
                            errorMsg = "Enter a fixed due day between 1 and 31."
                            return@EmeraldPrimaryButton
                        }
                        onSave(cutoff, null, fixed)
                    }
                }
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MergeCategoryDialog(
    source: Category,
    candidates: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (targetId: String) -> Unit
) {
    var selectedTargetId by remember(source.id) { mutableStateOf(candidates.firstOrNull()?.id.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianColors.JadeElevated,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Merge \"${source.name}\"",
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Move all expenses and recurring rules from \"${source.name}\" into the target category below, then remove \"${source.name}\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary
                )
                if (candidates.isEmpty()) {
                    Text(
                        text = "Create another category first to merge into.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.Warning
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        candidates.forEach { cat ->
                            val selected = cat.id == selectedTargetId
                            FilterChip(
                                selected = selected,
                                onClick = { selectedTargetId = cat.id },
                                leadingIcon = {
                                    CategoryIcon(
                                        categoryName = cat.name,
                                        storedIcon = cat.icon,
                                        tint = if (selected) ObsidianColors.EmeraldBright else ObsidianColors.TextSecondary,
                                        size = 15.dp
                                    )
                                },
                                label = { Text(cat.name, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.EmeraldBright
                                ),
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", color = ObsidianColors.TextSecondary)
            }
        },
        confirmButton = {
            EmeraldPrimaryButton(
                text = "Merge",
                icon = Icons.Rounded.CallMerge,
                enabled = selectedTargetId.isNotBlank() && candidates.isNotEmpty(),
                onClick = { onConfirm(selectedTargetId) }
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TemplateFormBottomSheet(
    editingTemplate: ExpenseTemplate?,
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        amount: Double,
        description: String?,
        categoryId: String?,
        paymentMethodId: String?,
        expenseClass: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(editingTemplate?.id) { mutableStateOf(editingTemplate?.name.orEmpty()) }
    var amountText by remember(editingTemplate?.id) {
        mutableStateOf(
            editingTemplate?.amount?.let { amt ->
                if (amt % 1.0 == 0.0) amt.toLong().toString() else String.format(Locale.US, "%.2f", amt)
            }.orEmpty()
        )
    }
    var description by remember(editingTemplate?.id) { mutableStateOf(editingTemplate?.description.orEmpty()) }
    var selectedCategoryId by remember(editingTemplate?.id, categories) {
        mutableStateOf(editingTemplate?.categoryId ?: categories.firstOrNull()?.id)
    }
    var selectedPaymentMethodId by remember(editingTemplate?.id, paymentMethods) {
        mutableStateOf(editingTemplate?.paymentMethodId ?: paymentMethods.firstOrNull()?.id)
    }
    var expenseClass by remember(editingTemplate?.id) {
        mutableStateOf(editingTemplate?.expenseClass ?: FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL)
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeElevated,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingTemplate != null) "Edit Template" else "New Expense Template",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianColors.TextSecondary)
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorMsg = null
                },
                label = { Text("Template Name") },
                placeholder = { Text("e.g. Morning Coffee") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { raw ->
                    val cleaned = buildString {
                        var dot = false
                        for (ch in raw) {
                            if (ch.isDigit()) append(ch)
                            else if (ch == '.' && !dot) {
                                dot = true
                                append(ch)
                            }
                        }
                    }
                    amountText = cleaned
                    errorMsg = null
                },
                label = { Text("Amount (₱)") },
                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Default Description (optional)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            ObsidianSegmentedPill(
                options = listOf(
                    FinanceMath.EXPENSE_CLASS_ESSENTIAL to "Essential",
                    FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL to "Wants"
                ),
                selected = expenseClass,
                onSelect = { expenseClass = it },
                modifier = Modifier.fillMaxWidth()
            )

            if (categories.isNotEmpty()) {
                Text("Category", style = MaterialTheme.typography.labelMedium, color = ObsidianColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val selected = selectedCategoryId == cat.id
                        FilterChip(
                            selected = selected,
                            onClick = { selectedCategoryId = cat.id },
                            label = { Text(cat.name, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            )
                        )
                    }
                }
            }

            if (paymentMethods.isNotEmpty()) {
                Text("Payment Method", style = MaterialTheme.typography.labelMedium, color = ObsidianColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    paymentMethods.forEach { pm ->
                        val selected = selectedPaymentMethodId == pm.id
                        FilterChip(
                            selected = selected,
                            onClick = { selectedPaymentMethodId = pm.id },
                            label = { Text(pm.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            )
                        )
                    }
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                Text(errorMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ObsidianColors.Danger)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextSecondary),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel", maxLines = 1)
                }
                EmeraldPrimaryButton(
                    text = if (editingTemplate != null) "Update" else "Save Template",
                    onClick = {
                        val cleanName = name.trim()
                        val parsed = amountText.toDoubleOrNull()
                        when {
                            cleanName.isEmpty() -> errorMsg = "Enter a template name."
                            parsed == null || parsed <= 0.0 -> errorMsg = "Enter an amount greater than 0."
                            else -> onSave(
                                cleanName,
                                parsed,
                                description.trim().ifBlank { null },
                                selectedCategoryId,
                                selectedPaymentMethodId,
                                expenseClass
                            )
                        }
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}
