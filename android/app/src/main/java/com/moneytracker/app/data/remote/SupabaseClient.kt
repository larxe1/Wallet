package com.moneytracker.app.data.remote

import com.moneytracker.app.BuildConfig
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.model.AuthSession
import com.moneytracker.app.data.model.AuthUser
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BucketTransferInsert
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.BudgetSettingsUpsert
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryInsert
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUpdate
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtInsert
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.data.model.DebtPaymentInsert
import com.moneytracker.app.data.model.DebtUpdate
import com.moneytracker.app.data.model.EntityUsageCount
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseBulkUpdate
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.ExpenseTemplate
import com.moneytracker.app.data.model.ExpenseTemplateInsert
import com.moneytracker.app.data.model.ExpenseTemplateUpdate
import com.moneytracker.app.data.model.ExpenseUpdate
import com.moneytracker.app.data.model.Income
import com.moneytracker.app.data.model.IncomeInsert
import com.moneytracker.app.data.model.IncomeUpdate
import com.moneytracker.app.data.model.InstallmentGroupUpdate
import com.moneytracker.app.data.model.MergeCategoriesResult
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PaymentMethodBillingUpdate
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
import com.moneytracker.app.data.model.WalletInsert
import com.moneytracker.app.domain.FinanceMath
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class SupabaseException(
    message: String,
    val statusCode: Int? = null,
    val errorCode: String? = null
) : Exception(message)

class UnauthorizedException(message: String = "Session expired. Please sign in again.") :
    Exception(message)

