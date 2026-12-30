package com.spendpulse.parser

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** A cash spend worked out from a spoken phrase. */
data class QuickAdd(val amountPaise: Long, val merchant: String, val category: String)

/**
 * Who a scanned UPI QR pays, and how much if the QR fixed an amount.
 * [rawParams] is the QR's own query string, still percent-encoded and in its original order, so the
 * payment link handed to the UPI app can carry every field (mc, tr, tid, url, sign...) untouched.
 */
data class UpiTarget(
    val vpa: String,
    val name: String?,
    val amountPaise: Long?,
    val rawParams: List<Pair<String, String>> = emptyList()
)

/** What a photographed bill seems to say. Any field may be null when it could not be read. */
data class BillGuess(val amountPaise: Long?, val merchant: String?, val dateMillis: Long?)

/** One run of text on a bill photo: the middle of its left end, the middle of its right end, its height. */
data class BillPiece(
    val text: String, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val height: Float
)

/**
 * Turns spoken words, a UPI QR and a bill photo's text into a payment, with no typing.
 * Everything here is plain string work so it can be unit-tested without a device.
 */
object QuickAddParser {

    // ─────────────── voice: "120 auto", "auto-ku 120", "spent 250 at dmart" ───────────────

    private val fillers = setOf(
        "spent", "spend", "paid", "pay", "for", "at", "to", "rs", "rupees", "rupee", "inr",
        "ka", "ku", "na", "no", "of", "the", "a", "an", "on", "gave", "give", "cash", "bill"
    )
    private val voiceAmountRx = Regex("""(?:rs\.?|inr|₹)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)

    fun parseVoice(raw: String): QuickAdd? {
        // "-ku"/"-ka" are Tamil/Hindi "to"; glue like "auto-ku" should not swallow the word.
        val text = raw.lowercase().replace(Regex("[-\u2013]?\\b(ku|ka)\\b"), " ")
        val m = voiceAmountRx.find(text) ?: return null
        val amount = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0) return null
        val rest = (text.substring(0, m.range.first) + " " + text.substring(m.range.last + 1))
        val words = Regex("[a-z]+").findAll(rest).map { it.value }.filter { it !in fillers }.toList()
        val merchant = if (words.isEmpty()) "Cash"
            else words.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return QuickAdd(Math.round(amount * 100), merchant, Categorizer.categorize(merchant))
    }

    // ─────────────── UPI QR: upi://pay?pa=...&pn=...&am=... ───────────────

    fun parseUpiQr(payload: String): UpiTarget? {
        val s = payload.trim()
        val q = when {
            s.contains('?') -> s.substringAfter('?')
            s.contains("pa=", true) -> s
            else -> return null
        }
        val params = q.split('&').mapNotNull {
            val i = it.indexOf('='); if (i < 0) null else it.substring(0, i).lowercase() to urlDecode(it.substring(i + 1))
        }.toMap()
        val rawParams = q.split('&').mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i).trim() to it.substring(i + 1)
        }
        val pa = params["pa"]?.trim() ?: return null
        if (!pa.contains('@') || pa.length < 3) return null
        val am = params["am"]?.toDoubleOrNull()?.takeIf { it > 0 }
        val pn = params["pn"]?.trim()?.takeIf { it.isNotEmpty() }
        return UpiTarget(pa, pn, am?.let { Math.round(it * 100) }, rawParams)
    }

    /**
     * The `upi://pay` link to hand to a UPI app. Starts from the QR's own fields exactly as scanned
     * (UPI apps check merchant/signature fields, and a hand-rebuilt link that drops or re-encodes
     * them is rejected as "receiver's UPI ID unavailable"). Only fills in what the QR lacked:
     * the amount the user typed, INR, and the note. A signed QR is never changed.
     */
    fun buildUpiLink(target: UpiTarget, amountPaise: Long, note: String): String {
        val parts = target.rawParams.toMutableList()
        fun has(key: String) = parts.any { it.first.equals(key, ignoreCase = true) }
        val signed = has("sign")
        if (!has("pa")) parts.add(0, "pa" to encodeUpi(target.vpa))
        if (!has("pn") && !target.name.isNullOrBlank()) parts.add("pn" to encodeUpi(target.name))
        if (!has("am")) parts.add("am" to String.format(java.util.Locale.US, "%.2f", amountPaise / 100.0))
        if (!has("cu")) parts.add("cu" to "INR")
        if (!signed && !has("tn") && note.isNotBlank()) parts.add("tn" to encodeUpi(note.take(40)))
        return "upi://pay?" + parts.joinToString("&") { "${it.first}=${it.second}" }
    }

    /** Percent-encodes like a URL component but keeps '@' readable, as UPI IDs are written. */
    private fun encodeUpi(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%40", "@")

    private fun urlDecode(s: String): String =
        try { java.net.URLDecoder.decode(s, "UTF-8") } catch (_: Throwable) { s }

    // ─────────────── bill photo: OCR text → total, shop, date ───────────────

    /**
     * Puts the pieces of a bill photo back into printed rows. The text reader returns a bill column
     * by column, so "Grand Total" and its amount arrive far apart; a bill held at a slant is
     * straightened first.
     */
    fun billRows(pieces: List<BillPiece>): String {
        if (pieces.isEmpty()) return ""
        // The longest pieces show the slant best.
        val slants = pieces.sortedByDescending { it.text.length }.take((pieces.size + 1) / 2)
            .map { atan2(it.y2 - it.y1, it.x2 - it.x1) }.sorted()
        val slant = slants[slants.size / 2]
        class Placed(val text: String, val along: Float, val down: Float, val height: Float)
        val placed = pieces.map {
            val x = (it.x1 + it.x2) / 2; val y = (it.y1 + it.y2) / 2
            Placed(it.text, x * cos(slant) + y * sin(slant), y * cos(slant) - x * sin(slant), it.height)
        }.sortedBy { it.down }
        val rows = mutableListOf<MutableList<Placed>>()
        for (p in placed) {
            val row = rows.lastOrNull()
            val same = row != null &&
                abs(p.down - row.map { it.down }.average()) < .5 * min(p.height.toDouble(), row.map { it.height }.average())
            if (same) row!!.add(p) else rows.add(mutableListOf(p))
        }
        return rows.joinToString("\n") { row -> row.sortedBy { it.along }.joinToString(" ") { it.text } }
    }

    // A "total" word, then only signs, a bracketed note or one stray letter (a badly read \u20b9), then
    // the numbers beside it. "Total Qty: 8" is a count, so it never matches.
    private const val NUM = """[0-9]+(?:[.,][0-9]+)*(?![0-9.,]*\s?%)"""
    private val labelledTotalRx = Regex(
        """(?:total\s*amount|net\s*payable|amount\s*payable|bill\s*amount|total|amount|balance\s*due)""" +
            """\s*(?:\([^)\n]*\))?[^0-9A-Za-z]*(?:rs\.?|inr|[a-z](?![a-z]))?[^0-9A-Za-z]*($NUM(?:[ \t]+$NUM)*)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyAmountRx = Regex("""(?:rs\.?|inr|₹)\s*([0-9][0-9,]*[.,][0-9]{2})(?![0-9])""", RegexOption.IGNORE_CASE)
    private val decimalAmountRx = Regex("""(?<![0-9.,])[0-9][0-9,]*[.,][0-9]{2}(?![0-9.,]|\s?%)""")
    private val numRx = Regex(NUM)
    private val dateRx = Regex("""\b([0-3]?[0-9])[-/.]([0-1]?[0-9])[-/.](20[0-9]{2}|[0-9]{2})\b""")

