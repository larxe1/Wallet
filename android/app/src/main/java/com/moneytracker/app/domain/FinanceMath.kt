package com.moneytracker.app.domain

import com.moneytracker.app.data.model.AutoSweepItem
import com.moneytracker.app.data.model.BackupRestorePlan
import com.moneytracker.app.data.model.BackupRestoreTablePlan
import com.moneytracker.app.data.model.BackupValidationResult
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetBreakdownItem
import com.moneytracker.app.data.model.BudgetForecast
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CalendarMonthProjection
import com.moneytracker.app.data.model.CashOnHandPeriod
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryAverage
import com.moneytracker.app.data.model.CategoryCapStatus
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategorySpend
import com.moneytracker.app.data.model.CreditCardStatement
import com.moneytracker.app.data.model.DashboardSummary
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.EmergencyDirectItem
import com.moneytracker.app.data.model.EmergencyFundSpentItem
import com.moneytracker.app.data.model.EmergencySourceItem
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.ExtraAllocationItem
import com.moneytracker.app.data.model.FlexiblePendingItem
import com.moneytracker.app.data.model.ForecastMonth
import com.moneytracker.app.data.model.GlobalSearchFilters
import com.moneytracker.app.data.model.GlobalSearchResult
import com.moneytracker.app.data.model.GroupSplitCalculation
import com.moneytracker.app.data.model.GroupSplitDebtDraft
import com.moneytracker.app.data.model.GroupSplitMode
import com.moneytracker.app.data.model.GroupSplitParticipantInput
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.InstallmentPlan
import com.moneytracker.app.data.model.InstallmentPlanSummary
import com.moneytracker.app.data.model.MonthCloseoutScorecard
import com.moneytracker.app.data.model.MonthCloseoutSummary
import com.moneytracker.app.data.model.MonthComparisonPill
import com.moneytracker.app.data.model.MonthComparisonResult
import com.moneytracker.app.data.model.NetCashPosition
import com.moneytracker.app.data.model.OtherCashItem
import com.moneytracker.app.data.model.PaceDeltaTone
import com.moneytracker.app.data.model.PaceSummary
import com.moneytracker.app.data.model.ParsedStatementRow
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PriorMonthAutoSweep
import com.moneytracker.app.data.model.RecurringSummary
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundContribution
import com.moneytracker.app.data.model.SinkingFundSpentItem
import com.moneytracker.app.data.model.StatementCsvParseResult
import com.moneytracker.app.data.model.SweepableLeftovers
import com.moneytracker.app.data.model.TrendPoint
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.VariableBillStatus
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.model.WalletDashboardData
import com.moneytracker.app.data.model.WantsCategoryItem
import com.moneytracker.app.data.model.WantsTodayItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class DefaultCategorySeed(
    val name: String,
    val icon: String,
    val sortOrder: Int
)

object FinanceMath {

    /** Month floor: December 2026 (1-based month = 12). */
    const val MIN_YEAR: Int = 2026
    const val MIN_MONTH: Int = 12
    const val LEDGER_START_DATE: String = "2026-12-01"

    const val EXPENSE_CLASS_ESSENTIAL = "essential"
    const val EXPENSE_CLASS_NON_ESSENTIAL = "non_essential"

    val ESSENTIAL_CATEGORY_NAMES: Set<String> = setOf(
        "bills",
        "rent",
        "loan",
        "grocery",
        "healthcare",
        "transportation"
    )

    val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val MONTH_SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM", Locale.US)
    private val YMD_PREFIX_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

    val WALLET_COLOR_PRESETS: List<Pair<String, String>> = listOf(
        "#28C991" to "Emerald",
        "#8E7CF8" to "Electric Violet",
        "#38BDF8" to "Sky Blue",
        "#C8F865" to "Chartreuse",
        "#F0B44A" to "Amber",
        "#F06478" to "Rose",
        "#14B8A6" to "Teal"
    )

    val DEFAULT_CATEGORIES: List<DefaultCategorySeed> = listOf(
        DefaultCategorySeed("Rent", "home", 1),
        DefaultCategorySeed("Restaurant", "restaurant", 2),
        DefaultCategorySeed("Grocery", "grocery", 3),
        DefaultCategorySeed("Subscription", "subscription", 4),
        DefaultCategorySeed("Transportation", "transit", 5),
        DefaultCategorySeed("Work/School", "work", 6),
        DefaultCategorySeed("Bills", "bills", 7),
        DefaultCategorySeed("Household Items", "household", 8),
        DefaultCategorySeed("Technology", "tech", 9),
        DefaultCategorySeed("Healthcare", "health", 10),
        DefaultCategorySeed("Service", "service", 11),
        DefaultCategorySeed("Clothing", "clothing", 12)
    )

    const val INCOME_ALLOC_EXCLUDE = "exclude"
    const val INCOME_ALLOC_BUDGET = "budget"
    const val INCOME_ALLOC_WANTS = "wants"
    const val INCOME_ALLOC_EMERGENCY = "emergency"
    const val INCOME_ALLOC_SINKING = "sinking"
    const val INCOME_ALLOC_SPLIT = "split"
    const val INCOME_ALLOC_GROCERY = "grocery"
    const val INCOME_ALLOC_UTILITIES = "utilities"
    const val INCOME_ALLOC_NEXT_MONTH = "next_month"

    val INCOME_ALLOCATIONS: Set<String> = setOf(
        INCOME_ALLOC_EXCLUDE,
        INCOME_ALLOC_BUDGET,
        INCOME_ALLOC_WANTS,
        INCOME_ALLOC_EMERGENCY,
        INCOME_ALLOC_SINKING,
        INCOME_ALLOC_SPLIT,
        INCOME_ALLOC_GROCERY,
        INCOME_ALLOC_UTILITIES,
        INCOME_ALLOC_NEXT_MONTH
    )

    const val BUCKET_EMERGENCY = "emergency"
    const val BUCKET_GROCERY = "grocery"
    const val BUCKET_UTILITIES = "utilities"
    const val BUCKET_WANTS = "wants"
    const val BUCKET_SINKING = "sinking"
    const val BUCKET_MONTHLY_EF_PLAN = "monthly_ef_plan"

    const val WANTS_SWEEP_SPLIT_50_50 = "split_50_50"
    const val WANTS_SWEEP_EMERGENCY_100 = "emergency_100"
    const val WANTS_SWEEP_WANTS_100 = "wants_100"
    const val WANTS_SWEEP_MANUAL = "manual"

    val WANTS_SWEEP_MODES: Set<String> = setOf(
        WANTS_SWEEP_SPLIT_50_50,
        WANTS_SWEEP_EMERGENCY_100,
        WANTS_SWEEP_WANTS_100,
        WANTS_SWEEP_MANUAL
    )

    fun normalizeWantsSweepMode(value: String?): String {
        val raw = value?.trim()?.lowercase(Locale.US)
        return if (raw != null && raw in WANTS_SWEEP_MODES) raw else WANTS_SWEEP_SPLIT_50_50
    }

    data class NormalizedAllocationSplitsCents(
        val wantsCents: Long,
        val groceryCents: Long,
        val utilitiesCents: Long,
        val emergencyCents: Long,
        val sinkingCents: Long,
        val sinkingFundId: String?,
        val nextMonthCents: Long,
        val remainderCents: Long
    )

    fun normalizeAllocationSplitsCents(
        splits: IncomeAllocationSplits?,
        totalAmountCents: Long
    ): NormalizedAllocationSplitsCents {
        val safeTotal = max(0L, totalAmountCents)
        var remaining = safeTotal
        fun takeCapped(raw: Double?): Long {
            val wanted = max(0L, toCents(raw ?: 0.0))
            val taken = min(wanted, remaining)
            remaining -= taken
            return taken
        }
        val wantsCents = takeCapped(splits?.wants)
        val groceryCents = takeCapped(splits?.grocery)
        val utilitiesCents = takeCapped(splits?.utilities)
        val emergencyCents = takeCapped(splits?.emergency)
        val sinkingCents = takeCapped(splits?.sinking)
        val nextMonthCents = takeCapped(splits?.nextMonth)
        val cleanFundId = if (sinkingCents > 0L) {
            splits?.sinkingFundId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        return NormalizedAllocationSplitsCents(
            wantsCents = wantsCents,
            groceryCents = groceryCents,
            utilitiesCents = utilitiesCents,
            emergencyCents = emergencyCents,
            sinkingCents = sinkingCents,
            sinkingFundId = cleanFundId,
            nextMonthCents = nextMonthCents,
            remainderCents = remaining
        )
    }


    fun normalizeAllocationSplits(
        splits: IncomeAllocationSplits?,
        totalAmount: Double
    ): IncomeAllocationSplits {
        val c = normalizeAllocationSplitsCents(splits, toCents(totalAmount))
        return IncomeAllocationSplits(
            wants = fromCents(c.wantsCents),
            grocery = fromCents(c.groceryCents),
            utilities = fromCents(c.utilitiesCents),
            emergency = fromCents(c.emergencyCents),
            sinking = fromCents(c.sinkingCents),
            sinkingFundId = c.sinkingFundId,
            nextMonth = fromCents(c.nextMonthCents)
        )
    }


    fun resolveUniqueVariableBillForCategory(
        categoryId: String?,
        activeVariableBills: List<RecurringTransaction>
    ): RecurringTransaction? {
        val cleanCatId = categoryId?.takeIf { it.isNotBlank() } ?: return null
        val matches = activeVariableBills.filter {
            it.isActive &&
                it.type.equals("expense", ignoreCase = true) &&
                it.isVariableBill &&
                it.categoryId == cleanCatId
        }
        return if (matches.size == 1) matches.first() else null
    }

    fun resolveIncomeAllocation(income: Income): String {
        val raw = income.budgetAllocation?.trim()?.lowercase(Locale.US)
        if (raw != null && raw in INCOME_ALLOCATIONS) {
            return raw
        }
        return if (!income.recurringId.isNullOrBlank()) {
            INCOME_ALLOC_BUDGET
        } else {
            INCOME_ALLOC_EXCLUDE
        }
    }

    fun matchesRecurringIncomeRow(income: Income, rule: RecurringTransaction): Boolean {
        if (!income.recurringId.isNullOrBlank()) {
            return income.recurringId == rule.id
        }
        val ruleDesc = rule.description?.trim()?.lowercase(Locale.US).orEmpty()
        val incDesc = income.description?.trim()?.lowercase(Locale.US).orEmpty()
        if (ruleDesc.isEmpty() || incDesc.isEmpty() || ruleDesc != incDesc) {
            return false
        }
        return toCents(income.amount) == toCents(rule.amount)
    }

    fun toCents(value: Double): Long {
        val safe = if (value.isFinite()) value else 0.0
        return (safe * 100.0).roundToLong()
    }

    fun fromCents(cents: Long): Double = cents / 100.0

    fun isGroceryCategory(categoryName: String?): Boolean {
        val normalized = categoryName?.trim()?.lowercase(Locale.US) ?: return false
        return normalized == "grocery" || normalized == "groceries"
    }

    fun isUtilitiesCategory(categoryName: String?): Boolean {
        val normalized = categoryName?.trim()?.lowercase(Locale.US) ?: return false
        return normalized == "bills" || normalized == "bill" || normalized == "utilities" || normalized == "utility"
    }

    fun isLinkedRecurringExpense(exp: Expense?): Boolean {
        if (exp == null) return false
        return exp.isRecurring == true ||
            !exp.recurringId.isNullOrBlank() ||
            !exp.variableBillId.isNullOrBlank()
    }

    fun isSinkingFundExpense(exp: Expense?): Boolean {
        if (exp == null) return false
        return !exp.useEmergencyFund && !exp.sinkingFundId.isNullOrBlank()
    }

    fun isEssentialExpense(exp: Expense, categoryName: String? = exp.categories?.name): Boolean {
        if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return false
        return isLinkedRecurringExpense(exp) &&
            resolveExpenseClass(exp.expenseClass, categoryName) == EXPENSE_CLASS_ESSENTIAL
    }

    fun isGroceryBudgetExpense(exp: Expense, categoryName: String? = exp.categories?.name): Boolean {
        if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return false
        return !isLinkedRecurringExpense(exp) && isGroceryCategory(categoryName)
    }

    fun isUtilitiesBudgetExpense(exp: Expense, categoryName: String? = exp.categories?.name): Boolean {
        if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return false
        return !isLinkedRecurringExpense(exp) && isUtilitiesCategory(categoryName)
    }

    fun matchesRecurringExpenseRow(exp: Expense, rule: RecurringTransaction): Boolean {
        if (!exp.variableBillId.isNullOrBlank() || !exp.recurringId.isNullOrBlank()) {
            return exp.variableBillId == rule.id || exp.recurringId == rule.id
        }
        val ruleDesc = rule.description?.trim()?.lowercase(Locale.US).orEmpty()
        val expDesc = exp.description?.trim()?.lowercase(Locale.US).orEmpty()
        if (ruleDesc.isEmpty() || expDesc.isEmpty() || ruleDesc != expDesc) {
            return false
        }
        if (rule.isVariableBill) {
            return rule.categoryId == null || exp.categoryId == null || exp.categoryId == rule.categoryId
        }
        return toCents(exp.amount) == toCents(rule.amount)
    }

    fun defaultExpenseClassForCategory(categoryName: String?): String {
        val normalized = categoryName?.trim()?.lowercase(Locale.US) ?: return EXPENSE_CLASS_NON_ESSENTIAL
        return if (normalized in ESSENTIAL_CATEGORY_NAMES) {
            EXPENSE_CLASS_ESSENTIAL
        } else {
            EXPENSE_CLASS_NON_ESSENTIAL
        }
    }

    fun resolveExpenseClass(expenseClass: String?, categoryName: String?): String {
        val normalized = expenseClass?.trim()?.lowercase(Locale.US)
        if (normalized == EXPENSE_CLASS_ESSENTIAL || normalized == EXPENSE_CLASS_NON_ESSENTIAL) {
            return normalized
        }
        return defaultExpenseClassForCategory(categoryName)
    }

    fun resolveRecurringExpenseClass(rule: RecurringTransaction): String {
        val normalized = rule.expenseClass?.trim()?.lowercase(Locale.US)
        if (normalized == EXPENSE_CLASS_ESSENTIAL || normalized == EXPENSE_CLASS_NON_ESSENTIAL) {
            return normalized
        }
        val catName = rule.categories?.name
        return if (!catName.isNullOrBlank()) {
            defaultExpenseClassForCategory(catName)
        } else {
            EXPENSE_CLASS_ESSENTIAL
        }
    }

    fun isBeforeMonthFloor(year: Int, month: Int): Boolean {
        return year < MIN_YEAR || (year == MIN_YEAR && month < MIN_MONTH)
    }

    fun clampToMonthFloor(year: Int, month: Int): Pair<Int, Int> {
        return if (isBeforeMonthFloor(year, month)) {
            MIN_YEAR to MIN_MONTH
        } else {
            year to month.coerceIn(1, 12)
        }
    }

    /** Returns the single primary wallet (first wallet sorted by sortOrder). */
    fun primaryWallet(wallets: List<Wallet>): Wallet? {
        return wallets.minByOrNull { it.sortOrder }
    }

    fun formatPhpCurrency(
        amount: Double,
        compact: Boolean = false,
        masked: Boolean = false
    ): String {
        if (masked) return "••••••"
        val safeVal = if (amount.isFinite()) amount else 0.0
        val sign = if (safeVal < 0.0) "-" else ""
        val absVal = abs(safeVal)

        if (compact) {
            return when {
                absVal >= 1_000_000_000.0 -> "${sign}₱${formatCompactDecimal(absVal / 1_000_000_000.0)}B"
                absVal >= 1_000_000.0 -> "${sign}₱${formatCompactDecimal(absVal / 1_000_000.0)}M"
                absVal >= 1_000.0 -> "${sign}₱${formatCompactDecimal(absVal / 1_000.0)}K"
                else -> {
                    val fmt = DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.US))
                    "${sign}₱${fmt.format(absVal)}"
                }
            }
        }

