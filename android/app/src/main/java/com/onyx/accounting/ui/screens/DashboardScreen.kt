package com.onyx.accounting.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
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
import com.onyx.accounting.data.remote.DashboardSummaryDto
import com.onyx.accounting.data.remote.GoldRatesDto
import com.onyx.accounting.data.remote.GoldRatesUpdateReq
import com.onyx.accounting.data.remote.OnyxApiClient
import com.onyx.accounting.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    dashboard: DashboardSummaryDto?,
    goldRates: GoldRatesDto,
    pendingSyncCount: Int,
    apiClient: OnyxApiClient,
    onUpdateGoldRates: (GoldRatesDto) -> Unit,
    onGoPosInvoice: () -> Unit,
    onOpenScanner: () -> Unit,
    onGoCalculator: () -> Unit,
    onGoAccounting: () -> Unit,
    onGoInventoryAdd: () -> Unit,
    onSyncPending: () -> Unit,
    onToast: (String) -> Unit
) {
    var showRateModal by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // 1. Live Gold Rate Ticker Card
        item {
            OnyxCard(highlight = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Diamond, contentDescription = null, tint = OnyxColors.Gold, modifier = Modifier.size(18.dp))
                            Text("نرخ لحظه‌ای طلای تابلو", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        if (dashboard != null) {
                            Text("امروز ${dashboard.jalaliToday}", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                    FilledTonalButton(
                        onClick = { showRateModal = true },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = OnyxColors.Gold,
                            contentColor = OnyxColors.Background
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تغییر نرخ", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("هر گرم طلای ۱۸ عیار", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        Text(GoldMath.fmtToman(goldRates.goldRate18k), color = OnyxColors.LightGold, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("مظنه مثقال (۴.۳۳۱۸)", color = OnyxColors.TextSecondary, fontSize = 11.sp)
                        Text(GoldMath.fmtToman(goldRates.mazanehRate), color = OnyxColors.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }

        // 2. Quick Action POS Dock
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickActionPill("فاکتور جدید", Icons.AutoMirrored.Filled.ReceiptLong, onGoPosInvoice, Modifier.weight(1f))
                QuickActionPill("اسکن بارکد", Icons.Default.QrCodeScanner, onOpenScanner, Modifier.weight(1f))
                QuickActionPill("ماشین طلا", Icons.Default.Calculate, onGoCalculator, Modifier.weight(1f))
                QuickActionPill("دریافت/پرداخت", Icons.Default.AccountBalanceWallet, onGoAccounting, Modifier.weight(1f))
                QuickActionPill("ثبت کالا", Icons.Default.AddBox, onGoInventoryAdd, Modifier.weight(1f))
            }
        }

        // Offline queue sync button if pending
        if (pendingSyncCount > 0) {
            item {
                Button(
                    onClick = onSyncPending,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Warning)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, tint = OnyxColors.Background)
                    Spacer(Modifier.width(6.dp))
                    Text("ارسال $pendingSyncCount تراکنش در صف آفلاین به سرور", color = OnyxColors.Background, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 3. KPI Grid (2 columns x 3 rows)
        item {
            if (dashboard == null) {
                OnyxCard {
                    Text("در حال همگام‌سازی اطلاعات داشبورد با سرور مرکزی...", color = OnyxColors.TextSecondary)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OnyxKpiCard(
                            label = "فروش امروز",
                            value = GoldMath.fmtToman(dashboard.sales.daily),
                            sub = "هفته: ${GoldMath.fmtToman(dashboard.sales.weekly)}",
                            icon = Icons.Default.TrendingUp,
                            modifier = Modifier.weight(1f)
                        )
                        OnyxKpiCard(
                            label = "فروش ماهانه",
                            value = GoldMath.fmtToman(dashboard.sales.monthly),
                            sub = "کل فاکتورها: ${dashboard.invoiceCount}",
                            icon = Icons.Default.Assessment,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OnyxKpiCard(
                            label = "سود / زیان خالص",
                            value = GoldMath.fmtToman(dashboard.finance.netProfit),
                            sub = "درآمد: ${GoldMath.fmtToman(dashboard.finance.totalRevenue)}",
                            icon = Icons.Default.AccountBalance,
                            valueColor = if (dashboard.finance.netProfit >= 0) OnyxColors.Success else OnyxColors.Danger,
                            modifier = Modifier.weight(1f)
                        )
                        OnyxKpiCard(
                            label = "موجودی وزنی طلا",
                            value = GoldMath.fmtGram(dashboard.inventory.totalGoldWeightGram),
                            sub = "${dashboard.inventory.productCount} قلم | گاوصندوق: ${String.format("%.2f", dashboard.gold?.vault18kBalanceGram ?: 0.0)}g",
                            icon = Icons.Default.Scale,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OnyxKpiCard(
                            label = "بدهکاران",
                            value = GoldMath.fmtToman(dashboard.finance.totalDebtors),
                            sub = "بستانکاران: ${GoldMath.fmtToman(dashboard.finance.totalCreditors)}",
                            icon = Icons.Default.People,
                            modifier = Modifier.weight(1f)
                        )
                        OnyxKpiCard(
                            label = "چک و سفارش باز",
                            value = "${dashboard.gold?.pendingChecksCount ?: 0} چک · ${dashboard.gold?.pendingOrdersCount ?: 0} سفارش",
                            sub = "هشدار کمبود کالا: ${dashboard.inventory.lowStockCount}",
                            icon = Icons.Default.NotificationsActive,
                            valueColor = if (dashboard.inventory.lowStockCount > 0) OnyxColors.Warning else OnyxColors.LightGold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. 7-Day Sales Chart
        if (dashboard != null) {
            item {
                OnyxCard {
                    Text("روند فروش ۷ روز اخیر", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    SalesBarChart(dashboard.salesChart)
                }
            }

            // 5. Low Stock Alerts
            if (dashboard.inventory.lowStockItems.isNotEmpty()) {
                item {
                    OnyxCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = OnyxColors.Warning, modifier = Modifier.size(18.dp))
                            Text("هشدار کاهش موجودی (${dashboard.inventory.lowStockCount})", color = OnyxColors.Warning, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        dashboard.inventory.lowStockItems.take(5).forEach { it ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${it.name} (${it.sku})", color = OnyxColors.TextPrimary, fontSize = 12.sp)
                                OnyxBadge("موجودی: ${it.totalStock}", OnyxColors.Danger)
                            }
                        }
                    }
                }
            }

            // 6. Recent Audit Logs
            if (dashboard.recentActivity.isNotEmpty()) {
                item {
                    OnyxCard {
                        Text("آخرین فعالیت کاربران و دستگاه‌ها", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        dashboard.recentActivity.take(6).forEach { act ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(act.username ?: "سیستم", color = OnyxColors.TextSecondary, fontSize = 12.sp)
                                OnyxBadge(act.action, OnyxColors.Gold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRateModal) {
        GoldRateEditDialog(
            initial = goldRates,
            apiClient = apiClient,
            onSaved = {
                onUpdateGoldRates(it)
                showRateModal = false
                onToast("نرخ طلا در سراسر سیستم و ویترین به‌روز شد ✓")
            },
            onToast = onToast,
            onDismiss = { showRateModal = false }
        )
    }
}

@Composable
private fun GoldRateEditDialog(
    initial: GoldRatesDto,
    apiClient: OnyxApiClient,
    onSaved: (GoldRatesDto) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var gram18Str by remember { mutableStateOf(initial.goldRate18k.toString()) }
    var mazanehStr by remember { mutableStateOf(initial.mazanehRate.toString()) }
    var profitStr by remember { mutableStateOf(initial.defaultProfitPercent.toString()) }
    var taxStr by remember { mutableStateOf(initial.taxRatePercent.toString()) }
    var vatOjratOnly by remember { mutableStateOf(initial.vatOnOjratOnly) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true) {
            Text("تنظیم نرخ لحظه‌ای طلا و مالیات", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            OnyxTextField(
                value = gram18Str,
                onValueChange = { v ->
                    gram18Str = v
                    v.toLongOrNull()?.let { g -> mazanehStr = GoldMath.gram18kToMazaneh(g).toString() }
                },
                label = "نرخ هر گرم طلای ۱۸ عیار (تومان)",
                keyboardType = KeyboardType.Number
            )
            Spacer(Modifier.height(8.dp))
            OnyxTextField(
                value = mazanehStr,
                onValueChange = { v ->
                    mazanehStr = v
                    v.toLongOrNull()?.let { m -> gram18Str = GoldMath.mazanehToGram18k(m).toString() }
                },
                label = "مظنه مثقال آبشده (تومان)",
                keyboardType = KeyboardType.Number
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnyxTextField(profitStr, { profitStr = it }, "سود پیش‌فرض (%)", Modifier.weight(1f), KeyboardType.Decimal)
                OnyxTextField(taxStr, { taxStr = it }, "مالیات (%)", Modifier.weight(1f), KeyboardType.Decimal)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = vatOjratOnly, onCheckedChange = { vatOjratOnly = it })
                Text("محاسبه مالیات فقط روی اجرت + سود (قانون طلافروشی)", color = OnyxColors.TextSecondary, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        saving = true
                        scope.launch {
                            try {
                                val updated = apiClient.service().updateGoldRates(
                                    GoldRatesUpdateReq(
                                        goldRate18k = gram18Str.toLongOrNull(),
                                        mazanehRate = mazanehStr.toLongOrNull(),
                                        defaultProfitPercent = profitStr.toDoubleOrNull(),
                                        taxRatePercent = taxStr.toDoubleOrNull(),
                                        vatOnOjratOnly = vatOjratOnly
                                    )
                                )
                                onSaved(updated)
                            } catch (e: Exception) {
                                onToast("خطا در ذخیره نرخ: ${e.localizedMessage}")
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) {
                    Text(if (saving) "در حال ثبت..." else "ذخیره و همگام‌سازی", color = OnyxColors.Background, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onDismiss) {
                    Text("انصراف", color = OnyxColors.TextSecondary)
                }
            }
        }
    }
}
