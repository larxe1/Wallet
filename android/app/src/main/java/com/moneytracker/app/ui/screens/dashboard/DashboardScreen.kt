package com.moneytracker.app.ui.screens.dashboard

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.BudgetBreakdownItem
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryCapStatus
import com.moneytracker.app.data.model.CreditCardStatement
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.ExtraAllocationItem
import com.moneytracker.app.data.model.FlexiblePendingItem
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.MonthComparisonResult
import com.moneytracker.app.data.model.NetCashPosition
import com.moneytracker.app.data.model.OtherCashItem
import com.moneytracker.app.data.model.PaceDeltaTone
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecentTxItem
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundContribution
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.data.model.VariableBillStatus
import com.moneytracker.app.data.model.WantsCategoryItem
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.BucketTransferSheet
import com.moneytracker.app.ui.components.BudgetForecastSheet
import com.moneytracker.app.ui.components.CategoryAveragesList
import com.moneytracker.app.ui.components.CategoryDonutChart
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.CreditCardStatementsSheet
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.components.EmergencyFundSheet
import com.moneytracker.app.ui.components.ExpenseFormSheet
import com.moneytracker.app.ui.components.FlexibleRecurringLogSheet
import com.moneytracker.app.ui.components.IncomeFormSheet
import com.moneytracker.app.ui.components.KpiStatTile
import com.moneytracker.app.ui.components.MonthCloseoutSheet
import com.moneytracker.app.ui.components.MonthSelectorPill
import com.moneytracker.app.ui.components.ObsidianSegmentedPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.components.SinkingFundFormSheet
import com.moneytracker.app.ui.components.SinkingFundTopUpSheet
import com.moneytracker.app.ui.components.SpendingPaceSparkline
import com.moneytracker.app.ui.components.TrendBarChart
import com.moneytracker.app.ui.components.statementStatusBadgeMeta
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.DashboardChartTab
import com.moneytracker.app.viewmodel.DashboardViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onNavigateToRecurring: () -> Unit,
    onNavigateToExpenses: () -> Unit,
    onNavigateToDebts: () -> Unit = {},
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dashPrefs = remember(context) {
        context.applicationContext.getSharedPreferences("money_tracker_dashboard_prefs", Context.MODE_PRIVATE)
    }
    var variableBillsExpanded by remember {
        mutableStateOf(dashPrefs.getBoolean("card_expanded_variable_bills", true))
    }
    var sinkingFundsExpanded by remember {
        mutableStateOf(dashPrefs.getBoolean("card_expanded_sinking_funds", true))
    }
    var dueThisMonthExpanded by remember {
        mutableStateOf(dashPrefs.getBoolean("card_expanded_flexible_monthly", true))
    }
    var categoryCapsExpanded by remember {
        mutableStateOf(dashPrefs.getBoolean("card_expanded_category_caps", true))
    }
    var freeCashExpanded by remember {
        mutableStateOf(dashPrefs.getBoolean("card_expanded_free_cash", true))
    }

    fun toggleCardPref(key: String, current: Boolean, setter: (Boolean) -> Unit) {
        val next = !current
        setter(next)
        dashPrefs.edit().putBoolean("card_expanded_$key", next).apply()
    }

    var showCategoryFilterSheet by remember { mutableStateOf(false) }
    var quickAddType by remember { mutableStateOf<String?>(null) }
    var editingIncome by remember { mutableStateOf<Income?>(null) }
    var showEmergencySheet by remember { mutableStateOf(false) }
    var showTransferSheet by remember { mutableStateOf(false) }
    var showSinkingForm by remember { mutableStateOf(false) }
    var editingSinkingFund by remember { mutableStateOf<SinkingFund?>(null) }
    var topUpFund by remember { mutableStateOf<SinkingFund?>(null) }
    var loggingFlexibleItem by remember { mutableStateOf<FlexiblePendingItem?>(null) }
    var selectedStatementCardId by remember { mutableStateOf<String?>(null) }
    var showStatementsSheet by remember { mutableStateOf(false) }
    var showCloseoutSheet by remember { mutableStateOf(false) }
    var showForecastSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (state.summary == null && !state.isLoading) {
            viewModel.refresh()
        }
    }

    LaunchedEffect(state.message, state.error) {
        val msg = state.message ?: state.error
        if (!msg.isNullOrBlank()) {
            onSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val summary = state.summary
    val netBalance = summary?.netBalance ?: 0.0
    val periodIncome = summary?.periodIncome ?: 0.0
    val periodExpenses = summary?.periodExpenses ?: 0.0
    val isAnnual = state.timeframe == DashboardTimeframe.ANNUAL
    val budgetPlan = state.budgetPlan

    val hasCashOnHandData = state.cashOnHand.thisMonth.inflow > 0.0 ||
        state.cashOnHand.thisMonth.postedInflow > 0.0 ||
        state.cashOnHand.thisMonth.hasUnpostedRecurring
    val displayedPeriodIncome = if (!isAnnual) {
        if (summary != null && hasCashOnHandData) state.cashOnHand.thisMonth.inflow else periodIncome
    } else {
        periodIncome
    }
    val postedPeriodIncome = state.cashOnHand.thisMonth.postedInflow
    val scheduledPeriodIncome = state.cashOnHand.thisMonth.unpostedRecurringInflow

    val incomeBadge = remember(displayedPeriodIncome, periodExpenses) {
        if (displayedPeriodIncome > 0.0) {
            val savedPct = (((displayedPeriodIncome - periodExpenses) / displayedPeriodIncome) * 100.0).roundToInt()
            if (savedPct >= 0) "+$savedPct% net" else "$savedPct% net"
        } else {
            null
        }
    }

    val expenseBadge = remember(displayedPeriodIncome, periodExpenses) {
        if (displayedPeriodIncome > 0.0) {
            "${((periodExpenses / displayedPeriodIncome) * 100.0).roundToInt()}% outflow"
        } else {
            null
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isLoading && state.summary != null,
        onRefresh = { viewModel.refresh() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.isLoading) {
                item(key = "loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = ObsidianColors.EmeraldPrimary,
                        trackColor = ObsidianColors.JadeElevated
                    )
                }
            }

            if (state.schemaMigrationRequired) {
                item(key = "migration_banner") {
                    SchemaMigrationBanner()
                }
            }

            // Period & Filter Controls
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MonthSelectorPill(
                            month = state.selectedMonth,
                            year = state.selectedYear,
                            hideMonth = isAnnual,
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ObsidianSegmentedPill(
                            options = listOf(
                                DashboardTimeframe.MONTHLY to "Monthly",
                                DashboardTimeframe.ANNUAL to "Annual"
                            ),
                            selected = state.timeframe,
                            onSelect = { viewModel.setTimeframe(it) },
                            modifier = Modifier.weight(1f),
                            containerColor = ObsidianColors.JadeElevated
                        )

                        CategoryExclusionTrigger(
                            excludedCount = state.excludedCategoryIds.size,
                            onClick = { showCategoryFilterSheet = true }
                        )
                    }
                }
            }

            // Cash on Hand Card (This Month / All Time balance + recurring + quick-log actions)
            item(key = "balance_card") {
                CashOnHandCard(
                    cashOnHand = state.cashOnHand,
                    isPrivacyMode = false,
                    onQuickAdd = { type -> quickAddType = type }
                )
            }

            // Selected-period Income & Spent KPI Tiles (no duplicated cumulative figures)
            item(key = "kpi_row") {
                val incomeSubtitle = if (!isAnnual && scheduledPeriodIncome > 0.0) {
                    "${FinanceMath.formatPhpCurrency(postedPeriodIncome, compact = true)} posted · ${FinanceMath.formatPhpCurrency(scheduledPeriodIncome, compact = true)} sched."
                } else {
                    null
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    KpiStatTile(
                        label = if (isAnnual) "Annual Income" else "Monthly Income",
                        value = FinanceMath.formatPhpCurrency(
                            amount = displayedPeriodIncome,
                            compact = displayedPeriodIncome >= 1_000_000.0
                        ),
                        valueColor = ObsidianColors.EmeraldPrimary,
                        badge = incomeBadge,
                        icon = Icons.Rounded.ArrowDownward,
                        iconTint = ObsidianColors.EmeraldPrimary,
                        subtitle = incomeSubtitle,
                        modifier = Modifier.weight(1f)
                    )
                    KpiStatTile(
                        label = if (isAnnual) "Annual Spent" else "Monthly Spent",
                        value = FinanceMath.formatPhpCurrency(
                            amount = periodExpenses,
                            compact = periodExpenses >= 1_000_000.0
                        ),
                        valueColor = ObsidianColors.Danger,
                        badge = expenseBadge,
                        icon = Icons.Rounded.ArrowUpward,
                        iconTint = ObsidianColors.Danger,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Month Comparison Pills (strictly numbers + few words, zero sentences)
            if (!isAnnual && state.monthComparison.hasPreviousData && state.monthComparison.pills.isNotEmpty()) {
                item(key = "month_comparison") {
                    MonthComparisonPillsRow(comparison = state.monthComparison)
                }
            }

            // Free Cash Net Position Card (collapsible)
            val netCash = state.netCashPosition
            if (netCash != null) {
                item(key = "free_cash") {
                    FreeCashPositionCard(
                        position = netCash,
                        isExpanded = freeCashExpanded,
                        onToggleExpand = {
                            toggleCardPref("free_cash", freeCashExpanded) { freeCashExpanded = it }
                        }
                    )
                }
            }

            // Category Caps Card (collapsible)
            if (state.categoryCapStatuses.isNotEmpty()) {
                item(key = "category_caps") {
                    CategoryCapsCard(
                        statuses = state.categoryCapStatuses,
                        isExpanded = categoryCapsExpanded,
                        onToggleExpand = {
                            toggleCardPref("category_caps", categoryCapsExpanded) { categoryCapsExpanded = it }
                        }
                    )
                }
            }

            // Wants Budget Hero Card (Left This Month, Safe / Day, Safe / Week)
            if (budgetPlan != null) {
                item(key = "wants_hero") {
                    WantsBudgetHeroCard(
                        plan = budgetPlan,
                        isPrivacyMode = false
                    )
                }

                // Monthly Money Left Breakdown Waterfall
                item(key = "money_left_card") {
                    MoneyLeftBreakdownCard(
                        plan = budgetPlan,
                        isPrivacyMode = false,
                        onConfigureEmergency = { showEmergencySheet = true },
                        onOpenTransfer = { showTransferSheet = true },
                        onOpenForecast = { showForecastSheet = true },
                        onOpenCloseout = if (state.monthCloseoutSummary != null) {
                            { showCloseoutSheet = true }
                        } else {
                            null
                        },
                        onLockMonthlyEf = {
                            viewModel.lockMonthlyEfIntoSettled(budgetPlan.monthEmergencyPlanRemaining)
                        }
                    )
                }

                // Separate Extra & Windfall Income Card (tracked outside base monthly waterfall)
                if (budgetPlan.extraAllocationsTotal > 0.0 || budgetPlan.otherCashTotal > 0.0) {
                    item(key = "extra_windfall_card") {
                        ExtraWindfallIncomeCard(
                            plan = budgetPlan,
                            isPrivacyMode = false,
                            onAssignIncome = { itemId ->
                                val target = state.monthIncome.find { it.id == itemId }
                                    ?: state.allIncome.find { it.id == itemId }
                                if (target != null) {
                                    editingIncome = target
                                }
                            }
                        )
                    }
                }

                // Variable Bills Tracker (when variable bills exist)
                if (budgetPlan.variableBills.isNotEmpty()) {
                    item(key = "variable_bills") {
                        VariableBillsCard(
                            bills = budgetPlan.variableBills,
                            isPrivacyMode = false,
                            isExpanded = variableBillsExpanded,
                            onToggleExpand = {
                                toggleCardPref("variable_bills", variableBillsExpanded) { variableBillsExpanded = it }
                            },
                            onToggleSettled = { ruleId, nextSettled ->
                                viewModel.toggleVariableBillSettled(ruleId, nextSettled)
                            }
                        )
                    }
                }

                // Sinking Funds
                item(key = "sinking_funds") {
                    SinkingFundsCard(
                        contributions = budgetPlan.sinkingFundContributions,
                        allFunds = state.sinkingFunds,
                        totalMonthly = budgetPlan.sinkingFundMonthly,
                        monthSinkingSpent = budgetPlan.monthSinkingFundSpent,
                        isPrivacyMode = false,
                        isExpanded = sinkingFundsExpanded,
                        onToggleExpand = {
                            toggleCardPref("sinking_funds", sinkingFundsExpanded) { sinkingFundsExpanded = it }
                        },
                        onAddFund = {
                            editingSinkingFund = null
                            showSinkingForm = true
                        },
                        onEditFund = { fund ->
                            editingSinkingFund = fund
                            showSinkingForm = true
                        },
                        onTopUpFund = { fund -> topUpFund = fund },
                        onToggleActive = { fund, nextActive ->
                            viewModel.updateSinkingFundActive(fund, nextActive)
                        }
                    )
                }

                // Flexible Monthly ("Due This Month")
                if (budgetPlan.flexiblePendingItems.isNotEmpty()) {
                    item(key = "flexible_monthly") {
                        FlexibleMonthlyCard(
                            items = budgetPlan.flexiblePendingItems,
                            isPrivacyMode = false,
                            isExpanded = dueThisMonthExpanded,
                            onToggleExpand = {
                                toggleCardPref("flexible_monthly", dueThisMonthExpanded) { dueThisMonthExpanded = it }
                            },
                            onLogItem = { item -> loggingFlexibleItem = item }
                        )
                    }
                }
            }

            // Credit Card Billing Cycles Summary Card
            val creditCards = state.paymentMethods.filter { it.type.equals("credit", ignoreCase = true) }
            if (creditCards.isNotEmpty()) {
                item(key = "credit_card_cycles") {
                    CreditCardBillingCyclesCard(
                        statements = state.currentCardStatements,
                        isPrivacyMode = false,
                        onOpenStatements = { cardId ->
                            selectedStatementCardId = cardId ?: creditCards.firstOrNull()?.id
                            showStatementsSheet = true
                        }
                    )
                }
            }

            // Primary Analytics Chart Card (Spending Trend / Categories / Averages)
            item(key = "chart_card") {
                ObsidianSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when (state.activeChartTab) {
                                DashboardChartTab.TREND -> "Spending Trend"
                                DashboardChartTab.CATEGORIES -> "Categories"
                                DashboardChartTab.AVERAGES -> "Monthly Averages"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        if (state.activeChartTab == DashboardChartTab.CATEGORIES) {
                            Row(
                                modifier = Modifier.align(Alignment.CenterVertically),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val hiddenCount = state.excludedCategoryIds.size
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(role = Role.Button) { showCategoryFilterSheet = true },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (hiddenCount > 0) {
                                        ObsidianColors.ElectricViolet.copy(alpha = 0.16f)
                                    } else {
                                        ObsidianColors.JadeElevated
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (hiddenCount > 0) {
                                            ObsidianColors.ElectricViolet.copy(alpha = 0.5f)
                                        } else {
                                            ObsidianColors.HairlineHover
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FilterList,
                                            contentDescription = "Filter categories",
                                            tint = if (hiddenCount > 0) ObsidianColors.ElectricViolet else ObsidianColors.TextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (hiddenCount > 0) "$hiddenCount hidden" else "Filter",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (hiddenCount > 0) ObsidianColors.ElectricViolet else ObsidianColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (hiddenCount > 0) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(role = Role.Button) { viewModel.clearExcludedCategories() },
                                        shape = RoundedCornerShape(999.dp),
                                        color = ObsidianColors.JadeElevated,
                                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                                    ) {
                                        Text(
                                            text = "Reset",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = ObsidianColors.EmeraldPrimary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    ObsidianSegmentedPill(
                        options = listOf(
                            DashboardChartTab.TREND to "Trend",
                            DashboardChartTab.CATEGORIES to "Categories",
                            DashboardChartTab.AVERAGES to "Averages"
                        ),
                        selected = state.activeChartTab,
                        onSelect = { viewModel.setActiveChartTab(it) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    when (state.activeChartTab) {
                        DashboardChartTab.TREND -> TrendBarChart(
                            trendData = summary?.trendData.orEmpty(),
                            isPrivacyMode = false
                        )
                        DashboardChartTab.CATEGORIES -> CategoryDonutChart(
                            categories = summary?.filteredCategorySpends.orEmpty(),
                            isPrivacyMode = false
                        )
                        DashboardChartTab.AVERAGES -> CategoryAveragesList(
                            averages = summary?.averages.orEmpty(),
                            isPrivacyMode = false
                        )
                    }
                }
            }

            // 2-Column Mini Insight Cards: Recurring Commitments + Spending Pace
            item(key = "insights_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val rec = state.recurringSummary
                    ObsidianSurfaceCard(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.Button, onClick = onNavigateToRecurring),
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = ObsidianColors.ElectricViolet,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if ((rec?.monthlyIncome ?: 0.0) > 0.0) {
                                    "In ${FinanceMath.formatPhpCurrency(rec?.monthlyIncome ?: 0.0, compact = true)}"
                                } else {
                                    "Ess + Wants"
                                },
                                style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.ElectricViolet,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Recurring",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = FinanceMath.formatPhpCurrency(
                                amount = rec?.monthlyExpenses ?: 0.0,
                                compact = true
                            ),
                            style = MonoStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val nextLabel = rec?.nextItem?.description?.takeIf { it.isNotBlank() }
                            ?: rec?.nextItem?.categories?.name
                            ?: "No upcoming"
                        val nextDate = FinanceMath.formatDateDisplay(rec?.nextDueDate, "MMM dd")
                        Text(
                            text = if (nextDate.isNotBlank()) "$nextDate · $nextLabel" else nextLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Spending Pace Mini Card
                    val pace = state.paceSummary
                    val deltaColor = when (pace?.deltaTone) {
                        PaceDeltaTone.UP -> ObsidianColors.Danger
                        PaceDeltaTone.DOWN -> ObsidianColors.EmeraldPrimary
                        else -> ObsidianColors.TextSecondary
                    }
                    ObsidianSurfaceCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrendingUp,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(deltaColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = pace?.deltaText ?: "Steady",
                                    style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    color = deltaColor,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Spending Pace",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = FinanceMath.formatPhpCurrency(
                                amount = pace?.latest ?: 0.0,
                                compact = true
                            ),
                            style = MonoStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        SpendingPaceSparkline(
                            trendData = summary?.trendData.orEmpty(),
                            modifier = Modifier.height(40.dp)
                        )
                    }
                }
            }

            // Debts Shortcut Card (Two-Way: Owed to Me & I Owe)
            item(key = "debts_shortcut") {
                ObsidianSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onNavigateToDebts),
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (state.overdueDebtCount > 0) {
                                                ObsidianColors.Danger.copy(alpha = 0.16f)
                                            } else {
                                                ObsidianColors.Warning.copy(alpha = 0.16f)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Handshake,
                                        contentDescription = null,
                                        tint = if (state.overdueDebtCount > 0) ObsidianColors.Danger else ObsidianColors.Warning,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "Debts & IOUs",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            state.overdueDebtCount > 0 ->
                                                "${state.openDebtCount} open · ${state.overdueDebtCount} overdue"
                                            state.openDebtCount > 0 ->
                                                "${state.openDebtCount} open"
                                            else -> "All settled"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (state.overdueDebtCount > 0) {
                                            ObsidianColors.Danger
                                        } else {
                                            ObsidianColors.TextSecondary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Debts",
                                tint = ObsidianColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ObsidianColors.JadeElevated)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Owed to Me",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextMuted,
                                    maxLines = 1
                                )
                                Text(
                                    text = FinanceMath.formatPhpCurrency(
                                        amount = state.openOwedToMeTotal,
                                        compact = state.openOwedToMeTotal >= 1_000_000.0
                                    ),
                                    style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    color = if (state.openOwedToMeTotal > 0.0) {
                                        ObsidianColors.EmeraldBright
                                    } else {
                                        ObsidianColors.TextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ObsidianColors.JadeElevated)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "I Owe",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextMuted,
                                    maxLines = 1
                                )
                                Text(
                                    text = FinanceMath.formatPhpCurrency(
                                        amount = state.openIOweTotal,
                                        compact = state.openIOweTotal >= 1_000_000.0
                                    ),
                                    style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    color = if (state.openIOweTotal > 0.0) {
                                        ObsidianColors.Warning
                                    } else {
                                        ObsidianColors.TextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Recent Transactions Card (up to 5 items)
            item(key = "recent_tx") {
                ObsidianSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Transactions",
                            style = MaterialTheme.typography.titleLarge,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onNavigateToExpenses,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "View all",
                                style = MaterialTheme.typography.labelLarge,
                                color = ObsidianColors.EmeraldPrimary
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    if (state.recentTransactions.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No transactions recorded this month",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObsidianColors.TextMuted
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        state.recentTransactions.take(5).forEachIndexed { idx, item ->
                            RecentTxRow(
                                item = item,
                                isPrivacyMode = false
                            )
                            if (idx < state.recentTransactions.take(5).lastIndex) {
                                HorizontalDivider(
                                    color = ObsidianColors.Hairline,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // Category Exclusion Filter Bottom Sheet
    if (showCategoryFilterSheet) {
        CategoryExclusionSheet(
            categories = state.categories,
            excludedIds = state.excludedCategoryIds,
            onToggle = { viewModel.toggleExcludedCategory(it) },
            onClearAll = { viewModel.clearExcludedCategories() },
            onDismiss = { showCategoryFilterSheet = false }
        )
    }

    // Emergency Fund Settings Sheet
    if (showEmergencySheet) {
        EmergencyFundSheet(
            settings = state.budgetSettings,
            moneyLeftToAllocate = budgetPlan?.moneyLeftToAllocate ?: 0.0,
            onDismiss = { showEmergencySheet = false },
            onSave = { mode, value, balance, target, spilloverPct, groceryBudget, utilitiesBudget, wantsSweepMode, onComplete ->
                viewModel.saveBudgetSettings(
                    emergencyMode = mode,
                    emergencyValue = value,
                    emergencyCurrentBalance = balance,
                    emergencyTarget = target,
                    defaultSpilloverWantsPct = spilloverPct,
                    groceryBudget = groceryBudget,
                    utilitiesBudget = utilitiesBudget,
                    wantsSweepMode = wantsSweepMode,
                    onComplete = onComplete
                )
            }
        )
    }

    // Bucket Transfer Sheet
    if (showTransferSheet && budgetPlan != null) {
        BucketTransferSheet(
            plan = budgetPlan,
            sinkingFunds = state.sinkingFunds,
            recentTransfers = budgetPlan.monthBucketTransfers,
            onDismiss = { showTransferSheet = false },
            onAddTransfer = { transferDate, fromBucket, fromFundId, toBucket, toFundId, amount, note, onComplete ->
                viewModel.addBucketTransfer(
                    transferDate = transferDate,
                    fromBucket = fromBucket,
                    fromSinkingFundId = fromFundId,
                    toBucket = toBucket,
                    toSinkingFundId = toFundId,
                    amount = amount,
                    note = note,
                    onComplete = onComplete
                )
            },
            onDeleteTransfer = { id, onComplete ->
                viewModel.deleteBucketTransfer(id, onComplete)
            }
        )
    }

    // Add / Edit Sinking Fund Sheet
    if (showSinkingForm) {
        SinkingFundFormSheet(
            editingFund = editingSinkingFund,
            selectedYear = state.selectedYear,
            selectedMonth = state.selectedMonth,
            onDismiss = {
                showSinkingForm = false
                editingSinkingFund = null
            },
            onSave = { name, targetAmount, savedAmount, targetDate, cadence, monthlyOverride, isActive, startDate, onComplete ->
                val current = editingSinkingFund
                if (current == null) {
                    viewModel.addSinkingFund(
                        name = name,
                        targetAmount = targetAmount,
                        savedAmount = savedAmount,
                        targetDate = targetDate,
                        cadence = cadence,
                        monthlyOverride = monthlyOverride,
                        startDate = startDate,
                        onComplete = onComplete
                    )
                } else {
                    viewModel.updateSinkingFund(
                        id = current.id,
                        name = name,
                        targetAmount = targetAmount,
                        savedAmount = savedAmount,
                        targetDate = targetDate,
                        cadence = cadence,
                        monthlyOverride = monthlyOverride,
                        isActive = isActive,
                        startDate = startDate,
                        onComplete = onComplete
                    )
                }
            },
            onDelete = { id -> viewModel.deleteSinkingFund(id) }
        )
    }

    // Quick Top-Up Sinking Fund Sheet
    topUpFund?.let { fund ->
        SinkingFundTopUpSheet(
            fund = fund,
            onDismiss = { topUpFund = null },
            onConfirm = { newSavedAmount, onComplete ->
                viewModel.updateSinkingFund(
                    id = fund.id,
                    name = fund.name,
                    targetAmount = fund.targetAmount,
                    savedAmount = newSavedAmount,
                    targetDate = fund.targetDate,
                    cadence = fund.cadence,
                    monthlyOverride = fund.monthlyOverride,
                    isActive = fund.isActive,
                    startDate = fund.startDate,
                    onComplete = onComplete
                )
            }
        )
    }

    // Flexible Monthly Log Sheet ("Mark Received" / "Mark Paid")
    loggingFlexibleItem?.let { item ->
        FlexibleRecurringLogSheet(
            item = item,
            paymentMethods = state.paymentMethods,
            selectedYear = state.selectedYear,
            selectedMonth = state.selectedMonth,
            isSaving = state.isSavingExpense,
            onDismiss = { loggingFlexibleItem = null },
            onConfirm = { amount, dateStr, paymentMethodId, onComplete ->
                viewModel.logFlexibleRecurring(
                    rule = item.rule,
                    amount = amount,
                    dateStr = dateStr,
                    paymentMethodId = paymentMethodId,
                    onComplete = onComplete
                )
            }
        )
    }

    // Quick-Add Expense Sheet
    if (quickAddType == "expense") {
        ExpenseFormSheet(
            editingExpense = null,
            wallets = state.wallets,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            variableBillRules = budgetPlan?.variableBills?.map { it.rule }.orEmpty(),
            sinkingFunds = state.sinkingFunds,
            utilitiesBudgetActive = budgetPlan?.utilitiesBudgetActive == true,
            keywordStats = state.keywordStats,
            usageSummaries = state.usageSummaries,
            autoSortCategories = state.autoSortCategories,
            defaultDate = null,
            isSaving = state.isSavingExpense,
            onDismiss = { quickAddType = null },
            onSave = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId ->
                viewModel.quickAddExpense(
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
                ) { ok ->
                    if (ok) quickAddType = null
                }
            },
            onSaveAnother = { walletId, categoryId, paymentMethodId, amount, description, expenseDate, installmentMonths, expenseClass, variableBillId, useEmergencyFund, sinkingFundId, onResult ->
                viewModel.quickAddExpense(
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
                        quickAddType = null
                    }
                }
            }
        )
    }

    // Quick-Add or In-Place Assign Income Sheet
    val currentEditingIncome = editingIncome
    if (quickAddType == "income" || currentEditingIncome != null) {
        IncomeFormSheet(
            editingIncome = currentEditingIncome,
            wallets = state.wallets,
            sinkingFunds = state.sinkingFunds,
            defaultDate = null,
            onDismiss = {
                quickAddType = null
                editingIncome = null
            },
            onSave = { walletId, amount, description, incomeDate, budgetAllocation, sinkingFundId, allocationSplits ->
                if (currentEditingIncome != null) {
                    viewModel.updateIncome(
                        id = currentEditingIncome.id,
                        walletId = walletId,
                        amount = amount,
                        description = description,
                        incomeDate = incomeDate,
                        recurringId = currentEditingIncome.recurringId,
                        budgetAllocation = budgetAllocation,
                        sinkingFundId = sinkingFundId,
                        allocationSplits = allocationSplits
                    ) { ok ->
                        if (ok) editingIncome = null
                    }
                    } else {
                    viewModel.quickAddIncome(
                        walletId = walletId,
                        amount = amount,
                        description = description,
                        incomeDate = incomeDate,
                        budgetAllocation = budgetAllocation,
                        sinkingFundId = sinkingFundId,
                        allocationSplits = allocationSplits
                    ) { ok ->
                        if (ok) quickAddType = null
                    }
                }
            },
            onSaveAnother = { walletId, amount, description, incomeDate, budgetAllocation, sinkingFundId, allocationSplits ->
                viewModel.quickAddIncome(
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

    if (showStatementsSheet) {
        val creditCards = state.paymentMethods.filter { it.type.equals("credit", ignoreCase = true) }
        CreditCardStatementsSheet(
            cards = creditCards,
            statementsByCard = state.creditCardStatements,
            initialCardId = selectedStatementCardId,
            categories = state.categories,
            onSaveDueOverride = { card, key, dueYmd, paid, estimated, onComplete ->
                viewModel.saveStatementDueOverride(
                    card = card,
                    statementKey = key,
                    dueDateYmd = dueYmd,
                    paid = paid,
                    estimated = estimated,
                    onComplete = onComplete
                )
            },
            onClearDueOverride = { card, key, keepPaid, onComplete ->
                if (!keepPaid) {
                    viewModel.saveStatementDueOverride(
                        card = card,
                        statementKey = key,
                        dueDateYmd = null,
                        paid = null,
                        estimated = false,
                        onComplete = onComplete
                    )
                } else {
                    val nextOverrides = card.statementDueOverrides.toMutableMap().apply {
                        put(key, StatementDueOverride(dueDate = null, paid = true, estimated = false))
                    }
                    viewModel.savePaymentMethodBilling(
                        cardId = card.id,
                        statementCutoffDay = card.statementCutoffDay,
                        dueDaysAfterCutoff = card.dueDaysAfterCutoff,
                        paymentDueDay = card.paymentDueDay,
                        statementDueOverrides = nextOverrides,
                        onComplete = onComplete
                    )
                }
            },
            onTogglePaid = { card, key, paid, onComplete ->
                viewModel.toggleStatementPaid(
                    card = card,
                    statementKey = key,
                    paid = paid,
                    onComplete = onComplete
                )
            },
            onDismiss = { showStatementsSheet = false }
        )
    }

    val closeoutSummary = state.monthCloseoutSummary
    if (showCloseoutSheet && closeoutSummary != null) {
        MonthCloseoutSheet(
            summary = closeoutSummary,
            sinkingFunds = state.sinkingFunds,
            wantsSweepMode = state.budgetSettings.wantsSweepMode,
            onToggleVariableBillSettled = { ruleId, nextSettled ->
                viewModel.toggleVariableBillSettled(ruleId, nextSettled)
            },
            onLockProjectedEf = { amount, transferDate, onComplete ->
                viewModel.lockMonthlyEfIntoSettled(
                    amount = amount,
                    transferDate = transferDate,
                    onComplete = onComplete
                )
            },
            onSweepLeftover = { transferDate, fromBucket, toBucket, toSinkingFundId, amount, note, onComplete ->
                viewModel.addBucketTransfer(
                    transferDate = transferDate,
                    fromBucket = fromBucket,
                    toBucket = toBucket,
                    toSinkingFundId = toSinkingFundId,
                    amount = amount,
                    note = note,
                    onComplete = onComplete
                )
            },
            onDismiss = { showCloseoutSheet = false }
        )
    }

    if (showForecastSheet && budgetPlan != null) {
        BudgetForecastSheet(
            planYear = budgetPlan.year,
            planMonth = budgetPlan.month,
            onComputeForecast = { startY, startM, count ->
                viewModel.computeForecast(startY, startM, count)
            },
            onDismiss = { showForecastSheet = false }
        )
    }
}

@Composable
private fun SchemaMigrationBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.Warning.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = ObsidianColors.Warning,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Text(
                text = "Run supabase/migrations/20261201_v2_budget_sinking_calendar.sql in Supabase SQL Editor before saving new budget or sinking fund settings.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Warning
            )
        }
    }
}

@Composable
private fun CashOnHandCard(
    cashOnHand: CashOnHandSummary,
    isPrivacyMode: Boolean,
    onQuickAdd: (type: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var cashMode by remember { mutableStateOf("this_month") }
    val isAllTime = cashMode == "all_time"
    val activePeriod = if (isAllTime) cashOnHand.allTime else cashOnHand.thisMonth
    val balance = activePeriod.balance

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(ObsidianColors.EmeraldPrimary.copy(alpha = 0.85f))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(ObsidianColors.EmeraldPrimary)
                        )
                        Text(
                            text = "Cash on Hand",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (activePeriod.hasUnpostedRecurring) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ObsidianColors.ElectricViolet.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Incl. recurring",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.ElectricViolet,
                                maxLines = 1
                            )
                        }
                    }
                }

                ObsidianSegmentedPill(
                    options = listOf(
                        "this_month" to "This Month",
                        "all_time" to "All Time"
                    ),
                    selected = cashMode,
                    onSelect = { cashMode = it },
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ObsidianColors.JadeSurface
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isAllTime) "ALL-TIME BALANCE" else "THIS MONTH BALANCE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ObsidianColors.TextMuted,
                        maxLines = 1
                    )
                    Text(
                        text = FinanceMath.formatPhpCurrency(
                            amount = balance,
                            masked = isPrivacyMode
                        ),
                        style = MonoStyle.copy(
                            fontSize = 31.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.8).sp
                        ),
                        color = when {
                            isPrivacyMode -> ObsidianColors.TextSecondary
                            balance < 0 -> ObsidianColors.Danger
                            else -> ObsidianColors.TextPrimary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianColors.JadeSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isAllTime) "All-Time Inflow" else "This Month Inflow",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = FinanceMath.formatPhpCurrency(
                                amount = activePeriod.inflow,
                                compact = activePeriod.inflow >= 1_000_000.0,
                                masked = isPrivacyMode
                            ),
                            style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isAllTime) "All-Time Outflow" else "This Month Outflow",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = FinanceMath.formatPhpCurrency(
                                amount = activePeriod.outflow,
                                compact = activePeriod.outflow >= 1_000_000.0,
                                masked = isPrivacyMode
                            ),
                            style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.Danger,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onQuickAdd("expense") },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.Danger.copy(alpha = 0.10f),
                            contentColor = ObsidianColors.Danger
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Expense",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }

                    EmeraldPrimaryButton(
                        text = "Income",
                        icon = Icons.Rounded.Add,
                        onClick = { onQuickAdd("income") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WantsBudgetHeroCard(
    plan: BudgetPlanSummary,
    isPrivacyMode: Boolean
) {
    val leftColor = if (isPrivacyMode) {
        ObsidianColors.TextSecondary
    } else if (plan.wantsLeftMonth < 0.0) {
        ObsidianColors.Danger
    } else {
        ObsidianColors.EmeraldPrimary
    }
    val progress = if (plan.wantsAllowance > 0.0) {
        (plan.wantsCommittedAndSpent / plan.wantsAllowance).toFloat().coerceIn(0f, 1f)
    } else if (plan.wantsCommittedAndSpent > 0.0) {
        1f
    } else {
        0f
    }
    val (statusLabel, statusColor) = when {
        plan.wantsLeftMonth < 0.0 -> "Over Wants" to ObsidianColors.Danger
        plan.isCurrentMonth && plan.isOverThisWeek -> "Over This Week" to ObsidianColors.Danger
        plan.isCurrentMonth && plan.isOverToday -> "Over Today" to ObsidianColors.Warning
        else -> "On Track" to ObsidianColors.EmeraldPrimary
    }

    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Wants Budget",
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(ObsidianColors.JadeElevated)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${plan.remainingDaysInMonth}d remaining",
                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Left This Month",
            style = MaterialTheme.typography.labelSmall,
            color = ObsidianColors.TextMuted
        )
        Text(
            text = FinanceMath.formatPhpCurrency(plan.wantsLeftMonth, masked = isPrivacyMode),
            style = MonoStyle.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
            color = leftColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = if (plan.wantsLeftMonth < 0.0) ObsidianColors.Danger else ObsidianColors.EmeraldPrimary,
            trackColor = ObsidianColors.JadeElevated
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${FinanceMath.formatPhpCurrency(plan.wantsCommittedAndSpent, compact = true, masked = isPrivacyMode)} used/committed of ${FinanceMath.formatPhpCurrency(plan.wantsAllowance, compact = true, masked = isPrivacyMode)} allowance",
            style = MaterialTheme.typography.bodySmall,
            color = ObsidianColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
        Spacer(modifier = Modifier.height(12.dp))

        if (plan.isCurrentMonth) {
            val todayChipText = if (plan.isOverToday) {
                "Over ${FinanceMath.formatPhpCurrency(abs(plan.todayWantsRemaining), compact = true, masked = isPrivacyMode)}"
            } else {
                "${FinanceMath.formatPhpCurrency(plan.todayWantsRemaining, compact = true, masked = isPrivacyMode)} left"
            }
            val todayChipColor = if (plan.isOverToday) ObsidianColors.Danger else ObsidianColors.EmeraldPrimary
            val todayProgress = when {
                plan.todaySafeBudget <= 0.0 && plan.wantsSpentToday > 0.0 -> 1f
                plan.todaySafeBudget > 0.0 -> (plan.wantsSpentToday / plan.todaySafeBudget).toFloat().coerceIn(0f, 1f)
                else -> 0f
            }
            val todayCaption = "Spent ${FinanceMath.formatPhpCurrency(plan.wantsSpentToday, compact = true, masked = isPrivacyMode)} of ${FinanceMath.formatPhpCurrency(plan.todaySafeBudget, compact = true, masked = isPrivacyMode)} limit"

            val weekRangeLabel = remember(plan.weekStartYmd, plan.weekEndYmd) {
                val start = FinanceMath.parseLocalDate(plan.weekStartYmd)
                val end = FinanceMath.parseLocalDate(plan.weekEndYmd)
                if (start != null && end != null) {
                    val startMon = start.format(DateTimeFormatter.ofPattern("MMM", Locale.US))
                    if (start.month == end.month) {
                        "$startMon ${start.dayOfMonth}–${end.dayOfMonth}"
                    } else {
                        val endMon = end.format(DateTimeFormatter.ofPattern("MMM", Locale.US))
                        "$startMon ${start.dayOfMonth}–$endMon ${end.dayOfMonth}"
                    }
                } else {
                    "Mon–Sun"
                }
            }
            val weekChipText = if (plan.isOverThisWeek) "Over" else weekRangeLabel
            val weekChipColor = if (plan.isOverThisWeek) ObsidianColors.Danger else ObsidianColors.TextSecondary
            val weekProgress = when {
                plan.weekSafeBudget <= 0.0 && plan.wantsSpentThisWeek > 0.0 -> 1f
                plan.weekSafeBudget > 0.0 -> (plan.wantsSpentThisWeek / plan.weekSafeBudget).toFloat().coerceIn(0f, 1f)
                else -> 0f
            }
            val weekCaption = "Spent ${FinanceMath.formatPhpCurrency(plan.wantsSpentThisWeek, compact = true, masked = isPrivacyMode)} of ${FinanceMath.formatPhpCurrency(plan.weekSafeBudget, compact = true, masked = isPrivacyMode)} wk limit"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WantsPacingTile(
                    title = "Today",
                    chipText = todayChipText,
                    chipColor = todayChipColor,
                    remainingAmount = plan.todayWantsRemaining,
                    progress = todayProgress,
                    isOver = plan.isOverToday,
                    caption = todayCaption,
                    isPrivacyMode = isPrivacyMode,
                    modifier = Modifier.weight(1f)
                )
                WantsPacingTile(
                    title = "This Week",
                    chipText = weekChipText,
                    chipColor = weekChipColor,
                    remainingAmount = plan.wantsLeftThisWeek,
                    progress = weekProgress,
                    isOver = plan.isOverThisWeek,
                    caption = weekCaption,
                    isPrivacyMode = isPrivacyMode,
                    modifier = Modifier.weight(1f)
                )
            }

            if (plan.remainingDaysAfterToday > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tomorrow+ Pace: ${FinanceMath.formatPhpCurrency(plan.wantsPerDayAfterToday, masked = isPrivacyMode)}/day",
                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = when {
                        isPrivacyMode -> ObsidianColors.TextSecondary
                        plan.wantsPerDayAfterToday < 0.0 -> ObsidianColors.Danger
                        else -> ObsidianColors.TextSecondary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PacingMiniMetric(
                    label = "Safe / Day",
                    amount = plan.wantsPerDay,
                    isPrivacyMode = isPrivacyMode,
                    modifier = Modifier.weight(1f)
                )
                PacingMiniMetric(
                    label = "Safe / Week",
                    amount = plan.wantsPerWeek,
                    isPrivacyMode = isPrivacyMode,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WantsPacingTile(
    title: String,
    chipText: String,
    chipColor: Color,
    remainingAmount: Double,
    progress: Float,
    isOver: Boolean,
    caption: String,
    isPrivacyMode: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianColors.JadeElevated)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chipColor.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = chipText,
                    style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = FinanceMath.formatPhpCurrency(remainingAmount, masked = isPrivacyMode),
            style = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
            color = when {
                isPrivacyMode -> ObsidianColors.TextSecondary
                isOver || remainingAmount < 0.0 -> ObsidianColors.Danger
                else -> ObsidianColors.TextPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = if (isOver) ObsidianColors.Danger else ObsidianColors.EmeraldPrimary,
            trackColor = ObsidianColors.JadeSurface
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 15.sp),
            color = ObsidianColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PacingMiniMetric(
    label: String,
    amount: Double,
    isPrivacyMode: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianColors.JadeElevated)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ObsidianColors.TextMuted,
            maxLines = 1
        )
        Text(
            text = FinanceMath.formatPhpCurrency(amount, masked = isPrivacyMode),
            style = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
            color = when {
                isPrivacyMode -> ObsidianColors.TextSecondary
                amount < 0.0 -> ObsidianColors.Danger
                else -> ObsidianColors.TextPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyLeftBreakdownCard(
    plan: BudgetPlanSummary,
    isPrivacyMode: Boolean,
    onConfigureEmergency: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenForecast: () -> Unit,
    onOpenCloseout: (() -> Unit)? = null,
    onLockMonthlyEf: () -> Unit
) {
    val settings = plan.budgetSettings
    val emergencyBadge = if (settings.emergencyMode.equals("fixed", ignoreCase = true)) {
        "Fixed"
    } else {
        "${settings.emergencyValue.roundToInt()}%"
    }
    val settledEfStr = FinanceMath.formatPhpCurrency(plan.settledEmergencyBalance, masked = isPrivacyMode)
    val projectedEfStr = FinanceMath.formatPhpCurrency(plan.projectedEmergencyBalance, masked = isPrivacyMode)
    val emergencyGoalCaption = buildString {
        append("Settled EF: $settledEfStr")
        if (settings.emergencyTarget > 0.0) {
            append(" / ${FinanceMath.formatPhpCurrency(settings.emergencyTarget, compact = true, masked = isPrivacyMode)}")
        }
        append(" · Projected: $projectedEfStr")
    }
    val spilloverToEf = plan.emergencyBreakdown.filter { it.kind == "spillover" }.sumOf { it.amount }
    val autoSweepToEf = plan.priorMonthAutoSweep.toEmergency
    val emergencyReserveSplitNote = if (autoSweepToEf > 0.0 || spilloverToEf > 0.0) {
        val baseModeLabel = if (settings.emergencyMode.equals("fixed", ignoreCase = true)) "Fixed" else "Base"
        buildList {
            add("$baseModeLabel ${FinanceMath.formatPhpCurrency(plan.baseEmergencyAllocation, compact = true, masked = isPrivacyMode)}")
            if (spilloverToEf > 0.0) {
                add("+ ${FinanceMath.formatPhpCurrency(spilloverToEf, compact = true, masked = isPrivacyMode)} Spillover")
            }
            if (autoSweepToEf > 0.0) {
                add("+ ${FinanceMath.formatPhpCurrency(autoSweepToEf, compact = true, masked = isPrivacyMode)} Auto-Sweep")
            }
        }.joinToString(" ")
    } else {
        null
    }
    val hasEmergencyActivity = plan.monthDirectEmergencyIncome > 0.0 ||
        plan.monthEmergencyFundSpent > 0.0 ||
        plan.emergencyAllocation > 0.0 ||
        plan.monthEfTransferItems.isNotEmpty()
    val canExpandEmergency = plan.emergencyBreakdown.isNotEmpty() ||
        plan.emergencySourceBreakdown.isNotEmpty() ||
        plan.emergencyDirectItems.isNotEmpty() ||
        plan.emergencyFundSpentItems.isNotEmpty() ||
        plan.monthEfTransferItems.isNotEmpty() ||
        hasEmergencyActivity ||
        plan.settledEmergencyBalance != 0.0 ||
        plan.projectedEmergencyBalance != 0.0

    var expandedKey by remember { mutableStateOf<String?>(null) }

    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Budget",
                style = MaterialTheme.typography.titleLarge,
                color = ObsidianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onOpenForecast),
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianColors.ElectricViolet.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Forecast",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.ElectricViolet,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (onOpenCloseout != null) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button, onClick = onOpenCloseout),
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Close Month",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onOpenTransfer),
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Transfer",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        WaterfallLine(
            label = "Budget Income",
            subtitle = null,
            amountText = FinanceMath.formatPhpCurrency(plan.plannedIncome, masked = isPrivacyMode),
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
            breakdown = plan.incomeBreakdown,
            isExpanded = expandedKey == "income",
            onToggleExpand = { expandedKey = if (expandedKey == "income") null else "income" },
            isPrivacyMode = isPrivacyMode
        )

        WaterfallLine(
            label = "Minus Essential Commitments",
            subtitle = null,
            amountText = "-${FinanceMath.formatPhpCurrency(plan.committedEssentials, masked = isPrivacyMode)}",
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
            breakdown = plan.essentialBreakdown,
            isExpanded = expandedKey == "essentials",
            onToggleExpand = { expandedKey = if (expandedKey == "essentials") null else "essentials" },
            isPrivacyMode = isPrivacyMode
        )

        WaterfallLine(
            label = "Minus Sinking Funds",
            subtitle = null,
            amountText = "-${FinanceMath.formatPhpCurrency(plan.sinkingFundMonthly, masked = isPrivacyMode)}",
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.ElectricViolet,
            breakdown = plan.sinkingBreakdown,
            isExpanded = expandedKey == "sinking",
            onToggleExpand = { expandedKey = if (expandedKey == "sinking") null else "sinking" },
            isPrivacyMode = isPrivacyMode
        )

        val grocerySpentText = FinanceMath.formatPhpCurrency(plan.grocerySpent, masked = isPrivacyMode)
        val groceryBaseExtraPrefix = buildList {
            if (plan.extraGroceryIncome > 0.0 || plan.monthGroceryTransferNet != 0.0) {
                add("Base ${FinanceMath.formatPhpCurrency(plan.groceryBudget, compact = true, masked = isPrivacyMode)}")
            }
            if (plan.extraGroceryIncome > 0.0) {
                add("+${FinanceMath.formatPhpCurrency(plan.extraGroceryIncome, compact = true, masked = isPrivacyMode)} extra")
            }
            if (plan.monthGroceryTransferNet != 0.0) {
                val sign = if (plan.monthGroceryTransferNet > 0.0) "+" else ""
                add("$sign${FinanceMath.formatPhpCurrency(plan.monthGroceryTransferNet, compact = true, masked = isPrivacyMode)} xfer")
            }
        }.joinToString(" ").let { if (it.isNotEmpty()) "$it · " else "" }
        val grocerySubtext = if (plan.groceryOverage > 0.0) {
            val groceryOverText = FinanceMath.formatPhpCurrency(plan.groceryOverage, masked = isPrivacyMode)
            "$groceryBaseExtraPrefix$grocerySpentText spent · $groceryOverText over → Wants"
        } else {
            val groceryLeftText = FinanceMath.formatPhpCurrency(plan.groceryRemaining, masked = isPrivacyMode)
            "$groceryBaseExtraPrefix$grocerySpentText spent · $groceryLeftText left"
        }
        WaterfallLine(
            label = "- Grocery Budget",
            subtitle = grocerySubtext,
            subtitleColor = if (plan.groceryOverage > 0.0 && !isPrivacyMode) {
                ObsidianColors.Danger
            } else {
                ObsidianColors.TextSecondary
            },
            amountText = "-${FinanceMath.formatPhpCurrency(plan.groceryBudget, masked = isPrivacyMode)}",
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
            breakdown = plan.directGroceryItems,
            isExpanded = expandedKey == "grocery",
            onToggleExpand = if (plan.directGroceryItems.isNotEmpty()) {
                { expandedKey = if (expandedKey == "grocery") null else "grocery" }
            } else null,
            isPrivacyMode = isPrivacyMode
        )

        if (plan.utilitiesBudgetActive || plan.utilitiesBudget > 0.0) {
            val utilSpentText = FinanceMath.formatPhpCurrency(plan.utilitiesSpent, masked = isPrivacyMode)
            val utilBaseExtraPrefix = buildList {
                if (plan.extraUtilitiesIncome > 0.0 || plan.monthUtilitiesTransferNet != 0.0) {
                    add("Base ${FinanceMath.formatPhpCurrency(plan.utilitiesBudget, compact = true, masked = isPrivacyMode)}")
                }
                if (plan.extraUtilitiesIncome > 0.0) {
                    add("+${FinanceMath.formatPhpCurrency(plan.extraUtilitiesIncome, compact = true, masked = isPrivacyMode)} extra")
                }
                if (plan.monthUtilitiesTransferNet != 0.0) {
                    val sign = if (plan.monthUtilitiesTransferNet > 0.0) "+" else ""
                    add("$sign${FinanceMath.formatPhpCurrency(plan.monthUtilitiesTransferNet, compact = true, masked = isPrivacyMode)} xfer")
                }
            }.joinToString(" ").let { if (it.isNotEmpty()) "$it · " else "" }
            val utilSubtext = if (plan.utilitiesOverage > 0.0) {
                val utilOverText = FinanceMath.formatPhpCurrency(plan.utilitiesOverage, masked = isPrivacyMode)
                "$utilBaseExtraPrefix$utilSpentText spent · $utilOverText over → Wants"
            } else {
                val utilLeftText = FinanceMath.formatPhpCurrency(plan.utilitiesRemaining, masked = isPrivacyMode)
                "$utilBaseExtraPrefix$utilSpentText spent · $utilLeftText left"
            }
            val utilBreakdown = plan.directUtilitiesItems + plan.utilitiesSpentItems
            WaterfallLine(
                label = "- Utilities / Bills Budget",
                subtitle = utilSubtext,
                subtitleColor = if (plan.utilitiesOverage > 0.0 && !isPrivacyMode) {
                    ObsidianColors.Danger
                } else {
                    ObsidianColors.TextSecondary
                },
                amountText = "-${FinanceMath.formatPhpCurrency(plan.utilitiesBudget, masked = isPrivacyMode)}",
                amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
                breakdown = utilBreakdown,
                isExpanded = expandedKey == "utilities",
                onToggleExpand = if (utilBreakdown.isNotEmpty()) {
                    { expandedKey = if (expandedKey == "utilities") null else "utilities" }
                } else null,
                isPrivacyMode = isPrivacyMode
            )
        }

        HorizontalDivider(
            color = ObsidianColors.Hairline,
            thickness = 1.dp,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        WaterfallLine(
            label = "Equals Left to Allocate",
            subtitle = null,
            amountText = FinanceMath.formatPhpCurrency(plan.moneyLeftToAllocate, masked = isPrivacyMode),
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
            emphasized = true
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (canExpandEmergency) {
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    expandedKey = if (expandedKey == "emergency") null else "emergency"
                                }
                        } else {
                            Modifier
                        }
                    )
                    .padding(vertical = 6.dp)
            ) {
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
                            text = "Minus Emergency Fund",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = emergencyBadge,
                                style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldPrimary,
                                maxLines = 1
                            )
                        }
                        if (canExpandEmergency) {
                            Icon(
                                imageVector = if (expandedKey == "emergency") {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = "Toggle breakdown",
                                tint = ObsidianColors.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "-${FinanceMath.formatPhpCurrency(plan.emergencyAllocation, masked = isPrivacyMode)}",
                        style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                if (emergencyReserveSplitNote != null) {
                    Text(
                        text = emergencyReserveSplitNote,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = emergencyGoalCaption,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.SkyBlue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasEmergencyActivity || plan.monthEfLockedFromPlan > 0.0) {
                    val parts = buildList {
                        if (plan.monthEmergencyPlanRemaining > 0.0) {
                            add("Planned remaining: ${FinanceMath.formatPhpCurrency(plan.monthEmergencyPlanRemaining, compact = true, masked = isPrivacyMode)}")
                        }
                        if (plan.monthEfLockedFromPlan > 0.0) {
                            add("${FinanceMath.formatPhpCurrency(plan.monthEfLockedFromPlan, compact = true, masked = isPrivacyMode)} locked")
                        }
                        if (plan.monthDirectEmergencyIncome > 0.0) {
                            add("+${FinanceMath.formatPhpCurrency(plan.monthDirectEmergencyIncome, compact = true, masked = isPrivacyMode)} direct")
                        }
                        if (plan.monthEmergencyFundSpent > 0.0) {
                            add("-${FinanceMath.formatPhpCurrency(plan.monthEmergencyFundSpent, compact = true, masked = isPrivacyMode)} used")
                        }
                    }
                    if (parts.isNotEmpty()) {
                        Text(
                            text = parts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (plan.monthEmergencyFundSpent > 0.0 && !isPrivacyMode) {
                                ObsidianColors.Warning
                            } else {
                                ObsidianColors.TextSecondary
                            },
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (plan.monthEmergencyPlanRemaining > 0.0) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button, onClick = onLockMonthlyEf),
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Lock into Settled EF (${FinanceMath.formatPhpCurrency(plan.monthEmergencyPlanRemaining, compact = true, masked = isPrivacyMode)})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onConfigureEmergency),
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Configure",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
            if (expandedKey == "emergency" && canExpandEmergency) {
                EmergencyFundBreakdownCard(plan = plan, isPrivacyMode = isPrivacyMode)
            }
        }

        if (plan.priorMonthAutoSweep.total > 0.0) {
            WaterfallLine(
                label = "+ Prior-Month Auto-Sweep",
                subtitle = "+${FinanceMath.formatPhpCurrency(plan.priorMonthAutoSweep.toWants, compact = true, masked = isPrivacyMode)} Wants · +${FinanceMath.formatPhpCurrency(plan.priorMonthAutoSweep.toEmergency, compact = true, masked = isPrivacyMode)} EF",
                amountText = "+${FinanceMath.formatPhpCurrency(plan.priorMonthAutoSweep.total, masked = isPrivacyMode)}",
                amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldBright,
                breakdown = plan.priorMonthAutoSweep.items.map {
                    BudgetBreakdownItem(label = it.label, amount = it.leftover, kind = "autosweep")
                },
                isExpanded = expandedKey == "autoSweep",
                onToggleExpand = { expandedKey = if (expandedKey == "autoSweep") null else "autoSweep" },
                isPrivacyMode = isPrivacyMode
            )
        }

        HorizontalDivider(
            color = ObsidianColors.Hairline,
            thickness = 1.dp,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        WaterfallLine(
            label = "Equals Wants Allowance",
            subtitle = null,
            amountText = FinanceMath.formatPhpCurrency(plan.wantsAllowance, masked = isPrivacyMode),
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
            emphasized = true,
            breakdown = plan.wantsAllowanceBreakdown,
            isExpanded = expandedKey == "wantsAllowance",
            onToggleExpand = {
                expandedKey = if (expandedKey == "wantsAllowance") null else "wantsAllowance"
            },
            isPrivacyMode = isPrivacyMode
        )

        WaterfallLine(
            label = "Minus Wants & Subscriptions",
            subtitle = if (plan.wantsCategoryBreakdown.isNotEmpty()) {
                "Tap to see ${plan.wantsCategoryBreakdown.size} ${if (plan.wantsCategoryBreakdown.size == 1) "category" else "categories"} in Wants"
            } else {
                null
            },
            amountText = "-${FinanceMath.formatPhpCurrency(plan.wantsCommittedAndSpent, masked = isPrivacyMode)}",
            amountColor = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.Warning,
            breakdown = plan.wantsSpentBreakdown,
            isExpanded = expandedKey == "wantsSpent",
            onToggleExpand = { expandedKey = if (expandedKey == "wantsSpent") null else "wantsSpent" },
            isPrivacyMode = isPrivacyMode
        )
        if (expandedKey == "wantsSpent" && plan.wantsCategoryBreakdown.isNotEmpty()) {
            WantsCategorySummaryCard(
                categories = plan.wantsCategoryBreakdown,
                isPrivacyMode = isPrivacyMode
            )
        }

        HorizontalDivider(
            color = ObsidianColors.Hairline,
            thickness = 1.dp,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        WaterfallLine(
            label = "Equals Wants Left",
            subtitle = null,
            amountText = FinanceMath.formatPhpCurrency(plan.wantsLeftMonth, masked = isPrivacyMode),
            amountColor = when {
                isPrivacyMode -> ObsidianColors.TextSecondary
                plan.wantsLeftMonth < 0.0 -> ObsidianColors.Danger
                else -> ObsidianColors.EmeraldPrimary
            },
            emphasized = true
        )
    }
}

@Composable
private fun EmergencyFundBreakdownCard(
    plan: BudgetPlanSummary,
    isPrivacyMode: Boolean
) {
    val baseItem = plan.emergencyBreakdown.firstOrNull { it.kind == "base" }
    val otherItems = plan.emergencyBreakdown.filter { it.kind != "base" }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (baseItem != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = baseItem.label,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = FinanceMath.formatPhpCurrency(baseItem.amount, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                        maxLines = 1
                    )
                }
            }

            if (plan.emergencySourceBreakdown.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "BY INCOME SOURCE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp
                        ),
                        color = ObsidianColors.TextMuted
                    )
                    plan.emergencySourceBreakdown.forEach { src ->
                        val subNote = when {
                            src.allocatableAmount < src.incomeAmount && src.efAmount <= 0.0 && src.allocatableAmount <= 0.0 ->
                                "covered fixed bills"
                            src.allocatableAmount < src.incomeAmount && src.allocatableAmount > 0.0 ->
                                "after fixed bills"
                            else -> null
                        }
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
                                    text = src.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (subNote != null) {
                                    Text(
                                        text = subNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = FinanceMath.formatPhpCurrency(src.efAmount, masked = isPrivacyMode),
                                style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                color = if (src.efAmount > 0.0 && !isPrivacyMode) {
                                    ObsidianColors.EmeraldPrimary
                                } else {
                                    ObsidianColors.TextSecondary
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (plan.emergencyDirectItems.isNotEmpty()) {
                plan.emergencyDirectItems.forEach { direct ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "+ ${direct.label} (Direct/Split)",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPrivacyMode) {
                                "••••••"
                            } else {
                                "+${FinanceMath.formatPhpCurrency(direct.amount)}"
                            },
                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            otherItems.forEach { item ->
                val kindTag = when (item.kind) {
                    "spillover" -> "Saved"
                    "autosweep" -> "Auto-Sweep"
                    else -> ""
                }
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
                            text = item.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (kindTag.isNotEmpty()) {
                            Text(
                                text = kindTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isPrivacyMode) {
                            "••••••"
                        } else {
                            "+${FinanceMath.formatPhpCurrency(item.amount)}"
                        },
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = if (isPrivacyMode) {
                            ObsidianColors.TextSecondary
                        } else {
                            ObsidianColors.EmeraldPrimary
                        },
                        maxLines = 1
                    )
                }
            }

            if (otherItems.isNotEmpty() && baseItem != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total EF Reserve + Sweeps",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = FinanceMath.formatPhpCurrency(plan.emergencyAllocation, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldBright,
                        maxLines = 1
                    )
                }
            }

            if (plan.emergencyFundSpentItems.isNotEmpty()) {
                HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
                Text(
                    text = "Used from EF this month",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.SkyBlue
                )
                plan.emergencyFundSpentItems.forEach { efItem ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${efItem.label} (${efItem.categoryName})",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "-${FinanceMath.formatPhpCurrency(efItem.amount, masked = isPrivacyMode)}",
                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.Danger,
                            maxLines = 1
                        )
                    }
                }
            }

            if (plan.monthEfTransferItems.isNotEmpty()) {
                HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
                Text(
                    text = "EF Bucket Transfers (This Month)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.EmeraldPrimary
                )
                plan.monthEfTransferItems.forEach { tx ->
                    val isInbound = tx.toBucket == FinanceMath.BUCKET_EMERGENCY
                    val peer = if (isInbound) tx.fromBucket else tx.toBucket
                    val sign = if (isInbound) "+" else "-"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isInbound) "From $peer" else "To $peer",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPrivacyMode) "••••••" else "$sign${FinanceMath.formatPhpCurrency(tx.amount)}",
                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = when {
                                isPrivacyMode -> ObsidianColors.TextSecondary
                                isInbound -> ObsidianColors.EmeraldPrimary
                                else -> ObsidianColors.Danger
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settled EF Balance",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = FinanceMath.formatPhpCurrency(plan.settledEmergencyBalance, masked = isPrivacyMode),
                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.SkyBlue,
                    maxLines = 1
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "This Month's Planned EF (Remaining)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = FinanceMath.formatPhpCurrency(plan.monthEmergencyPlanRemaining, masked = isPrivacyMode),
                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary,
                    maxLines = 1
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Projected EF Balance",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = FinanceMath.formatPhpCurrency(plan.projectedEmergencyBalance, masked = isPrivacyMode),
                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.EmeraldBright,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BudgetBreakdownList(
    items: List<BudgetBreakdownItem>,
    isPrivacyMode: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items.forEach { item ->
                val kindTag = when (item.kind) {
                    "expected" -> "Expected"
                    "scheduled" -> "Scheduled"
                    "direct" -> "Direct"
                    "spillover" -> "Saved"
                    "overage" -> "Overage"
                    "variable_bill" -> "Bill"
                    "carryover" -> "Carryover"
                    "autosweep" -> "Auto-Sweep"
                    else -> ""
                }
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
                            text = item.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (kindTag.isNotEmpty()) {
                            Text(
                                text = kindTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = FinanceMath.formatPhpCurrency(item.amount, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = if (item.amount < 0.0 && !isPrivacyMode) {
                            ObsidianColors.Danger
                        } else {
                            ObsidianColors.TextSecondary
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun WaterfallLine(
    label: String,
    subtitle: String?,
    amountText: String,
    amountColor: Color,
    subtitleColor: Color = ObsidianColors.TextSecondary,
    emphasized: Boolean = false,
    breakdown: List<BudgetBreakdownItem> = emptyList(),
    isExpanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    isPrivacyMode: Boolean = false
) {
    val canExpand = breakdown.isNotEmpty() && onToggleExpand != null
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canExpand) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = { onToggleExpand?.invoke() })
                    } else {
                        Modifier
                    }
                )
                .padding(vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = label,
                        style = if (emphasized) {
                            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (canExpand) {
                        Icon(
                            imageVector = if (isExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = "Toggle breakdown",
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = amountText,
                style = MonoStyle.copy(
                    fontSize = if (emphasized) 15.sp else 14.sp,
                    fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = amountColor,
                maxLines = 1
            )
        }
        if (canExpand && isExpanded) {
            BudgetBreakdownList(items = breakdown, isPrivacyMode = isPrivacyMode)
        }
    }
}

@Composable
private fun VariableBillsCard(
    bills: List<VariableBillStatus>,
    isPrivacyMode: Boolean,
    isExpanded: Boolean = true,
    onToggleExpand: () -> Unit = {},
    onToggleSettled: (recurringId: String, nextSettled: Boolean) -> Unit
) {
    val settledCount = bills.count { it.isSettled }
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = ObsidianColors.Warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Variable Bills Tracker",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isExpanded) {
                    Text(
                        text = "$settledCount/${bills.size} settled",
                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (!isExpanded) return@ObsidianSurfaceCard
        Spacer(modifier = Modifier.height(12.dp))

        bills.forEachIndexed { idx, vb ->
            val name = vb.rule.description?.takeIf { it.isNotBlank() }
                ?: vb.rule.categories?.name
                ?: "Variable Bill"
            val ratio = if (vb.cap > 0.0) (vb.actual / vb.cap).toFloat().coerceIn(0f, 1f) else 0f
            val isOver = vb.overage > 0.0

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${FinanceMath.formatPhpCurrency(vb.actual, masked = isPrivacyMode)} of ${FinanceMath.formatPhpCurrency(vb.cap, masked = isPrivacyMode)} cap",
                            style = MonoStyle.copy(fontSize = 12.sp),
                            color = if (isOver && !isPrivacyMode) ObsidianColors.Danger else ObsidianColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                onToggleSettled(vb.rule.id, !vb.isSettled)
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (vb.isSettled) ObsidianColors.JadeElevated else ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(
                            1.dp,
                            if (vb.isSettled) ObsidianColors.HairlineHover else ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (vb.isSettled) "Reopen" else "Mark Settled",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (vb.isSettled) ObsidianColors.TextSecondary else ObsidianColors.EmeraldPrimary
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = when {
                        isOver -> ObsidianColors.Danger
                        vb.isSettled -> ObsidianColors.EmeraldPrimary
                        else -> ObsidianColors.Warning
                    },
                    trackColor = ObsidianColors.JadeElevated
                )

                if (isOver) {
                    Text(
                        text = "Over cap by ${FinanceMath.formatPhpCurrency(vb.overage, masked = isPrivacyMode)} — deducted from Wants immediately",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Danger
                    )
                } else if (vb.isSettled && vb.leftover > 0.0) {
                    Text(
                        text = "Settled: +${FinanceMath.formatPhpCurrency(vb.spilloverToWants, compact = true, masked = isPrivacyMode)} Wants · +${FinanceMath.formatPhpCurrency(vb.spilloverToEmergency, compact = true, masked = isPrivacyMode)} Emergency (${vb.spilloverWantsPct.roundToInt()}/${100 - vb.spilloverWantsPct.roundToInt()})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
            }

            if (idx < bills.lastIndex) {
                HorizontalDivider(
                    color = ObsidianColors.Hairline,
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SinkingFundsCard(
    contributions: List<SinkingFundContribution>,
    allFunds: List<SinkingFund>,
    totalMonthly: Double,
    monthSinkingSpent: Double,
    isPrivacyMode: Boolean,
    isExpanded: Boolean = true,
    onToggleExpand: () -> Unit = {},
    onAddFund: () -> Unit,
    onEditFund: (SinkingFund) -> Unit,
    onTopUpFund: (SinkingFund) -> Unit,
    onToggleActive: (SinkingFund, Boolean) -> Unit
) {
    val pausedFunds = remember(allFunds) { allFunds.filter { !it.isActive } }
    var showPaused by remember { mutableStateOf(false) }

    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sinking Funds",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary
                )
                val subtitleText = buildString {
                    append("Monthly set-aside: ${FinanceMath.formatPhpCurrency(totalMonthly, masked = isPrivacyMode)}")
                    if (monthSinkingSpent > 0.0) {
                        append(" · Spent ${FinanceMath.formatPhpCurrency(monthSinkingSpent, compact = true, masked = isPrivacyMode)}")
                    }
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isExpanded) {
                    TextButton(
                        onClick = onAddFund,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add Fund",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.EmeraldPrimary
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (!isExpanded) return@ObsidianSurfaceCard

        if (contributions.isEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Save monthly for upcoming goals like annual insurance or car maintenance.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.TextMuted
            )
        } else {
            Spacer(modifier = Modifier.height(10.dp))
            contributions.forEachIndexed { idx, contrib ->
                val fund = contrib.fund
                val progress = if (fund.targetAmount > 0.0) {
                    (contrib.effectiveSaved / fund.targetAmount).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                val dateLabel = FinanceMath.formatDateDisplay(fund.targetDate, "MMM d, yyyy")
                val cadenceLabel = when (fund.cadence.lowercase(Locale.US)) {
                    "semi_annual" -> "Semi-Annual"
                    "annual" -> "Annual"
                    else -> "One-time"
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = fund.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onToggleActive(fund, false) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PauseCircleOutline,
                                    contentDescription = "Pause ${fund.name}",
                                    tint = ObsidianColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onEditFund(fund) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit ${fund.name}",
                                    tint = ObsidianColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "$cadenceLabel · Target $dateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { onTopUpFund(fund) },
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "+ Top Up",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                maxLines = 1
                            )
                        }
                        if (contrib.isNotStartedYet) {
                            val startLabel = FinanceMath.formatDateDisplay(fund.startDate, "MMM yyyy")
                                .ifBlank { fund.startDate.orEmpty() }
                            SinkingStatusBadge(
                                text = "Starts $startLabel",
                                color = ObsidianColors.SkyBlue
                            )
                        } else if (contrib.isPastTarget) {
                            SinkingStatusBadge(
                                text = "Past target",
                                color = ObsidianColors.Warning
                            )
                        } else if (contrib.remainingAmount <= 0.0) {
                            SinkingStatusBadge(
                                text = "Funded",
                                color = ObsidianColors.EmeraldPrimary
                            )
                        }
                        if (contrib.spentFromFund > 0.0) {
                            SinkingStatusBadge(
                                text = "Spent ${FinanceMath.formatPhpCurrency(contrib.spentFromFund, compact = true, masked = isPrivacyMode)}",
                                color = ObsidianColors.Danger
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = ObsidianColors.ElectricViolet,
                        trackColor = ObsidianColors.JadeElevated
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${FinanceMath.formatPhpCurrency(contrib.effectiveSaved, compact = true, masked = isPrivacyMode)} / ${FinanceMath.formatPhpCurrency(fund.targetAmount, compact = true, masked = isPrivacyMode)}",
                            style = MonoStyle.copy(fontSize = 12.sp),
                            color = ObsidianColors.TextSecondary
                        )
                        Text(
                            text = "${FinanceMath.formatPhpCurrency(contrib.monthlySetAside, masked = isPrivacyMode)}/mo",
                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = if (contrib.isNotStartedYet || contrib.isPastTarget) ObsidianColors.TextMuted else ObsidianColors.ElectricViolet
                        )
                    }
                }

                if (idx < contributions.lastIndex) {
                    HorizontalDivider(
                        color = ObsidianColors.Hairline,
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
        }

        if (pausedFunds.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showPaused = !showPaused }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Paused Funds (${pausedFunds.size})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.TextSecondary
                )
                Icon(
                    imageVector = if (showPaused) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Toggle paused funds",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (showPaused) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pausedFunds.forEach { fund ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(1.dp, ObsidianColors.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fund.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FinanceMath.formatPhpCurrency(fund.savedAmount, compact = true, masked = isPrivacyMode)} / ${FinanceMath.formatPhpCurrency(fund.targetAmount, compact = true, masked = isPrivacyMode)}",
                                        style = MonoStyle.copy(fontSize = 11.sp),
                                        color = ObsidianColors.TextMuted
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Button) { onToggleActive(fund, true) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = ObsidianColors.EmeraldPrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Resume",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = ObsidianColors.EmeraldPrimary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onEditFund(fund) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit ${fund.name}",
                                            tint = ObsidianColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SinkingStatusBadge(
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun FlexibleMonthlyCard(
    items: List<FlexiblePendingItem>,
    isPrivacyMode: Boolean,
    isExpanded: Boolean = true,
    onToggleExpand: () -> Unit = {},
    onLogItem: (FlexiblePendingItem) -> Unit
) {
    val settledCount = items.count { it.isSettledThisMonth }
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlaylistAddCheck,
                    contentDescription = null,
                    tint = ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Due This Month",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary
                    )
                    Text(
                        text = if (isExpanded) {
                            "Flexible monthly items without a fixed due date"
                        } else {
                            "$settledCount/${items.size} logged"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary
                    )
                }
            }
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = ObsidianColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
        if (!isExpanded) return@ObsidianSurfaceCard

        Spacer(modifier = Modifier.height(12.dp))

        items.forEachIndexed { idx, item ->
            val rule = item.rule
            val isIncome = rule.type.equals("income", ignoreCase = true)
            val label = rule.description?.takeIf { it.isNotBlank() }
                ?: rule.categories?.name
                ?: if (isIncome) "Flexible Income" else "Flexible Bill"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.isSettledThisMonth) {
                            "Logged ${FinanceMath.formatPhpCurrency(item.postedThisMonth, masked = isPrivacyMode)}"
                        } else {
                            "Expected ${FinanceMath.formatPhpCurrency(rule.amount, masked = isPrivacyMode)}"
                        },
                        style = MonoStyle.copy(fontSize = 12.sp),
                        color = if (item.isSettledThisMonth) ObsidianColors.EmeraldPrimary else ObsidianColors.TextSecondary,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                if (item.isSettledThisMonth) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Logged",
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isIncome) "Received" else "Paid",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.EmeraldPrimary
                        )
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { onLogItem(item) },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isIncome) "Mark Received" else "Mark Paid",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldPrimary
                            )
                        }
                    }
                }
            }

            if (idx < items.lastIndex) {
                HorizontalDivider(
                    color = ObsidianColors.Hairline,
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryExclusionTrigger(
    excludedCount: Int,
    onClick: () -> Unit
) {
    val active = excludedCount > 0
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (active) ObsidianColors.ElectricViolet.copy(alpha = 0.18f) else ObsidianColors.JadeElevated,
        border = BorderStroke(
            1.dp,
            if (active) ObsidianColors.ElectricViolet.copy(alpha = 0.45f) else ObsidianColors.Hairline
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FilterList,
                contentDescription = "Filter categories",
                tint = if (active) ObsidianColors.ElectricViolet else ObsidianColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (active) "Filter ($excludedCount)" else "Filter",
                style = MaterialTheme.typography.labelLarge,
                color = if (active) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentTxRow(
    item: RecentTxItem,
    isPrivacyMode: Boolean
) {
    val isIncome = item.type.equals("income", ignoreCase = true)
    val amountColor = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
    val prefix = if (isPrivacyMode) "" else if (isIncome) "+" else "-"
    val dateLabel = FinanceMath.formatDateDisplay(item.dateStr, "MMM dd")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isIncome) ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f)
                    else ObsidianColors.JadeElevated
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isIncome) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                CategoryIcon(
                    categoryName = item.description,
                    storedIcon = item.categoryIcon,
                    tint = ObsidianColors.TextSecondary,
                    size = 18.dp
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ObsidianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (dateLabel.isNotBlank()) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = "$prefix${FinanceMath.formatPhpCurrency(item.amount, masked = isPrivacyMode)}",
            style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            color = amountColor,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryExclusionSheet(
    categories: List<Category>,
    excludedIds: Set<String>,
    onToggle: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Exclude Categories",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary
                )
                if (excludedIds.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Clear All",
                            color = ObsidianColors.EmeraldPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (categories.isEmpty()) {
                Text(
                    text = "No categories available",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianColors.TextMuted,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(categories.size) { index ->
                        val cat = categories[index]
                        val excluded = excludedIds.contains(cat.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (excluded) ObsidianColors.ElectricViolet.copy(alpha = 0.12f)
                                    else Color.Transparent
                                )
                                .clickable { onToggle(cat.id) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = excluded,
                                onCheckedChange = { onToggle(cat.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ObsidianColors.ElectricViolet,
                                    uncheckedColor = ObsidianColors.TextMuted,
                                    checkmarkColor = Color.White
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            CategoryIcon(
                                categoryName = cat.name,
                                storedIcon = cat.icon,
                                tint = if (excluded) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                                size = 18.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (excluded) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WantsCategorySummaryCard(
    categories: List<WantsCategoryItem>,
    isPrivacyMode: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.Warning.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Categories in Wants",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ObsidianColors.Warning
            )
            categories.forEach { cat ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${cat.categoryName} (${cat.count})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = FinanceMath.formatPhpCurrency(cat.amount, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtraWindfallIncomeCard(
    plan: BudgetPlanSummary,
    isPrivacyMode: Boolean,
    onAssignIncome: (String) -> Unit
) {
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Extra & Windfall Income",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Tracked separately — does not shift your base monthly percentages",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.TextSecondary
                )
            }
        }

        if (plan.extraAllocationItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plan.extraAllocationItems.forEach { item ->
                    val (targetLabel, targetColor) = when (item.target) {
                        FinanceMath.INCOME_ALLOC_WANTS -> "Wants" to ObsidianColors.Warning
                        FinanceMath.INCOME_ALLOC_GROCERY -> "Grocery" to ObsidianColors.SkyBlue
                        FinanceMath.INCOME_ALLOC_EMERGENCY -> "Emergency" to ObsidianColors.EmeraldPrimary
                        FinanceMath.INCOME_ALLOC_SINKING -> "Sinking Fund" to ObsidianColors.ElectricViolet
                        FinanceMath.INCOME_ALLOC_NEXT_MONTH -> "Next Month" to ObsidianColors.ElectricViolet
                        else -> "Extra" to ObsidianColors.EmeraldBright
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianColors.JadeElevated)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = targetColor.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, targetColor.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = targetLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = targetColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        maxLines = 1
                                    )
                                }
                                if (item.date.isNotBlank()) {
                                    Text(
                                        text = FinanceMath.formatDateDisplay(item.date, "MMM dd"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "+${FinanceMath.formatPhpCurrency(item.amount, masked = isPrivacyMode)}",
                            style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isPrivacyMode) ObsidianColors.TextSecondary else targetColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (plan.otherCashItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Unassigned (Decide Later)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ObsidianColors.Warning
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plan.otherCashItems.forEach { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianColors.Warning.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = ObsidianColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = FinanceMath.formatPhpCurrency(item.amount, masked = isPrivacyMode),
                                style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                color = if (isPrivacyMode) ObsidianColors.TextSecondary else ObsidianColors.TextPrimary,
                                maxLines = 1
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append("Unassigned")
                                    if (item.date.isNotBlank()) {
                                        append(" · ")
                                        append(FinanceMath.formatDateDisplay(item.date, "MMM dd"))
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!item.id.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(role = Role.Button) { onAssignIncome(item.id) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = ObsidianColors.EmeraldPrimary,
                                    border = BorderStroke(1.dp, ObsidianColors.EmeraldBright)
                                ) {
                                    Text(
                                        text = "Assign",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.TextOnAccent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditCardBillingCyclesCard(
    statements: List<CreditCardStatement>,
    isPrivacyMode: Boolean,
    onOpenStatements: (cardId: String?) -> Unit
) {
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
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
                    imageVector = Icons.Rounded.CreditCard,
                    contentDescription = null,
                    tint = ObsidianColors.ElectricViolet,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Credit Card Cycles",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = { onOpenStatements(statements.firstOrNull()?.cardId) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Statements",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.EmeraldPrimary
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            statements.forEach { stmt ->
                val (statusLabel, statusColor) = statementStatusBadgeMeta(stmt.status)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { onOpenStatements(stmt.cardId) },
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.Hairline)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = stmt.cardLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = statusColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = statusColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                            if (stmt.hasBillingCycle) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = FinanceMath.formatPhpCurrency(stmt.totalAmount, masked = isPrivacyMode),
                                    style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                    color = ObsidianColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }

                        if (!stmt.hasBillingCycle) {
                            Text(
                                text = "Set cut-off day in Settings → Payment Methods to track billing cycles.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.TextSecondary
                            )
                        } else {
                            val startText = FinanceMath.formatDateDisplay(stmt.coverageStartYmd, "MMM d")
                            val cutoffText = FinanceMath.formatDateDisplay(stmt.cutoffYmd, "MMM d")
                            Text(
                                text = "Window: $startText – $cutoffText · Cut-off ${FinanceMath.formatDateDisplay(stmt.cutoffYmd, "MMM d")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val dueText = stmt.dueDateYmd?.let {
                                    FinanceMath.formatDateDisplay(it, "MMM dd, yyyy")
                                } ?: "Not set"
                                Text(
                                    text = "Due: $dueText",
                                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.EmeraldBright
                                )
                                if (stmt.isDueEstimated) {
                                    Text(
                                        text = "(est.)",
                                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.Warning
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthComparisonPillsRow(
    comparison: MonthComparisonResult
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        comparison.pills.forEach { pill ->
            val accent = when (pill.direction) {
                "down" -> ObsidianColors.EmeraldPrimary
                "up" -> ObsidianColors.Danger
                else -> ObsidianColors.TextSecondary
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
            ) {
                Text(
                    text = pill.shortText,
                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FreeCashPositionCard(
    position: NetCashPosition,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val freeColor = if (position.freeCash >= 0.0) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = null,
                    tint = freeColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Free Cash",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = FinanceMath.formatPhpCurrency(
                        amount = position.freeCash,
                        compact = abs(position.freeCash) >= 1_000_000.0
                    ),
                    style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    color = freeColor,
                    maxLines = 1
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!isExpanded) return@ObsidianSurfaceCard

        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FreeCashLine(
                label = "Cash on Hand",
                amountText = FinanceMath.formatPhpCurrency(position.cashOnHand),
                amountColor = ObsidianColors.TextPrimary
            )
            FreeCashLine(
                label = "- Earmarked (EF + Sinking)",
                amountText = "-${FinanceMath.formatPhpCurrency(position.earmarkedTotal)}",
                amountColor = ObsidianColors.TextSecondary
            )
            FreeCashLine(
                label = "- Unpaid CC",
                amountText = "-${FinanceMath.formatPhpCurrency(position.unpaidCreditCardStatementsTotal)}",
                amountColor = ObsidianColors.TextSecondary
            )
            FreeCashLine(
                label = "- I Owe",
                amountText = "-${FinanceMath.formatPhpCurrency(position.openIOweTotal)}",
                amountColor = if (position.openIOweTotal > 0.0) ObsidianColors.Warning else ObsidianColors.TextSecondary
            )
            HorizontalDivider(
                color = ObsidianColors.Hairline,
                thickness = 1.dp,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            FreeCashLine(
                label = "= Free Cash",
                amountText = FinanceMath.formatPhpCurrency(position.freeCash),
                amountColor = freeColor,
                emphasized = true
            )
            if (position.openOwedToMeTotal > 0.0) {
                FreeCashLine(
                    label = "+ Owed to Me",
                    amountText = FinanceMath.formatPhpCurrency(position.freeCashWithReceivables),
                    amountColor = ObsidianColors.EmeraldBright
                )
            }
        }
    }
}

@Composable
private fun FreeCashLine(
    label: String,
    amountText: String,
    amountColor: Color,
    emphasized: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasized) {
                MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = if (emphasized) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = amountText,
            style = MonoStyle.copy(
                fontSize = if (emphasized) 15.sp else 13.sp,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = amountColor,
            maxLines = 1
        )
    }
}

@Composable
private fun CategoryCapsCard(
    statuses: List<CategoryCapStatus>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val overCount = statuses.count { it.isOverBudget }
    ObsidianSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = if (overCount > 0) ObsidianColors.Danger else ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Category Caps",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (overCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.Danger.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$overCount over",
                            style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.Danger,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                } else if (!isExpanded) {
                    Text(
                        text = "${statuses.size} capped",
                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!isExpanded) return@ObsidianSurfaceCard

        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            statuses.forEach { cap ->
                val accent = when {
                    cap.isOverBudget -> ObsidianColors.Danger
                    cap.isNearLimit -> ObsidianColors.Warning
                    else -> ObsidianColors.EmeraldPrimary
                }
                val ratio = if (cap.capAmount > 0.0) {
                    (cap.spentAmount / cap.capAmount).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            CategoryIcon(
                                categoryName = cap.categoryName,
                                storedIcon = cap.categoryIcon,
                                tint = accent,
                                size = 16.dp
                            )
                            Text(
                                text = cap.categoryName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${cap.pct}%",
                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            color = accent,
                            maxLines = 1
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = ObsidianColors.JadeElevated
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${FinanceMath.formatPhpCurrency(cap.spentAmount)} / ${FinanceMath.formatPhpCurrency(cap.capAmount)}",
                            style = MonoStyle.copy(fontSize = 11.sp),
                            color = ObsidianColors.TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = if (cap.isOverBudget) {
                                "+${FinanceMath.formatPhpCurrency(abs(cap.remainingAmount))} over"
                            } else {
                                "${FinanceMath.formatPhpCurrency(cap.remainingAmount)} left"
                            },
                            style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = accent,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
