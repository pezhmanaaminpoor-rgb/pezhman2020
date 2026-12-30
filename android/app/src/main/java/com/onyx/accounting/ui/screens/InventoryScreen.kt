package com.onyx.accounting.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.onyx.accounting.R
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.core.util.GoldMath
import com.onyx.accounting.data.local.CachedProduct
import com.onyx.accounting.data.remote.*
import com.onyx.accounting.ui.components.*
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

@Composable
fun InventoryScreen(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    goldRates: GoldRatesDto,
    cachedProducts: List<CachedProduct>,
    openAddImmediately: Boolean,
    onConsumeOpenAdd: () -> Unit,
    onOpenScanner: () -> Unit,
    onRefreshData: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var search by remember { mutableStateOf("") }
    var lowStockOnly by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var stockMoveTarget by remember { mutableStateOf<CachedProduct?>(null) }
    var imageUploadProductId by remember { mutableStateOf<Int?>(null) }
    var categories by remember { mutableStateOf<List<CategoryDto>>(emptyList()) }
    var warehouses by remember { mutableStateOf<List<WarehouseDto>>(emptyList()) }

    LaunchedEffect(openAddImmediately) {
        if (openAddImmediately) {
            showAddDialog = true
            onConsumeOpenAdd()
        }
    }

    LaunchedEffect(Unit) {
        try {
            categories = apiClient.service().getCategories()
            warehouses = apiClient.service().getWarehouses()
        } catch (_: Exception) { }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val pid = imageUploadProductId
        if (uri != null && pid != null) {
            scope.launch {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("خطا در خواندن تصویر")
                    val body = bytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                    val part = MultipartBody.Part.createFormData("file", "product_$pid.jpg", body)
                    apiClient.service().uploadProductImage(pid, part)
                    onToast("تصویر محصول آپلود و به کاتالوگ و ویترین متصل شد ✓")
                    onRefreshData()
                } catch (e: Exception) {
                    onToast("خطا در آپلود تصویر: ${e.localizedMessage}")
                }
            }
        }
    }

    val filtered = remember(cachedProducts, search, lowStockOnly) {
        cachedProducts.filter { p ->
            val matchQ = search.isBlank() || p.name.contains(search, true) || p.sku.contains(search, true) || (p.barcode?.contains(search, true) == true)
            val matchLow = !lowStockOnly || p.totalStock <= p.minStock
            matchQ && matchLow
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                OnyxTextField(search, { search = it }, "جست‌وجوی نام، کد کالا یا بارکد...")
            }
            IconButton(
                onClick = onOpenScanner,
                modifier = Modifier
                    .size(48.dp)
                    .background(OnyxColors.SurfaceElevated, RoundedCornerShape(12.dp))
                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(12.dp))
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "اسکن", tint = OnyxColors.Gold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !lowStockOnly,
                    onClick = { lowStockOnly = false },
                    label = { Text("همه (${cachedProducts.size})", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = lowStockOnly,
                    onClick = { lowStockOnly = true },
                    label = { Text("موجودی کم", fontSize = 11.sp) }
                )
            }
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = OnyxColors.Background, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("ثبت کالا", color = OnyxColors.Background, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (filtered.isEmpty()) {
            OnyxCard {
                Text("محصولی یافت نشد. از دکمه «ثبت کالا» یا ورود اکسل در پنل وب استفاده کنید.", color = OnyxColors.TextSecondary, fontSize = 12.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filtered, key = { it.id }) { p ->
                    val imgFullUrl = p.imageUrl?.let { u ->
                        if (u.startsWith("http")) u else "${prefs.serverUrl.trimEnd('/')}$u"
                    }
                    val livePrice = if (p.useLiveGoldPrice && p.weightGram > 0) {
                        GoldMath.calculateJewelry(
                            p.weightGram, p.stoneWeightGram, p.purity, goldRates.goldRate18k,
                            p.ojratType, p.ojratValue, p.profitPercent, applyTax = false
                        ).unitBeforeTax
                    } else p.salePrice

                    OnyxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = imgFullUrl ?: R.drawable.onyx_emblem,
                                contentDescription = p.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                                    .clickable {
                                        imageUploadProductId = p.id
                                        imagePicker.launch("image/*")
                                    }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${p.sku} · ${p.purity} · ${p.weightGram}g (اجرت ${p.ojratValue})", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(GoldMath.fmtToman(livePrice), color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    if (p.useLiveGoldPrice) OnyxBadge("نرخ لحظه‌ای", OnyxColors.Gold)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OnyxBadge(
                                    "موجودی: ${p.totalStock}",
                                    if (p.totalStock <= p.minStock) OnyxColors.Danger else OnyxColors.Success
                                )
                                Text(
                                    "ورود/خروج",
                                    color = OnyxColors.Gold,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { stockMoveTarget = p }
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddJewelryProductDialog(
            categories = categories,
            goldRate18k = goldRates.goldRate18k,
            defaultProfit = goldRates.defaultProfitPercent,
            apiClient = apiClient,
            onSaved = {
                showAddDialog = false
                onRefreshData()
                onToast("کالا با موفقیت در انبار و ویترین ثبت شد ✓")
            },
            onToast = onToast,
            onDismiss = { showAddDialog = false }
        )
    }

    stockMoveTarget?.let { target ->
        StockMovementDialog(
            product = target,
            warehouses = warehouses,
            apiClient = apiClient,
            onDone = {
                stockMoveTarget = null
                onRefreshData()
                onToast("موجودی کالا به‌روزرسانی شد ✓")
            },
            onToast = onToast,
            onDismiss = { stockMoveTarget = null }
        )
    }
}

@Composable
private fun AddJewelryProductDialog(
    categories: List<CategoryDto>,
    goldRate18k: Long,
    defaultProfit: Double,
    apiClient: OnyxApiClient,
    onSaved: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("ONX-${System.currentTimeMillis() % 100000}") }
    var barcode by remember { mutableStateOf("") }
    var selectedCatId by remember { mutableStateOf<Int?>(categories.firstOrNull()?.id) }
    var purity by remember { mutableStateOf("18K") }
    var weightStr by remember { mutableStateOf("") }
    var stoneStr by remember { mutableStateOf("0") }
    var ojratType by remember { mutableStateOf("PERCENT") }
    var ojratStr by remember { mutableStateOf("12") }
    var profitStr by remember { mutableStateOf(defaultProfit.toString()) }
    var useLiveGold by remember { mutableStateOf(true) }
    var fixedPriceStr by remember { mutableStateOf("0") }
    var stockStr by remember { mutableStateOf("1") }
    var showInStore by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val w = weightStr.toDoubleOrNull() ?: 0.0
    val preview = GoldMath.calculateJewelry(
        w, stoneStr.toDoubleOrNull() ?: 0.0, purity, goldRate18k,
        ojratType, ojratStr.toDoubleOrNull() ?: 0.0, profitStr.toDoubleOrNull() ?: defaultProfit, applyTax = false
    )

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true, modifier = Modifier.heightIn(max = 600.dp)) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ثبت محصول جدید طلا و جواهرات", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OnyxTextField(name, { name = it }, "نام محصول (مثلاً گردنبند کارتیر) *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(sku, { sku = it }, "کد SKU *", Modifier.weight(1f))
                    OnyxTextField(barcode, { barcode = it }, "بارکد", Modifier.weight(1f))
                }
                if (categories.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        categories.take(4).forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id },
                                label = { Text(cat.name, fontSize = 10.sp) }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(weightStr, { weightStr = it }, "وزن (گرم) *", Modifier.weight(1f), KeyboardType.Decimal)
                    OnyxTextField(stoneStr, { stoneStr = it }, "وزن سنگ", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(purity, { purity = it }, "عیار (18K / 24K)", Modifier.weight(1f))
                    OnyxTextField(stockStr, { stockStr = it }, "موجودی اولیه", Modifier.weight(1f), KeyboardType.Decimal)
                }
                OnyxChipRow(listOf("PERCENT" to "اجرت %", "PER_GRAM" to "اجرت گرمی", "FIXED" to "مقطوع"), ojratType) { ojratType = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnyxTextField(ojratStr, { ojratStr = it }, "مقدار اجرت", Modifier.weight(1f), KeyboardType.Decimal)
                    OnyxTextField(profitStr, { profitStr = it }, "سود %", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = useLiveGold, onCheckedChange = { useLiveGold = it })
                    Spacer(Modifier.width(6.dp))
                    Text("محاسبه خودکار قیمت با نرخ لحظه‌ای طلا", color = OnyxColors.LightGold, fontSize = 12.sp)
                }
                if (useLiveGold && w > 0) {
                    Text("قیمت فروش لحظه‌ای فعلی: ${GoldMath.fmtToman(preview.unitBeforeTax)}", color = OnyxColors.Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                } else {
                    OnyxTextField(fixedPriceStr, { fixedPriceStr = it }, "قیمت فروش ثابت (تومان)", keyboardType = KeyboardType.Number)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showInStore, onCheckedChange = { showInStore = it })
                    Text("نمایش در ویترین آنلاین", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (name.isBlank() || sku.isBlank()) {
                                onToast("نام و کد محصول الزامی است.")
                                return@Button
                            }
                            saving = true
                            scope.launch {
                                try {
                                    apiClient.service().createProduct(
                                        ProductCreateReq(
                                            sku = sku.trim(),
                                            barcode = barcode.trim().ifBlank { null },
                                            name = name.trim(),
                                            categoryId = selectedCatId,
                                            purity = purity.trim(),
                                            weightGram = w,
                                            stoneWeightGram = stoneStr.toDoubleOrNull() ?: 0.0,
                                            ojratType = ojratType,
                                            ojratValue = ojratStr.toDoubleOrNull() ?: 0.0,
                                            profitPercent = profitStr.toDoubleOrNull() ?: defaultProfit,
                                            useLiveGoldPrice = useLiveGold,
                                            salePrice = if (useLiveGold) preview.unitBeforeTax else (fixedPriceStr.toLongOrNull() ?: 0L),
                                            initialStock = stockStr.toDoubleOrNull() ?: 1.0,
                                            showInStorefront = showInStore
                                        )
                                    )
                                    onSaved()
                                } catch (e: Exception) {
                                    onToast("خطا در ثبت کالا: ${e.localizedMessage}")
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        enabled = !saving,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                    ) { Text(if (saving) "در حال ثبت..." else "ذخیره کالا", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = onDismiss) { Text("انصراف", color = OnyxColors.TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun StockMovementDialog(
    product: CachedProduct,
    warehouses: List<WarehouseDto>,
    apiClient: OnyxApiClient,
    onDone: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var moveType by remember { mutableStateOf("IN") }
    var qtyStr by remember { mutableStateOf("1") }
    var note by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true) {
            Text("ورود / خروج کالا: ${product.name}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
            Text("موجودی فعلی: ${product.totalStock}", color = OnyxColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            OnyxChipRow(listOf("IN" to "ورود (+)", "OUT" to "خروج (-)", "ADJUST" to "تعدیل موجودی"), moveType) { moveType = it }
            Spacer(Modifier.height(8.dp))
            OnyxTextField(qtyStr, { qtyStr = it }, "تعداد / مقدار", keyboardType = KeyboardType.Decimal)
            Spacer(Modifier.height(6.dp))
            OnyxTextField(note, { note = it }, "توضیحات")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val qty = qtyStr.toDoubleOrNull() ?: 0.0
                        val whId = warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id ?: 1
                        if (qty <= 0) return@Button
                        scope.launch {
                            try {
                                apiClient.service().createStockMovement(StockMovementReq(product.id, whId, moveType, qty, note))
                                onDone()
                            } catch (e: Exception) {
                                onToast("خطا: ${e.localizedMessage}")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ثبت حرکت انبار", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onDismiss) { Text("انصراف", color = OnyxColors.TextSecondary) }
            }
        }
    }
}
