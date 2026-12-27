package com.spendpulse.parser

import java.time.LocalDate

/** A credit card bill that was paid. [bank] is the card's, never the account it was paid from. */
data class CardBill(val paise: Long, val date: LocalDate, val bank: String, val last4: String?)

/** Reads paid credit card bills out of bank SMS. Free of Android so it can be tested. */
object CardBillParser {
    private val last4Rx = Regex(
        """credit\s*card[^\n]{0,22}?(?:[xX*]+|ending\s+(?:(?:in|with)\s+)?)(\d{4})\b""", RegexOption.IGNORE_CASE
    )
    /** "towards ICICI Bank Credit Card": whose card it is, when another bank says the money left. */
    private val ownerRx = Regex("""([A-Za-z ]{2,30})\bcredit\s*card""", RegexOption.IGNORE_CASE)

    fun parse(text: String, sender: String?, received: LocalDate): CardBill? {
        val p = TxnParser.parse(text, sender)?.takeIf { it.cardBill } ?: return null
        // The card's own bank confirms it received the money; any other bank must name the card.
        val bank = (if (p.isDebit) ownerRx.find(text)?.groupValues?.get(1)?.let(TxnParser::bankFromText) else p.bank) ?: return null
        return CardBill(p.amountPaise, received, bank, last4Rx.find(text)?.groupValues?.get(1))
    }
}
