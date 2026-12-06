package com.moneytracker.app.data.repository

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.model.AuthSession
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BucketTransferInsert
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.BudgetSettingsUpsert
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryInsert
import com.moneytracker.app.data.model.DashboardSummary
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.ExpenseUpdate
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.IncomeInsert
import com.moneytracker.app.data.model.IncomeUpdate
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PaymentMethodInsert
import com.moneytracker.app.data.model.RecurringInsert
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.RecurringUpdate
import com.moneytracker.app.data.model.SignUpResult
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundInsert
import com.moneytracker.app.data.model.SinkingFundUpdate
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.VariableBillMonthUpsert
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.model.WidgetSnapshot
import com.moneytracker.app.data.model.WidgetWalletBalance
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.remote.UnauthorizedException
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.widget.WalletGlanceWidget
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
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
    val schemaMigrationRequired: Boolean = false
)

class MoneyRepository(
    private val context: Context,
    val sessionStore: SessionStore,
    val widgetSnapshotStore: WidgetSnapshotStore,
    val supabase: SupabaseClient
) {
    private val appContext = context.applicationContext
    private val autoPostMutex = Mutex()
    private var autoPostedForUserId: String? = null

    private val _dataVersion = MutableStateFlow(0L)
    val dataVersion: StateFlow<Long> = _dataVersion.asStateFlow()

    val sessionFlow: StateFlow<AuthSession?> = sessionStore.sessionFlow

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
        val current = widgetSnapshotStore.readSnapshot()
        widgetSnapshotStore.saveSnapshot(
            WidgetSnapshot(
                isAuthenticated = false,
                isPrivacyMasked = current.isPrivacyMasked,
                selectedWalletIndex = 0,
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

            val postedExpenseRuleIdsThisMonth = monthExpenses
                .mapNotNull { it.recurringId }
                .toMutableSet()
            val postedExpenseDates = monthExpenses
                .mapNotNull { exp -> exp.recurringId?.let { "$it|${exp.expenseDate.take(10)}" } }
                .toMutableSet()
            val postedIncomeRuleIdsThisMonth = monthIncome
                .mapNotNull { it.recurringId }
                .toMutableSet()
            val postedIncomeDates = monthIncome
                .mapNotNull { inc -> inc.recurringId?.let { "$it|${inc.incomeDate.take(10)}" } }
                .toMutableSet()

            for (item in activeRecurring) {
                val freq = item.frequencyType.lowercase(Locale.US)
                if (freq == "flexible_monthly" || item.isVariableBill) {
                    continue
                }

                val isIncome = item.type.equals("income", ignoreCase = true)
                val lastDate = FinanceMath.parseLocalDate(item.lastPostedDate)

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
                        val postDateStr = nextDue.format(FinanceMath.ISO_DATE)
                        val dedupKey = "${item.id}|$postDateStr"
                        val alreadyExists = if (isIncome) {
                            postedIncomeDates.contains(dedupKey)
                        } else {
                            postedExpenseDates.contains(dedupKey)
                        }

                        if (!alreadyExists) {
                            postRecurringInstance(userId, item, postDateStr)
                            if (isIncome) {
                                postedIncomeDates.add(dedupKey)
                            } else {
                                postedExpenseDates.add(dedupKey)
                            }
                            postedCount++
                        }
                        lastPostedStr = postDateStr
                        nextDue = nextDue.plusDays(intervalDays.toLong())
                        safety++
                    }

                    if (lastPostedStr != null) {
                        supabase.updateRecurringLastPosted(item.id, userId, lastPostedStr)
                    }
                } else {
                    val alreadyMarkedThisMonth = lastDate != null &&
                        lastDate.year == today.year &&
                        lastDate.monthValue == today.monthValue
                    if (alreadyMarkedThisMonth) continue

                    if (freq == "semi_annual" || freq == "annual") {
                        val stepMonths = if (freq == "semi_annual") 6 else 12
                        val anchor = FinanceMath.parseLocalDate(item.startDate) ?: continue
                        val monthsDiff = (today.year - anchor.year) * 12 + (today.monthValue - anchor.monthValue)
                        if (monthsDiff < 0 || monthsDiff % stepMonths != 0) continue
                    }

                    val anchorDay = FinanceMath.parseLocalDate(item.startDate)?.dayOfMonth ?: 1
                    val dom = (item.dayOfMonth ?: anchorDay).coerceAtLeast(1)
                    val clampedDay = if (item.endOfMonth) {
                        today.lengthOfMonth()
                    } else {
                        min(dom, today.lengthOfMonth())
                    }
                    val dueDate = LocalDate.of(today.year, today.monthValue, clampedDay)

                    // Clamp day_of_month / end_of_month BEFORE checking dueDate <= today
                    if (dueDate.isAfter(today)) continue

                    val postDateStr = dueDate.format(FinanceMath.ISO_DATE)
                    val alreadyInTable = if (isIncome) {
                        postedIncomeRuleIdsThisMonth.contains(item.id)
                    } else {
                        postedExpenseRuleIdsThisMonth.contains(item.id)
                    }

                    if (alreadyInTable) {
                        supabase.updateRecurringLastPosted(item.id, userId, postDateStr)
                        continue
                    }

                    postRecurringInstance(userId, item, postDateStr)
                    if (isIncome) {
                        postedIncomeRuleIdsThisMonth.add(item.id)
                    } else {
                        postedExpenseRuleIdsThisMonth.add(item.id)
                    }
                    supabase.updateRecurringLastPosted(item.id, userId, postDateStr)
                    postedCount++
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
    ) {
        if (item.type.equals("income", ignoreCase = true)) {
            supabase.insertIncome(
                payload = IncomeInsert(
                    userId = userId,
                    walletId = item.walletId,
                    amount = item.amount,
                    description = item.description?.takeIf { it.isNotBlank() } ?: "Recurring Income",
                    incomeDate = postDateStr,
                    recurringId = item.id,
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
                        expenseClass = FinanceMath.resolveRecurringExpenseClass(item)
                    )
                )
            )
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
                allIncome = allIncome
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
        utilitiesBudget: Double = 0.0
    ): BudgetSettings {
        val userId = requireUserId()
        val normalizedMode = if (emergencyMode.equals("fixed", ignoreCase = true)) "fixed" else "percent"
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
                updatedAt = Instant.now().toString()
            )
        )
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
        isActive: Boolean = true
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
        isActive: Boolean = true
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
        supabase.deleteSinkingFund(id, requireUserId())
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
        }
        runCatching { supabase.updateRecurringLastPosted(rule.id, userId, safeDate) }
        afterMutation()
    }

    // --- Wallets ---

    suspend fun getWallets(): List<Wallet> = supabase.getWallets(requireUserId())

    // --- Categories ---

    suspend fun getCategories(): List<Category> = supabase.getCategories(requireUserId())

    suspend fun addCategory(name: String, icon: String, sortOrder: Int = 0): Category {
        val userId = requireUserId()
        val created = supabase.insertCategory(
            CategoryInsert(
                userId = userId,
                name = name.trim(),
                icon = icon.ifBlank { "tag" },
                sortOrder = sortOrder
            )
        )
        bumpVersion()
        return created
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
        sortOrder: Int = 0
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
                sortOrder = sortOrder
            )
        )
        bumpVersion()
        return created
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
        useEmergencyFund: Boolean = false
    ): List<Expense> {
        val userId = requireUserId()
        val cleanVariableBillId = if (useEmergencyFund) {
            null
        } else {
            variableBillId?.takeIf { it.isNotBlank() }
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
            expenseClass = expenseClass?.takeIf { it.isNotBlank() },
            variableBillId = cleanVariableBillId,
            useEmergencyFund = useEmergencyFund
        )
        val batch = FinanceMath.buildInstallmentBatch(base, installmentMonths)
        val created = supabase.insertExpenses(batch)
        afterMutation()
        return created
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
        useEmergencyFund: Boolean = false
    ): Expense {
        val userId = requireUserId()
        val cleanVariableBillId = if (useEmergencyFund) {
            null
        } else {
            variableBillId?.takeIf { it.isNotBlank() }
        }
        val updated = supabase.updateExpense(
            id = id,
            userId = userId,
            payload = ExpenseUpdate(
                walletId = walletId,
                categoryId = categoryId?.takeIf { it.isNotBlank() },
                paymentMethodId = paymentMethodId?.takeIf { it.isNotBlank() },
                amount = amount,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                expenseDate = expenseDate,
                expenseClass = expenseClass?.takeIf { it.isNotBlank() },
                variableBillId = cleanVariableBillId,
                useEmergencyFund = useEmergencyFund
            )
        )
        afterMutation()
        return updated
    }

    suspend fun deleteExpense(id: String) {
        supabase.deleteExpense(id, requireUserId())
        afterMutation()
    }

    // --- Income ---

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
        val created = try {
            supabase.insertIncome(
                IncomeInsert(
                    userId = userId,
                    walletId = walletId,
                    amount = amount,
                    description = description?.trim()?.takeIf { it.isNotEmpty() },
                    incomeDate = incomeDate.ifBlank { LocalDate.now().format(FinanceMath.ISO_DATE) },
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
        return created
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
        spilloverWantsPct: Double = 50.0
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
            "interval", "semi_annual", "annual" -> startDate?.takeIf { it.isNotBlank() }
            else -> null
        }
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
        spilloverWantsPct: Double = 50.0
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
            "interval", "semi_annual", "annual" -> startDate?.takeIf { it.isNotBlank() }
            else -> null
        }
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
        val existing = widgetSnapshotStore.readSnapshot()
        if (session == null) {
            val signedOut = WidgetSnapshot(
                isAuthenticated = false,
                isPrivacyMasked = existing.isPrivacyMasked,
                selectedWalletIndex = 0,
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

        saveWidgetSnapshotFromData(
            wallets = walletsDef.await(),
            allExpenses = expensesDef.await(),
            allIncome = incomeDef.await()
        )
    }

    private suspend fun saveWidgetSnapshotFromData(
        wallets: List<Wallet>,
        allExpenses: List<Expense>,
        allIncome: List<Income>
    ): WidgetSnapshot {
        val session = sessionStore.getSession()
        val existing = widgetSnapshotStore.readSnapshot()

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

        val snapshot = WidgetSnapshot(
            isAuthenticated = session != null,
            isPrivacyMasked = existing.isPrivacyMasked,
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
            updatedAtEpochMs = System.currentTimeMillis(),
            userEmail = session?.user?.email
        )

        widgetSnapshotStore.saveSnapshot(snapshot)
        updateWidgetsSafely()
        return snapshot
    }

    private suspend fun afterMutation() {
        bumpVersion()
        runCatching { refreshWidgetSnapshot() }
    }

    private suspend fun updateWidgetsSafely() {
        runCatching { WalletGlanceWidget().updateAll(appContext) }
    }
}
