package com.moneytracker.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.model.AiExportFormat
import com.moneytracker.app.data.model.AuthSession
import com.moneytracker.app.data.model.BackupRestoreResult
import com.moneytracker.app.data.model.BackupValidationResult
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetForecast
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryCapStatus
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.data.model.CreditCardStatement
import com.moneytracker.app.data.model.DashboardSummary
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.EntityUsageCount
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseGroupSplitResult
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.FlexiblePendingItem
import com.moneytracker.app.data.model.GlobalSearchFilters
import com.moneytracker.app.data.model.GlobalSearchResult
import com.moneytracker.app.data.model.GroupSplitDebtDraft
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.InstallmentGroupUpdate
import com.moneytracker.app.data.model.InstallmentPlanSummary
import com.moneytracker.app.data.model.MonthCloseoutSummary
import com.moneytracker.app.data.model.MonthComparisonResult
import com.moneytracker.app.data.model.NetCashPosition
import com.moneytracker.app.data.model.PaceSummary
import com.moneytracker.app.data.model.ParsedStatementRow
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecentTxItem
import com.moneytracker.app.data.model.RecurringSummary
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SmartCategoryCacheData
import com.moneytracker.app.data.model.StatementCsvParseResult
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.data.model.TransactionSortOrder
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.repository.DashboardBundle
import com.moneytracker.app.data.repository.MoneyRepository
import com.moneytracker.app.domain.AiFinanceExport
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.domain.SmartCategoryEngine
import com.moneytracker.app.domain.SubmitGuard
import com.moneytracker.app.updater.AppUpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.max

