package com.spendpulse.parser

import java.util.Calendar

/** One row of a bank statement, before it becomes a transaction. */
data class StatementRow(
    val timestamp: Long,
    val description: String,
    val amountPaise: Long,
    val isDebit: Boolean,
    val reference: String?,
    /** Who the row plainly says was paid, when it does. */
    val payee: StatementPayee? = null
)

/**
 * Indian banks export CSV in a dozen different shapes. Rather than hard-coding one bank's
 * layout, this sniffs the header for the columns it needs and ignores everything else, so
 * HDFC's "Withdrawal Amt." and SBI's "Debit" both work without a per-bank template.
 *
 * Deliberately tolerant: statements carry preamble lines, blank rows, totals at the bottom
 * and quoted commas inside amounts. Rows it cannot read are skipped, not guessed at.
 */
object StatementCsv {

    private val dateNames = listOf("date", "txn date", "transaction date", "value date", "tran date", "posting date")
    private val descNames = listOf("narration", "description", "particulars", "remarks", "transaction remarks", "details")
    private val debitNames = listOf("withdrawal", "withdrawal amt", "withdrawal amt.", "debit", "debit amount", "dr", "paid out")
    private val creditNames = listOf("deposit", "deposit amt", "deposit amt.", "credit", "credit amount", "cr", "paid in")
    private val amountNames = listOf("amount", "transaction amount", "amt")
    private val refNames = listOf("ref no", "ref no.", "reference", "reference no", "chq/ref no", "chq./ref.no.", "utr", "transaction id")

    /** A column that only says which way the money went. */
    private val directionNames = setOf(
        "dr/cr", "cr/dr", "dr / cr", "cr / dr", "dr|cr", "drcr", "crdr", "type", "txn type",
        "transaction type", "debit/credit", "credit/debit"
    )

