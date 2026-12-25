package com.spendpulse.parser

/** A balance, or a credit card's remaining limit, as a bank SMS states it. */
data class Balance(val paise: Long, val isLimit: Boolean, val account: String)

object BalanceParser {
    private val rx = Regex(
        """\b((?:(?:avl|avbl|available|avail|clr|clear|total|net|closing|updated|current|a/c|credit|cr|card)\.?\s*)*)""" +
            """(bal(?:ance)?|limit|lmt)\b\.?""" +
            // "in your a/c XX1234" sits between the word and the figure in some alerts
            """(?:\s*(?:in|for|of|on)\s+(?:your\s+)?(?:a/c|acct?|account|card)\.?\s*(?:no\.?\s*)?[xX*•.]*\d+)?""" +
            """(?:\s*as\s+on\s+[\dA-Za-z\-/]{5,11})?""" +
            """\s*(?:is|of)?\s*[:\-=]?\s*""" +
            """(?:(?:INR|Rs\.?|₹)\s?(-?[\d,]+(?:\.\d{1,2})?)|(-?[\d,]+\.\d{2}))""",
        RegexOption.IGNORE_CASE
    )
    private val available = Regex("""av(?:l|bl|ail)""", RegexOption.IGNORE_CASE)
    /** Words just before "balance" that make it something other than what is in the account. */
    private val notTheBalance = Regex("""\b(?:min|minimum|average|avg|maintain|maintaining|outstanding|due|wallet|reward|points?)\b[^.]{0,12}$""", RegexOption.IGNORE_CASE)
    private val otp = Regex("""\b(?:OTP|one[\s-]?time\s+password)\b[^.]*?\b\d{4,8}\b""", RegexOption.IGNORE_CASE)

    fun parse(body: String): Balance? {
        if (otp.containsMatchIn(body) && !body.contains("debited", true)) return null
        val account = TxnParser.accountOf(body) ?: return null
        for (m in rx.findAll(body)) {
            val words = m.groupValues[1]
            val isLimit = !m.groupValues[2].startsWith("bal", ignoreCase = true)
            // A total or sanctioned limit is not what is left to spend.
            if (isLimit && !available.containsMatchIn(words)) continue
            if (notTheBalance.containsMatchIn(body.substring(0, m.range.first))) continue
            val figure = m.groupValues[3].ifEmpty { m.groupValues[4] }.replace(",", "")
            val paise = figure.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: continue
            return Balance(paise, isLimit, account)
        }
        return null
    }
}
