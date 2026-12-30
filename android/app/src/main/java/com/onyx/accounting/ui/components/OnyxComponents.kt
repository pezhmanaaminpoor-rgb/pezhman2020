package com.onyx.accounting.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.onyx.accounting.core.theme.OnyxColors
import com.onyx.accounting.core.util.GoldMath
import com.onyx.accounting.core.util.PdfShareHelper
import com.onyx.accounting.data.remote.OnyxApiClient
import com.onyx.accounting.data.remote.SalesChartPointDto
import kotlinx.coroutines.launch

@Composable
fun OnyxCard(
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val bg = if (highlight) {
        Brush.verticalGradient(listOf(Color(0xFF211C11), OnyxColors.Surface))
    } else {
        Brush.verticalGradient(listOf(OnyxColors.SurfaceElevated, OnyxColors.Surface))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(16.dp))
            .border(1.dp, if (highlight) OnyxColors.Gold.copy(alpha = 0.55f) else OnyxColors.BorderGold, RoundedCornerShape(16.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun OnyxKpiCard(
    label: String,
    value: String,
    sub: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    valueColor: Color = OnyxColors.LightGold
) {
    OnyxCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = OnyxColors.TextSecondary, fontSize = 11.sp)
            Icon(icon, contentDescription = null, tint = OnyxColors.Gold, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(sub, color = OnyxColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
fun OnyxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    readOnly: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        readOnly = readOnly,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = OnyxColors.Gold,
            unfocusedBorderColor = OnyxColors.BorderGold,
            focusedLabelColor = OnyxColors.LightGold,
            unfocusedLabelColor = OnyxColors.TextSecondary,
            focusedTextColor = OnyxColors.TextPrimary,
            unfocusedTextColor = OnyxColors.TextPrimary,
            focusedContainerColor = OnyxColors.Background,
            unfocusedContainerColor = OnyxColors.Background,
        )
    )
}

@Composable
fun OnyxChipRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { (key, label) ->
            val isSel = key == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSel) OnyxColors.Gold else OnyxColors.Background)
                    .border(1.dp, if (isSel) OnyxColors.LightGold else OnyxColors.BorderGold, RoundedCornerShape(10.dp))
                    .clickable { onSelect(key) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (isSel) OnyxColors.Background else OnyxColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun OnyxBadge(text: String, color: Color = OnyxColors.Gold) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun QuickActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(OnyxColors.SurfaceElevated)
            .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(OnyxColors.GoldGlow, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = OnyxColors.LightGold, modifier = Modifier.size(18.dp))
        }
        Text(label, color = OnyxColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun SalesBarChart(points: List<SalesChartPointDto>) {
    if (points.isEmpty()) {
        Text("داده‌ای برای نمودار ثبت نشده است.", color = OnyxColors.TextSecondary, fontSize = 12.sp)
        return
    }
    val maxVal = (points.maxOfOrNull { it.amount } ?: 1L).coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .padding(top = 6.dp)
        ) {
            val barCount = points.size
            val slotW = size.width / barCount
            val barW = (slotW * 0.54f).coerceAtLeast(12f)
            points.forEachIndexed { idx, pt ->
                val ratio = (pt.amount.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
                val barH = size.height * ratio
                val x = idx * slotW + (slotW - barW) / 2f
                val y = size.height - barH
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(OnyxColors.LightGold, OnyxColors.DarkGold)),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            points.forEach { pt ->
                Text(
                    pt.date.takeLast(5),
                    color = OnyxColors.TextSecondary,
                    fontSize = 9.sp,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun InvoiceQrPdfDialog(
    invoiceId: Int,
    invoiceNumber: String,
    verificationCode: String,
    totalAmount: Long,
    apiClient: OnyxApiClient,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qrBytes by remember { mutableStateOf<ByteArray?>(null) }
    var busyPdf by remember { mutableStateOf(false) }

    LaunchedEffect(invoiceId) {
        try {
            qrBytes = apiClient.service().downloadInvoiceQr(invoiceId).bytes()
        } catch (_: Exception) { }
    }

    Dialog(onDismissRequest = onDismiss) {
        OnyxCard(highlight = true) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("فاکتور $invoiceNumber", color = OnyxColors.LightGold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "بستن", tint = OnyxColors.TextSecondary)
                }
            }
            Text("مبلغ نهایی: ${GoldMath.fmtToman(totalAmount)}", color = OnyxColors.TextPrimary, fontWeight = FontWeight.Bold)
            Text("کد اعتبارسنجی ضدجعل: $verificationCode", color = OnyxColors.Gold, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .background(OnyxColors.Background, RoundedCornerShape(14.dp))
                    .border(1.dp, OnyxColors.BorderGold, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = remember(qrBytes) {
                    qrBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                }
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = "QR", modifier = Modifier.size(165.dp))
                } else {
                    CircularProgressIndicator(color = OnyxColors.Gold)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        busyPdf = true
                        scope.launch {
                            try {
                                val bytes = apiClient.service().downloadInvoicePdf(invoiceId).bytes()
                                val f = PdfShareHelper.savePdfToCache(context, invoiceNumber, bytes)
                                PdfShareHelper.viewPdf(context, f)
                            } catch (e: Exception) {
                                onToast("خطا در دریافت PDF: ${e.localizedMessage}")
                            } finally {
                                busyPdf = false
                            }
                        }
                    },
                    enabled = !busyPdf,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxColors.Gold)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, tint = OnyxColors.Background, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("چاپ / PDF", color = OnyxColors.Background, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        busyPdf = true
                        scope.launch {
                            try {
                                val bytes = apiClient.service().downloadInvoicePdf(invoiceId).bytes()
                                val f = PdfShareHelper.savePdfToCache(context, invoiceNumber, bytes)
                                PdfShareHelper.sharePdf(context, f, invoiceNumber)
                            } catch (e: Exception) {
                                onToast("خطا در اشتراک PDF: ${e.localizedMessage}")
                            } finally {
                                busyPdf = false
                            }
                        }
                    },
                    enabled = !busyPdf,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = OnyxColors.LightGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ارسال PDF", color = OnyxColors.LightGold, fontSize = 12.sp)
                }
            }
        }
    }
}
