package com.moneytracker.app.ui.screens.calendar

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.FlexiblePendingItem
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.ConfirmDeleteDialog
import com.moneytracker.app.ui.components.ExpenseFormSheet
import com.moneytracker.app.ui.components.IncomeFormSheet
import com.moneytracker.app.ui.components.MarkRecurringPaidSheet
import com.moneytracker.app.ui.components.MonthSelectorPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.CalendarDayTotals
import com.moneytracker.app.viewmodel.CalendarViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private val MONTH_HEADER_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var showExpenseSheet by remember { mutableStateOf(false) }
    var showIncomeSheet by remember { mutableStateOf(false) }
    var sheetDefaultDate by remember { mutableStateOf<String?>(null) }
    var pendingDeleteExpense by remember { mutableStateOf<Expense?>(null) }
    var pendingDeleteIncome by remember { mutableStateOf<Income?>(null) }
    var markPaidTarget by remember { mutableStateOf<Pair<RecurringTransaction, String>?>(null) }
    var scrollNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.message, state.error) {
        val msg = state.message ?: state.error
        if (msg != null) {
            onSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val calendarWeeks = remember(state.selectedYear, state.selectedMonth) {
        buildMonthGridWeeks(state.selectedYear, state.selectedMonth)
    }
    val today = remember { LocalDate.now() }
    val todayStr = remember(today) { today.format(FinanceMath.ISO_DATE) }
    val monthTitle = remember(state.selectedYear, state.selectedMonth) {
        YearMonth.of(state.selectedYear, state.selectedMonth).atDay(1).format(MONTH_HEADER_FMT)
    }
    val monthPrefix = remember(state.selectedYear, state.selectedMonth) {
        String.format(Locale.US, "%04d-%02d-", state.selectedYear, state.selectedMonth)
    }

    val expensesByDay = remember(state.allExpenses) {
        state.allExpenses.groupBy { it.expenseDate.take(10) }
    }
    val incomeByDay = remember(state.allIncome) {
        state.allIncome.groupBy { it.incomeDate.take(10) }
    }

    val agendaDates = remember(
        state.selectedYear,
        state.selectedMonth,
        state.selectedDate,
        expensesByDay,
        incomeByDay
    ) {
        val activeMonthDates = (expensesByDay.keys + incomeByDay.keys)
            .filter { it.startsWith(monthPrefix) }
            .toMutableSet()
        state.selectedDate?.let { sel ->
            if (sel.startsWith(monthPrefix)) {
                activeMonthDates.add(sel)
            }
        }
        activeMonthDates.sorted()
    }

    val recurringById = remember(state.recurring) {
        state.recurring.associateBy { it.id }
    }

    val variableBillRules = remember(state.recurring) {
        state.recurring.filter {
            it.isActive && it.isVariableBill && it.type.equals("expense", ignoreCase = true)
        }
    }

    val flexibleLogDefaultDate = remember(state.selectedYear, state.selectedMonth, today) {
        if (today.year == state.selectedYear && today.monthValue == state.selectedMonth) {
            today.format(FinanceMath.ISO_DATE)
        } else {
            YearMonth.of(state.selectedYear, state.selectedMonth).atDay(1).format(FinanceMath.ISO_DATE)
        }
    }

    // Smooth scroll to the tapped day's agenda card
    val headerItemsCount = remember(state.isLoading, state.flexibleItems.isNotEmpty()) {
        var count = 3 // month selector + quick action row + calendar grid card
        if (state.isLoading) count++
        if (state.flexibleItems.isNotEmpty()) count++
        count++ // Agenda section title row
        count
    }

    LaunchedEffect(scrollNonce) {
        if (scrollNonce > 0) {
            val targetDate = state.selectedDate ?: return@LaunchedEffect
            val idxInAgenda = agendaDates.indexOf(targetDate)
            if (idxInAgenda >= 0) {
                listState.animateScrollToItem(headerItemsCount + idxInAgenda)
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isLoading && (state.allExpenses.isNotEmpty() || state.allIncome.isNotEmpty()),
        onRefresh = { viewModel.refresh() },
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas)
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "month_selector") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MonthSelectorPill(
                    month = state.selectedMonth,
                    year = state.selectedYear,
                    onChange = { m, y -> viewModel.setMonthYear(y, m) },
                    modifier = Modifier.weight(1f)
                )
                if (!state.isCurrentMonth) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) { viewModel.resetToToday() },
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Today,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldBright,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item(key = "loading") {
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

        item(key = "quick_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionButton(
                    label = "Expense",
                    tint = ObsidianColors.Danger,
                    onClick = {
                        sheetDefaultDate = state.selectedDate
                        showExpenseSheet = true
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickActionButton(
                    label = "Income",
                    tint = ObsidianColors.EmeraldPrimary,
                    onClick = {
                        sheetDefaultDate = state.selectedDate
                        showIncomeSheet = true
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Compact Dot-Indicator Month Grid
        item(key = "calendar_grid") {
            ObsidianSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = monthTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CalendarLegendItem(
                            color = ObsidianColors.EmeraldPrimary,
                            label = "Income"
                        )
                        CalendarLegendItem(
                            color = ObsidianColors.Danger,
                            label = "Expense"
                        )
                        CalendarLegendItem(
                            color = ObsidianColors.ElectricViolet,
                            label = "Sched"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WEEKDAY_LABELS.forEach { dayName ->
                        Text(
                            text = dayName,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    calendarWeeks.forEach { week ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            week.forEach { day ->
                                val dateStr = day.format(FinanceMath.ISO_DATE)
                                val isCurrentMonth =
                                    day.year == state.selectedYear && day.monthValue == state.selectedMonth
                                val isToday = day == today
                                val isSelected = state.selectedDate == dateStr
                                val totals = state.dayTotals[dateStr]

                                CalendarDotDayCell(
                                    day = day,
                                    isCurrentMonth = isCurrentMonth,
                                    isToday = isToday,
                                    isSelected = isSelected,
                                    totals = totals,
                                    onClick = {
                                        if (!isCurrentMonth && !FinanceMath.isBeforeMonthFloor(day.year, day.monthValue)) {
                                            viewModel.setMonthYear(day.year, day.monthValue)
                                        }
                                        viewModel.selectDate(dateStr)
                                        scrollNonce++
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Anytime This Month (flexible_monthly) strip
        if (state.flexibleItems.isNotEmpty()) {
            item(key = "anytime_this_month") {
                AnytimeThisMonthCard(
                    items = state.flexibleItems,
                    isSaving = state.isSavingExpense,
                    onMarkLogged = { item ->
                        viewModel.logFlexibleRecurring(
                            rule = item.rule,
                            amount = item.rule.amount,
                            dateStr = flexibleLogDefaultDate,
                            paymentMethodId = item.rule.paymentMethodId
                        )
                    }
                )
            }
        }

        // Daily Agenda Section Header
        item(key = "agenda_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EventNote,
                        contentDescription = null,
                        tint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Daily Agenda",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.TextPrimary
                    )
                }
                if (state.selectedDate != null) {
                    Text(
                        text = "Tap any day above to jump",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianColors.TextMuted
                    )
                }
            }
        }

        if (agendaDates.isEmpty()) {
            item(key = "agenda_empty") {
                ObsidianSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "No activity in $monthTitle yet. Tap any day above to add an expense or income.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObsidianColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(
                items = agendaDates,
                key = { dateStr -> "day-$dateStr" }
            ) { dateStr ->
                val dayIncome = incomeByDay[dateStr].orEmpty()
                val dayExpenses = expensesByDay[dateStr].orEmpty()
                DailyAgendaCard(
                    dateStr = dateStr,
                    isToday = dateStr == todayStr,
                    isSelected = state.selectedDate == dateStr,
                    dayIncome = dayIncome,
                    dayExpenses = dayExpenses,
                    onAddExpense = {
                        viewModel.selectDate(dateStr)
                        sheetDefaultDate = dateStr
                        showExpenseSheet = true
                    },
                    onAddIncome = {
                        viewModel.selectDate(dateStr)
                        sheetDefaultDate = dateStr
                        showIncomeSheet = true
                    },
                    onDeleteIncome = { pendingDeleteIncome = it },
                    onDeleteExpense = { pendingDeleteExpense = it },
                    onMarkProjectedPaid = { ruleId, occDate ->
                        val rule = recurringById[ruleId]
                        if (rule != null) {
                            markPaidTarget = rule to occDate
                        }
                    }
                )
            }
        }
    }
    }

    if (showExpenseSheet) {
        ExpenseFormSheet(
            editingExpense = null,
            wallets = state.wallets,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            variableBillRules = variableBillRules,
            sinkingFunds = state.sinkingFunds,
            keywordStats = state.keywordStats,
            usageSummaries = state.usageSummaries,
            autoSortCategories = state.autoSortCategories,
            defaultDate = sheetDefaultDate ?: state.selectedDate,
            isSaving = state.isSavingExpense,
            onDismiss = {
                showExpenseSheet = false
                sheetDefaultDate = null
            },
            onSave = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId ->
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
                        showExpenseSheet = false
                        sheetDefaultDate = null
                    }
                }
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
                        showExpenseSheet = false
                        sheetDefaultDate = null
                    }
                }
            }
        )
    }

    if (showIncomeSheet) {
        IncomeFormSheet(
            editingIncome = null,
            wallets = state.wallets,
            sinkingFunds = state.sinkingFunds,
            defaultDate = sheetDefaultDate ?: state.selectedDate,
            onDismiss = {
                showIncomeSheet = false
                sheetDefaultDate = null
            },
            onSave = { walletId, amount, description, incomeDate, budgetAllocation, sinkingFundId, allocationSplits ->
                viewModel.addIncome(
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                ) { success ->
                    if (success) {
                        showIncomeSheet = false
                        sheetDefaultDate = null
                    }
                }
            },
            onSaveAnother = { walletId, amount, description, incomeDate, budgetAllocation, sinkingFundId, allocationSplits ->
                viewModel.addIncome(
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }
        )
    }

    pendingDeleteExpense?.let { exp ->
        val label = exp.description?.takeIf { it.isNotBlank() }
            ?: exp.categories?.name
            ?: "Expense"
        ConfirmDeleteDialog(
            title = "Delete Expense",
            message = "Remove \"$label\" (${FinanceMath.formatPhpCurrency(exp.amount)})?",
            onConfirm = {
                viewModel.deleteExpense(exp.id)
                pendingDeleteExpense = null
            },
            onDismiss = { pendingDeleteExpense = null }
        )
    }

    pendingDeleteIncome?.let { inc ->
        val label = inc.description?.takeIf { it.isNotBlank() } ?: "Income"
        ConfirmDeleteDialog(
            title = "Delete Income",
            message = "Remove \"$label\" (${FinanceMath.formatPhpCurrency(inc.amount)})?",
            onConfirm = {
                viewModel.deleteIncome(inc.id)
                pendingDeleteIncome = null
            },
            onDismiss = { pendingDeleteIncome = null }
        )
    }

    markPaidTarget?.let { (rule, occDate) ->
        MarkRecurringPaidSheet(
            rule = rule,
            occurrenceDate = occDate,
            paymentMethods = state.paymentMethods,
            onDismiss = { markPaidTarget = null },
            onConfirm = { paidDate, amount, pmId, occurrenceDate, budgetAlloc ->
                viewModel.markRecurringPaid(
                    rule = rule,
                    paidDate = paidDate,
                    amount = amount,
                    paymentMethodId = pmId,
                    occurrenceDate = occurrenceDate,
                    budgetAllocation = budgetAlloc
                ) { ok ->
                    if (ok) markPaidTarget = null
                }
            }
        )
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = tint.copy(alpha = 0.12f),
            contentColor = tint
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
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
private fun CalendarLegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ObsidianColors.TextMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun CalendarDotDayCell(
    day: LocalDate,
    isCurrentMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    totals: CalendarDayTotals?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isSelected -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.22f)
        isToday -> ObsidianColors.JadeElevated
        else -> ObsidianColors.JadeMuted.copy(alpha = 0.45f)
    }
    val borderColor = when {
        isSelected -> ObsidianColors.EmeraldPrimary
        isToday -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.6f)
        else -> ObsidianColors.Hairline
    }

    val hasIncome = totals != null && totals.totalIncome > 0.0
    val hasExpense = totals != null && totals.totalExpense > 0.0
    val hasProjected = totals?.hasProjected == true

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 46.dp)
            .alpha(if (isCurrentMonth) 1f else 0.32f)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = day.dayOfMonth.toString(),
            style = MonoStyle.copy(
                fontSize = 14.sp,
                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium
            ),
            color = when {
                isSelected -> ObsidianColors.EmeraldBright
                isToday -> ObsidianColors.EmeraldPrimary
                else -> ObsidianColors.TextPrimary
            },
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(7.dp)
        ) {
            if (hasIncome) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.EmeraldPrimary)
                )
            }
            if (hasExpense) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.Danger)
                )
            }
            if (hasProjected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.ElectricViolet)
                )
            }
        }
    }
}

