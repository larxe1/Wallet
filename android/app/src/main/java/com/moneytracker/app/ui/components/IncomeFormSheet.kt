package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomeFormSheet(
    editingIncome: Income? = null,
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
        sinkingFundId: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = editingIncome != null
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
    var dateStr by remember(editingIncome?.id, defaultDate) {
        val initial = editingIncome?.incomeDate
            ?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
            ?: defaultDate?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
            ?: LocalDate.now().format(FinanceMath.ISO_DATE)
        mutableStateOf(initial)
    }
    var budgetAllocation by remember(editingIncome?.id) {
        mutableStateOf(
            editingIncome?.let { FinanceMath.resolveIncomeAllocation(it) }
                ?: FinanceMath.INCOME_ALLOC_EXCLUDE
        )
    }
    var sinkingFundId by remember(editingIncome?.id, activeSinkingFunds) {
        mutableStateOf(
            editingIncome?.sinkingFundId?.takeIf { it.isNotBlank() }
                ?: activeSinkingFunds.firstOrNull()?.id.orEmpty()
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
            Text(
                text = "Date",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.TextSecondary
            )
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

            val allocOptions = listOf(
                FinanceMath.INCOME_ALLOC_EXCLUDE to "Cash Only",
                FinanceMath.INCOME_ALLOC_BUDGET to "Monthly Budget",
                FinanceMath.INCOME_ALLOC_WANTS to "Wants",
                FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency Fund",
                FinanceMath.INCOME_ALLOC_SINKING to "Sinking Fund"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allocOptions.forEach { (key, label) ->
                    val selected = budgetAllocation == key
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.RadioButton) {
                                budgetAllocation = key
                                validationError = null
                                if (key == FinanceMath.INCOME_ALLOC_SINKING && sinkingFundId.isBlank()) {
                                    sinkingFundId = activeSinkingFunds.firstOrNull()?.id.orEmpty()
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
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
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

            if (budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING) {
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
                    onClick = {
                        val parsedAmount = amountText.toDoubleOrNull()
                        when {
                            parsedAmount == null || parsedAmount <= 0.0 -> {
                                validationError = "Enter an amount greater than 0"
                            }
                            selectedWalletId.isBlank() -> {
                                validationError = "Account wallet is not loaded yet. Please try again."
                            }
                            budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING &&
                                activeSinkingFunds.isNotEmpty() &&
                                sinkingFundId.isBlank() -> {
                                validationError = "Choose a target sinking fund"
                            }
                            else -> {
                                onSave(
                                    selectedWalletId,
                                    parsedAmount,
                                    description.trim(),
                                    dateStr,
                                    budgetAllocation,
                                    sinkingFundId.takeIf {
                                        budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING && it.isNotBlank()
                                    }
                                )
                            }
                        }
                    },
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
