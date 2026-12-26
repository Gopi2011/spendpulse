package com.spendpulse.parser

import com.spendpulse.data.EmiPart

/** An EMI as the bank's own schedule states it. [feePaise] is before GST. */
data class EmiSchedule(val parts: List<EmiPart>, val feePaise: Long, val merchant: String?) {
    val principal: Long get() = parts.sumOf { it.principal }
}

/**
 * Reads the "amortization" PDF a bank gives for a card purchase on EMI: a numbered row for each
 * month with its date, principal, interest and instalment. Everything must add up, or nothing is
 * returned: a wrong plan is worse than none. Free of Android so it can be tested.
 */
object EmiSchedulePdf {
    private const val MONEY = """((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)"""
    private const val DATE = """(\d{1,2}[-/ ](?:\d{1,2}|[A-Za-z]{3,9})[-/ ]\d{2,4})"""
    private val rowRx = Regex("""(?m)^\s*(\d{1,3})[.)]?\s+(?:[A-Za-z]+\s+){0,2}$DATE\s+$MONEY\s+$MONEY\s+$MONEY(?=\s|$)""")
    private val feeRx = Regex("""(?i)processing\s+fees?[^:\n]*:\s*(?:INR|Rs\.?|\u20B9)?\s*$MONEY""")
    private val merchantRx = Regex("""(?im)^\s*(?:selected\s+)?merchant(?:\s+name)?\s*:\s*(.+?)\s*$""")

    private fun paise(s: String): Long = s.replace(",", "").toBigDecimal().movePointRight(2).toLong()

    fun parse(text: String): EmiSchedule? {
        val parts = ArrayList<EmiPart>()
        for (m in rowRx.findAll(text)) {
            val (no, day, principal, interest, instalment) = m.destructured
            if (no.toInt() != parts.size + 1) return null
            val at = StatementCsv.date(day) ?: return null
            val date = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val part = EmiPart(paise(principal), paise(interest), date = date)
            if (part.principal <= 0 || part.paise != paise(instalment)) return null
            if (parts.lastOrNull()?.date?.isBefore(date) == false) return null
            parts.add(part)
        }
        if (parts.size !in 2..60) return null
        return EmiSchedule(
            parts, feeRx.find(text)?.groupValues?.get(1)?.let(::paise) ?: 0L,
            merchantRx.find(text)?.groupValues?.get(1)
        )
    }
}