/**
 * Simple manual dependency injection container owned by MoneyTrackerApp.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val sessionStore: SessionStore = SessionStore(appContext)
    val widgetSnapshotStore: WidgetSnapshotStore = WidgetSnapshotStore(appContext)
    val offlineQueueStore: OfflineQueueStore = OfflineQueueStore(appContext)
    val billReminderStore: BillReminderStore = BillReminderStore(appContext)
    val appUpdateManager: AppUpdateManager = AppUpdateManager(appContext)
    val supabaseClient: SupabaseClient = SupabaseClient(sessionStore)
    val repository: MoneyRepository = MoneyRepository(
        context = appContext,
        sessionStore = sessionStore,
        widgetSnapshotStore = widgetSnapshotStore,
        supabase = supabaseClient,
        offlineQueueStore = offlineQueueStore,
        billReminderStore = billReminderStore
    )

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
                modelClass.isAssignableFrom(AuthViewModel::class.java) -> AuthViewModel(repository) as T
                modelClass.isAssignableFrom(DashboardViewModel::class.java) -> DashboardViewModel(repository) as T
                modelClass.isAssignableFrom(ExpensesViewModel::class.java) -> ExpensesViewModel(repository) as T
                modelClass.isAssignableFrom(IncomeViewModel::class.java) -> IncomeViewModel(repository) as T
                modelClass.isAssignableFrom(CalendarViewModel::class.java) -> CalendarViewModel(repository) as T
                modelClass.isAssignableFrom(RecurringViewModel::class.java) -> RecurringViewModel(repository) as T
                modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(repository) as T
                modelClass.isAssignableFrom(DebtsViewModel::class.java) -> DebtsViewModel(repository) as T
                modelClass.isAssignableFrom(QuickLogViewModel::class.java) -> QuickLogViewModel(repository) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}

// =====================================================================
// 1. AuthViewModel
// =====================================================================

data class AuthUiState(
    val session: AuthSession? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val isSupabaseConfigured: Boolean = true
) {
    val isAuthenticated: Boolean get() = session != null
}

class AuthViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            session = repository.sessionStore.getSession(),
            isSupabaseConfigured = repository.supabase.isConfigured
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.sessionFlow.collect { session ->
                _uiState.update { it.copy(session = session) }
                if (session != null) {
                    repository.runAutoPostIfNeeded()
                }
            }
        }
    }

    fun signIn(email: String = SupabaseClient.OWNER_EMAIL, password: String) {
        if (!SupabaseClient.isAllowedOwnerEmail(email)) {
            _uiState.update {
                it.copy(error = "This app is locked to ${SupabaseClient.OWNER_EMAIL}.")
            }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(error = "Please enter your password.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, infoMessage = null) }
            runCatching { repository.signIn(SupabaseClient.OWNER_EMAIL, password) }
                .onSuccess { session ->
                    _uiState.update { it.copy(session = session, isLoading = false, error = null) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, error = err.message ?: "Sign in failed")
                    }
                }
        }
    }

    fun signUp(email: String = SupabaseClient.OWNER_EMAIL, password: String = "") {
        _uiState.update {
            it.copy(
                isLoading = false,
                error = "Account creation is disabled in single-user mode.",
                infoMessage = null
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching { repository.signOut() }
            _uiState.update { it.copy(session = null, isLoading = false, error = null, infoMessage = null) }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(error = null, infoMessage = null) }
    }
}

// =====================================================================
// 2. DashboardViewModel
// =====================================================================

private fun initialClampedYearMonth(): Pair<Int, Int> {
    val now = LocalDate.now()
    return FinanceMath.clampToMonthFloor(now.year, now.monthValue)
}

private fun isCurrentYearMonth(year: Int, month: Int): Boolean {
    val now = LocalDate.now()
    return year == now.year && month == now.monthValue
}

private fun receiptMimeToExtension(mimeType: String): String = when (mimeType.trim().lowercase(Locale.US)) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/heic" -> "heic"
    "image/heif" -> "heif"
    "application/pdf" -> "pdf"
    else -> "jpg"
}

enum class DashboardChartTab {
    TREND,
    CATEGORIES,
    AVERAGES
}

data class DashboardUiState(
    val selectedYear: Int = initialClampedYearMonth().first,
    val selectedMonth: Int = initialClampedYearMonth().second,
    val isCurrentMonth: Boolean = true,
    val timeframe: DashboardTimeframe = DashboardTimeframe.MONTHLY,
    val excludedCategoryIds: Set<String> = emptySet(),
    val activeChartTab: DashboardChartTab = DashboardChartTab.TREND,
    val summary: DashboardSummary? = null,
    val cashOnHand: CashOnHandSummary = CashOnHandSummary(),
    val budgetPlan: BudgetPlanSummary? = null,
    val budgetSettings: BudgetSettings = BudgetSettings(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val variableBillMonths: List<VariableBillMonth> = emptyList(),
    val bucketTransfers: List<BucketTransfer> = emptyList(),
    val schemaMigrationRequired: Boolean = false,
    val recentTransactions: List<RecentTxItem> = emptyList(),
    val monthExpenses: List<Expense> = emptyList(),
    val monthIncome: List<Income> = emptyList(),
    val allExpenses: List<Expense> = emptyList(),
    val allIncome: List<Income> = emptyList(),
    val recurring: List<RecurringTransaction> = emptyList(),
    val recurringSummary: RecurringSummary? = null,
    val paceSummary: PaceSummary? = null,
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val creditCardStatements: Map<String, List<CreditCardStatement>> = emptyMap(),
    val currentCardStatements: List<CreditCardStatement> = emptyList(),
    val installmentPlans: InstallmentPlanSummary = InstallmentPlanSummary(),
    val monthCloseoutSummary: MonthCloseoutSummary? = null,
    val categoryCapStatuses: List<CategoryCapStatus> = emptyList(),
    val netCashPosition: NetCashPosition? = null,
    val monthComparison: MonthComparisonResult = MonthComparisonResult(hasPreviousData = false),
    val openIOweTotal: Double = 0.0,
    val openOwedToMeTotal: Double = 0.0,
    val upcomingReminders: List<UpcomingBillReminder> = emptyList(),
    val overdueDebtCount: Int = 0,
    val openDebtCount: Int = 0,
    val activeDebtsTotalOwed: Double = 0.0,
    val activeDebtsCount: Int = 0,
    val keywordStats: List<CategoryKeywordStat> = emptyList(),
    val usageSummaries: List<CategoryUsageSummary> = emptyList(),
    val autoSortCategories: Boolean = true,
    val pendingOfflineCount: Int = 0,
    val isLoading: Boolean = false,
    val isSavingExpense: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class DashboardViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()
    private val expenseSaveGuard = SubmitGuard()
    val pendingOfflineCount: StateFlow<Int> = repository.pendingOfflineCountFlow
    val billReminderSettings: StateFlow<BillReminderSettings> = repository.billReminderSettingsFlow

    private var cachedExpenses: List<Expense> = emptyList()
    private var cachedIncome: List<Income> = emptyList()
    private var cachedRecurring: List<RecurringTransaction> = emptyList()

    init {
        val (safeYear, safeMonth) = repository.activePeriod.value
        val persistedExcluded = repository.sessionStore.getExcludedCategoryIds()
        val cachedSmart = repository.getCachedSmartCategoryData()
        _uiState.update {
            it.copy(
                selectedYear = safeYear,
                selectedMonth = safeMonth,
                isCurrentMonth = isCurrentYearMonth(safeYear, safeMonth),
                excludedCategoryIds = persistedExcluded,
                keywordStats = cachedSmart.keywordStats,
                usageSummaries = cachedSmart.usageSummaries,
                autoSortCategories = cachedSmart.autoSortCategories,
                pendingOfflineCount = repository.pendingOfflineCountFlow.value
            )
        }

        viewModelScope.launch {
            repository.activePeriod.collect { (year, month) ->
                val cur = _uiState.value
                if (year != cur.selectedYear || month != cur.selectedMonth) {
                    _uiState.update {
                        it.copy(
                            selectedYear = year,
                            selectedMonth = month,
                            isCurrentMonth = isCurrentYearMonth(year, month)
                        )
                    }
                    if (repository.sessionStore.getSession() != null) {
                        refresh()
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.pendingOfflineCountFlow.collect { count ->
                _uiState.update { it.copy(pendingOfflineCount = count) }
            }
        }

        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    private data class DebtRollup(
        val openDebtCount: Int,
        val overdueDebtCount: Int,
        val activeDebtsCount: Int,
        val openOwedToMeTotal: Double,
        val openIOweTotal: Double
    )

    private data class CardRollup(
        val statementsMap: Map<String, List<CreditCardStatement>>,
        val currentCards: List<CreditCardStatement>,
        val unpaidCcTotal: Double
    )

    private suspend fun fetchDashboardData(state: DashboardUiState): Pair<DashboardBundle, SmartCategoryCacheData> =
        coroutineScope {
            val bundleDef = async {
                repository.fetchDashboardBundle(
                    year = state.selectedYear,
                    month = state.selectedMonth,
                    timeframe = state.timeframe,
                    excludedCategoryIds = state.excludedCategoryIds
                )
            }
            val smartDef = async {
                runCatching { repository.getSmartCategoryData() }
                    .getOrElse { repository.getCachedSmartCategoryData() }
            }
            bundleDef.await() to smartDef.await()
        }

    private fun computeDebtRollup(debts: List<Debt>, todayStr: String): DebtRollup {
        val activeDebts = debts.filter { it.status != "paid" }
        val overdueCount = activeDebts.count {
            val due = it.dueDate?.take(10)
            !due.isNullOrBlank() && due < todayStr
        }
        val owedToMe = activeDebts.filter {
            FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_OWED_TO_ME
        }
        val iOwe = activeDebts.filter {
            FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
        }
        return DebtRollup(
            openDebtCount = activeDebts.size,
            overdueDebtCount = overdueCount,
            activeDebtsCount = owedToMe.size,
            openOwedToMeTotal = owedToMe.sumOf { max(0.0, it.remainingAmount) },
            openIOweTotal = iOwe.sumOf { max(0.0, it.remainingAmount) }
        )
    }

    private fun computeCardRollup(
        paymentMethods: List<PaymentMethod>,
        allExpenses: List<Expense>,
        selectedYear: Int,
        selectedMonth: Int,
        today: LocalDate
    ): CardRollup {
        val creditCards = paymentMethods.filter { it.type.equals("credit", ignoreCase = true) }
        val statementsMap = creditCards.associate { card ->
            card.id to FinanceMath.listCreditCardStatements(
                card = card,
                anchorYear = selectedYear,
                anchorMonth = selectedMonth,
                expenses = allExpenses,
                today = today,
                monthsBack = 3,
                monthsForward = 1
            )
        }
        val currentCards = creditCards.mapNotNull { card ->
            val stmts = statementsMap[card.id].orEmpty()
            stmts.firstOrNull { it.hasBillingCycle && !it.isPaid && it.status in setOf("overdue", "statement_closed") }
                ?: stmts.firstOrNull { it.hasBillingCycle && it.statementYear == selectedYear && it.statementMonth == selectedMonth }
                ?: stmts.lastOrNull()
        }
        val unpaidCcTotal = statementsMap.values.flatten()
            .filter { it.hasBillingCycle && !it.isPaid && it.status in setOf("overdue", "statement_closed") }
            .sumOf { max(0.0, it.totalAmount) }
        return CardRollup(
            statementsMap = statementsMap,
            currentCards = currentCards,
            unpaidCcTotal = unpaidCcTotal
        )
    }

    private fun buildUpdatedDashboardState(
        current: DashboardUiState,
        bundle: DashboardBundle,
        smartData: SmartCategoryCacheData
    ): DashboardUiState {
        val visibleIds = bundle.summary.walletsData.map { it.wallet.id }.toSet()
        val now = LocalDate.now()
        val todayStr = now.format(FinanceMath.ISO_DATE)

        val recent = buildRecentTransactions(bundle.monthExpenses, bundle.monthIncome, visibleIds)
        val recSummary = FinanceMath.computeRecurringSummary(bundle.recurring, visibleWalletIds = visibleIds)
        val pace = FinanceMath.computePaceDelta(bundle.summary.trendData)
        val cashOnHand = FinanceMath.computeCashOnHand(
            income = bundle.allIncome,
            expenses = bundle.allExpenses,
            recurringTransactions = bundle.recurring,
            selectedYear = current.selectedYear,
            selectedMonth = current.selectedMonth,
            nowYear = now.year,
            nowMonth = now.monthValue,
            visibleWalletIds = visibleIds
        )
        val budgetPlan = FinanceMath.computeBudgetPlan(
            year = current.selectedYear,
            month = current.selectedMonth,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            recurring = bundle.recurring,
            budgetSettings = bundle.budgetSettings,
            sinkingFunds = bundle.sinkingFunds,
            variableBillMonths = bundle.variableBillMonths,
            visibleWalletIds = visibleIds,
            allIncome = bundle.allIncome,
            allExpenses = bundle.allExpenses,
            bucketTransfers = bundle.bucketTransfers
        )
        val prevYm = YearMonth.of(current.selectedYear, current.selectedMonth.coerceIn(1, 12)).minusMonths(1)
        val hasPrevMonth = !FinanceMath.isBeforeMonthFloor(prevYm.year, prevYm.monthValue)
        val prevStart = prevYm.atDay(1).format(FinanceMath.ISO_DATE)
        val prevEnd = prevYm.atEndOfMonth().format(FinanceMath.ISO_DATE)
        val prevMonthExpenses = if (hasPrevMonth) {
            bundle.allExpenses.filter { it.expenseDate.take(10) in prevStart..prevEnd }
        } else {
            emptyList()
        }
        val prevPlan = if (hasPrevMonth) {
            FinanceMath.computeBudgetPlan(
                year = prevYm.year,
                month = prevYm.monthValue,
                monthExpenses = prevMonthExpenses,
                monthIncome = bundle.allIncome.filter { it.incomeDate.take(10) in prevStart..prevEnd },
                recurring = bundle.recurring,
                budgetSettings = bundle.budgetSettings,
                sinkingFunds = bundle.sinkingFunds,
                variableBillMonths = bundle.variableBillMonths,
                visibleWalletIds = visibleIds,
                allIncome = bundle.allIncome,
                allExpenses = bundle.allExpenses,
                bucketTransfers = bundle.bucketTransfers
            )
        } else {
            null
        }
        val monthCloseout = FinanceMath.computeMonthCloseoutSummary(budgetPlan, prevPlan, bundle.bucketTransfers, now)
        val cards = computeCardRollup(bundle.paymentMethods, bundle.allExpenses, current.selectedYear, current.selectedMonth, now)
        val debts = computeDebtRollup(bundle.debts, todayStr)
        val sinkingSavedTotal = bundle.sinkingFunds.sumOf { max(0.0, it.savedAmount) }
        val netCash = FinanceMath.computeNetCashPosition(
            cashOnHand = cashOnHand.allTime.balance,
            emergencyFundBalance = budgetPlan.settledEmergencyBalance,
            sinkingFundsTotalSaved = sinkingSavedTotal,
            unpaidCreditCardStatementsTotal = cards.unpaidCcTotal,
            openOwedToMeTotal = debts.openOwedToMeTotal,
            openIOweTotal = debts.openIOweTotal
        )
        val reminders = FinanceMath.computeUpcomingBillReminders(
            recurring = bundle.recurring,
            paymentMethods = bundle.paymentMethods,
            monthExpenses = bundle.monthExpenses,
            allExpenses = bundle.allExpenses,
            variableBillMonths = bundle.variableBillMonths,
            today = now,
            leadDays = 14,
            includeFlexible = true,
            debts = bundle.debts
        )

        return current.copy(
            summary = bundle.summary,
            cashOnHand = cashOnHand,
            budgetPlan = budgetPlan,
            budgetSettings = bundle.budgetSettings,
            sinkingFunds = bundle.sinkingFunds,
            variableBillMonths = bundle.variableBillMonths,
            bucketTransfers = bundle.bucketTransfers,
            schemaMigrationRequired = bundle.schemaMigrationRequired,
            recentTransactions = recent,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            allExpenses = bundle.allExpenses,
            allIncome = bundle.allIncome,
            recurring = bundle.recurring,
            recurringSummary = recSummary,
            paceSummary = pace,
            wallets = bundle.wallets,
            categories = bundle.categories,
            paymentMethods = bundle.paymentMethods,
            creditCardStatements = cards.statementsMap,
            currentCardStatements = cards.currentCards,
            installmentPlans = FinanceMath.computeInstallmentPlans(bundle.allExpenses, now),
            monthCloseoutSummary = monthCloseout,
            categoryCapStatuses = FinanceMath.computeCategoryCapStatuses(bundle.monthExpenses, bundle.categories),
            netCashPosition = netCash,
            monthComparison = FinanceMath.computeMonthComparisonCallouts(bundle.monthExpenses, prevMonthExpenses, bundle.categories),
            openIOweTotal = debts.openIOweTotal,
            openOwedToMeTotal = debts.openOwedToMeTotal,
            upcomingReminders = reminders,
            overdueDebtCount = debts.overdueDebtCount,
            openDebtCount = debts.openDebtCount,
            activeDebtsTotalOwed = debts.openOwedToMeTotal,
            activeDebtsCount = debts.activeDebtsCount,
            keywordStats = smartData.keywordStats,
            usageSummaries = smartData.usageSummaries,
            autoSortCategories = bundle.budgetSettings.autoSortCategories,
            isLoading = false,
            error = null
        )
    }

    private fun applyDashboardBundle(bundle: DashboardBundle, smartData: SmartCategoryCacheData) {
        cachedExpenses = bundle.monthExpenses
        cachedIncome = bundle.monthIncome
        cachedRecurring = bundle.recurring
        _uiState.update { current -> buildUpdatedDashboardState(current, bundle, smartData) }
    }

    fun refresh() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val result = runCatching { fetchDashboardData(state) }
            result.onSuccess { (bundle, smartData) ->
                applyDashboardBundle(bundle, smartData)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.message ?: "Unable to load dashboard")
                }
            }
        }
    }

    fun setMonthYear(year: Int, month: Int) {
        val (clampedY, clampedM) = FinanceMath.clampToMonthFloor(year, month)
        if (clampedY == _uiState.value.selectedYear && clampedM == _uiState.value.selectedMonth) return
        repository.setActivePeriod(clampedY, clampedM)
        _uiState.update {
            it.copy(
                selectedYear = clampedY,
                selectedMonth = clampedM,
                isCurrentMonth = isCurrentYearMonth(clampedY, clampedM)
            )
        }
        refresh()
    }

    fun resetToToday() {
        val now = LocalDate.now()
        setMonthYear(now.year, now.monthValue)
    }

    fun setTimeframe(timeframe: DashboardTimeframe) {
        if (timeframe == _uiState.value.timeframe) return
        _uiState.update { it.copy(timeframe = timeframe) }
        refresh()
    }

    fun setActiveChartTab(tab: DashboardChartTab) {
        _uiState.update { it.copy(activeChartTab = tab) }
    }

    fun toggleExcludedCategory(categoryId: String) {
        _uiState.update { state ->
            val next = state.excludedCategoryIds.toMutableSet()
            if (!next.add(categoryId)) next.remove(categoryId)
            val frozen = next.toSet()
            repository.sessionStore.setExcludedCategoryIds(frozen)
            val updatedSummary = state.summary?.let { s ->
                s.copy(
                    filteredCategorySpends = s.rawCategorySpends.filterNot {
                        it.categoryId != null && frozen.contains(it.categoryId)
                    }
                )
            }
            state.copy(excludedCategoryIds = frozen, summary = updatedSummary)
        }
    }

    fun clearExcludedCategories() {
        repository.sessionStore.setExcludedCategoryIds(emptySet())
        _uiState.update { state ->
            val updatedSummary = state.summary?.let { s ->
                s.copy(filteredCategorySpends = s.rawCategorySpends)
            }
            state.copy(excludedCategoryIds = emptySet(), summary = updatedSummary)
        }
    }

    fun saveBudgetSettings(
        emergencyMode: String,
        emergencyValue: Double,
        emergencyCurrentBalance: Double,
        emergencyTarget: Double,
        defaultSpilloverWantsPct: Double,
        groceryBudget: Double = 8000.0,
        utilitiesBudget: Double = 0.0,
        wantsSweepMode: String = _uiState.value.budgetSettings.wantsSweepMode,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveBudgetSettings(
                    emergencyMode = emergencyMode,
                    emergencyValue = emergencyValue,
                    emergencyCurrentBalance = emergencyCurrentBalance,
                    emergencyTarget = emergencyTarget,
                    defaultSpilloverWantsPct = defaultSpilloverWantsPct,
                    groceryBudget = groceryBudget,
                    utilitiesBudget = utilitiesBudget,
                    autoSortCategories = _uiState.value.budgetSettings.autoSortCategories,
                    wantsSweepMode = wantsSweepMode
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Budget settings saved") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save budget settings") }
                onComplete(false)
            }
        }
    }

    fun addBucketTransfer(
        transferDate: String,
        fromBucket: String,
        fromSinkingFundId: String? = null,
        toBucket: String,
        toSinkingFundId: String? = null,
        amount: Double,
        note: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.insertBucketTransfer(
                    transferDate = transferDate,
                    fromBucket = fromBucket,
                    fromSinkingFundId = fromSinkingFundId,
                    toBucket = toBucket,
                    toSinkingFundId = toSinkingFundId,
                    amount = amount,
                    note = note
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Bucket transfer recorded") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to record transfer") }
                onComplete(false)
            }
        }
    }

    fun lockMonthlyEfIntoSettled(
        amount: Double,
        transferDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (amount <= 0.0) {
            onComplete(false)
            return
        }
        addBucketTransfer(
            transferDate = transferDate,
            fromBucket = FinanceMath.BUCKET_MONTHLY_EF_PLAN,
            toBucket = FinanceMath.BUCKET_EMERGENCY,
            amount = amount,
            note = "Locked from monthly EF plan",
            onComplete = onComplete
        )
    }

    fun deleteBucketTransfer(id: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.deleteBucketTransfer(id) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Transfer removed") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to remove transfer") }
                    onComplete(false)
                }
        }
    }

    fun addSinkingFund(
        name: String,
        targetAmount: Double,
        savedAmount: Double = 0.0,
        targetDate: String,
        cadence: String = "one_time",
        monthlyOverride: Double? = null,
        startDate: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.addSinkingFund(
                    name = name,
                    targetAmount = targetAmount,
                    savedAmount = savedAmount,
                    targetDate = targetDate,
                    cadence = cadence,
                    monthlyOverride = monthlyOverride,
                    startDate = startDate
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Sinking fund added") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to add sinking fund") }
                onComplete(false)
            }
        }
    }

    fun updateSinkingFund(
        id: String,
        name: String,
        targetAmount: Double,
        savedAmount: Double = 0.0,
        targetDate: String,
        cadence: String = "one_time",
        monthlyOverride: Double? = null,
        isActive: Boolean = true,
        startDate: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updateSinkingFund(
                    id = id,
                    name = name,
                    targetAmount = targetAmount,
                    savedAmount = savedAmount,
                    targetDate = targetDate,
                    cadence = cadence,
                    monthlyOverride = monthlyOverride,
                    isActive = isActive,
                    startDate = startDate
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Sinking fund updated") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update sinking fund") }
                onComplete(false)
            }
        }
    }

    fun updateSinkingFundActive(
        fund: SinkingFund,
        isActive: Boolean,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updateSinkingFund(
                    id = fund.id,
                    name = fund.name,
                    targetAmount = fund.targetAmount,
                    savedAmount = fund.savedAmount,
                    targetDate = fund.targetDate,
                    cadence = fund.cadence,
                    monthlyOverride = fund.monthlyOverride,
                    isActive = isActive,
                    startDate = fund.startDate
                )
            }.onSuccess {
                _uiState.update {
                    it.copy(message = if (isActive) "Sinking fund resumed" else "Sinking fund paused")
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update sinking fund status") }
                onComplete(false)
            }
        }
    }

    fun computeForecast(
        startYear: Int,
        startMonth: Int,
        monthsCount: Int
    ): BudgetForecast {
        val state = _uiState.value
        val now = LocalDate.now()
        val visibleIds = state.summary?.walletsData?.map { it.wallet.id }?.toSet()
        return FinanceMath.computeBudgetForecast(
            startYear = startYear,
            startMonth = startMonth,
            monthsCount = monthsCount,
            currentYear = now.year,
            currentMonth = now.monthValue,
            recurring = state.recurring,
            budgetSettings = state.budgetSettings,
            sinkingFunds = state.sinkingFunds,
            allIncome = state.allIncome,
            allExpenses = state.allExpenses,
            bucketTransfers = state.bucketTransfers,
            visibleWalletIds = visibleIds
        )
    }

    fun deleteSinkingFund(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteSinkingFund(id) }
                .onSuccess { _uiState.update { it.copy(message = "Sinking fund deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete sinking fund") } }
        }
    }

    fun toggleVariableBillSettled(recurringId: String, isSettled: Boolean) {
        val state = _uiState.value
        viewModelScope.launch {
            runCatching {
                repository.setVariableBillSettled(
                    recurringId = recurringId,
                    year = state.selectedYear,
                    month = state.selectedMonth,
                    isSettled = isSettled
                )
            }.onSuccess {
                _uiState.update {
                    it.copy(message = if (isSettled) "Bill marked settled" else "Bill reopened")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update bill status") }
            }
        }
    }

    private fun finishExpenseSave() {
        expenseSaveGuard.release()
        if (_uiState.value.isSavingExpense) {
            _uiState.update { it.copy(isSavingExpense = false) }
        }
    }

    fun logFlexibleRecurring(
        rule: RecurringTransaction,
        amount: Double = rule.amount,
        dateStr: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        paymentMethodId: String? = rule.paymentMethodId,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                repository.logFlexibleRecurring(
                    rule = rule,
                    amount = amount,
                    dateStr = dateStr,
                    paymentMethodId = paymentMethodId
                )
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        message = "Logged ${rule.description ?: "recurring item"}"
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = err.message ?: "Failed to log recurring item"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun markRecurringPaid(
        rule: RecurringTransaction,
        paidDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        amount: Double = rule.amount,
        paymentMethodId: String? = rule.paymentMethodId,
        occurrenceDate: String? = null,
        budgetAllocation: String = FinanceMath.INCOME_ALLOC_BUDGET,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.markRecurringPaid(
                    rule = rule,
                    paidDate = paidDate,
                    amount = amount,
                    paymentMethodId = paymentMethodId,
                    occurrenceDate = occurrenceDate,
                    budgetAllocation = budgetAllocation
                )
            }.onSuccess { inserted ->
                val label = rule.description?.takeIf { it.isNotBlank() } ?: rule.categories?.name ?: "recurring item"
                _uiState.update {
                    it.copy(
                        message = if (inserted) {
                            "Marked $label paid"
                        } else {
                            "This occurrence was already recorded"
                        }
                    )
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to mark recurring paid") }
                onComplete(false)
            }
        }
    }

    fun quickAddExpense(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.addExpense(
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
                )
                runCatching { repository.recordCategoryKeywordUsage(description, categoryId) }
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isSavingExpense = false,
                        message = when {
                            result.queuedOffline -> "Saved offline — will sync automatically"
                            installmentMonths > 1 -> "Added $installmentMonths-month installment plan"
                            else -> "Expense added"
                        }
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = err.message ?: "Failed to add expense"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun quickAddIncome(
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.addIncome(
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    recurringId = recurringId,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        message = if (result.queuedOffline) {
                            "Saved offline — will sync automatically"
                        } else {
                            "Income added"
                        }
                    )
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to add income") }
                onComplete(false)
            }
        }
    }

    fun createExpenseWithGroupSplit(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        splitDrafts: List<GroupSplitDebtDraft>,
        onComplete: (ExpenseGroupSplitResult) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.createExpenseWithGroupSplit(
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
                    splitDrafts = splitDrafts
                )
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isSavingExpense = false,
                        error = if (!result.expenseSaved || result.failedBorrowers.isNotEmpty()) {
                            result.errorMessage
                        } else {
                            null
                        },
                        message = if (result.expenseSaved && result.failedBorrowers.isEmpty()) {
                            if (result.debtsCreated > 0) {
                                "Expense added & ${result.debtsCreated} IOU(s) created"
                            } else {
                                "Expense added"
                            }
                        } else {
                            null
                        }
                    )
                }
                onComplete(result)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val failure = ExpenseGroupSplitResult(
                    expenseSaved = false,
                    errorMessage = err.message ?: "Failed to add expense"
                )
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = failure.errorMessage
                    )
                }
                onComplete(failure)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun restoreExpense(expense: Expense, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreExpense(expense) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Expense restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore expense") }
                    onComplete(false)
                }
        }
    }

    fun restoreIncome(income: Income, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreIncome(income) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Income restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore income") }
                    onComplete(false)
                }
        }
    }

    fun updateIncome(
        id: String,
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updateIncome(
                    id = id,
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    recurringId = recurringId,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Income updated") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update income") }
                onComplete(false)
            }
        }
    }

    fun syncOfflineQueueNow(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.syncOfflineQueue() }
                .onSuccess { outcome ->
                    _uiState.update {
                        it.copy(
                            message = when {
                                outcome.syncedCount > 0 -> "Synced ${outcome.syncedCount} offline transaction(s)"
                                outcome.remainingCount == 0 -> "All offline transactions are synced"
                                outcome.requiresAuth -> "Sign in again to sync offline transactions"
                                else -> "Still offline — will retry automatically"
                            }
                        )
                    }
                    onComplete(outcome.syncedCount)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Offline sync failed") }
                    onComplete(0)
                }
        }
    }

    fun savePaymentMethodBilling(
        cardId: String,
        statementCutoffDay: Int?,
        dueDaysAfterCutoff: Int?,
        paymentDueDay: Int?,
        statementDueOverrides: Map<String, StatementDueOverride> = emptyMap(),
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updatePaymentMethodBilling(
                    id = cardId,
                    statementCutoffDay = statementCutoffDay,
                    dueDaysAfterCutoff = dueDaysAfterCutoff,
                    paymentDueDay = paymentDueDay,
                    statementDueOverrides = statementDueOverrides
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Billing cycle saved") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save billing cycle") }
                onComplete(false)
            }
        }
    }

    fun saveStatementDueOverride(
        card: PaymentMethod,
        statementKey: String,
        dueDateYmd: String?,
        paid: Boolean? = null,
        estimated: Boolean = false,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveStatementDueOverride(
                    card = card,
                    statementKey = statementKey,
                    dueDateYmd = dueDateYmd,
                    paid = paid,
                    estimated = estimated
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Statement due date saved") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save due date") }
                onComplete(false)
            }
        }
    }

    fun toggleStatementPaid(
        card: PaymentMethod,
        statementKey: String,
        paid: Boolean,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.toggleStatementPaid(card = card, statementKey = statementKey, paid = paid)
            }.onSuccess {
                _uiState.update {
                    it.copy(message = if (paid) "Statement marked paid" else "Statement marked unpaid")
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update statement status") }
                onComplete(false)
            }
        }
    }

    fun updateInstallmentGroup(
        groupId: String,
        update: InstallmentGroupUpdate,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.updateInstallmentGroup(groupId, update) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Installment plan updated") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to update installment plan") }
                    onComplete(false)
                }
        }
    }

    fun deleteFutureInstallments(
        groupId: String,
        fromDateYmd: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.deleteFutureInstallments(groupId, fromDateYmd) }
                .onSuccess { count ->
                    _uiState.update { it.copy(message = "Removed $count remaining installment(s)") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to delete future installments") }
                    onComplete(false)
                }
        }
    }

    fun searchAllTransactions(
        query: String,
        filters: GlobalSearchFilters = GlobalSearchFilters()
    ): List<GlobalSearchResult> {
        val state = _uiState.value
        return FinanceMath.searchAllTransactions(
            expenses = state.allExpenses,
            income = state.allIncome,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            wallets = state.wallets,
            query = query,
            filters = filters
        )
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun buildRecentTransactions(
        expenses: List<Expense>,
        income: List<Income>,
        visibleWalletIds: Set<String>
    ): List<RecentTxItem> {
        fun matchesWallet(wId: String): Boolean =
            visibleWalletIds.isEmpty() || visibleWalletIds.contains(wId)

        val expItems = expenses.filter { matchesWallet(it.walletId) }.map { e ->
            RecentTxItem(
                id = "exp-${e.id}",
                type = "expense",
                amount = e.amount,
                description = e.description?.takeIf { it.isNotBlank() } ?: e.categories?.name ?: "Expense",
                dateStr = e.expenseDate,
                createdAt = e.createdAt.orEmpty(),
                categoryIcon = e.categories?.icon,
                walletName = e.wallets?.name.orEmpty()
            )
        }

        val incItems = income.filter { matchesWallet(it.walletId) }.map { i ->
            RecentTxItem(
                id = "inc-${i.id}",
                type = "income",
                amount = i.amount,
                description = i.description?.takeIf { it.isNotBlank() } ?: "Income",
                dateStr = i.incomeDate,
                createdAt = i.createdAt.orEmpty(),
                categoryIcon = null,
                walletName = i.wallets?.name.orEmpty()
            )
        }

        return (expItems + incItems)
            .sortedWith(
                compareByDescending<RecentTxItem> { it.dateStr.take(10) }
                    .thenByDescending { it.createdAt }
                    .thenBy { it.id }
            )
            .take(5)
    }
}

// =====================================================================
// 3. ExpensesViewModel
// =====================================================================

data class ExpensesUiState(
    val selectedYear: Int = initialClampedYearMonth().first,
    val selectedMonth: Int = initialClampedYearMonth().second,
    val isCurrentMonth: Boolean = true,
    val selectedCategoryIds: Set<String> = emptySet(),
    val selectedPaymentMethodIds: Set<String> = emptySet(),
    val searchQuery: String = "",
    val sortOrder: TransactionSortOrder = TransactionSortOrder.DATE_DESC,
    val rawExpenses: List<Expense> = emptyList(),
    val filteredExpenses: List<Expense> = emptyList(),
    val allExpenses: List<Expense> = emptyList(),
    val allIncome: List<Income> = emptyList(),
    val installmentPlans: InstallmentPlanSummary = InstallmentPlanSummary(),
    val globalSearchResults: List<GlobalSearchResult> = emptyList(),
    val pendingOfflineCount: Int = 0,
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val variableBillRules: List<RecurringTransaction> = emptyList(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val templates: List<ExpenseTemplate> = emptyList(),
    val keywordStats: List<CategoryKeywordStat> = emptyList(),
    val usageSummaries: List<CategoryUsageSummary> = emptyList(),
    val autoSortCategories: Boolean = true,
    val totalAmount: Double = 0.0,
    val averageAmount: Double = 0.0,
    val isLoading: Boolean = false,
    val isSavingExpense: Boolean = false,
    val error: String? = null,
    val message: String? = null
) {
    val hasActiveFilters: Boolean
        get() = selectedCategoryIds.isNotEmpty() ||
            selectedPaymentMethodIds.isNotEmpty() ||
            searchQuery.isNotBlank()
}

class ExpensesViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(ExpensesUiState())
    val uiState: StateFlow<ExpensesUiState> = _uiState.asStateFlow()
    private val expenseSaveGuard = SubmitGuard()
    val pendingOfflineCount: StateFlow<Int> = repository.pendingOfflineCountFlow

    init {
        val (safeYear, safeMonth) = repository.activePeriod.value
        val cachedSmart = repository.getCachedSmartCategoryData()
        _uiState.update {
            it.copy(
                selectedYear = safeYear,
                selectedMonth = safeMonth,
                isCurrentMonth = isCurrentYearMonth(safeYear, safeMonth),
                keywordStats = cachedSmart.keywordStats,
                usageSummaries = cachedSmart.usageSummaries,
                autoSortCategories = cachedSmart.autoSortCategories,
                pendingOfflineCount = repository.pendingOfflineCountFlow.value
            )
        }

        viewModelScope.launch {
            repository.activePeriod.collect { (year, month) ->
                val cur = _uiState.value
                if (year != cur.selectedYear || month != cur.selectedMonth) {
                    _uiState.update {
                        it.copy(
                            selectedYear = year,
                            selectedMonth = month,
                            isCurrentMonth = isCurrentYearMonth(year, month)
                        )
                    }
                    if (repository.sessionStore.getSession() != null) {
                        refresh()
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.pendingOfflineCountFlow.collect { count ->
                _uiState.update { it.copy(pendingOfflineCount = count) }
            }
        }

        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val allExpDef = async { repository.getAllExpenses() }
                    val allIncDef = async { runCatching { repository.getAllIncome() }.getOrDefault(emptyList()) }
                    val walDef = async { repository.getWallets() }
                    val catDef = async { repository.getCategories() }
                    val pmDef = async { repository.getPaymentMethods() }
                    val recDef = async { runCatching { repository.getRecurring() }.getOrDefault(emptyList()) }
                    val sfDef = async { runCatching { repository.getSinkingFundsSafe().first }.getOrDefault(emptyList()) }
                    val smartDef = async {
                        runCatching { repository.getSmartCategoryData() }
                            .getOrElse { repository.getCachedSmartCategoryData() }
                    }
                    val tplDef = async {
                        runCatching { repository.getExpenseTemplatesSafe().first }.getOrDefault(emptyList())
                    }
                    Tuple8(
                        allExpDef.await(),
                        allIncDef.await(),
                        walDef.await(),
                        catDef.await(),
                        pmDef.await(),
                        recDef.await(),
                        sfDef.await(),
                        smartDef.await()
                    ) to tplDef.await()
                }
            }.onSuccess { (tuple8, templates) ->
                val (allExpenses, allIncome, wallets, categories, pms, recurring, sinkingFunds, smartData) = tuple8
                val ym = YearMonth.of(state.selectedYear, state.selectedMonth.coerceIn(1, 12))
                val monthStart = ym.atDay(1).format(FinanceMath.ISO_DATE)
                val monthEnd = ym.atEndOfMonth().format(FinanceMath.ISO_DATE)
                val expenses = allExpenses.filter {
                    val d = it.expenseDate.take(10)
                    d >= monthStart && d <= monthEnd
                }
                val installmentPlans = FinanceMath.computeInstallmentPlans(allExpenses)
                val variableBills = recurring.filter {
                    it.isActive && it.isVariableBill && it.type.equals("expense", ignoreCase = true)
                }
                _uiState.update { current ->
                    recomputeFilters(
                        current.copy(
                            rawExpenses = expenses,
                            allExpenses = allExpenses,
                            allIncome = allIncome,
                            installmentPlans = installmentPlans,
                            wallets = wallets,
                            categories = categories,
                            paymentMethods = pms,
                            variableBillRules = variableBills,
                            sinkingFunds = sinkingFunds,
                            templates = templates,
                            keywordStats = smartData.keywordStats,
                            usageSummaries = smartData.usageSummaries,
                            autoSortCategories = smartData.autoSortCategories,
                            isLoading = false,
                            error = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load expenses") }
            }
        }
    }

    fun setMonthYear(year: Int, month: Int) {
        val (cy, cm) = FinanceMath.clampToMonthFloor(year, month)
        if (cy == _uiState.value.selectedYear && cm == _uiState.value.selectedMonth) return
        repository.setActivePeriod(cy, cm)
        _uiState.update {
            it.copy(
                selectedYear = cy,
                selectedMonth = cm,
                isCurrentMonth = isCurrentYearMonth(cy, cm)
            )
        }
        refresh()
    }

    fun resetToToday() {
        val now = LocalDate.now()
        setMonthYear(now.year, now.monthValue)
    }

    fun toggleCategoryFilter(categoryId: String) {
        _uiState.update { state ->
            val next = state.selectedCategoryIds.toMutableSet()
            if (!next.add(categoryId)) next.remove(categoryId)
            recomputeFilters(state.copy(selectedCategoryIds = next))
        }
    }

    fun togglePaymentMethodFilter(paymentMethodId: String) {
        _uiState.update { state ->
            val next = state.selectedPaymentMethodIds.toMutableSet()
            if (!next.add(paymentMethodId)) next.remove(paymentMethodId)
            recomputeFilters(state.copy(selectedPaymentMethodIds = next))
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { recomputeFilters(it.copy(searchQuery = query)) }
    }

    fun setSortOrder(order: TransactionSortOrder) {
        _uiState.update { recomputeFilters(it.copy(sortOrder = order)) }
    }

    fun resetFilters() {
        _uiState.update {
            recomputeFilters(
                it.copy(
                    selectedCategoryIds = emptySet(),
                    selectedPaymentMethodIds = emptySet(),
                    searchQuery = ""
                )
            )
        }
    }

    fun addExpense(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        receiptPath: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isLoading = true, isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.addExpense(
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
                )
                runCatching { repository.recordCategoryKeywordUsage(description, categoryId) }
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isLoading = false,
                        isSavingExpense = false,
                        message = when {
                            result.queuedOffline -> "Saved offline — will sync automatically"
                            installmentMonths > 1 -> "Added $installmentMonths monthly installments"
                            else -> "Expense added"
                        }
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSavingExpense = false,
                        error = err.message ?: "Failed to add expense"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    private fun finishExpenseSave() {
        expenseSaveGuard.release()
        if (_uiState.value.isSavingExpense) {
            _uiState.update { it.copy(isLoading = false, isSavingExpense = false) }
        }
    }

    fun createExpenseWithGroupSplit(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        splitDrafts: List<GroupSplitDebtDraft>,
        onComplete: (ExpenseGroupSplitResult) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isLoading = true, isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.createExpenseWithGroupSplit(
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
                    splitDrafts = splitDrafts
                )
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isLoading = false,
                        isSavingExpense = false,
                        error = if (!result.expenseSaved || result.failedBorrowers.isNotEmpty()) {
                            result.errorMessage
                        } else {
                            null
                        },
                        message = if (result.expenseSaved && result.failedBorrowers.isEmpty()) {
                            if (result.debtsCreated > 0) {
                                "Expense added & ${result.debtsCreated} IOU(s) created"
                            } else {
                                "Expense added"
                            }
                        } else {
                            null
                        }
                    )
                }
                onComplete(result)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val failure = ExpenseGroupSplitResult(
                    expenseSaved = false,
                    errorMessage = err.message ?: "Failed to add expense"
                )
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSavingExpense = false,
                        error = failure.errorMessage
                    )
                }
                onComplete(failure)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun updateExpense(
        id: String,
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        receiptPath: String? = null,
        clearReceiptPath: Boolean = false,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        val existing = _uiState.value.rawExpenses.firstOrNull { it.id == id }
            ?: _uiState.value.allExpenses.firstOrNull { it.id == id }
        _uiState.update { it.copy(isLoading = true, isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                repository.updateExpense(
                    id = id,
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
                    previousDescription = existing?.description,
                    previousCategoryId = existing?.categoryId,
                    receiptPath = receiptPath,
                    clearReceiptPath = clearReceiptPath
                )
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isLoading = false,
                        isSavingExpense = false,
                        message = "Expense updated"
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSavingExpense = false,
                        error = err.message ?: "Failed to update expense"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteExpense(id) }
                .onSuccess { _uiState.update { it.copy(message = "Expense deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete expense") } }
        }
    }

    fun createTemplate(
        name: String,
        amount: Double,
        description: String?,
        categoryId: String?,
        paymentMethodId: String?,
        expenseClass: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val nextOrder = (_uiState.value.templates.maxOfOrNull { it.sortOrder } ?: 0) + 1
            runCatching {
                repository.createExpenseTemplate(
                    name = name,
                    amount = amount,
                    description = description,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    expenseClass = expenseClass,
                    sortOrder = nextOrder
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Template \"${name.trim()}\" saved") }
                onDone?.invoke(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save template") }
                onDone?.invoke(false)
            }
        }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteExpenseTemplate(id) }
                .onSuccess { _uiState.update { it.copy(message = "Template deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete template") } }
        }
    }

    fun bulkUpdateExpenses(
        ids: List<String>,
        categoryId: String? = null,
        expenseClass: String? = null,
        paymentMethodId: String? = null,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        if (ids.isEmpty()) {
            onDone?.invoke(false)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.bulkUpdateExpenses(
                    ids = ids,
                    categoryId = categoryId,
                    expenseClass = expenseClass,
                    paymentMethodId = paymentMethodId
                )
            }.onSuccess { updated ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        message = "Updated ${updated.size} expense${if (updated.size == 1) "" else "s"}"
                    )
                }
                onDone?.invoke(true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Bulk update failed") }
                onDone?.invoke(false)
            }
        }
    }

    fun bulkDeleteExpenses(ids: List<String>, onDeleted: (List<Expense>) -> Unit) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.bulkDeleteExpenses(ids) }
                .onSuccess { deleted ->
                    _uiState.update { it.copy(message = "Deleted ${deleted.size} expenses") }
                    onDeleted(deleted)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Bulk delete failed") }
                }
        }
    }

    fun restoreExpenses(rows: List<Expense>) {
        if (rows.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.restoreExpenses(rows) }
                .onSuccess { restored ->
                    _uiState.update {
                        it.copy(message = "Restored ${restored.size} expense${if (restored.size == 1) "" else "s"}")
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore expenses") }
                }
        }
    }

    fun uploadReceipt(
        bytes: ByteArray,
        mimeType: String,
        kind: String,
        onResult: (String?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                repository.uploadReceipt(
                    bytes = bytes,
                    kind = kind,
                    recordId = UUID.randomUUID().toString(),
                    extension = receiptMimeToExtension(mimeType),
                    mimeType = mimeType
                )
            }.onSuccess { path ->
                onResult(path, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "Failed to upload receipt")
            }
        }
    }

    fun downloadReceiptBytes(
        path: String,
        onResult: (ByteArray?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching { repository.downloadReceiptBytes(path) }
                .onSuccess { bytes -> onResult(bytes, null) }
                .onFailure { err -> onResult(null, err.message ?: "Failed to load receipt") }
        }
    }

    fun deleteReceipt(
        path: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching { repository.deleteReceipt(path) }
                .onSuccess { onDone?.invoke(true) }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to delete receipt") }
                    onDone?.invoke(false)
                }
        }
    }

    fun restoreExpense(expense: Expense, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreExpense(expense) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Expense restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore expense") }
                    onComplete(false)
                }
        }
    }

    fun updateInstallmentGroup(
        groupId: String,
        update: InstallmentGroupUpdate,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.updateInstallmentGroup(groupId, update) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Installment plan updated") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to update installment plan") }
                    onComplete(false)
                }
        }
    }

    fun deleteFutureInstallments(
        groupId: String,
        fromDateYmd: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.deleteFutureInstallments(groupId, fromDateYmd) }
                .onSuccess { count ->
                    _uiState.update { it.copy(message = "Removed $count remaining installment(s)") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to delete future installments") }
                    onComplete(false)
                }
        }
    }

    fun searchAllTransactions(
        query: String,
        filters: GlobalSearchFilters = GlobalSearchFilters()
    ): List<GlobalSearchResult> {
        val state = _uiState.value
        val results = FinanceMath.searchAllTransactions(
            expenses = state.allExpenses,
            income = state.allIncome,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            wallets = state.wallets,
            query = query,
            filters = filters
        )
        _uiState.update { it.copy(globalSearchResults = results) }
        return results
    }

    fun syncOfflineQueueNow(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.syncOfflineQueue() }
                .onSuccess { outcome ->
                    _uiState.update {
                        it.copy(
                            message = if (outcome.syncedCount > 0) {
                                "Synced ${outcome.syncedCount} offline transaction(s)"
                            } else {
                                "Offline queue checked"
                            }
                        )
                    }
                    onComplete(outcome.syncedCount)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Offline sync failed") }
                    onComplete(0)
                }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun recomputeFilters(state: ExpensesUiState): ExpensesUiState {
        val q = state.searchQuery.trim().lowercase()
        val catMap = state.categories.associateBy { it.id }
        val pmMap = state.paymentMethods.associateBy { it.id }

        val filtered = state.rawExpenses.filter { e ->
            val matchCat = state.selectedCategoryIds.isEmpty() ||
                (e.categoryId != null && state.selectedCategoryIds.contains(e.categoryId))
            val matchPm = state.selectedPaymentMethodIds.isEmpty() ||
                (e.paymentMethodId != null && state.selectedPaymentMethodIds.contains(e.paymentMethodId))
            if (!matchCat || !matchPm) return@filter false

            if (q.isEmpty()) return@filter true
            val haystack = listOfNotNull(
                e.description,
                catMap[e.categoryId]?.name ?: e.categories?.name,
                pmMap[e.paymentMethodId]?.label ?: e.paymentMethods?.label,
                e.amount.toString(),
                FinanceMath.formatPhpCurrency(e.amount)
            ).joinToString(" ").lowercase()
            haystack.contains(q)
        }

        val sorted = when (state.sortOrder) {
            TransactionSortOrder.DATE_DESC -> filtered.sortedWith(
                compareByDescending<Expense> { it.expenseDate.take(10) }
                    .thenByDescending { it.createdAt.orEmpty() }
                    .thenBy { it.id }
            )
            TransactionSortOrder.DATE_ASC -> filtered.sortedWith(
                compareBy<Expense> { it.expenseDate.take(10) }
                    .thenBy { it.createdAt.isNullOrBlank() }
                    .thenBy { it.createdAt.orEmpty() }
                    .thenBy { it.id }
            )
            TransactionSortOrder.AMOUNT_DESC -> filtered.sortedByDescending { it.amount }
            TransactionSortOrder.AMOUNT_ASC -> filtered.sortedBy { it.amount }
        }

        val total = sorted.sumOf { it.amount }
        val avg = if (sorted.isNotEmpty()) total / sorted.size else 0.0

        return state.copy(
            filteredExpenses = sorted,
            totalAmount = total,
            averageAmount = avg
        )
    }
}

// =====================================================================
// 4. IncomeViewModel
// =====================================================================

data class IncomeUiState(
    val selectedYear: Int = initialClampedYearMonth().first,
    val selectedMonth: Int = initialClampedYearMonth().second,
    val isCurrentMonth: Boolean = true,
    val searchQuery: String = "",
    val sortOrder: TransactionSortOrder = TransactionSortOrder.DATE_DESC,
    val rawIncome: List<Income> = emptyList(),
    val filteredIncome: List<Income> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val totalAmount: Double = 0.0,
    val averageAmount: Double = 0.0,
    val isLoading: Boolean = false,
    val error: String? = null,
    val message: String? = null
) {
    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank()
}

class IncomeViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(IncomeUiState())
    val uiState: StateFlow<IncomeUiState> = _uiState.asStateFlow()

    init {
        val (safeYear, safeMonth) = repository.activePeriod.value
        _uiState.update {
            it.copy(
                selectedYear = safeYear,
                selectedMonth = safeMonth,
                isCurrentMonth = isCurrentYearMonth(safeYear, safeMonth)
            )
        }

        viewModelScope.launch {
            repository.activePeriod.collect { (year, month) ->
                val cur = _uiState.value
                if (year != cur.selectedYear || month != cur.selectedMonth) {
                    _uiState.update {
                        it.copy(
                            selectedYear = year,
                            selectedMonth = month,
                            isCurrentMonth = isCurrentYearMonth(year, month)
                        )
                    }
                    if (repository.sessionStore.getSession() != null) {
                        refresh()
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val incDef = async { repository.getIncomeForMonth(state.selectedYear, state.selectedMonth) }
                    val walDef = async { repository.getWallets() }
                    val sfDef = async { repository.getSinkingFundsSafe().first }
                    Triple(incDef.await(), walDef.await(), sfDef.await())
                }
            }.onSuccess { (incomeList, wallets, sinkingFunds) ->
                _uiState.update { current ->
                    recomputeFilters(
                        current.copy(
                            rawIncome = incomeList,
                            wallets = wallets,
                            sinkingFunds = sinkingFunds,
                            isLoading = false,
                            error = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load income") }
            }
        }
    }

    fun setMonthYear(year: Int, month: Int) {
        val (cy, cm) = FinanceMath.clampToMonthFloor(year, month)
        if (cy == _uiState.value.selectedYear && cm == _uiState.value.selectedMonth) return
        repository.setActivePeriod(cy, cm)
        _uiState.update {
            it.copy(
                selectedYear = cy,
                selectedMonth = cm,
                isCurrentMonth = isCurrentYearMonth(cy, cm)
            )
        }
        refresh()
    }

    fun resetToToday() {
        val now = LocalDate.now()
        setMonthYear(now.year, now.monthValue)
    }

    fun setSearchQuery(query: String) {
        _uiState.update { recomputeFilters(it.copy(searchQuery = query)) }
    }

    fun setSortOrder(order: TransactionSortOrder) {
        _uiState.update { recomputeFilters(it.copy(sortOrder = order)) }
    }

    fun resetFilters() {
        _uiState.update { recomputeFilters(it.copy(searchQuery = "")) }
    }

    fun addIncome(
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.addIncome(
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    recurringId = recurringId,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            message = if (result.queuedOffline) {
                                "Saved offline — will sync automatically"
                            } else {
                                "Income added"
                            }
                        )
                    }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to add income") }
                    onComplete(false)
                }
        }
    }

    fun updateIncome(
        id: String,
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.updateIncome(
                    id = id,
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    recurringId = recurringId,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false, message = "Income updated") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to update income") }
                    onComplete(false)
                }
        }
    }

    fun deleteIncome(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteIncome(id) }
                .onSuccess { _uiState.update { it.copy(message = "Income deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete income") } }
        }
    }

    fun restoreIncome(income: Income, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreIncome(income) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Income restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore income") }
                    onComplete(false)
                }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun recomputeFilters(state: IncomeUiState): IncomeUiState {
        val q = state.searchQuery.trim().lowercase()

        val filtered = state.rawIncome.filter { inc ->
            if (q.isEmpty()) return@filter true
            val haystack = listOfNotNull(
                inc.description,
                inc.amount.toString(),
                FinanceMath.formatPhpCurrency(inc.amount)
            ).joinToString(" ").lowercase()
            haystack.contains(q)
        }

        val sorted = when (state.sortOrder) {
            TransactionSortOrder.DATE_DESC -> filtered.sortedWith(
                compareByDescending<Income> { it.incomeDate.take(10) }
                    .thenByDescending { it.createdAt.orEmpty() }
                    .thenBy { it.id }
            )
            TransactionSortOrder.DATE_ASC -> filtered.sortedWith(
                compareBy<Income> { it.incomeDate.take(10) }
                    .thenBy { it.createdAt.isNullOrBlank() }
                    .thenBy { it.createdAt.orEmpty() }
                    .thenBy { it.id }
            )
            TransactionSortOrder.AMOUNT_DESC -> filtered.sortedByDescending { it.amount }
            TransactionSortOrder.AMOUNT_ASC -> filtered.sortedBy { it.amount }
        }

        val total = sorted.sumOf { it.amount }
        val avg = if (sorted.isNotEmpty()) total / sorted.size else 0.0

        return state.copy(
            filteredIncome = sorted,
            totalAmount = total,
            averageAmount = avg
        )
    }
}

// =====================================================================
// 5. CalendarViewModel
// =====================================================================

data class CalendarDayTotals(
    val dateStr: String,
    val totalIncome: Double,
    val totalExpense: Double,
    val hasProjected: Boolean
) {
    val net: Double get() = totalIncome - totalExpense
}

data class CalendarUiState(
    val selectedYear: Int = initialClampedYearMonth().first,
    val selectedMonth: Int = initialClampedYearMonth().second,
    val isCurrentMonth: Boolean = true,
    val selectedDate: String? = null,
    val rawExpenses: List<Expense> = emptyList(),
    val rawIncome: List<Income> = emptyList(),
    val suppressionExpenses: List<Expense> = emptyList(),
    val suppressionIncome: List<Income> = emptyList(),
    val recurring: List<RecurringTransaction> = emptyList(),
    val allExpenses: List<Expense> = emptyList(),
    val allIncome: List<Income> = emptyList(),
    val flexibleItems: List<FlexiblePendingItem> = emptyList(),
    val dayTotals: Map<String, CalendarDayTotals> = emptyMap(),
    val selectedDayExpenses: List<Expense> = emptyList(),
    val selectedDayIncome: List<Income> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val keywordStats: List<CategoryKeywordStat> = emptyList(),
    val usageSummaries: List<CategoryUsageSummary> = emptyList(),
    val autoSortCategories: Boolean = true,
    val isLoading: Boolean = false,
    val isSavingExpense: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class CalendarViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()
    private val expenseSaveGuard = SubmitGuard()

    init {
        val (safeYear, safeMonth) = repository.activePeriod.value
        val cachedSmart = repository.getCachedSmartCategoryData()
        _uiState.update {
            it.copy(
                selectedYear = safeYear,
                selectedMonth = safeMonth,
                isCurrentMonth = isCurrentYearMonth(safeYear, safeMonth),
                keywordStats = cachedSmart.keywordStats,
                usageSummaries = cachedSmart.usageSummaries,
                autoSortCategories = cachedSmart.autoSortCategories
            )
        }

        viewModelScope.launch {
            repository.activePeriod.collect { (year, month) ->
                val cur = _uiState.value
                if (year != cur.selectedYear || month != cur.selectedMonth) {
                    _uiState.update {
                        it.copy(
                            selectedYear = year,
                            selectedMonth = month,
                            isCurrentMonth = isCurrentYearMonth(year, month),
                            selectedDate = null
                        )
                    }
                    if (repository.sessionStore.getSession() != null) {
                        refresh()
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val expDef = async { repository.getExpensesForMonth(state.selectedYear, state.selectedMonth) }
                    val incDef = async { repository.getIncomeForMonth(state.selectedYear, state.selectedMonth) }
                    val recDef = async { repository.getRecurring() }
                    val walDef = async { repository.getWallets() }
                    val catDef = async { repository.getCategories() }
                    val pmDef = async { repository.getPaymentMethods() }
                    val sfDef = async { repository.getSinkingFundsSafe().first }
                    val smartDef = async {
                        runCatching { repository.getSmartCategoryData() }
                            .getOrElse { repository.getCachedSmartCategoryData() }
                    }
                    val allExpIncDef = async {
                        coroutineScope {
                            val allExp = async { runCatching { repository.getAllExpenses() }.getOrElse { emptyList() } }
                            val allInc = async { runCatching { repository.getAllIncome() }.getOrElse { emptyList() } }
                            allExp.await() to allInc.await()
                        }
                    }
                    Triple(
                        Tuple8(
                            expDef.await(),
                            incDef.await(),
                            recDef.await(),
                            walDef.await(),
                            catDef.await(),
                            pmDef.await(),
                            sfDef.await(),
                            smartDef.await()
                        ),
                        allExpIncDef.await().first,
                        allExpIncDef.await().second
                    )
                }
            }.onSuccess { (tuple8, allExp, allInc) ->
                val (expenses, income, recurring, wallets, categories, pms, sinkingFunds, smartData) = tuple8
                _uiState.update { current ->
                    recomputeCalendar(
                        current.copy(
                            rawExpenses = expenses,
                            rawIncome = income,
                            suppressionExpenses = allExp,
                            suppressionIncome = allInc,
                            recurring = recurring,
                            wallets = wallets,
                            categories = categories,
                            paymentMethods = pms,
                            sinkingFunds = sinkingFunds,
                            keywordStats = smartData.keywordStats,
                            usageSummaries = smartData.usageSummaries,
                            autoSortCategories = smartData.autoSortCategories,
                            isLoading = false,
                            error = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load calendar") }
            }
        }
    }

    fun setMonthYear(year: Int, month: Int) {
        val (cy, cm) = FinanceMath.clampToMonthFloor(year, month)
        if (cy == _uiState.value.selectedYear && cm == _uiState.value.selectedMonth) return
        repository.setActivePeriod(cy, cm)
        _uiState.update {
            it.copy(
                selectedYear = cy,
                selectedMonth = cm,
                isCurrentMonth = isCurrentYearMonth(cy, cm),
                selectedDate = null
            )
        }
        refresh()
    }

    fun resetToToday() {
        val now = LocalDate.now()
        setMonthYear(now.year, now.monthValue)
    }

    fun selectDate(dateStr: String?) {
        _uiState.update { recomputeCalendar(it.copy(selectedDate = dateStr)) }
    }

    private fun finishExpenseSave() {
        expenseSaveGuard.release()
        if (_uiState.value.isSavingExpense) {
            _uiState.update { it.copy(isSavingExpense = false) }
        }
    }

    fun logFlexibleRecurring(
        rule: RecurringTransaction,
        amount: Double = rule.amount,
        dateStr: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        paymentMethodId: String? = rule.paymentMethodId,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                repository.logFlexibleRecurring(
                    rule = rule,
                    amount = amount,
                    dateStr = dateStr,
                    paymentMethodId = paymentMethodId
                )
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        message = "Logged ${rule.description ?: "recurring item"}"
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = err.message ?: "Failed to log recurring item"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun markRecurringPaid(
        rule: RecurringTransaction,
        paidDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        amount: Double = rule.amount,
        paymentMethodId: String? = rule.paymentMethodId,
        occurrenceDate: String? = null,
        budgetAllocation: String = FinanceMath.INCOME_ALLOC_BUDGET,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.markRecurringPaid(
                    rule = rule,
                    paidDate = paidDate,
                    amount = amount,
                    paymentMethodId = paymentMethodId,
                    occurrenceDate = occurrenceDate,
                    budgetAllocation = budgetAllocation
                )
            }.onSuccess { inserted ->
                val label = rule.description?.takeIf { it.isNotBlank() } ?: rule.categories?.name ?: "recurring item"
                _uiState.update {
                    it.copy(
                        message = if (inserted) {
                            "Marked $label paid"
                        } else {
                            "This occurrence was already recorded"
                        }
                    )
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to mark recurring paid") }
                onComplete(false)
            }
        }
    }

    fun addExpense(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.addExpense(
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
                )
                runCatching { repository.recordCategoryKeywordUsage(description, categoryId) }
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isSavingExpense = false,
                        message = if (result.queuedOffline) {
                            "Saved offline — will sync automatically"
                        } else {
                            "Expense added"
                        }
                    )
                }
                onComplete(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = err.message ?: "Failed to add expense"
                    )
                }
                onComplete(false)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun addIncome(
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.addIncome(
                    walletId = walletId,
                    amount = amount,
                    description = description,
                    incomeDate = incomeDate,
                    recurringId = recurringId,
                    budgetAllocation = budgetAllocation,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits
                )
            }
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            message = if (result.queuedOffline) {
                                "Saved offline — will sync automatically"
                            } else {
                                "Income added"
                            }
                        )
                    }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to add income") }
                    onComplete(false)
                }
        }
    }

    fun createExpenseWithGroupSplit(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        splitDrafts: List<GroupSplitDebtDraft>,
        onComplete: (ExpenseGroupSplitResult) -> Unit = {}
    ) {
        if (!expenseSaveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSavingExpense = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.createExpenseWithGroupSplit(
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
                    splitDrafts = splitDrafts
                )
                val updatedSmart = repository.getCachedSmartCategoryData()
                _uiState.update {
                    it.copy(
                        keywordStats = updatedSmart.keywordStats,
                        usageSummaries = updatedSmart.usageSummaries,
                        isSavingExpense = false,
                        error = if (!result.expenseSaved || result.failedBorrowers.isNotEmpty()) {
                            result.errorMessage
                        } else {
                            null
                        },
                        message = if (result.expenseSaved && result.failedBorrowers.isEmpty()) {
                            if (result.debtsCreated > 0) {
                                "Expense added & ${result.debtsCreated} IOU(s) created"
                            } else {
                                "Expense added"
                            }
                        } else {
                            null
                        }
                    )
                }
                onComplete(result)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val failure = ExpenseGroupSplitResult(
                    expenseSaved = false,
                    errorMessage = err.message ?: "Failed to add expense"
                )
                _uiState.update {
                    it.copy(
                        isSavingExpense = false,
                        error = failure.errorMessage
                    )
                }
                onComplete(failure)
            } finally {
                finishExpenseSave()
            }
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteExpense(id) }
                .onSuccess { _uiState.update { it.copy(message = "Expense deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete expense") } }
        }
    }

    fun restoreExpense(expense: Expense, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreExpense(expense) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Expense restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore expense") }
                    onComplete(false)
                }
        }
    }

    fun deleteIncome(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteIncome(id) }
                .onSuccess { _uiState.update { it.copy(message = "Income deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete income") } }
        }
    }

    fun restoreIncome(income: Income, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repository.restoreIncome(income) }
                .onSuccess {
                    _uiState.update { it.copy(message = "Income restored") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to restore income") }
                    onComplete(false)
                }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun recomputeCalendar(state: CalendarUiState): CalendarUiState {
        val projection = FinanceMath.projectCalendarMonth(
            recurring = state.recurring,
            year = state.selectedYear,
            month = state.selectedMonth,
            postedExpenses = state.suppressionExpenses.ifEmpty { state.rawExpenses },
            postedIncome = state.suppressionIncome.ifEmpty { state.rawIncome }
        )

        val allExp = state.rawExpenses + projection.projectedExpenses
        val allInc = state.rawIncome + projection.projectedIncome

        val totalsMap = mutableMapOf<String, CalendarDayTotals>()
        allExp.forEach { e ->
            val key = e.expenseDate.take(10)
            val prev = totalsMap[key] ?: CalendarDayTotals(key, 0.0, 0.0, false)
            totalsMap[key] = prev.copy(
                totalExpense = prev.totalExpense + e.amount,
                hasProjected = prev.hasProjected || e.isProjected
            )
        }
        allInc.forEach { i ->
            val key = i.incomeDate.take(10)
            val prev = totalsMap[key] ?: CalendarDayTotals(key, 0.0, 0.0, false)
            totalsMap[key] = prev.copy(
                totalIncome = prev.totalIncome + i.amount,
                hasProjected = prev.hasProjected || i.isProjected
            )
        }

        val dayExp = state.selectedDate?.let { sel ->
            allExp.filter { it.expenseDate.take(10) == sel }
        } ?: emptyList()

        val dayInc = state.selectedDate?.let { sel ->
            allInc.filter { it.incomeDate.take(10) == sel }
        } ?: emptyList()

        return state.copy(
            allExpenses = allExp,
            allIncome = allInc,
            flexibleItems = projection.flexibleItems,
            dayTotals = totalsMap,
            selectedDayExpenses = dayExp,
            selectedDayIncome = dayInc
        )
    }
}

// =====================================================================
// 6. RecurringViewModel
// =====================================================================

data class RecurringUiState(
    val items: List<RecurringTransaction> = emptyList(),
    val summary: RecurringSummary = RecurringSummary(0, 0, 0.0, 0.0, false, null, null),
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class RecurringViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(RecurringUiState())
    val uiState: StateFlow<RecurringUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val recDef = async { repository.getRecurring() }
                    val walDef = async { repository.getWallets() }
                    val catDef = async { repository.getCategories() }
                    val pmDef = async { repository.getPaymentMethods() }
                    Tuple4(recDef.await(), walDef.await(), catDef.await(), pmDef.await())
                }
            }.onSuccess { (items, wallets, categories, pms) ->
                _uiState.update {
                    it.copy(
                        items = items,
                        summary = FinanceMath.computeRecurringSummary(items),
                        wallets = wallets,
                        categories = categories,
                        paymentMethods = pms,
                        isLoading = false,
                        error = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load recurring rules") }
            }
        }
    }

    fun saveRecurring(
        editingId: String?,
        type: String,
        amount: Double,
        description: String?,
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        frequencyType: String,
        dayOfMonth: Int?,
        startDate: String?,
        intervalDays: Int?,
        isActive: Boolean,
        expenseClass: String = FinanceMath.EXPENSE_CLASS_ESSENTIAL,
        endOfMonth: Boolean = false,
        isVariableBill: Boolean = false,
        spilloverWantsPct: Double = 50.0,
        endDate: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                if (editingId != null) {
                    repository.updateRecurring(
                        id = editingId,
                        type = type,
                        amount = amount,
                        description = description,
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        frequencyType = frequencyType,
                        dayOfMonth = dayOfMonth,
                        startDate = startDate,
                        intervalDays = intervalDays,
                        isActive = isActive,
                        expenseClass = expenseClass,
                        endOfMonth = endOfMonth,
                        isVariableBill = isVariableBill,
                        spilloverWantsPct = spilloverWantsPct,
                        endDate = endDate
                    )
                } else {
                    repository.addRecurring(
                        type = type,
                        amount = amount,
                        description = description,
                        walletId = walletId,
                        categoryId = categoryId,
                        paymentMethodId = paymentMethodId,
                        frequencyType = frequencyType,
                        dayOfMonth = dayOfMonth,
                        startDate = startDate,
                        intervalDays = intervalDays,
                        isActive = isActive,
                        expenseClass = expenseClass,
                        endOfMonth = endOfMonth,
                        isVariableBill = isVariableBill,
                        spilloverWantsPct = spilloverWantsPct,
                        endDate = endDate
                    )
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        message = if (editingId != null) "Recurring rule updated" else "Recurring rule created"
                    )
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to save recurring rule") }
                onComplete(false)
            }
        }
    }

    fun toggleActive(id: String, nextActive: Boolean) {
        viewModelScope.launch {
            runCatching { repository.toggleRecurringActive(id, nextActive) }
                .onSuccess {
                    _uiState.update {
                        it.copy(message = if (nextActive) "Automation resumed" else "Automation paused")
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to update status") }
                }
        }
    }

    fun markRecurringPaid(
        rule: RecurringTransaction,
        paidDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        amount: Double = rule.amount,
        paymentMethodId: String? = rule.paymentMethodId,
        occurrenceDate: String? = null,
        budgetAllocation: String = FinanceMath.INCOME_ALLOC_BUDGET,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.markRecurringPaid(
                    rule = rule,
                    paidDate = paidDate,
                    amount = amount,
                    paymentMethodId = paymentMethodId,
                    occurrenceDate = occurrenceDate,
                    budgetAllocation = budgetAllocation
                )
            }.onSuccess { inserted ->
                val label = rule.description?.takeIf { it.isNotBlank() } ?: rule.categories?.name ?: "recurring rule"
                _uiState.update {
                    it.copy(
                        message = if (inserted) {
                            "Marked $label paid"
                        } else {
                            "This occurrence was already recorded"
                        }
                    )
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to mark recurring paid") }
                onComplete(false)
            }
        }
    }

    fun deleteRecurring(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteRecurring(id) }
                .onSuccess { _uiState.update { it.copy(message = "Recurring rule deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete rule") } }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }
}

// =====================================================================
// 7. SettingsViewModel
// =====================================================================

data class SettingsUiState(
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val templates: List<ExpenseTemplate> = emptyList(),
    val userEmail: String? = null,
    val aiExportYear: Int = initialClampedYearMonth().first,
    val aiExportMonth: Int = initialClampedYearMonth().second,
    val aiExportIncludeAllTime: Boolean = true,
    val aiExportFormat: AiExportFormat = AiExportFormat.MARKDOWN,
    val aiExportPeriodLabel: String = "",
    val aiExportMarkdown: String? = null,
    val aiExportSectionCount: Int = 0,
    val aiExportLineCount: Int = 0,
    val aiExportRecordCount: Int = 0,
    val backupValidation: BackupValidationResult? = null,
    val restoreInProgress: Boolean = false,
    val restoreResult: BackupRestoreResult? = null,
    val csvImportInProgress: Boolean = false,
    val pendingOfflineCount: Int = 0,
    val billReminderSettings: BillReminderSettings = BillReminderSettings(),
    val budgetSettings: BudgetSettings = BudgetSettings(),
    val autoSortCategories: Boolean = true,
    val isExporting: Boolean = false,
    val isSyncingOffline: Boolean = false,
    val isLoading: Boolean = false,
    val isSeeding: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class SettingsViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            userEmail = repository.sessionStore.getSession()?.user?.email,
            pendingOfflineCount = repository.pendingOfflineCountFlow.value,
            billReminderSettings = repository.billReminderSettingsFlow.value,
            autoSortCategories = repository.getCachedSmartCategoryData().autoSortCategories
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    val pendingOfflineCount: StateFlow<Int> = repository.pendingOfflineCountFlow
    val billReminderSettings: StateFlow<BillReminderSettings> = repository.billReminderSettingsFlow

    private var cachedExportBundle: DashboardBundle? = null
    private var cachedExportYear: Int = initialClampedYearMonth().first
    private var cachedExportMonth: Int = initialClampedYearMonth().second

    init {
        viewModelScope.launch {
            repository.pendingOfflineCountFlow.collect { count ->
                _uiState.update { it.copy(pendingOfflineCount = count) }
            }
        }
        viewModelScope.launch {
            repository.billReminderSettingsFlow.collect { settings ->
                _uiState.update { it.copy(billReminderSettings = settings) }
            }
        }
        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    private fun buildAiSnapshotFromBundle(
        bundle: DashboardBundle,
        curYear: Int,
        curMonth: Int,
        includeAllTime: Boolean
    ): Triple<String, String, Triple<Int, Int, Int>> {
        val visibleIds = bundle.summary.walletsData.map { it.wallet.id }.toSet()
        val now = LocalDate.now()
        val cashOnHand = FinanceMath.computeCashOnHand(
            income = bundle.allIncome,
            expenses = bundle.allExpenses,
            recurringTransactions = bundle.recurring,
            selectedYear = curYear,
            selectedMonth = curMonth,
            nowYear = now.year,
            nowMonth = now.monthValue,
            visibleWalletIds = visibleIds
        )
        val budgetPlan = FinanceMath.computeBudgetPlan(
            year = curYear,
            month = curMonth,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            recurring = bundle.recurring,
            budgetSettings = bundle.budgetSettings,
            sinkingFunds = bundle.sinkingFunds,
            variableBillMonths = bundle.variableBillMonths,
            visibleWalletIds = visibleIds,
            allIncome = bundle.allIncome,
            allExpenses = bundle.allExpenses,
            bucketTransfers = bundle.bucketTransfers
        )
        val prevYm = YearMonth.of(curYear, curMonth.coerceIn(1, 12)).minusMonths(1)
        val prevPlan = if (!FinanceMath.isBeforeMonthFloor(prevYm.year, prevYm.monthValue)) {
            val prevStart = prevYm.atDay(1).format(FinanceMath.ISO_DATE)
            val prevEnd = prevYm.atEndOfMonth().format(FinanceMath.ISO_DATE)
            FinanceMath.computeBudgetPlan(
                year = prevYm.year,
                month = prevYm.monthValue,
                monthExpenses = bundle.allExpenses.filter { it.expenseDate.take(10) in prevStart..prevEnd },
                monthIncome = bundle.allIncome.filter { it.incomeDate.take(10) in prevStart..prevEnd },
                recurring = bundle.recurring,
                budgetSettings = bundle.budgetSettings,
                sinkingFunds = bundle.sinkingFunds,
                variableBillMonths = bundle.variableBillMonths,
                visibleWalletIds = visibleIds,
                allIncome = bundle.allIncome,
                allExpenses = bundle.allExpenses,
                bucketTransfers = bundle.bucketTransfers
            )
        } else {
            null
        }
        val todaySpent = FinanceMath.computeTodaySpent(
            expenses = bundle.allExpenses,
            visibleWalletIds = visibleIds,
            today = now
        )
        val paceSummary = FinanceMath.computePaceDelta(bundle.summary.trendData)
        val recurringSummary = FinanceMath.computeRecurringSummary(
            items = bundle.recurring,
            today = now,
            visibleWalletIds = visibleIds
        )
        val monthCloseout = FinanceMath.computeMonthCloseoutSummary(
            plan = budgetPlan,
            prevPlan = prevPlan,
            bucketTransfers = bundle.bucketTransfers,
            today = now
        )
        val cardStatements = bundle.paymentMethods
            .filter { it.type.equals("credit", ignoreCase = true) && it.statementCutoffDay != null }
            .flatMap { card ->
                FinanceMath.listCreditCardStatements(
                    card = card,
                    anchorYear = curYear,
                    anchorMonth = curMonth,
                    expenses = bundle.allExpenses,
                    today = now,
                    monthsBack = 2,
                    monthsForward = 1
                )
            }
        val installmentPlans = FinanceMath.computeInstallmentPlans(
            allExpenses = bundle.allExpenses,
            today = now
        )
        val upcomingReminders = FinanceMath.computeUpcomingBillReminders(
            recurring = bundle.recurring,
            paymentMethods = bundle.paymentMethods,
            monthExpenses = bundle.monthExpenses,
            allExpenses = bundle.allExpenses,
            variableBillMonths = bundle.variableBillMonths,
            today = now,
            leadDays = 14,
            includeFlexible = true,
            debts = bundle.debts
        )
        val periodLabel = YearMonth.of(curYear, curMonth.coerceIn(1, 12))
            .atDay(1)
            .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
        val markdown = AiFinanceExport.buildMarkdownReport(
            periodLabel = periodLabel,
            generatedDate = now.format(FinanceMath.ISO_DATE),
            plan = budgetPlan,
            budgetSettings = bundle.budgetSettings,
            cashOnHand = cashOnHand,
            recurring = bundle.recurring,
            sinkingFunds = bundle.sinkingFunds,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            categories = bundle.categories,
            year = curYear,
            month = curMonth,
            prevPlan = prevPlan,
            dashboardSummary = bundle.summary,
            todaySpent = todaySpent,
            paceSummary = paceSummary,
            recurringSummary = recurringSummary,
            wallets = bundle.wallets,
            paymentMethods = bundle.paymentMethods,
            allExpenses = bundle.allExpenses,
            allIncome = bundle.allIncome,
            variableBillMonths = bundle.variableBillMonths,
            bucketTransfers = bundle.bucketTransfers,
            creditCardStatements = cardStatements,
            installmentPlans = installmentPlans,
            monthCloseout = monthCloseout,
            upcomingReminders = upcomingReminders,
            includeAllTimeHistory = includeAllTime
        )
        val mdLines = markdown.lines()
        val sectionCount = mdLines.count { it.startsWith("## ") }
        val lineCount = mdLines.size
        val recordCount = if (includeAllTime) {
            bundle.allExpenses.size + bundle.allIncome.size
        } else {
            bundle.monthExpenses.size + bundle.monthIncome.size
        }
        return Triple(periodLabel, markdown, Triple(sectionCount, lineCount, recordCount))
    }

    fun setAiExportMonthYear(year: Int, month: Int) {
        val (clampedY, clampedM) = FinanceMath.clampToMonthFloor(year, month)
        if (clampedY == _uiState.value.aiExportYear && clampedM == _uiState.value.aiExportMonth) return
        _uiState.update { it.copy(aiExportYear = clampedY, aiExportMonth = clampedM) }
        refresh()
    }

    fun setAiExportFormat(format: AiExportFormat) {
        _uiState.update { it.copy(aiExportFormat = format) }
    }

    fun buildAiExportContent(format: AiExportFormat = _uiState.value.aiExportFormat): String? {
        val state = _uiState.value
        val markdown = state.aiExportMarkdown
        return when (format) {
            AiExportFormat.MARKDOWN -> markdown
            AiExportFormat.PRINT_HTML -> {
                if (markdown.isNullOrBlank()) return null
                val title = if (state.aiExportPeriodLabel.isNotBlank()) {
                    "Money Tracker AI Finance Report (${state.aiExportPeriodLabel})"
                } else {
                    "Money Tracker AI Finance Report"
                }
                AiFinanceExport.buildPrintHtmlReport(markdown = markdown, title = title)
            }
            AiExportFormat.JSON -> {
                val bundle = cachedExportBundle ?: return null
                buildAiJsonFromBundle(
                    bundle = bundle,
                    curYear = cachedExportYear,
                    curMonth = cachedExportMonth,
                    includeAllTime = state.aiExportIncludeAllTime
                )
            }
        }
    }

    fun exportAiReport(
        format: AiExportFormat = _uiState.value.aiExportFormat,
        onResult: (String?) -> Unit
    ) {
        val immediate = buildAiExportContent(format)
        if (immediate != null) {
            onResult(immediate)
            return
        }
        viewModelScope.launch {
            val curYear = _uiState.value.aiExportYear
            val curMonth = _uiState.value.aiExportMonth
            val includeAllTime = _uiState.value.aiExportIncludeAllTime
            _uiState.update { it.copy(isExporting = true, error = null) }
            runCatching {
                repository.fetchDashboardBundle(
                    year = curYear,
                    month = curMonth,
                    timeframe = DashboardTimeframe.MONTHLY
                )
            }.onSuccess { bundle ->
                cachedExportBundle = bundle
                cachedExportYear = curYear
                cachedExportMonth = curMonth
                val (periodLabel, markdown, counts) = buildAiSnapshotFromBundle(
                    bundle = bundle,
                    curYear = curYear,
                    curMonth = curMonth,
                    includeAllTime = includeAllTime
                )
                _uiState.update {
                    it.copy(
                        aiExportPeriodLabel = periodLabel,
                        aiExportMarkdown = markdown,
                        aiExportSectionCount = counts.first,
                        aiExportLineCount = counts.second,
                        aiExportRecordCount = counts.third,
                        isExporting = false
                    )
                }
                onResult(buildAiExportContent(format))
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isExporting = false, error = err.message ?: "Failed to generate AI report")
                }
                onResult(null)
            }
        }
    }

    private fun buildAiJsonFromBundle(
        bundle: DashboardBundle,
        curYear: Int,
        curMonth: Int,
        includeAllTime: Boolean
    ): String {
        val visibleIds = bundle.summary.walletsData.map { it.wallet.id }.toSet()
        val now = LocalDate.now()
        val cashOnHand = FinanceMath.computeCashOnHand(
            income = bundle.allIncome,
            expenses = bundle.allExpenses,
            recurringTransactions = bundle.recurring,
            selectedYear = curYear,
            selectedMonth = curMonth,
            nowYear = now.year,
            nowMonth = now.monthValue,
            visibleWalletIds = visibleIds
        )
        val budgetPlan = FinanceMath.computeBudgetPlan(
            year = curYear,
            month = curMonth,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            recurring = bundle.recurring,
            budgetSettings = bundle.budgetSettings,
            sinkingFunds = bundle.sinkingFunds,
            variableBillMonths = bundle.variableBillMonths,
            visibleWalletIds = visibleIds,
            allIncome = bundle.allIncome,
            allExpenses = bundle.allExpenses,
            bucketTransfers = bundle.bucketTransfers
        )
        val prevYm = YearMonth.of(curYear, curMonth.coerceIn(1, 12)).minusMonths(1)
        val prevPlan = if (!FinanceMath.isBeforeMonthFloor(prevYm.year, prevYm.monthValue)) {
            val prevStart = prevYm.atDay(1).format(FinanceMath.ISO_DATE)
            val prevEnd = prevYm.atEndOfMonth().format(FinanceMath.ISO_DATE)
            FinanceMath.computeBudgetPlan(
                year = prevYm.year,
                month = prevYm.monthValue,
                monthExpenses = bundle.allExpenses.filter { it.expenseDate.take(10) in prevStart..prevEnd },
                monthIncome = bundle.allIncome.filter { it.incomeDate.take(10) in prevStart..prevEnd },
                recurring = bundle.recurring,
                budgetSettings = bundle.budgetSettings,
                sinkingFunds = bundle.sinkingFunds,
                variableBillMonths = bundle.variableBillMonths,
                visibleWalletIds = visibleIds,
                allIncome = bundle.allIncome,
                allExpenses = bundle.allExpenses,
                bucketTransfers = bundle.bucketTransfers
            )
        } else {
            null
        }
        val todaySpent = FinanceMath.computeTodaySpent(
            expenses = bundle.allExpenses,
            visibleWalletIds = visibleIds,
            today = now
        )
        val paceSummary = FinanceMath.computePaceDelta(bundle.summary.trendData)
        val recurringSummary = FinanceMath.computeRecurringSummary(
            items = bundle.recurring,
            today = now,
            visibleWalletIds = visibleIds
        )
        val monthCloseout = FinanceMath.computeMonthCloseoutSummary(
            plan = budgetPlan,
            prevPlan = prevPlan,
            bucketTransfers = bundle.bucketTransfers,
            today = now
        )
        val cardStatements = bundle.paymentMethods
            .filter { it.type.equals("credit", ignoreCase = true) && it.statementCutoffDay != null }
            .flatMap { card ->
                FinanceMath.listCreditCardStatements(
                    card = card,
                    anchorYear = curYear,
                    anchorMonth = curMonth,
                    expenses = bundle.allExpenses,
                    today = now,
                    monthsBack = 2,
                    monthsForward = 1
                )
            }
        val installmentPlans = FinanceMath.computeInstallmentPlans(
            allExpenses = bundle.allExpenses,
            today = now
        )
        val upcomingReminders = FinanceMath.computeUpcomingBillReminders(
            recurring = bundle.recurring,
            paymentMethods = bundle.paymentMethods,
            monthExpenses = bundle.monthExpenses,
            allExpenses = bundle.allExpenses,
            variableBillMonths = bundle.variableBillMonths,
            today = now,
            leadDays = 14,
            includeFlexible = true,
            debts = bundle.debts
        )
        val periodLabel = YearMonth.of(curYear, curMonth.coerceIn(1, 12))
            .atDay(1)
            .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
        return AiFinanceExport.buildJsonReport(
            periodLabel = periodLabel,
            generatedDate = now.format(FinanceMath.ISO_DATE),
            plan = budgetPlan,
            budgetSettings = bundle.budgetSettings,
            cashOnHand = cashOnHand,
            recurring = bundle.recurring,
            sinkingFunds = bundle.sinkingFunds,
            monthExpenses = bundle.monthExpenses,
            monthIncome = bundle.monthIncome,
            categories = bundle.categories,
            year = curYear,
            month = curMonth,
            prevPlan = prevPlan,
            dashboardSummary = bundle.summary,
            todaySpent = todaySpent,
            paceSummary = paceSummary,
            recurringSummary = recurringSummary,
            wallets = bundle.wallets,
            paymentMethods = bundle.paymentMethods,
            allExpenses = bundle.allExpenses,
            allIncome = bundle.allIncome,
            variableBillMonths = bundle.variableBillMonths,
            bucketTransfers = bundle.bucketTransfers,
            creditCardStatements = cardStatements,
            installmentPlans = installmentPlans,
            monthCloseout = monthCloseout,
            upcomingReminders = upcomingReminders,
            debts = bundle.debts,
            debtPayments = bundle.debtPayments,
            includeAllTimeHistory = includeAllTime
        )
    }

    fun verifyBackupJson(rawJson: String): BackupValidationResult {
        val result = FinanceMath.validateBackupJson(rawJson)
        _uiState.update { it.copy(backupValidation = result) }
        return result
    }

    fun clearBackupValidation() {
        _uiState.update { it.copy(backupValidation = null) }
    }

    fun setAiExportIncludeAllTime(include: Boolean) {
        if (include == _uiState.value.aiExportIncludeAllTime) return
        val cached = cachedExportBundle
        if (cached != null) {
            val (periodLabel, markdown, counts) = buildAiSnapshotFromBundle(
                bundle = cached,
                curYear = cachedExportYear,
                curMonth = cachedExportMonth,
                includeAllTime = include
            )
            _uiState.update {
                it.copy(
                    aiExportIncludeAllTime = include,
                    aiExportPeriodLabel = periodLabel,
                    aiExportMarkdown = markdown,
                    aiExportSectionCount = counts.first,
                    aiExportLineCount = counts.second,
                    aiExportRecordCount = counts.third
                )
            }
        } else {
            _uiState.update { it.copy(aiExportIncludeAllTime = include) }
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val curYear = _uiState.value.aiExportYear
            val curMonth = _uiState.value.aiExportMonth
            val includeAllTime = _uiState.value.aiExportIncludeAllTime
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    userEmail = repository.sessionStore.getSession()?.user?.email
                )
            }
            runCatching {
                coroutineScope {
                    val bundleDef = async {
                        repository.fetchDashboardBundle(
                            year = curYear,
                            month = curMonth,
                            timeframe = DashboardTimeframe.MONTHLY
                        )
                    }
                    val tplDef = async {
                        runCatching { repository.getExpenseTemplatesSafe().first }.getOrDefault(emptyList())
                    }
                    bundleDef.await() to tplDef.await()
                }
            }.onSuccess { (bundle, templates) ->
                cachedExportBundle = bundle
                cachedExportYear = curYear
                cachedExportMonth = curMonth
                val (periodLabel, markdown, counts) = buildAiSnapshotFromBundle(
                    bundle = bundle,
                    curYear = curYear,
                    curMonth = curMonth,
                    includeAllTime = includeAllTime
                )
                _uiState.update {
                    it.copy(
                        categories = bundle.categories,
                        paymentMethods = bundle.paymentMethods,
                        templates = templates,
                        budgetSettings = bundle.budgetSettings,
                        autoSortCategories = bundle.budgetSettings.autoSortCategories,
                        aiExportPeriodLabel = periodLabel,
                        aiExportMarkdown = markdown,
                        aiExportSectionCount = counts.first,
                        aiExportLineCount = counts.second,
                        aiExportRecordCount = counts.third,
                        isLoading = false,
                        error = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load settings") }
            }
        }
    }

    fun addPaymentMethod(
        type: String,
        details: String,
        bank: String = "",
        network: String = "Visa",
        statementCutoffDay: Int? = null,
        dueDaysAfterCutoff: Int? = null,
        paymentDueDay: Int? = null
    ) {
        if (details.trim().isEmpty()) {
            _uiState.update {
                it.copy(
                    error = if (type == "credit") "Enter the card last 4 digits" else "Enter a bank or app name"
                )
            }
            return
        }
        viewModelScope.launch {
            val nextOrder = (_uiState.value.paymentMethods.maxOfOrNull { it.sortOrder } ?: 0) + 1
            runCatching {
                repository.addPaymentMethod(
                    type = type,
                    details = details,
                    bank = bank,
                    network = network,
                    sortOrder = nextOrder,
                    statementCutoffDay = statementCutoffDay,
                    dueDaysAfterCutoff = dueDaysAfterCutoff,
                    paymentDueDay = paymentDueDay
                )
            }
                .onSuccess { _uiState.update { it.copy(message = "Payment method added") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to add payment method") } }
        }
    }

    fun savePaymentMethodBilling(
        cardId: String,
        statementCutoffDay: Int?,
        dueDaysAfterCutoff: Int?,
        paymentDueDay: Int?,
        statementDueOverrides: Map<String, StatementDueOverride> = emptyMap(),
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updatePaymentMethodBilling(
                    id = cardId,
                    statementCutoffDay = statementCutoffDay,
                    dueDaysAfterCutoff = dueDaysAfterCutoff,
                    paymentDueDay = paymentDueDay,
                    statementDueOverrides = statementDueOverrides
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Card billing cycle saved") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save billing cycle") }
                onComplete(false)
            }
        }
    }

    fun saveStatementDueOverride(
        card: PaymentMethod,
        statementKey: String,
        dueDateYmd: String?,
        paid: Boolean? = null,
        estimated: Boolean = false,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveStatementDueOverride(card, statementKey, dueDateYmd, paid, estimated)
            }.onSuccess {
                _uiState.update { it.copy(message = "Statement due date saved") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to save due date") }
                onComplete(false)
            }
        }
    }

    fun toggleStatementPaid(
        card: PaymentMethod,
        statementKey: String,
        paid: Boolean,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.toggleStatementPaid(card, statementKey, paid)
            }.onSuccess {
                _uiState.update {
                    it.copy(message = if (paid) "Statement marked paid" else "Statement marked unpaid")
                }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update statement status") }
                onComplete(false)
            }
        }
    }

    fun getPaymentMethodUsageCount(
        paymentMethodId: String,
        onResult: (EntityUsageCount) -> Unit
    ) {
        viewModelScope.launch {
            val count = runCatching { repository.getPaymentMethodUsageCount(paymentMethodId) }
                .getOrDefault(EntityUsageCount())
            onResult(count)
        }
    }

    fun updateCategory(
        id: String,
        name: String,
        icon: String,
        monthlyCap: Double? = null,
        clearMonthlyCap: Boolean = false,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(error = "Enter a category name") }
            onComplete(false)
            return
        }
        viewModelScope.launch {
            runCatching {
                repository.updateCategory(
                    id = id,
                    name = trimmed,
                    icon = icon,
                    monthlyCap = monthlyCap,
                    clearMonthlyCap = clearMonthlyCap
                )
            }
                .onSuccess {
                    _uiState.update { it.copy(message = "Category \"$trimmed\" updated") }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to update category") }
                    onComplete(false)
                }
        }
    }

    fun mergeCategories(
        sourceId: String,
        targetId: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.mergeCategories(sourceId, targetId) }
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            message = "Merged category (${res.movedExpenses} expenses, ${res.movedRecurring} recurring moved)"
                        )
                    }
                    onComplete(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to merge categories") }
                    onComplete(false)
                }
        }
    }

    fun getCategoryUsageCount(
        categoryId: String,
        onResult: (EntityUsageCount) -> Unit
    ) {
        viewModelScope.launch {
            val count = runCatching { repository.getCategoryUsageCount(categoryId) }
                .getOrDefault(EntityUsageCount())
            onResult(count)
        }
    }

    fun updateBillReminderSettings(settings: BillReminderSettings) {
        repository.updateBillReminderSettings(settings)
        val persisted = repository.billReminderStore.getSettings()
        _uiState.update {
            it.copy(
                billReminderSettings = persisted,
                message = if (persisted.enabled) {
                    String.format(
                        Locale.US,
                        "Bill reminders scheduled for %02d:%02d",
                        persisted.hourOfDay,
                        persisted.minute
                    )
                } else {
                    "Bill reminders paused"
                }
            )
        }
    }

    fun syncOfflineQueueNow(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingOffline = true, error = null) }
            runCatching { repository.syncOfflineQueue() }
                .onSuccess { outcome ->
                    _uiState.update {
                        it.copy(
                            isSyncingOffline = false,
                            message = when {
                                outcome.syncedCount > 0 -> "Synced ${outcome.syncedCount} offline transaction(s)"
                                outcome.remainingCount == 0 -> "All offline transactions synced"
                                outcome.requiresAuth -> "Sign in again to sync offline transactions"
                                else -> "Still offline — will retry automatically"
                            }
                        )
                    }
                    onComplete(outcome.syncedCount)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingOffline = false,
                            error = err.message ?: "Offline sync failed"
                        )
                    }
                    onComplete(0)
                }
        }
    }

    fun exportTransactionsCsv(
        startDate: String? = null,
        endDate: String? = null,
        onResult: (String?) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, error = null) }
            runCatching { repository.exportTransactionsCsv(startDate, endDate) }
                .onSuccess { csv ->
                    _uiState.update { it.copy(isExporting = false, message = "CSV export ready") }
                    onResult(csv)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isExporting = false, error = err.message ?: "Failed to export CSV")
                    }
                    onResult(null)
                }
        }
    }

    fun exportFullBackupJson(onResult: (String?) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, error = null) }
            runCatching { repository.exportFullBackupJson() }
                .onSuccess { json ->
                    _uiState.update { it.copy(isExporting = false, message = "Full backup ready") }
                    onResult(json)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isExporting = false, error = err.message ?: "Failed to export backup")
                    }
                    onResult(null)
                }
        }
    }

    fun deletePaymentMethod(pm: PaymentMethod) {
        viewModelScope.launch {
            runCatching { repository.deletePaymentMethod(pm.id) }
                .onSuccess { _uiState.update { it.copy(message = "Payment method deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete payment method") } }
        }
    }

    fun movePaymentMethod(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.paymentMethods.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        _uiState.update { it.copy(paymentMethods = current) }

        viewModelScope.launch {
            runCatching { repository.reorderPaymentMethods(current.map { it.id }) }
                .onSuccess { _uiState.update { it.copy(message = "Payment method order saved") } }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to reorder payment methods") }
                    refresh()
                }
        }
    }

    fun addCategory(name: String, icon: String, monthlyCap: Double? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(error = "Enter a category name") }
            return
        }
        viewModelScope.launch {
            val nextOrder = (_uiState.value.categories.maxOfOrNull { it.sortOrder } ?: 0) + 1
            runCatching { repository.addCategory(trimmed, icon, nextOrder, monthlyCap = monthlyCap) }
                .onSuccess { _uiState.update { it.copy(message = "Category \"$trimmed\" added") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to add category") } }
        }
    }

    fun createTemplate(
        name: String,
        amount: Double,
        description: String?,
        categoryId: String?,
        paymentMethodId: String?,
        expenseClass: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(error = "Enter a template name") }
            onDone?.invoke(false)
            return
        }
        viewModelScope.launch {
            val nextOrder = (_uiState.value.templates.maxOfOrNull { it.sortOrder } ?: 0) + 1
            runCatching {
                repository.createExpenseTemplate(
                    name = trimmed,
                    amount = amount,
                    description = description,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    expenseClass = expenseClass,
                    sortOrder = nextOrder
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Template \"$trimmed\" added") }
                onDone?.invoke(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to add template") }
                onDone?.invoke(false)
            }
        }
    }

    fun updateTemplate(
        id: String,
        name: String,
        amount: Double,
        description: String?,
        categoryId: String?,
        paymentMethodId: String?,
        expenseClass: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(error = "Enter a template name") }
            onDone?.invoke(false)
            return
        }
        viewModelScope.launch {
            runCatching {
                repository.updateExpenseTemplate(
                    id = id,
                    name = trimmed,
                    amount = amount,
                    description = description,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    expenseClass = expenseClass,
                    clearDescription = description.isNullOrBlank(),
                    clearCategoryId = categoryId.isNullOrBlank(),
                    clearPaymentMethodId = paymentMethodId.isNullOrBlank()
                )
            }.onSuccess {
                _uiState.update { it.copy(message = "Template \"$trimmed\" updated") }
                onDone?.invoke(true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to update template") }
                onDone?.invoke(false)
            }
        }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteExpenseTemplate(id) }
                .onSuccess { _uiState.update { it.copy(message = "Template deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete template") } }
        }
    }

    fun executeBackupRestore(
        rawJson: String,
        mode: String,
        onResult: (BackupRestoreResult) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(restoreInProgress = true, restoreResult = null, error = null) }
            val result = runCatching {
                repository.executeBackupRestore(rawJson = rawJson, mode = mode)
            }.getOrElse { err ->
                BackupRestoreResult(
                    ok = false,
                    errors = listOf(err.message ?: "Backup restore failed")
                )
            }
            _uiState.update {
                it.copy(
                    restoreInProgress = false,
                    restoreResult = result,
                    message = if (result.ok) {
                        val total = result.insertedCounts.values.sum()
                        "Restore complete ($total rows imported)"
                    } else {
                        null
                    },
                    error = if (!result.ok) result.errors.firstOrNull() ?: "Backup restore failed" else null
                )
            }
            onResult(result)
        }
    }

    fun clearRestoreResult() {
        _uiState.update { it.copy(restoreResult = null) }
    }

    fun parseAndDetectCsvDuplicates(
        rawCsv: String,
        onResult: (StatementCsvParseResult, List<ParsedStatementRow>) -> Unit
    ) {
        viewModelScope.launch {
            val parsed = FinanceMath.parseStatementCsv(rawCsv)
            val existingExpenses = cachedExportBundle?.allExpenses
                ?: runCatching { repository.getAllExpenses() }.getOrDefault(emptyList())
            val existingIncome = cachedExportBundle?.allIncome
                ?: runCatching { repository.getAllIncome() }.getOrDefault(emptyList())
            val detected = FinanceMath.detectStatementDuplicates(
                parsedRows = parsed.rows,
                existingExpenses = existingExpenses,
                existingIncome = existingIncome
            )
            onResult(parsed, detected)
        }
    }

    fun importCsvRows(
        rows: List<ParsedStatementRow>,
        defaultCategoryId: String?,
        defaultPaymentMethodId: String?,
        onResult: (Int, String?) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(csvImportInProgress = true, error = null) }
            runCatching {
                val wallets = cachedExportBundle?.wallets?.takeIf { it.isNotEmpty() }
                    ?: repository.getWallets()
                val primaryWalletId = FinanceMath.primaryWallet(wallets)?.id
                    ?: wallets.firstOrNull()?.id
                    ?: throw IllegalStateException("No wallet found for CSV import")
                val categories = _uiState.value.categories.ifEmpty { repository.getCategories() }
                val paymentMethods = _uiState.value.paymentMethods.ifEmpty { repository.getPaymentMethods() }
                val catIdByName = categories.associate { it.name.trim().lowercase(Locale.US) to it.id }
                val pmIdByLabel = paymentMethods.associate { it.label.trim().lowercase(Locale.US) to it.id }
                val defaultCatName = defaultCategoryId?.let { id -> categories.firstOrNull { it.id == id }?.name }
                val defaultPmLabel = defaultPaymentMethodId?.let { id -> paymentMethods.firstOrNull { it.id == id }?.label }

                val preparedRows = rows.map { row ->
                    val resolvedCat = row.categoryName?.takeIf {
                        catIdByName.containsKey(it.trim().lowercase(Locale.US))
                    } ?: defaultCatName
                    val resolvedPm = row.paymentMethodLabel?.takeIf {
                        pmIdByLabel.containsKey(it.trim().lowercase(Locale.US))
                    } ?: defaultPmLabel
                    row.copy(categoryName = resolvedCat, paymentMethodLabel = resolvedPm)
                }

                val (expCount, incCount) = repository.importStatementRows(
                    rows = preparedRows,
                    walletId = primaryWalletId,
                    categoryIdByName = catIdByName,
                    paymentMethodIdByLabel = pmIdByLabel
                )
                expCount + incCount
            }.onSuccess { total ->
                _uiState.update {
                    it.copy(
                        csvImportInProgress = false,
                        message = "Imported $total row${if (total == 1) "" else "s"}"
                    )
                }
                onResult(total, null)
            }.onFailure { err ->
                val msg = err.message ?: "CSV import failed"
                _uiState.update { it.copy(csvImportInProgress = false, error = msg) }
                onResult(0, msg)
            }
        }
    }

    fun deleteCategory(cat: Category) {
        if (cat.isDefault) return
        viewModelScope.launch {
            runCatching { repository.deleteCategory(cat.id) }
                .onSuccess { _uiState.update { it.copy(message = "Category \"${cat.name}\" deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete category") } }
        }
    }

    fun seedDefaultCategories() {
        if (_uiState.value.isSeeding) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSeeding = true, error = null) }
            runCatching { repository.seedDefaultCategories() }
                .onSuccess { res ->
                    val msg = if (res.addedCount > 0 || res.removedCount > 0) {
                        val parts = buildList {
                            if (res.addedCount > 0) add("${res.addedCount} added")
                            if (res.removedCount > 0) add("${res.removedCount} duplicates cleaned")
                        }
                        "Categories synced (${parts.joinToString(", ")})"
                    } else {
                        "Default categories are already up to date"
                    }
                    _uiState.update { it.copy(isSeeding = false, message = msg) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSeeding = false, error = err.message ?: "Failed to seed defaults") }
                }
        }
    }

    fun saveAutoSortCategories(enabled: Boolean) {
        val currentSettings = _uiState.value.budgetSettings
        _uiState.update {
            it.copy(
                autoSortCategories = enabled,
                budgetSettings = currentSettings.copy(autoSortCategories = enabled)
            )
        }
        viewModelScope.launch {
            runCatching {
                val base = cachedExportBundle?.budgetSettings ?: currentSettings
                repository.saveBudgetSettings(
                    emergencyMode = base.emergencyMode,
                    emergencyValue = base.emergencyValue,
                    emergencyCurrentBalance = base.emergencyCurrentBalance,
                    emergencyTarget = base.emergencyTarget,
                    defaultSpilloverWantsPct = base.defaultSpilloverWantsPct,
                    groceryBudget = base.groceryBudget,
                    utilitiesBudget = base.utilitiesBudget,
                    autoSortCategories = enabled,
                    wantsSweepMode = base.wantsSweepMode
                )
            }.onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        budgetSettings = saved,
                        autoSortCategories = saved.autoSortCategories,
                        message = if (saved.autoSortCategories) "Auto-sort categories enabled" else "Auto-sort categories disabled"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        autoSortCategories = currentSettings.autoSortCategories,
                        budgetSettings = currentSettings,
                        error = err.message ?: "Failed to save category preference"
                    )
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }
}

// =====================================================================
// 7b. DebtsViewModel
// =====================================================================

data class DebtsUiState(
    val debts: List<Debt> = emptyList(),
    val paymentsByDebt: Map<String, List<DebtPayment>> = emptyMap(),
    val wallets: List<Wallet> = emptyList(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val schemaMissing: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class DebtsViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(DebtsUiState())
    val uiState: StateFlow<DebtsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.dataVersion.collect {
                if (repository.sessionStore.getSession() != null) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val debtsDef = async { repository.getDebtsSafe() }
                    val paymentsDef = async { repository.getDebtPaymentsSafe() }
                    val walDef = async { repository.getWallets() }
                    val sfDef = async { runCatching { repository.getSinkingFundsSafe().first }.getOrDefault(emptyList()) }
                    Tuple4(debtsDef.await(), paymentsDef.await(), walDef.await(), sfDef.await())
                }
            }.onSuccess { (debtsRes, paymentsRes, wallets, sinkingFunds) ->
                val (debts, debtsMissing) = debtsRes
                val (payments, paymentsMissing) = paymentsRes
                val groupedPayments = payments
                    .sortedWith(
                        compareByDescending<DebtPayment> { it.paidDate }
                            .thenByDescending { it.createdAt.orEmpty() }
                    )
                    .groupBy { it.debtId }
                _uiState.update {
                    it.copy(
                        debts = debts,
                        paymentsByDebt = groupedPayments,
                        wallets = wallets,
                        sinkingFunds = sinkingFunds,
                        schemaMissing = debtsMissing || paymentsMissing,
                        isLoading = false,
                        error = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load debts") }
            }
        }
    }

    fun addDebt(
        borrowerName: String,
        amount: Double,
        description: String? = null,
        lentDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        dueDate: String? = null,
        defaultTrackAsIncome: Boolean = false,
        defaultIncomeAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
        direction: String = FinanceMath.DEBT_DIRECTION_OWED_TO_ME,
        receiptPath: String? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.addDebt(
                    borrowerName = borrowerName,
                    amount = amount,
                    description = description,
                    lentDate = lentDate,
                    dueDate = dueDate,
                    defaultTrackAsIncome = defaultTrackAsIncome,
                    defaultIncomeAllocation = defaultIncomeAllocation,
                    direction = direction,
                    receiptPath = receiptPath
                )
            }.onSuccess {
                _uiState.update { it.copy(isLoading = false, message = "IOU added") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to add IOU") }
                onComplete(false)
            }
        }
    }

    fun updateDebt(
        id: String,
        borrowerName: String,
        amount: Double,
        description: String? = null,
        lentDate: String,
        dueDate: String? = null,
        defaultTrackAsIncome: Boolean = false,
        defaultIncomeAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
        paidAmount: Double? = null,
        direction: String = FinanceMath.DEBT_DIRECTION_OWED_TO_ME,
        receiptPath: String? = null,
        clearReceiptPath: Boolean = false,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.updateDebt(
                    id = id,
                    borrowerName = borrowerName,
                    amount = amount,
                    description = description,
                    lentDate = lentDate,
                    dueDate = dueDate,
                    defaultTrackAsIncome = defaultTrackAsIncome,
                    defaultIncomeAllocation = defaultIncomeAllocation,
                    paidAmount = paidAmount,
                    direction = direction,
                    receiptPath = receiptPath,
                    clearReceiptPath = clearReceiptPath
                )
            }.onSuccess {
                _uiState.update { it.copy(isLoading = false, message = "IOU updated") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to update IOU") }
                onComplete(false)
            }
        }
    }

    fun deleteDebt(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteDebt(id) }
                .onSuccess { _uiState.update { it.copy(message = "IOU deleted") } }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to delete IOU") } }
        }
    }

    fun recordDebtPayment(
        debt: Debt,
        amount: Double,
        paidDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        trackAsIncome: Boolean = debt.defaultTrackAsIncome,
        incomeAllocation: String? = debt.defaultIncomeAllocation,
        walletId: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null,
        note: String? = null,
        trackAsExpense: Boolean = false,
        categoryId: String? = null,
        paymentMethodId: String? = null,
        expenseClass: String = "essential",
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                repository.recordDebtPayment(
                    debt = debt,
                    amount = amount,
                    paidDate = paidDate,
                    trackAsIncome = trackAsIncome,
                    incomeAllocation = incomeAllocation,
                    walletId = walletId,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = allocationSplits,
                    note = note,
                    trackAsExpense = trackAsExpense,
                    expenseCategoryId = categoryId,
                    expensePaymentMethodId = paymentMethodId,
                    expenseClass = expenseClass
                )
            }.onSuccess {
                _uiState.update { it.copy(isLoading = false, message = "Payment recorded") }
                onComplete(true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to record payment") }
                onComplete(false)
            }
        }
    }

    fun deleteDebtPayment(
        payment: DebtPayment,
        deleteLinkedIncome: Boolean = false,
        deleteLinkedExpense: Boolean = false
    ) {
        viewModelScope.launch {
            runCatching {
                repository.deleteDebtPayment(
                    payment = payment,
                    deleteLinkedIncome = deleteLinkedIncome,
                    deleteLinkedExpense = deleteLinkedExpense
                )
            }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            message = when {
                                deleteLinkedIncome && !payment.incomeId.isNullOrBlank() -> "Payment and linked income removed"
                                deleteLinkedExpense && !payment.expenseId.isNullOrBlank() -> "Payment and linked expense removed"
                                else -> "Payment removed"
                            }
                        )
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(error = err.message ?: "Failed to remove payment") } }
        }
    }

    fun uploadReceipt(
        bytes: ByteArray,
        mimeType: String,
        onResult: (String?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                repository.uploadReceipt(
                    bytes = bytes,
                    kind = "debt",
                    recordId = UUID.randomUUID().toString(),
                    extension = receiptMimeToExtension(mimeType),
                    mimeType = mimeType
                )
            }.onSuccess { path ->
                onResult(path, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "Failed to upload receipt")
            }
        }
    }

    fun downloadReceiptBytes(
        path: String,
        onResult: (ByteArray?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching { repository.downloadReceiptBytes(path) }
                .onSuccess { bytes -> onResult(bytes, null) }
                .onFailure { err -> onResult(null, err.message ?: "Failed to load receipt") }
        }
    }

    fun deleteReceipt(
        path: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching { repository.deleteReceipt(path) }
                .onSuccess { onDone?.invoke(true) }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Failed to delete receipt") }
                    onDone?.invoke(false)
                }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }
}

// =====================================================================
// 8. QuickLogViewModel (for Home Widget QuickLogActivity)
// =====================================================================

data class QuickLogUiState(
    val type: String = "expense", // "expense" | "income" | "debt"
    val expression: String = "",
    val evaluatedAmount: Double? = null,
    val description: String = "",
    val dateStr: String = LocalDate.now().format(FinanceMath.ISO_DATE),
    val selectedWalletId: String = "",
    val selectedCategoryId: String = "",
    val selectedPaymentMethodId: String = "",
    val expenseClass: String = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL,
    val useEmergencyFund: Boolean = false,
    val budgetAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
    val sinkingFundId: String = "",
    val isInstallment: Boolean = false,
    val installmentMonths: Int = 3,
    val borrowerName: String = "",
    val dueDateStr: String = "",
    val trackAsIncome: Boolean = false,
    val debtIncomeAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
    val debtSinkingFundId: String = "",
    val keywordStats: List<CategoryKeywordStat> = emptyList(),
    val usageSummaries: List<CategoryUsageSummary> = emptyList(),
    val autoSortCategories: Boolean = true,
    val orderedCategories: List<Category> = emptyList(),
    val suggestedCategoryId: String? = null,
    val suggestionReason: String? = null,
    val categoryManuallyPicked: Boolean = false,
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val isAuthenticated: Boolean = true,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val savedSuccess: Boolean = false,
    val queuedOffline: Boolean = false,
    val error: String? = null
)

class QuickLogViewModel(private val repository: MoneyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(
        QuickLogUiState(isAuthenticated = repository.sessionStore.getSession() != null)
    )
    val uiState: StateFlow<QuickLogUiState> = _uiState.asStateFlow()
    private val saveGuard = SubmitGuard()

    private fun normalizeType(raw: String): String = when {
        raw.equals("income", ignoreCase = true) -> "income"
        raw.equals("debt", ignoreCase = true) -> "debt"
        else -> "expense"
    }

    private fun applySmartRanking(state: QuickLogUiState): QuickLogUiState {
        if (state.categories.isEmpty()) {
            return state.copy(
                orderedCategories = emptyList(),
                suggestedCategoryId = null,
                suggestionReason = null
            )
        }
        val ranked = SmartCategoryEngine.rankCategories(
            categories = state.categories,
            description = state.description,
            usageSummaries = state.usageSummaries,
            keywordStats = state.keywordStats,
            autoSortEnabled = state.autoSortCategories
        )
        val nextCatId = when {
            state.type == "expense" && !state.categoryManuallyPicked && ranked.suggestedCategoryId != null ->
                ranked.suggestedCategoryId
            state.selectedCategoryId.isBlank() || state.categories.none { it.id == state.selectedCategoryId } ->
                ranked.orderedCategories.firstOrNull()?.id.orEmpty()
            else -> state.selectedCategoryId
        }
        return state.copy(
            orderedCategories = ranked.orderedCategories,
            suggestedCategoryId = ranked.suggestedCategoryId,
            suggestionReason = ranked.reason,
            selectedCategoryId = nextCatId
        )
    }

    fun initialize(initialType: String = "expense") {
        val normalizedType = normalizeType(initialType)
        val isSignedIn = repository.sessionStore.getSession() != null
        val cachedSmart = repository.getCachedSmartCategoryData()
        _uiState.update {
            it.copy(
                type = normalizedType,
                isAuthenticated = isSignedIn,
                dateStr = LocalDate.now().format(FinanceMath.ISO_DATE),
                borrowerName = "",
                dueDateStr = "",
                trackAsIncome = false,
                debtIncomeAllocation = FinanceMath.INCOME_ALLOC_EXCLUDE,
                debtSinkingFundId = "",
                categoryManuallyPicked = false,
                keywordStats = cachedSmart.keywordStats,
                usageSummaries = cachedSmart.usageSummaries,
                autoSortCategories = cachedSmart.autoSortCategories,
                savedSuccess = false,
                queuedOffline = false,
                error = null
            )
        }
        if (!isSignedIn) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                coroutineScope {
                    val walDef = async { repository.getWallets() }
                    val catDef = async { repository.getCategories() }
                    val pmDef = async { repository.getPaymentMethods() }
                    val sfDef = async { repository.getSinkingFundsSafe().first }
                    val smartDef = async {
                        runCatching { repository.getSmartCategoryData() }
                            .getOrElse { repository.getCachedSmartCategoryData() }
                    }
                    Tuple5(walDef.await(), catDef.await(), pmDef.await(), sfDef.await(), smartDef.await())
                }
            }.onSuccess { (wallets, categories, pms, sinkingFunds, smartData) ->
                val chosenWallet = wallets.minByOrNull { it.sortOrder }?.id.orEmpty()
                val activeFunds = sinkingFunds.filter { it.isActive }
                _uiState.update { current ->
                    val defaultFund = activeFunds.firstOrNull()?.id.orEmpty()
                    applySmartRanking(
                        current.copy(
                            wallets = wallets,
                            categories = categories,
                            paymentMethods = pms,
                            sinkingFunds = activeFunds,
                            sinkingFundId = current.sinkingFundId.ifBlank { defaultFund },
                            debtSinkingFundId = current.debtSinkingFundId.ifBlank { defaultFund },
                            selectedWalletId = chosenWallet,
                            selectedPaymentMethodId = pms.firstOrNull()?.id.orEmpty(),
                            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL,
                            keywordStats = smartData.keywordStats,
                            usageSummaries = smartData.usageSummaries,
                            autoSortCategories = smartData.autoSortCategories,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load accounts") }
            }
        }
    }

    fun setType(type: String) {
        val normalized = normalizeType(type)
        _uiState.update { applySmartRanking(it.copy(type = normalized, error = null)) }
    }

    fun setExpression(expr: String) {
        val evaluated = FinanceMath.evaluateCalcExpression(expr)
        _uiState.update { it.copy(expression = expr, evaluatedAmount = evaluated, error = null) }
    }

    fun appendCalcToken(token: String) {
        val next = _uiState.value.expression + token
        setExpression(next)
    }

    fun backspaceCalc() {
        val cur = _uiState.value.expression
        if (cur.isNotEmpty()) {
            setExpression(cur.dropLast(1))
        }
    }

    fun clearCalc() {
        setExpression("")
    }

    fun evaluateAndApplyCalc() {
        val result = FinanceMath.evaluateCalcExpression(_uiState.value.expression)
        if (result != null && result >= 0.0) {
            val formatted = if (result % 1.0 == 0.0) {
                result.toLong().toString()
            } else {
                String.format(java.util.Locale.US, "%.2f", result)
            }
            _uiState.update { it.copy(expression = formatted, evaluatedAmount = result, error = null) }
        }
    }

    fun setDescription(desc: String) {
        _uiState.update { applySmartRanking(it.copy(description = desc)) }
    }

    fun setDate(dateStr: String) {
        _uiState.update { it.copy(dateStr = dateStr) }
    }

    fun setCategory(categoryId: String) {
        _uiState.update { state ->
            state.copy(
                selectedCategoryId = categoryId,
                categoryManuallyPicked = true,
                expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
            )
        }
    }

    fun setBorrowerName(name: String) {
        _uiState.update { it.copy(borrowerName = name, error = null) }
    }

    fun setDueDate(dueDate: String) {
        _uiState.update { it.copy(dueDateStr = dueDate, error = null) }
    }

    fun setTrackAsIncome(enabled: Boolean) {
        _uiState.update { state ->
            val nextAlloc = if (enabled && state.debtIncomeAllocation == FinanceMath.INCOME_ALLOC_EXCLUDE) {
                FinanceMath.INCOME_ALLOC_WANTS
            } else if (!enabled) {
                FinanceMath.INCOME_ALLOC_EXCLUDE
            } else {
                state.debtIncomeAllocation
            }
            state.copy(trackAsIncome = enabled, debtIncomeAllocation = nextAlloc, error = null)
        }
    }

    fun setDebtIncomeAllocation(alloc: String) {
        val normalized = alloc.trim().lowercase().takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: FinanceMath.INCOME_ALLOC_EXCLUDE
        _uiState.update { state ->
            val resolvedFund = if (normalized == FinanceMath.INCOME_ALLOC_SINKING) {
                state.debtSinkingFundId.ifBlank { state.sinkingFunds.firstOrNull()?.id.orEmpty() }
            } else {
                state.debtSinkingFundId
            }
            state.copy(debtIncomeAllocation = normalized, debtSinkingFundId = resolvedFund, error = null)
        }
    }

    fun setDebtSinkingFundId(id: String) {
        _uiState.update { it.copy(debtSinkingFundId = id, error = null) }
    }

    fun setExpenseClass(expenseClass: String) {
        val normalized = if (expenseClass.equals("essential", ignoreCase = true)) {
            FinanceMath.EXPENSE_CLASS_ESSENTIAL
        } else {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        }
        _uiState.update { it.copy(expenseClass = normalized) }
    }

    fun setUseEmergencyFund(enabled: Boolean) {
        _uiState.update { it.copy(useEmergencyFund = enabled) }
    }

    fun setBudgetAllocation(alloc: String) {
        val normalized = alloc.trim().lowercase().takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: FinanceMath.INCOME_ALLOC_EXCLUDE
        _uiState.update { state ->
            val resolvedFund = if (normalized == FinanceMath.INCOME_ALLOC_SINKING) {
                state.sinkingFundId.ifBlank { state.sinkingFunds.firstOrNull()?.id.orEmpty() }
            } else {
                state.sinkingFundId
            }
            state.copy(budgetAllocation = normalized, sinkingFundId = resolvedFund, error = null)
        }
    }

    fun setSinkingFund(id: String) {
        _uiState.update { it.copy(sinkingFundId = id, error = null) }
    }

    fun setPaymentMethod(paymentMethodId: String) {
        _uiState.update { it.copy(selectedPaymentMethodId = paymentMethodId) }
    }

    fun setInstallment(enabled: Boolean, months: Int = _uiState.value.installmentMonths) {
        _uiState.update {
            it.copy(
                isInstallment = enabled,
                installmentMonths = months.coerceIn(2, 60)
            )
        }
    }

    private fun finishSave() {
        saveGuard.release()
        if (_uiState.value.isSaving) {
            _uiState.update { it.copy(isSaving = false) }
        }
    }

    fun saveDebt(onSaved: () -> Unit = {}) {
        val state = _uiState.value
        val amount = state.evaluatedAmount ?: FinanceMath.evaluateCalcExpression(state.expression)
        if (amount == null || amount <= 0.0) {
            _uiState.update { it.copy(error = "Enter a valid amount greater than 0") }
            return
        }
        val borrower = state.borrowerName.trim()
        if (borrower.isEmpty()) {
            _uiState.update { it.copy(error = "Enter who owes you") }
            return
        }
        if (!saveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSaving = true, queuedOffline = false, error = null) }

        viewModelScope.launch {
            try {
                repository.addDebt(
                    borrowerName = borrower,
                    amount = amount,
                    description = state.description,
                    lentDate = state.dateStr,
                    dueDate = state.dueDateStr.takeIf { it.isNotBlank() },
                    defaultTrackAsIncome = state.trackAsIncome,
                    defaultIncomeAllocation = if (state.trackAsIncome) {
                        state.debtIncomeAllocation
                    } else {
                        FinanceMath.INCOME_ALLOC_EXCLUDE
                    }
                )
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        savedSuccess = true,
                        queuedOffline = false,
                        error = null
                    )
                }
                onSaved()
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update { it.copy(isSaving = false, error = err.message ?: "Failed to save IOU") }
            } finally {
                finishSave()
            }
        }
    }

    fun submit(onSaved: () -> Unit = {}) {
        val state = _uiState.value
        if (state.type == "debt") {
            saveDebt(onSaved)
            return
        }
        val amount = state.evaluatedAmount ?: FinanceMath.evaluateCalcExpression(state.expression)
        if (amount == null || amount <= 0.0) {
            _uiState.update { it.copy(error = "Enter a valid amount greater than 0") }
            return
        }
        if (state.selectedWalletId.isBlank()) {
            _uiState.update { it.copy(error = "Account wallet is not loaded yet. Please try again.") }
            return
        }
        if (!saveGuard.tryAcquire()) return
        _uiState.update { it.copy(isSaving = true, queuedOffline = false, error = null) }

        viewModelScope.launch {
            try {
                val wasQueuedOffline = if (state.type == "income") {
                    if (state.budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING &&
                        state.sinkingFundId.isBlank()
                    ) {
                        throw IllegalStateException("Select a sinking fund first")
                    }
                    val splits = if (state.budgetAllocation == FinanceMath.INCOME_ALLOC_SPLIT) {
                        val totalCents = FinanceMath.toCents(amount)
                        val efCents = totalCents / 2L
                        val wantsCents = totalCents - efCents
                        IncomeAllocationSplits(
                            wants = FinanceMath.fromCents(wantsCents),
                            emergency = FinanceMath.fromCents(efCents)
                        )
                    } else {
                        null
                    }
                    repository.addIncome(
                        walletId = state.selectedWalletId,
                        amount = amount,
                        description = state.description,
                        incomeDate = state.dateStr,
                        budgetAllocation = state.budgetAllocation,
                        sinkingFundId = state.sinkingFundId.takeIf {
                            state.budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING && it.isNotBlank()
                        },
                        allocationSplits = splits
                    ).queuedOffline
                } else {
                    val queued = repository.addExpense(
                        walletId = state.selectedWalletId,
                        categoryId = state.selectedCategoryId.takeIf { it.isNotBlank() },
                        paymentMethodId = state.selectedPaymentMethodId.takeIf { it.isNotBlank() },
                        amount = amount,
                        description = state.description,
                        expenseDate = state.dateStr,
                        installmentMonths = if (state.isInstallment) state.installmentMonths else 1,
                        expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL,
                        useEmergencyFund = state.useEmergencyFund
                    ).queuedOffline
                    runCatching {
                        repository.recordCategoryKeywordUsage(
                            state.description,
                            state.selectedCategoryId.takeIf { it.isNotBlank() }
                        )
                    }
                    queued
                }
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        savedSuccess = true,
                        queuedOffline = wasQueuedOffline,
                        error = null
                    )
                }
                onSaved()
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update { it.copy(isSaving = false, error = err.message ?: "Failed to save transaction") }
            } finally {
                finishSave()
            }
        }
    }
}

private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
private data class Tuple6<A, B, C, D, E, F>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F)
private data class Tuple7<A, B, C, D, E, F, G>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F, val g: G)
private data class Tuple8<A, B, C, D, E, F, G, H>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F, val g: G, val h: H)
