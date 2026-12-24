package com.spendpulse.parser

import java.util.Calendar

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

    private val labelledTotalRx = Regex(
        """(?:grand\s*total|total\s*amount|net\s*payable|amount\s*payable|bill\s*amount|total|amount|balance\s*due)\s*[:.=]?\s*(?:rs\.?|inr|₹)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyAmountRx = Regex("""(?:rs\.?|inr|₹)\s*([0-9][0-9,]*\.[0-9]{2})""", RegexOption.IGNORE_CASE)
    private val dateRx = Regex("""\b([0-3]?[0-9])[-/.]([0-1]?[0-9])[-/.](20[0-9]{2}|[0-9]{2})\b""")

    fun parseBill(ocr: String): BillGuess {
        val num = { v: String -> v.replace(",", "").toDoubleOrNull() ?: 0.0 }
        // Prefer an amount sitting next to a "total" word; a grand total is the largest of those.
        val labelled = labelledTotalRx.findAll(ocr).map { num(it.groupValues[1]) }.filter { it > 0 }.toList()
        val amount = labelled.maxOrNull()
            ?: currencyAmountRx.findAll(ocr).map { num(it.groupValues[1]) }.filter { it > 0 }.maxOrNull()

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

        return BillGuess(amount?.let { Math.round(it * 100) }, shop, dm)
    }
}
