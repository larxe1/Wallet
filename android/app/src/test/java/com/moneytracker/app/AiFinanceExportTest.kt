package com.moneytracker.app

import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetBreakdownItem
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CashOnHandPeriod
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategorySummaryRef
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.EmergencyFundSpentItem
import com.moneytracker.app.data.model.EmergencySourceItem
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExtraAllocationItem
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.OtherCashItem
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PriorMonthAutoSweep
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundContribution
import com.moneytracker.app.data.model.VariableBillStatus
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.data.model.WantsCategoryItem
import com.moneytracker.app.data.model.WantsTodayItem
import com.moneytracker.app.domain.AiFinanceExport
import com.moneytracker.app.domain.FinanceMath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiFinanceExportTest {

    @Test
    fun buildMarkdownReport_containsAllFifteenSectionsRunwayBucketsAndWindfallDetails() {
        val categories = listOf(
            Category(id = "cat-rent", name = "Rent"),
            Category(id = "cat-groc", name = "Grocery"),
            Category(id = "cat-health", name = "Healthcare"),
            Category(id = "cat-rest", name = "Restaurant"),
            Category(id = "cat-bills", name = "Bills")
        )

        val sinkingFunds = listOf(
            SinkingFund(
                id = "sf-1",
                name = "Japan Trip",
                targetAmount = 60000.0,
                savedAmount = 15000.0,
                targetDate = "2027-06-01",
                isActive = true
            )
        )

        val recurring = listOf(
            RecurringTransaction(
                id = "rec-sal",
                type = "income",
                amount = 50000.0,
                description = "Monthly Salary",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 15,
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-rent",
                type = "expense",
                amount = 12000.0,
                description = "Apartment Rent",
                walletId = "w1",
                categoryId = "cat-rent",
                categories = CategorySummaryRef("Rent"),
                frequencyType = "monthly",
                dayOfMonth = 1,
                expenseClass = "essential",
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-elec",
                type = "expense",
                amount = 4000.0,
                description = "Meralco Electric",
                walletId = "w1",
                categoryId = "cat-bills",
                categories = CategorySummaryRef("Bills"),
                frequencyType = "monthly",
                dayOfMonth = 20,
                expenseClass = "essential",
                isVariableBill = true,
                spilloverWantsPct = 50.0,
                isActive = true
            )
        )

        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 100000.0,
            emergencyTarget = 150000.0,
            defaultSpilloverWantsPct = 50.0,
            groceryBudget = 8000.0
        )

        val cashOnHand = CashOnHandSummary(
            thisMonth = CashOnHandPeriod(
                balance = 30700.0,
                inflow = 55000.0,
                outflow = 24300.0,
                postedInflow = 55000.0,
                postedOutflow = 23500.0,
                unpostedRecurringInflow = 0.0,
                unpostedRecurringOutflow = 800.0,
                hasUnpostedRecurring = true
            ),
            allTime = CashOnHandPeriod(
                balance = 87200.0,
                inflow = 180000.0,
                outflow = 92800.0,
                postedInflow = 180000.0,
                postedOutflow = 92000.0,
                unpostedRecurringInflow = 0.0,
                unpostedRecurringOutflow = 800.0,
                hasUnpostedRecurring = true
            )
        )

        val plan = BudgetPlanSummary(
            year = 2026,
            month = 12,
            plannedIncome = 50000.0,
            postedIncome = 50000.0,
            unpostedRecurringIncome = 0.0,
            otherCashTotal = 1000.0,
            otherCashItems = listOf(
                OtherCashItem(label = "Cash Rebate", amount = 1000.0, date = "2026-12-12", id = "inc-unassigned")
            ),
            extraWantsIncome = 2000.0,
            extraGroceryIncome = 1000.0,
            effectiveGroceryBudget = 9000.0,
            monthDirectEmergencyIncome = 1000.0,
            extraAllocationsTotal = 4000.0,
            extraAllocationItems = listOf(
                ExtraAllocationItem(id = "inc-split", label = "Year-End Freelance (Wants)", amount = 2000.0, target = "wants", date = "2026-12-08"),
                ExtraAllocationItem(id = "inc-split", label = "Year-End Freelance (Grocery)", amount = 1000.0, target = "grocery", date = "2026-12-08"),
                ExtraAllocationItem(id = "inc-split", label = "Year-End Freelance (EF)", amount = 1000.0, target = "emergency", date = "2026-12-08")
            ),
            priorMonthAutoSweep = PriorMonthAutoSweep(
                total = 1000.0,
                toWants = 500.0,
                toEmergency = 500.0,
                groceryLeftover = 1000.0,
                billsLeftover = 0.0
            ),
            allTimeDirectEmergencyIncome = 5000.0,
            monthEmergencyFundSpent = 2000.0,
            allTimeEmergencyFundSpent = 5000.0,
            emergencyFundSpentItems = listOf(
                EmergencyFundSpentItem(
                    id = "exp-ef",
                    label = "Urgent Dental Checkup",
                    categoryName = "Healthcare",
                    amount = 2000.0,
                    date = "2026-12-10"
                )
            ),
            effectiveEmergencyBalance = 100000.0,
            wantsCategoryBreakdown = listOf(
                WantsCategoryItem(categoryName = "Restaurant", amount = 3800.0, count = 2)
            ),
            committedEssentials = 16000.0,
            essentialRecurringUnposted = 0.0,
            essentialVariableBillsReserved = 4000.0,
            postedEssentialExpenses = 12000.0,
            sinkingFundMonthly = 5000.0,
            sinkingFundContributions = listOf(
                SinkingFundContribution(
                    fund = sinkingFunds[0],
                    remainingAmount = 45000.0,
                    monthsRemaining = 7,
                    monthlySetAside = 5000.0,
                    effectiveSaved = 15000.0
                )
            ),
            moneyLeftToAllocate = 21000.0,
            baseEmergencyAllocation = 4200.0,
            emergencyAllocation = 4700.0,
            wantsAllowance = 19300.0,
            nonEssentialRecurringCommitted = 0.0,
            postedNonEssentialExpenses = 3800.0,
            wantsCommittedAndSpent = 3800.0,
            wantsLeftMonth = 15500.0,
            remainingDaysInMonth = 10,
            wantsPerDay = 1550.0,
            wantsPerWeek = 10850.0,
            variableBills = listOf(
                VariableBillStatus(
                    rule = recurring[2],
                    cap = 4000.0,
                    actual = 3200.0,
                    isSettled = false,
                    overage = 0.0,
                    leftover = 0.0,
                    spilloverWantsPct = 50.0,
                    spilloverToWants = 0.0,
                    spilloverToEmergency = 0.0,
                    effectiveReserved = 4000.0,
                    expenseClass = "essential"
                )
            ),
            totalSpilloverToWants = 0.0,
            totalSpilloverToEmergency = 0.0,
            totalVariableBillOverages = 0.0,
            flexiblePendingItems = emptyList(),
            groceryBudget = 8000.0,
            grocerySpent = 4500.0,
            groceryRemaining = 4500.0,
            groceryOverage = 0.0,
            budgetSettings = settings
        )

        val monthIncome = listOf(
            Income(
                id = "inc-sal",
                walletId = "w1",
                amount = 50000.0,
                description = "Monthly Salary",
                incomeDate = "2026-12-15",
                budgetAllocation = "budget"
            ),
            Income(
                id = "inc-split",
                walletId = "w1",
                amount = 4000.0,
                description = "Year-End Freelance",
                incomeDate = "2026-12-08",
                budgetAllocation = "split",
                allocationSplits = IncomeAllocationSplits(
                    wants = 2000.0,
                    grocery = 1000.0,
                    emergency = 1000.0
                )
            ),
            Income(
                id = "inc-unassigned",
                walletId = "w1",
                amount = 1000.0,
                description = "Cash Rebate",
                incomeDate = "2026-12-12",
                budgetAllocation = "exclude"
            )
        )

        val monthExpenses = listOf(
            Expense(
                id = "exp-rent",
                walletId = "w1",
                categoryId = "cat-rent",
                amount = 12000.0,
                description = "Apartment Rent",
                expenseDate = "2026-12-01",
                isRecurring = true,
                recurringId = "rec-rent",
                expenseClass = "essential"
            ),
            Expense(
                id = "exp-elec",
                walletId = "w1",
                categoryId = "cat-bills",
                amount = 3200.0,
                description = "Meralco Dec",
                expenseDate = "2026-12-20",
                variableBillId = "rec-elec",
                expenseClass = "essential"
            ),
            Expense(
                id = "exp-groc",
                walletId = "w1",
                categoryId = "cat-groc",
                amount = 4500.0,
                description = "S&R Groceries",
                expenseDate = "2026-12-05"
            ),
            Expense(
                id = "exp-ef",
                walletId = "w1",
                categoryId = "cat-health",
                amount = 2000.0,
                description = "Urgent Dental Checkup",
                expenseDate = "2026-12-10",
                useEmergencyFund = true
            ),
            Expense(
                id = "exp-dine",
                walletId = "w1",
                categoryId = "cat-rest",
                amount = 3800.0,
                description = "Ramen Night",
                expenseDate = "2026-12-11"
            )
        )

        val md = AiFinanceExport.buildMarkdownReport(
            periodLabel = "December 2026",
            generatedDate = "2026-12-15",
            plan = plan,
            budgetSettings = settings,
            cashOnHand = cashOnHand,
            recurring = recurring,
            sinkingFunds = sinkingFunds,
            monthExpenses = monthExpenses,
            monthIncome = monthIncome,
            categories = categories
        )

        assertTrue(md.contains("# Wallet Watch — Complete AI Financial Report (December 2026)"))
        assertTrue(md.contains("## 1. Dashboard Overview & Key Performance Indicators"))
        assertTrue(md.contains("## 2. Cash on Hand Summary"))
        assertTrue(md.contains("## 3. Monthly Budget Waterfall & Wants Pacing"))
        assertTrue(md.contains("## 4. Month-End Closeout Scorecard & Readiness"))
        assertTrue(md.contains("## 5. Extra, Windfall & Unassigned Income"))
        assertTrue(md.contains("## 6. Emergency Fund Health, Source Attribution & Runway"))
        assertTrue(md.contains("## 7. Category & Payment Method Spending Analysis"))
        assertTrue(md.contains("## 8. Recurring Income, Recurring Expenses & Variable Bills"))
        assertTrue(md.contains("## 9. Credit Card Billing Cycles & Statements"))
        assertTrue(md.contains("## 10. Installment Plans Tracker"))
        assertTrue(md.contains("## 11. Sinking Funds (Active & Paused)"))
        assertTrue(md.contains("## 12. Upcoming Bills & Statement Due Reminders (Next 14 Days)"))
        assertTrue(md.contains("## 13. Selected Month Complete Transactions Ledger"))
        assertTrue(md.contains("## 14. Full Historical Transactions Archive (Other Months)"))
        assertTrue(md.contains("## Suggested Analysis Prompt for AI"))

        assertTrue(md.contains("₱24,000.00"))
        assertTrue(md.contains("4.2 months"))
        assertTrue(md.contains("66.7% funded"))
        assertTrue(md.contains("Urgent Dental Checkup"))

        assertTrue(md.contains("| Healthcare | ₱2,000.00 | 7.8% | 1 | ₱2,000.00 | ₱0.00 | Emergency Fund |"))
        assertTrue(md.contains("| Grocery | ₱4,500.00 | 17.6% | 1 | ₱4,500.00 | ₱0.00 | Grocery Budget |"))
        assertTrue(md.contains("| Restaurant | ₱3,800.00 | 14.9% | 1 | ₱3,800.00 | ₱0.00 | Wants |"))
        assertTrue(md.contains("### Categories Inside Wants"))
        assertTrue(md.contains("| Restaurant | 2 | ₱3,800.00 | 100.0% |"))
        assertTrue(md.contains("Custom Split (Wants ₱2,000.00, Grocery ₱1,000.00, EF ₱1,000.00)"))
        assertTrue(md.contains("Prior-Month Auto-Sweep"))
    }

    @Test
    fun buildMarkdownReport_handlesEmptyInputsAndNegativeBalancesSafely() {
        val emptyMd = AiFinanceExport.buildMarkdownReport(
            periodLabel = "",
            generatedDate = "2026-12-01",
            plan = null,
            budgetSettings = BudgetSettings(groceryBudget = 0.0),
            cashOnHand = CashOnHandSummary(
                thisMonth = CashOnHandPeriod(balance = -500.25),
                allTime = CashOnHandPeriod(balance = 1000.0)
            ),
            recurring = emptyList(),
            sinkingFunds = emptyList(),
            monthExpenses = emptyList(),
            monthIncome = emptyList(),
            categories = emptyList()
        )

        assertTrue(emptyMd.contains("# Wallet Watch — Complete AI Financial Report (Selected Period)"))
        assertTrue(emptyMd.contains("-₱500.25"))
        assertTrue(emptyMd.contains("N/A (₱0.00 monthly essential burn)"))
        assertTrue(emptyMd.contains("No extra, windfall, or unassigned income recorded for this month."))
        assertTrue(emptyMd.contains("No expenses recorded for this month."))
        assertTrue(emptyMd.contains("No active recurring expense rules."))
        assertTrue(emptyMd.contains("No sinking funds configured."))
        assertTrue(emptyMd.contains("## Suggested Analysis Prompt for AI"))
    }

    @Test
    fun buildMarkdownReport_includesUtilitiesSettledVsProjectedEfAndBucketTransfers() {
        val settings = BudgetSettings(
            emergencyMode = "percent",
            emergencyValue = 20.0,
            emergencyCurrentBalance = 50000.0,
            emergencyTarget = 100000.0,
            groceryBudget = 6000.0,
            utilitiesBudget = 3500.0
        )
        val transfer = BucketTransfer(
            id = "bt-1",
            transferDate = "2026-12-08",
            fromBucket = "wants",
            toBucket = "utilities",
            amount = 500.0,
            note = "Cover fiber bill"
        )
        val plan = BudgetPlanSummary(
            year = 2026,
            month = 12,
            plannedIncome = 40000.0,
            postedIncome = 40000.0,
            unpostedRecurringIncome = 0.0,
            committedEssentials = 10000.0,
            essentialRecurringUnposted = 0.0,
            essentialVariableBillsReserved = 0.0,
            postedEssentialExpenses = 10000.0,
            sinkingFundMonthly = 2000.0,
            sinkingFundContributions = emptyList(),
            moneyLeftToAllocate = 18500.0,
            baseEmergencyAllocation = 3700.0,
            emergencyAllocation = 3700.0,
            settledEmergencyBalance = 51000.0,
            effectiveEmergencyBalance = 51000.0,
            monthEfLockedFromPlan = 1000.0,
            monthEmergencyPlanRemaining = 2700.0,
            projectedEmergencyBalance = 53700.0,
            monthBucketTransfers = listOf(transfer),
            groceryBudget = 6000.0,
            effectiveGroceryBudget = 6000.0,
            utilitiesBudget = 3500.0,
            utilitiesBudgetActive = true,
            monthUtilitiesTransferNet = 500.0,
            effectiveUtilitiesBudget = 4000.0,
            utilitiesSpent = 2800.0,
            utilitiesRemaining = 1200.0,
            wantsAllowance = 14300.0,
            nonEssentialRecurringCommitted = 0.0,
            postedNonEssentialExpenses = 0.0,
            wantsCommittedAndSpent = 0.0,
            wantsLeftMonth = 14300.0,
            remainingDaysInMonth = 20,
            wantsPerDay = 715.0,
            wantsPerWeek = 5005.0,
            variableBills = emptyList(),
            totalSpilloverToWants = 0.0,
            totalSpilloverToEmergency = 0.0,
            totalVariableBillOverages = 0.0,
            flexiblePendingItems = emptyList(),
            budgetSettings = settings
        )

        val md = AiFinanceExport.buildMarkdownReport(
            periodLabel = "December 2026",
            generatedDate = "2026-12-12",
            plan = plan,
            budgetSettings = settings,
            cashOnHand = CashOnHandSummary(),
            categories = listOf(Category(id = "cat-u", name = "Utilities")),
            monthExpenses = listOf(
                Expense(
                    id = "e-u",
                    walletId = "w1",
                    categoryId = "cat-u",
                    amount = 2800.0,
                    description = "Converge Fiber",
                    expenseDate = "2026-12-09"
                )
            )
        )

        assertTrue(md.contains("Base Utilities Budget Cap"))
        assertTrue(md.contains("Utilities Budget Cap"))
        assertTrue(md.contains("Settled EF Balance"))
        assertTrue(md.contains("₱51,000.00"))
        assertTrue(md.contains("Projected EF Balance"))
        assertTrue(md.contains("₱53,700.00"))
        assertTrue(md.contains("### Bucket Transfers (This Month)"))
        assertTrue(md.contains("Cover fiber bill"))
        assertTrue(md.contains("| Utilities | ₱2,800.00 | 100.0% | 1 | ₱2,800.00 | ₱0.00 | Utilities Budget |"))
    }

    @Test
    fun buildMarkdownReport_includesDashboardTrendsRecurringPausedStatementsInstallmentsAndHistory() {
        val wallets = listOf(Wallet(id = "w-main", name = "Main Wallet"))
        val categories = listOf(
            Category(id = "cat-rent", name = "Rent"),
            Category(id = "cat-sub", name = "Subscription"),
            Category(id = "cat-rest", name = "Restaurant"),
            Category(id = "cat-tech", name = "Technology")
        )
        val paymentMethods = listOf(
            PaymentMethod(
                id = "pm-rcbc",
                type = "credit",
                label = "Credit • RCBC Visa 1234",
                statementCutoffDay = 8,
                dueDaysAfterCutoff = 25
            ),
            PaymentMethod(id = "pm-cash", type = "cash", label = "GCash")
        )
        val recurring = listOf(
            RecurringTransaction(
                id = "rec-sal",
                type = "income",
                amount = 60000.0,
                description = "Monthly Payroll",
                walletId = "w-main",
                frequencyType = "monthly",
                dayOfMonth = 15,
                lastPostedDate = "2027-02-15",
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-rent",
                type = "expense",
                amount = 15000.0,
                description = "Condo Rent",
                walletId = "w-main",
                categoryId = "cat-rent",
                paymentMethodId = "pm-cash",
                frequencyType = "monthly",
                dayOfMonth = 5,
                expenseClass = "essential",
                lastPostedDate = "2027-02-05",
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-netflix",
                type = "expense",
                amount = 549.0,
                description = "Netflix UHD",
                walletId = "w-main",
                categoryId = "cat-sub",
                paymentMethodId = "pm-rcbc",
                frequencyType = "monthly",
                dayOfMonth = 22,
                expenseClass = "non_essential",
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-domain",
                type = "expense",
                amount = 1200.0,
                description = "Domain Renewal",
                walletId = "w-main",
                categoryId = "cat-tech",
                paymentMethodId = "pm-rcbc",
                frequencyType = "annual",
                startDate = "2026-12-10",
                expenseClass = "non_essential",
                isActive = true
            ),
            RecurringTransaction(
                id = "rec-gym",
                type = "expense",
                amount = 2000.0,
                description = "Old Gym Membership",
                walletId = "w-main",
                categoryId = "cat-sub",
                frequencyType = "monthly",
                dayOfMonth = 10,
                expenseClass = "non_essential",
                isActive = false
            ),
            RecurringTransaction(
                id = "rec-water",
                type = "expense",
                amount = 600.0,
                description = "Maynilad Water",
                walletId = "w-main",
                categoryId = "cat-sub",
                frequencyType = "flexible_monthly",
                expenseClass = "essential",
                isActive = true
            )
        )

        val monthIncome = listOf(
            Income(
                id = "inc-feb",
                walletId = "w-main",
                amount = 60000.0,
                description = "Monthly Payroll",
                incomeDate = "2027-02-15",
                recurringId = "rec-sal",
                budgetAllocation = "budget"
            )
        )
        val monthExpenses = listOf(
            Expense(
                id = "exp-feb-rent",
                walletId = "w-main",
                categoryId = "cat-rent",
                paymentMethodId = "pm-cash",
                amount = 15000.0,
                description = "Condo Rent",
                expenseDate = "2027-02-05",
                isRecurring = true,
                recurringId = "rec-rent",
                expenseClass = "essential"
            ),
            Expense(
                id = "exp-feb-dine",
                walletId = "w-main",
                categoryId = "cat-rest",
                paymentMethodId = "pm-rcbc",
                amount = 2400.0,
                description = "Team Dinner",
                expenseDate = "2027-02-10"
            ),
            Expense(
                id = "exp-feb-inst-2",
                walletId = "w-main",
                categoryId = "cat-tech",
                paymentMethodId = "pm-rcbc",
                amount = 3000.0,
                description = "Monitor (Installment 2/3)",
                expenseDate = "2027-02-02",
                installmentGroupId = "grp-mon",
                installmentIndex = 2,
                installmentTotal = 3
            )
        )
        val allIncome = listOf(
            Income(
                id = "inc-jan",
                walletId = "w-main",
                amount = 60000.0,
                description = "Monthly Payroll Jan",
                incomeDate = "2027-01-15",
                budgetAllocation = "budget"
            )
        ) + monthIncome
        val allExpenses = listOf(
            Expense(
                id = "exp-jan-dine",
                walletId = "w-main",
                categoryId = "cat-rest",
                paymentMethodId = "pm-rcbc",
                amount = 3000.0,
                description = "Jan Bistro",
                expenseDate = "2027-01-12"
            ),
            Expense(
                id = "exp-jan-inst-1",
                walletId = "w-main",
                categoryId = "cat-tech",
                paymentMethodId = "pm-rcbc",
                amount = 3000.0,
                description = "Monitor (Installment 1/3)",
                expenseDate = "2027-01-02",
                installmentGroupId = "grp-mon",
                installmentIndex = 1,
                installmentTotal = 3
            )
        ) + monthExpenses + listOf(
            Expense(
                id = "exp-mar-inst-3",
                walletId = "w-main",
                categoryId = "cat-tech",
                paymentMethodId = "pm-rcbc",
                amount = 3000.0,
                description = "Monitor (Installment 3/3)",
                expenseDate = "2027-03-02",
                installmentGroupId = "grp-mon",
                installmentIndex = 3,
                installmentTotal = 3
            )
        )

        val settings = BudgetSettings(groceryBudget = 8000.0, emergencyMode = "percent", emergencyValue = 20.0)
        val plan = BudgetPlanSummary(
            year = 2027,
            month = 2,
            plannedIncome = 60000.0,
            postedIncome = 60000.0,
            unpostedRecurringIncome = 0.0,
            committedEssentials = 15600.0,
            essentialRecurringUnposted = 600.0,
            essentialVariableBillsReserved = 0.0,
            postedEssentialExpenses = 15000.0,
            sinkingFundMonthly = 0.0,
            sinkingFundContributions = emptyList(),
            moneyLeftToAllocate = 36400.0,
            baseEmergencyAllocation = 7280.0,
            emergencyAllocation = 7280.0,
            wantsAllowance = 29120.0,
            nonEssentialRecurringCommitted = 549.0,
            postedNonEssentialExpenses = 5400.0,
            wantsCommittedAndSpent = 5949.0,
            wantsLeftMonth = 23171.0,
            remainingDaysInMonth = 19,
            wantsPerDay = 1219.53,
            wantsPerWeek = 8536.71,
            todaySafeBudget = 1300.0,
            wantsSpentToday = 2400.0,
            todayWantsRemaining = -1100.0,
            isOverToday = true,
            wantsTodayItems = listOf(WantsTodayItem("Team Dinner", 2400.0, "Restaurant", "2027-02-10")),
            weekSafeBudget = 8500.0,
            wantsSpentThisWeek = 2400.0,
            wantsLeftThisWeek = 6100.0,
            weekStartYmd = "2027-02-08",
            weekEndYmd = "2027-02-14",
            incomeBreakdown = listOf(BudgetBreakdownItem("Monthly Payroll", 60000.0, "posted")),
            essentialBreakdown = listOf(BudgetBreakdownItem("Condo Rent", 15000.0, "posted")),
            wantsAllowanceBreakdown = listOf(BudgetBreakdownItem("Remaining Budget Pool", 29120.0, "base")),
            wantsSpentBreakdown = listOf(BudgetBreakdownItem("Team Dinner", 2400.0, "posted")),
            emergencySourceBreakdown = listOf(
                EmergencySourceItem("Monthly Payroll", 60000.0, 36400.0, 7280.0, "posted", "2027-02-15")
            ),
            variableBills = emptyList(),
            totalSpilloverToWants = 0.0,
            totalSpilloverToEmergency = 0.0,
            totalVariableBillOverages = 0.0,
            flexiblePendingItems = emptyList(),
            budgetSettings = settings
        )

        val md = AiFinanceExport.buildMarkdownReport(
            periodLabel = "February 2027",
            generatedDate = "2027-02-10",
            plan = plan,
            budgetSettings = settings,
            cashOnHand = FinanceMath.computeCashOnHand(
                income = allIncome,
                expenses = allExpenses,
                recurringTransactions = recurring,
                selectedYear = 2027,
                selectedMonth = 2,
                nowYear = 2027,
                nowMonth = 2
            ),
            recurring = recurring,
            monthExpenses = monthExpenses,
            monthIncome = monthIncome,
            categories = categories,
            year = 2027,
            month = 2,
            wallets = wallets,
            paymentMethods = paymentMethods,
            allExpenses = allExpenses,
            allIncome = allIncome,
            includeAllTimeHistory = true
        )

        assertTrue(md.contains("Today's Spending"))
        assertTrue(md.contains("### Wallet Balances"))
        assertTrue(md.contains("### 6-Month Spending Trend & Pace"))
        assertTrue(md.contains("### Multi-Month Cashflow History (All Recorded Months)"))
        assertTrue(md.contains("| 2027-01 | ₱60,000.00 | ₱6,000.00 |"))
        assertTrue(md.contains("### Prior 3-Month Category Averages vs. This Month"))
        assertTrue(md.contains("| Restaurant | ₱1,000.00 | ₱2,400.00 | +₱1,400.00 | +140.0% |"))
        assertTrue(md.contains("Over Today Limit"))
        assertTrue(md.contains("### Waterfall Line-Item Breakdowns"))
        assertTrue(md.contains("### Recurring Cashflow Summary (Normalized Monthly & Annualized)"))
        assertTrue(md.contains("₱15,600.00"))
        assertTrue(md.contains("₱649.00"))
        assertTrue(md.contains("Netflix UHD"))
        assertTrue(md.contains("Domain Renewal"))
        assertTrue(md.contains("Old Gym Membership"))
        assertTrue(md.contains("| Paused |"))
        assertTrue(md.contains("Maynilad Water"))
        assertTrue(md.contains("Pending (Flexible)"))
        assertTrue(md.contains("Credit • RCBC Visa 1234"))
        assertTrue(md.contains("### Spending by Payment Method (This Month & All Time)"))
        assertTrue(md.contains("### Active Installment Plans"))
        assertTrue(md.contains("| Monitor | Technology | Credit • RCBC Visa 1234 | 2/3 paid | ₱3,000.00 | ₱9,000.00 | ₱3,000.00 | 2027-03-02 | 2027-03-02 |"))
        assertTrue(md.contains("Monthly Payroll Jan"))
        assertTrue(md.contains("Jan Bistro"))

        val monthOnlyMd = AiFinanceExport.buildMarkdownReport(
            periodLabel = "February 2027",
            generatedDate = "2027-02-10",
            plan = plan,
            budgetSettings = settings,
            cashOnHand = CashOnHandSummary(),
            recurring = recurring,
            monthExpenses = monthExpenses,
            monthIncome = monthIncome,
            categories = categories,
            year = 2027,
            month = 2,
            wallets = wallets,
            paymentMethods = paymentMethods,
            allExpenses = allExpenses,
            allIncome = allIncome,
            includeAllTimeHistory = false
        )
        assertTrue(monthOnlyMd.contains("Excluded by export option (selected month only)."))
        assertFalse(monthOnlyMd.includes("Monthly Payroll Jan"))
    }

    @Test
    fun buildJsonReport_producesStructuredSchemaWithLedgersAndDebts() {
        val wallets = listOf(Wallet(id = "w1", name = "Main Wallet"))
        val categories = listOf(Category(id = "c1", name = "Restaurant"))
        val monthExpenses = listOf(
            Expense(id = "e1", walletId = "w1", categoryId = "c1", amount = 500.0, description = "Lunch", expenseDate = "2027-02-10")
        )
        val historicalExpenses = listOf(
            Expense(id = "e0", walletId = "w1", categoryId = "c1", amount = 900.0, description = "Jan Dinner", expenseDate = "2027-01-12")
        )
        val debts = listOf(
            Debt(id = "d1", borrowerName = "Alice", amount = 300.0, paidAmount = 100.0, lentDate = "2027-02-01", dueDate = "2027-02-12", status = "partial")
        )

        val fullJsonStr = AiFinanceExport.buildJsonReport(
            periodLabel = "February 2027",
            generatedDate = "2027-02-10",
            plan = null,
            budgetSettings = BudgetSettings(),
            cashOnHand = CashOnHandSummary(),
            monthExpenses = monthExpenses,
            allExpenses = historicalExpenses + monthExpenses,
            categories = categories,
            wallets = wallets,
            debts = debts,
            year = 2027,
            month = 2,
            includeAllTimeHistory = true
        )
        val parsed = Json.parseToJsonElement(fullJsonStr).jsonObject
        assertEquals("2.6.0-ai", parsed["schema_version"]!!.jsonPrimitive.content)
        assertEquals("PHP", parsed["currency"]!!.jsonPrimitive.content)
        assertEquals("February 2027", parsed["period_label"]!!.jsonPrimitive.content)
        assertEquals(1, parsed["debts"]!!.jsonArray.size)
        assertEquals(1, parsed["ledgers"]!!.jsonObject["selected_month_expenses"]!!.jsonArray.size)
        assertEquals(1, parsed["ledgers"]!!.jsonObject["historical_expenses"]!!.jsonArray.size)
        assertTrue(parsed["upcoming_reminders"]!!.jsonArray.any {
            it.jsonObject["kind"]!!.jsonPrimitive.content == "debt_due"
        })

        val monthOnlyJsonStr = AiFinanceExport.buildJsonReport(
            periodLabel = "February 2027",
            generatedDate = "2027-02-10",
            plan = null,
            budgetSettings = BudgetSettings(),
            cashOnHand = CashOnHandSummary(),
            monthExpenses = monthExpenses,
            allExpenses = historicalExpenses + monthExpenses,
            categories = categories,
            wallets = wallets,
            year = 2027,
            month = 2,
            includeAllTimeHistory = false
        )
        val parsedMonthOnly = Json.parseToJsonElement(monthOnlyJsonStr).jsonObject
        assertEquals(0, parsedMonthOnly["ledgers"]!!.jsonObject["historical_expenses"]!!.jsonArray.size)
    }

    @Test
    fun buildPrintHtmlReport_rendersMarkdownTablesAndEscapesXssPayloads() {
        val maliciousMd = """
            # Report <script>alert("xss")</script>

            ## Summary
            - **Note:** <img src=x onerror=alert(1)> & `code`

            > Quoted <iframe src="evil"></iframe>

            | Description | Amount |
            | --- | --- |
            | <script>bad()</script> | ₱500.00 |
        """.trimIndent()

        val html = AiFinanceExport.buildPrintHtmlReport(
            markdown = maliciousMd,
            title = "Finance Report <script>evil()</script>"
        )

        assertTrue(html.contains("<!DOCTYPE html>"))
        assertTrue(html.contains("@media print"))
        assertTrue(html.contains("<table><thead><tr><th>Description</th><th>Amount</th></tr></thead>"))
        assertTrue(html.contains("<strong>Note:</strong>"))
        assertTrue(html.contains("<code>code</code>"))
        assertTrue(html.contains("<blockquote>"))
        // Strict XSS prevention: zero raw script/img/iframe tags
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("<img "))
        assertFalse(html.contains("<iframe"))
        assertTrue(html.contains("&lt;script&gt;alert(&quot;xss&quot;)&lt;/script&gt;"))
        assertTrue(html.contains("&lt;script&gt;evil()&lt;/script&gt;"))
    }
}

private fun String.includes(sub: String): Boolean = this.contains(sub)
