package com.moneytracker.app

import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.CashOnHandPeriod
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategorySummaryRef
import com.moneytracker.app.data.model.EmergencyFundSpentItem
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExtraAllocationItem
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeAllocationSplits
import com.moneytracker.app.data.model.OtherCashItem
import com.moneytracker.app.data.model.PriorMonthAutoSweep
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.data.model.SinkingFundContribution
import com.moneytracker.app.data.model.VariableBillStatus
import com.moneytracker.app.data.model.WantsCategoryItem
import com.moneytracker.app.domain.AiFinanceExport
import org.junit.Assert.assertTrue
import org.junit.Test

class AiFinanceExportTest {

    @Test
    fun buildMarkdownReport_containsAllTenSectionsRunwayBucketsAndWindfallDetails() {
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

        assertTrue(md.contains("# Wallet Watch — AI Financial Snapshot (December 2026)"))
        assertTrue(md.contains("## 1. Cash on Hand Summary"))
        assertTrue(md.contains("## 2. Monthly Budget Waterfall"))
        assertTrue(md.contains("## 3. Extra, Windfall & Unassigned Income"))
        assertTrue(md.contains("## 4. Emergency Fund Health & Runway"))
        assertTrue(md.contains("## 5. Category Spending Breakdown & Bucket Mapping"))
        assertTrue(md.contains("## 6. Recurring Commitments & Variable Bills"))
        assertTrue(md.contains("## 7. Sinking Funds"))
        assertTrue(md.contains("## 8. Month Transactions Ledger"))
        assertTrue(md.contains("## Suggested Prompt for Gemini"))

        assertTrue(md.contains("₱24,000.00"))
        assertTrue(md.contains("4.2 months"))
        assertTrue(md.contains("66.7% funded"))
        assertTrue(md.contains("Urgent Dental Checkup"))

        assertTrue(md.contains("| Healthcare | ₱2,000.00 | 7.8% | 1 | Emergency Fund |"))
        assertTrue(md.contains("| Grocery | ₱4,500.00 | 17.6% | 1 | Grocery Budget |"))
        assertTrue(md.contains("| Restaurant | ₱3,800.00 | 14.9% | 1 | Wants |"))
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

        assertTrue(emptyMd.contains("# Wallet Watch — AI Financial Snapshot (Selected Period)"))
        assertTrue(emptyMd.contains("-₱500.25"))
        assertTrue(emptyMd.contains("N/A (₱0.00 monthly essential burn)"))
        assertTrue(emptyMd.contains("No extra, windfall, or unassigned income recorded for this month."))
        assertTrue(emptyMd.contains("No expenses recorded for this month."))
        assertTrue(emptyMd.contains("No active recurring commitments."))
        assertTrue(emptyMd.contains("No active sinking funds."))
        assertTrue(emptyMd.contains("## Suggested Prompt for Gemini"))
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

        assertTrue(md.contains("Base Utilities / Bills Budget Cap"))
        assertTrue(md.contains("Utilities / Bills Budget Cap"))
        assertTrue(md.contains("Settled EF Balance"))
        assertTrue(md.contains("₱51,000.00"))
        assertTrue(md.contains("Projected EF Balance (After Monthly Plan)"))
        assertTrue(md.contains("₱53,700.00"))
        assertTrue(md.contains("### Bucket Transfers (This Month)"))
        assertTrue(md.contains("Cover fiber bill"))
        assertTrue(md.contains("| Utilities | ₱2,800.00 | 100.0% | 1 | Utilities Budget |"))
    }
}
