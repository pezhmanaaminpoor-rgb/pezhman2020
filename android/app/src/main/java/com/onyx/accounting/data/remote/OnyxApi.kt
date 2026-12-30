package com.onyx.accounting.data.remote

import android.os.Build
import com.google.gson.annotations.SerializedName
import com.onyx.accounting.core.security.SecurePrefs
import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

data class HealthDto(val status: String, val brand: String, val version: String, val developer: String)

data class LoginRequest(
    val username: String,
    val password: String,
    @SerializedName("device_uuid") val deviceUuid: String,
    @SerializedName("device_name") val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val platform: String = "android",
    @SerializedName("app_version") val appVersion: String = "1.0.0"
)

data class UserDto(
    val id: Int,
    val username: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("role_code") val roleCode: String,
    @SerializedName("role_title") val roleTitle: String,
    @SerializedName("is_active") val isActive: Boolean = true
)

data class LoginResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    val user: UserDto
)

data class GoldRatesDto(
    @SerializedName("gold_rate_18k") val goldRate18k: Long,
    @SerializedName("mazaneh_rate") val mazanehRate: Long,
    @SerializedName("default_profit_percent") val defaultProfitPercent: Double,
    @SerializedName("tax_rate_percent") val taxRatePercent: Double,
    @SerializedName("vat_on_ojrat_only") val vatOnOjratOnly: Boolean
)

data class GoldRatesUpdateReq(
    @SerializedName("gold_rate_18k") val goldRate18k: Long? = null,
    @SerializedName("mazaneh_rate") val mazanehRate: Long? = null,
    @SerializedName("default_profit_percent") val defaultProfitPercent: Double? = null,
    @SerializedName("tax_rate_percent") val taxRatePercent: Double? = null,
    @SerializedName("vat_on_ojrat_only") val vatOnOjratOnly: Boolean? = null
)

data class CategoryDto(val id: Int, val name: String, val slug: String)
data class WarehouseDto(val id: Int, val code: String, val name: String, @SerializedName("is_default") val isDefault: Boolean)

data class ProductDto(
    val id: Int,
    val sku: String,
    val barcode: String?,
    val name: String,
    @SerializedName("category_id") val categoryId: Int?,
    @SerializedName("category_name") val categoryName: String?,
    val purity: String,
    @SerializedName("weight_gram") val weightGram: Double,
    @SerializedName("stone_weight_gram") val stoneWeightGram: Double = 0.0,
    @SerializedName("ojrat_type") val ojratType: String = "PERCENT",
    @SerializedName("ojrat_value") val ojratValue: Double = 0.0,
    @SerializedName("profit_percent") val profitPercent: Double = 7.0,
    @SerializedName("use_live_gold_price") val useLiveGoldPrice: Boolean = false,
    @SerializedName("purchase_price") val purchasePrice: Long = 0,
    @SerializedName("sale_price") val salePrice: Long,
    @SerializedName("min_stock") val minStock: Double = 1.0,
    @SerializedName("total_stock") val totalStock: Double,
    @SerializedName("low_stock") val lowStock: Boolean = false,
    val description: String? = "",
    @SerializedName("image_url") val imageUrl: String?,
    @SerializedName("show_in_storefront") val showInStorefront: Boolean = true,
    val version: Int
)

data class ProductCreateReq(
    val sku: String,
    val barcode: String? = null,
    val name: String,
    @SerializedName("category_id") val categoryId: Int? = null,
    val purity: String = "18K",
    @SerializedName("weight_gram") val weightGram: Double = 0.0,
    @SerializedName("stone_weight_gram") val stoneWeightGram: Double = 0.0,
    @SerializedName("ojrat_type") val ojratType: String = "PERCENT",
    @SerializedName("ojrat_value") val ojratValue: Double = 0.0,
    @SerializedName("profit_percent") val profitPercent: Double = 7.0,
    @SerializedName("use_live_gold_price") val useLiveGoldPrice: Boolean = true,
    @SerializedName("purchase_price") val purchasePrice: Long = 0,
    @SerializedName("sale_price") val salePrice: Long = 0,
    @SerializedName("initial_stock") val initialStock: Double = 1.0,
    @SerializedName("min_stock") val minStock: Double = 1.0,
    val description: String = "",
    @SerializedName("show_in_storefront") val showInStorefront: Boolean = true
)

