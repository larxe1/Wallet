package com.moneytracker.app.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.domain.SmartCategoryEngine
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private fun formatEditableDecimal(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

private fun sanitizeAmountInput(raw: String): String {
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
fun ExpenseFormSheet(
    editingExpense: Expense? = null,
    wallets: List<Wallet>,
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    variableBillRules: List<RecurringTransaction> = emptyList(),
    sinkingFunds: List<SinkingFund> = emptyList(),
    utilitiesBudgetActive: Boolean = false,
    keywordStats: List<CategoryKeywordStat> = emptyList(),
    usageSummaries: List<CategoryUsageSummary> = emptyList(),
    autoSortCategories: Boolean = true,
    defaultDate: String? = null,
    onDismiss: () -> Unit,
    onSave: (
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String,
        expenseDate: String,
        installmentMonths: Int,
        expenseClass: String,
        variableBillId: String?,
        useEmergencyFund: Boolean,
        sinkingFundId: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = editingExpense != null

    var amountText by remember(editingExpense?.id) {
        mutableStateOf(
            editingExpense?.amount?.let { formatEditableDecimal(it) }.orEmpty()
        )
    }
    var description by remember(editingExpense?.id) {
        mutableStateOf(editingExpense?.description.orEmpty())
    }
    var categoryManuallyPicked by remember(editingExpense?.id) {
        mutableStateOf(isEditing)
    }
    val smartCategoryResult = remember(
        categories,
        description,
        usageSummaries,
        keywordStats,
        autoSortCategories
    ) {
        SmartCategoryEngine.rankCategories(
            categories = categories,
            description = description,
            usageSummaries = usageSummaries,
            keywordStats = keywordStats,
            autoSortEnabled = autoSortCategories
        )
    }
    val orderedCategories = smartCategoryResult.orderedCategories
    var selectedWalletId by remember(editingExpense?.id, wallets) {
        mutableStateOf(
            editingExpense?.walletId
                ?: FinanceMath.primaryWallet(wallets)?.id.orEmpty()
        )
    }
    var selectedCategoryId by remember(editingExpense?.id) {
        mutableStateOf(
            editingExpense?.categoryId ?: orderedCategories.firstOrNull()?.id
        )
    }
    var selectedPaymentMethodId by remember(editingExpense?.id) {
        mutableStateOf(
            editingExpense?.paymentMethodId ?: paymentMethods.firstOrNull()?.id
        )
    }
    val isLinkedRecurring = FinanceMath.isLinkedRecurringExpense(editingExpense)
    val availableSinkingFunds = remember(sinkingFunds, editingExpense?.sinkingFundId) {
        sinkingFunds.filter { it.isActive || it.id == editingExpense?.sinkingFundId }
    }
    var useEmergencyFund by remember(editingExpense?.id) {
        mutableStateOf(editingExpense?.useEmergencyFund == true)
    }
    var useSinkingFund by remember(editingExpense?.id) {
        mutableStateOf(
            editingExpense?.useEmergencyFund != true &&
                !editingExpense?.sinkingFundId.isNullOrBlank()
        )
    }
    var selectedSinkingFundId by remember(editingExpense?.id, availableSinkingFunds) {
        mutableStateOf(
            editingExpense?.sinkingFundId?.takeIf { it.isNotBlank() }
                ?: availableSinkingFunds.firstOrNull()?.id
        )
    }
    var userOverrodeVariableBill by remember(editingExpense?.id) {
        mutableStateOf(isEditing)
    }
    var selectedVariableBillId by remember(editingExpense?.id) {
        mutableStateOf(
            if (editingExpense != null) {
                editingExpense.variableBillId
            } else {
                FinanceMath.resolveUniqueVariableBillForCategory(
                    editingExpense?.categoryId ?: categories.firstOrNull()?.id,
                    variableBillRules
                )?.id
            }
        )
    }
    val selectedVariableBill = remember(selectedVariableBillId, variableBillRules) {
        selectedVariableBillId?.let { billId -> variableBillRules.find { it.id == billId } }
    }
    val effectiveExpenseClass = remember(
        editingExpense?.id,
        isLinkedRecurring,
        selectedVariableBillId,
        selectedVariableBill,
        useEmergencyFund,
        useSinkingFund,
        categories
    ) {
        when {
            useEmergencyFund || useSinkingFund -> FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
            selectedVariableBill != null -> FinanceMath.resolveRecurringExpenseClass(selectedVariableBill)
            isLinkedRecurring && editingExpense != null -> {
                val initialCatName = editingExpense.categories?.name
                    ?: categories.find { it.id == editingExpense.categoryId }?.name
                editingExpense.expenseClass?.takeIf { it.isNotBlank() }
                    ?: FinanceMath.resolveExpenseClass(null, initialCatName)
            }
            else -> FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        }
    }
    var dateStr by remember(editingExpense?.id, defaultDate) {
        val initial = editingExpense?.expenseDate
            ?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
            ?: defaultDate?.let { FinanceMath.parseLocalDate(it)?.format(FinanceMath.ISO_DATE) }
            ?: LocalDate.now().format(FinanceMath.ISO_DATE)
        mutableStateOf(initial)
    }
    var isInstallment by remember(editingExpense?.id) { mutableStateOf(false) }
    var installmentMonths by remember(editingExpense?.id) { mutableIntStateOf(2) }
    var validationError by remember(editingExpense?.id) { mutableStateOf<String?>(null) }

    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(
        wallets,
        categories,
        paymentMethods,
        variableBillRules,
        smartCategoryResult.suggestedCategoryId,
        smartCategoryResult.orderedCategories,
        categoryManuallyPicked
    ) {
        if (!isEditing && selectedWalletId.isBlank() && wallets.isNotEmpty()) {
            selectedWalletId = FinanceMath.primaryWallet(wallets)?.id.orEmpty()
        }
        if (!isEditing && !categoryManuallyPicked) {
            val targetCatId = smartCategoryResult.suggestedCategoryId
                ?: smartCategoryResult.orderedCategories.firstOrNull()?.id
            if (targetCatId != null && targetCatId != selectedCategoryId) {
                selectedCategoryId = targetCatId
                if (!userOverrodeVariableBill && !useEmergencyFund && !useSinkingFund) {
                    selectedVariableBillId = FinanceMath.resolveUniqueVariableBillForCategory(
                        targetCatId,
                        variableBillRules
                    )?.id
                }
            }
        }
        if (!isEditing && selectedPaymentMethodId == null && paymentMethods.isNotEmpty()) {
            selectedPaymentMethodId = paymentMethods.first().id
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
                    text = if (isEditing) "Edit Expense" else "Add Expense",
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
                border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.35f)),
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
                        color = ObsidianColors.Danger
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { next ->
                            validationError = null
                            amountText = sanitizeAmountInput(next)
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
                placeholder = { Text("What was this for?") },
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

            // Category Selector
            val isAutoSuggested = !isEditing &&
                !categoryManuallyPicked &&
                smartCategoryResult.suggestedCategoryId != null &&
                selectedCategoryId == smartCategoryResult.suggestedCategoryId
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Category",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianColors.TextSecondary
                    )
                    if (isAutoSuggested) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Auto",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianColors.EmeraldBright,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                if (isAutoSuggested && !smartCategoryResult.reason.isNullOrBlank()) {
                    Text(
                        text = smartCategoryResult.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianColors.EmeraldBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (orderedCategories.isEmpty()) {
                Text(
                    text = "No categories available",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextMuted
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(orderedCategories, key = { it.id }) { category ->
                        val selected = category.id == selectedCategoryId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                categoryManuallyPicked = true
                                selectedCategoryId = category.id
                                if (!isEditing && !userOverrodeVariableBill && !useEmergencyFund && !useSinkingFund) {
                                    selectedVariableBillId = FinanceMath.resolveUniqueVariableBillForCategory(
                                        category.id,
                                        variableBillRules
                                    )?.id
                                }
                            },
                            leadingIcon = {
                                CategoryIcon(
                                    categoryName = category.name,
                                    storedIcon = category.icon,
                                    tint = if (selected) ObsidianColors.EmeraldBright else ObsidianColors.TextSecondary,
                                    size = 16.dp
                                )
                            },
                            label = {
                                Text(
                                    text = category.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeMuted,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            // Prominent quick-link chips when 2+ active variable bills share the selected category
            val categoryMatchedVariableBills = remember(selectedCategoryId, variableBillRules) {
                val catId = selectedCategoryId
                if (catId.isNullOrBlank()) {
                    emptyList()
                } else {
                    variableBillRules.filter {
                        it.isActive &&
                            it.type.equals("expense", ignoreCase = true) &&
                            it.isVariableBill &&
                            it.categoryId == catId
                    }
                }
            }
            if (!useEmergencyFund && !useSinkingFund && categoryMatchedVariableBills.size >= 2) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Link to Bill",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.ElectricViolet
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categoryMatchedVariableBills, key = { "quick-vb-${it.id}" }) { rule ->
                        val selected = selectedVariableBillId == rule.id
                        val billLabel = rule.description?.takeIf { it.isNotBlank() }
                            ?: rule.categories?.name
                            ?: "Variable Bill"
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedVariableBillId = rule.id
                                userOverrodeVariableBill = true
                            },
                            label = { Text(billLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        )
                    }
                    item(key = "quick-vb-none") {
                        val isNone = selectedVariableBillId == null
                        FilterChip(
                            selected = isNone,
                            onClick = {
                                selectedVariableBillId = null
                                userOverrodeVariableBill = true
                            },
                            label = { Text("None", maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeMuted,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isNone,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        )
                    }
                }
            }

            // Paid from Emergency Fund toggle (works with ANY category)
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (useEmergencyFund) ObsidianColors.SkyBlue.copy(alpha = 0.12f) else ObsidianColors.JadeMuted,
                border = BorderStroke(
                    1.dp,
                    if (useEmergencyFund) ObsidianColors.SkyBlue.copy(alpha = 0.45f) else ObsidianColors.Hairline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (useEmergencyFund) ObsidianColors.SkyBlue else ObsidianColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Paid from Emergency Fund",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = useEmergencyFund,
                        onCheckedChange = { enabled ->
                            useEmergencyFund = enabled
                            if (enabled) {
                                useSinkingFund = false
                                selectedVariableBillId = null
                                userOverrodeVariableBill = true
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.TextOnAccent,
                            checkedTrackColor = ObsidianColors.SkyBlue,
                            uncheckedThumbColor = ObsidianColors.TextSecondary,
                            uncheckedTrackColor = ObsidianColors.JadeSurface
                        )
                    )
                }
            }

            // Paid from Sinking Fund toggle + fund picker chips
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (useSinkingFund) ObsidianColors.ElectricViolet.copy(alpha = 0.12f) else ObsidianColors.JadeMuted,
                border = BorderStroke(
                    1.dp,
                    if (useSinkingFund) ObsidianColors.ElectricViolet.copy(alpha = 0.45f) else ObsidianColors.Hairline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Savings,
                                contentDescription = null,
                                tint = if (useSinkingFund) ObsidianColors.ElectricViolet else ObsidianColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Paid from Sinking Fund",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = useSinkingFund,
                            enabled = availableSinkingFunds.isNotEmpty() || useSinkingFund,
                            onCheckedChange = { enabled ->
                                validationError = null
                                useSinkingFund = enabled
                                if (enabled) {
                                    useEmergencyFund = false
                                    selectedVariableBillId = null
                                    userOverrodeVariableBill = true
                                    if (selectedSinkingFundId.isNullOrBlank()) {
                                        selectedSinkingFundId = availableSinkingFunds.firstOrNull()?.id
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianColors.TextOnAccent,
                                checkedTrackColor = ObsidianColors.ElectricViolet,
                                uncheckedThumbColor = ObsidianColors.TextSecondary,
                                uncheckedTrackColor = ObsidianColors.JadeSurface
                            )
                        )
                    }
                    if (availableSinkingFunds.isEmpty() && !useSinkingFund) {
                        Text(
                            text = "Add an active sinking fund in Budget to tag expenses against it.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    AnimatedVisibility(visible = useSinkingFund && availableSinkingFunds.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 4.dp)
                        ) {
                            items(availableSinkingFunds, key = { "sf-pick-${it.id}" }) { fund ->
                                val selected = selectedSinkingFundId == fund.id
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedSinkingFundId = fund.id
                                        validationError = null
                                    },
                                    label = {
                                        Text(
                                            text = fund.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianColors.JadeSurface,
                                        labelColor = ObsidianColors.TextSecondary,
                                        selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.24f),
                                        selectedLabelColor = ObsidianColors.TextPrimary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = ObsidianColors.Hairline,
                                        selectedBorderColor = ObsidianColors.ElectricViolet
                                    ),
                                    modifier = Modifier.heightIn(min = 42.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Live 1-line bucket routing hint
            val selectedCategory = remember(selectedCategoryId, categories) {
                categories.find { it.id == selectedCategoryId }
            }
            val selectedSinkingFund = remember(selectedSinkingFundId, availableSinkingFunds) {
                availableSinkingFunds.find { it.id == selectedSinkingFundId }
            }
            val (routingHintText, routingHintColor) = remember(
                useEmergencyFund,
                useSinkingFund,
                selectedSinkingFund,
                selectedVariableBill,
                selectedCategory,
                isLinkedRecurring,
                effectiveExpenseClass,
                utilitiesBudgetActive
            ) {
                when {
                    useEmergencyFund ->
                        "Deducts from your Emergency Fund (won't affect Wants or Grocery)" to ObsidianColors.SkyBlue
                    useSinkingFund -> {
                        val fundName = selectedSinkingFund?.name ?: "Sinking Fund"
                        "Deducts from Sinking Fund: $fundName (won't affect Wants or Grocery)" to ObsidianColors.ElectricViolet
                    }
                    selectedVariableBill != null -> {
                        val billName = selectedVariableBill.description?.takeIf { it.isNotBlank() }
                            ?: selectedVariableBill.categories?.name
                            ?: "Variable Bill"
                        "Counts toward Variable Bill: $billName" to ObsidianColors.ElectricViolet
                    }
                    FinanceMath.isGroceryCategory(selectedCategory?.name) ->
                        "Counts toward your Grocery Budget" to ObsidianColors.EmeraldBright
                    utilitiesBudgetActive && FinanceMath.isUtilitiesCategory(selectedCategory?.name) ->
                        "Counts toward your Utilities / Bills Budget" to ObsidianColors.EmeraldBright
                    isLinkedRecurring && effectiveExpenseClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL ->
                        "Counts toward Essential Commitments (Recurring)" to ObsidianColors.EmeraldBright
                    else ->
                        "Counts toward Wants Allowance" to ObsidianColors.Warning
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = routingHintText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = routingHintColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (isLinkedRecurring && editingExpense != null) {
                Spacer(modifier = Modifier.height(14.dp))
                val originLabel = if (!selectedVariableBillId.isNullOrBlank() || !editingExpense.variableBillId.isNullOrBlank()) {
                    "Variable Bill"
                } else {
                    "Recurring"
                }
                val isEssential = effectiveExpenseClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL
                val classLabel = if (isEssential) "Essential" else "Non-Essential"
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isEssential) {
                        ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f)
                    } else {
                        ObsidianColors.Warning.copy(alpha = 0.14f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isEssential) {
                            ObsidianColors.EmeraldPrimary.copy(alpha = 0.35f)
                        } else {
                            ObsidianColors.Warning.copy(alpha = 0.35f)
                        }
                    )
                ) {
                    Text(
                        text = "$originLabel • $classLabel",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isEssential) ObsidianColors.EmeraldBright else ObsidianColors.Warning,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Optional Variable Bill Attribution
            if (variableBillRules.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Counts toward Variable Bill",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "vb-none") {
                        val isNone = selectedVariableBillId == null
                        FilterChip(
                            selected = isNone,
                            onClick = {
                                selectedVariableBillId = null
                                userOverrodeVariableBill = true
                            },
                            label = { Text("None", maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeMuted,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isNone,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    items(variableBillRules, key = { it.id }) { rule ->
                        val selected = selectedVariableBillId == rule.id
                        val billLabel = rule.description?.takeIf { it.isNotBlank() }
                            ?: rule.categories?.name
                            ?: "Variable Bill"
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedVariableBillId = rule.id
                                userOverrodeVariableBill = true
                                useEmergencyFund = false
                                useSinkingFund = false
                                if (!rule.categoryId.isNullOrBlank()) {
                                    selectedCategoryId = rule.categoryId
                                }
                            },
                            label = {
                                Text(
                                    text = "$billLabel (${FinanceMath.formatPhpCurrency(rule.amount, compact = true)})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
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
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Payment Method Selector
            Text(
                text = "Payment Method",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (paymentMethods.isEmpty()) {
                Text(
                    text = "No payment methods available",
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
                            label = {
                                Text(
                                    text = pm.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeMuted,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.18f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.ElectricViolet
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            // Installment Plan (only when creating a new expense)
            if (!isEditing) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianColors.JadeMuted,
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    tint = ObsidianColors.ElectricViolet,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Installment plan",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isInstallment,
                                onCheckedChange = { isInstallment = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianColors.TextOnAccent,
                                    checkedTrackColor = ObsidianColors.EmeraldPrimary,
                                    uncheckedThumbColor = ObsidianColors.TextSecondary,
                                    uncheckedTrackColor = ObsidianColors.JadeSurface
                                )
                            )
                        }

                        AnimatedVisibility(visible = isInstallment) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Months (2–60)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ObsidianColors.TextSecondary
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                if (installmentMonths > 2) installmentMonths--
                                            },
                                            enabled = installmentMonths > 2,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, ObsidianColors.Hairline),
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Remove,
                                                contentDescription = "Decrease months",
                                                tint = if (installmentMonths > 2) {
                                                    ObsidianColors.TextPrimary
                                                } else {
                                                    ObsidianColors.TextMuted
                                                }
                                            )
                                        }

                                        Text(
                                            text = "$installmentMonths mo",
                                            style = MonoStyle.copy(
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = ObsidianColors.EmeraldBright,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )

                                        OutlinedButton(
                                            onClick = {
                                                if (installmentMonths < 60) installmentMonths++
                                            },
                                            enabled = installmentMonths < 60,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, ObsidianColors.Hairline),
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Increase months",
                                                tint = if (installmentMonths < 60) {
                                                    ObsidianColors.TextPrimary
                                                } else {
                                                    ObsidianColors.TextMuted
                                                }
                                            )
                                        }
                                    }
                                }
                                val previewAmount = amountText.toDoubleOrNull()
                                val previewText = if (previewAmount != null && previewAmount > 0.0) {
                                    "Creates $installmentMonths grouped monthly charges of ${FinanceMath.formatPhpCurrency(previewAmount)} starting $dateStr"
                                } else {
                                    "Creates $installmentMonths grouped monthly charges starting $dateStr"
                                }
                                Text(
                                    text = previewText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.ElectricViolet
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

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
                    text = if (isEditing) "Save Changes" else "Save Expense",
                    onClick = {
                        val parsedAmount = amountText.toDoubleOrNull()
                        when {
                            parsedAmount == null || parsedAmount <= 0.0 -> {
                                validationError = "Enter an amount greater than 0"
                            }
                            selectedWalletId.isBlank() -> {
                                validationError = "Account wallet is not loaded yet. Please try again."
                            }
                            useSinkingFund && selectedSinkingFundId.isNullOrBlank() -> {
                                validationError = "Select a sinking fund"
                            }
                            else -> {
                                val months = if (!isEditing && isInstallment) {
                                    installmentMonths.coerceIn(2, 60)
                                } else {
                                    1
                                }
                                val resolvedSinkingFundId = if (!useEmergencyFund && useSinkingFund) {
                                    selectedSinkingFundId
                                } else {
                                    null
                                }
                                onSave(
                                    selectedWalletId,
                                    selectedCategoryId,
                                    selectedPaymentMethodId,
                                    parsedAmount,
                                    description.trim(),
                                    dateStr,
                                    months,
                                    effectiveExpenseClass,
                                    if (useEmergencyFund || resolvedSinkingFundId != null) null else selectedVariableBillId,
                                    useEmergencyFund,
                                    resolvedSinkingFundId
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
                amountText = formatEditableDecimal(result)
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
