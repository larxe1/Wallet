package com.moneytracker.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private enum class IncomePreset(val label: String, val allocKey: String) {
    SPLIT_50_50("50/50 Split", FinanceMath.INCOME_ALLOC_SPLIT),
    WANTS("Wants", FinanceMath.INCOME_ALLOC_WANTS),
    EMERGENCY("Emergency", FinanceMath.INCOME_ALLOC_EMERGENCY),
    GROCERY("Grocery", FinanceMath.INCOME_ALLOC_GROCERY),
    UTILITIES("Utilities / Bills", FinanceMath.INCOME_ALLOC_UTILITIES),
    SINKING("Sinking Fund", FinanceMath.INCOME_ALLOC_SINKING),
    CUSTOM_SPLIT("Custom Split", FinanceMath.INCOME_ALLOC_SPLIT),
    NEXT_MONTH("Next Month", FinanceMath.INCOME_ALLOC_NEXT_MONTH),
    DECIDE_LATER("Decide Later", FinanceMath.INCOME_ALLOC_EXCLUDE),
    MONTHLY_BUDGET("Monthly Budget", FinanceMath.INCOME_ALLOC_BUDGET)
}

private fun isExactHalfSplit(amount: Double, splits: IncomeAllocationSplits?): Boolean {
    if (splits == null) return false
    val totalCents = FinanceMath.toCents(amount)
    if (totalCents <= 0L) return false
    val wantsCents = FinanceMath.toCents(splits.wants)
    val efCents = FinanceMath.toCents(splits.emergency)
    val otherCents = FinanceMath.toCents(splits.grocery) +
        FinanceMath.toCents(splits.utilities) +
        FinanceMath.toCents(splits.sinking) +
        FinanceMath.toCents(splits.nextMonth)
    return otherCents == 0L &&
        wantsCents + efCents == totalCents &&
        abs(wantsCents - efCents) <= 1L
}

private fun initialPresetForIncome(income: Income?): IncomePreset {
    if (income == null) return IncomePreset.DECIDE_LATER
    return when (FinanceMath.resolveIncomeAllocation(income)) {
        FinanceMath.INCOME_ALLOC_SPLIT -> {
            if (isExactHalfSplit(income.amount, income.allocationSplits)) {
                IncomePreset.SPLIT_50_50
            } else {
                IncomePreset.CUSTOM_SPLIT
            }
        }
        FinanceMath.INCOME_ALLOC_WANTS -> IncomePreset.WANTS
        FinanceMath.INCOME_ALLOC_EMERGENCY -> IncomePreset.EMERGENCY
        FinanceMath.INCOME_ALLOC_GROCERY -> IncomePreset.GROCERY
        FinanceMath.INCOME_ALLOC_UTILITIES -> IncomePreset.UTILITIES
        FinanceMath.INCOME_ALLOC_SINKING -> IncomePreset.SINKING
        FinanceMath.INCOME_ALLOC_NEXT_MONTH -> IncomePreset.NEXT_MONTH
        FinanceMath.INCOME_ALLOC_BUDGET -> IncomePreset.MONTHLY_BUDGET
        else -> IncomePreset.DECIDE_LATER
    }
}

