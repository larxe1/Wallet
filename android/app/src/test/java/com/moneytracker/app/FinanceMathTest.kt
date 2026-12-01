package com.moneytracker.app

import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CategorySummaryRef
import com.moneytracker.app.data.model.DashboardTimeframe
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.PaceDeltaTone
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0),
            sinkingFunds = sinkingFunds,
            today = LocalDate.of(2027, 1, 12)
        )

        assertEquals(50000.0, planPct.plannedIncome, 1e-6)
        assertEquals(15000.0, planPct.committedEssentials, 1e-6)
        assertEquals(5000.0, planPct.sinkingFundMonthly, 1e-6)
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
            budgetSettings = BudgetSettings(emergencyMode = "fixed", emergencyValue = 8000.0),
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
        val settings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0)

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
            budgetSettings = BudgetSettings(emergencyMode = "percent", emergencyValue = 20.0),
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
    fun widgetSnapshot_todaySpentJsonRoundtripAndDefaultPrivacyMasked() {
        val defaultSnap = WidgetSnapshot()
        assertTrue(defaultSnap.isPrivacyMasked)
        assertEquals("All Wallets", defaultSnap.displayedWalletName)
        assertEquals(0.0, defaultSnap.todaySpent, 1e-6)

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
            emergencyCurrentBalance = 5000.0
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

        assertEquals(11000.0, plan.committedEssentials, 1e-6)
        assertEquals(2, plan.essentialBreakdown.size)
        assertEquals(1, plan.incomeBreakdown.size)
        assertEquals(45000.0, plan.moneyLeftToAllocate, 1e-6)
        assertEquals(9000.0, plan.emergencyAllocation, 1e-6)
        assertEquals(39000.0, plan.wantsAllowance, 1e-6)
    }
}
