package com.onyx.accounting.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.gson.Gson
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.core.util.GoldMath
import com.onyx.accounting.data.local.CachedCustomer
import com.onyx.accounting.data.local.CachedProduct
import com.onyx.accounting.data.local.OnyxDatabase
import com.onyx.accounting.data.local.PendingSyncMutation
import com.onyx.accounting.data.remote.*
import com.onyx.accounting.ui.components.*
import kotlinx.coroutines.launch
import java.util.UUID

data class DraftGoldLine(
    val uid: String = UUID.randomUUID().toString(),
    val productId: Int? = null,
    val sku: String,
    val name: String,
    val weightGram: Double,
    val stoneGram: Double,
    val purity: String,
    val ojratType: String,
    val ojratValue: Double,
    val profitPercent: Double,
    val useGoldFormula: Boolean,
    val quantity: Double,
    val fixedUnitPrice: Long
)

@Composable
fun InvoicePosScreen(
    prefs: SecurePrefs,
    apiClient: OnyxApiClient,
    db: OnyxDatabase,
    goldRates: GoldRatesDto,
    cachedProducts: List<CachedProduct>,
    cachedCustomers: List<CachedCustomer>,
    invoices: List<InvoiceDto>,
    pendingScannedBarcode: String?,
    onClearScannedBarcode: () -> Unit,
    pendingVerifyCode: String?,
    onClearVerifyCode: () -> Unit,
    onOpenScanner: () -> Unit,
    onRefreshData: () -> Unit,
    onToast: (String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=POS, 1=History, 2=Verify
    val scope = rememberCoroutineScope()

    // POS State
    var invoiceType by remember { mutableStateOf("SALE") }
    var selectedCustomer by remember { mutableStateOf<CachedCustomer?>(null) }
    var walkInName by remember { mutableStateOf("") }
    var walkInPhone by remember { mutableStateOf("") }
    var posGoldRateStr by remember(goldRates.goldRate18k) { mutableStateOf(goldRates.goldRate18k.toString()) }
    var applyTax by remember { mutableStateOf(true) }
    var vatOjratOnly by remember(goldRates.vatOnOjratOnly) { mutableStateOf(goldRates.vatOnOjratOnly) }

    // Trade-in (طلای مستعمل/تعویضی)
    var showTradeIn by remember { mutableStateOf(false) }
    var tradeWeightStr by remember { mutableStateOf("") }
    var tradePurity by remember { mutableStateOf("18K") }
    var tradeRateStr by remember(goldRates.goldRate18k) { mutableStateOf((goldRates.goldRate18k - 100000).coerceAtLeast(0).toString()) }

    var discountStr by remember { mutableStateOf("0") }
    var cashPaidStr by remember { mutableStateOf("") }
    var cardPaidStr by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draftLines by remember { mutableStateOf<List<DraftGoldLine>>(emptyList()) }
    var issuing by remember { mutableStateOf(false) }

    // Modals
    var showProductPicker by remember { mutableStateOf(false) }
    var showCustomItemModal by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var issuedDialogInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var selectedHistoryInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var voidTarget by remember { mutableStateOf<InvoiceDto?>(null) }
    var voidReason by remember { mutableStateOf("") }

    // Verify Tab State
    var verifyCode by remember { mutableStateOf("") }
    var verifyResult by remember { mutableStateOf<VerifyResponseDto?>(null) }
    var invoiceSearch by remember { mutableStateOf("") }

    // Handle barcode scanned directly from header
    LaunchedEffect(pendingScannedBarcode) {
        if (!pendingScannedBarcode.isNullOrBlank()) {
            val found = cachedProducts.find { it.barcode == pendingScannedBarcode || it.sku == pendingScannedBarcode }
            if (found != null) {
                draftLines = draftLines + DraftGoldLine(
                    productId = found.id,
                    sku = found.sku,
                    name = found.name,
                    weightGram = found.weightGram,
                    stoneGram = found.stoneWeightGram,
                    purity = found.purity,
                    ojratType = found.ojratType,
                    ojratValue = found.ojratValue,
                    profitPercent = found.profitPercent,
                    useGoldFormula = found.useLiveGoldPrice || found.weightGram > 0,
                    quantity = 1.0,
                    fixedUnitPrice = found.salePrice
                )
                subTab = 0
                onToast("${found.name} به فاکتور اضافه شد ✓")
            } else {
                onToast("محصولی با بارکد $pendingScannedBarcode در کاتالوگ یافت نشد.")
            }
            onClearScannedBarcode()
        }
    }

    LaunchedEffect(pendingVerifyCode) {
        if (!pendingVerifyCode.isNullOrBlank()) {
            verifyCode = pendingVerifyCode
            subTab = 2
            onClearVerifyCode()
            try {
                verifyResult = apiClient.service().verifyInvoice(pendingVerifyCode.trim())
            } catch (_: Exception) {}
        }
    }

    val activeRate = posGoldRateStr.toLongOrNull() ?: goldRates.goldRate18k
    val lineBreakdowns = remember(draftLines, activeRate, applyTax, vatOjratOnly, goldRates.taxRatePercent) {
        draftLines.map { ln ->
            if (ln.useGoldFormula && ln.weightGram > 0) {
                val c = GoldMath.calculateJewelry(
                    weightGram = ln.weightGram,
                    stoneGram = ln.stoneGram,
                    purity = ln.purity,
                    goldRate18k = activeRate,
                    ojratType = ln.ojratType,
                    ojratValue = ln.ojratValue,
                    profitPercent = ln.profitPercent,
                    taxPercent = goldRates.taxRatePercent,
                    applyTax = applyTax,
                    vatOnOjratOnly = vatOjratOnly
                )
                val q = ln.quantity
                Triple(
                    (c.unitBeforeTax * q).toLong(),
                    (c.vat * q).toLong(),
                    ((c.unitBeforeTax + c.vat) * q).toLong()
                )
            } else {
                val sub = (ln.fixedUnitPrice * ln.quantity).toLong()
                val vat = if (applyTax) (sub * (goldRates.taxRatePercent / 100.0)).toLong() else 0L
                Triple(sub, vat, sub + vat)
            }
        }
    }

    val subtotal = lineBreakdowns.sumOf { it.first }
    val taxAmount = lineBreakdowns.sumOf { it.second }
    val discount = discountStr.toLongOrNull() ?: 0L
    val tradeW = if (showTradeIn) (tradeWeightStr.toDoubleOrNull() ?: 0.0) else 0.0
    val tradeRate = if (showTradeIn) (tradeRateStr.toLongOrNull() ?: 0L) else 0L
    val tradeAmount = (tradeW * tradeRate).toLong()
    val finalPayable = (subtotal - discount + taxAmount - tradeAmount).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OnyxChipRow(
            options = listOf("0" to "صدور فاکتور", "1" to "فاکتورها (${invoices.size})", "2" to "استعلام اصالت"),
            selected = subTab.toString(),
            onSelect = { subTab = it.toInt() }
        )

        when (subTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    // Type & Rate
                    item {
                        OnyxCard(highlight = true) {
                            Text("نوع سند و نرخ طلای فاکتور", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            OnyxChipRow(
                                options = listOf("SALE" to "فروش رسمی", "PROFORMA" to "پیش‌فاکتور", "PURCHASE" to "خرید", "RETURN" to "مرجوعی"),
                                selected = invoiceType,
                                onSelect = { invoiceType = it }
                            )
                            Spacer(Modifier.height(8.dp))
                            OnyxTextField(posGoldRateStr, { posGoldRateStr = it }, "نرخ طلای ۱۸ عیار مبنای فاکتور (تومان)", keyboardType = KeyboardType.Number)
                        }
                    }

                    // Customer Selection
                    item {
                        OnyxCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("مشخصات مشتری", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                TextButton(onClick = { showCustomerPicker = true }) {
                                    Text(if (selectedCustomer == null) "انتخاب / ثبت مشتری" else "تغییر مشتری", color = OnyxColors.Gold, fontSize = 12.sp)
                                }
                            }
                            if (selectedCustomer != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("${selectedCustomer!!.fullName} (${selectedCustomer!!.code})", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                        Text("مانده: ${GoldMath.fmtToman(selectedCustomer!!.balance)} | طلا: ${GoldMath.fmtGram(selectedCustomer!!.goldBalanceGram)}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { selectedCustomer = null }) {
                                        Icon(Icons.Default.Close, contentDescription = "حذف", tint = OnyxColors.Danger)
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OnyxTextField(walkInName, { walkInName = it }, "نام مشتری (اختیاری)", Modifier.weight(1f))
                                    OnyxTextField(walkInPhone, { walkInPhone = it }, "موبایل", Modifier.weight(1f), KeyboardType.Phone)
                                }
                            }
                        }
                    }

                    // Items Action Buttons
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenScanner,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold),
                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = OnyxColors.Background, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("اسکن بارکد", color = OnyxColors.Background, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showProductPicker = true },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)
                            ) {
                                Text("از کاتالوگ", color = OnyxColors.LightGold, fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = { showCustomItemModal = true },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)
                            ) {
                                Text("+ کالای جدید", color = OnyxColors.Gold, fontSize = 11.sp)
                            }
                        }
                    }

                    // Draft Line Items
                    if (draftLines.isEmpty()) {
                        item {
                            OnyxCard {
                                Text(
                                    "هیچ کالایی به فاکتور اضافه نشده است. از دکمه‌های بالا بارکد را اسکن کنید یا کالا را انتخاب نمایید.",
                                    color = OnyxColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(draftLines.indices.toList(), key = { draftLines[it].uid }) { idx ->
                            val ln = draftLines[idx]
                            val (_, lnVat, lnTotal) = lineBreakdowns[idx]
                            OnyxCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ln.name, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                        Text(
                                            "وزن: ${ln.weightGram}g (سنگ ${ln.stoneGram}g) · عیار ${ln.purity} · اجرت ${ln.ojratValue}${if (ln.ojratType == "PERCENT") "%" else " ت"} · سود ${ln.profitPercent}%",
                                            color = OnyxColors.TextSecondary,
                                            fontSize = 10.sp
                                        )
                                        if (lnVat > 0) Text("مالیات: ${GoldMath.fmtToman(lnVat)}", color = OnyxColors.Gold, fontSize = 10.sp)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(GoldMath.fmtToman(lnTotal), color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        TextButton(onClick = { draftLines = draftLines.filterNot { it.uid == ln.uid } }) {
                                            Text("حذف", color = OnyxColors.Danger, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Trade-in (Used gold deduction)
                    item {
                        OnyxCard {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showTradeIn = !showTradeIn },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Switch(checked = showTradeIn, onCheckedChange = { showTradeIn = it })
                                    Text("کسر طلای تعویضی / مستعمل مشتری", color = OnyxColors.LightGold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (tradeAmount > 0) OnyxBadge("-${GoldMath.fmtToman(tradeAmount)}", OnyxColors.Success)
                            }
                            if (showTradeIn) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OnyxTextField(tradeWeightStr, { tradeWeightStr = it }, "وزن طلای مستعمل (گرم)", Modifier.weight(1f), KeyboardType.Decimal)
                                    OnyxTextField(tradePurity, { tradePurity = it }, "عیار (مثلاً 18K / 740)", Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                OnyxTextField(tradeRateStr, { tradeRateStr = it }, "نرخ خرید هر گرم طلای مستعمل (تومان)", keyboardType = KeyboardType.Number)
                            }
                        }
                    }

                    // Taxes, Discounts & Mixed Payment
                    item {
                        OnyxCard(highlight = true) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = applyTax, onCheckedChange = { applyTax = it })
                                Text("اعمال مالیات (${goldRates.taxRatePercent}%)", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                                Spacer(Modifier.width(8.dp))
                                if (applyTax) {
                                    Checkbox(checked = vatOjratOnly, onCheckedChange = { vatOjratOnly = it })
                                    Text("فقط روی اجرت+سود", color = OnyxColors.Gold, fontSize = 11.sp)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OnyxTextField(discountStr, { discountStr = it }, "تخفیف فاکتور (تومان)", keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnyxTextField(cashPaidStr, { cashPaidStr = it }, "پرداخت نقدی (صندوق)", Modifier.weight(1f), KeyboardType.Number)
                                OnyxTextField(cardPaidStr, { cardPaidStr = it }, "کارتخوان / واریز بانکی", Modifier.weight(1f), KeyboardType.Number)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("اگر هر دو فیلد پرداخت خالی بمانند، کل مبلغ به‌صورت تسویه کامل نقدی ثبت می‌شود.", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                            Spacer(Modifier.height(8.dp))
                            OnyxTextField(notes, { notes = it }, "توضیحات فاکتور")
                            Spacer(Modifier.height(10.dp))

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("جمع اقلام:", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                                Text(GoldMath.fmtToman(subtotal), color = OnyxColors.TextPrimary, fontSize = 12.sp)
                            }
                            if (taxAmount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("مالیات بر ارزش افزوده:", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                                    Text(GoldMath.fmtToman(taxAmount), color = OnyxColors.TextPrimary, fontSize = 12.sp)
                                }
                            }
                            if (tradeAmount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("کسر طلای تعویضی:", color = OnyxColors.Success, fontSize = 12.sp)
                                    Text("-${GoldMath.fmtToman(tradeAmount)}", color = OnyxColors.Success, fontSize = 12.sp)
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OnyxColors.BorderGold)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("مبلغ قابل پرداخت:", color = OnyxColors.LightGold, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                Text(GoldMath.fmtToman(finalPayable), color = OnyxColors.LightGold, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    if (draftLines.isEmpty()) {
                                        onToast("ابتدا حداقل یک کالا به فاکتور اضافه کنید.")
                                        return@Button
                                    }
                                    issuing = true
                                    val cPaid = cashPaidStr.toLongOrNull()
                                    val kPaid = cardPaidStr.toLongOrNull()
                                    val payMethod = when {
                                        (cPaid ?: 0L) > 0 && (kPaid ?: 0L) > 0 -> "MIXED"
                                        (kPaid ?: 0L) > 0 -> "CARD"
                                        else -> "CASH"
                                    }
                                    val req = InvoiceCreateReq(
                                        invoiceType = invoiceType,
                                        customerId = selectedCustomer?.id,
                                        customerName = if (selectedCustomer == null && walkInName.isNotBlank()) walkInName else null,
                                        customerPhone = if (selectedCustomer == null && walkInPhone.isNotBlank()) walkInPhone else null,
                                        goldRate18k = activeRate,
                                        applyTax = applyTax,
                                        vatOnOjratOnly = vatOjratOnly,
                                        tradeInWeightGram = tradeW,
                                        tradeInPurity = tradePurity,
                                        tradeInPricePerGram = tradeRate,
                                        tradeInAmount = tradeAmount,
                                        discountAmount = discount,
                                        cashPaid = cPaid,
                                        cardPaid = kPaid,
                                        paidAmount = if (cPaid == null && kPaid == null) finalPayable else null,
                                        paymentMethod = payMethod,
                                        notes = notes,
                                        idempotencyKey = "and-inv-${UUID.randomUUID()}",
                                        items = draftLines.map { ln ->
                                            InvoiceItemReq(
                                                productId = ln.productId,
                                                sku = ln.sku,
                                                productName = ln.name,
                                                weightGram = ln.weightGram,
                                                stoneWeightGram = ln.stoneGram,
                                                purity = ln.purity,
                                                ojratType = ln.ojratType,
                                                ojratValue = ln.ojratValue,
                                                profitPercent = ln.profitPercent,
                                                goldRate18k = activeRate,
                                                useGoldFormula = ln.useGoldFormula,
                                                quantity = ln.quantity,
                                                unitPrice = if (ln.useGoldFormula) null else ln.fixedUnitPrice
                                            )
                                        }
                                    )
                                    scope.launch {
                                        try {
                                            val created = apiClient.service().createInvoice(req)
                                            draftLines = emptyList()
                                            discountStr = "0"
                                            cashPaidStr = ""
                                            cardPaidStr = ""
                                            tradeWeightStr = ""
                                            showTradeIn = false
                                            notes = ""
                                            issuedDialogInvoice = created
                                            onToast("فاکتور ${created.invoiceNumber} با امضای دیجیتال صادر شد ✓")
                                            onRefreshData()
                                        } catch (e: Exception) {
                                            // Queue safely offline in Room!
                                            db.onyxDao().enqueueMutation(
                                                PendingSyncMutation(
                                                    idempotencyKey = req.idempotencyKey,
                                                    entityType = "invoice",
                                                    operation = "UPSERT",
                                                    payloadJson = Gson().toJson(req)
                                                )
                                            )
                                            draftLines = emptyList()
                                            onToast("ارتباط قطع بود؛ فاکتور با کلید یکتا در صف آفلاین ذخیره شد ✓")
                                        } finally {
                                            issuing = false
                                        }
                                    }
                                },
                                enabled = !issuing,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                            ) {
                                Text(
                                    if (issuing) "در حال صدور و امضای دیجیتال..." else "صدور رسمی فاکتور + امضای دیجیتال",
                                    color = OnyxColors.Background,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                OnyxTextField(invoiceSearch, { invoiceSearch = it }, "جست‌وجوی شماره فاکتور یا کد اعتبارسنجی...")
                val filtered = remember(invoices, invoiceSearch) {
                    if (invoiceSearch.isBlank()) invoices
                    else invoices.filter {
                        it.invoiceNumber.contains(invoiceSearch, true) || it.verificationCode.contains(invoiceSearch, true)
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(filtered, key = { it.id }) { inv ->
                        OnyxCard(modifier = Modifier.clickable { selectedHistoryInvoice = inv }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(inv.invoiceNumber, color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                                    Text("${inv.jalaliDatetime} · ${inv.customerSnapshot?.get("full_name") ?: "مشتری حضوری"}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(GoldMath.fmtToman(inv.totalAmount), color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                    OnyxBadge(
                                        if (inv.status == "VOIDED") "ابطال‌شده" else inv.invoiceType,
                                        if (inv.status == "VOIDED") OnyxColors.Danger else OnyxColors.Success
                                    )
                                }
                            }
                            if (inv.remainingAmount > 0) {
                                Text("مانده بدهی: ${GoldMath.fmtToman(inv.remainingAmount)}", color = OnyxColors.Warning, fontSize = 11.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { issuedDialogInvoice = inv },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("PDF / QR / اشتراک", color = OnyxColors.LightGold, fontSize = 11.sp)
                                }
                                if (inv.status != "VOIDED") {
                                    OutlinedButton(
                                        onClick = { voidTarget = inv; voidReason = "" },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("ابطال", color = OnyxColors.Danger, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                OnyxCard(highlight = true) {
                    Text("استعلام سرورمحور اصالت فاکتور (Ed25519 + SHA-256)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            OnyxTextField(verifyCode, { verifyCode = it }, "کد اعتبارسنجی ONX-...")
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        verifyResult = apiClient.service().verifyInvoice(verifyCode.trim())
                                    } catch (e: Exception) {
                                        onToast("خطا در استعلام: ${e.localizedMessage}")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                        ) {
                            Text("استعلام", color = OnyxColors.Background, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onOpenScanner, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = OnyxColors.Gold)
                        Spacer(Modifier.width(6.dp))
                        Text("اسکن QR روی فاکتور چاپی", color = OnyxColors.LightGold)
                    }
                }
                verifyResult?.let { vr ->
                    OnyxCard(highlight = vr.authentic) {
                        Text(
                            if (!vr.found) "فاکتور یافت نشد" else if (vr.authentic) "اصالت و امضای دیجیتال تأیید شد ✓" else "هشدار: دستکاری یا عدم تطابق امضا!",
                            color = if (vr.authentic) OnyxColors.Success else OnyxColors.Danger,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        if (vr.found) {
                            Spacer(Modifier.height(6.dp))
                            Text("شماره فاکتور: ${vr.invoiceNumber ?: "-"}", color = OnyxColors.TextPrimary)
                            Text("وضعیت: ${vr.statusFa ?: "-"}", color = OnyxColors.Gold)
                            Text("مبلغ کل: ${vr.totalAmount?.let { GoldMath.fmtToman(it) } ?: "-"}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                            Text("مشتری: ${vr.customerName ?: "-"} | صادرکننده: ${vr.issuerName ?: "-"}", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                            Text("تاریخ: ${vr.jalaliDatetime ?: "-"}", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    if (showProductPicker) {
        ProductPickerDialog(
            products = cachedProducts,
            goldRate18k = activeRate,
            onPick = { p ->
                val useF = p.useLiveGoldPrice || p.weightGram > 0
                draftLines = draftLines + DraftGoldLine(
                    productId = p.id,
                    sku = p.sku,
                    name = p.name,
                    weightGram = p.weightGram,
                    stoneGram = p.stoneWeightGram,
                    purity = p.purity,
                    ojratType = p.ojratType,
                    ojratValue = p.ojratValue,
                    profitPercent = p.profitPercent,
                    useGoldFormula = useF,
                    quantity = 1.0,
                    fixedUnitPrice = p.salePrice
                )
                showProductPicker = false
            },
            onDismiss = { showProductPicker = false }
        )
    }

    if (showCustomItemModal) {
        CustomJewelryItemDialog(
            goldRate18k = activeRate,
            defaultProfit = goldRates.defaultProfitPercent,
            onAdd = { line ->
                draftLines = draftLines + line
                showCustomItemModal = false
            },
            onDismiss = { showCustomItemModal = false }
        )
    }

    if (showCustomerPicker) {
        CustomerPickerDialog(
            customers = cachedCustomers,
            apiClient = apiClient,
            onPick = { c ->
                selectedCustomer = c
                showCustomerPicker = false
            },
            onCreated = {
                onRefreshData()
                selectedCustomer = it
                showCustomerPicker = false
            },
            onToast = onToast,
            onDismiss = { showCustomerPicker = false }
        )
    }

    issuedDialogInvoice?.let { inv ->
        InvoiceQrPdfDialog(
            invoiceId = inv.id,
            invoiceNumber = inv.invoiceNumber,
            verificationCode = inv.verificationCode,
            totalAmount = inv.totalAmount,
            apiClient = apiClient,
            onToast = onToast,
            onDismiss = { issuedDialogInvoice = null }
        )
    }

    selectedHistoryInvoice?.let { inv ->
        Dialog(onDismissRequest = { selectedHistoryInvoice = null }) {
            OnyxCard(highlight = true) {
                Text("جزئیات فاکتور ${inv.invoiceNumber}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                Text("تاریخ: ${inv.jalaliDatetime} | صادرکننده: ${inv.issuerName}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                inv.items.forEach { it ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${it.productName} (${it.weightGram}g · ${it.purity})", color = OnyxColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(GoldMath.fmtToman(it.lineTotal), color = OnyxColors.LightGold, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OnyxColors.BorderGold)
                Text("جمع کل: ${GoldMath.fmtToman(inv.totalAmount)}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                if (inv.tradeInAmount > 0) Text("کسر طلای تعویضی: -${GoldMath.fmtToman(inv.tradeInAmount)}", color = OnyxColors.Success, fontSize = 12.sp)
                Text("کد اصالت: ${inv.verificationCode}", color = OnyxColors.Gold, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { issuedDialogInvoice = inv; selectedHistoryInvoice = null },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                    ) { Text("PDF و QR", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = { selectedHistoryInvoice = null }) { Text("بستن", color = OnyxColors.TextSecondary) }
                }
            }
        }
    }

    voidTarget?.let { target ->
        Dialog(onDismissRequest = { voidTarget = null }) {
            OnyxCard {
                Text("ابطال رسمی فاکتور ${target.invoiceNumber}", color = OnyxColors.Danger, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OnyxTextField(voidReason, { voidReason = it }, "دلیل رسمی ابطال (الزامی) *")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (voidReason.trim().length < 3) {
                                onToast("دلیل ابطال باید حداقل ۳ حرف باشد.")
                                return@Button
                            }
                            scope.launch {
                                try {
                                    apiClient.service().voidInvoice(target.id, mapOf("reason" to voidReason.trim()))
                                    onToast("فاکتور ابطال شد و موجودی بازگشت خورد ✓")
                                    voidTarget = null
                                    onRefreshData()
                                } catch (e: Exception) {
                                    onToast("خطا در ابطال: ${e.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Danger)
                    ) { Text("تأیید ابطال", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = { voidTarget = null }) { Text("انصراف", color = OnyxColors.TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun ProductPickerDialog(
    products: List<CachedProduct>,
    goldRate18k: Long,
    onPick: (CachedProduct) -> Unit,
    onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val filtered = remember(products, q) {
        if (q.isBlank()) products else products.filter { it.name.contains(q, true) || it.sku.contains(q, true) || (it.barcode?.contains(q, true) == true) }
    }
    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true, modifier = Modifier.heightIn(max = 520.dp)) {
            Text("انتخاب کالا از انبار", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OnyxTextField(q, { q = it }, "جست‌وجو نام، کد یا بارکد...")
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.id }) { p ->
                    val est = if (p.useLiveGoldPrice && p.weightGram > 0) {
                        GoldMath.calculateJewelry(p.weightGram, p.stoneWeightGram, p.purity, goldRate18k, p.ojratType, p.ojratValue, p.profitPercent, applyTax = false).unitBeforeTax
                    } else p.salePrice
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OnyxColors.Background, RoundedCornerShape(10.dp))
                            .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                            .clickable { onPick(p) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${p.weightGram}g · ${p.purity} · موجودی ${p.totalStock}", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                        }
                        Text(GoldMath.fmtToman(est), color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("بستن", color = OnyxColors.TextSecondary) }
        }
    }
}

@Composable
private fun CustomJewelryItemDialog(
    goldRate18k: Long,
    defaultProfit: Double,
    onAdd: (DraftGoldLine) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var weightStr by remember { mutableStateOf("") }
    var stoneStr by remember { mutableStateOf("0") }
    var purity by remember { mutableStateOf("18K") }
    var ojratType by remember { mutableStateOf("PERCENT") }
    var ojratValStr by remember { mutableStateOf("12") }
    var profitStr by remember { mutableStateOf(defaultProfit.toString()) }
    var qtyStr by remember { mutableStateOf("1") }

    val w = weightStr.toDoubleOrNull() ?: 0.0
    val st = stoneStr.toDoubleOrNull() ?: 0.0
    val ov = ojratValStr.toDoubleOrNull() ?: 0.0
    val pr = profitStr.toDoubleOrNull() ?: defaultProfit
    val preview = GoldMath.calculateJewelry(w, st, purity, goldRate18k, ojratType, ov, pr, applyTax = false)

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true) {
            Text("افزودن ردیف طلای سفارشی", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OnyxTextField(name, { name = it }, "شرح کالا (مثلاً انگشتر البرنادو) *")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnyxTextField(weightStr, { weightStr = it }, "وزن کل (گرم) *", Modifier.weight(1f), KeyboardType.Decimal)
                OnyxTextField(stoneStr, { stoneStr = it }, "وزن سنگ (گرم)", Modifier.weight(1f), KeyboardType.Decimal)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnyxTextField(purity, { purity = it }, "عیار (18K / 750)", Modifier.weight(1f))
                OnyxTextField(qtyStr, { qtyStr = it }, "تعداد", Modifier.weight(1f), KeyboardType.Decimal)
            }
            Spacer(Modifier.height(6.dp))
            OnyxChipRow(listOf("PERCENT" to "اجرت %", "PER_GRAM" to "اجرت گرمی", "FIXED" to "اجرت مقطوع"), ojratType) { ojratType = it }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnyxTextField(ojratValStr, { ojratValStr = it }, "مقدار اجرت", Modifier.weight(1f), KeyboardType.Decimal)
                OnyxTextField(profitStr, { profitStr = it }, "سود فروشنده (%)", Modifier.weight(1f), KeyboardType.Decimal)
            }
            Spacer(Modifier.height(8.dp))
            Text("پایه طلا: ${GoldMath.fmtToman(preview.goldBase)} | اجرت: ${GoldMath.fmtToman(preview.ojrat)} | سود: ${GoldMath.fmtToman(preview.profit)}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
            Text("قیمت واحد (قبل مالیات): ${GoldMath.fmtToman(preview.unitBeforeTax)}", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (name.isBlank() || w <= 0) return@Button
                        onAdd(
                            DraftGoldLine(
                                sku = "CUSTOM-${System.currentTimeMillis() % 10000}",
                                name = name.trim(),
                                weightGram = w,
                                stoneGram = st,
                                purity = purity,
                                ojratType = ojratType,
                                ojratValue = ov,
                                profitPercent = pr,
                                useGoldFormula = true,
                                quantity = qtyStr.toDoubleOrNull() ?: 1.0,
                                fixedUnitPrice = preview.unitBeforeTax
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("افزودن به فاکتور", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onDismiss) { Text("انصراف", color = OnyxColors.TextSecondary) }
            }
        }
    }
}

@Composable
private fun CustomerPickerDialog(
    customers: List<CachedCustomer>,
    apiClient: OnyxApiClient,
    onPick: (CachedCustomer) -> Unit,
    onCreated: (CachedCustomer) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    var createMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var nationalId by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true, modifier = Modifier.heightIn(max = 520.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (createMode) "ثبت مشتری جدید" else "انتخاب مشتری", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                TextButton(onClick = { createMode = !createMode }) {
                    Text(if (createMode) "لیست مشتریان" else "+ مشتری جدید", color = OnyxColors.Gold)
                }
            }
            if (createMode) {
                OnyxTextField(fullName, { fullName = it }, "نام و نام خانوادگی *")
                Spacer(Modifier.height(6.dp))
                OnyxTextField(mobile, { mobile = it }, "شماره موبایل", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(6.dp))
                OnyxTextField(nationalId, { nationalId = it }, "کد ملی", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (fullName.isBlank()) return@Button
                        scope.launch {
                            try {
                                val res = apiClient.service().createCustomer(CustomerCreateReq(fullName.trim(), mobile.trim(), nationalId.trim()))
                                onCreated(CachedCustomer(res.id, res.code, res.fullName, mobile.trim(), "عادی", res.balance, res.goldBalanceGram))
                            } catch (e: Exception) {
                                onToast("خطا: ${e.localizedMessage}")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ثبت و انتخاب", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
            } else {
                OnyxTextField(q, { q = it }, "جست‌وجو نام یا موبایل...")
                Spacer(Modifier.height(8.dp))
                val filtered = customers.filter { q.isBlank() || it.fullName.contains(q, true) || it.mobile.contains(q, true) }
                LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(OnyxColors.Background, RoundedCornerShape(10.dp))
                                .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                                .clickable { onPick(c) }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(c.fullName, color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${c.code} · ${c.mobile}", color = OnyxColors.TextSecondary, fontSize = 10.sp)
                            }
                            Text(GoldMath.fmtToman(c.balance), color = if (c.balance > 0) OnyxColors.Danger else OnyxColors.Success, fontSize = 11.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("بستن", color = OnyxColors.TextSecondary) }
        }
    }
}
