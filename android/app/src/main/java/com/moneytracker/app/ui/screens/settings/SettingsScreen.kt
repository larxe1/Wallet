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
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tag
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.EntityUsageCount
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.AiExportSheet
import com.moneytracker.app.ui.components.CATEGORY_ICON_OPTIONS
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.components.MonthSelectorPill
import com.moneytracker.app.ui.components.ObsidianSegmentedPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.SettingsViewModel
import com.moneytracker.app.widget.WalletGlanceWidgetReceiver
import java.time.LocalDate
import java.util.Locale

private val CARD_NETWORKS = listOf("Visa", "Mastercard", "Amex")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onSignOut: () -> Unit,
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pmType by remember { mutableStateOf("credit") }
    var pmBank by remember { mutableStateOf("") }
    var pmNetwork by remember { mutableStateOf("Visa") }
    var pmDetails by remember { mutableStateOf("") }
    var pmCutoffDay by remember { mutableStateOf("") }
    var pmDueDaysAfter by remember { mutableStateOf("25") }

    var showCategorySheet by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var mergingCategory by remember { mutableStateOf<Category?>(null) }
    var editingBillingCard by remember { mutableStateOf<PaymentMethod?>(null) }
    var showAiExportSheet by remember { mutableStateOf(false) }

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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas),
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

        if (state.pendingOfflineCount > 0) {
            item {
                ObsidianSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ObsidianColors.JadeElevated
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = ObsidianColors.Warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${state.pendingOfflineCount} offline ${if (state.pendingOfflineCount == 1) "log" else "logs"} waiting to sync",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = !state.isSyncingOffline, role = Role.Button) {
                                    viewModel.syncOfflineQueueNow()
                                },
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.EmeraldPrimary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = ObsidianColors.TextOnAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (state.isSyncingOffline) "Syncing..." else "Sync Now",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ObsidianColors.TextOnAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Home Screen Widget Card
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

        // 1b. AI Finance Export Card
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
                        text = if (state.aiExportMarkdown.isNullOrBlank()) "Loading snapshot..." else "Export for AI",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 1c. Local Bill Reminders Card (Zero pacing warnings)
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
            }
        }

        // 2. Payment Methods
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

        // 4b. Data Safety & Backups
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
            }
        }

        // 5. Account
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

    if (showCategorySheet) {
        val currentEditingCat = editingCategory
        CategoryFormBottomSheet(
            editingCategory = currentEditingCat,
            onDismiss = {
                showCategorySheet = false
                editingCategory = null
            },
            onSave = { name, icon ->
                if (currentEditingCat != null) {
                    viewModel.updateCategory(currentEditingCat.id, name, icon) { ok ->
                        if (ok) {
                            showCategorySheet = false
                            editingCategory = null
                        }
                    }
                } else {
                    viewModel.addCategory(name, icon)
                    showCategorySheet = false
                }
            }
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
    onSave: (name: String, icon: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(editingCategory?.id) { mutableStateOf(editingCategory?.name.orEmpty()) }
    var iconKey by remember(editingCategory?.id) {
        mutableStateOf(editingCategory?.icon?.takeIf { it.isNotBlank() } ?: CATEGORY_ICON_OPTIONS.first().key)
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
                        if (trimmed.isEmpty()) {
                            errorMsg = "Enter a category name."
                        } else {
                            onSave(trimmed, iconKey)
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