data class StockMovementReq(
    @SerializedName("product_id") val productId: Int,
    @SerializedName("warehouse_id") val warehouseId: Int,
    @SerializedName("movement_type") val movementType: String,
    val quantity: Double,
    val note: String = ""
)

data class SalesSummaryDto(val daily: Long, val weekly: Long, val monthly: Long)
data class FinanceSummaryDto(
    @SerializedName("total_revenue") val totalRevenue: Long,
    @SerializedName("total_expense") val totalExpense: Long,
    @SerializedName("net_profit") val netProfit: Long,
    @SerializedName("total_debtors") val totalDebtors: Long,
    @SerializedName("total_creditors") val totalCreditors: Long
)
data class LowStockItemDto(val id: Int, val sku: String, val name: String, @SerializedName("total_stock") val totalStock: Double, @SerializedName("min_stock") val minStock: Double)
data class InventorySummaryDto(
    @SerializedName("product_count") val productCount: Int,
    @SerializedName("inventory_value") val inventoryValue: Long = 0,
    @SerializedName("low_stock_count") val lowStockCount: Int,
    @SerializedName("low_stock_items") val lowStockItems: List<LowStockItemDto> = emptyList(),
    @SerializedName("total_gold_weight_gram") val totalGoldWeightGram: Double = 0.0
)
data class GoldDashboardDto(
    @SerializedName("gold_rate_18k") val goldRate18k: Long = 5500000,
    @SerializedName("mazaneh_rate") val mazanehRate: Long = 23824900,
    @SerializedName("vault_18k_balance_gram") val vault18kBalanceGram: Double = 0.0,
    @SerializedName("pending_checks_count") val pendingChecksCount: Int = 0,
    @SerializedName("pending_orders_count") val pendingOrdersCount: Int = 0
)
data class SalesChartPointDto(val date: String, val amount: Long)
data class AuditSummaryDto(val id: Int, val username: String?, val action: String, @SerializedName("entity_type") val entityType: String?)
data class DashboardSummaryDto(
    @SerializedName("jalali_today") val jalaliToday: String,
    val sales: SalesSummaryDto,
    val finance: FinanceSummaryDto,
    val inventory: InventorySummaryDto,
    val gold: GoldDashboardDto? = null,
    @SerializedName("invoice_count") val invoiceCount: Int,
    @SerializedName("sales_chart") val salesChart: List<SalesChartPointDto> = emptyList(),
    @SerializedName("recent_activity") val recentActivity: List<AuditSummaryDto> = emptyList()
)

data class CustomerDto(
    val id: Int,
    val code: String,
    @SerializedName("full_name") val fullName: String,
    val mobile: String? = "",
    @SerializedName("national_id") val nationalId: String? = "",
    val address: String? = "",
    @SerializedName("customer_group") val customerGroup: String = "عادی",
    @SerializedName("credit_limit") val creditLimit: Long = 0,
    val balance: Long = 0,
    @SerializedName("gold_balance_gram") val goldBalanceGram: Double = 0.0
)

data class CustomerCreateReq(
    @SerializedName("full_name") val fullName: String,
    val mobile: String = "",
    @SerializedName("national_id") val nationalId: String = "",
    val address: String = "",
    @SerializedName("customer_group") val customerGroup: String = "عادی",
    @SerializedName("credit_limit") val creditLimit: Long = 0
)

data class CustomerLedgerLineDto(
    @SerializedName("entry_no") val entryNo: String,
    @SerializedName("jalali_date") val jalaliDate: String,
    val description: String,
    val debit: Long,
    val credit: Long
)

data class CustomerStatementDto(
    val customer: CustomerDto,
    val invoices: List<InvoiceDto>,
    val ledger: List<CustomerLedgerLineDto>
)