    /** Splits one CSV line, honouring double quotes around fields that contain commas. */
    fun splitLine(line: String): List<String> {
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out.add(cell.toString().trim()); cell.setLength(0) }
                else -> cell.append(c)
            }
            i++
        }
        out.add(cell.toString().trim())
        return out
    }

    private fun indexOf(header: List<String>, names: List<String>): Int =
        header.indexOfFirst { h ->
            val t = h.lowercase().trim().trim('"')
            names.any { t == it } || names.any { t.startsWith(it) }
        }

    /** "1,250.50" / "1250.50 Dr" / "(1250.50)" -> paise. Null when the cell holds no number. */
    fun paise(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(",", "").replace("\u20B9", "")
            .replace(Regex("(?i)\\b(inr|rs\\.?|dr|cr)\\b"), "")
            .replace("(", "").replace(")", "").trim()
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "0" || cleaned == "0.00") return null
        val v = cleaned.toBigDecimalOrNull() ?: return null
        val p = v.multiply(100.toBigDecimal()).toLong()
        return if (p == 0L) null else kotlin.math.abs(p)
    }

    /** Accepts the formats Indian banks actually export: dd/MM/yy, dd-MM-yyyy, dd-MMM-yy, yyyy-MM-dd. */
    fun date(raw: String?): Long? {
        val s = raw?.trim()?.trim('"') ?: return null
        if (s.isEmpty()) return null
        val m = Regex("""^(\d{1,4})[-/ ]([A-Za-z]{3,9}|\d{1,2})[-/ ](\d{2,4})""").find(s) ?: return null
        val (a, b, c) = m.destructured
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

        var day: Int; var month: Int; var year: Int
        if (a.length == 4) {                       // yyyy-MM-dd
            year = a.toInt()
            month = (b.toIntOrNull() ?: (months.indexOfFirst { b.lowercase().startsWith(it) } + 1)) - 1
            day = c.toIntOrNull() ?: return null
        } else {
            day = a.toIntOrNull() ?: return null
            month = if (b.toIntOrNull() != null) b.toInt() - 1
            else months.indexOfFirst { b.lowercase().startsWith(it) }.takeIf { it >= 0 } ?: return null
            year = c.toInt()
        }
        if (month !in 0..11 || day !in 1..31) return null
        if (year < 100) year += 2000
        if (year < 1990 || year > 2100) return null
        return Calendar.getInstance().apply {
            clear(); set(year, month, day, 12, 0)   // midday, so a timezone shift cannot move the day
        }.timeInMillis
    }

    /**
     * Reads a whole statement. Looks for the header anywhere in the first 30 lines, because
     * most exports begin with the account holder's name and address.
     */
    fun parse(text: String): List<StatementRow> {
        val lines = text.split('\n', '\r').filter { it.isNotBlank() }
        var headerAt = -1
        var header: List<String> = emptyList()
        for (i in 0 until minOf(30, lines.size)) {
            val cells = splitLine(lines[i])
            if (cells.size >= 3 && indexOf(cells, dateNames) >= 0 &&
                (indexOf(cells, debitNames) >= 0 || indexOf(cells, amountNames) >= 0)
            ) {
                headerAt = i; header = cells; break
            }
        }
        if (headerAt < 0) return emptyList()

        val iDate = indexOf(header, dateNames)
        val iDesc = indexOf(header, descNames)
        val iType = header.indexOfFirst { it.lowercase().trim().trim('"').trimEnd('.') in directionNames }
        // "Dr/Cr" starts with "dr", so it must not be mistaken for the debit column.
        val money = header.mapIndexed { i, h -> if (i == iType) "" else h }
        val iDebit = indexOf(money, debitNames)
        val iCredit = indexOf(money, creditNames)
        val iAmount = indexOf(header, amountNames)
        val iRef = indexOf(header, refNames)

        val out = ArrayList<StatementRow>()
        for (i in headerAt + 1 until lines.size) {
            val c = splitLine(lines[i])
            if (c.size <= iDate) continue
            val ts = date(c.getOrNull(iDate)) ?: continue

            val debit = paise(c.getOrNull(iDebit))
            val credit = paise(c.getOrNull(iCredit))
            val plain = paise(c.getOrNull(iAmount))
            val (amount, isDebit) = when {
                debit != null -> debit to true
                credit != null -> credit to false
                plain != null -> {
                    // One amount column: the sign, or a Dr/Cr marker, says which way it went.
                    val raw = c.getOrNull(iAmount).orEmpty()
                    val negative = raw.contains('-') || raw.contains('(') ||
                        Regex("(?i)\\bdr\\b").containsMatchIn(raw)
                    val way = c.getOrNull(iType).orEmpty().trim().lowercase()
                    plain to when {
                        way.startsWith("d") -> true
                        way.startsWith("c") -> false
                        else -> negative
                    }
                }
                else -> continue
            }

            val desc = c.getOrNull(iDesc)?.takeIf { it.isNotBlank() } ?: "Statement entry"
            // Statements pad the cheque-number column with zeros; that is not a reference. A UPI
            // number padded to sixteen digits is, once it is back to the twelve the bank's SMS gave.
            val refCell = c.getOrNull(iRef)?.trim()?.trim('"')
                ?.takeIf { it.length >= 4 && it != "-" && !it.all { ch -> ch == '0' } }
            val inText = Regex("""(?<!\d)(\d{12})(?!\d)""").find(desc)?.groupValues?.get(1)
            val ref = refCell?.trimStart('0')?.takeIf { it.length == 12 && it.all(Char::isDigit) } ?: inText ?: refCell

            out.add(StatementRow(ts, tidy(desc), amount, isDebit, ref, StatementPayees.of(desc)))
        }
        return out
    }

    private val channelWords = setOf(
        "upi", "neft", "imps", "rtgs", "pos", "atm", "ach", "mmt", "inf", "tpt", "cms", "ecs",
        "dr", "cr", "p2a", "p2m", "to transfer", "by transfer", "neft cr", "neft dr",
        "imps cr", "imps dr", "sent", "rcvd", "txn", "ref", "self", "chrg", "rev"
    )
    /** SBIN0001234 and friends: an IFSC code is never the payee. */
    private val ifscRx = Regex("""^[A-Z]{4}0[A-Z0-9]{6}$""")

    /**
     * "UPI-SWIGGY-swiggy@axisb-HDFC-123456789012" reads better as "SWIGGY", and
     * "TO TRANSFER-UPI/DR/412345678901/RAMESH/YESB" as "RAMESH". Statement narrations stack
     * the channel, the bank, the handle and the reference around the one name worth keeping,
     * so drop every part that is one of those and keep whichever is most like a name.
     */
    fun tidy(description: String): String {
        val parts = description.split('-', '/', '*').map { it.trim() }.filter { it.isNotEmpty() }
        val usable = parts.filter {
            it.lowercase() !in channelWords &&
                !it.all { ch -> ch.isDigit() } &&
                !it.contains('@') &&
                !ifscRx.matches(it.uppercase()) &&
                it.length in 3..40 &&
                it.any { ch -> ch.isLetter() }
        }
        val best = usable.maxByOrNull { part -> part.count { it.isLetter() } }
        return (best ?: description).take(40).trim()
    }
}
