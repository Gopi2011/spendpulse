package com.spendpulse.parser

data class ParsedTxn(
    val amountPaise: Long,
    val isDebit: Boolean,
    val merchant: String,
    val account: String?,
    val utr: String?
)

object TxnParser {
    /** Bank sender IDs look like VM-HDFCBK, AD-SBIUPI, JD-ICICIB-S. */
    private val senderRx = Regex("^[A-Z]{2}-[A-Z0-9]{3,8}(-[A-Z])?$")
    val appPackages = setOf(
        "com.google.android.apps.nbu.paisa.user", // GPay
        "com.phonepe.app",
        "net.one97.paytm",
        "com.dreamplug.androidapp"                // CRED
    )

    private val amountRx = Regex("""(?:INR|Rs\.?|₹)\s?([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val debitRx = Regex("""\b(debited|spent|paid|sent|withdrawn|purchase)\b""", RegexOption.IGNORE_CASE)
    private val creditRx = Regex("""\b(credited|received|deposited|refund)\b""", RegexOption.IGNORE_CASE)
    private val accountRx = Regex("""(?:a/c|acct?|account|card)\s*(?:no\.?)?\s*[xX*]*(\d{4})""", RegexOption.IGNORE_CASE)
    private val utrRx = Regex("""(?:upi\s*ref(?:erence)?(?:\s*no)?|ref(?:erence)?\s*(?:no)?|utr)[:\s.]*(\d{9,14})""", RegexOption.IGNORE_CASE)
    private val merchantRx = Regex("""(?:\bto\b|\bat\b|\btowards\b|\bfrom\b)\s+([A-Za-z0-9@._&' -]{2,30}?)(?=\s+(?:on|via|ref|upi|using|a/c|acct|\.|,)|[.,]|$)""", RegexOption.IGNORE_CASE)

    fun isBankSender(sender: String?) = sender != null && senderRx.matches(sender)

    fun parse(text: String): ParsedTxn? {
        if (text.contains("OTP", ignoreCase = true)) return null
        val amount = amountRx.find(text)?.groupValues?.get(1)?.replace(",", "") ?: return null
        val paise = (amount.toBigDecimalOrNull()?.multiply(100.toBigDecimal())?.toLong()) ?: return null
        if (paise <= 0) return null

        val isCredit = creditRx.containsMatchIn(text)
        val isDebit = debitRx.containsMatchIn(text)
        if (!isCredit && !isDebit) return null

        return ParsedTxn(
            amountPaise = paise,
            isDebit = isDebit && !isCredit || (isDebit && isCredit && debitRx.find(text)!!.range.first < creditRx.find(text)!!.range.first),
            merchant = merchantRx.find(text)?.groupValues?.get(1)?.trim() ?: "Unknown",
            account = accountRx.find(text)?.groupValues?.get(1),
            utr = utrRx.find(text)?.groupValues?.get(1)
        )
    }
}