data class InvoiceItemReq(
    @SerializedName("product_id") val productId: Int? = null,
    val sku: String? = null,
    @SerializedName("product_name") val productName: String? = null,
    @SerializedName("weight_gram") val weightGram: Double? = null,
    @SerializedName("stone_weight_gram") val stoneWeightGram: Double? = 0.0,
    val purity: String? = "18K",
    @SerializedName("ojrat_type") val ojratType: String? = "PERCENT",
    @SerializedName("ojrat_value") val ojratValue: Double? = 0.0,
    @SerializedName("profit_percent") val profitPercent: Double? = 7.0,
    @SerializedName("gold_rate_18k") val goldRate18k: Long? = null,
    @SerializedName("use_gold_formula") val useGoldFormula: Boolean = false,
    val quantity: Double = 1.0,
    @SerializedName("unit_price") val unitPrice: Long? = null,
    @SerializedName("discount_amount") val discountAmount: Long = 0
)

data class InvoiceCreateReq(
    @SerializedName("invoice_type") val invoiceType: String = "SALE",
    @SerializedName("is_official") val isOfficial: Boolean = true,
    @SerializedName("customer_id") val customerId: Int? = null,
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("customer_phone") val customerPhone: String? = null,
    @SerializedName("gold_rate_18k") val goldRate18k: Long? = null,
    @SerializedName("apply_tax") val applyTax: Boolean = true,
    @SerializedName("vat_on_ojrat_only") val vatOnOjratOnly: Boolean = true,
    @SerializedName("trade_in_weight_gram") val tradeInWeightGram: Double = 0.0,
    @SerializedName("trade_in_purity") val tradeInPurity: String = "18K",
    @SerializedName("trade_in_price_per_gram") val tradeInPricePerGram: Long = 0,
    @SerializedName("trade_in_amount") val tradeInAmount: Long = 0,
    @SerializedName("discount_amount") val discountAmount: Long = 0,
    @SerializedName("paid_amount") val paidAmount: Long? = null,
    @SerializedName("cash_paid") val cashPaid: Long? = null,
    @SerializedName("card_paid") val cardPaid: Long? = null,
    @SerializedName("payment_method") val paymentMethod: String = "CASH",
    val notes: String = "",
    @SerializedName("idempotency_key") val idempotencyKey: String,
    val items: List<InvoiceItemReq>
)

data class InvoiceItemDto(
    val id: Int,
    val sku: String,
    @SerializedName("product_name") val productName: String,
    @SerializedName("weight_gram") val weightGram: Double,
    val purity: String,
    @SerializedName("ojrat_amount") val ojratAmount: Long = 0,
    @SerializedName("profit_amount") val profitAmount: Long = 0,
    val quantity: Double,
    @SerializedName("unit_price") val unitPrice: Long,
    @SerializedName("line_total") val lineTotal: Long
)

data class InvoiceDto(
    val id: Int,
    @SerializedName("invoice_number") val invoiceNumber: String,
    @SerializedName("invoice_type") val invoiceType: String,
    val status: String,
    @SerializedName("jalali_datetime") val jalaliDatetime: String,
    @SerializedName("customer_snapshot") val customerSnapshot: Map<String, Any>? = null,
    @SerializedName("gold_rate_18k") val goldRate18k: Long = 0,
    @SerializedName("trade_in_weight_gram") val tradeInWeightGram: Double = 0.0,
    @SerializedName("trade_in_amount") val tradeInAmount: Long = 0,
    val subtotal: Long = 0,
    @SerializedName("discount_amount") val discountAmount: Long = 0,
    @SerializedName("tax_amount") val taxAmount: Long = 0,
    @SerializedName("total_amount") val totalAmount: Long,
    @SerializedName("cash_paid") val cashPaid: Long = 0,
    @SerializedName("card_paid") val cardPaid: Long = 0,
    @SerializedName("paid_amount") val paidAmount: Long = 0,
    @SerializedName("remaining_amount") val remainingAmount: Long = 0,
    @SerializedName("verification_code") val verificationCode: String,
    @SerializedName("payload_hash") val payloadHash: String = "",
    @SerializedName("issuer_name") val issuerName: String = "",
    val items: List<InvoiceItemDto> = emptyList()
)

data class VerifyResponseDto(
    val found: Boolean,
    val authentic: Boolean,
    @SerializedName("invoice_number") val invoiceNumber: String?,
    @SerializedName("status_fa") val statusFa: String?,
    @SerializedName("total_amount") val totalAmount: Long?,
    @SerializedName("jalali_datetime") val jalaliDatetime: String?,
    @SerializedName("issuer_name") val issuerName: String? = null,
    @SerializedName("customer_name") val customerName: String? = null
)

