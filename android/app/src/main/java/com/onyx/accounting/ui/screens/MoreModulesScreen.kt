package com.onyx.accounting.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.onyx.accounting.BuildConfig
import com.onyx.accounting.R
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.core.util.GoldMath
import com.onyx.accounting.data.local.CachedCustomer
import com.onyx.accounting.data.remote.*
import com.onyx.accounting.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun MoreModulesScreen(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    goldRates: GoldRatesDto,
    cachedCustomers: List<CachedCustomer>,
    openCalcImmediately: Boolean,
    onConsumeOpenCalc: () -> Unit,
    onUpdateGoldRates: (GoldRatesDto) -> Unit,
    onRefreshData: () -> Unit,
    onToast: (String) -> Unit
) {
    var section by remember { mutableIntStateOf(0) } // 0=Menu, 1=CRM, 2=GoldCalc, 3=Orders, 4=Users&Devices, 5=Backups&Settings&About
    val scope = rememberCoroutineScope()

    LaunchedEffect(openCalcImmediately) {
        if (openCalcImmediately) {
            section = 2
            onConsumeOpenCalc()
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (section != 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val titles = mapOf(
                    1 to "مشتریان و CRM طلافروشی",
                    2 to "ماشین‌حساب تخصصی طلا و مظنه",
                    3 to "سفارش‌های ویترین آنلاین",
                    4 to "کاربران، دسترسی‌ها و دستگاه‌ها",
                    5 to "تنظیمات فروشگاه، بکاپ و درباره"
                )
                Text(titles[section] ?: "", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                TextButton(onClick = { section = 0 }) {
                    Text("بازگشت به منو", color = OnyxColors.Gold)
                }
            }
        }

        when (section) {
            0 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        ModuleTile(
                            title = "مدیریت مشتریان و CRM (${cachedCustomers.size})",
                            sub = "ثبت مشتری، صورت‌حساب تومانی و وزنی طلا، تسویه بدهی",
                            icon = Icons.Default.People,
                            onClick = { section = 1 }
                        )
                    }
                    item {
                        ModuleTile(
                            title = "ماشین‌حساب تخصصی طلافروش",
                            sub = "تبدیل مظنه به گرم ۱۸ عیار، اجرت درصدی/گرمی، سود، مالیات قانونی و تبدیل عیار",
                            icon = Icons.Default.Calculate,
                            onClick = { section = 2 }
                        )
                    }
                    item {
                        ModuleTile(
                            title = "سفارش‌های ویترین آنلاین",
                            sub = "مشاهده سفارش‌های مشتریان و تبدیل یک‌لمسی به فاکتور رسمی",
                            icon = Icons.Default.ShoppingBag,
                            onClick = { section = 3 }
                        )
                    }
                    item {
                        ModuleTile(
                            title = "کاربران، نقش‌ها و امنیت دستگاه‌ها",
                            sub = "تعریف فروشنده/حسابدار/انباردار و ابطال فوری دسترسی دستگاه گم‌شده",
                            icon = Icons.Default.Security,
                            onClick = { section = 4 }
                        )
                    }
                    item {
                        ModuleTile(
                            title = "تنظیمات گالری، بکاپ و درباره نرم‌افزار",
                            sub = "اطلاعات مغازه روی فاکتور PDF، بکاپ رمزنگاری‌شده سرور، Pezhman Aminpour",
                            icon = Icons.Default.Settings,
                            onClick = { section = 5 }
                        )
                    }
                }
            }
            1 -> CrmCustomersModule(apiClient, cachedCustomers, onRefreshData, onToast)
            2 -> GoldsmithCalculatorModule(goldRates)
            3 -> StorefrontOrdersModule(apiClient, onRefreshData, onToast)
            4 -> UsersDevicesModule(apiClient, onToast)
            5 -> BackupsSettingsAboutModule(prefs, apiClient, onUpdateGoldRates, onToast)
        }
    }
}

@Composable
private fun ModuleTile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    OnyxCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = OnyxColors.Gold, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(sub, color = OnyxColors.TextSecondary, fontSize = 11.sp)
            }
            Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = OnyxColors.TextSecondary)
        }
    }
}