        val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
        return "${sign}₱${fmt.format(absVal)}"
    }

    private fun formatCompactDecimal(value: Double): String {
        val rounded = (value * 10.0).roundToInt() / 10.0
        val fmt = DecimalFormat("0.#", DecimalFormatSymbols(Locale.US))
        return fmt.format(rounded)
    }

    fun parseLocalDate(dateStr: String?): LocalDate? {
        if (dateStr.isNullOrBlank()) return null
        val trimmed = dateStr.trim()
        val match = YMD_PREFIX_REGEX.find(trimmed) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    fun formatDateDisplay(dateStr: String?, pattern: String = "MMM dd, yyyy"): String {
        val date = parseLocalDate(dateStr) ?: return ""
        return date.format(DateTimeFormatter.ofPattern(pattern, Locale.US))
    }

    fun getOrdinalDay(day: Int): String {
        val num = max(1, day)
        val mod100 = num % 100
        if (mod100 in 11..13) return "${num}th"
        return when (num % 10) {
            1 -> "${num}st"
            2 -> "${num}nd"
            3 -> "${num}rd"
            else -> "${num}th"
        }
    }

    fun monthsInclusive(from: YearMonth, to: YearMonth): Int {
        val diff = (to.year - from.year) * 12 + (to.monthValue - from.monthValue)
        return max(1, diff + 1)
    }

    /**
     * Formats payment method labels identically to web Settings.jsx.
     */
    fun formatPaymentMethodLabel(
        type: String,
        details: String,
        bank: String = "",
        network: String = "Visa"
    ): String {
        val trimmedDetails = details.trim()
        return when (type.lowercase(Locale.US)) {
            "credit" -> {
                val bankPart = bank.trim().let { if (it.isNotEmpty()) "$it " else "" }
                "Credit • $bankPart${network.trim()} $trimmedDetails".trim()
            }
            "debit" -> "Debit ($trimmedDetails)"
            else -> trimmedDetails
        }
    }

    /**
     * Splits a single expense payload into N monthly installment rows (N in 2..60).
     * If months <= 1, returns the unmodified base payload in a single-element list.
     */
    fun buildInstallmentBatch(base: ExpenseInsert, months: Int): List<ExpenseInsert> {
        if (months <= 1) return listOf(base)
        val count = months.coerceIn(2, 60)
        val startDate = parseLocalDate(base.expenseDate) ?: LocalDate.now()
        val baseDesc = base.description?.trim().orEmpty().ifBlank { "Expense" }
        val groupId = base.installmentGroupId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        return List(count) { index ->
            val installmentDate = startDate.plusMonths(index.toLong()).format(ISO_DATE)
            base.copy(
                description = "$baseDesc (Installment ${index + 1}/$count)",
                expenseDate = installmentDate,
                installmentGroupId = groupId,
                installmentIndex = index + 1,
                installmentTotal = count,
                clientRequestId = UUID.randomUUID().toString()
            )
        }
    }

    /**
     * Safe arithmetic expression evaluator for Quick Log / Expense / Income calculator keypad.
     */
    fun evaluateCalcExpression(expression: String): Double? {
        val normalized = expression
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace(",", "")
            .trim()
        if (normalized.isEmpty()) return null

        val parser = CalcParser(normalized)
        val value = parser.parseExpression() ?: return null
        parser.skipWhitespace()
        if (!parser.isAtEnd()) return null
        if (!value.isFinite()) return null
        return if (value == -0.0) 0.0 else value
    }

    private data class TermResult(val value: Double, val wasPercent: Boolean)

    private class CalcParser(private val input: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= input.length

        fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseExpression(): Double? {
            var left = parseTerm()?.value ?: return null
            while (true) {
                skipWhitespace()
                if (isAtEnd()) break
                val op = input[pos]
                if (op != '+' && op != '-') break
                pos++
                val right = parseTerm() ?: return null
                val rhsValue = if (right.wasPercent) left * right.value else right.value
                left = if (op == '+') left + rhsValue else left - rhsValue
            }
            return left
        }

        private fun parseTerm(): TermResult? {
            val first = parseUnary() ?: return null
            var left = first.value
            var isPurePercent = first.wasPercent

            while (true) {
                skipWhitespace()
                if (isAtEnd()) break
                val op = input[pos]
                if (op != '*' && op != '/') break
                pos++
                val right = parseUnary() ?: return null
                isPurePercent = false
                if (op == '*') {
                    left *= right.value
                } else {
                    if (right.value == 0.0) return null
                    left /= right.value
                }
            }
            return TermResult(left, isPurePercent)
        }

        private fun parseUnary(): TermResult? {
            skipWhitespace()
            if (isAtEnd()) return null
            return when (input[pos]) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-' -> {
                    pos++
                    val inner = parseUnary() ?: return null
                    TermResult(-inner.value, inner.wasPercent)
                }
                else -> parsePrimaryWithPostfix()
            }
        }

        private fun parsePrimaryWithPostfix(): TermResult? {
            skipWhitespace()
            if (isAtEnd()) return null
            var value = if (input[pos] == '(') {
                pos++
                val inside = parseExpression() ?: return null
                skipWhitespace()
                if (isAtEnd() || input[pos] != ')') return null
                pos++
                inside
            } else {
                parseNumber() ?: return null
            }

            var hasPercent = false
            while (true) {
                skipWhitespace()
                if (!isAtEnd() && input[pos] == '%') {
                    pos++
                    value /= 100.0
                    hasPercent = true
                } else {
                    break
                }
            }
            return TermResult(value, hasPercent)
        }

        private fun parseNumber(): Double? {
            skipWhitespace()
            val start = pos
            var hasDigit = false
            var hasDot = false
            while (pos < input.length) {
                val c = input[pos]
                when {
                    c.isDigit() -> {
                        hasDigit = true
                        pos++
                    }
                    c == '.' && !hasDot -> {
                        hasDot = true
                        pos++
                    }
                    else -> break
                }
            }
            if (!hasDigit) return null
            return input.substring(start, pos).toDoubleOrNull()
        }
    }

    /**
     * Returns true if [rule] has started on or before (year, month 1..12).
     * Null/blank/unparseable start_date is treated as already started.
     */
    fun isRecurringStartedForMonth(
        rule: RecurringTransaction,
        year: Int,
        month: Int
    ): Boolean {
        val start = parseLocalDate(rule.startDate) ?: return true
        val safeMonth = month.coerceIn(1, 12)
        return (year * 12 + safeMonth) >= (start.year * 12 + start.monthValue)
    }

    /**
     * Returns true if [rule] has ended strictly before (year, month 1..12).
     * Null/blank/unparseable end_date is treated as ongoing.
     */
    fun isRecurringEndedForMonth(
        rule: RecurringTransaction,
        year: Int,
        month: Int
    ): Boolean {
        val end = parseLocalDate(rule.endDate) ?: return false
        val safeMonth = month.coerceIn(1, 12)
        return (year * 12 + safeMonth) > (end.year * 12 + end.monthValue)
    }

    /**
     * Returns all fixed calendar occurrence dates for a single active recurring rule in (year, month 1..12).
     * flexible_monthly returns an empty list (no fixed calendar day).
     */
    fun getRecurringOccurrencesInMonth(
        rule: RecurringTransaction,
        year: Int,
        month: Int
    ): List<LocalDate> {
        if (!rule.isActive) return emptyList()
        val safeMonth = month.coerceIn(1, 12)
        val end = parseLocalDate(rule.endDate)
        if (end != null && isRecurringEndedForMonth(rule, year, safeMonth)) {
            return emptyList()
        }
        val ym = YearMonth.of(year, safeMonth)
        val daysInMonth = ym.lengthOfMonth()
        val freq = rule.frequencyType.lowercase(Locale.US)

        if (freq == "flexible_monthly") {
            return emptyList()
        }

        if (freq == "interval") {
            val startDate = parseLocalDate(rule.startDate) ?: return emptyList()
            val intervalDays = rule.intervalDays ?: return emptyList()
            if (intervalDays <= 0) return emptyList()
            val step = max(1, intervalDays).toLong()
            val monthStart = ym.atDay(1)
            val occurrences = mutableListOf<LocalDate>()
            var cursor = startDate
            var safety = 0
            while (cursor.isBefore(monthStart) && safety < 20000) {
                cursor = cursor.plusDays(step)
                safety++
            }
            while (cursor.year == year && cursor.monthValue == safeMonth && safety < 20000) {
                if (end == null || !cursor.isAfter(end)) {
                    occurrences.add(cursor)
                }
                cursor = cursor.plusDays(step)
                safety++
            }
            return occurrences
        }

        if (freq == "semi_annual" || freq == "annual") {
            val stepMonths = if (freq == "semi_annual") 6 else 12
            val anchor = parseLocalDate(rule.startDate) ?: return emptyList()
            val monthsDiff = (year - anchor.year) * 12 + (safeMonth - anchor.monthValue)
            if (monthsDiff < 0 || monthsDiff % stepMonths != 0) return emptyList()
            val desiredDay = max(1, rule.dayOfMonth ?: anchor.dayOfMonth)
            val clampedDay = if (rule.endOfMonth) daysInMonth else min(desiredDay, daysInMonth)
            val occ = LocalDate.of(year, safeMonth, clampedDay)
            return if (end != null && occ.isAfter(end)) emptyList() else listOf(occ)
        }

        // Default: monthly
        val desiredDay = max(1, rule.dayOfMonth ?: 1)
        val clampedDay = if (rule.endOfMonth) daysInMonth else min(desiredDay, daysInMonth)
        val occ = LocalDate.of(year, safeMonth, clampedDay)
        val start = parseLocalDate(rule.startDate)
        if (start != null && occ.isBefore(start)) {
            return emptyList()
        }
        if (end != null && occ.isAfter(end)) {
            return emptyList()
        }
        return listOf(occ)
    }

    private fun suppressPostedOccurrences(
        occurrences: List<LocalDate>,
        postedDateStrings: List<String>
    ): List<LocalDate> {
        if (occurrences.isEmpty() || postedDateStrings.isEmpty()) return occurrences
        val remainingPosted = postedDateStrings.toMutableList()
        val unmatched = mutableListOf<LocalDate>()

        for (occ in occurrences) {
            val occStr = occ.format(ISO_DATE)
            val idx = remainingPosted.indexOf(occStr)
            if (idx >= 0) {
                remainingPosted.removeAt(idx)
            } else {
                unmatched.add(occ)
            }
        }

        return if (remainingPosted.size >= unmatched.size) {
            emptyList()
        } else {
            unmatched.drop(remainingPosted.size)
        }
    }

    private fun isYmdInMonth(ymd: String?, year: Int, month: Int): Boolean {
        val parsed = parseLocalDate(ymd) ?: return false
        return parsed.year == year && parsed.monthValue == month.coerceIn(1, 12)
    }

    private fun matchesFlexibleDateInMonth(
        recurringOccurrenceDate: String?,
        fallbackDate: String,
        year: Int,
        month: Int,
        monthStart: String,
        monthEnd: String
    ): Boolean {
        if (!recurringOccurrenceDate.isNullOrBlank()) {
            return isYmdInMonth(recurringOccurrenceDate, year, month)
        }
        val d = fallbackDate.take(10)
        return d >= monthStart && d <= monthEnd
    }

    private fun filterRemainingRecurringOccurrences(
        occurrences: List<LocalDate>,
        explicitOccurrenceDates: List<String>,
        fallbackPostedDates: List<String>
    ): List<LocalDate> {
        if (occurrences.isEmpty()) return emptyList()
        val remainingExplicit = explicitOccurrenceDates.map { it.take(10) }.toMutableList()
        val remainingFallback = fallbackPostedDates.map { it.take(10) }.toMutableList()

        val afterDirectFilter = mutableListOf<LocalDate>()
        for (occ in occurrences) {
            val occYmd = occ.format(ISO_DATE)
            val explicitIdx = remainingExplicit.indexOf(occYmd)
            if (explicitIdx >= 0) {
                remainingExplicit.removeAt(explicitIdx)
                continue
            }
            afterDirectFilter.add(occ)
        }

        return suppressPostedOccurrences(afterDirectFilter, remainingFallback)
    }

    /**
     * Full calendar projection for (year, month 1..12):
     * - Supports monthly (with endOfMonth & leap/30-day clamping), interval, semi_annual, annual
     * - Suppresses projected occurrences when an actual posted expense/income with matching recurring_id
     *   (or variable_bill_id for expenses) already exists in that (year, month)
     * - Returns flexible_monthly rules separately in [CalendarMonthProjection.flexibleItems]
     */
    fun projectCalendarMonth(
        recurring: List<RecurringTransaction>,
        year: Int,
        month: Int,
        postedExpenses: List<Expense> = emptyList(),
        postedIncome: List<Income> = emptyList()
    ): CalendarMonthProjection {
        val safeMonth = month.coerceIn(1, 12)
        val ym = YearMonth.of(year, safeMonth)
        val monthStart = ym.atDay(1).format(ISO_DATE)
        val monthEnd = ym.atEndOfMonth().format(ISO_DATE)

        val monthExp = postedExpenses.filter {
            val d = it.expenseDate.take(10)
            d >= monthStart && d <= monthEnd
        }
        val monthInc = postedIncome.filter {
            val d = it.incomeDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        val projectedExpenses = mutableListOf<Expense>()
        val projectedIncome = mutableListOf<Income>()
        val flexibleItems = mutableListOf<FlexiblePendingItem>()

        recurring
            .filter { it.isActive }
            .forEach { rule ->
                val freq = rule.frequencyType.lowercase(Locale.US)
                val isIncome = rule.type.equals("income", ignoreCase = true)

                if (freq == "flexible_monthly") {
                    if (!isRecurringStartedForMonth(rule, year, safeMonth) ||
                        isRecurringEndedForMonth(rule, year, safeMonth)
                    ) return@forEach
                    if (isIncome) {
                        val matched = postedIncome.filter { inc ->
                            matchesRecurringIncomeRow(inc, rule) &&
                                matchesFlexibleDateInMonth(
                                    recurringOccurrenceDate = inc.recurringOccurrenceDate,
                                    fallbackDate = inc.incomeDate,
                                    year = year,
                                    month = safeMonth,
                                    monthStart = monthStart,
                                    monthEnd = monthEnd
                                )
                        }
                        flexibleItems.add(
                            FlexiblePendingItem(
                                rule = rule,
                                postedThisMonth = matched.sumOf { it.amount },
                                isSettledThisMonth = matched.isNotEmpty()
                            )
                        )
                    } else {
                        val matched = postedExpenses.filter { exp ->
                            !exp.useEmergencyFund &&
                                !isSinkingFundExpense(exp) &&
                                (exp.recurringId == rule.id || exp.variableBillId == rule.id) &&
                                matchesFlexibleDateInMonth(
                                    recurringOccurrenceDate = exp.recurringOccurrenceDate,
                                    fallbackDate = exp.expenseDate,
                                    year = year,
                                    month = safeMonth,
                                    monthStart = monthStart,
                                    monthEnd = monthEnd
                                )
                        }
                        flexibleItems.add(
                            FlexiblePendingItem(
                                rule = rule,
                                postedThisMonth = matched.sumOf { it.amount },
                                isSettledThisMonth = matched.isNotEmpty()
                            )
                        )
                    }
                    return@forEach
                }

                val occurrences = getRecurringOccurrencesInMonth(rule, year, safeMonth)
                if (occurrences.isEmpty()) return@forEach

                val remaining = if (isIncome) {
                    val explicitOccDates = postedIncome
                        .filter { matchesRecurringIncomeRow(it, rule) }
                        .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                    val fallbackDates = monthInc
                        .filter { matchesRecurringIncomeRow(it, rule) && it.recurringOccurrenceDate.isNullOrBlank() }
                        .map { it.incomeDate.take(10) }
                    filterRemainingRecurringOccurrences(
                        occurrences = occurrences,
                        explicitOccurrenceDates = explicitOccDates,
                        fallbackPostedDates = fallbackDates
                    )
                } else {
                    val explicitOccDates = postedExpenses
                        .filter {
                            !it.useEmergencyFund &&
                                !isSinkingFundExpense(it) &&
                                (it.recurringId == rule.id || it.variableBillId == rule.id)
                        }
                        .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                    val fallbackDates = monthExp
                        .filter {
                            !it.useEmergencyFund &&
                                !isSinkingFundExpense(it) &&
                                (it.recurringId == rule.id || it.variableBillId == rule.id) &&
                                it.recurringOccurrenceDate.isNullOrBlank()
                        }
                        .map { it.expenseDate.take(10) }
                    filterRemainingRecurringOccurrences(
                        occurrences = occurrences,
                        explicitOccurrenceDates = explicitOccDates,
                        fallbackPostedDates = fallbackDates
                    )
                }
                remaining.forEachIndexed { idx, occDate ->
                    val dateStr = occDate.format(ISO_DATE)
                    if (isIncome) {
                        projectedIncome.add(
                            Income(
                                id = "proj-${rule.id}-$idx",
                                userId = rule.userId,
                                walletId = rule.walletId,
                                amount = rule.amount,
                                description = rule.description,
                                incomeDate = dateStr,
                                recurringId = rule.id,
                                budgetAllocation = INCOME_ALLOC_BUDGET,
                                wallets = rule.wallets,
                                isProjected = true
                            )
                        )
                    } else {
                        projectedExpenses.add(
                            Expense(
                                id = "proj-${rule.id}-$idx",
                                userId = rule.userId,
                                walletId = rule.walletId,
                                categoryId = rule.categoryId,
                                paymentMethodId = rule.paymentMethodId,
                                amount = rule.amount,
                                description = rule.description,
                                expenseDate = dateStr,
                                isRecurring = true,
                                recurringId = rule.id,
                                expenseClass = resolveRecurringExpenseClass(rule),
                                variableBillId = if (rule.isVariableBill) rule.id else null,
                                wallets = rule.wallets,
                                categories = rule.categories,
                                paymentMethods = rule.paymentMethods,
                                isProjected = true
                            )
                        )
                    }
                }
            }

        return CalendarMonthProjection(
            projectedExpenses = projectedExpenses,
            projectedIncome = projectedIncome,
            flexibleItems = flexibleItems
        )
    }


    /**
     * Backwards-compatible wrapper returning projected expenses and income for a target month.
     */
    fun projectRecurringForMonth(
        recurring: List<RecurringTransaction>,
        year: Int,
        month: Int,
        postedExpenses: List<Expense> = emptyList(),
        postedIncome: List<Income> = emptyList()
    ): Pair<List<Expense>, List<Income>> {
        val projection = projectCalendarMonth(
            recurring = recurring,
            year = year,
            month = month,
            postedExpenses = postedExpenses,
            postedIncome = postedIncome
        )
        return projection.projectedExpenses to projection.projectedIncome
    }

    /**
     * Computes the next due date for a recurring transaction on or after [today], or null if past [endDate].
     * Exact parity with web budgetMath.js.
     */
    fun computeNextRecurringDate(
        item: RecurringTransaction,
        today: LocalDate = LocalDate.now()
    ): LocalDate? {
        val freq = item.frequencyType.lowercase(Locale.US)
        val end = parseLocalDate(item.endDate)
        val lastPosted = parseLocalDate(item.lastPostedDate)

        fun clampToEnd(candidate: LocalDate?): LocalDate? {
            if (candidate == null) return null
            return if (end != null && candidate.isAfter(end)) null else candidate
        }

        if (freq == "flexible_monthly") {
            val start = parseLocalDate(item.startDate)
            if (start != null && (start.year * 12 + start.monthValue) > (today.year * 12 + today.monthValue)) {
                val startMonthDate = LocalDate.of(start.year, start.monthValue, 1)
                if (lastPosted != null && (lastPosted.year * 12 + lastPosted.monthValue) >= (start.year * 12 + start.monthValue)) {
                    return clampToEnd(YearMonth.of(lastPosted.year, lastPosted.monthValue).plusMonths(1).atDay(1))
                }
                return clampToEnd(startMonthDate)
            }
            val candidate = if (lastPosted != null &&
                (lastPosted.year * 12 + lastPosted.monthValue) >= (today.year * 12 + today.monthValue)
            ) {
                YearMonth.of(lastPosted.year, lastPosted.monthValue).plusMonths(1).atDay(1)
            } else {
                today
            }
            return clampToEnd(candidate)
        }

        if (freq == "interval" && !item.startDate.isNullOrBlank() && (item.intervalDays ?: 0) > 0) {
            val parsedStart = parseLocalDate(item.startDate)
            if (parsedStart != null) {
                var cursor: LocalDate = parsedStart
                val step = max(1, item.intervalDays ?: 1).toLong()
                var safety = 0
                while ((cursor.isBefore(today) || (lastPosted != null && !cursor.isAfter(lastPosted))) &&
                    safety < 20000
                ) {
                    cursor = cursor.plusDays(step)
                    safety++
                }
                return clampToEnd(cursor)
            }
        }

        if ((freq == "semi_annual" || freq == "annual") && !item.startDate.isNullOrBlank()) {
            val anchor = parseLocalDate(item.startDate)
            if (anchor != null) {
                val stepMonths = if (freq == "semi_annual") 6L else 12L
                val desiredDay = max(1, item.dayOfMonth ?: anchor.dayOfMonth)
                var ym = YearMonth.of(anchor.year, anchor.monthValue)
                var safety = 0
                while (safety < 500) {
                    val day = if (item.endOfMonth) ym.lengthOfMonth() else min(desiredDay, ym.lengthOfMonth())
                    val candidate = ym.atDay(day)
                    if (!candidate.isBefore(today) && (lastPosted == null || candidate.isAfter(lastPosted))) {
                        return clampToEnd(candidate)
                    }
                    ym = ym.plusMonths(stepMonths)
                    safety++
                }
            }
        }

        val start = parseLocalDate(item.startDate)
        val floorDate = if (start != null && start.isAfter(today)) start else today
        val dom = max(1, item.dayOfMonth ?: 1)
        var curMonth = YearMonth.of(floorDate.year, floorDate.monthValue)
        var safety = 0
        while (safety < 500) {
            val candidate = curMonth.atDay(
                if (item.endOfMonth) curMonth.lengthOfMonth() else min(dom, curMonth.lengthOfMonth())
            )
            if (!candidate.isBefore(floorDate) && (lastPosted == null || candidate.isAfter(lastPosted))) {
                return clampToEnd(candidate)
            }
            curMonth = curMonth.plusMonths(1)
            safety++
        }
        return null
    }

    /**
     * Returns the next scheduled occurrence strictly after [occurrenceYmd] (YYYY-MM-DD),
     * or null if [occurrenceYmd] is invalid or the next occurrence exceeds [RecurringTransaction.endDate].
     */
    fun computeNextScheduledAfter(
        rule: RecurringTransaction,
        occurrenceYmd: String
    ): String? {
        val occDate = parseLocalDate(occurrenceYmd) ?: return null
        val freq = rule.frequencyType.lowercase(Locale.US)
        val end = parseLocalDate(rule.endDate)

        fun clampToEndStr(candidate: LocalDate?): String? {
            if (candidate == null) return null
            return if (end != null && candidate.isAfter(end)) null else candidate.format(ISO_DATE)
        }

        if (freq == "flexible_monthly") {
            val nextMonthDate = YearMonth.of(occDate.year, occDate.monthValue).plusMonths(1).atDay(1)
            return clampToEndStr(nextMonthDate)
        }

        if (freq == "interval" && (rule.intervalDays ?: 0) > 0) {
            val step = max(1, rule.intervalDays ?: 1).toLong()
            val parsedStart = parseLocalDate(rule.startDate)
            if (parsedStart != null) {
                var cursor: LocalDate = parsedStart
                var safety = 0
                while (!cursor.isAfter(occDate) && safety < 20000) {
                    cursor = cursor.plusDays(step)
                    safety++
                }
                return clampToEndStr(cursor)
            }
            return clampToEndStr(occDate.plusDays(step))
        }

        if (freq == "semi_annual" || freq == "annual") {
            val stepMonths = if (freq == "semi_annual") 6L else 12L
            val anchor = parseLocalDate(rule.startDate)
            if (anchor != null) {
                val desiredDay = max(1, rule.dayOfMonth ?: anchor.dayOfMonth)
                var ym = YearMonth.of(anchor.year, anchor.monthValue)
                var safety = 0
                while (safety < 500) {
                    val day = if (rule.endOfMonth) ym.lengthOfMonth() else min(desiredDay, ym.lengthOfMonth())
                    val candidate = ym.atDay(day)
                    if (candidate.isAfter(occDate)) {
                        return clampToEndStr(candidate)
                    }
                    ym = ym.plusMonths(stepMonths)
                    safety++
                }
                return null
            }
            val nextYm = YearMonth.of(occDate.year, occDate.monthValue).plusMonths(stepMonths)
            val desiredDay = max(1, rule.dayOfMonth ?: occDate.dayOfMonth)
            val day = if (rule.endOfMonth) nextYm.lengthOfMonth() else min(desiredDay, nextYm.lengthOfMonth())
            return clampToEndStr(nextYm.atDay(day))
        }

        // Default: monthly
        val start = parseLocalDate(rule.startDate)
        val floorDate = if (start != null && start.isAfter(occDate)) start else occDate
        val dom = max(1, rule.dayOfMonth ?: occDate.dayOfMonth)
        var ym = YearMonth.of(floorDate.year, floorDate.monthValue)
        var safety = 0
        while (safety < 500) {
            val day = if (rule.endOfMonth) ym.lengthOfMonth() else min(dom, ym.lengthOfMonth())
            val candidate = ym.atDay(day)
            if (candidate.isAfter(occDate) && (start == null || !candidate.isBefore(start))) {
                return clampToEndStr(candidate)
            }
            ym = ym.plusMonths(1)
            safety++
        }
        return null
    }

    fun computeRecurringSummary(
        items: List<RecurringTransaction>,
        today: LocalDate = LocalDate.now(),
        visibleWalletIds: Set<String>? = null
    ): RecurringSummary {
        var monthlyIncome = 0.0
        var monthlyExpenses = 0.0
        var activeCount = 0
        var hasInterval = false

        val scopedItems = items.filter { item ->
            if (visibleWalletIds != null && visibleWalletIds.isNotEmpty()) {
                visibleWalletIds.contains(item.walletId)
            } else {
                true
            }
        }

        val activeWithNext = mutableListOf<Pair<RecurringTransaction, LocalDate>>()

        scopedItems.forEach { item ->
            if (!item.isActive) return@forEach
            activeCount++
            val freq = item.frequencyType.lowercase(Locale.US)
            val isInterval = freq == "interval" && (item.intervalDays ?: 0) > 0
            if (isInterval) hasInterval = true

            if (isRecurringStartedForMonth(item, today.year, today.monthValue) &&
                !isRecurringEndedForMonth(item, today.year, today.monthValue)
            ) {
                val normalized = when {
                    isInterval -> item.amount * (30.0 / (item.intervalDays ?: 30))
                    freq == "semi_annual" -> item.amount / 6.0
                    freq == "annual" -> item.amount / 12.0
                    else -> item.amount
                }

                if (item.type.equals("income", ignoreCase = true)) {
                    monthlyIncome += normalized
                } else {
                    monthlyExpenses += normalized
                }
            }

            computeNextRecurringDate(item, today)?.let { nextDate ->
                activeWithNext.add(item to nextDate)
            }
        }

        val nextPair = activeWithNext.minByOrNull { it.second }
        return RecurringSummary(
            activeCount = activeCount,
            totalCount = scopedItems.size,
            monthlyIncome = monthlyIncome,
            monthlyExpenses = monthlyExpenses,
            hasInterval = hasInterval,
            nextItem = nextPair?.first,
            nextDueDate = nextPair?.second?.format(ISO_DATE)
        )
    }


    /**
     * Computes today's total spending across visible wallets (used by WidgetSnapshot).
     */
    fun computeTodaySpent(
        expenses: List<Expense>,
        visibleWalletIds: Set<String>? = null,
        today: LocalDate = LocalDate.now()
    ): Double {
        return expenses.sumOf { exp ->
            if (visibleWalletIds != null && visibleWalletIds.isNotEmpty() && !visibleWalletIds.contains(exp.walletId)) {
                return@sumOf 0.0
            }
            val parsed = parseLocalDate(exp.expenseDate)
            if (parsed == today) exp.amount else 0.0
        }
    }

    private data class VariableBillCents(
        val status: VariableBillStatus,
        val effectiveReservedCents: Long,
        val leftoverCents: Long
    )

    private data class WantsCatAgg(
        var cents: Long = 0L,
        var count: Int = 0
    )

    private data class IncomeSourceCents(
        val label: String,
        val amountCents: Long,
        val kind: String,
        val isRecurring: Boolean,
        val date: String
    )

    /**
     * Computes the complete Money Left / Zero-Based Budget Plan for (year, month 1..12)
     * in exact integer centavos so every waterfall line reconciles to the exact centavo.
     * Exact parity with web src/utils/budgetMath.js.
     */
    fun computeBudgetPlan(
        year: Int,
        month: Int,
        monthExpenses: List<Expense>,
        monthIncome: List<Income>,
        recurring: List<RecurringTransaction>,
        budgetSettings: BudgetSettings = BudgetSettings(),
        sinkingFunds: List<SinkingFund> = emptyList(),
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        today: LocalDate = LocalDate.now(),
        visibleWalletIds: Set<String>? = null,
        allIncome: List<Income>? = null,
        allExpenses: List<Expense>? = null,
        bucketTransfers: List<BucketTransfer> = emptyList(),
        includePriorMonthSweep: Boolean = true
    ): BudgetPlanSummary {
        val safeMonth = month.coerceIn(1, 12)
        val ym = YearMonth.of(year, safeMonth)
        val totalDays = ym.lengthOfMonth()
        val monthStart = ym.atDay(1).format(ISO_DATE)
        val monthEnd = ym.atEndOfMonth().format(ISO_DATE)

        val todayYmd = today.format(ISO_DATE)
        val isCurrentMonth = (today.year == year && today.monthValue == safeMonth)
        val isoDow = today.dayOfWeek.value
        val weekStartDay = if (isCurrentMonth) max(1, today.dayOfMonth - (isoDow - 1)) else 0
        val weekEndDay = if (isCurrentMonth) min(totalDays, today.dayOfMonth + (7 - isoDow)) else 0
        val weekStartYmd = if (isCurrentMonth) LocalDate.of(year, safeMonth, weekStartDay).format(ISO_DATE) else ""
        val weekEndYmd = if (isCurrentMonth) LocalDate.of(year, safeMonth, weekEndDay).format(ISO_DATE) else ""
        val weekDaysInMonth = if (isCurrentMonth) weekEndDay - weekStartDay + 1 else 0
        val daysFromWeekStartToMonthEnd = if (isCurrentMonth) totalDays - weekStartDay + 1 else 0
        val remainingDaysAfterToday = if (isCurrentMonth) max(0, totalDays - today.dayOfMonth) else 0

        val prevYm = ym.minusMonths(1)
        val prevYear = prevYm.year
        val prevMonth = prevYm.monthValue
        val prevMonthStart = prevYm.atDay(1).format(ISO_DATE)
        val prevMonthEnd = prevYm.atEndOfMonth().format(ISO_DATE)
        val prevMonthLabel = prevYm.atDay(1).format(MONTH_SHORT_FMT)

        fun inWalletScope(wId: String): Boolean =
            visibleWalletIds == null || visibleWalletIds.isEmpty() || visibleWalletIds.contains(wId)

        val scopedExpenses = monthExpenses.filter { e ->
            if (!inWalletScope(e.walletId)) return@filter false
            val d = e.expenseDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        val scopedIncome = monthIncome.filter { i ->
            if (!inWalletScope(i.walletId)) return@filter false
            val d = i.incomeDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        val scopedAllIncome = (allIncome ?: scopedIncome).filter { inWalletScope(it.walletId) }
        val scopedAllExpenses = (allExpenses ?: scopedExpenses).filter { inWalletScope(it.walletId) }

        val activeRecurring = recurring.filter { it.isActive && inWalletScope(it.walletId) }
        val activeVariableBills = activeRecurring.filter {
            it.type.equals("expense", ignoreCase = true) && it.isVariableBill
        }

        // 0. Bucket Transfers (user-scoped regardless of visibleWalletIds, >= LEDGER_START_DATE)
        val existingSinkingFundIds = sinkingFunds.mapTo(mutableSetOf()) { it.id }
        val scopedTransfers = bucketTransfers.filter { tx ->
            val isOrphanSinkingTransfer =
                (tx.fromBucket == BUCKET_SINKING &&
                    (tx.fromSinkingFundId.isNullOrBlank() || !existingSinkingFundIds.contains(tx.fromSinkingFundId))) ||
                    (tx.toBucket == BUCKET_SINKING &&
                        (tx.toSinkingFundId.isNullOrBlank() || !existingSinkingFundIds.contains(tx.toSinkingFundId)))
            !isOrphanSinkingTransfer && tx.transferDate.take(10) >= LEDGER_START_DATE
        }
        var allTimeEfNetTransferCents = 0L
        val allTimeSinkingTransferNetByFundCents = mutableMapOf<String, Long>()
        for (tx in scopedTransfers) {
            val amtCents = max(0L, toCents(tx.amount))
            if (amtCents <= 0L) continue
            if (tx.toBucket == BUCKET_EMERGENCY) allTimeEfNetTransferCents += amtCents
            if (tx.fromBucket == BUCKET_EMERGENCY) allTimeEfNetTransferCents -= amtCents
            if (tx.toBucket == BUCKET_SINKING && !tx.toSinkingFundId.isNullOrBlank()) {
                allTimeSinkingTransferNetByFundCents[tx.toSinkingFundId] =
                    (allTimeSinkingTransferNetByFundCents[tx.toSinkingFundId] ?: 0L) + amtCents
            }
            if (tx.fromBucket == BUCKET_SINKING && !tx.fromSinkingFundId.isNullOrBlank()) {
                allTimeSinkingTransferNetByFundCents[tx.fromSinkingFundId] =
                    (allTimeSinkingTransferNetByFundCents[tx.fromSinkingFundId] ?: 0L) - amtCents
            }
        }

        val monthBucketTransfers = scopedTransfers
            .filter {
                val d = it.transferDate.take(10)
                d >= monthStart && d <= monthEnd
            }
            .sortedWith(
                compareByDescending<BucketTransfer> { it.transferDate.take(10) }
                    .thenByDescending { it.createdAt ?: "" }
                    .thenByDescending { it.id }
            )
        var monthEfLockedFromPlanCents = 0L
        var monthGroceryTransferNetCents = 0L
        var monthUtilitiesTransferNetCents = 0L
        var monthWantsTransferNetCents = 0L
        for (tx in monthBucketTransfers) {
            val amtCents = max(0L, toCents(tx.amount))
            if (amtCents <= 0L) continue
            if (tx.fromBucket == BUCKET_MONTHLY_EF_PLAN && tx.toBucket == BUCKET_EMERGENCY) {
                monthEfLockedFromPlanCents += amtCents
            }
            if (tx.toBucket == BUCKET_GROCERY) monthGroceryTransferNetCents += amtCents
            if (tx.fromBucket == BUCKET_GROCERY) monthGroceryTransferNetCents -= amtCents
            if (tx.toBucket == BUCKET_UTILITIES) monthUtilitiesTransferNetCents += amtCents
            if (tx.fromBucket == BUCKET_UTILITIES) monthUtilitiesTransferNetCents -= amtCents
            if (tx.toBucket == BUCKET_WANTS) monthWantsTransferNetCents += amtCents
            if (tx.fromBucket == BUCKET_WANTS) monthWantsTransferNetCents -= amtCents
        }
        val monthEfTransferItems = monthBucketTransfers.filter {
            it.fromBucket == BUCKET_EMERGENCY || it.toBucket == BUCKET_EMERGENCY
        }

        // 1. Partition month income across all allocations + prior-month carryover
        var postedIncomeCents = 0L
        var otherCashTotalCents = 0L
        var extraWantsIncomeCents = 0L
        var extraGroceryIncomeCents = 0L
        var extraUtilitiesIncomeCents = 0L
        var monthDirectEmergencyIncomeCents = 0L
        var monthDirectSinkingIncomeCents = 0L
        var savedForNextMonthCents = 0L
        var extraAllocationsTotalCents = 0L
        val incomeBreakdown = mutableListOf<BudgetBreakdownItem>()
        val incomeSources = mutableListOf<IncomeSourceCents>()
        val otherCashItems = mutableListOf<OtherCashItem>()
        val directWantsItems = mutableListOf<BudgetBreakdownItem>()
        val directGroceryItems = mutableListOf<BudgetBreakdownItem>()
        val directUtilitiesItems = mutableListOf<BudgetBreakdownItem>()
        val extraAllocationItems = mutableListOf<ExtraAllocationItem>()

        for (inc in scopedIncome) {
            val amountCents = max(0L, toCents(inc.amount))
            val amount = fromCents(amountCents)
            val alloc = resolveIncomeAllocation(inc)
            val label = inc.description?.takeIf { it.isNotBlank() } ?: "Income"
            val date = inc.incomeDate.take(10)

            when (alloc) {
                INCOME_ALLOC_BUDGET -> {
                    postedIncomeCents += amountCents
                    incomeBreakdown.add(BudgetBreakdownItem(label = label, amount = amount, kind = "posted"))
                    incomeSources.add(
                        IncomeSourceCents(
                            label = label,
                            amountCents = amountCents,
                            kind = "posted",
                            isRecurring = !inc.recurringId.isNullOrBlank(),
                            date = date
                        )
                    )
                }
                INCOME_ALLOC_WANTS -> {
                    extraWantsIncomeCents += amountCents
                    extraAllocationsTotalCents += amountCents
                    directWantsItems.add(BudgetBreakdownItem(label = label, amount = amount, kind = "direct"))
                    extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_WANTS, date = date))
                }
                INCOME_ALLOC_GROCERY -> {
                    extraGroceryIncomeCents += amountCents
                    extraAllocationsTotalCents += amountCents
                    directGroceryItems.add(BudgetBreakdownItem(label = label, amount = amount, kind = "direct"))
                    extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_GROCERY, date = date))
                }
                INCOME_ALLOC_UTILITIES -> {
                    extraUtilitiesIncomeCents += amountCents
                    extraAllocationsTotalCents += amountCents
                    directUtilitiesItems.add(BudgetBreakdownItem(label = label, amount = amount, kind = "direct"))
                    extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_UTILITIES, date = date))
                }
                INCOME_ALLOC_EMERGENCY -> {
                    monthDirectEmergencyIncomeCents += amountCents
                    extraAllocationsTotalCents += amountCents
                    extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_EMERGENCY, date = date))
                }
                INCOME_ALLOC_SINKING -> {
                    val fundId = inc.sinkingFundId?.takeIf { it.isNotBlank() }
                    if (fundId != null && existingSinkingFundIds.contains(fundId)) {
                        monthDirectSinkingIncomeCents += amountCents
                        extraAllocationsTotalCents += amountCents
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_SINKING, date = date))
                    } else {
                        otherCashTotalCents += amountCents
                        otherCashItems.add(OtherCashItem(label = label, amount = amount, date = date, id = inc.id))
                    }
                }
                INCOME_ALLOC_NEXT_MONTH -> {
                    savedForNextMonthCents += amountCents
                    extraAllocationsTotalCents += amountCents
                    extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = amount, target = INCOME_ALLOC_NEXT_MONTH, date = date))
                }
                INCOME_ALLOC_SPLIT -> {
                    val s = normalizeAllocationSplitsCents(inc.allocationSplits, amountCents)
                    if (s.wantsCents > 0L) {
                        val partAmt = fromCents(s.wantsCents)
                        extraWantsIncomeCents += s.wantsCents
                        extraAllocationsTotalCents += s.wantsCents
                        directWantsItems.add(BudgetBreakdownItem(label = "$label (Split)", amount = partAmt, kind = "direct"))
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_WANTS, date = date))
                    }
                    if (s.groceryCents > 0L) {
                        val partAmt = fromCents(s.groceryCents)
                        extraGroceryIncomeCents += s.groceryCents
                        extraAllocationsTotalCents += s.groceryCents
                        directGroceryItems.add(BudgetBreakdownItem(label = "$label (Split)", amount = partAmt, kind = "direct"))
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_GROCERY, date = date))
                    }
                    if (s.utilitiesCents > 0L) {
                        val partAmt = fromCents(s.utilitiesCents)
                        extraUtilitiesIncomeCents += s.utilitiesCents
                        extraAllocationsTotalCents += s.utilitiesCents
                        directUtilitiesItems.add(BudgetBreakdownItem(label = "$label (Split)", amount = partAmt, kind = "direct"))
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_UTILITIES, date = date))
                    }
                    if (s.emergencyCents > 0L) {
                        val partAmt = fromCents(s.emergencyCents)
                        monthDirectEmergencyIncomeCents += s.emergencyCents
                        extraAllocationsTotalCents += s.emergencyCents
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_EMERGENCY, date = date))
                    }
                    if (s.sinkingCents > 0L) {
                        val partAmt = fromCents(s.sinkingCents)
                        val splitFundId = s.sinkingFundId?.takeIf { it.isNotBlank() }
                            ?: inc.sinkingFundId?.takeIf { it.isNotBlank() }
                        if (splitFundId != null && existingSinkingFundIds.contains(splitFundId)) {
                            monthDirectSinkingIncomeCents += s.sinkingCents
                            extraAllocationsTotalCents += s.sinkingCents
                            extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_SINKING, date = date))
                        } else {
                            otherCashTotalCents += s.sinkingCents
                            otherCashItems.add(OtherCashItem(label = "$label (Unallocated)", amount = partAmt, date = date, id = inc.id))
                        }
                    }
                    if (s.nextMonthCents > 0L) {
                        val partAmt = fromCents(s.nextMonthCents)
                        savedForNextMonthCents += s.nextMonthCents
                        extraAllocationsTotalCents += s.nextMonthCents
                        extraAllocationItems.add(ExtraAllocationItem(id = inc.id, label = label, amount = partAmt, target = INCOME_ALLOC_NEXT_MONTH, date = date))
                    }
                    if (s.remainderCents > 0L) {
                        val partAmt = fromCents(s.remainderCents)
                        otherCashTotalCents += s.remainderCents
                        otherCashItems.add(OtherCashItem(label = "$label (Unallocated)", amount = partAmt, date = date, id = inc.id))
                    }
                }
                else -> {
                    otherCashTotalCents += amountCents
                    otherCashItems.add(OtherCashItem(label = label, amount = amount, date = date, id = inc.id))
                }
            }
        }

        var priorMonthCarryoverCents = 0L
        if (!isBeforeMonthFloor(prevYear, prevMonth)) {
            for (inc in scopedAllIncome) {
                val d = inc.incomeDate.take(10)
                if (d < prevMonthStart || d > prevMonthEnd) continue
                val alloc = resolveIncomeAllocation(inc)
                val amountCents = max(0L, toCents(inc.amount))
                if (alloc == INCOME_ALLOC_NEXT_MONTH) {
                    priorMonthCarryoverCents += amountCents
                } else if (alloc == INCOME_ALLOC_SPLIT) {
                    val s = normalizeAllocationSplitsCents(inc.allocationSplits, amountCents)
                    priorMonthCarryoverCents += s.nextMonthCents
                }
            }
        }
        if (priorMonthCarryoverCents > 0L) {
            val carryoverLabel = "Carryover from $prevMonthLabel"
            incomeBreakdown.add(
                BudgetBreakdownItem(
                    label = carryoverLabel,
                    amount = fromCents(priorMonthCarryoverCents),
                    kind = "carryover"
                )
            )
            incomeSources.add(
                IncomeSourceCents(
                    label = carryoverLabel,
                    amountCents = priorMonthCarryoverCents,
                    kind = "carryover",
                    isRecurring = false,
                    date = ""
                )
            )
        }

        var allTimeDirectEmergencyIncomeCents = 0L
        val allTimeDirectSinkingByFundCents = mutableMapOf<String, Long>()
        for (inc in scopedAllIncome) {
            val alloc = resolveIncomeAllocation(inc)
            val amountCents = max(0L, toCents(inc.amount))
            if (alloc == INCOME_ALLOC_EMERGENCY) {
                allTimeDirectEmergencyIncomeCents += amountCents
            } else if (alloc == INCOME_ALLOC_SINKING) {
                val fundId = inc.sinkingFundId?.takeIf { it.isNotBlank() }
                if (fundId != null && existingSinkingFundIds.contains(fundId)) {
                    allTimeDirectSinkingByFundCents[fundId] =
                        (allTimeDirectSinkingByFundCents[fundId] ?: 0L) + amountCents
                }
            } else if (alloc == INCOME_ALLOC_SPLIT) {
                val s = normalizeAllocationSplitsCents(inc.allocationSplits, amountCents)
                allTimeDirectEmergencyIncomeCents += s.emergencyCents
                val splitFundId = s.sinkingFundId?.takeIf { it.isNotBlank() }
                    ?: inc.sinkingFundId?.takeIf { it.isNotBlank() }
                if (s.sinkingCents > 0L && splitFundId != null && existingSinkingFundIds.contains(splitFundId)) {
                    allTimeDirectSinkingByFundCents[splitFundId] =
                        (allTimeDirectSinkingByFundCents[splitFundId] ?: 0L) + s.sinkingCents
                }
            }
        }

        var unpostedRecurringIncomeCents = 0L
        for (rule in activeRecurring) {
            if (!rule.type.equals("income", ignoreCase = true)) continue
            val freq = rule.frequencyType.lowercase(Locale.US)
            val label = rule.description?.takeIf { it.isNotBlank() } ?: "Recurring Income"
            val ruleCents = max(0L, toCents(rule.amount))
            if (freq == "flexible_monthly") {
                if (!isRecurringStartedForMonth(rule, year, safeMonth) ||
                    isRecurringEndedForMonth(rule, year, safeMonth)
                ) continue
                val posted = scopedAllIncome.any { inc ->
                    matchesRecurringIncomeRow(inc, rule) &&
                        matchesFlexibleDateInMonth(
                            recurringOccurrenceDate = inc.recurringOccurrenceDate,
                            fallbackDate = inc.incomeDate,
                            year = year,
                            month = safeMonth,
                            monthStart = monthStart,
                            monthEnd = monthEnd
                        )
                }
                if (!posted) {
                    unpostedRecurringIncomeCents += ruleCents
                    incomeBreakdown.add(BudgetBreakdownItem(label = label, amount = fromCents(ruleCents), kind = "expected"))
                    incomeSources.add(
                        IncomeSourceCents(
                            label = label,
                            amountCents = ruleCents,
                            kind = "expected",
                            isRecurring = true,
                            date = ""
                        )
                    )
                }
            } else {
                val occurrences = getRecurringOccurrencesInMonth(rule, year, safeMonth)
                if (occurrences.isEmpty()) continue
                val explicitOccDates = scopedAllIncome
                    .filter { matchesRecurringIncomeRow(it, rule) }
                    .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                val fallbackDates = scopedIncome
                    .filter { matchesRecurringIncomeRow(it, rule) && it.recurringOccurrenceDate.isNullOrBlank() }
                    .map { it.incomeDate.take(10) }
                val unpostedCount = filterRemainingRecurringOccurrences(
                    occurrences = occurrences,
                    explicitOccurrenceDates = explicitOccDates,
                    fallbackPostedDates = fallbackDates
                ).size
                if (unpostedCount > 0) {
                    val expectedCents = ruleCents * unpostedCount
                    unpostedRecurringIncomeCents += expectedCents
                    incomeBreakdown.add(BudgetBreakdownItem(label = label, amount = fromCents(expectedCents), kind = "expected"))
                    incomeSources.add(
                        IncomeSourceCents(
                            label = label,
                            amountCents = expectedCents,
                            kind = "expected",
                            isRecurring = true,
                            date = ""
                        )
                    )
                }
            }
        }
        val plannedIncomeCents = postedIncomeCents + unpostedRecurringIncomeCents + priorMonthCarryoverCents

        // 2. Variable Bills (explicit link OR unique category match; excludes EF-tagged expenses)
        val vbmMap = variableBillMonths
            .filter { it.year == year && it.month == safeMonth }
            .associateBy { it.recurringId }

        val variableBillEntries = mutableListOf<VariableBillCents>()
        val variableBillExpenseIds = mutableSetOf<String>()

        for (rule in activeVariableBills) {
            val freq = rule.frequencyType.lowercase(Locale.US)
            val linked = scopedExpenses.filter { exp ->
                !exp.useEmergencyFund && !isSinkingFundExpense(exp) && (
                    exp.variableBillId == rule.id ||
                        exp.recurringId == rule.id ||
                        (exp.variableBillId.isNullOrBlank() &&
                            exp.recurringId.isNullOrBlank() &&
                            resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)?.id == rule.id)
                    )
            }
            val isFlexibleDue = freq == "flexible_monthly" &&
                isRecurringStartedForMonth(rule, year, safeMonth) &&
                !isRecurringEndedForMonth(rule, year, safeMonth)
            val isScheduledDue = freq != "flexible_monthly" && getRecurringOccurrencesInMonth(rule, year, safeMonth).isNotEmpty()
            val isDue = isFlexibleDue || isScheduledDue || linked.isNotEmpty()
            if (!isDue) continue

            linked.forEach { variableBillExpenseIds.add(it.id) }

            val capCents = max(0L, toCents(rule.amount))
            val actualCents = linked.sumOf { toCents(it.amount) }
            val isSettled = vbmMap[rule.id]?.isSettled == true
            val overageCents = max(0L, actualCents - capCents)
            val leftoverCents = if (isSettled) max(0L, capCents - actualCents) else 0L
            val spilloverPct = rule.spilloverWantsPct.coerceIn(0.0, 100.0)
            val spilloverToWantsCents = (leftoverCents * (spilloverPct / 100.0)).roundToLong()
            val spilloverToEmergencyCents = leftoverCents - spilloverToWantsCents
            val effectiveReservedCents = if (isSettled) min(actualCents, capCents) else capCents
            val expClass = resolveRecurringExpenseClass(rule)

            variableBillEntries.add(
                VariableBillCents(
                    status = VariableBillStatus(
                        rule = rule,
                        cap = fromCents(capCents),
                        actual = fromCents(actualCents),
                        isSettled = isSettled,
                        overage = fromCents(overageCents),
                        leftover = fromCents(leftoverCents),
                        spilloverWantsPct = spilloverPct,
                        spilloverToWants = fromCents(spilloverToWantsCents),
                        spilloverToEmergency = fromCents(spilloverToEmergencyCents),
                        effectiveReserved = fromCents(effectiveReservedCents),
                        expenseClass = expClass
                    ),
                    effectiveReservedCents = effectiveReservedCents,
                    leftoverCents = leftoverCents
                )
            )
        }

        val variableBills = variableBillEntries.map { it.status }
        val totalSpilloverToWantsCents = variableBillEntries.sumOf { toCents(it.status.spilloverToWants) }
        val totalSpilloverToEmergencyCents = variableBillEntries.sumOf { toCents(it.status.spilloverToEmergency) }
        val totalVariableBillOveragesCents = variableBillEntries.sumOf { toCents(it.status.overage) }

        // 3. Committed Essentials vs Grocery vs Emergency Fund vs Non-Essential
        var essentialRecurringUnpostedCents = 0L
        var nonEssentialRecurringCommittedCents = 0L
        val essentialBreakdown = mutableListOf<BudgetBreakdownItem>()
        val wantsSpentBreakdown = mutableListOf<BudgetBreakdownItem>()
        val wantsCatMap = mutableMapOf<String, WantsCatAgg>()

        fun recordWantsCategory(categoryName: String?, cents: Long, countDelta: Int = 1) {
            if (cents <= 0L) return
            val cleanName = categoryName?.takeIf { it.isNotBlank() } ?: "Uncategorized"
            val agg = wantsCatMap.getOrPut(cleanName) { WantsCatAgg() }
            agg.cents += cents
            agg.count += countDelta
        }

        for (rule in activeRecurring) {
            if (!rule.type.equals("expense", ignoreCase = true) || rule.isVariableBill) continue
            val freq = rule.frequencyType.lowercase(Locale.US)
            val unpostedCount = if (freq == "flexible_monthly") {
                if (!isRecurringStartedForMonth(rule, year, safeMonth) ||
                    isRecurringEndedForMonth(rule, year, safeMonth)
                ) {
                    0
                } else if (
                    scopedAllExpenses.any {
                        !it.useEmergencyFund &&
                            !isSinkingFundExpense(it) &&
                            it.recurringId == rule.id &&
                            matchesFlexibleDateInMonth(
                                recurringOccurrenceDate = it.recurringOccurrenceDate,
                                fallbackDate = it.expenseDate,
                                year = year,
                                month = safeMonth,
                                monthStart = monthStart,
                                monthEnd = monthEnd
                            )
                    }
                ) {
                    0
                } else {
                    1
                }
            } else {
                val occs = getRecurringOccurrencesInMonth(rule, year, safeMonth)
                if (occs.isEmpty()) {
                    0
                } else {
                    val explicitOccDates = scopedAllExpenses
                        .filter {
                            !it.useEmergencyFund &&
                                !isSinkingFundExpense(it) &&
                                (it.recurringId == rule.id || it.variableBillId == rule.id)
                        }
                        .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                    val fallbackDates = scopedExpenses
                        .filter {
                            !it.useEmergencyFund &&
                                !isSinkingFundExpense(it) &&
                                it.recurringId == rule.id &&
                                it.recurringOccurrenceDate.isNullOrBlank()
                        }
                        .map { it.expenseDate.take(10) }
                    filterRemainingRecurringOccurrences(
                        occurrences = occs,
                        explicitOccurrenceDates = explicitOccDates,
                        fallbackPostedDates = fallbackDates
                    ).size
                }
            }
            if (unpostedCount <= 0) continue

            val totalDueCents = max(0L, toCents(rule.amount)) * unpostedCount
            val totalDue = fromCents(totalDueCents)
            val label = rule.description?.takeIf { it.isNotBlank() }
                ?: rule.categories?.name
                ?: "Recurring Expense"
            val expClass = resolveRecurringExpenseClass(rule)
            if (expClass == EXPENSE_CLASS_ESSENTIAL) {
                essentialRecurringUnpostedCents += totalDueCents
                essentialBreakdown.add(BudgetBreakdownItem(label = label, amount = totalDue, kind = "scheduled"))
            } else {
                nonEssentialRecurringCommittedCents += totalDueCents
                wantsSpentBreakdown.add(BudgetBreakdownItem(label = label, amount = totalDue, kind = "scheduled"))
                recordWantsCategory(rule.categories?.name, totalDueCents, unpostedCount)
            }
        }

        var essentialVariableBillsReservedCents = 0L
        var essentialVariableBillsLeftoverCents = 0L
        var nonEssentialVariableBillsLeftoverCents = 0L
        for (entry in variableBillEntries) {
            val vb = entry.status
            val baseLabel = vb.rule.description?.takeIf { it.isNotBlank() }
                ?: vb.rule.categories?.name
                ?: "Variable Bill"
            val label = if (vb.isSettled) "$baseLabel (settled)" else "$baseLabel (cap)"
            if (vb.expenseClass == EXPENSE_CLASS_ESSENTIAL) {
                essentialVariableBillsReservedCents += entry.effectiveReservedCents
                essentialVariableBillsLeftoverCents += entry.leftoverCents
                essentialBreakdown.add(
                    BudgetBreakdownItem(label = label, amount = vb.effectiveReserved, kind = "variable_bill")
                )
            } else {
                nonEssentialRecurringCommittedCents += entry.effectiveReservedCents
                nonEssentialVariableBillsLeftoverCents += entry.leftoverCents
                wantsSpentBreakdown.add(
                    BudgetBreakdownItem(label = label, amount = vb.effectiveReserved, kind = "variable_bill")
                )
                recordWantsCategory(vb.rule.categories?.name, entry.effectiveReservedCents, 1)
            }
        }

        val utilitiesBudgetCents = toCents(max(0.0, budgetSettings.utilitiesBudget))
        val utilitiesBudgetActive =
            utilitiesBudgetCents > 0L || extraUtilitiesIncomeCents > 0L || monthUtilitiesTransferNetCents > 0L

        var postedEssentialExpensesCents = 0L
        var postedNonEssentialExpensesCents = 0L
        var grocerySpentCents = 0L
        var utilitiesSpentCents = 0L
        val utilitiesSpentItems = mutableListOf<BudgetBreakdownItem>()
        var monthEmergencyFundSpentCents = 0L
        var monthSinkingFundSpentCents = 0L
        var wantsSpentTodayCents = 0L
        var wantsSpentThisWeekCents = 0L
        var wantsSpentFromWeekStartOnwardCents = 0L
        val wantsTodayItems = mutableListOf<WantsTodayItem>()
        val emergencyFundSpentItems = mutableListOf<EmergencyFundSpentItem>()
        val sinkingFundSpentItems = mutableListOf<SinkingFundSpentItem>()
        val sinkingFundsById = sinkingFunds.associateBy { it.id }

        for (exp in scopedExpenses) {
            val catName = exp.categories?.name
            val amountCents = toCents(exp.amount)
            val amount = fromCents(amountCents)
            val label = exp.description?.takeIf { it.isNotBlank() }
                ?: catName
                ?: "Expense"

            if (exp.useEmergencyFund) {
                val safeEfCents = max(0L, amountCents)
                monthEmergencyFundSpentCents += safeEfCents
                emergencyFundSpentItems.add(
                    EmergencyFundSpentItem(
                        id = exp.id,
                        label = label,
                        categoryName = catName ?: "Uncategorized",
                        amount = fromCents(safeEfCents),
                        date = exp.expenseDate.take(10)
                    )
                )
                continue
            }

            if (isSinkingFundExpense(exp)) {
                val fundId = exp.sinkingFundId.orEmpty()
                val safeSfCents = max(0L, amountCents)
                monthSinkingFundSpentCents += safeSfCents
                sinkingFundSpentItems.add(
                    SinkingFundSpentItem(
                        id = exp.id,
                        label = label,
                        fundId = fundId,
                        fundName = sinkingFundsById[fundId]?.name.orEmpty(),
                        categoryName = catName ?: "Uncategorized",
                        amount = fromCents(safeSfCents),
                        date = exp.expenseDate.take(10)
                    )
                )
                continue
            }

            if (variableBillExpenseIds.contains(exp.id)) continue
            if (!exp.variableBillId.isNullOrBlank()) continue

            when {
                isGroceryBudgetExpense(exp, catName) -> {
                    grocerySpentCents += amountCents
                }
                utilitiesBudgetActive && isUtilitiesBudgetExpense(exp, catName) -> {
                    utilitiesSpentCents += amountCents
                    utilitiesSpentItems.add(BudgetBreakdownItem(label = label, amount = amount, kind = "posted"))
                }
                isEssentialExpense(exp, catName) -> {
                    postedEssentialExpensesCents += amountCents
                    essentialBreakdown.add(BudgetBreakdownItem(label = label, amount = amount, kind = "posted"))
                }
                else -> {
                    postedNonEssentialExpensesCents += amountCents
                    wantsSpentBreakdown.add(BudgetBreakdownItem(label = label, amount = amount, kind = "posted"))
                    recordWantsCategory(catName, amountCents, 1)
                    if (isCurrentMonth) {
                        val expDate = exp.expenseDate.take(10)
                        if (expDate == todayYmd) {
                            wantsSpentTodayCents += amountCents
                            wantsTodayItems.add(
                                WantsTodayItem(
                                    label = label,
                                    amount = amount,
                                    categoryName = catName ?: "Uncategorized",
                                    date = expDate
                                )
                            )
                        }
                        if (expDate >= weekStartYmd && expDate <= weekEndYmd) {
                            wantsSpentThisWeekCents += amountCents
                        }
                        if (expDate >= weekStartYmd) {
                            wantsSpentFromWeekStartOnwardCents += amountCents
                        }
                    }
                }
            }
        }

        val allTimeEmergencyFundSpentCents = scopedAllExpenses
            .filter { it.useEmergencyFund }
            .sumOf { max(0L, toCents(it.amount)) }

        val allTimeSinkingSpentByFundCents = mutableMapOf<String, Long>()
        for (exp in scopedAllExpenses) {
            if (isSinkingFundExpense(exp)) {
                val fundId = exp.sinkingFundId?.takeIf { it.isNotBlank() }
                if (fundId != null && existingSinkingFundIds.contains(fundId)) {
                    allTimeSinkingSpentByFundCents[fundId] =
                        (allTimeSinkingSpentByFundCents[fundId] ?: 0L) + max(0L, toCents(exp.amount))
                }
            }
        }

        val wantsCategoryBreakdown = wantsCatMap.entries
            .sortedByDescending { it.value.cents }
            .map { (catName, agg) ->
                WantsCategoryItem(
                    categoryName = catName,
                    amount = fromCents(agg.cents),
                    count = agg.count
                )
            }

        val committedEssentialsCents =
            essentialRecurringUnpostedCents + essentialVariableBillsReservedCents + postedEssentialExpensesCents

        // 4. Sinking Funds (centavo-rounded monthly set-aside, startDate, past-target stop & cycle rollover)
        var sinkingFundMonthlyCents = 0L
        val viewedYmInt = year * 12 + safeMonth
        val sinkingFundContributions = sinkingFunds
            .filter { it.isActive }
            .map { fund ->
                val directAddedCents = allTimeDirectSinkingByFundCents[fund.id] ?: 0L
                val transferNetCents = allTimeSinkingTransferNetByFundCents[fund.id] ?: 0L
                val spentCents = allTimeSinkingSpentByFundCents[fund.id] ?: 0L
                val savedCents = max(0L, toCents(fund.savedAmount))
                val effectiveSavedCents = max(0L, savedCents + directAddedCents + transferNetCents - spentCents)
                val targetCents = max(0L, toCents(fund.targetAmount))
                val remainingCents = max(0L, targetCents - effectiveSavedCents)
                val startLocalDate = parseLocalDate(fund.startDate)
                val targetLocalDate = parseLocalDate(fund.targetDate)
                val hasOverride = fund.monthlyOverride != null
                val overrideCents = if (hasOverride) max(0L, toCents(fund.monthlyOverride!!)) else 0L
                val cadence = fund.cadence.lowercase(Locale.US)

                var isNotStartedYet = false
                var isPastTarget = false
                val monthsRem: Int
                val monthlySetAsideCents: Long

                if (startLocalDate != null && viewedYmInt < (startLocalDate.year * 12 + startLocalDate.monthValue)) {
                    isNotStartedYet = true
                    monthlySetAsideCents = 0L
                    monthsRem = if (targetLocalDate != null) {
                        monthsInclusive(
                            YearMonth.of(startLocalDate.year, startLocalDate.monthValue),
                            YearMonth.of(targetLocalDate.year, targetLocalDate.monthValue)
                        )
                    } else {
                        1
                    }
                } else if (targetLocalDate == null) {
                    monthsRem = 1
                    monthlySetAsideCents = when {
                        remainingCents <= 0L -> 0L
                        hasOverride -> overrideCents
                        else -> remainingCents
                    }
                } else {
                    val targetYmInt = targetLocalDate.year * 12 + targetLocalDate.monthValue
                    if (cadence == "one_time" && viewedYmInt > targetYmInt) {
                        isPastTarget = true
                        monthsRem = 0
                        monthlySetAsideCents = 0L
                    } else if ((cadence == "semi_annual" || cadence == "annual") && viewedYmInt > targetYmInt) {
                        val step = if (cadence == "semi_annual") 6 else 12
                        var effectiveTargetYmInt = targetYmInt
                        while (effectiveTargetYmInt < viewedYmInt) {
                            effectiveTargetYmInt += step
                        }
                        monthsRem = (effectiveTargetYmInt - viewedYmInt) + 1
                        monthlySetAsideCents = when {
                            remainingCents <= 0L -> 0L
                            hasOverride -> overrideCents
                            else -> (remainingCents.toDouble() / max(1, monthsRem)).roundToLong()
                        }
                    } else {
                        monthsRem = (targetYmInt - viewedYmInt) + 1
                        monthlySetAsideCents = when {
                            remainingCents <= 0L -> 0L
                            hasOverride -> overrideCents
                            else -> (remainingCents.toDouble() / max(1, monthsRem)).roundToLong()
                        }
                    }
                }

                sinkingFundMonthlyCents += monthlySetAsideCents

                SinkingFundContribution(
                    fund = fund,
                    remainingAmount = fromCents(remainingCents),
                    monthsRemaining = monthsRem,
                    monthlySetAside = fromCents(monthlySetAsideCents),
                    directAdded = fromCents(directAddedCents),
                    effectiveSaved = fromCents(effectiveSavedCents),
                    spentFromFund = fromCents(spentCents),
                    isNotStartedYet = isNotStartedYet,
                    isPastTarget = isPastTarget
                )
            }
        val sinkingBreakdown = sinkingFundContributions.map { c ->
            BudgetBreakdownItem(label = c.fund.name, amount = c.monthlySetAside, kind = "fund")
        }

        // 5. Grocery & Utilities Budgets (base only in moneyLeftToAllocate) -> Left to Allocate -> Emergency Fund -> Wants
        val groceryBudgetCents = toCents(max(0.0, budgetSettings.groceryBudget))
        val effectiveGroceryBudgetCents =
            max(0L, groceryBudgetCents + extraGroceryIncomeCents + monthGroceryTransferNetCents)
        val groceryRemainingCents = effectiveGroceryBudgetCents - grocerySpentCents
        val groceryOverageCents = max(0L, grocerySpentCents - effectiveGroceryBudgetCents)

        val effectiveUtilitiesBudgetCents = if (utilitiesBudgetActive) {
            max(0L, utilitiesBudgetCents + extraUtilitiesIncomeCents + monthUtilitiesTransferNetCents)
        } else {
            0L
        }
        val utilitiesRemainingCents = if (utilitiesBudgetActive) {
            max(0L, effectiveUtilitiesBudgetCents - utilitiesSpentCents)
        } else {
            0L
        }
        val utilitiesOverageCents = if (utilitiesBudgetActive) {
            max(0L, utilitiesSpentCents - effectiveUtilitiesBudgetCents)
        } else {
            0L
        }

        val moneyLeftToAllocateCents =
            plannedIncomeCents - committedEssentialsCents - sinkingFundMonthlyCents - groceryBudgetCents - utilitiesBudgetCents
        val baseAllocatablePoolCents = moneyLeftToAllocateCents - essentialVariableBillsLeftoverCents
        val positiveBasePoolCents = max(0L, baseAllocatablePoolCents)

        val emergencyValue = max(0.0, budgetSettings.emergencyValue)
        val isFixedEmergency = budgetSettings.emergencyMode.equals("fixed", ignoreCase = true)
        val baseEmergencyAllocationCents = if (isFixedEmergency) {
            min(positiveBasePoolCents, toCents(emergencyValue))
        } else {
            (positiveBasePoolCents * (emergencyValue / 100.0)).roundToLong()
        }

        // 5a. Per-Income-Source Emergency Fund Breakdown (Marginal Sequential Attribution)
        val orderedIncomeSources = buildList {
            addAll(incomeSources.filter { it.isRecurring })
            addAll(incomeSources.filter { !it.isRecurring && it.kind == "carryover" })
            addAll(incomeSources.filter { !it.isRecurring && it.kind != "carryover" }.sortedBy { it.date })
        }
        val fixedDeductionsCents =
            committedEssentialsCents +
                sinkingFundMonthlyCents +
                groceryBudgetCents +
                utilitiesBudgetCents +
                essentialVariableBillsLeftoverCents
        var remainingDeductionsCents = max(0L, fixedDeductionsCents)
        var cumAllocCents = 0L
        var prevCumEfCents = 0L
        val emergencySourceBreakdown = orderedIncomeSources.map { src ->
            val srcCents = src.amountCents
            val absorbedCents = min(srcCents, remainingDeductionsCents)
            remainingDeductionsCents -= absorbedCents
            val allocatableCents = srcCents - absorbedCents
            val efCents = if (baseEmergencyAllocationCents <= 0L || allocatableCents <= 0L) {
                0L
            } else if (isFixedEmergency) {
                val taken = min(allocatableCents, max(0L, baseEmergencyAllocationCents - prevCumEfCents))
                prevCumEfCents += taken
                taken
            } else {
                cumAllocCents += allocatableCents
                val nextCumEfCents = (cumAllocCents * (emergencyValue / 100.0)).roundToLong()
                val delta = max(0L, nextCumEfCents - prevCumEfCents)
                prevCumEfCents = nextCumEfCents
                delta
            }
            EmergencySourceItem(
                label = src.label,
                incomeAmount = fromCents(srcCents),
                allocatableAmount = fromCents(allocatableCents),
                efAmount = fromCents(efCents),
                kind = src.kind,
                date = src.date.ifEmpty { null }
            )
        }
        val emergencyDirectItems = extraAllocationItems
            .filter { it.target == INCOME_ALLOC_EMERGENCY }
            .map {
                EmergencyDirectItem(
                    label = it.label,
                    amount = it.amount,
                    date = it.date.ifEmpty { null }
                )
            }

        // 5b. Unified Month-End Auto-Sweep (Grocery + Utilities + Unsettled Variable Bills + Unspent Wants -> Wants / EF)
        val wantsSweepMode = normalizeWantsSweepMode(budgetSettings.wantsSweepMode)
        val autoSweepItems = mutableListOf<AutoSweepItem>()
        var autoSweepToWantsCents = 0L
        var autoSweepToEmergencyCents = 0L
        var autoSweepGroceryLeftoverCents = 0L
        var autoSweepUtilitiesLeftoverCents = 0L
        var autoSweepBillsLeftoverCents = 0L
        var autoSweepWantsLeftoverCents = 0L
        var autoSweepWantsToWantsCents = 0L
        var autoSweepWantsToEmergencyCents = 0L

        if (includePriorMonthSweep && allExpenses != null && !isBeforeMonthFloor(prevYear, prevMonth) && todayYmd > prevMonthEnd) {
            val defaultPct = budgetSettings.defaultSpilloverWantsPct.coerceIn(0.0, 100.0)
            val prevExpenses = scopedAllExpenses.filter {
                val d = it.expenseDate.take(10)
                d >= prevMonthStart && d <= prevMonthEnd
            }
            val prevIncome = scopedAllIncome.filter {
                val d = it.incomeDate.take(10)
                d >= prevMonthStart && d <= prevMonthEnd
            }
            val prevTransfers = scopedTransfers.filter {
                val d = it.transferDate.take(10)
                d >= prevMonthStart && d <= prevMonthEnd
            }
            var prevMonthGroceryTransferNetCents = 0L
            var prevMonthUtilitiesTransferNetCents = 0L
            for (tx in prevTransfers) {
                val amtCents = max(0L, toCents(tx.amount))
                if (amtCents <= 0L) continue
                if (tx.toBucket == BUCKET_GROCERY) prevMonthGroceryTransferNetCents += amtCents
                if (tx.fromBucket == BUCKET_GROCERY) prevMonthGroceryTransferNetCents -= amtCents
                if (tx.toBucket == BUCKET_UTILITIES) prevMonthUtilitiesTransferNetCents += amtCents
                if (tx.fromBucket == BUCKET_UTILITIES) prevMonthUtilitiesTransferNetCents -= amtCents
            }
            val prevVbmMap = variableBillMonths
                .filter { it.year == prevYear && it.month == prevMonth }
                .associateBy { it.recurringId }

            val prevVariableBillExpenseIds = mutableSetOf<String>()
            for (rule in activeVariableBills) {
                val freq = rule.frequencyType.lowercase(Locale.US)
                val linked = prevExpenses.filter { exp ->
                    !exp.useEmergencyFund && !isSinkingFundExpense(exp) && (
                        exp.variableBillId == rule.id ||
                            exp.recurringId == rule.id ||
                            (exp.variableBillId.isNullOrBlank() &&
                                exp.recurringId.isNullOrBlank() &&
                                resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)?.id == rule.id)
                        )
                }
                val isFlexibleDue = freq == "flexible_monthly" &&
                    isRecurringStartedForMonth(rule, prevYear, prevMonth) &&
                    !isRecurringEndedForMonth(rule, prevYear, prevMonth)
                val isScheduledDue = freq != "flexible_monthly" && getRecurringOccurrencesInMonth(rule, prevYear, prevMonth).isNotEmpty()
                val isDue = isFlexibleDue || isScheduledDue || linked.isNotEmpty()
                if (!isDue) continue

                linked.forEach { prevVariableBillExpenseIds.add(it.id) }
                val isSettled = prevVbmMap[rule.id]?.isSettled == true
                if (isSettled) continue

                val capCents = max(0L, toCents(rule.amount))
                val prevActualCents = linked.sumOf { max(0L, toCents(it.amount)) }
                val leftoverCents = max(0L, capCents - prevActualCents)
                if (leftoverCents > 0L) {
                    val pct = rule.spilloverWantsPct.coerceIn(0.0, 100.0)
                    val toWantsCents = (leftoverCents * (pct / 100.0)).roundToLong()
                    val toEmergencyCents = leftoverCents - toWantsCents
                    autoSweepBillsLeftoverCents += leftoverCents
                    autoSweepToWantsCents += toWantsCents
                    autoSweepToEmergencyCents += toEmergencyCents
                    val billLabel = rule.description?.takeIf { it.isNotBlank() }
                        ?: rule.categories?.name
                        ?: "Variable Bill"
                    autoSweepItems.add(
                        AutoSweepItem(
                            label = "$billLabel ($prevMonthLabel)",
                            leftover = fromCents(leftoverCents),
                            toWants = fromCents(toWantsCents),
                            toEmergency = fromCents(toEmergencyCents),
                            kind = "variable_bill"
                        )
                    )
                }
            }

            var prevDirectGroceryIncomeCents = 0L
            var prevDirectUtilitiesIncomeCents = 0L
            for (inc in prevIncome) {
                val alloc = resolveIncomeAllocation(inc)
                val amountCents = max(0L, toCents(inc.amount))
                if (alloc == INCOME_ALLOC_GROCERY) {
                    prevDirectGroceryIncomeCents += amountCents
                } else if (alloc == INCOME_ALLOC_UTILITIES) {
                    prevDirectUtilitiesIncomeCents += amountCents
                } else if (alloc == INCOME_ALLOC_SPLIT) {
                    val s = normalizeAllocationSplitsCents(inc.allocationSplits, amountCents)
                    prevDirectGroceryIncomeCents += s.groceryCents
                    prevDirectUtilitiesIncomeCents += s.utilitiesCents
                }
            }
            val prevGroceryCapCents = max(0L, groceryBudgetCents + prevDirectGroceryIncomeCents + prevMonthGroceryTransferNetCents)
            val prevGrocerySpentCents = prevExpenses
                .filter { exp ->
                    !exp.useEmergencyFund &&
                        !isSinkingFundExpense(exp) &&
                        !prevVariableBillExpenseIds.contains(exp.id) &&
                        exp.variableBillId.isNullOrBlank() &&
                        isGroceryBudgetExpense(exp, exp.categories?.name)
                }
                .sumOf { max(0L, toCents(it.amount)) }
            val prevGroceryLeftoverCents = max(0L, prevGroceryCapCents - prevGrocerySpentCents)
            if (prevGroceryLeftoverCents > 0L) {
                val toWantsCents = (prevGroceryLeftoverCents * (defaultPct / 100.0)).roundToLong()
                val toEmergencyCents = prevGroceryLeftoverCents - toWantsCents
                autoSweepGroceryLeftoverCents = prevGroceryLeftoverCents
                autoSweepToWantsCents += toWantsCents
                autoSweepToEmergencyCents += toEmergencyCents
                autoSweepItems.add(
                    AutoSweepItem(
                        label = "Grocery Leftover ($prevMonthLabel)",
                        leftover = fromCents(prevGroceryLeftoverCents),
                        toWants = fromCents(toWantsCents),
                        toEmergency = fromCents(toEmergencyCents),
                        kind = "grocery"
                    )
                )
            }

            val prevUtilitiesBudgetActive =
                utilitiesBudgetCents > 0L || prevDirectUtilitiesIncomeCents > 0L || prevMonthUtilitiesTransferNetCents > 0L
            if (prevUtilitiesBudgetActive) {
                val prevUtilitiesCapCents = max(0L, utilitiesBudgetCents + prevDirectUtilitiesIncomeCents + prevMonthUtilitiesTransferNetCents)
                val prevUtilitiesSpentCents = prevExpenses
                    .filter { exp ->
                        !exp.useEmergencyFund &&
                            !isSinkingFundExpense(exp) &&
                            !prevVariableBillExpenseIds.contains(exp.id) &&
                            exp.variableBillId.isNullOrBlank() &&
                            isUtilitiesBudgetExpense(exp, exp.categories?.name)
                    }
                    .sumOf { max(0L, toCents(it.amount)) }
                val prevUtilitiesLeftoverCents = max(0L, prevUtilitiesCapCents - prevUtilitiesSpentCents)
                if (prevUtilitiesLeftoverCents > 0L) {
                    val toWantsCents = (prevUtilitiesLeftoverCents * (defaultPct / 100.0)).roundToLong()
                    val toEmergencyCents = prevUtilitiesLeftoverCents - toWantsCents
                    autoSweepUtilitiesLeftoverCents = prevUtilitiesLeftoverCents
                    autoSweepToWantsCents += toWantsCents
                    autoSweepToEmergencyCents += toEmergencyCents
                    autoSweepItems.add(
                        AutoSweepItem(
                            label = "Utilities Leftover ($prevMonthLabel)",
                            leftover = fromCents(prevUtilitiesLeftoverCents),
                            toWants = fromCents(toWantsCents),
                            toEmergency = fromCents(toEmergencyCents),
                            kind = "utilities"
                        )
                    )
                }
            }

            if (allIncome != null && wantsSweepMode != WANTS_SWEEP_MANUAL) {
                val prevPlan = computeBudgetPlan(
                    year = prevYear,
                    month = prevMonth,
                    monthExpenses = prevExpenses,
                    monthIncome = prevIncome,
                    recurring = recurring,
                    budgetSettings = budgetSettings,
                    sinkingFunds = sinkingFunds,
                    variableBillMonths = variableBillMonths,
                    today = today,
                    visibleWalletIds = visibleWalletIds,
                    allIncome = scopedAllIncome,
                    allExpenses = scopedAllExpenses,
                    bucketTransfers = bucketTransfers,
                    includePriorMonthSweep = false
                )
                val prevWantsLeftoverCents = max(0L, toCents(prevPlan.wantsLeftMonth))
                if (prevWantsLeftoverCents > 0L) {
                    val wantsToWantsCents: Long
                    val wantsToEmergencyCents: Long
                    when (wantsSweepMode) {
                        WANTS_SWEEP_EMERGENCY_100 -> {
                            wantsToWantsCents = 0L
                            wantsToEmergencyCents = prevWantsLeftoverCents
                        }
                        WANTS_SWEEP_WANTS_100 -> {
                            wantsToWantsCents = prevWantsLeftoverCents
                            wantsToEmergencyCents = 0L
                        }
                        else -> {
                            wantsToWantsCents = (prevWantsLeftoverCents + 1L) / 2L
                            wantsToEmergencyCents = prevWantsLeftoverCents - wantsToWantsCents
                        }
                    }
                    autoSweepWantsLeftoverCents = prevWantsLeftoverCents
                    autoSweepWantsToWantsCents = wantsToWantsCents
                    autoSweepWantsToEmergencyCents = wantsToEmergencyCents
                    autoSweepToWantsCents += wantsToWantsCents
                    autoSweepToEmergencyCents += wantsToEmergencyCents
                    autoSweepItems.add(
                        AutoSweepItem(
                            label = "Unspent Wants ($prevMonthLabel)",
                            leftover = fromCents(prevWantsLeftoverCents),
                            toWants = fromCents(wantsToWantsCents),
                            toEmergency = fromCents(wantsToEmergencyCents),
                            kind = "wants"
                        )
                    )
                }
            }
        }

        val priorMonthAutoSweep = PriorMonthAutoSweep(
            total = fromCents(autoSweepToWantsCents + autoSweepToEmergencyCents),
            toWants = fromCents(autoSweepToWantsCents),
            toEmergency = fromCents(autoSweepToEmergencyCents),
            groceryLeftover = fromCents(autoSweepGroceryLeftoverCents),
            utilitiesLeftover = fromCents(autoSweepUtilitiesLeftoverCents),
            billsLeftover = fromCents(autoSweepBillsLeftoverCents),
            items = autoSweepItems,
            wantsLeftover = fromCents(autoSweepWantsLeftoverCents),
            wantsToWants = fromCents(autoSweepWantsToWantsCents),
            wantsToEmergency = fromCents(autoSweepWantsToEmergencyCents),
            wantsSweepMode = wantsSweepMode
        )

        val emergencyAllocationCents =
            baseEmergencyAllocationCents + totalSpilloverToEmergencyCents + autoSweepToEmergencyCents
        val settledEmergencyBalanceCents =
            toCents(budgetSettings.emergencyCurrentBalance) +
                allTimeDirectEmergencyIncomeCents +
                allTimeEfNetTransferCents -
                allTimeEmergencyFundSpentCents
        val effectiveEmergencyBalanceCents = settledEmergencyBalanceCents
        val monthEmergencyPlanRemainingCents = max(0L, emergencyAllocationCents - monthEfLockedFromPlanCents)
        val projectedEmergencyBalanceCents = settledEmergencyBalanceCents + monthEmergencyPlanRemainingCents

        val baseEmergencyAllocation = fromCents(baseEmergencyAllocationCents)
        val totalSpilloverToEmergency = fromCents(totalSpilloverToEmergencyCents)

        val emergencyBreakdown = mutableListOf<BudgetBreakdownItem>()
        if (baseEmergencyAllocationCents > 0L) {
            val efLabel = if (budgetSettings.emergencyMode.equals("fixed", ignoreCase = true)) {
                "Fixed Monthly Reserve"
            } else {
                val pctLabel = if (emergencyValue % 1.0 == 0.0) {
                    emergencyValue.toInt().toString()
                } else {
                    emergencyValue.toString()
                }
                "$pctLabel% of Left to Allocate"
            }
            emergencyBreakdown.add(BudgetBreakdownItem(label = efLabel, amount = baseEmergencyAllocation, kind = "base"))
        }
        if (totalSpilloverToEmergencyCents > 0L) {
            emergencyBreakdown.add(
                BudgetBreakdownItem(label = "Bill Savings Spillover", amount = totalSpilloverToEmergency, kind = "spillover")
            )
        }
        if (autoSweepToEmergencyCents > 0L) {
            for (item in autoSweepItems) {
                if (item.toEmergency > 0.0) {
                    emergencyBreakdown.add(
                        BudgetBreakdownItem(
                            label = "Auto-Sweep: ${item.label}",
                            amount = item.toEmergency,
                            kind = "autosweep"
                        )
                    )
                }
            }
        }

        val baseWantsFromBudgetCents =
            baseAllocatablePoolCents - baseEmergencyAllocationCents - nonEssentialVariableBillsLeftoverCents
        val wantsAllowanceCents =
            baseWantsFromBudgetCents +
                totalSpilloverToWantsCents -
                totalVariableBillOveragesCents -
                groceryOverageCents -
                utilitiesOverageCents +
                extraWantsIncomeCents +
                monthWantsTransferNetCents +
                autoSweepToWantsCents

        val wantsAllowanceBreakdown = mutableListOf(
            BudgetBreakdownItem(label = "Remaining Budget Pool", amount = fromCents(baseWantsFromBudgetCents), kind = "base")
        )
        if (extraWantsIncomeCents > 0L) {
            wantsAllowanceBreakdown.addAll(directWantsItems)
        }
        if (monthWantsTransferNetCents != 0L) {
            wantsAllowanceBreakdown.add(
                BudgetBreakdownItem(
                    label = "Bucket Transfers",
                    amount = fromCents(monthWantsTransferNetCents),
                    kind = "transfer"
                )
            )
        }
        if (totalSpilloverToWantsCents > 0L) {
            wantsAllowanceBreakdown.add(
                BudgetBreakdownItem(label = "Bill Savings Spillover", amount = fromCents(totalSpilloverToWantsCents), kind = "spillover")
            )
        }
        if (autoSweepToWantsCents > 0L) {
            for (item in autoSweepItems) {
                if (item.toWants > 0.0) {
                    wantsAllowanceBreakdown.add(
                        BudgetBreakdownItem(
                            label = "Auto-Sweep: ${item.label}",
                            amount = item.toWants,
                            kind = "autosweep"
                        )
                    )
                }
            }
        }
        if (totalVariableBillOveragesCents > 0L) {
            wantsAllowanceBreakdown.add(
                BudgetBreakdownItem(label = "Variable Bill Overage", amount = -fromCents(totalVariableBillOveragesCents), kind = "overage")
            )
        }
        if (groceryOverageCents > 0L) {
            wantsAllowanceBreakdown.add(
                BudgetBreakdownItem(label = "Grocery Overage", amount = -fromCents(groceryOverageCents), kind = "overage")
            )
        }
        if (utilitiesOverageCents > 0L) {
            wantsAllowanceBreakdown.add(
                BudgetBreakdownItem(label = "Utilities Overage", amount = -fromCents(utilitiesOverageCents), kind = "overage")
            )
        }

        val wantsCommittedAndSpentCents = nonEssentialRecurringCommittedCents + postedNonEssentialExpensesCents
        val wantsLeftMonthCents = wantsAllowanceCents - wantsCommittedAndSpentCents
        val wantsLeftMonth = fromCents(wantsLeftMonthCents)

        // 6. Daily / Weekly Pacing
        val remainingDaysInMonth = if (isCurrentMonth) {
            max(1, totalDays - today.dayOfMonth + 1)
        } else {
            totalDays
        }
        val wantsPerDay = wantsLeftMonth / remainingDaysInMonth
        val wantsPerWeek = wantsLeftMonth / max(1.0, remainingDaysInMonth / 7.0)

        val todaySafeBudgetCents: Long
        val todayWantsRemainingCents: Long
        val isOverToday: Boolean
        val weekSafeBudgetCents: Long
        val wantsLeftThisWeekCents: Long
        val isOverThisWeek: Boolean
        val wantsPerDayAfterToday: Double

        if (isCurrentMonth) {
            val wantsLeftStartOfTodayCents = wantsLeftMonthCents + wantsSpentTodayCents
            todaySafeBudgetCents = max(0L, (wantsLeftStartOfTodayCents.toDouble() / remainingDaysInMonth).roundToLong())
            todayWantsRemainingCents = todaySafeBudgetCents - wantsSpentTodayCents
            isOverToday = todayWantsRemainingCents < 0L

            val wantsLeftAtWeekStartCents = wantsLeftMonthCents + wantsSpentFromWeekStartOnwardCents
            weekSafeBudgetCents = max(
                0L,
                ((wantsLeftAtWeekStartCents.toDouble() * weekDaysInMonth) / daysFromWeekStartToMonthEnd).roundToLong()
            )
            wantsLeftThisWeekCents = min(weekSafeBudgetCents - wantsSpentThisWeekCents, wantsLeftMonthCents)
            isOverThisWeek = wantsLeftThisWeekCents < 0L
            wantsPerDayAfterToday = if (remainingDaysAfterToday > 0) {
                fromCents(wantsLeftMonthCents) / remainingDaysAfterToday
            } else {
                0.0
            }
        } else {
            wantsSpentTodayCents = 0L
            wantsTodayItems.clear()
            todaySafeBudgetCents = max(0L, (wantsLeftMonthCents.toDouble() / remainingDaysInMonth).roundToLong())
            todayWantsRemainingCents = todaySafeBudgetCents
            isOverToday = false
            wantsSpentThisWeekCents = 0L
            weekSafeBudgetCents = max(0L, (wantsLeftMonthCents.toDouble() / max(1.0, remainingDaysInMonth / 7.0)).roundToLong())
            wantsLeftThisWeekCents = min(weekSafeBudgetCents, wantsLeftMonthCents)
            isOverThisWeek = false
            wantsPerDayAfterToday = 0.0
        }

        // 7. Flexible monthly pending items
        val flexiblePendingItems = activeRecurring
            .filter {
                it.frequencyType.equals("flexible_monthly", ignoreCase = true) &&
                    isRecurringStartedForMonth(it, year, safeMonth) &&
                    !isRecurringEndedForMonth(it, year, safeMonth)
            }
            .map { rule ->
                if (rule.type.equals("income", ignoreCase = true)) {
                    val matched = scopedIncome.filter { matchesRecurringIncomeRow(it, rule) }
                    FlexiblePendingItem(
                        rule = rule,
                        postedThisMonth = fromCents(matched.sumOf { toCents(it.amount) }),
                        isSettledThisMonth = matched.isNotEmpty()
                    )
                } else {
                    val matched = scopedExpenses.filter { exp ->
                        !exp.useEmergencyFund && !isSinkingFundExpense(exp) && (
                            exp.variableBillId == rule.id ||
                                exp.recurringId == rule.id ||
                                (rule.isVariableBill &&
                                    exp.variableBillId.isNullOrBlank() &&
                                    exp.recurringId.isNullOrBlank() &&
                                    resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)?.id == rule.id)
                            )
                    }
                    FlexiblePendingItem(
                        rule = rule,
                        postedThisMonth = fromCents(matched.sumOf { toCents(it.amount) }),
                        isSettledThisMonth = matched.isNotEmpty()
                    )
                }
            }

        return BudgetPlanSummary(
            year = year,
            month = safeMonth,
            plannedIncome = fromCents(plannedIncomeCents),
            postedIncome = fromCents(postedIncomeCents),
            unpostedRecurringIncome = fromCents(unpostedRecurringIncomeCents),
            otherCashTotal = fromCents(otherCashTotalCents),
            otherCashItems = otherCashItems,
            extraWantsIncome = fromCents(extraWantsIncomeCents),
            extraGroceryIncome = fromCents(extraGroceryIncomeCents),
            effectiveGroceryBudget = fromCents(effectiveGroceryBudgetCents),
            directGroceryItems = directGroceryItems,
            monthDirectEmergencyIncome = fromCents(monthDirectEmergencyIncomeCents),
            monthDirectSinkingIncome = fromCents(monthDirectSinkingIncomeCents),
            savedForNextMonth = fromCents(savedForNextMonthCents),
            priorMonthCarryover = fromCents(priorMonthCarryoverCents),
            extraAllocationsTotal = fromCents(extraAllocationsTotalCents),
            extraAllocationItems = extraAllocationItems,
            priorMonthAutoSweep = priorMonthAutoSweep,
            allTimeDirectEmergencyIncome = fromCents(allTimeDirectEmergencyIncomeCents),
            monthEmergencyFundSpent = fromCents(monthEmergencyFundSpentCents),
            allTimeEmergencyFundSpent = fromCents(allTimeEmergencyFundSpentCents),
            emergencyFundSpentItems = emergencyFundSpentItems,
            effectiveEmergencyBalance = fromCents(effectiveEmergencyBalanceCents),
            settledEmergencyBalance = fromCents(settledEmergencyBalanceCents),
            monthEfLockedFromPlan = fromCents(monthEfLockedFromPlanCents),
            monthEmergencyPlanRemaining = fromCents(monthEmergencyPlanRemainingCents),
            projectedEmergencyBalance = fromCents(projectedEmergencyBalanceCents),
            allTimeEfNetTransfer = fromCents(allTimeEfNetTransferCents),
            monthEfTransferItems = monthEfTransferItems,
            monthBucketTransfers = monthBucketTransfers,
            extraUtilitiesIncome = fromCents(extraUtilitiesIncomeCents),
            directUtilitiesItems = directUtilitiesItems,
            monthUtilitiesTransferNet = fromCents(monthUtilitiesTransferNetCents),
            effectiveUtilitiesBudget = fromCents(effectiveUtilitiesBudgetCents),
            utilitiesBudget = fromCents(utilitiesBudgetCents),
            utilitiesBudgetActive = utilitiesBudgetActive,
            utilitiesSpent = fromCents(utilitiesSpentCents),
            utilitiesRemaining = fromCents(utilitiesRemainingCents),
            utilitiesOverage = fromCents(utilitiesOverageCents),
            utilitiesSpentItems = utilitiesSpentItems,
            monthGroceryTransferNet = fromCents(monthGroceryTransferNetCents),
            monthWantsTransferNet = fromCents(monthWantsTransferNetCents),
            wantsCategoryBreakdown = wantsCategoryBreakdown,
            committedEssentials = fromCents(committedEssentialsCents),
            essentialRecurringUnposted = fromCents(essentialRecurringUnpostedCents),
            essentialVariableBillsReserved = fromCents(essentialVariableBillsReservedCents),
            postedEssentialExpenses = fromCents(postedEssentialExpensesCents),
            sinkingFundMonthly = fromCents(sinkingFundMonthlyCents),
            sinkingFundContributions = sinkingFundContributions,
            moneyLeftToAllocate = fromCents(moneyLeftToAllocateCents),
            baseEmergencyAllocation = baseEmergencyAllocation,
            emergencyAllocation = fromCents(emergencyAllocationCents),
            wantsAllowance = fromCents(wantsAllowanceCents),
            nonEssentialRecurringCommitted = fromCents(nonEssentialRecurringCommittedCents),
            postedNonEssentialExpenses = fromCents(postedNonEssentialExpensesCents),
            wantsCommittedAndSpent = fromCents(wantsCommittedAndSpentCents),
            wantsLeftMonth = wantsLeftMonth,
            remainingDaysInMonth = remainingDaysInMonth,
            wantsPerDay = wantsPerDay,
            wantsPerWeek = wantsPerWeek,
            isCurrentMonth = isCurrentMonth,
            remainingDaysAfterToday = remainingDaysAfterToday,
            wantsSpentToday = fromCents(wantsSpentTodayCents),
            todaySafeBudget = fromCents(todaySafeBudgetCents),
            todayWantsRemaining = fromCents(todayWantsRemainingCents),
            isOverToday = isOverToday,
            wantsTodayItems = wantsTodayItems.toList(),
            wantsSpentThisWeek = fromCents(wantsSpentThisWeekCents),
            weekSafeBudget = fromCents(weekSafeBudgetCents),
            wantsLeftThisWeek = fromCents(wantsLeftThisWeekCents),
            isOverThisWeek = isOverThisWeek,
            weekStartYmd = weekStartYmd,
            weekEndYmd = weekEndYmd,
            weekDaysInMonth = weekDaysInMonth,
            wantsPerDayAfterToday = wantsPerDayAfterToday,
            variableBills = variableBills,
            totalSpilloverToWants = fromCents(totalSpilloverToWantsCents),
            totalSpilloverToEmergency = totalSpilloverToEmergency,
            totalVariableBillOverages = fromCents(totalVariableBillOveragesCents),
            flexiblePendingItems = flexiblePendingItems,
            incomeBreakdown = incomeBreakdown,
            essentialBreakdown = essentialBreakdown,
            sinkingBreakdown = sinkingBreakdown,
            emergencyBreakdown = emergencyBreakdown,
            emergencySourceBreakdown = emergencySourceBreakdown,
            emergencyDirectItems = emergencyDirectItems,
            wantsAllowanceBreakdown = wantsAllowanceBreakdown,
            wantsSpentBreakdown = wantsSpentBreakdown,
            groceryBudget = fromCents(groceryBudgetCents),
            grocerySpent = fromCents(grocerySpentCents),
            groceryRemaining = fromCents(groceryRemainingCents),
            groceryOverage = fromCents(groceryOverageCents),
            monthSinkingFundSpent = fromCents(monthSinkingFundSpentCents),
            sinkingFundSpentItems = sinkingFundSpentItems,
            budgetSettings = budgetSettings.copy(wantsSweepMode = wantsSweepMode)
        )
    }

    private class SimForecastFund(
        val fund: SinkingFund,
        var savedCents: Long,
        val targetCents: Long,
        val startYmInt: Int?,
        var effectiveTargetYmInt: Int?,
        val cadence: String,
        val overrideCents: Long?
    )

    /**
     * Computes Clean Baseline Budget Forecast across [monthsCount] months starting at ([startYear], [startMonth]).
     * Pure foundation ONLY: no overages, no prior-month auto-sweeps, no ad-hoc expenses, no one-off transfers, no windfalls.
     */
    fun computeBudgetForecast(
        startYear: Int,
        startMonth: Int,
        monthsCount: Int = 12,
        currentYear: Int = LocalDate.now().year,
        currentMonth: Int = LocalDate.now().monthValue,
        recurring: List<RecurringTransaction> = emptyList(),
        budgetSettings: BudgetSettings = BudgetSettings(),
        sinkingFunds: List<SinkingFund> = emptyList(),
        allIncome: List<Income> = emptyList(),
        allExpenses: List<Expense> = emptyList(),
        bucketTransfers: List<BucketTransfer> = emptyList(),
        startingEfBalance: Double? = null,
        visibleWalletIds: Set<String>? = null
    ): BudgetForecast {
        val safeStartMonth = startMonth.coerceIn(1, 12)
        val safeCurrentMonth = currentMonth.coerceIn(1, 12)
        val safeMonthsCount = monthsCount.coerceIn(1, 36)

        fun inWalletScope(wId: String): Boolean =
            visibleWalletIds == null || visibleWalletIds.isEmpty() || visibleWalletIds.contains(wId)

        val activeRecurring = recurring.filter { it.isActive && inWalletScope(it.walletId) }
        val scopedAllIncome = allIncome.filter { inWalletScope(it.walletId) }
        val scopedAllExpenses = allExpenses.filter { inWalletScope(it.walletId) }
        val existingSinkingFundIds = sinkingFunds.mapTo(mutableSetOf()) { it.id }

        var allTimeDirectEmergencyIncomeCents = 0L
        val allTimeDirectSinkingByFundCents = mutableMapOf<String, Long>()
        for (inc in scopedAllIncome) {
            val alloc = resolveIncomeAllocation(inc)
            val amountCents = max(0L, toCents(inc.amount))
            if (alloc == INCOME_ALLOC_EMERGENCY) {
                allTimeDirectEmergencyIncomeCents += amountCents
            } else if (alloc == INCOME_ALLOC_SINKING) {
                val fundId = inc.sinkingFundId?.takeIf { it.isNotBlank() }
                if (fundId != null && existingSinkingFundIds.contains(fundId)) {
                    allTimeDirectSinkingByFundCents[fundId] =
                        (allTimeDirectSinkingByFundCents[fundId] ?: 0L) + amountCents
                }
            } else if (alloc == INCOME_ALLOC_SPLIT) {
                val s = normalizeAllocationSplitsCents(inc.allocationSplits, amountCents)
                allTimeDirectEmergencyIncomeCents += s.emergencyCents
                val splitFundId = s.sinkingFundId?.takeIf { it.isNotBlank() }
                    ?: inc.sinkingFundId?.takeIf { it.isNotBlank() }
                if (s.sinkingCents > 0L && splitFundId != null && existingSinkingFundIds.contains(splitFundId)) {
                    allTimeDirectSinkingByFundCents[splitFundId] =
                        (allTimeDirectSinkingByFundCents[splitFundId] ?: 0L) + s.sinkingCents
                }
            }
        }

        val scopedTransfers = bucketTransfers.filter { tx ->
            val isOrphanSinkingTransfer =
                (tx.fromBucket == BUCKET_SINKING &&
                    (tx.fromSinkingFundId.isNullOrBlank() || !existingSinkingFundIds.contains(tx.fromSinkingFundId))) ||
                    (tx.toBucket == BUCKET_SINKING &&
                        (tx.toSinkingFundId.isNullOrBlank() || !existingSinkingFundIds.contains(tx.toSinkingFundId)))
            !isOrphanSinkingTransfer && tx.transferDate.take(10) >= LEDGER_START_DATE
        }
        var allTimeEfNetTransferCents = 0L
        val allTimeSinkingTransferNetByFundCents = mutableMapOf<String, Long>()
        for (tx in scopedTransfers) {
            val amtCents = max(0L, toCents(tx.amount))
            if (amtCents <= 0L) continue
            if (tx.toBucket == BUCKET_EMERGENCY) allTimeEfNetTransferCents += amtCents
            if (tx.fromBucket == BUCKET_EMERGENCY) allTimeEfNetTransferCents -= amtCents
            if (tx.toBucket == BUCKET_SINKING && !tx.toSinkingFundId.isNullOrBlank()) {
                allTimeSinkingTransferNetByFundCents[tx.toSinkingFundId] =
                    (allTimeSinkingTransferNetByFundCents[tx.toSinkingFundId] ?: 0L) + amtCents
            }
            if (tx.fromBucket == BUCKET_SINKING && !tx.fromSinkingFundId.isNullOrBlank()) {
                allTimeSinkingTransferNetByFundCents[tx.fromSinkingFundId] =
                    (allTimeSinkingTransferNetByFundCents[tx.fromSinkingFundId] ?: 0L) - amtCents
            }
        }

        val allTimeEmergencyFundSpentCents = scopedAllExpenses
            .filter { it.useEmergencyFund }
            .sumOf { max(0L, toCents(it.amount)) }

        val allTimeSinkingSpentByFundCents = mutableMapOf<String, Long>()
        for (exp in scopedAllExpenses) {
            if (isSinkingFundExpense(exp)) {
                val fundId = exp.sinkingFundId?.takeIf { it.isNotBlank() }
                if (fundId != null && existingSinkingFundIds.contains(fundId)) {
                    allTimeSinkingSpentByFundCents[fundId] =
                        (allTimeSinkingSpentByFundCents[fundId] ?: 0L) + max(0L, toCents(exp.amount))
                }
            }
        }

        val settledEmergencyBalanceCents =
            toCents(budgetSettings.emergencyCurrentBalance) +
                allTimeDirectEmergencyIncomeCents +
                allTimeEfNetTransferCents -
                allTimeEmergencyFundSpentCents
        var runningEfBalanceCents = if (startingEfBalance != null) {
            toCents(startingEfBalance)
        } else {
            settledEmergencyBalanceCents
        }

        val simFunds = sinkingFunds
            .filter { it.isActive }
            .map { fund ->
                val directAddedCents = allTimeDirectSinkingByFundCents[fund.id] ?: 0L
                val transferNetCents = allTimeSinkingTransferNetByFundCents[fund.id] ?: 0L
                val spentCents = allTimeSinkingSpentByFundCents[fund.id] ?: 0L
                val baseSavedCents = max(0L, toCents(fund.savedAmount))
                val effectiveSavedCents = max(0L, baseSavedCents + directAddedCents + transferNetCents - spentCents)
                val startParsed = parseLocalDate(fund.startDate)
                val targetParsed = parseLocalDate(fund.targetDate)
                SimForecastFund(
                    fund = fund,
                    savedCents = effectiveSavedCents,
                    targetCents = max(0L, toCents(fund.targetAmount)),
                    startYmInt = startParsed?.let { it.year * 12 + it.monthValue },
                    effectiveTargetYmInt = targetParsed?.let { it.year * 12 + it.monthValue },
                    cadence = fund.cadence.lowercase(Locale.US),
                    overrideCents = fund.monthlyOverride?.let { max(0L, toCents(it)) }
                )
            }

        fun stepSimFund(sf: SimForecastFund, ymInt: Int): Long {
            if (sf.startYmInt != null && ymInt < sf.startYmInt) return 0L
            val targetYm = sf.effectiveTargetYmInt
            if (targetYm != null && ymInt > targetYm) {
                if (sf.cadence == "semi_annual" || sf.cadence == "annual") {
                    val step = if (sf.cadence == "semi_annual") 6 else 12
                    var rolled = targetYm
                    while (rolled < ymInt) {
                        rolled += step
                    }
                    sf.effectiveTargetYmInt = rolled
                    sf.savedCents = max(0L, sf.savedCents - sf.targetCents)
                }
            }

            val monthlySetAsideCents: Long = when {
                sf.effectiveTargetYmInt == null -> {
                    val remaining = max(0L, sf.targetCents - sf.savedCents)
                    when {
                        remaining <= 0L -> 0L
                        sf.overrideCents != null -> sf.overrideCents
                        else -> remaining
                    }
                }
                sf.cadence == "one_time" && ymInt > sf.effectiveTargetYmInt!! -> 0L
                else -> {
                    val monthsRem = (sf.effectiveTargetYmInt!! - ymInt) + 1
                    val remaining = max(0L, sf.targetCents - sf.savedCents)
                    when {
                        remaining <= 0L -> 0L
                        sf.overrideCents != null -> sf.overrideCents
                        else -> (remaining.toDouble() / max(1, monthsRem)).roundToLong()
                    }
                }
            }
            sf.savedCents += monthlySetAsideCents
            return monthlySetAsideCents
        }

        val currentYmInt = currentYear * 12 + safeCurrentMonth
        val startYmInt = startYear * 12 + safeStartMonth
        if (startYmInt > currentYmInt) {
            for (interveningYmInt in currentYmInt until startYmInt) {
                for (sf in simFunds) {
                    stepSimFund(sf, interveningYmInt)
                }
            }
        }

        val groceryBudgetCents = toCents(max(0.0, budgetSettings.groceryBudget))
        val utilitiesBudgetCents = toCents(max(0.0, budgetSettings.utilitiesBudget))
        val emergencyValue = max(0.0, budgetSettings.emergencyValue)
        val isFixedEmergency = budgetSettings.emergencyMode.equals("fixed", ignoreCase = true)
        val labelFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

        val forecastMonths = mutableListOf<ForecastMonth>()
        val startYm = YearMonth.of(startYear, safeStartMonth)

        for (offset in 0 until safeMonthsCount) {
            val ym = startYm.plusMonths(offset.toLong())
            val y = ym.year
            val m = ym.monthValue
            val curYmInt = y * 12 + m
            val daysInMonth = ym.lengthOfMonth()
            val label = ym.atDay(1).format(labelFormatter)

            var recurringIncomeCents = 0L
            var essentialCommitmentsCents = 0L
            var nonEssentialRecurringCents = 0L
            val incomeItems = mutableListOf<BudgetBreakdownItem>()
            val essentialItems = mutableListOf<BudgetBreakdownItem>()
            val wantsRecurringItems = mutableListOf<BudgetBreakdownItem>()

            for (rule in activeRecurring) {
                val freq = rule.frequencyType.lowercase(Locale.US)
                val isIncome = rule.type.equals("income", ignoreCase = true)
                val ruleCents = max(0L, toCents(rule.amount))
                if (ruleCents <= 0L) continue

                val count = if (rule.isVariableBill) {
                    val isDue = if (freq == "flexible_monthly") {
                        isRecurringStartedForMonth(rule, y, m) && !isRecurringEndedForMonth(rule, y, m)
                    } else {
                        getRecurringOccurrencesInMonth(rule, y, m).isNotEmpty()
                    }
                    if (isDue) 1 else 0
                } else if (freq == "flexible_monthly") {
                    if (isRecurringStartedForMonth(rule, y, m) && !isRecurringEndedForMonth(rule, y, m)) 1 else 0
                } else {
                    getRecurringOccurrencesInMonth(rule, y, m).size
                }
                if (count <= 0) continue

                val totalCents = ruleCents * count
                val baseTitle = rule.description?.takeIf { it.isNotBlank() }
                    ?: rule.categories?.name
                    ?: if (isIncome) "Recurring Income" else "Recurring Expense"
                val itemLabel = if (count > 1) "$baseTitle (×$count)" else baseTitle

                if (isIncome) {
                    recurringIncomeCents += totalCents
                    incomeItems.add(BudgetBreakdownItem(label = itemLabel, amount = fromCents(totalCents), kind = "recurring"))
                } else {
                    val expClass = resolveRecurringExpenseClass(rule)
                    val kind = if (rule.isVariableBill) "variable_bill" else "scheduled"
                    if (expClass == EXPENSE_CLASS_ESSENTIAL) {
                        essentialCommitmentsCents += totalCents
                        essentialItems.add(BudgetBreakdownItem(label = itemLabel, amount = fromCents(totalCents), kind = kind))
                    } else {
                        nonEssentialRecurringCents += totalCents
                        wantsRecurringItems.add(BudgetBreakdownItem(label = itemLabel, amount = fromCents(totalCents), kind = kind))
                    }
                }
            }

            var sinkingFundMonthlyCents = 0L
            val sinkingItems = mutableListOf<BudgetBreakdownItem>()
            for (sf in simFunds) {
                val monthlyCents = stepSimFund(sf, curYmInt)
                sinkingFundMonthlyCents += monthlyCents
                sinkingItems.add(BudgetBreakdownItem(label = sf.fund.name, amount = fromCents(monthlyCents), kind = "fund"))
            }

            val leftToAllocateCents =
                recurringIncomeCents -
                    essentialCommitmentsCents -
                    sinkingFundMonthlyCents -
                    groceryBudgetCents -
                    utilitiesBudgetCents
            val positivePoolCents = max(0L, leftToAllocateCents)
            val emergencyAllocationCents = if (isFixedEmergency) {
                min(positivePoolCents, toCents(emergencyValue))
            } else {
                (positivePoolCents * (emergencyValue / 100.0)).roundToLong()
            }
            runningEfBalanceCents += emergencyAllocationCents

            val wantsAllowanceCents = leftToAllocateCents - emergencyAllocationCents - nonEssentialRecurringCents
            val wantsAllowance = fromCents(wantsAllowanceCents)
            val wantsPerDay = wantsAllowance / daysInMonth
            val wantsPerWeek = wantsAllowance / max(1.0, daysInMonth / 7.0)

            forecastMonths.add(
                ForecastMonth(
                    year = y,
                    month = m,
                    label = label,
                    recurringIncome = fromCents(recurringIncomeCents),
                    essentialCommitments = fromCents(essentialCommitmentsCents),
                    nonEssentialRecurring = fromCents(nonEssentialRecurringCents),
                    sinkingFundMonthly = fromCents(sinkingFundMonthlyCents),
                    groceryBudget = fromCents(groceryBudgetCents),
                    utilitiesBudget = fromCents(utilitiesBudgetCents),
                    leftToAllocate = fromCents(leftToAllocateCents),
                    emergencyAllocation = fromCents(emergencyAllocationCents),
                    wantsAllowance = wantsAllowance,
                    wantsPerDay = wantsPerDay,
                    wantsPerWeek = wantsPerWeek,
                    projectedEfBalance = fromCents(runningEfBalanceCents),
                    isDeficit = wantsAllowanceCents < 0L || leftToAllocateCents < 0L,
                    incomeItems = incomeItems,
                    essentialItems = essentialItems,
                    sinkingItems = sinkingItems,
                    wantsRecurringItems = wantsRecurringItems
                )
            )
        }

        val averageWantsAllowance = if (forecastMonths.isNotEmpty()) {
            fromCents(
                (forecastMonths.sumOf { toCents(it.wantsAllowance) }.toDouble() / forecastMonths.size).roundToLong()
            )
        } else {
            0.0
        }
        val lowestWantsMonth = forecastMonths.minByOrNull { toCents(it.wantsAllowance) }
        val deficitMonthCount = forecastMonths.count { it.isDeficit }
        val endingProjectedEfBalance = forecastMonths.lastOrNull()?.projectedEfBalance
            ?: fromCents(runningEfBalanceCents)

        return BudgetForecast(
            startYear = startYear,
            startMonth = safeStartMonth,
            monthsCount = safeMonthsCount,
            months = forecastMonths,
            averageWantsAllowance = averageWantsAllowance,
            lowestWantsMonth = lowestWantsMonth,
            deficitMonthCount = deficitMonthCount,
            endingProjectedEfBalance = endingProjectedEfBalance
        )
    }

    private fun computeUnpostedRecurringForMonthCents(
        income: List<Income>,
        expenses: List<Expense>,
        recurringTransactions: List<RecurringTransaction>,
        year: Int,
        month: Int
    ): Pair<Long, Long> {
        val safeMonth = month.coerceIn(1, 12)
        val ym = YearMonth.of(year, safeMonth)
        val monthStart = ym.atDay(1).format(ISO_DATE)
        val monthEnd = ym.atEndOfMonth().format(ISO_DATE)

        val monthIncome = income.filter {
            val d = it.incomeDate.take(10)
            d >= monthStart && d <= monthEnd
        }
        val monthExpenses = expenses.filter {
            val d = it.expenseDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        var unpostedInflowCents = 0L
        var unpostedOutflowCents = 0L

        for (rule in recurringTransactions) {
            if (!rule.isActive) continue
            val freq = rule.frequencyType.lowercase(Locale.US)
            val ruleCents = max(0L, toCents(rule.amount))

            if (rule.type.equals("income", ignoreCase = true)) {
                if (freq == "flexible_monthly") {
                    if (isRecurringStartedForMonth(rule, year, safeMonth) &&
                        !isRecurringEndedForMonth(rule, year, safeMonth)
                    ) {
                        val posted = income.any {
                            matchesRecurringIncomeRow(it, rule) &&
                                matchesFlexibleDateInMonth(
                                    recurringOccurrenceDate = it.recurringOccurrenceDate,
                                    fallbackDate = it.incomeDate,
                                    year = year,
                                    month = safeMonth,
                                    monthStart = monthStart,
                                    monthEnd = monthEnd
                                )
                        }
                        if (!posted) unpostedInflowCents += ruleCents
                    }
                } else {
                    val occurrences = getRecurringOccurrencesInMonth(rule, year, safeMonth)
                    if (occurrences.isNotEmpty()) {
                        val explicitOccDates = income
                            .filter { matchesRecurringIncomeRow(it, rule) }
                            .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                        val fallbackDates = monthIncome
                            .filter { matchesRecurringIncomeRow(it, rule) && it.recurringOccurrenceDate.isNullOrBlank() }
                            .map { it.incomeDate.take(10) }
                        val unpostedCount = filterRemainingRecurringOccurrences(
                            occurrences = occurrences,
                            explicitOccurrenceDates = explicitOccDates,
                            fallbackPostedDates = fallbackDates
                        ).size
                        unpostedInflowCents += ruleCents * unpostedCount
                    }
                }
            } else if (rule.type.equals("expense", ignoreCase = true)) {
                if (rule.isVariableBill) {
                    val linked = monthExpenses.filter {
                        !it.useEmergencyFund && !isSinkingFundExpense(it) && matchesRecurringExpenseRow(it, rule)
                    }
                    val isFlexibleDue = freq == "flexible_monthly" &&
                        isRecurringStartedForMonth(rule, year, safeMonth) &&
                        !isRecurringEndedForMonth(rule, year, safeMonth)
                    val isScheduledDue = freq != "flexible_monthly" && getRecurringOccurrencesInMonth(rule, year, safeMonth).isNotEmpty()
                    val isDue = isFlexibleDue || isScheduledDue || linked.isNotEmpty()
                    if (isDue) {
                        val paidCents = linked.sumOf { toCents(it.amount) }
                        unpostedOutflowCents += max(0L, ruleCents - paidCents)
                    }
                } else if (freq == "flexible_monthly") {
                    if (isRecurringStartedForMonth(rule, year, safeMonth) &&
                        !isRecurringEndedForMonth(rule, year, safeMonth)
                    ) {
                        val posted = expenses.any {
                            !it.useEmergencyFund &&
                                !isSinkingFundExpense(it) &&
                                matchesRecurringExpenseRow(it, rule) &&
                                matchesFlexibleDateInMonth(
                                    recurringOccurrenceDate = it.recurringOccurrenceDate,
                                    fallbackDate = it.expenseDate,
                                    year = year,
                                    month = safeMonth,
                                    monthStart = monthStart,
                                    monthEnd = monthEnd
                                )
                        }
                        if (!posted) unpostedOutflowCents += ruleCents
                    }
                } else {
                    val occurrences = getRecurringOccurrencesInMonth(rule, year, safeMonth)
                    if (occurrences.isNotEmpty()) {
                        val explicitOccDates = expenses
                            .filter {
                                !it.useEmergencyFund && !isSinkingFundExpense(it) && matchesRecurringExpenseRow(it, rule)
                            }
                            .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                        val fallbackDates = monthExpenses
                            .filter {
                                !it.useEmergencyFund &&
                                    !isSinkingFundExpense(it) &&
                                    matchesRecurringExpenseRow(it, rule) &&
                                    it.recurringOccurrenceDate.isNullOrBlank()
                            }
                            .map { it.expenseDate.take(10) }
                        val unpostedCount = filterRemainingRecurringOccurrences(
                            occurrences = occurrences,
                            explicitOccurrenceDates = explicitOccDates,
                            fallbackPostedDates = fallbackDates
                        ).size
                        unpostedOutflowCents += ruleCents * unpostedCount
                    }
                }
            }
        }

        return unpostedInflowCents to unpostedOutflowCents
    }

    /**
     * Computes Cash on Hand for both This Month (selectedYear, selectedMonth) and
     * All Time (including unposted recurring for current calendar month only).
     */
    fun computeCashOnHand(
        income: List<Income>,
        expenses: List<Expense>,
        recurringTransactions: List<RecurringTransaction>,
        selectedYear: Int,
        selectedMonth: Int,
        nowYear: Int = LocalDate.now().year,
        nowMonth: Int = LocalDate.now().monthValue,
        visibleWalletIds: Set<String>? = null
    ): CashOnHandSummary {
        fun inWalletScope(wId: String): Boolean =
            visibleWalletIds == null || visibleWalletIds.isEmpty() || visibleWalletIds.contains(wId)

        val scopedIncome = income.filter { inWalletScope(it.walletId) }
        val scopedExpenses = expenses.filter { inWalletScope(it.walletId) }
        val scopedRecurring = recurringTransactions.filter { inWalletScope(it.walletId) }

        val safeSelectedMonth = selectedMonth.coerceIn(1, 12)
        val selYm = YearMonth.of(selectedYear, safeSelectedMonth)
        val selStart = selYm.atDay(1).format(ISO_DATE)
        val selEnd = selYm.atEndOfMonth().format(ISO_DATE)

        val monthPostedInflowCents = scopedIncome
            .filter {
                val d = it.incomeDate.take(10)
                d >= selStart && d <= selEnd
            }
            .sumOf { toCents(it.amount) }
        val monthPostedOutflowCents = scopedExpenses
            .filter {
                val d = it.expenseDate.take(10)
                d >= selStart && d <= selEnd
            }
            .sumOf { toCents(it.amount) }

        val (monthUnpostedInCents, monthUnpostedOutCents) = computeUnpostedRecurringForMonthCents(
            income = scopedIncome,
            expenses = scopedExpenses,
            recurringTransactions = scopedRecurring,
            year = selectedYear,
            month = safeSelectedMonth
        )
        val monthInflowCents = monthPostedInflowCents + monthUnpostedInCents
        val monthOutflowCents = monthPostedOutflowCents + monthUnpostedOutCents

        val allPostedInflowCents = scopedIncome.sumOf { toCents(it.amount) }
        val allPostedOutflowCents = scopedExpenses.sumOf { toCents(it.amount) }
        val (nowUnpostedInCents, nowUnpostedOutCents) = computeUnpostedRecurringForMonthCents(
            income = scopedIncome,
            expenses = scopedExpenses,
            recurringTransactions = scopedRecurring,
            year = nowYear,
            month = nowMonth.coerceIn(1, 12)
        )
        val allInflowCents = allPostedInflowCents + nowUnpostedInCents
        val allOutflowCents = allPostedOutflowCents + nowUnpostedOutCents

        return CashOnHandSummary(
            thisMonth = CashOnHandPeriod(
                balance = fromCents(monthInflowCents - monthOutflowCents),
                inflow = fromCents(monthInflowCents),
                outflow = fromCents(monthOutflowCents),
                postedInflow = fromCents(monthPostedInflowCents),
                postedOutflow = fromCents(monthPostedOutflowCents),
                unpostedRecurringInflow = fromCents(monthUnpostedInCents),
                unpostedRecurringOutflow = fromCents(monthUnpostedOutCents),
                hasUnpostedRecurring = monthUnpostedInCents > 0L || monthUnpostedOutCents > 0L
            ),
            allTime = CashOnHandPeriod(
                balance = fromCents(allInflowCents - allOutflowCents),
                inflow = fromCents(allInflowCents),
                outflow = fromCents(allOutflowCents),
                postedInflow = fromCents(allPostedInflowCents),
                postedOutflow = fromCents(allPostedOutflowCents),
                unpostedRecurringInflow = fromCents(nowUnpostedInCents),
                unpostedRecurringOutflow = fromCents(nowUnpostedOutCents),
                hasUnpostedRecurring = nowUnpostedInCents > 0L || nowUnpostedOutCents > 0L
            )
        )
    }


    /**
     * Computes single-wallet Dashboard metrics using the primary wallet sorted by sortOrder.
     * Preserves cumulative totalIncome/totalExpenses/netBalance for Cash on Hand AND computes
     * periodIncome/periodExpenses for the selected month/year (or full year in ANNUAL mode).
     */
    fun computeDashboardByWallet(
        wallets: List<Wallet>,
        allExpenses: List<Expense>,
        allIncome: List<Income>,
        year: Int,
        month: Int,
        timeframe: DashboardTimeframe = DashboardTimeframe.MONTHLY,
        excludedCategoryIds: Set<String> = emptySet()
    ): DashboardSummary {
        val safeMonth = month.coerceIn(1, 12)
        val primary = primaryWallet(wallets)
        val visibleWallets = listOfNotNull(primary)

        val visibleIds = visibleWallets.map { it.id }.toSet()

        val periodStart: LocalDate
        val periodEnd: LocalDate
        if (timeframe == DashboardTimeframe.MONTHLY) {
            val ym = YearMonth.of(year, safeMonth)
            periodStart = ym.atDay(1)
            periodEnd = ym.atEndOfMonth()
        } else {
            periodStart = LocalDate.of(year, 1, 1)
            periodEnd = LocalDate.of(year, 12, 31)
        }

        val parsedExpenses = allExpenses
            .filter { visibleIds.contains(it.walletId) }
            .mapNotNull { exp ->
                val date = parseLocalDate(exp.expenseDate) ?: return@mapNotNull null
                exp to date
            }

        val visibleIncome = allIncome.filter { visibleIds.contains(it.walletId) }

        val trendWindows: List<Pair<String, YearMonth>> = if (timeframe == DashboardTimeframe.MONTHLY) {
            val anchor = YearMonth.of(year, safeMonth)
            (5 downTo 0).map { offset ->
                val ym = anchor.minusMonths(offset.toLong())
                ym.atDay(1).format(MONTH_SHORT_FMT) to ym
            }
        } else {
            (1..12).map { m ->
                val ym = YearMonth.of(year, m)
                ym.atDay(1).format(MONTH_SHORT_FMT) to ym
            }
        }

        val avgStart: LocalDate
        val avgEndExclusive: LocalDate
        val avgDivisor: Double
        if (timeframe == DashboardTimeframe.MONTHLY) {
            avgStart = periodStart.minusMonths(3)
            avgEndExclusive = periodStart
            avgDivisor = 3.0
        } else {
            avgStart = periodStart
            avgEndExclusive = periodEnd.plusDays(1)
            avgDivisor = 12.0
        }

        val walletsData = visibleWallets.map { wallet ->
            val walletExps = parsedExpenses.filter { it.first.walletId == wallet.id }
            val walletInc = visibleIncome.filter { it.walletId == wallet.id }

            val totalIncome = walletInc.sumOf { it.amount }
            val totalExpenses = walletExps.sumOf { it.first.amount }

            val periodIncome = walletInc.sumOf { inc ->
                val d = parseLocalDate(inc.incomeDate)
                if (d != null && !d.isBefore(periodStart) && !d.isAfter(periodEnd)) inc.amount else 0.0
            }

            var periodExpenses = 0.0
            val catMap = linkedMapOf<String, CategorySpend>()
            walletExps.forEach { (exp, date) ->
                if (!date.isBefore(periodStart) && !date.isAfter(periodEnd)) {
                    periodExpenses += exp.amount
                    val key = exp.categoryId ?: "__unknown__"
                    val existing = catMap[key]
                    if (existing == null) {
                        catMap[key] = CategorySpend(
                            categoryId = exp.categoryId,
                            name = exp.categories?.name ?: "Unknown",
                            icon = exp.categories?.icon ?: "tag",
                            totalAmount = exp.amount
                        )
                    } else {
                        catMap[key] = existing.copy(totalAmount = existing.totalAmount + exp.amount)
                    }
                }
            }
            val categorySpends = catMap.values.sortedByDescending { it.totalAmount }

            val trendData = trendWindows.map { (label, ym) ->
                val total = walletExps.sumOf { (exp, date) ->
                    if (date.year == ym.year && date.monthValue == ym.monthValue) exp.amount else 0.0
                }
                TrendPoint(label = label, total = total)
            }

            val avgMap = linkedMapOf<String, CategoryAverage>()
            walletExps.forEach { (exp, date) ->
                if (!date.isBefore(avgStart) && date.isBefore(avgEndExclusive)) {
                    val key = exp.categoryId ?: "__unknown__"
                    val existing = avgMap[key]
                    val contribution = exp.amount / avgDivisor
                    if (existing == null) {
                        avgMap[key] = CategoryAverage(
                            categoryId = exp.categoryId,
                            categoryName = exp.categories?.name ?: "Unknown",
                            amount = contribution
                        )
                    } else {
                        avgMap[key] = existing.copy(amount = existing.amount + contribution)
                    }
                }
            }
            val topAverages = avgMap.values.sortedByDescending { it.amount }.take(5)

            WalletDashboardData(
                wallet = wallet,
                expenses = categorySpends,
                trendData = trendData,
                averages = topAverages,
                totalIncome = totalIncome,
                totalExpenses = totalExpenses,
                periodIncome = periodIncome,
                periodExpenses = periodExpenses
            )
        }

        val allTotalIncome = walletsData.sumOf { it.totalIncome }
        val allTotalExpenses = walletsData.sumOf { it.totalExpenses }
        val periodIncome = walletsData.sumOf { it.periodIncome }
        val periodExpenses = walletsData.sumOf { it.periodExpenses }

        val combinedCatMap = linkedMapOf<String, CategorySpend>()
        walletsData.forEach { wData ->
            wData.expenses.forEach { spend ->
                val key = spend.categoryId ?: spend.name
                val existing = combinedCatMap[key]
                if (existing == null) {
                    combinedCatMap[key] = spend
                } else {
                    combinedCatMap[key] = existing.copy(totalAmount = existing.totalAmount + spend.totalAmount)
                }
            }
        }
        val combinedSpends = combinedCatMap.values.sortedByDescending { it.totalAmount }
        val filteredCombinedSpends = combinedSpends.filterNot {
            it.categoryId != null && excludedCategoryIds.contains(it.categoryId)
        }

        val templateTrend = walletsData.firstOrNull()?.trendData ?: trendWindows.map { TrendPoint(it.first, 0.0) }
        val combinedTrend = templateTrend.mapIndexed { idx, point ->
            TrendPoint(
                label = point.label,
                total = walletsData.sumOf { it.trendData.getOrNull(idx)?.total ?: 0.0 }
            )
        }

        val combinedAvgMap = linkedMapOf<String, CategoryAverage>()
        walletsData.forEach { wData ->
            wData.averages.forEach { avg ->
                val key = avg.categoryId ?: avg.categoryName
                val existing = combinedAvgMap[key]
                if (existing == null) {
                    combinedAvgMap[key] = avg
                } else {
                    combinedAvgMap[key] = existing.copy(amount = existing.amount + avg.amount)
                }
            }
        }
        val combinedAverages = combinedAvgMap.values.sortedByDescending { it.amount }.take(5)

        return DashboardSummary(
            walletsData = walletsData,
            activeWalletName = primary?.name ?: "Cash on Hand",
            totalIncome = allTotalIncome,
            totalExpenses = allTotalExpenses,
            allTotalIncome = allTotalIncome,
            allTotalExpenses = allTotalExpenses,
            rawCategorySpends = combinedSpends,
            filteredCategorySpends = filteredCombinedSpends,
            trendData = combinedTrend,
            averages = combinedAverages,
            periodIncome = periodIncome,
            periodExpenses = periodExpenses
        )
    }


    /**
     * Computes spending pace delta between latest and previous trend buckets.
     * Exact parity with web Dashboard.jsx.
     */
    fun computePaceDelta(trendData: List<TrendPoint>): PaceSummary {
        val latest = trendData.lastOrNull()?.total ?: 0.0
        val prev = if (trendData.size >= 2) trendData[trendData.size - 2].total else 0.0

        var deltaPct: Int? = null
        var deltaText = "Steady"
        var deltaTone = PaceDeltaTone.NEUTRAL

        if (prev > 0.0) {
            val pct = (((latest - prev) / prev) * 100.0).roundToInt()
            deltaPct = pct
            when {
                pct > 0 -> {
                    deltaText = "+$pct%"
                    deltaTone = PaceDeltaTone.UP
                }
                pct < 0 -> {
                    deltaText = "$pct%"
                    deltaTone = PaceDeltaTone.DOWN
                }
            }
        } else if (latest > 0.0) {
            deltaText = "Active"
            deltaTone = PaceDeltaTone.UP
        }

        return PaceSummary(
            latest = latest,
            previous = prev,
            deltaPercent = deltaPct,
            deltaText = deltaText,
            deltaTone = deltaTone
        )
    }


    // =====================================================================
    // v2.5 Core Math: Credit Card Statements, Installments, Month Closeout,
    // Bill Reminders (zero pacing warnings), CSV/JSON Data Safety & Search
    // =====================================================================

    const val BACKUP_SCHEMA_VERSION = "2.6.0"

    const val DEBT_DIRECTION_OWED_TO_ME = "owed_to_me"
    const val DEBT_DIRECTION_I_OWE = "i_owe"

    const val V2_10_MIGRATION_REQUIRED_ERROR =
        "Run supabase/migrations/20261224_v2_10_v2_release.sql in Supabase SQL Editor first."

    val RESTORE_INSERT_ORDER: List<String> = listOf(
        "wallets",
        "categories",
        "payment_methods",
        "sinking_funds",
        "budget_settings",
        "recurring_transactions",
        "variable_bill_months",
        "expenses",
        "income",
        "bucket_transfers",
        "debts",
        "debt_payments",
        "category_keyword_stats",
        "expense_templates"
    )

    private val JOINED_RELATION_KEYS: Set<String> = setOf(
        "categories",
        "payment_methods",
        "wallets"
    )

    fun normalizeDebtDirection(direction: String?): String {
        val raw = direction?.trim()?.lowercase(Locale.US)
        return if (raw == DEBT_DIRECTION_I_OWE) DEBT_DIRECTION_I_OWE else DEBT_DIRECTION_OWED_TO_ME
    }

    private val INSTALLMENT_SUFFIX_REGEX =
        Regex("""^(.*?)\s*\((?:Installment\s+)?(\d+)/(\d+)\)\s*$""", RegexOption.IGNORE_CASE)
    private val FORMULA_INJECTION_REGEX = Regex("""^[\t\r=+\-@]|^\s+[=+\-@]""")
    private val CSV_NEEDS_QUOTE_REGEX = Regex("""[",\r\n]""")
    private val backupJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private fun rollWeekendToMonday(date: LocalDate): LocalDate = when (date.dayOfWeek) {
        DayOfWeek.SATURDAY -> date.plusDays(2)
        DayOfWeek.SUNDAY -> date.plusDays(1)
        else -> date
    }

    /**
     * Computes a single credit card statement cycle for `(statementYear, statementMonth 1..12)`.
     * Exact parity with web `computeCreditCardStatement`.
     */
    fun computeCreditCardStatement(
        card: PaymentMethod,
        statementYear: Int,
        statementMonth: Int,
        expenses: List<Expense> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): CreditCardStatement {
        val safeMonth = statementMonth.coerceIn(1, 12)
        val ym = YearMonth.of(statementYear, safeMonth)
        val statementKey = String.format(Locale.US, "%04d-%02d", statementYear, safeMonth)
        val label = "${ym.atDay(1).format(MONTH_SHORT_FMT)} $statementYear"
        val todayStr = today.format(ISO_DATE)

        val cutoffSetting = card.statementCutoffDay
        if (cutoffSetting == null || cutoffSetting !in 1..31) {
            return CreditCardStatement(
                cardId = card.id,
                cardLabel = card.label,
                statementYear = statementYear,
                statementMonth = safeMonth,
                statementKey = statementKey,
                label = label,
                hasBillingCycle = false,
                status = "unconfigured"
            )
        }

        val cutoffDay = min(cutoffSetting, ym.lengthOfMonth())
        val cutoffDate = LocalDate.of(statementYear, safeMonth, cutoffDay)
        val cutoffYmd = cutoffDate.format(ISO_DATE)

        val prevYm = ym.minusMonths(1)
        val prevCutoffDay = min(cutoffSetting, prevYm.lengthOfMonth())
        val coverageStartDate = LocalDate.of(prevYm.year, prevYm.monthValue, prevCutoffDay).plusDays(1)
        val coverageStartYmd = coverageStartDate.format(ISO_DATE)

        val override = card.statementDueOverrides[statementKey]
        val parsedOverrideDue = parseLocalDate(override?.dueDate)

        var dueDate: LocalDate? = null
        var isDueEstimated = false

        if (parsedOverrideDue != null) {
            dueDate = parsedOverrideDue
            isDueEstimated = override?.estimated == true
        } else {
            val dueDays = card.dueDaysAfterCutoff
            val payDueDay = card.paymentDueDay
            if (dueDays != null && dueDays in 1..60) {
                dueDate = rollWeekendToMonday(cutoffDate.plusDays(dueDays.toLong()))
                isDueEstimated = true
            } else if (payDueDay != null && payDueDay in 1..31) {
                val dueYm = if (payDueDay > cutoffDay) ym else ym.plusMonths(1)
                val clampedDue = min(payDueDay, dueYm.lengthOfMonth())
                dueDate = LocalDate.of(dueYm.year, dueYm.monthValue, clampedDue)
                isDueEstimated = true
            }
        }

        val dueDateYmd = dueDate?.format(ISO_DATE)
        val isPaid = override?.paid == true
        val status = when {
            isPaid -> "paid"
            dueDateYmd != null && todayStr > dueDateYmd -> "overdue"
            todayStr > cutoffYmd -> "statement_closed"
            else -> "open_cycle"
        }

        val transactions = expenses
            .filter { exp ->
                exp.paymentMethodId == card.id &&
                    exp.expenseDate.take(10) >= coverageStartYmd &&
                    exp.expenseDate.take(10) <= cutoffYmd
            }
            .sortedWith(
                compareByDescending<Expense> { it.expenseDate.take(10) }
                    .thenBy { it.id }
            )

        val totalAmountCents = transactions.sumOf { toCents(it.amount) }

        return CreditCardStatement(
            cardId = card.id,
            cardLabel = card.label,
            statementYear = statementYear,
            statementMonth = safeMonth,
            statementKey = statementKey,
            label = label,
            hasBillingCycle = true,
            cutoffDay = cutoffDay,
            coverageStartYmd = coverageStartYmd,
            cutoffYmd = cutoffYmd,
            dueDateYmd = dueDateYmd,
            isDueEstimated = isDueEstimated,
            isPaid = isPaid,
            status = status,
            daysUntilCutoff = ChronoUnit.DAYS.between(today, cutoffDate).toInt(),
            daysUntilDue = dueDate?.let { ChronoUnit.DAYS.between(today, it).toInt() },
            totalAmount = fromCents(totalAmountCents),
            transactionCount = transactions.size,
            transactions = transactions,
            override = override
        )
    }


    /**
     * Lists credit card statements around `(anchorYear, anchorMonth)` from `-monthsBack` to `+monthsForward`.
     */
    fun listCreditCardStatements(
        card: PaymentMethod,
        anchorYear: Int? = null,
        anchorMonth: Int? = null,
        expenses: List<Expense> = emptyList(),
        today: LocalDate = LocalDate.now(),
        monthsBack: Int = 2,
        monthsForward: Int = 1
    ): List<CreditCardStatement> {
        val baseYm = YearMonth.of(
            anchorYear ?: today.year,
            (anchorMonth ?: today.monthValue).coerceIn(1, 12)
        )
        val safeBack = max(0, monthsBack)
        val safeForward = max(0, monthsForward)

        return (-safeBack..safeForward).map { offset ->
            val targetYm = baseYm.plusMonths(offset.toLong())
            computeCreditCardStatement(
                card = card,
                statementYear = targetYm.year,
                statementMonth = targetYm.monthValue,
                expenses = expenses,
                today = today
            )
        }
    }

    private data class ParsedInstallmentDesc(
        val title: String,
        val index: Int,
        val total: Int
    )

    private fun parseInstallmentDescription(description: String?): ParsedInstallmentDesc? {
        val raw = description?.trim().orEmpty()
        val match = INSTALLMENT_SUFFIX_REGEX.matchEntire(raw) ?: return null
        val idx = match.groupValues[2].toIntOrNull() ?: return null
        val total = match.groupValues[3].toIntOrNull() ?: return null
        if (total < 2 || idx < 1 || idx > total) return null
        val title = match.groupValues[1].trim().ifEmpty { "Installment" }
        return ParsedInstallmentDesc(title = title, index = idx, total = total)
    }

    private fun stripInstallmentSuffix(description: String?): String {
        return parseInstallmentDescription(description)?.title
            ?: description?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Installment"
    }

    private fun buildInstallmentPlanSummary(
        groupId: String,
        rawItems: List<Expense>,
        isLegacyGroup: Boolean,
        todayStr: String
    ): InstallmentPlan {
        val sortedItems = rawItems.sortedWith(
            compareBy<Expense>(
                { it.installmentIndex ?: parseInstallmentDescription(it.description)?.index ?: Int.MAX_VALUE },
                { it.expenseDate.take(10) },
                { it.id }
            )
        )
        val first = sortedItems.first()
        val parsedFirst = parseInstallmentDescription(first.description)
        val title = stripInstallmentSuffix(first.description)

        val explicitTotal = sortedItems.firstOrNull { (it.installmentTotal ?: 0) >= 2 }?.installmentTotal
        val totalMonths = when {
            explicitTotal != null -> max(sortedItems.size, explicitTotal)
            parsedFirst != null -> max(sortedItems.size, parsedFirst.total)
            else -> sortedItems.size
        }

        val paidItems = sortedItems.filter { it.expenseDate.take(10).let { d -> d.isNotEmpty() && d <= todayStr } }
        val unpaidItems = sortedItems.filter { it.expenseDate.take(10).let { d -> d.isEmpty() || d > todayStr } }

        val paidCount = paidItems.size
        val remainingCount = unpaidItems.size
        val totalAmountCents = sortedItems.sumOf { toCents(it.amount) }
        val remainingBalanceCents = unpaidItems.sumOf { toCents(it.amount) }
        val monthlyAmountCents = toCents((unpaidItems.firstOrNull() ?: first).amount)

        return InstallmentPlan(
            groupId = groupId,
            title = title,
            totalMonths = totalMonths,
            paidCount = paidCount,
            remainingCount = remainingCount,
            monthlyAmount = fromCents(monthlyAmountCents),
            totalAmount = fromCents(totalAmountCents),
            remainingBalance = fromCents(remainingBalanceCents),
            nextDueDate = unpaidItems.firstOrNull()?.expenseDate?.take(10),
            endDate = sortedItems.lastOrNull()?.expenseDate?.take(10),
            paymentMethodId = first.paymentMethodId,
            categoryId = first.categoryId,
            walletId = first.walletId,
            items = sortedItems,
            isCompleted = remainingCount == 0,
            isLegacyGroup = isLegacyGroup
        )
    }


    /**
     * Groups expenses into installment plans (explicit `installment_group_id` first,
     * legacy ` (k/N)` / ` (Installment k/N)` monthly fallback second).
     * Exact parity with web `computeInstallmentPlans`.
     */
    fun computeInstallmentPlans(
        allExpenses: List<Expense>,
        today: LocalDate = LocalDate.now()
    ): InstallmentPlanSummary {
        val todayStr = today.format(ISO_DATE)
        val explicitGroups = linkedMapOf<String, MutableList<Expense>>()
        val legacyBuckets = linkedMapOf<String, MutableList<Triple<Expense, ParsedInstallmentDesc, LocalDate>>>()

        for (exp in allExpenses) {
            val gid = exp.installmentGroupId?.takeIf { it.isNotBlank() }
            if (gid != null) {
                explicitGroups.getOrPut(gid) { mutableListOf() }.add(exp)
                continue
            }

            val parsedDesc = parseInstallmentDescription(exp.description) ?: continue
            val parsedDate = parseLocalDate(exp.expenseDate) ?: continue
            val impliedStartMonthNum =
                parsedDate.year * 12 + (parsedDate.monthValue - 1) - (parsedDesc.index - 1)
            val bucketKey = listOf(
                exp.walletId,
                exp.categoryId.orEmpty(),
                exp.paymentMethodId.orEmpty(),
                toCents(exp.amount).toString(),
                parsedDesc.title.lowercase(Locale.US),
                parsedDesc.total.toString(),
                impliedStartMonthNum.toString()
            ).joinToString("|")

            legacyBuckets.getOrPut(bucketKey) { mutableListOf() }
                .add(Triple(exp, parsedDesc, parsedDate))
        }

        val plans = mutableListOf<InstallmentPlan>()

        for ((gid, items) in explicitGroups) {
            plans.add(
                buildInstallmentPlanSummary(
                    groupId = gid,
                    rawItems = items,
                    isLegacyGroup = false,
                    todayStr = todayStr
                )
            )
        }

        for ((bucketKey, entries) in legacyBuckets) {
            if (entries.size < 2) continue
            val distinctIndices = entries.mapTo(mutableSetOf()) { it.second.index }
            val distinctMonths = entries.mapTo(mutableSetOf()) {
                String.format(Locale.US, "%04d-%02d", it.third.year, it.third.monthValue)
            }
            if (distinctIndices.size < 2 || distinctMonths.size < 2) continue

            plans.add(
                buildInstallmentPlanSummary(
                    groupId = "legacy:$bucketKey",
                    rawItems = entries.map { it.first },
                    isLegacyGroup = true,
                    todayStr = todayStr
                )
            )
        }

        plans.sortWith(
            Comparator { a, b ->
                if (a.isCompleted != b.isCompleted) return@Comparator if (a.isCompleted) 1 else -1
                if (!a.isCompleted) {
                    val da = a.nextDueDate ?: "9999-12-31"
                    val db = b.nextDueDate ?: "9999-12-31"
                    if (da != db) return@Comparator da.compareTo(db)
                } else {
                    val ea = a.endDate.orEmpty()
                    val eb = b.endDate.orEmpty()
                    if (eb != ea) return@Comparator eb.compareTo(ea)
                }
                a.title.compareTo(b.title)
            }
        )

        val activePlans = plans.filter { !it.isCompleted }
        val completedPlans = plans.filter { it.isCompleted }

        val totalMonthlyCommitmentCents = activePlans.sumOf { toCents(it.monthlyAmount) }
        val totalRemainingBalanceCents = activePlans.sumOf { toCents(it.remainingBalance) }

        return InstallmentPlanSummary(
            plans = plans,
            activePlans = activePlans,
            completedPlans = completedPlans,
            activeCount = activePlans.size,
            totalMonthlyCommitment = fromCents(totalMonthlyCommitmentCents),
            totalRemainingBalance = fromCents(totalRemainingBalanceCents)
        )
    }


    private fun computePlanTotalSpentCents(plan: BudgetPlanSummary): Long {
        val variableActualCents = plan.variableBills.sumOf { toCents(it.actual) }
        return toCents(plan.postedEssentialExpenses) +
            variableActualCents +
            toCents(plan.grocerySpent) +
            toCents(plan.utilitiesSpent) +
            toCents(plan.postedNonEssentialExpenses) +
            toCents(plan.monthEmergencyFundSpent) +
            toCents(plan.monthSinkingFundSpent)
    }

    /**
     * Computes Month-End Closeout Wizard summary. Exact parity with web `computeMonthCloseoutSummary`.
     */
    fun computeMonthCloseoutSummary(
        plan: BudgetPlanSummary,
        prevPlan: BudgetPlanSummary? = null,
        bucketTransfers: List<BucketTransfer> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): MonthCloseoutSummary {
        val todayStr = today.format(ISO_DATE)
        val unsettledVariableBills = plan.variableBills.filter { !it.isSettled }

        val lockedEfCents = if (plan.monthEfLockedFromPlan > 0.0 || bucketTransfers.isEmpty()) {
            toCents(plan.monthEfLockedFromPlan)
        } else {
            val ym = YearMonth.of(plan.year, plan.month.coerceIn(1, 12))
            val mStart = ym.atDay(1).format(ISO_DATE)
            val mEnd = ym.atEndOfMonth().format(ISO_DATE)
            bucketTransfers.sumOf { tx ->
                val d = tx.transferDate.take(10)
                if (d >= mStart && d <= mEnd &&
                    tx.fromBucket.equals(BUCKET_MONTHLY_EF_PLAN, ignoreCase = true) &&
                    tx.toBucket.equals(BUCKET_EMERGENCY, ignoreCase = true)
                ) {
                    max(0L, toCents(tx.amount))
                } else {
                    0L
                }
            }
        }

        val projectedEfRemainingCents = max(0L, toCents(plan.emergencyAllocation) - lockedEfCents)

        val groceryLeftoverCents = max(0L, toCents(plan.groceryRemaining))
        val utilitiesLeftoverCents = if (plan.utilitiesBudgetActive) {
            max(0L, toCents(plan.utilitiesRemaining))
        } else {
            0L
        }
        val wantsLeftoverCents = max(0L, toCents(plan.wantsLeftMonth))
        val sweepableTotalCents = groceryLeftoverCents + utilitiesLeftoverCents + wantsLeftoverCents

        val incomeCents = toCents(plan.plannedIncome)
        val spentCents = computePlanTotalSpentCents(plan)
        val savedCents = toCents(plan.emergencyAllocation) +
            toCents(plan.sinkingFundMonthly) +
            toCents(plan.monthDirectEmergencyIncome) +
            toCents(plan.monthDirectSinkingIncome) +
            toCents(plan.savedForNextMonth)
        val wantsLeftCents = toCents(plan.wantsLeftMonth)

        val prevSpentDelta = prevPlan?.let {
            fromCents(spentCents - computePlanTotalSpentCents(it))
        }

        return MonthCloseoutSummary(
            year = plan.year,
            month = plan.month,
            todayYmd = todayStr,
            unsettledVariableBills = unsettledVariableBills,
            unsettledVariableBillCount = unsettledVariableBills.size,
            projectedEfRemaining = fromCents(projectedEfRemainingCents),
            sweepableLeftovers = SweepableLeftovers(
                grocery = fromCents(groceryLeftoverCents),
                utilities = fromCents(utilitiesLeftoverCents),
                wants = fromCents(wantsLeftoverCents),
                total = fromCents(sweepableTotalCents)
            ),
            scorecard = MonthCloseoutScorecard(
                income = fromCents(incomeCents),
                spent = fromCents(spentCents),
                saved = fromCents(savedCents),
                wantsLeft = fromCents(wantsLeftCents),
                prevSpentDelta = prevSpentDelta
            ),
            isReadyToClose = unsettledVariableBills.isEmpty() && projectedEfRemainingCents == 0L
        )
    }


    /**
     * Computes upcoming bill, credit card, & open debt due reminders ONLY (ZERO pacing warnings).
     * Exact parity with web `computeUpcomingBillReminders`.
     */
    fun computeUpcomingBillReminders(
        recurring: List<RecurringTransaction>,
        paymentMethods: List<PaymentMethod>,
        monthExpenses: List<Expense>,
        allExpenses: List<Expense>? = null,
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        today: LocalDate = LocalDate.now(),
        leadDays: Int = 2,
        includeFlexible: Boolean = false,
        debts: List<Debt> = emptyList()
    ): List<UpcomingBillReminder> {
        val todayStr = today.format(ISO_DATE)
        val safeLeadDays = max(0, leadDays)
        val windowEnd = today.plusDays(safeLeadDays.toLong())
        val windowEndYmd = windowEnd.format(ISO_DATE)

        val currentYm = YearMonth.of(today.year, today.monthValue)
        val monthStart = currentYm.atDay(1).format(ISO_DATE)
        val monthEnd = currentYm.atEndOfMonth().format(ISO_DATE)
        val daysLeftInMonth = currentYm.lengthOfMonth() - today.dayOfMonth

        val expensePool = allExpenses ?: monthExpenses
        val currentMonthExpenses = monthExpenses.filter {
            val d = it.expenseDate.take(10)
            d >= monthStart && d <= monthEnd
        }

        val settledVariableIds = variableBillMonths
            .filter { it.isSettled && it.year == today.year && it.month == today.monthValue }
            .mapTo(mutableSetOf()) { it.recurringId }

        val activeExpenseRules = recurring.filter {
            it.isActive && it.type.equals("expense", ignoreCase = true)
        }
        val activeVariableBills = activeExpenseRules.filter { it.isVariableBill }

        val targetMonths = buildList {
            add(currentYm)
            val endYm = YearMonth.of(windowEnd.year, windowEnd.monthValue)
            if (endYm != currentYm) add(endYm)
        }

        val reminders = mutableListOf<UpcomingBillReminder>()

        for (rule in activeExpenseRules) {
            val freq = rule.frequencyType.lowercase(Locale.US)
            val title = rule.description?.takeIf { it.isNotBlank() }
                ?: rule.categories?.name
                ?: "Recurring Bill"

            // Variable bills (unsettled & due)
            if (rule.isVariableBill) {
                if (settledVariableIds.contains(rule.id)) continue
                val occurrences = if (freq == "flexible_monthly") {
                    emptyList()
                } else {
                    getRecurringOccurrencesInMonth(rule, today.year, today.monthValue)
                }
                val isFlexibleDue = freq == "flexible_monthly" &&
                    isRecurringStartedForMonth(rule, today.year, today.monthValue) &&
                    !isRecurringEndedForMonth(rule, today.year, today.monthValue)
                val isScheduledDue = freq != "flexible_monthly" && occurrences.isNotEmpty()
                val isDueThisMonth = isFlexibleDue || isScheduledDue
                if (!isDueThisMonth) continue

                val dueDate = occurrences.firstOrNull() ?: currentYm.atEndOfMonth()
                val dueDateYmd = dueDate.format(ISO_DATE)
                if (dueDateYmd > windowEndYmd) continue

                val matched = currentMonthExpenses.filter { exp ->
                    if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return@filter false
                    if (exp.variableBillId == rule.id || exp.recurringId == rule.id) return@filter true
                    if (!exp.categoryId.isNullOrBlank() && exp.variableBillId.isNullOrBlank() && exp.recurringId.isNullOrBlank()) {
                        return@filter resolveUniqueVariableBillForCategory(exp.categoryId, activeVariableBills)?.id == rule.id
                    }
                    false
                }
                val loggedCents = matched.sumOf { toCents(it.amount) }

                reminders.add(
                    UpcomingBillReminder(
                        id = String.format(Locale.US, "variable-%s-%04d-%02d", rule.id, today.year, today.monthValue),
                        kind = "variable_bill",
                        title = title,
                        amount = fromCents(toCents(rule.amount)),
                        loggedAmount = fromCents(loggedCents),
                        dueDateYmd = dueDateYmd,
                        daysUntilDue = ChronoUnit.DAYS.between(today, dueDate).toInt(),
                        isOverdue = dueDateYmd < todayStr,
                        ruleId = rule.id,
                        categoryId = rule.categoryId,
                        paymentMethodId = rule.paymentMethodId
                    )
                )
                continue
            }

            // Flexible monthly expenses not yet logged
            if (freq == "flexible_monthly") {
                if (!isRecurringStartedForMonth(rule, today.year, today.monthValue) ||
                    isRecurringEndedForMonth(rule, today.year, today.monthValue)
                ) continue
                val alreadyLogged = expensePool.any { exp ->
                    !exp.useEmergencyFund && !isSinkingFundExpense(exp) &&
                        (exp.recurringId == rule.id || exp.variableBillId == rule.id) &&
                        matchesFlexibleDateInMonth(
                            recurringOccurrenceDate = exp.recurringOccurrenceDate,
                            fallbackDate = exp.expenseDate,
                            year = today.year,
                            month = today.monthValue,
                            monthStart = monthStart,
                            monthEnd = monthEnd
                        )
                }
                if (alreadyLogged) continue
                val nearEndOfMonth = daysLeftInMonth <= max(5, safeLeadDays)
                if (!includeFlexible && !nearEndOfMonth) continue

                reminders.add(
                    UpcomingBillReminder(
                        id = String.format(Locale.US, "flexible-%s-%04d-%02d", rule.id, today.year, today.monthValue),
                        kind = "flexible_expense",
                        title = title,
                        amount = fromCents(toCents(rule.amount)),
                        dueDateYmd = monthEnd,
                        daysUntilDue = daysLeftInMonth,
                        isOverdue = false,
                        ruleId = rule.id,
                        categoryId = rule.categoryId,
                        paymentMethodId = rule.paymentMethodId
                    )
                )
                continue
            }

            // Scheduled recurring expenses within [todayStr, windowEndYmd]
            for (tm in targetMonths) {
                val occurrences = getRecurringOccurrencesInMonth(rule, tm.year, tm.monthValue)
                if (occurrences.isEmpty()) continue
                val tmStart = tm.atDay(1).format(ISO_DATE)
                val tmEnd = tm.atEndOfMonth().format(ISO_DATE)
                val explicitOccDates = expensePool
                    .filter { exp ->
                        if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return@filter false
                        exp.recurringId == rule.id || matchesRecurringExpenseRow(exp, rule)
                    }
                    .mapNotNull { it.recurringOccurrenceDate?.take(10)?.takeIf { d -> d.isNotBlank() } }
                val fallbackDates = expensePool
                    .filter { exp ->
                        if (exp.useEmergencyFund || isSinkingFundExpense(exp)) return@filter false
                        if (!exp.recurringOccurrenceDate.isNullOrBlank()) return@filter false
                        val d = exp.expenseDate.take(10)
                        if (d < tmStart || d > tmEnd) return@filter false
                        exp.recurringId == rule.id || matchesRecurringExpenseRow(exp, rule)
                    }
                    .map { it.expenseDate.take(10) }

                val remaining = filterRemainingRecurringOccurrences(
                    occurrences = occurrences,
                    explicitOccurrenceDates = explicitOccDates,
                    fallbackPostedDates = fallbackDates
                )
                for (occ in remaining) {
                    val occYmd = occ.format(ISO_DATE)
                    if (occYmd < todayStr || occYmd > windowEndYmd) continue
                    reminders.add(
                        UpcomingBillReminder(
                            id = "recurring-${rule.id}-$occYmd",
                            kind = "recurring_expense",
                            title = title,
                            amount = fromCents(toCents(rule.amount)),
                            dueDateYmd = occYmd,
                            daysUntilDue = ChronoUnit.DAYS.between(today, occ).toInt(),
                            isOverdue = false,
                            ruleId = rule.id,
                            categoryId = rule.categoryId,
                            paymentMethodId = rule.paymentMethodId
                        )
                    )
                }
            }
        }

        // Unpaid credit card statements due within [todayStr, windowEndYmd]
        val seenStatements = mutableSetOf<String>()
        for (pm in paymentMethods) {
            if (!pm.type.equals("credit", ignoreCase = true) || pm.statementCutoffDay == null) continue
            val statements = listCreditCardStatements(
                card = pm,
                anchorYear = today.year,
                anchorMonth = today.monthValue,
                expenses = expensePool,
                today = today,
                monthsBack = 2,
                monthsForward = 1
            )
            for (stmt in statements) {
                val dueYmd = stmt.dueDateYmd ?: continue
                if (!stmt.hasBillingCycle || stmt.isPaid) continue
                if (dueYmd < todayStr || dueYmd > windowEndYmd) continue
                val key = "${pm.id}|${stmt.statementKey}"
                if (!seenStatements.add(key)) continue

                reminders.add(
                    UpcomingBillReminder(
                        id = "cc-due-${pm.id}-${stmt.statementKey}",
                        kind = "credit_card_due",
                        title = "${pm.label} Statement (${stmt.label})",
                        amount = stmt.totalAmount,
                        dueDateYmd = dueYmd,
                        daysUntilDue = stmt.daysUntilDue ?: 0,
                        isOverdue = false,
                        cardId = pm.id,
                        statementKey = stmt.statementKey,
                        isDueEstimated = stmt.isDueEstimated
                    )
                )
            }
        }

        // Open/partial debts with due dates overdue or within [todayStr, windowEndYmd]
        for (debt in debts) {
            val statusLower = debt.status.trim().lowercase(Locale.US)
            if (statusLower != "open" && statusLower != "partial") continue
            val remainingCents = max(0L, toCents(debt.amount) - toCents(debt.paidAmount))
            if (remainingCents <= 0L) continue
            val dueDate = parseLocalDate(debt.dueDate) ?: continue
            val dueDateYmd = dueDate.format(ISO_DATE)
            if (dueDateYmd > windowEndYmd) continue

            val dir = normalizeDebtDirection(debt.direction)
            val badge = if (dir == DEBT_DIRECTION_I_OWE) "You owe" else "Owed to you"
            val baseTitle = debt.borrowerName.trim().ifEmpty {
                debt.description?.trim()?.takeIf { it.isNotEmpty() } ?: "Debt"
            }
            val title = if (dir == DEBT_DIRECTION_I_OWE) "You owe $baseTitle" else "$baseTitle (Owed to you)"

            reminders.add(
                UpcomingBillReminder(
                    id = "debt:${debt.id}:$dueDateYmd",
                    kind = "debt_due",
                    title = title,
                    amount = fromCents(remainingCents),
                    dueDateYmd = dueDateYmd,
                    daysUntilDue = ChronoUnit.DAYS.between(today, dueDate).toInt(),
                    isOverdue = dueDateYmd < todayStr,
                    debtId = debt.id,
                    debtDirection = dir,
                    badge = badge
                )
            )
        }

        reminders.sortWith(
            compareBy<UpcomingBillReminder>({ it.dueDateYmd }, { it.kind }, { it.title })
        )
        return reminders
    }

    /**
     * Neutralizes CSV formula injection (=, +, -, @, \t, \r, including after leading whitespace)
     * and applies RFC 4180 quote escaping. Exact parity with web `sanitizeCsvCell`.
     */
    fun sanitizeCsvCell(value: Any?): String {
        if (value == null) return ""
        var str = value.toString()
        if (FORMULA_INJECTION_REGEX.containsMatchIn(str)) {
            str = "'$str"
        }
        return if (CSV_NEEDS_QUOTE_REGEX.containsMatchIn(str)) {
            "\"${str.replace("\"", "\"\"")}\""
        } else {
            str
        }
    }

    /**
     * Builds an RFC 4180 CSV combining expenses and income, sanitized against formula injection.
     * Exact parity with web `buildTransactionsCsv`.
     */
    fun buildTransactionsCsv(
        expenses: List<Expense>,
        income: List<Income>,
        categories: List<Category> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        wallets: List<Wallet> = emptyList()
    ): String {
        val catMap = categories.associate { it.id to it.name }
        val pmMap = paymentMethods.associate { it.id to it.label }
        val walletMap = wallets.associate { it.id to it.name }

        data class CsvRow(
            val sortDate: String,
            val sortType: String,
            val sortId: String,
            val cells: List<String>
        )

        val rows = mutableListOf<CsvRow>()

        for (exp in expenses) {
            val date = exp.expenseDate.take(10)
            val catName = exp.categories?.name ?: exp.categoryId?.let { catMap[it] }.orEmpty()
            val pmLabel = exp.paymentMethods?.label ?: exp.paymentMethodId?.let { pmMap[it] }.orEmpty()
            val wName = exp.wallets?.name ?: walletMap[exp.walletId].orEmpty()
            val installmentLabel = if (exp.installmentIndex != null && exp.installmentTotal != null) {
                "${exp.installmentIndex}/${exp.installmentTotal}"
            } else {
                ""
            }
            rows.add(
                CsvRow(
                    sortDate = date,
                    sortType = "expense",
                    sortId = exp.id,
                    cells = listOf(
                        date,
                        "expense",
                        exp.description.orEmpty(),
                        catName,
                        pmLabel,
                        wName,
                        String.format(Locale.US, "%.2f", fromCents(toCents(exp.amount))),
                        exp.expenseClass.orEmpty(),
                        if (exp.isRecurring == true || !exp.recurringId.isNullOrBlank()) "Yes" else "No",
                        if (exp.useEmergencyFund) "Yes" else "No",
                        installmentLabel
                    )
                )
            )
        }

        for (inc in income) {
            val date = inc.incomeDate.take(10)
            val wName = inc.wallets?.name ?: walletMap[inc.walletId].orEmpty()
            rows.add(
                CsvRow(
                    sortDate = date,
                    sortType = "income",
                    sortId = inc.id,
                    cells = listOf(
                        date,
                        "income",
                        inc.description.orEmpty(),
                        "",
                        "",
                        wName,
                        String.format(Locale.US, "%.2f", fromCents(toCents(inc.amount))),
                        inc.budgetAllocation ?: INCOME_ALLOC_EXCLUDE,
                        if (!inc.recurringId.isNullOrBlank()) "Yes" else "No",
                        "No",
                        ""
                    )
                )
            )
        }

        rows.sortWith(
            compareByDescending<CsvRow> { it.sortDate }
                .thenBy { it.sortType }
                .thenBy { it.sortId }
        )

        val headers = listOf(
            "Date",
            "Type",
            "Description",
            "Category",
            "Payment Method",
            "Wallet",
            "Amount",
            "Allocation / Class",
            "Recurring",
            "Emergency Fund",
            "Installment"
        )

        val lines = buildList {
            add(headers.joinToString(",") { sanitizeCsvCell(it) })
            for (r in rows) {
                add(r.cells.joinToString(",") { sanitizeCsvCell(it) })
            }
        }
        return lines.joinToString("\r\n")
    }

    /**
     * Builds a complete, schema-versioned WalletWatch JSON backup string.
     * Exact parity with web `buildFullBackupJson`.
     */
    fun buildFullBackupJson(
        exportedAt: String,
        appVersion: String = "",
        wallets: List<Wallet> = emptyList(),
        categories: List<Category> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        expenses: List<Expense> = emptyList(),
        income: List<Income> = emptyList(),
        recurring: List<RecurringTransaction> = emptyList(),
        budgetSettings: BudgetSettings? = null,
        sinkingFunds: List<SinkingFund> = emptyList(),
        variableBillMonths: List<VariableBillMonth> = emptyList(),
        bucketTransfers: List<BucketTransfer> = emptyList(),
        debts: List<Debt> = emptyList(),
        debtPayments: List<DebtPayment> = emptyList(),
        categoryKeywordStats: List<CategoryKeywordStat> = emptyList(),
        expenseTemplates: List<ExpenseTemplate> = emptyList()
    ): String {
        val root: JsonObject = buildJsonObject {
            put("schema_version", BACKUP_SCHEMA_VERSION)
            put("app", "WalletWatch")
            put("app_version", appVersion)
            put("exported_at", exportedAt)
            put(
                "counts",
                buildJsonObject {
                    put("wallets", wallets.size)
                    put("categories", categories.size)
                    put("payment_methods", paymentMethods.size)
                    put("expenses", expenses.size)
                    put("income", income.size)
                    put("recurring_transactions", recurring.size)
                    put("sinking_funds", sinkingFunds.size)
                    put("variable_bill_months", variableBillMonths.size)
                    put("bucket_transfers", bucketTransfers.size)
                    put("debts", debts.size)
                    put("debt_payments", debtPayments.size)
                    put("category_keyword_stats", categoryKeywordStats.size)
                    put("expense_templates", expenseTemplates.size)
                }
            )
            put(
                "data",
                buildJsonObject {
                    put("wallets", backupJson.encodeToJsonElement(wallets))
                    put("categories", backupJson.encodeToJsonElement(categories))
                    put("payment_methods", backupJson.encodeToJsonElement(paymentMethods))
                    put("expenses", backupJson.encodeToJsonElement(expenses))
                    put("income", backupJson.encodeToJsonElement(income))
                    put("recurring_transactions", backupJson.encodeToJsonElement(recurring))
                    put(
                        "budget_settings",
                        if (budgetSettings != null) backupJson.encodeToJsonElement(budgetSettings) else JsonNull
                    )
                    put("sinking_funds", backupJson.encodeToJsonElement(sinkingFunds))
                    put("variable_bill_months", backupJson.encodeToJsonElement(variableBillMonths))
                    put("bucket_transfers", backupJson.encodeToJsonElement(bucketTransfers))
                    put("debts", backupJson.encodeToJsonElement(debts))
                    put("debt_payments", backupJson.encodeToJsonElement(debtPayments))
                    put("category_keyword_stats", backupJson.encodeToJsonElement(categoryKeywordStats))
                    put("expense_templates", backupJson.encodeToJsonElement(expenseTemplates))
                }
            )
        }
        return backupJson.encodeToString(JsonObject.serializer(), root)
    }

    private val REQUIRED_BACKUP_COLLECTIONS = listOf(
        "wallets",
        "categories",
        "payment_methods",
        "expenses",
        "income"
    )

    private val OPTIONAL_BACKUP_COLLECTIONS = listOf(
        "recurring_transactions",
        "sinking_funds",
        "variable_bill_months",
        "bucket_transfers",
        "debts",
        "debt_payments",
        "category_keyword_stats",
        "expense_templates"
    )

    private val NEWER_BACKUP_COLLECTIONS = setOf(
        "debts",
        "debt_payments",
        "category_keyword_stats",
        "expense_templates"
    )

    /**
     * Validates a raw WalletWatch JSON backup string and returns structured counts, errors, and warnings.
     * Older backups missing newer arrays (`debts`, `debt_payments`, `category_keyword_stats`) stay valid with count 0.
     */
    fun validateBackupJson(rawJson: String): BackupValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (rawJson.isBlank()) {
            return BackupValidationResult(
                isValid = false,
                errors = listOf("Backup JSON is empty.")
            )
        }

        val parsed = runCatching { backupJson.parseToJsonElement(rawJson) }.getOrElse { err ->
            return BackupValidationResult(
                isValid = false,
                errors = listOf("Invalid JSON syntax: ${err.message ?: "unable to parse"}")
            )
        }

        val root = parsed as? JsonObject ?: return BackupValidationResult(
            isValid = false,
            errors = listOf("Backup root must be a JSON object.")
        )

        val schemaVersion = (root["schema_version"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (schemaVersion == null) {
            errors.add("Missing or invalid schema_version.")
        }

        val appVersion = (root["app_version"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val exportedAt = (root["exported_at"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val data = root["data"] as? JsonObject
        if (data == null) {
            errors.add("Missing or invalid top-level \"data\" object.")
            return BackupValidationResult(
                isValid = false,
                schemaVersion = schemaVersion,
                exportedAt = exportedAt,
                appVersion = appVersion,
                errors = errors,
                warnings = warnings
            )
        }

        val actualCounts = linkedMapOf<String, Int>()

        for (key in REQUIRED_BACKUP_COLLECTIONS) {
            val el = data[key]
            if (el !is JsonArray) {
                errors.add("Missing or invalid required array \"data.$key\".")
                actualCounts[key] = 0
            } else {
                actualCounts[key] = el.size
            }
        }

        for (key in OPTIONAL_BACKUP_COLLECTIONS) {
            val el = data[key]
            when {
                el == null || el is JsonNull -> {
                    actualCounts[key] = 0
                    if (key in NEWER_BACKUP_COLLECTIONS) {
                        warnings.add("Older backup format: missing optional \"data.$key\" (counted as 0).")
                    }
                }
                el is JsonArray -> {
                    actualCounts[key] = el.size
                }
                else -> {
                    errors.add("Invalid collection \"data.$key\": expected an array.")
                    actualCounts[key] = 0
                }
            }
        }

        val budgetSettingsEl = data["budget_settings"]
        if (budgetSettingsEl != null && budgetSettingsEl !is JsonNull && budgetSettingsEl !is JsonObject) {
            errors.add("Invalid \"data.budget_settings\": expected an object or null.")
        }

        // Spot-check expense and income row shapes
        val expensesArr = data["expenses"] as? JsonArray
        if (expensesArr != null) {
            for ((idx, item) in expensesArr.withIndex()) {
                val obj = item as? JsonObject
                val amountNum = (obj?.get("amount") as? JsonPrimitive)?.doubleOrNull
                val dateStr = (obj?.get("expense_date") as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (obj == null || amountNum == null || !amountNum.isFinite() || dateStr == null) {
                    errors.add("Malformed expense row at index $idx: requires numeric amount and expense_date string.")
                    break
                }
            }
        }

        val incomeArr = data["income"] as? JsonArray
        if (incomeArr != null) {
            for ((idx, item) in incomeArr.withIndex()) {
                val obj = item as? JsonObject
                val amountNum = (obj?.get("amount") as? JsonPrimitive)?.doubleOrNull
                val dateStr = (obj?.get("income_date") as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (obj == null || amountNum == null || !amountNum.isFinite() || dateStr == null) {
                    errors.add("Malformed income row at index $idx: requires numeric amount and income_date string.")
                    break
                }
            }
        }

        val headerCounts = root["counts"] as? JsonObject
        if (headerCounts != null) {
            for ((key, actual) in actualCounts) {
                val declared = (headerCounts[key] as? JsonPrimitive)?.intOrNull
                if (declared != null && declared != actual) {
                    warnings.add("Count mismatch for \"$key\": header says $declared, actual rows $actual.")
                }
            }
        }

        return BackupValidationResult(
            isValid = errors.isEmpty(),
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            appVersion = appVersion,
            counts = actualCounts,
            errors = errors,
            warnings = warnings
        )
    }

    private fun parseCreatedAtInstant(createdAt: String?): Instant? {
        val raw = createdAt?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant() }
            .getOrElse {
                runCatching { Instant.parse(raw) }.getOrNull()
            }
    }

    /**
     * All-time global search across expenses and income with optional filters.
     */
    fun searchAllTransactions(
        expenses: List<Expense>,
        income: List<Income>,
        categories: List<Category> = emptyList(),
        paymentMethods: List<PaymentMethod> = emptyList(),
        wallets: List<Wallet> = emptyList(),
        query: String = "",
        filters: GlobalSearchFilters = GlobalSearchFilters()
    ): List<GlobalSearchResult> {
        val q = query.trim().lowercase(Locale.US)
        val typeFilter = filters.typeFilter.trim().lowercase(Locale.US)
        val catMap = categories.associateBy { it.id }
        val pmMap = paymentMethods.associateBy { it.id }
        val walletMap = wallets.associateBy { it.id }

        val results = mutableListOf<GlobalSearchResult>()

        if (typeFilter != "income") {
            for (exp in expenses) {
                val dateStr = exp.expenseDate.take(10)
                if (!filters.startDate.isNullOrBlank() && dateStr < filters.startDate) continue
                if (!filters.endDate.isNullOrBlank() && dateStr > filters.endDate) continue
                if (!filters.categoryId.isNullOrBlank() && exp.categoryId != filters.categoryId) continue
                if (!filters.paymentMethodId.isNullOrBlank() && exp.paymentMethodId != filters.paymentMethodId) continue

                val cat = exp.categoryId?.let { catMap[it] }
                val catName = cat?.name ?: exp.categories?.name
                val catIcon = cat?.icon ?: exp.categories?.icon
                val pmLabel = exp.paymentMethodId?.let { pmMap[it]?.label } ?: exp.paymentMethods?.label
                val walletName = walletMap[exp.walletId]?.name ?: exp.wallets?.name

                if (q.isNotEmpty()) {
                    val haystack = listOfNotNull(
                        exp.description,
                        catName,
                        pmLabel,
                        walletName,
                        dateStr,
                        exp.amount.toString(),
                        formatPhpCurrency(exp.amount)
                    ).joinToString(" ").lowercase(Locale.US)
                    if (!haystack.contains(q)) continue
                }

                results.add(
                    GlobalSearchResult(
                        id = "exp-${exp.id}",
                        type = "expense",
                        dateStr = dateStr,
                        amount = exp.amount,
                        description = exp.description?.takeIf { it.isNotBlank() } ?: catName ?: "Expense",
                        categoryId = exp.categoryId,
                        categoryName = catName,
                        categoryIcon = catIcon,
                        paymentMethodId = exp.paymentMethodId,
                        paymentMethodLabel = pmLabel,
                        walletId = exp.walletId,
                        walletName = walletName,
                        expense = exp,
                        createdAt = exp.createdAt.orEmpty()
                    )
                )
            }
        }

        if (typeFilter != "expense" && filters.categoryId.isNullOrBlank() && filters.paymentMethodId.isNullOrBlank()) {
            for (inc in income) {
                val dateStr = inc.incomeDate.take(10)
                if (!filters.startDate.isNullOrBlank() && dateStr < filters.startDate) continue
                if (!filters.endDate.isNullOrBlank() && dateStr > filters.endDate) continue

                val walletName = walletMap[inc.walletId]?.name ?: inc.wallets?.name

                if (q.isNotEmpty()) {
                    val haystack = listOfNotNull(
                        inc.description,
                        walletName,
                        inc.budgetAllocation,
                        dateStr,
                        inc.amount.toString(),
                        formatPhpCurrency(inc.amount)
                    ).joinToString(" ").lowercase(Locale.US)
                    if (!haystack.contains(q)) continue
                }

                results.add(
                    GlobalSearchResult(
                        id = "inc-${inc.id}",
                        type = "income",
                        dateStr = dateStr,
                        amount = inc.amount,
                        description = inc.description?.takeIf { it.isNotBlank() } ?: "Income",
                        walletId = inc.walletId,
                        walletName = walletName,
                        income = inc,
                        createdAt = inc.createdAt.orEmpty()
                    )
                )
            }
        }

        results.sortWith { a, b ->
            val dateCmp = b.dateStr.compareTo(a.dateStr)
            if (dateCmp != 0) return@sortWith dateCmp

            val aBlank = a.createdAt.isBlank()
            val bBlank = b.createdAt.isBlank()
            if (aBlank != bBlank) return@sortWith if (aBlank) 1 else -1
            if (!aBlank) {
                val aInst = parseCreatedAtInstant(a.createdAt)
                val bInst = parseCreatedAtInstant(b.createdAt)
                val createdCmp = if (aInst != null && bInst != null) {
                    bInst.compareTo(aInst)
                } else {
                    b.createdAt.compareTo(a.createdAt)
                }
                if (createdCmp != 0) return@sortWith createdCmp
            }

            val typeCmp = a.type.compareTo(b.type)
            if (typeCmp != 0) return@sortWith typeCmp
            a.id.compareTo(b.id)
        }
        return results
    }

    // =====================================================================
    // v1.8.0 Group Split -> Auto-Debt Engine (Centavo-Exact Parity)
    // =====================================================================

    private val VALID_SPLIT_REFUND_ALLOCATIONS: Set<String> = setOf(
        INCOME_ALLOC_EMERGENCY,
        INCOME_ALLOC_SINKING,
        INCOME_ALLOC_GROCERY,
        INCOME_ALLOC_UTILITIES,
        INCOME_ALLOC_WANTS
    )

    /**
     * Infers the default income allocation bucket for repayments of a split expense.
     * Exact parity with web `inferSplitRefundAllocation`.
     */
    fun inferSplitRefundAllocation(
        expenseClass: String? = null,
        categoryName: String? = null,
        useEmergencyFund: Boolean = false,
        useSinkingFund: Boolean = false,
        isVariableBill: Boolean = false
    ): String {
        if (useEmergencyFund) return INCOME_ALLOC_EMERGENCY
        if (useSinkingFund) return INCOME_ALLOC_SINKING
        if (isGroceryCategory(categoryName)) return INCOME_ALLOC_GROCERY
        if (isUtilitiesCategory(categoryName) || isVariableBill) return INCOME_ALLOC_UTILITIES
        return INCOME_ALLOC_WANTS
    }

    /**
     * Computes centavo-exact debt drafts for a group-split expense while keeping
     * the full expense amount logged on the payer's ledger.
     * Exact parity with web `computeGroupSplitDebts`.
     */
    fun computeGroupSplitDebts(
        totalAmount: Double,
        mode: GroupSplitMode = GroupSplitMode.GROUP,
        totalPeople: Int = 2,
        includeMe: Boolean = true,
        groupName: String = "",
        participants: List<GroupSplitParticipantInput> = emptyList(),
        equalSplit: Boolean = true,
        description: String? = null,
        expenseDate: String,
        dueDate: String? = null,
        refundAllocation: String = INCOME_ALLOC_WANTS
    ): GroupSplitCalculation {
        fun invalid(error: String) = GroupSplitCalculation(
            isValid = false,
            error = error,
            totalCents = 0L,
            myShareCents = 0L,
            othersTotalCents = 0L,
            drafts = emptyList()
        )

        if (!totalAmount.isFinite()) {
            return invalid("Total amount must be greater than zero.")
        }
        val totalCents = toCents(totalAmount)
        if (totalCents <= 0L) {
            return invalid("Total amount must be greater than zero.")
        }

        val lentDate = expenseDate.trim().take(10).ifBlank { LocalDate.now().format(ISO_DATE) }
        val resolvedDueDate = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(10)
        val debtDescription = description?.trim()?.takeIf { it.isNotEmpty() }

        val rawAlloc = refundAllocation.trim().lowercase(Locale.US)
        val defaultIncomeAllocation = when {
            rawAlloc in VALID_SPLIT_REFUND_ALLOCATIONS -> rawAlloc
            rawAlloc in INCOME_ALLOCATIONS -> rawAlloc
            else -> INCOME_ALLOC_WANTS
        }

        fun makeDraft(borrowerName: String, amountCents: Long) = GroupSplitDebtDraft(
            borrowerName = borrowerName,
            amount = fromCents(amountCents),
            description = debtDescription,
            lentDate = lentDate,
            dueDate = resolvedDueDate,
            defaultTrackAsIncome = true,
            defaultIncomeAllocation = defaultIncomeAllocation
        )

        if (mode == GroupSplitMode.GROUP) {
            if (totalPeople < 2) {
                return invalid("Group split requires at least 2 people.")
            }
            val otherCount = if (includeMe) totalPeople - 1 else totalPeople
            if (otherCount < 1) {
                return invalid("Group split requires at least one other person.")
            }

            val othersTotalCents: Long
            val myShareCents: Long
            if (includeMe) {
                val perPersonCents = totalCents / totalPeople.toLong()
                othersTotalCents = perPersonCents * otherCount.toLong()
                myShareCents = totalCents - othersTotalCents
            } else {
                othersTotalCents = totalCents
                myShareCents = 0L
            }

            if (othersTotalCents <= 0L) {
                return invalid("Split share per person must be greater than zero.")
            }

            val trimmedGroup = groupName.trim()
            val defaultLabel = if (otherCount == 1) {
                "Group Split (1 person)"
            } else {
                "Group Split ($otherCount people)"
            }
            val borrowerName = trimmedGroup.ifEmpty { defaultLabel }

            return GroupSplitCalculation(
                isValid = true,
                error = null,
                totalCents = totalCents,
                myShareCents = myShareCents,
                othersTotalCents = othersTotalCents,
                drafts = listOf(makeDraft(borrowerName, othersTotalCents))
            )
        }

        // PEOPLE mode
        if (participants.isEmpty()) {
            return invalid("Add at least one person to split with.")
        }

        val trimmedNames = participants.map { p ->
            val name = p.name.trim()
            if (name.isEmpty()) {
                return invalid("Every participant needs a name.")
            }
            name
        }

        if (equalSplit) {
            val denom = (participants.size + if (includeMe) 1 else 0).toLong()
            val baseCents = totalCents / denom
            val remainder = totalCents - baseCents * denom

            if (baseCents <= 0L) {
                return invalid("Split share per person must be greater than zero.")
            }

            val drafts = mutableListOf<GroupSplitDebtDraft>()
            var othersTotalCents = 0L
            for (i in participants.indices) {
                val shareCents = if (includeMe) {
                    baseCents
                } else {
                    baseCents + if (i.toLong() < remainder) 1L else 0L
                }
                othersTotalCents += shareCents
                drafts.add(makeDraft(trimmedNames[i], shareCents))
            }
            val myShareCents = if (includeMe) totalCents - othersTotalCents else 0L

            return GroupSplitCalculation(
                isValid = true,
                error = null,
                totalCents = totalCents,
                myShareCents = myShareCents,
                othersTotalCents = othersTotalCents,
                drafts = drafts
            )
        }

        // Custom per-person amounts
        val drafts = mutableListOf<GroupSplitDebtDraft>()
        var sumCents = 0L
        for (i in participants.indices) {
            val rawAmt = participants[i].customAmount
            if (rawAmt == null || !rawAmt.isFinite()) {
                return invalid("Every participant needs an amount greater than zero.")
            }
            val amountCents = toCents(rawAmt)
            if (amountCents <= 0L) {
                return invalid("Every participant needs an amount greater than zero.")
            }
            sumCents += amountCents
            drafts.add(makeDraft(trimmedNames[i], amountCents))
        }

        if (sumCents <= 0L) {
            return invalid("Total split amount must be greater than zero.")
        }
        if (sumCents > totalCents) {
            return invalid("Split amounts cannot exceed the total expense.")
        }

        return GroupSplitCalculation(
            isValid = true,
            error = null,
            totalCents = totalCents,
            myShareCents = totalCents - sumCents,
            othersTotalCents = sumCents,
            drafts = drafts
        )
    }

    // =====================================================================
    // v2.0.0 (Migration v2.10): Category Caps, Net Cash Position,
    // Month Comparison Pills (numbers + few words only), Backup Restore
    // Planner, & Statement CSV Importer + Duplicate Detection
    // =====================================================================

    private val MONTH_COMP_MIN_DELTA_CENTS = 10_000L // ₱100.00
    private val STATEMENT_DATE_SLASH_REGEX = Regex("""^(\d{1,2})[/\-](\d{1,2})[/\-](\d{4})$""")
    private val STATEMENT_CURRENCY_STRIP_REGEX = Regex("""(?:php|₱|\s|,)""", RegexOption.IGNORE_CASE)
    private val STATEMENT_WHITESPACE_REGEX = Regex("""\s+""")
    private val STATEMENT_MONTH_NAME_FMT: DateTimeFormatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("MMM d, yyyy")
        .toFormatter(Locale.US)
    private val STATEMENT_FULL_MONTH_NAME_FMT: DateTimeFormatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("MMMM d, yyyy")
        .toFormatter(Locale.US)

    /**
     * Computes per-category monthly spending cap statuses in integer centavos.
     * Sorted: over-budget first, then highest pct desc, then category name asc.
     */
    fun computeCategoryCapStatuses(
        expenses: List<Expense>,
        categories: List<Category>
    ): List<CategoryCapStatus> {
        val cappedCategories = categories.filter { cat ->
            val cap = cat.monthlyCap
            cap != null && cap.isFinite() && toCents(cap) > 0L
        }
        if (cappedCategories.isEmpty()) return emptyList()

        val spentByCategoryCents = mutableMapOf<String, Long>()
        for (exp in expenses) {
            val catId = exp.categoryId?.takeIf { it.isNotBlank() } ?: continue
            val cents = toCents(exp.amount)
            spentByCategoryCents[catId] = (spentByCategoryCents[catId] ?: 0L) + cents
        }

        return cappedCategories.map { cat ->
            val capCents = toCents(cat.monthlyCap ?: 0.0)
            val spentCents = spentByCategoryCents[cat.id] ?: 0L
            val remainingCents = capCents - spentCents
            val pct = if (capCents > 0L) {
                Math.round((spentCents * 100.0) / capCents).toInt()
            } else {
                0
            }
            val isOverBudget = spentCents > capCents
            val isNearLimit = pct >= 85 && !isOverBudget
            CategoryCapStatus(
                categoryId = cat.id,
                categoryName = cat.name,
                categoryIcon = cat.icon,
                capAmount = fromCents(capCents),
                spentAmount = fromCents(spentCents),
                remainingAmount = fromCents(remainingCents),
                capCents = capCents,
                spentCents = spentCents,
                remainingCents = remainingCents,
                pct = pct,
                isOverBudget = isOverBudget,
                isNearLimit = isNearLimit
            )
        }.sortedWith(
            compareByDescending<CategoryCapStatus> { it.isOverBudget }
                .thenByDescending { it.pct }
                .thenBy { it.categoryName.lowercase(Locale.US) }
        )
    }

    /**
     * Computes true spendable net cash position in integer centavos.
     */
    fun computeNetCashPosition(
        cashOnHand: Double = 0.0,
        emergencyFundBalance: Double = 0.0,
        sinkingFundsTotalSaved: Double = 0.0,
        unpaidCreditCardStatementsTotal: Double = 0.0,
        openOwedToMeTotal: Double = 0.0,
        openIOweTotal: Double = 0.0
    ): NetCashPosition {
        val cashCents = toCents(cashOnHand)
        val efCents = max(0L, toCents(emergencyFundBalance))
        val sfCents = max(0L, toCents(sinkingFundsTotalSaved))
        val earmarkedCents = efCents + sfCents
        val unpaidCcCents = max(0L, toCents(unpaidCreditCardStatementsTotal))
        val owedToMeCents = max(0L, toCents(openOwedToMeTotal))
        val iOweCents = max(0L, toCents(openIOweTotal))
        val freeCashCents = cashCents - earmarkedCents - unpaidCcCents - iOweCents
        val freeCashWithReceivablesCents = freeCashCents + owedToMeCents

        return NetCashPosition(
            cashOnHand = fromCents(cashCents),
            emergencyFundBalance = fromCents(efCents),
            sinkingFundsTotalSaved = fromCents(sfCents),
            earmarkedTotal = fromCents(earmarkedCents),
            unpaidCreditCardStatementsTotal = fromCents(unpaidCcCents),
            openOwedToMeTotal = fromCents(owedToMeCents),
            openIOweTotal = fromCents(iOweCents),
            freeCash = fromCents(freeCashCents),
            freeCashWithReceivables = fromCents(freeCashWithReceivablesCents),
            cashCents = cashCents,
            earmarkedCents = earmarkedCents,
            unpaidCcCents = unpaidCcCents,
            owedToMeCents = owedToMeCents,
            iOweCents = iOweCents,
            freeCashCents = freeCashCents,
            freeCashWithReceivablesCents = freeCashWithReceivablesCents
        )
    }

    private fun formatShortPesoDelta(deltaCents: Long): String {
        if (deltaCents == 0L) return "₱0"
        val sign = if (deltaCents > 0L) "+" else "-"
        val absCents = abs(deltaCents)
        val absVal = fromCents(absCents)
        val pattern = if (absCents % 100L == 0L) "#,##0" else "#,##0.00"
        val fmt = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
        return "${sign}₱${fmt.format(absVal)}"
    }

    private fun buildComparisonPill(
        kind: String,
        label: String,
        currCents: Long,
        prevCents: Long
    ): MonthComparisonPill {
        val deltaCents = currCents - prevCents
        val direction = when {
            deltaCents > 0L -> "up"
            deltaCents < 0L -> "down"
            else -> "flat"
        }
        val pctChange = if (prevCents > 0L) {
            Math.round((deltaCents * 100.0) / prevCents).toInt()
        } else {
            null
        }
        val shortText = when {
            deltaCents == 0L -> "$label ₱0 (0%)"
            pctChange != null -> {
                val pctStr = if (pctChange > 0) "+$pctChange%" else "$pctChange%"
                "$label ${formatShortPesoDelta(deltaCents)} ($pctStr)"
            }
            else -> "$label ${formatShortPesoDelta(deltaCents)}"
        }
        return MonthComparisonPill(
            kind = kind,
            label = label,
            deltaAmount = fromCents(deltaCents),
            deltaCents = deltaCents,
            pctChange = pctChange,
            direction = direction,
            shortText = shortText
        )
    }

    /**
     * Computes max 3 compact comparison pills (total delta, biggest increase >= ₱100, biggest decrease >= ₱100).
     * Strictly numbers + a few words only — zero sentences or prose.
     */
    fun computeMonthComparisonCallouts(
        currentExpenses: List<Expense>,
        previousExpenses: List<Expense>,
        categories: List<Category> = emptyList()
    ): MonthComparisonResult {
        val currTotalCents = currentExpenses.sumOf { toCents(it.amount) }
        val prevTotalCents = previousExpenses.sumOf { toCents(it.amount) }
        if (previousExpenses.isEmpty() || prevTotalCents <= 0L) {
            return MonthComparisonResult(hasPreviousData = false, pills = emptyList())
        }

        val pills = mutableListOf(
            buildComparisonPill(
                kind = "total",
                label = "Total",
                currCents = currTotalCents,
                prevCents = prevTotalCents
            )
        )

        val categoryNames = categories.associate { it.id to it.name }.toMutableMap()
        val currByCat = mutableMapOf<String, Long>()
        val prevByCat = mutableMapOf<String, Long>()

        for (exp in currentExpenses) {
            val key = exp.categoryId?.takeIf { it.isNotBlank() } ?: "__uncategorized__"
            if (key != "__uncategorized__" && !categoryNames.containsKey(key)) {
                exp.categories?.name?.takeIf { it.isNotBlank() }?.let { categoryNames[key] = it }
            }
            currByCat[key] = (currByCat[key] ?: 0L) + toCents(exp.amount)
        }
        for (exp in previousExpenses) {
            val key = exp.categoryId?.takeIf { it.isNotBlank() } ?: "__uncategorized__"
            if (key != "__uncategorized__" && !categoryNames.containsKey(key)) {
                exp.categories?.name?.takeIf { it.isNotBlank() }?.let { categoryNames[key] = it }
            }
            prevByCat[key] = (prevByCat[key] ?: 0L) + toCents(exp.amount)
        }

        val allKeys = currByCat.keys + prevByCat.keys
        data class CatDelta(val label: String, val curr: Long, val prev: Long, val delta: Long)

        val significant = allKeys.mapNotNull { key ->
            val curr = currByCat[key] ?: 0L
            val prev = prevByCat[key] ?: 0L
            val delta = curr - prev
            if (abs(delta) < MONTH_COMP_MIN_DELTA_CENTS) {
                null
            } else {
                val label = if (key == "__uncategorized__") {
                    "Uncategorized"
                } else {
                    categoryNames[key]?.trim()?.takeIf { it.isNotEmpty() } ?: "Other"
                }
                CatDelta(label = label, curr = curr, prev = prev, delta = delta)
            }
        }

        significant.filter { it.delta > 0L }.maxByOrNull { it.delta }?.let { inc ->
            pills.add(buildComparisonPill("increase", inc.label, inc.curr, inc.prev))
        }
        significant.filter { it.delta < 0L }.minByOrNull { it.delta }?.let { dec ->
            pills.add(buildComparisonPill("decrease", dec.label, dec.curr, dec.prev))
        }

        return MonthComparisonResult(
            hasPreviousData = true,
            pills = pills.take(3)
        )
    }

    /**
     * Plans a safe FK-ordered backup restore in "merge" (default) or "replace" mode.
     * Strips joined sub-objects (`categories`, `payment_methods`, `wallets`) and stamps `user_id` if provided.
     */
    fun planBackupRestore(
        rawJson: String,
        existingIdsByTable: Map<String, Set<String>> = emptyMap(),
        mode: String = "merge",
        userId: String? = null
    ): BackupRestorePlan {
        val validation = validateBackupJson(rawJson)
        if (!validation.isValid) {
            return BackupRestorePlan(
                isValid = false,
                mode = if (mode.trim().lowercase(Locale.US) == "replace") "replace" else "merge",
                insertOrder = RESTORE_INSERT_ORDER,
                errors = validation.errors
            )
        }
        val root = runCatching { backupJson.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return BackupRestorePlan(
                isValid = false,
                mode = if (mode.trim().lowercase(Locale.US) == "replace") "replace" else "merge",
                insertOrder = RESTORE_INSERT_ORDER,
                errors = listOf("Unable to parse backup JSON root object.")
            )
        return planBackupRestore(
            parsedBackup = root,
            existingIdsByTable = existingIdsByTable,
            mode = mode,
            userId = userId
        )
    }

    fun planBackupRestore(
        parsedBackup: JsonObject,
        existingIdsByTable: Map<String, Set<String>> = emptyMap(),
        mode: String = "merge",
        userId: String? = null
    ): BackupRestorePlan {
        val normalizedMode = if (mode.trim().lowercase(Locale.US) == "replace") "replace" else "merge"
        val dataObj = parsedBackup["data"] as? JsonObject ?: return BackupRestorePlan(
            isValid = false,
            mode = normalizedMode,
            insertOrder = RESTORE_INSERT_ORDER,
            errors = listOf("Missing or invalid top-level \"data\" object.")
        )

        val deleteOrder = if (normalizedMode == "replace") {
            RESTORE_INSERT_ORDER.reversed().filter { it != "budget_settings" }
        } else {
            emptyList()
        }

        val cleanUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
        val tables = linkedMapOf<String, BackupRestoreTablePlan>()
        var totalToInsert = 0
        var totalSkipped = 0

        for (table in RESTORE_INSERT_ORDER) {
            val rawEl = dataObj[table]
            val rawObjects: List<JsonObject> = when {
                rawEl == null || rawEl is JsonNull -> emptyList()
                table == "budget_settings" && rawEl is JsonObject -> listOf(rawEl)
                rawEl is JsonArray -> rawEl.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }

            val existingIds = existingIdsByTable[table].orEmpty()
            val toInsert = mutableListOf<JsonObject>()
            var skipped = 0

            for (obj in rawObjects) {
                val idValue = if (table == "budget_settings") {
                    cleanUserId ?: (obj["user_id"] as? JsonPrimitive)?.contentOrNull
                } else {
                    (obj["id"] as? JsonPrimitive)?.contentOrNull
                }
                if (normalizedMode == "merge" && !idValue.isNullOrBlank() && idValue in existingIds) {
                    skipped++
                    continue
                }
                val cleaned = buildJsonObject {
                    for ((k, v) in obj) {
                        if (k in JOINED_RELATION_KEYS) continue
                        if (k == "user_id" && cleanUserId != null) continue
                        put(k, v)
                    }
                    if (cleanUserId != null) {
                        put("user_id", cleanUserId)
                    }
                }
                toInsert.add(cleaned)
            }

            tables[table] = BackupRestoreTablePlan(
                toInsert = toInsert,
                skippedCount = skipped
            )
            totalToInsert += toInsert.size
            totalSkipped += skipped
        }

        return BackupRestorePlan(
            isValid = true,
            mode = normalizedMode,
            deleteOrder = deleteOrder,
            insertOrder = RESTORE_INSERT_ORDER,
            tables = tables,
            totalToInsert = totalToInsert,
            totalSkipped = totalSkipped
        )
    }

    private fun parseRfc4180CsvRecords(rawText: String): List<List<String>> {
        val text = rawText.removePrefix("\uFEFF")
        val records = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) {
                            records.add(currentRow)
                        }
                        currentRow = mutableListOf()
                        if (i + 1 < len && text[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) {
                            records.add(currentRow)
                        }
                        currentRow = mutableListOf()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) {
                records.add(currentRow)
            }
        }
        return records
    }

    private fun parseStatementDate(rawDate: String, preferDayFirst: Boolean = false): String? {
        val trimmed = rawDate.trim()
        if (trimmed.isEmpty()) return null

        // YYYY-MM-DD (or ISO prefix)
        parseLocalDate(trimmed)?.let { return it.format(ISO_DATE) }

        // MM/DD/YYYY or DD/MM/YYYY
        STATEMENT_DATE_SLASH_REGEX.matchEntire(trimmed)?.let { match ->
            val p1 = match.groupValues[1].toIntOrNull() ?: return null
            val p2 = match.groupValues[2].toIntOrNull() ?: return null
            val year = match.groupValues[3].toIntOrNull() ?: return null
            val (month, day) = when {
                p1 > 12 && p2 in 1..12 -> p2 to p1 // DD/MM/YYYY
                p2 > 12 && p1 in 1..12 -> p1 to p2 // MM/DD/YYYY
                preferDayFirst -> p2 to p1 // File-level DD/MM/YYYY disambiguation
                else -> p1 to p2 // default MM/DD/YYYY
            }
            return runCatching { LocalDate.of(year, month, day).format(ISO_DATE) }.getOrNull()
        }

        // MMM DD, YYYY or MMMM DD, YYYY
        runCatching { LocalDate.parse(trimmed, STATEMENT_MONTH_NAME_FMT).format(ISO_DATE) }
            .getOrNull()?.let { return it }
        return runCatching { LocalDate.parse(trimmed, STATEMENT_FULL_MONTH_NAME_FMT).format(ISO_DATE) }
            .getOrNull()
    }

    private fun parseStatementAmountCents(rawValue: String): Long? {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return null
        val isAccountingNegative = trimmed.startsWith("(") && trimmed.endsWith(")")
        val unwrapped = if (isAccountingNegative) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
        val cleaned = STATEMENT_CURRENCY_STRIP_REGEX.replace(unwrapped, "")
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "+") return null
        val value = cleaned.toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        val signedValue = if (isAccountingNegative && value > 0.0) -value else value
        return toCents(signedValue)
    }

    private fun normalizeStatementDescription(desc: String?): String {
        return STATEMENT_WHITESPACE_REGEX.replace(desc.orEmpty().trim().lowercase(Locale.US), " ")
    }

    /**
     * Parses a bank/card statement CSV (RFC 4180) with BOM stripping, quoted commas/newlines,
     * auto-mapped headers, multi-format dates, and currency/accounting-negative cleanup.
     */
    fun parseStatementCsv(rawText: String): StatementCsvParseResult {
        if (rawText.isBlank()) {
            return StatementCsvParseResult(errors = listOf("CSV file is empty."))
        }

        val records = parseRfc4180CsvRecords(rawText)
        if (records.isEmpty()) {
            return StatementCsvParseResult(errors = listOf("No rows found in CSV file."))
        }

        val headers = records.first().map { it.trim() }
        val normalizedHeaders = headers.map {
            it.lowercase(Locale.US).replace(Regex("""[^a-z0-9]"""), "")
        }

        val usedCols = mutableSetOf<Int>()
        val columnMap = linkedMapOf<String, Int>()
        val headerSpecs = listOf(
            "date" to listOf("date", "transactiondate", "postingdate", "valuedate", "txndate"),
            "description" to listOf("description", "merchant", "details", "memo", "particulars", "payee", "narrative"),
            "paymentMethod" to listOf("paymentmethod", "account", "card", "method", "wallet"),
            "category" to listOf("category", "categoryname"),
            "type" to listOf("type", "transactiontype", "drcr"),
            "debit" to listOf("debit", "withdrawal", "outflow", "charge"),
            "credit" to listOf("credit", "deposit", "inflow"),
            "amount" to listOf("amount", "phpamount", "transactionamount")
        )

        // Pass 1: exact normalized header matches (prevent double-mapping)
        for ((key, aliases) in headerSpecs) {
            if (columnMap.containsKey(key)) continue
            for (alias in aliases) {
                val idx = normalizedHeaders.indices.firstOrNull { it !in usedCols && normalizedHeaders[it] == alias }
                if (idx != null) {
                    columnMap[key] = idx
                    usedCols.add(idx)
                    break
                }
            }
        }
        // Pass 2: substring fallback for still-unmapped keys across still-unused columns
        for ((key, aliases) in headerSpecs) {
            if (columnMap.containsKey(key)) continue
            for (alias in aliases) {
                val idx = normalizedHeaders.indices.firstOrNull {
                    it !in usedCols && normalizedHeaders[it].contains(alias)
                }
                if (idx != null) {
                    columnMap[key] = idx
                    usedCols.add(idx)
                    break
                }
            }
        }

        val errors = mutableListOf<String>()
        if (!columnMap.containsKey("date")) {
            errors.add("Missing required date column.")
        }
        if (!columnMap.containsKey("amount") && !columnMap.containsKey("debit") && !columnMap.containsKey("credit")) {
            errors.add("Missing amount (or debit/credit) column.")
        }

        val rows = mutableListOf<ParsedStatementRow>()
        val dataRecords = records.drop(1)

        // Detect file-level DD/MM/YYYY preference if any row has first numeric token > 12 and second <= 12
        var preferDayFirst = false
        val dateColIdx = columnMap["date"]
        if (dateColIdx != null) {
            for (cols in dataRecords) {
                val rawDateCell = cols.getOrNull(dateColIdx)?.trim().orEmpty()
                val match = STATEMENT_DATE_SLASH_REGEX.matchEntire(rawDateCell)
                if (match != null) {
                    val p1 = match.groupValues[1].toIntOrNull()
                    val p2 = match.groupValues[2].toIntOrNull()
                    if (p1 != null && p2 != null && p1 > 12 && p2 in 1..12) {
                        preferDayFirst = true
                        break
                    }
                }
            }
        }

        dataRecords.forEachIndexed { idx, cols ->
            val rawMap = linkedMapOf<String, String>()
            headers.forEachIndexed { colIdx, header ->
                val key = header.ifBlank { "col_$colIdx" }
                rawMap[key] = cols.getOrNull(colIdx)?.trim().orEmpty()
            }

            fun getCell(key: String): String {
                val colIdx = columnMap[key] ?: return ""
                return cols.getOrNull(colIdx)?.trim().orEmpty()
            }

            val rawDate = getCell("date")
            val parsedDate = parseStatementDate(rawDate, preferDayFirst)
            val description = getCell("description").ifBlank { "Imported transaction" }
            val rawType = getCell("type").lowercase(Locale.US)
            val categoryName = getCell("category").takeIf { it.isNotEmpty() }
            val paymentMethodLabel = getCell("paymentMethod").takeIf { it.isNotEmpty() }

            var resolvedType = "expense"
            var resolvedAmountCents: Long? = null
            var rowError: String? = null

            val debitRaw = getCell("debit")
            val creditRaw = getCell("credit")
            val amountRaw = getCell("amount")

            val explicitType = when {
                rawType in setOf("income", "credit", "cr", "deposit", "inflow") -> "income"
                rawType in setOf("expense", "debit", "dr", "withdrawal", "outflow", "charge") -> "expense"
                else -> null
            }

            if (columnMap.containsKey("amount") && amountRaw.isNotEmpty()) {
                val amtCents = parseStatementAmountCents(amountRaw)
                if (amtCents != null && abs(amtCents) > 0L) {
                    resolvedAmountCents = abs(amtCents)
                    resolvedType = when {
                        explicitType != null -> explicitType
                        amtCents < 0L -> "expense"
                        else -> "expense"
                    }
                }
            } else if (columnMap.containsKey("debit") || columnMap.containsKey("credit")) {
                val debitCents = parseStatementAmountCents(debitRaw)
                val creditCents = parseStatementAmountCents(creditRaw)
                val hasDebit = debitCents != null && abs(debitCents) > 0L
                val hasCredit = creditCents != null && abs(creditCents) > 0L
                when {
                    hasDebit && hasCredit -> {
                        rowError = "Row contains both debit and credit amounts."
                    }
                    hasDebit -> {
                        resolvedType = explicitType ?: "expense"
                        resolvedAmountCents = abs(debitCents!!)
                    }
                    hasCredit -> {
                        resolvedType = explicitType ?: "income"
                        resolvedAmountCents = abs(creditCents!!)
                    }
                }
            }

            if (rowError == null) {
                if (parsedDate == null) {
                    rowError = "Invalid date: \"$rawDate\""
                } else if (resolvedAmountCents == null || resolvedAmountCents <= 0L) {
                    rowError = "Invalid or zero amount."
                }
            } else if (parsedDate == null) {
                rowError = "Invalid date: \"$rawDate\"; $rowError"
            }

            if (rowError != null) {
                errors.add("Row ${idx + 1}: $rowError")
            }

            val safeCents = resolvedAmountCents ?: 0L
            rows.add(
                ParsedStatementRow(
                    rowIndex = idx + 1,
                    date = parsedDate ?: rawDate,
                    description = description,
                    amount = fromCents(safeCents),
                    amountCents = safeCents,
                    type = resolvedType,
                    categoryName = categoryName,
                    paymentMethodLabel = paymentMethodLabel,
                    raw = rawMap,
                    error = rowError,
                    selected = rowError == null
                )
            )
        }

        return StatementCsvParseResult(
            headers = headers,
            columnMap = columnMap,
            rows = rows,
            errors = errors
        )
    }

    /**
     * Flags duplicate statement rows by matching `(date, amountCents, normalizedDescription)`.
     */
    fun detectStatementDuplicates(
        parsedRows: List<ParsedStatementRow>,
        existingExpenses: List<Expense> = emptyList(),
        existingIncome: List<Income> = emptyList()
    ): List<ParsedStatementRow> {
        val expenseKeys = mutableMapOf<String, String>()
        for (exp in existingExpenses) {
            val date = exp.expenseDate.take(10)
            val key = "$date|${toCents(exp.amount)}|${normalizeStatementDescription(exp.description)}"
            expenseKeys.putIfAbsent(key, exp.id)
        }

        val incomeKeys = mutableMapOf<String, String>()
        for (inc in existingIncome) {
            val date = inc.incomeDate.take(10)
            val key = "$date|${toCents(inc.amount)}|${normalizeStatementDescription(inc.description)}"
            incomeKeys.putIfAbsent(key, inc.id)
        }

        return parsedRows.map { row ->
            val key = "${row.date.take(10)}|${row.amountCents}|${normalizeStatementDescription(row.description)}"
            val matchedId = if (row.type == "income") {
                incomeKeys[key]
            } else {
                expenseKeys[key]
            }
            val isDuplicate = matchedId != null
            row.copy(
                isDuplicate = isDuplicate,
                matchedId = matchedId,
                selected = !isDuplicate && row.error == null
            )
        }
    }
}
