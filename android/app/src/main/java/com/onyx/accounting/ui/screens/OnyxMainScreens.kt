package com.onyx.accounting.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.onyx.accounting.BuildConfig
import com.onyx.accounting.R
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.data.local.CachedProduct
import com.onyx.accounting.data.local.OnyxDatabase
import com.onyx.accounting.data.local.PendingSyncMutation
import com.onyx.accounting.data.remote.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

private fun fmtToman(value: Long): String {
    val nf = NumberFormat.getNumberInstance(Locale.US)
    return "${nf.format(value)} تومان"
}

@Composable
fun OnyxLoginScreen(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    onLoggedIn: () -> Unit
) {
    var serverUrl by remember { mutableStateOf(prefs.serverUrl) }
    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnyxColors.Background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(OnyxColors.Surface, RoundedCornerShape(20.dp))
                .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(20.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onyx_logo),
                contentDescription = "ONYX Logo",
                modifier = Modifier
                    .size(128.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(16.dp))
            )
            Text("سامانه حسابداری ONYX", color = OnyxColors.LightGold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("OMID GOLD & JEWELRY", color = OnyxColors.Gold, fontSize = 11.sp, letterSpacing = 2.sp)

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("آدرس سرور مرکزی") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("نام کاربری") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("رمز عبور") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            error?.let {
                Text(it, color = OnyxColors.Danger, fontSize = 12.sp)
            }
            Button(
                onClick = {
                    loading = true
                    error = null
                    prefs.serverUrl = serverUrl.trim()
                    scope.launch {
                        try {
                            val res = apiClient.service().login(
                                LoginRequest(
                                    username = username.trim(),
                                    password = password,
                                    deviceUuid = prefs.deviceUuid
                                )
                            )
                            prefs.accessToken = res.accessToken
                            prefs.refreshToken = res.refreshToken
                            prefs.userFullName = res.user.fullName
                            prefs.userRoleTitle = res.user.roleTitle
                            onLoggedIn()
                        } catch (e: Exception) {
                            error = "خطا در ورود: ${e.localizedMessage ?: "عدم دسترسی به سرور"}"
                        } finally {
                            loading = false
                        }
                    }
                },
                enabled = !loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
            ) {
                Text(if (loading) "در حال اتصال..." else "ورود امن", color = OnyxColors.Background, fontWeight = FontWeight.Bold)
            }
            Text("Designed & Developed by ${BuildConfig.DEVELOPER_NAME}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
fun OnyxMainShell(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    db: OnyxDatabase,
    onLogout: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var showScanner by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var dashboard by remember { mutableStateOf<DashboardSummaryDto?>(null) }
    var invoices by remember { mutableStateOf<List<InvoiceDto>>(emptyList()) }
    val cachedProducts by db.onyxDao().observeProducts().collectAsState(initial = emptyList())
    val pendingSyncCount by db.onyxDao().observePendingCount().collectAsState(initial = 0)
    var verifyCode by remember { mutableStateOf("") }
    var verifyResult by remember { mutableStateOf<VerifyResponseDto?>(null) }
    val scope = rememberCoroutineScope()

    fun refreshAll() {
        scope.launch {
            try {
                dashboard = apiClient.service().getDashboard()
                val remoteProds = apiClient.service().getProducts()
                db.onyxDao().upsertProducts(
                    remoteProds.map {
                        CachedProduct(
                            id = it.id,
                            sku = it.sku,
                            barcode = it.barcode,
                            name = it.name,
                            purity = it.purity,
                            weightGram = it.weightGram,
                            salePrice = it.salePrice,
                            totalStock = it.totalStock,
                            imageUrl = it.imageUrl,
                            version = it.version
                        )
                    }
                )
                invoices = apiClient.service().getInvoices()
                message = "همگام‌سازی با سرور مرکزی انجام شد ✓"
            } catch (e: Exception) {
                message = "حالت آفلاین فعال است (${e.localizedMessage ?: "عدم ارتباط با سرور"})"
            }
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    if (showScanner) {
        BarcodeScannerScreen(
            onCodeScanned = { code ->
                showScanner = false
                if (code.contains("/verify/")) {
                    verifyCode = code.substringAfter("/verify/")
                    activeTab = 2
                } else {
                    scope.launch {
                        val local = db.onyxDao().findByBarcodeOrSku(code)
                        if (local != null) {
                            message = "کالا یافت شد: ${local.name} — ${fmtToman(local.salePrice)}"
                        } else {
                            try {
                                val remote = apiClient.service().lookupBarcode(code)
                                message = "کالا یافت شد: ${remote.name} — ${fmtToman(remote.salePrice)}"
                            } catch (_: Exception) {
                                message = "محصولی با بارکد $code یافت نشد."
                            }
                        }
                    }
                }
            },
            onClose = { showScanner = false }
        )
        return
    }

    Scaffold(
        containerColor = OnyxColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OnyxColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.onyx_emblem),
                        contentDescription = "ONYX",
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Column {
                        Text("ONYX", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text(prefs.userFullName.ifBlank { prefs.userRoleTitle }, color = OnyxColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                Row {
                    IconButton(onClick = { showScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "اسکن بارکد", tint = OnyxColors.Gold)
                    }
                    IconButton(onClick = { refreshAll() }) {
                        Icon(Icons.Default.Sync, contentDescription = "همگام‌سازی", tint = OnyxColors.Gold)
                    }
                    IconButton(onClick = { prefs.clearSession(); onLogout() }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "خروج", tint = OnyxColors.Danger)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = OnyxColors.Surface) {
                val tabs = listOf(
                    Triple(0, "داشبورد", Icons.Default.Dashboard),
                    Triple(1, "انبار", Icons.Default.Inventory2),
                    Triple(2, "فاکتور", Icons.AutoMirrored.Filled.ReceiptLong),
                    Triple(3, "درباره", Icons.Default.Info)
                )
                tabs.forEach { (idx, label, icon) ->
                    NavigationBarItem(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = OnyxColors.Background,
                            selectedTextColor = OnyxColors.LightGold,
                            indicatorColor = OnyxColors.Gold,
                            unselectedIconColor = OnyxColors.TextSecondary,
                            unselectedTextColor = OnyxColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            message?.let {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OnyxColors.SurfaceElevated, RoundedCornerShape(10.dp))
                        .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(it, color = OnyxColors.LightGold, fontSize = 12.sp)
                }
            }

            when (activeTab) {
                0 -> {
                    Text("داشبورد مدیریت ONYX", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    dashboard?.let { d ->
                        KpiCard("فروش امروز", fmtToman(d.sales.daily), "هفتگی: ${fmtToman(d.sales.weekly)}")
                        KpiCard("فروش ماهانه", fmtToman(d.sales.monthly), "تعداد فاکتور: ${d.invoiceCount}")
                        KpiCard("سود / زیان خالص", fmtToman(d.finance.netProfit), "درآمد: ${fmtToman(d.finance.totalRevenue)}")
                        KpiCard("موجودی کالا", "${d.inventory.productCount} قلم", "هشدار موجودی کم: ${d.inventory.lowStockCount}")
                    } ?: KpiCard("اتصال به سرور", "در انتظار داده...", "صف آفلاین: $pendingSyncCount مورد")
                    if (pendingSyncCount > 0) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val pending = db.onyxDao().getPendingMutations()
                                    val muts = pending.map {
                                        mapOf(
                                            "idempotency_key" to it.idempotencyKey,
                                            "entity_type" to it.entityType,
                                            "operation" to it.operation,
                                            "payload" to Gson().fromJson(it.payloadJson, Map::class.java)
                                        )
                                    }
                                    try {
                                        apiClient.service().pushSync(SyncPushReq(prefs.deviceUuid, muts))
                                        pending.forEach { db.onyxDao().removeMutation(it.idempotencyKey) }
                                        message = "همگام‌سازی صف آفلاین کامل شد ✓"
                                        refreshAll()
                                    } catch (e: Exception) {
                                        message = "ارسال صف آفلاین ناموفق: ${e.localizedMessage}"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("ارسال $pendingSyncCount تراکنش آفلاین", color = OnyxColors.Background)
                        }
                    }
                }
                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("موجودی محصولات (${cachedProducts.size})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { showScanner = true },
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                        ) {
                            Text("اسکن بارکد", color = OnyxColors.Background, fontSize = 12.sp)
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(cachedProducts) { p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(OnyxColors.Surface, RoundedCornerShape(12.dp))
                                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.name, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                    Text("${p.sku} · ${p.purity} · ${p.weightGram}g", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(fmtToman(p.salePrice), color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("موجودی: ${p.totalStock}", color = OnyxColors.Success, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                2 -> {
                    Text("استعلام اصالت فاکتور (QR / کد)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = verifyCode,
                            onValueChange = { verifyCode = it },
                            label = { Text("کد اعتبارسنجی ONX-...") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        verifyResult = apiClient.service().verifyInvoice(verifyCode.trim())
                                    } catch (e: Exception) {
                                        message = "خطا در استعلام: ${e.localizedMessage}"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                        ) {
                            Text("استعلام", color = OnyxColors.Background)
                        }
                    }
                    verifyResult?.let { vr ->
                        KpiCard(
                            label = if (vr.authentic) "اصالت تأیید شد ✓" else "نامعتبر / دستکاری‌شده",
                            value = vr.invoiceNumber ?: "-",
                            sub = "${vr.statusFa ?: ""} | ${vr.totalAmount?.let { fmtToman(it) } ?: ""}"
                        )
                    }
                    Text("آخرین فاکتورها (${invoices.size})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(invoices) { inv ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(OnyxColors.Surface, RoundedCornerShape(12.dp))
                                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(inv.invoiceNumber, color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                                    Text(inv.jalaliDatetime, color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(fmtToman(inv.totalAmount), color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                    Text(inv.verificationCode, color = OnyxColors.Gold, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
                3 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OnyxColors.Surface, RoundedCornerShape(16.dp))
                            .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(16.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.onyx_logo),
                            contentDescription = "ONYX",
                            modifier = Modifier.size(130.dp).clip(RoundedCornerShape(16.dp))
                        )
                        Text("ONYX Enterprise Accounting", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("OMID GOLD & JEWELRY", color = OnyxColors.Gold, letterSpacing = 2.sp, fontSize = 12.sp)
                        Text("نسخه: 1.0.0 | تقویم شمسی | واحد پول: تومان", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                        Text("شناسه دستگاه: ${prefs.deviceUuid}", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Designed & Developed by ${BuildConfig.DEVELOPER_NAME}",
                            color = OnyxColors.Gold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, sub: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(OnyxColors.Surface, RoundedCornerShape(14.dp))
            .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, color = OnyxColors.TextSecondary, fontSize = 12.sp)
        Text(value, color = OnyxColors.LightGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = OnyxColors.TextSecondary, fontSize = 11.sp)
    }
}
