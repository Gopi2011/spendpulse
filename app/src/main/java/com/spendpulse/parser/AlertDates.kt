package com.spendpulse.parser

import java.time.LocalDate

/** The first date written in a message, such as 05-01-27 or 3-Jan-2027. */
object AlertDates {
    private val dateRx = Regex("""(?i)\b(\d{1,2})[-/.\s]?(\d{1,2}|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/.\s]?(\d{4}|\d{2})\b""")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun first(text: String): LocalDate? = dateRx.findAll(text).firstNotNullOfOrNull { m ->
        val (d, mo, y) = m.destructured
        val month = mo.toIntOrNull() ?: (months.indexOf(mo.lowercase()) + 1)
        val year = y.toInt().let { if (it < 100) 2000 + it else it }
        try { LocalDate.of(year, month, d.toInt()) } catch (_: Exception) { null }
    }
}
