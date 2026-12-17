package tn.smartrh.core.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Montants en dinars tunisiens, arrondis au millime (3 décimales). */
object Money {
    val ZERO: BigDecimal = BigDecimal.ZERO.setScale(3)
    val HUNDRED: BigDecimal = BigDecimal("100")

    fun of(v: String): BigDecimal = BigDecimal(v).setScale(3, RoundingMode.HALF_UP)
    fun of(v: Int): BigDecimal = BigDecimal(v).setScale(3, RoundingMode.HALF_UP)

    private val symbols = DecimalFormatSymbols(Locale.FRANCE).apply {
        groupingSeparator = ' '
        decimalSeparator = ','
    }

    /** 1234.5 -> "1 234,500" */
    fun format(v: BigDecimal?): String {
        if (v == null) return "—"
        val df = DecimalFormat("#,##0.000", symbols)
        return df.format(v.setScale(3, RoundingMode.HALF_UP))
    }

    fun formatRate(v: BigDecimal?): String {
        if (v == null) return "—"
        val df = DecimalFormat("0.###", symbols)
        return df.format(v) + " %"
    }

    fun formatHours(minutes: Long): String {
        val sign = if (minutes < 0) "-" else ""
        val m = kotlin.math.abs(minutes)
        return "%s%d h %02d".format(sign, m / 60, m % 60)
    }
}

fun BigDecimal.r3(): BigDecimal = setScale(3, RoundingMode.HALF_UP)
fun BigDecimal.pct(rate: BigDecimal): BigDecimal = (this * rate).divide(Money.HUNDRED, 6, RoundingMode.HALF_UP).r3()
fun Long.minutesToHours(): BigDecimal = BigDecimal(this).divide(BigDecimal(60), 4, RoundingMode.HALF_UP)
fun Iterable<BigDecimal>.sumMoney(): BigDecimal = fold(Money.ZERO) { a, b -> a + b }.r3()