private fun formatIncomeEditableDecimal(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

private fun sanitizeIncomeAmountInput(raw: String): String {
    val cleaned = buildString {
        var dotSeen = false
        for (ch in raw) {
            if (ch.isDigit()) {
                append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                append(ch)
            }
        }
    }
    val dotIdx = cleaned.indexOf('.')
    return if (dotIdx >= 0 && cleaned.length > dotIdx + 3) {
        cleaned.substring(0, dotIdx + 3)
    } else {
        cleaned
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IncomeFormSheet(
    editingIncome: Income? = null,
    isDuplicate: Boolean = false,
    wallets: List<Wallet>,
    sinkingFunds: List<SinkingFund> = emptyList(),
    defaultDate: String? = null,
    onDismiss: () -> Unit,
    onSave: (
        walletId: String,
        amount: Double,
        description: String,
        incomeDate: String,
        budgetAllocation: String,
        sinkingFundId: String?,
        allocationSplits: IncomeAllocationSplits?
    ) -> Unit,
    onSaveAnother: ((
        walletId: String,
        amount: Double,
        description: String,
        incomeDate: String,
        budgetAllocation: String,
        sinkingFundId: String?,
        allocationSplits: IncomeAllocationSplits?
    ) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = LocalHapticFeedback.current
    val isEditing = editingIncome != null && !isDuplicate
    val activeSinkingFunds = remember(sinkingFunds) { sinkingFunds.filter { it.isActive } }

    var amountText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.amount?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var description by remember(editingIncome?.id) {
        mutableStateOf(editingIncome?.description.orEmpty())
    }
    var selectedWalletId by remember(editingIncome?.id, wallets) {
        mutableStateOf(
            editingIncome?.walletId
                ?: FinanceMath.primaryWallet(wallets)?.id.orEmpty()
        )
    }
    var dateStr by remember(editingIncome?.id, isDuplicate, defaultDate) {
        val initial = if (isDuplicate) {
            defaultDate?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
                ?: LocalDate.now().format(FinanceMath.ISO_DATE)
        } else {
            editingIncome?.incomeDate
                ?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
                ?: defaultDate?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
                ?: LocalDate.now().format(FinanceMath.ISO_DATE)
        }
        mutableStateOf(initial)
    }
    var selectedPreset by remember(editingIncome?.id) {
        mutableStateOf(initialPresetForIncome(editingIncome))
    }
    val activeFundIds = remember(activeSinkingFunds) { activeSinkingFunds.mapTo(mutableSetOf()) { it.id } }
    var sinkingFundId by remember(editingIncome?.id, activeSinkingFunds) {
        val existingId = editingIncome?.sinkingFundId?.takeIf { it.isNotBlank() }
        mutableStateOf(
            if (isEditing) {
                existingId?.takeIf { it in activeFundIds }.orEmpty()
            } else {
                existingId ?: activeSinkingFunds.firstOrNull()?.id.orEmpty()
            }
        )
    }
    var splitWantsText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.wants?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitGroceryText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.grocery?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitUtilitiesText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.utilities?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitEmergencyText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.emergency?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitSinkingText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.sinking?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitNextMonthText by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.allocationSplits?.nextMonth?.takeIf { it > 0.0 }
                ?.let { formatIncomeEditableDecimal(it) }.orEmpty()
        )
    }
    var splitSinkingFundId by remember(editingIncome?.id, activeSinkingFunds) {
        val existingSplitId = editingIncome?.allocationSplits?.sinkingFundId?.takeIf { it.isNotBlank() }
            ?: editingIncome?.sinkingFundId?.takeIf { it.isNotBlank() }
        mutableStateOf(
            if (isEditing) {
                existingSplitId?.takeIf { it in activeFundIds }.orEmpty()
            } else {
                existingSplitId ?: activeSinkingFunds.firstOrNull()?.id.orEmpty()
            }
        )
    }
    var validationError by remember(editingIncome?.id) { mutableStateOf<String?>(null) }

    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(wallets) {
        if (!isEditing && selectedWalletId.isBlank() && wallets.isNotEmpty()) {
            selectedWalletId = FinanceMath.primaryWallet(wallets)?.id.orEmpty()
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEditing) "Edit Income" else "Add Income",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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

            Spacer(modifier = Modifier.height(12.dp))

            // Large Peso Amount Input + Calculator Trigger
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianColors.ObsidianCanvas,
                border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "₱",
                        style = MonoStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                        color = ObsidianColors.EmeraldPrimary
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { next ->
                            validationError = null
                            amountText = sanitizeIncomeAmountInput(next)
                        },
                        placeholder = {
                            Text(
                                text = "0.00",
                                style = MonoStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                                color = ObsidianColors.TextMuted
                            )
                        },
                        textStyle = MonoStyle.copy(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianColors.EmeraldBright
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ObsidianColors.ObsidianCanvas.copy(alpha = 0f),
                            unfocusedBorderColor = ObsidianColors.ObsidianCanvas.copy(alpha = 0f),
                            cursorColor = ObsidianColors.EmeraldPrimary,
                            focusedContainerColor = ObsidianColors.ObsidianCanvas.copy(alpha = 0f),
                            unfocusedContainerColor = ObsidianColors.ObsidianCanvas.copy(alpha = 0f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showCalculator = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Calculate,
                            contentDescription = "Open calculator",
                            tint = ObsidianColors.EmeraldPrimary
                        )
                    }
                }
            }

            if (validationError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Description
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description") },
                placeholder = { Text("Salary, Freelance, Bonus") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianColors.EmeraldPrimary,
                    unfocusedBorderColor = ObsidianColors.Hairline,
                    focusedTextColor = ObsidianColors.TextPrimary,
                    unfocusedTextColor = ObsidianColors.TextPrimary,
                    focusedLabelColor = ObsidianColors.EmeraldPrimary,
                    unfocusedLabelColor = ObsidianColors.TextSecondary,
                    cursorColor = ObsidianColors.EmeraldPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Date Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Date",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                QuickDatePills(
                    selectedDateStr = dateStr,
                    onSelectDate = { dateStr = it }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianColors.JadeMuted,
                border = BorderStroke(1.dp, ObsidianColors.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showDatePicker = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = FinanceMath.formatDateDisplay(dateStr, "MMM dd, yyyy")
                                .ifBlank { dateStr },
                            style = MonoStyle.copy(fontSize = 15.sp),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
            }

            val parsedChosenDate = remember(dateStr) { FinanceMath.parseLocalDate(dateStr) }
            val isBeforeDec2026 = parsedChosenDate != null &&
                parsedChosenDate.isBefore(LocalDate.of(FinanceMath.MIN_YEAR, FinanceMath.MIN_MONTH, 1))
            if (isBeforeDec2026) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.Warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = ObsidianColors.Warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "This date is before Dec 2026. It will still be saved, but monthly views start at Dec 2026.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Warning
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Where does this go?",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IncomePreset.entries.forEach { preset ->
                    val selected = selectedPreset == preset
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.RadioButton) {
                                selectedPreset = preset
                                validationError = null
                                if (preset == IncomePreset.SINKING && sinkingFundId.isBlank()) {
                                    sinkingFundId = activeSinkingFunds.firstOrNull()?.id.orEmpty()
                                }
                                if (preset == IncomePreset.CUSTOM_SPLIT && splitSinkingFundId.isBlank()) {
                                    splitSinkingFundId = activeSinkingFunds.firstOrNull()?.id.orEmpty()
                                }
                            },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.ObsidianCanvas,
                        border = BorderStroke(
                            1.dp,
                            if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.Hairline
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) ObsidianColors.TextOnAccent else ObsidianColors.TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (selectedPreset == IncomePreset.SPLIT_50_50) {
                val totalCents = FinanceMath.toCents(amountText.toDoubleOrNull() ?: 0.0)
                val efCents = totalCents / 2L
                val wantsCents = totalCents - efCents
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "50/50 Split: ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(wantsCents))} Wants · ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(efCents))} Emergency Fund",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ObsidianColors.EmeraldBright,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            AnimatedVisibility(visible = selectedPreset == IncomePreset.CUSTOM_SPLIT) {
                val totalCents = max(0L, FinanceMath.toCents(amountText.toDoubleOrNull() ?: 0.0))
                val wantsCents = max(0L, FinanceMath.toCents(splitWantsText.toDoubleOrNull() ?: 0.0))
                val groceryCents = max(0L, FinanceMath.toCents(splitGroceryText.toDoubleOrNull() ?: 0.0))
                val utilitiesCents = max(0L, FinanceMath.toCents(splitUtilitiesText.toDoubleOrNull() ?: 0.0))
                val efCents = max(0L, FinanceMath.toCents(splitEmergencyText.toDoubleOrNull() ?: 0.0))
                val sinkingCents = max(0L, FinanceMath.toCents(splitSinkingText.toDoubleOrNull() ?: 0.0))
                val nextMonthCents = max(0L, FinanceMath.toCents(splitNextMonthText.toDoubleOrNull() ?: 0.0))
                val assignedCents = wantsCents + groceryCents + utilitiesCents + efCents + sinkingCents + nextMonthCents
                val remainingCents = totalCents - assignedCents

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianColors.ObsidianCanvas,
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Custom Split Buckets",
                                style = MaterialTheme.typography.labelLarge,
                                color = ObsidianColors.TextPrimary
                            )
                            Text(
                                text = "Remaining: ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(remainingCents))}",
                                style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = when {
                                    remainingCents < 0L -> ObsidianColors.Danger
                                    remainingCents == 0L -> ObsidianColors.EmeraldBright
                                    else -> ObsidianColors.Warning
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SplitBucketField(
                                label = "Wants",
                                value = splitWantsText,
                                onValueChange = {
                                    validationError = null
                                    splitWantsText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SplitBucketField(
                                label = "Grocery",
                                value = splitGroceryText,
                                onValueChange = {
                                    validationError = null
                                    splitGroceryText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SplitBucketField(
                                label = "Emergency",
                                value = splitEmergencyText,
                                onValueChange = {
                                    validationError = null
                                    splitEmergencyText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SplitBucketField(
                                label = "Utilities",
                                value = splitUtilitiesText,
                                onValueChange = {
                                    validationError = null
                                    splitUtilitiesText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SplitBucketField(
                                label = "Sinking Fund",
                                value = splitSinkingText,
                                onValueChange = {
                                    validationError = null
                                    splitSinkingText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SplitBucketField(
                                label = "Next Month",
                                value = splitNextMonthText,
                                onValueChange = {
                                    validationError = null
                                    splitNextMonthText = sanitizeIncomeAmountInput(it)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (sinkingCents > 0L) {
                            Text(
                                text = "Split Sinking Fund Target",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObsidianColors.TextSecondary
                            )
                            if (activeSinkingFunds.isEmpty()) {
                                Text(
                                    text = "No active sinking funds yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextMuted
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    activeSinkingFunds.forEach { sf ->
                                        val sfSelected = splitSinkingFundId == sf.id
                                        Surface(
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable(role = Role.RadioButton) {
                                                    splitSinkingFundId = sf.id
                                                    validationError = null
                                                },
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (sfSelected) ObsidianColors.ElectricViolet else ObsidianColors.JadeMuted,
                                            border = BorderStroke(
                                                1.dp,
                                                if (sfSelected) ObsidianColors.ElectricViolet else ObsidianColors.Hairline
                                            )
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = sf.name,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (sfSelected) ObsidianColors.ObsidianCanvas else ObsidianColors.TextPrimary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (remainingCents > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val next = FinanceMath.fromCents(wantsCents + remainingCents)
                                        splitWantsText = formatIncomeEditableDecimal(next)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "Put rest in Wants",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.Warning,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val next = FinanceMath.fromCents(efCents + remainingCents)
                                        splitEmergencyText = formatIncomeEditableDecimal(next)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "Put rest in Emergency",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.EmeraldBright,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedPreset == IncomePreset.SINKING) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Target Sinking Fund",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (activeSinkingFunds.isEmpty()) {
                    Text(
                        text = "No active sinking funds yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextMuted
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        activeSinkingFunds.forEach { sf ->
                            val selected = sinkingFundId == sf.id
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(role = Role.RadioButton) {
                                        sinkingFundId = sf.id
                                        validationError = null
                                    },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) ObsidianColors.ElectricViolet else ObsidianColors.ObsidianCanvas,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ObsidianColors.ElectricViolet else ObsidianColors.Hairline
                                )
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = sf.name,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) ObsidianColors.ObsidianCanvas else ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            validationError?.let { errMsg ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            fun submitIncome(keepOpen: Boolean) {
                val targetCallback = if (keepOpen && onSaveAnother != null) onSaveAnother else onSave
                val parsedAmount = amountText.toDoubleOrNull()
                val totalCents = parsedAmount?.let { FinanceMath.toCents(it) } ?: 0L
                when {
                    parsedAmount == null || parsedAmount <= 0.0 -> {
                        validationError = "Enter an amount greater than 0"
                    }
                    selectedWalletId.isBlank() -> {
                        validationError = "Account wallet is not loaded yet. Please try again."
                    }
                    selectedPreset == IncomePreset.SINKING &&
                        sinkingFundId.isBlank() -> {
                        validationError = "Choose a target sinking fund"
                    }
                    selectedPreset == IncomePreset.SPLIT_50_50 -> {
                        val efCents = totalCents / 2L
                        val wantsCents = totalCents - efCents
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        targetCallback(
                            selectedWalletId,
                            parsedAmount,
                            description.trim(),
                            dateStr,
                            FinanceMath.INCOME_ALLOC_SPLIT,
                            null,
                            IncomeAllocationSplits(
                                wants = FinanceMath.fromCents(wantsCents),
                                emergency = FinanceMath.fromCents(efCents)
                            )
                        )
                        if (keepOpen) {
                            amountText = ""
                            description = ""
                            validationError = null
                        }
                    }
                    selectedPreset == IncomePreset.CUSTOM_SPLIT -> {
                        val wantsCents = max(0L, FinanceMath.toCents(splitWantsText.toDoubleOrNull() ?: 0.0))
                        val groceryCents = max(0L, FinanceMath.toCents(splitGroceryText.toDoubleOrNull() ?: 0.0))
                        val utilitiesCents = max(0L, FinanceMath.toCents(splitUtilitiesText.toDoubleOrNull() ?: 0.0))
                        val efCents = max(0L, FinanceMath.toCents(splitEmergencyText.toDoubleOrNull() ?: 0.0))
                        val sinkingCents = max(0L, FinanceMath.toCents(splitSinkingText.toDoubleOrNull() ?: 0.0))
                        val nextMonthCents = max(0L, FinanceMath.toCents(splitNextMonthText.toDoubleOrNull() ?: 0.0))
                        val sumCents = wantsCents + groceryCents + utilitiesCents + efCents + sinkingCents + nextMonthCents
                        when {
                            sumCents <= 0L -> {
                                validationError = "Allocate at least ₱0.01 or choose Decide Later"
                            }
                            sumCents > totalCents -> {
                                validationError = "Split total exceeds income amount"
                            }
                            sinkingCents > 0L && splitSinkingFundId.isBlank() -> {
                                validationError = "Choose a target sinking fund for the Sinking split"
                            }
                            else -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                targetCallback(
                                    selectedWalletId,
                                    parsedAmount,
                                    description.trim(),
                                    dateStr,
                                    FinanceMath.INCOME_ALLOC_SPLIT,
                                    null,
                                    IncomeAllocationSplits(
                                        wants = FinanceMath.fromCents(wantsCents),
                                        grocery = FinanceMath.fromCents(groceryCents),
                                        utilities = FinanceMath.fromCents(utilitiesCents),
                                        emergency = FinanceMath.fromCents(efCents),
                                        sinking = FinanceMath.fromCents(sinkingCents),
                                        sinkingFundId = if (sinkingCents > 0L) splitSinkingFundId.takeIf { it.isNotBlank() } else null,
                                        nextMonth = FinanceMath.fromCents(nextMonthCents)
                                    )
                                )
                                if (keepOpen) {
                                    amountText = ""
                                    description = ""
                                    splitWantsText = ""
                                    splitGroceryText = ""
                                    splitUtilitiesText = ""
                                    splitEmergencyText = ""
                                    splitSinkingText = ""
                                    splitNextMonthText = ""
                                    validationError = null
                                }
                            }
                        }
                    }
                    else -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        targetCallback(
                            selectedWalletId,
                            parsedAmount,
                            description.trim(),
                            dateStr,
                            selectedPreset.allocKey,
                            sinkingFundId.takeIf {
                                selectedPreset == IncomePreset.SINKING && it.isNotBlank()
                            },
                            null
                        )
                        if (keepOpen) {
                            amountText = ""
                            description = ""
                            validationError = null
                        }
                    }
                }
            }

            if (!isEditing && onSaveAnother != null) {
                OutlinedButton(
                    onClick = { submitIncome(keepOpen = true) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.EmeraldBright),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(
                        text = "Save & Add Another",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ObsidianColors.TextSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = "Cancel",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                EmeraldPrimaryButton(
                    text = if (isEditing) "Save Changes" else "Save Income",
                    onClick = { submitIncome(keepOpen = false) },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    }

    if (showCalculator) {
        InlineCalculatorDialog(
            initialExpression = amountText,
            onApply = { result ->
                validationError = null
                amountText = formatIncomeEditableDecimal(result)
            },
            onDismiss = { showCalculator = false }
        )
    }

    if (showDatePicker) {
        val initialMillis = remember(dateStr) {
            (FinanceMath.parseLocalDate(dateStr) ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            dateStr = picked.format(FinanceMath.ISO_DATE)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        ) {
            DatePicker(
                state = datePickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = ObsidianColors.JadeElevated,
                    titleContentColor = ObsidianColors.TextPrimary,
                    headlineContentColor = ObsidianColors.TextPrimary,
                    weekdayContentColor = ObsidianColors.TextSecondary,
                    subheadContentColor = ObsidianColors.TextSecondary,
                    dayContentColor = ObsidianColors.TextPrimary,
                    selectedDayContainerColor = ObsidianColors.EmeraldPrimary,
                    selectedDayContentColor = ObsidianColors.TextOnAccent,
                    todayDateBorderColor = ObsidianColors.EmeraldPrimary,
                    todayContentColor = ObsidianColors.EmeraldBright
                )
            )
        }
    }
}

@Composable
private fun SplitBucketField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text("0") },
        prefix = { Text("₱", style = MonoStyle.copy(fontSize = 13.sp), color = ObsidianColors.TextSecondary) },
        singleLine = true,
        textStyle = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ObsidianColors.TextPrimary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ObsidianColors.EmeraldPrimary,
            unfocusedBorderColor = ObsidianColors.Hairline,
            focusedLabelColor = ObsidianColors.EmeraldPrimary,
            unfocusedLabelColor = ObsidianColors.TextSecondary,
            cursorColor = ObsidianColors.EmeraldPrimary
        ),
        modifier = modifier
    )
}
