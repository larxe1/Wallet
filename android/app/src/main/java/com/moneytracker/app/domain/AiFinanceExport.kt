package com.moneytracker.app.domain

import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.PriorMonthAutoSweep
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

object AiFinanceExport {

    private val ALLOCATION_LABELS: Map<String, String> = mapOf(
        FinanceMath.INCOME_ALLOC_BUDGET to "Monthly Budget",
        FinanceMath.INCOME_ALLOC_WANTS to "Wants",
        FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
        FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency Fund",
        FinanceMath.INCOME_ALLOC_SINKING to "Sinking Fund",
        FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
        FinanceMath.INCOME_ALLOC_EXCLUDE to "Unassigned (Decide Later)",
        FinanceMath.INCOME_ALLOC_SPLIT to "Custom Split"
    )

    private val TARGET_LABELS: Map<String, String> = mapOf(
        "wants" to "Wants",
        "grocery" to "Grocery",
        "emergency" to "Emergency Fund",
        "sinking" to "Sinking Fund",
        "next_month" to "Next Month"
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
        categories: List<Category> = emptyList()
    ): String {
        val safePeriodLabel = periodLabel.trim().ifEmpty { "Selected Period" }
        val safeGeneratedDate = generatedDate.trim().ifEmpty { LocalDate.now().toString() }
        val settings = budgetSettings ?: plan?.budgetSettings ?: BudgetSettings()
        val safeCash = cashOnHand ?: CashOnHandSummary()
        val thisMonthCash = safeCash.thisMonth
        val allTimeCash = safeCash.allTime

        val categoryMap = categories.associate { it.id to it.name }
        val sinkingFundMap = sinkingFunds.associateBy { it.id }

        val activeRecurring = recurring.filter { it.isActive }
        val ruleById = activeRecurring.associateBy { it.id }
        val activeVariableBills = activeRecurring.filter {
            it.type.equals("expense", ignoreCase = true) && it.isVariableBill
        }

        val lines = mutableListOf<String>()

        // Header & Settings
        lines += "# Wallet Watch — AI Financial Snapshot ($safePeriodLabel)"
        lines += ""
        lines += "- **Generated Date:** $safeGeneratedDate"

        val efMode = settings.emergencyMode.trim().lowercase(Locale.US)
        val efValue = max(0.0, settings.emergencyValue)
        val efModeDesc = if (efMode == "fixed") {
            "Fixed ${formatPhp(efValue)} / month"
        } else {
            "${formatCleanNumber(efValue)}% of Left to Allocate"
        }
        val baseGroceryCap = max(0.0, plan?.groceryBudget ?: settings.groceryBudget)
        val defaultSpilloverWants = max(0.0, settings.defaultSpilloverWantsPct)
        val efTarget = max(0.0, settings.emergencyTarget)

        lines += "- **Emergency Fund Rule:** $efModeDesc"
        lines += "- **Base Grocery Budget Cap:** ${formatPhp(baseGroceryCap)}"
        lines += "- **Default Spillover / Auto-Sweep Split:** ${formatCleanNumber(defaultSpilloverWants)}% Wants / ${formatCleanNumber(max(0.0, 100.0 - defaultSpilloverWants))}% Emergency Fund"
        lines += "- **Emergency Fund Target:** ${if (efTarget > 0.0) formatPhp(efTarget) else "Not set"}"
        lines += ""

        // 1. Cash on Hand Summary
        lines += "## 1. Cash on Hand Summary"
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

        // 2. Monthly Budget Waterfall
        val plannedIncome = plan?.plannedIncome ?: 0.0
        val postedIncome = plan?.postedIncome ?: 0.0
        val unpostedRecurringIncome = plan?.unpostedRecurringIncome ?: 0.0
        val priorMonthCarryover = plan?.priorMonthCarryover ?: 0.0
        val committedEssentials = plan?.committedEssentials ?: 0.0
        val postedEssentialExpenses = plan?.postedEssentialExpenses ?: 0.0
        val essentialRecurringUnposted = plan?.essentialRecurringUnposted ?: 0.0
        val essentialVariableBillsReserved = plan?.essentialVariableBillsReserved ?: 0.0
        val sinkingFundMonthly = plan?.sinkingFundMonthly ?: 0.0

        val extraGroceryIncome = plan?.extraGroceryIncome ?: 0.0
        val effectiveGroceryBudget = if (plan != null && (plan.effectiveGroceryBudget > 0.0 || plan.groceryBudget > 0.0 || extraGroceryIncome > 0.0)) {
            if (plan.effectiveGroceryBudget > 0.0) plan.effectiveGroceryBudget else baseGroceryCap + extraGroceryIncome
        } else {
            baseGroceryCap + extraGroceryIncome
        }
        val grocerySpent = plan?.grocerySpent ?: 0.0
        val groceryRemaining = plan?.groceryRemaining ?: (effectiveGroceryBudget - grocerySpent)
        val groceryOverage = plan?.groceryOverage ?: max(0.0, grocerySpent - effectiveGroceryBudget)

        val moneyLeftToAllocate = plan?.moneyLeftToAllocate ?: 0.0
        val baseEmergencyAllocation = plan?.baseEmergencyAllocation ?: 0.0
        val emergencyAllocation = plan?.emergencyAllocation ?: 0.0
        val autoSweep = plan?.priorMonthAutoSweep ?: PriorMonthAutoSweep()

        val extraWantsIncome = plan?.extraWantsIncome ?: 0.0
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
            if (priorMonthCarryover > 0.0) {
                add("Carryover ${formatPhp(priorMonthCarryover)}")
            }
        }.joinToString(" · ")