@OptIn(ExperimentalSerializationApi::class)
class SupabaseClient(
    private val sessionStore: SessionStore,
    private val baseUrl: String = BuildConfig.SUPABASE_URL.trimEnd('/'),
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY
) {
    private val refreshMutex = Mutex()

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    private val explicitNullJson: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = true
        coerceInputValues = true
    }

    private val httpClient: HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
        install(Logging) {
            level = LogLevel.NONE
        }
        engine {
            config {
                retryOnConnectionFailure(true)
            }
        }
    }

    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() &&
            !baseUrl.contains("placeholder.supabase.co") &&
            anonKey.isNotBlank() &&
            anonKey != "placeholder-key"

    // --- Internal legacy payloads for pre-migration write resilience ---

    @Serializable
    private data class V25ExpenseInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("is_recurring") val isRecurring: Boolean? = null,
        @SerialName("recurring_id") val recurringId: String? = null,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null,
        @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false,
        @SerialName("installment_group_id") val installmentGroupId: String? = null,
        @SerialName("installment_index") val installmentIndex: Int? = null,
        @SerialName("installment_total") val installmentTotal: Int? = null,
        @SerialName("client_request_id") val clientRequestId: String? = null
    )

    @Serializable
    private data class V25ExpenseUpdate(
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null,
        @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false,
        @SerialName("installment_group_id") val installmentGroupId: String? = null,
        @SerialName("installment_index") val installmentIndex: Int? = null,
        @SerialName("installment_total") val installmentTotal: Int? = null,
        @SerialName("client_request_id") val clientRequestId: String? = null
    )

    @Serializable
    private data class V24ExpenseInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("is_recurring") val isRecurring: Boolean? = null,
        @SerialName("recurring_id") val recurringId: String? = null,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null,
        @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false
    )

    @Serializable
    private data class V24ExpenseUpdate(
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null,
        @SerialName("use_emergency_fund") val useEmergencyFund: Boolean = false
    )

    @Serializable
    private data class LegacyPaymentMethodInsert(
        @SerialName("user_id") val userId: String,
        val type: String,
        val label: String,
        val identifier: String? = null,
        @SerialName("sort_order") val sortOrder: Int = 0
    )

    @Serializable
    private data class MergeCategoriesRpcPayload(
        @SerialName("p_source_id") val sourceId: String,
        @SerialName("p_target_id") val targetId: String
    )

    @Serializable
    private data class DeleteSinkingFundRpcPayload(
        @SerialName("p_fund_id") val fundId: String
    )

    @Serializable
    private data class RecordCategoryKeywordUsageRpcPayload(
        @SerialName("p_description") val description: String,
        @SerialName("p_category_id") val categoryId: String
    )

    @Serializable
    private data class IdOnlyRow(
        val id: String
    )

    @Serializable
    private data class LegacyCategoryInsert(
        @SerialName("user_id") val userId: String,
        val name: String,
        val icon: String,
        @SerialName("sort_order") val sortOrder: Int = 0
    )

    @Serializable
    private data class LegacyCategoryUpdate(
        val name: String,
        val icon: String
    )

    @Serializable
    private data class V27ExpenseInsert(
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
        @SerialName("client_request_id") val clientRequestId: String? = null
    )

    @Serializable
    private data class V27ExpenseUpdate(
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
        @SerialName("client_request_id") val clientRequestId: String? = null
    )

    @Serializable
    private data class V28DebtInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("borrower_name") val borrowerName: String,
        val amount: Double,
        @SerialName("paid_amount") val paidAmount: Double = 0.0,
        val description: String? = null,
        @SerialName("lent_date") val lentDate: String,
        @SerialName("due_date") val dueDate: String? = null,
        val status: String = "open",
        @SerialName("default_track_as_income") val defaultTrackAsIncome: Boolean = false,
        @SerialName("default_income_allocation") val defaultIncomeAllocation: String = "exclude",
        @SerialName("settled_at") val settledAt: String? = null
    )

    @Serializable
    private data class V28DebtUpdate(
        @SerialName("borrower_name") val borrowerName: String? = null,
        val amount: Double? = null,
        @SerialName("paid_amount") val paidAmount: Double? = null,
        val description: String? = null,
        @SerialName("lent_date") val lentDate: String? = null,
        @SerialName("due_date") val dueDate: String? = null,
        val status: String? = null,
        @SerialName("default_track_as_income") val defaultTrackAsIncome: Boolean? = null,
        @SerialName("default_income_allocation") val defaultIncomeAllocation: String? = null,
        @SerialName("settled_at") val settledAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null
    )

    @Serializable
    private data class V28DebtPaymentInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("debt_id") val debtId: String,
        val amount: Double,
        @SerialName("paid_date") val paidDate: String,
        @SerialName("track_as_income") val trackAsIncome: Boolean = false,
        @SerialName("income_allocation") val incomeAllocation: String? = null,
        @SerialName("income_id") val incomeId: String? = null,
        val note: String? = null
    )

    @Serializable
    private data class StorageSignRequest(
        val expiresIn: Int
    )

    @Serializable
    private data class StorageSignResponse(
        @SerialName("signedURL") val signedUrl: String? = null,
        @SerialName("signedUrl") val signedUrlAlt: String? = null
    )

    @Serializable
    private data class StorageDeleteRequest(
        val prefixes: List<String>
    )

    @Serializable
    private data class V21ExpenseInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("is_recurring") val isRecurring: Boolean? = null,
        @SerialName("recurring_id") val recurringId: String? = null,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null
    )

    @Serializable
    private data class V21ExpenseUpdate(
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("expense_class") val expenseClass: String? = null,
        @SerialName("variable_bill_id") val variableBillId: String? = null
    )

    @Serializable
    private data class LegacyExpenseInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String,
        @SerialName("is_recurring") val isRecurring: Boolean? = null,
        @SerialName("recurring_id") val recurringId: String? = null
    )

    @Serializable
    private data class LegacyExpenseUpdate(
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        val amount: Double,
        val description: String? = null,
        @SerialName("expense_date") val expenseDate: String
    )

    @Serializable
    private data class V21IncomeInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("income_date") val incomeDate: String,
        @SerialName("recurring_id") val recurringId: String? = null,
        @SerialName("budget_allocation") val budgetAllocation: String? = null,
        @SerialName("sinking_fund_id") val sinkingFundId: String? = null
    )

    @Serializable
    private data class V21IncomeUpdate(
        @SerialName("wallet_id") val walletId: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("income_date") val incomeDate: String,
        @SerialName("recurring_id") val recurringId: String? = null,
        @SerialName("budget_allocation") val budgetAllocation: String? = null,
        @SerialName("sinking_fund_id") val sinkingFundId: String? = null
    )

    @Serializable
    private data class LegacyIncomeInsert(
        @SerialName("user_id") val userId: String,
        @SerialName("wallet_id") val walletId: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("income_date") val incomeDate: String
    )

    @Serializable
    private data class LegacyIncomeUpdate(
        @SerialName("wallet_id") val walletId: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("income_date") val incomeDate: String,
        @SerialName("recurring_id") val recurringId: String? = null
    )

    @Serializable
    private data class V2RecurringInsert(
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
        @SerialName("interval_days") val intervalDays: Int? = null,
        @SerialName("is_active") val isActive: Boolean = true,
        @SerialName("expense_class") val expenseClass: String = "essential",
        @SerialName("end_of_month") val endOfMonth: Boolean = false,
        @SerialName("is_variable_bill") val isVariableBill: Boolean = false,
        @SerialName("spillover_wants_pct") val spilloverWantsPct: Double = 50.0
    )

    @Serializable
    private data class V2RecurringUpdate(
        val type: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        @SerialName("frequency_type") val frequencyType: String,
        @SerialName("day_of_month") val dayOfMonth: Int? = null,
        @SerialName("start_date") val startDate: String? = null,
        @SerialName("interval_days") val intervalDays: Int? = null,
        @SerialName("is_active") val isActive: Boolean = true,
        @SerialName("expense_class") val expenseClass: String = "essential",
        @SerialName("end_of_month") val endOfMonth: Boolean = false,
        @SerialName("is_variable_bill") val isVariableBill: Boolean = false,
        @SerialName("spillover_wants_pct") val spilloverWantsPct: Double = 50.0
    )

    @Serializable
    private data class V2SinkingFundInsert(
        @SerialName("user_id") val userId: String,
        val name: String,
        @SerialName("target_amount") val targetAmount: Double,
        @SerialName("saved_amount") val savedAmount: Double = 0.0,
        @SerialName("target_date") val targetDate: String,
        val cadence: String = "one_time",
        @SerialName("monthly_override") val monthlyOverride: Double? = null,
        @SerialName("is_active") val isActive: Boolean = true
    )

    @Serializable
    private data class V2SinkingFundUpdate(
        val name: String,
        @SerialName("target_amount") val targetAmount: Double,
        @SerialName("saved_amount") val savedAmount: Double = 0.0,
        @SerialName("target_date") val targetDate: String,
        val cadence: String = "one_time",
        @SerialName("monthly_override") val monthlyOverride: Double? = null,
        @SerialName("is_active") val isActive: Boolean = true
    )

    @Serializable
    private data class LegacyRecurringInsert(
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
        @SerialName("interval_days") val intervalDays: Int? = null,
        @SerialName("is_active") val isActive: Boolean = true
    )

    @Serializable
    private data class LegacyRecurringUpdate(
        val type: String,
        val amount: Double,
        val description: String? = null,
        @SerialName("wallet_id") val walletId: String,
        @SerialName("category_id") val categoryId: String? = null,
        @SerialName("payment_method_id") val paymentMethodId: String? = null,
        @SerialName("frequency_type") val frequencyType: String,
        @SerialName("day_of_month") val dayOfMonth: Int? = null,
        @SerialName("start_date") val startDate: String? = null,
        @SerialName("interval_days") val intervalDays: Int? = null,
        @SerialName("is_active") val isActive: Boolean = true
    )

    @Serializable
    private data class V28BudgetSettingsUpsert(
        @SerialName("user_id") val userId: String,
        @SerialName("emergency_mode") val emergencyMode: String = "percent",
        @SerialName("emergency_value") val emergencyValue: Double = 20.0,
        @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
        @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
        @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
        @SerialName("grocery_budget") val groceryBudget: Double = 8000.0,
        @SerialName("utilities_budget") val utilitiesBudget: Double = 0.0,
        @SerialName("auto_sort_categories") val autoSortCategories: Boolean = true,
        @SerialName("updated_at") val updatedAt: String? = null
    )

    @Serializable
    private data class V27BudgetSettingsUpsert(
        @SerialName("user_id") val userId: String,
        @SerialName("emergency_mode") val emergencyMode: String = "percent",
        @SerialName("emergency_value") val emergencyValue: Double = 20.0,
        @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
        @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
        @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
        @SerialName("grocery_budget") val groceryBudget: Double = 8000.0,
        @SerialName("utilities_budget") val utilitiesBudget: Double = 0.0,
        @SerialName("updated_at") val updatedAt: String? = null
    )

    @Serializable
    private data class V23BudgetSettingsUpsert(
        @SerialName("user_id") val userId: String,
        @SerialName("emergency_mode") val emergencyMode: String = "percent",
        @SerialName("emergency_value") val emergencyValue: Double = 20.0,
        @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
        @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
        @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
        @SerialName("grocery_budget") val groceryBudget: Double = 8000.0,
        @SerialName("updated_at") val updatedAt: String? = null
    )

    @Serializable
    private data class LegacyBudgetSettingsUpsert(
        @SerialName("user_id") val userId: String,
        @SerialName("emergency_mode") val emergencyMode: String = "percent",
        @SerialName("emergency_value") val emergencyValue: Double = 20.0,
        @SerialName("emergency_current_balance") val emergencyCurrentBalance: Double = 0.0,
        @SerialName("emergency_target") val emergencyTarget: Double = 0.0,
        @SerialName("default_spillover_wants_pct") val defaultSpilloverWantsPct: Double = 50.0,
        @SerialName("updated_at") val updatedAt: String? = null
    )

    // --- Auth (GoTrue) ---

    @Serializable
    private data class CredentialsPayload(
        val email: String,
        val password: String
    )

    @Serializable
    private data class RefreshPayload(
        @SerialName("refresh_token") val refreshToken: String
    )

    @Serializable
    private data class SignUpRawResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long? = null,
        @SerialName("expires_at") val expiresAt: Long? = null,
        val user: AuthUser? = null,
        val id: String? = null,
        val email: String? = null
    )

    suspend fun signIn(email: String = OWNER_EMAIL, password: String): AuthSession {
        if (!isAllowedOwnerEmail(email)) {
            throw SupabaseException("This app is locked to $OWNER_EMAIL.", 403)
        }
        val response = httpClient.post("$baseUrl/auth/v1/token") {
            parameter("grant_type", "password")
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(CredentialsPayload(OWNER_EMAIL, password))
        }
        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw SupabaseException(
                extractErrorMessage(bodyText, "Sign in failed"),
                response.status.value,
                extractErrorCode(bodyText)
            )
        }
        val parsed = json.decodeFromString<AuthSession>(bodyText)
        val normalized = normalizeExpiry(parsed)
        sessionStore.saveSession(normalized)
        return normalized
    }

    suspend fun signUp(email: String, password: String): SignUpResult {
        val response = httpClient.post("$baseUrl/auth/v1/signup") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(CredentialsPayload(email.trim(), password))
        }
        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw SupabaseException(
                extractErrorMessage(bodyText, "Sign up failed"),
                response.status.value,
                extractErrorCode(bodyText)
            )
        }
        val raw = json.decodeFromString<SignUpRawResponse>(bodyText)
        if (!raw.accessToken.isNullOrBlank() && !raw.refreshToken.isNullOrBlank() && raw.user != null) {
            val session = normalizeExpiry(
                AuthSession(
                    accessToken = raw.accessToken,
                    refreshToken = raw.refreshToken,
                    expiresIn = raw.expiresIn ?: 3600L,
                    expiresAtEpochSec = raw.expiresAt ?: 0L,
                    user = raw.user
                )
            )
            sessionStore.saveSession(session)
            return SignUpResult(session = session, requiresEmailConfirmation = false)
        }
        return SignUpResult(session = null, requiresEmailConfirmation = true)
    }

    suspend fun refreshSession(refreshToken: String): AuthSession {
        val response = httpClient.post("$baseUrl/auth/v1/token") {
            parameter("grant_type", "refresh_token")
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(RefreshPayload(refreshToken))
        }
        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            if (shouldClearSessionOnRefreshFailure(response.status.value, bodyText)) {
                sessionStore.clearSession()
                throw UnauthorizedException(
                    extractErrorMessage(bodyText, "Session expired. Please sign in again.")
                )
            }
            throw SupabaseException(
                extractErrorMessage(bodyText, "Temporary session refresh error"),
                response.status.value,
                extractErrorCode(bodyText)
            )
        }
        val parsed = json.decodeFromString<AuthSession>(bodyText)
        val normalized = normalizeExpiry(parsed)
        sessionStore.saveSession(normalized)
        return normalized
    }

    suspend fun signOut() {
        val token = sessionStore.getSession()?.accessToken
        if (!token.isNullOrBlank()) {
            runCatching {
                httpClient.post("$baseUrl/auth/v1/logout") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            }
        }
        sessionStore.clearSession()
    }

    private fun normalizeExpiry(session: AuthSession): AuthSession {
        val nowSec = System.currentTimeMillis() / 1000L
        val computedExpiresAt = if (session.expiresAtEpochSec > 0L) {
            session.expiresAtEpochSec
        } else {
            nowSec + session.expiresIn
        }
        return session.copy(expiresAtEpochSec = computedExpiresAt)
    }

    private suspend fun getValidSession(): AuthSession {
        val current = sessionStore.getSession() ?: throw UnauthorizedException()
        val nowSec = System.currentTimeMillis() / 1000L
        if (current.expiresAtEpochSec > 0L && nowSec >= current.expiresAtEpochSec - 60L) {
            return refreshWithLock(current.refreshToken, current.accessToken)
        }
        return current
    }

    private suspend fun refreshWithLock(refreshToken: String, failedAccessToken: String): AuthSession {
        return refreshMutex.withLock {
            val latest = sessionStore.getSession()
            if (latest != null && latest.accessToken != failedAccessToken) {
                return@withLock latest
            }
            val tokenToUse = latest?.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken
            refreshSession(tokenToUse)
        }
    }

    private suspend fun executeAuthenticated(
        block: suspend (AuthSession) -> HttpResponse
    ): Pair<HttpResponse, String> {
        val initialSession = getValidSession()
        val firstResp = block(initialSession)
        if (firstResp.status != HttpStatusCode.Unauthorized) {
            return firstResp to firstResp.bodyAsText()
        }
        val refreshed = refreshWithLock(initialSession.refreshToken, initialSession.accessToken)
        val retryResp = block(refreshed)
        return retryResp to retryResp.bodyAsText()
    }

    private suspend fun executeAuthenticatedBytes(
        block: suspend (AuthSession) -> HttpResponse
    ): Pair<HttpResponse, ByteArray> {
        val initialSession = getValidSession()
        val firstResp = block(initialSession)
        if (firstResp.status != HttpStatusCode.Unauthorized) {
            return firstResp to firstResp.readBytes()
        }
        val refreshed = refreshWithLock(initialSession.refreshToken, initialSession.accessToken)
        val retryResp = block(refreshed)
        return retryResp to retryResp.readBytes()
    }

    private fun HttpRequestBuilder.applySupabaseAuth(session: AuthSession, prefer: String? = null) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
        if (prefer != null) {
            header("Prefer", prefer)
        }
    }

    private inline fun <reified T> decodeOrThrow(
        response: HttpResponse,
        bodyText: String,
        fallbackError: String
    ): T {
        if (!response.status.isSuccess()) {
            throw SupabaseException(
                extractErrorMessage(bodyText, fallbackError),
                response.status.value,
                extractErrorCode(bodyText)
            )
        }
        return json.decodeFromString(bodyText)
    }

    private fun verifySuccess(response: HttpResponse, bodyText: String, fallbackError: String) {
        if (!response.status.isSuccess()) {
            throw SupabaseException(
                extractErrorMessage(bodyText, fallbackError),
                response.status.value,
                extractErrorCode(bodyText)
            )
        }
    }

    private fun extractErrorMessage(bodyText: String, fallback: String): String {
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyText) }.getOrNull()
        val msg = (parsed?.get("error_description") as? JsonPrimitive)?.contentOrNull
            ?: (parsed?.get("msg") as? JsonPrimitive)?.contentOrNull
            ?: (parsed?.get("message") as? JsonPrimitive)?.contentOrNull
            ?: (parsed?.get("error") as? JsonPrimitive)?.contentOrNull
        return msg?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun extractErrorCode(bodyText: String): String? {
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyText) }.getOrNull()
        return (parsed?.get("code") as? JsonPrimitive)?.contentOrNull
            ?: (parsed?.get("error_code") as? JsonPrimitive)?.contentOrNull
    }

    private suspend inline fun <reified T> fetchAllPages(
        pageSize: Int = DEFAULT_PAGE_SIZE,
        fallbackError: String,
        crossinline requestPage: suspend (AuthSession, Int, Int) -> HttpResponse
    ): List<T> {
        val safePageSize = pageSize.coerceAtLeast(1)
        val allRows = mutableListOf<T>()
        var from = 0

        while (true) {
            val to = from + safePageSize - 1
            val (resp, text) = executeAuthenticated { session ->
                requestPage(session, from, to)
            }
            if (resp.status.value == 416) {
                break
            }
            val batch: List<T> = decodeOrThrow(resp, text, fallbackError)
            allRows.addAll(batch)
            if (batch.size < safePageSize) {
                break
            }
            from += safePageSize
        }

        return allRows
    }

    private suspend fun fetchExactCount(
        table: String,
        userId: String,
        filterColumn: String,
        filterValue: String
    ): Int {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/$table") {
                applySupabaseAuth(session, prefer = "count=exact")
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "0-0")
                parameter("select", "id")
                parameter("user_id", "eq.$userId")
                parameter(filterColumn, "eq.$filterValue")
            }
        }
        val contentRange = resp.headers[HttpHeaders.ContentRange]
        if (resp.status.value == 416) {
            return contentRange?.substringAfter('/')?.toIntOrNull() ?: 0
        }
        verifySuccess(resp, text, "Failed to count $table references")
        return contentRange?.substringAfter('/')?.toIntOrNull() ?: 0
    }

    // --- Wallets ---

    suspend fun getWallets(userId: String): List<Wallet> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/wallets") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "sort_order.asc,id.asc")
            }
        }
        return decodeOrThrow(resp, text, "Failed to load wallets")
    }

    suspend fun insertWallet(payload: WalletInsert): Wallet {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/wallets") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(listOf(payload))
            }
        }
        val list: List<Wallet> = decodeOrThrow(resp, text, "Failed to add wallet")
        return list.firstOrNull() ?: throw SupabaseException("Wallet insert returned empty response")
    }

    suspend fun deleteWallet(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/wallets") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete wallet")
    }

    // --- Categories ---

    suspend fun getCategories(userId: String): List<Category> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/categories") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "sort_order.asc,id.asc")
            }
        }
        return decodeOrThrow(resp, text, "Failed to load categories")
    }

    suspend fun insertCategory(payload: CategoryInsert): Category {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/categories") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to add category"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err) && text.lowercase().contains("monthly_cap")) {
                if (payload.monthlyCap != null && payload.monthlyCap > 0.0) {
                    throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val legacy = LegacyCategoryInsert(
                    userId = payload.userId,
                    name = payload.name,
                    icon = payload.icon,
                    sortOrder = payload.sortOrder
                )
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/categories") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(legacy)))
                    }
                }
                val retryList: List<Category> = decodeOrThrow(retryResp, retryText, "Failed to add category")
                return retryList.firstOrNull()
                    ?: throw SupabaseException("Category insert returned empty response")
            }
            throw err
        }
        val list: List<Category> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Category insert returned empty response")
    }

    suspend fun updateCategory(
        id: String,
        userId: String,
        payload: CategoryUpdate,
        clearMonthlyCap: Boolean = false
    ): Category {
        val baseBody = if (clearMonthlyCap) {
            val obj = json.decodeFromString<JsonObject>(json.encodeToString(payload))
            buildJsonObject {
                for ((k, v) in obj) put(k, v)
                put("monthly_cap", JsonNull)
            }.toString()
        } else {
            json.encodeToString(payload)
        }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/categories") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(baseBody)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update category"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err) && text.lowercase().contains("monthly_cap")) {
                if (payload.monthlyCap != null && payload.monthlyCap > 0.0) {
                    throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val legacy = LegacyCategoryUpdate(name = payload.name, icon = payload.icon)
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/categories") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(legacy))
                    }
                }
                val retryList: List<Category> = decodeOrThrow(retryResp, retryText, "Failed to update category")
                return retryList.firstOrNull()
                    ?: throw SupabaseException("Category update returned empty response")
            }
            throw err
        }
        val list: List<Category> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Category update returned empty response")
    }

    suspend fun mergeCategories(sourceId: String, targetId: String): MergeCategoriesResult {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/rpc/merge_categories") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(MergeCategoriesRpcPayload(sourceId, targetId)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to merge categories"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isMissingRpcException(err)) {
                throw SupabaseException(V25_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        return json.decodeFromString(text)
    }

    suspend fun getCategoryUsageCount(categoryId: String, userId: String): EntityUsageCount {
        val expCount = fetchExactCount("expenses", userId, "category_id", categoryId)
        val recCount = fetchExactCount("recurring_transactions", userId, "category_id", categoryId)
        return EntityUsageCount(expensesCount = expCount, recurringCount = recCount)
    }

    suspend fun deleteCategory(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/categories") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete category")
    }

    // --- Payment Methods ---

    suspend fun getPaymentMethods(userId: String): List<PaymentMethod> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/payment_methods") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "sort_order.asc,id.asc")
            }
        }
        return decodeOrThrow(resp, text, "Failed to load payment methods")
    }

    suspend fun insertPaymentMethod(payload: PaymentMethodInsert): PaymentMethod {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/payment_methods") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to add payment method"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                val hasActiveBilling = payload.statementCutoffDay != null ||
                    payload.dueDaysAfterCutoff != null ||
                    payload.paymentDueDay != null ||
                    !payload.statementDueOverrides.isNullOrEmpty()
                if (hasActiveBilling) {
                    throw SupabaseException(V25_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val legacy = LegacyPaymentMethodInsert(
                    userId = payload.userId,
                    type = payload.type,
                    label = payload.label,
                    identifier = payload.identifier,
                    sortOrder = payload.sortOrder
                )
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/payment_methods") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(legacy)))
                    }
                }
                val retryList: List<PaymentMethod> = decodeOrThrow(retryResp, retryText, "Failed to add payment method")
                return retryList.firstOrNull()
                    ?: throw SupabaseException("Payment method insert returned empty response")
            }
            throw err
        }
        val list: List<PaymentMethod> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Payment method insert returned empty response")
    }

    suspend fun updatePaymentMethodBilling(
        id: String,
        userId: String,
        payload: PaymentMethodBillingUpdate
    ): PaymentMethod {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/payment_methods") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(payload))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update payment method billing cycle"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V25_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<PaymentMethod> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Payment method billing update returned empty response")
    }

    suspend fun getPaymentMethodUsageCount(paymentMethodId: String, userId: String): EntityUsageCount {
        val expCount = fetchExactCount("expenses", userId, "payment_method_id", paymentMethodId)
        val recCount = fetchExactCount("recurring_transactions", userId, "payment_method_id", paymentMethodId)
        return EntityUsageCount(expensesCount = expCount, recurringCount = recCount)
    }

    suspend fun updatePaymentMethodSortOrder(id: String, userId: String, sortOrder: Int) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/payment_methods") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody("""{"sort_order":$sortOrder}""")
            }
        }
        verifySuccess(resp, text, "Failed to reorder payment method")
    }

    suspend fun deletePaymentMethod(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/payment_methods") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete payment method")
    }

    // --- Expenses ---

    suspend fun getExpenses(
        userId: String,
        startDate: String? = null,
        endDate: String? = null
    ): List<Expense> {
        return fetchAllPages(fallbackError = "Failed to load expenses") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", EXPENSE_SELECT)
                parameter("user_id", "eq.$userId")
                if (!startDate.isNullOrBlank()) {
                    parameter("expense_date", "gte.$startDate")
                }
                if (!endDate.isNullOrBlank()) {
                    parameter("expense_date", "lte.$endDate")
                }
                parameter("order", "expense_date.desc,created_at.desc,id.asc")
            }
        }
    }

    suspend fun insertExpenses(payloads: List<ExpenseInsert>): List<Expense> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", EXPENSE_SELECT)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(payloads))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to add expense"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (payloads.any { !it.receiptPath.isNullOrBlank() } && text.lowercase().contains("receipt_path")) {
                    throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                if (text.lowercase().contains("receipt_path")) {
                    val v27Payloads = payloads.map {
                        V27ExpenseInsert(
                            userId = it.userId,
                            walletId = it.walletId,
                            categoryId = it.categoryId,
                            paymentMethodId = it.paymentMethodId,
                            amount = it.amount,
                            description = it.description,
                            expenseDate = it.expenseDate,
                            isRecurring = it.isRecurring,
                            recurringId = it.recurringId,
                            recurringOccurrenceDate = it.recurringOccurrenceDate,
                            expenseClass = it.expenseClass,
                            variableBillId = it.variableBillId,
                            useEmergencyFund = it.useEmergencyFund,
                            sinkingFundId = it.sinkingFundId,
                            installmentGroupId = it.installmentGroupId,
                            installmentIndex = it.installmentIndex,
                            installmentTotal = it.installmentTotal,
                            clientRequestId = it.clientRequestId
                        )
                    }
                    val (v27Resp, v27Text) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(v27Payloads))
                        }
                    }
                    if (v27Resp.status.isSuccess()) {
                        return json.decodeFromString(v27Text)
                    }
                    val v27Err = SupabaseException(
                        extractErrorMessage(v27Text, "Failed to add expense"),
                        v27Resp.status.value,
                        extractErrorCode(v27Text)
                    )
                    if (!isSchemaMissingException(v27Err)) {
                        throw v27Err
                    }
                }
                if (payloads.any { !it.recurringOccurrenceDate.isNullOrBlank() }) {
                    val withoutOccPayloads = payloads.map { it.copy(recurringOccurrenceDate = null) }
                    val (noOccResp, noOccText) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(withoutOccPayloads))
                        }
                    }
                    if (noOccResp.status.isSuccess()) {
                        return json.decodeFromString(noOccText)
                    }
                    val noOccErr = SupabaseException(
                        extractErrorMessage(noOccText, "Failed to add expense"),
                        noOccResp.status.value,
                        extractErrorCode(noOccText)
                    )
                    if (!isSchemaMissingException(noOccErr)) {
                        throw noOccErr
                    }
                }
                if (payloads.any { !it.sinkingFundId.isNullOrBlank() } && text.lowercase().contains("sinking_fund_id")) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val hasV25Fields = payloads.any {
                    it.installmentGroupId != null ||
                        it.installmentIndex != null ||
                        it.installmentTotal != null ||
                        it.clientRequestId != null
                }
                if (hasV25Fields) {
                    val v24Payloads = payloads.map {
                        V24ExpenseInsert(
                            userId = it.userId,
                            walletId = it.walletId,
                            categoryId = it.categoryId,
                            paymentMethodId = it.paymentMethodId,
                            amount = it.amount,
                            description = it.description,
                            expenseDate = it.expenseDate,
                            isRecurring = it.isRecurring,
                            recurringId = it.recurringId,
                            expenseClass = it.expenseClass,
                            variableBillId = it.variableBillId,
                            useEmergencyFund = it.useEmergencyFund
                        )
                    }
                    val (v24Resp, v24Text) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(v24Payloads))
                        }
                    }
                    if (v24Resp.status.isSuccess()) {
                        return json.decodeFromString(v24Text)
                    }
                    val v24Err = SupabaseException(
                        extractErrorMessage(v24Text, "Failed to add expense"),
                        v24Resp.status.value,
                        extractErrorCode(v24Text)
                    )
                    if (!isSchemaMissingException(v24Err)) {
                        throw v24Err
                    }
                }
                if (payloads.any { it.useEmergencyFund }) {
                    throw SupabaseException(V23_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val v21Payloads = payloads.map {
                    V21ExpenseInsert(
                        userId = it.userId,
                        walletId = it.walletId,
                        categoryId = it.categoryId,
                        paymentMethodId = it.paymentMethodId,
                        amount = it.amount,
                        description = it.description,
                        expenseDate = it.expenseDate,
                        isRecurring = it.isRecurring,
                        recurringId = it.recurringId,
                        expenseClass = it.expenseClass,
                        variableBillId = it.variableBillId
                    )
                }
                val (v21Resp, v21Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/expenses") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", EXPENSE_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(v21Payloads))
                    }
                }
                if (v21Resp.status.isSuccess()) {
                    return json.decodeFromString(v21Text)
                }
                val v21Err = SupabaseException(
                    extractErrorMessage(v21Text, "Failed to add expense"),
                    v21Resp.status.value,
                    extractErrorCode(v21Text)
                )
                if (!isSchemaMissingException(v21Err)) {
                    throw v21Err
                }
                if (payloads.any { !it.variableBillId.isNullOrBlank() }) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v21Err.statusCode, v21Err.errorCode)
                }
                val legacy = payloads.map {
                    LegacyExpenseInsert(
                        userId = it.userId,
                        walletId = it.walletId,
                        categoryId = it.categoryId,
                        paymentMethodId = it.paymentMethodId,
                        amount = it.amount,
                        description = it.description,
                        expenseDate = it.expenseDate,
                        isRecurring = it.isRecurring,
                        recurringId = it.recurringId
                    )
                }
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/expenses") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", EXPENSE_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(legacy))
                    }
                }
                return decodeOrThrow(retryResp, retryText, "Failed to add expense")
            }
            throw err
        }
        return json.decodeFromString(text)
    }

    suspend fun updateExpense(
        id: String,
        userId: String,
        payload: ExpenseUpdate,
        clearReceiptPath: Boolean = false
    ): Expense {
        val hasV25Fields = payload.installmentGroupId != null ||
            payload.installmentIndex != null ||
            payload.installmentTotal != null ||
            payload.clientRequestId != null
        val initialBody = if (payload.receiptPath != null || clearReceiptPath) {
            val baseObj = explicitNullJson.decodeFromString<JsonObject>(explicitNullJson.encodeToString(payload))
            buildJsonObject {
                for ((k, v) in baseObj) put(k, v)
                if (clearReceiptPath) put("receipt_path", JsonNull)
            }.toString()
        } else {
            val baseObj = explicitNullJson.decodeFromString<JsonObject>(explicitNullJson.encodeToString(payload))
            buildJsonObject {
                for ((k, v) in baseObj) {
                    if (k == "receipt_path") continue
                    put(k, v)
                }
            }.toString()
        }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", EXPENSE_SELECT)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(initialBody)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update expense"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (!payload.receiptPath.isNullOrBlank() && text.lowercase().contains("receipt_path")) {
                    throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                if (text.lowercase().contains("receipt_path")) {
                    val v27Payload = V27ExpenseUpdate(
                        walletId = payload.walletId,
                        categoryId = payload.categoryId,
                        paymentMethodId = payload.paymentMethodId,
                        amount = payload.amount,
                        description = payload.description,
                        expenseDate = payload.expenseDate,
                        expenseClass = payload.expenseClass,
                        variableBillId = payload.variableBillId,
                        useEmergencyFund = payload.useEmergencyFund,
                        sinkingFundId = payload.sinkingFundId,
                        installmentGroupId = payload.installmentGroupId,
                        installmentIndex = payload.installmentIndex,
                        installmentTotal = payload.installmentTotal,
                        clientRequestId = payload.clientRequestId
                    )
                    val (v27Resp, v27Text) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(explicitNullJson.encodeToString(v27Payload))
                        }
                    }
                    if (v27Resp.status.isSuccess()) {
                        val v27List: List<Expense> = json.decodeFromString(v27Text)
                        return v27List.firstOrNull()
                            ?: throw SupabaseException("Expense update returned empty response")
                    }
                    val v27Err = SupabaseException(
                        extractErrorMessage(v27Text, "Failed to update expense"),
                        v27Resp.status.value,
                        extractErrorCode(v27Text)
                    )
                    if (!isSchemaMissingException(v27Err)) {
                        throw v27Err
                    }
                }
                if (!payload.sinkingFundId.isNullOrBlank() && text.lowercase().contains("sinking_fund_id")) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                var activeErr = err
                if (payload.sinkingFundId.isNullOrBlank()) {
                    val v25Payload = V25ExpenseUpdate(
                        walletId = payload.walletId,
                        categoryId = payload.categoryId,
                        paymentMethodId = payload.paymentMethodId,
                        amount = payload.amount,
                        description = payload.description,
                        expenseDate = payload.expenseDate,
                        expenseClass = payload.expenseClass,
                        variableBillId = payload.variableBillId,
                        useEmergencyFund = payload.useEmergencyFund,
                        installmentGroupId = payload.installmentGroupId,
                        installmentIndex = payload.installmentIndex,
                        installmentTotal = payload.installmentTotal,
                        clientRequestId = payload.clientRequestId
                    )
                    val (v25Resp, v25Text) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(explicitNullJson.encodeToString(v25Payload))
                        }
                    }
                    if (v25Resp.status.isSuccess()) {
                        val v25List: List<Expense> = json.decodeFromString(v25Text)
                        return v25List.firstOrNull()
                            ?: throw SupabaseException("Expense update returned empty response")
                    }
                    val v25Err = SupabaseException(
                        extractErrorMessage(v25Text, "Failed to update expense"),
                        v25Resp.status.value,
                        extractErrorCode(v25Text)
                    )
                    if (!isSchemaMissingException(v25Err)) {
                        throw v25Err
                    }
                    activeErr = v25Err
                }
                if (hasV25Fields) {
                    val v24Payload = V24ExpenseUpdate(
                        walletId = payload.walletId,
                        categoryId = payload.categoryId,
                        paymentMethodId = payload.paymentMethodId,
                        amount = payload.amount,
                        description = payload.description,
                        expenseDate = payload.expenseDate,
                        expenseClass = payload.expenseClass,
                        variableBillId = payload.variableBillId,
                        useEmergencyFund = payload.useEmergencyFund
                    )
                    val (v24Resp, v24Text) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/expenses") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", EXPENSE_SELECT)
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(explicitNullJson.encodeToString(v24Payload))
                        }
                    }
                    if (v24Resp.status.isSuccess()) {
                        val v24List: List<Expense> = json.decodeFromString(v24Text)
                        return v24List.firstOrNull()
                            ?: throw SupabaseException("Expense update returned empty response")
                    }
                    val v24Err = SupabaseException(
                        extractErrorMessage(v24Text, "Failed to update expense"),
                        v24Resp.status.value,
                        extractErrorCode(v24Text)
                    )
                    if (!isSchemaMissingException(v24Err)) {
                        throw v24Err
                    }
                    activeErr = v24Err
                }
                if (payload.useEmergencyFund) {
                    throw SupabaseException(V23_MIGRATION_REQUIRED_ERROR, activeErr.statusCode, activeErr.errorCode)
                }
                val v21Payload = V21ExpenseUpdate(
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    amount = payload.amount,
                    description = payload.description,
                    expenseDate = payload.expenseDate,
                    expenseClass = payload.expenseClass,
                    variableBillId = payload.variableBillId
                )
                val (v21Resp, v21Text) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/expenses") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", EXPENSE_SELECT)
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(v21Payload))
                    }
                }
                if (v21Resp.status.isSuccess()) {
                    val v21List: List<Expense> = json.decodeFromString(v21Text)
                    return v21List.firstOrNull()
                        ?: throw SupabaseException("Expense update returned empty response")
                }
                val v21Err = SupabaseException(
                    extractErrorMessage(v21Text, "Failed to update expense"),
                    v21Resp.status.value,
                    extractErrorCode(v21Text)
                )
                if (!isSchemaMissingException(v21Err)) {
                    throw v21Err
                }
                if (!payload.variableBillId.isNullOrBlank()) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v21Err.statusCode, v21Err.errorCode)
                }
                val legacy = LegacyExpenseUpdate(
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    amount = payload.amount,
                    description = payload.description,
                    expenseDate = payload.expenseDate
                )
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/expenses") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", EXPENSE_SELECT)
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(legacy))
                    }
                }
                val retryList: List<Expense> = decodeOrThrow(retryResp, retryText, "Failed to update expense")
                return retryList.firstOrNull() ?: throw SupabaseException("Expense update returned empty response")
            }
            throw err
        }
        val list: List<Expense> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Expense update returned empty response")
    }

    suspend fun deleteExpense(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete expense")
    }

    suspend fun insertExpensesBatch(rows: List<ExpenseInsert>, chunkSize: Int = 100): List<Expense> {
        if (rows.isEmpty()) return emptyList()
        val safeChunk = chunkSize.coerceIn(1, 500)
        val inserted = mutableListOf<Expense>()
        for (chunk in rows.chunked(safeChunk)) {
            inserted.addAll(insertExpenses(chunk))
        }
        return inserted
    }

    suspend fun bulkUpdateExpenses(
        ids: List<String>,
        userId: String,
        patch: ExpenseBulkUpdate,
        clearCategory: Boolean = false,
        clearPaymentMethod: Boolean = false
    ): List<Expense> {
        val cleanIds = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return emptyList()
        val patchBody = buildJsonObject {
            if (clearCategory) {
                put("category_id", JsonNull)
            } else if (!patch.categoryId.isNullOrBlank()) {
                put("category_id", patch.categoryId)
            }
            if (!patch.expenseClass.isNullOrBlank()) {
                put("expense_class", patch.expenseClass)
            }
            if (clearPaymentMethod) {
                put("payment_method_id", JsonNull)
            } else if (!patch.paymentMethodId.isNullOrBlank()) {
                put("payment_method_id", patch.paymentMethodId)
            }
        }
        if (patchBody.isEmpty()) return emptyList()
        val bodyStr = patchBody.toString()
        val updated = mutableListOf<Expense>()
        for (chunk in cleanIds.chunked(100)) {
            val inFilter = "in.(${chunk.joinToString(",")})"
            val (resp, text) = executeAuthenticated { session ->
                httpClient.patch("$baseUrl/rest/v1/expenses") {
                    applySupabaseAuth(session, prefer = "return=representation")
                    parameter("select", EXPENSE_SELECT)
                    parameter("id", inFilter)
                    parameter("user_id", "eq.$userId")
                    contentType(ContentType.Application.Json)
                    setBody(bodyStr)
                }
            }
            val list: List<Expense> = decodeOrThrow(resp, text, "Failed to update selected expenses")
            updated.addAll(list)
        }
        return updated
    }

    suspend fun bulkDeleteExpenses(ids: List<String>, userId: String): List<Expense> {
        val cleanIds = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return emptyList()
        val deleted = mutableListOf<Expense>()
        for (chunk in cleanIds.chunked(100)) {
            val inFilter = "in.(${chunk.joinToString(",")})"
            val (resp, text) = executeAuthenticated { session ->
                httpClient.delete("$baseUrl/rest/v1/expenses") {
                    applySupabaseAuth(session, prefer = "return=representation")
                    parameter("select", EXPENSE_SELECT)
                    parameter("id", inFilter)
                    parameter("user_id", "eq.$userId")
                }
            }
            val list: List<Expense> = decodeOrThrow(resp, text, "Failed to delete selected expenses")
            deleted.addAll(list)
        }
        return deleted
    }

    suspend fun updateInstallmentGroup(
        groupId: String,
        userId: String,
        payload: InstallmentGroupUpdate
    ): List<Expense> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", EXPENSE_SELECT)
                parameter("installment_group_id", "eq.$groupId")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(payload))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update installment plan"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V25_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        return json.decodeFromString(text)
    }

    suspend fun deleteFutureInstallments(
        groupId: String,
        userId: String,
        fromDateYmd: String
    ): Int {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", "id")
                parameter("installment_group_id", "eq.$groupId")
                parameter("user_id", "eq.$userId")
                parameter("expense_date", "gte.${fromDateYmd.take(10)}")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete future installments"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V25_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val deleted: List<IdOnlyRow> = runCatching { json.decodeFromString<List<IdOnlyRow>>(text) }
            .getOrDefault(emptyList())
        return deleted.size
    }

    // --- Income ---

    suspend fun getIncome(
        userId: String,
        startDate: String? = null,
        endDate: String? = null
    ): List<Income> {
        return fetchAllPages(fallbackError = "Failed to load income") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/income") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", INCOME_SELECT)
                parameter("user_id", "eq.$userId")
                if (!startDate.isNullOrBlank()) {
                    parameter("income_date", "gte.$startDate")
                }
                if (!endDate.isNullOrBlank()) {
                    parameter("income_date", "lte.$endDate")
                }
                parameter("order", "income_date.desc,created_at.desc,id.asc")
            }
        }
    }

    suspend fun insertIncome(payload: IncomeInsert, allowLegacyFallback: Boolean = false): Income {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/income") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", INCOME_SELECT)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to add income"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err) && !payload.recurringOccurrenceDate.isNullOrBlank()) {
                val withoutOcc = payload.copy(recurringOccurrenceDate = null)
                val (noOccResp, noOccText) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/income") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", INCOME_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(withoutOcc)))
                    }
                }
                if (noOccResp.status.isSuccess()) {
                    val list: List<Income> = json.decodeFromString(noOccText)
                    return list.firstOrNull()
                        ?: throw SupabaseException("Income insert returned empty response")
                }
                val noOccErr = SupabaseException(
                    extractErrorMessage(noOccText, "Failed to add income"),
                    noOccResp.status.value,
                    extractErrorCode(noOccText)
                )
                if (!isSchemaMissingException(noOccErr) && !isIncomeAllocationConstraintException(noOccErr)) {
                    throw noOccErr
                }
            }
            if (isSchemaMissingException(err) && payload.clientRequestId != null) {
                val withoutClientId = payload.copy(clientRequestId = null, recurringOccurrenceDate = null)
                val (v24Resp, v24Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/income") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", INCOME_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(withoutClientId)))
                    }
                }
                if (v24Resp.status.isSuccess()) {
                    val list: List<Income> = json.decodeFromString(v24Text)
                    return list.firstOrNull()
                        ?: throw SupabaseException("Income insert returned empty response")
                }
            }
            if (isSchemaMissingException(err) || isIncomeAllocationConstraintException(err)) {
                var activeErr = err
                val canV21Retry = payload.allocationSplits == null &&
                    (payload.budgetAllocation == null || payload.budgetAllocation in V21_INCOME_ALLOCATIONS)
                if (canV21Retry) {
                    val v21Payload = V21IncomeInsert(
                        userId = payload.userId,
                        walletId = payload.walletId,
                        amount = payload.amount,
                        description = payload.description,
                        incomeDate = payload.incomeDate,
                        recurringId = payload.recurringId,
                        budgetAllocation = payload.budgetAllocation,
                        sinkingFundId = payload.sinkingFundId
                    )
                    val (v21Resp, v21Text) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/income") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", INCOME_SELECT)
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(listOf(v21Payload)))
                        }
                    }
                    if (v21Resp.status.isSuccess()) {
                        val v21List: List<Income> = json.decodeFromString(v21Text)
                        return v21List.firstOrNull()
                            ?: throw SupabaseException("Income insert returned empty response")
                    }
                    val v21Err = SupabaseException(
                        extractErrorMessage(v21Text, "Failed to add income"),
                        v21Resp.status.value,
                        extractErrorCode(v21Text)
                    )
                    if (!isSchemaMissingException(v21Err) && !isIncomeAllocationConstraintException(v21Err)) {
                        throw v21Err
                    }
                    activeErr = v21Err
                }

                val canFallback = allowLegacyFallback ||
                    ((payload.budgetAllocation == null || payload.budgetAllocation == "exclude") &&
                        payload.sinkingFundId == null &&
                        payload.allocationSplits == null)
                if (canFallback) {
                    val legacy = LegacyIncomeInsert(
                        userId = payload.userId,
                        walletId = payload.walletId,
                        amount = payload.amount,
                        description = payload.description,
                        incomeDate = payload.incomeDate
                    )
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/income") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", INCOME_SELECT)
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(listOf(legacy)))
                        }
                    }
                    val retryList: List<Income> = decodeOrThrow(retryResp, retryText, "Failed to add income")
                    return retryList.firstOrNull() ?: throw SupabaseException("Income insert returned empty response")
                }
                throw SupabaseException(
                    when {
                        payload.budgetAllocation == "utilities" -> V24_MIGRATION_REQUIRED_ERROR
                        canV21Retry -> V21_INCOME_MIGRATION_ERROR
                        else -> V23_MIGRATION_REQUIRED_ERROR
                    },
                    activeErr.statusCode,
                    activeErr.errorCode
                )
            }
            throw err
        }
        val list: List<Income> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Income insert returned empty response")
    }

    suspend fun updateIncome(id: String, userId: String, payload: IncomeUpdate): Income {
        val bodyJson = if (
            payload.recurringId != null ||
            payload.budgetAllocation != null ||
            payload.allocationSplits != null
        ) {
            explicitNullJson.encodeToString(payload)
        } else {
            json.encodeToString(payload)
        }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/income") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", INCOME_SELECT)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(bodyJson)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update income"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err) || isIncomeAllocationConstraintException(err)) {
                var activeErr = err
                val canV21Retry = payload.allocationSplits == null &&
                    (payload.budgetAllocation == null || payload.budgetAllocation in V21_INCOME_ALLOCATIONS)
                if (canV21Retry) {
                    val v21Payload = V21IncomeUpdate(
                        walletId = payload.walletId,
                        amount = payload.amount,
                        description = payload.description,
                        incomeDate = payload.incomeDate,
                        recurringId = payload.recurringId,
                        budgetAllocation = payload.budgetAllocation,
                        sinkingFundId = payload.sinkingFundId
                    )
                    val v21Json = if (v21Payload.recurringId != null || v21Payload.budgetAllocation != null) {
                        explicitNullJson.encodeToString(v21Payload)
                    } else {
                        json.encodeToString(v21Payload)
                    }
                    val (v21Resp, v21Text) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/income") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", INCOME_SELECT)
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(v21Json)
                        }
                    }
                    if (v21Resp.status.isSuccess()) {
                        val v21List: List<Income> = json.decodeFromString(v21Text)
                        return v21List.firstOrNull()
                            ?: throw SupabaseException("Income update returned empty response")
                    }
                    val v21Err = SupabaseException(
                        extractErrorMessage(v21Text, "Failed to update income"),
                        v21Resp.status.value,
                        extractErrorCode(v21Text)
                    )
                    if (!isSchemaMissingException(v21Err) && !isIncomeAllocationConstraintException(v21Err)) {
                        throw v21Err
                    }
                    activeErr = v21Err
                }

                val canFallback =
                    (payload.budgetAllocation == null || payload.budgetAllocation == "exclude") &&
                        payload.sinkingFundId == null &&
                        payload.allocationSplits == null
                if (canFallback) {
                    val legacy = LegacyIncomeUpdate(
                        walletId = payload.walletId,
                        amount = payload.amount,
                        description = payload.description,
                        incomeDate = payload.incomeDate,
                        recurringId = payload.recurringId
                    )
                    val legacyJson = if (legacy.recurringId != null) {
                        explicitNullJson.encodeToString(legacy)
                    } else {
                        json.encodeToString(legacy)
                    }
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/income") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("select", INCOME_SELECT)
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(legacyJson)
                        }
                    }
                    val retryList: List<Income> = decodeOrThrow(retryResp, retryText, "Failed to update income")
                    return retryList.firstOrNull() ?: throw SupabaseException("Income update returned empty response")
                }
                throw SupabaseException(
                    when {
                        payload.budgetAllocation == "utilities" -> V24_MIGRATION_REQUIRED_ERROR
                        canV21Retry -> V21_INCOME_MIGRATION_ERROR
                        else -> V23_MIGRATION_REQUIRED_ERROR
                    },
                    activeErr.statusCode,
                    activeErr.errorCode
                )
            }
            throw err
        }
        val list: List<Income> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Income update returned empty response")
    }

    suspend fun deleteIncome(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/income") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete income")
    }

    // --- Recurring Transactions ---

    suspend fun getRecurring(userId: String, activeOnly: Boolean = false): List<RecurringTransaction> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session)
                parameter("select", RECURRING_SELECT)
                parameter("user_id", "eq.$userId")
                if (activeOnly) {
                    parameter("is_active", "eq.true")
                }
                parameter("order", "day_of_month.asc")
            }
        }
        return decodeOrThrow(resp, text, "Failed to load recurring rules")
    }

    private fun usesV2RecurringFeature(
        frequencyType: String,
        endOfMonth: Boolean,
        isVariableBill: Boolean,
        spilloverWantsPct: Double
    ): Boolean {
        val freq = frequencyType.lowercase()
        return freq in setOf("flexible_monthly", "semi_annual", "annual") ||
            endOfMonth ||
            isVariableBill ||
            spilloverWantsPct != 50.0
    }

    suspend fun insertRecurring(payload: RecurringInsert): RecurringTransaction {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", RECURRING_SELECT)
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to create recurring rule"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (!payload.endDate.isNullOrBlank()) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val v2Payload = V2RecurringInsert(
                    userId = payload.userId,
                    type = payload.type,
                    amount = payload.amount,
                    description = payload.description,
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    frequencyType = payload.frequencyType,
                    dayOfMonth = payload.dayOfMonth,
                    startDate = payload.startDate,
                    intervalDays = payload.intervalDays,
                    isActive = payload.isActive,
                    expenseClass = payload.expenseClass,
                    endOfMonth = payload.endOfMonth,
                    isVariableBill = payload.isVariableBill,
                    spilloverWantsPct = payload.spilloverWantsPct
                )
                val (v2Resp, v2Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/recurring_transactions") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", RECURRING_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(listOf(v2Payload)))
                    }
                }
                if (v2Resp.status.isSuccess()) {
                    val v2List: List<RecurringTransaction> = json.decodeFromString(v2Text)
                    return v2List.firstOrNull()
                        ?: throw SupabaseException("Recurring insert returned empty response")
                }
                val v2Err = SupabaseException(
                    extractErrorMessage(v2Text, "Failed to create recurring rule"),
                    v2Resp.status.value,
                    extractErrorCode(v2Text)
                )
                if (!isSchemaMissingException(v2Err)) {
                    throw v2Err
                }
                if (usesV2RecurringFeature(
                        payload.frequencyType,
                        payload.endOfMonth,
                        payload.isVariableBill,
                        payload.spilloverWantsPct
                    )
                ) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v2Err.statusCode, v2Err.errorCode)
                }
                val legacy = LegacyRecurringInsert(
                    userId = payload.userId,
                    type = payload.type,
                    amount = payload.amount,
                    description = payload.description,
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    frequencyType = payload.frequencyType,
                    dayOfMonth = payload.dayOfMonth,
                    startDate = payload.startDate,
                    intervalDays = payload.intervalDays,
                    isActive = payload.isActive
                )
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/recurring_transactions") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", RECURRING_SELECT)
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(listOf(legacy)))
                    }
                }
                val retryList: List<RecurringTransaction> =
                    decodeOrThrow(retryResp, retryText, "Failed to create recurring rule")
                return retryList.firstOrNull()
                    ?: throw SupabaseException("Recurring insert returned empty response")
            }
            throw err
        }
        val list: List<RecurringTransaction> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Recurring insert returned empty response")
    }

    suspend fun updateRecurring(
        id: String,
        userId: String,
        payload: RecurringUpdate
    ): RecurringTransaction {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", RECURRING_SELECT)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(payload))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update recurring rule"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (!payload.endDate.isNullOrBlank()) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val v2Payload = V2RecurringUpdate(
                    type = payload.type,
                    amount = payload.amount,
                    description = payload.description,
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    frequencyType = payload.frequencyType,
                    dayOfMonth = payload.dayOfMonth,
                    startDate = payload.startDate,
                    intervalDays = payload.intervalDays,
                    isActive = payload.isActive,
                    expenseClass = payload.expenseClass,
                    endOfMonth = payload.endOfMonth,
                    isVariableBill = payload.isVariableBill,
                    spilloverWantsPct = payload.spilloverWantsPct
                )
                val (v2Resp, v2Text) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/recurring_transactions") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", RECURRING_SELECT)
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(v2Payload))
                    }
                }
                if (v2Resp.status.isSuccess()) {
                    val v2List: List<RecurringTransaction> = json.decodeFromString(v2Text)
                    return v2List.firstOrNull()
                        ?: throw SupabaseException("Recurring update returned empty response")
                }
                val v2Err = SupabaseException(
                    extractErrorMessage(v2Text, "Failed to update recurring rule"),
                    v2Resp.status.value,
                    extractErrorCode(v2Text)
                )
                if (!isSchemaMissingException(v2Err)) {
                    throw v2Err
                }
                if (usesV2RecurringFeature(
                        payload.frequencyType,
                        payload.endOfMonth,
                        payload.isVariableBill,
                        payload.spilloverWantsPct
                    )
                ) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v2Err.statusCode, v2Err.errorCode)
                }
                val legacy = LegacyRecurringUpdate(
                    type = payload.type,
                    amount = payload.amount,
                    description = payload.description,
                    walletId = payload.walletId,
                    categoryId = payload.categoryId,
                    paymentMethodId = payload.paymentMethodId,
                    frequencyType = payload.frequencyType,
                    dayOfMonth = payload.dayOfMonth,
                    startDate = payload.startDate,
                    intervalDays = payload.intervalDays,
                    isActive = payload.isActive
                )
                val (retryResp, retryText) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/recurring_transactions") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("select", RECURRING_SELECT)
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(legacy))
                    }
                }
                val retryList: List<RecurringTransaction> =
                    decodeOrThrow(retryResp, retryText, "Failed to update recurring rule")
                return retryList.firstOrNull()
                    ?: throw SupabaseException("Recurring update returned empty response")
            }
            throw err
        }
        val list: List<RecurringTransaction> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Recurring update returned empty response")
    }

    suspend fun updateRecurringActive(
        id: String,
        userId: String,
        isActive: Boolean
    ): RecurringTransaction {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("select", RECURRING_SELECT)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody("""{"is_active":$isActive}""")
            }
        }
        val list: List<RecurringTransaction> = decodeOrThrow(resp, text, "Failed to toggle recurring rule")
        return list.firstOrNull() ?: throw SupabaseException("Recurring toggle returned empty response")
    }

    suspend fun updateRecurringLastPosted(id: String, userId: String, lastPostedDate: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody("""{"last_posted_date":"$lastPostedDate"}""")
            }
        }
        verifySuccess(resp, text, "Failed to update recurring last_posted_date")
    }

    suspend fun deleteRecurring(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/recurring_transactions") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        verifySuccess(resp, text, "Failed to delete recurring rule")
    }

    // --- Budget Settings (v1.4.0) ---

    suspend fun getBudgetSettings(userId: String): BudgetSettings? {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/budget_settings") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
            }
        }
        val list: List<BudgetSettings> = decodeOrThrow(resp, text, "Failed to load budget settings")
        return list.firstOrNull()
    }

    suspend fun upsertBudgetSettings(payload: BudgetSettingsUpsert): BudgetSettings {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/budget_settings") {
                applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                parameter("on_conflict", "user_id")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to save budget settings"),
                resp.status.value,
                extractErrorCode(text)
            )
            val isMissingOptionalCol = isSchemaMissingException(err) && (
                text.lowercase().contains("wants_sweep_mode") ||
                    text.lowercase().contains("auto_sort_categories") ||
                    text.lowercase().contains("utilities_budget") ||
                    text.lowercase().contains("grocery_budget") ||
                    err.errorCode?.uppercase() in setOf("PGRST204", "42703")
                )
            if (isMissingOptionalCol) {
                val v28 = V28BudgetSettingsUpsert(
                    userId = payload.userId,
                    emergencyMode = payload.emergencyMode,
                    emergencyValue = payload.emergencyValue,
                    emergencyCurrentBalance = payload.emergencyCurrentBalance,
                    emergencyTarget = payload.emergencyTarget,
                    defaultSpilloverWantsPct = payload.defaultSpilloverWantsPct,
                    groceryBudget = payload.groceryBudget,
                    utilitiesBudget = payload.utilitiesBudget,
                    autoSortCategories = payload.autoSortCategories,
                    updatedAt = payload.updatedAt
                )
                val (v28Resp, v28Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/budget_settings") {
                        applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                        parameter("on_conflict", "user_id")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(v28)))
                    }
                }
                if (v28Resp.status.isSuccess()) {
                    val v28List: List<BudgetSettings> = json.decodeFromString(v28Text)
                    return v28List.firstOrNull()
                        ?: throw SupabaseException("Budget settings save returned empty response")
                }
                val v28Err = SupabaseException(
                    extractErrorMessage(v28Text, "Failed to save budget settings"),
                    v28Resp.status.value,
                    extractErrorCode(v28Text)
                )
                val isMissingV27Col = isSchemaMissingException(v28Err) && (
                    v28Text.lowercase().contains("auto_sort_categories") ||
                        v28Text.lowercase().contains("utilities_budget") ||
                        v28Text.lowercase().contains("grocery_budget") ||
                        v28Err.errorCode?.uppercase() in setOf("PGRST204", "42703")
                    )
                if (!isMissingV27Col) {
                    if (isSchemaMissingException(v28Err)) {
                        throw SupabaseException(MIGRATION_REQUIRED_ERROR, v28Err.statusCode, v28Err.errorCode)
                    }
                    throw v28Err
                }
                val v27 = V27BudgetSettingsUpsert(
                    userId = payload.userId,
                    emergencyMode = payload.emergencyMode,
                    emergencyValue = payload.emergencyValue,
                    emergencyCurrentBalance = payload.emergencyCurrentBalance,
                    emergencyTarget = payload.emergencyTarget,
                    defaultSpilloverWantsPct = payload.defaultSpilloverWantsPct,
                    groceryBudget = payload.groceryBudget,
                    utilitiesBudget = payload.utilitiesBudget,
                    updatedAt = payload.updatedAt
                )
                val (v27Resp, v27Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/budget_settings") {
                        applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                        parameter("on_conflict", "user_id")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(v27)))
                    }
                }
                if (v27Resp.status.isSuccess()) {
                    val v27List: List<BudgetSettings> = json.decodeFromString(v27Text)
                    return v27List.firstOrNull()
                        ?: throw SupabaseException("Budget settings save returned empty response")
                }
                val v27Err = SupabaseException(
                    extractErrorMessage(v27Text, "Failed to save budget settings"),
                    v27Resp.status.value,
                    extractErrorCode(v27Text)
                )
                val isMissingV23Col = isSchemaMissingException(v27Err) && (
                    v27Text.lowercase().contains("utilities_budget") ||
                        v27Text.lowercase().contains("grocery_budget") ||
                        v27Err.errorCode?.uppercase() in setOf("PGRST204", "42703")
                    )
                if (!isMissingV23Col) {
                    if (isSchemaMissingException(v27Err)) {
                        throw SupabaseException(MIGRATION_REQUIRED_ERROR, v27Err.statusCode, v27Err.errorCode)
                    }
                    throw v27Err
                }
                val v23 = V23BudgetSettingsUpsert(
                    userId = payload.userId,
                    emergencyMode = payload.emergencyMode,
                    emergencyValue = payload.emergencyValue,
                    emergencyCurrentBalance = payload.emergencyCurrentBalance,
                    emergencyTarget = payload.emergencyTarget,
                    defaultSpilloverWantsPct = payload.defaultSpilloverWantsPct,
                    groceryBudget = payload.groceryBudget,
                    updatedAt = payload.updatedAt
                )
                val (v23Resp, v23Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/budget_settings") {
                        applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                        parameter("on_conflict", "user_id")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(listOf(v23)))
                    }
                }
                if (v23Resp.status.isSuccess()) {
                    val v23List: List<BudgetSettings> = json.decodeFromString(v23Text)
                    return v23List.firstOrNull()
                        ?: throw SupabaseException("Budget settings save returned empty response")
                }
                val v23Err = SupabaseException(
                    extractErrorMessage(v23Text, "Failed to save budget settings"),
                    v23Resp.status.value,
                    extractErrorCode(v23Text)
                )
                val isMissingGroceryCol = isSchemaMissingException(v23Err) && (
                    v23Text.lowercase().contains("grocery_budget") ||
                        v23Err.errorCode?.uppercase() in setOf("PGRST204", "42703")
                    )
                if (isMissingGroceryCol) {
                    val legacy = LegacyBudgetSettingsUpsert(
                        userId = payload.userId,
                        emergencyMode = payload.emergencyMode,
                        emergencyValue = payload.emergencyValue,
                        emergencyCurrentBalance = payload.emergencyCurrentBalance,
                        emergencyTarget = payload.emergencyTarget,
                        defaultSpilloverWantsPct = payload.defaultSpilloverWantsPct,
                        updatedAt = payload.updatedAt
                    )
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/budget_settings") {
                            applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                            parameter("on_conflict", "user_id")
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(listOf(legacy)))
                        }
                    }
                    if (!retryResp.status.isSuccess()) {
                        val retryErr = SupabaseException(
                            extractErrorMessage(retryText, "Failed to save budget settings"),
                            retryResp.status.value,
                            extractErrorCode(retryText)
                        )
                        if (isSchemaMissingException(retryErr)) {
                            throw SupabaseException(MIGRATION_REQUIRED_ERROR, retryErr.statusCode, retryErr.errorCode)
                        }
                        throw retryErr
                    }
                    val retryList: List<BudgetSettings> = json.decodeFromString(retryText)
                    return retryList.firstOrNull()
                        ?: throw SupabaseException("Budget settings save returned empty response")
                }
                if (isSchemaMissingException(v23Err)) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v23Err.statusCode, v23Err.errorCode)
                }
                throw v23Err
            }
            if (isSchemaMissingException(err)) {
                throw SupabaseException(MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<BudgetSettings> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Budget settings save returned empty response")
    }

    // --- Sinking Funds (v1.4.0) ---

    suspend fun getSinkingFunds(userId: String): List<SinkingFund> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/sinking_funds") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "target_date.asc")
            }
        }
        return decodeOrThrow(resp, text, "Failed to load sinking funds")
    }

    suspend fun insertSinkingFund(payload: SinkingFundInsert): SinkingFund {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/sinking_funds") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to add sinking fund"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (!payload.startDate.isNullOrBlank()) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val v2Payload = V2SinkingFundInsert(
                    userId = payload.userId,
                    name = payload.name,
                    targetAmount = payload.targetAmount,
                    savedAmount = payload.savedAmount,
                    targetDate = payload.targetDate,
                    cadence = payload.cadence,
                    monthlyOverride = payload.monthlyOverride,
                    isActive = payload.isActive
                )
                val (v2Resp, v2Text) = executeAuthenticated { session ->
                    httpClient.post("$baseUrl/rest/v1/sinking_funds") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(listOf(v2Payload)))
                    }
                }
                if (v2Resp.status.isSuccess()) {
                    val v2List: List<SinkingFund> = json.decodeFromString(v2Text)
                    return v2List.firstOrNull()
                        ?: throw SupabaseException("Sinking fund insert returned empty response")
                }
                val v2Err = SupabaseException(
                    extractErrorMessage(v2Text, "Failed to add sinking fund"),
                    v2Resp.status.value,
                    extractErrorCode(v2Text)
                )
                if (isSchemaMissingException(v2Err)) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v2Err.statusCode, v2Err.errorCode)
                }
                throw v2Err
            }
            throw err
        }
        val list: List<SinkingFund> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Sinking fund insert returned empty response")
    }

    suspend fun updateSinkingFund(id: String, userId: String, payload: SinkingFundUpdate): SinkingFund {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/sinking_funds") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(payload))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update sinking fund"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                if (!payload.startDate.isNullOrBlank()) {
                    throw SupabaseException(V27_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                val v2Payload = V2SinkingFundUpdate(
                    name = payload.name,
                    targetAmount = payload.targetAmount,
                    savedAmount = payload.savedAmount,
                    targetDate = payload.targetDate,
                    cadence = payload.cadence,
                    monthlyOverride = payload.monthlyOverride,
                    isActive = payload.isActive
                )
                val (v2Resp, v2Text) = executeAuthenticated { session ->
                    httpClient.patch("$baseUrl/rest/v1/sinking_funds") {
                        applySupabaseAuth(session, prefer = "return=representation")
                        parameter("id", "eq.$id")
                        parameter("user_id", "eq.$userId")
                        contentType(ContentType.Application.Json)
                        setBody(explicitNullJson.encodeToString(v2Payload))
                    }
                }
                if (v2Resp.status.isSuccess()) {
                    val v2List: List<SinkingFund> = json.decodeFromString(v2Text)
                    return v2List.firstOrNull()
                        ?: throw SupabaseException("Sinking fund update returned empty response")
                }
                val v2Err = SupabaseException(
                    extractErrorMessage(v2Text, "Failed to update sinking fund"),
                    v2Resp.status.value,
                    extractErrorCode(v2Text)
                )
                if (isSchemaMissingException(v2Err)) {
                    throw SupabaseException(MIGRATION_REQUIRED_ERROR, v2Err.statusCode, v2Err.errorCode)
                }
                throw v2Err
            }
            throw err
        }
        val list: List<SinkingFund> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Sinking fund update returned empty response")
    }

    suspend fun deleteSinkingFund(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/sinking_funds") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete sinking fund"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    suspend fun deleteSinkingFundClean(fundId: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/rpc/delete_sinking_fund_clean") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(DeleteSinkingFundRpcPayload(fundId)))
            }
        }
        if (resp.status.isSuccess()) return

        val err = SupabaseException(
            extractErrorMessage(text, "Failed to delete sinking fund"),
            resp.status.value,
            extractErrorCode(text)
        )
        if (!isMissingRpcException(err)) {
            throw err
        }

        // Fallback when delete_sinking_fund_clean RPC is not yet deployed
        for (col in listOf("from_sinking_fund_id", "to_sinking_fund_id")) {
            val (btResp, btText) = executeAuthenticated { session ->
                httpClient.delete("$baseUrl/rest/v1/bucket_transfers") {
                    applySupabaseAuth(session)
                    parameter("user_id", "eq.$userId")
                    parameter(col, "eq.$fundId")
                }
            }
            if (!btResp.status.isSuccess()) {
                val btErr = SupabaseException(
                    extractErrorMessage(btText, "Failed to clean up bucket transfers"),
                    btResp.status.value,
                    extractErrorCode(btText)
                )
                if (!isSchemaMissingException(btErr)) throw btErr
            }
        }

        // Revert direct 'sinking' income rows referencing this fund to 'exclude'
        val clearDirectBody = buildJsonObject {
            put("budget_allocation", "exclude")
            put("sinking_fund_id", JsonNull)
        }.toString()
        val (dirResp, dirText) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/income") {
                applySupabaseAuth(session)
                parameter("user_id", "eq.$userId")
                parameter("budget_allocation", "eq.sinking")
                parameter("sinking_fund_id", "eq.$fundId")
                contentType(ContentType.Application.Json)
                setBody(clearDirectBody)
            }
        }
        if (!dirResp.status.isSuccess()) {
            val dirErr = SupabaseException(
                extractErrorMessage(dirText, "Failed to clean up sinking income"),
                dirResp.status.value,
                extractErrorCode(dirText)
            )
            if (!isSchemaMissingException(dirErr)) throw dirErr
        }

        // Strip sinking split or revert to 'exclude' for 'split' income rows referencing this fund
        val splitRowsResult = runCatching {
            fetchAllPages<Income>(fallbackError = "Failed to load split income") { session, from, to ->
                httpClient.get("$baseUrl/rest/v1/income") {
                    applySupabaseAuth(session)
                    header("Range-Unit", "items")
                    header(HttpHeaders.Range, "$from-$to")
                    parameter("select", INCOME_SELECT)
                    parameter("user_id", "eq.$userId")
                    parameter("budget_allocation", "eq.split")
                }
            }
        }
        splitRowsResult.onFailure { splitErr ->
            if (!isSchemaMissingException(splitErr)) throw splitErr
        }
        val splitRows = splitRowsResult.getOrDefault(emptyList())
        for (inc in splitRows) {
            val splits = inc.allocationSplits
            val matchesFund = inc.sinkingFundId == fundId || splits?.sinkingFundId == fundId
            if (!matchesFund) continue

            val wants = (splits?.wants ?: 0.0).coerceAtLeast(0.0)
            val grocery = (splits?.grocery ?: 0.0).coerceAtLeast(0.0)
            val utilities = (splits?.utilities ?: 0.0).coerceAtLeast(0.0)
            val emergency = (splits?.emergency ?: 0.0).coerceAtLeast(0.0)
            val nextMonth = (splits?.nextMonth ?: 0.0).coerceAtLeast(0.0)
            val remainingSum = wants + grocery + utilities + emergency + nextMonth

            val patchBody = if (remainingSum <= 0.0) {
                buildJsonObject {
                    put("budget_allocation", "exclude")
                    put("allocation_splits", JsonNull)
                    put("sinking_fund_id", JsonNull)
                }
            } else {
                val cleanedSplits = buildJsonObject {
                    if (wants > 0.0) put("wants", wants)
                    if (grocery > 0.0) put("grocery", grocery)
                    if (utilities > 0.0) put("utilities", utilities)
                    if (emergency > 0.0) put("emergency", emergency)
                    if (nextMonth > 0.0) put("next_month", nextMonth)
                }
                buildJsonObject {
                    put("allocation_splits", cleanedSplits)
                    put("sinking_fund_id", JsonNull)
                }
            }.toString()

            val (patchResp, patchText) = executeAuthenticated { session ->
                httpClient.patch("$baseUrl/rest/v1/income") {
                    applySupabaseAuth(session)
                    parameter("id", "eq.${inc.id}")
                    parameter("user_id", "eq.$userId")
                    contentType(ContentType.Application.Json)
                    setBody(patchBody)
                }
            }
            if (!patchResp.status.isSuccess()) {
                val patchErr = SupabaseException(
                    extractErrorMessage(patchText, "Failed to update split income"),
                    patchResp.status.value,
                    extractErrorCode(patchText)
                )
                if (!isSchemaMissingException(patchErr)) throw patchErr
            }
        }

        val clearExpBody = buildJsonObject {
            put("sinking_fund_id", JsonNull)
        }.toString()
        val (expResp, expText) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/expenses") {
                applySupabaseAuth(session)
                parameter("user_id", "eq.$userId")
                parameter("sinking_fund_id", "eq.$fundId")
                contentType(ContentType.Application.Json)
                setBody(clearExpBody)
            }
        }
        if (!expResp.status.isSuccess()) {
            val expErr = SupabaseException(
                extractErrorMessage(expText, "Failed to clean up sinking fund expenses"),
                expResp.status.value,
                extractErrorCode(expText)
            )
            if (!isSchemaMissingException(expErr)) throw expErr
        }

        deleteSinkingFund(fundId, userId)
    }

    // --- Variable Bill Months (v1.4.0) ---

    suspend fun getVariableBillMonths(
        userId: String,
        year: Int? = null,
        month: Int? = null
    ): List<VariableBillMonth> {
        return fetchAllPages(fallbackError = "Failed to load variable bill statuses") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/variable_bill_months") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                if (year != null) {
                    parameter("year", "eq.$year")
                }
                if (month != null) {
                    parameter("month", "eq.$month")
                }
                parameter("order", "id.asc")
            }
        }
    }

    suspend fun upsertVariableBillMonth(payload: VariableBillMonthUpsert): VariableBillMonth {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/variable_bill_months") {
                applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=representation")
                parameter("on_conflict", "user_id,recurring_id,year,month")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update variable bill status"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<VariableBillMonth> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Variable bill status save returned empty response")
    }

    // --- Bucket Transfers (v2.4.0) ---

    suspend fun fetchBucketTransfers(userId: String): List<BucketTransfer> {
        return fetchAllPages(fallbackError = "Failed to load bucket transfers") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/bucket_transfers") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "transfer_date.desc,created_at.desc,id.asc")
            }
        }
    }

    suspend fun insertBucketTransfer(payload: BucketTransferInsert): BucketTransfer {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/bucket_transfers") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(explicitNullJson.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to save bucket transfer"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V24_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<BucketTransfer> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Bucket transfer insert returned empty response")
    }

    suspend fun deleteBucketTransfer(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/bucket_transfers") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete bucket transfer"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V24_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    // --- Debt Tracker (v2.8) ---

    suspend fun getDebts(userId: String): List<Debt> {
        return fetchAllPages(fallbackError = "Failed to load debts") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/debts") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "status.asc,lent_date.desc,created_at.desc,id.asc")
            }
        }
    }

    suspend fun insertDebt(payload: DebtInsert): Debt {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/debts") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to save debt"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                val lower = text.lowercase()
                if (lower.contains("direction") || lower.contains("receipt_path")) {
                    val isIOwe = FinanceMath.normalizeDebtDirection(payload.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
                    if (isIOwe || !payload.receiptPath.isNullOrBlank()) {
                        throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                    }
                    val v28Payload = V28DebtInsert(
                        userId = payload.userId,
                        borrowerName = payload.borrowerName,
                        amount = payload.amount,
                        paidAmount = payload.paidAmount,
                        description = payload.description,
                        lentDate = payload.lentDate,
                        dueDate = payload.dueDate,
                        status = payload.status,
                        defaultTrackAsIncome = payload.defaultTrackAsIncome,
                        defaultIncomeAllocation = payload.defaultIncomeAllocation,
                        settledAt = payload.settledAt
                    )
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/debts") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(listOf(v28Payload)))
                        }
                    }
                    val retryList: List<Debt> = decodeOrThrow(retryResp, retryText, "Failed to save debt")
                    return retryList.firstOrNull()
                        ?: throw SupabaseException("Debt insert returned empty response")
                }
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<Debt> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Debt insert returned empty response")
    }

    suspend fun updateDebt(
        id: String,
        userId: String,
        payload: DebtUpdate,
        clearDueDate: Boolean = false,
        clearSettledAt: Boolean = false,
        clearReceiptPath: Boolean = false
    ): Debt {
        val baseJson = json.encodeToString(payload)
        val bodyStr = if (!clearDueDate && !clearSettledAt && !clearReceiptPath) {
            baseJson
        } else {
            val baseObj = json.decodeFromString<JsonObject>(baseJson)
            buildJsonObject {
                for ((k, v) in baseObj) put(k, v)
                if (clearDueDate) put("due_date", JsonNull)
                if (clearSettledAt) put("settled_at", JsonNull)
                if (clearReceiptPath) put("receipt_path", JsonNull)
            }.toString()
        }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/debts") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(bodyStr)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update debt"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                val lower = text.lowercase()
                if (lower.contains("direction") || lower.contains("receipt_path")) {
                    val isIOwe = payload.direction != null &&
                        FinanceMath.normalizeDebtDirection(payload.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
                    if (isIOwe || !payload.receiptPath.isNullOrBlank()) {
                        throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                    }
                    val v28Payload = V28DebtUpdate(
                        borrowerName = payload.borrowerName,
                        amount = payload.amount,
                        paidAmount = payload.paidAmount,
                        description = payload.description,
                        lentDate = payload.lentDate,
                        dueDate = payload.dueDate,
                        status = payload.status,
                        defaultTrackAsIncome = payload.defaultTrackAsIncome,
                        defaultIncomeAllocation = payload.defaultIncomeAllocation,
                        settledAt = payload.settledAt,
                        updatedAt = payload.updatedAt
                    )
                    val v28Base = json.encodeToString(v28Payload)
                    val v28Body = if (!clearDueDate && !clearSettledAt) {
                        v28Base
                    } else {
                        val baseObj = json.decodeFromString<JsonObject>(v28Base)
                        buildJsonObject {
                            for ((k, v) in baseObj) put(k, v)
                            if (clearDueDate) put("due_date", JsonNull)
                            if (clearSettledAt) put("settled_at", JsonNull)
                        }.toString()
                    }
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.patch("$baseUrl/rest/v1/debts") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            parameter("id", "eq.$id")
                            parameter("user_id", "eq.$userId")
                            contentType(ContentType.Application.Json)
                            setBody(v28Body)
                        }
                    }
                    val retryList: List<Debt> = decodeOrThrow(retryResp, retryText, "Failed to update debt")
                    return retryList.firstOrNull()
                        ?: throw SupabaseException("Debt update returned empty response")
                }
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<Debt> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Debt update returned empty response")
    }

    suspend fun deleteDebt(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/debts") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete debt"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    suspend fun getDebtPayments(userId: String, debtId: String? = null): List<DebtPayment> {
        return fetchAllPages(fallbackError = "Failed to load debt payments") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/debt_payments") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                if (!debtId.isNullOrBlank()) {
                    parameter("debt_id", "eq.$debtId")
                }
                parameter("order", "paid_date.desc,created_at.desc,id.asc")
            }
        }
    }

    suspend fun insertDebtPayment(payload: DebtPaymentInsert): DebtPayment {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/debt_payments") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to record debt payment"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                val lower = text.lowercase()
                if (lower.contains("track_as_expense") || lower.contains("expense_id")) {
                    if (payload.trackAsExpense || !payload.expenseId.isNullOrBlank()) {
                        throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                    }
                    val v28Payload = V28DebtPaymentInsert(
                        userId = payload.userId,
                        debtId = payload.debtId,
                        amount = payload.amount,
                        paidDate = payload.paidDate,
                        trackAsIncome = payload.trackAsIncome,
                        incomeAllocation = payload.incomeAllocation,
                        incomeId = payload.incomeId,
                        note = payload.note
                    )
                    val (retryResp, retryText) = executeAuthenticated { session ->
                        httpClient.post("$baseUrl/rest/v1/debt_payments") {
                            applySupabaseAuth(session, prefer = "return=representation")
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(listOf(v28Payload)))
                        }
                    }
                    val retryList: List<DebtPayment> = decodeOrThrow(retryResp, retryText, "Failed to record debt payment")
                    return retryList.firstOrNull()
                        ?: throw SupabaseException("Debt payment insert returned empty response")
                }
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<DebtPayment> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Debt payment insert returned empty response")
    }

    suspend fun deleteDebtPayment(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/debt_payments") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete debt payment"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    // --- Smart Categories (v2.8) ---

    suspend fun getCategoryKeywordStats(userId: String): List<CategoryKeywordStat> {
        return fetchAllPages(fallbackError = "Failed to load category keyword stats") { session, from, to ->
            httpClient.get("$baseUrl/rest/v1/category_keyword_stats") {
                applySupabaseAuth(session)
                header("Range-Unit", "items")
                header(HttpHeaders.Range, "$from-$to")
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "hit_count.desc,last_used_at.desc")
            }
        }
    }

    suspend fun getCategoryUsageSummary(): List<CategoryUsageSummary> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/rpc/get_category_usage_summary") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to load category usage summary"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isMissingRpcException(err)) {
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        return json.decodeFromString(text)
    }

    suspend fun recordCategoryKeywordUsage(description: String, categoryId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/rpc/record_category_keyword_usage") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        RecordCategoryKeywordUsageRpcPayload(
                            description = description,
                            categoryId = categoryId
                        )
                    )
                )
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to record category keyword usage"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isMissingRpcException(err)) {
                throw SupabaseException(V28_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    // --- Expense Templates (v2.0.0 / Migration v2.10) ---

    suspend fun fetchExpenseTemplates(userId: String): List<ExpenseTemplate> {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.get("$baseUrl/rest/v1/expense_templates") {
                applySupabaseAuth(session)
                parameter("select", "*")
                parameter("user_id", "eq.$userId")
                parameter("order", "sort_order.asc,created_at.asc,id.asc")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to load expense templates"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                return emptyList()
            }
            throw err
        }
        return json.decodeFromString(text)
    }

    suspend fun createExpenseTemplate(payload: ExpenseTemplateInsert): ExpenseTemplate {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/rest/v1/expense_templates") {
                applySupabaseAuth(session, prefer = "return=representation")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(listOf(payload)))
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to save expense template"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<ExpenseTemplate> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Expense template insert returned empty response")
    }

    suspend fun updateExpenseTemplate(
        id: String,
        userId: String,
        payload: ExpenseTemplateUpdate,
        clearDescription: Boolean = false,
        clearCategoryId: Boolean = false,
        clearPaymentMethodId: Boolean = false
    ): ExpenseTemplate {
        val baseJson = json.encodeToString(payload)
        val bodyStr = if (!clearDescription && !clearCategoryId && !clearPaymentMethodId) {
            baseJson
        } else {
            val baseObj = json.decodeFromString<JsonObject>(baseJson)
            buildJsonObject {
                for ((k, v) in baseObj) put(k, v)
                if (clearDescription) put("description", JsonNull)
                if (clearCategoryId) put("category_id", JsonNull)
                if (clearPaymentMethodId) put("payment_method_id", JsonNull)
            }.toString()
        }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.patch("$baseUrl/rest/v1/expense_templates") {
                applySupabaseAuth(session, prefer = "return=representation")
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
                contentType(ContentType.Application.Json)
                setBody(bodyStr)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to update expense template"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        val list: List<ExpenseTemplate> = json.decodeFromString(text)
        return list.firstOrNull() ?: throw SupabaseException("Expense template update returned empty response")
    }

    suspend fun deleteExpenseTemplate(id: String, userId: String) {
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/expense_templates") {
                applySupabaseAuth(session)
                parameter("id", "eq.$id")
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to delete expense template"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
    }

    // --- Private Receipts Storage API (v2.0.0 / Migration v2.10) ---

    private fun validateReceiptPath(path: String): String {
        val clean = path.trim()
        if (clean.isEmpty() || !RECEIPT_PATH_REGEX.matches(clean) || clean.contains("..")) {
            throw IllegalArgumentException("Invalid receipt path format. Expected <userId>/<kind>/<id>.<ext>.")
        }
        return clean
    }

    private fun encodeStoragePath(path: String): String {
        return path.split("/").joinToString("/") { it.encodeURLPathPart() }
    }

    suspend fun uploadReceipt(bytes: ByteArray, path: String, mimeType: String): String {
        val validPath = validateReceiptPath(path)
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("Receipt file is empty.")
        }
        if (bytes.size > MAX_RECEIPT_BYTES) {
            throw IllegalArgumentException("Receipt file exceeds 5 MB limit.")
        }
        val normalizedMime = mimeType.trim().lowercase()
        if (normalizedMime !in ALLOWED_RECEIPT_MIME) {
            throw IllegalArgumentException("Unsupported receipt image type: $mimeType")
        }
        val encodedPath = encodeStoragePath(validPath)
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/storage/v1/object/$RECEIPTS_BUCKET/$encodedPath") {
                applySupabaseAuth(session)
                header("x-upsert", "true")
                contentType(ContentType.parse(normalizedMime))
                setBody(bytes)
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to upload receipt"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err) || text.lowercase().contains("bucket not found")) {
                throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
            }
            throw err
        }
        return validPath
    }

    suspend fun createReceiptSignedUrl(path: String, expiresInSec: Int = 3600): String {
        val validPath = validateReceiptPath(path)
        val encodedPath = encodeStoragePath(validPath)
        val safeExpiry = expiresInSec.coerceIn(60, 86400)
        val (resp, text) = executeAuthenticated { session ->
            httpClient.post("$baseUrl/storage/v1/object/sign/$RECEIPTS_BUCKET/$encodedPath") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(StorageSignRequest(expiresIn = safeExpiry)))
            }
        }
        val signResp: StorageSignResponse = decodeOrThrow(resp, text, "Failed to create receipt link")
        val rawSigned = signResp.signedUrl ?: signResp.signedUrlAlt
            ?: throw SupabaseException("Receipt signed URL response was empty")
        return when {
            rawSigned.startsWith("http://") || rawSigned.startsWith("https://") -> rawSigned
            rawSigned.startsWith("/storage/v1") -> "$baseUrl$rawSigned"
            rawSigned.startsWith("/") -> "$baseUrl/storage/v1$rawSigned"
            else -> "$baseUrl/storage/v1/$rawSigned"
        }
    }

    suspend fun downloadReceiptBytes(path: String): ByteArray {
        val validPath = validateReceiptPath(path)
        val encodedPath = encodeStoragePath(validPath)
        val (resp, bytes) = executeAuthenticatedBytes { session ->
            httpClient.get("$baseUrl/storage/v1/object/authenticated/$RECEIPTS_BUCKET/$encodedPath") {
                applySupabaseAuth(session)
            }
        }
        if (!resp.status.isSuccess()) {
            val text = runCatching { bytes.decodeToString() }.getOrDefault("")
            throw SupabaseException(
                extractErrorMessage(text, "Failed to download receipt"),
                resp.status.value,
                extractErrorCode(text)
            )
        }
        return bytes
    }

    suspend fun deleteReceipt(path: String) {
        val validPath = validateReceiptPath(path)
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/storage/v1/object/$RECEIPTS_BUCKET") {
                applySupabaseAuth(session)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(StorageDeleteRequest(prefixes = listOf(validPath))))
            }
        }
        verifySuccess(resp, text, "Failed to delete receipt")
    }

    // --- Backup Restore Table Helpers (v2.0.0) ---

    suspend fun fetchExistingIdsForTable(table: String, userId: String): Set<String> {
        require(table in FinanceMath.RESTORE_INSERT_ORDER) { "Unsupported restore table: $table" }
        if (table == "budget_settings") {
            val (resp, text) = executeAuthenticated { session ->
                httpClient.get("$baseUrl/rest/v1/budget_settings") {
                    applySupabaseAuth(session)
                    parameter("select", "user_id")
                    parameter("user_id", "eq.$userId")
                    parameter("limit", "1")
                }
            }
            if (!resp.status.isSuccess()) {
                val err = SupabaseException(
                    extractErrorMessage(text, "Failed to inspect budget_settings"),
                    resp.status.value,
                    extractErrorCode(text)
                )
                if (isSchemaMissingException(err)) return emptySet()
                throw err
            }
            val arr = runCatching { json.decodeFromString<JsonArray>(text) }.getOrNull() ?: return emptySet()
            return if (arr.isNotEmpty()) setOf(userId) else emptySet()
        }
        if (table == "category_keyword_stats") {
            return emptySet()
        }
        return try {
            val rows: List<IdOnlyRow> = fetchAllPages(fallbackError = "Failed to fetch existing IDs for $table") { session, from, to ->
                httpClient.get("$baseUrl/rest/v1/$table") {
                    applySupabaseAuth(session)
                    header("Range-Unit", "items")
                    header(HttpHeaders.Range, "$from-$to")
                    parameter("select", "id")
                    parameter("user_id", "eq.$userId")
                }
            }
            rows.mapTo(mutableSetOf()) { it.id }
        } catch (err: Throwable) {
            if (isSchemaMissingException(err)) emptySet() else throw err
        }
    }

    suspend fun upsertRowsBatch(
        table: String,
        rows: List<JsonObject>,
        onConflict: String = "id",
        chunkSize: Int = 100
    ): Int {
        require(table in FinanceMath.RESTORE_INSERT_ORDER) { "Unsupported restore table: $table" }
        if (rows.isEmpty()) return 0
        val safeChunk = chunkSize.coerceIn(1, 500)
        var inserted = 0
        for (chunk in rows.chunked(safeChunk)) {
            val bodyStr = json.encodeToString(JsonArray.serializer(), JsonArray(chunk))
            val (resp, text) = executeAuthenticated { session ->
                httpClient.post("$baseUrl/rest/v1/$table") {
                    applySupabaseAuth(session, prefer = "resolution=merge-duplicates,return=minimal")
                    if (onConflict.isNotBlank()) {
                        parameter("on_conflict", onConflict)
                    }
                    contentType(ContentType.Application.Json)
                    setBody(bodyStr)
                }
            }
            if (!resp.status.isSuccess()) {
                val err = SupabaseException(
                    extractErrorMessage(text, "Failed to restore rows into $table"),
                    resp.status.value,
                    extractErrorCode(text)
                )
                if (isSchemaMissingException(err)) {
                    throw SupabaseException(V2_10_MIGRATION_REQUIRED_ERROR, err.statusCode, err.errorCode)
                }
                throw err
            }
            inserted += chunk.size
        }
        return inserted
    }

    suspend fun deleteAllUserRowsForTable(table: String, userId: String) {
        require(table in FinanceMath.RESTORE_INSERT_ORDER) { "Unsupported restore table: $table" }
        val (resp, text) = executeAuthenticated { session ->
            httpClient.delete("$baseUrl/rest/v1/$table") {
                applySupabaseAuth(session)
                parameter("user_id", "eq.$userId")
            }
        }
        if (!resp.status.isSuccess()) {
            val err = SupabaseException(
                extractErrorMessage(text, "Failed to clear existing rows in $table"),
                resp.status.value,
                extractErrorCode(text)
            )
            if (isSchemaMissingException(err)) {
                return
            }
            throw err
        }
    }

    companion object {
        const val OWNER_EMAIL = "ec.mataac@gmail.com"
        const val MIGRATION_REQUIRED_ERROR =
            "Run the v1.4.0 SQL migration in Supabase SQL Editor first."
        const val V21_INCOME_MIGRATION_ERROR =
            "Run supabase/migrations/20261201_v2_1_income_allocation.sql in Supabase SQL Editor to enable income budget allocation."
        const val V23_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261202_v2_3_windfall_splits_and_autosweep.sql in Supabase SQL Editor first."
        const val V24_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261206_v2_4_utilities_budget_and_bucket_transfers.sql in Supabase SQL Editor first."
        const val V25_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261206_v2_5_billing_installments_safety.sql in Supabase SQL Editor first."
        const val V27_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261207_v2_7_forecast_sinking_spend_and_end_date.sql in Supabase SQL Editor first."
        const val V28_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261213_v2_8_debts_early_pay_smart_categories.sql in Supabase SQL Editor first."
        const val V2_10_MIGRATION_REQUIRED_ERROR =
            "Run supabase/migrations/20261224_v2_10_v2_release.sql in Supabase SQL Editor first."

        const val RECEIPTS_BUCKET = "receipts"
        const val MAX_RECEIPT_BYTES = 5 * 1024 * 1024
        val ALLOWED_RECEIPT_MIME: Set<String> = setOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/heic",
            "image/heif"
        )
        private val RECEIPT_PATH_REGEX = Regex("""^[^/\\]+/[^/\\]+/[^/\\]+\.[A-Za-z0-9]+$""")

        private const val DEFAULT_PAGE_SIZE = 1000

        private val V21_INCOME_ALLOCATIONS = setOf("exclude", "budget", "wants", "emergency", "sinking")

        private const val EXPENSE_SELECT =
            "*,wallets(name,color),categories(name,icon),payment_methods(label,type)"
        private const val INCOME_SELECT =
            "*,wallets(name,color)"
        private const val RECURRING_SELECT =
            "*,wallets(name,color),categories(name,icon),payment_methods(label,type)"

        private val SCHEMA_MISSING_CODES = setOf("PGRST205", "PGRST204", "42P01", "42703")

        fun isSchemaMissingException(err: Throwable): Boolean {
            if (err is SupabaseException) {
                if (err.statusCode == 404) return true
                if (err.errorCode?.uppercase() in SCHEMA_MISSING_CODES) return true
            }
            val msg = err.message?.lowercase().orEmpty()
            return msg.contains("pgrst205") ||
                msg.contains("pgrst204") ||
                msg.contains("42p01") ||
                msg.contains("42703") ||
                msg.contains("schema cache") ||
                msg.contains("does not exist") ||
                msg.contains("could not find the table") ||
                msg.contains("could not find the ") ||
                (msg.contains("frequency_type") && msg.contains("check constraint"))
        }

        fun isUniqueViolationException(err: Throwable): Boolean {
            if (err is SupabaseException) {
                if (err.errorCode == "23505" || err.statusCode == 409) return true
            }
            val msg = err.message?.lowercase().orEmpty()
            return msg.contains("23505") || msg.contains("duplicate key")
        }

        fun isMissingRpcException(err: Throwable): Boolean {
            if (isSchemaMissingException(err)) return true
            if (err is SupabaseException) {
                val code = err.errorCode?.uppercase()
                if (code == "PGRST202" || code == "42883") return true
            }
            val msg = err.message?.lowercase().orEmpty()
            return msg.contains("pgrst202") ||
                msg.contains("42883") ||
                msg.contains("could not find the function")
        }

        fun isIncomeAllocationConstraintException(err: Throwable): Boolean {
            if (err is SupabaseException && err.errorCode == "23514") {
                return true
            }
            val msg = err.message?.lowercase().orEmpty()
            return msg.contains("23514") ||
                msg.contains("income_budget_allocation_check") ||
                msg.contains("allocation_splits") ||
                (msg.contains("budget_allocation") && msg.contains("check constraint"))
        }

        private val policyJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val PERMANENT_REFRESH_ERROR_CODES = setOf(
            "refresh_token_not_found",
            "refresh_token_already_used",
            "session_not_found",
            "session_expired",
            "bad_jwt",
            "user_not_found",
            "user_banned"
        )

        private val PERMANENT_REFRESH_TEXT_MARKERS = listOf(
            "invalid refresh token",
            "refresh token not found",
            "already used",
            "invalid_grant"
        )

        internal fun isAllowedOwnerEmail(email: String): Boolean =
            email.trim().lowercase() == OWNER_EMAIL

        internal fun shouldClearSessionOnRefreshFailure(statusCode: Int, bodyText: String): Boolean {
            if (statusCode >= 500 || statusCode == 408 || statusCode == 429 || statusCode !in setOf(400, 401, 403)) {
                return false
            }
            if (bodyText.isBlank()) return false

            val parsed = runCatching { policyJson.decodeFromString<JsonObject>(bodyText) }.getOrNull()
                ?: return false

            fun field(name: String): String =
                (parsed[name] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

            val error = field("error")
            val errorCode = field("error_code").lowercase()
            val msg = field("msg")
            val message = field("message")
            val errorDescription = field("error_description")

            if (error.equals("invalid_grant", ignoreCase = true)) {
                return true
            }
            if (errorCode in PERMANENT_REFRESH_ERROR_CODES) {
                return true
            }

            val combined = listOf(error, errorCode, msg, message, errorDescription)
                .joinToString(" ")
                .lowercase()
            return PERMANENT_REFRESH_TEXT_MARKERS.any { marker -> combined.contains(marker) }
        }
    }
}
