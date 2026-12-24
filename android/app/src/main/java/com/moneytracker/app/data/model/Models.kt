package com.moneytracker.app.data.model

import com.moneytracker.app.domain.FinanceMath
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class AuthUser(
    val id: String,
    val email: String? = null
)

@Serializable
data class AuthSession(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("expires_at") val expiresAtEpochSec: Long = 0L,
    val user: AuthUser
)

data class SignUpResult(
    val session: AuthSession?,
    val requiresEmailConfirmation: Boolean
)

@Serializable
data class WalletSummaryRef(
    val name: String,
    val color: String? = null
)

@Serializable
data class CategorySummaryRef(
    val name: String,
    val icon: String? = null
)

@Serializable
data class PaymentMethodSummaryRef(
    val label: String,
    val type: String? = null
)

@Serializable
data class Wallet(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val name: String,
    val color: String = "#28C991",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_default") val isDefault: Boolean = false,
    val balance: Double? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class Category(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val name: String,
    val icon: String = "tag",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("monthly_cap") val monthlyCap: Double? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class StatementDueOverride(
    @SerialName("due_date") val dueDate: String? = null,
    val paid: Boolean = false,
    val estimated: Boolean = false
)

@Serializable
data class PaymentMethod(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val type: String = "cash",
    val identifier: String? = null,
    val label: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("statement_cutoff_day") val statementCutoffDay: Int? = null,
    @SerialName("due_days_after_cutoff") val dueDaysAfterCutoff: Int? = null,
    @SerialName("payment_due_day") val paymentDueDay: Int? = null,
    @SerialName("statement_due_overrides") val statementDueOverrides: Map<String, StatementDueOverride> = emptyMap(),
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class Expense(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    val amount: Double,
    val description: String? = null,
    @SerialName("expense_date") val expenseDate: String,
    @SerialName("is_recurring") val isRecurring: Boolean? = null,
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("recurring_occurrence_date") val recurringOccurrenceDate: String? = null,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("variable_bill_id") val variableBillId: String? = null,
    @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("installment_group_id") val installmentGroupId: String? = null,
    @SerialName("installment_index") val installmentIndex: Int? = null,
    @SerialName("installment_total") val installmentTotal: Int? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null,
    @SerialName("receipt_path") val receiptPath: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val wallets: WalletSummaryRef? = null,
    val categories: CategorySummaryRef? = null,
    @SerialName("payment_methods") val paymentMethods: PaymentMethodSummaryRef? = null,
    @Transient val isProjected: Boolean = false
)

@Serializable
data class IncomeAllocationSplits(
    val wants: Double = 0.0,
    val grocery: Double = 0.0,
    val utilities: Double = 0.0,
    val emergency: Double = 0.0,
    val sinking: Double = 0.0,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("next_month") val nextMonth: Double = 0.0
)

@Serializable
data class Income(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("wallet_id") val walletId: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("income_date") val incomeDate: String,
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("recurring_occurrence_date") val recurringOccurrenceDate: String? = null,
    @SerialName("budget_allocation") val budgetAllocation: String? = null,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("allocation_splits") val allocationSplits: IncomeAllocationSplits? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val wallets: WalletSummaryRef? = null,
    @Transient val isProjected: Boolean = false
)

@Serializable
data class RecurringTransaction(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val type: String = "expense",
    val amount: Double,
    val description: String? = null,
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("frequency_type") val frequencyType: String = "monthly",
    @SerialName("day_of_month") val dayOfMonth: Int? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("interval_days") val intervalDays: Int? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("last_posted_date") val lastPostedDate: String? = null,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("end_of_month") val endOfMonth: Boolean = false,
    @SerialName("is_variable_bill") val isVariableBill: Boolean = false,
    @SerialName("spillover_wants_pct") val spilloverWantsPct: Double = 50.0,
    @SerialName("created_at") val createdAt: String? = null,
    val wallets: WalletSummaryRef? = null,
    val categories: CategorySummaryRef? = null,
    @SerialName("payment_methods") val paymentMethods: PaymentMethodSummaryRef? = null
)

@Serializable
data class BudgetSettings(
    @SerialName("user_id") val userId: String = "",
    @SerialName("emergency_mode") val emergencyMode: String = "percent",
    @SerialName("emergency_value") val emergencyValue: Double = 20.0,
    @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
    @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
    @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
    @SerialName("grocery_budget") val groceryBudget: Double = 8000.0,
    @SerialName("utilities_budget") val utilitiesBudget: Double = 0.0,
    @SerialName("auto_sort_categories") val autoSortCategories: Boolean = true,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("wants_sweep_mode") val wantsSweepMode: String = FinanceMath.WANTS_SWEEP_SPLIT_50_50
)

@Serializable
data class SinkingFund(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val name: String,
    @SerialName("target_amount") val targetAmount: Double,
    @SerialName("saved_amount") val savedAmount: Double = 0.0,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("target_date") val targetDate: String,
    val cadence: String = "one_time",
    @SerialName("monthly_override") val monthlyOverride: Double? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class VariableBillMonth(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("recurring_id") val recurringId: String,
    val year: Int,
    val month: Int,
    @SerialName("is_settled") val isSettled: Boolean = false,
    @SerialName("settled_at") val settledAt: String? = null
)

@Serializable
data class BucketTransfer(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("transfer_date") val transferDate: String,
    @SerialName("from_bucket") val fromBucket: String,
    @SerialName("from_sinking_fund_id") val fromSinkingFundId: String? = null,
    @SerialName("to_bucket") val toBucket: String,
    @SerialName("to_sinking_fund_id") val toSinkingFundId: String? = null,
    val amount: Double,
    val note: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

// --- Mutation Payloads ---

@Serializable
data class WalletInsert(
    @SerialName("user_id") val userId: String,
    val name: String,
    val color: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    val balance: Double = 0.0
)

@Serializable
data class CategoryInsert(
    @SerialName("user_id") val userId: String,
    val name: String,
    val icon: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("monthly_cap") val monthlyCap: Double? = null
)

@Serializable
data class CategoryUpdate(
    val name: String,
    val icon: String,
    @SerialName("monthly_cap") val monthlyCap: Double? = null
)

@Serializable
data class MergeCategoriesResult(
    @SerialName("moved_expenses") val movedExpenses: Int = 0,
    @SerialName("moved_recurring") val movedRecurring: Int = 0
)

data class EntityUsageCount(
    val expensesCount: Int = 0,
    val recurringCount: Int = 0
) {
    val totalCount: Int get() = expensesCount + recurringCount
}

@Serializable
data class PaymentMethodInsert(
    @SerialName("user_id") val userId: String,
    val type: String,
    val label: String,
    val identifier: String? = null,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("statement_cutoff_day") val statementCutoffDay: Int? = null,
    @SerialName("due_days_after_cutoff") val dueDaysAfterCutoff: Int? = null,
    @SerialName("payment_due_day") val paymentDueDay: Int? = null,
    @SerialName("statement_due_overrides") val statementDueOverrides: Map<String, StatementDueOverride>? = null
)

@Serializable
data class PaymentMethodBillingUpdate(
    @SerialName("statement_cutoff_day") val statementCutoffDay: Int? = null,
    @SerialName("due_days_after_cutoff") val dueDaysAfterCutoff: Int? = null,
    @SerialName("payment_due_day") val paymentDueDay: Int? = null,
    @SerialName("statement_due_overrides") val statementDueOverrides: Map<String, StatementDueOverride> = emptyMap()
)

@Serializable
data class ExpenseInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    val amount: Double,
    val description: String? = null,
    @SerialName("expense_date") val expenseDate: String,
    @SerialName("is_recurring") val isRecurring: Boolean? = null,
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("recurring_occurrence_date") val recurringOccurrenceDate: String? = null,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("variable_bill_id") val variableBillId: String? = null,
    @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("installment_group_id") val installmentGroupId: String? = null,
    @SerialName("installment_index") val installmentIndex: Int? = null,
    @SerialName("installment_total") val installmentTotal: Int? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null,
    @SerialName("receipt_path") val receiptPath: String? = null
)

@Serializable
data class ExpenseUpdate(
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    val amount: Double,
    val description: String? = null,
    @SerialName("expense_date") val expenseDate: String,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("variable_bill_id") val variableBillId: String? = null,
    @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("installment_group_id") val installmentGroupId: String? = null,
    @SerialName("installment_index") val installmentIndex: Int? = null,
    @SerialName("installment_total") val installmentTotal: Int? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null,
    @SerialName("receipt_path") val receiptPath: String? = null
)

@Serializable
data class ExpenseBulkUpdate(
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null
)

@Serializable
data class InstallmentGroupUpdate(
    @SerialName("wallet_id") val walletId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    val amount: Double? = null,
    val description: String? = null
)

@Serializable
data class IncomeInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("wallet_id") val walletId: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("income_date") val incomeDate: String,
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("recurring_occurrence_date") val recurringOccurrenceDate: String? = null,
    @SerialName("budget_allocation") val budgetAllocation: String? = null,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("allocation_splits") val allocationSplits: IncomeAllocationSplits? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null
)

@Serializable
data class IncomeUpdate(
    @SerialName("wallet_id") val walletId: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("income_date") val incomeDate: String,
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("recurring_occurrence_date") val recurringOccurrenceDate: String? = null,
    @SerialName("budget_allocation") val budgetAllocation: String? = null,
    @SerialName("sinking_fund_id") val sinkingFundId: String? = null,
    @SerialName("allocation_splits") val allocationSplits: IncomeAllocationSplits? = null
)

@Serializable
data class RecurringInsert(
    @SerialName("user_id") val userId: String,
    val type: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("frequency_type") val frequencyType: String,
    @SerialName("day_of_month") val dayOfMonth: Int? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("interval_days") val intervalDays: Int? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("expense_class") val expenseClass: String = "essential",
    @SerialName("end_of_month") val endOfMonth: Boolean = false,
    @SerialName("is_variable_bill") val isVariableBill: Boolean = false,
    @SerialName("spillover_wants_pct") val spilloverWantsPct: Double = 50.0
)

@Serializable
data class RecurringUpdate(
    val type: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("wallet_id") val walletId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("frequency_type") val frequencyType: String,
    @SerialName("day_of_month") val dayOfMonth: Int? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("interval_days") val intervalDays: Int? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("expense_class") val expenseClass: String = "essential",
    @SerialName("end_of_month") val endOfMonth: Boolean = false,
    @SerialName("is_variable_bill") val isVariableBill: Boolean = false,
    @SerialName("spillover_wants_pct") val spilloverWantsPct: Double = 50.0
)

@Serializable
data class BudgetSettingsUpsert(
    @SerialName("user_id") val userId: String,
    @SerialName("emergency_mode") val emergencyMode: String = "percent",
    @SerialName("emergency_value") val emergencyValue: Double = 20.0,
    @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
    @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
    @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
    @SerialName("grocery_budget") val groceryBudget: Double = 8000.0,
    @SerialName("utilities_budget") val utilitiesBudget: Double = 0.0,
    @SerialName("auto_sort_categories") val autoSortCategories: Boolean = true,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("wants_sweep_mode") val wantsSweepMode: String = FinanceMath.WANTS_SWEEP_SPLIT_50_50
)

@Serializable
data class SinkingFundInsert(
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("target_amount") val targetAmount: Double,
    @SerialName("saved_amount") val savedAmount: Double = 0.0,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("target_date") val targetDate: String,
    val cadence: String = "one_time",
    @SerialName("monthly_override") val monthlyOverride: Double? = null,
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
data class SinkingFundUpdate(
    val name: String,
    @SerialName("target_amount") val targetAmount: Double,
    @SerialName("saved_amount") val savedAmount: Double = 0.0,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("target_date") val targetDate: String,
    val cadence: String = "one_time",
    @SerialName("monthly_override") val monthlyOverride: Double? = null,
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
data class VariableBillMonthUpsert(
    @SerialName("user_id") val userId: String,
    @SerialName("recurring_id") val recurringId: String,
    val year: Int,
    val month: Int,
    @SerialName("is_settled") val isSettled: Boolean,
    @SerialName("settled_at") val settledAt: String? = null
)

@Serializable
data class BucketTransferInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("transfer_date") val transferDate: String,
    @SerialName("from_bucket") val fromBucket: String,
    @SerialName("from_sinking_fund_id") val fromSinkingFundId: String? = null,
    @SerialName("to_bucket") val toBucket: String,
    @SerialName("to_sinking_fund_id") val toSinkingFundId: String? = null,
    val amount: Double,
    val note: String? = null
)

// --- Domain & UI Aggregation Models ---

enum class DashboardTimeframe {
    MONTHLY,
    ANNUAL
}

enum class TransactionSortOrder {
    DATE_DESC,
    DATE_ASC,
    AMOUNT_DESC,
    AMOUNT_ASC
}

enum class PaceDeltaTone {
    UP,
    DOWN,
    NEUTRAL
}

data class CategorySpend(
    val categoryId: String?,
    val name: String,
    val icon: String,
    val totalAmount: Double
)

data class TrendPoint(
    val label: String,
    val total: Double
)

data class CategoryAverage(
    val categoryId: String?,
    val categoryName: String,
    val amount: Double
)

data class WalletDashboardData(
    val wallet: Wallet,
    val expenses: List<CategorySpend>,
    val trendData: List<TrendPoint>,
    val averages: List<CategoryAverage>,
    val totalIncome: Double,
    val totalExpenses: Double,
    val periodIncome: Double = 0.0,
    val periodExpenses: Double = 0.0
) {
    val balance: Double get() = totalIncome - totalExpenses
    val periodNet: Double get() = periodIncome - periodExpenses
}

data class DashboardSummary(
    val walletsData: List<WalletDashboardData>,
    val activeWalletName: String,
    val totalIncome: Double,
    val totalExpenses: Double,
    val allTotalIncome: Double,
    val allTotalExpenses: Double,
    val rawCategorySpends: List<CategorySpend>,
    val filteredCategorySpends: List<CategorySpend>,
    val trendData: List<TrendPoint>,
    val averages: List<CategoryAverage>,
    val periodIncome: Double = 0.0,
    val periodExpenses: Double = 0.0
) {
    val netBalance: Double get() = totalIncome - totalExpenses
    val periodNet: Double get() = periodIncome - periodExpenses
}

data class RecentTxItem(
    val id: String,
    val type: String,
    val amount: Double,
    val description: String,
    val dateStr: String,
    val createdAt: String,
    val categoryIcon: String?,
    val walletName: String
)

data class RecurringSummary(
    val activeCount: Int,
    val totalCount: Int,
    val monthlyIncome: Double,
    val monthlyExpenses: Double,
    val hasInterval: Boolean,
    val nextItem: RecurringTransaction?,
    val nextDueDate: String?
)

data class PaceSummary(
    val latest: Double,
    val previous: Double,
    val deltaPercent: Int?,
    val deltaText: String,
    val deltaTone: PaceDeltaTone
)

data class VariableBillStatus(
    val rule: RecurringTransaction,
    val cap: Double,
    val actual: Double,
    val isSettled: Boolean,
    val overage: Double,
    val leftover: Double,
    val spilloverWantsPct: Double,
    val spilloverToWants: Double,
    val spilloverToEmergency: Double,
    val effectiveReserved: Double,
    val expenseClass: String
)

data class BudgetBreakdownItem(
    val label: String,
    val amount: Double,
    val kind: String = ""
)

data class OtherCashItem(
    val label: String,
    val amount: Double,
    val date: String = "",
    val id: String? = null
)

data class ExtraAllocationItem(
    val id: String? = null,
    val label: String,
    val amount: Double,
    val target: String,
    val date: String = ""
)

data class AutoSweepItem(
    val label: String,
    val leftover: Double,
    val toWants: Double,
    val toEmergency: Double,
    val kind: String = ""
)

data class PriorMonthAutoSweep(
    val total: Double = 0.0,
    val toWants: Double = 0.0,
    val toEmergency: Double = 0.0,
    val groceryLeftover: Double = 0.0,
    val utilitiesLeftover: Double = 0.0,
    val billsLeftover: Double = 0.0,
    val items: List<AutoSweepItem> = emptyList(),
    val wantsLeftover: Double = 0.0,
    val wantsToWants: Double = 0.0,
    val wantsToEmergency: Double = 0.0,
    val wantsSweepMode: String = FinanceMath.WANTS_SWEEP_SPLIT_50_50
)

data class EmergencyFundSpentItem(
    val id: String? = null,
    val label: String,
    val categoryName: String = "",
    val amount: Double,
    val date: String = ""
)

data class EmergencySourceItem(
    val label: String,
    val incomeAmount: Double,
    val allocatableAmount: Double,
    val efAmount: Double,
    val kind: String,
    val date: String? = null
)

data class EmergencyDirectItem(
    val label: String,
    val amount: Double,
    val date: String? = null
)

data class WantsCategoryItem(
    val categoryName: String,
    val amount: Double,
    val count: Int
)

data class WantsTodayItem(
    val label: String,
    val amount: Double,
    val categoryName: String = "Uncategorized",
    val date: String = ""
)

data class SinkingFundSpentItem(
    val id: String? = null,
    val label: String,
    val fundId: String,
    val fundName: String = "",
    val categoryName: String = "",
    val amount: Double,
    val date: String = ""
)

data class SinkingFundContribution(
    val fund: SinkingFund,
    val remainingAmount: Double,
    val monthsRemaining: Int,
    val monthlySetAside: Double,
    val directAdded: Double = 0.0,
    val effectiveSaved: Double = fund.savedAmount,
    val spentFromFund: Double = 0.0,
    val isNotStartedYet: Boolean = false,
    val isPastTarget: Boolean = false
)

data class ForecastMonth(
    val year: Int,
    val month: Int,
    val label: String,
    val recurringIncome: Double = 0.0,
    val essentialCommitments: Double = 0.0,
    val nonEssentialRecurring: Double = 0.0,
    val sinkingFundMonthly: Double = 0.0,
    val groceryBudget: Double = 0.0,
    val utilitiesBudget: Double = 0.0,
    val leftToAllocate: Double = 0.0,
    val emergencyAllocation: Double = 0.0,
    val wantsAllowance: Double = 0.0,
    val wantsPerDay: Double = 0.0,
    val wantsPerWeek: Double = 0.0,
    val projectedEfBalance: Double = 0.0,
    val isDeficit: Boolean = false,
    val incomeItems: List<BudgetBreakdownItem> = emptyList(),
    val essentialItems: List<BudgetBreakdownItem> = emptyList(),
    val sinkingItems: List<BudgetBreakdownItem> = emptyList(),
    val wantsRecurringItems: List<BudgetBreakdownItem> = emptyList()
)

data class BudgetForecast(
    val startYear: Int,
    val startMonth: Int,
    val monthsCount: Int,
    val months: List<ForecastMonth> = emptyList(),
    val averageWantsAllowance: Double = 0.0,
    val lowestWantsMonth: ForecastMonth? = null,
    val deficitMonthCount: Int = 0,
    val endingProjectedEfBalance: Double = 0.0
)

data class FlexiblePendingItem(
    val rule: RecurringTransaction,
    val postedThisMonth: Double,
    val isSettledThisMonth: Boolean
)

data class CalendarMonthProjection(
    val projectedExpenses: List<Expense>,
    val projectedIncome: List<Income>,
    val flexibleItems: List<FlexiblePendingItem>
)

data class BudgetPlanSummary(
    val year: Int,
    val month: Int,
    val plannedIncome: Double,
    val postedIncome: Double,
    val unpostedRecurringIncome: Double,
    val otherCashTotal: Double = 0.0,
    val otherCashItems: List<OtherCashItem> = emptyList(),
    val extraWantsIncome: Double = 0.0,
    val extraGroceryIncome: Double = 0.0,
    val effectiveGroceryBudget: Double = 0.0,
    val directGroceryItems: List<BudgetBreakdownItem> = emptyList(),
    val monthDirectEmergencyIncome: Double = 0.0,
    val monthDirectSinkingIncome: Double = 0.0,
    val savedForNextMonth: Double = 0.0,
    val priorMonthCarryover: Double = 0.0,
    val extraAllocationsTotal: Double = 0.0,
    val extraAllocationItems: List<ExtraAllocationItem> = emptyList(),
    val priorMonthAutoSweep: PriorMonthAutoSweep = PriorMonthAutoSweep(),
    val allTimeDirectEmergencyIncome: Double = 0.0,
    val monthEmergencyFundSpent: Double = 0.0,
    val allTimeEmergencyFundSpent: Double = 0.0,
    val emergencyFundSpentItems: List<EmergencyFundSpentItem> = emptyList(),
    val effectiveEmergencyBalance: Double = 0.0,
    val settledEmergencyBalance: Double = 0.0,
    val monthEfLockedFromPlan: Double = 0.0,
    val monthEmergencyPlanRemaining: Double = 0.0,
    val projectedEmergencyBalance: Double = 0.0,
    val allTimeEfNetTransfer: Double = 0.0,
    val monthEfTransferItems: List<BucketTransfer> = emptyList(),
    val monthBucketTransfers: List<BucketTransfer> = emptyList(),
    val extraUtilitiesIncome: Double = 0.0,
    val directUtilitiesItems: List<BudgetBreakdownItem> = emptyList(),
    val monthUtilitiesTransferNet: Double = 0.0,
    val effectiveUtilitiesBudget: Double = 0.0,
    val utilitiesBudget: Double = 0.0,
    val utilitiesBudgetActive: Boolean = false,
    val utilitiesSpent: Double = 0.0,
    val utilitiesRemaining: Double = 0.0,
    val utilitiesOverage: Double = 0.0,
    val utilitiesSpentItems: List<BudgetBreakdownItem> = emptyList(),
    val monthGroceryTransferNet: Double = 0.0,
    val monthWantsTransferNet: Double = 0.0,
    val wantsCategoryBreakdown: List<WantsCategoryItem> = emptyList(),
    val committedEssentials: Double,
    val essentialRecurringUnposted: Double,
    val essentialVariableBillsReserved: Double,
    val postedEssentialExpenses: Double,
    val sinkingFundMonthly: Double,
    val sinkingFundContributions: List<SinkingFundContribution>,
    val moneyLeftToAllocate: Double,
    val baseEmergencyAllocation: Double,
    val emergencyAllocation: Double,
    val wantsAllowance: Double,
    val nonEssentialRecurringCommitted: Double,
    val postedNonEssentialExpenses: Double,
    val wantsCommittedAndSpent: Double,
    val wantsLeftMonth: Double,
    val remainingDaysInMonth: Int,
    val wantsPerDay: Double,
    val wantsPerWeek: Double,
    val isCurrentMonth: Boolean = false,
    val remainingDaysAfterToday: Int = 0,
    val wantsSpentToday: Double = 0.0,
    val todaySafeBudget: Double = 0.0,
    val todayWantsRemaining: Double = 0.0,
    val isOverToday: Boolean = false,
    val wantsTodayItems: List<WantsTodayItem> = emptyList(),
    val wantsSpentThisWeek: Double = 0.0,
    val weekSafeBudget: Double = 0.0,
    val wantsLeftThisWeek: Double = 0.0,
    val isOverThisWeek: Boolean = false,
    val weekStartYmd: String = "",
    val weekEndYmd: String = "",
    val weekDaysInMonth: Int = 0,
    val wantsPerDayAfterToday: Double = 0.0,
    val variableBills: List<VariableBillStatus>,
    val totalSpilloverToWants: Double,
    val totalSpilloverToEmergency: Double,
    val totalVariableBillOverages: Double,
    val flexiblePendingItems: List<FlexiblePendingItem>,
    val incomeBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val essentialBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val sinkingBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val emergencyBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val emergencySourceBreakdown: List<EmergencySourceItem> = emptyList(),
    val emergencyDirectItems: List<EmergencyDirectItem> = emptyList(),
    val wantsAllowanceBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val wantsSpentBreakdown: List<BudgetBreakdownItem> = emptyList(),
    val groceryBudget: Double = 0.0,
    val grocerySpent: Double = 0.0,
    val groceryRemaining: Double = 0.0,
    val groceryOverage: Double = 0.0,
    val monthSinkingFundSpent: Double = 0.0,
    val sinkingFundSpentItems: List<SinkingFundSpentItem> = emptyList(),
    val budgetSettings: BudgetSettings
)

data class CashOnHandPeriod(
    val balance: Double = 0.0,
    val inflow: Double = 0.0,
    val outflow: Double = 0.0,
    val postedInflow: Double = 0.0,
    val postedOutflow: Double = 0.0,
    val unpostedRecurringInflow: Double = 0.0,
    val unpostedRecurringOutflow: Double = 0.0,
    val hasUnpostedRecurring: Boolean = false
)

data class CashOnHandSummary(
    val thisMonth: CashOnHandPeriod = CashOnHandPeriod(),
    val allTime: CashOnHandPeriod = CashOnHandPeriod()
)

// --- v2.5 Offline Queue, Bill Reminders, Credit Card Statements, Installments & Closeout ---

@Serializable
data class PendingTransaction(
    val id: String,
    val clientRequestId: String,
    val type: String, // "expense" | "income"
    val expenseInsert: ExpenseInsert? = null,
    val incomeInsert: IncomeInsert? = null,
    val createdAtIso: String,
    val attempts: Int = 0,
    val lastError: String? = null
)

@Serializable
data class BillReminderSettings(
    val enabled: Boolean = false,
    val leadDays: Int = 2,
    val includeFlexible: Boolean = false,
    val hourOfDay: Int = 9,
    val minute: Int = 0
)

data class CreditCardStatement(
    val cardId: String,
    val cardLabel: String,
    val statementYear: Int,
    val statementMonth: Int,
    val statementKey: String,
    val label: String,
    val hasBillingCycle: Boolean,
    val cutoffDay: Int? = null,
    val coverageStartYmd: String? = null,
    val cutoffYmd: String? = null,
    val dueDateYmd: String? = null,
    val isDueEstimated: Boolean = false,
    val isPaid: Boolean = false,
    val status: String = "unconfigured", // "paid" | "overdue" | "statement_closed" | "open_cycle" | "unconfigured"
    val daysUntilCutoff: Int? = null,
    val daysUntilDue: Int? = null,
    val totalAmount: Double = 0.0,
    val transactionCount: Int = 0,
    val transactions: List<Expense> = emptyList(),
    val override: StatementDueOverride? = null
)

data class InstallmentPlan(
    val groupId: String,
    val title: String,
    val totalMonths: Int,
    val paidCount: Int,
    val remainingCount: Int,
    val monthlyAmount: Double,
    val totalAmount: Double,
    val remainingBalance: Double,
    val nextDueDate: String? = null,
    val endDate: String? = null,
    val paymentMethodId: String? = null,
    val categoryId: String? = null,
    val walletId: String? = null,
    val items: List<Expense> = emptyList(),
    val isCompleted: Boolean = false,
    val isLegacyGroup: Boolean = false
)

data class InstallmentPlanSummary(
    val plans: List<InstallmentPlan> = emptyList(),
    val activePlans: List<InstallmentPlan> = emptyList(),
    val completedPlans: List<InstallmentPlan> = emptyList(),
    val activeCount: Int = 0,
    val totalMonthlyCommitment: Double = 0.0,
    val totalRemainingBalance: Double = 0.0
)

data class SweepableLeftovers(
    val grocery: Double = 0.0,
    val utilities: Double = 0.0,
    val wants: Double = 0.0,
    val total: Double = 0.0
)

data class MonthCloseoutScorecard(
    val income: Double = 0.0,
    val spent: Double = 0.0,
    val saved: Double = 0.0,
    val wantsLeft: Double = 0.0,
    val prevSpentDelta: Double? = null
)

data class MonthCloseoutSummary(
    val year: Int,
    val month: Int,
    val todayYmd: String,
    val unsettledVariableBills: List<VariableBillStatus> = emptyList(),
    val unsettledVariableBillCount: Int = 0,
    val projectedEfRemaining: Double = 0.0,
    val sweepableLeftovers: SweepableLeftovers = SweepableLeftovers(),
    val scorecard: MonthCloseoutScorecard = MonthCloseoutScorecard(),
    val isReadyToClose: Boolean = false
)

data class UpcomingBillReminder(
    val id: String,
    val kind: String, // "recurring_expense" | "variable_bill" | "flexible_expense" | "credit_card_due" | "debt_due"
    val title: String,
    val amount: Double,
    val dueDateYmd: String,
    val daysUntilDue: Int,
    val isOverdue: Boolean = false,
    val ruleId: String? = null,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val loggedAmount: Double? = null,
    val cardId: String? = null,
    val statementKey: String? = null,
    val isDueEstimated: Boolean = false,
    val debtId: String? = null,
    val debtDirection: String? = null,
    val badge: String? = null
)

data class GlobalSearchFilters(
    val typeFilter: String = "all", // "all" | "expense" | "income"
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val startDate: String? = null,
    val endDate: String? = null
)

data class GlobalSearchResult(
    val id: String,
    val type: String, // "expense" | "income"
    val dateStr: String,
    val amount: Double,
    val description: String,
    val categoryId: String? = null,
    val categoryName: String? = null,
    val categoryIcon: String? = null,
    val paymentMethodId: String? = null,
    val paymentMethodLabel: String? = null,
    val walletId: String,
    val walletName: String? = null,
    val expense: Expense? = null,
    val income: Income? = null,
    val createdAt: String = ""
)

data class MutationQueueResult<T>(
    val data: T? = null,
    val queuedOffline: Boolean = false
)

data class OfflineSyncOutcome(
    val syncedCount: Int = 0,
    val remainingCount: Int = 0,
    val requiresAuth: Boolean = false,
    val hitTransientError: Boolean = false
)

// --- Home Screen Widget Snapshot Models ---

@Serializable
data class WidgetWalletBalance(
    val id: String,
    val name: String,
    val color: String = "#28C991",
    val totalIncome: Double = 0.0,
    val totalExpenses: Double = 0.0
) {
    val balance: Double get() = totalIncome - totalExpenses
}

@Serializable
data class WidgetSnapshot(
    val isAuthenticated: Boolean = false,
    val isPrivacyMasked: Boolean = false,
    val selectedWalletIndex: Int = 0,
    val wallets: List<WidgetWalletBalance> = emptyList(),
    val totalNetBalance: Double = 0.0,
    val totalIncome: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val thisMonthSpent: Double = 0.0,
    val todaySpent: Double = 0.0,
    val lastExpenseLabel: String? = null,
    val lastExpenseAmount: Double? = null,
    val lastExpenseDate: String? = null,
    val updatedAtEpochMs: Long = 0L,
    val userEmail: String? = null,
    val wantsLeftToday: Double? = null,
    val wantsLeftMonth: Double? = null,
    val nextBillTitle: String? = null,
    val nextBillDueLabel: String? = null,
    val nextBillAmount: Double? = null,
    val pendingOfflineCount: Int = 0,
    val lastSyncedEpochMs: Long = 0L
) {
    val cycleCount: Int get() = if (wallets.isEmpty()) 1 else wallets.size + 1

    val activeWallet: WidgetWalletBalance?
        get() {
            val safeIdx = selectedWalletIndex.coerceIn(0, wallets.size)
            return if (safeIdx == 0) null else wallets.getOrNull(safeIdx - 1)
        }

    val displayedWalletName: String
        get() = activeWallet?.name ?: "All Wallets"

    val displayedWalletColor: String
        get() = activeWallet?.color ?: "#28C991"

    val displayedBalance: Double
        get() = activeWallet?.balance ?: totalNetBalance

    val displayedWalletId: String?
        get() = activeWallet?.id
}

// --- v2.8 Debt Tracker & Smart Categories ---

@Serializable
data class Debt(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("borrower_name") val borrowerName: String,
    val amount: Double,
    @SerialName("paid_amount") val paidAmount: Double = 0.0,
    val description: String? = null,
    @SerialName("lent_date") val lentDate: String,
    @SerialName("due_date") val dueDate: String? = null,
    val status: String = "open", // "open" | "partial" | "paid"
    val direction: String = "owed_to_me", // "owed_to_me" | "i_owe"
    @SerialName("default_track_as_income") val defaultTrackAsIncome: Boolean = false,
    @SerialName("default_income_allocation") val defaultIncomeAllocation: String = "exclude",
    @SerialName("receipt_path") val receiptPath: String? = null,
    @SerialName("settled_at") val settledAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
) {
    val remainingAmount: Double
        get() = kotlin.math.max(0.0, amount - paidAmount)
}

@Serializable
data class DebtInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("borrower_name") val borrowerName: String,
    val amount: Double,
    @SerialName("paid_amount") val paidAmount: Double = 0.0,
    val description: String? = null,
    @SerialName("lent_date") val lentDate: String,
    @SerialName("due_date") val dueDate: String? = null,
    val status: String = "open",
    val direction: String = "owed_to_me",
    @SerialName("default_track_as_income") val defaultTrackAsIncome: Boolean = false,
    @SerialName("default_income_allocation") val defaultIncomeAllocation: String = "exclude",
    @SerialName("receipt_path") val receiptPath: String? = null,
    @SerialName("settled_at") val settledAt: String? = null
)

@Serializable
data class DebtUpdate(
    @SerialName("borrower_name") val borrowerName: String? = null,
    val amount: Double? = null,
    @SerialName("paid_amount") val paidAmount: Double? = null,
    val description: String? = null,
    @SerialName("lent_date") val lentDate: String? = null,
    @SerialName("due_date") val dueDate: String? = null,
    val status: String? = null,
    val direction: String? = null,
    @SerialName("default_track_as_income") val defaultTrackAsIncome: Boolean? = null,
    @SerialName("default_income_allocation") val defaultIncomeAllocation: String? = null,
    @SerialName("receipt_path") val receiptPath: String? = null,
    @SerialName("settled_at") val settledAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class DebtPayment(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("debt_id") val debtId: String,
    val amount: Double,
    @SerialName("paid_date") val paidDate: String,
    @SerialName("track_as_income") val trackAsIncome: Boolean = false,
    @SerialName("income_allocation") val incomeAllocation: String? = null,
    @SerialName("income_id") val incomeId: String? = null,
    @SerialName("track_as_expense") val trackAsExpense: Boolean = false,
    @SerialName("expense_id") val expenseId: String? = null,
    val note: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class DebtPaymentInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("debt_id") val debtId: String,
    val amount: Double,
    @SerialName("paid_date") val paidDate: String,
    @SerialName("track_as_income") val trackAsIncome: Boolean = false,
    @SerialName("income_allocation") val incomeAllocation: String? = null,
    @SerialName("income_id") val incomeId: String? = null,
    @SerialName("track_as_expense") val trackAsExpense: Boolean = false,
    @SerialName("expense_id") val expenseId: String? = null,
    val note: String? = null
)

@Serializable
data class CategoryKeywordStat(
    @SerialName("user_id") val userId: String = "",
    val keyword: String,
    @SerialName("keyword_type") val keywordType: String = "token", // "phrase" | "token"
    @SerialName("category_id") val categoryId: String,
    @SerialName("hit_count") val hitCount: Int = 1,
    @SerialName("last_used_at") val lastUsedAt: String? = null
)

@Serializable
data class CategoryUsageSummary(
    @SerialName("category_id") val categoryId: String,
    @SerialName("recent_count") val recentCount: Int = 0,
    @SerialName("total_count") val totalCount: Int = 0
)

data class SmartCategoryResult(
    val orderedCategories: List<Category>,
    val suggestedCategoryId: String?,
    val reason: String?
)

@Serializable
data class SmartCategoryCacheData(
    val keywordStats: List<CategoryKeywordStat> = emptyList(),
    val usageSummaries: List<CategoryUsageSummary> = emptyList(),
    val autoSortCategories: Boolean = true,
    val updatedAtEpochMs: Long = 0L
)

// --- v1.8.0 Group Split -> Auto-Debt, Backup Validator & AI Export Format ---

enum class GroupSplitMode {
    GROUP,
    PEOPLE
}

data class GroupSplitParticipantInput(
    val name: String,
    val customAmount: Double? = null
)

data class GroupSplitDebtDraft(
    val borrowerName: String,
    val amount: Double,
    val description: String?,
    val lentDate: String,
    val dueDate: String?,
    val defaultTrackAsIncome: Boolean = true,
    val defaultIncomeAllocation: String = "wants"
)

data class GroupSplitCalculation(
    val isValid: Boolean,
    val error: String? = null,
    val totalCents: Long = 0L,
    val myShareCents: Long = 0L,
    val othersTotalCents: Long = 0L,
    val drafts: List<GroupSplitDebtDraft> = emptyList()
)

data class ExpenseGroupSplitResult(
    val expenseSaved: Boolean,
    val debtsCreated: Int = 0,
    val failedBorrowers: List<String> = emptyList(),
    val errorMessage: String? = null
)

data class BackupValidationResult(
    val isValid: Boolean,
    val schemaVersion: String? = null,
    val exportedAt: String? = null,
    val appVersion: String? = null,
    val counts: Map<String, Int> = emptyMap(),
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val expenseTemplates: Int get() = counts["expense_templates"] ?: 0
}

enum class AiExportFormat {
    MARKDOWN,
    JSON,
    PRINT_HTML
}

// --- v2.0.0 (Migration v2.10): Expense Templates, Caps, Net Cash, Month Comparison, Restore & Statement CSV ---

@Serializable
data class ExpenseTemplate(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val name: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("expense_class") val expenseClass: String = "non_essential",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class ExpenseTemplateInsert(
    @SerialName("user_id") val userId: String,
    val name: String,
    val amount: Double,
    val description: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("expense_class") val expenseClass: String = "non_essential",
    @SerialName("sort_order") val sortOrder: Int = 0
)

@Serializable
data class ExpenseTemplateUpdate(
    val name: String? = null,
    val amount: Double? = null,
    val description: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("expense_class") val expenseClass: String? = null,
    @SerialName("sort_order") val sortOrder: Int? = null
)

data class CategoryCapStatus(
    val categoryId: String,
    val categoryName: String,
    val categoryIcon: String,
    val capAmount: Double,
    val spentAmount: Double,
    val remainingAmount: Double,
    val capCents: Long,
    val spentCents: Long,
    val remainingCents: Long,
    val pct: Int,
    val isOverBudget: Boolean,
    val isNearLimit: Boolean
)

data class NetCashPosition(
    val cashOnHand: Double,
    val emergencyFundBalance: Double,
    val sinkingFundsTotalSaved: Double,
    val earmarkedTotal: Double,
    val unpaidCreditCardStatementsTotal: Double,
    val openOwedToMeTotal: Double,
    val openIOweTotal: Double,
    val freeCash: Double,
    val freeCashWithReceivables: Double,
    val cashCents: Long,
    val earmarkedCents: Long,
    val unpaidCcCents: Long,
    val owedToMeCents: Long,
    val iOweCents: Long,
    val freeCashCents: Long,
    val freeCashWithReceivablesCents: Long
)

data class MonthComparisonPill(
    val kind: String, // "total" | "increase" | "decrease"
    val label: String,
    val deltaAmount: Double,
    val deltaCents: Long,
    val pctChange: Int? = null,
    val direction: String, // "up" | "down" | "flat"
    val shortText: String
)

data class MonthComparisonResult(
    val hasPreviousData: Boolean,
    val pills: List<MonthComparisonPill> = emptyList()
)

data class BackupRestoreTablePlan(
    val toInsert: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val skippedCount: Int = 0
)

data class BackupRestorePlan(
    val isValid: Boolean = true,
    val mode: String = "merge",
    val deleteOrder: List<String> = emptyList(),
    val insertOrder: List<String> = emptyList(),
    val tables: Map<String, BackupRestoreTablePlan> = emptyMap(),
    val totalToInsert: Int = 0,
    val totalSkipped: Int = 0,
    val errors: List<String> = emptyList()
)

data class BackupRestoreResult(
    val ok: Boolean,
    val insertedCounts: Map<String, Int> = emptyMap(),
    val skippedCounts: Map<String, Int> = emptyMap(),
    val errors: List<String> = emptyList()
)

data class ParsedStatementRow(
    val rowIndex: Int,
    val date: String,
    val description: String,
    val amount: Double,
    val amountCents: Long,
    val type: String = "expense", // "expense" | "income"
    val categoryName: String? = null,
    val paymentMethodLabel: String? = null,
    val raw: Map<String, String> = emptyMap(),
    val error: String? = null,
    val isDuplicate: Boolean = false,
    val matchedId: String? = null,
    val selected: Boolean = false
)

data class StatementCsvParseResult(
    val headers: List<String> = emptyList(),
    val columnMap: Map<String, Int> = emptyMap(),
    val rows: List<ParsedStatementRow> = emptyList(),
    val errors: List<String> = emptyList()
)
