package com.moneytracker.app.domain

import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CreditCardStatement
import com.moneytracker.app.data.model.DashboardSummary
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.InstallmentPlanSummary
import com.moneytracker.app.data.model.MonthCloseoutSummary
import com.moneytracker.app.data.model.PaceSummary
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PriorMonthAutoSweep
import com.moneytracker.app.data.model.RecurringSummary
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.Wallet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object AiFinanceExport {

    private val MONTH_SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    private val ALLOCATION_LABELS: Map<String, String> = mapOf(
        FinanceMath.INCOME_ALLOC_BUDGET to "Monthly Budget",
        FinanceMath.INCOME_ALLOC_WANTS to "Wants",
        FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
        FinanceMath.INCOME_ALLOC_UTILITIES to "Utilities",
        FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency Fund",
        FinanceMath.INCOME_ALLOC_SINKING to "Sinking Fund",
        FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
        FinanceMath.INCOME_ALLOC_EXCLUDE to "Unassigned (Decide Later)",
        FinanceMath.INCOME_ALLOC_SPLIT to "Custom Split"
    )

    private val TARGET_LABELS: Map<String, String> = mapOf(
        "wants" to "Wants",
        "grocery" to "Grocery",
        "utilities" to "Utilities",
        "emergency" to "Emergency Fund",
        "sinking" to "Sinking Fund",
        "next_month" to "Next Month"
    )

    private val BUCKET_LABELS: Map<String, String> = mapOf(
        FinanceMath.BUCKET_EMERGENCY to "Emergency Fund",
        FinanceMath.BUCKET_GROCERY to "Grocery Budget",
        FinanceMath.BUCKET_UTILITIES to "Utilities Budget",
        FinanceMath.BUCKET_WANTS to "Wants",
        FinanceMath.BUCKET_SINKING to "Sinking Fund",
        FinanceMath.BUCKET_MONTHLY_EF_PLAN to "Monthly EF Plan"
    )

    private val STATEMENT_STATUS_LABELS: Map<String, String> = mapOf(
        "paid" to "Paid",
        "overdue" to "Overdue",
        "statement_closed" to "Statement Closed (Unpaid)",
        "open_cycle" to "Open Cycle",
        "unconfigured" to "Unconfigured"
    )

    private data class TrendPointExport(
        val label: String,
        val ymKey: String,
        val total: Double
    )

    private data class MonthlyHistoryRow(
        val ym: String,
        val income: Double,
        val expenses: Double,
        val net: Double,
        val savingsRate: String,
        val incomeCount: Int,
        val expenseCount: Int,
        val topCategory: String
    )

    private data class CategoryBreakdownRow(
        val categoryName: String,
        val amount: Double,
        val count: Int,
        val avgPerTx: Double,
        val prior3MoAvg: Double,
        val buckets: List<String>
    )

    private data class PaymentMethodBreakdownRow(
        val label: String,
        val type: String,
        val monthAmount: Double,
        val monthCount: Int,
        val allTimeAmount: Double,
        val allTimeCount: Int
    )

    private data class RecurringDetailRow(
        val id: String,
        val name: String,
        val type: String,
        val isActive: Boolean,
        val classification: String,
        val categoryName: String,
        val paymentMethodName: String,
        val walletName: String,
        val schedule: String,
        val rawAmount: Double,
        val monthlyEquivalent: Double,
        val annualized: Double,
        val isVariableBill: Boolean,
        val billTypeLabel: String,
        val monthStatus: String,
        val lastPostedDate: String,
        val nextDueDate: String
    )

    fun buildMarkdownReport(
        periodLabel: String,
        generatedDate: String,
        plan: BudgetPlanSummary?,
        budgetSettings: BudgetSettings?,
        cashOnHand: CashOnHandSummary?,
        recurring: List<RecurringTransaction> = emptyList(),
        sinkingFunds: List<SinkingFund> = emptyList(),
        monthExpenses: List<Expense> = emptyList(),
        monthIncome: List<Income> = emptyList(),
        categories: List<Category> = emptyList(),
        year: Int? = null,
        month: Int? = null,
        prevPlan: BudgetPlanSummary? = null,
        dashboardSummary: DashboardSummary? = null,
        todaySpent: Double? = null,
        paceSummary: PaceSummary? = null,
        recurringSummary: RecurringSummary? = null,
        wallets: List<Wallet> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        allExpenses: List<Expense>? = null,
        allIncome: List<Income>? = null,
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        bucketTransfers: List<BucketTransfer> = emptyList(),
        creditCardStatements: List<CreditCardStatement>? = null,
        installmentPlans: InstallmentPlanSummary? = null,
        monthCloseout: MonthCloseoutSummary? = null,
        upcomingReminders: List<UpcomingBillReminder>? = null,
        includeAllTimeHistory: Boolean = true
    ): String {
        val safePeriodLabel = periodLabel.trim().ifEmpty { "Selected Period" }
        val safeGeneratedDate = generatedDate.trim().ifEmpty { LocalDate.now().toString() }
        val parsedGen = FinanceMath.parseLocalDate(safeGeneratedDate) ?: LocalDate.now()

        val effectiveYear = year ?: plan?.year ?: parsedGen.year
        val effectiveMonth = (month ?: plan?.month ?: parsedGen.monthValue).coerceIn(1, 12)
        val ymObj = YearMonth.of(effectiveYear, effectiveMonth)
        val monthStartYmd = ymObj.atDay(1).format(FinanceMath.ISO_DATE)
        val monthEndYmd = ymObj.atEndOfMonth().format(FinanceMath.ISO_DATE)

        val settings = budgetSettings ?: plan?.budgetSettings ?: BudgetSettings()
        val safeCash = cashOnHand ?: CashOnHandSummary()
        val thisMonthCash = safeCash.thisMonth
        val allTimeCash = safeCash.allTime

        val effectiveAllExpenses = allExpenses ?: monthExpenses
        val effectiveAllIncome = allIncome ?: monthIncome
        val effectiveBucketTransfers = if (bucketTransfers.isNotEmpty()) {
            bucketTransfers
        } else {
            plan?.monthBucketTransfers.orEmpty()
        }

        val categoryMap = categories.associate { it.id to it.name }
        val walletMap = buildMap {
            wallets.forEach { put(it.id, it.name) }
            dashboardSummary?.walletsData?.forEach { wd ->
                if (!containsKey(wd.wallet.id)) put(wd.wallet.id, wd.wallet.name)
            }
        }
        val paymentMethodMap = paymentMethods.associateBy { it.id }
        val sinkingFundMap = sinkingFunds.associateBy { it.id }

        val activeRecurring = recurring.filter { it.isActive }
        val pausedRecurring = recurring.filter { !it.isActive }
        val ruleById = recurring.associateBy { it.id }
        val activeVariableBills = activeRecurring.filter {
            it.type.equals("expense", ignoreCase = true) && it.isVariableBill
        }

        val baseGroceryCap = max(0.0, plan?.groceryBudget ?: settings.groceryBudget)
        val baseUtilitiesCap = max(0.0, plan?.utilitiesBudget ?: settings.utilitiesBudget)
        val extraUtilitiesIncome = plan?.extraUtilitiesIncome ?: 0.0
        val monthUtilitiesTransferNet = plan?.monthUtilitiesTransferNet ?: 0.0
        val utilitiesBudgetActive = plan?.utilitiesBudgetActive
            ?: (baseUtilitiesCap > 0.0 || extraUtilitiesIncome > 0.0 || monthUtilitiesTransferNet > 0.0)

        val effectiveInstallments = installmentPlans
            ?: FinanceMath.computeInstallmentPlans(effectiveAllExpenses, parsedGen)

        val effectiveCloseout = monthCloseout ?: plan?.let {
            FinanceMath.computeMonthCloseoutSummary(
                plan = it,
                prevPlan = prevPlan,
                bucketTransfers = effectiveBucketTransfers,
                today = parsedGen
            )
        }

        val effectiveCardStatements = creditCardStatements ?: paymentMethods
            .filter { it.type.equals("credit", ignoreCase = true) && it.statementCutoffDay != null }
            .flatMap { card ->
                FinanceMath.listCreditCardStatements(
                    card = card,
                    anchorYear = effectiveYear,
                    anchorMonth = effectiveMonth,
                    expenses = effectiveAllExpenses,
                    today = parsedGen,
                    monthsBack = 2,
                    monthsForward = 1
                )
            }

        val effectiveReminders = upcomingReminders ?: FinanceMath.computeUpcomingBillReminders(
            recurring = recurring,
            paymentMethods = paymentMethods,
            monthExpenses = monthExpenses,
            allExpenses = effectiveAllExpenses,
            variableBillMonths = variableBillMonths,
            today = parsedGen,
            leadDays = 14,
            includeFlexible = true
        )

        val monthProjection = FinanceMath.projectCalendarMonth(
            recurring = recurring,
            year = effectiveYear,
            month = effectiveMonth,
            postedExpenses = monthExpenses,
            postedIncome = monthIncome
        )

        val resolvedTodaySpent = todaySpent ?: FinanceMath.computeTodaySpent(
            expenses = effectiveAllExpenses,
            today = parsedGen
        )

        // 6-Month Spending Trend
        val trendWindows = (5 downTo 0).map { offset ->
            val targetYm = ymObj.minusMonths(offset.toLong())
            val label = targetYm.atDay(1).format(MONTH_SHORT_FMT)
            val ymKey = String.format(Locale.US, "%04d-%02d", targetYm.year, targetYm.monthValue)
            label to ymKey
        }
        val trendSeries: List<TrendPointExport> = if (effectiveAllExpenses.isNotEmpty()) {
            trendWindows.map { (label, ymKey) ->
                val sumCents = effectiveAllExpenses.sumOf { exp ->
                    if (exp.expenseDate.take(7) == ymKey) FinanceMath.toCents(exp.amount) else 0L
                }
                TrendPointExport(label = label, ymKey = ymKey, total = FinanceMath.fromCents(sumCents))
            }
        } else if (dashboardSummary != null && dashboardSummary.trendData.isNotEmpty()) {
            dashboardSummary.trendData.mapIndexed { idx, pt ->
                TrendPointExport(
                    label = pt.label,
                    ymKey = trendWindows.getOrNull(idx)?.second.orEmpty(),
                    total = pt.total
                )
            }
        } else {
            trendWindows.map { (label, ymKey) -> TrendPointExport(label = label, ymKey = ymKey, total = 0.0) }
        }

        val trendLatest = paceSummary?.latest ?: trendSeries.lastOrNull()?.total ?: 0.0
        val trendPrev = paceSummary?.previous ?: if (trendSeries.size >= 2) trendSeries[trendSeries.size - 2].total else 0.0
        val paceDeltaText = paceSummary?.deltaText ?: run {
            if (trendPrev > 0.0) {
                val pct = (((trendLatest - trendPrev) / trendPrev) * 100.0).roundToInt()
                if (pct > 0) "+$pct%" else "$pct%"
            } else if (trendLatest > 0.0) {
                "Active"
            } else {
                "Steady"
            }
        }

        // Prior 3-Month Category Averages across ALL categories
        val avgStartYmd = ymObj.minusMonths(3).atDay(1).format(FinanceMath.ISO_DATE)
        val avgEndExclusiveYmd = monthStartYmd
        val priorAvgCentsMap = linkedMapOf<String, Long>()
        for (exp in effectiveAllExpenses) {
            val d = exp.expenseDate.take(10)
            if (d.length == 10 && d >= avgStartYmd && d < avgEndExclusiveYmd) {
                val catName = resolveCategoryName(exp, categoryMap)
                priorAvgCentsMap[catName] = (priorAvgCentsMap[catName] ?: 0L) + FinanceMath.toCents(exp.amount)
            }
        }
        val prior3MoCategoryAvgMap = linkedMapOf<String, Double>()
        if (priorAvgCentsMap.isNotEmpty()) {
            for ((catName, sumCents) in priorAvgCentsMap) {
                prior3MoCategoryAvgMap[catName] = FinanceMath.fromCents((sumCents / 3.0).roundToLong())
            }
        } else if (dashboardSummary != null) {
            for (avg in dashboardSummary.averages) {
                val prevCents = FinanceMath.toCents(prior3MoCategoryAvgMap[avg.categoryName] ?: 0.0)
                prior3MoCategoryAvgMap[avg.categoryName] = FinanceMath.fromCents(prevCents + FinanceMath.toCents(avg.amount))
            }
        }

        // Multi-month history
        class MutableMonthBucket(val ym: String) {
            var incomeCents: Long = 0L
            var expenseCents: Long = 0L
            var incomeCount: Int = 0
            var expenseCount: Int = 0
            val catCents = linkedMapOf<String, Long>()
        }

        val historyMap = linkedMapOf<String, MutableMonthBucket>()
        val ymRegex = Regex("""^\d{4}-\d{2}$""")
        for (inc in effectiveAllIncome) {
            val ymKey = inc.incomeDate.take(7)
            if (!ymRegex.matches(ymKey)) continue
            val bucket = historyMap.getOrPut(ymKey) { MutableMonthBucket(ymKey) }
            bucket.incomeCents += FinanceMath.toCents(inc.amount)
            bucket.incomeCount += 1
        }
        for (exp in effectiveAllExpenses) {
            val ymKey = exp.expenseDate.take(7)
            if (!ymRegex.matches(ymKey)) continue
            val bucket = historyMap.getOrPut(ymKey) { MutableMonthBucket(ymKey) }
            val cents = FinanceMath.toCents(exp.amount)
            bucket.expenseCents += cents
            bucket.expenseCount += 1
            val catName = resolveCategoryName(exp, categoryMap)
            bucket.catCents[catName] = (bucket.catCents[catName] ?: 0L) + cents
        }
        val monthlyHistory = historyMap.values
            .sortedBy { it.ym }
            .map { m ->
                var topCat = "—"
                var topCatCents = -1L
                for ((catName, cCents) in m.catCents) {
                    if (cCents > topCatCents) {
                        topCatCents = cCents
                        topCat = catName
                    }
                }
                val netCents = m.incomeCents - m.expenseCents
                val savingsRate = if (m.incomeCents > 0L) {
                    "${String.format(Locale.US, "%.1f", (netCents.toDouble() / m.incomeCents.toDouble()) * 100.0)}%"
                } else {
                    "N/A"
                }
                MonthlyHistoryRow(
                    ym = m.ym,
                    income = FinanceMath.fromCents(m.incomeCents),
                    expenses = FinanceMath.fromCents(m.expenseCents),
                    net = FinanceMath.fromCents(netCents),
                    savingsRate = savingsRate,
                    incomeCount = m.incomeCount,
                    expenseCount = m.expenseCount,
                    topCategory = if (topCatCents > 0L) "$topCat (${formatPhp(FinanceMath.fromCents(topCatCents))})" else "—"
                )
            }

        // Category breakdown (selected month)
        class CatAgg(val categoryName: String) {
            var cents: Long = 0L
            var count: Int = 0
            val buckets: LinkedHashSet<String> = linkedSetOf()
        }
        val catTotalsMap = linkedMapOf<String, CatAgg>()
        var totalMonthExpenseCents = 0L
        for (exp in monthExpenses) {
            val cents = FinanceMath.toCents(exp.amount)
            totalMonthExpenseCents += cents
            val catName = resolveCategoryName(exp, categoryMap)
            val bucket = resolveExpenseBucket(exp, catName, activeVariableBills, ruleById, utilitiesBudgetActive)
            val agg = catTotalsMap.getOrPut(catName) { CatAgg(catName) }
            agg.cents += cents
            agg.count += 1
            agg.buckets += bucket
        }
        val totalMonthExpense = FinanceMath.fromCents(totalMonthExpenseCents)
        val categoryBreakdown = catTotalsMap.values
            .sortedWith(compareByDescending<CatAgg> { it.cents }.thenBy { it.categoryName })
            .map { row ->
                val avgCents = if (row.count > 0) (row.cents.toDouble() / row.count.toDouble()).roundToLong() else 0L
                CategoryBreakdownRow(
                    categoryName = row.categoryName,
                    amount = FinanceMath.fromCents(row.cents),
                    count = row.count,
                    avgPerTx = FinanceMath.fromCents(avgCents),
                    prior3MoAvg = prior3MoCategoryAvgMap[row.categoryName] ?: 0.0,
                    buckets = row.buckets.toList()
                )
            }

        // Payment Method spending breakdown
        class PmAgg(val label: String, val type: String) {
            var monthCents: Long = 0L
            var monthCount: Int = 0
            var allTimeCents: Long = 0L
            var allTimeCount: Int = 0
        }
        val pmTotalsMap = linkedMapOf<String, PmAgg>()
        for (exp in monthExpenses) {
            val label = resolvePaymentMethodName(exp, paymentMethodMap)
            val type = resolvePaymentMethodType(exp, paymentMethodMap)
            val agg = pmTotalsMap.getOrPut("$label|$type") { PmAgg(label, type) }
            agg.monthCents += FinanceMath.toCents(exp.amount)
            agg.monthCount += 1
        }
        for (exp in effectiveAllExpenses) {
            val label = resolvePaymentMethodName(exp, paymentMethodMap)
            val type = resolvePaymentMethodType(exp, paymentMethodMap)
            val agg = pmTotalsMap.getOrPut("$label|$type") { PmAgg(label, type) }
            agg.allTimeCents += FinanceMath.toCents(exp.amount)
            agg.allTimeCount += 1
        }
        val paymentMethodBreakdown = pmTotalsMap.values
            .sortedWith(
                compareByDescending<PmAgg> { it.monthCents }
                    .thenByDescending { it.allTimeCents }
                    .thenBy { it.label }
            )
            .map {
                PaymentMethodBreakdownRow(
                    label = it.label,
                    type = it.type,
                    monthAmount = FinanceMath.fromCents(it.monthCents),
                    monthCount = it.monthCount,
                    allTimeAmount = FinanceMath.fromCents(it.allTimeCents),
                    allTimeCount = it.allTimeCount
                )
            }

        // Recurring details & summary
        val vbStatusByRuleId = plan?.variableBills.orEmpty().associateBy { it.rule.id }
        val flexStatusByRuleId = linkedMapOf<String, Boolean>()
        val flexPostedByRuleId = linkedMapOf<String, Double>()
        monthProjection.flexibleItems.forEach { fl ->
            flexStatusByRuleId[fl.rule.id] = fl.isSettledThisMonth
            flexPostedByRuleId[fl.rule.id] = fl.postedThisMonth
        }
        plan?.flexiblePendingItems.orEmpty().forEach { fl ->
            if (!flexStatusByRuleId.containsKey(fl.rule.id)) {
                flexStatusByRuleId[fl.rule.id] = fl.isSettledThisMonth
                flexPostedByRuleId[fl.rule.id] = fl.postedThisMonth
            }
        }

        var recMonthlyIncomeCents = 0L
        var recEssentialMonthlyCents = 0L
        var recWantsMonthlyCents = 0L
        var nextUpcomingName: String? = null
        var nextUpcomingType = ""
        var nextUpcomingDue: LocalDate? = null
        var nextUpcomingAmt = 0.0

        val recurringDetails = recurring.map { rule ->
            val isIncome = rule.type.equals("income", ignoreCase = true)
            val expClass = if (isIncome) "income" else FinanceMath.resolveRecurringExpenseClass(rule)
            val monthlyEq = normalizeRecurringToMonthly(rule)
            val monthlyCents = FinanceMath.toCents(monthlyEq)
            val annualized = FinanceMath.fromCents(monthlyCents * 12L)
            val nextDue = if (rule.isActive) FinanceMath.computeNextRecurringDate(rule, parsedGen) else null
            val catName = rule.categories?.name
                ?: rule.categoryId?.let { categoryMap[it] }
                ?: if (isIncome) "Income" else "Uncategorized"
            val pmName = if (isIncome) "—" else resolvePaymentMethodName(rule, paymentMethodMap)
            val wName = rule.wallets?.name ?: walletMap[rule.walletId] ?: "Primary Wallet"
            val name = rule.description?.takeIf { it.isNotBlank() }
                ?: if (isIncome) "Recurring Income" else if (catName != "Uncategorized") catName else "Recurring Expense"
            val wantsPct = rule.spilloverWantsPct

            if (rule.isActive) {
                if (isIncome) {
                    recMonthlyIncomeCents += monthlyCents
                } else if (expClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                    recEssentialMonthlyCents += monthlyCents
                } else {
                    recWantsMonthlyCents += monthlyCents
                }
                if (nextDue != null && (nextUpcomingDue == null || nextDue.isBefore(nextUpcomingDue))) {
                    nextUpcomingDue = nextDue
                    nextUpcomingName = name
                    nextUpcomingType = if (isIncome) "Income" else "Expense"
                    nextUpcomingAmt = rule.amount
                }
            }

            val freqLower = rule.frequencyType.lowercase(Locale.US)
            val monthStatus = if (!rule.isActive) {
                "Paused"
            } else if (!isIncome && rule.isVariableBill) {
                val vb = vbStatusByRuleId[rule.id]
                if (vb != null) {
                    val statusTag = if (vb.isSettled) "Settled" else "Open"
                    val tail = if (vb.overage > 0.0) {
                        "Overage ${formatPhp(vb.overage)}"
                    } else {
                        "Leftover ${formatPhp(vb.leftover)}"
                    }
                    "$statusTag · Actual ${formatPhp(vb.actual)} · $tail"
                } else {
                    "Variable Bill (Not due this month)"
                }
            } else if (freqLower == "flexible_monthly") {
                if (flexStatusByRuleId[rule.id] == true) {
                    "Logged (${formatPhp(flexPostedByRuleId[rule.id] ?: 0.0)})"
                } else {
                    "Pending (Flexible)"
                }
            } else if (isIncome) {
                val postedMatches = monthIncome.filter { FinanceMath.matchesRecurringIncomeRow(it, rule) }
                val unpostedCount = monthProjection.projectedIncome.count { it.recurringId == rule.id }
                when {
                    postedMatches.isNotEmpty() && unpostedCount == 0 -> {
                        val sumAmt = FinanceMath.fromCents(postedMatches.sumOf { FinanceMath.toCents(it.amount) })
                        "Posted ${formatPhp(sumAmt)} (${postedMatches.size})"
                    }
                    unpostedCount > 0 -> {
                        if (postedMatches.isNotEmpty()) {
                            "Partial (${postedMatches.size} posted, $unpostedCount remaining)"
                        } else {
                            "Unposted ($unpostedCount due)"
                        }
                    }
                    else -> "Not due this month"
                }
            } else {
                val postedMatches = monthExpenses.filter {
                    !it.useEmergencyFund && FinanceMath.matchesRecurringExpenseRow(it, rule)
                }
                val unpostedCount = monthProjection.projectedExpenses.count { it.recurringId == rule.id }
                when {
                    postedMatches.isNotEmpty() && unpostedCount == 0 -> {
                        val sumAmt = FinanceMath.fromCents(postedMatches.sumOf { FinanceMath.toCents(it.amount) })
                        "Posted ${formatPhp(sumAmt)} (${postedMatches.size})"
                    }
                    unpostedCount > 0 -> {
                        if (postedMatches.isNotEmpty()) {
                            "Partial (${postedMatches.size} posted, $unpostedCount remaining)"
                        } else {
                            "Unposted ($unpostedCount due)"
                        }
                    }
                    else -> "Not due this month"
                }
            }

            RecurringDetailRow(
                id = rule.id,
                name = name,
                type = if (isIncome) "Income" else "Expense",
                isActive = rule.isActive,
                classification = when {
                    isIncome -> "Income"
                    expClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL -> "Essential"
                    else -> "Wants / Non-Essential"
                },
                categoryName = catName,
                paymentMethodName = pmName,
                walletName = wName,
                schedule = formatFrequency(rule),
                rawAmount = rule.amount,
                monthlyEquivalent = FinanceMath.fromCents(monthlyCents),
                annualized = annualized,
                isVariableBill = rule.isVariableBill,
                billTypeLabel = when {
                    isIncome -> "Income"
                    rule.isVariableBill -> "Variable Cap (${formatCleanNumber(wantsPct)}/${formatCleanNumber(max(0.0, 100.0 - wantsPct))})"
                    else -> "Fixed"
                },
                monthStatus = monthStatus,
                lastPostedDate = rule.lastPostedDate?.take(10)?.ifBlank { "Never" } ?: "Never",
                nextDueDate = nextDue?.format(FinanceMath.ISO_DATE) ?: "—"
            )
        }

        val activeRecurringExpenses = recurringDetails
            .filter { it.isActive && it.type == "Expense" }
            .sortedWith(
                compareBy<RecurringDetailRow> { if (it.classification == "Essential") 0 else 1 }
                    .thenByDescending { FinanceMath.toCents(it.monthlyEquivalent) }
            )
        val activeRecurringIncome = recurringDetails
            .filter { it.isActive && it.type == "Income" }
            .sortedByDescending { FinanceMath.toCents(it.monthlyEquivalent) }
        val pausedRecurringRules = recurringDetails.filter { !it.isActive }

        val recMonthlyIncome = recurringSummary?.monthlyIncome ?: FinanceMath.fromCents(recMonthlyIncomeCents)
        val recEssentialMonthly = FinanceMath.fromCents(recEssentialMonthlyCents)
        val recWantsMonthly = FinanceMath.fromCents(recWantsMonthlyCents)
        val recTotalExpenseMonthly = FinanceMath.fromCents(recEssentialMonthlyCents + recWantsMonthlyCents)
        val recNetMonthly = FinanceMath.fromCents(recMonthlyIncomeCents - (recEssentialMonthlyCents + recWantsMonthlyCents))

        // Historical items (outside selected month, deduplicated)
        val monthExpenseIds = monthExpenses.mapTo(mutableSetOf()) { it.id }
        val monthIncomeIds = monthIncome.mapTo(mutableSetOf()) { it.id }
        val historicalExpenses = effectiveAllExpenses.filter { exp ->
            if (monthExpenseIds.contains(exp.id)) return@filter false
            val d = exp.expenseDate.take(10)
            d < monthStartYmd || d > monthEndYmd
        }
        val historicalIncome = effectiveAllIncome.filter { inc ->
            if (monthIncomeIds.contains(inc.id)) return@filter false
            val d = inc.incomeDate.take(10)
            d < monthStartYmd || d > monthEndYmd
        }
        val historicalTransfers = effectiveBucketTransfers.filter { t ->
            val d = t.transferDate.take(10)
            d.isBlank() || d < monthStartYmd || d > monthEndYmd
        }
        val historicalEfDrawdowns = historicalExpenses.filter { it.useEmergencyFund }

        val lines = mutableListOf<String>()

        // Header & Configuration
        lines += "# Wallet Watch — Complete AI Financial Report ($safePeriodLabel)"
        lines += ""
        lines += "- **Generated Date:** $safeGeneratedDate"
        lines += "- **Reporting Period:** $safePeriodLabel ($monthStartYmd to $monthEndYmd)"
        lines += "- **Currency:** PHP (₱)"
        lines += "- **Ledger Start Floor:** ${FinanceMath.LEDGER_START_DATE}"
        lines += "- **Data Coverage:** ${if (includeAllTimeHistory) "Selected Month + Complete All-Time History" else "Selected Month Only"}"

        val efMode = settings.emergencyMode.trim().lowercase(Locale.US)
        val efValue = max(0.0, settings.emergencyValue)
        val efModeDesc = if (efMode == "fixed") {
            "Fixed ${formatPhp(efValue)} / month"
        } else {
            "${formatCleanNumber(efValue)}% of Left to Allocate"
        }
        val defaultSpilloverWants = max(0.0, settings.defaultSpilloverWantsPct)
        val efStarting = settings.emergencyCurrentBalance
        val efTarget = max(0.0, settings.emergencyTarget)

        lines += "- **Emergency Fund Rule:** $efModeDesc"
        lines += "- **Base Grocery Budget Cap:** ${formatPhp(baseGroceryCap)}"
        if (utilitiesBudgetActive || baseUtilitiesCap > 0.0) {
            lines += "- **Base Utilities Budget Cap:** ${formatPhp(baseUtilitiesCap)}${if (utilitiesBudgetActive) "" else " (Inactive)"}"
        }
        lines += "- **Default Spillover / Auto-Sweep Split:** ${formatCleanNumber(defaultSpilloverWants)}% Wants / ${formatCleanNumber(max(0.0, 100.0 - defaultSpilloverWants))}% Emergency Fund"
        lines += "- **Emergency Fund Starting Balance:** ${formatPhp(efStarting)}"
        lines += "- **Emergency Fund Target:** ${if (efTarget > 0.0) formatPhp(efTarget) else "Not set"}"
        if (wallets.isNotEmpty()) {
            lines += "- **Wallets (${wallets.size}):** ${wallets.joinToString(", ") { it.name }}"
        }
        if (categories.isNotEmpty()) {
            lines += "- **Categories (${categories.size}):** ${categories.joinToString(", ") { it.name }}"
        }
        if (paymentMethods.isNotEmpty()) {
            val ccCount = paymentMethods.count { it.type.equals("credit", ignoreCase = true) }
            val debitCount = paymentMethods.count { it.type.equals("debit", ignoreCase = true) }
            val cashCount = paymentMethods.size - ccCount - debitCount
            lines += "- **Payment Methods (${paymentMethods.size}):** $ccCount Credit, $debitCount Debit, $cashCount Cash/E-Wallet"
        }
        lines += ""

        // 1. Dashboard Overview & KPIs
        lines += "## 1. Dashboard Overview & Key Performance Indicators"
        lines += ""

        val periodPostedIncome = if (thisMonthCash.postedInflow != 0.0 || thisMonthCash.inflow != 0.0) {
            thisMonthCash.postedInflow
        } else {
            dashboardSummary?.periodIncome ?: FinanceMath.fromCents(monthIncome.sumOf { FinanceMath.toCents(it.amount) })
        }
        val periodScheduledIncome = thisMonthCash.unpostedRecurringInflow
        val periodTotalIncome = if (thisMonthCash.inflow != 0.0) {
            thisMonthCash.inflow
        } else {
            FinanceMath.fromCents(FinanceMath.toCents(periodPostedIncome) + FinanceMath.toCents(periodScheduledIncome))
        }
        val periodPostedExpenses = if (thisMonthCash.postedOutflow != 0.0 || thisMonthCash.outflow != 0.0) {
            thisMonthCash.postedOutflow
        } else {
            dashboardSummary?.periodExpenses ?: totalMonthExpense
        }
        val periodNet = FinanceMath.fromCents(FinanceMath.toCents(periodTotalIncome) - FinanceMath.toCents(periodPostedExpenses))
        val periodNetPct = if (periodTotalIncome > 0.0) {
            "${String.format(Locale.US, "%.1f", (periodNet / periodTotalIncome) * 100.0)}% net rate"
        } else {
            "—"
        }

        val allTimeTotalIncome = dashboardSummary?.allTotalIncome ?: allTimeCash.postedInflow
        val allTimeTotalExpenses = dashboardSummary?.allTotalExpenses ?: allTimeCash.postedOutflow
        val allTimeNetBalance = dashboardSummary?.netBalance ?: FinanceMath.fromCents(
            FinanceMath.toCents(allTimeTotalIncome) - FinanceMath.toCents(allTimeTotalExpenses)
        )

        val unpaidStatements = effectiveCardStatements.filter {
            it.hasBillingCycle && !it.isPaid && it.totalAmount > 0.0
        }
        val unpaidStatementsTotal = FinanceMath.fromCents(
            unpaidStatements.sumOf { FinanceMath.toCents(it.totalAmount) }
        )

        val nextRuleDesc = if (nextUpcomingName != null && nextUpcomingDue != null) {
            "Next due: $nextUpcomingName (${nextUpcomingDue!!.format(FinanceMath.ISO_DATE)}, ${formatPhp(nextUpcomingAmt)})"
        } else {
            "No upcoming schedules"
        }

        lines += buildMarkdownTable(
            headers = listOf("Dashboard KPI", "Value", "Context / Details"),
            rows = listOf(
                listOf(
                    "Period Income (Total)",
                    formatPhp(periodTotalIncome),
                    "Posted ${formatPhp(periodPostedIncome)} · Scheduled Recurring ${formatPhp(periodScheduledIncome)}"
                ),
                listOf(
                    "Period Spent (Posted)",
                    formatPhp(periodPostedExpenses),
                    if (periodTotalIncome > 0.0) {
                        "${formatPct(periodPostedExpenses, periodTotalIncome)} of Period Income"
                    } else {
                        "${monthExpenses.size} expense transactions"
                    }
                ),
                listOf("Period Net Cash Flow", formatSignedPhp(periodNet), periodNetPct),
                listOf("Today's Spending", formatPhp(resolvedTodaySpent), "On $safeGeneratedDate"),
                listOf(
                    "All-Time Cumulative Net",
                    formatPhp(allTimeNetBalance),
                    "Inflow ${formatPhp(allTimeTotalIncome)} - Outflow ${formatPhp(allTimeTotalExpenses)}"
                ),
                listOf(
                    "Spending Pace (Latest vs Prior Mo)",
                    paceDeltaText,
                    "Latest ${formatPhp(trendLatest)} vs Prior ${formatPhp(trendPrev)}"
                ),
                listOf(
                    "Monthly Recurring Expenses Baseline",
                    "${formatPhp(recTotalExpenseMonthly)}/mo",
                    "Essential ${formatPhp(recEssentialMonthly)} · Wants ${formatPhp(recWantsMonthly)} (${formatPhp(FinanceMath.fromCents(FinanceMath.toCents(recTotalExpenseMonthly) * 12L))}/yr)"
                ),
                listOf("Monthly Recurring Income Baseline", "${formatPhp(recMonthlyIncome)}/mo", nextRuleDesc),
                listOf(
                    "Active Installments Commitment",
                    "${formatPhp(effectiveInstallments.totalMonthlyCommitment)}/mo",
                    "${effectiveInstallments.activeCount} active plan(s) · Remaining ${formatPhp(effectiveInstallments.totalRemainingBalance)}"
                ),
                listOf(
                    "Open / Unpaid Credit Card Statements",
                    formatPhp(unpaidStatementsTotal),
                    "${unpaidStatements.size} statement(s) with balance"
                )
            )
        )
        lines += ""

        val walletRows = if (dashboardSummary != null && dashboardSummary.walletsData.isNotEmpty()) {
            dashboardSummary.walletsData.map { wd ->
                listOf(
                    wd.wallet.name,
                    formatPhp(wd.periodIncome),
                    formatPhp(wd.periodExpenses),
                    formatSignedPhp(wd.periodNet),
                    formatPhp(wd.totalIncome),
                    formatPhp(wd.totalExpenses),
                    formatPhp(wd.balance)
                )
            }
        } else {
            wallets.map { w ->
                val pInc = FinanceMath.fromCents(monthIncome.filter { it.walletId == w.id }.sumOf { FinanceMath.toCents(it.amount) })
                val pExp = FinanceMath.fromCents(monthExpenses.filter { it.walletId == w.id }.sumOf { FinanceMath.toCents(it.amount) })
                val aInc = FinanceMath.fromCents(effectiveAllIncome.filter { it.walletId == w.id }.sumOf { FinanceMath.toCents(it.amount) })
                val aExp = FinanceMath.fromCents(effectiveAllExpenses.filter { it.walletId == w.id }.sumOf { FinanceMath.toCents(it.amount) })
                listOf(
                    w.name,
                    formatPhp(pInc),
                    formatPhp(pExp),
                    formatSignedPhp(pInc - pExp),
                    formatPhp(aInc),
                    formatPhp(aExp),
                    formatPhp(aInc - aExp)
                )
            }
        }
        if (walletRows.isNotEmpty()) {
            lines += "### Wallet Balances"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Wallet", "Period Income", "Period Spent", "Period Net", "All-Time Income", "All-Time Spent", "All-Time Balance"),
                rows = walletRows
            )
            lines += ""
        }

        lines += "### 6-Month Spending Trend & Pace"
        lines += ""
        lines += buildMarkdownTable(
            headers = listOf("Month", "Total Spent", "MoM Change (₱)", "MoM Change (%)"),
            rows = trendSeries.mapIndexed { idx, pt ->
                if (idx == 0) {
                    listOf(pt.label, formatPhp(pt.total), "—", "—")
                } else {
                    val prev = trendSeries[idx - 1].total
                    val diff = FinanceMath.fromCents(FinanceMath.toCents(pt.total) - FinanceMath.toCents(prev))
                    val pctStr = if (prev > 0.0) {
                        "${if (diff >= 0.0) "+" else ""}${String.format(Locale.US, "%.1f", (diff / prev) * 100.0)}%"
                    } else {
                        "—"
                    }
                    listOf(pt.label, formatPhp(pt.total), formatSignedPhp(diff), pctStr)
                }
            }
        )
        lines += ""

        if (monthlyHistory.isNotEmpty()) {
            lines += "### Multi-Month Cashflow History (All Recorded Months)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Month", "Income", "Expenses", "Net Cash Flow", "Savings Rate", "Income Tx", "Expense Tx", "Top Category"),
                rows = monthlyHistory.map { m ->
                    listOf(
                        m.ym,
                        formatPhp(m.income),
                        formatPhp(m.expenses),
                        formatSignedPhp(m.net),
                        m.savingsRate,
                        m.incomeCount.toString(),
                        m.expenseCount.toString(),
                        m.topCategory
                    )
                }
            )
            lines += ""
        }

        val monthCatMap = categoryBreakdown.associate { it.categoryName to it.amount }
        val avgCatNames = linkedSetOf<String>().apply {
            addAll(prior3MoCategoryAvgMap.keys)
            addAll(monthCatMap.keys)
        }
        val avgCompareRows = avgCatNames.mapNotNull { catName ->
            val avg3 = prior3MoCategoryAvgMap[catName] ?: 0.0
            val cur = monthCatMap[catName] ?: 0.0
            if (avg3 <= 0.0 && cur <= 0.0) return@mapNotNull null
            val variance = FinanceMath.fromCents(FinanceMath.toCents(cur) - FinanceMath.toCents(avg3))
            val varPct = when {
                avg3 > 0.0 -> "${if (variance >= 0.0) "+" else ""}${String.format(Locale.US, "%.1f", (variance / avg3) * 100.0)}%"
                cur > 0.0 -> "New"
                else -> "0.0%"
            }
            listOf(catName, formatPhp(avg3), formatPhp(cur), formatSignedPhp(variance), varPct) to (FinanceMath.toCents(cur) to FinanceMath.toCents(avg3))
        }.sortedWith(
            compareByDescending<Pair<List<String>, Pair<Long, Long>>> { it.second.first }
                .thenByDescending { it.second.second }
        ).map { it.first }

        if (avgCompareRows.isNotEmpty()) {
            lines += "### Prior 3-Month Category Averages vs. This Month"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Category", "Prior 3-Mo Avg", "This Month", "Variance (₱)", "Variance (%)"),
                rows = avgCompareRows
            )
            lines += ""
        }

        // 2. Cash on Hand Summary
        lines += "## 2. Cash on Hand Summary"
        lines += ""
        lines += buildMarkdownTable(
            headers = listOf("Metric", "This Month", "All Time"),
            rows = listOf(
                listOf("Posted Inflow", formatPhp(thisMonthCash.postedInflow), formatPhp(allTimeCash.postedInflow)),
                listOf("Unposted Recurring Inflow", formatPhp(thisMonthCash.unpostedRecurringInflow), formatPhp(allTimeCash.unpostedRecurringInflow)),
                listOf("Total Inflow", formatPhp(thisMonthCash.inflow), formatPhp(allTimeCash.inflow)),
                listOf("Posted Outflow", formatPhp(thisMonthCash.postedOutflow), formatPhp(allTimeCash.postedOutflow)),
                listOf("Unposted Recurring Outflow", formatPhp(thisMonthCash.unpostedRecurringOutflow), formatPhp(allTimeCash.unpostedRecurringOutflow)),
                listOf("Total Outflow", formatPhp(thisMonthCash.outflow), formatPhp(allTimeCash.outflow)),
                listOf("Net Balance", formatPhp(thisMonthCash.balance), formatPhp(allTimeCash.balance))
            )
        )
        lines += ""

        // 3. Monthly Budget Waterfall & Wants Pacing
        val plannedIncome = plan?.plannedIncome ?: 0.0
        val postedIncome = plan?.postedIncome ?: 0.0
        val unpostedRecurringIncome = plan?.unpostedRecurringIncome ?: 0.0
        val priorMonthCarryover = plan?.priorMonthCarryover ?: 0.0
        val savedForNextMonth = plan?.savedForNextMonth ?: 0.0
        val committedEssentials = plan?.committedEssentials ?: 0.0
        val postedEssentialExpenses = plan?.postedEssentialExpenses ?: 0.0
        val essentialRecurringUnposted = plan?.essentialRecurringUnposted ?: 0.0
        val essentialVariableBillsReserved = plan?.essentialVariableBillsReserved ?: 0.0
        val sinkingFundMonthly = plan?.sinkingFundMonthly ?: 0.0

        val extraGroceryIncome = plan?.extraGroceryIncome ?: 0.0
        val monthGroceryTransferNet = plan?.monthGroceryTransferNet ?: 0.0
        val effectiveGroceryBudget = if (plan != null && (plan.effectiveGroceryBudget > 0.0 || plan.groceryBudget > 0.0 || extraGroceryIncome > 0.0 || monthGroceryTransferNet != 0.0)) {
            plan.effectiveGroceryBudget
        } else {
            max(0.0, baseGroceryCap + extraGroceryIncome + monthGroceryTransferNet)
        }
        val grocerySpent = plan?.grocerySpent ?: 0.0
        val groceryRemaining = plan?.groceryRemaining ?: (effectiveGroceryBudget - grocerySpent)
        val groceryOverage = plan?.groceryOverage ?: max(0.0, grocerySpent - effectiveGroceryBudget)

        val effectiveUtilitiesBudget = if (utilitiesBudgetActive) {
            plan?.effectiveUtilitiesBudget ?: max(0.0, baseUtilitiesCap + extraUtilitiesIncome + monthUtilitiesTransferNet)
        } else {
            0.0
        }
        val utilitiesSpent = if (utilitiesBudgetActive) (plan?.utilitiesSpent ?: 0.0) else 0.0
        val utilitiesRemaining = if (utilitiesBudgetActive) {
            plan?.utilitiesRemaining ?: max(0.0, effectiveUtilitiesBudget - utilitiesSpent)
        } else {
            0.0
        }
        val utilitiesOverage = if (utilitiesBudgetActive) {
            plan?.utilitiesOverage ?: max(0.0, utilitiesSpent - effectiveUtilitiesBudget)
        } else {
            0.0
        }

        val moneyLeftToAllocate = plan?.moneyLeftToAllocate ?: 0.0
        val baseEmergencyAllocation = plan?.baseEmergencyAllocation ?: 0.0
        val emergencyAllocation = plan?.emergencyAllocation ?: 0.0
        val autoSweep = plan?.priorMonthAutoSweep ?: PriorMonthAutoSweep()

        val extraWantsIncome = plan?.extraWantsIncome ?: 0.0
        val monthWantsTransferNet = plan?.monthWantsTransferNet ?: 0.0
        val wantsAllowance = plan?.wantsAllowance ?: 0.0
        val wantsCommittedAndSpent = plan?.wantsCommittedAndSpent ?: 0.0
        val postedNonEssentialExpenses = plan?.postedNonEssentialExpenses ?: 0.0
        val nonEssentialRecurringCommitted = plan?.nonEssentialRecurringCommitted ?: 0.0
        val wantsLeftMonth = plan?.wantsLeftMonth ?: 0.0
        val wantsPerDay = plan?.wantsPerDay ?: 0.0
        val wantsPerWeek = plan?.wantsPerWeek ?: 0.0
        val remainingDaysInMonth = plan?.remainingDaysInMonth ?: 0

        val plannedNotes = buildList {
            add("Posted ${formatPhp(postedIncome)}")
            add("Unposted Recurring ${formatPhp(unpostedRecurringIncome)}")
            if (priorMonthCarryover > 0.0) add("Carryover ${formatPhp(priorMonthCarryover)}")
        }.joinToString(" · ")

        val groceryCapNotes = buildList {
            add("Base ${formatPhp(baseGroceryCap)}")
            if (extraGroceryIncome > 0.0) add("+ Extra ${formatPhp(extraGroceryIncome)}")
            if (monthGroceryTransferNet != 0.0) {
                add("Transfers ${if (monthGroceryTransferNet > 0.0) "+" else ""}${formatPhp(monthGroceryTransferNet)}")
            }
        }.let { if (it.size > 1) it.joinToString(" · ") else "Base monthly cap" }

        val waterfallRows = mutableListOf(
            listOf("Planned Income", formatPhp(plannedIncome), plannedNotes),
            listOf(
                "Essential Commitments",
                formatPhp(committedEssentials),
                "Posted ${formatPhp(postedEssentialExpenses)} · Unposted ${formatPhp(essentialRecurringUnposted)} · Variable Bills ${formatPhp(essentialVariableBillsReserved)}"
            ),
            listOf("Sinking Funds Set-Aside", formatPhp(sinkingFundMonthly), "Monthly goal contributions"),
            listOf("Grocery Budget Cap", formatPhp(effectiveGroceryBudget), groceryCapNotes),
            listOf("Grocery Spent", formatPhp(grocerySpent), "Posted grocery purchases"),
            listOf(
                if (groceryOverage > 0.0) "Grocery Overage" else "Grocery Remaining",
                if (groceryOverage > 0.0) formatPhp(-groceryOverage) else formatPhp(groceryRemaining),
                if (groceryOverage > 0.0) {
                    "Exceeded cap by ${formatPhp(groceryOverage)} (deducted from Wants)"
                } else {
                    "Unspent grocery allowance"
                }
            )
        )

        if (utilitiesBudgetActive) {
            val utilitiesCapNotes = buildList {
                add("Base ${formatPhp(baseUtilitiesCap)}")
                if (extraUtilitiesIncome > 0.0) add("+ Extra ${formatPhp(extraUtilitiesIncome)}")
                if (monthUtilitiesTransferNet != 0.0) {
                    add("Transfers ${if (monthUtilitiesTransferNet > 0.0) "+" else ""}${formatPhp(monthUtilitiesTransferNet)}")
                }
            }.let { if (it.size > 1) it.joinToString(" · ") else "Base monthly cap" }
            waterfallRows += listOf("Utilities Budget Cap", formatPhp(effectiveUtilitiesBudget), utilitiesCapNotes)
            waterfallRows += listOf("Utilities Spent", formatPhp(utilitiesSpent), "Posted unlinked bills & utilities")
            waterfallRows += listOf(
                if (utilitiesOverage > 0.0) "Utilities Overage" else "Utilities Remaining",
                if (utilitiesOverage > 0.0) formatPhp(-utilitiesOverage) else formatPhp(utilitiesRemaining),
                if (utilitiesOverage > 0.0) {
                    "Exceeded cap by ${formatPhp(utilitiesOverage)} (deducted from Wants)"
                } else {
                    "Unspent utilities allowance"
                }
            )
        }

        waterfallRows += listOf(
            "Left to Allocate",
            formatPhp(moneyLeftToAllocate),
            if (baseUtilitiesCap > 0.0) {
                "Planned Income - Essentials - Sinking - Base Grocery Cap - Base Utilities Cap"
            } else {
                "Planned Income - Essentials - Sinking - Base Grocery Cap"
            }
        )
        waterfallRows += listOf(
            "Emergency Fund Allocation",
            formatPhp(emergencyAllocation),
            "Base ${formatPhp(baseEmergencyAllocation)}${if (autoSweep.toEmergency > 0.0) " + Auto-Sweep ${formatPhp(autoSweep.toEmergency)}" else ""}"
        )

        if (autoSweep.total > 0.0) {
            waterfallRows += listOf(
                "Prior-Month Auto-Sweep",
                formatPhp(autoSweep.total),
                "To Wants ${formatPhp(autoSweep.toWants)} · To Emergency Fund ${formatPhp(autoSweep.toEmergency)}"
            )
        }
        if (savedForNextMonth > 0.0) {
            waterfallRows += listOf(
                "Saved for Next Month",
                formatPhp(savedForNextMonth),
                "Income allocated to carry over into next month"
            )
        }

        val wantsAllowanceNotes = buildList {
            if (extraWantsIncome > 0.0) add("+${formatPhp(extraWantsIncome)} extra Wants")
            if (autoSweep.toWants > 0.0) add("+${formatPhp(autoSweep.toWants)} auto-sweep")
            if (monthWantsTransferNet != 0.0) {
                add("${if (monthWantsTransferNet > 0.0) "+" else ""}${formatPhp(monthWantsTransferNet)} bucket transfers")
            }
        }.joinToString(" · ").ifEmpty { "Discretionary pool" }

        waterfallRows += listOf("Wants Allowance", formatPhp(wantsAllowance), wantsAllowanceNotes)
        waterfallRows += listOf(
            "Wants & Subscriptions Spent",
            formatPhp(wantsCommittedAndSpent),
            "Posted ${formatPhp(postedNonEssentialExpenses)} · Scheduled ${formatPhp(nonEssentialRecurringCommitted)}"
        )
        waterfallRows += listOf(
            "Wants Left This Month",
            formatPhp(wantsLeftMonth),
            "${formatPhp(wantsPerDay)}/day · ${formatPhp(wantsPerWeek)}/week ($remainingDaysInMonth days left)"
        )

        lines += "## 3. Monthly Budget Waterfall & Wants Pacing"
        lines += ""
        lines += buildMarkdownTable(listOf("Line Item", "Amount", "Notes"), waterfallRows)
        lines += ""

        val todaySafeBudget = plan?.todaySafeBudget ?: 0.0
        val wantsSpentToday = plan?.wantsSpentToday ?: 0.0
        val todayWantsRemaining = plan?.todayWantsRemaining ?: 0.0
        val weekSafeBudget = plan?.weekSafeBudget ?: 0.0
        val wantsSpentThisWeek = plan?.wantsSpentThisWeek ?: 0.0
        val wantsLeftThisWeek = plan?.wantsLeftThisWeek ?: 0.0
        val weekRange = if (!plan?.weekStartYmd.isNullOrBlank() && !plan?.weekEndYmd.isNullOrBlank()) {
            " (${plan!!.weekStartYmd} to ${plan.weekEndYmd})"
        } else {
            ""
        }
        val wantsPerDayAfterToday = plan?.wantsPerDayAfterToday ?: 0.0

        lines += "### Wants Pacing (Today, This Week & Rest of Month)"
        lines += ""
        lines += buildMarkdownTable(
            headers = listOf("Horizon", "Safe Budget", "Spent / Committed", "Remaining", "Status"),
            rows = listOf(
                listOf(
                    "Today",
                    formatPhp(todaySafeBudget),
                    formatPhp(wantsSpentToday),
                    formatPhp(todayWantsRemaining),
                    if (plan?.isOverToday == true) "Over Today Limit" else "On Track"
                ),
                listOf(
                    "This Week$weekRange",
                    formatPhp(weekSafeBudget),
                    formatPhp(wantsSpentThisWeek),
                    formatPhp(wantsLeftThisWeek),
                    if (plan?.isOverThisWeek == true) "Over Weekly Limit" else "On Track"
                ),
                listOf(
                    "Rest of Month (${remainingDaysInMonth}d)",
                    formatPhp(wantsAllowance),
                    formatPhp(wantsCommittedAndSpent),
                    formatPhp(wantsLeftMonth),
                    "${formatPhp(wantsPerDay)}/day · ${formatPhp(wantsPerWeek)}/wk${if (wantsPerDayAfterToday > 0.0) " · ${formatPhp(wantsPerDayAfterToday)}/day after today" else ""}"
                )
            )
        )
        lines += ""

        val wantsTodayItems = plan?.wantsTodayItems.orEmpty()
        if (wantsTodayItems.isNotEmpty()) {
            lines += "- **Wants Spent Today Breakdown:** ${wantsTodayItems.joinToString(", ") { "${it.label.ifBlank { it.categoryName }} (${formatPhp(it.amount)})" }}"
            lines += ""
        }

        // Waterfall Line-Item Breakdowns
        val breakdownRows = mutableListOf<List<String>>()
        plan?.incomeBreakdown.orEmpty().forEach { item ->
            breakdownRows += listOf("Budget Income Sources", item.label.ifBlank { "Income" }, item.kind.ifBlank { "—" }, formatPhp(item.amount))
        }
        plan?.essentialBreakdown.orEmpty().forEach { item ->
            breakdownRows += listOf("Essential Commitments Items", item.label.ifBlank { "Essential" }, item.kind.ifBlank { "—" }, formatPhp(item.amount))
        }
        plan?.directGroceryItems.orEmpty().forEach { item ->
            breakdownRows += listOf("Grocery Purchases & Adjustments", item.label.ifBlank { "Grocery" }, item.kind.ifBlank { "direct" }, formatPhp(item.amount))
        }
        if (utilitiesBudgetActive) {
            plan?.utilitiesSpentItems.orEmpty().forEach { item ->
                breakdownRows += listOf("Utilities Purchases & Adjustments", item.label.ifBlank { "Utilities" }, item.kind.ifBlank { "posted" }, formatPhp(item.amount))
            }
            plan?.directUtilitiesItems.orEmpty().forEach { item ->
                breakdownRows += listOf("Utilities Purchases & Adjustments", item.label.ifBlank { "Utilities" }, item.kind.ifBlank { "direct" }, formatPhp(item.amount))
            }
        }
        plan?.wantsAllowanceBreakdown.orEmpty().forEach { item ->
            breakdownRows += listOf("Wants Allowance Adjustments", item.label.ifBlank { "Adjustment" }, item.kind.ifBlank { "—" }, formatPhp(item.amount))
        }
        plan?.wantsSpentBreakdown.orEmpty().forEach { item ->
            breakdownRows += listOf("Wants Spent & Committed Items", item.label.ifBlank { "Wants" }, item.kind.ifBlank { "—" }, formatPhp(item.amount))
        }
        autoSweep.items.forEach { item ->
            breakdownRows += listOf(
                "Prior-Month Auto-Sweep Items",
                "${item.label} (Wants ${formatPhp(item.toWants)}, EF ${formatPhp(item.toEmergency)})",
                item.kind.ifBlank { "autosweep" },
                formatPhp(item.leftover)
            )
        }
        if (breakdownRows.isNotEmpty()) {
            lines += "### Waterfall Line-Item Breakdowns"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Group", "Item", "Kind", "Amount"),
                rows = breakdownRows
            )
            lines += ""
        }

        val monthTransfers = plan?.monthBucketTransfers.orEmpty()
        if (monthTransfers.isNotEmpty()) {
            lines += "### Bucket Transfers (This Month)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Date", "From Bucket", "To Bucket", "Note", "Amount"),
                rows = monthTransfers.map { tx ->
                    listOf(
                        tx.transferDate.take(10).ifBlank { "—" },
                        formatTransferSide(tx.fromBucket, tx.fromSinkingFundId, sinkingFundMap),
                        formatTransferSide(tx.toBucket, tx.toSinkingFundId, sinkingFundMap),
                        tx.note?.takeIf { it.isNotBlank() } ?: "—",
                        formatPhp(tx.amount)
                    )
                }
            )
            lines += ""
        }

        if (includeAllTimeHistory && historicalTransfers.isNotEmpty()) {
            lines += "### Historical Bucket Transfers (Other Months)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Date", "From Bucket", "To Bucket", "Note", "Amount"),
                rows = historicalTransfers.map { tx ->
                    listOf(
                        tx.transferDate.take(10).ifBlank { "—" },
                        formatTransferSide(tx.fromBucket, tx.fromSinkingFundId, sinkingFundMap),
                        formatTransferSide(tx.toBucket, tx.toSinkingFundId, sinkingFundMap),
                        tx.note?.takeIf { it.isNotBlank() } ?: "—",
                        formatPhp(tx.amount)
                    )
                }
            )
            lines += ""
        }

        // 4. Month-End Closeout Scorecard & Readiness
        lines += "## 4. Month-End Closeout Scorecard & Readiness"
        lines += ""
        if (effectiveCloseout == null) {
            lines += "Closeout scorecard unavailable without a computed monthly budget plan."
            lines += ""
        } else {
            val sc = effectiveCloseout.scorecard
            val sw = effectiveCloseout.sweepableLeftovers
            lines += buildMarkdownTable(
                headers = listOf("Closeout Metric", "Value", "Notes"),
                rows = listOf(
                    listOf("Budgeted Income", formatPhp(sc.income), "Planned monthly budget income"),
                    listOf("Total Actual Spent", formatPhp(sc.spent), "Essentials + Variable Bills + Grocery + Utilities + Wants + EF Drawdowns"),
                    listOf("Total Saved / Allocated", formatPhp(sc.saved), "EF Allocation + Sinking Funds + Direct Savings + Next Month"),
                    listOf("Wants Left", formatPhp(sc.wantsLeft), "Unspent Wants balance"),
                    listOf(
                        "Spending vs Prior Month",
                        sc.prevSpentDelta?.let { formatSignedPhp(it) } ?: "N/A",
                        if (sc.prevSpentDelta != null) "Actual spent delta vs prior month" else "No prior month comparison"
                    ),
                    listOf(
                        "Unsettled Variable Bills",
                        effectiveCloseout.unsettledVariableBillCount.toString(),
                        if (effectiveCloseout.unsettledVariableBillCount > 0) {
                            effectiveCloseout.unsettledVariableBills.joinToString(", ") {
                                it.rule.description?.takeIf { d -> d.isNotBlank() } ?: "Variable Bill"
                            }
                        } else {
                            "All settled"
                        }
                    ),
                    listOf(
                        "Unsettled Monthly EF Plan to Lock",
                        formatPhp(effectiveCloseout.projectedEfRemaining),
                        if (effectiveCloseout.projectedEfRemaining > 0.0) {
                            "Pending transfer from Monthly EF Plan -> Emergency Fund"
                        } else {
                            "Fully locked"
                        }
                    ),
                    listOf(
                        "Sweepable Leftovers Total",
                        formatPhp(sw.total),
                        "Grocery ${formatPhp(sw.grocery)} · Utilities ${formatPhp(sw.utilities)} · Wants ${formatPhp(sw.wants)}"
                    ),
                    listOf(
                        "Closeout Status",
                        if (effectiveCloseout.isReadyToClose) "Ready to Close" else "Action Needed",
                        if (effectiveCloseout.isReadyToClose) {
                            "All variable bills settled and EF locked"
                        } else {
                            "Settle open bills or lock remaining EF before closing month"
                        }
                    )
                )
            )
            lines += ""
        }

        // 5. Extra, Windfall & Unassigned Income
        lines += "## 5. Extra, Windfall & Unassigned Income"
        lines += ""
        lines += "> Tracked separately outside the base monthly waterfall so windfalls and custom splits do not shift base monthly percentages."
        lines += ""

        val extraAllocationItems = plan?.extraAllocationItems.orEmpty()
        val otherCashItems = plan?.otherCashItems.orEmpty()
        val extraAllocationsTotal = plan?.extraAllocationsTotal ?: 0.0
        val otherCashTotal = plan?.otherCashTotal ?: 0.0

        if (extraAllocationItems.isEmpty() && otherCashItems.isEmpty()) {
            lines += "No extra, windfall, or unassigned income recorded for this month."
            lines += ""
        } else {
            lines += "- **Extra / Windfall Allocated Total:** ${formatPhp(extraAllocationsTotal)}"
            if (savedForNextMonth > 0.0) {
                lines += "- **Saved for Next Month Total:** ${formatPhp(savedForNextMonth)}"
            }
            lines += "- **Unassigned (Decide Later) Total:** ${formatPhp(otherCashTotal)}"
            lines += ""

            if (extraAllocationItems.isNotEmpty()) {
                lines += "### Extra & Windfall Allocations"
                lines += ""
                lines += buildMarkdownTable(
                    headers = listOf("Date", "Source / Label", "Destination Target", "Amount"),
                    rows = extraAllocationItems.map { item ->
                        listOf(
                            item.date.ifBlank { "—" },
                            item.label.ifBlank { "Extra Income" },
                            TARGET_LABELS[item.target] ?: item.target.ifBlank { "Extra" },
                            formatPhp(item.amount)
                        )
                    }
                )
                lines += ""
            }

            if (otherCashItems.isNotEmpty()) {
                lines += "### Unassigned Cash (Decide Later)"
                lines += ""
                lines += buildMarkdownTable(
                    headers = listOf("Date", "Source / Label", "Status", "Amount"),
                    rows = otherCashItems.map { item ->
                        listOf(
                            item.date.ifBlank { "—" },
                            item.label.ifBlank { "Unassigned Income" },
                            "Unassigned (Outside Waterfall)",
                            formatPhp(item.amount)
                        )
                    }
                )
                lines += ""
            }
        }

        // 6. Emergency Fund Health, Source Attribution & Runway
        lines += "## 6. Emergency Fund Health, Source Attribution & Runway"
        lines += ""

        val allTimeDirectEf = plan?.allTimeDirectEmergencyIncome ?: 0.0
        val monthDirectEf = plan?.monthDirectEmergencyIncome ?: 0.0
        val allTimeEfNetTransfer = plan?.allTimeEfNetTransfer ?: 0.0
        val monthEfSpent = plan?.monthEmergencyFundSpent ?: 0.0
        val allTimeEfSpent = plan?.allTimeEmergencyFundSpent ?: 0.0
        val settledEfBalance = if (plan != null) {
            if (plan.settledEmergencyBalance != 0.0) {
                plan.settledEmergencyBalance
            } else {
                plan.effectiveEmergencyBalance
            }
        } else {
            efStarting + allTimeDirectEf + allTimeEfNetTransfer - allTimeEfSpent
        }
        val monthEfLockedFromPlan = plan?.monthEfLockedFromPlan ?: 0.0
        val monthEfPlanRemaining = plan?.monthEmergencyPlanRemaining
            ?: max(0.0, emergencyAllocation - monthEfLockedFromPlan)
        val projectedEfBalance = plan?.projectedEmergencyBalance ?: (settledEfBalance + monthEfPlanRemaining)

        val monthlyEssentialBurn = committedEssentials + baseGroceryCap + if (utilitiesBudgetActive) baseUtilitiesCap else 0.0
        val runwayMonths = if (monthlyEssentialBurn > 0.0) settledEfBalance / monthlyEssentialBurn else null
        val projectedRunwayMonths = if (monthlyEssentialBurn > 0.0) projectedEfBalance / monthlyEssentialBurn else null
        val efFundedPct = if (efTarget > 0.0) (settledEfBalance / efTarget) * 100.0 else null

        lines += buildMarkdownTable(
            headers = listOf("Metric", "Value"),
            rows = listOf(
                listOf("Starting / Base EF Balance", formatPhp(efStarting)),
                listOf(
                    "Direct EF Deposits (All Time)",
                    "${formatPhp(allTimeDirectEf)}${if (monthDirectEf > 0.0) " (${formatPhp(monthDirectEf)} this month)" else ""}"
                ),
                listOf(
                    "EF Bucket Transfers (All Time Net)",
                    "${formatPhp(allTimeEfNetTransfer)}${if (monthEfLockedFromPlan > 0.0) " (${formatPhp(monthEfLockedFromPlan)} locked from monthly plan)" else ""}"
                ),
                listOf("EF Drawdowns (This Month)", formatPhp(monthEfSpent)),
                listOf("EF Drawdowns (All Time)", formatPhp(allTimeEfSpent)),
                listOf("Settled EF Balance", formatPhp(settledEfBalance)),
                listOf("Unsettled Monthly EF Plan Remaining", formatPhp(monthEfPlanRemaining)),
                listOf(
                    "Projected EF Balance",
                    "${formatPhp(projectedEfBalance)} (Settled ${formatPhp(settledEfBalance)} + Unsettled Monthly Plan ${formatPhp(monthEfPlanRemaining)})"
                ),
                listOf(
                    "EF Target & % Funded",
                    if (efFundedPct != null) {
                        "${formatPhp(efTarget)} (${String.format(Locale.US, "%.1f", efFundedPct)}% funded)"
                    } else {
                        "Not set"
                    }
                ),
                listOf(
                    "Monthly Essential Burn",
                    buildString {
                        append("${formatPhp(monthlyEssentialBurn)} (Essentials ${formatPhp(committedEssentials)} + Grocery Cap ${formatPhp(baseGroceryCap)}")
                        if (utilitiesBudgetActive) append(" + Utilities Cap ${formatPhp(baseUtilitiesCap)}")
                        append(")")
                    }
                ),
                listOf(
                    "Estimated Runway in Months (Settled)",
                    if (runwayMonths != null) {
                        "${String.format(Locale.US, "%.1f", runwayMonths)} months"
                    } else {
                        "N/A (₱0.00 monthly essential burn)"
                    }
                ),
                listOf(
                    "Estimated Runway in Months (Projected)",
                    if (projectedRunwayMonths != null) {
                        "${String.format(Locale.US, "%.1f", projectedRunwayMonths)} months"
                    } else {
                        "N/A (₱0.00 monthly essential burn)"
                    }
                )
            )
        )
        lines += ""

        val efSourceItems = plan?.emergencySourceBreakdown.orEmpty()
        val efDirectItems = plan?.emergencyDirectItems.orEmpty()
        if (efSourceItems.isNotEmpty() || efDirectItems.isNotEmpty()) {
            lines += "### Emergency Fund Contribution by Income Source"
            lines += ""
            val rows = buildList {
                efSourceItems.forEach { src ->
                    add(
                        listOf(
                            src.date?.take(10)?.ifBlank { "—" } ?: "—",
                            src.label.ifBlank { "Income Source" },
                            src.kind.ifBlank { "budget" },
                            formatPhp(src.incomeAmount),
                            formatPhp(src.allocatableAmount),
                            formatPhp(src.efAmount)
                        )
                    )
                }
                efDirectItems.forEach { d ->
                    add(
                        listOf(
                            d.date?.take(10)?.ifBlank { "—" } ?: "—",
                            d.label.ifBlank { "Direct EF Deposit" },
                            "direct",
                            formatPhp(d.amount),
                            formatPhp(d.amount),
                            formatPhp(d.amount)
                        )
                    )
                }
            }
            lines += buildMarkdownTable(
                headers = listOf("Date", "Source", "Type", "Income Amount", "Allocatable", "EF Contribution"),
                rows = rows
            )
            lines += ""
        }

        val efSpentItems = plan?.emergencyFundSpentItems.orEmpty()
        if (efSpentItems.isNotEmpty()) {
            lines += "### Emergency Fund Drawdowns (This Month)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Date", "Reason / Description", "Category", "Amount"),
                rows = efSpentItems.map { item ->
                    listOf(
                        item.date.ifBlank { "—" },
                        item.label.ifBlank { "Emergency Fund Expense" },
                        item.categoryName.ifBlank { "Uncategorized" },
                        formatPhp(item.amount)
                    )
                }
            )
            lines += ""
        }

        if (includeAllTimeHistory && historicalEfDrawdowns.isNotEmpty()) {
            lines += "### Historical Emergency Fund Drawdowns (Other Months)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Date", "Reason / Description", "Category", "Amount"),
                rows = historicalEfDrawdowns.map { exp ->
                    val catName = resolveCategoryName(exp, categoryMap)
                    listOf(
                        exp.expenseDate.take(10).ifBlank { "—" },
                        exp.description?.takeIf { it.isNotBlank() } ?: catName,
                        catName,
                        formatPhp(exp.amount)
                    )
                }
            )
            lines += ""
        }

        // 7. Category & Payment Method Spending Analysis
        lines += "## 7. Category & Payment Method Spending Analysis"
        lines += ""
        lines += "### All Categories Spending Breakdown (Selected Month)"
        lines += ""
        if (categoryBreakdown.isEmpty()) {
            lines += "No expenses recorded for this month."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Category", "Amount", "% of Total", "Count", "Avg / Tx", "Prior 3-Mo Avg", "Bucket"),
                rows = categoryBreakdown.map { row ->
                    listOf(
                        row.categoryName,
                        formatPhp(row.amount),
                        formatPct(row.amount, totalMonthExpense),
                        row.count.toString(),
                        formatPhp(row.avgPerTx),
                        formatPhp(row.prior3MoAvg),
                        row.buckets.joinToString(", ")
                    )
                }
            )
            lines += ""
        }

        val wantsBreakdown = plan?.wantsCategoryBreakdown.orEmpty()
        lines += "### Categories Inside Wants"
        lines += ""
        if (wantsBreakdown.isEmpty()) {
            lines += "No Wants spending or non-essential recurring commitments recorded this month."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Category", "Count", "Amount", "% of Wants Spent"),
                rows = wantsBreakdown.map { item ->
                    listOf(
                        item.categoryName.ifBlank { "Uncategorized" },
                        item.count.toString(),
                        formatPhp(item.amount),
                        formatPct(item.amount, wantsCommittedAndSpent)
                    )
                }
            )
            lines += ""
        }

        lines += "### Spending by Payment Method (This Month & All Time)"
        lines += ""
        if (paymentMethodBreakdown.isEmpty()) {
            lines += "No payment method spending recorded."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Payment Method", "Type", "This Month", "% of Month", "Month Tx", "All Time", "All-Time Tx"),
                rows = paymentMethodBreakdown.map { row ->
                    listOf(
                        row.label,
                        row.type,
                        formatPhp(row.monthAmount),
                        formatPct(row.monthAmount, totalMonthExpense),
                        row.monthCount.toString(),
                        formatPhp(row.allTimeAmount),
                        row.allTimeCount.toString()
                    )
                }
            )
            lines += ""
        }

        if (monthExpenses.isNotEmpty()) {
            val top10 = monthExpenses.sortedByDescending { FinanceMath.toCents(it.amount) }.take(10)
            lines += "### Top 10 Largest Expenses (Selected Month)"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Date", "Description", "Category", "Payment Method", "Bucket", "Amount"),
                rows = top10.map { exp ->
                    val catName = resolveCategoryName(exp, categoryMap)
                    listOf(
                        exp.expenseDate.take(10).ifBlank { "—" },
                        exp.description?.takeIf { it.isNotBlank() } ?: catName,
                        catName,
                        resolvePaymentMethodName(exp, paymentMethodMap),
                        resolveExpenseBucket(exp, catName, activeVariableBills, ruleById, utilitiesBudgetActive),
                        formatPhp(exp.amount)
                    )
                }
            )
            lines += ""
        }

        // 8. Recurring Income, Recurring Expenses & Variable Bills
        lines += "## 8. Recurring Income, Recurring Expenses & Variable Bills"
        lines += ""
        lines += "### Recurring Cashflow Summary (Normalized Monthly & Annualized)"
        lines += ""
        lines += buildMarkdownTable(
            headers = listOf("Recurring Group", "Monthly Equivalent", "Annualized (×12)", "Active Rules"),
            rows = listOf(
                listOf(
                    "Recurring Income",
                    formatPhp(recMonthlyIncome),
                    formatPhp(FinanceMath.fromCents(FinanceMath.toCents(recMonthlyIncome) * 12L)),
                    activeRecurringIncome.size.toString()
                ),
                listOf(
                    "Essential Recurring Expenses",
                    formatPhp(recEssentialMonthly),
                    formatPhp(FinanceMath.fromCents(FinanceMath.toCents(recEssentialMonthly) * 12L)),
                    activeRecurringExpenses.count { it.classification == "Essential" }.toString()
                ),
                listOf(
                    "Non-Essential / Wants Subscriptions",
                    formatPhp(recWantsMonthly),
                    formatPhp(FinanceMath.fromCents(FinanceMath.toCents(recWantsMonthly) * 12L)),
                    activeRecurringExpenses.count { it.classification != "Essential" }.toString()
                ),
                listOf(
                    "Total Active Recurring Expenses",
                    formatPhp(recTotalExpenseMonthly),
                    formatPhp(FinanceMath.fromCents(FinanceMath.toCents(recTotalExpenseMonthly) * 12L)),
                    activeRecurringExpenses.size.toString()
                ),
                listOf(
                    "Net Recurring Cashflow",
                    formatSignedPhp(recNetMonthly),
                    formatSignedPhp(FinanceMath.fromCents(FinanceMath.toCents(recNetMonthly) * 12L)),
                    "${activeRecurring.size} active / ${pausedRecurring.size} paused"
                )
            )
        )
        lines += ""

        if (nextUpcomingName != null && nextUpcomingDue != null) {
            lines += "- **Next Upcoming Recurring Rule:** $nextUpcomingName ($nextUpcomingType) on ${nextUpcomingDue!!.format(FinanceMath.ISO_DATE)} · ${formatPhp(nextUpcomingAmt)}"
            lines += ""
        }

        lines += "### Active Recurring Expenses (Essential & Wants / Subscriptions)"
        lines += ""
        if (activeRecurringExpenses.isEmpty()) {
            lines += "No active recurring expense rules."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf(
                    "Name",
                    "Class",
                    "Category",
                    "Payment Method",
                    "Wallet",
                    "Schedule",
                    "Raw Amount",
                    "Monthly Eq.",
                    "Annualized",
                    "Bill Type / Spillover",
                    "This Month Status",
                    "Last Posted",
                    "Next Due"
                ),
                rows = activeRecurringExpenses.map { r ->
                    listOf(
                        r.name,
                        r.classification,
                        r.categoryName,
                        r.paymentMethodName,
                        r.walletName,
                        r.schedule,
                        formatPhp(r.rawAmount),
                        formatPhp(r.monthlyEquivalent),
                        formatPhp(r.annualized),
                        r.billTypeLabel,
                        r.monthStatus,
                        r.lastPostedDate,
                        r.nextDueDate
                    )
                }
            )
            lines += ""
        }

        lines += "### Active Recurring Income"
        lines += ""
        if (activeRecurringIncome.isEmpty()) {
            lines += "No active recurring income rules."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Name", "Wallet", "Schedule", "Raw Amount", "Monthly Eq.", "Annualized", "This Month Status", "Last Posted", "Next Due"),
                rows = activeRecurringIncome.map { r ->
                    listOf(
                        r.name,
                        r.walletName,
                        r.schedule,
                        formatPhp(r.rawAmount),
                        formatPhp(r.monthlyEquivalent),
                        formatPhp(r.annualized),
                        r.monthStatus,
                        r.lastPostedDate,
                        r.nextDueDate
                    )
                }
            )
            lines += ""
        }

        lines += "### Paused / Inactive Recurring Rules"
        lines += ""
        if (pausedRecurringRules.isEmpty()) {
            lines += "No paused recurring rules."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Name", "Type", "Class", "Category", "Schedule", "Amount", "Monthly Eq.", "Last Posted", "Status"),
                rows = pausedRecurringRules.map { r ->
                    listOf(
                        r.name,
                        r.type,
                        r.classification,
                        r.categoryName,
                        r.schedule,
                        formatPhp(r.rawAmount),
                        formatPhp(r.monthlyEquivalent),
                        r.lastPostedDate,
                        "Paused"
                    )
                }
            )
            lines += ""
        }

        val remainingScheduledRows = buildList {
            monthProjection.projectedIncome.forEach { inc ->
                add(
                    listOf(
                        inc.incomeDate.take(10).ifBlank { "—" },
                        "Income",
                        inc.description?.takeIf { it.isNotBlank() } ?: "Recurring Income",
                        "Budget Income",
                        formatPhp(inc.amount)
                    )
                )
            }
            monthProjection.projectedExpenses.forEach { exp ->
                val catName = resolveCategoryName(exp, categoryMap)
                val cls = if (exp.expenseClass.equals("essential", ignoreCase = true)) "Essential" else "Wants"
                add(
                    listOf(
                        exp.expenseDate.take(10).ifBlank { "—" },
                        "Expense",
                        exp.description?.takeIf { it.isNotBlank() } ?: catName,
                        "$cls · $catName",
                        formatPhp(exp.amount)
                    )
                )
            }
        }.sortedBy { it[0] }

        val flexibleItems = monthProjection.flexibleItems
        lines += "### This Month's Remaining Unposted Recurring & Flexible Checklist"
        lines += ""
        if (remainingScheduledRows.isEmpty() && flexibleItems.isEmpty()) {
            lines += "All scheduled recurring items for this month have been posted."
            lines += ""
        } else {
            if (remainingScheduledRows.isNotEmpty()) {
                lines += buildMarkdownTable(
                    headers = listOf("Due Date", "Type", "Name", "Class / Category", "Amount"),
                    rows = remainingScheduledRows
                )
                lines += ""
            }
            if (flexibleItems.isNotEmpty()) {
                lines += buildMarkdownTable(
                    headers = listOf("Flexible Monthly Item", "Type", "Class", "Target", "Posted This Month", "Status"),
                    rows = flexibleItems.map { fl ->
                        val r = fl.rule
                        val isInc = r.type.equals("income", ignoreCase = true)
                        val catName = r.categories?.name ?: r.categoryId?.let { categoryMap[it] } ?: "Uncategorized"
                        val cls = when {
                            isInc -> "Income"
                            FinanceMath.resolveRecurringExpenseClass(r) == FinanceMath.EXPENSE_CLASS_ESSENTIAL -> "Essential"
                            else -> "Wants"
                        }
                        listOf(
                            r.description?.takeIf { it.isNotBlank() } ?: catName,
                            if (isInc) "Income" else "Expense",
                            cls,
                            formatPhp(r.amount),
                            formatPhp(fl.postedThisMonth),
                            if (fl.isSettledThisMonth) "Logged" else "Pending"
                        )
                    }
                )
                lines += ""
            }
        }

        // 9. Credit Card Billing Cycles & Statements
        lines += "## 9. Credit Card Billing Cycles & Statements"
        lines += ""
        val configuredStatements = effectiveCardStatements.filter { it.hasBillingCycle }
        if (configuredStatements.isEmpty()) {
            lines += "No credit card billing cycles configured."
            lines += ""
        } else {
            lines += "### Credit Card Statements Summary"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Card", "Statement", "Coverage", "Cut-Off", "Due Date", "Status", "Charges", "Total"),
                rows = configuredStatements.map { s ->
                    listOf(
                        s.cardLabel.ifBlank { "Credit Card" },
                        s.label.ifBlank { s.statementKey },
                        if (!s.coverageStartYmd.isNullOrBlank() && !s.cutoffYmd.isNullOrBlank()) {
                            "${s.coverageStartYmd} to ${s.cutoffYmd}"
                        } else {
                            "—"
                        },
                        s.cutoffYmd ?: "—",
                        s.dueDateYmd?.let { d -> if (s.isDueEstimated) "$d (est.)" else d } ?: "Not set",
                        STATEMENT_STATUS_LABELS[s.status] ?: s.status,
                        s.transactionCount.toString(),
                        formatPhp(s.totalAmount)
                    )
                }
            )
            lines += ""

            val activeStmtWithCharges = configuredStatements.filter { !it.isPaid && it.transactionCount > 0 }
            if (activeStmtWithCharges.isNotEmpty()) {
                val chargeRows = mutableListOf<List<String>>()
                for (stmt in activeStmtWithCharges) {
                    for (tx in stmt.transactions) {
                        val catName = resolveCategoryName(tx, categoryMap)
                        chargeRows += listOf(
                            "${stmt.cardLabel.ifBlank { "Card" }} (${stmt.label.ifBlank { stmt.statementKey }})",
                            tx.expenseDate.take(10).ifBlank { "—" },
                            tx.description?.takeIf { it.isNotBlank() } ?: catName,
                            catName,
                            formatPhp(tx.amount)
                        )
                    }
                }
                if (chargeRows.isNotEmpty()) {
                    lines += "### Unpaid / Active Statement Itemized Charges"
                    lines += ""
                    lines += buildMarkdownTable(
                        headers = listOf("Statement", "Date", "Description", "Category", "Amount"),
                        rows = chargeRows
                    )
                    lines += ""
                }
            }
        }

        val unconfiguredCards = paymentMethods.filter {
            it.type.equals("credit", ignoreCase = true) && it.statementCutoffDay == null
        }
        if (unconfiguredCards.isNotEmpty()) {
            lines += "- **Credit Cards Without Billing Cycle Configured:** ${unconfiguredCards.joinToString(", ") { it.label }}"
            lines += ""
        }

        if (paymentMethods.isNotEmpty()) {
            lines += "### Configured Payment Methods Directory"
            lines += ""
            lines += buildMarkdownTable(
                headers = listOf("Label", "Type", "Cut-Off Day", "Due Rule"),
                rows = paymentMethods.map { pm ->
                    listOf(
                        pm.label,
                        pm.type,
                        pm.statementCutoffDay?.let { "Day $it" } ?: "—",
                        formatBillingRule(pm)
                    )
                }
            )
            lines += ""
        }

        // 10. Installment Plans Tracker
        lines += "## 10. Installment Plans Tracker"
        lines += ""
        if (effectiveInstallments.plans.isEmpty()) {
            lines += "No multi-month installment plans recorded."
            lines += ""
        } else {
            lines += "- **Active Installment Plans:** ${effectiveInstallments.activePlans.size}"
            lines += "- **Total Monthly Installment Commitment:** ${formatPhp(effectiveInstallments.totalMonthlyCommitment)}"
            lines += "- **Total Remaining Installment Balance:** ${formatPhp(effectiveInstallments.totalRemainingBalance)}"
            lines += "- **Completed Installment Plans:** ${effectiveInstallments.completedPlans.size}"
            lines += ""

            if (effectiveInstallments.activePlans.isNotEmpty()) {
                lines += "### Active Installment Plans"
                lines += ""
                lines += buildMarkdownTable(
                    headers = listOf("Plan", "Category", "Payment Method", "Progress", "Monthly", "Total Cost", "Remaining", "Next Due", "Payoff Date"),
                    rows = effectiveInstallments.activePlans.map { p ->
                        listOf(
                            p.title,
                            p.categoryId?.let { categoryMap[it] } ?: p.items.firstOrNull()?.categories?.name ?: "Uncategorized",
                            p.paymentMethodId?.let { paymentMethodMap[it]?.label } ?: "Unassigned",
                            "${p.paidCount}/${p.totalMonths} paid",
                            formatPhp(p.monthlyAmount),
                            formatPhp(p.totalAmount),
                            formatPhp(p.remainingBalance),
                            p.nextDueDate ?: "—",
                            p.endDate ?: "—"
                        )
                    }
                )
                lines += ""
            }

            if (effectiveInstallments.completedPlans.isNotEmpty()) {
                lines += "### Completed Installment Plans"
                lines += ""
                lines += buildMarkdownTable(
                    headers = listOf("Plan", "Months", "Total Paid", "Payoff Date"),
                    rows = effectiveInstallments.completedPlans.map { p ->
                        listOf(
                            p.title,
                            "${p.totalMonths} months",
                            formatPhp(p.totalAmount),
                            p.endDate ?: "—"
                        )
                    }
                )
                lines += ""
            }
        }

        // 11. Sinking Funds (Active & Paused)
        lines += "## 11. Sinking Funds (Active & Paused)"
        lines += ""

        data class SinkingRow(
            val name: String,
            val status: String,
            val cadence: String,
            val target: Double,
            val baseSaved: Double,
            val directAdded: Double,
            val transferNet: Double,
            val effectiveSaved: Double,
            val pctFunded: String,
            val remaining: Double,
            val targetDate: String,
            val monthsLeft: String,
            val monthlySetAside: Double
        )

        val planSinkingById = plan?.sinkingFundContributions.orEmpty().associateBy { it.fund.id }
        val allSinkingRows = if (sinkingFunds.isNotEmpty()) {
            sinkingFunds.map { f ->
                val c = planSinkingById[f.id]
                val effectiveSaved = c?.effectiveSaved ?: f.savedAmount
                val directAdded = c?.directAdded ?: 0.0
                val transferNet = if (c != null) {
                    FinanceMath.fromCents(
                        FinanceMath.toCents(c.effectiveSaved) -
                            FinanceMath.toCents(f.savedAmount) -
                            FinanceMath.toCents(c.directAdded)
                    )
                } else {
                    0.0
                }
                val remaining = c?.remainingAmount ?: max(0.0, f.targetAmount - effectiveSaved)
                val monthlySetAside = c?.monthlySetAside ?: if (f.isActive) (f.monthlyOverride ?: 0.0) else 0.0
                val pctFunded = if (f.targetAmount > 0.0) {
                    "${String.format(Locale.US, "%.1f", (effectiveSaved / f.targetAmount) * 100.0)}%"
                } else {
                    "0.0%"
                }
                SinkingRow(
                    name = f.name,
                    status = if (f.isActive) "Active" else "Paused",
                    cadence = f.cadence,
                    target = f.targetAmount,
                    baseSaved = f.savedAmount,
                    directAdded = directAdded,
                    transferNet = transferNet,
                    effectiveSaved = effectiveSaved,
                    pctFunded = pctFunded,
                    remaining = remaining,
                    targetDate = f.targetDate.ifBlank { "—" },
                    monthsLeft = c?.monthsRemaining?.toString() ?: "—",
                    monthlySetAside = monthlySetAside
                )
            }
        } else {
            plan?.sinkingFundContributions.orEmpty().map { c ->
                val f = c.fund
                val transferNet = FinanceMath.fromCents(
                    FinanceMath.toCents(c.effectiveSaved) -
                        FinanceMath.toCents(f.savedAmount) -
                        FinanceMath.toCents(c.directAdded)
                )
                val pctFunded = if (f.targetAmount > 0.0) {
                    "${String.format(Locale.US, "%.1f", (c.effectiveSaved / f.targetAmount) * 100.0)}%"
                } else {
                    "0.0%"
                }
                SinkingRow(
                    name = f.name,
                    status = if (f.isActive) "Active" else "Paused",
                    cadence = f.cadence,
                    target = f.targetAmount,
                    baseSaved = f.savedAmount,
                    directAdded = c.directAdded,
                    transferNet = transferNet,
                    effectiveSaved = c.effectiveSaved,
                    pctFunded = pctFunded,
                    remaining = c.remainingAmount,
                    targetDate = f.targetDate.ifBlank { "—" },
                    monthsLeft = c.monthsRemaining.toString(),
                    monthlySetAside = c.monthlySetAside
                )
            }
        }

        if (allSinkingRows.isEmpty()) {
            lines += "No sinking funds configured."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf(
                    "Goal",
                    "Status",
                    "Cadence",
                    "Target",
                    "Base Saved",
                    "Direct Added",
                    "Transfers Net",
                    "Effective Saved",
                    "% Funded",
                    "Remaining",
                    "Target Date",
                    "Months Left",
                    "Monthly Set-Aside"
                ),
                rows = allSinkingRows.map { sf ->
                    listOf(
                        sf.name,
                        sf.status,
                        sf.cadence,
                        formatPhp(sf.target),
                        formatPhp(sf.baseSaved),
                        formatPhp(sf.directAdded),
                        formatSignedPhp(sf.transferNet),
                        formatPhp(sf.effectiveSaved),
                        sf.pctFunded,
                        formatPhp(sf.remaining),
                        sf.targetDate,
                        sf.monthsLeft,
                        formatPhp(sf.monthlySetAside)
                    )
                }
            )
            lines += ""
        }

        // 12. Upcoming Bills & Statement Due Reminders (Next 14 Days)
        lines += "## 12. Upcoming Bills & Statement Due Reminders (Next 14 Days)"
        lines += ""
        if (effectiveReminders.isEmpty()) {
            lines += "No upcoming bill or credit card statement reminders in the next 14 days."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Due Date", "Kind", "Item", "Amount", "Logged So Far", "Days Until Due", "Status"),
                rows = effectiveReminders.map { rem ->
                    listOf(
                        rem.dueDateYmd.ifBlank { "—" },
                        rem.kind,
                        rem.title,
                        formatPhp(rem.amount),
                        rem.loggedAmount?.let { formatPhp(it) } ?: "—",
                        "${rem.daysUntilDue}d",
                        when {
                            rem.isOverdue -> "Overdue"
                            rem.isDueEstimated -> "Upcoming (est.)"
                            else -> "Upcoming"
                        }
                    )
                }
            )
            lines += ""
        }

        // 13. Selected Month Complete Transactions Ledger
        fun buildIncomeLedgerRows(list: List<Income>): List<List<String>> =
            list.sortedByDescending { it.incomeDate }.map { inc ->
                listOf(
                    inc.incomeDate.take(10).ifBlank { "—" },
                    inc.description?.takeIf { it.isNotBlank() } ?: "Income",
                    inc.wallets?.name ?: walletMap[inc.walletId] ?: "Primary Wallet",
                    if (!inc.recurringId.isNullOrBlank()) "Yes" else "No",
                    formatIncomeAllocationLabel(inc, sinkingFundMap),
                    formatPhp(inc.amount)
                )
            }

        fun buildExpenseLedgerRows(list: List<Expense>): List<List<String>> =
            list.sortedByDescending { it.expenseDate }.map { exp ->
                val catName = resolveCategoryName(exp, categoryMap)
                val bucket = resolveExpenseBucket(exp, catName, activeVariableBills, ruleById, utilitiesBudgetActive)
                val clsLabel = resolveExpenseClassLabel(exp, catName, activeVariableBills, ruleById)
                listOf(
                    exp.expenseDate.take(10).ifBlank { "—" },
                    exp.description?.takeIf { it.isNotBlank() } ?: catName,
                    catName,
                    resolvePaymentMethodName(exp, paymentMethodMap),
                    exp.wallets?.name ?: walletMap[exp.walletId] ?: "Primary Wallet",
                    bucket,
                    clsLabel,
                    formatExpenseFlags(exp),
                    formatPhp(exp.amount)
                )
            }

        lines += "## 13. Selected Month Complete Transactions Ledger"
        lines += ""
        lines += "### Income (Selected Month)"
        lines += ""
        if (monthIncome.isEmpty()) {
            lines += "No income transactions recorded for this month."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Date", "Description", "Wallet", "Recurring", "Allocation / Split", "Amount"),
                rows = buildIncomeLedgerRows(monthIncome)
            )
            lines += ""
        }

        lines += "### Expenses (Selected Month)"
        lines += ""
        if (monthExpenses.isEmpty()) {
            lines += "No expense transactions recorded for this month."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Date", "Description", "Category", "Payment Method", "Wallet", "Bucket", "Class", "Flags", "Amount"),
                rows = buildExpenseLedgerRows(monthExpenses)
            )
            lines += ""
        }

        // 14. Full Historical Transactions Archive (Other Months)
        lines += "## 14. Full Historical Transactions Archive (Other Months)"
        lines += ""
        if (!includeAllTimeHistory) {
            lines += "Excluded by export option (selected month only)."
            lines += ""
        } else if (historicalIncome.isEmpty() && historicalExpenses.isEmpty()) {
            lines += "All recorded transactions fall within $safePeriodLabel (see Section 13 above)."
            lines += ""
        } else {
            lines += "### Historical Income (Other Months)"
            lines += ""
            if (historicalIncome.isEmpty()) {
                lines += "No historical income recorded outside this month."
                lines += ""
            } else {
                lines += buildMarkdownTable(
                    headers = listOf("Date", "Description", "Wallet", "Recurring", "Allocation / Split", "Amount"),
                    rows = buildIncomeLedgerRows(historicalIncome)
                )
                lines += ""
            }

            lines += "### Historical Expenses (Other Months)"
            lines += ""
            if (historicalExpenses.isEmpty()) {
                lines += "No historical expenses recorded outside this month."
                lines += ""
            } else {
                lines += buildMarkdownTable(
                    headers = listOf("Date", "Description", "Category", "Payment Method", "Wallet", "Bucket", "Class", "Flags", "Amount"),
                    rows = buildExpenseLedgerRows(historicalExpenses)
                )
                lines += ""
            }
        }

        // Suggested Analysis Prompt for AI
        lines += "## Suggested Analysis Prompt for AI"
        lines += ""
        lines += "> Analyze my complete Wallet Watch financial report above. Please examine: (1) my net cash flow, true savings rate, and multi-month spending trends vs. 3-month category averages; (2) my recurring expenses & subscription burden (essential vs. Wants, annualized cost, and paused/variable bills); (3) my Wants daily/weekly pacing and category leaks; (4) credit card statement cycles, active installment debt, and upcoming 14-day obligations; (5) Emergency Fund runway against essential burn and sinking fund progress; and (6) 5 concrete, peso-specific adjustments I should make next month."

        return lines.joinToString("\n")
    }

    private fun formatPhp(amount: Double): String {
        val safeCents = FinanceMath.toCents(amount)
        return FinanceMath.formatPhpCurrency(FinanceMath.fromCents(safeCents))
    }

    private fun formatSignedPhp(amount: Double): String {
        val safeCents = FinanceMath.toCents(amount)
        val formatted = FinanceMath.formatPhpCurrency(FinanceMath.fromCents(safeCents))
        return if (safeCents > 0L) "+$formatted" else formatted
    }

    private fun formatPct(part: Double, total: Double): String {
        val partCents = abs(FinanceMath.toCents(part))
        val totalCents = FinanceMath.toCents(total)
        if (totalCents <= 0L) return "0.0%"
        val pct = (partCents.toDouble() / totalCents.toDouble()) * 100.0
        return "${String.format(Locale.US, "%.1f", pct)}%"
    }

    private fun formatCleanNumber(value: Double): String {
        val rounded = value.toLong()
        return if (abs(value - rounded.toDouble()) < 1e-9) {
            rounded.toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    private fun normalizeRecurringToMonthly(rule: RecurringTransaction): Double {
        val freq = rule.frequencyType.lowercase(Locale.US)
        return when {
            freq == "interval" && (rule.intervalDays ?: 0) > 0 -> rule.amount * (30.0 / (rule.intervalDays ?: 30))
            freq == "semi_annual" -> rule.amount / 6.0
            freq == "annual" -> rule.amount / 12.0
            else -> rule.amount
        }
    }

    private fun formatFrequency(rule: RecurringTransaction): String {
        val start = rule.startDate?.take(10)?.takeIf { it.isNotBlank() }
        return when (rule.frequencyType.lowercase(Locale.US)) {
            "flexible_monthly" -> "Flexible Monthly"
            "semi_annual" -> if (start != null) "Semi-Annual (from $start)" else "Semi-Annual"
            "annual" -> if (start != null) "Annual (from $start)" else "Annual"
            "interval" -> {
                val days = rule.intervalDays ?: 0
                val base = if (days > 0) "Every $days days" else "Interval"
                if (start != null) "$base (from $start)" else base
            }
            else -> {
                if (rule.endOfMonth) {
                    "Monthly (End of Month)"
                } else {
                    val dom = rule.dayOfMonth
                    if (dom != null) "Monthly (Day $dom)" else "Monthly"
                }
            }
        }
    }

    private fun formatBillingRule(pm: PaymentMethod): String {
        if (!pm.type.equals("credit", ignoreCase = true)) return "—"
        val cutoff = pm.statementCutoffDay ?: return "Not configured"
        val dueDays = pm.dueDaysAfterCutoff
        val fixedDue = pm.paymentDueDay
        return when {
            dueDays != null -> "Cut-off Day $cutoff · Due +${dueDays}d"
            fixedDue != null -> "Cut-off Day $cutoff · Fixed Due Day $fixedDue"
            else -> "Cut-off Day $cutoff"
        }
    }

    private fun resolveCategoryName(exp: Expense, categoryMap: Map<String, String>): String {
        return exp.categories?.name
            ?: exp.categoryId?.let { categoryMap[it] }
            ?: "Uncategorized"
    }

    private fun resolvePaymentMethodName(exp: Expense, pmMap: Map<String, PaymentMethod>): String {
        return exp.paymentMethods?.label
            ?: exp.paymentMethodId?.let { pmMap[it]?.label }
            ?: "Unassigned"
    }

    private fun resolvePaymentMethodName(rule: RecurringTransaction, pmMap: Map<String, PaymentMethod>): String {
        return rule.paymentMethods?.label
            ?: rule.paymentMethodId?.let { pmMap[it]?.label }
            ?: "Unassigned"
    }

    private fun resolvePaymentMethodType(exp: Expense, pmMap: Map<String, PaymentMethod>): String {
        return exp.paymentMethods?.type
            ?: exp.paymentMethodId?.let { pmMap[it]?.type }
            ?: "unknown"
    }

    private fun resolveExpenseBucket(
        exp: Expense,
        categoryName: String,
        activeVariableBills: List<RecurringTransaction>,
        ruleById: Map<String, RecurringTransaction>,
        utilitiesBudgetActive: Boolean = false
    ): String {
        if (exp.useEmergencyFund) {
            return "Emergency Fund"
        }

        val linkedRuleId = exp.variableBillId?.takeIf { it.isNotBlank() }
            ?: exp.recurringId?.takeIf { it.isNotBlank() }
        if (linkedRuleId != null || FinanceMath.isLinkedRecurringExpense(exp)) {
            val matchedRule = linkedRuleId?.let { ruleById[it] }
            val expClass = if (matchedRule != null) {
                FinanceMath.resolveRecurringExpenseClass(matchedRule)
            } else {
                FinanceMath.resolveExpenseClass(exp.expenseClass, categoryName)
            }
            return if (expClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                "Essential (Recurring)"
            } else {
                "Wants"
            }
        }

        val autoBill = FinanceMath.resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)
        if (autoBill != null) {
            val billClass = FinanceMath.resolveRecurringExpenseClass(autoBill)
            return if (billClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                "Essential (Recurring)"
            } else {
                "Wants"
            }
        }

        if (FinanceMath.isGroceryCategory(categoryName)) {
            return "Grocery Budget"
        }

        if (utilitiesBudgetActive && FinanceMath.isUtilitiesCategory(categoryName)) {
            return "Utilities Budget"
        }

        return "Wants"
    }

    private fun resolveExpenseClassLabel(
        exp: Expense,
        categoryName: String,
        activeVariableBills: List<RecurringTransaction>,
        ruleById: Map<String, RecurringTransaction>
    ): String {
        if (exp.useEmergencyFund) return "Emergency Fund"
        val linkedRuleId = exp.variableBillId?.takeIf { it.isNotBlank() }
            ?: exp.recurringId?.takeIf { it.isNotBlank() }
        if (linkedRuleId != null || FinanceMath.isLinkedRecurringExpense(exp)) {
            val matchedRule = linkedRuleId?.let { ruleById[it] }
            val expClass = if (matchedRule != null) {
                FinanceMath.resolveRecurringExpenseClass(matchedRule)
            } else {
                FinanceMath.resolveExpenseClass(exp.expenseClass, categoryName)
            }
            return if (expClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL) "Essential" else "Non-Essential"
        }
        val autoBill = FinanceMath.resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)
        if (autoBill != null) {
            return if (FinanceMath.resolveRecurringExpenseClass(autoBill) == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                "Essential"
            } else {
                "Non-Essential"
            }
        }
        return "Non-Essential"
    }

    private fun formatExpenseFlags(exp: Expense): String {
        val flags = mutableListOf<String>()
        if (exp.useEmergencyFund) flags += "EF Drawdown"
        if (!exp.variableBillId.isNullOrBlank()) {
            flags += "Variable Bill"
        } else if (exp.isRecurring == true || !exp.recurringId.isNullOrBlank()) {
            flags += "Recurring"
        }
        val idx = exp.installmentIndex
        val total = exp.installmentTotal
        if (idx != null && total != null) {
            flags += "Installment $idx/$total"
        } else if (!exp.installmentGroupId.isNullOrBlank()) {
            flags += "Installment"
        }
        return if (flags.isEmpty()) "One-Time" else flags.joinToString(", ")
    }

    private fun formatTransferSide(
        bucket: String,
        fundId: String?,
        sinkingFundMap: Map<String, SinkingFund>
    ): String {
        val base = BUCKET_LABELS[bucket] ?: bucket
        if (bucket == FinanceMath.BUCKET_SINKING && !fundId.isNullOrBlank()) {
            val sfName = sinkingFundMap[fundId]?.name
            if (!sfName.isNullOrBlank()) return "$base ($sfName)"
        }
        return base
    }

    private fun formatIncomeAllocationLabel(
        inc: Income,
        sinkingFundMap: Map<String, SinkingFund>
    ): String {
        val alloc = FinanceMath.resolveIncomeAllocation(inc)
        if (alloc == FinanceMath.INCOME_ALLOC_SPLIT) {
            val splits = inc.allocationSplits
            if (splits != null) {
                val parts = mutableListOf<String>()
                if (splits.wants > 0.0) parts += "Wants ${formatPhp(splits.wants)}"
                if (splits.grocery > 0.0) parts += "Grocery ${formatPhp(splits.grocery)}"
                if (splits.utilities > 0.0) parts += "Utilities ${formatPhp(splits.utilities)}"
                if (splits.emergency > 0.0) parts += "EF ${formatPhp(splits.emergency)}"
                if (splits.sinking > 0.0) {
                    val sfName = splits.sinkingFundId?.let { sinkingFundMap[it]?.name }
                    val label = if (sfName != null) "Sinking ($sfName)" else "Sinking"
                    parts += "$label ${formatPhp(splits.sinking)}"
                }
                if (splits.nextMonth > 0.0) parts += "Next Month ${formatPhp(splits.nextMonth)}"
                if (parts.isNotEmpty()) {
                    return "Custom Split (${parts.joinToString(", ")})"
                }
            }
            return "Custom Split"
        }

        if (alloc == FinanceMath.INCOME_ALLOC_SINKING) {
            val sfName = inc.sinkingFundId?.let { sinkingFundMap[it]?.name }
            return if (sfName != null) "Sinking Fund ($sfName)" else "Sinking Fund"
        }

        return ALLOCATION_LABELS[alloc] ?: "Unassigned (Decide Later)"
    }

    private fun escapeMdCell(value: String): String {
        return value
            .replace("|", "\\|")
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
    }

    private fun buildMarkdownTable(
        headers: List<String>,
        rows: List<List<String>>
    ): String {
        val headerLine = "| ${headers.joinToString(" | ") { escapeMdCell(it) }} |"
        val sepLine = "| ${headers.joinToString(" | ") { "---" }} |"
        val bodyLines = rows.map { row ->
            "| ${row.joinToString(" | ") { escapeMdCell(it) }} |"
        }
        return (listOf(headerLine, sepLine) + bodyLines).joinToString("\n")
    }

    // =====================================================================
    // v1.8.0 Structured JSON Report & Printable HTML Report
    // =====================================================================

    private val exportJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private fun safeDouble(value: Double): Double = if (value.isFinite()) value else 0.0

    fun buildJsonReport(
        periodLabel: String,
        generatedDate: String,
        plan: BudgetPlanSummary?,
        budgetSettings: BudgetSettings?,
        cashOnHand: CashOnHandSummary?,
        recurring: List<RecurringTransaction> = emptyList(),
        sinkingFunds: List<SinkingFund> = emptyList(),
        monthExpenses: List<Expense> = emptyList(),
        monthIncome: List<Income> = emptyList(),
        categories: List<Category> = emptyList(),
        year: Int? = null,
        month: Int? = null,
        prevPlan: BudgetPlanSummary? = null,
        dashboardSummary: DashboardSummary? = null,
        todaySpent: Double? = null,
        paceSummary: PaceSummary? = null,
        recurringSummary: RecurringSummary? = null,
        wallets: List<Wallet> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        allExpenses: List<Expense>? = null,
        allIncome: List<Income>? = null,
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        bucketTransfers: List<BucketTransfer> = emptyList(),
        creditCardStatements: List<CreditCardStatement>? = null,
        installmentPlans: InstallmentPlanSummary? = null,
        monthCloseout: MonthCloseoutSummary? = null,
        upcomingReminders: List<UpcomingBillReminder>? = null,
        debts: List<Debt> = emptyList(),
        debtPayments: List<DebtPayment> = emptyList(),
        includeAllTimeHistory: Boolean = true
    ): String {
        val safePeriodLabel = periodLabel.trim().ifEmpty { "Selected Period" }
        val safeGeneratedDate = generatedDate.trim().ifEmpty { LocalDate.now().toString() }
        val parsedGen = FinanceMath.parseLocalDate(safeGeneratedDate) ?: LocalDate.now()

        val effectiveYear = year ?: plan?.year ?: parsedGen.year
        val effectiveMonth = (month ?: plan?.month ?: parsedGen.monthValue).coerceIn(1, 12)
        val ymObj = YearMonth.of(effectiveYear, effectiveMonth)
        val monthStartYmd = ymObj.atDay(1).format(FinanceMath.ISO_DATE)
        val monthEndYmd = ymObj.atEndOfMonth().format(FinanceMath.ISO_DATE)

        val settings = budgetSettings ?: plan?.budgetSettings ?: BudgetSettings()
        val safeCash = cashOnHand ?: CashOnHandSummary()
        val thisMonthCash = safeCash.thisMonth
        val allTimeCash = safeCash.allTime

        val effectiveAllExpenses = allExpenses ?: monthExpenses
        val effectiveAllIncome = allIncome ?: monthIncome
        val effectiveBucketTransfers = if (bucketTransfers.isNotEmpty()) {
            bucketTransfers
        } else {
            plan?.monthBucketTransfers.orEmpty()
        }

        val categoryMap = categories.associate { it.id to it.name }
        val walletMap = buildMap {
            wallets.forEach { put(it.id, it.name) }
            dashboardSummary?.walletsData?.forEach { wd ->
                if (!containsKey(wd.wallet.id)) put(wd.wallet.id, wd.wallet.name)
            }
        }
        val paymentMethodMap = paymentMethods.associateBy { it.id }
        val sinkingFundMap = sinkingFunds.associateBy { it.id }
        val ruleById = recurring.associateBy { it.id }
        val activeRecurring = recurring.filter { it.isActive }
        val activeVariableBills = activeRecurring.filter {
            it.type.equals("expense", ignoreCase = true) && it.isVariableBill
        }

        val baseUtilitiesCap = max(0.0, plan?.utilitiesBudget ?: settings.utilitiesBudget)
        val extraUtilitiesIncome = plan?.extraUtilitiesIncome ?: 0.0
        val monthUtilitiesTransferNet = plan?.monthUtilitiesTransferNet ?: 0.0
        val utilitiesBudgetActive = plan?.utilitiesBudgetActive
            ?: (baseUtilitiesCap > 0.0 || extraUtilitiesIncome > 0.0 || monthUtilitiesTransferNet > 0.0)

        val effectiveInstallments = installmentPlans
            ?: FinanceMath.computeInstallmentPlans(effectiveAllExpenses, parsedGen)

        val effectiveCloseout = monthCloseout ?: plan?.let {
            FinanceMath.computeMonthCloseoutSummary(
                plan = it,
                prevPlan = prevPlan,
                bucketTransfers = effectiveBucketTransfers,
                today = parsedGen
            )
        }

        val effectiveCardStatements = creditCardStatements ?: paymentMethods
            .filter { it.type.equals("credit", ignoreCase = true) && it.statementCutoffDay != null }
            .flatMap { card ->
                FinanceMath.listCreditCardStatements(
                    card = card,
                    anchorYear = effectiveYear,
                    anchorMonth = effectiveMonth,
                    expenses = effectiveAllExpenses,
                    today = parsedGen,
                    monthsBack = 2,
                    monthsForward = 1
                )
            }

        val effectiveReminders = upcomingReminders ?: FinanceMath.computeUpcomingBillReminders(
            recurring = recurring,
            paymentMethods = paymentMethods,
            monthExpenses = monthExpenses,
            allExpenses = effectiveAllExpenses,
            variableBillMonths = variableBillMonths,
            today = parsedGen,
            leadDays = 14,
            includeFlexible = true,
            debts = debts
        )

        val monthProjection = FinanceMath.projectCalendarMonth(
            recurring = recurring,
            year = effectiveYear,
            month = effectiveMonth,
            postedExpenses = monthExpenses,
            postedIncome = monthIncome
        )

        val resolvedTodaySpent = todaySpent ?: FinanceMath.computeTodaySpent(
            expenses = effectiveAllExpenses,
            today = parsedGen
        )

        val totalMonthExpenseCents = monthExpenses.sumOf { FinanceMath.toCents(it.amount) }
        val totalMonthExpense = FinanceMath.fromCents(totalMonthExpenseCents)

        val trendWindows = (5 downTo 0).map { offset ->
            val targetYm = ymObj.minusMonths(offset.toLong())
            val label = targetYm.atDay(1).format(MONTH_SHORT_FMT)
            val ymKey = String.format(Locale.US, "%04d-%02d", targetYm.year, targetYm.monthValue)
            label to ymKey
        }
        val trendSeries = if (effectiveAllExpenses.isNotEmpty()) {
            trendWindows.map { (label, ymKey) ->
                val sumCents = effectiveAllExpenses.sumOf { exp ->
                    if (exp.expenseDate.take(7) == ymKey) FinanceMath.toCents(exp.amount) else 0L
                }
                TrendPointExport(label = label, ymKey = ymKey, total = FinanceMath.fromCents(sumCents))
            }
        } else if (dashboardSummary != null && dashboardSummary.trendData.isNotEmpty()) {
            dashboardSummary.trendData.mapIndexed { idx, pt ->
                TrendPointExport(
                    label = pt.label,
                    ymKey = trendWindows.getOrNull(idx)?.second.orEmpty(),
                    total = pt.total
                )
            }
        } else {
            trendWindows.map { (label, ymKey) -> TrendPointExport(label = label, ymKey = ymKey, total = 0.0) }
        }
        val trendLatest = paceSummary?.latest ?: trendSeries.lastOrNull()?.total ?: 0.0
        val trendPrev = paceSummary?.previous ?: if (trendSeries.size >= 2) trendSeries[trendSeries.size - 2].total else 0.0
        val paceDeltaText = paceSummary?.deltaText ?: run {
            if (trendPrev > 0.0) {
                val pct = (((trendLatest - trendPrev) / trendPrev) * 100.0).roundToInt()
                if (pct > 0) "+$pct%" else "$pct%"
            } else if (trendLatest > 0.0) {
                "Active"
            } else {
                "Steady"
            }
        }

        // Category breakdown (selected month)
        val catTotalsCents = linkedMapOf<String, Long>()
        val catCounts = linkedMapOf<String, Int>()
        for (exp in monthExpenses) {
            val catName = resolveCategoryName(exp, categoryMap)
            catTotalsCents[catName] = (catTotalsCents[catName] ?: 0L) + FinanceMath.toCents(exp.amount)
            catCounts[catName] = (catCounts[catName] ?: 0) + 1
        }
        val sortedCats = catTotalsCents.entries.sortedWith(
            compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key }
        )

        val monthExpenseIds = monthExpenses.mapTo(mutableSetOf()) { it.id }
        val monthIncomeIds = monthIncome.mapTo(mutableSetOf()) { it.id }
        val historicalExpenses = effectiveAllExpenses.filter { exp ->
            if (monthExpenseIds.contains(exp.id)) return@filter false
            val d = exp.expenseDate.take(10)
            d < monthStartYmd || d > monthEndYmd
        }
        val historicalIncome = effectiveAllIncome.filter { inc ->
            if (monthIncomeIds.contains(inc.id)) return@filter false
            val d = inc.incomeDate.take(10)
            d < monthStartYmd || d > monthEndYmd
        }

        fun mapExpenseJson(exp: Expense): JsonObject {
            val catName = resolveCategoryName(exp, categoryMap)
            return buildJsonObject {
                put("id", exp.id)
                put("date", exp.expenseDate.take(10))
                put("description", exp.description?.takeIf { it.isNotBlank() } ?: catName)
                put("amount", safeDouble(exp.amount))
                put("category", catName)
                put("category_id", exp.categoryId)
                put("payment_method", resolvePaymentMethodName(exp, paymentMethodMap))
                put("payment_method_type", resolvePaymentMethodType(exp, paymentMethodMap))
                put("payment_method_id", exp.paymentMethodId)
                put("wallet", exp.wallets?.name ?: walletMap[exp.walletId] ?: "Primary Wallet")
                put("wallet_id", exp.walletId)
                put(
                    "bucket",
                    resolveExpenseBucket(exp, catName, activeVariableBills, ruleById, utilitiesBudgetActive)
                )
                put(
                    "expense_class",
                    resolveExpenseClassLabel(exp, catName, activeVariableBills, ruleById)
                )
                put("is_recurring", exp.isRecurring == true || !exp.recurringId.isNullOrBlank())
                put("recurring_id", exp.recurringId)
                put("variable_bill_id", exp.variableBillId)
                put("use_emergency_fund", exp.useEmergencyFund)
                put("sinking_fund_id", exp.sinkingFundId)
                put("installment_group_id", exp.installmentGroupId)
                put("installment_index", exp.installmentIndex)
                put("installment_total", exp.installmentTotal)
            }
        }

        fun mapIncomeJson(inc: Income): JsonObject = buildJsonObject {
            put("id", inc.id)
            put("date", inc.incomeDate.take(10))
            put("description", inc.description?.takeIf { it.isNotBlank() } ?: "Income")
            put("amount", safeDouble(inc.amount))
            put("wallet", inc.wallets?.name ?: walletMap[inc.walletId] ?: "Primary Wallet")
            put("wallet_id", inc.walletId)
            put("is_recurring", !inc.recurringId.isNullOrBlank())
            put("recurring_id", inc.recurringId)
            put("budget_allocation", FinanceMath.resolveIncomeAllocation(inc))
            put("allocation_label", formatIncomeAllocationLabel(inc, sinkingFundMap))
            put("sinking_fund_id", inc.sinkingFundId)
            put(
                "allocation_splits",
                inc.allocationSplits?.let { exportJson.encodeToJsonElement(it) } ?: JsonNull
            )
        }

        fun mapCashPeriodJson(p: com.moneytracker.app.data.model.CashOnHandPeriod): JsonObject = buildJsonObject {
            put("balance", safeDouble(p.balance))
            put("inflow", safeDouble(p.inflow))
            put("outflow", safeDouble(p.outflow))
            put("posted_inflow", safeDouble(p.postedInflow))
            put("posted_outflow", safeDouble(p.postedOutflow))
            put("unposted_recurring_inflow", safeDouble(p.unpostedRecurringInflow))
            put("unposted_recurring_outflow", safeDouble(p.unpostedRecurringOutflow))
            put("has_unposted_recurring", p.hasUnpostedRecurring)
        }

        val root = buildJsonObject {
            put("schema_version", "2.6.0-ai")
            put("app", "Money Tracker (Wallet Watch)")
            put("period_label", safePeriodLabel)
            put("generated_date", safeGeneratedDate)
            put("year", effectiveYear)
            put("month", effectiveMonth)
            put("period_start", monthStartYmd)
            put("period_end", monthEndYmd)
            put("currency", "PHP")
            put("include_all_time_history", includeAllTimeHistory)
            put(
                "dashboard",
                buildJsonObject {
                    put("period_income", safeDouble(if (thisMonthCash.inflow != 0.0) thisMonthCash.inflow else dashboardSummary?.periodIncome ?: 0.0))
                    put("period_posted_income", safeDouble(thisMonthCash.postedInflow))
                    put("period_scheduled_income", safeDouble(thisMonthCash.unpostedRecurringInflow))
                    put("period_expenses", safeDouble(if (thisMonthCash.postedOutflow != 0.0) thisMonthCash.postedOutflow else dashboardSummary?.periodExpenses ?: totalMonthExpense))
                    put("today_spent", safeDouble(resolvedTodaySpent))
                    put("all_time_income", safeDouble(dashboardSummary?.allTotalIncome ?: allTimeCash.postedInflow))
                    put("all_time_expenses", safeDouble(dashboardSummary?.allTotalExpenses ?: allTimeCash.postedOutflow))
                    put("all_time_net_balance", safeDouble(dashboardSummary?.netBalance ?: allTimeCash.balance))
                    put(
                        "spending_pace",
                        buildJsonObject {
                            put("latest", safeDouble(trendLatest))
                            put("previous", safeDouble(trendPrev))
                            put("delta_text", paceDeltaText)
                        }
                    )
                    put(
                        "trend_6_months",
                        buildJsonArray {
                            trendSeries.forEach { pt ->
                                add(
                                    buildJsonObject {
                                        put("label", pt.label)
                                        put("ym_key", pt.ymKey)
                                        put("total", safeDouble(pt.total))
                                    }
                                )
                            }
                        }
                    )
                    put(
                        "category_breakdown",
                        buildJsonArray {
                            sortedCats.forEach { (catName, cents) ->
                                val count = catCounts[catName] ?: 0
                                add(
                                    buildJsonObject {
                                        put("category_name", catName)
                                        put("amount", FinanceMath.fromCents(cents))
                                        put("count", count)
                                    }
                                )
                            }
                        }
                    )
                    put(
                        "wallets_summary",
                        buildJsonArray {
                            dashboardSummary?.walletsData.orEmpty().forEach { wd ->
                                add(
                                    buildJsonObject {
                                        put("id", wd.wallet.id)
                                        put("name", wd.wallet.name)
                                        put("period_income", safeDouble(wd.periodIncome))
                                        put("period_expenses", safeDouble(wd.periodExpenses))
                                        put("period_net", safeDouble(wd.periodNet))
                                        put("all_time_income", safeDouble(wd.totalIncome))
                                        put("all_time_expenses", safeDouble(wd.totalExpenses))
                                        put("all_time_balance", safeDouble(wd.balance))
                                    }
                                )
                            }
                        }
                    )
                }
            )
            put(
                "cash_on_hand",
                buildJsonObject {
                    put("this_month", mapCashPeriodJson(thisMonthCash))
                    put("all_time", mapCashPeriodJson(allTimeCash))
                }
            )
            put(
                "budget_plan",
                if (plan != null) {
                    buildJsonObject {
                        put("year", plan.year)
                        put("month", plan.month)
                        put("planned_income", safeDouble(plan.plannedIncome))
                        put("posted_income", safeDouble(plan.postedIncome))
                        put("unposted_recurring_income", safeDouble(plan.unpostedRecurringIncome))
                        put("committed_essentials", safeDouble(plan.committedEssentials))
                        put("sinking_fund_monthly", safeDouble(plan.sinkingFundMonthly))
                        put("grocery_budget", safeDouble(plan.effectiveGroceryBudget))
                        put("grocery_spent", safeDouble(plan.grocerySpent))
                        put("grocery_remaining", safeDouble(plan.groceryRemaining))
                        put("utilities_budget_active", plan.utilitiesBudgetActive)
                        put("utilities_budget", safeDouble(plan.effectiveUtilitiesBudget))
                        put("utilities_spent", safeDouble(plan.utilitiesSpent))
                        put("utilities_remaining", safeDouble(plan.utilitiesRemaining))
                        put("money_left_to_allocate", safeDouble(plan.moneyLeftToAllocate))
                        put("emergency_allocation", safeDouble(plan.emergencyAllocation))
                        put("settled_emergency_balance", safeDouble(plan.settledEmergencyBalance))
                        put("projected_emergency_balance", safeDouble(plan.projectedEmergencyBalance))
                        put("wants_allowance", safeDouble(plan.wantsAllowance))
                        put("wants_committed_and_spent", safeDouble(plan.wantsCommittedAndSpent))
                        put("wants_left_month", safeDouble(plan.wantsLeftMonth))
                        put("wants_per_day", safeDouble(plan.wantsPerDay))
                        put("wants_per_week", safeDouble(plan.wantsPerWeek))
                        put("today_safe_budget", safeDouble(plan.todaySafeBudget))
                        put("wants_spent_today", safeDouble(plan.wantsSpentToday))
                        put("today_wants_remaining", safeDouble(plan.todayWantsRemaining))
                    }
                } else {
                    JsonNull
                }
            )
            put("budget_settings", exportJson.encodeToJsonElement(settings))
            put(
                "month_closeout",
                if (effectiveCloseout != null) {
                    buildJsonObject {
                        put("year", effectiveCloseout.year)
                        put("month", effectiveCloseout.month)
                        put("unsettled_variable_bill_count", effectiveCloseout.unsettledVariableBillCount)
                        put("projected_ef_remaining", safeDouble(effectiveCloseout.projectedEfRemaining))
                        put("is_ready_to_close", effectiveCloseout.isReadyToClose)
                        put(
                            "sweepable_leftovers",
                            buildJsonObject {
                                put("grocery", safeDouble(effectiveCloseout.sweepableLeftovers.grocery))
                                put("utilities", safeDouble(effectiveCloseout.sweepableLeftovers.utilities))
                                put("wants", safeDouble(effectiveCloseout.sweepableLeftovers.wants))
                                put("total", safeDouble(effectiveCloseout.sweepableLeftovers.total))
                            }
                        )
                    }
                } else {
                    JsonNull
                }
            )
            put(
                "recurring",
                buildJsonObject {
                    put("active_count", activeRecurring.size)
                    put("total_count", recurring.size)
                    put(
                        "summary",
                        if (recurringSummary != null) {
                            buildJsonObject {
                                put("active_count", recurringSummary.activeCount)
                                put("total_count", recurringSummary.totalCount)
                                put("monthly_income", safeDouble(recurringSummary.monthlyIncome))
                                put("monthly_expenses", safeDouble(recurringSummary.monthlyExpenses))
                                put("next_due_date", recurringSummary.nextDueDate)
                            }
                        } else {
                            JsonNull
                        }
                    )
                    put("rules", exportJson.encodeToJsonElement(recurring))
                    put(
                        "flexible_checklist",
                        buildJsonArray {
                            monthProjection.flexibleItems.forEach { fl ->
                                add(
                                    buildJsonObject {
                                        put("rule_id", fl.rule.id)
                                        put("name", fl.rule.description ?: fl.rule.categories?.name ?: "Flexible Item")
                                        put("type", fl.rule.type)
                                        put("target_amount", safeDouble(fl.rule.amount))
                                        put("posted_this_month", safeDouble(fl.postedThisMonth))
                                        put("is_settled", fl.isSettledThisMonth)
                                    }
                                )
                            }
                        }
                    )
                }
            )
            put(
                "credit_cards",
                buildJsonObject {
                    put(
                        "payment_methods",
                        buildJsonArray {
                            paymentMethods.forEach { pm ->
                                add(
                                    buildJsonObject {
                                        put("id", pm.id)
                                        put("label", pm.label)
                                        put("type", pm.type)
                                        put("statement_cutoff_day", pm.statementCutoffDay)
                                        put("due_days_after_cutoff", pm.dueDaysAfterCutoff)
                                        put("payment_due_day", pm.paymentDueDay)
                                    }
                                )
                            }
                        }
                    )
                    put(
                        "statements",
                        buildJsonArray {
                            effectiveCardStatements.forEach { s ->
                                add(
                                    buildJsonObject {
                                        put("card_id", s.cardId)
                                        put("card_label", s.cardLabel)
                                        put("statement_key", s.statementKey)
                                        put("label", s.label)
                                        put("status", s.status)
                                        put("due_date_ymd", s.dueDateYmd)
                                        put("is_paid", s.isPaid)
                                        put("total_amount", safeDouble(s.totalAmount))
                                        put("transaction_count", s.transactionCount)
                                        put(
                                            "transactions",
                                            buildJsonArray {
                                                s.transactions.forEach { add(mapExpenseJson(it)) }
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    )
                }
            )
            put(
                "installments",
                buildJsonObject {
                    put("active_count", effectiveInstallments.activeCount)
                    put("total_monthly_commitment", safeDouble(effectiveInstallments.totalMonthlyCommitment))
                    put("total_remaining_balance", safeDouble(effectiveInstallments.totalRemainingBalance))
                    put(
                        "active_plans",
                        buildJsonArray {
                            effectiveInstallments.activePlans.forEach { p ->
                                add(
                                    buildJsonObject {
                                        put("group_id", p.groupId)
                                        put("title", p.title)
                                        put("total_months", p.totalMonths)
                                        put("paid_count", p.paidCount)
                                        put("remaining_count", p.remainingCount)
                                        put("monthly_amount", safeDouble(p.monthlyAmount))
                                        put("remaining_balance", safeDouble(p.remainingBalance))
                                        put("next_due_date", p.nextDueDate)
                                        put("end_date", p.endDate)
                                    }
                                )
                            }
                        }
                    )
                }
            )
            put("sinking_funds", exportJson.encodeToJsonElement(sinkingFunds))
            put("bucket_transfers", exportJson.encodeToJsonElement(effectiveBucketTransfers))
            put("debts", exportJson.encodeToJsonElement(debts))
            put("debt_payments", exportJson.encodeToJsonElement(debtPayments))
            put(
                "upcoming_reminders",
                buildJsonArray {
                    effectiveReminders.forEach { r ->
                        add(
                            buildJsonObject {
                                put("id", r.id)
                                put("kind", r.kind)
                                put("title", r.title)
                                put("amount", safeDouble(r.amount))
                                put("due_date_ymd", r.dueDateYmd)
                                put("days_until_due", r.daysUntilDue)
                                put("is_overdue", r.isOverdue)
                                put("debt_id", r.debtId)
                            }
                        )
                    }
                }
            )
            put("categories", exportJson.encodeToJsonElement(categories))
            put("wallets", exportJson.encodeToJsonElement(wallets))
            put(
                "ledgers",
                buildJsonObject {
                    put("selected_month_income", buildJsonArray { monthIncome.forEach { add(mapIncomeJson(it)) } })
                    put("selected_month_expenses", buildJsonArray { monthExpenses.forEach { add(mapExpenseJson(it)) } })
                    put(
                        "historical_income",
                        buildJsonArray {
                            if (includeAllTimeHistory) historicalIncome.forEach { add(mapIncomeJson(it)) }
                        }
                    )
                    put(
                        "historical_expenses",
                        buildJsonArray {
                            if (includeAllTimeHistory) historicalExpenses.forEach { add(mapExpenseJson(it)) }
                        }
                    )
                }
            )
        }

        return exportJson.encodeToString(JsonObject.serializer(), root)
    }

    private val BOLD_MD_REGEX = Regex("""\*\*([^*]+)\*\*""")
    private val CODE_MD_REGEX = Regex("""`([^`]+)`""")
    private val UNORDERED_LIST_REGEX = Regex("""^[-*]\s+""")
    private val ORDERED_LIST_REGEX = Regex("""^\d+\.\s+""")
    private val TABLE_SEP_CELL_REGEX = Regex("""^:?-{3,}:?$""")

    private fun escapeHtml(value: String): String {
        return buildString(value.length + 16) {
            for (ch in value) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }

    private fun formatInlineMarkdownHtml(rawText: String): String {
        var safe = escapeHtml(rawText)
        safe = safe.replace("\\|", "|")
        safe = BOLD_MD_REGEX.replace(safe) { m -> "<strong>${m.groupValues[1]}</strong>" }
        safe = CODE_MD_REGEX.replace(safe) { m -> "<code>${m.groupValues[1]}</code>" }
        return safe
    }

    private fun splitMarkdownTableRow(line: String): List<String> {
        val trimmed = line.trim()
        val inner = trimmed.removePrefix("|").removeSuffix("|")
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < inner.length) {
            if (inner[i] == '\\' && i + 1 < inner.length && inner[i + 1] == '|') {
                current.append('|')
                i += 2
            } else if (inner[i] == '|') {
                cells.add(current.toString().trim())
                current.setLength(0)
                i += 1
            } else {
                current.append(inner[i])
                i += 1
            }
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun isMarkdownTableSeparator(line: String): Boolean {
        val cells = splitMarkdownTableRow(line)
        return cells.isNotEmpty() && cells.all { TABLE_SEP_CELL_REGEX.matches(it) }
    }

    /**
     * Converts a Markdown financial report into a self-contained, XSS-safe, print-ready HTML document.
     * Exact parity with web `buildAiFinancePrintHtml`.
     */
    fun buildPrintHtmlReport(
        markdown: String,
        title: String = "Money Tracker AI Finance Report"
    ): String {
        val safeTitle = escapeHtml(title.trim().ifEmpty { "Money Tracker AI Finance Report" })
        val rawLines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val htmlParts = mutableListOf<String>()

        var i = 0
        while (i < rawLines.size) {
            val trimmed = rawLines[i].trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            if (trimmed.startsWith("### ")) {
                htmlParts.add("<h3>${formatInlineMarkdownHtml(trimmed.substring(4))}</h3>")
                i++
                continue
            }
            if (trimmed.startsWith("## ")) {
                htmlParts.add("<h2>${formatInlineMarkdownHtml(trimmed.substring(3))}</h2>")
                i++
                continue
            }
            if (trimmed.startsWith("# ")) {
                htmlParts.add("<h1>${formatInlineMarkdownHtml(trimmed.substring(2))}</h1>")
                i++
                continue
            }

            if (trimmed.startsWith("> ")) {
                val quoteLines = mutableListOf<String>()
                while (i < rawLines.size && rawLines[i].trim().startsWith("> ")) {
                    quoteLines.add(formatInlineMarkdownHtml(rawLines[i].trim().substring(2)))
                    i++
                }
                htmlParts.add("<blockquote>${quoteLines.joinToString("<br/>")}</blockquote>")
                continue
            }

            if (
                trimmed.startsWith("|") &&
                i + 1 < rawLines.size &&
                rawLines[i + 1].trim().startsWith("|") &&
                isMarkdownTableSeparator(rawLines[i + 1])
            ) {
                val headers = splitMarkdownTableRow(trimmed)
                i += 2
                val bodyRows = mutableListOf<List<String>>()
                while (i < rawLines.size && rawLines[i].trim().startsWith("|")) {
                    bodyRows.add(splitMarkdownTableRow(rawLines[i]))
                    i++
                }
                val thead = "<thead><tr>${
                    headers.joinToString("") { "<th>${formatInlineMarkdownHtml(it)}</th>" }
                }</tr></thead>"
                val tbody = "<tbody>${
                    bodyRows.joinToString("") { row ->
                        "<tr>${
                            headers.indices.joinToString("") { idx ->
                                "<td>${formatInlineMarkdownHtml(row.getOrNull(idx).orEmpty())}</td>"
                            }
                        }</tr>"
                    }
                }</tbody>"
                htmlParts.add("<table>$thead$tbody</table>")
                continue
            }

            if (UNORDERED_LIST_REGEX.containsMatchIn(trimmed)) {
                val items = mutableListOf<String>()
                while (i < rawLines.size && UNORDERED_LIST_REGEX.containsMatchIn(rawLines[i].trim())) {
                    val content = UNORDERED_LIST_REGEX.replaceFirst(rawLines[i].trim(), "")
                    items.add("<li>${formatInlineMarkdownHtml(content)}</li>")
                    i++
                }
                htmlParts.add("<ul>${items.joinToString("")}</ul>")
                continue
            }

            if (ORDERED_LIST_REGEX.containsMatchIn(trimmed)) {
                val items = mutableListOf<String>()
                while (i < rawLines.size && ORDERED_LIST_REGEX.containsMatchIn(rawLines[i].trim())) {
                    val content = ORDERED_LIST_REGEX.replaceFirst(rawLines[i].trim(), "")
                    items.add("<li>${formatInlineMarkdownHtml(content)}</li>")
                    i++
                }
                htmlParts.add("<ol>${items.joinToString("")}</ol>")
                continue
            }

            htmlParts.add("<p>${formatInlineMarkdownHtml(trimmed)}</p>")
            i++
        }

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <title>$safeTitle</title>
              <style>
                @page { size: letter; margin: 14mm 14mm 16mm 14mm; }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 24px 28px;
                  background: #ffffff;
                  color: #111827;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
                  font-size: 11.5pt;
                  line-height: 1.5;
                }
                h1 {
                  margin: 0 0 10px 0;
                  padding-bottom: 10px;
                  border-bottom: 2px solid #059669;
                  font-size: 18pt;
                  font-weight: 700;
                  color: #064e3b;
                }
                h2 {
                  margin: 20px 0 8px 0;
                  padding-bottom: 4px;
                  border-bottom: 1px solid #d1d5db;
                  font-size: 13pt;
                  font-weight: 700;
                  color: #065f46;
                  page-break-after: avoid;
                  break-after: avoid;
                }
                h3 {
                  margin: 14px 0 6px 0;
                  font-size: 10.5pt;
                  font-weight: 700;
                  color: #1f2937;
                  page-break-after: avoid;
                  break-after: avoid;
                }
                p { margin: 6px 0 10px 0; }
                ul, ol { margin: 6px 0 12px 0; padding-left: 20px; }
                li { margin: 3px 0; }
                blockquote {
                  margin: 8px 0 12px 0;
                  padding: 10px 14px;
                  border-left: 3px solid #059669;
                  background: #f0fdf4;
                  color: #14532d;
                  border-radius: 0 6px 6px 0;
                  font-size: 10.5pt;
                }
                code {
                  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
                  font-size: 0.9em;
                  background: #f3f4f6;
                  padding: 1px 4px;
                  border-radius: 4px;
                }
                table {
                  width: 100%;
                  border-collapse: collapse;
                  margin: 8px 0 14px 0;
                  font-size: 9.5pt;
                }
                thead { display: table-header-group; }
                tr { page-break-inside: avoid; break-inside: avoid; }
                th, td {
                  border: 1px solid #d1d5db;
                  padding: 6px 8px;
                  text-align: left;
                  vertical-align: top;
                }
                th { background: #f3f4f6; font-weight: 700; color: #111827; }
                tbody tr:nth-child(even) td { background: #fafafa; }
                @media print {
                  body { padding: 0; }
                  a { color: inherit; text-decoration: none; }
                }
              </style>
            </head>
            <body>
            ${htmlParts.joinToString("\n")}
            </body>
            </html>
        """.trimIndent()
    }
}
