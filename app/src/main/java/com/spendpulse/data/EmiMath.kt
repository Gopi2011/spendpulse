package com.spendpulse.data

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

    /** How many instalments have come due by [nowYear]/[nowMonth] (month 0-based), 0..months. */
    fun elapsed(startYear: Int, startMonth: Int, months: Int, nowYear: Int, nowMonth: Int): Int {
        val diff = (nowYear - startYear) * 12 + (nowMonth - startMonth)
        return (diff + 1).coerceIn(0, months)
    }
}
