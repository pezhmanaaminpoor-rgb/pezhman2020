package com.onyx.accounting.data.remote

import android.os.Build
import com.google.gson.annotations.SerializedName
import com.onyx.accounting.core.security.SecurePrefs
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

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
    @SerializedName("role_title") val roleTitle: String
)

data class LoginResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    val user: UserDto
)

data class ProductDto(
    val id: Int,
    val sku: String,
    val barcode: String?,
    val name: String,
    val purity: String,
    @SerializedName("weight_gram") val weightGram: Double,
    @SerializedName("sale_price") val salePrice: Long,
    @SerializedName("total_stock") val totalStock: Double,
    @SerializedName("image_url") val imageUrl: String?,
    val version: Int
)

data class SalesSummaryDto(val daily: Long, val weekly: Long, val monthly: Long)
data class FinanceSummaryDto(
    @SerializedName("total_revenue") val totalRevenue: Long,
    @SerializedName("total_expense") val totalExpense: Long,
    @SerializedName("net_profit") val netProfit: Long,
    @SerializedName("total_debtors") val totalDebtors: Long,
    @SerializedName("total_creditors") val totalCreditors: Long
)
data class InventorySummaryDto(
    @SerializedName("product_count") val productCount: Int,
    @SerializedName("low_stock_count") val lowStockCount: Int
)
data class DashboardSummaryDto(
    @SerializedName("jalali_today") val jalaliToday: String,
    val sales: SalesSummaryDto,
    val finance: FinanceSummaryDto,
    val inventory: InventorySummaryDto,
    @SerializedName("invoice_count") val invoiceCount: Int
)

data class InvoiceItemReq(
    @SerializedName("product_id") val productId: Int,
    val quantity: Double,
    @SerializedName("unit_price") val unitPrice: Long
)

data class InvoiceCreateReq(
    @SerializedName("invoice_type") val invoiceType: String = "SALE",
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("paid_amount") val paidAmount: Long? = null,
    @SerializedName("idempotency_key") val idempotencyKey: String,
    val items: List<InvoiceItemReq>
)

data class InvoiceDto(
    val id: Int,
    @SerializedName("invoice_number") val invoiceNumber: String,
    @SerializedName("invoice_type") val invoiceType: String,
    val status: String,
    @SerializedName("jalali_datetime") val jalaliDatetime: String,
    @SerializedName("total_amount") val totalAmount: Long,
    @SerializedName("verification_code") val verificationCode: String
)

data class VerifyResponseDto(
    val found: Boolean,
    val authentic: Boolean,
    @SerializedName("invoice_number") val invoiceNumber: String?,
    @SerializedName("status_fa") val statusFa: String?,
    @SerializedName("total_amount") val totalAmount: Long?,
    @SerializedName("jalali_datetime") val jalaliDatetime: String?
)

data class SyncPushReq(
    @SerializedName("device_uuid") val deviceUuid: String,
    val mutations: List<Map<String, Any>>
)

data class SyncPushRes(val results: List<Map<String, Any>>)

interface OnyxApiService {
    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @GET("api/v1/dashboard/summary")
    suspend fun getDashboard(): DashboardSummaryDto

    @GET("api/v1/products")
    suspend fun getProducts(@Query("q") q: String = ""): List<ProductDto>

    @GET("api/v1/products/barcode/{code}")
    suspend fun lookupBarcode(@Path("code") code: String): ProductDto

    @GET("api/v1/invoices")
    suspend fun getInvoices(): List<InvoiceDto>

    @POST("api/v1/invoices")
    suspend fun createInvoice(@Body body: InvoiceCreateReq): InvoiceDto

    @GET("api/v1/verify/{code}")
    suspend fun verifyInvoice(@Path("code") code: String): VerifyResponseDto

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
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun service(): OnyxApiService {
        val base = prefs.serverUrl.trimEnd('/') + "/"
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
