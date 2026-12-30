package com.onyx.accounting.core.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object PdfShareHelper {
    fun savePdfToCache(context: Context, invoiceNumber: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val safeName = invoiceNumber.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".pdf"
        return File(dir, safeName).apply { writeBytes(bytes) }
    }

    fun viewPdf(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "نمایش / چاپ فاکتور PDF"))
    }

    fun sharePdf(context: Context, file: File, invoiceNumber: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "فاکتور گالری طلا و جواهرات ONYX - $invoiceNumber")
            putExtra(Intent.EXTRA_TEXT, "فاکتور رسمی گالری ONYX — شماره: $invoiceNumber\nOMID GOLD & JEWELRY")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فاکتور PDF"))
    }
}