/* ── 1. CRM Customers ──────────────────────────────────────────────────────── */
@Composable
private fun CrmCustomersModule(
    apiClient: OnyxApiClient,
    cachedCustomers: List<CachedCustomer>,
    onRefreshData: () -> Unit,
    onToast: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var debtorsOnly by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var statement by remember { mutableStateOf<CustomerStatementDto?>(null) }
    var settleTarget by remember { mutableStateOf<CustomerDto?>(null) }
    var settleAmt by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val filtered = cachedCustomers.filter { c ->
        (search.isBlank() || c.fullName.contains(search, true) || c.mobile.contains(search, true)) &&
            (!debtorsOnly || c.balance > 0)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) { OnyxTextField(search, { search = it }, "جست‌وجوی مشتری...") }
            Button(
                onClick = { showAdd = true },
                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
            ) { Text("+ جدید", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !debtorsOnly, onClick = { debtorsOnly = false }, label = { Text("همه (${cachedCustomers.size})", fontSize = 11.sp) })
            FilterChip(selected = debtorsOnly, onClick = { debtorsOnly = true }, label = { Text("فقط بدهکاران", fontSize = 11.sp) })
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filtered, key = { it.id }) { c ->
                OnyxCard(modifier = Modifier.clickable {
                    scope.launch {
                        try { statement = apiClient.service().getCustomerStatement(c.id) }
                        catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                    }
                }) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(c.fullName, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                            Text("${c.code} · ${c.mobile} · گروه: ${c.customerGroup}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(GoldMath.fmtToman(c.balance), color = if (c.balance > 0) OnyxColors.Danger else OnyxColors.Success, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("طلا: ${GoldMath.fmtGram(c.goldBalanceGram)}", color = OnyxColors.Gold, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var mobile by remember { mutableStateOf("") }
        var nat by remember { mutableStateOf("") }
        var group by remember { mutableStateOf("عادی") }
        Dialog(onDismissRequest = { showAdd = false }) {
            OnyxCard(highlight = true) {
                Text("ثبت مشتری جدید", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OnyxTextField(name, { name = it }, "نام و نام خانوادگی *")
                Spacer(Modifier.height(6.dp))
                OnyxTextField(mobile, { mobile = it }, "موبایل", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(6.dp))
                OnyxTextField(nat, { nat = it }, "کد ملی", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(6.dp))
                OnyxChipRow(listOf("عادی" to "عادی", "VIP" to "VIP", "همکار" to "همکار"), group) { group = it }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (name.isBlank()) return@Button
                        scope.launch {
                            try {
                                apiClient.service().createCustomer(CustomerCreateReq(name.trim(), mobile.trim(), nat.trim(), "", group))
                                showAdd = false; onRefreshData()
                                onToast("مشتری جدید ثبت شد ✓")
                            } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ذخیره", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
            }
        }
    }

    statement?.let { st ->
        Dialog(onDismissRequest = { statement = null }) {
            OnyxCard(highlight = true, modifier = Modifier.heightIn(max = 540.dp)) {
                Text("صورت‌حساب: ${st.customer.fullName}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Text("مانده تومانی: ${GoldMath.fmtToman(st.customer.balance)} | وزنی: ${GoldMath.fmtGram(st.customer.goldBalanceGram)}", color = OnyxColors.Gold, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(st.ledger) { l ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${l.jalaliDate} ${l.description}", color = OnyxColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(if (l.debit > 0) "+${GoldMath.fmtNum(l.debit)}" else "-${GoldMath.fmtNum(l.credit)}", color = if (l.debit > 0) OnyxColors.Danger else OnyxColors.Success, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.customer.balance > 0) {
                        Button(
                            onClick = { settleTarget = st.customer; settleAmt = st.customer.balance.toString(); statement = null },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                        ) { Text("تسویه بدهی", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                    }
                    OutlinedButton(onClick = { statement = null }, modifier = Modifier.weight(1f)) { Text("بستن", color = OnyxColors.TextSecondary) }
                }
            }
        }
    }

    settleTarget?.let { target ->
        Dialog(onDismissRequest = { settleTarget = null }) {
            OnyxCard(highlight = true) {
                Text("دریافت وجه / تسویه بدهی ${target.fullName}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OnyxTextField(settleAmt, { settleAmt = it }, "مبلغ دریافتی (تومان)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val amt = settleAmt.toLongOrNull() ?: 0L
                        if (amt <= 0) return@Button
                        scope.launch {
                            try {
                                apiClient.service().createPayment(PaymentCreateReq("RECEIPT", "CASH", target.id, amt, "تسویه حساب مشتری ${target.fullName}"))
                                settleTarget = null; onRefreshData()
                                onToast("تسویه حساب ثبت شد ✓")
                            } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ثبت دریافت", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/* ── 2. Goldsmith Specialist Calculator ─────────────────────────────────────── */
@Composable
private fun GoldsmithCalculatorModule(goldRates: GoldRatesDto) {
    var rateStr by remember(goldRates.goldRate18k) { mutableStateOf(goldRates.goldRate18k.toString()) }
    var mazanehStr by remember(goldRates.mazanehRate) { mutableStateOf(goldRates.mazanehRate.toString()) }
    var weightStr by remember { mutableStateOf("5.0") }
    var stoneStr by remember { mutableStateOf("0") }
    var purity by remember { mutableStateOf("18K") }
    var ojratType by remember { mutableStateOf("PERCENT") }
    var ojratStr by remember { mutableStateOf("12") }
    var profitStr by remember { mutableStateOf(goldRates.defaultProfitPercent.toString()) }
    var taxStr by remember { mutableStateOf(goldRates.taxRatePercent.toString()) }
    var vatOjratOnly by remember { mutableStateOf(true) }

    val rate = rateStr.toLongOrNull() ?: goldRates.goldRate18k
    val res = GoldMath.calculateJewelry(
        weightGram = weightStr.toDoubleOrNull() ?: 0.0,
        stoneGram = stoneStr.toDoubleOrNull() ?: 0.0,
        purity = purity,
        goldRate18k = rate,
        ojratType = ojratType,
        ojratValue = ojratStr.toDoubleOrNull() ?: 0.0,
        profitPercent = profitStr.toDoubleOrNull() ?: 7.0,
        taxPercent = taxStr.toDoubleOrNull() ?: 9.0,
        applyTax = true,
        vatOnOjratOnly = vatOjratOnly
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OnyxCard(highlight = true) {
                Text("تبدیل مظنه و گرم ۱۸ عیار", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(rateStr, { v ->
                        rateStr = v
                        v.toLongOrNull()?.let { mazanehStr = GoldMath.gram18kToMazaneh(it).toString() }
                    }, "گرم ۱۸ عیار (تومان)", Modifier.weight(1f), KeyboardType.Number)
                    OnyxTextField(mazanehStr, { v ->
                        mazanehStr = v
                        v.toLongOrNull()?.let { rateStr = GoldMath.mazanehToGram18k(it).toString() }
                    }, "مظنه مثقال (تومان)", Modifier.weight(1f), KeyboardType.Number)
                }
            }
        }
        item {
            OnyxCard {
                Text("محاسبه قیمت دقیق طلا و جواهرات", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(weightStr, { weightStr = it }, "وزن کل (گرم)", Modifier.weight(1f), KeyboardType.Decimal)
                    OnyxTextField(stoneStr, { stoneStr = it }, "وزن سنگ (گرم)", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Spacer(Modifier.height(6.dp))
                OnyxChipRow(listOf("18K" to "۱۸ عیار (۷۵۰)", "21K" to "۲۱ عیار (۸۷۵)", "24K" to "۲۴ عیار (۹۹۵)"), purity) { purity = it }
                Spacer(Modifier.height(6.dp))
                OnyxChipRow(listOf("PERCENT" to "اجرت %", "PER_GRAM" to "اجرت گرمی", "FIXED" to "مقطوع"), ojratType) { ojratType = it }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(ojratStr, { ojratStr = it }, "اجرت", Modifier.weight(1f), KeyboardType.Decimal)
                    OnyxTextField(profitStr, { profitStr = it }, "سود %", Modifier.weight(1f), KeyboardType.Decimal)
                    OnyxTextField(taxStr, { taxStr = it }, "مالیات %", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = vatOjratOnly, onCheckedChange = { vatOjratOnly = it })
                    Text("مالیات فقط روی اجرت + سود (قانون طلافروشی)", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OnyxColors.BorderGold)
                Text("وزن خالص معادل ۱۸ عیار: ${GoldMath.fmtGram(res.equiv18k)}", color = OnyxColors.Gold, fontSize = 12.sp)
                Text("ارزش طلای خام: ${GoldMath.fmtToman(res.goldBase)}", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                Text("مبلغ اجرت ساخت: ${GoldMath.fmtToman(res.ojrat)}", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                Text("سود فروشنده: ${GoldMath.fmtToman(res.profit)}", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                Text("مالیات بر ارزش افزوده: ${GoldMath.fmtToman(res.vat)}", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text("جمع کل با مالیات: ${GoldMath.fmtToman(res.totalWithTax)}", color = OnyxColors.LightGold, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            }
        }
    }
}

/* ── 3. Online Storefront Orders ───────────────────────────────────────────── */
@Composable
private fun StorefrontOrdersModule(apiClient: OnyxApiClient, onRefreshData: () -> Unit, onToast: (String) -> Unit) {
    var orders by remember { mutableStateOf<List<StorefrontOrderDto>>(emptyList()) }
    val scope = rememberCoroutineScope()
    fun load() = scope.launch {
        try { orders = apiClient.service().getOrders() } catch (e: Exception) { onToast(e.localizedMessage ?: "خطا") }
    }
    LaunchedEffect(Unit) { load() }

    if (orders.isEmpty()) {
        OnyxCard { Text("هیچ سفارشی از ویترین آنلاین ثبت نشده است.", color = OnyxColors.TextSecondary) }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(orders, key = { it.id }) { o ->
                OnyxCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("${o.orderNumber} · ${o.customerName}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                            Text("تلفن: ${o.customerPhone}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        }
                        OnyxBadge(o.status, if (o.status == "INVOICED") OnyxColors.Success else OnyxColors.Gold)
                    }
                    Text("مبلغ کل: ${GoldMath.fmtToman(o.totalAmount)}", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                    if (o.linkedInvoiceId == null && o.status != "CANCELLED") {
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        val r = apiClient.service().convertOrderToInvoice(o.id)
                                        onToast("به فاکتور ${r["invoice_number"]} تبدیل شد ✓")
                                        load(); onRefreshData()
                                    } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                        ) { Text("تبدیل به فاکتور رسمی", color = OnyxColors.Background, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

/* ── 4. Users & Connected Devices ─────────────────────────────────────────── */
@Composable
private fun UsersDevicesModule(apiClient: OnyxApiClient, onToast: (String) -> Unit) {
    var users by remember { mutableStateOf<List<UserDto>>(emptyList()) }
    var roles by remember { mutableStateOf<List<RoleDto>>(emptyList()) }
    var devices by remember { mutableStateOf<List<DeviceDto>>(emptyList()) }
    var uName by remember { mutableStateOf("") }
    var uFull by remember { mutableStateOf("") }
    var uPass by remember { mutableStateOf("") }
    var uRole by remember { mutableStateOf("SELLER") }
    val scope = rememberCoroutineScope()

    fun load() = scope.launch {
        try {
            val svc = apiClient.service()
            users = svc.getUsers(); roles = svc.getRoles(); devices = svc.getDevices()
        } catch (e: Exception) { onToast(e.localizedMessage ?: "خطا در دسترسی") }
    }
    LaunchedEffect(Unit) { load() }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OnyxCard(highlight = true) {
                Text("تعریف کاربر جدید با سطح دسترسی (RBAC)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OnyxTextField(uFull, { uFull = it }, "نام کامل *")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(uName, { uName = it }, "نام کاربری *", Modifier.weight(1f))
                    OnyxTextField(uPass, { uPass = it }, "رمز عبور (۶+)", Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                if (roles.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        roles.take(4).forEach { r ->
                            FilterChip(selected = uRole == r.code, onClick = { uRole = r.code }, label = { Text(r.titleFa, fontSize = 10.sp) })
                        }
                    }
                }
                Button(
                    onClick = {
                        if (uName.isBlank() || uFull.isBlank() || uPass.length < 6) return@Button
                        scope.launch {
                            try {
                                apiClient.service().createUser(UserCreateReq(uName.trim(), uFull.trim(), uPass, uRole))
                                uName = ""; uFull = ""; uPass = ""
                                onToast("کاربر جدید ایجاد شد ✓"); load()
                            } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ایجاد کاربر", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
            }
        }
        item { Text("دستگاه‌های متصل (${devices.size})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold) }
        items(devices, key = { it.id }) { d ->
            OnyxCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${d.deviceName} (${d.platform})", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${d.userName ?: "-"} · Sync #${d.lastSyncSeq}", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                    }
                    if (!d.isRevoked) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                apiClient.service().updateDevice(d.id, mapOf("is_revoked" to true))
                                onToast("دسترسی دستگاه مسدود شد ✓"); load()
                            }
                        }) { Text("مسدودسازی", color = OnyxColors.Danger, fontSize = 11.sp) }
                    } else {
                        OnyxBadge("مسدود", OnyxColors.Danger)
                    }
                }
            }
        }
    }
}

/* ── 5. Backups, Store Settings & About ───────────────────────────────────── */
@Composable
private fun BackupsSettingsAboutModule(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    onUpdateGoldRates: (GoldRatesDto) -> Unit,
    onToast: (String) -> Unit
) {
    var backups by remember { mutableStateOf<List<BackupDto>>(emptyList()) }
    var storeName by remember { mutableStateOf("ONYX") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() = scope.launch {
        try {
            val svc = apiClient.service()
            backups = svc.getBackups()
            val st = svc.getSettings()
            storeName = st.storeName; phone = st.phone; address = st.address
        } catch (_: Exception) { }
    }
    LaunchedEffect(Unit) { load() }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OnyxCard(highlight = true) {
                Text("پشتیبان‌گیری رمزنگاری‌شده سرور مرکزی", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                val b = apiClient.service().createBackup()
                                onToast("بکاپ رمزنگاری‌شده ایجاد شد: ${b.filename}")
                                load()
                            } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("تهیه نسخه پشتیبان جدید (Fernet)", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(6.dp))
                backups.take(4).forEach { b ->
                    Text("• ${b.filename} (${b.sizeBytes / 1024} KB)", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                }
            }
        }
        item {
            OnyxCard {
                Text("مشخصات فروشگاه روی فاکتور PDF", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                OnyxTextField(storeName, { storeName = it }, "نام گالری")
                Spacer(Modifier.height(6.dp))
                OnyxTextField(phone, { phone = it }, "تلفن فروشگاه")
                Spacer(Modifier.height(6.dp))
                OnyxTextField(address, { address = it }, "آدرس فروشگاه")
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                apiClient.service().updateSettings(StoreSettingsUpdateReq(storeName, phone, address))
                                onToast("مشخصات فروشگاه ذخیره شد ✓")
                            } catch (e: Exception) { onToast("خطا: ${e.localizedMessage}") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ذخیره تنظیمات", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
            }
        }
        item {
            OnyxCard {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(painter = painterResource(id = R.drawable.onyx_logo), contentDescription = "ONYX", modifier = Modifier.size(110.dp).clip(RoundedCornerShape(14.dp)))
                    Text("ONYX Enterprise Accounting & Jewelry", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("OMID GOLD & JEWELRY", color = OnyxColors.Gold, letterSpacing = 2.sp, fontSize = 11.sp)
                    Text("نسخه: 1.0.0 | تقویم شمسی | تومان و گرم طلا", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                    Text("Device UUID: ${prefs.deviceUuid}", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                    Text("Designed & Developed by ${BuildConfig.DEVELOPER_NAME}", color = OnyxColors.Gold, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
