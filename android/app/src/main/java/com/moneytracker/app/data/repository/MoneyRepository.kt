package com.moneytracker.app.data.repository

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.moneytracker.app.BuildConfig
import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.SmartCategoryCacheStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.model.AuthSession
import com.moneytracker.app.data.model.BackupRestoreResult
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BucketTransferInsert
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.BudgetSettingsUpsert
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryInsert
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUpdate
import com.moneytracker.app.data.model.DashboardSummary
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtInsert
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.DebtPaymentInsert
import com.moneytracker.app.data.model.DebtUpdate
import com.moneytracker.app.data.model.EntityUsageCount
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseBulkUpdate
import com.moneytracker.app.data.model.ExpenseGroupSplitResult
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.ExpenseTemplateInsert
import com.moneytracker.app.data.model.ExpenseTemplateUpdate
import com.moneytracker.app.data.model.ExpenseUpdate
import com.moneytracker.app.data.model.GroupSplitDebtDraft
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.IncomeInsert
import com.moneytracker.app.data.model.IncomeUpdate
import com.moneytracker.app.data.model.InstallmentGroupUpdate
import com.moneytracker.app.data.model.MergeCategoriesResult
import com.moneytracker.app.data.model.MutationQueueResult
import com.moneytracker.app.data.model.OfflineSyncOutcome
import com.moneytracker.app.data.model.ParsedStatementRow
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PaymentMethodBillingUpdate
import com.moneytracker.app.data.model.PaymentMethodInsert
import com.moneytracker.app.data.model.PendingTransaction
import com.moneytracker.app.data.model.RecurringInsert
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.RecurringUpdate
import com.moneytracker.app.data.model.SignUpResult
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundInsert
import com.moneytracker.app.data.model.SinkingFundUpdate
import com.moneytracker.app.data.model.SmartCategoryCacheData
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.VariableBillMonthUpsert
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.model.WidgetSnapshot
import com.moneytracker.app.data.model.WidgetWalletBalance
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.remote.UnauthorizedException
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.domain.SmartCategoryEngine
import com.moneytracker.app.widget.WalletGlanceWidget
import com.moneytracker.app.worker.BillReminderWorker
import com.moneytracker.app.worker.OfflineSyncWorker
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID
import kotlin.math.min

data class SeedCategoriesResult(
    val addedCount: Int,
    val removedCount: Int
)

data class DashboardBundle(
    val summary: DashboardSummary,
    val monthExpenses: List<Expense>,
    val monthIncome: List<Income>,
    val allExpenses: List<Expense> = emptyList(),
    val allIncome: List<Income> = emptyList(),
    val recurring: List<RecurringTransaction>,
    val wallets: List<Wallet>,
    val categories: List<Category>,
    val paymentMethods: List<PaymentMethod>,
    val budgetSettings: BudgetSettings = BudgetSettings(),
    val sinkingFunds: List<SinkingFund> = emptyList(),
    val variableBillMonths: List<VariableBillMonth> = emptyList(),
    val bucketTransfers: List<BucketTransfer> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val debtPayments: List<DebtPayment> = emptyList(),
    val schemaMigrationRequired: Boolean = false
)

