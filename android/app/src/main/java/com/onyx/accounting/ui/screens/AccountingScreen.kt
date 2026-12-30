package com.onyx.accounting.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.core.util.GoldMath
import com.onyx.accounting.data.local.CachedCustomer
import com.onyx.accounting.data.remote.*
import com.onyx.accounting.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun AccountingScreen(
    apiClient: OnyxApiClient,
    cachedCustomers: List<CachedCustomer>,
    onRefreshData: () -> Unit,
    onToast: (String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Cash/Pay, 1=GoldLedger, 2=Checks, 3=Accounts/Reports
    val scope = rememberCoroutineScope()

    var accounts by remember { mutableStateOf<List<AccountDto>>(emptyList()) }
    var payments by remember { mutableStateOf<List<PaymentDto>>(emptyList()) }
    var checks by remember { mutableStateOf<List<CheckDto>>(emptyList()) }
    var journal by remember { mutableStateOf<List<JournalEntryDto>>(emptyList()) }
    var goldLedger by remember { mutableStateOf<GoldLedgerRespDto?>(null) }
    var pnl by remember { mutableStateOf<ProfitLossDto?>(null) }
    var balanceSheet by remember { mutableStateOf<BalanceSheetDto?>(null) }

    // Forms
    var payDir by remember { mutableStateOf("RECEIPT") }
    var payMethod by remember { mutableStateOf("CASH") }
    var payAmtStr by remember { mutableStateOf("") }
    var payNote by remember { mutableStateOf("") }
    var payCustId by remember { mutableStateOf<Int?>(null) }

    var goldMoveType by remember { mutableStateOf("IN") }
    var goldWeightStr by remember { mutableStateOf("") }
    var goldPurity by remember { mutableStateOf("18K") }
    var goldNote by remember { mutableStateOf("") }

    var chkNo by remember { mutableStateOf("") }
    var chkSayyad by remember { mutableStateOf("") }
    var chkBank by remember { mutableStateOf("") }
    var chkAmtStr by remember { mutableStateOf("") }
    var chkDue by remember { mutableStateOf("1405/11/15") }
    var chkDir by remember { mutableStateOf("RECEIVED") }

    var showManualJeDialog by remember { mutableStateOf(false) }

    fun loadAccounting() {
        scope.launch {
            try {
                val svc = apiClient.service()
                accounts = svc.getAccounts()
                payments = svc.getPayments()
                checks = svc.getChecks()
                journal = svc.getJournal()
                goldLedger = svc.getGoldLedger()
                pnl = svc.getProfitLoss()
                balanceSheet = svc.getBalanceSheet()
            } catch (e: Exception) {
                onToast("خطا در دریافت اطلاعات حسابداری: ${e.localizedMessage}")
            }
        }
    }

    LaunchedEffect(Unit) { loadAccounting() }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OnyxChipRow(
            options = listOf("0" to "صندوق/تراکنش", "1" to "دفتر طلا (g)", "2" to "چک‌ها", "3" to "دفاتر و تراز"),
            selected = subTab.toString(),
            onSelect = { subTab = it.toInt() }
        )

        when (subTab) {
            0 -> {
                val cashAcc = accounts.find { it.code == "101" }
                val bankAcc = accounts.find { it.code == "102" }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OnyxKpiCard(
                                label = "موجودی صندوق",
                                value = GoldMath.fmtToman(cashAcc?.balance ?: 0L),
                                sub = "کد حساب ۱۰۱",
                                icon = Icons.Default.PointOfSale,
                                modifier = Modifier.weight(1f)
                            )
                            OnyxKpiCard(
                                label = "موجودی بانک",
                                value = GoldMath.fmtToman(bankAcc?.balance ?: 0L),
                                sub = "کد حساب ۱۰۲",
                                icon = Icons.Default.AccountBalance,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        OnyxCard(highlight = true) {
                            Text("ثبت دریافت / پرداخت / هزینه", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            OnyxChipRow(
                                listOf("RECEIPT" to "دریافت", "PAYMENT" to "پرداخت", "EXPENSE" to "هزینه", "INCOME" to "سایر درآمد"),
                                payDir
                            ) { payDir = it }
                            Spacer(Modifier.height(6.dp))
                            OnyxChipRow(listOf("CASH" to "صندوق نقد", "BANK" to "حساب بانکی", "CARD" to "کارتخوان"), payMethod) { payMethod = it }
                            Spacer(Modifier.height(8.dp))
                            if (cachedCustomers.isNotEmpty() && (payDir == "RECEIPT" || payDir == "PAYMENT")) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = payCustId == null, onClick = { payCustId = null }, label = { Text("عمومی", fontSize = 10.sp) })
                                    cachedCustomers.take(3).forEach { c ->
                                        FilterChip(selected = payCustId == c.id, onClick = { payCustId = c.id }, label = { Text(c.fullName, fontSize = 10.sp) })
                                    }
                                }
                            }
                            OnyxTextField(payAmtStr, { payAmtStr = it }, "مبلغ (تومان) *", keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(6.dp))
                            OnyxTextField(payNote, { payNote = it }, "شرح سند")
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    val amt = payAmtStr.toLongOrNull() ?: 0L
                                    if (amt <= 0) {
                                        onToast("مبلغ معتبر وارد کنید.")
                                        return@Button
                                    }
                                    scope.launch {
                                        try {
                                            apiClient.service().createPayment(PaymentCreateReq(payDir, payMethod, payCustId, amt, payNote))
                                            payAmtStr = ""; payNote = ""
                                            onToast("تراکنش مالی و سند دوطرفه ثبت شد ✓")
                                            loadAccounting(); onRefreshData()
                                        } catch (e: Exception) {
                                            onToast("خطا: ${e.localizedMessage}")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                            ) { Text("ثبت تراکنش مالی", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                        }
                    }
                    item { Text("آخرین تراکنش‌های مالی (${payments.size})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold) }
                    items(payments, key = { it.id }) { p ->
                        OnyxCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${p.paymentNo} · ${p.direction} (${p.method})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("${p.jalaliDate} ${if (p.customerName.isNotBlank()) "· ${p.customerName}" else ""}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                    if (p.note.isNotBlank()) Text(p.note, color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                }
                                Text(GoldMath.fmtToman(p.amount), color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        OnyxCard(highlight = true) {
                            Text("حساب وزنی طلای گاوصندوق (معادل ۱۸ عیار)", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                            Text(GoldMath.fmtGram(goldLedger?.vault18kBalanceGram ?: 0.0), color = OnyxColors.LightGold, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    item {
                        OnyxCard {
                            Text("ثبت ورود / خروج وزنی طلا (آبشده، سکه، تسویه همکار)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            OnyxChipRow(
                                listOf("IN" to "ورود (+)", "OUT" to "خروج (-)", "PURCHASE" to "خرید آبشده", "SETTLEMENT" to "تسویه وزنی"),
                                goldMoveType
                            ) { goldMoveType = it }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnyxTextField(goldWeightStr, { goldWeightStr = it }, "وزن (گرم) *", Modifier.weight(1f), KeyboardType.Decimal)
                                OnyxTextField(goldPurity, { goldPurity = it }, "عیار (750 / 24K)", Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                            OnyxTextField(goldNote, { goldNote = it }, "شرح (مثلاً دریافت شمش ۲۴ عیار)")
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    val w = goldWeightStr.toDoubleOrNull() ?: 0.0
                                    if (w <= 0) return@Button
                                    scope.launch {
                                        try {
                                            apiClient.service().createGoldLedger(GoldLedgerCreateReq(goldMoveType, w, goldPurity, null, goldNote))
                                            goldWeightStr = ""; goldNote = ""
                                            onToast("گردش وزنی طلا ثبت شد ✓")
                                            loadAccounting(); onRefreshData()
                                        } catch (e: Exception) {
                                            onToast("خطا: ${e.localizedMessage}")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                            ) { Text("ثبت در دفتر وزنی طلا", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                        }
                    }
                    items(goldLedger?.movements ?: emptyList(), key = { it.id }) { m ->
                        OnyxCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("${m.movementType} · ${m.grossWeightGram}g (${m.purity})", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                    Text("${m.jalaliDate} ${m.note}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                }
                                OnyxBadge(
                                    "${if (m.equivalent18kGram > 0) "+" else ""}${m.equivalent18kGram}g 18K",
                                    if (m.equivalent18kGram >= 0) OnyxColors.Success else OnyxColors.Danger
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        OnyxCard(highlight = true) {
                            Text("ثبت چک دریافتی / پرداختی (صیاد)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            OnyxChipRow(listOf("RECEIVED" to "چک دریافتی", "ISSUED" to "چک پرداختی"), chkDir) { chkDir = it }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnyxTextField(chkNo, { chkNo = it }, "شماره چک *", Modifier.weight(1f))
                                OnyxTextField(chkSayyad, { chkSayyad = it }, "شناسه صیاد", Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnyxTextField(chkBank, { chkBank = it }, "نام بانک *", Modifier.weight(1f))
                                OnyxTextField(chkDue, { chkDue = it }, "سررسید شمسی *", Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                            OnyxTextField(chkAmtStr, { chkAmtStr = it }, "مبلغ چک (تومان) *", keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    val amt = chkAmtStr.toLongOrNull() ?: 0L
                                    if (chkNo.isBlank() || chkBank.isBlank() || amt <= 0) return@Button
                                    scope.launch {
                                        try {
                                            apiClient.service().createCheck(CheckCreateReq(chkNo, chkSayyad, chkDir, chkBank, amt, chkDue))
                                            chkNo = ""; chkSayyad = ""; chkBank = ""; chkAmtStr = ""
                                            onToast("چک ثبت شد ✓")
                                            loadAccounting()
                                        } catch (e: Exception) {
                                            onToast("خطا: ${e.localizedMessage}")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                            ) { Text("ثبت چک", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                        }
                    }
                    items(checks, key = { it.id }) { ch ->
                        OnyxCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("چک ${ch.checkNo} (${ch.bankName})", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                                    Text("${ch.direction} · سررسید: ${ch.dueDateJalali}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                                    Text(GoldMath.fmtToman(ch.amount), color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    OnyxBadge(ch.status, if (ch.status == "CLEARED") OnyxColors.Success else OnyxColors.Warning)
                                    if (ch.status == "PENDING") {
                                        TextButton(onClick = {
                                            scope.launch {
                                                apiClient.service().updateCheckStatus(ch.id, mapOf("status" to "CLEARED"))
                                                onToast("چک وصول/پاس شد و سند بانکی صادر گردید ✓")
                                                loadAccounting(); onRefreshData()
                                            }
                                        }) { Text("وصول / پاس", color = OnyxColors.Gold, fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        OnyxCard(highlight = true) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("گزارش سود و زیان و ترازنامه", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
                                OnyxBadge(if (balanceSheet?.balanced == true) "ترازنامه متوازن ✓" else "بررسی تراز", if (balanceSheet?.balanced == true) OnyxColors.Success else OnyxColors.Danger)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("درآمد کل: ${GoldMath.fmtToman(pnl?.totalRevenue ?: 0L)} | هزینه: ${GoldMath.fmtToman(pnl?.totalExpense ?: 0L)}", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                            Text("سود خالص: ${GoldMath.fmtToman(pnl?.netProfit ?: 0L)}", color = OnyxColors.LightGold, fontWeight = FontWeight.ExtraBold)
                            Text("دارایی‌ها: ${GoldMath.fmtToman(balanceSheet?.totalAssets ?: 0L)} | بدهی+سرمایه: ${GoldMath.fmtToman((balanceSheet?.totalLiabilities ?: 0L) + (balanceSheet?.totalEquityIncludingProfit ?: 0L))}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { showManualJeDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                            ) { Text("+ ثبت سند حسابداری دستی (دوطرفه)", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                        }
                    }
                    item { Text("کدینگ حساب‌ها (کل و معین)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold) }
                    items(accounts, key = { it.id }) { a ->
                        OnyxCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${a.code} — ${a.name}", color = OnyxColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(GoldMath.fmtToman(a.balance), color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                    item { Text("دفتر روزنامه (${journal.size} سند)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold) }
                    items(journal, key = { it.id }) { je ->
                        OnyxCard {
                            Text("${je.entryNo} · ${je.jalaliDate}", color = OnyxColors.Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(je.description, color = OnyxColors.TextPrimary, fontSize = 12.sp)
                            Text("بدهکار/بستانکار: ${GoldMath.fmtToman(je.totalDebit)}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    if (showManualJeDialog && accounts.size >= 2) {
        ManualJournalDialog(
            accounts = accounts.filter { it.level >= 2 },
            apiClient = apiClient,
            onCreated = {
                showManualJeDialog = false
                loadAccounting(); onRefreshData()
                onToast("سند حسابداری دوطرفه ثبت شد ✓")
            },
            onToast = onToast,
            onDismiss = { showManualJeDialog = false }
        )
    }
}

@Composable
private fun ManualJournalDialog(
    accounts: List<AccountDto>,
    apiClient: OnyxApiClient,
    onCreated: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var debitAccId by remember { mutableIntStateOf(accounts.first().id) }
    var creditAccId by remember { mutableIntStateOf(accounts.last().id) }
    var amtStr by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true) {
            Text("ثبت سند حسابداری دستی (تراز خودکار)", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("حساب بدهکار:", color = OnyxColors.TextSecondary, fontSize = 11.sp)
            LazyColumn(modifier = Modifier.height(95.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(accounts) { a ->
                    FilterChip(selected = debitAccId == a.id, onClick = { debitAccId = a.id }, label = { Text("${a.code} ${a.name}", fontSize = 10.sp) })
                }
            }
            Text("حساب بستانکار:", color = OnyxColors.TextSecondary, fontSize = 11.sp)
            LazyColumn(modifier = Modifier.height(95.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(accounts) { a ->
                    FilterChip(selected = creditAccId == a.id, onClick = { creditAccId = a.id }, label = { Text("${a.code} ${a.name}", fontSize = 10.sp) })
                }
            }
            OnyxTextField(amtStr, { amtStr = it }, "مبلغ (تومان) *", keyboardType = KeyboardType.Number)
            Spacer(Modifier.height(6.dp))
            OnyxTextField(desc, { desc = it }, "شرح سند *")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val amt = amtStr.toLongOrNull() ?: 0L
                        if (amt <= 0 || desc.isBlank()) return@Button
                        scope.launch {
                            try {
                                apiClient.service().createJournal(
                                    JournalEntryCreateReq(
                                        desc.trim(),
                                        listOf(
                                            JournalLineReq(debitAccId, debit = amt, description = desc.trim()),
                                            JournalLineReq(creditAccId, credit = amt, description = desc.trim())
                                        )
                                    )
                                )
                                onCreated()
                            } catch (e: Exception) {
                                onToast("خطا: ${e.localizedMessage}")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) { Text("ثبت سند", color = OnyxColors.Background, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onDismiss) { Text("انصراف", color = OnyxColors.TextSecondary) }
            }
        }
    }
}