data class AccountDto(
    val id: Int,
    val code: String,
    val name: String,
    @SerializedName("account_type") val accountType: String,
    val level: Int,
    @SerializedName("is_cash_bank") val isCashBank: Boolean,
    val balance: Long
)

data class JournalEntryDto(
    val id: Int,
    @SerializedName("entry_no") val entryNo: String,
    @SerializedName("jalali_date") val jalaliDate: String,
    val description: String,
    @SerializedName("source_type") val sourceType: String?,
    @SerializedName("total_debit") val totalDebit: Long,
    @SerializedName("total_credit") val totalCredit: Long
)

data class JournalLineReq(
    @SerializedName("account_id") val accountId: Int,
    val debit: Long = 0,
    val credit: Long = 0,
    val description: String = ""
)

data class JournalEntryCreateReq(val description: String, val lines: List<JournalLineReq>)

data class PaymentDto(
    val id: Int,
    @SerializedName("payment_no") val paymentNo: String,
    val direction: String,
    val method: String,
    @SerializedName("account_name") val accountName: String,
    @SerializedName("customer_name") val customerName: String,
    val amount: Long,
    @SerializedName("jalali_date") val jalaliDate: String,
    val note: String
)

data class PaymentCreateReq(
    val direction: String,
    val method: String = "CASH",
    @SerializedName("customer_id") val customerId: Int? = null,
    val amount: Long,
    val note: String = ""
)

data class CheckDto(
    val id: Int,
    @SerializedName("check_no") val checkNo: String,
    @SerializedName("sayyad_id") val sayyadId: String?,
    val direction: String,
    @SerializedName("bank_name") val bankName: String,
    val amount: Long,
    @SerializedName("due_date_jalali") val dueDateJalali: String,
    @SerializedName("customer_name") val customerName: String?,
    val status: String
)

data class CheckCreateReq(
    @SerializedName("check_no") val checkNo: String,
    @SerializedName("sayyad_id") val sayyadId: String = "",
    val direction: String = "RECEIVED",
    @SerializedName("bank_name") val bankName: String,
    val amount: Long,
    @SerializedName("due_date_jalali") val dueDateJalali: String,
    @SerializedName("customer_id") val customerId: Int? = null,
    val note: String = ""
)

data class ProfitLossDto(
    @SerializedName("total_revenue") val totalRevenue: Long,
    @SerializedName("total_expense") val totalExpense: Long,
    @SerializedName("net_profit") val netProfit: Long
)

data class BalanceSheetDto(
    @SerializedName("total_assets") val totalAssets: Long,
    @SerializedName("total_liabilities") val totalLiabilities: Long,
    @SerializedName("total_equity_including_profit") val totalEquityIncludingProfit: Long,
    val balanced: Boolean
)

data class GoldLedgerMoveDto(
    val id: Int,
    @SerializedName("movement_type") val movementType: String,
    @SerializedName("gross_weight_gram") val grossWeightGram: Double,
    val purity: String,
    @SerializedName("equivalent_18k_gram") val equivalent18kGram: Double,
    @SerializedName("customer_name") val customerName: String?,
    @SerializedName("jalali_date") val jalaliDate: String,
    val note: String
)

data class GoldLedgerRespDto(
    @SerializedName("vault_18k_balance_gram") val vault18kBalanceGram: Double,
    val movements: List<GoldLedgerMoveDto>
)

data class GoldLedgerCreateReq(
    @SerializedName("movement_type") val movementType: String,
    @SerializedName("gross_weight_gram") val grossWeightGram: Double,
    val purity: String = "18K",
    @SerializedName("customer_id") val customerId: Int? = null,
    val note: String = ""
)

data class OrderItemDto(@SerializedName("product_name") val productName: String, val quantity: Double, @SerializedName("line_total") val lineTotal: Long)
data class StorefrontOrderDto(
    val id: Int,
    @SerializedName("order_number") val orderNumber: String,
    @SerializedName("customer_name") val customerName: String,
    @SerializedName("customer_phone") val customerPhone: String,
    val status: String,
    @SerializedName("total_amount") val totalAmount: Long,
    @SerializedName("linked_invoice_id") val linkedInvoiceId: Int?,
    val items: List<OrderItemDto> = emptyList()
)