class MoneyRepository(
    private val context: Context,
    val sessionStore: SessionStore,
    val widgetSnapshotStore: WidgetSnapshotStore,
    val supabase: SupabaseClient,
    val offlineQueueStore: OfflineQueueStore = OfflineQueueStore(context),
    val billReminderStore: BillReminderStore = BillReminderStore(context),
    val smartCategoryCacheStore: SmartCategoryCacheStore = SmartCategoryCacheStore(context)
) {
    private val appContext = context.applicationContext
    private val autoPostMutex = Mutex()
    private val offlineSyncMutex = Mutex()
    private var autoPostedForUserId: String? = null

    private val _dataVersion = MutableStateFlow(0L)
    val dataVersion: StateFlow<Long> = _dataVersion.asStateFlow()

    /**
     * Shared active reporting period as `Pair(year, month1Based)` where `month` is 1..12
     * (matching `java.time.YearMonth.monthValue`, `FinanceMath`, and `AppViewModel`).
     */
    private val _activePeriod = MutableStateFlow(
        LocalDate.now().let { FinanceMath.clampToMonthFloor(it.year, it.monthValue) }
    )
    val activePeriod: StateFlow<Pair<Int, Int>> = _activePeriod.asStateFlow()

    fun setActivePeriod(year: Int, month: Int) {
        val clamped = FinanceMath.clampToMonthFloor(year, month)
        if (clamped != _activePeriod.value) {
            _activePeriod.value = clamped
        }
    }

    fun resetActivePeriodToToday() {
        val now = LocalDate.now()
        setActivePeriod(now.year, now.monthValue)
    }

    val sessionFlow: StateFlow<AuthSession?> = sessionStore.sessionFlow
    val pendingOfflineCountFlow: StateFlow<Int> = offlineQueueStore.pendingCountFlow
    val billReminderSettingsFlow: StateFlow<BillReminderSettings> = billReminderStore.settingsFlow
    val smartCategoryCacheFlow: StateFlow<SmartCategoryCacheData> = smartCategoryCacheStore.cacheFlow

    private fun isConnectivityError(err: Throwable): Boolean {
        var cur: Throwable? = err
        while (cur != null) {
            if (cur is IOException) return true
            cur = cur.cause
        }
        return false
    }

    private fun requireUserId(): String {
        return sessionStore.getSession()?.user?.id ?: throw UnauthorizedException()
    }

    private fun bumpVersion() {
        _dataVersion.value = _dataVersion.value + 1L
    }

    // --- Authentication ---

    suspend fun signIn(email: String, password: String): AuthSession {
        val session = supabase.signIn(email, password)
        autoPostedForUserId = null
        runAutoPostIfNeeded()
        runCatching { refreshWidgetSnapshot() }
        bumpVersion()
        return session
    }

    suspend fun signUp(email: String, password: String): SignUpResult {
        val result = supabase.signUp(email, password)
        if (result.session != null) {
            autoPostedForUserId = null
            runAutoPostIfNeeded()
            runCatching { refreshWidgetSnapshot() }
            bumpVersion()
        }
        return result
    }

    suspend fun signOut() {
        supabase.signOut()
        autoPostedForUserId = null
        smartCategoryCacheStore.clear()
        widgetSnapshotStore.saveSnapshot(
            WidgetSnapshot(
                isAuthenticated = false,
                isPrivacyMasked = false,
                selectedWalletIndex = 0,
                pendingOfflineCount = offlineQueueStore.pendingCountFlow.value,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        updateWidgetsSafely()
        bumpVersion()
    }

    // --- AutoPostManager (once per authenticated session, safe recurring_id deduplication) ---

    suspend fun runAutoPostIfNeeded(): Int = autoPostMutex.withLock {
        val session = sessionStore.getSession() ?: return 0
        val userId = session.user.id
        if (autoPostedForUserId == userId) return 0
        autoPostedForUserId = userId

        var postedCount = 0
        runCatching {
            val today = LocalDate.now()
            val currentYm = YearMonth.of(today.year, today.monthValue)
            val monthStart = currentYm.atDay(1).format(FinanceMath.ISO_DATE)
            val monthEnd = currentYm.atEndOfMonth().format(FinanceMath.ISO_DATE)

            val (activeRecurring, monthExpenses, monthIncome) = coroutineScope {
                val recDef = async { supabase.getRecurring(userId = userId, activeOnly = true) }
                val expDef = async { supabase.getExpenses(userId = userId, startDate = monthStart, endDate = monthEnd) }
                val incDef = async { supabase.getIncome(userId = userId, startDate = monthStart, endDate = monthEnd) }
                Triple(recDef.await(), expDef.await(), incDef.await())
            }

            val postedExpenseDates = buildSet {
                for (exp in monthExpenses) {
                    val recId = exp.recurringId ?: continue
                    add("$recId|${exp.expenseDate.take(10)}")
                    exp.recurringOccurrenceDate?.take(10)?.takeIf { it.isNotBlank() }?.let { occ ->
                        add("$recId|$occ")
                    }
                }
            }.toMutableSet()
            val postedIncomeDates = buildSet {
                for (inc in monthIncome) {
                    val recId = inc.recurringId ?: continue
                    add("$recId|${inc.incomeDate.take(10)}")
                    inc.recurringOccurrenceDate?.take(10)?.takeIf { it.isNotBlank() }?.let { occ ->
                        add("$recId|$occ")
                    }
                }
            }.toMutableSet()

            for (item in activeRecurring) {
                val freq = item.frequencyType.lowercase(Locale.US)
                if (freq == "flexible_monthly" || item.isVariableBill) {
                    continue
                }

                val isIncome = item.type.equals("income", ignoreCase = true)
                val lastDate = FinanceMath.parseLocalDate(item.lastPostedDate)
                val endDate = FinanceMath.parseLocalDate(item.endDate)

                if (freq == "interval") {
                    val startDate = FinanceMath.parseLocalDate(item.startDate) ?: continue
                    val intervalDays = item.intervalDays ?: continue
                    if (intervalDays <= 0) continue

                    var nextDue = if (lastDate != null) {
                        lastDate.plusDays(intervalDays.toLong())
                    } else {
                        startDate
                    }

                    var lastPostedStr: String? = null
                    var safety = 0
                    while (!nextDue.isAfter(today) && safety < 500) {
                        if (endDate != null && nextDue.isAfter(endDate)) break
                        if (!nextDue.isBefore(startDate)) {
                            val postDateStr = nextDue.format(FinanceMath.ISO_DATE)
                            val dedupKey = "${item.id}|$postDateStr"
                            val alreadyExists = if (isIncome) {
                                postedIncomeDates.contains(dedupKey)
                            } else {
                                postedExpenseDates.contains(dedupKey)
                            }

                            if (!alreadyExists) {
                                val didPost = postRecurringInstance(userId, item, postDateStr)
                                if (isIncome) {
                                    postedIncomeDates.add(dedupKey)
                                } else {
                                    postedExpenseDates.add(dedupKey)
                                }
                                if (didPost) postedCount++
                            }
                            lastPostedStr = postDateStr
                        }
                        nextDue = nextDue.plusDays(intervalDays.toLong())
                        safety++
                    }

                    if (lastPostedStr != null) {
                        supabase.updateRecurringLastPosted(item.id, userId, lastPostedStr)
                    }
                } else {
                    if (freq == "semi_annual" || freq == "annual") {
                        val stepMonths = if (freq == "semi_annual") 6 else 12
                        val anchor = FinanceMath.parseLocalDate(item.startDate) ?: continue
                        val monthsDiff = (today.year - anchor.year) * 12 + (today.monthValue - anchor.monthValue)
                        if (monthsDiff < 0 || monthsDiff % stepMonths != 0) continue
                    }

                    val start = FinanceMath.parseLocalDate(item.startDate)
                    val anchorDay = start?.dayOfMonth ?: 1
                    val dom = (item.dayOfMonth ?: anchorDay).coerceAtLeast(1)
                    val clampedDay = if (item.endOfMonth) {
                        today.lengthOfMonth()
                    } else {
                        min(dom, today.lengthOfMonth())
                    }
                    val dueDate = LocalDate.of(today.year, today.monthValue, clampedDay)

                    if (lastDate != null && !lastDate.isBefore(dueDate)) continue
                    if (freq == "monthly" && start != null && dueDate.isBefore(start)) continue
                    if (endDate != null && dueDate.isAfter(endDate)) continue

                    // Clamp day_of_month / end_of_month BEFORE checking dueDate <= today
                    if (dueDate.isAfter(today)) continue

                    val postDateStr = dueDate.format(FinanceMath.ISO_DATE)
                    val alreadyInTable = if (isIncome) {
                        monthIncome.any {
                            it.recurringId == item.id &&
                                (it.recurringOccurrenceDate?.take(10) == postDateStr ||
                                    it.recurringOccurrenceDate.isNullOrBlank())
                        }
                    } else {
                        monthExpenses.any {
                            it.recurringId == item.id &&
                                (it.recurringOccurrenceDate?.take(10) == postDateStr ||
                                    it.recurringOccurrenceDate.isNullOrBlank())
                        }
                    }

                    if (alreadyInTable) {
                        supabase.updateRecurringLastPosted(item.id, userId, postDateStr)
                        continue
                    }

                    val didPost = postRecurringInstance(userId, item, postDateStr)
                    supabase.updateRecurringLastPosted(item.id, userId, postDateStr)
                    if (didPost) postedCount++
                }
            }

            if (postedCount > 0) {
                refreshWidgetSnapshot()
                bumpVersion()
            }
        }
        postedCount
    }

    private suspend fun postRecurringInstance(
        userId: String,
        item: RecurringTransaction,
        postDateStr: String
    ): Boolean {
        return try {
            if (item.type.equals("income", ignoreCase = true)) {
                supabase.insertIncome(
                    payload = IncomeInsert(
                        userId = userId,
                        walletId = item.walletId,
                        amount = item.amount,
                        description = item.description?.takeIf { it.isNotBlank() } ?: "Recurring Income",
                        incomeDate = postDateStr,
                        recurringId = item.id,
                        recurringOccurrenceDate = postDateStr,
                        budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
                    ),
                    allowLegacyFallback = true
                )
            } else {
                supabase.insertExpenses(
                    listOf(
                        ExpenseInsert(
                            userId = userId,
                            walletId = item.walletId,
                            categoryId = item.categoryId,
                            paymentMethodId = item.paymentMethodId,
                            amount = item.amount,
                            description = item.description?.takeIf { it.isNotBlank() } ?: "Recurring Expense",
                            expenseDate = postDateStr,
                            isRecurring = true,
                            recurringId = item.id,
                            recurringOccurrenceDate = postDateStr,
                            expenseClass = FinanceMath.resolveRecurringExpenseClass(item)
                        )
                    )
                )
            }
            true
        } catch (err: Throwable) {
            if (SupabaseClient.isUniqueViolationException(err)) {
                false
            } else {
                throw err
            }
        }
    }

    // --- Dashboard ---

    suspend fun fetchDashboardBundle(
        year: Int,
        month: Int,
        timeframe: DashboardTimeframe,
        excludedCategoryIds: Set<String> = emptySet()
    ): DashboardBundle = coroutineScope {
        val userId = requireUserId()
        val safeMonth = month.coerceIn(1, 12)
        val ym = YearMonth.of(year, safeMonth)
        val monthStart = ym.atDay(1).format(FinanceMath.ISO_DATE)
        val monthEnd = ym.atEndOfMonth().format(FinanceMath.ISO_DATE)

        val walletsDef = async { supabase.getWallets(userId) }
        val categoriesDef = async { supabase.getCategories(userId) }
        val pmDef = async { supabase.getPaymentMethods(userId) }
        val allExpensesDef = async { supabase.getExpenses(userId) }
        val allIncomeDef = async { supabase.getIncome(userId) }
        val recurringDef = async { supabase.getRecurring(userId) }
        val settingsDef = async { fetchBudgetSettingsSafe(userId) }
        val fundsDef = async { fetchSinkingFundsSafe(userId) }
        val vbmDef = async { fetchVariableBillMonthsSafe(userId) }
        val transfersDef = async { fetchBucketTransfersSafe(userId) }
        val debtsDef = async { fetchDebtsSafe(userId) }
        val debtPaymentsDef = async { fetchDebtPaymentsSafe(userId) }

        val wallets = walletsDef.await()
        val categories = categoriesDef.await()
        val paymentMethods = pmDef.await()
        val allExpenses = allExpensesDef.await()
        val allIncome = allIncomeDef.await()
        val recurring = recurringDef.await()
        val (budgetSettings, settingsMissing) = settingsDef.await()
        val (sinkingFunds, fundsMissing) = fundsDef.await()
        val (variableBillMonths, vbmMissing) = vbmDef.await()
        val bucketTransfers = transfersDef.await()
        val (debts, _) = debtsDef.await()
        val (debtPayments, _) = debtPaymentsDef.await()

        smartCategoryCacheStore.updateAutoSort(budgetSettings.autoSortCategories)

        val summary = FinanceMath.computeDashboardByWallet(
            wallets = wallets,
            allExpenses = allExpenses,
            allIncome = allIncome,
            year = year,
            month = safeMonth,
            timeframe = timeframe,
            excludedCategoryIds = excludedCategoryIds
        )

        val monthExpenses = allExpenses.filter {
            it.expenseDate >= monthStart && it.expenseDate <= monthEnd
        }
        val monthIncome = allIncome.filter {
            it.incomeDate >= monthStart && it.incomeDate <= monthEnd
        }

        // Keep widget snapshot fresh from this fetch at zero extra network cost
        runCatching {
            saveWidgetSnapshotFromData(
                wallets = wallets,
                allExpenses = allExpenses,
                allIncome = allIncome,
                recurring = recurring,
                paymentMethods = paymentMethods,
                budgetSettings = budgetSettings,
                sinkingFunds = sinkingFunds,
                variableBillMonths = variableBillMonths,
                bucketTransfers = bucketTransfers,
                debts = debts
            )
        }

        DashboardBundle(
            summary = summary,
            monthExpenses = monthExpenses,
            monthIncome = monthIncome,
            allExpenses = allExpenses,
            allIncome = allIncome,
            recurring = recurring,
            wallets = wallets,
            categories = categories,
            paymentMethods = paymentMethods,
            budgetSettings = budgetSettings,
            sinkingFunds = sinkingFunds,
            variableBillMonths = variableBillMonths,
            bucketTransfers = bucketTransfers,
            debts = debts,
            debtPayments = debtPayments,
            schemaMigrationRequired = settingsMissing || fundsMissing || vbmMissing
        )
    }

    // --- Budget Settings, Sinking Funds & Variable Bills (v1.4.0, Pre-Migration Resilient) ---

    private suspend fun fetchBudgetSettingsSafe(userId: String): Pair<BudgetSettings, Boolean> {
        return try {
            val loaded = supabase.getBudgetSettings(userId)
            (loaded ?: BudgetSettings(userId = userId)) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                BudgetSettings(userId = userId) to true
            } else {
                throw err
            }
        }
    }

    private suspend fun fetchSinkingFundsSafe(userId: String): Pair<List<SinkingFund>, Boolean> {
        return try {
            supabase.getSinkingFunds(userId) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList<SinkingFund>() to true
            } else {
                throw err
            }
        }
    }

    private suspend fun fetchVariableBillMonthsSafe(
        userId: String,
        year: Int? = null,
        month: Int? = null
    ): Pair<List<VariableBillMonth>, Boolean> {
        return try {
            supabase.getVariableBillMonths(userId, year, month) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList<VariableBillMonth>() to true
            } else {
                throw err
            }
        }
    }

    private suspend fun fetchBucketTransfersSafe(userId: String): List<BucketTransfer> {
        return try {
            supabase.fetchBucketTransfers(userId)
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList()
            } else {
                throw err
            }
        }
    }

    suspend fun fetchBucketTransfers(): List<BucketTransfer> =
        fetchBucketTransfersSafe(requireUserId())

    suspend fun insertBucketTransfer(
        transferDate: String,
        fromBucket: String,
        fromSinkingFundId: String? = null,
        toBucket: String,
        toSinkingFundId: String? = null,
        amount: Double,
        note: String? = null
    ): BucketTransfer {
        val userId = requireUserId()
        val safeDate = transferDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        val cleanFromFundId = if (fromBucket == FinanceMath.BUCKET_SINKING) {
            fromSinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val cleanToFundId = if (toBucket == FinanceMath.BUCKET_SINKING) {
            toSinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val created = supabase.insertBucketTransfer(
            BucketTransferInsert(
                userId = userId,
                transferDate = safeDate,
                fromBucket = fromBucket,
                fromSinkingFundId = cleanFromFundId,
                toBucket = toBucket,
                toSinkingFundId = cleanToFundId,
                amount = amount,
                note = note?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
        bumpVersion()
        return created
    }

    suspend fun deleteBucketTransfer(id: String) {
        supabase.deleteBucketTransfer(id, requireUserId())
        bumpVersion()
    }

    suspend fun getBudgetSettingsSafe(): Pair<BudgetSettings, Boolean> =
        fetchBudgetSettingsSafe(requireUserId())

    suspend fun saveBudgetSettings(
        emergencyMode: String,
        emergencyValue: Double,
        emergencyCurrentBalance: Double,
        emergencyTarget: Double,
        defaultSpilloverWantsPct: Double,
        groceryBudget: Double = 8000.0,
        utilitiesBudget: Double = 0.0,
        autoSortCategories: Boolean = true,
        wantsSweepMode: String = FinanceMath.WANTS_SWEEP_SPLIT_50_50
    ): BudgetSettings {
        val userId = requireUserId()
        val normalizedMode = if (emergencyMode.equals("fixed", ignoreCase = true)) "fixed" else "percent"
        val normalizedSweepMode = FinanceMath.normalizeWantsSweepMode(wantsSweepMode)
        val saved = supabase.upsertBudgetSettings(
            BudgetSettingsUpsert(
                userId = userId,
                emergencyMode = normalizedMode,
                emergencyValue = emergencyValue.coerceAtLeast(0.0),
                emergencyCurrentBalance = emergencyCurrentBalance.coerceAtLeast(0.0),
                emergencyTarget = emergencyTarget.coerceAtLeast(0.0),
                defaultSpilloverWantsPct = defaultSpilloverWantsPct.coerceIn(0.0, 100.0),
                groceryBudget = groceryBudget.coerceAtLeast(0.0),
                utilitiesBudget = utilitiesBudget.coerceAtLeast(0.0),
                autoSortCategories = autoSortCategories,
                wantsSweepMode = normalizedSweepMode,
                updatedAt = Instant.now().toString()
            )
        )
        smartCategoryCacheStore.updateAutoSort(saved.autoSortCategories)
        bumpVersion()
        return saved
    }

    suspend fun getSinkingFundsSafe(): Pair<List<SinkingFund>, Boolean> =
        fetchSinkingFundsSafe(requireUserId())

    suspend fun addSinkingFund(
        name: String,
        targetAmount: Double,
        savedAmount: Double = 0.0,
        targetDate: String,
        cadence: String = "one_time",
        monthlyOverride: Double? = null,
        isActive: Boolean = true,
        startDate: String? = null
    ): SinkingFund {
        val userId = requireUserId()
        val normalizedCadence = when (cadence.lowercase(Locale.US)) {
            "semi_annual" -> "semi_annual"
            "annual" -> "annual"
            else -> "one_time"
        }
        val created = supabase.insertSinkingFund(
            SinkingFundInsert(
                userId = userId,
                name = name.trim(),
                targetAmount = targetAmount,
                savedAmount = savedAmount.coerceAtLeast(0.0),
                startDate = startDate?.trim()?.takeIf { it.isNotEmpty() },
                targetDate = targetDate,
                cadence = normalizedCadence,
                monthlyOverride = monthlyOverride?.coerceAtLeast(0.0),
                isActive = isActive
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updateSinkingFund(
        id: String,
        name: String,
        targetAmount: Double,
        savedAmount: Double = 0.0,
        targetDate: String,
        cadence: String = "one_time",
        monthlyOverride: Double? = null,
        isActive: Boolean = true,
        startDate: String? = null
    ): SinkingFund {
        val userId = requireUserId()
        val normalizedCadence = when (cadence.lowercase(Locale.US)) {
            "semi_annual" -> "semi_annual"
            "annual" -> "annual"
            else -> "one_time"
        }
        val updated = supabase.updateSinkingFund(
            id = id,
            userId = userId,
            payload = SinkingFundUpdate(
                name = name.trim(),
                targetAmount = targetAmount,
                savedAmount = savedAmount.coerceAtLeast(0.0),
                startDate = startDate?.trim()?.takeIf { it.isNotEmpty() },
                targetDate = targetDate,
                cadence = normalizedCadence,
                monthlyOverride = monthlyOverride?.coerceAtLeast(0.0),
                isActive = isActive
            )
        )
        bumpVersion()
        return updated
    }

    suspend fun deleteSinkingFund(id: String) {
        supabase.deleteSinkingFundClean(id, requireUserId())
        bumpVersion()
    }

    suspend fun getVariableBillMonthsSafe(year: Int? = null, month: Int? = null): Pair<List<VariableBillMonth>, Boolean> =
        fetchVariableBillMonthsSafe(requireUserId(), year, month)

    suspend fun setVariableBillSettled(
        recurringId: String,
        year: Int,
        month: Int,
        isSettled: Boolean
    ): VariableBillMonth {
        val userId = requireUserId()
        val saved = supabase.upsertVariableBillMonth(
            VariableBillMonthUpsert(
                userId = userId,
                recurringId = recurringId,
                year = year,
                month = month.coerceIn(1, 12),
                isSettled = isSettled,
                settledAt = if (isSettled) Instant.now().toString() else null
            )
        )
        bumpVersion()
        return saved
    }

    suspend fun logFlexibleRecurring(
        rule: RecurringTransaction,
        amount: Double = rule.amount,
        dateStr: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        paymentMethodId: String? = rule.paymentMethodId
    ) {
        val userId = requireUserId()
        val safeDate = dateStr.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        if (rule.type.equals("income", ignoreCase = true)) {
            supabase.insertIncome(
                payload = IncomeInsert(
                    userId = userId,
                    walletId = rule.walletId,
                    amount = amount,
                    description = rule.description?.takeIf { it.isNotBlank() } ?: "Recurring Income",
                    incomeDate = safeDate,
                    recurringId = rule.id,
                    budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
                ),
                allowLegacyFallback = true
            )
        } else {
            supabase.insertExpenses(
                listOf(
                    ExpenseInsert(
                        userId = userId,
                        walletId = rule.walletId,
                        categoryId = rule.categoryId,
                        paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
                        amount = amount,
                        description = rule.description?.takeIf { it.isNotBlank() } ?: "Recurring Expense",
                        expenseDate = safeDate,
                        isRecurring = true,
                        recurringId = rule.id,
                        expenseClass = FinanceMath.resolveRecurringExpenseClass(rule),
                        variableBillId = if (rule.isVariableBill) rule.id else null
                    )
                )
            )
            runCatching { recordCategoryKeywordUsage(rule.description, rule.categoryId) }
        }
        runCatching { supabase.updateRecurringLastPosted(rule.id, userId, safeDate) }
        afterMutation()
    }

    suspend fun markRecurringPaid(
        rule: RecurringTransaction,
        paidDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        amount: Double = rule.amount,
        paymentMethodId: String? = rule.paymentMethodId,
        occurrenceDate: String? = null,
        budgetAllocation: String = FinanceMath.INCOME_ALLOC_BUDGET
    ): Boolean {
        val userId = requireUserId()
        val safePaidDate = paidDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        val resolvedOccDate = occurrenceDate?.trim()?.takeIf { it.isNotEmpty() }
            ?: FinanceMath.computeNextRecurringDate(rule, LocalDate.now())?.format(FinanceMath.ISO_DATE)
            ?: safePaidDate
        val normalizedAlloc = budgetAllocation.trim().lowercase(Locale.US)
            .takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: FinanceMath.INCOME_ALLOC_BUDGET

        val didInsert = try {
            if (rule.type.equals("income", ignoreCase = true)) {
                supabase.insertIncome(
                    payload = IncomeInsert(
                        userId = userId,
                        walletId = rule.walletId,
                        amount = amount,
                        description = rule.description?.takeIf { it.isNotBlank() } ?: "Recurring Income",
                        incomeDate = safePaidDate,
                        recurringId = rule.id,
                        recurringOccurrenceDate = resolvedOccDate,
                        budgetAllocation = normalizedAlloc
                    ),
                    allowLegacyFallback = true
                )
            } else {
                supabase.insertExpenses(
                    listOf(
                        ExpenseInsert(
                            userId = userId,
                            walletId = rule.walletId,
                            categoryId = rule.categoryId,
                            paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
                            amount = amount,
                            description = rule.description?.takeIf { it.isNotBlank() } ?: "Recurring Expense",
                            expenseDate = safePaidDate,
                            isRecurring = true,
                            recurringId = rule.id,
                            recurringOccurrenceDate = resolvedOccDate,
                            expenseClass = FinanceMath.resolveRecurringExpenseClass(rule),
                            variableBillId = if (rule.isVariableBill) rule.id else null
                        )
                    )
                )
            }
            true
        } catch (err: Throwable) {
            if (SupabaseClient.isUniqueViolationException(err)) {
                false
            } else {
                throw err
            }
        }

        if (didInsert && !rule.type.equals("income", ignoreCase = true)) {
            runCatching { recordCategoryKeywordUsage(rule.description, rule.categoryId) }
        }

        val currentLastPosted = rule.lastPostedDate?.take(10)
        if (currentLastPosted.isNullOrBlank() || resolvedOccDate > currentLastPosted) {
            runCatching { supabase.updateRecurringLastPosted(rule.id, userId, resolvedOccDate) }
        }
        afterMutation()
        return didInsert
    }

    // --- Debt Tracker (v2.8) ---

    private suspend fun fetchDebtsSafe(userId: String): Pair<List<Debt>, Boolean> {
        return try {
            supabase.getDebts(userId) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList<Debt>() to true
            } else {
                throw err
            }
        }
    }

    private suspend fun fetchDebtPaymentsSafe(
        userId: String,
        debtId: String? = null
    ): Pair<List<DebtPayment>, Boolean> {
        return try {
            supabase.getDebtPayments(userId, debtId) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList<DebtPayment>() to true
            } else {
                throw err
            }
        }
    }

    suspend fun getDebts(): List<Debt> = fetchDebtsSafe(requireUserId()).first

    suspend fun getDebtsSafe(): Pair<List<Debt>, Boolean> = fetchDebtsSafe(requireUserId())

    suspend fun getDebtPayments(debtId: String? = null): List<DebtPayment> =
        fetchDebtPaymentsSafe(requireUserId(), debtId).first

    suspend fun getDebtPaymentsSafe(debtId: String? = null): Pair<List<DebtPayment>, Boolean> =
        fetchDebtPaymentsSafe(requireUserId(), debtId)

    suspend fun addDebt(
        borrowerName: String,
        amount: Double,
        description: String? = null,
        lentDate: String = LocalDate.now().format(FinanceMath.ISO_DATE),
        dueDate: String? = null,
        defaultTrackAsIncome: Boolean = false,
        defaultIncomeAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
        direction: String = FinanceMath.DEBT_DIRECTION_OWED_TO_ME,
        receiptPath: String? = null
    ): Debt {
        val userId = requireUserId()
        val safeLentDate = lentDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        val normalizedDir = FinanceMath.normalizeDebtDirection(direction)
        val normalizedAlloc = defaultIncomeAllocation.trim().lowercase(Locale.US)
            .takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: FinanceMath.INCOME_ALLOC_EXCLUDE
        val created = supabase.insertDebt(
            DebtInsert(
                userId = userId,
                borrowerName = borrowerName.trim(),
                amount = amount.coerceAtLeast(0.0),
                paidAmount = 0.0,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                lentDate = safeLentDate,
                dueDate = dueDate?.trim()?.takeIf { it.isNotEmpty() },
                status = "open",
                direction = normalizedDir,
                defaultTrackAsIncome = if (normalizedDir == FinanceMath.DEBT_DIRECTION_I_OWE) false else defaultTrackAsIncome,
                defaultIncomeAllocation = normalizedAlloc,
                receiptPath = receiptPath?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updateDebt(
        id: String,
        borrowerName: String,
        amount: Double,
        description: String? = null,
        lentDate: String,
        dueDate: String? = null,
        defaultTrackAsIncome: Boolean = false,
        defaultIncomeAllocation: String = FinanceMath.INCOME_ALLOC_EXCLUDE,
        paidAmount: Double? = null,
        direction: String? = null,
        receiptPath: String? = null,
        clearReceiptPath: Boolean = false
    ): Debt {
        val userId = requireUserId()
        val safeLentDate = lentDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        val cleanDueDate = dueDate?.trim()?.takeIf { it.isNotEmpty() }
        val cleanReceiptPath = receiptPath?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedDir = direction?.let { FinanceMath.normalizeDebtDirection(it) }
        val normalizedAlloc = defaultIncomeAllocation.trim().lowercase(Locale.US)
            .takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: FinanceMath.INCOME_ALLOC_EXCLUDE

        val existingPaidCents = if (paidAmount != null) {
            FinanceMath.toCents(paidAmount.coerceAtLeast(0.0))
        } else {
            runCatching {
                supabase.getDebtPayments(userId, id).sumOf { FinanceMath.toCents(it.amount) }
            }.getOrNull()
        }
        val targetCents = FinanceMath.toCents(amount.coerceAtLeast(0.0))
        val newStatus = if (existingPaidCents != null) {
            when {
                existingPaidCents >= targetCents && targetCents > 0L -> "paid"
                existingPaidCents > 0L -> "partial"
                else -> "open"
            }
        } else {
            null
        }
        val newSettledAt = if (newStatus == "paid") Instant.now().toString() else null

        val updated = supabase.updateDebt(
            id = id,
            userId = userId,
            payload = DebtUpdate(
                borrowerName = borrowerName.trim(),
                amount = amount.coerceAtLeast(0.0),
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                lentDate = safeLentDate,
                dueDate = cleanDueDate,
                status = newStatus,
                direction = normalizedDir,
                defaultTrackAsIncome = defaultTrackAsIncome,
                defaultIncomeAllocation = normalizedAlloc,
                receiptPath = cleanReceiptPath,
                settledAt = newSettledAt,
                updatedAt = Instant.now().toString()
            ),
            clearDueDate = cleanDueDate == null,
            clearSettledAt = newStatus != null && newStatus != "paid",
            clearReceiptPath = clearReceiptPath
        )
        bumpVersion()
        return updated
    }

    suspend fun deleteDebt(id: String) {
        supabase.deleteDebt(id, requireUserId())
        bumpVersion()
    }

    suspend fun recordDebtPayment(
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
        expenseCategoryId: String? = null,
        expensePaymentMethodId: String? = null,
        expenseClass: String? = null
    ): DebtPayment {
        val userId = requireUserId()
        val safeDate = paidDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
        val safeAmount = amount.coerceAtLeast(0.0)
        val isIOwe = FinanceMath.normalizeDebtDirection(debt.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
        val effectiveTrackAsIncome = !isIOwe && trackAsIncome
        val effectiveTrackAsExpense = isIOwe && trackAsExpense
        val normalizedAlloc = if (effectiveTrackAsIncome) {
            incomeAllocation?.trim()?.lowercase(Locale.US)
                ?.takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
                ?: FinanceMath.INCOME_ALLOC_EXCLUDE
        } else {
            null
        }

        suspend fun resolveWalletId(): String {
            return walletId?.takeIf { it.isNotBlank() } ?: run {
                val wallets = supabase.getWallets(userId)
                FinanceMath.primaryWallet(wallets)?.id
                    ?: wallets.firstOrNull()?.id
                    ?: throw IllegalStateException("No wallet found for debt settlement")
            }
        }

        var createdIncomeId: String? = null
        if (effectiveTrackAsIncome) {
            val resolvedWalletId = resolveWalletId()
            val cleanFundId = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SINKING) {
                sinkingFundId?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val cleanSplits = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SPLIT) {
                FinanceMath.normalizeAllocationSplits(allocationSplits, safeAmount)
            } else {
                null
            }
            val createdIncome = supabase.insertIncome(
                payload = IncomeInsert(
                    userId = userId,
                    walletId = resolvedWalletId,
                    amount = safeAmount,
                    description = "Debt repaid: ${debt.borrowerName}",
                    incomeDate = safeDate,
                    budgetAllocation = normalizedAlloc,
                    sinkingFundId = cleanFundId,
                    allocationSplits = cleanSplits,
                    clientRequestId = UUID.randomUUID().toString()
                ),
                allowLegacyFallback = true
            )
            createdIncomeId = createdIncome.id
        }

        var createdExpenseId: String? = null
        if (effectiveTrackAsExpense) {
            val resolvedWalletId = resolveWalletId()
            val createdExpense = supabase.insertExpenses(
                listOf(
                    ExpenseInsert(
                        userId = userId,
                        walletId = resolvedWalletId,
                        categoryId = expenseCategoryId?.takeIf { it.isNotBlank() },
                        paymentMethodId = expensePaymentMethodId?.takeIf { it.isNotBlank() },
                        amount = safeAmount,
                        description = "Debt paid: ${debt.borrowerName}",
                        expenseDate = safeDate,
                        expenseClass = expenseClass?.takeIf { it.isNotBlank() }
                            ?: FinanceMath.EXPENSE_CLASS_ESSENTIAL,
                        clientRequestId = UUID.randomUUID().toString()
                    )
                )
            ).firstOrNull() ?: throw IllegalStateException("Failed to create linked expense for debt payment")
            createdExpenseId = createdExpense.id
        }

        val payment = try {
            supabase.insertDebtPayment(
                DebtPaymentInsert(
                    userId = userId,
                    debtId = debt.id,
                    amount = safeAmount,
                    paidDate = safeDate,
                    trackAsIncome = effectiveTrackAsIncome,
                    incomeAllocation = normalizedAlloc,
                    incomeId = createdIncomeId,
                    trackAsExpense = effectiveTrackAsExpense,
                    expenseId = createdExpenseId,
                    note = note?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        } catch (err: Throwable) {
            if (createdIncomeId != null) {
                runCatching { supabase.deleteIncome(createdIncomeId, userId) }
            }
            if (createdExpenseId != null) {
                runCatching { supabase.deleteExpense(createdExpenseId, userId) }
            }
            throw err
        }

        val totalPaidCents = runCatching {
            supabase.getDebtPayments(userId, debt.id).sumOf { FinanceMath.toCents(it.amount) }
        }.getOrElse {
            FinanceMath.toCents(debt.paidAmount) + FinanceMath.toCents(safeAmount)
        }
        val targetCents = FinanceMath.toCents(debt.amount)
        val newStatus = when {
            totalPaidCents >= targetCents && targetCents > 0L -> "paid"
            totalPaidCents > 0L -> "partial"
            else -> "open"
        }
        val settledAt = if (newStatus == "paid") Instant.now().toString() else null

        supabase.updateDebt(
            id = debt.id,
            userId = userId,
            payload = DebtUpdate(
                paidAmount = FinanceMath.fromCents(totalPaidCents),
                status = newStatus,
                settledAt = settledAt,
                updatedAt = Instant.now().toString()
            ),
            clearSettledAt = newStatus != "paid"
        )
        afterMutation()
        return payment
    }

    suspend fun deleteDebtPayment(
        payment: DebtPayment,
        deleteLinkedIncome: Boolean = false,
        deleteLinkedExpense: Boolean = false
    ) {
        val userId = requireUserId()
        supabase.deleteDebtPayment(payment.id, userId)
        if (deleteLinkedIncome && !payment.incomeId.isNullOrBlank()) {
            runCatching { supabase.deleteIncome(payment.incomeId, userId) }
        }
        if (deleteLinkedExpense && !payment.expenseId.isNullOrBlank()) {
            runCatching { supabase.deleteExpense(payment.expenseId, userId) }
        }
        // Never swallow fetch failures into 0L — abort cleanly before updateDebt so paid_amount is never wiped.
        val remainingPayments = supabase.getDebtPayments(userId, payment.debtId)
        val remainingPaidCents = remainingPayments.sumOf { FinanceMath.toCents(it.amount) }
        val debt = supabase.getDebts(userId).firstOrNull { it.id == payment.debtId }
            ?: throw IllegalStateException("Unable to load parent IOU while recalculating paid total")

        val targetCents = FinanceMath.toCents(debt.amount)
        val newStatus = when {
            remainingPaidCents >= targetCents && targetCents > 0L -> "paid"
            remainingPaidCents > 0L -> "partial"
            else -> "open"
        }
        val settledAt = if (newStatus == "paid") {
            debt.settledAt ?: Instant.now().toString()
        } else {
            null
        }
        supabase.updateDebt(
            id = debt.id,
            userId = userId,
            payload = DebtUpdate(
                paidAmount = FinanceMath.fromCents(remainingPaidCents),
                status = newStatus,
                settledAt = settledAt,
                updatedAt = Instant.now().toString()
            ),
            clearSettledAt = newStatus != "paid"
        )
        afterMutation()
    }

    private suspend fun fetchCategoryKeywordStatsSafe(userId: String): List<CategoryKeywordStat> {
        return try {
            supabase.getCategoryKeywordStats(userId)
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList()
            } else {
                throw err
            }
        }
    }

    // --- Smart Categories (v2.8) ---

    fun getCachedSmartCategoryData(): SmartCategoryCacheData = smartCategoryCacheStore.getCache()

    suspend fun getSmartCategoryData(): SmartCategoryCacheData {
        val cached = smartCategoryCacheStore.getCache()
        val userId = sessionStore.getSession()?.user?.id ?: return cached

        return try {
            coroutineScope {
                val statsDef = async {
                    runCatching { supabase.getCategoryKeywordStats(userId) }
                }
                val usageDef = async {
                    runCatching { supabase.getCategoryUsageSummary() }
                }
                val settingsDef = async {
                    runCatching { fetchBudgetSettingsSafe(userId).first }
                }

                val statsRes = statsDef.await()
                val usageRes = usageDef.await()
                val settingsRes = settingsDef.await()

                val err = statsRes.exceptionOrNull()
                    ?: usageRes.exceptionOrNull()
                    ?: settingsRes.exceptionOrNull()
                if (err is UnauthorizedException) {
                    throw err
                }

                val merged = SmartCategoryCacheData(
                    keywordStats = statsRes.getOrElse { cached.keywordStats },
                    usageSummaries = usageRes.getOrElse { cached.usageSummaries },
                    autoSortCategories = settingsRes.getOrNull()?.autoSortCategories ?: cached.autoSortCategories,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                smartCategoryCacheStore.saveCache(merged)
                merged
            }
        } catch (err: Throwable) {
            if (err is UnauthorizedException) throw err
            cached
        }
    }

    suspend fun recordCategoryKeywordUsage(description: String?, categoryId: String?) {
        val cleanCatId = categoryId?.takeIf { it.isNotBlank() } ?: return
        val phrase = SmartCategoryEngine.normalizePhrase(description)
        if (phrase.length < 2) return

        smartCategoryCacheStore.recordLocalKeywordUsage(
            description = description,
            categoryId = cleanCatId,
            nowIso = Instant.now().toString()
        )
        runCatching {
            if (sessionStore.getSession() != null) {
                supabase.recordCategoryKeywordUsage(description!!.trim(), cleanCatId)
            }
        }
    }

    // --- Wallets ---

    suspend fun getWallets(): List<Wallet> = supabase.getWallets(requireUserId())

    // --- Categories ---

    suspend fun getCategories(): List<Category> = supabase.getCategories(requireUserId())

    suspend fun addCategory(
        name: String,
        icon: String,
        sortOrder: Int = 0,
        monthlyCap: Double? = null
    ): Category {
        val userId = requireUserId()
        val safeCap = monthlyCap?.takeIf { it.isFinite() && it > 0.0 }
        val created = supabase.insertCategory(
            CategoryInsert(
                userId = userId,
                name = name.trim(),
                icon = icon.ifBlank { "tag" },
                sortOrder = sortOrder,
                monthlyCap = safeCap
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updateCategory(
        id: String,
        name: String,
        icon: String,
        monthlyCap: Double? = null,
        clearMonthlyCap: Boolean = false
    ): Category {
        val userId = requireUserId()
        val safeCap = if (clearMonthlyCap) null else monthlyCap?.takeIf { it.isFinite() && it > 0.0 }
        val updated = supabase.updateCategory(
            id = id,
            userId = userId,
            payload = CategoryUpdate(
                name = name.trim(),
                icon = icon.ifBlank { "tag" },
                monthlyCap = safeCap
            ),
            clearMonthlyCap = clearMonthlyCap
        )
        bumpVersion()
        return updated
    }

    suspend fun mergeCategories(sourceId: String, targetId: String): MergeCategoriesResult {
        requireUserId()
        val res = supabase.mergeCategories(sourceId, targetId)
        bumpVersion()
        return res
    }

    suspend fun getCategoryUsageCount(categoryId: String): EntityUsageCount {
        return supabase.getCategoryUsageCount(categoryId, requireUserId())
    }

    suspend fun deleteCategory(id: String) {
        supabase.deleteCategory(id, requireUserId())
        bumpVersion()
    }

    suspend fun seedDefaultCategories(): SeedCategoriesResult {
        val userId = requireUserId()
        val existing = supabase.getCategories(userId)

        var removedCount = 0
        val grouped = existing.groupBy { it.name.trim().lowercase() }
        for ((_, copies) in grouped) {
            if (copies.size > 1) {
                copies.drop(1).forEach { dup ->
                    runCatching {
                        supabase.deleteCategory(dup.id, userId)
                        removedCount++
                    }
                }
            }
        }

        val existingNames = existing.map { it.name.trim().lowercase() }.toSet()
        var addedCount = 0
        for (seed in FinanceMath.DEFAULT_CATEGORIES) {
            if (!existingNames.contains(seed.name.lowercase())) {
                runCatching {
                    supabase.insertCategory(
                        CategoryInsert(
                            userId = userId,
                            name = seed.name,
                            icon = seed.icon,
                            sortOrder = seed.sortOrder
                        )
                    )
                    addedCount++
                }
            }
        }

        if (addedCount > 0 || removedCount > 0) {
            bumpVersion()
        }
        return SeedCategoriesResult(addedCount = addedCount, removedCount = removedCount)
    }

    // --- Payment Methods ---

    suspend fun getPaymentMethods(): List<PaymentMethod> = supabase.getPaymentMethods(requireUserId())

    suspend fun addPaymentMethod(
        type: String,
        details: String,
        bank: String = "",
        network: String = "Visa",
        sortOrder: Int = 0,
        statementCutoffDay: Int? = null,
        dueDaysAfterCutoff: Int? = null,
        paymentDueDay: Int? = null
    ): PaymentMethod {
        val userId = requireUserId()
        val label = FinanceMath.formatPaymentMethodLabel(
            type = type,
            details = details,
            bank = bank,
            network = network
        )
        val created = supabase.insertPaymentMethod(
            PaymentMethodInsert(
                userId = userId,
                type = type,
                label = label,
                identifier = details.trim().takeIf { it.isNotEmpty() },
                sortOrder = sortOrder,
                statementCutoffDay = statementCutoffDay,
                dueDaysAfterCutoff = dueDaysAfterCutoff,
                paymentDueDay = paymentDueDay
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updatePaymentMethodBilling(
        id: String,
        statementCutoffDay: Int?,
        dueDaysAfterCutoff: Int?,
        paymentDueDay: Int?,
        statementDueOverrides: Map<String, StatementDueOverride>
    ): PaymentMethod {
        val updated = supabase.updatePaymentMethodBilling(
            id = id,
            userId = requireUserId(),
            payload = PaymentMethodBillingUpdate(
                statementCutoffDay = statementCutoffDay,
                dueDaysAfterCutoff = dueDaysAfterCutoff,
                paymentDueDay = paymentDueDay,
                statementDueOverrides = statementDueOverrides
            )
        )
        bumpVersion()
        return updated
    }

    suspend fun saveStatementDueOverride(
        card: PaymentMethod,
        statementKey: String,
        dueDateYmd: String?,
        paid: Boolean? = null,
        estimated: Boolean = false
    ): PaymentMethod {
        val nextOverrides = card.statementDueOverrides.toMutableMap()
        val existing = nextOverrides[statementKey]
        if (dueDateYmd.isNullOrBlank() && paid == null) {
            nextOverrides.remove(statementKey)
        } else {
            nextOverrides[statementKey] = StatementDueOverride(
                dueDate = dueDateYmd?.takeIf { it.isNotBlank() } ?: existing?.dueDate,
                paid = paid ?: existing?.paid ?: false,
                estimated = estimated
            )
        }
        return updatePaymentMethodBilling(
            id = card.id,
            statementCutoffDay = card.statementCutoffDay,
            dueDaysAfterCutoff = card.dueDaysAfterCutoff,
            paymentDueDay = card.paymentDueDay,
            statementDueOverrides = nextOverrides
        )
    }

    suspend fun toggleStatementPaid(
        card: PaymentMethod,
        statementKey: String,
        paid: Boolean
    ): PaymentMethod {
        val existing = card.statementDueOverrides[statementKey]
        val nextOverrides = card.statementDueOverrides.toMutableMap()
        nextOverrides[statementKey] = StatementDueOverride(
            dueDate = existing?.dueDate,
            paid = paid,
            estimated = existing?.estimated ?: false
        )
        return updatePaymentMethodBilling(
            id = card.id,
            statementCutoffDay = card.statementCutoffDay,
            dueDaysAfterCutoff = card.dueDaysAfterCutoff,
            paymentDueDay = card.paymentDueDay,
            statementDueOverrides = nextOverrides
        )
    }

    suspend fun getPaymentMethodUsageCount(paymentMethodId: String): EntityUsageCount {
        return supabase.getPaymentMethodUsageCount(paymentMethodId, requireUserId())
    }

    suspend fun deletePaymentMethod(id: String) {
        supabase.deletePaymentMethod(id, requireUserId())
        bumpVersion()
    }

    suspend fun reorderPaymentMethods(orderedIds: List<String>) = coroutineScope {
        val userId = requireUserId()
        orderedIds.mapIndexed { index, id ->
            async { supabase.updatePaymentMethodSortOrder(id, userId, index + 1) }
        }.awaitAll()
        bumpVersion()
    }

    // --- Expenses ---

    suspend fun getAllExpenses(): List<Expense> = supabase.getExpenses(requireUserId())

    suspend fun getExpensesForMonth(year: Int, month: Int): List<Expense> {
        val userId = requireUserId()
        val ym = YearMonth.of(year, month.coerceIn(1, 12))
        return supabase.getExpenses(
            userId = userId,
            startDate = ym.atDay(1).format(FinanceMath.ISO_DATE),
            endDate = ym.atEndOfMonth().format(FinanceMath.ISO_DATE)
        )
    }

    suspend fun addExpense(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        recurringId: String? = null,
        isRecurring: Boolean? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        receiptPath: String? = null
    ): MutationQueueResult<List<Expense>> {
        val userId = requireUserId()
        val cleanSinkingFundId = if (useEmergencyFund) {
            null
        } else {
            sinkingFundId?.takeIf { it.isNotBlank() }
        }
        val cleanVariableBillId = if (useEmergencyFund || cleanSinkingFundId != null) {
            null
        } else {
            variableBillId?.takeIf { it.isNotBlank() }
        }
        val effectiveExpenseClass = if (useEmergencyFund || cleanSinkingFundId != null) {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        } else {
            expenseClass?.takeIf { it.isNotBlank() }
        }
        val base = ExpenseInsert(
            userId = userId,
            walletId = walletId,
            categoryId = categoryId?.takeIf { it.isNotBlank() },
            paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
            amount = amount,
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            expenseDate = expenseDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
            isRecurring = isRecurring,
            recurringId = recurringId?.takeIf { it.isNotBlank() },
            expenseClass = effectiveExpenseClass,
            variableBillId = cleanVariableBillId,
            useEmergencyFund = useEmergencyFund,
            sinkingFundId = cleanSinkingFundId,
            clientRequestId = UUID.randomUUID().toString(),
            receiptPath = receiptPath?.trim()?.takeIf { it.isNotEmpty() }
        )
        val batch = FinanceMath.buildInstallmentBatch(base, installmentMonths).map { row ->
            if (row.clientRequestId.isNullOrBlank()) {
                row.copy(clientRequestId = UUID.randomUUID().toString())
            } else {
                row
            }
        }
        return try {
            val created = supabase.insertExpenses(batch)
            afterMutation()
            MutationQueueResult(data = created, queuedOffline = false)
        } catch (err: Throwable) {
            if (isConnectivityError(err)) {
                val nowIso = Instant.now().toString()
                val pendingItems = batch.map { row ->
                    val cid = row.clientRequestId ?: UUID.randomUUID().toString()
                    PendingTransaction(
                        id = UUID.randomUUID().toString(),
                        clientRequestId = cid,
                        type = "expense",
                        expenseInsert = row.copy(clientRequestId = cid),
                        incomeInsert = null,
                        createdAtIso = nowIso,
                        attempts = 0,
                        lastError = err.message
                    )
                }
                offlineQueueStore.enqueueAll(pendingItems)
                runCatching { OfflineSyncWorker.enqueueSync(appContext) }
                runCatching {
                    widgetSnapshotStore.updateSnapshot {
                        it.copy(pendingOfflineCount = offlineQueueStore.pendingCountFlow.value)
                    }
                    updateWidgetsSafely()
                }
                MutationQueueResult(data = null, queuedOffline = true)
            } else {
                throw err
            }
        }
    }

    suspend fun createExpenseWithGroupSplit(
        expensePayload: ExpenseInsert,
        splitDrafts: List<GroupSplitDebtDraft>
    ): ExpenseGroupSplitResult {
        val userId = requireUserId()
        val normalizedPayload = expensePayload.copy(
            userId = userId,
            clientRequestId = expensePayload.clientRequestId?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString()
        )
        try {
            supabase.insertExpenses(listOf(normalizedPayload))
            afterMutation()
        } catch (err: Throwable) {
            return ExpenseGroupSplitResult(
                expenseSaved = false,
                debtsCreated = 0,
                failedBorrowers = splitDrafts.map { it.borrowerName },
                errorMessage = err.message ?: "Failed to save expense"
            )
        }

        runCatching { recordCategoryKeywordUsage(normalizedPayload.description, normalizedPayload.categoryId) }
        return insertGroupSplitDebtsInternal(userId, splitDrafts)
    }

    suspend fun createExpenseWithGroupSplit(
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        amount: Double,
        description: String?,
        expenseDate: String,
        installmentMonths: Int = 1,
        expenseClass: String? = null,
        variableBillId: String? = null,
        recurringId: String? = null,
        isRecurring: Boolean? = null,
        useEmergencyFund: Boolean = false,
        sinkingFundId: String? = null,
        splitDrafts: List<GroupSplitDebtDraft>
    ): ExpenseGroupSplitResult {
        val userId = requireUserId()
        val expenseResult = try {
            addExpense(
                walletId = walletId,
                categoryId = categoryId,
                paymentMethodId = paymentMethodId,
                amount = amount,
                description = description,
                expenseDate = expenseDate,
                installmentMonths = installmentMonths,
                expenseClass = expenseClass,
                variableBillId = variableBillId,
                recurringId = recurringId,
                isRecurring = isRecurring,
                useEmergencyFund = useEmergencyFund,
                sinkingFundId = sinkingFundId
            )
        } catch (err: Throwable) {
            return ExpenseGroupSplitResult(
                expenseSaved = false,
                debtsCreated = 0,
                failedBorrowers = splitDrafts.map { it.borrowerName },
                errorMessage = err.message ?: "Failed to save expense"
            )
        }

        runCatching { recordCategoryKeywordUsage(description, categoryId) }

        if (expenseResult.queuedOffline) {
            return ExpenseGroupSplitResult(
                expenseSaved = true,
                debtsCreated = 0,
                failedBorrowers = splitDrafts.map { it.borrowerName },
                errorMessage = if (splitDrafts.isNotEmpty()) {
                    "Expense saved offline, but IOUs require an internet connection."
                } else {
                    null
                }
            )
        }

        return insertGroupSplitDebtsInternal(userId, splitDrafts)
    }

    private suspend fun insertGroupSplitDebtsInternal(
        userId: String,
        splitDrafts: List<GroupSplitDebtDraft>
    ): ExpenseGroupSplitResult {
        if (splitDrafts.isEmpty()) {
            return ExpenseGroupSplitResult(expenseSaved = true, debtsCreated = 0)
        }
        var createdCount = 0
        val failedBorrowers = mutableListOf<String>()
        for (draft in splitDrafts) {
            val normalizedAlloc = draft.defaultIncomeAllocation.trim().lowercase(Locale.US)
                .takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
                ?: FinanceMath.INCOME_ALLOC_WANTS
            val safeLentDate = draft.lentDate.trim().ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) }
            val outcome = runCatching {
                supabase.insertDebt(
                    DebtInsert(
                        userId = userId,
                        borrowerName = draft.borrowerName.trim(),
                        amount = draft.amount.coerceAtLeast(0.0),
                        paidAmount = 0.0,
                        description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                        lentDate = safeLentDate,
                        dueDate = draft.dueDate?.trim()?.takeIf { it.isNotEmpty() },
                        status = "open",
                        defaultTrackAsIncome = true,
                        defaultIncomeAllocation = normalizedAlloc
                    )
                )
            }
            if (outcome.isSuccess) {
                createdCount++
            } else {
                failedBorrowers.add(draft.borrowerName)
            }
        }
        if (createdCount > 0) {
            bumpVersion()
        }
        val errMsg = if (failedBorrowers.isNotEmpty()) {
            "Expense saved, but failed to create IOU(s) for: ${failedBorrowers.joinToString(", ")}"
        } else {
            null
        }
        return ExpenseGroupSplitResult(
            expenseSaved = true,
            debtsCreated = createdCount,
            failedBorrowers = failedBorrowers,
            errorMessage = errMsg
        )
    }

    suspend fun updateInstallmentGroup(
        groupId: String,
        update: InstallmentGroupUpdate
    ): List<Expense> {
        val updated = supabase.updateInstallmentGroup(groupId, requireUserId(), update)
        afterMutation()
        return updated
    }

    suspend fun deleteFutureInstallments(
        groupId: String,
        fromDateYmd: String
    ): Int {
        val deletedCount = supabase.deleteFutureInstallments(groupId, requireUserId(), fromDateYmd)
        afterMutation()
        return deletedCount
    }

    suspend fun updateExpense(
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
        previousDescription: String? = null,
        previousCategoryId: String? = null,
        receiptPath: String? = null,
        clearReceiptPath: Boolean = false
    ): Expense {
        val userId = requireUserId()
        val cleanSinkingFundId = if (useEmergencyFund) {
            null
        } else {
            sinkingFundId?.takeIf { it.isNotBlank() }
        }
        val cleanVariableBillId = if (useEmergencyFund || cleanSinkingFundId != null) {
            null
        } else {
            variableBillId?.takeIf { it.isNotBlank() }
        }
        val effectiveExpenseClass = if (useEmergencyFund || cleanSinkingFundId != null) {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        } else {
            expenseClass?.takeIf { it.isNotBlank() }
        }
        val cleanNewDesc = description?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNewCatId = categoryId?.takeIf { it.isNotBlank() }
        val updated = supabase.updateExpense(
            id = id,
            userId = userId,
            payload = ExpenseUpdate(
                walletId = walletId,
                categoryId = cleanNewCatId,
                paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
                amount = amount,
                description = cleanNewDesc,
                expenseDate = expenseDate,
                expenseClass = effectiveExpenseClass,
                variableBillId = cleanVariableBillId,
                useEmergencyFund = useEmergencyFund,
                sinkingFundId = cleanSinkingFundId,
                receiptPath = receiptPath?.trim()?.takeIf { it.isNotEmpty() }
            ),
            clearReceiptPath = clearReceiptPath
        )
        val hasPreviousInfo = previousDescription != null || previousCategoryId != null
        val descriptionOrCategoryChanged = !hasPreviousInfo ||
            cleanNewDesc != previousDescription?.trim()?.takeIf { it.isNotEmpty() } ||
            cleanNewCatId != previousCategoryId?.takeIf { it.isNotBlank() }
        if (descriptionOrCategoryChanged && cleanNewDesc != null && cleanNewCatId != null) {
            runCatching { recordCategoryKeywordUsage(cleanNewDesc, cleanNewCatId) }
        }
        afterMutation()
        return updated
    }

    suspend fun restoreExpense(expense: Expense): Expense {
        val userId = requireUserId()
        val cleanSinkingFundId = if (expense.useEmergencyFund) {
            null
        } else {
            expense.sinkingFundId?.takeIf { it.isNotBlank() }
        }
        val cleanVariableBillId = if (expense.useEmergencyFund || cleanSinkingFundId != null) {
            null
        } else {
            expense.variableBillId?.takeIf { it.isNotBlank() }
        }
        val effectiveExpenseClass = if (expense.useEmergencyFund || cleanSinkingFundId != null) {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        } else {
            expense.expenseClass?.takeIf { it.isNotBlank() }
        }
        val payload = ExpenseInsert(
            userId = userId,
            walletId = expense.walletId,
            categoryId = expense.categoryId?.takeIf { it.isNotBlank() },
            paymentMethodId = expense.paymentMethodId?.takeIf { it.isNotBlank() },
            amount = expense.amount,
            description = expense.description?.trim()?.takeIf { it.isNotEmpty() },
            expenseDate = expense.expenseDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
            isRecurring = expense.isRecurring,
            recurringId = expense.recurringId?.takeIf { it.isNotBlank() },
            recurringOccurrenceDate = expense.recurringOccurrenceDate?.takeIf { it.isNotBlank() },
            expenseClass = effectiveExpenseClass,
            variableBillId = cleanVariableBillId,
            useEmergencyFund = expense.useEmergencyFund,
            sinkingFundId = cleanSinkingFundId,
            installmentGroupId = expense.installmentGroupId?.takeIf { it.isNotBlank() },
            installmentIndex = expense.installmentIndex,
            installmentTotal = expense.installmentTotal,
            clientRequestId = UUID.randomUUID().toString(),
            receiptPath = expense.receiptPath?.takeIf { it.isNotBlank() }
        )
        val inserted = supabase.insertExpenses(listOf(payload)).firstOrNull()
            ?: throw IllegalStateException("Expense restore returned empty response")
        afterMutation()
        return inserted
    }

    suspend fun deleteExpense(id: String) {
        supabase.deleteExpense(id, requireUserId())
        afterMutation()
    }

    suspend fun bulkUpdateExpenses(
        ids: List<String>,
        categoryId: String? = null,
        expenseClass: String? = null,
        paymentMethodId: String? = null,
        clearCategory: Boolean = false,
        clearPaymentMethod: Boolean = false
    ): List<Expense> {
        val updated = supabase.bulkUpdateExpenses(
            ids = ids,
            userId = requireUserId(),
            patch = ExpenseBulkUpdate(
                categoryId = categoryId?.takeIf { it.isNotBlank() },
                expenseClass = expenseClass?.takeIf { it.isNotBlank() },
                paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() }
            ),
            clearCategory = clearCategory,
            clearPaymentMethod = clearPaymentMethod
        )
        if (updated.isNotEmpty()) {
            afterMutation()
        }
        return updated
    }

    suspend fun bulkDeleteExpenses(ids: List<String>): List<Expense> {
        val deleted = supabase.bulkDeleteExpenses(ids = ids, userId = requireUserId())
        if (deleted.isNotEmpty()) {
            afterMutation()
        }
        return deleted
    }

    suspend fun insertExpensesBatch(rows: List<ExpenseInsert>): List<Expense> {
        if (rows.isEmpty()) return emptyList()
        val userId = requireUserId()
        val normalized = rows.map { row ->
            row.copy(
                userId = userId,
                clientRequestId = row.clientRequestId?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
            )
        }
        val inserted = supabase.insertExpensesBatch(normalized)
        if (inserted.isNotEmpty()) {
            afterMutation()
        }
        return inserted
    }

    suspend fun restoreExpenses(expenses: List<Expense>): List<Expense> {
        if (expenses.isEmpty()) return emptyList()
        val userId = requireUserId()
        val payloads = expenses.map { expense ->
            val cleanSinkingFundId = if (expense.useEmergencyFund) null else expense.sinkingFundId?.takeIf { it.isNotBlank() }
            val cleanVariableBillId = if (expense.useEmergencyFund || cleanSinkingFundId != null) null else expense.variableBillId?.takeIf { it.isNotBlank() }
            val effectiveExpenseClass = if (expense.useEmergencyFund || cleanSinkingFundId != null) {
                FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
            } else {
                expense.expenseClass?.takeIf { it.isNotBlank() }
            }
            ExpenseInsert(
                userId = userId,
                walletId = expense.walletId,
                categoryId = expense.categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = expense.paymentMethodId?.takeIf { it.isNotBlank() },
                amount = expense.amount,
                description = expense.description?.trim()?.takeIf { it.isNotEmpty() },
                expenseDate = expense.expenseDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
                isRecurring = expense.isRecurring,
                recurringId = expense.recurringId?.takeIf { it.isNotBlank() },
                recurringOccurrenceDate = expense.recurringOccurrenceDate?.takeIf { it.isNotBlank() },
                expenseClass = effectiveExpenseClass,
                variableBillId = cleanVariableBillId,
                useEmergencyFund = expense.useEmergencyFund,
                sinkingFundId = cleanSinkingFundId,
                installmentGroupId = expense.installmentGroupId?.takeIf { it.isNotBlank() },
                installmentIndex = expense.installmentIndex,
                installmentTotal = expense.installmentTotal,
                clientRequestId = UUID.randomUUID().toString(),
                receiptPath = expense.receiptPath?.takeIf { it.isNotBlank() }
            )
        }
        val inserted = supabase.insertExpensesBatch(payloads)
        if (inserted.isNotEmpty()) {
            afterMutation()
        }
        return inserted
    }

    suspend fun importStatementRows(
        rows: List<ParsedStatementRow>,
        walletId: String,
        categoryIdByName: Map<String, String> = emptyMap(),
        paymentMethodIdByLabel: Map<String, String> = emptyMap()
    ): Pair<Int, Int> {
        val userId = requireUserId()
        val chosen = rows.filter { it.selected && it.error == null && it.amountCents > 0L }
        if (chosen.isEmpty()) return 0 to 0

        val normalizedCatMap = categoryIdByName.entries.associate {
            it.key.trim().lowercase(Locale.US) to it.value
        }
        val normalizedPmMap = paymentMethodIdByLabel.entries.associate {
            it.key.trim().lowercase(Locale.US) to it.value
        }

        val expenseRows = mutableListOf<ExpenseInsert>()
        val incomeRows = mutableListOf<IncomeInsert>()

        for (row in chosen) {
            val cleanDesc = row.description.trim().ifBlank { "Imported transaction" }
            if (row.type == "income") {
                incomeRows.add(
                    IncomeInsert(
                        userId = userId,
                        walletId = walletId,
                        amount = FinanceMath.fromCents(row.amountCents),
                        description = cleanDesc,
                        incomeDate = row.date.take(10),
                        budgetAllocation = FinanceMath.INCOME_ALLOC_EXCLUDE,
                        clientRequestId = UUID.randomUUID().toString()
                    )
                )
            } else {
                val catId = row.categoryName?.trim()?.lowercase(Locale.US)?.let { normalizedCatMap[it] }
                val pmId = row.paymentMethodLabel?.trim()?.lowercase(Locale.US)?.let { normalizedPmMap[it] }
                expenseRows.add(
                    ExpenseInsert(
                        userId = userId,
                        walletId = walletId,
                        categoryId = catId,
                        paymentMethodId = pmId,
                        amount = FinanceMath.fromCents(row.amountCents),
                        description = cleanDesc,
                        expenseDate = row.date.take(10),
                        expenseClass = FinanceMath.defaultExpenseClassForCategory(row.categoryName),
                        clientRequestId = UUID.randomUUID().toString()
                    )
                )
            }
        }

        var insertedExpenses = 0
        if (expenseRows.isNotEmpty()) {
            insertedExpenses = supabase.insertExpensesBatch(expenseRows).size
        }
        var insertedIncome = 0
        for (inc in incomeRows) {
            supabase.insertIncome(inc, allowLegacyFallback = true)
            insertedIncome++
        }
        if (insertedExpenses > 0 || insertedIncome > 0) {
            afterMutation()
        }
        return insertedExpenses to insertedIncome
    }

    // --- Expense Templates (v2.0.0 / Migration v2.10) ---

    suspend fun getExpenseTemplatesSafe(): Pair<List<ExpenseTemplate>, Boolean> {
        val userId = requireUserId()
        return try {
            supabase.fetchExpenseTemplates(userId) to false
        } catch (err: Throwable) {
            if (SupabaseClient.isSchemaMissingException(err)) {
                emptyList<ExpenseTemplate>() to true
            } else {
                throw err
            }
        }
    }

    suspend fun getExpenseTemplates(): List<ExpenseTemplate> =
        getExpenseTemplatesSafe().first

    suspend fun createExpenseTemplate(
        name: String,
        amount: Double,
        description: String? = null,
        categoryId: String? = null,
        paymentMethodId: String? = null,
        expenseClass: String = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL,
        sortOrder: Int = 0
    ): ExpenseTemplate {
        val userId = requireUserId()
        val normalizedClass = if (expenseClass.trim().lowercase(Locale.US) == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
            FinanceMath.EXPENSE_CLASS_ESSENTIAL
        } else {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        }
        val created = supabase.createExpenseTemplate(
            ExpenseTemplateInsert(
                userId = userId,
                name = name.trim(),
                amount = amount.coerceAtLeast(0.01),
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                categoryId = categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
                expenseClass = normalizedClass,
                sortOrder = sortOrder
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updateExpenseTemplate(
        id: String,
        name: String? = null,
        amount: Double? = null,
        description: String? = null,
        categoryId: String? = null,
        paymentMethodId: String? = null,
        expenseClass: String? = null,
        sortOrder: Int? = null,
        clearDescription: Boolean = false,
        clearCategoryId: Boolean = false,
        clearPaymentMethodId: Boolean = false
    ): ExpenseTemplate {
        val userId = requireUserId()
        val normalizedClass = expenseClass?.let {
            if (it.trim().lowercase(Locale.US) == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                FinanceMath.EXPENSE_CLASS_ESSENTIAL
            } else {
                FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
            }
        }
        val updated = supabase.updateExpenseTemplate(
            id = id,
            userId = userId,
            payload = ExpenseTemplateUpdate(
                name = name?.trim()?.takeIf { it.isNotEmpty() },
                amount = amount?.coerceAtLeast(0.01),
                description = if (clearDescription) null else description?.trim()?.takeIf { it.isNotEmpty() },
                categoryId = if (clearCategoryId) null else categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = if (clearPaymentMethodId) null else paymentMethodId?.takeIf { it.isNotBlank() },
                expenseClass = normalizedClass,
                sortOrder = sortOrder
            ),
            clearDescription = clearDescription,
            clearCategoryId = clearCategoryId,
            clearPaymentMethodId = clearPaymentMethodId
        )
        bumpVersion()
        return updated
    }

    suspend fun deleteExpenseTemplate(id: String) {
        supabase.deleteExpenseTemplate(id, requireUserId())
        bumpVersion()
    }

    // --- Private Receipts Storage (v2.0.0 / Migration v2.10) ---

    suspend fun uploadReceipt(
        bytes: ByteArray,
        kind: String,
        recordId: String,
        extension: String,
        mimeType: String
    ): String {
        val userId = requireUserId()
        val cleanKind = kind.trim().lowercase(Locale.US).replace(Regex("""[^a-z0-9_-]"""), "")
            .ifBlank { "expense" }
        val cleanRecordId = recordId.trim().replace(Regex("""[^a-zA-Z0-9_-]"""), "")
            .ifBlank { UUID.randomUUID().toString() }
        val cleanExt = extension.trim().lowercase(Locale.US).removePrefix(".")
            .replace(Regex("""[^a-z0-9]"""), "")
            .ifBlank { "jpg" }
        val path = "$userId/$cleanKind/$cleanRecordId-${System.currentTimeMillis()}.$cleanExt"
        return supabase.uploadReceipt(bytes = bytes, path = path, mimeType = mimeType)
    }

    suspend fun createReceiptSignedUrl(path: String, expiresInSec: Int = 3600): String {
        requireUserId()
        return supabase.createReceiptSignedUrl(path = path, expiresInSec = expiresInSec)
    }

    suspend fun downloadReceiptBytes(path: String): ByteArray {
        requireUserId()
        return supabase.downloadReceiptBytes(path = path)
    }

    suspend fun deleteReceipt(path: String) {
        requireUserId()
        supabase.deleteReceipt(path = path)
    }

    // --- Income ---

    suspend fun getAllIncome(): List<Income> = supabase.getIncome(requireUserId())

    suspend fun getIncomeForMonth(year: Int, month: Int): List<Income> {
        val userId = requireUserId()
        val ym = YearMonth.of(year, month.coerceIn(1, 12))
        return supabase.getIncome(
            userId = userId,
            startDate = ym.atDay(1).format(FinanceMath.ISO_DATE),
            endDate = ym.atEndOfMonth().format(FinanceMath.ISO_DATE)
        )
    }

    suspend fun addIncome(
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null
    ): MutationQueueResult<Income> {
        val userId = requireUserId()
        val cleanRecId = recurringId?.takeIf { it.isNotBlank() }
        val normalizedAlloc = budgetAllocation?.trim()?.lowercase(Locale.US)
            ?.takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: if (cleanRecId != null) FinanceMath.INCOME_ALLOC_BUDGET else FinanceMath.INCOME_ALLOC_EXCLUDE
        val cleanFundId = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SINKING) {
            sinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val cleanSplits = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SPLIT) {
            FinanceMath.normalizeAllocationSplits(allocationSplits, amount)
        } else {
            null
        }
        val clientRequestId = UUID.randomUUID().toString()
        val insertPayload = IncomeInsert(
            userId = userId,
            walletId = walletId,
            amount = amount,
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            incomeDate = incomeDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
            recurringId = cleanRecId,
            budgetAllocation = normalizedAlloc,
            sinkingFundId = cleanFundId,
            allocationSplits = cleanSplits,
            clientRequestId = clientRequestId
        )
        return try {
            val created = supabase.insertIncome(insertPayload)
            afterMutation()
            MutationQueueResult(data = created, queuedOffline = false)
        } catch (err: Throwable) {
            if (isConnectivityError(err)) {
                offlineQueueStore.enqueue(
                    PendingTransaction(
                        id = UUID.randomUUID().toString(),
                        clientRequestId = clientRequestId,
                        type = "income",
                        expenseInsert = null,
                        incomeInsert = insertPayload,
                        createdAtIso = Instant.now().toString(),
                        attempts = 0,
                        lastError = err.message
                    )
                )
                runCatching { OfflineSyncWorker.enqueueSync(appContext) }
                runCatching {
                    widgetSnapshotStore.updateSnapshot {
                        it.copy(pendingOfflineCount = offlineQueueStore.pendingCountFlow.value)
                    }
                    updateWidgetsSafely()
                }
                return MutationQueueResult(data = null, queuedOffline = true)
            }
            if (err is com.moneytracker.app.data.remote.SupabaseException &&
                (err.message == SupabaseClient.V21_INCOME_MIGRATION_ERROR ||
                    err.message == SupabaseClient.V23_MIGRATION_REQUIRED_ERROR ||
                    err.message == SupabaseClient.V24_MIGRATION_REQUIRED_ERROR ||
                    err.message == SupabaseClient.V25_MIGRATION_REQUIRED_ERROR)
            ) {
                throw err
            }
            if (SupabaseClient.isIncomeAllocationConstraintException(err) ||
                SupabaseClient.isSchemaMissingException(err)
            ) {
                throw com.moneytracker.app.data.remote.SupabaseException(
                    SupabaseClient.V23_MIGRATION_REQUIRED_ERROR
                )
            }
            throw err
        }
    }

    suspend fun updateIncome(
        id: String,
        walletId: String,
        amount: Double,
        description: String?,
        incomeDate: String,
        recurringId: String? = null,
        budgetAllocation: String? = null,
        sinkingFundId: String? = null,
        allocationSplits: IncomeAllocationSplits? = null
    ): Income {
        val userId = requireUserId()
        val cleanRecId = recurringId?.takeIf { it.isNotBlank() }
        val normalizedAlloc = budgetAllocation?.trim()?.lowercase(Locale.US)
            ?.takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: if (cleanRecId != null) FinanceMath.INCOME_ALLOC_BUDGET else FinanceMath.INCOME_ALLOC_EXCLUDE
        val cleanFundId = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SINKING) {
            sinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val cleanSplits = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SPLIT) {
            FinanceMath.normalizeAllocationSplits(allocationSplits, amount)
        } else {
            null
        }
        val updated = try {
            supabase.updateIncome(
                id = id,
                userId = userId,
                payload = IncomeUpdate(
                    walletId = walletId,
                    amount = amount,
                    description = description?.trim()?.takeIf { it.isNotEmpty() },
                    incomeDate = incomeDate,
                    recurringId = cleanRecId,
                    budgetAllocation = normalizedAlloc,
                    sinkingFundId = cleanFundId,
                    allocationSplits = cleanSplits
                )
            )
        } catch (err: Throwable) {
            if (err is com.moneytracker.app.data.remote.SupabaseException &&
                (err.message == SupabaseClient.V21_INCOME_MIGRATION_ERROR ||
                    err.message == SupabaseClient.V23_MIGRATION_REQUIRED_ERROR ||
                    err.message == SupabaseClient.V24_MIGRATION_REQUIRED_ERROR)
            ) {
                throw err
            }
            if (SupabaseClient.isIncomeAllocationConstraintException(err) ||
                SupabaseClient.isSchemaMissingException(err)
            ) {
                throw com.moneytracker.app.data.remote.SupabaseException(
                    SupabaseClient.V23_MIGRATION_REQUIRED_ERROR
                )
            }
            throw err
        }
        afterMutation()
        return updated
    }

    suspend fun deleteIncome(id: String) {
        supabase.deleteIncome(id, requireUserId())
        afterMutation()
    }

    suspend fun restoreIncome(income: Income): Income {
        val userId = requireUserId()
        val cleanRecId = income.recurringId?.takeIf { it.isNotBlank() }
        val normalizedAlloc = income.budgetAllocation?.trim()?.lowercase(Locale.US)
            ?.takeIf { it in FinanceMath.INCOME_ALLOCATIONS }
            ?: if (cleanRecId != null) FinanceMath.INCOME_ALLOC_BUDGET else FinanceMath.INCOME_ALLOC_EXCLUDE
        val cleanFundId = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SINKING) {
            income.sinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val cleanSplits = if (normalizedAlloc == FinanceMath.INCOME_ALLOC_SPLIT) {
            FinanceMath.normalizeAllocationSplits(income.allocationSplits, income.amount)
        } else {
            null
        }
        val payload = IncomeInsert(
            userId = userId,
            walletId = income.walletId,
            amount = income.amount,
            description = income.description?.trim()?.takeIf { it.isNotEmpty() },
            incomeDate = income.incomeDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
            recurringId = cleanRecId,
            recurringOccurrenceDate = income.recurringOccurrenceDate?.takeIf { it.isNotBlank() },
            budgetAllocation = normalizedAlloc,
            sinkingFundId = cleanFundId,
            allocationSplits = cleanSplits,
            clientRequestId = UUID.randomUUID().toString()
        )
        val restored = supabase.insertIncome(payload, allowLegacyFallback = true)
        afterMutation()
        return restored
    }

    // --- Recurring Transactions ---

    suspend fun getRecurring(): List<RecurringTransaction> = supabase.getRecurring(requireUserId())

    private fun normalizeFrequencyType(frequencyType: String): String {
        return when (frequencyType.trim().lowercase(Locale.US)) {
            "interval" -> "interval"
            "flexible_monthly" -> "flexible_monthly"
            "semi_annual" -> "semi_annual"
            "annual" -> "annual"
            else -> "monthly"
        }
    }

    suspend fun addRecurring(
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
        endDate: String? = null
    ): RecurringTransaction {
        val userId = requireUserId()
        val isIncome = type.equals("income", ignoreCase = true)
        val freq = normalizeFrequencyType(frequencyType)
        val normalizedClass = if (expenseClass.equals("non_essential", ignoreCase = true)) {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        } else {
            FinanceMath.EXPENSE_CLASS_ESSENTIAL
        }

        val resolvedDom = when (freq) {
            "monthly" -> (dayOfMonth ?: 1).coerceIn(1, 31)
            "semi_annual", "annual" -> dayOfMonth?.coerceIn(1, 31)
            else -> null
        }
        val resolvedStart = when (freq) {
            "monthly", "interval", "semi_annual", "annual" -> startDate?.takeIf { it.isNotBlank() }
            else -> null
        }
        val resolvedEnd = endDate?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedInterval = if (freq == "interval") (intervalDays ?: 30).coerceAtLeast(1) else null
        val resolvedEndOfMonth = if (freq in setOf("monthly", "semi_annual", "annual")) endOfMonth else false

        val created = supabase.insertRecurring(
            RecurringInsert(
                userId = userId,
                type = if (isIncome) "income" else "expense",
                amount = amount,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                walletId = walletId,
                categoryId = if (isIncome) null else categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = if (isIncome) null else paymentMethodId?.takeIf { it.isNotBlank() },
                frequencyType = freq,
                dayOfMonth = resolvedDom,
                startDate = resolvedStart,
                endDate = resolvedEnd,
                intervalDays = resolvedInterval,
                isActive = isActive,
                expenseClass = normalizedClass,
                endOfMonth = resolvedEndOfMonth,
                isVariableBill = if (isIncome) false else isVariableBill,
                spilloverWantsPct = spilloverWantsPct.coerceIn(0.0, 100.0)
            )
        )
        bumpVersion()
        return created
    }

    suspend fun updateRecurring(
        id: String,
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
        endDate: String? = null
    ): RecurringTransaction {
        val userId = requireUserId()
        val isIncome = type.equals("income", ignoreCase = true)
        val freq = normalizeFrequencyType(frequencyType)
        val normalizedClass = if (expenseClass.equals("non_essential", ignoreCase = true)) {
            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        } else {
            FinanceMath.EXPENSE_CLASS_ESSENTIAL
        }

        val resolvedDom = when (freq) {
            "monthly" -> (dayOfMonth ?: 1).coerceIn(1, 31)
            "semi_annual", "annual" -> dayOfMonth?.coerceIn(1, 31)
            else -> null
        }
        val resolvedStart = when (freq) {
            "monthly", "interval", "semi_annual", "annual" -> startDate?.takeIf { it.isNotBlank() }
            else -> null
        }
        val resolvedEnd = endDate?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedInterval = if (freq == "interval") (intervalDays ?: 30).coerceAtLeast(1) else null
        val resolvedEndOfMonth = if (freq in setOf("monthly", "semi_annual", "annual")) endOfMonth else false

        val updated = supabase.updateRecurring(
            id = id,
            userId = userId,
            payload = RecurringUpdate(
                type = if (isIncome) "income" else "expense",
                amount = amount,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                walletId = walletId,
                categoryId = if (isIncome) null else categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = if (isIncome) null else paymentMethodId?.takeIf { it.isNotBlank() },
                frequencyType = freq,
                dayOfMonth = resolvedDom,
                startDate = resolvedStart,
                endDate = resolvedEnd,
                intervalDays = resolvedInterval,
                isActive = isActive,
                expenseClass = normalizedClass,
                endOfMonth = resolvedEndOfMonth,
                isVariableBill = if (isIncome) false else isVariableBill,
                spilloverWantsPct = spilloverWantsPct.coerceIn(0.0, 100.0)
            )
        )
        bumpVersion()
        return updated
    }

    suspend fun toggleRecurringActive(id: String, isActive: Boolean): RecurringTransaction {
        val updated = supabase.updateRecurringActive(id, requireUserId(), isActive)
        bumpVersion()
        return updated
    }

    suspend fun deleteRecurring(id: String) {
        supabase.deleteRecurring(id, requireUserId())
        bumpVersion()
    }

    // --- Widget Snapshot Sync ---

    suspend fun refreshWidgetSnapshot(): WidgetSnapshot = coroutineScope {
        val session = sessionStore.getSession()
        if (session == null) {
            val signedOut = WidgetSnapshot(
                isAuthenticated = false,
                isPrivacyMasked = false,
                selectedWalletIndex = 0,
                pendingOfflineCount = offlineQueueStore.pendingCountFlow.value,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            widgetSnapshotStore.saveSnapshot(signedOut)
            updateWidgetsSafely()
            return@coroutineScope signedOut
        }

        val userId = session.user.id
        val walletsDef = async { supabase.getWallets(userId) }
        val expensesDef = async { supabase.getExpenses(userId) }
        val incomeDef = async { supabase.getIncome(userId) }
        val recurringDef = async { runCatching { supabase.getRecurring(userId) }.getOrDefault(emptyList()) }
        val pmDef = async { runCatching { supabase.getPaymentMethods(userId) }.getOrDefault(emptyList()) }
        val settingsDef = async {
            runCatching { fetchBudgetSettingsSafe(userId).first }.getOrDefault(BudgetSettings(userId = userId))
        }
        val fundsDef = async { runCatching { fetchSinkingFundsSafe(userId).first }.getOrDefault(emptyList()) }
        val vbmDef = async { runCatching { fetchVariableBillMonthsSafe(userId).first }.getOrDefault(emptyList()) }
        val transfersDef = async { runCatching { fetchBucketTransfersSafe(userId) }.getOrDefault(emptyList()) }
        val debtsDef = async { runCatching { fetchDebtsSafe(userId).first }.getOrDefault(emptyList()) }

        saveWidgetSnapshotFromData(
            wallets = walletsDef.await(),
            allExpenses = expensesDef.await(),
            allIncome = incomeDef.await(),
            recurring = recurringDef.await(),
            paymentMethods = pmDef.await(),
            budgetSettings = settingsDef.await(),
            sinkingFunds = fundsDef.await(),
            variableBillMonths = vbmDef.await(),
            bucketTransfers = transfersDef.await(),
            debts = debtsDef.await()
        )
    }

    private suspend fun saveWidgetSnapshotFromData(
        wallets: List<Wallet>,
        allExpenses: List<Expense>,
        allIncome: List<Income>,
        recurring: List<RecurringTransaction> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        budgetSettings: BudgetSettings = BudgetSettings(),
        sinkingFunds: List<SinkingFund> = emptyList(),
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        bucketTransfers: List<BucketTransfer> = emptyList(),
        debts: List<Debt> = emptyList()
    ): WidgetSnapshot {
        val session = sessionStore.getSession()

        val primaryWallet = FinanceMath.primaryWallet(wallets)
        val visibleWallets = listOfNotNull(primaryWallet)
        val visibleIds = visibleWallets.map { it.id }.toSet()

        val incByWallet = mutableMapOf<String, Double>()
        allIncome.forEach { inc ->
            if (visibleIds.contains(inc.walletId)) {
                incByWallet[inc.walletId] = (incByWallet[inc.walletId] ?: 0.0) + inc.amount
            }
        }

        val expByWallet = mutableMapOf<String, Double>()
        val today = LocalDate.now()
        val todayYmd = today.format(FinanceMath.ISO_DATE)
        val currentYm = YearMonth.of(today.year, today.monthValue)
        val monthStart = currentYm.atDay(1).format(FinanceMath.ISO_DATE)
        val monthEnd = currentYm.atEndOfMonth().format(FinanceMath.ISO_DATE)

        var thisMonthSpent = 0.0
        allExpenses.forEach { exp ->
            if (visibleIds.contains(exp.walletId)) {
                expByWallet[exp.walletId] = (expByWallet[exp.walletId] ?: 0.0) + exp.amount
                val d = FinanceMath.parseLocalDate(exp.expenseDate)
                if (d != null && d.year == today.year && d.monthValue == today.monthValue) {
                    thisMonthSpent += exp.amount
                }
            }
        }
        val todaySpent = FinanceMath.computeTodaySpent(
            expenses = allExpenses,
            visibleWalletIds = visibleIds,
            today = today
        )

        val monthExpenses = allExpenses.filter {
            val d = it.expenseDate.take(10)
            d >= monthStart && d <= monthEnd
        }
        val monthIncome = allIncome.filter {
            val d = it.incomeDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        val budgetPlan = runCatching {
            FinanceMath.computeBudgetPlan(
                year = today.year,
                month = today.monthValue,
                monthExpenses = monthExpenses,
                monthIncome = monthIncome,
                recurring = recurring,
                budgetSettings = budgetSettings,
                sinkingFunds = sinkingFunds,
                variableBillMonths = variableBillMonths,
                today = today,
                visibleWalletIds = visibleIds,
                allIncome = allIncome,
                allExpenses = allExpenses,
                bucketTransfers = bucketTransfers
            )
        }.getOrNull()

        val nextReminder = runCatching {
            FinanceMath.computeUpcomingBillReminders(
                recurring = recurring,
                paymentMethods = paymentMethods,
                monthExpenses = monthExpenses,
                allExpenses = allExpenses,
                variableBillMonths = variableBillMonths,
                today = today,
                leadDays = 14,
                includeFlexible = false,
                debts = debts
            ).firstOrNull { !billReminderStore.isSnoozedOnDate(it.id, todayYmd) }
        }.getOrNull()

        val nextBillDueLabel = nextReminder?.let { r ->
            when {
                r.daysUntilDue < 0 -> "Overdue (${r.dueDateYmd})"
                r.daysUntilDue == 0 -> "Due today"
                r.daysUntilDue == 1 -> "Due tomorrow"
                else -> "In ${r.daysUntilDue}d"
            }
        }

        val lastExpense = allExpenses
            .filter { visibleIds.contains(it.walletId) }
            .maxWithOrNull(
                compareBy<Expense>(
                    { it.createdAt?.takeIf { s -> s.isNotBlank() } ?: "" },
                    { it.expenseDate.take(10) },
                    { it.id }
                )
            )
        val lastExpenseLabel = lastExpense?.description?.trim()?.takeIf { it.isNotEmpty() }
            ?: lastExpense?.categories?.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: lastExpense?.let { "Expense" }
        val lastExpenseAmount = lastExpense?.amount
        val lastExpenseDate = lastExpense?.expenseDate?.take(10)

        val walletBalances = visibleWallets.map { w ->
            WidgetWalletBalance(
                id = w.id,
                name = w.name,
                color = w.color,
                totalIncome = incByWallet[w.id] ?: 0.0,
                totalExpenses = expByWallet[w.id] ?: 0.0
            )
        }

        val totalInc = walletBalances.sumOf { it.totalIncome }
        val totalExp = walletBalances.sumOf { it.totalExpenses }
        val nowMs = System.currentTimeMillis()

        val snapshot = WidgetSnapshot(
            isAuthenticated = session != null,
            isPrivacyMasked = false,
            selectedWalletIndex = 0,
            wallets = walletBalances,
            totalNetBalance = totalInc - totalExp,
            totalIncome = totalInc,
            totalExpenses = totalExp,
            thisMonthSpent = thisMonthSpent,
            todaySpent = todaySpent,
            lastExpenseLabel = lastExpenseLabel,
            lastExpenseAmount = lastExpenseAmount,
            lastExpenseDate = lastExpenseDate,
            updatedAtEpochMs = nowMs,
            userEmail = session?.user?.email,
            wantsLeftToday = budgetPlan?.todayWantsRemaining,
            wantsLeftMonth = budgetPlan?.wantsLeftMonth,
            nextBillTitle = nextReminder?.title,
            nextBillDueLabel = nextBillDueLabel,
            nextBillAmount = nextReminder?.amount,
            pendingOfflineCount = offlineQueueStore.pendingCountFlow.value,
            lastSyncedEpochMs = nowMs
        )

        widgetSnapshotStore.saveSnapshot(snapshot)
        updateWidgetsSafely()
        return snapshot
    }

    // --- Offline Queue Sync, Bill Reminders & Data Safety Exports ---

    suspend fun syncOfflineQueue(): OfflineSyncOutcome = offlineSyncMutex.withLock {
        val pending = offlineQueueStore.getAll()
        if (pending.isEmpty()) {
            return@withLock OfflineSyncOutcome(syncedCount = 0, remainingCount = 0)
        }
        if (sessionStore.getSession() == null) {
            return@withLock OfflineSyncOutcome(
                syncedCount = 0,
                remainingCount = pending.size,
                requiresAuth = true
            )
        }

        var syncedCount = 0
        var requiresAuth = false
        var hitTransientError = false

        for (item in pending) {
            try {
                when (item.type.lowercase(Locale.US)) {
                    "income" -> {
                        val incPayload = item.incomeInsert
                        if (incPayload != null) {
                            supabase.insertIncome(incPayload)
                        }
                    }
                    else -> {
                        val expPayload = item.expenseInsert
                        if (expPayload != null) {
                            supabase.insertExpenses(listOf(expPayload))
                        }
                    }
                }
                offlineQueueStore.remove(item.clientRequestId)
                syncedCount++
            } catch (err: Throwable) {
                when {
                    SupabaseClient.isUniqueViolationException(err) -> {
                        // Already persisted server-side via client_request_id unique index
                        offlineQueueStore.remove(item.clientRequestId)
                        syncedCount++
                    }
                    err is UnauthorizedException ||
                        (err is com.moneytracker.app.data.remote.SupabaseException && err.statusCode == 401) -> {
                        offlineQueueStore.markAttemptFailed(item.clientRequestId, err.message)
                        requiresAuth = true
                        break
                    }
                    isConnectivityError(err) -> {
                        offlineQueueStore.markAttemptFailed(item.clientRequestId, err.message)
                        hitTransientError = true
                        break
                    }
                    else -> {
                        offlineQueueStore.markAttemptFailed(item.clientRequestId, err.message)
                    }
                }
            }
        }

        if (syncedCount > 0) {
            afterMutation()
        }

        OfflineSyncOutcome(
            syncedCount = syncedCount,
            remainingCount = offlineQueueStore.getAll().size,
            requiresAuth = requiresAuth,
            hitTransientError = hitTransientError
        )
    }

    fun updateBillReminderSettings(settings: BillReminderSettings) {
        billReminderStore.saveSettings(settings)
        runCatching { BillReminderWorker.scheduleOrCancel(appContext, billReminderStore.getSettings()) }
    }

    suspend fun exportTransactionsCsv(
        startDate: String? = null,
        endDate: String? = null
    ): String = coroutineScope {
        val userId = requireUserId()
        val expDef = async { supabase.getExpenses(userId, startDate = startDate, endDate = endDate) }
        val incDef = async { supabase.getIncome(userId, startDate = startDate, endDate = endDate) }
        val catDef = async { supabase.getCategories(userId) }
        val pmDef = async { supabase.getPaymentMethods(userId) }
        val walDef = async { supabase.getWallets(userId) }

        FinanceMath.buildTransactionsCsv(
            expenses = expDef.await(),
            income = incDef.await(),
            categories = catDef.await(),
            paymentMethods = pmDef.await(),
            wallets = walDef.await()
        )
    }

    suspend fun exportFullBackupJson(): String = coroutineScope {
        val userId = requireUserId()
        val walletsDef = async { supabase.getWallets(userId) }
        val categoriesDef = async { supabase.getCategories(userId) }
        val pmDef = async { supabase.getPaymentMethods(userId) }
        val expensesDef = async { supabase.getExpenses(userId) }
        val incomeDef = async { supabase.getIncome(userId) }
        val recurringDef = async { supabase.getRecurring(userId) }
        val settingsDef = async { fetchBudgetSettingsSafe(userId).first }
        val fundsDef = async { fetchSinkingFundsSafe(userId).first }
        val vbmDef = async { fetchVariableBillMonthsSafe(userId).first }
        val transfersDef = async { fetchBucketTransfersSafe(userId) }
        val debtsDef = async { fetchDebtsSafe(userId).first }
        val debtPaymentsDef = async { fetchDebtPaymentsSafe(userId).first }
        val keywordStatsDef = async { fetchCategoryKeywordStatsSafe(userId) }
        val templatesDef = async {
            runCatching { supabase.fetchExpenseTemplates(userId) }.getOrDefault(emptyList())
        }

        FinanceMath.buildFullBackupJson(
            exportedAt = Instant.now().toString(),
            appVersion = BuildConfig.VERSION_NAME,
            wallets = walletsDef.await(),
            categories = categoriesDef.await(),
            paymentMethods = pmDef.await(),
            expenses = expensesDef.await(),
            income = incomeDef.await(),
            recurring = recurringDef.await(),
            budgetSettings = settingsDef.await(),
            sinkingFunds = fundsDef.await(),
            variableBillMonths = vbmDef.await(),
            bucketTransfers = transfersDef.await(),
            debts = debtsDef.await(),
            debtPayments = debtPaymentsDef.await(),
            categoryKeywordStats = keywordStatsDef.await(),
            expenseTemplates = templatesDef.await()
        )
    }

    suspend fun executeBackupRestore(
        rawJson: String,
        mode: String = "merge",
        onProgress: ((table: String, step: Int, total: Int, inserted: Int) -> Unit)? = null
    ): BackupRestoreResult {
        val userId = requireUserId()
        val normalizedMode = if (mode.trim().lowercase(Locale.US) == "replace") "replace" else "merge"

        val existingIdsByTable = if (normalizedMode == "merge") {
            coroutineScope {
                FinanceMath.RESTORE_INSERT_ORDER.map { table ->
                    async { table to supabase.fetchExistingIdsForTable(table, userId) }
                }.awaitAll().toMap()
            }
        } else {
            emptyMap()
        }

        val plan = FinanceMath.planBackupRestore(
            rawJson = rawJson,
            existingIdsByTable = existingIdsByTable,
            mode = normalizedMode,
            userId = userId
        )
        if (!plan.isValid) {
            return BackupRestoreResult(
                ok = false,
                errors = plan.errors
            )
        }

        val errors = mutableListOf<String>()
        val insertedCounts = linkedMapOf<String, Int>()
        val skippedCounts = linkedMapOf<String, Int>()

        if (normalizedMode == "replace") {
            for (table in plan.deleteOrder) {
                try {
                    supabase.deleteAllUserRowsForTable(table, userId)
                } catch (err: Throwable) {
                    errors.add("Failed clearing $table: ${err.message ?: "unknown error"}")
                    return BackupRestoreResult(
                        ok = false,
                        insertedCounts = insertedCounts,
                        skippedCounts = skippedCounts,
                        errors = errors
                    )
                }
            }
        }

        val totalSteps = plan.insertOrder.size
        plan.insertOrder.forEachIndexed { index, table ->
            val tablePlan = plan.tables[table]
            skippedCounts[table] = tablePlan?.skippedCount ?: 0
            val rows = tablePlan?.toInsert.orEmpty()
            var inserted = 0
            if (rows.isNotEmpty()) {
                val conflictTarget = when (table) {
                    "budget_settings" -> "user_id"
                    "category_keyword_stats" -> "user_id,keyword_type,keyword,category_id"
                    else -> "id"
                }
                try {
                    inserted = supabase.upsertRowsBatch(
                        table = table,
                        rows = rows,
                        onConflict = conflictTarget,
                        chunkSize = 100
                    )
                } catch (err: Throwable) {
                    errors.add("Failed restoring $table: ${err.message ?: "unknown error"}")
                }
            }
            insertedCounts[table] = inserted
            onProgress?.invoke(table, index + 1, totalSteps, inserted)
        }

        afterMutation()
        return BackupRestoreResult(
            ok = errors.isEmpty(),
            insertedCounts = insertedCounts,
            skippedCounts = skippedCounts,
            errors = errors
        )
    }

    private suspend fun afterMutation() {
        bumpVersion()
        runCatching { refreshWidgetSnapshot() }
    }

    private suspend fun updateWidgetsSafely() {
        runCatching { WalletGlanceWidget().updateAll(appContext) }
    }
}
