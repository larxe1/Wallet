package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.InstallmentGroupUpdate
import com.moneytracker.app.data.model.InstallmentPlan
import com.moneytracker.app.data.model.InstallmentPlanSummary
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.LocalDate
import java.util.Locale

private enum class InstallmentsTab { ACTIVE, COMPLETED, ALL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallmentsSheet(
    summary: InstallmentPlanSummary,
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    onUpdatePlan: (groupId: String, update: InstallmentGroupUpdate, onComplete: (Boolean) -> Unit) -> Unit,
    onDeleteFuture: (groupId: String, fromDateYmd: String, onComplete: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableStateOf(InstallmentsTab.ACTIVE) }
    var editingPlan by remember { mutableStateOf<InstallmentPlan?>(null) }
    var pendingDeletePlan by remember { mutableStateOf<InstallmentPlan?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val pmMap = remember(paymentMethods) { paymentMethods.associateBy { it.id } }

    val displayedPlans = remember(summary, activeTab) {
        when (activeTab) {
            InstallmentsTab.ACTIVE -> summary.activePlans
            InstallmentsTab.COMPLETED -> summary.completedPlans
            InstallmentsTab.ALL -> summary.plans
        }
    }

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
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Installments Tracker",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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

            // Summary KPI Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InstallmentSummaryMiniTile(
                    label = "Active Plans",
                    value = summary.activeCount.toString(),
                    valueColor = ObsidianColors.ElectricViolet,
                    modifier = Modifier.weight(0.8f)
                )
                InstallmentSummaryMiniTile(
                    label = "Monthly",
                    value = FinanceMath.formatPhpCurrency(summary.totalMonthlyCommitment, compact = true),
                    valueColor = ObsidianColors.Warning,
                    modifier = Modifier.weight(1.1f)
                )
                InstallmentSummaryMiniTile(
                    label = "Remaining",
                    value = FinanceMath.formatPhpCurrency(summary.totalRemainingBalance, compact = true),
                    valueColor = ObsidianColors.Danger,
                    modifier = Modifier.weight(1.1f)
                )
            }

            ObsidianSegmentedPill(
                options = listOf(
                    InstallmentsTab.ACTIVE to "Active (${summary.activePlans.size})",
                    InstallmentsTab.COMPLETED to "Paid Off (${summary.completedPlans.size})",
                    InstallmentsTab.ALL to "All (${summary.plans.size})"
                ),
                selected = activeTab,
                onSelect = { activeTab = it },
                modifier = Modifier.fillMaxWidth()
            )