data class DeviceDto(
    val id: Int,
    @SerializedName("device_uuid") val deviceUuid: String,
    @SerializedName("device_name") val deviceName: String,
    val platform: String,
    @SerializedName("user_name") val userName: String?,
    @SerializedName("is_revoked") val isRevoked: Boolean,
    @SerializedName("last_sync_seq") val lastSyncSeq: Long
)

data class UserCreateReq(val username: String, @SerializedName("full_name") val fullName: String, val password: String, @SerializedName("role_code") val roleCode: String)
data class RoleDto(val code: String, @SerializedName("title_fa") val titleFa: String)
data class BackupDto(val id: Int, val filename: String, @SerializedName("size_bytes") val sizeBytes: Long, val sha256: String)
data class StoreSettingsDto(
    @SerializedName("store_name") val storeName: String,
    val subtitle: String,
    val phone: String,
    val address: String,
    @SerializedName("tax_rate_percent") val taxRatePercent: Double,
    @SerializedName("gold_rate_18k") val goldRate18k: Long,
    @SerializedName("mazaneh_rate") val mazanehRate: Long,
    @SerializedName("default_profit_percent") val defaultProfitPercent: Double,
    @SerializedName("vat_on_ojrat_only") val vatOnOjratOnly: Boolean
)
data class StoreSettingsUpdateReq(
    @SerializedName("store_name") val storeName: String? = null,
    val phone: String? = null,
    val address: String? = null,
    @SerializedName("tax_rate_percent") val taxRatePercent: Double? = null,
    @SerializedName("gold_rate_18k") val goldRate18k: Long? = null,
    @SerializedName("default_profit_percent") val defaultProfitPercent: Double? = null,
    @SerializedName("vat_on_ojrat_only") val vatOnOjratOnly: Boolean? = null
)

data class SyncPushReq(@SerializedName("device_uuid") val deviceUuid: String, val mutations: List<Map<String, Any>>)
data class SyncPushRes(val results: List<Map<String, Any>>)

interface OnyxApiService {
    @GET("health")
    suspend fun health(): HealthDto

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @GET("api/v1/gold/rates")
    suspend fun getGoldRates(): GoldRatesDto

    @PATCH("api/v1/gold/rates")
    suspend fun updateGoldRates(@Body body: GoldRatesUpdateReq): GoldRatesDto

    @GET("api/v1/dashboard/summary")
    suspend fun getDashboard(): DashboardSummaryDto

    @GET("api/v1/categories")
    suspend fun getCategories(): List<CategoryDto>

    @GET("api/v1/warehouses")
    suspend fun getWarehouses(): List<WarehouseDto>

    @GET("api/v1/products")
    suspend fun getProducts(@Query("q") q: String = ""): List<ProductDto>

    @POST("api/v1/products")
    suspend fun createProduct(@Body body: ProductCreateReq): ProductDto

    @Multipart
    @POST("api/v1/products/{id}/image")
    suspend fun uploadProductImage(@Path("id") id: Int, @Part file: MultipartBody.Part): Map<String, String>

    @GET("api/v1/products/barcode/{code}")
    suspend fun lookupBarcode(@Path("code") code: String): ProductDto

    @POST("api/v1/inventory/movements")
    suspend fun createStockMovement(@Body body: StockMovementReq): Map<String, Any>

    @GET("api/v1/customers")
    suspend fun getCustomers(@Query("q") q: String = ""): List<CustomerDto>

    @POST("api/v1/customers")
    suspend fun createCustomer(@Body body: CustomerCreateReq): CustomerDto

    @GET("api/v1/customers/{id}/statement")
    suspend fun getCustomerStatement(@Path("id") id: Int): CustomerStatementDto

    @GET("api/v1/invoices")
    suspend fun getInvoices(@Query("q") q: String = ""): List<InvoiceDto>

    @POST("api/v1/invoices")
    suspend fun createInvoice(@Body body: InvoiceCreateReq): InvoiceDto

    @POST("api/v1/invoices/{id}/void")
    suspend fun voidInvoice(@Path("id") id: Int, @Body body: Map<String, String>): InvoiceDto