    fun parseBill(ocr: String): BillGuess {
        // Prefer an amount sitting next to a "total" word; a grand total is the largest of those.
        val labelled = labelledTotalRx.findAll(ocr)
            .mapNotNull { m -> numRx.findAll(m.groupValues[1]).map { billPaise(it.value) }.maxOrNull() }
            .filter { it in 1 until MAX_BILL_PAISE }.toList()
        val amount = labelled.maxOrNull()?.let { withoutRupeeDigit(it, labelled, ocr) }
            ?: currencyAmountRx.findAll(ocr).map { billPaise(it.groupValues[1]) }
                .filter { it in 1 until MAX_BILL_PAISE }.maxOrNull()

        val shop = ocr.lineSequence().map { it.trim() }.firstOrNull {
            it.length in 3..40 && it.any(Char::isLetter) &&
                !it.contains("invoice", true) && !it.contains("gst", true) &&
                !it.contains("receipt", true) && !it.contains("tax", true) &&
                !Regex("[0-9]{4,}").containsMatchIn(it)
        }?.replace(Regex("\\s{2,}"), " ")

        val dm = dateRx.find(ocr)?.let { mt ->
            val d = mt.groupValues[1].toInt()
            val mo = mt.groupValues[2].toInt()
            var y = mt.groupValues[3].toInt(); if (y < 100) y += 2000
            if (mo in 1..12 && d in 1..31) {
                try {
                    Calendar.getInstance().apply {
                        clear(); set(y, mo - 1, d, 12, 0)
                    }.timeInMillis
                } catch (_: Throwable) { null }
            } else null
        }

        return BillGuess(amount, shop, dm)
    }

    /** One crore. Anything longer is a phone or licence number. */
    private const val MAX_BILL_PAISE = 1_00_00_000_00L

    /** "1,412.00", "1412,00" (a dot read as a comma) and "1412" are all 1412 rupees. */
    private fun billPaise(raw: String): Long {
        val cut = raw.indexOfLast { it == '.' || it == ',' }
        val decimals = if (cut >= 0 && raw.length - cut - 1 in 1..2) raw.substring(cut + 1) else ""
        val rupees = (if (decimals.isEmpty()) raw else raw.substring(0, cut)).filter(Char::isDigit)
        if (rupees.length > 9) return 0
        return (rupees.toLongOrNull() ?: 0L) * 100 + (decimals.padEnd(2, '0').toLongOrNull() ?: 0L)
    }

    /**
     * The rupee sign is often read as a digit, turning \u20b91412 into 21412. The first digit is dropped
     * only when what is left sits just above the bill's next largest amount, as a total with tax does.
     */
    private fun withoutRupeeDigit(top: Long, labelled: List<Long>, ocr: String): Long {
        val rupees = (top / 100).toString()
        if (rupees.length < 3 || rupees[1] == '0') return top
        val rest = rupees.drop(1).toLong() * 100 + top % 100
        val total = labelled.filter { it < top }.maxOrNull()
        val other = decimalAmountRx.findAll(ocr).map { billPaise(it.value) }.filter { it < top }.maxOrNull()
        val fits = (total != null && rest >= total && rest <= total * 14 / 10) ||
            (other != null && rest > other && rest <= other * 14 / 10)
        return if (fits) rest else top
    }
}