@Composable
private fun AnytimeThisMonthCard(
    items: List<FlexiblePendingItem>,
    isSaving: Boolean = false,
    onMarkLogged: (FlexiblePendingItem) -> Unit
) {
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Anytime This Month",
                style = MaterialTheme.typography.titleSmall,
                color = ObsidianColors.TextPrimary
            )
            Text(
                text = "Flexible",
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianColors.ElectricViolet
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { flexItem ->
                val rule = flexItem.rule
                val isIncome = rule.type.equals("income", ignoreCase = true)
                val title = rule.description?.takeIf { it.isNotBlank() }
                    ?: rule.categories?.name
                    ?: "Flexible Rule"
                val accent = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianColors.JadeElevated)
                        .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = FinanceMath.formatPhpCurrency(rule.amount),
                            style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = accent,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    if (flexItem.isSettledThisMonth) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = ObsidianColors.EmeraldBright,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Logged",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onMarkLogged(flexItem) },
                            enabled = !isSaving,
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSaving) ObsidianColors.Hairline else accent.copy(alpha = 0.5f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSaving) ObsidianColors.JadeMuted else accent.copy(alpha = 0.14f),
                                contentColor = accent,
                                disabledContentColor = ObsidianColors.TextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = when {
                                    isSaving -> "Saving..."
                                    isIncome -> "Mark Received"
                                    else -> "Mark Paid"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyAgendaCard(
    dateStr: String,
    isToday: Boolean,
    isSelected: Boolean,
    dayIncome: List<Income>,
    dayExpenses: List<Expense>,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onDeleteIncome: (Income) -> Unit,
    onDeleteExpense: (Expense) -> Unit,
    onMarkProjectedPaid: (recurringId: String, occurrenceDate: String) -> Unit
) {
    val totalIncome = remember(dayIncome) { dayIncome.sumOf { it.amount } }
    val totalExpense = remember(dayExpenses) { dayExpenses.sumOf { it.amount } }
    val net = totalIncome - totalExpense

    val fullDateTitle = remember(dateStr) {
        FinanceMath.formatDateDisplay(dateStr, "EEEE, MMM d, yyyy").ifEmpty { dateStr }
    }

    val containerColor = if (isSelected) {
        ObsidianColors.JadeElevated
    } else {
        ObsidianColors.JadeSurface
    }
    val borderColor = if (isSelected) {
        ObsidianColors.EmeraldPrimary
    } else {
        ObsidianColors.Hairline
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card Header: Full Date + Net Summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = fullDateTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isToday) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianColors.EmeraldBright,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                if (dayIncome.isNotEmpty() || dayExpenses.isNotEmpty()) {
                    Text(
                        text = "${if (net >= 0.0) "+" else ""}${FinanceMath.formatPhpCurrency(net)}",
                        style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        color = if (net >= 0.0) ObsidianColors.EmeraldBright else ObsidianColors.Danger,
                        maxLines = 1
                    )
                }
            }

            if (totalIncome > 0.0 && totalExpense > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "In +${FinanceMath.formatPhpCurrency(totalIncome)}",
                        style = MonoStyle.copy(fontSize = 12.sp),
                        color = ObsidianColors.EmeraldPrimary
                    )
                    Text(
                        text = "Out -${FinanceMath.formatPhpCurrency(totalExpense)}",
                        style = MonoStyle.copy(fontSize = 12.sp),
                        color = ObsidianColors.Danger
                    )
                }
            }

            HorizontalDivider(color = ObsidianColors.Hairline)

            if (dayIncome.isEmpty() && dayExpenses.isEmpty()) {
                Text(
                    text = "No transactions recorded on this date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dayIncome.forEach { inc ->
                        AgendaTransactionRow(
                            title = inc.description?.takeIf { it.isNotBlank() } ?: "Income",
                            categoryName = null,
                            categoryIcon = null,
                            expenseClass = null,
                            isIncome = true,
                            isProjected = inc.isProjected,
                            amountText = "+${FinanceMath.formatPhpCurrency(inc.amount)}",
                            onMarkPaid = if (inc.isProjected && !inc.recurringId.isNullOrBlank()) {
                                { onMarkProjectedPaid(inc.recurringId, dateStr) }
                            } else {
                                null
                            },
                            onDelete = if (inc.isProjected) null else ({ onDeleteIncome(inc) })
                        )
                    }
                    dayExpenses.forEach { exp ->
                        val catName = exp.categories?.name?.takeIf { it.isNotBlank() }
                        val resolvedClass = if (FinanceMath.isEssentialExpense(exp, catName)) {
                            FinanceMath.EXPENSE_CLASS_ESSENTIAL
                        } else {
                            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
                        }
                        AgendaTransactionRow(
                            title = exp.description?.takeIf { it.isNotBlank() }
                                ?: catName
                                ?: "Expense",
                            categoryName = catName,
                            categoryIcon = exp.categories?.icon,
                            expenseClass = resolvedClass,
                            useEmergencyFund = exp.useEmergencyFund,
                            isIncome = false,
                            isProjected = exp.isProjected,
                            amountText = "-${FinanceMath.formatPhpCurrency(exp.amount)}",
                            onMarkPaid = if (exp.isProjected && !exp.recurringId.isNullOrBlank()) {
                                { onMarkProjectedPaid(exp.recurringId, dateStr) }
                            } else {
                                null
                            },
                            onDelete = if (exp.isProjected) null else ({ onDeleteExpense(exp) })
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionButton(
                    label = "Expense",
                    tint = ObsidianColors.Danger,
                    onClick = onAddExpense,
                    modifier = Modifier.weight(1f)
                )
                QuickActionButton(
                    label = "Income",
                    tint = ObsidianColors.EmeraldPrimary,
                    onClick = onAddIncome,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgendaTransactionRow(
    title: String,
    categoryName: String?,
    categoryIcon: String?,
    expenseClass: String?,
    useEmergencyFund: Boolean = false,
    isIncome: Boolean,
    isProjected: Boolean,
    amountText: String,
    onMarkPaid: (() -> Unit)? = null,
    onDelete: (() -> Unit)?
) {
    val accent = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
    val isEssential = expenseClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianColors.ObsidianCanvas.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = if (isProjected) ObsidianColors.ElectricViolet.copy(alpha = 0.35f) else ObsidianColors.Hairline,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isProjected) {
                        ObsidianColors.ElectricViolet.copy(alpha = 0.16f)
                    } else {
                        accent.copy(alpha = 0.14f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                isProjected -> Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = ObsidianColors.ElectricViolet,
                    modifier = Modifier.size(18.dp)
                )
                isIncome -> Icon(
                    imageVector = Icons.Rounded.TrendingUp,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                else -> CategoryIcon(
                    categoryName = categoryName,
                    storedIcon = categoryIcon,
                    tint = accent,
                    size = 18.dp
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = ObsidianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!categoryName.isNullOrBlank()) {
                    Text(
                        text = categoryName,
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isIncome && (expenseClass != null || useEmergencyFund)) {
                    val badgeLabel = when {
                        useEmergencyFund -> "Emergency Fund"
                        isEssential -> "Essential"
                        else -> "Wants"
                    }
                    val badgeColor = when {
                        useEmergencyFund -> ObsidianColors.SkyBlue
                        isEssential -> ObsidianColors.EmeraldBright
                        else -> ObsidianColors.Warning
                    }
                    val badgeBg = when {
                        useEmergencyFund -> ObsidianColors.SkyBlue.copy(alpha = 0.16f)
                        isEssential -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f)
                        else -> ObsidianColors.Warning.copy(alpha = 0.14f)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }

                if (isProjected) {
                    Surface(
                        color = ObsidianColors.ElectricViolet.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = ObsidianColors.ElectricViolet,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = "Scheduled",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.ElectricViolet,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = amountText,
            style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            color = accent,
            maxLines = 1
        )

        if (onMarkPaid != null) {
            Spacer(modifier = Modifier.width(6.dp))
            OutlinedButton(
                onClick = onMarkPaid,
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                    contentColor = ObsidianColors.EmeraldBright
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
            ) {
                Text(
                    text = if (isIncome) "Mark Recv" else "Mark Paid",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
        } else if (onDelete != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete $title",
                    tint = ObsidianColors.Danger,
                    modifier = Modifier.size(19.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(8.dp))
        }
    }
}

private fun buildMonthGridWeeks(year: Int, month: Int): List<List<LocalDate>> {
    val ym = YearMonth.of(year, month.coerceIn(1, 12))
    val monthStart = ym.atDay(1)
    val monthEnd = ym.atEndOfMonth()
    val startOffset = monthStart.dayOfWeek.value % 7
    val gridStart = monthStart.minusDays(startOffset.toLong())
    val endOffset = 6 - (monthEnd.dayOfWeek.value % 7)
    val gridEnd = monthEnd.plusDays(endOffset.toLong())

    val days = mutableListOf<LocalDate>()
    var cursor = gridStart
    while (!cursor.isAfter(gridEnd)) {
        days.add(cursor)
        cursor = cursor.plusDays(1)
    }
    return days.chunked(7)
}