    @GET("api/v1/invoices/{id}/pdf")
    suspend fun downloadInvoicePdf(@Path("id") id: Int): ResponseBody

    @GET("api/v1/invoices/{id}/qr")
    suspend fun downloadInvoiceQr(@Path("id") id: Int): ResponseBody

    @GET("api/v1/verify/{code}")
    suspend fun verifyInvoice(@Path("code") code: String): VerifyResponseDto

    @GET("api/v1/accounting/accounts")
    suspend fun getAccounts(): List<AccountDto>

    @GET("api/v1/accounting/journal")
    suspend fun getJournal(): List<JournalEntryDto>

    @POST("api/v1/accounting/journal")
    suspend fun createJournal(@Body body: JournalEntryCreateReq): JournalEntryDto

    @GET("api/v1/accounting/payments")
    suspend fun getPayments(): List<PaymentDto>

    @POST("api/v1/accounting/payments")
    suspend fun createPayment(@Body body: PaymentCreateReq): Map<String, Any>

    @GET("api/v1/accounting/checks")
    suspend fun getChecks(): List<CheckDto>

    @POST("api/v1/accounting/checks")
    suspend fun createCheck(@Body body: CheckCreateReq): CheckDto

    @PATCH("api/v1/accounting/checks/{id}")
    suspend fun updateCheckStatus(@Path("id") id: Int, @Body body: Map<String, String>): Map<String, Any>

    @GET("api/v1/reports/profit-loss")
    suspend fun getProfitLoss(): ProfitLossDto

    @GET("api/v1/reports/balance-sheet")
    suspend fun getBalanceSheet(): BalanceSheetDto

    @GET("api/v1/gold/ledger")
    suspend fun getGoldLedger(): GoldLedgerRespDto

    @POST("api/v1/gold/ledger")
    suspend fun createGoldLedger(@Body body: GoldLedgerCreateReq): Map<String, Any>

    @GET("api/v1/orders")
    suspend fun getOrders(): List<StorefrontOrderDto>

    @POST("api/v1/orders/{id}/convert-invoice")
    suspend fun convertOrderToInvoice(@Path("id") id: Int): Map<String, Any>

    @GET("api/v1/users")
    suspend fun getUsers(): List<UserDto>

    @POST("api/v1/users")
    suspend fun createUser(@Body body: UserCreateReq): UserDto

    @GET("api/v1/roles")
    suspend fun getRoles(): List<RoleDto>

    @GET("api/v1/devices")
    suspend fun getDevices(): List<DeviceDto>

    @PATCH("api/v1/devices/{id}")
    suspend fun updateDevice(@Path("id") id: Int, @Body body: Map<String, Boolean>): Map<String, Any>

    @GET("api/v1/backups")
    suspend fun getBackups(): List<BackupDto>

    @POST("api/v1/backups")
    suspend fun createBackup(): BackupDto

    @GET("api/v1/settings")
    suspend fun getSettings(): StoreSettingsDto

    @PATCH("api/v1/settings")
    suspend fun updateSettings(@Body body: StoreSettingsUpdateReq): Map<String, String>

    @POST("api/v1/sync/push")
    suspend fun pushSync(@Body body: SyncPushReq): SyncPushRes
}

class OnyxApiClient(private val prefs: SecurePrefs) {
    private fun buildClient(): OkHttpClient {
        val authInterceptor = Interceptor { chain ->
            val reqBuilder = chain.request().newBuilder()
                .header("X-Device-Uuid", prefs.deviceUuid)
            prefs.accessToken?.let { reqBuilder.header("Authorization", "Bearer $it") }
            chain.proceed(reqBuilder.build())
        }
        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun service(customUrl: String? = null): OnyxApiService {
        val base = (customUrl ?: prefs.serverUrl).trimEnd('/') + "/"
        return Retrofit.Builder()
            .baseUrl(base)
            .client(buildClient())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OnyxApiService::class.java)
    }

    fun openSyncWebSocket(onEvent: (String) -> Unit): WebSocket {
        val wsBase = prefs.serverUrl.replace("https://", "wss://").replace("http://", "ws://")
        val req = Request.Builder().url("$wsBase/api/v1/ws?device_uuid=${prefs.deviceUuid}").build()
        return buildClient().newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                onEvent(text)
            }
        })
    }
}
