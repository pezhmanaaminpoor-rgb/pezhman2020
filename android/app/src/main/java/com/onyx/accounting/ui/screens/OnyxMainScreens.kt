package com.onyx.accounting.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.onyx.accounting.BuildConfig
import com.onyx.accounting.R
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.data.local.CachedCustomer
import com.onyx.accounting.data.local.CachedProduct
import com.onyx.accounting.data.local.OnyxDatabase
import com.onyx.accounting.data.remote.*
import kotlinx.coroutines.launch
import okhttp3.WebSocket

@Composable
fun OnyxLoginScreen(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    onLoggedIn: () -> Unit
) {
    var serverUrl by remember { mutableStateOf(prefs.serverUrl) }
    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, isError
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnyxColors.Background)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(OnyxColors.Surface, RoundedCornerShape(22.dp))
                .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(22.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onyx_logo),
                contentDescription = "ONYX Logo",
                modifier = Modifier
                    .size(116.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(16.dp))
            )
            Text("سامانه حسابداری طلافروشی ONYX", color = OnyxColors.LightGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("OMID GOLD & JEWELRY", color = OnyxColors.Gold, fontSize = 11.sp, letterSpacing = 2.sp)

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("آدرس سرور مرکزی (مثال: http://192.168.1.12:8000)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("نام کاربری") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("رمز عبور") },
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(
                            if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "نمایش رمز",
                            tint = OnyxColors.Gold
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )

            statusMsg?.let { (txt, isErr) ->
                Text(txt, color = if (isErr) OnyxColors.Danger else OnyxColors.Success, fontSize = 12.sp)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        loading = true
                        statusMsg = null
                        val target = serverUrl.trim().trimEnd('/')
                        scope.launch {
                            try {
                                val h = apiClient.service(target).health()
                                statusMsg = "اتصال برقرار شد ✓ (${h.brand})" to false
                            } catch (e: Exception) {
                                statusMsg = "سرور در دسترس نیست: ${e.localizedMessage}" to true
                            } finally {
                                loading = false
                            }
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("تست اتصال", color = OnyxColors.LightGold, fontSize = 12.sp)
                }

                Button(
                    onClick = {
                        loading = true
                        statusMsg = null
                        prefs.serverUrl = serverUrl.trim().trimEnd('/')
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
                                statusMsg = "خطا در ورود: ${e.localizedMessage ?: "عدم دسترسی به سرور"}" to true
                            } finally {
                                loading = false
                            }
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) {
                    Text(if (loading) "در حال اتصال..." else "ورود امن", color = OnyxColors.Background, fontWeight = FontWeight.Bold)
                }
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
    var activeTab by remember { mutableIntStateOf(0) } // 0=Dashboard, 1=POS/Invoices, 2=Inventory, 3=Accounting, 4=More
    var showScanner by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    var dashboard by remember { mutableStateOf<DashboardSummaryDto?>(null) }
    var goldRates by remember { mutableStateOf(GoldRatesDto(5500000, 23824900, 7.0, 9.0, true)) }
    var invoices by remember { mutableStateOf<List<InvoiceDto>>(emptyList()) }

    val cachedProducts by db.onyxDao().observeProducts().collectAsState(initial = emptyList())
    val cachedCustomers by db.onyxDao().observeCustomers().collectAsState(initial = emptyList())
    val pendingSyncCount by db.onyxDao().observePendingCount().collectAsState(initial = 0)

    var pendingScannedBarcode by remember { mutableStateOf<String?>(null) }
    var pendingVerifyCode by remember { mutableStateOf<String?>(null) }
    var openInvAdd by remember { mutableStateOf(false) }
    var openCalc by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    fun syncPendingQueue() {
        scope.launch {
            val pending = db.onyxDao().getPendingMutations()
            if (pending.isEmpty()) return@launch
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
                message = "همگام‌سازی صف آفلاین تکمیل شد ✓"
            } catch (e: Exception) {
                message = "خطا در ارسال صف آفلاین: ${e.localizedMessage}"
            }
        }
    }

    fun refreshAll() {
        scope.launch {
            try {
                val svc = apiClient.service()
                goldRates = svc.getGoldRates()
                dashboard = svc.getDashboard()
                val remoteProds = svc.getProducts()
                db.onyxDao().upsertProducts(
                    remoteProds.map {
                        CachedProduct(
                            id = it.id,
                            sku = it.sku,
                            barcode = it.barcode,
                            name = it.name,
                            categoryName = it.categoryName ?: "",
                            purity = it.purity,
                            weightGram = it.weightGram,
                            stoneWeightGram = it.stoneWeightGram,
                            ojratType = it.ojratType,
                            ojratValue = it.ojratValue,
                            profitPercent = it.profitPercent,
                            useLiveGoldPrice = it.useLiveGoldPrice,
                            purchasePrice = it.purchasePrice,
                            salePrice = it.salePrice,
                            totalStock = it.totalStock,
                            minStock = it.minStock,
                            imageUrl = it.imageUrl,
                            version = it.version
                        )
                    }
                )
                val remoteCusts = svc.getCustomers()
                db.onyxDao().upsertCustomers(
                    remoteCusts.map {
                        CachedCustomer(
                            id = it.id,
                            code = it.code,
                            fullName = it.fullName,
                            mobile = it.mobile ?: "",
                            customerGroup = it.customerGroup,
                            balance = it.balance,
                            goldBalanceGram = it.goldBalanceGram
                        )
                    }
                )
                invoices = svc.getInvoices()
            } catch (e: Exception) {
                message = "حالت آفلاین فعال (${e.localizedMessage ?: "عدم ارتباط با سرور"})"
            }
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    // Real-time WebSocket multi-device listener
    DisposableEffect(prefs.serverUrl, prefs.deviceUuid) {
        var ws: WebSocket? = null
        try {
            ws = apiClient.openSyncWebSocket {
                refreshAll()
            }
        } catch (_: Exception) { }
        onDispose {
            try { ws?.close(1000, "closed") } catch (_: Exception) { }
        }
    }

    if (showScanner) {
        BarcodeScannerScreen(
            onCodeScanned = { code ->
                showScanner = false
                if (code.contains("/verify/") || code.startsWith("ONX-")) {
                    pendingVerifyCode = if (code.contains("/verify/")) code.substringAfter("/verify/") else code
                    activeTab = 1
                } else {
                    pendingScannedBarcode = code
                    activeTab = 1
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
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                        Text("ONYX GOLD POS", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontSize = 14.sp)
                        Text(prefs.userFullName.ifBlank { prefs.userRoleTitle }, color = OnyxColors.TextSecondary, fontSize = 10.sp)
                    }
                }
                Row {
                    IconButton(onClick = { showScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "اسکن بارکد", tint = OnyxColors.Gold)
                    }
                    IconButton(onClick = { refreshAll(); message = "در حال همگام‌سازی..." }) {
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
                    Triple(1, "فاکتور", Icons.AutoMirrored.Filled.ReceiptLong),
                    Triple(2, "انبار", Icons.Default.Inventory2),
                    Triple(3, "حسابداری", Icons.Default.AccountBalance),
                    Triple(4, "بیشتر", Icons.Default.Apps)
                )
                tabs.forEach { (idx, label, icon) ->
                    NavigationBarItem(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp)) },
                        label = { Text(label, fontSize = 10.sp, maxLines = 1) },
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            message?.let { msg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OnyxColors.SurfaceElevated, RoundedCornerShape(10.dp))
                        .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, color = OnyxColors.LightGold, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { message = null }, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "بستن", tint = OnyxColors.TextSecondary, modifier = Modifier.size(14.dp))
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    0 -> DashboardScreen(
                        dashboard = dashboard,
                        goldRates = goldRates,
                        pendingSyncCount = pendingSyncCount,
                        apiClient = apiClient,
                        onUpdateGoldRates = { goldRates = it; refreshAll() },
                        onGoPosInvoice = { activeTab = 1 },
                        onOpenScanner = { showScanner = true },
                        onGoCalculator = { openCalc = true; activeTab = 4 },
                        onGoAccounting = { activeTab = 3 },
                        onGoInventoryAdd = { openInvAdd = true; activeTab = 2 },
                        onSyncPending = { syncPendingQueue(); refreshAll() },
                        onToast = { message = it }
                    )
                    1 -> InvoicePosScreen(
                        prefs = prefs,
                        apiClient = apiClient,
                        db = db,
                        goldRates = goldRates,
                        cachedProducts = cachedProducts,
                        cachedCustomers = cachedCustomers,
                        invoices = invoices,
                        pendingScannedBarcode = pendingScannedBarcode,
                        onClearScannedBarcode = { pendingScannedBarcode = null },
                        pendingVerifyCode = pendingVerifyCode,
                        onClearVerifyCode = { pendingVerifyCode = null },
                        onOpenScanner = { showScanner = true },
                        onRefreshData = { refreshAll() },
                        onToast = { message = it }
                    )
                    2 -> InventoryScreen(
                        prefs = prefs,
                        apiClient = apiClient,
                        goldRates = goldRates,
                        cachedProducts = cachedProducts,
                        openAddImmediately = openInvAdd,
                        onConsumeOpenAdd = { openInvAdd = false },
                        onOpenScanner = { showScanner = true },
                        onRefreshData = { refreshAll() },
                        onToast = { message = it }
                    )
                    3 -> AccountingScreen(
                        apiClient = apiClient,
                        cachedCustomers = cachedCustomers,
                        onRefreshData = { refreshAll() },
                        onToast = { message = it }
                    )
                    4 -> MoreModulesScreen(
                        prefs = prefs,
                        apiClient = apiClient,
                        goldRates = goldRates,
                        cachedCustomers = cachedCustomers,
                        openCalcImmediately = openCalc,
                        onConsumeOpenCalc = { openCalc = false },
                        onUpdateGoldRates = { goldRates = it; refreshAll() },
                        onRefreshData = { refreshAll() },
                        onToast = { message = it }
                    )
                }
            }
        }
    }
}
