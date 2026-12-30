package com.moneytracker.app.ui.screens.expenses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.TransactionSortOrder
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.ConfirmDeleteDialog
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.components.EmptyStateCard
import com.moneytracker.app.ui.components.ExpenseFormSheet
import com.moneytracker.app.ui.components.GlobalSearchSheet
import com.moneytracker.app.ui.components.InstallmentsSheet
import com.moneytracker.app.ui.components.KpiStatTile
import com.moneytracker.app.ui.components.MonthSelectorPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.ExpensesViewModel
import java.time.LocalDate

private fun TransactionSortOrder.displayLabel(): String = when (this) {
    TransactionSortOrder.DATE_DESC -> "Newest"
    TransactionSortOrder.DATE_ASC -> "Oldest"
    TransactionSortOrder.AMOUNT_DESC -> "Highest"
    TransactionSortOrder.AMOUNT_ASC -> "Lowest"
}

private fun TransactionSortOrder.menuLabel(): String = when (this) {
    TransactionSortOrder.DATE_DESC -> "Date (Newest First)"
    TransactionSortOrder.DATE_ASC -> "Date (Oldest First)"
    TransactionSortOrder.AMOUNT_DESC -> "Amount (Highest First)"
    TransactionSortOrder.AMOUNT_ASC -> "Amount (Lowest First)"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ExpensesScreen(
    viewModel: ExpensesViewModel,
    onSnackbar: (String) -> Unit,
    onUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit = { msg, _, _ -> onSnackbar(msg) }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    var isFormOpen by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var isDuplicating by remember { mutableStateOf(false) }
    var pendingDeleteExpense by remember { mutableStateOf<Expense?>(null) }
    var loggingTemplateId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.isSavingExpense) {
        if (!uiState.isSavingExpense) {
            loggingTemplateId = null
        }
    }

    var showCategoryFilterSheet by remember { mutableStateOf(false) }
    var showPaymentFilterSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showInstallmentsSheet by remember { mutableStateOf(false) }
    var showGlobalSearchSheet by remember { mutableStateOf(false) }

    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkCategorySheet by remember { mutableStateOf(false) }
    var showBulkPaymentSheet by remember { mutableStateOf(false) }
    var showBulkClassDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    // Android Invariant #4: suppress plain delete messages so Undo snackbar is never dismissed
    LaunchedEffect(uiState.message, uiState.error) {
        val msg = uiState.error ?: uiState.message
        if (msg != null) {
            val isSuppressedDelete = uiState.error == null &&
                (msg == "Expense deleted" || msg.startsWith("Deleted "))
            if (!isSuppressedDelete) {
                onSnackbar(msg)
            }
            viewModel.clearMessage()
        }
    }

    val visibleIds = remember(uiState.filteredExpenses) {
        uiState.filteredExpenses.map { it.id }.toSet()
    }
    val activeSelectedIds = remember(selectedIds, visibleIds) {
        selectedIds.intersect(visibleIds)
    }

    val categoryMap = remember(uiState.categories) { uiState.categories.associateBy { it.id } }
    val paymentMethodMap = remember(uiState.paymentMethods) { uiState.paymentMethods.associateBy { it.id } }
    val sinkingFundMap = remember(uiState.sinkingFunds) { uiState.sinkingFunds.associateBy { it.id } }
    val groupedExpenses = remember(uiState.filteredExpenses) {
        uiState.filteredExpenses.groupBy { it.expenseDate.take(10) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = uiState.isLoading && uiState.rawExpenses.isNotEmpty(),
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Month Selector + Today reset pill
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MonthSelectorPill(
                            month = uiState.selectedMonth,
                            year = uiState.selectedYear,
                            onChange = { month, year -> viewModel.setMonthYear(year, month) },
                            modifier = Modifier.weight(1f)
                        )
                        if (!uiState.isCurrentMonth) {
                            FilterChip(
                                selected = true,
                                onClick = { viewModel.resetToToday() },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Today,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Today", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                                    selectedLabelColor = ObsidianColors.EmeraldBright,
                                    selectedLeadingIconColor = ObsidianColors.EmeraldBright
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = true,
                                    borderColor = ObsidianColors.EmeraldPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                // TS-1: 1-Tap Quick Expense Templates
                if (uiState.templates.isNotEmpty() && !selectMode) {
                    item(key = "templates_row") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "tpl_label") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = ObsidianColors.EmeraldPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Quick:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ObsidianColors.TextSecondary
                                    )
                                }
                            }
                            items(uiState.templates, key = { "tpl-${it.id}" }) { tpl ->
                                val chipBusy = uiState.isSavingExpense || loggingTemplateId != null
                                TemplateQuickChip(
                                    template = tpl,
                                    enabled = !chipBusy,
                                    isLoading = loggingTemplateId == tpl.id,
                                    onQuickLog = {
                                        if (uiState.isSavingExpense || loggingTemplateId != null) return@TemplateQuickChip
                                        val walletId = FinanceMath.primaryWallet(uiState.wallets)?.id
                                        if (walletId.isNullOrBlank()) {
                                            onSnackbar("Wallet not loaded yet. Please try again.")
                                        } else {
                                            loggingTemplateId = tpl.id
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.addExpense(
                                                walletId = walletId,
                                                categoryId = tpl.categoryId,
                                                paymentMethodId = tpl.paymentMethodId,
                                                amount = tpl.amount,
                                                description = tpl.description?.takeIf { it.isNotBlank() } ?: tpl.name,
                                                expenseDate = LocalDate.now().format(FinanceMath.ISO_DATE),
                                                installmentMonths = 1,
                                                expenseClass = tpl.expenseClass,
                                                variableBillId = null,
                                                useEmergencyFund = false,
                                                sinkingFundId = null
                                            ) { ok ->
                                                loggingTemplateId = null
                                                if (ok) onSnackbar("Logged \"${tpl.name}\"")
                                            }
                                        }
                                    },
                                    onPrefill = {
                                        val walletId = FinanceMath.primaryWallet(uiState.wallets)?.id.orEmpty()
                                        editingExpense = Expense(
                                            id = "tpl-prefill-${tpl.id}",
                                            walletId = walletId,
                                            categoryId = tpl.categoryId,
                                            paymentMethodId = tpl.paymentMethodId,
                                            amount = tpl.amount,
                                            description = tpl.description?.takeIf { it.isNotBlank() } ?: tpl.name,
                                            expenseDate = LocalDate.now().format(FinanceMath.ISO_DATE),
                                            expenseClass = tpl.expenseClass
                                        )
                                        isDuplicating = true
                                        isFormOpen = true
                                    }
                                )
                            }
                        }
                    }
                }

                // Installments Tracker + All-Time Search + Select Mode Action Row
                item(key = "tools_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val activePlans = uiState.installmentPlans.activeCount
                        OutlinedButton(
                            onClick = { showInstallmentsSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (activePlans > 0) ObsidianColors.ElectricViolet.copy(alpha = 0.55f) else ObsidianColors.Hairline
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (activePlans > 0) ObsidianColors.ElectricViolet.copy(alpha = 0.12f) else ObsidianColors.JadeSurface,
                                contentColor = ObsidianColors.TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                tint = ObsidianColors.ElectricViolet,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (activePlans > 0) "Plans ($activePlans)" else "Plans",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { showGlobalSearchSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianColors.JadeSurface,
                                contentColor = ObsidianColors.EmeraldBright
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ManageSearch,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Search",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                selectMode = !selectMode
                                if (!selectMode) selectedIds = emptySet()
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selectMode) ObsidianColors.EmeraldPrimary else ObsidianColors.Hairline
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selectMode) {
                                    ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f)
                                } else {
                                    ObsidianColors.JadeSurface
                                },
                                contentColor = if (selectMode) ObsidianColors.EmeraldBright else ObsidianColors.TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(0.9f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckBox,
                                contentDescription = null,
                                tint = if (selectMode) ObsidianColors.EmeraldBright else ObsidianColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (selectMode) "Done" else "Select",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (selectMode && uiState.filteredExpenses.isNotEmpty()) {
                    item(key = "select_all_bar") {
                        val allSelected = visibleIds.isNotEmpty() && activeSelectedIds.size == visibleIds.size
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable {
                                        selectedIds = if (allSelected) emptySet() else visibleIds
                                    }
                                ) {
                                    Checkbox(
                                        checked = allSelected,
                                        onCheckedChange = {
                                            selectedIds = if (allSelected) emptySet() else visibleIds
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = ObsidianColors.EmeraldPrimary,
                                            checkmarkColor = ObsidianColors.TextOnAccent,
                                            uncheckedColor = ObsidianColors.TextSecondary
                                        )
                                    )
                                    Text(
                                        text = if (allSelected) "Deselect All" else "Select All (${visibleIds.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ObsidianColors.TextPrimary
                                    )
                                }
                                Text(
                                    text = "${activeSelectedIds.size} selected",
                                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                        }
                    }
                }

            // 3 KPI Tiles: Total Spent (or Matching Total) + Essential + Wants
            item(key = "kpis") {
                val essentialTotal = remember(uiState.filteredExpenses, categoryMap) {
                    uiState.filteredExpenses.sumOf { exp ->
                        if (exp.useEmergencyFund || FinanceMath.isSinkingFundExpense(exp)) return@sumOf 0.0
                        val catName = categoryMap[exp.categoryId]?.name ?: exp.categories?.name
                        if (FinanceMath.isEssentialExpense(exp, catName)) {
                            exp.amount
                        } else {
                            0.0
                        }
                    }
                }
                val wantsTotal = remember(uiState.filteredExpenses, categoryMap) {
                    uiState.filteredExpenses.sumOf { exp ->
                        if (exp.useEmergencyFund || FinanceMath.isSinkingFundExpense(exp)) return@sumOf 0.0
                        val catName = categoryMap[exp.categoryId]?.name ?: exp.categories?.name
                        if (!FinanceMath.isEssentialExpense(exp, catName)) {
                            exp.amount
                        } else {
                            0.0
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiStatTile(
                        label = if (uiState.hasActiveFilters) "Matching Total" else "Total Spent",
                        value = FinanceMath.formatPhpCurrency(uiState.totalAmount),
                        valueColor = ObsidianColors.Danger,
                        icon = Icons.Rounded.Receipt,
                        iconTint = ObsidianColors.Danger,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiStatTile(
                            label = "Essential",
                            value = FinanceMath.formatPhpCurrency(
                                amount = essentialTotal,
                                compact = essentialTotal >= 1_000_000.0
                            ),
                            valueColor = ObsidianColors.EmeraldBright,
                            icon = Icons.Rounded.Shield,
                            iconTint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiStatTile(
                            label = "Wants",
                            value = FinanceMath.formatPhpCurrency(
                                amount = wantsTotal,
                                compact = wantsTotal >= 1_000_000.0
                            ),
                            valueColor = ObsidianColors.ElectricViolet,
                            icon = Icons.Rounded.ShoppingBag,
                            iconTint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Search + Multi-select Category & Payment Method + Sort + Reset
            item(key = "search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        placeholder = {
                            Text(
                                text = "Search description, category...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = ObsidianColors.TextSecondary
                            )
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.setSearchQuery("") },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = ObsidianColors.TextSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianColors.JadeSurface,
                            unfocusedContainerColor = ObsidianColors.JadeSurface,
                            focusedBorderColor = ObsidianColors.EmeraldPrimary,
                            unfocusedBorderColor = ObsidianColors.Hairline,
                            focusedTextColor = ObsidianColors.TextPrimary,
                            unfocusedTextColor = ObsidianColors.TextPrimary,
                            cursorColor = ObsidianColors.EmeraldPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = "cat_chip") {
                            val catCount = uiState.selectedCategoryIds.size
                            FilterChip(
                                selected = catCount > 0,
                                onClick = { showCategoryFilterSheet = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (catCount > 0) "Categories ($catCount)" else "Categories",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    labelColor = ObsidianColors.TextSecondary,
                                    iconColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                                    selectedLabelColor = ObsidianColors.EmeraldBright,
                                    selectedLeadingIconColor = ObsidianColors.EmeraldBright
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = catCount > 0,
                                    borderColor = ObsidianColors.Hairline,
                                    selectedBorderColor = ObsidianColors.EmeraldPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }

                        item(key = "pm_chip") {
                            val pmCount = uiState.selectedPaymentMethodIds.size
                            FilterChip(
                                selected = pmCount > 0,
                                onClick = { showPaymentFilterSheet = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (pmCount > 0) "Methods ($pmCount)" else "Payment Methods",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    labelColor = ObsidianColors.TextSecondary,
                                    iconColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.18f),
                                    selectedLabelColor = ObsidianColors.TextPrimary,
                                    selectedLeadingIconColor = ObsidianColors.ElectricViolet
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = pmCount > 0,
                                    borderColor = ObsidianColors.Hairline,
                                    selectedBorderColor = ObsidianColors.ElectricViolet
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }

                        item(key = "sort_chip") {
                            Box {
                                FilterChip(
                                    selected = uiState.sortOrder != TransactionSortOrder.DATE_DESC,
                                    onClick = { showSortMenu = true },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapVert,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Sort: ${uiState.sortOrder.displayLabel()}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianColors.JadeSurface,
                                        labelColor = ObsidianColors.TextSecondary,
                                        iconColor = ObsidianColors.TextSecondary,
                                        selectedContainerColor = ObsidianColors.JadeElevated,
                                        selectedLabelColor = ObsidianColors.TextPrimary,
                                        selectedLeadingIconColor = ObsidianColors.EmeraldPrimary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = uiState.sortOrder != TransactionSortOrder.DATE_DESC,
                                        borderColor = ObsidianColors.Hairline,
                                        selectedBorderColor = ObsidianColors.HairlineHover
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )

                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    containerColor = ObsidianColors.JadeElevated
                                ) {
                                    TransactionSortOrder.entries.forEach { order ->
                                        val isCurrent = order == uiState.sortOrder
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = order.menuLabel(),
                                                    color = if (isCurrent) {
                                                        ObsidianColors.EmeraldBright
                                                    } else {
                                                        ObsidianColors.TextPrimary
                                                    },
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                viewModel.setSortOrder(order)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.hasActiveFilters) {
                            item(key = "reset_chip") {
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.resetFilters() },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Reset",
                                            maxLines = 1
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianColors.Danger.copy(alpha = 0.12f),
                                        labelColor = ObsidianColors.Danger,
                                        iconColor = ObsidianColors.Danger
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = false,
                                        borderColor = ObsidianColors.Danger.copy(alpha = 0.3f)
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Loading / Empty / List States
            if (uiState.isLoading && uiState.rawExpenses.isEmpty()) {
                items(5, key = { "skeleton-$it" }) {
                    ExpenseSkeletonCard()
                }
            } else if (uiState.filteredExpenses.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Receipt,
                        title = "No expenses found",
                        subtitle = if (uiState.hasActiveFilters) {
                            "No entries match your active search or filter criteria."
                        } else {
                            "No expenses recorded for this month yet."
                        },
                        actionLabel = if (uiState.hasActiveFilters) "Clear filters" else "Add expense",
                        onAction = {
                            if (uiState.hasActiveFilters) {
                                viewModel.resetFilters()
                            } else {
                                editingExpense = null
                                isFormOpen = true
                            }
                        }
                    )
                }
            } else {
                groupedExpenses.forEach { (dateKey, dateItems) ->
                    stickyHeader(key = "hdr-$dateKey") {
                        Surface(
                            color = ObsidianColors.ObsidianCanvas.copy(alpha = 0.96f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp, horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = FinanceMath.formatDateDisplay(dateKey, "EEE, MMM dd, yyyy").ifBlank { dateKey },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.TextSecondary
                                )
                                Text(
                                    text = FinanceMath.formatPhpCurrency(dateItems.sumOf { it.amount }),
                                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.TextPrimary
                                )
                            }
                        }
                    }

                    items(dateItems, key = { it.id }) { expense ->
                        val category = categoryMap[expense.categoryId]
                        val method = paymentMethodMap[expense.paymentMethodId]
                        val sfName = expense.sinkingFundId?.let { sinkingFundMap[it]?.name }
                        val isSelected = activeSelectedIds.contains(expense.id)

                        if (selectMode) {
                            ExpenseLedgerCard(
                                expense = expense,
                                category = category,
                                paymentMethod = method,
                                sinkingFundName = sfName,
                                selectMode = true,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    selectedIds = if (isSelected) {
                                        selectedIds - expense.id
                                    } else {
                                        selectedIds + expense.id
                                    }
                                },
                                onLongPressSelect = {},
                                onDuplicate = {},
                                onEdit = {},
                                onDelete = {}
                            )
                        } else {
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    when (value) {
                                        SwipeToDismissBoxValue.StartToEnd -> {
                                            editingExpense = expense
                                            isDuplicating = false
                                            isFormOpen = true
                                            false
                                        }
                                        SwipeToDismissBoxValue.EndToStart -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.deleteExpense(expense.id)
                                            val catName = category?.name ?: expense.categories?.name
                                            val label = expense.description?.takeIf { it.isNotBlank() } ?: catName ?: "expense"
                                            onUndoSnackbar("Deleted \"$label\"", "Undo") {
                                                viewModel.restoreExpense(expense)
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                }
                            )

                            SwipeToDismissBox(
                                state = dismissState,
                                backgroundContent = {
                                    val direction = dismissState.dismissDirection
                                    val bgColor = when (direction) {
                                        SwipeToDismissBoxValue.StartToEnd -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f)
                                        SwipeToDismissBoxValue.EndToStart -> ObsidianColors.Danger.copy(alpha = 0.2f)
                                        else -> ObsidianColors.ObsidianCanvas
                                    }
                                    val align = when (direction) {
                                        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                        else -> Alignment.CenterEnd
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(bgColor)
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = align
                                    ) {
                                        if (direction == SwipeToDismissBoxValue.StartToEnd) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit",
                                                tint = ObsidianColors.EmeraldBright
                                            )
                                        } else if (direction == SwipeToDismissBoxValue.EndToStart) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete",
                                                tint = ObsidianColors.Danger
                                            )
                                        }
                                    }
                                }
                            ) {
                                ExpenseLedgerCard(
                                    expense = expense,
                                    category = category,
                                    paymentMethod = method,
                                    sinkingFundName = sfName,
                                    selectMode = false,
                                    isSelected = false,
                                    onToggleSelect = {},
                                    onLongPressSelect = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectMode = true
                                        selectedIds = selectedIds + expense.id
                                    },
                                    onDuplicate = {
                                        editingExpense = expense
                                        isDuplicating = true
                                        isFormOpen = true
                                    },
                                    onEdit = {
                                        editingExpense = expense
                                        isDuplicating = false
                                        isFormOpen = true
                                    },
                                    onDelete = { pendingDeleteExpense = expense }
                                )
                            }
                        }
                    }
                }

                item(key = "footer_total") {
                    ObsidianSurfaceCard(
                        containerColor = ObsidianColors.JadeElevated,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = FinanceMath.formatPhpCurrency(uiState.totalAmount),
                                style = MonoStyle.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ObsidianColors.Danger,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

        if (selectMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianColors.JadeElevated,
                border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                val hasSelection = activeSelectedIds.isNotEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BulkActionChip(
                        icon = Icons.Rounded.Category,
                        label = "Category",
                        enabled = hasSelection,
                        onClick = { showBulkCategorySheet = true },
                        modifier = Modifier.weight(1f)
                    )
                    BulkActionChip(
                        icon = Icons.Rounded.Tune,
                        label = "Class",
                        enabled = hasSelection,
                        onClick = { showBulkClassDialog = true },
                        modifier = Modifier.weight(0.9f)
                    )
                    BulkActionChip(
                        icon = Icons.Rounded.CreditCard,
                        label = "Method",
                        enabled = hasSelection,
                        onClick = { showBulkPaymentSheet = true },
                        modifier = Modifier.weight(0.95f)
                    )
                    BulkActionChip(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete",
                        enabled = hasSelection,
                        tint = ObsidianColors.Danger,
                        onClick = { showBulkDeleteConfirm = true },
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        } else {
            FloatingActionButton(
                onClick = {
                    editingExpense = null
                    isDuplicating = false
                    isFormOpen = true
                },
                containerColor = ObsidianColors.EmeraldPrimary,
                contentColor = ObsidianColors.TextOnAccent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 16.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add expense"
                )
            }
        }
    }

    if (showBulkCategorySheet) {
        SingleSelectActionSheet(
            title = "Set Category (${activeSelectedIds.size})",
            items = uiState.categories.map { c ->
                FilterOption(id = c.id, label = c.name, tag = null, categoryName = c.name, categoryIcon = c.icon)
            },
            onSelect = { catId ->
                val ids = activeSelectedIds.toList()
                showBulkCategorySheet = false
                viewModel.bulkUpdateExpenses(ids = ids, categoryId = catId) { ok ->
                    if (ok) {
                        selectMode = false
                        selectedIds = emptySet()
                    }
                }
            },
            onDismiss = { showBulkCategorySheet = false }
        )
    }

    if (showBulkPaymentSheet) {
        SingleSelectActionSheet(
            title = "Set Payment Method (${activeSelectedIds.size})",
            items = uiState.paymentMethods.map { pm ->
                FilterOption(id = pm.id, label = pm.label, tag = pm.type.uppercase())
            },
            onSelect = { pmId ->
                val ids = activeSelectedIds.toList()
                showBulkPaymentSheet = false
                viewModel.bulkUpdateExpenses(ids = ids, paymentMethodId = pmId) { ok ->
                    if (ok) {
                        selectMode = false
                        selectedIds = emptySet()
                    }
                }
            },
            onDismiss = { showBulkPaymentSheet = false }
        )
    }

    if (showBulkClassDialog) {
        AlertDialog(
            onDismissRequest = { showBulkClassDialog = false },
            containerColor = ObsidianColors.JadeElevated,
            title = {
                Text("Set Expense Class (${activeSelectedIds.size})", color = ObsidianColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val ids = activeSelectedIds.toList()
                            showBulkClassDialog = false
                            viewModel.bulkUpdateExpenses(ids = ids, expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL) { ok ->
                                if (ok) {
                                    selectMode = false
                                    selectedIds = emptySet()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                            contentColor = ObsidianColors.EmeraldBright
                        ),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Essential", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            val ids = activeSelectedIds.toList()
                            showBulkClassDialog = false
                            viewModel.bulkUpdateExpenses(ids = ids, expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL) { ok ->
                                if (ok) {
                                    selectMode = false
                                    selectedIds = emptySet()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.Warning),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.Warning.copy(alpha = 0.14f),
                            contentColor = ObsidianColors.Warning
                        ),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Wants", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBulkClassDialog = false }) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        )
    }

    if (showBulkDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Delete ${activeSelectedIds.size} Expenses",
            message = "Delete ${activeSelectedIds.size} selected expense(s)? You can undo right after.",
            onConfirm = {
                val ids = activeSelectedIds.toList()
                showBulkDeleteConfirm = false
                selectMode = false
                selectedIds = emptySet()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.bulkDeleteExpenses(ids) { deletedRows ->
                    if (deletedRows.isNotEmpty()) {
                        onUndoSnackbar("Deleted ${deletedRows.size} expense(s)", "Undo") {
                            viewModel.restoreExpenses(deletedRows)
                        }
                    }
                }
            },
            onDismiss = { showBulkDeleteConfirm = false }
        )
    }

    if (showCategoryFilterSheet) {
        MultiSelectFilterSheet(
            title = "Filter Categories",
            items = uiState.categories.map { c ->
                FilterOption(
                    id = c.id,
                    label = c.name,
                    tag = null,
                    categoryName = c.name,
                    categoryIcon = c.icon
                )
            },
            selectedIds = uiState.selectedCategoryIds,
            onToggle = { id -> viewModel.toggleCategoryFilter(id) },
            onClearAll = {
                uiState.selectedCategoryIds.toList().forEach { viewModel.toggleCategoryFilter(it) }
            },
            onDismiss = { showCategoryFilterSheet = false }
        )
    }

    if (showPaymentFilterSheet) {
        MultiSelectFilterSheet(
            title = "Filter Payment Methods",
            items = uiState.paymentMethods.map { pm ->
                FilterOption(id = pm.id, label = pm.label, tag = pm.type.uppercase())
            },
            selectedIds = uiState.selectedPaymentMethodIds,
            onToggle = { id -> viewModel.togglePaymentMethodFilter(id) },
            onClearAll = {
                uiState.selectedPaymentMethodIds.toList().forEach { viewModel.togglePaymentMethodFilter(it) }
            },
            onDismiss = { showPaymentFilterSheet = false }
        )
    }

    pendingDeleteExpense?.let { target ->
        val catName = categoryMap[target.categoryId]?.name ?: target.categories?.name
        val label = target.description?.takeIf { it.isNotBlank() } ?: catName ?: "this expense"
        ConfirmDeleteDialog(
            title = "Delete Expense",
            message = "Remove \"$label\" (${FinanceMath.formatPhpCurrency(target.amount)})?",
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.deleteExpense(target.id)
                pendingDeleteExpense = null
                onUndoSnackbar("Deleted \"$label\"", "Undo") {
                    viewModel.restoreExpense(target)
                }
            },
            onDismiss = { pendingDeleteExpense = null }
        )
    }

    if (isFormOpen) {
        ExpenseFormSheet(
            editingExpense = editingExpense,
            isDuplicate = isDuplicating,
            wallets = uiState.wallets,
            categories = uiState.categories,
            paymentMethods = uiState.paymentMethods,
            variableBillRules = uiState.variableBillRules,
            sinkingFunds = uiState.sinkingFunds,
            keywordStats = uiState.keywordStats,
            usageSummaries = uiState.usageSummaries,
            autoSortCategories = uiState.autoSortCategories,
            isSaving = uiState.isSavingExpense,
            templates = uiState.templates,
            onSaveTemplate = { name, amount, desc, catId, pmId, expClass ->
                viewModel.createTemplate(name, amount, desc, catId, pmId, expClass)
            },
            onUploadReceipt = { bytes, mime, kind, onResult ->
                viewModel.uploadReceipt(bytes, mime, kind, onResult)
            },
            onDownloadReceipt = { path, onResult ->
                viewModel.downloadReceiptBytes(path, onResult)
            },
            onDeleteReceipt = { path, onDone ->
                viewModel.deleteReceipt(path, onDone)
            },
            onDismiss = {
                isFormOpen = false
                editingExpense = null
                isDuplicating = false
            },
            onSave = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId ->
                val currentEditing = if (isDuplicating) null else editingExpense
                if (currentEditing != null) {
                    viewModel.updateExpense(
                        id = currentEditing.id,
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        amount = amount,
                        description = description,
                        expenseDate = expenseDate,
                        expenseClass = expenseClass,
                        variableBillId = variableBillId,
                        useEmergencyFund = useEmergencyFund,
                        sinkingFundId = sinkingFundId
                    ) { success ->
                        if (success) {
                            isFormOpen = false
                            editingExpense = null
                            isDuplicating = false
                        }
                    }
                } else {
                    viewModel.addExpense(
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        amount = amount,
                        description = description,
                        expenseDate = expenseDate,
                        installmentMonths = installmentMonths,
                        expenseClass = expenseClass,
                        variableBillId = variableBillId,
                        useEmergencyFund = useEmergencyFund,
                        sinkingFundId = sinkingFundId
                    ) { success ->
                        if (success) {
                            isFormOpen = false
                            editingExpense = null
                            isDuplicating = false
                        }
                    }
                }
            },
            onSaveWithReceipt = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId, receiptPath, clearReceiptPath ->
                val currentEditing = if (isDuplicating) null else editingExpense
                if (currentEditing != null) {
                    viewModel.updateExpense(
                        id = currentEditing.id,
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        amount = amount,
                        description = description,
                        expenseDate = expenseDate,
                        expenseClass = expenseClass,
                        variableBillId = variableBillId,
                        useEmergencyFund = useEmergencyFund,
                        sinkingFundId = sinkingFundId,
                        receiptPath = receiptPath,
                        clearReceiptPath = clearReceiptPath
                    ) { success ->
                        if (success) {
                            isFormOpen = false
                            editingExpense = null
                            isDuplicating = false
                        }
                    }
                } else {
                    viewModel.addExpense(
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        amount = amount,
                        description = description,
                        expenseDate = expenseDate,
                        installmentMonths = installmentMonths,
                        expenseClass = expenseClass,
                        variableBillId = variableBillId,
                        useEmergencyFund = useEmergencyFund,
                        sinkingFundId = sinkingFundId,
                        receiptPath = receiptPath
                    ) { success ->
                        if (success) {
                            isFormOpen = false
                            editingExpense = null
                            isDuplicating = false
                        }
                    }
                }
            },
            onSaveAnotherWithReceipt = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId, receiptPath, onResult ->
                viewModel.addExpense(
                    walletId = walletId,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    amount = amount,
                    description = description,
                    expenseDate = expenseDate,
                    installmentMonths = installmentMonths,
                    expenseClass = expenseClass,
                    variableBillId = variableBillId,
                    useEmergencyFund = useEmergencyFund,
                    sinkingFundId = sinkingFundId,
                    receiptPath = receiptPath,
                    onComplete = onResult
                )
            },
            onSaveAnother = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId, onResult ->
                viewModel.addExpense(
                    walletId = walletId,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    amount = amount,
                    description = description,
                    expenseDate = expenseDate,
                    installmentMonths = installmentMonths,
                    expenseClass = expenseClass,
                    variableBillId = variableBillId,
                    useEmergencyFund = useEmergencyFund,
                    sinkingFundId = sinkingFundId,
                    onComplete = onResult
                )
            },
            onSaveGroupSplit = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, expenseClass, variableBillId, useEmergencyFund, sinkingFundId, splitDrafts, keepOpen, onResult ->
                viewModel.createExpenseWithGroupSplit(
                    walletId = walletId,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    amount = amount,
                    description = description,
                    expenseDate = expenseDate,
                    expenseClass = expenseClass,
                    variableBillId = variableBillId,
                    useEmergencyFund = useEmergencyFund,
                    sinkingFundId = sinkingFundId,
                    splitDrafts = splitDrafts
                ) { result ->
                    onResult(result.expenseSaved)
                    if (result.expenseSaved && !keepOpen) {
                        isFormOpen = false
                        editingExpense = null
                        isDuplicating = false
                    }
                }
            }
        )
    }

    if (showInstallmentsSheet) {
        InstallmentsSheet(
            summary = uiState.installmentPlans,
            categories = uiState.categories,
            paymentMethods = uiState.paymentMethods,
            onUpdatePlan = { groupId, update, onComplete ->
                viewModel.updateInstallmentGroup(groupId, update, onComplete)
            },
            onDeleteFuture = { groupId, fromDateYmd, onComplete ->
                viewModel.deleteFutureInstallments(groupId, fromDateYmd, onComplete)
            },
            onDismiss = { showInstallmentsSheet = false }
        )
    }

    if (showGlobalSearchSheet) {
        GlobalSearchSheet(
            categories = uiState.categories,
            paymentMethods = uiState.paymentMethods,
            wallets = uiState.wallets,
            onSearch = { q, filters -> viewModel.searchAllTransactions(q, filters) },
            onSnackbar = onSnackbar,
            onDismiss = { showGlobalSearchSheet = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ExpenseLedgerCard(
    expense: Expense,
    category: Category?,
    paymentMethod: PaymentMethod?,
    sinkingFundName: String? = null,
    selectMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongPressSelect: () -> Unit = {},
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val catIcon = category?.icon ?: expense.categories?.icon ?: "tag"
    val catName = category?.name ?: expense.categories?.name ?: "Uncategorized"
    val pmType = paymentMethod?.type ?: expense.paymentMethods?.type
    val pmLabel = paymentMethod?.label ?: expense.paymentMethods?.label
    val titleText = expense.description?.takeIf { it.isNotBlank() } ?: catName
    val isEssential = FinanceMath.isEssentialExpense(expense, catName)

    ObsidianSurfaceCard(
        containerColor = if (isSelected) ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f) else ObsidianColors.JadeSurface,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.combinedClickable(
            onClick = { if (selectMode) onToggleSelect() },
            onLongClick = { if (!selectMode) onLongPressSelect() }
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            if (selectMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = ObsidianColors.EmeraldPrimary,
                        checkmarkColor = ObsidianColors.TextOnAccent,
                        uncheckedColor = ObsidianColors.TextSecondary
                    ),
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Category pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.JadeMuted,
                        border = BorderStroke(1.dp, ObsidianColors.Hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CategoryIcon(
                                categoryName = catName,
                                storedIcon = catIcon,
                                tint = ObsidianColors.TextSecondary,
                                size = 13.dp
                            )
                            Text(
                                text = catName,
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Payment method tag
                    if (!pmLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.ElectricViolet.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!pmType.isNullOrBlank()) {
                                    Text(
                                        text = pmType.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.ElectricViolet,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = pmLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Essential / Wants / Emergency Fund / Sinking Fund badge
                    val badgeLabel = when {
                        expense.useEmergencyFund -> "Emergency Fund"
                        FinanceMath.isSinkingFundExpense(expense) ->
                            if (!sinkingFundName.isNullOrBlank()) "Sinking · $sinkingFundName" else "Sinking Fund"
                        isEssential -> "Essential"
                        else -> "Wants"
                    }
                    val badgeColor = when {
                        expense.useEmergencyFund -> ObsidianColors.SkyBlue
                        isEssential -> ObsidianColors.EmeraldBright
                        else -> ObsidianColors.Warning
                    }
                    val badgeContainer = when {
                        expense.useEmergencyFund -> ObsidianColors.SkyBlue.copy(alpha = 0.16f)
                        isEssential -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f)
                        else -> ObsidianColors.Warning.copy(alpha = 0.14f)
                    }
                    val badgeBorder = when {
                        expense.useEmergencyFund -> ObsidianColors.SkyBlue.copy(alpha = 0.4f)
                        isEssential -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.35f)
                        else -> ObsidianColors.Warning.copy(alpha = 0.35f)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeContainer,
                        border = BorderStroke(1.dp, badgeBorder)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    if (expense.installmentIndex != null && expense.installmentTotal != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.ElectricViolet.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "Installment ${expense.installmentIndex}/${expense.installmentTotal}",
                                style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.ElectricViolet,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (!expense.receiptPath.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.SkyBlue.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ObsidianColors.SkyBlue.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = "Has receipt",
                                    tint = ObsidianColors.SkyBlue,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Receipt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.SkyBlue,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = FinanceMath.formatPhpCurrency(expense.amount),
                style = MonoStyle.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ObsidianColors.TextPrimary,
                maxLines = 1
            )
        }

        if (!selectMode) {
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = FinanceMath.formatDateDisplay(expense.expenseDate, "MMM dd, yyyy")
                        .ifBlank { expense.expenseDate },
                    style = MonoStyle.copy(fontSize = 12.sp),
                    color = ObsidianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onDuplicate,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Duplicate expense",
                            tint = ObsidianColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit expense",
                            tint = ObsidianColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete expense",
                            tint = ObsidianColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TemplateQuickChip(
    template: ExpenseTemplate,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    onQuickLog: () -> Unit,
    onPrefill: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (enabled || isLoading) ObsidianColors.JadeSurface else ObsidianColors.JadeMuted,
        border = BorderStroke(
            1.dp,
            if (enabled || isLoading) {
                ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)
            } else {
                ObsidianColors.Hairline
            }
        ),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(999.dp))
            .combinedClickable(
                enabled = enabled,
                onClick = onQuickLog,
                onLongClick = onPrefill
            )
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianColors.EmeraldPrimary
                )
            }
            Text(
                text = if (isLoading) "Logging..." else template.name,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled || isLoading) ObsidianColors.TextPrimary else ObsidianColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FinanceMath.formatPhpCurrency(template.amount, compact = true),
                style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                color = if (enabled || isLoading) ObsidianColors.EmeraldBright else ObsidianColors.TextMuted,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Prefill ${template.name}",
                tint = if (enabled) ObsidianColors.TextSecondary else ObsidianColors.TextMuted,
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(enabled = enabled, onClick = onPrefill)
                    .padding(3.dp)
            )
        }
    }
}

@Composable
private fun BulkActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    tint: androidx.compose.ui.graphics.Color = ObsidianColors.TextPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = if (enabled) tint else ObsidianColors.TextMuted.copy(alpha = 0.5f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = activeColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = activeColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleSelectActionSheet(
    title: String,
    items: List<FilterOption>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(items, key = { it.id }) { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(option.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (option.categoryName != null || option.categoryIcon != null) {
                            CategoryIcon(
                                categoryName = option.categoryName,
                                storedIcon = option.categoryIcon,
                                tint = ObsidianColors.EmeraldPrimary,
                                size = 18.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ObsidianColors.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!option.tag.isNullOrBlank()) {
                            Text(
                                text = option.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.ElectricViolet
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpenseSkeletonCard() {
    ObsidianSurfaceCard(
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianColors.JadeMuted)
            )
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianColors.JadeMuted)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ObsidianColors.JadeMuted.copy(alpha = 0.7f))
        )
    }
}

private data class FilterOption(
    val id: String,
    val label: String,
    val tag: String?,
    val categoryName: String? = null,
    val categoryIcon: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiSelectFilterSheet(
    title: String,
    items: List<FilterOption>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedIds.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Clear", color = ObsidianColors.Danger)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (items.isEmpty()) {
                Text(
                    text = "No options available",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianColors.TextMuted,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(items, key = { it.id }) { option ->
                        val checked = selectedIds.contains(option.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggle(option.id) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggle(option.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ObsidianColors.EmeraldPrimary,
                                    checkmarkColor = ObsidianColors.TextOnAccent,
                                    uncheckedColor = ObsidianColors.TextSecondary
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (option.categoryName != null || option.categoryIcon != null) {
                                CategoryIcon(
                                    categoryName = option.categoryName,
                                    storedIcon = option.categoryIcon,
                                    tint = ObsidianColors.TextSecondary,
                                    size = 18.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!option.tag.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = option.tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.ElectricViolet,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            EmeraldPrimaryButton(
                text = "Done",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
