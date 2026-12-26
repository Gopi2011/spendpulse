package com.spendpulse.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * One month of an EMI. [paise] is the instalment the bank charges. [extra] is what comes on top of
 * it on the card bill: GST on the interest and, in the first month, the processing fee.
 */
data class EmiPart(val principal: Long, val interest: Long = 0, val extra: Long = 0, val date: LocalDate? = null) {
    val paise: Long get() = principal + interest
}

/** The arithmetic behind EMIs, kept free of Android so it can be unit-tested. */
object EmiMath {
    /**
     * Splits a total into [months] instalments in paise that add back to the total exactly.
     * The last month absorbs any rounding remainder, so e.g. ₹1,00,000 over 6 is
     * five of ₹16,666.66 and a last of ₹16,666.70, never a stray paisa lost or gained.
     */
    fun split(totalPaise: Long, months: Int): List<Long> {
        val n = months.coerceAtLeast(1)
        if (totalPaise <= 0) return List(n) { 0L }
        val base = totalPaise / n
        val rem = totalPaise - base * n
        return (0 until n).map { if (it == n - 1) base + rem else base }
    }

    /**
     * The months of an EMI at [yearlyPercent] interest on the balance still owed, the way banks
     * work it out: one equal instalment, with the last month absorbing the rounding.
     * Without interest it is the plain [split].
     */
    fun schedule(totalPaise: Long, months: Int, yearlyPercent: Double): List<EmiPart> {
        val n = months.coerceAtLeast(1)
        if (yearlyPercent <= 0 || totalPaise <= 0) return split(totalPaise, n).map { EmiPart(it) }
        val r = yearlyPercent / 1200
        val instalment = Math.round(totalPaise * r / (1 - Math.pow(1 + r, -n.toDouble())))
        var left = totalPaise
        return (0 until n).map { i ->
            val interest = Math.round(left * r)
            val principal = if (i == n - 1) left else (instalment - interest).coerceIn(0, left)
            left -= principal
            EmiPart(principal, interest)
        }
    }

    /** Adds the processing fee to the first month, and GST on that fee and on every month's interest. */
    fun withCharges(parts: List<EmiPart>, feePaise: Long, gstPercent: Double): List<EmiPart> = parts.mapIndexed { i, p ->
        val fee = if (i == 0) feePaise else 0L
        p.copy(extra = fee + share(fee, gstPercent) + share(p.interest, gstPercent))
    }

    private fun share(paise: Long, percent: Double): Long =
        BigDecimal.valueOf(paise).multiply(BigDecimal.valueOf(percent)).divide(BigDecimal(100), 0, RoundingMode.HALF_UP).toLong()

    /** The yearly rate a bank's schedule was made with, to one decimal place. 0 when there is no interest. */
    fun rateOf(parts: List<EmiPart>): Double {
        val total = parts.sumOf { it.principal }
        val first = parts.firstOrNull() ?: return 0.0
        return if (total <= 0) 0.0 else Math.round(first.interest * 12000.0 / total) / 10.0
    }

    /** How many instalments have come due by [nowYear]/[nowMonth] (month 0-based), 0..months. */
    fun elapsed(startYear: Int, startMonth: Int, months: Int, nowYear: Int, nowMonth: Int): Int {
        val diff = (nowYear - startYear) * 12 + (nowMonth - startMonth)
        return (diff + 1).coerceIn(0, months)
    }
}
