package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private fun formatRecurringEditableDecimal(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

private fun sanitizeRecurringAmountInput(raw: String): String {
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

private val RECURRING_INCOME_ALLOCATIONS = listOf(
    FinanceMath.INCOME_ALLOC_BUDGET to "Monthly Budget",
    FinanceMath.INCOME_ALLOC_WANTS to "Wants",
    FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency",
    FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
    FinanceMath.INCOME_ALLOC_UTILITIES to "Utilities",
    FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
    FinanceMath.INCOME_ALLOC_EXCLUDE to "Decide Later"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MarkRecurringPaidSheet(
    rule: RecurringTransaction,
    occurrenceDate: String? = null,
    paymentMethods: List<PaymentMethod> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (
        paidDate: String,
        amount: Double,
        paymentMethodId: String?,
        occurrenceDate: String,
        budgetAllocation: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isIncome = rule.type.equals("income", ignoreCase = true)
    val today = remember { LocalDate.now() }

    val scheduledDueYmd = remember(rule, occurrenceDate, today) {
        occurrenceDate?.trim()?.takeIf { it.isNotEmpty() }
            ?: FinanceMath.computeNextRecurringDate(rule, today)?.format(FinanceMath.ISO_DATE)
            ?: today.format(FinanceMath.ISO_DATE)
    }
    val nextDeadlineYmd = remember(rule, scheduledDueYmd) {
        FinanceMath.computeNextScheduledAfter(rule, scheduledDueYmd)
    }

    val scheduledDueFormatted = remember(scheduledDueYmd) {
        FinanceMath.formatDateDisplay(scheduledDueYmd, "MMM d, yyyy").ifBlank { scheduledDueYmd }
    }
    val nextDeadlineFormatted = remember(nextDeadlineYmd) {
        nextDeadlineYmd?.let {
            FinanceMath.formatDateDisplay(it, "MMM d, yyyy").ifBlank { it }
        } ?: "None (final occurrence)"
    }

    var paidDate by remember(rule.id, scheduledDueYmd) {
        mutableStateOf(today.format(FinanceMath.ISO_DATE))
    }
    var amountText by remember(rule.id) {
        mutableStateOf(formatRecurringEditableDecimal(rule.amount))
    }
    var selectedPaymentMethodId by remember(rule.id, paymentMethods) {
        mutableStateOf(rule.paymentMethodId ?: paymentMethods.firstOrNull()?.id)
    }
    var selectedAllocation by remember(rule.id) {
        mutableStateOf(FinanceMath.INCOME_ALLOC_BUDGET)
    }
    var validationError by remember(rule.id) { mutableStateOf<String?>(null) }

    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    val ruleLabel = rule.description?.takeIf { it.isNotBlank() }
        ?: rule.categories?.name
        ?: if (isIncome) "Recurring Income" else "Recurring Bill"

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isIncome) "Mark Recurring Received" else "Mark Recurring Paid",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = ruleLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Deadline anchor banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianColors.ElectricViolet.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EventAvailable,
                        contentDescription = null,
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Paying for deadline: $scheduledDueFormatted • Next deadline stays: $nextDeadlineFormatted",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ObsidianColors.TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Amount input + calculator
            val accent = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianColors.ObsidianCanvas,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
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
                        color = accent
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { next ->
                            validationError = null
                            amountText = sanitizeRecurringAmountInput(next)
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
                            color = ObsidianColors.TextPrimary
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
                    IconButton(onClick = { showCalculator = true }, modifier = Modifier.size(48.dp)) {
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

            // Paid Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isIncome) "Received Date" else "Paid Date",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                QuickDatePills(
                    selectedDateStr = paidDate,
                    onSelectDate = { paidDate = it }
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
                            text = FinanceMath.formatDateDisplay(paidDate, "MMM dd, yyyy").ifBlank { paidDate },
                            style = MonoStyle.copy(fontSize = 15.sp),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (!isIncome) {
                Text(
                    text = "Payment Method",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (paymentMethods.isEmpty()) {
                    Text(
                        text = "Default payment method",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextMuted
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(paymentMethods, key = { it.id }) { pm ->
                            val selected = pm.id == selectedPaymentMethodId
                            FilterChip(
                                selected = selected,
                                onClick = { selectedPaymentMethodId = pm.id },
                                label = { Text(pm.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeMuted,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.TextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ObsidianColors.Hairline,
                                    selectedBorderColor = ObsidianColors.ElectricViolet
                                ),
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Budget Allocation",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RECURRING_INCOME_ALLOCATIONS.forEach { (key, label) ->
                        val selected = selectedAllocation == key
                        FilterChip(
                            selected = selected,
                            onClick = { selectedAllocation = key },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeMuted,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextSecondary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel", maxLines = 1)
                }

                EmeraldPrimaryButton(
                    text = if (isIncome) "Confirm Received" else "Confirm Paid",
                    onClick = {
                        val parsedAmount = amountText.toDoubleOrNull()
                        if (parsedAmount == null || parsedAmount <= 0.0) {
                            validationError = "Enter an amount greater than 0"
                            return@EmeraldPrimaryButton
                        }
                        onConfirm(
                            paidDate,
                            parsedAmount,
                            if (isIncome) null else selectedPaymentMethodId,
                            scheduledDueYmd,
                            if (isIncome) selectedAllocation else FinanceMath.INCOME_ALLOC_BUDGET
                        )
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
                amountText = formatRecurringEditableDecimal(result)
            },
            onDismiss = { showCalculator = false }
        )
    }

    if (showDatePicker) {
        val initialMillis = remember(paidDate) {
            (FinanceMath.parseLocalDate(paidDate) ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            paidDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(FinanceMath.ISO_DATE)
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
            DatePicker(state = pickerState)
        }
    }
}