        val groceryCapNotes = if (extraGroceryIncome > 0.0) {
            "Base ${formatPhp(baseGroceryCap)} + Extra ${formatPhp(extraGroceryIncome)}"
        } else {
            "Base monthly cap"
        }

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
            ),
            listOf(
                "Left to Allocate",
                formatPhp(moneyLeftToAllocate),
                "Planned Income - Essentials - Sinking - Base Grocery Cap"
            ),
            listOf(
                "Emergency Fund Allocation",
                formatPhp(emergencyAllocation),
                "Base ${formatPhp(baseEmergencyAllocation)}${if (autoSweep.toEmergency > 0.0) " + Auto-Sweep ${formatPhp(autoSweep.toEmergency)}" else ""}"
            )
        )

        if (autoSweep.total > 0.0) {
            waterfallRows += listOf(
                "Prior-Month Auto-Sweep",
                formatPhp(autoSweep.total),
                "To Wants ${formatPhp(autoSweep.toWants)} · To Emergency Fund ${formatPhp(autoSweep.toEmergency)}"
            )
        }

        val wantsAllowanceNotes = buildList {
            if (extraWantsIncome > 0.0) add("+${formatPhp(extraWantsIncome)} extra Wants")
            if (autoSweep.toWants > 0.0) add("+${formatPhp(autoSweep.toWants)} auto-sweep")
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

        lines += "## 2. Monthly Budget Waterfall"
        lines += ""
        lines += buildMarkdownTable(listOf("Line Item", "Amount", "Notes"), waterfallRows)
        lines += ""

        // 3. Extra, Windfall & Unassigned Income
        lines += "## 3. Extra, Windfall & Unassigned Income"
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

        // 4. Emergency Fund Health & Runway
        lines += "## 4. Emergency Fund Health & Runway"
        lines += ""

        val startingEfBalance = settings.emergencyCurrentBalance
        val allTimeDirectEf = plan?.allTimeDirectEmergencyIncome ?: 0.0
        val monthDirectEf = plan?.monthDirectEmergencyIncome ?: 0.0
        val monthEfSpent = plan?.monthEmergencyFundSpent ?: 0.0
        val allTimeEfSpent = plan?.allTimeEmergencyFundSpent ?: 0.0
        val effectiveEfBalance = plan?.effectiveEmergencyBalance
            ?: (startingEfBalance + allTimeDirectEf - allTimeEfSpent)

        val monthlyEssentialBurn = committedEssentials + baseGroceryCap
        val runwayMonths = if (monthlyEssentialBurn > 0.0) effectiveEfBalance / monthlyEssentialBurn else null
        val efFundedPct = if (efTarget > 0.0) (effectiveEfBalance / efTarget) * 100.0 else null

        lines += buildMarkdownTable(
            headers = listOf("Metric", "Value"),
            rows = listOf(
                listOf("Starting / Base EF Balance", formatPhp(startingEfBalance)),
                listOf(
                    "Direct EF Deposits (All Time)",
                    "${formatPhp(allTimeDirectEf)}${if (monthDirectEf > 0.0) " (${formatPhp(monthDirectEf)} this month)" else ""}"
                ),
                listOf("EF Drawdowns (This Month)", formatPhp(monthEfSpent)),
                listOf("EF Drawdowns (All Time)", formatPhp(allTimeEfSpent)),
                listOf("Current EF Balance", formatPhp(effectiveEfBalance)),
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
                    "${formatPhp(monthlyEssentialBurn)} (Essentials ${formatPhp(committedEssentials)} + Grocery Cap ${formatPhp(baseGroceryCap)})"
                ),
                listOf(
                    "Estimated Runway in Months",
                    if (runwayMonths != null) {
                        "${String.format(Locale.US, "%.1f", runwayMonths)} months"
                    } else {
                        "N/A (₱0.00 monthly essential burn)"
                    }
                )
            )
        )
        lines += ""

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

        // 5. Category Spending Breakdown & Bucket Mapping
        lines += "## 5. Category Spending Breakdown & Bucket Mapping"
        lines += ""

        data class CatAgg(
            val categoryName: String,
            var cents: Long = 0L,
            var count: Int = 0,
            val buckets: LinkedHashSet<String> = linkedSetOf()
        )

        val catTotalsMap = linkedMapOf<String, CatAgg>()
        var totalMonthExpenseCents = 0L
        for (exp in monthExpenses) {
            val cents = FinanceMath.toCents(exp.amount)
            totalMonthExpenseCents += cents
            val catName = exp.categories?.name
                ?: exp.categoryId?.let { categoryMap[it] }
                ?: "Uncategorized"
            val bucket = resolveExpenseBucket(exp, catName, activeVariableBills, ruleById)
            val agg = catTotalsMap.getOrPut(catName) { CatAgg(catName) }
            agg.cents += cents
            agg.count += 1
            agg.buckets += bucket
        }

        val categoryRows = catTotalsMap.values.sortedWith(
            compareByDescending<CatAgg> { it.cents }.thenBy { it.categoryName }
        )

        if (categoryRows.isEmpty()) {
            lines += "No expenses recorded for this month."
            lines += ""
        } else {
            val totalMonthExpense = FinanceMath.fromCents(totalMonthExpenseCents)
            lines += buildMarkdownTable(
                headers = listOf("Category", "Amount", "% of Total", "Count", "Bucket"),
                rows = categoryRows.map { row ->
                    val amt = FinanceMath.fromCents(row.cents)
                    listOf(
                        row.categoryName,
                        formatPhp(amt),
                        formatPct(amt, totalMonthExpense),
                        row.count.toString(),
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

        // 6. Recurring Commitments & Variable Bills
        lines += "## 6. Recurring Commitments & Variable Bills"
        lines += ""

        val vbStatusByRuleId = plan?.variableBills.orEmpty().associateBy { it.rule.id }
        if (activeRecurring.isEmpty()) {
            lines += "No active recurring commitments."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Name", "Type", "Frequency", "Amount / Cap", "Classification", "Variable Bill Status"),
                rows = activeRecurring.map { rule ->
                    val isIncome = rule.type.equals("income", ignoreCase = true)
                    val vb = vbStatusByRuleId[rule.id]
                    val name = rule.description?.takeIf { it.isNotBlank() }
                        ?: rule.categories?.name
                        ?: rule.categoryId?.let { categoryMap[it] }
                        ?: if (isIncome) "Recurring Income" else "Recurring Expense"
                    val classification = when {
                        isIncome -> "Income"
                        FinanceMath.resolveRecurringExpenseClass(rule) == FinanceMath.EXPENSE_CLASS_ESSENTIAL -> "Essential"
                        else -> "Wants / Non-Essential"
                    }
                    val vbStatusText = when {
                        rule.isVariableBill && !isIncome -> {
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
                        }
                        else -> "Fixed"
                    }
                    listOf(
                        name,
                        if (isIncome) "Income" else "Expense",
                        formatFrequency(rule),
                        formatPhp(rule.amount),
                        classification,
                        vbStatusText
                    )
                }
            )
            lines += ""
        }

        // 7. Sinking Funds
        lines += "## 7. Sinking Funds"
        lines += ""

        data class SinkingRow(
            val name: String,
            val target: Double,
            val saved: Double,
            val remaining: Double,
            val targetDate: String,
            val monthlySetAside: Double
        )

        val planSinking = plan?.sinkingFundContributions.orEmpty()
        val activeSinkingRows = if (planSinking.isNotEmpty()) {
            planSinking.map { c ->
                SinkingRow(
                    name = c.fund.name,
                    target = c.fund.targetAmount,
                    saved = c.effectiveSaved,
                    remaining = c.remainingAmount,
                    targetDate = c.fund.targetDate.ifBlank { "—" },
                    monthlySetAside = c.monthlySetAside
                )
            }
        } else {
            sinkingFunds.filter { it.isActive }.map { f ->
                SinkingRow(
                    name = f.name,
                    target = f.targetAmount,
                    saved = f.savedAmount,
                    remaining = max(0.0, f.targetAmount - f.savedAmount),
                    targetDate = f.targetDate.ifBlank { "—" },
                    monthlySetAside = f.monthlyOverride ?: 0.0
                )
            }
        }

        if (activeSinkingRows.isEmpty()) {
            lines += "No active sinking funds."
            lines += ""
        } else {
            lines += buildMarkdownTable(
                headers = listOf("Goal", "Target", "Saved", "Remaining", "Target Date", "Monthly Set-Aside"),
                rows = activeSinkingRows.map { sf ->
                    listOf(
                        sf.name,
                        formatPhp(sf.target),
                        formatPhp(sf.saved),
                        formatPhp(sf.remaining),
                        sf.targetDate,
                        formatPhp(sf.monthlySetAside)
                    )
                }
            )
            lines += ""
        }

        // 8. Month Transactions Ledger
        lines += "## 8. Month Transactions Ledger"
        lines += ""

        lines += "### Income"
        lines += ""
        if (monthIncome.isEmpty()) {
            lines += "No income transactions recorded for this month."
            lines += ""
        } else {
            val sortedIncome = monthIncome.sortedByDescending { it.incomeDate }
            lines += buildMarkdownTable(
                headers = listOf("Date", "Description", "Allocation / Split", "Amount"),
                rows = sortedIncome.map { inc ->
                    listOf(
                        inc.incomeDate.take(10).ifBlank { "—" },
                        inc.description?.takeIf { it.isNotBlank() } ?: "Income",
                        formatIncomeAllocationLabel(inc, sinkingFundMap),
                        formatPhp(inc.amount)
                    )
                }
            )
            lines += ""
        }

        lines += "### Expenses"
        lines += ""
        if (monthExpenses.isEmpty()) {
            lines += "No expense transactions recorded for this month."
            lines += ""
        } else {
            val sortedExpenses = monthExpenses.sortedByDescending { it.expenseDate }
            lines += buildMarkdownTable(
                headers = listOf("Date", "Description", "Category", "Bucket / Tag", "Amount"),
                rows = sortedExpenses.map { exp ->
                    val catName = exp.categories?.name
                        ?: exp.categoryId?.let { categoryMap[it] }
                        ?: "Uncategorized"
                    val bucket = resolveExpenseBucket(exp, catName, activeVariableBills, ruleById)
                    listOf(
                        exp.expenseDate.take(10).ifBlank { "—" },
                        exp.description?.takeIf { it.isNotBlank() } ?: catName,
                        catName,
                        bucket,
                        formatPhp(exp.amount)
                    )
                }
            )
            lines += ""
        }

        // 9. Suggested Prompt for Gemini
        lines += "## Suggested Prompt for Gemini"
        lines += ""
        lines += "> Analyze my Wallet Watch snapshot above. Please review: (1) my net cash flow and true savings rate (base budget vs extra/windfall allocations), (2) my Emergency Fund health and runway months against my monthly essential burn, (3) any subscription or Wants category spending leaks, and (4) 3 concrete, peso-specific adjustments I should make next month (caps, variable bills, sinking funds, or unassigned cash)."

        return lines.joinToString("\n")
    }

    private fun formatPhp(amount: Double): String {
        val safeCents = FinanceMath.toCents(amount)
        return FinanceMath.formatPhpCurrency(FinanceMath.fromCents(safeCents))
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

    private fun formatFrequency(rule: RecurringTransaction): String {
        return when (rule.frequencyType.lowercase(Locale.US)) {
            "flexible_monthly" -> "Flexible Monthly"
            "semi_annual" -> "Semi-Annual"
            "annual" -> "Annual"
            "interval" -> {
                val days = rule.intervalDays ?: 0
                if (days > 0) "Every $days days" else "Interval"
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

    private fun resolveExpenseBucket(
        exp: Expense,
        categoryName: String,
        activeVariableBills: List<RecurringTransaction>,
        ruleById: Map<String, RecurringTransaction>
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

        return "Wants"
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
}
