package com.spendpulse.parser

import com.spendpulse.data.Instrument

data class ParsedTxn(
    val amountPaise: Long,
    val isDebit: Boolean,
    val merchant: String,
    val account: String?,
    val utr: String?,
    val vpa: String? = null,
    val isPerson: Boolean = false,
    val bank: String? = null,
    val instrument: Instrument = Instrument.ACCOUNT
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
    private val vpaRx = Regex("""\b([A-Za-z0-9.\-_]{2,30}@[a-z]{2,12})\b""")
    /** A 10-digit Indian mobile number standing on its own, not part of a longer reference. */
    private val phoneRx = Regex("""(?<![0-9])([6-9][0-9]{9})(?![0-9])""")
    private val merchantRx = Regex("""(?:\bto\b|\bat\b|\btowards\b|\bfrom\b)\s+([A-Za-z0-9@._&' -]{2,30}?)(?=\s+(?:on|via|ref|upi|using|a/c|acct|\.|,)|[.,]|$)""", RegexOption.IGNORE_CASE)

    /** Sender IDs are the only place an SMS says which bank it came from. */
    private val banks = mapOf(
        "HDFCBK" to "HDFC Bank", "HDFCBN" to "HDFC Bank",
        "SBIINB" to "SBI", "SBIUPI" to "SBI", "SBICRD" to "SBI Card", "ATMSBI" to "SBI",
        "ICICIB" to "ICICI Bank", "ICICIT" to "ICICI Bank",
        "AXISBK" to "Axis Bank", "AXISBN" to "Axis Bank",
        "KOTAKB" to "Kotak", "PNBSMS" to "PNB", "CANBNK" to "Canara Bank",
        "UNIONB" to "Union Bank", "IDFCFB" to "IDFC First", "YESBNK" to "Yes Bank",
        "INDUSB" to "IndusInd", "FEDBNK" to "Federal Bank", "RBLBNK" to "RBL Bank",
        "AUBANK" to "AU Bank", "BOIIND" to "Bank of India", "CENTBK" to "Central Bank",
        "UCOBNK" to "UCO Bank", "IOBCHN" to "IOB", "MAHABK" to "Bank of Maharashtra",
        "KVBANK" to "KVB", "TMBANK" to "TMB", "CSBBNK" to "CSB", "DBSBNK" to "DBS",
        "HSBCIN" to "HSBC", "SCBANK" to "Standard Chartered", "CITIBK" to "Citi", "AMEXIN" to "Amex"
    )

    /** "VM-HDFCBK-S" -> "HDFC Bank". Unknown codes are tidied up rather than dropped. */
    fun bankOf(sender: String?): String? {
        val code = sender?.uppercase()?.split('-')?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        banks[code]?.let { return it }
        return banks.entries.firstOrNull { code.startsWith(it.key.take(4)) }?.value
            ?: code.removeSuffix("BNK").removeSuffix("BK").lowercase().replaceFirstChar { it.uppercase() }
    }

    private val creditRxCard = Regex("""credit\s*card|\bcc\b""", RegexOption.IGNORE_CASE)
    private val debitRxCard = Regex("""debit\s*card""", RegexOption.IGNORE_CASE)
    private val anyCardRx = Regex("""\bcard\b""", RegexOption.IGNORE_CASE)

    fun instrumentOf(text: String) = when {
        creditRxCard.containsMatchIn(text) -> Instrument.CREDIT_CARD
        debitRxCard.containsMatchIn(text) -> Instrument.DEBIT_CARD
        anyCardRx.containsMatchIn(text) -> Instrument.DEBIT_CARD
        else -> Instrument.ACCOUNT
    }

    fun isBankSender(sender: String?) = sender != null && senderRx.matches(sender)

    fun parse(text: String, sender: String? = null): ParsedTxn? {
        if (text.contains("OTP", ignoreCase = true)) return null
        val amount = amountRx.find(text)?.groupValues?.get(1)?.replace(",", "") ?: return null
        val paise = (amount.toBigDecimalOrNull()?.multiply(100.toBigDecimal())?.toLong()) ?: return null
        if (paise <= 0) return null

        val isCredit = creditRx.containsMatchIn(text)
        val isDebit = debitRx.containsMatchIn(text)
        if (!isCredit && !isDebit) return null

        val merchant = merchantRx.find(text)?.groupValues?.get(1)?.trim() ?: "Unknown"
        val vpa = vpaRx.find(text)?.groupValues?.get(1)
        val local = vpa?.substringBefore('@')

        // Treat it as a person when the handle is a phone number, when the payee itself is one,
        // or when there is a UPI handle and no known shop name behind it.
        val person = when {
            local != null && phoneRx.matches(local) -> true
            phoneRx.containsMatchIn(merchant) -> true
            vpa != null && Categorizer.categorize(merchant) == "Other" -> true
            else -> false
        }

        return ParsedTxn(
            amountPaise = paise,
            isDebit = isDebit && !isCredit || (isDebit && isCredit && debitRx.find(text)!!.range.first < creditRx.find(text)!!.range.first),
            merchant = merchant,
            account = accountRx.find(text)?.groupValues?.get(1),
            utr = utrRx.find(text)?.groupValues?.get(1),
            vpa = vpa,
            isPerson = person,
            bank = bankOf(sender),
            instrument = instrumentOf(text)
        )
    }
}
