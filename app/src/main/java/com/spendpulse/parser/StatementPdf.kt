package com.spendpulse.parser

/** What a PDF statement gave up. [unsure] counts dated rows that could not be read with certainty. */
data class PdfStatement(val rows: List<StatementRow>, val unsure: Int)

/**
 * A PDF has no columns, only lines of text, so "withdrawal" and "deposit" cannot be told apart by
 * where a number sat. The running balance can: if it fell by the amount, money went out. Where
 * there is no balance (credit card statements) a row is a purchase unless it is marked Cr.
 * A row that still cannot be decided is left out and counted, never guessed.
 */
object StatementPdf {
    private val rowStart = Regex("""^\s*(?:\d{1,4}[.)]?\s+)?(\d{1,2}[-/ ](?:\d{1,2}|[A-Za-z]{3,9})[-/ ]\d{2,4})\b""")
    private val anyDate = Regex("""\b\d{1,2}[-/](?:\d{1,2}|[A-Za-z]{3})[-/]\d{2,4}\b""")
    private val money = Regex("""(?<![\d.,])(?:\d{1,3}(?:,\d{2,3})+|\d+)\.\d{2}(?![\d])(?:\s*\(?(?:[Cc][Rr]|[Dd][Rr])\b\.?\)?)?""")
    private val opening = Regex("""(?i)(opening balance|balance b/?f|brought forward)""")
    private val footer = Regex("""(?i)(page \d|closing balance|statement summary|opening balance|total|generated|registered office|\*{3,})""")

    private class Line(val time: Long, var text: String, val values: List<Long>, val marks: List<Boolean?>)

    private fun paise(s: String): Long = s.filter { it.isDigit() }.toLong()
    private fun mark(s: String): Boolean? = when {
        s.contains("dr", true) -> true
        s.contains("cr", true) -> false
        else -> null
    }

    fun parse(text: String): PdfStatement {
        val lines = ArrayList<Line>()
        var start: Long? = null
        var joining = 0
        for (raw in text.split('\n', '\r')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val date = rowStart.find(line)
            if (date == null) {
                if (start == null && lines.isEmpty() && opening.containsMatchIn(line)) {
                    start = money.findAll(line).lastOrNull()?.let { paise(it.value) }
                }
                // A long narration wraps onto the next line or two.
                val last = lines.lastOrNull()
                if (last != null && joining < 2 && !footer.containsMatchIn(line) && !money.containsMatchIn(line)) {
                    last.text += " " + line
                    joining++
                } else joining = 2
                continue
            }
            val time = StatementCsv.date(date.groupValues[1]) ?: continue
            val rest = line.substring(date.range.last + 1)
            val found = money.findAll(rest).toList()
            if (found.isEmpty()) continue
            joining = 0
            val words = anyDate.replace(money.replace(rest, " "), " ").replace(Regex("\\s+"), " ").trim()
            lines.add(Line(time, words, found.map { paise(it.value) }, found.map { mark(it.value) }))
        }

        val hasBalance = lines.count { it.values.size >= 2 } * 2 > lines.size
        // Some banks list the newest first; whichever direction makes the sums work is the right one.
        fun fits(from: Line, to: Line, amountOf: Line) =
            kotlin.math.abs(to.values.last() - from.values.last()) == amountOf.values[amountOf.values.size - 2]
        val pairs = lines.zipWithNext().filter { it.first.values.size >= 2 && it.second.values.size >= 2 }
        val newestFirst = pairs.count { fits(it.second, it.first, it.first) } > pairs.count { fits(it.first, it.second, it.second) }
        val ordered = if (newestFirst) lines.asReversed() else lines

        val rows = ArrayList<StatementRow>()
        var unsure = 0
        var balance = start
        for (l in ordered) {
            val amount: Long
            var debit: Boolean?
            if (hasBalance) {
                if (l.values.size < 2) { unsure++; balance = null; continue }
                amount = l.values[l.values.size - 2]
                val now = l.values.last()
                val before = balance
                debit = when {
                    before != null && before - now == amount -> true
                    before != null && now - before == amount -> false
                    else -> l.marks[l.marks.size - 2]
                }
                balance = now
            } else {
                amount = l.values.last()
                debit = l.marks.last() ?: true
            }
            if (amount == 0L) continue
            if (debit == null) { unsure++; continue }
            val ref = Regex("""\b(\d{12})\b""").find(l.text)?.groupValues?.get(1)
            rows.add(StatementRow(l.time, StatementCsv.tidy(l.text).ifBlank { "Statement entry" }, amount, debit, ref, StatementPayees.of(l.text)))
        }
        return PdfStatement(rows, unsure)
    }
}
