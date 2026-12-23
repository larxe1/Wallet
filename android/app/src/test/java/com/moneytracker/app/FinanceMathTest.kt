package com.moneytracker.app

import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategorySummaryRef
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.GlobalSearchFilters
import com.moneytracker.app.data.model.GroupSplitMode
import com.moneytracker.app.data.model.GroupSplitParticipantInput
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.PaceDeltaTone
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.data.model.TrendPoint
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.model.WidgetSnapshot
import com.moneytracker.app.data.model.WidgetWalletBalance
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.remote.SupabaseException
import com.moneytracker.app.domain.FinanceMath
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class FinanceMathTest {

    @Test
    fun formatPhpCurrency_standardCompactAndMasked() {
        assertEquals("••••••", FinanceMath.formatPhpCurrency(12345.67, masked = true))
        assertEquals("••••••", FinanceMath.formatPhpCurrency(12345.67, compact = true, masked = true))

        assertEquals("₱0.00", FinanceMath.formatPhpCurrency(0.0))
        assertEquals("₱1,234.56", FinanceMath.formatPhpCurrency(1234.56))
        assertEquals("-₱500.50", FinanceMath.formatPhpCurrency(-500.5))

        assertEquals("₱1.2K", FinanceMath.formatPhpCurrency(1200.0, compact = true))
        assertEquals("₱1.2M", FinanceMath.formatPhpCurrency(1_200_000.0, compact = true))
        assertEquals("-₱2.5K", FinanceMath.formatPhpCurrency(-2500.0, compact = true))
        assertEquals("₱500", FinanceMath.formatPhpCurrency(500.0, compact = true))
    }

    @Test
    fun evaluateCalcExpression_precedenceParenthesesPercentAndErrors() {
        assertEquals(14.0, FinanceMath.evaluateCalcExpression("2 + 3 * 4")!!, 1e-6)
        assertEquals(20.0, FinanceMath.evaluateCalcExpression("(2 + 3) * 4")!!, 1e-6)
        assertEquals(15.0, FinanceMath.evaluateCalcExpression("30 ÷ 2")!!, 1e-6)
        assertEquals(12.5, FinanceMath.evaluateCalcExpression("2.5 × 5")!!, 1e-6)
        assertEquals(-5.0, FinanceMath.evaluateCalcExpression("-(2 + 3)")!!, 1e-6)
        assertEquals(0.5, FinanceMath.evaluateCalcExpression("50%")!!, 1e-6)
        assertEquals(20.0, FinanceMath.evaluateCalcExpression("200 * 10%")!!, 1e-6)
        assertEquals(220.0, FinanceMath.evaluateCalcExpression("200 + 10%")!!, 1e-6)
        assertEquals(85.0, FinanceMath.evaluateCalcExpression("100 - 15%")!!, 1e-6)

        assertNull(FinanceMath.evaluateCalcExpression(""))
        assertNull(FinanceMath.evaluateCalcExpression("   "))
        assertNull(FinanceMath.evaluateCalcExpression("10 / 0"))
        assertNull(FinanceMath.evaluateCalcExpression("(2 + 3"))
        assertNull(FinanceMath.evaluateCalcExpression("2 + * 3"))
        assertNull(FinanceMath.evaluateCalcExpression("abc"))
    }

    @Test
    fun buildInstallmentBatch_splitsAcrossMonthsWithExactLabels() {
        val base = ExpenseInsert(
            userId = "u1",
            walletId = "w1",
            categoryId = "c1",
            paymentMethodId = "pm1",
            amount = 1500.0,
            description = "Laptop",
            expenseDate = "2026-08-31"
        )

        val single = FinanceMath.buildInstallmentBatch(base, 1)
        assertEquals(1, single.size)
        assertEquals("Laptop", single[0].description)

        val batch = FinanceMath.buildInstallmentBatch(base, 3)
        assertEquals(3, batch.size)
        assertEquals("Laptop (Installment 1/3)", batch[0].description)
        assertEquals("2026-08-31", batch[0].expenseDate)
        assertEquals("Laptop (Installment 2/3)", batch[1].description)
        assertEquals("2026-09-30", batch[1].expenseDate)
        assertEquals("Laptop (Installment 3/3)", batch[2].description)
        assertEquals("2026-10-31", batch[2].expenseDate)

        val blankBatch = FinanceMath.buildInstallmentBatch(base.copy(description = "  "), 2)
        assertEquals("Expense (Installment 1/2)", blankBatch[0].description)
        assertEquals("Expense (Installment 2/2)", blankBatch[1].description)
    }

    @Test
    fun dashboardAggregation_usesPrimaryWalletSortedByOrderAndComputesPeriodAndCumulative() {
        val wallets = listOf(
            Wallet(id = "w-secondary", name = "Secondary", color = "#F06478", sortOrder = 2),
            Wallet(id = "w-main", name = "Main", color = "#28C991", sortOrder = 1)
        )

        val expenses = listOf(
            Expense(
                id = "e1",
                walletId = "w-secondary",
                categoryId = "c1",
                amount = 9999.0,
                expenseDate = "2027-01-10",
                categories = CategorySummaryRef("Rent", "home")
            ),
            Expense(
                id = "e2",
                walletId = "w-main",
                categoryId = "c1",
                amount = 1000.0,
                expenseDate = "2027-01-05",
                categories = CategorySummaryRef("Rent", "home")
            ),
            Expense(
                id = "e3",
                walletId = "w-main",
                categoryId = "c2",
                amount = 500.0,
                expenseDate = "2027-01-12",
                categories = CategorySummaryRef("Grocery", "grocery")
            ),
            Expense(
                id = "e4",
                walletId = "w-main",
                categoryId = "c1",
                amount = 600.0,
                expenseDate = "2026-12-15",
                categories = CategorySummaryRef("Rent", "home")
            )
        )

        val income = listOf(
            Income(id = "i1", walletId = "w-secondary", amount = 50000.0, incomeDate = "2027-01-01"),
            Income(id = "i2", walletId = "w-main", amount = 10000.0, incomeDate = "2027-01-01"),
            Income(id = "i3", walletId = "w-main", amount = 2000.0, incomeDate = "2026-12-02")
        )

        assertEquals("w-main", FinanceMath.primaryWallet(wallets)?.id)

        val summary = FinanceMath.computeDashboardByWallet(
            wallets = wallets,
            allExpenses = expenses,
            allIncome = income,
            year = 2027,
            month = 1,
            timeframe = DashboardTimeframe.MONTHLY
        )

        // Cumulative Cash on Hand metrics preserved
        assertEquals(1, summary.walletsData.size)
        assertEquals("w-main", summary.walletsData.first().wallet.id)
        assertEquals(12000.0, summary.totalIncome, 1e-6)
        assertEquals(2100.0, summary.totalExpenses, 1e-6)
        assertEquals(9900.0, summary.netBalance, 1e-6)

        // Period-scoped metrics for Jan 2027
        assertEquals(10000.0, summary.periodIncome, 1e-6)
        assertEquals(1500.0, summary.periodExpenses, 1e-6)
        assertEquals(8500.0, summary.periodNet, 1e-6)
        assertEquals(10000.0, summary.walletsData.first().periodIncome, 1e-6)
        assertEquals(1500.0, summary.walletsData.first().periodExpenses, 1e-6)

        // Annual mode period metrics for 2027
        val annualSummary = FinanceMath.computeDashboardByWallet(
            wallets = wallets,
            allExpenses = expenses,
            allIncome = income,
            year = 2027,
            month = 1,
            timeframe = DashboardTimeframe.ANNUAL
        )
        assertEquals(12000.0, annualSummary.totalIncome, 1e-6)
        assertEquals(10000.0, annualSummary.periodIncome, 1e-6)
        assertEquals(1500.0, annualSummary.periodExpenses, 1e-6)

        // 6-month trend ending Jan 2027
        assertEquals(6, summary.trendData.size)
        assertEquals("Dec", summary.trendData[4].label)
        assertEquals(600.0, summary.trendData[4].total, 1e-6)
        assertEquals("Jan", summary.trendData[5].label)
        assertEquals(1500.0, summary.trendData[5].total, 1e-6)

        // Pace delta: (1500 - 600) / 600 = +150%
        val pace = FinanceMath.computePaceDelta(summary.trendData)
        assertEquals("+150%", pace.deltaText)
        assertEquals(PaceDeltaTone.UP, pace.deltaTone)
    }

    @Test
    fun projectRecurringForMonth_handlesMonthlyClampingAndIntervals() {
        val rules = listOf(
            RecurringTransaction(
                id = "r-monthly",
                type = "expense",
                amount = 12000.0,
                description = "Rent",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 31,
                isActive = true
            ),
            RecurringTransaction(
                id = "r-interval",
                type = "income",
                amount = 15000.0,
                description = "Biweekly Salary",
                walletId = "w1",
                frequencyType = "interval",
                startDate = "2026-08-01",
                intervalDays = 14,
                isActive = true
            ),
            RecurringTransaction(
                id = "r-paused",
                type = "expense",
                amount = 500.0,
                description = "Paused Gym",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 5,
                isActive = false
            )
        )

        val (projExp, projInc) = FinanceMath.projectRecurringForMonth(rules, year = 2026, month = 9)
        assertEquals(1, projExp.size)
        assertEquals("2026-09-30", projExp[0].expenseDate)
        assertTrue(projExp[0].isProjected)

        assertEquals(2, projInc.size)
        assertEquals("2026-09-12", projInc[0].incomeDate)
        assertEquals("2026-09-26", projInc[1].incomeDate)
        assertTrue(projInc[0].isProjected)
    }

    @Test
    fun calendarProjection_leapYearEndOfMonthSemiAnnualAnnualFlexibleAndSuppression() {
        val day31 = RecurringTransaction(
            id = "r-31",
            type = "expense",
            amount = 10000.0,
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 31
        )
        val eom = RecurringTransaction(
            id = "r-eom",
            type = "income",
            amount = 25000.0,
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            endOfMonth = true
        )
        val semiAnnual = RecurringTransaction(
            id = "r-semi",
            type = "expense",
            amount = 6000.0,
            walletId = "w1",
            frequencyType = "semi_annual",
            startDate = "2026-08-31",
            dayOfMonth = 31
        )
        val annualLeap = RecurringTransaction(
            id = "r-annual",
            type = "expense",
            amount = 12000.0,
            walletId = "w1",
            frequencyType = "annual",
            startDate = "2028-02-29"
        )
        val flexible = RecurringTransaction(
            id = "r-flex",
            type = "expense",
            amount = 1500.0,
            description = "Water",
            walletId = "w1",
            frequencyType = "flexible_monthly"
        )

        // Non-leap Feb 2027 vs leap Feb 2028
        assertEquals(listOf(LocalDate.of(2027, 2, 28)), FinanceMath.getRecurringOccurrencesInMonth(day31, 2027, 2))
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), FinanceMath.getRecurringOccurrencesInMonth(day31, 2028, 2))
        assertEquals(listOf(LocalDate.of(2027, 2, 28)), FinanceMath.getRecurringOccurrencesInMonth(eom, 2027, 2))
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), FinanceMath.getRecurringOccurrencesInMonth(eom, 2028, 2))
        assertEquals(listOf(LocalDate.of(2027, 4, 30)), FinanceMath.getRecurringOccurrencesInMonth(eom, 2027, 4))

        // Semi-annual & annual
        assertEquals(listOf(LocalDate.of(2027, 2, 28)), FinanceMath.getRecurringOccurrencesInMonth(semiAnnual, 2027, 2))
        assertEquals(emptyList<LocalDate>(), FinanceMath.getRecurringOccurrencesInMonth(semiAnnual, 2027, 3))
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), FinanceMath.getRecurringOccurrencesInMonth(semiAnnual, 2028, 2))
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), FinanceMath.getRecurringOccurrencesInMonth(annualLeap, 2028, 2))
        assertEquals(listOf(LocalDate.of(2029, 2, 28)), FinanceMath.getRecurringOccurrencesInMonth(annualLeap, 2029, 2))
        assertEquals(listOf(LocalDate.of(2032, 2, 29)), FinanceMath.getRecurringOccurrencesInMonth(annualLeap, 2032, 2))

        // Double-count suppression + flexible strip
        val postedExp = listOf(
            Expense(id = "e-31", walletId = "w1", amount = 10000.0, expenseDate = "2028-02-29", recurringId = "r-31"),
            Expense(id = "e-flex", walletId = "w1", amount = 1400.0, expenseDate = "2028-02-10", recurringId = "r-flex")
        )
        val postedInc = listOf(
            Income(id = "i-eom", walletId = "w1", amount = 25000.0, incomeDate = "2028-02-29", recurringId = "r-eom")
        )

        val projection = FinanceMath.projectCalendarMonth(
            recurring = listOf(day31, eom, semiAnnual, annualLeap, flexible),
            year = 2028,
            month = 2,
            postedExpenses = postedExp,
            postedIncome = postedInc
        )
        // day31 & eom suppressed; semiAnnual & annualLeap still projected; flexible in flexibleItems (settled)
        assertEquals(2, projection.projectedExpenses.size)
        assertEquals(0, projection.projectedIncome.size)
        assertEquals(1, projection.flexibleItems.size)
        assertTrue(projection.flexibleItems[0].isSettledThisMonth)
        assertEquals(1400.0, projection.flexibleItems[0].postedThisMonth, 1e-6)
    }

    @Test
    fun computeBudgetPlan_essentialVsNonEssentialSinkingFundsEmergencyAndPacing() {
        val recurring = listOf(
            RecurringTransaction(
                id = "r-inc",
                type = "income",
                amount = 50000.0,
                description = "Salary",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 25
            ),
            RecurringTransaction(
                id = "r-rent",
                type = "expense",
                amount = 12000.0,
                description = "Rent",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 5,
                expenseClass = "essential"
            ),
            RecurringTransaction(
                id = "r-netflix",
                type = "expense",
                amount = 550.0,
                description = "Netflix",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 15,
                expenseClass = "non_essential"
            )
        )

        val expenses = listOf(
            Expense(
                id = "e-rent",
                walletId = "w1",
                amount = 12000.0,
                expenseDate = "2027-01-05",
                recurringId = "r-rent",
                expenseClass = "essential"
            ),
            Expense(
                id = "e-groc",
                walletId = "w1",
                amount = 3000.0,
                expenseDate = "2027-01-08",
                expenseClass = null, // inferred essential from category
                categories = CategorySummaryRef("Grocery", "grocery")
            ),
            Expense(
                id = "e-dine",
                walletId = "w1",
                amount = 1450.0,
                expenseDate = "2027-01-10",
                expenseClass = "non_essential",
                categories = CategorySummaryRef("Restaurant", "restaurant")
            )
        )

        val sinkingFunds = listOf(
            SinkingFund(
                id = "sf1",
                name = "Car Reg",
                targetAmount = 12000.0,
                savedAmount = 3000.0,
                targetDate = "2027-03-20"
            ),
            SinkingFund(
                id = "sf2",
                name = "Travel",
                targetAmount = 20000.0,
                savedAmount = 0.0,
                targetDate = "2027-12-01",
                monthlyOverride = 2000.0
            ),
            SinkingFund(
                id = "sf3",
                name = "Inactive",
                targetAmount = 5000.0,
                savedAmount = 0.0,
                targetDate = "2027-02-01",
                isActive = false
            )
        )

        assertEquals(3, FinanceMath.monthsInclusive(YearMonth.of(2027, 1), YearMonth.of(2027, 3)))

        val planPct = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = expenses,
            monthIncome = emptyList(),
            recurring = recurring,
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 3000.0),
            sinkingFunds = sinkingFunds,
            today = LocalDate.of(2027, 1, 12)
        )

        assertEquals(50000.0, planPct.plannedIncome, 1e-6)
        assertEquals(12000.0, planPct.committedEssentials, 1e-6)
        assertEquals(5000.0, planPct.sinkingFundMonthly, 1e-6)
        assertEquals(3000.0, planPct.groceryBudget, 1e-6)
        assertEquals(3000.0, planPct.grocerySpent, 1e-6)
        assertEquals(0.0, planPct.groceryRemaining, 1e-6)
        assertEquals(0.0, planPct.groceryOverage, 1e-6)
        assertEquals(30000.0, planPct.moneyLeftToAllocate, 1e-6)
        assertEquals(6000.0, planPct.emergencyAllocation, 1e-6)
        assertEquals(24000.0, planPct.wantsAllowance, 1e-6)
        assertEquals(550.0, planPct.nonEssentialRecurringCommitted, 1e-6)
        assertEquals(1450.0, planPct.postedNonEssentialExpenses, 1e-6)
        assertEquals(22000.0, planPct.wantsLeftMonth, 1e-6)
        assertEquals(20, planPct.remainingDaysInMonth)
        assertEquals(1100.0, planPct.wantsPerDay, 1e-6)
        assertEquals(22000.0 / (20.0 / 7.0), planPct.wantsPerWeek, 1e-6)

        // Fixed emergency mode + future month full-month pacing
        val planFixed = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 2,
            monthExpenses = emptyList(),
            monthIncome = emptyList(),
            recurring = recurring,
            budgetSettings = BudgetSettings(emergencyMode = "fixed", emergencyValue = 8000.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 12)
        )
        assertEquals(8000.0, planFixed.emergencyAllocation, 1e-6)
        assertEquals(30000.0, planFixed.wantsAllowance, 1e-6)
        assertEquals(29450.0, planFixed.wantsLeftMonth, 1e-6)
        assertEquals(28, planFixed.remainingDaysInMonth)
        assertEquals(29450.0 / 28.0, planFixed.wantsPerDay, 1e-6)
        assertEquals(29450.0 / 4.0, planFixed.wantsPerWeek, 1e-6)
    }

    @Test
    fun computeBudgetPlan_variableBillOpenSettledSpilloverAndOverage() {
        val meralco = RecurringTransaction(
            id = "r-meralco",
            type = "expense",
            amount = 5000.0,
            description = "Meralco",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 20,
            expenseClass = "essential",
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )
        val income = listOf(Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget"))
        val settings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 0.0)

        // 1. Open under cap: actual 3800, cap 5000 -> reserves 5000, no spillover yet
        val openPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(id = "e1", walletId = "w1", amount = 3800.0, expenseDate = "2027-01-15", variableBillId = "r-meralco", expenseClass = "essential")
            ),
            monthIncome = income,
            recurring = listOf(meralco),
            budgetSettings = settings,
            today = LocalDate.of(2027, 1, 20)
        )
        assertEquals(5000.0, openPlan.committedEssentials, 1e-6)
        assertEquals(3000.0, openPlan.emergencyAllocation, 1e-6)
        assertEquals(12000.0, openPlan.wantsAllowance, 1e-6)

        // 2. Settled under cap: leftover 1200 splits 50/50 (+600 Wants, +600 EF)
        val settledPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(id = "e1", walletId = "w1", amount = 3800.0, expenseDate = "2027-01-15", variableBillId = "r-meralco", expenseClass = "essential")
            ),
            monthIncome = income,
            recurring = listOf(meralco),
            budgetSettings = settings,
            variableBillMonths = listOf(VariableBillMonth(recurringId = "r-meralco", year = 2027, month = 1, isSettled = true)),
            today = LocalDate.of(2027, 1, 20)
        )
        assertEquals(3800.0, settledPlan.committedEssentials, 1e-6)
        assertEquals(600.0, settledPlan.totalSpilloverToWants, 1e-6)
        assertEquals(600.0, settledPlan.totalSpilloverToEmergency, 1e-6)
        assertEquals(3600.0, settledPlan.emergencyAllocation, 1e-6)
        assertEquals(12600.0, settledPlan.wantsAllowance, 1e-6)
        assertEquals(
            20000.0,
            settledPlan.committedEssentials + settledPlan.emergencyAllocation + settledPlan.wantsAllowance,
            1e-6
        )

        // 3. Overage while OPEN: actual 6200, cap 5000 -> overage 1200 cuts Wants immediately
        val overagePlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(id = "e1", walletId = "w1", amount = 6200.0, expenseDate = "2027-01-15", variableBillId = "r-meralco", expenseClass = "essential")
            ),
            monthIncome = income,
            recurring = listOf(meralco),
            budgetSettings = settings,
            today = LocalDate.of(2027, 1, 20)
        )
        assertEquals(5000.0, overagePlan.committedEssentials, 1e-6)
        assertEquals(1200.0, overagePlan.totalVariableBillOverages, 1e-6)
        assertEquals(3000.0, overagePlan.emergencyAllocation, 1e-6)
        assertEquals(10800.0, overagePlan.wantsAllowance, 1e-6)

        // 4. Non-essential variable bill settled under cap preserves exact zero-based conservation
        val gamingCap = RecurringTransaction(
            id = "r-gaming",
            type = "expense",
            amount = 5000.0,
            description = "Gaming Cap",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 20,
            expenseClass = "non_essential",
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )
        val nonEssSettled = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(id = "e-g1", walletId = "w1", amount = 3000.0, expenseDate = "2027-01-15", variableBillId = "r-gaming", expenseClass = "non_essential")
            ),
            monthIncome = listOf(Income(id = "i-g", walletId = "w1", amount = 50000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")),
            recurring = listOf(gamingCap),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 0.0),
            variableBillMonths = listOf(VariableBillMonth(recurringId = "r-gaming", year = 2027, month = 1, isSettled = true)),
            today = LocalDate.of(2027, 1, 20)
        )
        assertEquals(11000.0, nonEssSettled.emergencyAllocation, 1e-6)
        assertEquals(39000.0, nonEssSettled.wantsAllowance, 1e-6)
        assertEquals(3000.0, nonEssSettled.wantsCommittedAndSpent, 1e-6)
        assertEquals(36000.0, nonEssSettled.wantsLeftMonth, 1e-6)
        assertEquals(
            50000.0,
            nonEssSettled.emergencyAllocation + nonEssSettled.wantsCommittedAndSpent + nonEssSettled.wantsLeftMonth,
            1e-6
        )

        // Empty wallet dashboard summary uses "Cash on Hand" fallback
        val emptyDash = FinanceMath.computeDashboardByWallet(
            wallets = emptyList(),
            allExpenses = emptyList(),
            allIncome = emptyList(),
            year = 2027,
            month = 1
        )
        assertEquals("Cash on Hand", emptyDash.activeWalletName)
    }

    @Test
    fun computeNextRecurringDate_monthlyAndIntervalWithLastPostedToday() {
        val today = LocalDate.of(2026, 9, 15)

        val monthlySameDayUnposted = RecurringTransaction(
            id = "r1",
            type = "expense",
            amount = 500.0,
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            lastPostedDate = "2026-08-15"
        )
        assertEquals(LocalDate.of(2026, 9, 15), FinanceMath.computeNextRecurringDate(monthlySameDayUnposted, today))

        val monthlySameDayPosted = monthlySameDayUnposted.copy(lastPostedDate = "2026-09-15")
        assertEquals(LocalDate.of(2026, 10, 15), FinanceMath.computeNextRecurringDate(monthlySameDayPosted, today))

        val intervalRule = RecurringTransaction(
            id = "r2",
            type = "income",
            amount = 5000.0,
            walletId = "w1",
            frequencyType = "interval",
            startDate = "2026-09-01",
            intervalDays = 7,
            lastPostedDate = "2026-09-15"
        )
        assertEquals(LocalDate.of(2026, 9, 22), FinanceMath.computeNextRecurringDate(intervalRule, today))
    }

    @Test
    fun paymentMethodLabelFormatting_matchesWebParity() {
        assertEquals(
            "Credit • BPI Visa 4242",
            FinanceMath.formatPaymentMethodLabel("credit", "4242", bank = "BPI", network = "Visa")
        )
        assertEquals(
            "Credit • Mastercard 1234",
            FinanceMath.formatPaymentMethodLabel("credit", "1234", bank = "", network = "Mastercard")
        )
        assertEquals(
            "Debit (UnionBank)",
            FinanceMath.formatPaymentMethodLabel("debit", "UnionBank")
        )
        assertEquals(
            "GCash",
            FinanceMath.formatPaymentMethodLabel("cash", "GCash")
        )
    }

    @Test
    fun monthFloorAndDefaultCategories_matchSpec() {
        assertTrue(FinanceMath.isBeforeMonthFloor(2026, 11))
        assertFalse(FinanceMath.isBeforeMonthFloor(2026, 12))
        assertEquals(2026 to 12, FinanceMath.clampToMonthFloor(2025, 12))
        assertEquals(2026 to 12, FinanceMath.clampToMonthFloor(2026, 10))
        assertEquals(2027 to 1, FinanceMath.clampToMonthFloor(2027, 1))
        assertEquals(12, FinanceMath.DEFAULT_CATEGORIES.size)
        assertEquals("Rent", FinanceMath.DEFAULT_CATEGORIES.first().name)
        assertEquals("home", FinanceMath.DEFAULT_CATEGORIES.first().icon)
        assertEquals("Clothing", FinanceMath.DEFAULT_CATEGORIES.last().name)
        assertEquals("clothing", FinanceMath.DEFAULT_CATEGORIES.last().icon)
        assertTrue(FinanceMath.DEFAULT_CATEGORIES.all { seed -> seed.icon.all { it.code in 32..126 } })
        assertEquals('\u20B1', FinanceMath.formatPhpCurrency(10.0).first())
    }

    @Test
    fun widgetSnapshot_todaySpentJsonRoundtripAndDefaultUnmasked() {
        val defaultSnap = WidgetSnapshot()
        assertFalse(defaultSnap.isPrivacyMasked)
        assertEquals("All Wallets", defaultSnap.displayedWalletName)
        assertEquals(0.0, defaultSnap.todaySpent, 1e-6)
        assertNull(defaultSnap.wantsLeftToday)
        assertNull(defaultSnap.wantsLeftMonth)
        assertNull(defaultSnap.nextBillTitle)
        assertNull(defaultSnap.nextBillDueLabel)
        assertNull(defaultSnap.nextBillAmount)
        assertEquals(0, defaultSnap.pendingOfflineCount)
        assertEquals(0L, defaultSnap.lastSyncedEpochMs)

        val today = LocalDate.of(2027, 1, 15)
        val todaySpent = FinanceMath.computeTodaySpent(
            expenses = listOf(
                Expense(id = "e1", walletId = "w1", amount = 250.0, expenseDate = "2027-01-15"),
                Expense(id = "e2", walletId = "w1", amount = 150.0, expenseDate = "2027-01-15"),
                Expense(id = "e3", walletId = "w2", amount = 999.0, expenseDate = "2027-01-15"),
                Expense(id = "e4", walletId = "w1", amount = 500.0, expenseDate = "2027-01-14")
            ),
            visibleWalletIds = setOf("w1"),
            today = today
        )
        assertEquals(400.0, todaySpent, 1e-6)

        val snapshot = WidgetSnapshot(
            isAuthenticated = true,
            isPrivacyMasked = true,
            selectedWalletIndex = 1,
            wallets = listOf(
                WidgetWalletBalance("w1", "BPI", "#28C991", totalIncome = 25000.0, totalExpenses = 5000.0),
                WidgetWalletBalance("w2", "Cash", "#8E7CF8", totalIncome = 3000.0, totalExpenses = 1000.0)
            ),
            totalNetBalance = 22000.0,
            totalIncome = 28000.0,
            totalExpenses = 6000.0,
            thisMonthSpent = 4200.0,
            todaySpent = todaySpent,
            updatedAtEpochMs = 1760000000000L,
            userEmail = "user@example.com"
        )

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val encoded = json.encodeToString(snapshot)
        val decoded = json.decodeFromString<WidgetSnapshot>(encoded)

        assertEquals(snapshot, decoded)
        assertEquals(400.0, decoded.todaySpent, 1e-6)
        assertNotNull(decoded.activeWallet)
        assertEquals("BPI", decoded.displayedWalletName)
        assertEquals(20000.0, decoded.displayedBalance, 1e-6)
        assertEquals(3, decoded.cycleCount)
    }

    @Test
    fun schemaMissingDetection_identifiesUnmigratedErrors() {
        assertTrue(SupabaseClient.isSchemaMissingException(SupabaseException("Not found", 404)))
        assertTrue(SupabaseClient.isSchemaMissingException(SupabaseException("Missing table", 400, "PGRST205")))
        assertTrue(SupabaseClient.isSchemaMissingException(SupabaseException("relation does not exist", 400, "42P01")))
        assertFalse(SupabaseClient.isSchemaMissingException(SupabaseException("duplicate key value", 409, "23505")))
    }

    @Test
    fun computePaceDelta_handlesDownSteadyAndActive() {
        val down = FinanceMath.computePaceDelta(listOf(TrendPoint("Aug", 1000.0), TrendPoint("Sep", 750.0)))
        assertEquals("-25%", down.deltaText)
        assertEquals(PaceDeltaTone.DOWN, down.deltaTone)

        val active = FinanceMath.computePaceDelta(listOf(TrendPoint("Aug", 0.0), TrendPoint("Sep", 400.0)))
        assertEquals("Active", active.deltaText)
        assertEquals(PaceDeltaTone.UP, active.deltaTone)

        val steady = FinanceMath.computePaceDelta(listOf(TrendPoint("Aug", 0.0), TrendPoint("Sep", 0.0)))
        assertEquals("Steady", steady.deltaText)
        assertEquals(PaceDeltaTone.NEUTRAL, steady.deltaTone)
    }

    @Test
    fun computeBudgetPlan_incomeAllocationRoutingAndBreakdowns() {
        val prevNovEmergency = Income(
            id = "inc-ef-prev",
            walletId = "w1",
            amount = 2000.0,
            description = "Bonus Reserve",
            incomeDate = "2026-12-15",
            budgetAllocation = "emergency"
        )
        val prevNovSinking = Income(
            id = "inc-sf-prev",
            walletId = "w1",
            amount = 1500.0,
            description = "Insurance Topup",
            incomeDate = "2026-12-20",
            budgetAllocation = "sinking",
            sinkingFundId = "sf-ins"
        )
        val janIncome = listOf(
            Income(
                id = "inc-cash",
                walletId = "w1",
                amount = 16725.0,
                description = "Current Money",
                incomeDate = "2027-01-01"
            ),
            Income(
                id = "inc-mom",
                walletId = "w1",
                amount = 60000.0,
                description = "Monthly Allowance",
                incomeDate = "2027-01-02",
                recurringId = "rec-allow"
            ),
            Income(
                id = "inc-wants",
                walletId = "w1",
                amount = 3000.0,
                description = "Gift",
                incomeDate = "2027-01-05",
                budgetAllocation = "wants"
            ),
            Income(
                id = "inc-ef-jan",
                walletId = "w1",
                amount = 1000.0,
                description = "Refund Reserve",
                incomeDate = "2027-01-08",
                budgetAllocation = "emergency"
            ),
            Income(
                id = "inc-sf-jan",
                walletId = "w1",
                amount = 500.0,
                description = "Bonus to Insurance",
                incomeDate = "2027-01-09",
                budgetAllocation = "sinking",
                sinkingFundId = "sf-ins"
            )
        )
        val recurring = listOf(
            RecurringTransaction(
                id = "rec-allow",
                type = "income",
                amount = 60000.0,
                description = "Monthly Allowance",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 2
            ),
            RecurringTransaction(
                id = "rec-rent",
                type = "expense",
                amount = 10000.0,
                description = "Rent",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 5,
                expenseClass = "essential"
            )
        )
        val sinkingFunds = listOf(
            SinkingFund(
                id = "sf-ins",
                name = "Insurance",
                targetAmount = 12000.0,
                savedAmount = 2000.0,
                targetDate = "2027-02-01"
            )
        )
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 5000.0,
            groceryBudget = 0.0
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(id = "e-1", walletId = "w1", amount = 1000.0, description = "Medicine", expenseDate = "2027-01-10", expenseClass = "essential")
            ),
            monthIncome = janIncome,
            recurring = recurring,
            budgetSettings = settings,
            sinkingFunds = sinkingFunds,
            today = LocalDate.of(2027, 1, 10),
            allIncome = listOf(prevNovEmergency, prevNovSinking) + janIncome
        )

        assertEquals(60000.0, plan.plannedIncome, 1e-6)
        assertEquals(16725.0, plan.otherCashTotal, 1e-6)
        assertEquals(1, plan.otherCashItems.size)
        assertEquals("Current Money", plan.otherCashItems.first().label)
        assertEquals(3000.0, plan.extraWantsIncome, 1e-6)
        assertEquals(3000.0, plan.allTimeDirectEmergencyIncome, 1e-6)
        assertEquals(8000.0, plan.effectiveEmergencyBalance, 1e-6)

        val insContrib = plan.sinkingFundContributions.first()
        assertEquals(2000.0, insContrib.directAdded, 1e-6)
        assertEquals(4000.0, insContrib.effectiveSaved, 1e-6)
        assertEquals(4000.0, insContrib.monthlySetAside, 1e-6)

        // One-time "essential" expense no longer counts in committedEssentials (moves to Wants)
        assertEquals(10000.0, plan.committedEssentials, 1e-6)
        assertEquals(1, plan.essentialBreakdown.size)
        assertEquals(1, plan.incomeBreakdown.size)
        assertEquals(46000.0, plan.moneyLeftToAllocate, 1e-6)
        assertEquals(9200.0, plan.emergencyAllocation, 1e-6)
        assertEquals(39800.0, plan.wantsAllowance, 1e-6)
        assertEquals(1000.0, plan.postedNonEssentialExpenses, 1e-6)
        assertEquals(38800.0, plan.wantsLeftMonth, 1e-6)
    }

    @Test
    fun computeBudgetPlan_exactCentavoReconciliation_noRoundingDrift() {
        val plan1 = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 31049.44, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 1)
        )
        assertEquals(6209.89, plan1.emergencyAllocation, 1e-9)
        assertEquals(24839.55, plan1.wantsAllowance, 1e-9)
        assertEquals(31049.44, plan1.emergencyAllocation + plan1.wantsAllowance, 1e-9)

        val plan2 = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i2", walletId = "w1", amount = 100.05, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 10.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 1)
        )
        assertEquals(10.01, plan2.emergencyAllocation, 1e-9)
        assertEquals(90.04, plan2.wantsAllowance, 1e-9)
        assertEquals(100.05, plan2.emergencyAllocation + plan2.wantsAllowance, 1e-9)

        val plan3 = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i3", walletId = "w1", amount = 10000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 0.0),
            sinkingFunds = listOf(
                SinkingFund(id = "sf-unround", name = "Reg", targetAmount = 1000.0, savedAmount = 0.0, targetDate = "2027-03-15")
            ),
            today = LocalDate.of(2027, 1, 1)
        )
        assertEquals(333.33, plan3.sinkingFundMonthly, 1e-9)
        assertEquals(9666.67, plan3.moneyLeftToAllocate, 1e-9)
        assertEquals(1933.33, plan3.emergencyAllocation, 1e-9)
        assertEquals(7733.34, plan3.wantsAllowance, 1e-9)
        assertEquals(
            10000.0,
            plan3.sinkingFundMonthly + plan3.emergencyAllocation + plan3.wantsAllowance,
            1e-9
        )
    }

    @Test
    fun computeBudgetPlan_postGroceryEmergencyAndGroceryOverageToWants() {
        val income = listOf(
            Income(id = "i1", walletId = "w1", amount = 50000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
        )
        val recurring = listOf(
            RecurringTransaction(
                id = "r-rent",
                type = "expense",
                amount = 10000.0,
                description = "Rent",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 5,
                expenseClass = "essential"
            )
        )
        val settings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 8000.0)

        val underPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(
                    id = "e-g1",
                    walletId = "w1",
                    amount = 3500.0,
                    expenseDate = "2027-01-04",
                    expenseClass = "non_essential",
                    categories = CategorySummaryRef("Grocery", "grocery")
                ),
                Expense(
                    id = "e-g2",
                    walletId = "w1",
                    amount = 2000.0,
                    expenseDate = "2027-01-12",
                    expenseClass = null,
                    categories = CategorySummaryRef("Groceries", "grocery")
                )
            ),
            monthIncome = income,
            recurring = recurring,
            budgetSettings = settings,
            today = LocalDate.of(2027, 1, 15)
        )
        assertEquals(10000.0, underPlan.committedEssentials, 1e-6)
        assertEquals(8000.0, underPlan.groceryBudget, 1e-6)
        assertEquals(5500.0, underPlan.grocerySpent, 1e-6)
        assertEquals(2500.0, underPlan.groceryRemaining, 1e-6)
        assertEquals(0.0, underPlan.groceryOverage, 1e-6)
        assertEquals(32000.0, underPlan.moneyLeftToAllocate, 1e-6)
        assertEquals(6400.0, underPlan.emergencyAllocation, 1e-6)
        assertEquals(25600.0, underPlan.wantsAllowance, 1e-6)
        assertEquals(0.0, underPlan.postedNonEssentialExpenses, 1e-6)
        assertEquals(25600.0, underPlan.wantsLeftMonth, 1e-6)

        val overPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(
                    id = "e-g-over",
                    walletId = "w1",
                    amount = 9500.0,
                    expenseDate = "2027-01-20",
                    categories = CategorySummaryRef("Grocery", "grocery")
                )
            ),
            monthIncome = income,
            recurring = recurring,
            budgetSettings = settings,
            today = LocalDate.of(2027, 1, 20)
        )
        assertEquals(9500.0, overPlan.grocerySpent, 1e-6)
        assertEquals(-1500.0, overPlan.groceryRemaining, 1e-6)
        assertEquals(1500.0, overPlan.groceryOverage, 1e-6)
        assertEquals(6400.0, overPlan.emergencyAllocation, 1e-6)
        assertEquals(24100.0, overPlan.wantsAllowance, 1e-6)
        assertTrue(overPlan.wantsAllowanceBreakdown.any { it.label == "Grocery Overage" && it.amount == -1500.0 })
    }

    @Test
    fun computeBudgetPlan_essentialCommitmentsOnlyInRecurring() {
        val oneTimeEssentialFlag = Expense(
            id = "e-1",
            walletId = "w1",
            amount = 1200.0,
            expenseDate = "2027-01-05",
            expenseClass = "essential",
            categories = CategorySummaryRef("Healthcare", "health")
        )
        val oneTimeHealthcareNull = Expense(
            id = "e-2",
            walletId = "w1",
            amount = 800.0,
            expenseDate = "2027-01-06",
            expenseClass = null,
            categories = CategorySummaryRef("Transportation", "transit")
        )
        val recurringPosted = Expense(
            id = "e-3",
            walletId = "w1",
            amount = 5000.0,
            expenseDate = "2027-01-07",
            isRecurring = true,
            recurringId = "r-hoa",
            expenseClass = "essential",
            categories = CategorySummaryRef("Bills", "bills")
        )

        assertFalse(FinanceMath.isEssentialExpense(oneTimeEssentialFlag, "Healthcare"))
        assertFalse(FinanceMath.isEssentialExpense(oneTimeHealthcareNull, "Transportation"))
        assertTrue(FinanceMath.isEssentialExpense(recurringPosted, "Bills"))

        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(oneTimeEssentialFlag, oneTimeHealthcareNull, recurringPosted),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(5000.0, plan.committedEssentials, 1e-6)
        assertEquals(5000.0, plan.postedEssentialExpenses, 1e-6)
        assertEquals(2000.0, plan.postedNonEssentialExpenses, 1e-6)
        assertEquals(15000.0, plan.wantsAllowance, 1e-6)
        assertEquals(13000.0, plan.wantsLeftMonth, 1e-6)
    }

    @Test
    fun computeCashOnHand_thisMonthAndAllTimeWithRecurringDeduplication() {
        val income = listOf(
            Income(id = "i-jan", walletId = "w1", amount = 10000.0, description = "Prev Cash", incomeDate = "2027-01-15", budgetAllocation = "exclude"),
            Income(id = "i-feb-sal", walletId = "w1", amount = 25000.0, description = "Salary", incomeDate = "2027-02-01", recurringId = "r-sal", budgetAllocation = "budget"),
            // Fallback signature match (no recurringId) for Freelance Retainer
            Income(id = "i-feb-ret", walletId = "w1", amount = 4000.0, description = "Retainer", incomeDate = "2027-02-05", budgetAllocation = "wants")
        )
        val expenses = listOf(
            Expense(id = "e-jan", walletId = "w1", amount = 4000.0, description = "Jan Spend", expenseDate = "2027-01-20"),
            Expense(id = "e-feb-elec", walletId = "w1", amount = 1500.0, description = "Meralco", expenseDate = "2027-02-10", variableBillId = "r-elec"),
            Expense(id = "e-feb-water-over", walletId = "w1", amount = 900.0, description = "Water", expenseDate = "2027-02-11", variableBillId = "r-water"),
            // Fallback signature match (no recurringId) for Netflix
            Expense(id = "e-feb-sub", walletId = "w1", amount = 500.0, description = "Netflix", expenseDate = "2027-02-12"),
            Expense(id = "e-feb-misc", walletId = "w1", amount = 2000.0, description = "Dinner", expenseDate = "2027-02-14")
        )
        val recurring = listOf(
            RecurringTransaction(id = "r-sal", type = "income", amount = 25000.0, description = "Salary", walletId = "w1", frequencyType = "monthly", dayOfMonth = 1),
            RecurringTransaction(id = "r-ret", type = "income", amount = 4000.0, description = "Retainer", walletId = "w1", frequencyType = "monthly", dayOfMonth = 5),
            RecurringTransaction(id = "r-side", type = "income", amount = 5000.0, description = "Side Gig", walletId = "w1", frequencyType = "monthly", dayOfMonth = 25),
            RecurringTransaction(id = "r-rent", type = "expense", amount = 10000.0, description = "Rent", walletId = "w1", frequencyType = "monthly", dayOfMonth = 28, expenseClass = "essential"),
            RecurringTransaction(id = "r-sub", type = "expense", amount = 500.0, description = "Netflix", walletId = "w1", frequencyType = "monthly", dayOfMonth = 12, expenseClass = "non_essential"),
            RecurringTransaction(id = "r-elec", type = "expense", amount = 4000.0, description = "Meralco", walletId = "w1", frequencyType = "monthly", dayOfMonth = 20, isVariableBill = true),
            RecurringTransaction(id = "r-water", type = "expense", amount = 600.0, description = "Water", walletId = "w1", frequencyType = "monthly", dayOfMonth = 20, isVariableBill = true),
            RecurringTransaction(id = "r-flex", type = "expense", amount = 1200.0, description = "Internet", walletId = "w1", frequencyType = "flexible_monthly", expenseClass = "essential")
        )

        val summary = FinanceMath.computeCashOnHand(
            income = income,
            expenses = expenses,
            recurringTransactions = recurring,
            selectedYear = 2027,
            selectedMonth = 2,
            nowYear = 2027,
            nowMonth = 2
        )

        // This Month (Feb): postedIn=29000, unpostedIn=5000 (r-side) -> inflow=34000
        // postedOut=4900, unpostedOut=10000 (r-rent) + 2500 (r-elec remainder) + 0 (r-water overpaid) + 1200 (r-flex) = 13700 -> outflow=18600
        assertEquals(29000.0, summary.thisMonth.postedInflow, 1e-6)
        assertEquals(5000.0, summary.thisMonth.unpostedRecurringInflow, 1e-6)
        assertEquals(34000.0, summary.thisMonth.inflow, 1e-6)
        assertEquals(4900.0, summary.thisMonth.postedOutflow, 1e-6)
        assertEquals(13700.0, summary.thisMonth.unpostedRecurringOutflow, 1e-6)
        assertEquals(18600.0, summary.thisMonth.outflow, 1e-6)
        assertEquals(15400.0, summary.thisMonth.balance, 1e-6)
        assertTrue(summary.thisMonth.hasUnpostedRecurring)

        // All Time: postedIn=39000, unpostedNowIn=5000 -> inflow=44000
        // postedOut=8900, unpostedNowOut=13700 -> outflow=22600, balance=21400
        assertEquals(39000.0, summary.allTime.postedInflow, 1e-6)
        assertEquals(5000.0, summary.allTime.unpostedRecurringInflow, 1e-6)
        assertEquals(44000.0, summary.allTime.inflow, 1e-6)
        assertEquals(8900.0, summary.allTime.postedOutflow, 1e-6)
        assertEquals(13700.0, summary.allTime.unpostedRecurringOutflow, 1e-6)
        assertEquals(22600.0, summary.allTime.outflow, 1e-6)
        assertEquals(21400.0, summary.allTime.balance, 1e-6)
        assertTrue(summary.allTime.hasUnpostedRecurring)

        // Wallet scoping ignores secondary-wallet rows and rules
        val scopedSummary = FinanceMath.computeCashOnHand(
            income = income + Income(
                id = "i-w2",
                walletId = "w2",
                amount = 99999.0,
                description = "Other Wallet",
                incomeDate = "2027-02-15",
                budgetAllocation = "budget"
            ),
            expenses = expenses + Expense(
                id = "e-w2",
                walletId = "w2",
                amount = 8888.0,
                description = "Other Wallet Spend",
                expenseDate = "2027-02-15"
            ),
            recurringTransactions = recurring + RecurringTransaction(
                id = "r-w2",
                type = "expense",
                amount = 7777.0,
                description = "Other Wallet Bill",
                walletId = "w2",
                frequencyType = "monthly",
                dayOfMonth = 20
            ),
            selectedYear = 2027,
            selectedMonth = 2,
            nowYear = 2027,
            nowMonth = 2,
            visibleWalletIds = setOf("w1")
        )
        assertEquals(15400.0, scopedSummary.thisMonth.balance, 1e-6)
        assertEquals(21400.0, scopedSummary.allTime.balance, 1e-6)

        // Exact centavo fallback matching prevents 1-centavo IEEE-754 false positives
        val incRule = RecurringTransaction(id = "r-c1", type = "income", amount = 100.01, description = "Exact", walletId = "w1")
        val incOffByOneCent = Income(id = "i-c1", walletId = "w1", amount = 100.02, description = "Exact", incomeDate = "2027-02-01")
        assertFalse(FinanceMath.matchesRecurringIncomeRow(incOffByOneCent, incRule))

        val expRule = RecurringTransaction(id = "r-c2", type = "expense", amount = 100.01, description = "ExactExp", walletId = "w1")
        val expOffByOneCent = Expense(id = "e-c2", walletId = "w1", amount = 100.02, description = "ExactExp", expenseDate = "2027-02-01")
        assertFalse(FinanceMath.matchesRecurringExpenseRow(expOffByOneCent, expRule))
    }

    @Test
    fun computeBudgetPlan_skipsAnyVariableBillLinkedExpenseEvenIfRuleInactive() {
        val orphanVbExpense = Expense(
            id = "e-vb-orphan",
            walletId = "w1",
            amount = 1500.0,
            expenseDate = "2027-01-10",
            variableBillId = "r-paused-vb",
            expenseClass = "essential"
        )
        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(orphanVbExpense),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(0.0, plan.postedEssentialExpenses, 1e-6)
        assertEquals(0.0, plan.postedNonEssentialExpenses, 1e-6)
        assertEquals(20000.0, plan.wantsAllowance, 1e-6)
    }

    @Test
    fun computeBudgetPlan_windfallSplitsAndGroceryAndNextMonthCarryover_freezeBaseWaterfall() {
        val baseSalary = Income(
            id = "i-sal",
            walletId = "w1",
            amount = 60000.0,
            description = "Salary",
            incomeDate = "2026-12-01",
            budgetAllocation = "budget"
        )
        val mom5050 = Income(
            id = "i-mom",
            walletId = "w1",
            amount = 5000.0,
            description = "Mom Gift",
            incomeDate = "2026-12-10",
            budgetAllocation = "split",
            allocationSplits = IncomeAllocationSplits(wants = 2500.0, emergency = 2500.0)
        )
        val groceryBonus = Income(
            id = "i-groc",
            walletId = "w1",
            amount = 2000.0,
            description = "Grocery Bonus",
            incomeDate = "2026-12-12",
            budgetAllocation = "grocery"
        )
        val customSplit = Income(
            id = "i-custom",
            walletId = "w1",
            amount = 5000.0,
            description = "Freelance",
            incomeDate = "2026-12-15",
            budgetAllocation = "split",
            allocationSplits = IncomeAllocationSplits(
                wants = 1000.0,
                grocery = 0.0,
                emergency = 0.0,
                sinking = 1500.0,
                sinkingFundId = "sf-1",
                nextMonth = 1500.0
            )
        )
        val nextMonthDec = Income(
            id = "i-next",
            walletId = "w1",
            amount = 2500.0,
            description = "Year-End Bonus",
            incomeDate = "2026-12-20",
            budgetAllocation = "next_month"
        )

        val recurring = listOf(
            RecurringTransaction(
                id = "r-rent",
                type = "expense",
                amount = 10000.0,
                description = "Rent",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 5,
                expenseClass = "essential"
            )
        )
        val sinkingFunds = listOf(
            SinkingFund(
                id = "sf-1",
                name = "Laptop",
                targetAmount = 10000.0,
                savedAmount = 2000.0,
                targetDate = "2026-12-31",
                monthlyOverride = 2000.0
            )
        )
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 10000.0,
            groceryBudget = 8000.0
        )

        val decIncome = listOf(baseSalary, mom5050, groceryBonus, customSplit, nextMonthDec)
        val decExpenses = listOf(
            Expense(
                id = "e-groc",
                walletId = "w1",
                amount = 9500.0,
                expenseDate = "2026-12-18",
                categories = CategorySummaryRef("Grocery", "grocery")
            )
        )

        val decPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = decExpenses,
            monthIncome = decIncome,
            recurring = recurring,
            budgetSettings = settings,
            sinkingFunds = sinkingFunds,
            today = LocalDate.of(2026, 12, 22),
            allIncome = decIncome,
            allExpenses = decExpenses
        )

        // Base waterfall stays frozen at 60k salary - 10k rent - 2k sinking - 8k base grocery = 40k
        assertEquals(60000.0, decPlan.plannedIncome, 1e-6)
        assertEquals(40000.0, decPlan.moneyLeftToAllocate, 1e-6)
        assertEquals(8000.0, decPlan.baseEmergencyAllocation, 1e-6)

        // Grocery windfall raises effective cap (8k + 2k = 10k) -> 9500 spent leaves 500, 0 overage
        assertEquals(8000.0, decPlan.groceryBudget, 1e-6)
        assertEquals(2000.0, decPlan.extraGroceryIncome, 1e-6)
        assertEquals(10000.0, decPlan.effectiveGroceryBudget, 1e-6)
        assertEquals(500.0, decPlan.groceryRemaining, 1e-6)
        assertEquals(0.0, decPlan.groceryOverage, 1e-6)

        // Direct Wants (2500 + 1000 = 3500) added to base 32000 = 35500
        assertEquals(3500.0, decPlan.extraWantsIncome, 1e-6)
        assertEquals(35500.0, decPlan.wantsAllowance, 1e-6)

        // Direct EF (2500) raises effective EF balance (10k + 2500 = 12500)
        assertEquals(2500.0, decPlan.monthDirectEmergencyIncome, 1e-6)
        assertEquals(12500.0, decPlan.effectiveEmergencyBalance, 1e-6)

        // Sinking direct (1500) raises effectiveSaved (2000 + 1500 = 3500)
        assertEquals(1500.0, decPlan.monthDirectSinkingIncome, 1e-6)
        assertEquals(3500.0, decPlan.sinkingFundContributions.first().effectiveSaved, 1e-6)

        // Custom split unallocated remainder (5000 - 1000 - 1500 - 1500 = 1000) goes to otherCash with id
        assertEquals(1000.0, decPlan.otherCashTotal, 1e-6)
        assertEquals("i-custom", decPlan.otherCashItems.first().id)

        // Next month saved = 1500 (split) + 2500 (next_month) = 4000
        assertEquals(4000.0, decPlan.savedForNextMonth, 1e-6)
        assertEquals(13500.0, decPlan.extraAllocationsTotal, 1e-6)

        // In Jan 2027, 4000 carries over into plannedIncome
        val janPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i-jan-sal", walletId = "w1", amount = 60000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 0.0),
            today = LocalDate.of(2026, 12, 22),
            allIncome = decIncome
        )
        assertEquals(4000.0, janPlan.priorMonthCarryover, 1e-6)
        assertEquals(64000.0, janPlan.plannedIncome, 1e-6)
        assertTrue(janPlan.incomeBreakdown.any { it.kind == "carryover" && it.amount == 4000.0 })

        // Split normalization caps strictly in order if sum exceeds total
        val capped = FinanceMath.normalizeAllocationSplits(
            IncomeAllocationSplits(wants = 3000.0, grocery = 2500.0, emergency = 1000.0, sinking = 500.0, nextMonth = 500.0),
            totalAmount = 5000.0
        )
        assertEquals(3000.0, capped.wants, 1e-6)
        assertEquals(2000.0, capped.grocery, 1e-6)
        assertEquals(0.0, capped.emergency, 1e-6)
        assertEquals(0.0, capped.sinking, 1e-6)
        assertEquals(0.0, capped.nextMonth, 1e-6)
    }

    @Test
    fun computeBudgetPlan_priorMonthAutoSweep_handlesGroceryUnsettledSettledAndFloor() {
        val decElec = RecurringTransaction(
            id = "r-elec",
            type = "expense",
            amount = 4000.0,
            description = "Electricity",
            walletId = "w1",
            categoryId = "cat-elec",
            frequencyType = "monthly",
            dayOfMonth = 15,
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )
        val decWater = RecurringTransaction(
            id = "r-water",
            type = "expense",
            amount = 1000.0,
            description = "Water",
            walletId = "w1",
            categoryId = "cat-water",
            frequencyType = "monthly",
            dayOfMonth = 15,
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )
        val allExpenses = listOf(
            Expense(
                id = "e-dec-groc",
                walletId = "w1",
                amount = 6000.0,
                expenseDate = "2026-12-10",
                categories = CategorySummaryRef("Grocery", "grocery")
            ),
            Expense(
                id = "e-dec-elec",
                walletId = "w1",
                amount = 3200.0,
                expenseDate = "2026-12-15",
                variableBillId = "r-elec"
            ),
            Expense(
                id = "e-dec-water",
                walletId = "w1",
                amount = 600.0,
                expenseDate = "2026-12-16",
                variableBillId = "r-water"
            )
        )
        val janIncome = listOf(
            Income(id = "i-jan", walletId = "w1", amount = 50000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
        )
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            groceryBudget = 8000.0,
            defaultSpilloverWantsPct = 50.0
        )
        // Water is settled in Dec 2026 -> must NOT double-sweep in Jan 2027!
        val vbm = listOf(
            VariableBillMonth(recurringId = "r-water", year = 2026, month = 12, isSettled = true)
        )

        val janAfterDecEnd = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = janIncome,
            recurring = listOf(decElec, decWater),
            budgetSettings = settings,
            variableBillMonths = vbm,
            today = LocalDate.of(2027, 1, 5),
            allExpenses = allExpenses
        )

        // Grocery leftover: 8000 - 6000 = 2000; Elec unsettled leftover: 4000 - 3200 = 800; Water settled -> skipped!
        assertEquals(2000.0, janAfterDecEnd.priorMonthAutoSweep.groceryLeftover, 1e-6)
        assertEquals(800.0, janAfterDecEnd.priorMonthAutoSweep.billsLeftover, 1e-6)
        assertEquals(2800.0, janAfterDecEnd.priorMonthAutoSweep.total, 1e-6)
        assertEquals(1400.0, janAfterDecEnd.priorMonthAutoSweep.toWants, 1e-6)
        assertEquals(1400.0, janAfterDecEnd.priorMonthAutoSweep.toEmergency, 1e-6)

        // Jan base Left to Allocate = 50000 - 4000(elec cap) - 1000(water cap) - 8000(groc) = 37000 (NOT reduced by sweep!)
        assertEquals(37000.0, janAfterDecEnd.moneyLeftToAllocate, 1e-6)
        // Jan base EF = 20% of 37000 = 7400; total EF allocation = 7400 + 1400 = 8800
        assertEquals(7400.0, janAfterDecEnd.baseEmergencyAllocation, 1e-6)
        assertEquals(8800.0, janAfterDecEnd.emergencyAllocation, 1e-6)
        // Jan base Wants = 29600; total Wants allowance = 29600 + 1400 = 31000
        assertEquals(31000.0, janAfterDecEnd.wantsAllowance, 1e-6)

        // Before Dec ends, auto-sweep must not fire
        val janBeforeDecEnd = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = janIncome,
            recurring = listOf(decElec, decWater),
            budgetSettings = settings,
            variableBillMonths = vbm,
            today = LocalDate.of(2026, 12, 20),
            allExpenses = allExpenses
        )
        assertEquals(0.0, janBeforeDecEnd.priorMonthAutoSweep.total, 1e-6)

        // Pre-ledger Nov 2026 NEVER sweeps into Dec 2026
        val decPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i-dec", walletId = "w1", amount = 50000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = listOf(decElec),
            budgetSettings = settings,
            today = LocalDate.of(2026, 12, 15),
            allExpenses = emptyList()
        )
        assertEquals(0.0, decPlan.priorMonthAutoSweep.total, 1e-6)
    }

    @Test
    fun variableBillCategoryAutoMatching_uniqueMatchesAndAmbiguousDoesNot() {
        val elecRule = RecurringTransaction(
            id = "vb-elec",
            type = "expense",
            amount = 4000.0,
            description = "Meralco",
            walletId = "w1",
            categoryId = "cat-elec",
            frequencyType = "monthly",
            isVariableBill = true
        )
        val internetRule = RecurringTransaction(
            id = "vb-net",
            type = "expense",
            amount = 1500.0,
            description = "Fiber",
            walletId = "w1",
            categoryId = "cat-bills",
            frequencyType = "monthly",
            isVariableBill = true
        )
        val waterRule = RecurringTransaction(
            id = "vb-water",
            type = "expense",
            amount = 600.0,
            description = "Water",
            walletId = "w1",
            categoryId = "cat-bills",
            frequencyType = "monthly",
            isVariableBill = true
        )
        val bills = listOf(elecRule, internetRule, waterRule)

        assertEquals("vb-elec", FinanceMath.resolveUniqueVariableBillForCategory("cat-elec", bills)?.id)
        assertNull(FinanceMath.resolveUniqueVariableBillForCategory("cat-bills", bills))
        assertNull(FinanceMath.resolveUniqueVariableBillForCategory("cat-other", bills))

        val unlinkedElecExpense = Expense(
            id = "e-elec",
            walletId = "w1",
            categoryId = "cat-elec",
            amount = 3100.0,
            expenseDate = "2027-01-12",
            categories = CategorySummaryRef("Electricity", "bolt")
        )
        val unlinkedAmbiguousExpense = Expense(
            id = "e-ambig",
            walletId = "w1",
            categoryId = "cat-bills",
            amount = 500.0,
            expenseDate = "2027-01-14",
            categories = CategorySummaryRef("Bills", "bills")
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(unlinkedElecExpense, unlinkedAmbiguousExpense),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = bills,
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 15)
        )

        val elecStatus = plan.variableBills.first { it.rule.id == "vb-elec" }
        val netStatus = plan.variableBills.first { it.rule.id == "vb-net" }
        val waterStatus = plan.variableBills.first { it.rule.id == "vb-water" }

        assertEquals(3100.0, elecStatus.actual, 1e-6)
        assertEquals(0.0, netStatus.actual, 1e-6)
        assertEquals(0.0, waterStatus.actual, 1e-6)
        // Ambiguous expense falls through to Wants (not double-counted as essential or variable bill)
        assertEquals(500.0, plan.postedNonEssentialExpenses, 1e-6)
    }

    @Test
    fun emergencyFundExpenseTag_deductsEfWithoutTouchingWantsOrGrocery_andBuildsWantsCategoryBreakdown() {
        val efHospital = Expense(
            id = "e-ef-1",
            walletId = "w1",
            categoryId = "cat-health",
            amount = 3500.0,
            description = "ER Visit",
            expenseDate = "2026-12-08",
            useEmergencyFund = true,
            categories = CategorySummaryRef("Healthcare", "health")
        )
        val efGrocery = Expense(
            id = "e-ef-2",
            walletId = "w1",
            categoryId = "cat-groc",
            amount = 1500.0,
            description = "Emergency Stockup",
            expenseDate = "2026-12-09",
            useEmergencyFund = true,
            categories = CategorySummaryRef("Grocery", "grocery")
        )
        val dining1 = Expense(
            id = "e-w1",
            walletId = "w1",
            categoryId = "cat-rest",
            amount = 1200.0,
            description = "Dinner",
            expenseDate = "2026-12-10",
            categories = CategorySummaryRef("Restaurant", "restaurant")
        )
        val dining2 = Expense(
            id = "e-w2",
            walletId = "w1",
            categoryId = "cat-rest",
            amount = 800.0,
            description = "Coffee",
            expenseDate = "2026-12-11",
            categories = CategorySummaryRef("Restaurant", "restaurant")
        )
        val shopping = Expense(
            id = "e-w3",
            walletId = "w1",
            categoryId = "cat-cloth",
            amount = 3000.0,
            description = "Shoes",
            expenseDate = "2026-12-12",
            categories = CategorySummaryRef("Clothing", "clothing")
        )
        val spotify = RecurringTransaction(
            id = "r-spot",
            type = "expense",
            amount = 200.0,
            description = "Spotify",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 25,
            expenseClass = "non_essential",
            categories = CategorySummaryRef("Subscription", "subscription")
        )

        val monthExpenses = listOf(efHospital, efGrocery, dining1, dining2, shopping)
        val plan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = monthExpenses,
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 30000.0, incomeDate = "2026-12-01", budgetAllocation = "budget"),
                Income(id = "i2", walletId = "w1", amount = 2000.0, incomeDate = "2026-12-03", budgetAllocation = "emergency")
            ),
            recurring = listOf(spotify),
            budgetSettings = BudgetSettings(
                emergencyMode = "percent",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 20000.0,
                groceryBudget = 8000.0
            ),
            today = LocalDate.of(2026, 12, 15),
            allIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 30000.0, incomeDate = "2026-12-01", budgetAllocation = "budget"),
                Income(id = "i2", walletId = "w1", amount = 2000.0, incomeDate = "2026-12-03", budgetAllocation = "emergency")
            ),
            allExpenses = monthExpenses
        )

        // Effective EF balance = 20000 + 2000 - (3500 + 1500) = 17000
        assertEquals(5000.0, plan.monthEmergencyFundSpent, 1e-6)
        assertEquals(5000.0, plan.allTimeEmergencyFundSpent, 1e-6)
        assertEquals(17000.0, plan.effectiveEmergencyBalance, 1e-6)
        assertEquals(2, plan.emergencyFundSpentItems.size)

        // Grocery & Essentials untouched by EF expenses
        assertEquals(0.0, plan.grocerySpent, 1e-6)
        assertEquals(8000.0, plan.groceryRemaining, 1e-6)
        assertEquals(0.0, plan.committedEssentials, 1e-6)

        // Wants = 30000 - 8000 = 22000 allowance; spent/committed = 3000 + 2000 + 200 = 5200 -> left = 16800
        assertEquals(22000.0, plan.wantsAllowance, 1e-6)
        assertEquals(5200.0, plan.wantsCommittedAndSpent, 1e-6)
        assertEquals(16800.0, plan.wantsLeftMonth, 1e-6)

        // Wants category breakdown sorted descending
        assertEquals(3, plan.wantsCategoryBreakdown.size)
        assertEquals("Clothing", plan.wantsCategoryBreakdown[0].categoryName)
        assertEquals(3000.0, plan.wantsCategoryBreakdown[0].amount, 1e-6)
        assertEquals(1, plan.wantsCategoryBreakdown[0].count)
        assertEquals("Restaurant", plan.wantsCategoryBreakdown[1].categoryName)
        assertEquals(2000.0, plan.wantsCategoryBreakdown[1].amount, 1e-6)
        assertEquals(2, plan.wantsCategoryBreakdown[1].count)
        assertEquals("Subscription", plan.wantsCategoryBreakdown[2].categoryName)
        assertEquals(200.0, plan.wantsCategoryBreakdown[2].amount, 1e-6)

        // Postgres 23514 check-constraint detection
        assertTrue(SupabaseClient.isIncomeAllocationConstraintException(SupabaseException("violates check constraint", 400, "23514")))
    }

    @Test
    fun flexibleVariableBillCategoryAutoMatch_andZeroCentavoWantsCategoryGuard() {
        val flexNonEssentialBill = RecurringTransaction(
            id = "r-flex-fun",
            type = "expense",
            amount = 1000.0,
            description = "Entertainment Cap",
            walletId = "w1",
            categoryId = "cat-fun",
            frequencyType = "flexible_monthly",
            expenseClass = "non_essential",
            isVariableBill = true,
            categories = CategorySummaryRef("Entertainment", "tech")
        )
        val unlinkedFunExpense = Expense(
            id = "e-fun-1",
            walletId = "w1",
            categoryId = "cat-fun",
            amount = 400.0,
            expenseDate = "2027-01-10",
            categories = CategorySummaryRef("Entertainment", "tech")
        )
        val zeroSettledNonEssBill = RecurringTransaction(
            id = "r-zero-noness",
            type = "expense",
            amount = 500.0,
            description = "Dining Cap",
            walletId = "w1",
            categoryId = "cat-dine",
            frequencyType = "monthly",
            expenseClass = "non_essential",
            isVariableBill = true,
            categories = CategorySummaryRef("Restaurant", "restaurant")
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(unlinkedFunExpense),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = listOf(flexNonEssentialBill, zeroSettledNonEssBill),
            variableBillMonths = listOf(
                VariableBillMonth(recurringId = "r-zero-noness", year = 2027, month = 1, isSettled = true)
            ),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 1, 15)
        )

        // flexiblePendingItems picks up category-matched variable bill expense
        val flexItem = plan.flexiblePendingItems.first { it.rule.id == "r-flex-fun" }
        assertTrue(flexItem.isSettledThisMonth)
        assertEquals(400.0, flexItem.postedThisMonth, 1e-6)

        // Settled ₱0.00 non-essential variable bill must NOT create a spurious ₱0.00 category row
        assertEquals(1, plan.wantsCategoryBreakdown.size)
        assertEquals("Entertainment", plan.wantsCategoryBreakdown.first().categoryName)
        assertEquals(1000.0, plan.wantsCategoryBreakdown.first().amount, 1e-6)
    }

    @Test
    fun emergencySourceBreakdown_marginalAttributionStabilityCentavoConservationFixedModeAndDirectItems() {
        val recurringPadala = RecurringTransaction(
            id = "r-padala",
            type = "income",
            amount = 60000.0,
            description = "Padala",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15
        )
        val recurringBills = RecurringTransaction(
            id = "r-bills",
            type = "expense",
            amount = 40000.0,
            description = "Rent & Utilities",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            expenseClass = "essential"
        )
        val sinkingFund = SinkingFund(
            id = "sf-1",
            name = "Annual Insurance",
            targetAmount = 6000.0,
            savedAmount = 0.0,
            targetDate = "2026-12-31",
            monthlyOverride = 6000.0
        )
        // Total fixed deductions = 40000 (essentials) + 6000 (sinking) + 8000 (grocery) = 54000
        val settingsPct10 = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 10.0,
            groceryBudget = 8000.0
        )

        val oldCarryover = Income(
            id = "i-carryover",
            walletId = "w1",
            amount = 15000.0,
            description = "Old Carryover",
            incomeDate = "2026-12-01",
            budgetAllocation = "budget"
        )
        val minorIncome = Income(
            id = "i-minor",
            walletId = "w1",
            amount = 1000.0,
            description = "Minor Income",
            incomeDate = "2026-12-10",
            budgetAllocation = "budget"
        )
        val postedPadala = Income(
            id = "i-padala",
            walletId = "w1",
            amount = 60000.0,
            description = "Padala",
            incomeDate = "2026-12-15",
            recurringId = "r-padala",
            budgetAllocation = "budget"
        )

        // 1. Before Minor Income arrives (Padala still expected)
        val planBeforeMinor = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(oldCarryover),
            recurring = listOf(recurringPadala, recurringBills),
            budgetSettings = settingsPct10,
            sinkingFunds = listOf(sinkingFund),
            today = LocalDate.of(2026, 12, 5)
        )
        assertEquals(2, planBeforeMinor.emergencySourceBreakdown.size)
        assertEquals("Padala", planBeforeMinor.emergencySourceBreakdown[0].label)
        assertEquals(6000.0, planBeforeMinor.emergencySourceBreakdown[0].allocatableAmount, 1e-6)
        assertEquals(600.0, planBeforeMinor.emergencySourceBreakdown[0].efAmount, 1e-6)
        assertEquals("Old Carryover", planBeforeMinor.emergencySourceBreakdown[1].label)
        assertEquals(15000.0, planBeforeMinor.emergencySourceBreakdown[1].allocatableAmount, 1e-6)
        assertEquals(1500.0, planBeforeMinor.emergencySourceBreakdown[1].efAmount, 1e-6)

        // 2. Minor Income added mid-month (even passed before Old Carryover in input order) -> prior sources unchanged!
        val planWithMinorUnpostedPadala = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(minorIncome, oldCarryover),
            recurring = listOf(recurringPadala, recurringBills),
            budgetSettings = settingsPct10,
            sinkingFunds = listOf(sinkingFund),
            today = LocalDate.of(2026, 12, 10)
        )
        assertEquals(3, planWithMinorUnpostedPadala.emergencySourceBreakdown.size)
        assertEquals("Padala", planWithMinorUnpostedPadala.emergencySourceBreakdown[0].label)
        assertEquals(6000.0, planWithMinorUnpostedPadala.emergencySourceBreakdown[0].allocatableAmount, 1e-6)
        assertEquals(600.0, planWithMinorUnpostedPadala.emergencySourceBreakdown[0].efAmount, 1e-6)
        assertEquals("Old Carryover", planWithMinorUnpostedPadala.emergencySourceBreakdown[1].label)
        assertEquals(1500.0, planWithMinorUnpostedPadala.emergencySourceBreakdown[1].efAmount, 1e-6)
        assertEquals("Minor Income", planWithMinorUnpostedPadala.emergencySourceBreakdown[2].label)
        assertEquals(1000.0, planWithMinorUnpostedPadala.emergencySourceBreakdown[2].allocatableAmount, 1e-6)
        assertEquals(100.0, planWithMinorUnpostedPadala.emergencySourceBreakdown[2].efAmount, 1e-6)
        assertEquals(2200.0, planWithMinorUnpostedPadala.baseEmergencyAllocation, 1e-6)
        assertEquals(
            planWithMinorUnpostedPadala.baseEmergencyAllocation,
            planWithMinorUnpostedPadala.emergencySourceBreakdown.sumOf { it.efAmount },
            1e-6
        )

        // 3. Padala transitions from expected -> posted (recurringId set): per-source EF remains identical!
        val planPostedPadala = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(oldCarryover, minorIncome, postedPadala),
            recurring = listOf(recurringPadala, recurringBills),
            budgetSettings = settingsPct10,
            sinkingFunds = listOf(sinkingFund),
            today = LocalDate.of(2026, 12, 15)
        )
        assertEquals(3, planPostedPadala.emergencySourceBreakdown.size)
        assertEquals("Padala", planPostedPadala.emergencySourceBreakdown[0].label)
        assertEquals(600.0, planPostedPadala.emergencySourceBreakdown[0].efAmount, 1e-6)
        assertEquals("Old Carryover", planPostedPadala.emergencySourceBreakdown[1].label)
        assertEquals(1500.0, planPostedPadala.emergencySourceBreakdown[1].efAmount, 1e-6)
        assertEquals("Minor Income", planPostedPadala.emergencySourceBreakdown[2].label)
        assertEquals(100.0, planPostedPadala.emergencySourceBreakdown[2].efAmount, 1e-6)
        assertEquals(2200.0, planPostedPadala.baseEmergencyAllocation, 1e-6)

        // 4. Exact centavo conservation on awkward fractional rate (15% on non-round allocatable amounts)
        val awkwardPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "a1", walletId = "w1", amount = 1000.03, description = "Base", incomeDate = "2026-12-01", recurringId = "r-a", budgetAllocation = "budget"),
                Income(id = "a2", walletId = "w1", amount = 333.37, description = "Freelance 1", incomeDate = "2026-12-03", budgetAllocation = "budget"),
                Income(id = "a3", walletId = "w1", amount = 111.13, description = "Freelance 2", incomeDate = "2026-12-07", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 15.0, groceryBudget = 500.01),
            today = LocalDate.of(2026, 12, 10)
        )
        val sumCents = awkwardPlan.emergencySourceBreakdown.sumOf { FinanceMath.toCents(it.efAmount) }
        assertEquals(FinanceMath.toCents(awkwardPlan.baseEmergencyAllocation), sumCents)

        // 5. Fixed mode sequential cap fill + emergencyDirectItems (direct + split)
        val fixedAndDirectPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                postedPadala,
                oldCarryover,
                minorIncome,
                Income(
                    id = "i-dir-ef",
                    walletId = "w1",
                    amount = 2500.0,
                    description = "Bonus EF",
                    incomeDate = "2026-12-05",
                    budgetAllocation = "emergency"
                ),
                Income(
                    id = "i-split-ef",
                    walletId = "w1",
                    amount = 4000.0,
                    description = "Side Hustle",
                    incomeDate = "2026-12-08",
                    budgetAllocation = "split",
                    allocationSplits = IncomeAllocationSplits(wants = 2500.0, emergency = 1500.0)
                )
            ),
            recurring = listOf(recurringPadala, recurringBills),
            budgetSettings = BudgetSettings(emergencyMode = "fixed", emergencyValue = 10000.0, groceryBudget = 8000.0),
            sinkingFunds = listOf(sinkingFund),
            today = LocalDate.of(2026, 12, 15)
        )
        // Allocatable: Padala 6000, Old Carryover 15000, Minor Income 1000; fixed cap 10000 -> 6000, 4000, 0
        assertEquals(6000.0, fixedAndDirectPlan.emergencySourceBreakdown[0].efAmount, 1e-6)
        assertEquals(4000.0, fixedAndDirectPlan.emergencySourceBreakdown[1].efAmount, 1e-6)
        assertEquals(0.0, fixedAndDirectPlan.emergencySourceBreakdown[2].efAmount, 1e-6)
        assertEquals(10000.0, fixedAndDirectPlan.baseEmergencyAllocation, 1e-6)
        assertEquals(2, fixedAndDirectPlan.emergencyDirectItems.size)
        assertEquals("Bonus EF", fixedAndDirectPlan.emergencyDirectItems[0].label)
        assertEquals(2500.0, fixedAndDirectPlan.emergencyDirectItems[0].amount, 1e-6)
        assertEquals("Side Hustle", fixedAndDirectPlan.emergencyDirectItems[1].label)
        assertEquals(1500.0, fixedAndDirectPlan.emergencyDirectItems[1].amount, 1e-6)
    }

    @Test
    fun widgetSnapshot_lastExpenseFieldsAndLegacyJsonCompatibility() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyPayload = """
            {
              "isAuthenticated": true,
              "isPrivacyMasked": false,
              "selectedWalletIndex": 0,
              "totalNetBalance": 5000.0,
              "thisMonthSpent": 1200.0,
              "todaySpent": 250.0
            }
        """.trimIndent()
        val decodedLegacy = json.decodeFromString<WidgetSnapshot>(legacyPayload)
        assertEquals(1200.0, decodedLegacy.thisMonthSpent, 1e-6)
        assertEquals(250.0, decodedLegacy.todaySpent, 1e-6)
        assertNull(decodedLegacy.lastExpenseLabel)
        assertNull(decodedLegacy.lastExpenseAmount)
        assertNull(decodedLegacy.lastExpenseDate)

        val updated = decodedLegacy.copy(
            lastExpenseLabel = "Grab Food",
            lastExpenseAmount = 250.0,
            lastExpenseDate = "2026-12-02"
        )
        val roundtrip = json.decodeFromString<WidgetSnapshot>(json.encodeToString(updated))
        assertEquals(updated, roundtrip)
    }

    @Test
    fun wantsBudget_todayAndWeekPacing_allSevenCases() {
        val zeroSettings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 0.0,
            groceryBudget = 0.0
        )

        // 1. Under-limit today (todaySafeBudget anchored, remaining > 0, isOverToday == false)
        val underLimitPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(
                Expense(
                    id = "e-today-1",
                    walletId = "w1",
                    amount = 300.0,
                    description = "Iced Latte",
                    expenseDate = "2026-12-10",
                    categories = CategorySummaryRef("Restaurant", "restaurant")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 22000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 10)
        )
        assertTrue(underLimitPlan.isCurrentMonth)
        assertEquals(22, underLimitPlan.remainingDaysInMonth)
        assertEquals(21, underLimitPlan.remainingDaysAfterToday)
        assertEquals(1000.0, underLimitPlan.todaySafeBudget, 1e-6)
        assertEquals(300.0, underLimitPlan.wantsSpentToday, 1e-6)
        assertEquals(700.0, underLimitPlan.todayWantsRemaining, 1e-6)
        assertFalse(underLimitPlan.isOverToday)
        assertEquals(1, underLimitPlan.wantsTodayItems.size)
        assertEquals("Iced Latte", underLimitPlan.wantsTodayItems[0].label)
        assertEquals("2026-12-07", underLimitPlan.weekStartYmd)
        assertEquals("2026-12-13", underLimitPlan.weekEndYmd)
        assertEquals(7, underLimitPlan.weekDaysInMonth)
        assertEquals(6160.0, underLimitPlan.weekSafeBudget, 1e-6)
        assertEquals(300.0, underLimitPlan.wantsSpentThisWeek, 1e-6)
        assertEquals(5860.0, underLimitPlan.wantsLeftThisWeek, 1e-6)
        assertFalse(underLimitPlan.isOverThisWeek)
        assertEquals(21700.0 / 21.0, underLimitPlan.wantsPerDayAfterToday, 1e-6)

        // 2. Overspending today (todaySafeBudget anchored, todayWantsRemaining < 0, week reduced, tomorrow+ lowered)
        val zeroSpentBaseline = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 22000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 10)
        )
        val overTodayPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(
                Expense(
                    id = "e-over-today",
                    walletId = "w1",
                    amount = 1500.0,
                    description = "Dinner Out",
                    expenseDate = "2026-12-10",
                    categories = CategorySummaryRef("Restaurant", "restaurant")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 22000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 10)
        )
        assertTrue(overTodayPlan.isOverToday)
        assertEquals(1000.0, overTodayPlan.todaySafeBudget, 1e-6)
        assertEquals(-500.0, overTodayPlan.todayWantsRemaining, 1e-6)
        assertEquals(zeroSpentBaseline.wantsLeftThisWeek - 1500.0, overTodayPlan.wantsLeftThisWeek, 1e-6)
        assertEquals(20500.0 / 21.0, overTodayPlan.wantsPerDayAfterToday, 1e-6)
        assertTrue(overTodayPlan.wantsPerDayAfterToday < zeroSpentBaseline.wantsPerDayAfterToday)

        // 3. Overspending entire week (isOverThisWeek == true)
        val overWeekPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(
                Expense(
                    id = "e-week-1",
                    walletId = "w1",
                    amount = 6500.0,
                    description = "Gadget",
                    expenseDate = "2026-12-08",
                    categories = CategorySummaryRef("Technology", "tech")
                ),
                Expense(
                    id = "e-week-2",
                    walletId = "w1",
                    amount = 500.0,
                    description = "Snacks",
                    expenseDate = "2026-12-10",
                    categories = CategorySummaryRef("Restaurant", "restaurant")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 22000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 10)
        )
        assertTrue(overWeekPlan.isOverThisWeek)
        assertEquals(6160.0, overWeekPlan.weekSafeBudget, 1e-6)
        assertEquals(7000.0, overWeekPlan.wantsSpentThisWeek, 1e-6)
        assertEquals(-840.0, overWeekPlan.wantsLeftThisWeek, 1e-6)

        // 4. Mon-Sun week clamping at month start (Dec 2, 2026 -> Dec 1..6) and month end (Dec 31, 2026)
        val monthStartPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 31000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 2)
        )
        assertEquals("2026-12-01", monthStartPlan.weekStartYmd)
        assertEquals("2026-12-06", monthStartPlan.weekEndYmd)
        assertEquals(6, monthStartPlan.weekDaysInMonth)
        assertEquals(6000.0, monthStartPlan.weekSafeBudget, 1e-6)
        assertEquals(29, monthStartPlan.remainingDaysAfterToday)

        val monthEndPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 31000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 31)
        )
        assertEquals("2026-12-28", monthEndPlan.weekStartYmd)
        assertEquals("2026-12-31", monthEndPlan.weekEndYmd)
        assertEquals(4, monthEndPlan.weekDaysInMonth)
        assertEquals(1, monthEndPlan.remainingDaysInMonth)
        assertEquals(0, monthEndPlan.remainingDaysAfterToday)
        assertEquals(0.0, monthEndPlan.wantsPerDayAfterToday, 1e-6)
        assertEquals(31000.0, monthEndPlan.todaySafeBudget, 1e-6)
        assertEquals(31000.0, monthEndPlan.weekSafeBudget, 1e-6)

        // 5. Non-Wants expenses logged today (Grocery, Essential Recurring, Emergency Fund) do NOT count toward wantsSpentToday
        val mixedTodayPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(
                Expense(
                    id = "e-groc",
                    walletId = "w1",
                    amount = 2000.0,
                    description = "Supermarket",
                    expenseDate = "2026-12-10",
                    categories = CategorySummaryRef("Grocery", "grocery")
                ),
                Expense(
                    id = "e-ess",
                    walletId = "w1",
                    amount = 10000.0,
                    description = "Rent",
                    expenseDate = "2026-12-10",
                    isRecurring = true,
                    recurringId = "r-rent",
                    expenseClass = "essential"
                ),
                Expense(
                    id = "e-ef",
                    walletId = "w1",
                    amount = 3000.0,
                    description = "ER Visit",
                    expenseDate = "2026-12-10",
                    useEmergencyFund = true,
                    categories = CategorySummaryRef("Healthcare", "health")
                ),
                Expense(
                    id = "e-want",
                    walletId = "w1",
                    amount = 400.0,
                    description = "Movie",
                    expenseDate = "2026-12-10",
                    categories = CategorySummaryRef("Subscription", "subscription")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 37000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = listOf(
                RecurringTransaction(
                    id = "r-rent",
                    type = "expense",
                    amount = 10000.0,
                    description = "Rent",
                    walletId = "w1",
                    frequencyType = "monthly",
                    dayOfMonth = 10,
                    expenseClass = "essential"
                )
            ),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 0.0, groceryBudget = 5000.0),
            today = LocalDate.of(2026, 12, 10)
        )
        assertEquals(400.0, mixedTodayPlan.wantsSpentToday, 1e-6)
        assertEquals(1, mixedTodayPlan.wantsTodayItems.size)
        assertEquals("Movie", mixedTodayPlan.wantsTodayItems[0].label)

        // 6. Non-current month fallback (isCurrentMonth == false)
        val futureMonthPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(
                    id = "e-fut",
                    walletId = "w1",
                    amount = 1000.0,
                    description = "Dining",
                    expenseDate = "2027-01-10",
                    categories = CategorySummaryRef("Restaurant", "restaurant")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 32000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 10)
        )
        assertFalse(futureMonthPlan.isCurrentMonth)
        assertEquals(0.0, futureMonthPlan.wantsSpentToday, 1e-6)
        assertTrue(futureMonthPlan.wantsTodayItems.isEmpty())
        assertEquals(0.0, futureMonthPlan.wantsSpentThisWeek, 1e-6)
        assertFalse(futureMonthPlan.isOverToday)
        assertFalse(futureMonthPlan.isOverThisWeek)
        assertEquals("", futureMonthPlan.weekStartYmd)
        assertEquals("", futureMonthPlan.weekEndYmd)
        assertEquals(0, futureMonthPlan.weekDaysInMonth)
        assertEquals(0, futureMonthPlan.remainingDaysAfterToday)
        assertEquals(0.0, futureMonthPlan.wantsPerDayAfterToday, 1e-6)
        assertEquals(1000.0, futureMonthPlan.todaySafeBudget, 1e-6)
        assertEquals(1000.0, futureMonthPlan.todayWantsRemaining, 1e-6)

        // 7. Invariant: wantsLeftThisWeek <= wantsLeftMonth even when wantsLeftMonth is negative
        val negativeMonthCurrentPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(
                Expense(
                    id = "e-huge-early",
                    walletId = "w1",
                    amount = 8000.0,
                    description = "Flight",
                    expenseDate = "2026-12-01",
                    categories = CategorySummaryRef("Service", "service")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 5000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 15)
        )
        assertEquals(-3000.0, negativeMonthCurrentPlan.wantsLeftMonth, 1e-6)
        assertTrue(negativeMonthCurrentPlan.wantsLeftThisWeek <= negativeMonthCurrentPlan.wantsLeftMonth)
        assertEquals(-3000.0, negativeMonthCurrentPlan.wantsLeftThisWeek, 1e-6)
        assertTrue(negativeMonthCurrentPlan.isOverThisWeek)

        val negativeMonthFuturePlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = listOf(
                Expense(
                    id = "e-huge-fut",
                    walletId = "w1",
                    amount = 8000.0,
                    description = "Flight",
                    expenseDate = "2027-01-01",
                    categories = CategorySummaryRef("Service", "service")
                )
            ),
            monthIncome = listOf(
                Income(id = "i1", walletId = "w1", amount = 5000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = zeroSettings,
            today = LocalDate.of(2026, 12, 15)
        )
        assertEquals(-3000.0, negativeMonthFuturePlan.wantsLeftMonth, 1e-6)
        assertTrue(negativeMonthFuturePlan.wantsLeftThisWeek <= negativeMonthFuturePlan.wantsLeftMonth)
        assertEquals(-3000.0, negativeMonthFuturePlan.wantsLeftThisWeek, 1e-6)
    }

    @Test
    fun computeBudgetPlan_efOption1bAndLockMonthlyEf() {
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 10000.0,
            emergencyTarget = 50000.0,
            groceryBudget = 5000.0
        )
        val income = listOf(
            Income(id = "i1", walletId = "w1", amount = 25000.0, incomeDate = "2026-12-05", budgetAllocation = "budget")
        )
        // Left to allocate = 25000 - 5000 = 20000; 20% EF = 4000; Wants = 16000
        val unlockedPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = income,
            recurring = emptyList(),
            budgetSettings = settings,
            today = LocalDate.of(2026, 12, 10)
        )
        assertEquals(4000.0, unlockedPlan.emergencyAllocation, 1e-6)
        assertEquals(10000.0, unlockedPlan.settledEmergencyBalance, 1e-6)
        assertEquals(10000.0, unlockedPlan.effectiveEmergencyBalance, 1e-6)
        assertEquals(0.0, unlockedPlan.monthEfLockedFromPlan, 1e-6)
        assertEquals(4000.0, unlockedPlan.monthEmergencyPlanRemaining, 1e-6)
        assertEquals(14000.0, unlockedPlan.projectedEmergencyBalance, 1e-6)

        // Lock 2500 from monthly_ef_plan -> emergency, plus 1500 transfer from wants -> emergency
        val transfers = listOf(
            BucketTransfer(
                id = "bt-1",
                transferDate = "2026-12-10",
                fromBucket = FinanceMath.BUCKET_MONTHLY_EF_PLAN,
                toBucket = FinanceMath.BUCKET_EMERGENCY,
                amount = 2500.0,
                note = "Partial lock"
            ),
            BucketTransfer(
                id = "bt-2",
                transferDate = "2026-12-11",
                fromBucket = FinanceMath.BUCKET_WANTS,
                toBucket = FinanceMath.BUCKET_EMERGENCY,
                amount = 1500.0
            ),
            // Pre-ledger transfer must be ignored
            BucketTransfer(
                id = "bt-old",
                transferDate = "2026-11-30",
                fromBucket = FinanceMath.BUCKET_WANTS,
                toBucket = FinanceMath.BUCKET_EMERGENCY,
                amount = 9999.0
            )
        )
        val lockedPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = income,
            recurring = emptyList(),
            budgetSettings = settings,
            today = LocalDate.of(2026, 12, 12),
            bucketTransfers = transfers
        )
        assertEquals(4000.0, lockedPlan.allTimeEfNetTransfer, 1e-6)
        assertEquals(14000.0, lockedPlan.settledEmergencyBalance, 1e-6)
        assertEquals(14000.0, lockedPlan.effectiveEmergencyBalance, 1e-6)
        assertEquals(2500.0, lockedPlan.monthEfLockedFromPlan, 1e-6)
        assertEquals(1500.0, lockedPlan.monthEmergencyPlanRemaining, 1e-6)
        assertEquals(15500.0, lockedPlan.projectedEmergencyBalance, 1e-6)
        assertEquals(-1500.0, lockedPlan.monthWantsTransferNet, 1e-6)
        assertEquals(14500.0, lockedPlan.wantsAllowance, 1e-6)
        assertEquals(2, lockedPlan.monthBucketTransfers.size)
        assertEquals(2, lockedPlan.monthEfTransferItems.size)
    }

    @Test
    fun computeBudgetPlan_bucketTransfersUpdateGroceryUtilitiesWantsAndSinkingFunds() {
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 0.0,
            emergencyCurrentBalance = 20000.0,
            groceryBudget = 5000.0,
            utilitiesBudget = 3000.0
        )
        val sinkingFunds = listOf(
            SinkingFund(
                id = "sf-travel",
                name = "Travel",
                targetAmount = 10000.0,
                savedAmount = 2000.0,
                targetDate = "2027-02-01",
                isActive = true
            )
        )
        val income = listOf(
            Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
        )
        val transfers = listOf(
            BucketTransfer(
                id = "t1",
                transferDate = "2026-12-02",
                fromBucket = FinanceMath.BUCKET_EMERGENCY,
                toBucket = FinanceMath.BUCKET_GROCERY,
                amount = 1000.0
            ),
            BucketTransfer(
                id = "t2",
                transferDate = "2026-12-03",
                fromBucket = FinanceMath.BUCKET_WANTS,
                toBucket = FinanceMath.BUCKET_SINKING,
                toSinkingFundId = "sf-travel",
                amount = 2000.0
            ),
            BucketTransfer(
                id = "t3",
                transferDate = "2026-12-04",
                fromBucket = FinanceMath.BUCKET_GROCERY,
                toBucket = FinanceMath.BUCKET_UTILITIES,
                amount = 500.0
            )
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = income,
            recurring = emptyList(),
            budgetSettings = settings,
            sinkingFunds = sinkingFunds,
            today = LocalDate.of(2026, 12, 10),
            bucketTransfers = transfers
        )
        // EF: 20000 - 1000 = 19000
        assertEquals(19000.0, plan.settledEmergencyBalance, 1e-6)
        // Sinking fund: 2000 + 2000 = 4000 saved; remaining = 6000 over 3 months (Dec, Jan, Feb) -> 2000/mo
        assertEquals(4000.0, plan.sinkingFundContributions[0].effectiveSaved, 1e-6)
        assertEquals(2000.0, plan.sinkingFundMonthly, 1e-6)
        // Grocery: 5000 + 1000 - 500 = 5500
        assertEquals(500.0, plan.monthGroceryTransferNet, 1e-6)
        assertEquals(5500.0, plan.effectiveGroceryBudget, 1e-6)
        // Utilities: 3000 + 500 = 3500
        assertEquals(500.0, plan.monthUtilitiesTransferNet, 1e-6)
        assertEquals(3500.0, plan.effectiveUtilitiesBudget, 1e-6)
        // Left to allocate = 20000 - 2000 (sinking) - 5000 (grocery) - 3000 (utilities) = 10000
        // Wants allowance = 10000 - 2000 (transfer to sinking) = 8000
        assertEquals(10000.0, plan.moneyLeftToAllocate, 1e-6)
        assertEquals(-2000.0, plan.monthWantsTransferNet, 1e-6)
        assertEquals(8000.0, plan.wantsAllowance, 1e-6)
    }

    @Test
    fun computeBudgetPlan_utilitiesBudgetOption4aActiveInactiveOverageVariableBillPrecedenceAndAutoSweep() {
        val income = listOf(
            Income(id = "i1", walletId = "w1", amount = 20000.0, incomeDate = "2026-12-01", budgetAllocation = "budget")
        )
        val unlinkedBill = Expense(
            id = "e-bill",
            walletId = "w1",
            categoryId = "cat-bills",
            amount = 1200.0,
            description = "Water Bill",
            expenseDate = "2026-12-05",
            categories = CategorySummaryRef("Bills", "bills")
        )
        val linkedVarBillRule = RecurringTransaction(
            id = "rec-elec",
            type = "expense",
            amount = 4000.0,
            description = "Meralco",
            walletId = "w1",
            categoryId = "cat-elec",
            categories = CategorySummaryRef("Utilities", "bills"),
            frequencyType = "monthly",
            dayOfMonth = 20,
            expenseClass = "essential",
            isVariableBill = true,
            isActive = true
        )
        val linkedVarBillExpense = Expense(
            id = "e-elec",
            walletId = "w1",
            categoryId = "cat-elec",
            amount = 3500.0,
            description = "Meralco Dec",
            expenseDate = "2026-12-20",
            variableBillId = "rec-elec",
            expenseClass = "essential",
            categories = CategorySummaryRef("Utilities", "bills")
        )

        // 1. Inactive when utilitiesBudget == 0 and no utilities income/transfer: unlinked Bills stay in Wants
        val inactivePlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(unlinkedBill, linkedVarBillExpense),
            monthIncome = income,
            recurring = listOf(linkedVarBillRule),
            budgetSettings = BudgetSettings(emergencyValue = 0.0, groceryBudget = 5000.0, utilitiesBudget = 0.0),
            today = LocalDate.of(2026, 12, 10)
        )
        assertFalse(inactivePlan.utilitiesBudgetActive)
        assertEquals(0.0, inactivePlan.utilitiesSpent, 1e-6)
        assertEquals(1200.0, inactivePlan.postedNonEssentialExpenses, 1e-6)
        assertEquals(4000.0, inactivePlan.committedEssentials, 1e-6)

        // 2. Active with utilitiesBudget = 1000 -> unlinked bill 1200 causes 200 overage cut from Wants;
        //    variable bill stays in committedEssentials (precedence)
        val activeOverPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = listOf(unlinkedBill, linkedVarBillExpense),
            monthIncome = income,
            recurring = listOf(linkedVarBillRule),
            budgetSettings = BudgetSettings(emergencyValue = 0.0, groceryBudget = 5000.0, utilitiesBudget = 1000.0),
            today = LocalDate.of(2026, 12, 10)
        )
        assertTrue(activeOverPlan.utilitiesBudgetActive)
        assertEquals(1000.0, activeOverPlan.effectiveUtilitiesBudget, 1e-6)
        assertEquals(1200.0, activeOverPlan.utilitiesSpent, 1e-6)
        assertEquals(0.0, activeOverPlan.utilitiesRemaining, 1e-6)
        assertEquals(200.0, activeOverPlan.utilitiesOverage, 1e-6)
        assertEquals(0.0, activeOverPlan.postedNonEssentialExpenses, 1e-6)
        assertEquals(4000.0, activeOverPlan.committedEssentials, 1e-6)
        // Left to allocate = 20000 - 4000 - 5000 - 1000 = 10000; Wants allowance = 10000 - 200 overage = 9800
        assertEquals(10000.0, activeOverPlan.moneyLeftToAllocate, 1e-6)
        assertEquals(9800.0, activeOverPlan.wantsAllowance, 1e-6)

        // 3. Prior-month auto-sweep in Jan 2027 sweeps Dec 2026 leftover from Utilities + Grocery
        val decExpense = Expense(
            id = "e-dec-util",
            walletId = "w1",
            amount = 1000.0,
            description = "Internet",
            expenseDate = "2026-12-10",
            categories = CategorySummaryRef("Utilities", "bills")
        )
        val janPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i-jan", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = "percent",
                emergencyValue = 0.0,
                defaultSpilloverWantsPct = 50.0,
                groceryBudget = 5000.0,
                utilitiesBudget = 3000.0
            ),
            today = LocalDate.of(2027, 1, 5),
            allIncome = listOf(
                Income(id = "i-dec", walletId = "w1", amount = 20000.0, incomeDate = "2026-12-01", budgetAllocation = "budget"),
                Income(id = "i-jan", walletId = "w1", amount = 20000.0, incomeDate = "2027-01-01", budgetAllocation = "budget")
            ),
            allExpenses = listOf(decExpense)
        )
        // Dec leftovers: Grocery 5000 + Utilities (3000 - 1000 = 2000) + Wants (20000 - 5000 - 3000 = 12000) = 19000
        // Default wants_sweep_mode = split_50_50 -> 9500 Wants / 9500 EF
        assertEquals(5000.0, janPlan.priorMonthAutoSweep.groceryLeftover, 1e-6)
        assertEquals(2000.0, janPlan.priorMonthAutoSweep.utilitiesLeftover, 1e-6)
        assertEquals(12000.0, janPlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(19000.0, janPlan.priorMonthAutoSweep.total, 1e-6)
        assertEquals(9500.0, janPlan.priorMonthAutoSweep.toWants, 1e-6)
        assertEquals(9500.0, janPlan.priorMonthAutoSweep.toEmergency, 1e-6)
        assertEquals(9500.0, janPlan.emergencyAllocation, 1e-6)
    }

    // =====================================================================
    // v2.5 Golden Fixtures Parity Tests (tests/fixtures/budget_golden_cases.json)
    // =====================================================================

    private val goldenJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private fun loadGoldenRoot(): JsonObject {
        val candidates = listOf(
            File("../../tests/fixtures/budget_golden_cases.json"),
            File("../tests/fixtures/budget_golden_cases.json"),
            File("../../../tests/fixtures/budget_golden_cases.json"),
            File("tests/fixtures/budget_golden_cases.json")
        )
        val file = candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Could not locate tests/fixtures/budget_golden_cases.json from ${File(".").absolutePath}")
        return goldenJson.parseToJsonElement(file.readText()).jsonObject
    }

    private fun parseExpensesArray(arr: JsonArray): List<Expense> {
        return arr.map { el ->
            val obj = el.jsonObject
            val catObj = obj["categories"] as? JsonObject
            val catRef = catObj?.get("name")?.jsonPrimitive?.contentOrNull?.let { CategorySummaryRef(it) }
            Expense(
                id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                walletId = obj["wallet_id"]?.jsonPrimitive?.contentOrNull ?: "w1",
                categoryId = obj["category_id"]?.jsonPrimitive?.contentOrNull,
                paymentMethodId = obj["payment_method_id"]?.jsonPrimitive?.contentOrNull,
                amount = obj["amount"]!!.jsonPrimitive.double,
                description = obj["description"]?.jsonPrimitive?.contentOrNull,
                expenseDate = obj["expense_date"]!!.jsonPrimitive.content,
                recurringId = obj["recurring_id"]?.jsonPrimitive?.contentOrNull,
                expenseClass = obj["expense_class"]?.jsonPrimitive?.contentOrNull,
                variableBillId = obj["variable_bill_id"]?.jsonPrimitive?.contentOrNull,
                useEmergencyFund = obj["use_emergency_fund"]?.jsonPrimitive?.booleanOrNull ?: false,
                installmentGroupId = obj["installment_group_id"]?.jsonPrimitive?.contentOrNull,
                installmentIndex = obj["installment_index"]?.jsonPrimitive?.intOrNull,
                installmentTotal = obj["installment_total"]?.jsonPrimitive?.intOrNull,
                categories = catRef
            )
        }
    }

    private fun parseIncomeArray(arr: JsonArray): List<Income> {
        return arr.map { el ->
            val obj = el.jsonObject
            Income(
                id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                walletId = obj["wallet_id"]?.jsonPrimitive?.contentOrNull ?: "w1",
                amount = obj["amount"]!!.jsonPrimitive.double,
                description = obj["description"]?.jsonPrimitive?.contentOrNull,
                incomeDate = obj["income_date"]!!.jsonPrimitive.content,
                recurringId = obj["recurring_id"]?.jsonPrimitive?.contentOrNull,
                budgetAllocation = obj["budget_allocation"]?.jsonPrimitive?.contentOrNull
            )
        }
    }

    private fun parseRecurringArray(arr: JsonArray): List<RecurringTransaction> {
        return arr.map { el ->
            val obj = el.jsonObject
            RecurringTransaction(
                id = obj["id"]!!.jsonPrimitive.content,
                type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "expense",
                amount = obj["amount"]!!.jsonPrimitive.double,
                description = obj["description"]?.jsonPrimitive?.contentOrNull,
                walletId = obj["wallet_id"]?.jsonPrimitive?.contentOrNull ?: "w1",
                categoryId = obj["category_id"]?.jsonPrimitive?.contentOrNull,
                paymentMethodId = obj["payment_method_id"]?.jsonPrimitive?.contentOrNull,
                frequencyType = obj["frequency_type"]?.jsonPrimitive?.contentOrNull ?: "monthly",
                dayOfMonth = obj["day_of_month"]?.jsonPrimitive?.intOrNull,
                startDate = obj["start_date"]?.jsonPrimitive?.contentOrNull,
                intervalDays = obj["interval_days"]?.jsonPrimitive?.intOrNull,
                isActive = obj["is_active"]?.jsonPrimitive?.booleanOrNull ?: true,
                expenseClass = obj["expense_class"]?.jsonPrimitive?.contentOrNull,
                endOfMonth = obj["end_of_month"]?.jsonPrimitive?.booleanOrNull ?: false,
                isVariableBill = obj["is_variable_bill"]?.jsonPrimitive?.booleanOrNull ?: false,
                spilloverWantsPct = obj["spillover_wants_pct"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 50.0
            )
        }
    }

    private fun parsePaymentMethod(obj: JsonObject): PaymentMethod {
        val overridesObj = obj["statement_due_overrides"] as? JsonObject
        val overrides = overridesObj?.entries?.associate { (k, v) ->
            val ov = v.jsonObject
            k to StatementDueOverride(
                dueDate = ov["due_date"]?.jsonPrimitive?.contentOrNull,
                paid = ov["paid"]?.jsonPrimitive?.booleanOrNull ?: false,
                estimated = ov["estimated"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        } ?: emptyMap()
        return PaymentMethod(
            id = obj["id"]!!.jsonPrimitive.content,
            type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "credit",
            label = obj["label"]!!.jsonPrimitive.content,
            statementCutoffDay = obj["statement_cutoff_day"]?.jsonPrimitive?.intOrNull,
            dueDaysAfterCutoff = obj["due_days_after_cutoff"]?.jsonPrimitive?.intOrNull,
            paymentDueDay = obj["payment_due_day"]?.jsonPrimitive?.intOrNull,
            statementDueOverrides = overrides
        )
    }

    @Test
    fun v25Golden_rcbcStatements_shortMonthClamping_andWeekendRollForward() {
        val root = loadGoldenRoot()

        // 1. RCBC 2026-09..2027-01 statements
        val rcbc = root["rcbcStatements"]!!.jsonObject
        val card = parsePaymentMethod(rcbc["card"]!!.jsonObject)
        val expenses = parseExpensesArray(rcbc["expenses"]!!.jsonArray)
        val today = LocalDate.parse(rcbc["todayYmd"]!!.jsonPrimitive.content)

        for (caseEl in rcbc["cases"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val exp = c["expected"]!!.jsonObject
            val stmt = FinanceMath.computeCreditCardStatement(
                card = card,
                statementYear = c["statementYear"]!!.jsonPrimitive.int,
                statementMonth = c["statementMonth"]!!.jsonPrimitive.int,
                expenses = expenses,
                today = today
            )
            assertTrue(stmt.hasBillingCycle)
            assertEquals(exp["statementKey"]!!.jsonPrimitive.content, stmt.statementKey)
            assertEquals(exp["coverageStartYmd"]!!.jsonPrimitive.content, stmt.coverageStartYmd)
            assertEquals(exp["cutoffYmd"]!!.jsonPrimitive.content, stmt.cutoffYmd)
            assertEquals(exp["dueDateYmd"]!!.jsonPrimitive.content, stmt.dueDateYmd)
            assertEquals(exp["isDueEstimated"]!!.jsonPrimitive.boolean, stmt.isDueEstimated)
            assertEquals(exp["isPaid"]!!.jsonPrimitive.boolean, stmt.isPaid)
            assertEquals(exp["status"]!!.jsonPrimitive.content, stmt.status)
            assertEquals(exp["totalAmount"]!!.jsonPrimitive.double, stmt.totalAmount, 1e-6)
            assertEquals(exp["transactionCount"]!!.jsonPrimitive.int, stmt.transactionCount)
        }

        val listed = FinanceMath.listCreditCardStatements(
            card = card,
            anchorYear = 2026,
            anchorMonth = 12,
            expenses = expenses,
            today = today,
            monthsBack = 2,
            monthsForward = 1
        )
        assertEquals(listOf("2026-10", "2026-11", "2026-12", "2027-01"), listed.map { it.statementKey })

        // 2. Short-month cut-off clamping
        for (caseEl in root["shortMonthCutoffClamping"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val label = c["label"]!!.jsonPrimitive.content
            val stmt = FinanceMath.computeCreditCardStatement(
                card = PaymentMethod(
                    id = "pm-clamp",
                    type = "credit",
                    label = label,
                    statementCutoffDay = c["cutoffDay"]!!.jsonPrimitive.int
                ),
                statementYear = c["statementYear"]!!.jsonPrimitive.int,
                statementMonth = c["statementMonth"]!!.jsonPrimitive.int,
                today = LocalDate.of(2027, 1, 15)
            )
            assertEquals(label, c["expectedCoverageStartYmd"]!!.jsonPrimitive.content, stmt.coverageStartYmd)
            assertEquals(label, c["expectedCutoffYmd"]!!.jsonPrimitive.content, stmt.cutoffYmd)
        }

        // 3. Weekend due-date Monday roll-forward & payment_due_day fallback
        for (caseEl in root["weekendDueDateRollForward"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val label = c["label"]!!.jsonPrimitive.content
            val stmt = FinanceMath.computeCreditCardStatement(
                card = parsePaymentMethod(c["card"]!!.jsonObject),
                statementYear = c["statementYear"]!!.jsonPrimitive.int,
                statementMonth = c["statementMonth"]!!.jsonPrimitive.int,
                today = LocalDate.parse(c["todayYmd"]!!.jsonPrimitive.content)
            )
            assertEquals(label, c["expectedDueDateYmd"]!!.jsonPrimitive.content, stmt.dueDateYmd)
            assertEquals(label, c["expectedIsDueEstimated"]!!.jsonPrimitive.boolean, stmt.isDueEstimated)
        }
    }

    @Test
    fun v25Golden_installmentPlans_monthCloseout_billReminders_andWaterfall() {
        val root = loadGoldenRoot()

        // 4. Installment plans
        val instObj = root["installmentPlans"]!!.jsonObject
        val instExp = instObj["expected"]!!.jsonObject
        val instRes = FinanceMath.computeInstallmentPlans(
            allExpenses = parseExpensesArray(instObj["expenses"]!!.jsonArray),
            today = LocalDate.parse(instObj["todayYmd"]!!.jsonPrimitive.content)
        )
        assertEquals(instExp["totalPlans"]!!.jsonPrimitive.int, instRes.plans.size)
        assertEquals(instExp["activeCount"]!!.jsonPrimitive.int, instRes.activeCount)
        assertEquals(instExp["completedCount"]!!.jsonPrimitive.int, instRes.completedPlans.size)
        assertEquals(instExp["totalMonthlyCommitment"]!!.jsonPrimitive.double, instRes.totalMonthlyCommitment, 1e-6)
        assertEquals(instExp["totalRemainingBalance"]!!.jsonPrimitive.double, instRes.totalRemainingBalance, 1e-6)

        val macbook = instRes.plans.first { it.groupId == "grp-macbook" }
        val macExp = instExp["macbook"]!!.jsonObject
        assertEquals(macExp["title"]!!.jsonPrimitive.content, macbook.title)
        assertEquals(macExp["totalMonths"]!!.jsonPrimitive.int, macbook.totalMonths)
        assertEquals(macExp["paidCount"]!!.jsonPrimitive.int, macbook.paidCount)
        assertEquals(macExp["remainingCount"]!!.jsonPrimitive.int, macbook.remainingCount)
        assertEquals(macExp["remainingBalance"]!!.jsonPrimitive.double, macbook.remainingBalance, 1e-6)
        assertEquals(macExp["nextDueDate"]!!.jsonPrimitive.content, macbook.nextDueDate)
        assertEquals(macExp["endDate"]!!.jsonPrimitive.content, macbook.endDate)
        assertFalse(macbook.isLegacyGroup)

        val desk = instRes.plans.first { it.title == "Standing Desk" }
        assertTrue(desk.isLegacyGroup)
        assertEquals(2000.0, desk.remainingBalance, 1e-6)
        assertFalse(instRes.plans.any { it.title == "Not Monthly" })

        // 5. Month Closeout Summary
        val coObj = root["monthCloseout"]!!.jsonObject
        val curIn = coObj["currentInput"]!!.jsonObject
        val prevIn = coObj["prevInput"]!!.jsonObject
        val coToday = LocalDate.parse(coObj["todayYmd"]!!.jsonPrimitive.content)
        val curSettingsObj = curIn["budgetSettings"]!!.jsonObject
        val curTransfers = curIn["bucketTransfers"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            BucketTransfer(
                id = o["id"]!!.jsonPrimitive.content,
                transferDate = o["transfer_date"]!!.jsonPrimitive.content,
                fromBucket = o["from_bucket"]!!.jsonPrimitive.content,
                toBucket = o["to_bucket"]!!.jsonPrimitive.content,
                amount = o["amount"]!!.jsonPrimitive.double
            )
        }
        val curFunds = curIn["sinkingFunds"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            SinkingFund(
                id = o["id"]!!.jsonPrimitive.content,
                name = o["name"]!!.jsonPrimitive.content,
                targetAmount = o["target_amount"]!!.jsonPrimitive.double,
                savedAmount = o["saved_amount"]!!.jsonPrimitive.double,
                targetDate = o["target_date"]!!.jsonPrimitive.content,
                monthlyOverride = o["monthly_override"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull(),
                isActive = o["is_active"]?.jsonPrimitive?.booleanOrNull ?: true
            )
        }
        val curPlan = FinanceMath.computeBudgetPlan(
            year = curIn["year"]!!.jsonPrimitive.int,
            month = curIn["month"]!!.jsonPrimitive.int,
            monthExpenses = parseExpensesArray(curIn["monthExpenses"]!!.jsonArray),
            monthIncome = parseIncomeArray(curIn["monthIncome"]!!.jsonArray),
            recurring = parseRecurringArray(curIn["recurring"]!!.jsonArray),
            budgetSettings = BudgetSettings(
                emergencyMode = curSettingsObj["emergency_mode"]!!.jsonPrimitive.content,
                emergencyValue = curSettingsObj["emergency_value"]!!.jsonPrimitive.double,
                groceryBudget = curSettingsObj["grocery_budget"]!!.jsonPrimitive.double,
                utilitiesBudget = curSettingsObj["utilities_budget"]!!.jsonPrimitive.double
            ),
            sinkingFunds = curFunds,
            bucketTransfers = curTransfers,
            today = coToday
        )
        val prevSettingsObj = prevIn["budgetSettings"]!!.jsonObject
        val prevPlan = FinanceMath.computeBudgetPlan(
            year = prevIn["year"]!!.jsonPrimitive.int,
            month = prevIn["month"]!!.jsonPrimitive.int,
            monthExpenses = parseExpensesArray(prevIn["monthExpenses"]!!.jsonArray),
            monthIncome = parseIncomeArray(prevIn["monthIncome"]!!.jsonArray),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = prevSettingsObj["emergency_mode"]!!.jsonPrimitive.content,
                emergencyValue = prevSettingsObj["emergency_value"]!!.jsonPrimitive.double,
                groceryBudget = prevSettingsObj["grocery_budget"]!!.jsonPrimitive.double,
                utilitiesBudget = prevSettingsObj["utilities_budget"]!!.jsonPrimitive.double
            ),
            today = LocalDate.of(2026, 12, 31)
        )
        val closeout = FinanceMath.computeMonthCloseoutSummary(
            plan = curPlan,
            prevPlan = prevPlan,
            bucketTransfers = curTransfers,
            today = coToday
        )
        val coExp = coObj["expected"]!!.jsonObject
        assertEquals(coExp["unsettledVariableBillCount"]!!.jsonPrimitive.int, closeout.unsettledVariableBillCount)
        assertEquals(coExp["projectedEfRemaining"]!!.jsonPrimitive.double, closeout.projectedEfRemaining, 1e-6)
        val swExp = coExp["sweepableLeftovers"]!!.jsonObject
        assertEquals(swExp["grocery"]!!.jsonPrimitive.double, closeout.sweepableLeftovers.grocery, 1e-6)
        assertEquals(swExp["utilities"]!!.jsonPrimitive.double, closeout.sweepableLeftovers.utilities, 1e-6)
        assertEquals(swExp["wants"]!!.jsonPrimitive.double, closeout.sweepableLeftovers.wants, 1e-6)
        assertEquals(swExp["total"]!!.jsonPrimitive.double, closeout.sweepableLeftovers.total, 1e-6)
        val scExp = coExp["scorecard"]!!.jsonObject
        assertEquals(scExp["income"]!!.jsonPrimitive.double, closeout.scorecard.income, 1e-6)
        assertEquals(scExp["spent"]!!.jsonPrimitive.double, closeout.scorecard.spent, 1e-6)
        assertEquals(scExp["saved"]!!.jsonPrimitive.double, closeout.scorecard.saved, 1e-6)
        assertEquals(scExp["wantsLeft"]!!.jsonPrimitive.double, closeout.scorecard.wantsLeft, 1e-6)
        assertEquals(scExp["prevSpentDelta"]!!.jsonPrimitive.double, closeout.scorecard.prevSpentDelta!!, 1e-6)
        assertEquals(coExp["isReadyToClose"]!!.jsonPrimitive.boolean, closeout.isReadyToClose)

        // 6. Bill reminders (zero pacing warnings)
        val brObj = root["billReminders"]!!.jsonObject
        val reminders = FinanceMath.computeUpcomingBillReminders(
            recurring = parseRecurringArray(brObj["recurring"]!!.jsonArray),
            paymentMethods = brObj["paymentMethods"]!!.jsonArray.map { parsePaymentMethod(it.jsonObject) },
            monthExpenses = parseExpensesArray(brObj["monthExpenses"]!!.jsonArray),
            allExpenses = parseExpensesArray(brObj["allExpenses"]!!.jsonArray),
            variableBillMonths = brObj["variableBillMonths"]!!.jsonArray.map { el ->
                val o = el.jsonObject
                VariableBillMonth(
                    recurringId = o["recurring_id"]!!.jsonPrimitive.content,
                    year = o["year"]!!.jsonPrimitive.int,
                    month = o["month"]!!.jsonPrimitive.int,
                    isSettled = o["is_settled"]!!.jsonPrimitive.boolean
                )
            },
            today = LocalDate.parse(brObj["todayYmd"]!!.jsonPrimitive.content),
            leadDays = brObj["leadDays"]!!.jsonPrimitive.int
        )
        assertEquals(
            brObj["expectedIds"]!!.jsonArray.map { it.jsonPrimitive.content },
            reminders.map { it.id }
        )
        assertEquals(
            brObj["expectedKinds"]!!.jsonArray.map { it.jsonPrimitive.content },
            reminders.map { it.kind }
        )

        // 7. Core budget waterfall golden case
        val wfObj = root["coreBudgetWaterfall"]!!.jsonObject
        val wfIn = wfObj["input"]!!.jsonObject
        val wfExp = wfObj["expected"]!!.jsonObject
        val wfSettings = wfIn["budgetSettings"]!!.jsonObject
        val wfPlan = FinanceMath.computeBudgetPlan(
            year = wfIn["year"]!!.jsonPrimitive.int,
            month = wfIn["month"]!!.jsonPrimitive.int,
            monthExpenses = parseExpensesArray(wfIn["monthExpenses"]!!.jsonArray),
            monthIncome = parseIncomeArray(wfIn["monthIncome"]!!.jsonArray),
            recurring = parseRecurringArray(wfIn["recurring"]!!.jsonArray),
            budgetSettings = BudgetSettings(
                emergencyMode = wfSettings["emergency_mode"]!!.jsonPrimitive.content,
                emergencyValue = wfSettings["emergency_value"]!!.jsonPrimitive.double,
                groceryBudget = wfSettings["grocery_budget"]!!.jsonPrimitive.double,
                utilitiesBudget = wfSettings["utilities_budget"]!!.jsonPrimitive.double
            ),
            sinkingFunds = wfIn["sinkingFunds"]!!.jsonArray.map { el ->
                val o = el.jsonObject
                SinkingFund(
                    id = o["id"]!!.jsonPrimitive.content,
                    name = o["name"]!!.jsonPrimitive.content,
                    targetAmount = o["target_amount"]!!.jsonPrimitive.double,
                    savedAmount = o["saved_amount"]!!.jsonPrimitive.double,
                    targetDate = o["target_date"]!!.jsonPrimitive.content,
                    isActive = o["is_active"]?.jsonPrimitive?.booleanOrNull ?: true
                )
            },
            today = LocalDate.parse(wfIn["todayYmd"]!!.jsonPrimitive.content)
        )
        assertEquals(wfExp["plannedIncome"]!!.jsonPrimitive.double, wfPlan.plannedIncome, 1e-6)
        assertEquals(wfExp["committedEssentials"]!!.jsonPrimitive.double, wfPlan.committedEssentials, 1e-6)
        assertEquals(wfExp["sinkingFundMonthly"]!!.jsonPrimitive.double, wfPlan.sinkingFundMonthly, 1e-6)
        assertEquals(wfExp["groceryBudget"]!!.jsonPrimitive.double, wfPlan.groceryBudget, 1e-6)
        assertEquals(wfExp["utilitiesBudget"]!!.jsonPrimitive.double, wfPlan.utilitiesBudget, 1e-6)
        assertEquals(wfExp["moneyLeftToAllocate"]!!.jsonPrimitive.double, wfPlan.moneyLeftToAllocate, 1e-6)
        assertEquals(wfExp["emergencyAllocation"]!!.jsonPrimitive.double, wfPlan.emergencyAllocation, 1e-6)
        assertEquals(wfExp["wantsAllowance"]!!.jsonPrimitive.double, wfPlan.wantsAllowance, 1e-6)
        assertEquals(wfExp["wantsLeftMonth"]!!.jsonPrimitive.double, wfPlan.wantsLeftMonth, 1e-6)
    }

    @Test
    fun v25DataSafety_csvFormulaInjection_backupJson_andGlobalSearch() {
        assertEquals("'=SUM(A1:A5)", FinanceMath.sanitizeCsvCell("=SUM(A1:A5)"))
        assertEquals("'+cmd|calc", FinanceMath.sanitizeCsvCell("+cmd|calc"))
        assertEquals("'-2+3", FinanceMath.sanitizeCsvCell("-2+3"))
        assertEquals("'@SUM(1+1)", FinanceMath.sanitizeCsvCell("@SUM(1+1)"))
        assertEquals("\"'=1,2\"", FinanceMath.sanitizeCsvCell("=1,2"))
        assertEquals("Grocery Run", FinanceMath.sanitizeCsvCell("Grocery Run"))

        val expenses = listOf(
            Expense(
                id = "e1",
                walletId = "w1",
                categoryId = "c1",
                paymentMethodId = "pm1",
                amount = 185.5,
                description = "=CMD(\"evil\"), coffee",
                expenseDate = "2026-12-05",
                expenseClass = "non_essential",
                installmentIndex = 1,
                installmentTotal = 3
            )
        )
        val income = listOf(
            Income(
                id = "i1",
                walletId = "w1",
                amount = 25000.0,
                description = "+Bonus Pay",
                incomeDate = "2026-12-06",
                budgetAllocation = "split"
            )
        )
        val categories = listOf(Category(id = "c1", name = "Restaurant"))
        val pms = listOf(PaymentMethod(id = "pm1", type = "credit", label = "RCBC Credit Card"))
        val wallets = listOf(Wallet(id = "w1", name = "My Wallet"))

        val csv = FinanceMath.buildTransactionsCsv(expenses, income, categories, pms, wallets)
        val lines = csv.split("\r\n")
        assertEquals(3, lines.size)
        assertTrue(lines[1].contains("'+Bonus Pay"))
        assertTrue(lines[2].contains("\"'=CMD(\"\"evil\"\"), coffee\""))
        assertTrue(lines[2].endsWith(",1/3"))

        val backup = FinanceMath.buildFullBackupJson(
            exportedAt = "2026-12-06T12:00:00Z",
            appVersion = "1.5.0",
            wallets = wallets,
            categories = categories,
            paymentMethods = pms,
            expenses = expenses,
            income = income
        )
        val parsedBackup = goldenJson.parseToJsonElement(backup).jsonObject
        assertEquals(FinanceMath.BACKUP_SCHEMA_VERSION, parsedBackup["schema_version"]!!.jsonPrimitive.content)
        assertEquals(1, parsedBackup["counts"]!!.jsonObject["expenses"]!!.jsonPrimitive.int)

        val searchAll = FinanceMath.searchAllTransactions(
            expenses = expenses,
            income = income,
            categories = categories,
            paymentMethods = pms,
            wallets = wallets,
            query = "bonus"
        )
        assertEquals(1, searchAll.size)
        assertEquals("income", searchAll.first().type)

        val searchByCard = FinanceMath.searchAllTransactions(
            expenses = expenses,
            income = income,
            categories = categories,
            paymentMethods = pms,
            wallets = wallets,
            filters = GlobalSearchFilters(paymentMethodId = "pm1")
        )
        assertEquals(1, searchByCard.size)
        assertEquals("expense", searchByCard.first().type)
    }

    @Test
    fun recurringStartDate_filtersOccurrencesBudgetPlanCashOnHandRemindersNextDateAndSummary() {
        val nullStartMonthly = RecurringTransaction(
            id = "rec-null-start",
            type = "expense",
            amount = 500.0,
            description = "Legacy Monthly",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 10,
            startDate = null,
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
        )
        val futureMonthly = RecurringTransaction(
            id = "rec-future-monthly",
            type = "expense",
            amount = 1000.0,
            description = "Future Rent",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            startDate = "2027-02-01",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
        )
        val sameMonthLaterStartMonthly = RecurringTransaction(
            id = "rec-same-month-later",
            type = "expense",
            amount = 750.0,
            description = "Mid-Month Start",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            startDate = "2027-01-20",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
        )
        val sameMonthActiveMonthly = RecurringTransaction(
            id = "rec-same-month-active",
            type = "income",
            amount = 5000.0,
            description = "Salary",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            startDate = "2027-01-10",
            isActive = true
        )
        val futureFlexibleExpense = RecurringTransaction(
            id = "rec-future-flex-exp",
            type = "expense",
            amount = 300.0,
            description = "Future Flex Expense",
            walletId = "w1",
            frequencyType = "flexible_monthly",
            startDate = "2027-02-01",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        )
        val futureFlexibleIncome = RecurringTransaction(
            id = "rec-future-flex-inc",
            type = "income",
            amount = 2000.0,
            description = "Future Flex Income",
            walletId = "w1",
            frequencyType = "flexible_monthly",
            startDate = "2027-02-01",
            isActive = true
        )
        val futureVariableMonthly = RecurringTransaction(
            id = "rec-future-var-monthly",
            type = "expense",
            amount = 1500.0,
            description = "Future Water Bill",
            walletId = "w1",
            categoryId = "c-water",
            frequencyType = "monthly",
            dayOfMonth = 12,
            startDate = "2027-02-01",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL,
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )
        val futureVariableFlexible = RecurringTransaction(
            id = "rec-future-var-flex",
            type = "expense",
            amount = 800.0,
            description = "Future Flex Bill",
            walletId = "w1",
            categoryId = "c-net",
            frequencyType = "flexible_monthly",
            startDate = "2027-02-01",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL,
            isVariableBill = true,
            spilloverWantsPct = 50.0
        )

        // isRecurringStartedForMonth & getRecurringOccurrencesInMonth
        assertTrue(FinanceMath.isRecurringStartedForMonth(nullStartMonthly, 2027, 1))
        assertEquals(listOf(LocalDate.of(2027, 1, 10)), FinanceMath.getRecurringOccurrencesInMonth(nullStartMonthly, 2027, 1))

        assertFalse(FinanceMath.isRecurringStartedForMonth(futureMonthly, 2027, 1))
        assertTrue(FinanceMath.isRecurringStartedForMonth(futureMonthly, 2027, 2))
        assertEquals(emptyList<LocalDate>(), FinanceMath.getRecurringOccurrencesInMonth(futureMonthly, 2027, 1))
        assertEquals(listOf(LocalDate.of(2027, 2, 5)), FinanceMath.getRecurringOccurrencesInMonth(futureMonthly, 2027, 2))

        // Same month, dayOfMonth (5) < startDate.dayOfMonth (20): started for month, but Jan 5 occurrence is before Jan 20
        assertTrue(FinanceMath.isRecurringStartedForMonth(sameMonthLaterStartMonthly, 2027, 1))
        assertEquals(emptyList<LocalDate>(), FinanceMath.getRecurringOccurrencesInMonth(sameMonthLaterStartMonthly, 2027, 1))
        assertEquals(listOf(LocalDate.of(2027, 2, 5)), FinanceMath.getRecurringOccurrencesInMonth(sameMonthLaterStartMonthly, 2027, 2))

        assertTrue(FinanceMath.isRecurringStartedForMonth(sameMonthActiveMonthly, 2027, 1))
        assertEquals(listOf(LocalDate.of(2027, 1, 15)), FinanceMath.getRecurringOccurrencesInMonth(sameMonthActiveMonthly, 2027, 1))

        val allRules = listOf(
            nullStartMonthly,
            futureMonthly,
            sameMonthLaterStartMonthly,
            sameMonthActiveMonthly,
            futureFlexibleExpense,
            futureFlexibleIncome,
            futureVariableMonthly,
            futureVariableFlexible
        )

        // Calendar projection in Jan 2027 excludes all Feb-start rules and mid-month-later Jan 5 occurrence
        val janProjection = FinanceMath.projectCalendarMonth(allRules, 2027, 1)
        assertEquals(listOf("rec-null-start"), janProjection.projectedExpenses.map { it.recurringId })
        assertEquals(listOf("rec-same-month-active"), janProjection.projectedIncome.map { it.recurringId })
        assertTrue(janProjection.flexibleItems.isEmpty())

        // Budget plan in Jan 2027: only salary (5000) and null-start monthly expense (500) apply
        val janPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = emptyList(),
            recurring = allRules,
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(5000.0, janPlan.plannedIncome, 1e-6)
        assertEquals(500.0, janPlan.committedEssentials, 1e-6)
        assertTrue(janPlan.variableBills.isEmpty())
        assertTrue(janPlan.flexiblePendingItems.isEmpty())

        // Budget plan in Feb 2027 (auto-sweep from Jan 2027): Feb-start variable bills must NOT sweep from Jan 2027!
        val febPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 2,
            monthExpenses = emptyList(),
            monthIncome = emptyList(),
            recurring = allRules,
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                groceryBudget = 0.0,
                utilitiesBudget = 0.0,
                wantsSweepMode = FinanceMath.WANTS_SWEEP_MANUAL
            ),
            allExpenses = emptyList(),
            allIncome = emptyList(),
            today = LocalDate.of(2027, 2, 1)
        )
        assertEquals(7000.0, febPlan.plannedIncome, 1e-6) // 5000 salary + 2000 flex income
        assertEquals(2, febPlan.variableBills.size)
        assertEquals(3, febPlan.flexiblePendingItems.size)
        assertEquals(
            setOf("rec-future-flex-exp", "rec-future-flex-inc", "rec-future-var-flex"),
            febPlan.flexiblePendingItems.mapTo(mutableSetOf()) { it.rule.id }
        )
        assertEquals(0.0, febPlan.priorMonthAutoSweep.billsLeftover, 1e-6)
        assertEquals(0.0, febPlan.priorMonthAutoSweep.total, 1e-6)

        // Cash on Hand (exercises computeUnpostedRecurringForMonthCents) in Jan 2027
        val janCash = FinanceMath.computeCashOnHand(
            income = emptyList(),
            expenses = emptyList(),
            recurringTransactions = allRules,
            selectedYear = 2027,
            selectedMonth = 1,
            nowYear = 2027,
            nowMonth = 1
        )
        assertEquals(5000.0, janCash.thisMonth.unpostedRecurringInflow, 1e-6)
        assertEquals(500.0, janCash.thisMonth.unpostedRecurringOutflow, 1e-6)

        // Upcoming Bill Reminders in Jan 2027: future-start rules do not fire (even with includeFlexible=true or large leadDays)
        val janReminders = FinanceMath.computeUpcomingBillReminders(
            recurring = allRules,
            paymentMethods = emptyList(),
            monthExpenses = emptyList(),
            today = LocalDate.of(2027, 1, 10),
            leadDays = 5,
            includeFlexible = true
        )
        assertEquals(listOf("rec-null-start"), janReminders.mapNotNull { it.ruleId })

        // computeNextRecurringDate
        assertEquals(
            LocalDate.of(2027, 2, 5),
            FinanceMath.computeNextRecurringDate(futureMonthly, LocalDate.of(2027, 1, 10))
        )
        assertEquals(
            LocalDate.of(2027, 2, 5),
            FinanceMath.computeNextRecurringDate(sameMonthLaterStartMonthly, LocalDate.of(2027, 1, 10))
        )
        assertEquals(
            LocalDate.of(2027, 2, 1),
            FinanceMath.computeNextRecurringDate(futureFlexibleExpense, LocalDate.of(2027, 1, 10))
        )

        // computeRecurringSummary: excludes Feb-start rules from Jan 2027 monthly totals,
        // while keeping them eligible for nextItem when no earlier rule exists.
        val janSummary = FinanceMath.computeRecurringSummary(allRules, today = LocalDate.of(2027, 1, 10))
        assertEquals(5000.0, janSummary.monthlyIncome, 1e-6)
        assertEquals(1250.0, janSummary.monthlyExpenses, 1e-6) // 500 + 750 (sameMonthLaterStartMonthly is started for Jan)
        assertEquals("rec-null-start", janSummary.nextItem?.id)
        assertEquals("2027-01-10", janSummary.nextDueDate)

        val futureOnlySummary = FinanceMath.computeRecurringSummary(
            listOf(futureMonthly, futureFlexibleExpense),
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(0.0, futureOnlySummary.monthlyIncome, 1e-6)
        assertEquals(0.0, futureOnlySummary.monthlyExpenses, 1e-6)
        assertEquals("2027-02-01", futureOnlySummary.nextDueDate)
        assertEquals("rec-future-flex-exp", futureOnlySummary.nextItem?.id)
    }

    @Test
    fun computeBudgetPlan_ignoresOrphanSinkingTransfersAndReclassesOrphanSinkingIncome() {
        val activeFund = SinkingFund(
            id = "sf-active",
            name = "Travel Fund",
            targetAmount = 10000.0,
            savedAmount = 1000.0,
            targetDate = "2027-06-01",
            isActive = true
        )
        val incomeList = listOf(
            Income(
                id = "inc-budget",
                walletId = "w1",
                amount = 20000.0,
                description = "Salary",
                incomeDate = "2027-01-05",
                budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
            ),
            Income(
                id = "inc-orphan-sinking",
                walletId = "w1",
                amount = 1200.0,
                description = "Old Fund Bonus",
                incomeDate = "2027-01-08",
                budgetAllocation = FinanceMath.INCOME_ALLOC_SINKING,
                sinkingFundId = "sf-deleted"
            ),
            Income(
                id = "inc-orphan-split",
                walletId = "w1",
                amount = 1000.0,
                description = "Mixed Windfall",
                incomeDate = "2027-01-09",
                budgetAllocation = FinanceMath.INCOME_ALLOC_SPLIT,
                sinkingFundId = "sf-deleted",
                allocationSplits = IncomeAllocationSplits(
                    wants = 400.0,
                    sinking = 600.0,
                    sinkingFundId = "sf-deleted"
                )
            ),
            Income(
                id = "inc-valid-sinking",
                walletId = "w1",
                amount = 500.0,
                description = "Travel Top-up",
                incomeDate = "2027-01-10",
                budgetAllocation = FinanceMath.INCOME_ALLOC_SINKING,
                sinkingFundId = "sf-active"
            )
        )
        val transfers = listOf(
            BucketTransfer(
                id = "tx-orphan-to",
                transferDate = "2027-01-11",
                fromBucket = FinanceMath.BUCKET_EMERGENCY,
                toBucket = FinanceMath.BUCKET_SINKING,
                toSinkingFundId = "sf-deleted",
                amount = 2500.0
            ),
            BucketTransfer(
                id = "tx-orphan-from",
                transferDate = "2027-01-12",
                fromBucket = FinanceMath.BUCKET_SINKING,
                fromSinkingFundId = "sf-deleted",
                toBucket = FinanceMath.BUCKET_WANTS,
                amount = 900.0
            ),
            BucketTransfer(
                id = "tx-valid",
                transferDate = "2027-01-13",
                fromBucket = FinanceMath.BUCKET_EMERGENCY,
                toBucket = FinanceMath.BUCKET_SINKING,
                toSinkingFundId = "sf-active",
                amount = 300.0
            )
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = incomeList,
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 5000.0,
                groceryBudget = 0.0,
                utilitiesBudget = 0.0
            ),
            sinkingFunds = listOf(activeFund),
            allIncome = incomeList,
            allExpenses = emptyList(),
            bucketTransfers = transfers,
            today = LocalDate.of(2027, 1, 15)
        )

        // Only the valid 500 direct sinking and valid 300 transfer count;
        // the 1200 orphaned direct sinking + 600 orphaned split sinking fall back to otherCashTotal (1800)
        assertEquals(500.0, plan.monthDirectSinkingIncome, 1e-6)
        assertEquals(900.0, plan.extraAllocationsTotal, 1e-6) // 400 split wants + 500 valid sinking
        assertEquals(400.0, plan.extraWantsIncome, 1e-6)
        assertEquals(1800.0, plan.otherCashTotal, 1e-6)
        assertEquals(2, plan.otherCashItems.size)

        // Orphaned transfers (2500 out of EF, 900 into Wants) are completely ignored
        assertEquals(0.0, plan.monthWantsTransferNet, 1e-6)
        assertEquals(-300.0, plan.allTimeEfNetTransfer, 1e-6)
        assertEquals(4700.0, plan.settledEmergencyBalance, 1e-6)
        assertEquals(listOf("tx-valid"), plan.monthBucketTransfers.map { it.id })
        assertEquals(listOf("tx-valid"), plan.monthEfTransferItems.map { it.id })

        // Active sinking fund reflects only valid direct (500) + valid transfer (300) + base saved (1000) = 1800
        assertEquals(1, plan.sinkingFundContributions.size)
        assertEquals(500.0, plan.sinkingFundContributions[0].directAdded, 1e-6)
        assertEquals(1800.0, plan.sinkingFundContributions[0].effectiveSaved, 1e-6)
    }

    @Test
    fun recurringEndDate_stopsOccurrencesNextDueBudgetCashRemindersAndSummary() {
        val endedMonthly = RecurringTransaction(
            id = "rec-ended",
            type = "expense",
            amount = 1500.0,
            description = "Old Gym",
            walletId = "w1",
            categoryId = "cat-wants",
            frequencyType = "monthly",
            dayOfMonth = 15,
            startDate = "2026-01-01",
            endDate = "2026-03-31",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        )
        val midMonthEndingInterval = RecurringTransaction(
            id = "rec-interval",
            type = "expense",
            amount = 200.0,
            description = "Passes",
            walletId = "w1",
            categoryId = "cat-ess",
            frequencyType = "interval",
            intervalDays = 10,
            startDate = "2026-04-01",
            endDate = "2026-04-15",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
        )
        val activeIncome = RecurringTransaction(
            id = "rec-salary",
            type = "income",
            amount = 50000.0,
            description = "Salary",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            startDate = "2026-01-01",
            endDate = "2026-12-31",
            isActive = true
        )
        val endedFlexible = RecurringTransaction(
            id = "rec-flex-ended",
            type = "expense",
            amount = 600.0,
            description = "Flex Ended",
            walletId = "w1",
            frequencyType = "flexible_monthly",
            startDate = "2026-01-01",
            endDate = "2026-03-20",
            isActive = true
        )

        // Month-level check
        assertFalse(FinanceMath.isRecurringEndedForMonth(endedMonthly, 2026, 3))
        assertTrue(FinanceMath.isRecurringEndedForMonth(endedMonthly, 2026, 4))
        assertFalse(FinanceMath.isRecurringEndedForMonth(midMonthEndingInterval, 2026, 4))
        assertTrue(FinanceMath.isRecurringEndedForMonth(midMonthEndingInterval, 2026, 5))

        // Occurrence filtering: April 1, April 11 only (April 21 > endDate 2026-04-15)
        assertEquals(emptyList<LocalDate>(), FinanceMath.getRecurringOccurrencesInMonth(endedMonthly, 2026, 4))
        assertEquals(
            listOf(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 11)),
            FinanceMath.getRecurringOccurrencesInMonth(midMonthEndingInterval, 2026, 4)
        )

        // computeNextRecurringDate returns null when past endDate
        assertNull(FinanceMath.computeNextRecurringDate(endedMonthly, LocalDate.of(2026, 4, 1)))
        assertNull(FinanceMath.computeNextRecurringDate(midMonthEndingInterval, LocalDate.of(2026, 4, 12)))
        assertNull(FinanceMath.computeNextRecurringDate(endedFlexible, LocalDate.of(2026, 4, 1)))
        assertEquals(
            LocalDate.of(2026, 4, 15),
            FinanceMath.computeNextRecurringDate(activeIncome, LocalDate.of(2026, 4, 5))
        )

        // Calendar projection excludes ended rules & truncated occurrences
        val calProj = FinanceMath.projectCalendarMonth(
            recurring = listOf(endedMonthly, midMonthEndingInterval, activeIncome, endedFlexible),
            year = 2026,
            month = 4,
            postedExpenses = emptyList(),
            postedIncome = emptyList()
        )
        assertTrue(calProj.projectedExpenses.none { it.recurringId == "rec-ended" })
        assertEquals(
            listOf("2026-04-01", "2026-04-11"),
            calProj.projectedExpenses.filter { it.recurringId == "rec-interval" }.map { it.expenseDate }
        )
        assertTrue(calProj.flexibleItems.none { it.rule.id == "rec-flex-ended" })

        // Summary excludes ended rules in current month
        val summary = FinanceMath.computeRecurringSummary(
            items = listOf(endedMonthly, activeIncome, endedFlexible),
            today = LocalDate.of(2026, 4, 5)
        )
        assertEquals(50000.0, summary.monthlyIncome, 1e-6)
        assertEquals(0.0, summary.monthlyExpenses, 1e-6)
        assertEquals("rec-salary", summary.nextItem?.id)

        // Upcoming reminders exclude ended rule
        val reminders = FinanceMath.computeUpcomingBillReminders(
            recurring = listOf(endedMonthly, midMonthEndingInterval),
            paymentMethods = emptyList(),
            monthExpenses = emptyList(),
            today = LocalDate.of(2026, 4, 5),
            leadDays = 30
        )
        assertTrue(reminders.none { it.ruleId == "rec-ended" })
        assertTrue(reminders.any { it.ruleId == "rec-interval" })

        // Budget plan + Cash on Hand exclude ended rule
        val plan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 4,
            monthExpenses = emptyList(),
            monthIncome = listOf(Income(id = "inc1", amount = 50000.0, incomeDate = "2026-04-01", walletId = "w1")),
            recurring = listOf(endedMonthly, midMonthEndingInterval, activeIncome),
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 0.0,
                groceryBudget = 0.0,
                utilitiesBudget = 0.0
            ),
            sinkingFunds = emptyList(),
            allIncome = listOf(Income(id = "inc1", amount = 50000.0, incomeDate = "2026-04-01", walletId = "w1")),
            allExpenses = emptyList(),
            today = LocalDate.of(2026, 4, 5)
        )
        // Only midMonthEndingInterval (2 x 200 = 400) is essential commitment; endedMonthly (1500) is excluded
        assertEquals(400.0, plan.committedEssentials, 1e-6)
        assertEquals(0.0, plan.nonEssentialRecurringCommitted, 1e-6)
    }

    @Test
    fun sinkingFundExpense_deductsEffectiveSavedAndSkipsWantsGroceryUtilitiesAndAutoSweep() {
        val travelFund = SinkingFund(
            id = "sf-travel",
            name = "Japan Trip",
            targetAmount = 20000.0,
            savedAmount = 12000.0,
            targetDate = "2026-12-31",
            cadence = "one_time",
            isActive = true
        )
        val sfExpense1 = Expense(
            id = "exp-sf-1",
            amount = 3000.0,
            description = "Flight booking",
            expenseDate = "2026-04-10",
            walletId = "w1",
            categoryId = "cat-groc",
            categories = CategorySummaryRef(name = "Groceries"),
            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL,
            sinkingFundId = "sf-travel"
        )
        val normalWants = Expense(
            id = "exp-wants",
            amount = 500.0,
            description = "Dinner",
            expenseDate = "2026-04-12",
            walletId = "w1",
            categoryId = "cat-fun",
            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        )
        val incomeList = listOf(
            Income(id = "inc-1", amount = 30000.0, incomeDate = "2026-04-01", walletId = "w1")
        )
        val allExpenses = listOf(sfExpense1, normalWants)

        assertTrue(FinanceMath.isSinkingFundExpense(sfExpense1))
        assertFalse(FinanceMath.isSinkingFundExpense(normalWants))
        assertFalse(FinanceMath.isGroceryBudgetExpense(sfExpense1, "Groceries"))
        assertFalse(FinanceMath.isUtilitiesBudgetExpense(sfExpense1, "Utilities"))

        val plan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 4,
            monthExpenses = allExpenses,
            monthIncome = incomeList,
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 0.0,
                groceryBudget = 4000.0,
                utilitiesBudget = 2000.0
            ),
            sinkingFunds = listOf(travelFund),
            allIncome = incomeList,
            allExpenses = allExpenses,
            today = LocalDate.of(2026, 4, 15)
        )

        // Effective saved = 12000 - 3000 = 9000; 9 months Apr..Dec -> remaining 11000
        assertEquals(3000.0, plan.monthSinkingFundSpent, 1e-6)
        assertEquals(1, plan.sinkingFundSpentItems.size)
        assertEquals(1, plan.sinkingFundContributions.size)
        val contrib = plan.sinkingFundContributions[0]
        assertEquals(3000.0, contrib.spentFromFund, 1e-6)
        assertEquals(9000.0, contrib.effectiveSaved, 1e-6)
        assertEquals(11000.0, contrib.remainingAmount, 1e-6)

        // Sinking fund expense skipped from Wants, Grocery, Utilities, Essentials, and Auto-Sweep
        assertEquals(500.0, plan.postedNonEssentialExpenses, 1e-6)
        assertEquals(0.0, plan.grocerySpent, 1e-6)
        assertEquals(0.0, plan.utilitiesSpent, 1e-6)
        assertEquals(0.0, plan.priorMonthAutoSweep.total, 1e-6)
        assertEquals(500.0, plan.wantsCommittedAndSpent, 1e-6)

        // Cash on Hand still counts both outflows (30000 - 3500 = 26500)
        val cash = FinanceMath.computeCashOnHand(
            income = incomeList,
            expenses = allExpenses,
            recurringTransactions = emptyList(),
            selectedYear = 2026,
            selectedMonth = 4,
            nowYear = 2026,
            nowMonth = 4
        )
        assertEquals(26500.0, cash.thisMonth.balance, 1e-6)
    }

    @Test
    fun sinkingFund_startDatePastTargetOneTimeAndRollover() {
        val futureFund = SinkingFund(
            id = "sf-future",
            name = "Future Laptop",
            targetAmount = 12000.0,
            savedAmount = 0.0,
            startDate = "2026-07-01",
            targetDate = "2026-12-31",
            cadence = "one_time",
            isActive = true
        )
        val pastOneTimeFund = SinkingFund(
            id = "sf-past",
            name = "Expired Trip",
            targetAmount = 10000.0,
            savedAmount = 4000.0,
            targetDate = "2026-02-28",
            cadence = "one_time",
            isActive = true
        )
        val rollingAnnualFund = SinkingFund(
            id = "sf-annual",
            name = "Car Insurance",
            targetAmount = 12000.0,
            savedAmount = 2000.0,
            targetDate = "2026-03-31",
            cadence = "annual",
            isActive = true
        )

        val plan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 4,
            monthExpenses = emptyList(),
            monthIncome = listOf(Income(id = "inc-1", amount = 50000.0, incomeDate = "2026-04-01", walletId = "w1")),
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 0.0,
                groceryBudget = 0.0,
                utilitiesBudget = 0.0
            ),
            sinkingFunds = listOf(futureFund, pastOneTimeFund, rollingAnnualFund),
            allIncome = listOf(Income(id = "inc-1", amount = 50000.0, incomeDate = "2026-04-01", walletId = "w1")),
            allExpenses = emptyList(),
            today = LocalDate.of(2026, 4, 10)
        )

        val byId = plan.sinkingFundContributions.associateBy { it.fund.id }
        val futureC = byId["sf-future"]!!
        assertTrue(futureC.isNotStartedYet)
        assertFalse(futureC.isPastTarget)
        assertEquals(0.0, futureC.monthlySetAside, 1e-6)

        val pastC = byId["sf-past"]!!
        assertTrue(pastC.isPastTarget)
        assertFalse(pastC.isNotStartedYet)
        assertEquals(0.0, pastC.monthlySetAside, 1e-6)

        val annualC = byId["sf-annual"]!!
        assertFalse(annualC.isPastTarget)
        // Rolled target 2027-03: 12 months Apr 2026..Mar 2027; remaining = 12000 - 2000 = 10000; monthly = 10000 / 12 = 833.33
        assertEquals(2000.0, annualC.effectiveSaved, 1e-6)
        assertEquals(12, annualC.monthsRemaining)
        assertEquals(833.33, annualC.monthlySetAside, 1e-2)
    }

    @Test
    fun computeBudgetForecast_cleanBaselineNextMonthAndMultiMonthWithEfAndRollover() {
        val salary = RecurringTransaction(
            id = "rec-sal",
            type = "income",
            amount = 50000.0,
            description = "Salary",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            startDate = "2026-01-01",
            isActive = true
        )
        val rent = RecurringTransaction(
            id = "rec-rent",
            type = "expense",
            amount = 15000.0,
            description = "Rent",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            startDate = "2026-01-01",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
        )
        val limitedSub = RecurringTransaction(
            id = "rec-sub",
            type = "expense",
            amount = 1000.0,
            description = "Course",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 20,
            startDate = "2026-01-01",
            endDate = "2026-06-30",
            isActive = true,
            expenseClass = FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL
        )
        val delayedSf = SinkingFund(
            id = "sf-delayed",
            name = "Phone",
            targetAmount = 6000.0,
            savedAmount = 0.0,
            startDate = "2026-06-01",
            targetDate = "2026-08-31",
            cadence = "one_time",
            isActive = true
        )
        val rollingSemi = SinkingFund(
            id = "sf-semi",
            name = "HOA",
            targetAmount = 6000.0,
            savedAmount = 0.0,
            targetDate = "2026-05-31",
            cadence = "semi_annual",
            isActive = true
        )
        // Ad-hoc bonus income and ad-hoc expense in April must NOT leak into Next Month forecast
        val aprilIncome = listOf(
            Income(id = "inc-apr", amount = 90000.0, incomeDate = "2026-04-01", walletId = "w1")
        )
        val aprilExpenses = listOf(
            Expense(
                id = "exp-over",
                amount = 12000.0,
                description = "Grocery blowout",
                expenseDate = "2026-04-10",
                walletId = "w1",
                categories = CategorySummaryRef(name = "Groceries"),
                expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL
            )
        )
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 10000.0,
            groceryBudget = 5000.0,
            utilitiesBudget = 3000.0
        )

        // 1. Next Month (May 2026) starting from current month April 2026
        val nextForecast = FinanceMath.computeBudgetForecast(
            startYear = 2026,
            startMonth = 5,
            monthsCount = 1,
            currentYear = 2026,
            currentMonth = 4,
            recurring = listOf(salary, rent, limitedSub),
            budgetSettings = settings,
            sinkingFunds = listOf(delayedSf, rollingSemi),
            allIncome = aprilIncome,
            allExpenses = aprilExpenses
        )
        assertEquals(1, nextForecast.months.size)
        val may = nextForecast.months[0]
        // In April (intervening current month): rollingSemi sets aside 6000/2 = 3000, so entering May saved = 3000;
        // In May (target 2026-05): rollingSemi sets aside remaining 3000/1 = 3000 (and reaches target 6000).
        // delayedSf starts 2026-06 -> 0 in May.
        // May income=50000, ess=15000, sf=3000, groc=5000, util=3000 -> leftToAllocate = 24000
        // EF = 20% of 24000 = 4800; wantsRecurring = 1000 -> wantsAllowance = 24000 - 4800 - 1000 = 18200
        assertEquals(50000.0, may.recurringIncome, 1e-6)
        assertEquals(15000.0, may.essentialCommitments, 1e-6)
        assertEquals(3000.0, may.sinkingFundMonthly, 1e-6)
        assertEquals(5000.0, may.groceryBudget, 1e-6)
        assertEquals(3000.0, may.utilitiesBudget, 1e-6)
        assertEquals(24000.0, may.leftToAllocate, 1e-6)
        assertEquals(4800.0, may.emergencyAllocation, 1e-6)
        assertEquals(1000.0, may.nonEssentialRecurring, 1e-6)
        assertEquals(18200.0, may.wantsAllowance, 1e-6)
        assertFalse(may.isDeficit)
        // startingEfBalance defaults to settled (10000) + May 4800 = 14800
        assertEquals(14800.0, may.projectedEfBalance, 1e-6)

        // 2. Multi-month (6 months: May..Oct 2026) checks startDate activation, rollover, and endDate cutoff
        val sixMonth = FinanceMath.computeBudgetForecast(
            startYear = 2026,
            startMonth = 5,
            monthsCount = 6,
            currentYear = 2026,
            currentMonth = 4,
            recurring = listOf(salary, rent, limitedSub),
            budgetSettings = settings,
            sinkingFunds = listOf(delayedSf, rollingSemi),
            allIncome = aprilIncome,
            allExpenses = aprilExpenses
        )
        assertEquals(6, sixMonth.months.size)
        val june = sixMonth.months[1] // 2026-06: delayedSf activates (6000/3 = 2000), rollingSemi rolls over (saved 6000-6000=0, 6000/6 = 1000) -> sf = 3000; limitedSub still active (1000)
        assertEquals(3000.0, june.sinkingFundMonthly, 1e-6)
        assertEquals(1000.0, june.nonEssentialRecurring, 1e-6)

        val july = sixMonth.months[2] // 2026-07: limitedSub ended 2026-06-30 -> nonEssentialRecurring = 0!
        assertEquals(0.0, july.nonEssentialRecurring, 1e-6)

        val sept = sixMonth.months[4] // 2026-09: delayedSf one_time finished in 2026-08 -> sf = only rollingSemi (1000)
        assertEquals(1000.0, sept.sinkingFundMonthly, 1e-6)
        assertEquals(0, sixMonth.deficitMonthCount)
        assertTrue(sixMonth.endingProjectedEfBalance > 14800.0)
    }

    @Test
    fun reviewParityFixes_projectCalendarIgnoresFundedExpensesAndSimFundPreStartNeverRolls() {
        val flexRule = RecurringTransaction(
            id = "rec-flex",
            type = "expense",
            amount = 1000.0,
            description = "Water Bill",
            walletId = "w1",
            frequencyType = "flexible_monthly",
            startDate = "2026-01-01",
            isActive = true,
            isVariableBill = true
        )
        val schedRule = RecurringTransaction(
            id = "rec-sched",
            type = "expense",
            amount = 2000.0,
            description = "Phone Bill",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 15,
            startDate = "2026-01-01",
            isActive = true
        )
        val sfPaidFlex = Expense(
            id = "exp-sf-flex",
            amount = 1000.0,
            expenseDate = "2026-04-10",
            walletId = "w1",
            variableBillId = "rec-flex",
            sinkingFundId = "sf-1"
        )
        val efPaidSched = Expense(
            id = "exp-ef-sched",
            amount = 2000.0,
            expenseDate = "2026-04-15",
            walletId = "w1",
            recurringId = "rec-sched",
            useEmergencyFund = true
        )
        val cal = FinanceMath.projectCalendarMonth(
            recurring = listOf(flexRule, schedRule),
            year = 2026,
            month = 4,
            postedExpenses = listOf(sfPaidFlex, efPaidSched),
            postedIncome = emptyList()
        )
        val flexPending = cal.flexibleItems.first { it.rule.id == "rec-flex" }
        assertFalse(flexPending.isSettledThisMonth)
        assertEquals(0.0, flexPending.postedThisMonth, 1e-6)
        assertEquals(2000.0, cal.projectedExpenses.first { it.recurringId == "rec-sched" }.amount, 1e-6)

        // Pre-start semi_annual fund whose target_date (2026-03) precedes start_date (2026-07):
        // May/June forecast months must NOT roll over or deduct savedAmount (5000) before July!
        val futureStartSemi = SinkingFund(
            id = "sf-future-semi",
            name = "Semi Future",
            targetAmount = 4000.0,
            savedAmount = 5000.0,
            startDate = "2026-07-01",
            targetDate = "2026-03-31",
            cadence = "semi_annual",
            isActive = true
        )
        val forecast = FinanceMath.computeBudgetForecast(
            startYear = 2026,
            startMonth = 5,
            monthsCount = 3, // May, Jun, Jul
            currentYear = 2026,
            currentMonth = 5,
            recurring = emptyList(),
            budgetSettings = BudgetSettings(
                emergencyMode = "fixed",
                emergencyValue = 0.0,
                emergencyCurrentBalance = 0.0,
                groceryBudget = 0.0,
                utilitiesBudget = 0.0
            ),
            sinkingFunds = listOf(futureStartSemi),
            allIncome = emptyList(),
            allExpenses = emptyList()
        )
        assertEquals(0.0, forecast.months[0].sinkingFundMonthly, 1e-6) // May < Jul
        assertEquals(0.0, forecast.months[1].sinkingFundMonthly, 1e-6) // Jun < Jul
        // In July (ymInt >= startYmInt), rollover deducts 4000 from 5000 -> saved = 1000, rolled target = 2026-09 (3 months Jul..Sep), remaining 3000 / 3 = 1000
        assertEquals(1000.0, forecast.months[2].sinkingFundMonthly, 1e-6)
    }

    @Test
    fun earlyRecurringPay_advancesNextDueSuppressesProjectionAndPreventsBudgetDoubleCount() {
        val rentRule = RecurringTransaction(
            id = "rec-rent",
            type = "expense",
            amount = 12000.0,
            description = "Rent",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            startDate = "2027-01-01",
            lastPostedDate = "2027-02-05",
            expenseClass = "essential"
        )
        val salaryRule = RecurringTransaction(
            id = "rec-sal",
            type = "income",
            amount = 40000.0,
            description = "Salary",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 5,
            startDate = "2027-01-01",
            lastPostedDate = "2027-02-05"
        )
        val biweeklyRule = RecurringTransaction(
            id = "rec-bi",
            type = "expense",
            amount = 2000.0,
            description = "Allowance",
            walletId = "w1",
            frequencyType = "interval",
            startDate = "2027-02-01",
            intervalDays = 14,
            lastPostedDate = "2027-02-01",
            expenseClass = "non_essential"
        )

        // 1. computeNextRecurringDate advances strictly past lastPostedDate (even when paid ahead!)
        val jan28 = LocalDate.of(2027, 1, 28)
        assertEquals(LocalDate.of(2027, 3, 5), FinanceMath.computeNextRecurringDate(rentRule, jan28))
        assertEquals(LocalDate.of(2027, 2, 15), FinanceMath.computeNextRecurringDate(biweeklyRule, LocalDate.of(2027, 2, 1)))

        // 2. computeNextScheduledAfter across monthly, EOM clamping, interval, semi-annual, and endDate
        assertEquals("2027-03-05", FinanceMath.computeNextScheduledAfter(rentRule, "2027-02-05"))
        val eomRule = RecurringTransaction(
            id = "rec-eom",
            type = "expense",
            amount = 1000.0,
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 31,
            endOfMonth = true
        )
        assertEquals("2027-02-28", FinanceMath.computeNextScheduledAfter(eomRule, "2027-01-31"))
        assertEquals("2027-02-15", FinanceMath.computeNextScheduledAfter(biweeklyRule, "2027-02-01"))
        val cappedRule = rentRule.copy(endDate = "2027-02-28")
        assertNull(FinanceMath.computeNextScheduledAfter(cappedRule, "2027-02-05"))

        // 3. projectRecurringForMonth suppresses early-paid Feb 5 via lastPostedDate AND keeps Feb 15 biweekly
        val earlyPaidExpInJan = Expense(
            id = "e-early-rent",
            walletId = "w1",
            amount = 12000.0,
            description = "Rent",
            expenseDate = "2027-01-28",
            isRecurring = true,
            recurringId = "rec-rent",
            recurringOccurrenceDate = "2027-02-05",
            expenseClass = "essential"
        )
        val earlyPaidIncInJan = Income(
            id = "i-early-sal",
            walletId = "w1",
            amount = 40000.0,
            description = "Salary",
            incomeDate = "2027-01-28",
            recurringId = "rec-sal",
            recurringOccurrenceDate = "2027-02-05",
            budgetAllocation = "budget"
        )
        val legacyBiweeklyFirst = Expense(
            id = "e-bi-1",
            walletId = "w1",
            amount = 2000.0,
            description = "Allowance",
            expenseDate = "2027-02-01",
            isRecurring = true,
            recurringId = "rec-bi",
            recurringOccurrenceDate = null
        )

        val (febProjExp, febProjInc) = FinanceMath.projectRecurringForMonth(
            recurring = listOf(rentRule, salaryRule, biweeklyRule),
            year = 2027,
            month = 2,
            postedExpenses = listOf(earlyPaidExpInJan, legacyBiweeklyFirst),
            postedIncome = listOf(earlyPaidIncInJan)
        )
        assertEquals(1, febProjExp.size)
        assertEquals("rec-bi", febProjExp[0].recurringId)
        assertEquals("2027-02-15", febProjExp[0].expenseDate)
        assertEquals(0, febProjInc.size)

        // Also test suppression purely via recurringOccurrenceDate when lastPostedDate is null/old
        val unbumpedRule = rentRule.copy(lastPostedDate = null)
        val (febProjByOcc, _) = FinanceMath.projectRecurringForMonth(
            recurring = listOf(unbumpedRule),
            year = 2027,
            month = 2,
            postedExpenses = listOf(earlyPaidExpInJan),
            postedIncome = emptyList()
        )
        assertEquals(0, febProjByOcc.size)

        // 4. computeBudgetPlan does not double-count early-paid recurring occurrences in Feb
        val febPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 2,
            monthExpenses = listOf(legacyBiweeklyFirst),
            monthIncome = emptyList(),
            recurring = listOf(rentRule, salaryRule, biweeklyRule),
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0, groceryBudget = 0.0),
            today = LocalDate.of(2027, 2, 2),
            allIncome = listOf(earlyPaidIncInJan),
            allExpenses = listOf(earlyPaidExpInJan, legacyBiweeklyFirst)
        )
        assertEquals(0.0, febPlan.unpostedRecurringIncome, 1e-6)
        assertEquals(0.0, febPlan.essentialRecurringUnposted, 1e-6)
        assertEquals(0.0, febPlan.committedEssentials, 1e-6)
        // Only the remaining Feb 15 biweekly occurrence (2000) is committed + Feb 1 posted (2000) = 4000
        assertEquals(2000.0, febPlan.nonEssentialRecurringCommitted, 1e-6)
        assertEquals(2000.0, febPlan.postedNonEssentialExpenses, 1e-6)

        // 5. computeUpcomingBillReminders suppresses already early-paid recurring bills
        val reminders = FinanceMath.computeUpcomingBillReminders(
            recurring = listOf(rentRule, biweeklyRule),
            paymentMethods = emptyList(),
            monthExpenses = listOf(legacyBiweeklyFirst),
            allExpenses = listOf(earlyPaidExpInJan, legacyBiweeklyFirst),
            today = LocalDate.of(2027, 2, 4),
            leadDays = 14
        )
        assertFalse(reminders.any { it.ruleId == "rec-rent" })
        assertTrue(reminders.any { it.ruleId == "rec-bi" && it.dueDateYmd == "2027-02-15" })

        // 6. Regression: stale lastPostedDate with NO posted transaction row must NOT hide Padala or Rent from Budget or Calendar!
        val padalaRule = RecurringTransaction(
            id = "rec-padala-dec",
            type = "income",
            amount = 60000.0,
            description = "Padala",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 1,
            isActive = true,
            lastPostedDate = "2026-12-01"
        )
        val decRentRule = RecurringTransaction(
            id = "rec-rent-dec",
            type = "expense",
            amount = 19000.0,
            description = "Rent",
            walletId = "w1",
            frequencyType = "monthly",
            dayOfMonth = 2,
            expenseClass = FinanceMath.EXPENSE_CLASS_ESSENTIAL,
            isActive = true,
            lastPostedDate = "2026-12-02"
        )
        val decNoRowsPlan = FinanceMath.computeBudgetPlan(
            year = 2026,
            month = 12,
            monthExpenses = emptyList(),
            monthIncome = listOf(
                Income(id = "i-ytb", walletId = "w1", amount = 252.0, incomeDate = "2026-12-07", budgetAllocation = "budget")
            ),
            recurring = listOf(padalaRule, decRentRule),
            budgetSettings = BudgetSettings(emergencyMode = "fixed", emergencyValue = 0.0, groceryBudget = 6500.0, utilitiesBudget = 5000.0),
            today = LocalDate.of(2026, 12, 13),
            allIncome = listOf(
                Income(id = "i-ytb", walletId = "w1", amount = 252.0, incomeDate = "2026-12-07", budgetAllocation = "budget")
            ),
            allExpenses = emptyList()
        )
        assertEquals(60252.0, decNoRowsPlan.plannedIncome, 1e-6)
        assertEquals(19000.0, decNoRowsPlan.essentialRecurringUnposted, 1e-6)
        assertEquals(19000.0, decNoRowsPlan.committedEssentials, 1e-6)

        val decNoRowsProj = FinanceMath.projectCalendarMonth(
            recurring = listOf(padalaRule, decRentRule),
            year = 2026,
            month = 12,
            postedExpenses = emptyList(),
            postedIncome = emptyList()
        )
        assertEquals(1, decNoRowsProj.projectedIncome.size)
        assertEquals(60000.0, decNoRowsProj.projectedIncome[0].amount, 1e-6)
        assertEquals(1, decNoRowsProj.projectedExpenses.size)
        assertEquals(19000.0, decNoRowsProj.projectedExpenses[0].amount, 1e-6)
    }

    @Test
    fun groupSplit_inferRefundAllocation_mapsBucketsAccurately() {
        assertEquals(
            FinanceMath.INCOME_ALLOC_EMERGENCY,
            FinanceMath.inferSplitRefundAllocation(useEmergencyFund = true, categoryName = "Restaurant")
        )
        assertEquals(
            FinanceMath.INCOME_ALLOC_SINKING,
            FinanceMath.inferSplitRefundAllocation(useSinkingFund = true, categoryName = "Grocery")
        )
        assertEquals(
            FinanceMath.INCOME_ALLOC_GROCERY,
            FinanceMath.inferSplitRefundAllocation(categoryName = "Groceries")
        )
        assertEquals(
            FinanceMath.INCOME_ALLOC_UTILITIES,
            FinanceMath.inferSplitRefundAllocation(categoryName = "Bills")
        )
        assertEquals(
            FinanceMath.INCOME_ALLOC_UTILITIES,
            FinanceMath.inferSplitRefundAllocation(categoryName = "Other", isVariableBill = true)
        )
        assertEquals(
            FinanceMath.INCOME_ALLOC_WANTS,
            FinanceMath.inferSplitRefundAllocation(categoryName = "Restaurant")
        )
    }

    @Test
    fun computeGroupSplitDebts_centavoExactGroupAndPeopleModesAndValidation() {
        // 1. 4-way ₱500 GROUP mode with includeMe=true
        val fourWay = FinanceMath.computeGroupSplitDebts(
            totalAmount = 500.0,
            mode = GroupSplitMode.GROUP,
            totalPeople = 4,
            includeMe = true,
            groupName = "Dinner Squad",
            description = "Samgyupsal",
            expenseDate = "2027-02-10",
            dueDate = "2027-02-20",
            refundAllocation = "wants"
        )
        assertTrue(fourWay.isValid)
        assertEquals(50000L, fourWay.totalCents)
        assertEquals(12500L, fourWay.myShareCents)
        assertEquals(37500L, fourWay.othersTotalCents)
        assertEquals(1, fourWay.drafts.size)
        assertEquals("Dinner Squad", fourWay.drafts[0].borrowerName)
        assertEquals(375.0, fourWay.drafts[0].amount, 1e-6)
        assertEquals("Samgyupsal", fourWay.drafts[0].description)
        assertEquals("2027-02-10", fourWay.drafts[0].lentDate)
        assertEquals("2027-02-20", fourWay.drafts[0].dueDate)
        assertTrue(fourWay.drafts[0].defaultTrackAsIncome)
        assertEquals("wants", fourWay.drafts[0].defaultIncomeAllocation)

        // 2. 3-way ₱100 rounding in GROUP mode (includeMe=true): perPerson=33.33, others=66.66, myShare=33.34
        val threeWayGroup = FinanceMath.computeGroupSplitDebts(
            totalAmount = 100.0,
            mode = GroupSplitMode.GROUP,
            totalPeople = 3,
            includeMe = true,
            expenseDate = "2027-02-10"
        )
        assertTrue(threeWayGroup.isValid)
        assertEquals(6666L, threeWayGroup.othersTotalCents)
        assertEquals(3334L, threeWayGroup.myShareCents)
        assertEquals(66.66, threeWayGroup.drafts[0].amount, 1e-6)
        assertEquals("Group Split (2 people)", threeWayGroup.drafts[0].borrowerName)

        // 3. GROUP mode with includeMe=false -> others owe 100%, myShare = 0
        val groupExcludeMe = FinanceMath.computeGroupSplitDebts(
            totalAmount = 100.0,
            mode = GroupSplitMode.GROUP,
            totalPeople = 3,
            includeMe = false,
            groupName = "Friends",
            expenseDate = "2027-02-10"
        )
        assertTrue(groupExcludeMe.isValid)
        assertEquals(10000L, groupExcludeMe.othersTotalCents)
        assertEquals(0L, groupExcludeMe.myShareCents)
        assertEquals(100.0, groupExcludeMe.drafts[0].amount, 1e-6)

        // 4. PEOPLE mode equal split ₱100 3-way with includeMe=true (2 participants + me)
        val peopleIncludeMe = FinanceMath.computeGroupSplitDebts(
            totalAmount = 100.0,
            mode = GroupSplitMode.PEOPLE,
            includeMe = true,
            equalSplit = true,
            participants = listOf(
                GroupSplitParticipantInput("Alice"),
                GroupSplitParticipantInput("Bob")
            ),
            expenseDate = "2027-02-10",
            refundAllocation = "grocery"
        )
        assertTrue(peopleIncludeMe.isValid)
        assertEquals(2, peopleIncludeMe.drafts.size)
        assertEquals(33.33, peopleIncludeMe.drafts[0].amount, 1e-6)
        assertEquals(33.33, peopleIncludeMe.drafts[1].amount, 1e-6)
        assertEquals(6666L, peopleIncludeMe.othersTotalCents)
        assertEquals(3334L, peopleIncludeMe.myShareCents)
        assertEquals("grocery", peopleIncludeMe.drafts[0].defaultIncomeAllocation)

        // 5. PEOPLE mode equal split ₱100 3-way with includeMe=false (remainder +1 centavo to first N)
        val peopleExcludeMe = FinanceMath.computeGroupSplitDebts(
            totalAmount = 100.0,
            mode = GroupSplitMode.PEOPLE,
            includeMe = false,
            equalSplit = true,
            participants = listOf(
                GroupSplitParticipantInput("Alice"),
                GroupSplitParticipantInput("Bob"),
                GroupSplitParticipantInput("Cara")
            ),
            expenseDate = "2027-02-10"
        )
        assertTrue(peopleExcludeMe.isValid)
        assertEquals(3, peopleExcludeMe.drafts.size)
        assertEquals(33.34, peopleExcludeMe.drafts[0].amount, 1e-6)
        assertEquals(33.33, peopleExcludeMe.drafts[1].amount, 1e-6)
        assertEquals(33.33, peopleExcludeMe.drafts[2].amount, 1e-6)
        assertEquals(10000L, peopleExcludeMe.othersTotalCents)
        assertEquals(0L, peopleExcludeMe.myShareCents)

        // 6. PEOPLE mode custom amounts: valid partial split
        val peopleCustom = FinanceMath.computeGroupSplitDebts(
            totalAmount = 500.0,
            mode = GroupSplitMode.PEOPLE,
            includeMe = true,
            equalSplit = false,
            participants = listOf(
                GroupSplitParticipantInput("Alice", 200.50),
                GroupSplitParticipantInput("Bob", 149.50)
            ),
            expenseDate = "2027-02-10"
        )
        assertTrue(peopleCustom.isValid)
        assertEquals(35000L, peopleCustom.othersTotalCents)
        assertEquals(15000L, peopleCustom.myShareCents)
        assertEquals(200.50, peopleCustom.drafts[0].amount, 1e-6)
        assertEquals(149.50, peopleCustom.drafts[1].amount, 1e-6)

        // 7. Validation errors: sum > total, blank name, zero/negative custom amount, invalid total
        val sumExceeds = FinanceMath.computeGroupSplitDebts(
            totalAmount = 300.0,
            mode = GroupSplitMode.PEOPLE,
            equalSplit = false,
            participants = listOf(
                GroupSplitParticipantInput("Alice", 200.0),
                GroupSplitParticipantInput("Bob", 150.0)
            ),
            expenseDate = "2027-02-10"
        )
        assertFalse(sumExceeds.isValid)
        assertNotNull(sumExceeds.error)

        val blankName = FinanceMath.computeGroupSplitDebts(
            totalAmount = 300.0,
            mode = GroupSplitMode.PEOPLE,
            equalSplit = false,
            participants = listOf(GroupSplitParticipantInput("  ", 100.0)),
            expenseDate = "2027-02-10"
        )
        assertFalse(blankName.isValid)

        val nonPositiveCustom = FinanceMath.computeGroupSplitDebts(
            totalAmount = 300.0,
            mode = GroupSplitMode.PEOPLE,
            equalSplit = false,
            participants = listOf(GroupSplitParticipantInput("Alice", 0.0)),
            expenseDate = "2027-02-10"
        )
        assertFalse(nonPositiveCustom.isValid)
    }

    @Test
    fun backupJson_includesDebtsAndKeywordStats_andValidatorHandlesCurrentLegacyAndInvalid() {
        val wallets = listOf(Wallet(id = "w1", name = "Main"))
        val categories = listOf(Category(id = "c1", name = "Restaurant"))
        val pms = listOf(PaymentMethod(id = "pm1", type = "cash", label = "Cash"))
        val expenses = listOf(
            Expense(id = "e1", walletId = "w1", categoryId = "c1", amount = 250.0, description = "Coffee", expenseDate = "2027-01-10")
        )
        val income = listOf(
            Income(id = "i1", walletId = "w1", amount = 50000.0, description = "Salary", incomeDate = "2027-01-01")
        )
        val debts = listOf(
            Debt(id = "d1", borrowerName = "Alice", amount = 500.0, paidAmount = 200.0, lentDate = "2027-01-05", status = "partial")
        )
        val debtPayments = listOf(
            DebtPayment(id = "dp1", debtId = "d1", amount = 200.0, paidDate = "2027-01-08")
        )
        val keywordStats = listOf(
            CategoryKeywordStat(keyword = "coffee", keywordType = "token", categoryId = "c1", hitCount = 3)
        )

        val fullJson = FinanceMath.buildFullBackupJson(
            exportedAt = "2027-01-15T10:00:00Z",
            appVersion = "1.8.0",
            wallets = wallets,
            categories = categories,
            paymentMethods = pms,
            expenses = expenses,
            income = income,
            debts = debts,
            debtPayments = debtPayments,
            categoryKeywordStats = keywordStats
        )

        val parsed = goldenJson.parseToJsonElement(fullJson).jsonObject
        val countsObj = parsed["counts"]!!.jsonObject
        assertEquals(1, countsObj["debts"]!!.jsonPrimitive.int)
        assertEquals(1, countsObj["debt_payments"]!!.jsonPrimitive.int)
        assertEquals(1, countsObj["category_keyword_stats"]!!.jsonPrimitive.int)
        assertEquals(1, parsed["data"]!!.jsonObject["debts"]!!.jsonArray.size)
        assertEquals(1, parsed["data"]!!.jsonObject["debt_payments"]!!.jsonArray.size)
        assertEquals(1, parsed["data"]!!.jsonObject["category_keyword_stats"]!!.jsonArray.size)

        // Default appVersion must not be stale "1.5.0"
        val defaultVerJson = FinanceMath.buildFullBackupJson(exportedAt = "2027-01-15T10:00:00Z")
        val defaultParsed = goldenJson.parseToJsonElement(defaultVerJson).jsonObject
        assertEquals("", defaultParsed["app_version"]!!.jsonPrimitive.content)

        // 1. Validate current full backup
        val validCurrent = FinanceMath.validateBackupJson(fullJson)
        assertTrue(validCurrent.isValid)
        assertEquals(FinanceMath.BACKUP_SCHEMA_VERSION, validCurrent.schemaVersion)
        assertEquals("1.8.0", validCurrent.appVersion)
        assertEquals("2027-01-15T10:00:00Z", validCurrent.exportedAt)
        assertEquals(1, validCurrent.counts["debts"])
        assertEquals(1, validCurrent.counts["debt_payments"])
        assertEquals(1, validCurrent.counts["category_keyword_stats"])
        assertTrue(validCurrent.errors.isEmpty())
        assertTrue(validCurrent.warnings.isEmpty())

        // 2. Validate legacy backup missing debts, debt_payments, category_keyword_stats -> stays valid with warnings & count 0
        val legacyBackup = """
            {
              "schema_version": "2.5.0",
              "app": "WalletWatch",
              "app_version": "1.6.0",
              "exported_at": "2026-12-20T00:00:00Z",
              "data": {
                "wallets": [],
                "categories": [],
                "payment_methods": [],
                "expenses": [{"id": "e1", "amount": 100.0, "expense_date": "2026-12-10"}],
                "income": []
              }
            }
        """.trimIndent()
        val validLegacy = FinanceMath.validateBackupJson(legacyBackup)
        assertTrue(validLegacy.isValid)
        assertEquals(1, validLegacy.counts["expenses"])
        assertEquals(0, validLegacy.counts["debts"])
        assertEquals(0, validLegacy.counts["debt_payments"])
        assertEquals(0, validLegacy.counts["category_keyword_stats"])
        assertTrue(validLegacy.warnings.isNotEmpty())

        // 3. Invalid backups: malformed JSON, empty string, missing schema_version, bad expense row
        assertFalse(FinanceMath.validateBackupJson("").isValid)
        assertFalse(FinanceMath.validateBackupJson("{not valid json").isValid)
        val missingSchema = FinanceMath.validateBackupJson("""{"data":{"wallets":[],"categories":[],"payment_methods":[],"expenses":[],"income":[]}}""")
        assertFalse(missingSchema.isValid)
        assertTrue(missingSchema.errors.any { it.contains("schema_version") })

        val badExpense = FinanceMath.validateBackupJson(
            """{"schema_version":"2.5.0","data":{"wallets":[],"categories":[],"payment_methods":[],"expenses":[{"id":"e1","amount":"bad"}],"income":[]}}"""
        )
        assertFalse(badExpense.isValid)
        assertTrue(badExpense.errors.any { it.contains("Malformed expense row") })
    }

    @Test
    fun v190_priorMonthWantsAutoSweep_modesOddCentavosFixedEfSeparationManualTransferNullIncomeAndForecast() {
        assertEquals(FinanceMath.WANTS_SWEEP_SPLIT_50_50, BudgetSettings().wantsSweepMode)
        assertEquals(FinanceMath.WANTS_SWEEP_SPLIT_50_50, FinanceMath.normalizeWantsSweepMode("split_50_50"))
        assertEquals(FinanceMath.WANTS_SWEEP_EMERGENCY_100, FinanceMath.normalizeWantsSweepMode("  EMERGENCY_100 "))
        assertEquals(FinanceMath.WANTS_SWEEP_WANTS_100, FinanceMath.normalizeWantsSweepMode("wants_100"))
        assertEquals(FinanceMath.WANTS_SWEEP_MANUAL, FinanceMath.normalizeWantsSweepMode("manual"))
        assertEquals(FinanceMath.WANTS_SWEEP_SPLIT_50_50, FinanceMath.normalizeWantsSweepMode("unknown"))
        assertEquals(FinanceMath.WANTS_SWEEP_SPLIT_50_50, FinanceMath.normalizeWantsSweepMode(null))

        // Dec 2026: income 20,000, grocery 5,000, fixed EF 3,000 -> base Wants 12,000
        // Dec expenses: Grocery 4,000 (1,000 leftover), Restaurant 11,899.95 -> Dec unspent Wants = 100.05 (10005 cents)
        val allExpenses = listOf(
            Expense(
                id = "e-dec-groc",
                walletId = "w1",
                amount = 4000.0,
                expenseDate = "2026-12-10",
                categories = CategorySummaryRef("Grocery", "grocery")
            ),
            Expense(
                id = "e-dec-dine",
                walletId = "w1",
                amount = 11899.95,
                expenseDate = "2026-12-15",
                categories = CategorySummaryRef("Restaurant", "restaurant")
            )
        )
        val decIncome = Income(
            id = "i-dec",
            walletId = "w1",
            amount = 20000.0,
            incomeDate = "2026-12-01",
            budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
        )
        val janIncome = Income(
            id = "i-jan",
            walletId = "w1",
            amount = 20000.0,
            incomeDate = "2027-01-01",
            budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
        )
        val allIncome = listOf(decIncome, janIncome)
        val baseSettings = BudgetSettings(
            emergencyMode = "fixed",
            emergencyValue = 3000.0,
            defaultSpilloverWantsPct = 50.0,
            groceryBudget = 5000.0,
            utilitiesBudget = 0.0
        )

        // 1. split_50_50 with odd centavo (100.05 -> 50.03 Wants / 50.02 EF) + fixed EF separation
        val splitPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_SPLIT_50_50),
            today = LocalDate.of(2027, 1, 5),
            allIncome = allIncome,
            allExpenses = allExpenses
        )
        assertEquals(FinanceMath.WANTS_SWEEP_SPLIT_50_50, splitPlan.priorMonthAutoSweep.wantsSweepMode)
        assertEquals(1000.0, splitPlan.priorMonthAutoSweep.groceryLeftover, 1e-6)
        assertEquals(100.05, splitPlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(50.03, splitPlan.priorMonthAutoSweep.wantsToWants, 1e-6)
        assertEquals(50.02, splitPlan.priorMonthAutoSweep.wantsToEmergency, 1e-6)
        assertEquals(1100.05, splitPlan.priorMonthAutoSweep.total, 1e-6)
        assertEquals(550.03, splitPlan.priorMonthAutoSweep.toWants, 1e-6)
        assertEquals(550.02, splitPlan.priorMonthAutoSweep.toEmergency, 1e-6)
        val wantsItem = splitPlan.priorMonthAutoSweep.items.firstOrNull { it.kind == "wants" }
        assertNotNull(wantsItem)
        assertEquals("Unspent Wants (Dec)", wantsItem!!.label)
        assertEquals(100.05, wantsItem.leftover, 1e-6)
        assertEquals(50.03, wantsItem.toWants, 1e-6)
        assertEquals(50.02, wantsItem.toEmergency, 1e-6)
        // Flat EF reserve (3000) stays separate from auto-swept EF (+550.02)
        assertEquals(3000.0, splitPlan.baseEmergencyAllocation, 1e-6)
        assertEquals(3550.02, splitPlan.emergencyAllocation, 1e-6)
        assertEquals(12550.03, splitPlan.wantsAllowance, 1e-6)
        assertTrue(splitPlan.emergencyBreakdown.any { it.kind == "base" && it.label == "Fixed Monthly Reserve" && it.amount == 3000.0 })
        assertTrue(splitPlan.emergencyBreakdown.any { it.kind == "autosweep" && it.label == "Auto-Sweep: Unspent Wants (Dec)" && it.amount == 50.02 })
        assertTrue(splitPlan.wantsAllowanceBreakdown.any { it.kind == "autosweep" && it.label == "Auto-Sweep: Unspent Wants (Dec)" && it.amount == 50.03 })

        // 2. emergency_100: 100% EF, 0 Wants
        val ef100Plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_EMERGENCY_100),
            today = LocalDate.of(2027, 1, 5),
            allIncome = allIncome,
            allExpenses = allExpenses
        )
        assertEquals(FinanceMath.WANTS_SWEEP_EMERGENCY_100, ef100Plan.priorMonthAutoSweep.wantsSweepMode)
        assertEquals(100.05, ef100Plan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(0.0, ef100Plan.priorMonthAutoSweep.wantsToWants, 1e-6)
        assertEquals(100.05, ef100Plan.priorMonthAutoSweep.wantsToEmergency, 1e-6)
        assertEquals(3600.05, ef100Plan.emergencyAllocation, 1e-6)
        assertEquals(12500.0, ef100Plan.wantsAllowance, 1e-6)
        assertTrue(ef100Plan.emergencyBreakdown.any { it.kind == "autosweep" && it.label == "Auto-Sweep: Unspent Wants (Dec)" && it.amount == 100.05 })
        assertFalse(ef100Plan.wantsAllowanceBreakdown.any { it.label == "Auto-Sweep: Unspent Wants (Dec)" })

        // 3. wants_100: 100% Wants, 0 EF
        val wants100Plan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_WANTS_100),
            today = LocalDate.of(2027, 1, 5),
            allIncome = allIncome,
            allExpenses = allExpenses
        )
        assertEquals(FinanceMath.WANTS_SWEEP_WANTS_100, wants100Plan.priorMonthAutoSweep.wantsSweepMode)
        assertEquals(100.05, wants100Plan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(100.05, wants100Plan.priorMonthAutoSweep.wantsToWants, 1e-6)
        assertEquals(0.0, wants100Plan.priorMonthAutoSweep.wantsToEmergency, 1e-6)
        assertEquals(3500.0, wants100Plan.emergencyAllocation, 1e-6)
        assertEquals(12600.05, wants100Plan.wantsAllowance, 1e-6)
        assertFalse(wants100Plan.emergencyBreakdown.any { it.label == "Auto-Sweep: Unspent Wants (Dec)" })

        // 4. manual: skips Wants auto-sweep while Grocery still sweeps
        val manualPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_MANUAL),
            today = LocalDate.of(2027, 1, 5),
            allIncome = allIncome,
            allExpenses = allExpenses
        )
        assertEquals(FinanceMath.WANTS_SWEEP_MANUAL, manualPlan.priorMonthAutoSweep.wantsSweepMode)
        assertEquals(0.0, manualPlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(1000.0, manualPlan.priorMonthAutoSweep.total, 1e-6)
        assertFalse(manualPlan.priorMonthAutoSweep.items.any { it.kind == "wants" })
        assertEquals(3500.0, manualPlan.emergencyAllocation, 1e-6)
        assertEquals(12500.0, manualPlan.wantsAllowance, 1e-6)

        // 5. Manual Close Month wants -> emergency transfer in prevMonth prevents double-counting
        val partialCloseoutPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_SPLIT_50_50),
            today = LocalDate.of(2027, 1, 5),
            allIncome = allIncome,
            allExpenses = allExpenses,
            bucketTransfers = listOf(
                BucketTransfer(
                    id = "bt-dec-close",
                    transferDate = "2026-12-31",
                    fromBucket = FinanceMath.BUCKET_WANTS,
                    toBucket = FinanceMath.BUCKET_EMERGENCY,
                    amount = 60.05
                )
            )
        )
        assertEquals(40.0, partialCloseoutPlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(20.0, partialCloseoutPlan.priorMonthAutoSweep.wantsToWants, 1e-6)
        assertEquals(20.0, partialCloseoutPlan.priorMonthAutoSweep.wantsToEmergency, 1e-6)

        // 6. allIncome == null safely skips Wants auto-sweep while preserving Grocery sweep
        val nullIncomePlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 1,
            monthExpenses = emptyList(),
            monthIncome = listOf(janIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_SPLIT_50_50),
            today = LocalDate.of(2027, 1, 5),
            allIncome = null,
            allExpenses = allExpenses
        )
        assertEquals(0.0, nullIncomePlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(1000.0, nullIncomePlan.priorMonthAutoSweep.groceryLeftover, 1e-6)
        assertEquals(1000.0, nullIncomePlan.priorMonthAutoSweep.total, 1e-6)
        assertFalse(nullIncomePlan.priorMonthAutoSweep.items.any { it.kind == "wants" })

        // 7. Non-recursive single-pass check: Feb sweeps only Jan's own Wants (12,000), not Dec's swept +550.03
        val febIncome = Income(
            id = "i-feb",
            walletId = "w1",
            amount = 20000.0,
            incomeDate = "2027-02-01",
            budgetAllocation = FinanceMath.INCOME_ALLOC_BUDGET
        )
        val febPlan = FinanceMath.computeBudgetPlan(
            year = 2027,
            month = 2,
            monthExpenses = emptyList(),
            monthIncome = listOf(febIncome),
            recurring = emptyList(),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_WANTS_100),
            today = LocalDate.of(2027, 2, 5),
            allIncome = listOf(decIncome, janIncome, febIncome),
            allExpenses = allExpenses
        )
        assertEquals(12000.0, febPlan.priorMonthAutoSweep.wantsLeftover, 1e-6)
        assertEquals(12000.0, febPlan.priorMonthAutoSweep.wantsToWants, 1e-6)

        // 8. computeBudgetForecast continues excluding prior-month auto-sweeps
        val forecast = FinanceMath.computeBudgetForecast(
            startYear = 2027,
            startMonth = 1,
            monthsCount = 1,
            currentYear = 2027,
            currentMonth = 1,
            recurring = listOf(
                RecurringTransaction(
                    id = "r-sal",
                    type = "income",
                    amount = 20000.0,
                    walletId = "w1",
                    frequencyType = "monthly",
                    dayOfMonth = 1,
                    isActive = true
                )
            ),
            budgetSettings = baseSettings.copy(wantsSweepMode = FinanceMath.WANTS_SWEEP_EMERGENCY_100),
            allIncome = allIncome,
            allExpenses = allExpenses
        )
        assertEquals(3000.0, forecast.months[0].emergencyAllocation, 1e-6)
        assertEquals(12000.0, forecast.months[0].wantsAllowance, 1e-6)
    }

    @Test
    fun searchAllTransactions_tieBreaksSameDayByCreatedAtDescBlankLast() {
        val expenses = listOf(
            Expense(
                id = "e-old",
                walletId = "w1",
                amount = 100.0,
                description = "Morning Coffee",
                expenseDate = "2027-01-15",
                createdAt = "2027-01-15T08:00:00Z"
            ),
            Expense(
                id = "e-newest",
                walletId = "w1",
                amount = 250.0,
                description = "Late Dinner",
                expenseDate = "2027-01-15",
                createdAt = "2027-01-15T19:30:00.500Z"
            ),
            Expense(
                id = "e-blank",
                walletId = "w1",
                amount = 50.0,
                description = "Legacy Entry",
                expenseDate = "2027-01-15",
                createdAt = null
            ),
            Expense(
                id = "e-prev-day",
                walletId = "w1",
                amount = 400.0,
                description = "Yesterday Lunch",
                expenseDate = "2027-01-14",
                createdAt = "2027-01-14T23:59:00Z"
            )
        )
        val income = listOf(
            Income(
                id = "i-midday",
                walletId = "w1",
                amount = 1500.0,
                description = "Midday Refund",
                incomeDate = "2027-01-15",
                createdAt = "2027-01-15T20:00:00+08:00" // 12:00:00Z -> between 08:00Z and 19:30Z!
            ),
            Income(
                id = "i-blank",
                walletId = "w1",
                amount = 500.0,
                description = "Legacy Income",
                incomeDate = "2027-01-15",
                createdAt = ""
            )
        )

        val results = FinanceMath.searchAllTransactions(
            expenses = expenses,
            income = income
        )

        assertEquals(
            listOf("exp-e-newest", "inc-i-midday", "exp-e-old", "exp-e-blank", "inc-i-blank", "exp-e-prev-day"),
            results.map { it.id }
        )
        assertEquals("2027-01-15T19:30:00.500Z", results[0].createdAt)
        assertEquals("2027-01-15T20:00:00+08:00", results[1].createdAt)
        assertEquals("", results[3].createdAt)
    }
}
