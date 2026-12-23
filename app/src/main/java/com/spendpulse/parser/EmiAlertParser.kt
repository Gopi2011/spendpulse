package com.spendpulse.parser

import java.time.LocalDate

/** An EMI a bank or lender told the user about. [upcoming] means the money has not left yet. */
data class EmiAlert(val paise: Long, val lender: String, val account: String?, val due: LocalDate?, val upcoming: Boolean)

/** Reads EMI reminders and EMI debits out of bank SMS. Free of Android so it can be tested. */
object EmiAlertParser {
    private val emiRx = Regex("""(?i)\bemi\b|\bloan\b[^.]{0,40}\bins?tall?ment\b|\bins?tall?ment\b[^.]{0,40}\bloan\b""")
    /** Adverts, offers to convert a purchase, and failed debits are not a running EMI. */
    private val notRunningRx = Regex(
        """(?i)\b(convert|eligible|pre-?approved|offer|apply|avail now|starting|no[-\s]cost|bounced?|return(ed)?|dishono\w*|disburs\w*|foreclos\w*|closed|otp)\b"""
    )
    private val upcomingRx = Regex("""(?i)\b(is\s+due|due\s+(on|by|date)|falls?\s+due|will\s+be\s+(debited|deducted|presented|auto)|upcoming|reminder|keep\s+(sufficient|adequate|enough))""")
    private val debitedRx = Regex("""(?i)\b(has\s+been\s+|is\s+|was\s+)?(debited|deducted|paid|received|recovered)\b""")
    private val amountRx = Regex("""(?i)(?:INR|Rs\.?|₹)\s?([\d,]+(?:\.\d{1,2})?)""")
    private val loanRx = Regex("""(?i)\bloan\s*(?:a/c|account|acct|no\.?|number)?\s*(?:no\.?)?\s*[:\-]?\s*[A-Z]{0,6}[xX*]*(\d{3,})""")
    private val lenders = linkedMapOf(
        "BAJAJ" to "Bajaj Finserv", "HDBFS" to "HDB Finance", "TATACA" to "Tata Capital"
    )

    private fun lenderOf(sender: String?, text: String): String? {
        val code = sender?.uppercase()?.split('-')?.getOrNull(1).orEmpty()
        lenders.entries.firstOrNull { code.startsWith(it.key) || text.uppercase().contains(it.key) }?.let { return it.value }
        return TxnParser.bankOf(sender) ?: TxnParser.bankFromText(text)
    }

    fun parse(text: String, sender: String?): EmiAlert? {
        if (!emiRx.containsMatchIn(text) || notRunningRx.containsMatchIn(AlertWords.withoutFooter(text))) return null
        val upcoming = upcomingRx.containsMatchIn(text) && !AlertWords.settled(text)
        if (!upcoming && !debitedRx.containsMatchIn(text)) return null
        val amount = amountRx.find(text)?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull() ?: return null
        val paise = amount.multiply(100.toBigDecimal()).toLong()
        if (paise <= 0) return null
        val lender = lenderOf(sender, text) ?: return null
        val account = loanRx.find(text)?.groupValues?.get(1)?.takeLast(4)
        val due = AlertDates.first(text)
        return EmiAlert(paise, lender, account, due, upcoming)
    }
}
