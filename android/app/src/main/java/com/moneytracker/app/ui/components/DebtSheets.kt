package com.moneytracker.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.PaymentMethod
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

private fun formatDebtEditableDecimal(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

private fun sanitizeDebtAmountInput(raw: String): String {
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

private val DEBT_INCOME_ALLOCATION_OPTIONS = listOf(
    FinanceMath.INCOME_ALLOC_SPLIT to "50/50 Split",
    FinanceMath.INCOME_ALLOC_WANTS to "Wants",
    FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency",
    FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
    FinanceMath.INCOME_ALLOC_UTILITIES to "Utilities",
    FinanceMath.INCOME_ALLOC_SINKING to "Sinking",
    FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
    FinanceMath.INCOME_ALLOC_BUDGET to "Monthly Budget",
    FinanceMath.INCOME_ALLOC_EXCLUDE to "Decide Later"
)

private enum class DebtPaymentPreset(val label: String, val allocKey: String) {
    SPLIT_50_50("50/50 Split", FinanceMath.INCOME_ALLOC_SPLIT),
    WANTS("Wants", FinanceMath.INCOME_ALLOC_WANTS),
    EMERGENCY("Emergency", FinanceMath.INCOME_ALLOC_EMERGENCY),
    GROCERY("Grocery", FinanceMath.INCOME_ALLOC_GROCERY),
    UTILITIES("Utilities", FinanceMath.INCOME_ALLOC_UTILITIES),
    SINKING("Sinking Fund", FinanceMath.INCOME_ALLOC_SINKING),
    CUSTOM_SPLIT("Custom Split", FinanceMath.INCOME_ALLOC_SPLIT),
    NEXT_MONTH("Next Month", FinanceMath.INCOME_ALLOC_NEXT_MONTH),
    BUDGET("Monthly Budget", FinanceMath.INCOME_ALLOC_BUDGET),
    DECIDE_LATER("Decide Later", FinanceMath.INCOME_ALLOC_EXCLUDE)
}

private fun presetFromAlloc(alloc: String?): DebtPaymentPreset {
    return when (alloc?.trim()?.lowercase(Locale.US)) {
        FinanceMath.INCOME_ALLOC_SPLIT -> DebtPaymentPreset.SPLIT_50_50
        FinanceMath.INCOME_ALLOC_WANTS -> DebtPaymentPreset.WANTS
        FinanceMath.INCOME_ALLOC_EMERGENCY -> DebtPaymentPreset.EMERGENCY
        FinanceMath.INCOME_ALLOC_GROCERY -> DebtPaymentPreset.GROCERY
        FinanceMath.INCOME_ALLOC_UTILITIES -> DebtPaymentPreset.UTILITIES
        FinanceMath.INCOME_ALLOC_SINKING -> DebtPaymentPreset.SINKING
        FinanceMath.INCOME_ALLOC_NEXT_MONTH -> DebtPaymentPreset.NEXT_MONTH
        FinanceMath.INCOME_ALLOC_BUDGET -> DebtPaymentPreset.BUDGET
        else -> DebtPaymentPreset.WANTS
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebtFormSheet(
    editingDebt: Debt? = null,
    onUploadReceipt: ((bytes: ByteArray, mimeType: String, onResult: (String?, String?) -> Unit) -> Unit)? = null,
    onDownloadReceipt: ((path: String, onResult: (ByteArray?, String?) -> Unit) -> Unit)? = null,
    onDeleteReceipt: ((path: String, onDone: ((Boolean) -> Unit)?) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (
        borrowerName: String,
        amount: Double,
        description: String?,
        lentDate: String,
        dueDate: String?,
        defaultTrackAsIncome: Boolean,
        defaultIncomeAllocation: String
    ) -> Unit,
    onSaveWithDetails: ((
        borrowerName: String,
        amount: Double,
        description: String?,
        lentDate: String,
        dueDate: String?,
        defaultTrackAsIncome: Boolean,
        defaultIncomeAllocation: String,
        direction: String,
        receiptPath: String?,
        clearReceiptPath: Boolean
    ) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = editingDebt != null

    var direction by remember(editingDebt?.id) {
        mutableStateOf(FinanceMath.normalizeDebtDirection(editingDebt?.direction))
    }
    val isIOwe = direction == FinanceMath.DEBT_DIRECTION_I_OWE
    var receiptPath by remember(editingDebt?.id) {
        mutableStateOf(editingDebt?.receiptPath)
    }
    var clearReceiptPath by remember(editingDebt?.id) {
        mutableStateOf(false)
    }

    var borrowerName by remember(editingDebt?.id) {
        mutableStateOf(editingDebt?.borrowerName.orEmpty())
    }
    var amountText by remember(editingDebt?.id) {
        mutableStateOf(editingDebt?.amount?.let { formatDebtEditableDecimal(it) }.orEmpty())
    }
    var description by remember(editingDebt?.id) {
        mutableStateOf(editingDebt?.description.orEmpty())
    }
    var lentDate by remember(editingDebt?.id) {
        val initial = editingDebt?.lentDate
            ?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
            ?: LocalDate.now().format(FinanceMath.ISO_DATE)
        mutableStateOf(initial)
    }
    var dueDate by remember(editingDebt?.id) {
        mutableStateOf(
            editingDebt?.dueDate
                ?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
                .orEmpty()
        )
    }
    var trackAsIncome by remember(editingDebt?.id) {
        mutableStateOf(editingDebt?.defaultTrackAsIncome == true)
    }
    var defaultAllocation by remember(editingDebt?.id) {
        val existing = editingDebt?.defaultIncomeAllocation?.takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
        mutableStateOf(existing ?: FinanceMath.INCOME_ALLOC_EXCLUDE)
    }
    var validationError by remember(editingDebt?.id) { mutableStateOf<String?>(null) }

    var showCalculator by remember { mutableStateOf(false) }
    var pickingDateFor by remember { mutableStateOf<String?>(null) } // "lent" | "due"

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
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isEditing && isIOwe -> "Edit Debt (I Owe)"
                        isEditing -> "Edit IOU (Owed to Me)"
                        isIOwe -> "Record Money Borrowed"
                        else -> "Record Money Lent (IOU)"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            ObsidianSegmentedPill(
                options = listOf(
                    FinanceMath.DEBT_DIRECTION_OWED_TO_ME to "Owed to Me",
                    FinanceMath.DEBT_DIRECTION_I_OWE to "I Owe"
                ),
                selected = direction,
                onSelect = { next ->
                    direction = next
                    if (next == FinanceMath.DEBT_DIRECTION_I_OWE) {
                        trackAsIncome = false
                        defaultAllocation = FinanceMath.INCOME_ALLOC_EXCLUDE
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Amount Box
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianColors.ObsidianCanvas,
                border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.4f)),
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
                        color = ObsidianColors.Warning
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { next ->
                            validationError = null
                            amountText = sanitizeDebtAmountInput(next)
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

            OutlinedTextField(
                value = borrowerName,
                onValueChange = {
                    validationError = null
                    borrowerName = it
                },
                label = { Text(if (isIOwe) "Who do you owe?" else "Who owes you?") },
                placeholder = { Text("e.g., Alex, Mom, Office") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Note (optional)") },
                placeholder = { Text("What was this for?") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Lent Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isIOwe) "Borrowed Date" else "Lent Date",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                QuickDatePills(
                    selectedDateStr = lentDate,
                    onSelectDate = { lentDate = it }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            DebtDateRow(
                dateStr = lentDate,
                placeholder = "Select date",
                onClick = { pickingDateFor = "lent" }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Optional Due Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Due Date (Optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                if (dueDate.isNotBlank()) {
                    TextButton(onClick = { dueDate = "" }) {
                        Text("Clear", color = ObsidianColors.Danger)
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            DebtDateRow(
                dateStr = dueDate,
                placeholder = "No due date",
                onClick = { pickingDateFor = "due" }
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (!isIOwe) {
            Text(
                text = "When repaid, how should it count?",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SettlementChoicePill(
                    title = "Don't track",
                    subtitle = "IOU only",
                    selected = !trackAsIncome,
                    accent = ObsidianColors.TextPrimary,
                    onClick = {
                        trackAsIncome = false
                        defaultAllocation = FinanceMath.INCOME_ALLOC_EXCLUDE
                    },
                    modifier = Modifier.weight(1f)
                )
                SettlementChoicePill(
                    title = "Count as Income",
                    subtitle = "Adds to ledger",
                    selected = trackAsIncome,
                    accent = ObsidianColors.EmeraldPrimary,
                    onClick = {
                        trackAsIncome = true
                        if (defaultAllocation == FinanceMath.INCOME_ALLOC_EXCLUDE) {
                            defaultAllocation = FinanceMath.INCOME_ALLOC_WANTS
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedVisibility(visible = trackAsIncome) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Text(
                        text = "Default Income Allocation",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DEBT_INCOME_ALLOCATION_OPTIONS.forEach { (key, label) ->
                            val selected = defaultAllocation == key
                            FilterChip(
                                selected = selected,
                                onClick = { defaultAllocation = key },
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
                                modifier = Modifier.heightIn(min = 40.dp)
                            )
                        }
                    }
                }
            }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.JadeMuted,
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "You can optionally log repayments as Expenses when recording a payment.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            if (onUploadReceipt != null || onDownloadReceipt != null || !receiptPath.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                ReceiptAttachmentSection(
                    receiptPath = receiptPath,
                    onUploadReceipt = onUploadReceipt,
                    onDownloadReceipt = onDownloadReceipt,
                    onDeleteReceipt = onDeleteReceipt,
                    onPathChanged = { newPath, cleared ->
                        receiptPath = newPath
                        clearReceiptPath = cleared
                    }
                )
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
                    text = if (isEditing) "Save Changes" else "Save IOU",
                    onClick = {
                        val parsedAmount = amountText.toDoubleOrNull()
                        val cleanBorrower = borrowerName.trim()
                        when {
                            parsedAmount == null || parsedAmount <= 0.0 -> {
                                validationError = "Enter an amount greater than 0"
                            }
                            cleanBorrower.isEmpty() -> {
                                validationError = if (isIOwe) "Enter who you owe" else "Enter who owes you"
                            }
                            else -> {
                                val effectiveTrack = if (isIOwe) false else trackAsIncome
                                val effectiveAlloc = if (effectiveTrack) defaultAllocation else FinanceMath.INCOME_ALLOC_EXCLUDE
                                if (onSaveWithDetails != null) {
                                    onSaveWithDetails(
                                        cleanBorrower,
                                        parsedAmount,
                                        description.trim().takeIf { it.isNotEmpty() },
                                        lentDate,
                                        dueDate.takeIf { it.isNotBlank() },
                                        effectiveTrack,
                                        effectiveAlloc,
                                        direction,
                                        receiptPath,
                                        clearReceiptPath
                                    )
                                } else {
                                    onSave(
                                        cleanBorrower,
                                        parsedAmount,
                                        description.trim().takeIf { it.isNotEmpty() },
                                        lentDate,
                                        dueDate.takeIf { it.isNotBlank() },
                                        effectiveTrack,
                                        effectiveAlloc
                                    )
                                }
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
                amountText = formatDebtEditableDecimal(result)
            },
            onDismiss = { showCalculator = false }
        )
    }

    pickingDateFor?.let { target ->
        val seedStr = if (target == "due") dueDate else lentDate
        val initialMillis = remember(seedStr) {
            (FinanceMath.parseLocalDate(seedStr) ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { pickingDateFor = null },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(FinanceMath.ISO_DATE)
                            if (target == "due") dueDate = picked else lentDate = picked
                        }
                        pickingDateFor = null
                    }
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingDateFor = null }) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebtPaymentSheet(
    debt: Debt,
    wallets: List<Wallet>,
    sinkingFunds: List<SinkingFund>,
    categories: List<Category> = emptyList(),
    paymentMethods: List<PaymentMethod> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (
        amount: Double,
        paidDate: String,
        trackAsIncome: Boolean,
        incomeAllocation: String?,
        walletId: String?,
        sinkingFundId: String?,
        allocationSplits: IncomeAllocationSplits?,
        note: String?
    ) -> Unit,
    onSaveWithExpense: ((
        amount: Double,
        paidDate: String,
        trackAsIncome: Boolean,
        incomeAllocation: String?,
        walletId: String?,
        sinkingFundId: String?,
        allocationSplits: IncomeAllocationSplits?,
        note: String?,
        trackAsExpense: Boolean,
        categoryId: String?,
        paymentMethodId: String?,
        expenseClass: String
    ) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeSinkingFunds = remember(sinkingFunds) { sinkingFunds.filter { it.isActive } }
    val isIOwe = FinanceMath.normalizeDebtDirection(debt.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
    var trackAsExpense by remember(debt.id) { mutableStateOf(false) }
    var expenseCategoryId by remember(debt.id, categories) { mutableStateOf(categories.firstOrNull()?.id) }
    var expensePaymentMethodId by remember(debt.id, paymentMethods) { mutableStateOf(paymentMethods.firstOrNull()?.id) }
    var expenseClass by remember(debt.id) { mutableStateOf(FinanceMath.EXPENSE_CLASS_ESSENTIAL) }

    var amountText by remember(debt.id) {
        val defaultAmt = if (debt.remainingAmount > 0.0) debt.remainingAmount else debt.amount
        mutableStateOf(formatDebtEditableDecimal(defaultAmt))
    }
    var paidDate by remember(debt.id) {
        mutableStateOf(LocalDate.now().format(FinanceMath.ISO_DATE))
    }
    var note by remember(debt.id) { mutableStateOf("") }
    var trackAsIncome by remember(debt.id) { mutableStateOf(debt.defaultTrackAsIncome) }
    var selectedPreset by remember(debt.id) {
        mutableStateOf(presetFromAlloc(debt.defaultIncomeAllocation))
    }
    var selectedWalletId by remember(debt.id, wallets) {
        mutableStateOf(FinanceMath.primaryWallet(wallets)?.id.orEmpty())
    }
    var selectedSinkingFundId by remember(debt.id, activeSinkingFunds) {
        mutableStateOf(activeSinkingFunds.firstOrNull()?.id.orEmpty())
    }

    var splitWantsText by remember(debt.id) { mutableStateOf("") }
    var splitGroceryText by remember(debt.id) { mutableStateOf("") }
    var splitUtilitiesText by remember(debt.id) { mutableStateOf("") }
    var splitEmergencyText by remember(debt.id) { mutableStateOf("") }
    var splitSinkingText by remember(debt.id) { mutableStateOf("") }
    var splitNextMonthText by remember(debt.id) { mutableStateOf("") }
    var splitSinkingFundId by remember(debt.id, activeSinkingFunds) {
        mutableStateOf(activeSinkingFunds.firstOrNull()?.id.orEmpty())
    }

    var validationError by remember(debt.id) { mutableStateOf<String?>(null) }
    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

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
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Record Payment",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${debt.borrowerName} • ${FinanceMath.formatPhpCurrency(debt.remainingAmount)} remaining",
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

            Spacer(modifier = Modifier.height(12.dp))

            // Amount input + calculator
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
                            amountText = sanitizeDebtAmountInput(next)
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

            if (debt.remainingAmount > 0.0) {
                val parsed = amountText.toDoubleOrNull()
                if (parsed == null || abs(parsed - debt.remainingAmount) > 0.01) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { amountText = formatDebtEditableDecimal(debt.remainingAmount) },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(
                            text = "Use full balance (${FinanceMath.formatPhpCurrency(debt.remainingAmount)})",
                            color = ObsidianColors.EmeraldBright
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

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Paid Date",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                QuickDatePills(
                    selectedDateStr = paidDate,
                    onSelectDate = { paidDate = it }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            DebtDateRow(
                dateStr = paidDate,
                placeholder = "Select date",
                onClick = { showDatePicker = true }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Payment Note (optional)") },
                placeholder = { Text("e.g., GCash partial payment") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Ledger Tracking",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isIOwe) {
                    SettlementChoicePill(
                        title = "Don't track",
                        subtitle = "No expense entry",
                        selected = !trackAsExpense,
                        accent = ObsidianColors.TextPrimary,
                        onClick = {
                            validationError = null
                            trackAsExpense = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SettlementChoicePill(
                        title = "Log as Expense",
                        subtitle = "Creates expense row",
                        selected = trackAsExpense,
                        accent = ObsidianColors.Danger,
                        onClick = {
                            validationError = null
                            trackAsExpense = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    SettlementChoicePill(
                        title = "Don't track",
                        subtitle = "No income entry",
                        selected = !trackAsIncome,
                        accent = ObsidianColors.TextPrimary,
                        onClick = {
                            validationError = null
                            trackAsIncome = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SettlementChoicePill(
                        title = "Count as Income",
                        subtitle = "Creates income row",
                        selected = trackAsIncome,
                        accent = ObsidianColors.EmeraldPrimary,
                        onClick = {
                            validationError = null
                            trackAsIncome = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            AnimatedVisibility(visible = isIOwe && trackAsExpense) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                        Text(
                            text = "Category",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.TextSecondary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(categories, key = { "dp-cat-${it.id}" }) { cat ->
                                val selected = expenseCategoryId == cat.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { expenseCategoryId = cat.id },
                                    label = { Text(cat.name, maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianColors.JadeMuted,
                                        labelColor = ObsidianColors.TextSecondary,
                                        selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                        selectedLabelColor = ObsidianColors.EmeraldBright
                                    )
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
                            items(paymentMethods, key = { "dp-pm-${it.id}" }) { pm ->
                                val selected = expensePaymentMethodId == pm.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { expensePaymentMethodId = pm.id },
                                    label = { Text(pm.label, maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianColors.JadeMuted,
                                        labelColor = ObsidianColors.TextSecondary,
                                        selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                        selectedLabelColor = ObsidianColors.TextPrimary
                                    )
                                )
                            }
                        }
                    }
                    if (categories.isEmpty() && paymentMethods.isEmpty()) {
                        Text(
                            text = "Logs an expense entry using default category and payment method.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !isIOwe && trackAsIncome) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    if (wallets.size > 1) {
                        Text(
                            text = "Target Wallet",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            wallets.forEach { w ->
                                val selected = selectedWalletId == w.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedWalletId = w.id },
                                    label = { Text(w.name, maxLines = 1) },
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
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Text(
                        text = "Income Allocation",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DebtPaymentPreset.entries.forEach { preset ->
                            val selected = selectedPreset == preset
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    validationError = null
                                    selectedPreset = preset
                                },
                                label = { Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                modifier = Modifier.heightIn(min = 40.dp)
                            )
                        }
                    }

                    if (selectedPreset == DebtPaymentPreset.SINKING) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Target Sinking Fund",
                            style = MaterialTheme.typography.labelMedium,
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
                                    val selected = selectedSinkingFundId == sf.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { selectedSinkingFundId = sf.id },
                                        label = { Text(sf.name, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ObsidianColors.JadeMuted,
                                            labelColor = ObsidianColors.TextSecondary,
                                            selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.22f),
                                            selectedLabelColor = ObsidianColors.TextPrimary
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = ObsidianColors.Hairline,
                                            selectedBorderColor = ObsidianColors.ElectricViolet
                                        )
                                    )
                                }
                            }
                        }
                    }

                    if (selectedPreset == DebtPaymentPreset.CUSTOM_SPLIT) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = splitWantsText,
                                    onValueChange = { splitWantsText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Wants ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = splitEmergencyText,
                                    onValueChange = { splitEmergencyText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Emergency ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = splitGroceryText,
                                    onValueChange = { splitGroceryText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Grocery ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = splitUtilitiesText,
                                    onValueChange = { splitUtilitiesText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Utilities ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = splitSinkingText,
                                    onValueChange = { splitSinkingText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Sinking ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = splitNextMonthText,
                                    onValueChange = { splitNextMonthText = sanitizeDebtAmountInput(it) },
                                    label = { Text("Next Month ₱") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if ((splitSinkingText.toDoubleOrNull() ?: 0.0) > 0.0 && activeSinkingFunds.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    activeSinkingFunds.forEach { sf ->
                                        val selected = splitSinkingFundId == sf.id
                                        FilterChip(
                                            selected = selected,
                                            onClick = { splitSinkingFundId = sf.id },
                                            label = { Text(sf.name, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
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
                    text = "Save Payment",
                    onClick = {
                        val parsedAmount = amountText.toDoubleOrNull()
                        if (parsedAmount == null || parsedAmount <= 0.0) {
                            validationError = "Enter an amount greater than 0"
                            return@EmeraldPrimaryButton
                        }

                        var resolvedSplits: IncomeAllocationSplits? = null
                        var resolvedFundId: String? = null
                        val effectiveTrackAsIncome = !isIOwe && trackAsIncome
                        val effectiveTrackAsExpense = isIOwe && trackAsExpense
                        val resolvedAlloc: String? = if (!effectiveTrackAsIncome) {
                            null
                        } else {
                            when (selectedPreset) {
                                DebtPaymentPreset.SPLIT_50_50 -> {
                                    val totalCents = FinanceMath.toCents(parsedAmount)
                                    val efCents = totalCents / 2L
                                    val wantsCents = totalCents - efCents
                                    resolvedSplits = IncomeAllocationSplits(
                                        wants = FinanceMath.fromCents(wantsCents),
                                        emergency = FinanceMath.fromCents(efCents)
                                    )
                                    FinanceMath.INCOME_ALLOC_SPLIT
                                }
                                DebtPaymentPreset.CUSTOM_SPLIT -> {
                                    val w = splitWantsText.toDoubleOrNull() ?: 0.0
                                    val g = splitGroceryText.toDoubleOrNull() ?: 0.0
                                    val u = splitUtilitiesText.toDoubleOrNull() ?: 0.0
                                    val e = splitEmergencyText.toDoubleOrNull() ?: 0.0
                                    val s = splitSinkingText.toDoubleOrNull() ?: 0.0
                                    val n = splitNextMonthText.toDoubleOrNull() ?: 0.0
                                    val sumCents = FinanceMath.toCents(w) +
                                        FinanceMath.toCents(g) +
                                        FinanceMath.toCents(u) +
                                        FinanceMath.toCents(e) +
                                        FinanceMath.toCents(s) +
                                        FinanceMath.toCents(n)
                                    val targetCents = FinanceMath.toCents(parsedAmount)
                                    if (abs(sumCents - targetCents) > 1L) {
                                        validationError = "Custom splits must equal ${FinanceMath.formatPhpCurrency(parsedAmount)}"
                                        return@EmeraldPrimaryButton
                                    }
                                    if (s > 0.0 && splitSinkingFundId.isBlank()) {
                                        validationError = "Select a sinking fund for the Sinking split"
                                        return@EmeraldPrimaryButton
                                    }
                                    resolvedSplits = IncomeAllocationSplits(
                                        wants = w,
                                        grocery = g,
                                        utilities = u,
                                        emergency = e,
                                        sinking = s,
                                        sinkingFundId = if (s > 0.0) splitSinkingFundId else null,
                                        nextMonth = n
                                    )
                                    FinanceMath.INCOME_ALLOC_SPLIT
                                }
                                DebtPaymentPreset.SINKING -> {
                                    if (selectedSinkingFundId.isBlank()) {
                                        validationError = "Select a sinking fund"
                                        return@EmeraldPrimaryButton
                                    }
                                    resolvedFundId = selectedSinkingFundId
                                    FinanceMath.INCOME_ALLOC_SINKING
                                }
                                else -> selectedPreset.allocKey
                            }
                        }

                        if (onSaveWithExpense != null) {
                            onSaveWithExpense(
                                parsedAmount,
                                paidDate,
                                effectiveTrackAsIncome,
                                resolvedAlloc,
                                if (effectiveTrackAsIncome || effectiveTrackAsExpense) {
                                    selectedWalletId.takeIf { it.isNotBlank() }
                                } else null,
                                resolvedFundId,
                                resolvedSplits,
                                note.trim().takeIf { it.isNotEmpty() },
                                effectiveTrackAsExpense,
                                if (effectiveTrackAsExpense) expenseCategoryId else null,
                                if (effectiveTrackAsExpense) expensePaymentMethodId else null,
                                expenseClass
                            )
                        } else {
                            onSave(
                                parsedAmount,
                                paidDate,
                                effectiveTrackAsIncome,
                                resolvedAlloc,
                                if (effectiveTrackAsIncome) selectedWalletId.takeIf { it.isNotBlank() } else null,
                                resolvedFundId,
                                resolvedSplits,
                                note.trim().takeIf { it.isNotEmpty() }
                            )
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
                amountText = formatDebtEditableDecimal(result)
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

@Composable
private fun DebtDateRow(
    dateStr: String,
    placeholder: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.JadeMuted,
        border = BorderStroke(1.dp, ObsidianColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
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
                    text = if (dateStr.isBlank()) {
                        placeholder
                    } else {
                        FinanceMath.formatDateDisplay(dateStr, "MMM dd, yyyy").ifBlank { dateStr }
                    },
                    style = MonoStyle.copy(fontSize = 15.sp),
                    color = if (dateStr.isBlank()) ObsidianColors.TextMuted else ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (dateStr.isBlank()) "Pick" else "Change",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.EmeraldPrimary
            )
        }
    }
}

@Composable
private fun SettlementChoicePill(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else ObsidianColors.JadeMuted,
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.7f) else ObsidianColors.Hairline
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (selected) accent else ObsidianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