            if (displayedPlans.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.Layers,
                    title = "No installment plans",
                    subtitle = if (activeTab == InstallmentsTab.ACTIVE) {
                        "Toggle \"Installment plan\" when adding an expense to track multi-month payments here."
                    } else {
                        "No installment plans in this view yet."
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(displayedPlans, key = { it.groupId }) { plan ->
                        val cat = plan.categoryId?.let { categoryMap[it] }
                        val pm = plan.paymentMethodId?.let { pmMap[it] }
                        val progress = if (plan.totalMonths > 0) {
                            (plan.paidCount.toFloat() / plan.totalMonths.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        ObsidianSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            containerColor = ObsidianColors.JadeSurface,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = plan.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = ObsidianColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (plan.isLegacyGroup) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = ObsidianColors.JadeMuted
                                            ) {
                                                Text(
                                                    text = "Legacy",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ObsidianColors.TextMuted,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    val metaParts = listOfNotNull(
                                        cat?.name,
                                        pm?.label,
                                        "${plan.paidCount}/${plan.totalMonths} mos"
                                    )
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${FinanceMath.formatPhpCurrency(plan.monthlyAmount)}/mo",
                                        style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.TextPrimary
                                    )
                                    Text(
                                        text = if (plan.isCompleted) {
                                            "Paid Off"
                                        } else {
                                            "${FinanceMath.formatPhpCurrency(plan.remainingBalance)} left"
                                        },
                                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                        color = if (plan.isCompleted) ObsidianColors.EmeraldBright else ObsidianColors.Warning
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = if (plan.isCompleted) ObsidianColors.EmeraldPrimary else ObsidianColors.ElectricViolet,
                                trackColor = ObsidianColors.JadeMuted
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val scheduleText = if (plan.isCompleted) {
                                    "Ended ${FinanceMath.formatDateDisplay(plan.endDate, "MMM dd, yyyy")}"
                                } else {
                                    val nextStr = FinanceMath.formatDateDisplay(plan.nextDueDate, "MMM dd, yyyy")
                                    val endStr = FinanceMath.formatDateDisplay(plan.endDate, "MMM yyyy")
                                    "Next: $nextStr · Ends $endStr"
                                }
                                Text(
                                    text = scheduleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Total ${FinanceMath.formatPhpCurrency(plan.totalAmount, compact = true)}",
                                    style = MonoStyle.copy(fontSize = 11.sp),
                                    color = ObsidianColors.TextSecondary,
                                    maxLines = 1
                                )
                            }

                            if (!plan.isLegacyGroup && !plan.isCompleted) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { editingPlan = plan },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = ObsidianColors.EmeraldPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edit Plan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    OutlinedButton(
                                        onClick = { pendingDeletePlan = plan },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.45f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = ObsidianColors.Danger.copy(alpha = 0.1f),
                                            contentColor = ObsidianColors.Danger
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Mark Paid Off", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingPlan?.let { plan ->
        EditInstallmentPlanDialog(
            plan = plan,
            categories = categories,
            paymentMethods = paymentMethods,
            onDismiss = { editingPlan = null },
            onSave = { update ->
                isBusy = true
                onUpdatePlan(plan.groupId, update) { ok ->
                    isBusy = false
                    if (ok) editingPlan = null
                }
            }
        )
    }

    pendingDeletePlan?.let { plan ->
        val tomorrowYmd = remember { LocalDate.now().plusDays(1).format(FinanceMath.ISO_DATE) }
        ConfirmDeleteDialog(
            title = "Remove Future Installments",
            message = "Delete ${plan.remainingCount} future installment(s) for \"${plan.title}\" starting $tomorrowYmd? Past entries will stay in your history.",
            onConfirm = {
                isBusy = true
                onDeleteFuture(plan.groupId, tomorrowYmd) {
                    isBusy = false
                }
                pendingDeletePlan = null
            },
            onDismiss = { pendingDeletePlan = null }
        )
    }
}

@Composable
private fun InstallmentSummaryMiniTile(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.JadeSurface,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditInstallmentPlanDialog(
    plan: InstallmentPlan,
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    onDismiss: () -> Unit,
    onSave: (InstallmentGroupUpdate) -> Unit
) {
    var description by remember(plan.groupId) { mutableStateOf(plan.title) }
    var monthlyAmountText by remember(plan.groupId) {
        mutableStateOf(
            if (plan.monthlyAmount % 1.0 == 0.0) {
                plan.monthlyAmount.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", plan.monthlyAmount)
            }
        )
    }
    var selectedCategoryId by remember(plan.groupId) { mutableStateOf(plan.categoryId) }
    var selectedPmId by remember(plan.groupId) { mutableStateOf(plan.paymentMethodId) }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianColors.JadeElevated,
        titleContentColor = ObsidianColors.TextPrimary,
        textContentColor = ObsidianColors.TextSecondary,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Edit Installment Plan",
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        errorMsg = null
                    },
                    label = { Text("Plan Title") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = monthlyAmountText,
                    onValueChange = {
                        monthlyAmountText = it
                        errorMsg = null
                    },
                    label = { Text("Monthly Amount (₱)") },
                    singleLine = true,
                    textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (categories.isNotEmpty()) {
                    Text(
                        text = "Category",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories, key = { it.id }) { cat ->
                            val selected = cat.id == selectedCategoryId
                            FilterChip(
                                selected = selected,
                                onClick = { selectedCategoryId = cat.id },
                                label = { Text(cat.name, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.EmeraldBright
                                ),
                                modifier = Modifier.heightIn(min = 42.dp)
                            )
                        }
                    }
                }

                if (paymentMethods.isNotEmpty()) {
                    Text(
                        text = "Payment Method",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(paymentMethods, key = { it.id }) { pm ->
                            val selected = pm.id == selectedPmId
                            FilterChip(
                                selected = selected,
                                onClick = { selectedPmId = pm.id },
                                label = { Text(pm.label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.TextPrimary
                                ),
                                modifier = Modifier.heightIn(min = 42.dp)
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
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", color = ObsidianColors.TextSecondary)
            }
        },
        confirmButton = {
            EmeraldPrimaryButton(
                text = "Save",
                icon = Icons.Rounded.CheckCircle,
                onClick = {
                    val amt = monthlyAmountText.trim().toDoubleOrNull()
                    val cleanTitle = description.trim()
                    when {
                        cleanTitle.isEmpty() -> errorMsg = "Enter a plan title"
                        amt == null || amt <= 0.0 -> errorMsg = "Enter a valid monthly amount"
                        else -> onSave(
                            InstallmentGroupUpdate(
                                walletId = plan.walletId ?: plan.items.firstOrNull()?.walletId.orEmpty(),
                                categoryId = selectedCategoryId,
                                paymentMethodId = selectedPmId,
                                amount = amt,
                                description = cleanTitle
                            )
                        )
                    }
                }
            )
        }
    )
}
