package com.onyx.accounting.core.util

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

object GoldMath {
    const val MITHQAL_TO_GRAM_18K = 4.3318

    fun parsePurityAyar(purity: String?): Double {
        val p = purity?.trim()?.uppercase() ?: return 750.0
        return when (p) {
            "18K", "18", "750" -> 750.0
            "17K", "705" -> 705.0
            "21K", "21", "875" -> 875.0
            "21.6K", "900" -> 900.0
            "22K", "22", "916" -> 916.0
            "24K", "24", "995" -> 995.0
            "999" -> 999.0
            "999.9" -> 999.9
            else -> {
                val n = Regex("""(\d+(?:\.\d+)?)""").find(p)?.groupValues?.get(1)?.toDoubleOrNull() ?: 750.0
                if (n <= 24.0) (n / 24.0) * 1000.0 else n
            }
        }
    }

    fun purityFactorTo18k(purity: String?): Double = parsePurityAyar(purity) / 750.0

    fun to18kEquivalent(weightGram: Double, purity: String?): Double = weightGram * purityFactorTo18k(purity)

    fun mazanehToGram18k(mazaneh: Long): Long = (mazaneh / MITHQAL_TO_GRAM_18K).roundToLong()

    fun gram18kToMazaneh(gram18k: Long): Long = (gram18k * MITHQAL_TO_GRAM_18K).roundToLong()

    data class JewelryBreakdown(
        val netGram: Double,
        val equiv18k: Double,
        val goldBase: Long,
        val ojrat: Long,
        val profit: Long,
        val vat: Long,
        val unitBeforeTax: Long,
        val totalWithTax: Long
    )

    fun calculateJewelry(
        weightGram: Double,
        stoneGram: Double = 0.0,
        purity: String = "18K",
        goldRate18k: Long,
        ojratType: String = "PERCENT",
        ojratValue: Double = 0.0,
        profitPercent: Double = 7.0,
        taxPercent: Double = 9.0,
        applyTax: Boolean = true,
        vatOnOjratOnly: Boolean = true
    ): JewelryBreakdown {
        val net = (weightGram - stoneGram).coerceAtLeast(0.0)
        val factor = purityFactorTo18k(purity)
        val goldBase = (net * factor * goldRate18k).roundToLong()
        val ojrat = when (ojratType.uppercase()) {
            "PER_GRAM" -> (net * ojratValue).roundToLong()
            "FIXED" -> ojratValue.roundToLong()
            else -> (goldBase * (ojratValue / 100.0)).roundToLong()
        }
        val profit = ((goldBase + ojrat) * (profitPercent / 100.0)).roundToLong()
        val unitSub = goldBase + ojrat + profit
        val vat = if (applyTax && taxPercent > 0) {
            val taxBase = if (vatOnOjratOnly) (ojrat + profit) else unitSub
            (taxBase * (taxPercent / 100.0)).roundToLong()
        } else 0L
        return JewelryBreakdown(
            netGram = net,
            equiv18k = net * factor,
            goldBase = goldBase,
            ojrat = ojrat,
            profit = profit,
            vat = vat,
            unitBeforeTax = unitSub,
            totalWithTax = unitSub + vat
        )
    }

    fun fmtToman(value: Long): String {
        val nf = NumberFormat.getNumberInstance(Locale.US)
        return "${nf.format(value)} تومان"
    }

    fun fmtNum(value: Long): String = NumberFormat.getNumberInstance(Locale.US).format(value)

    fun fmtGram(value: Double): String = String.format(Locale.US, "%.3f گرم", value)
}
