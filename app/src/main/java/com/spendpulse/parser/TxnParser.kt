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
    val instrument: Instrument = Instrument.ACCOUNT,
    /** The wording says it is a transfer between the user's own accounts. */
    val selfTransfer: Boolean = false,
    /** The wording reads like a loan instalment or an auto-debit, not an ordinary purchase. */
    val emiLike: Boolean = false,
    /** Paying off a credit card, or the card company saying it received that money. */
    val cardBill: Boolean = false,
    /** Money in that the bank words as salary. */
    val salary: Boolean = false
)

object TxnParser {
    /** Bank sender IDs look like VM-HDFCBK, AD-SBIUPI, JD-ICICIB-S. */
    private val senderRx = Regex("^[A-Z]{2}-[A-Z0-9]{3,8}(-[A-Z])?$")
    val appPackages = setOf(
        "com.google.android.apps.nbu.paisa.user", // GPay
        "com.phonepe.app",
        "net.one97.paytm",
        "com.dreamplug.androidapp",               // CRED
        "in.org.npci.upiapp",                     // BHIM
        "in.amazon.mShop.android.shopping",       // Amazon Pay
        "com.naviapp",                            // Navi
        "money.super.payments"                    // super.money
    )
    const val AMAZON = "in.amazon.mShop.android.shopping"
    private val amazonPayRx = Regex("""\bamazon\s*pay\b|\bupi\b""", RegexOption.IGNORE_CASE)

    /** The shopping app also posts order and offer alerts; only its payment alerts are read. */
    fun readsNotification(pkg: String, text: String) =
        pkg in appPackages && (pkg != AMAZON || amazonPayRx.containsMatchIn(text))

    private val amountRx = Regex("""(?:INR|Rs\.?|₹)\s?([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    /**
     * SBI and a few others leave the currency off entirely: "A/C X7390 debited by 450.0 on
     * date 19Dec26". Without this the whole alert was dropped, so every SBI UPI payment went
     * missing rather than merely losing its merchant name. Anchored to the verb so it cannot
     * pick up an account number, a date or a reference.
     */
    private val bareAmountRx = Regex(
        """\b(?:debited|credited|spent|paid|sent|withdrawn|received|deposited)\s+(?:by|for|with|of)?\s*([\d,]+(?:\.\d{1,2})?)\b""",
        RegexOption.IGNORE_CASE
    )
    /** "transferred" counts: "Rs.5000 transferred to your own a/c" was dropped for having no direction. */
    private val debitRx = Regex("""\b(debited|spent|paid|sent|withdrawn|purchase|transferred|trf|dr)\b""", RegexOption.IGNORE_CASE)
    /** "Dr." and "Cr." are how Bank of Baroda and others say it; without them the alert was dropped. */
    private val creditRx = Regex("""\b(credited|received|deposited|refund|cr)\b""", RegexOption.IGNORE_CASE)
    /**
     * The account a payment came from, as its last four digits. Two things were wrong before:
     * "A/C XX964821" gave 9648, the first four after the mask rather than the last four, and
     * a GPay-style "HDFC Bank ••4821" was not read at all. Either one put the same account on
     * two cards. Now every digit in the masked run is taken and the last four kept.
     */
    private val accountRx = Regex(
        """\b(?:a/c|acct?|account|card|ac)\b\.?\s*(?:no\.?|number|ending(?:\s+(?:in|with))?)?\s*[:\-]?\s*[xX*•·.]*\s?(\d{3,})""",
        RegexOption.IGNORE_CASE
    )
    /** "••4821" or "**4821" with no "a/c" in front of it, as UPI apps write it. */
    private val maskedRx = Regex("""[•·*xX]{2,}\s?(\d{4})\b""")

    fun accountOf(text: String): String? =
        (accountRx.find(text) ?: maskedRx.find(text))?.groupValues?.get(1)?.takeLast(4)
    private val utrRx = Regex("""(?:upi\s*ref(?:erence)?(?:\s*no)?|ref(?:erence)?\s*(?:no)?|utr|upi)[:\s.]*(\d{9,14})""", RegexOption.IGNORE_CASE)
    /** A long run of hex before the @ is an auto-pay mandate number, not a payee. */
    private val vpaRx = Regex("""\b(?![0-9a-fx]{28,}@)([A-Za-z0-9.\-_]{2,64}@[a-z]{2,12})\b(?!\.(?:com|in|net|org|co)\b)""")
    /** A 10-digit Indian mobile number standing on its own, not part of a longer reference. */
    private val phoneRx = Regex("""(?<![0-9])([6-9][0-9]{9})(?![0-9])""")
    /** A dot ends a name unless it follows an initial or a title: "M. K. STORES", "Mr. John". */
    private const val NAME_DOT = """(?<!\b[A-Za-z])(?<!\bM[rs])(?<!\bMrs)\."""
    /** Any script, since UPI apps show shop names in Tamil or Hindi too. */
    private val merchantRx = Regex(
        """\b(to|at|towards|from|by)(?:\s*:\s*|\s+)([\p{L}\p{M}0-9@._&'\u2019*+# -]{2,45}?)""" +
            """(?=\s+(?:on|via|ref(?:no)?|rrn|upi|using|thru|through|a/c|acct|has\s+been|is\s+(?:credited|debited)|""" +
            """for\s+(?:rs|inr|\u20B9|emi|auto\s?pay)|from\s+upi|in\s+your|value\s+\d)\b|\s*\(|\s*/\s*upi\b|\s*\n|\s*""" + NAME_DOT + """|\s*[,;]|\s*$)""",
        RegexOption.IGNORE_CASE
    )

    /** A phrase naming an account rather than a payee: "from your Indian Bank a/c XX3344". */
    private val notAPayeeRx = Regex("""\b(a/c|acct|account|bank|card|wallet|upi|ref|utr|balance|avl|your|my)\b""", RegexOption.IGNORE_CASE)

    /** Last resort: Indian alerts often shout the merchant. Everything here is never a merchant. */
    private val capsRx = Regex("""\b[A-Z][A-Z0-9&.'-]*(?: +[A-Z][A-Z0-9&.'-]*)*\b""")
    private val capsStop = setOf(
        "INR", "RS", "UPI", "REF", "UTR", "OTP", "NEFT", "IMPS", "RTGS", "ATM", "POS", "NOT",
        "YOU", "CALL", "SMS", "BANK", "ACCT", "AVL", "BAL", "CR", "DR", "TXN", "INFO", "DEAR",
        "DEBITED", "CREDITED", "AMOUNT", "ACCOUNT", "TOTAL", "AVAIL", "BALANCE", "CUSTOMER",
        "BLOCK", "BLOCKUPI", "DISPUTE", "FRAUD", "REPORT", "HELP", "YOUR", "FROM", "THE", "USER",
        "TRANSACTION", "PAYMENT", "SPENT", "SENT", "PAID", "TRF", "REFNO", "CARD", "DEBIT", "CREDIT",
        "P2M", "P2A", "MMT", "VPA", "LTD", "PVT", "CUST", "ID", "IF", "AND", "FOR", "ON", "AT", "TO",
        "IST", "RRN", "ACH", "ACHCR", "ACHDR", "NACH", "ECS", "INF", "NFS", "NFSCASH", "CASH", "WDL", "LMT", "CLR",
        "USD", "EUR", "GBP", "IFSC", "XUTR", "ALERT", "UPDATE", "CC", "AC", "NO", "IS", "BY", "OF", "IN", "VIA",
        "HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "PNB", "IOB", "CUB", "TMB", "KVB", "CSB", "BOI", "BOB", "UCO", "IDBI",
        "UTIB", "INDB", "HSBC", "BOBCARD", "JK", "UMRN"
    )

    /** Shouted to get attention, never the name of who is paid: "URGENT: Rs 1,100 is due". */
    private val shouts = setOf(
        "URGENT", "IMPORTANT", "ATTENTION", "WARNING", "REMINDER", "IMMEDIATE", "IMMEDIATELY", "KINDLY", "PLEASE",
        "OVERDUE", "DUE", "PENDING", "FAILED", "DECLINED", "UNSUCCESSFUL"
    )

    fun isShout(name: String) = name in shouts

    /**
     * Where an alert stops describing the payment and starts the help text: "Not you? Call
     * 1800... to block", "for dispute", "Avl Bal". The merchant is never in there, but its
     * words look like one: "to block" was outranking "at SWIGGY", "debited by Rs" gave "Rs",
     * "Report to us" gave "us if not done by you". The merchant is looked for before this point.
     */
    private val helpTailRx = Regex(
        """(?:\bnot\s+you|\bnot\s+done\s+by\s+you|\bif\s+not\b|\bnot\s+u\b|\bto\s+block\b|\bsms\s+block|""" +
            """\bcall\s*(?:us|\+?\d)|\b(?:for|to|raise\s+a?)\s*dispute|\breport\s+(?:to|fraud)|\bavl\.?\s*bal|""" +
            """\bavail(?:able)?\.?\s*bal|\btotal\s+avail|\bclr\s*bal|\bt&c)""",
        RegexOption.IGNORE_CASE
    )

    /** Words that sit where a payee would but never are one. */
    private val notAName = setOf(
        "rs", "inr", "rupees", "block", "unblock", "dispute", "report", "call", "sms", "customer",
        "care", "fraud", "help", "us", "you", "the", "upi", "neft", "imps", "details", "more",
        "cancel", "reversal", "date", "time", "beneficiary", "merchant", "payee", "account"
    )

    /** "towards UPI/412345678901/SWIGGY": the name is the last part with letters in it. */
    private val upiPathRx = Regex("""\b(?:UPI|IMPS|NEFT|POS)(?:/[A-Za-z0-9 &.'@-]+){1,6}""", RegexOption.IGNORE_CASE)
    private val pathSkip = setOf("upi", "p2m", "p2a", "dr", "cr", "imps", "neft", "pos", "mmt", "ref")

    /** "SWIGGY. Final balance is ...", "Amazon Pa Value 16-NOV", "u on 03-OCT": the path has already ended. */
    private val pathTailRx = Regex("""(?:\.\s|\s+(?:value|on)\s+\d).*$""", RegexOption.IGNORE_CASE)

    private fun nameFromUpiPath(text: String): String? {
        val path = upiPathRx.find(text)?.value ?: return null
        val parts = path.split('/').drop(1).map { it.replace(pathTailRx, "").trim().trimEnd('.', ',', ';', ':') }
        fun isName(part: String) =
            part.length >= 2 && part.lowercase() !in pathSkip && part.any { it.isLetter() } && !part.contains('@')
        // The name follows the reference number; what comes after the name is a remark or a bank code.
        val ref = parts.indexOfFirst { p -> p.count { it.isDigit() } >= 9 }
        return parts.drop(ref + 1).firstOrNull { p -> ref >= 0 && isName(p) && p.none { it.isDigit() } }
            ?: parts.lastOrNull { isName(it) && it.count { c -> c.isDigit() } < 6 }
    }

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
        "HSBCIN" to "HSBC", "SCBANK" to "Standard Chartered", "CITIBK" to "Citi", "AMEXIN" to "Amex",
        "INDBNK" to "Indian Bank", "ALLBNK" to "Indian Bank",
        "BOBTXN" to "Bank of Baroda", "BOBSMS" to "Bank of Baroda", "BOBIBN" to "Bank of Baroda",
        "IDBIBK" to "IDBI Bank", "KARBNK" to "Karnataka Bank", "SIBSMS" to "South Indian Bank",
        "BDNBNK" to "Bandhan Bank", "JKBANK" to "J&K Bank", "PSBANK" to "Punjab & Sind Bank"
    )

    /** "VM-HDFCBK-S" -> "HDFC Bank". Unknown codes are tidied up rather than dropped. */
    /** Names a UPI app writes in its notification. Longest first, so "Indian Bank" is not read as "Indian". */
    private val bankNames = listOf(
        "Indian Overseas Bank" to "IOB", "Punjab National Bank" to "PNB", "Bank of Baroda" to "Bank of Baroda",
        "Bank of India" to "Bank of India", "Union Bank" to "Union Bank", "Canara Bank" to "Canara Bank",
        "Indian Bank" to "Indian Bank", "HDFC Bank" to "HDFC Bank", "ICICI Bank" to "ICICI Bank",
        "Axis Bank" to "Axis Bank", "Kotak" to "Kotak", "IDFC First" to "IDFC First", "IndusInd" to "IndusInd",
        "Yes Bank" to "Yes Bank", "Federal Bank" to "Federal Bank", "IDBI" to "IDBI Bank",
        "State Bank of India" to "SBI", "SBI" to "SBI", "HDFC" to "HDFC Bank", "ICICI" to "ICICI Bank",
        "Axis" to "Axis Bank", "Paytm Payments Bank" to "Paytm Bank", "Airtel Payments Bank" to "Airtel Bank"
    ).sortedByDescending { it.first.length }

    /**
     * A notification from GPay or PhonePe has no bank sender ID, so the bank has to come from
     * the text. Without this every UPI-app payment had no bank and sat on a card of its own.
     */
    fun bankFromText(text: String): String? = bankNames.firstOrNull { (name, _) ->
        Regex("\\b" + Regex.escape(name) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }?.second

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

    /** Some OEMs hand the sender ID back in lower case, so compare in upper. */
    fun isBankSender(sender: String?) = sender != null && senderRx.matches(sender.uppercase())

    /**
     * Moving your own money between your own accounts is not spending. Banks say so in the
     * alert often enough to catch most of it on wording alone; the rest is caught by pairing
     * a debit with a matching credit (see TxnRepository).
     */
    private val selfTransferRx = Regex(
        """\b(self\s*(?:transfer|trf|txn|a/?c)|to\s+self|imps[-\s]self|own\s+(?:a/?c|acc(?:ount)?)|your\s+own\s+(?:a/?c|acc(?:ount)?)|to\s+own\b|between\s+your\s+accounts|fund\s*transfer\s+to\s+self|transfer\s+to\s+your\s+(?:a/?c|account))\b""",
        RegexOption.IGNORE_CASE
    )

    /** "RAVI KUMAR-9876543210@su": the name, then the handle. Read whole, the handle came out as "KUMAR-9876543210@su". */
    private const val namedHandle = """\b(?:from|to)\s+((?-i:[A-Z])[A-Za-z .&']{1,40}?)\s*-\s*([A-Za-z0-9._]{2,64}@[a-z]{2,12})\b"""
    private val namedHandleRx = Regex(namedHandle, RegexOption.IGNORE_CASE)

    /** Alerts that put the name where the general rules cannot see it. */
    private val namedRx = listOf(
        // IOB: "debited for payee District M for Rs. 347.20".
        """\bfor\s+payee\s+([^\n]{2,60}?)\s+for\s+(?:Rs|INR|\u20B9)""",
        // IOB: "credited by Rs.906.00 on 2026-08-28, from RAVI KUMAR-9876543210@su(UPI Ref no".
        namedHandle,
        """linked to mobile [0-9Xx*]+\s*[-\u2013]\s*([A-Za-z][A-Za-z .]{2,40}?)\s*(?:\(|$NAME_DOT)""",
        // ICICI, IDBI, IDFC: "debited for Rs 180 on 10-Nov-26; [Bal Rs 500] HOTEL SARADHAS credited".
        """;\s*(?:Bal\s+(?:Rs\.?|INR)\s*[\d,.]+\s+)?([A-Za-z0-9][A-Za-z0-9 .&'()*_/-]{1,40}?)\s+credited\b""",
        // ICICI card: "spent using ICICI Bank Card XX5678 on 06-Sep-26 on Swiggy. Avl Limit".
        """\bspent\b[^\n]*?\bon\s+\d{1,2}[-/][A-Za-z0-9]{2,3}[-/]\d{2,4}\s+on\s+([A-Za-z0-9][^\n]{1,40}?)\s*(?:$NAME_DOT|\bavl\b|$)""",
        // Axis card: the shop has a line of its own under the date and time.
        """\d{1,2}:\d{2}(?::\d{2})?(?:\s*IST)?\s*\n\s*(?!avl|not\b|sms\b|upi/)([A-Za-z0-9][^\n/]{1,40}?)\s*\n""",
        // Axis debit card: "debited from A/c no. XX312225 on BURGRILL 04-12-2025".
        """\bdebited\s+from\s+a/c[^\n]*?\son\s+([A-Za-z][^\n]{1,40}?)\s+\d{1,2}-\d{1,2}-\d{4}""",
        // Yes Bank: "Card X3349 @UPI_C N S FUEL PORT 24-08-2025".
        """@UPI_([A-Za-z0-9][^\n]{1,40}?)\s+\d{1,2}-\d{1,2}-\d{4}""",
        // HSBC: "as NEFT from CHAS A/c ***6983 of John Doe".
        """\bfrom\s+\S+\s+a/c\s+[*xX\d]+\s+of\s+([A-Za-z][A-Za-z .&']{1,40}?)\s*(?:$NAME_DOT|\bon\b|$)"""
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** "Info: Amazon.", "InfoACH*LICHousin.", "Info INF*000169831922*RAVI SAL.": the name is the last part of it. */
    private val infoRx = Regex("""\bI(?:nfo|NFO)\s*[:\-]?\s*(?=[A-Z])(?!Call|Visit)([^\n]{2,70}?)(?:\.(?=\s|[A-Z]|$)|$)""")

    private fun nameFromInfo(text: String): String? =
        infoRx.find(text)?.groupValues?.get(1)?.split('*', '/', '-')?.map { it.trim() }?.lastOrNull { part ->
            part.length >= 3 && part.uppercase() !in capsStop && part.count { it.isLetter() } > part.count { it.isDigit() } &&
                !accountWordRx.containsMatchIn(part)
        }

    private val currencyRx = Regex("""^(?:rs|inr|rupees|\u20B9)\.?\s*(?:\d|$)""", RegexOption.IGNORE_CASE)
    private val accountWordRx = Regex("""\b(?:a/c|acct|account)\b""", RegexOption.IGNORE_CASE)
    /** "XXXX6785" or "XXXXXX9886 to RAMESH": an account number, whatever follows it. */
    private val maskedNameRx = Regex("""^[xX*.]{2,}\d*\b(?:\s+to\s+)?""")

    /** "and credited to a/c XX1465", "and a/c XX456 credited": the only thing said about the other side. */
    private val creditedAccountRx = Regex(
        """\bcredited\s+to\s+(?:a/c|acct|account)\s*(?:no\.?)?\s*[xX*.]*(\d{3,})|(?:and|&)\s+(?:a/c|acct|account)\s*(?:no\.?)?\s*[xX*.]*(\d{3,})\s+(?:is\s+)?credited\b""",
        RegexOption.IGNORE_CASE
    )
    private val debitedAccountRx = Regex(
        """\bdebited\s+from\s+(?:a/c|acct|account)\s*(?:no\.?)?\s*[xX*.]*(\d{3,})""", RegexOption.IGNORE_CASE
    )
    private fun otherAccountRx(isDebit: Boolean) = if (isDebit) creditedAccountRx else debitedAccountRx

    /** The user's own account, never the one on the other side. IOB shows only two digits of it ("XXXXX76"). */
    private fun ownAccountOf(text: String, isDebit: Boolean) = accountOf(otherAccountRx(isDebit).replace(text, " "))

    private val rechargeRx = Regex("""\brecharge\b[^.\n]{0,30}?\b(Jio|Airtel|Vi|BSNL)\b""", RegexOption.IGNORE_CASE)
    private val atmRx = Regex("""\bwithdrawn\b|cash\s*wdl\b|\batm\s*(?:wdl|cash)\b|\bother\s+bank\s+atm\b""", RegexOption.IGNORE_CASE)

    /**
     * When the bank names no one, what it does say is still more use than "Unknown": the other
     * account's last digits, or that it was cash from an ATM. See Payee.isStandIn.
     */
    private fun standIn(text: String, isDebit: Boolean): String? {
        if (isDebit && atmRx.containsMatchIn(text)) return com.spendpulse.data.Payee.ATM
        val other = otherAccountRx(isDebit).find(text)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.takeLast(4)
        if (other != null && other != ownAccountOf(text, isDebit)) return com.spendpulse.data.Payee.ACCOUNT_PREFIX + other
        rechargeRx.find(text)?.let { if (isDebit) return it.groupValues[1] + " recharge" }
        return when {
            isDebit && Regex("""\bbill\s+payment\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Bill payment"
            isDebit -> null
            Regex("""\binterest\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Interest"
            Regex("""\bcash\s?back\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Cashback"
            Regex("""\bdeposited\s+in\s+cash\b|\bcash\b[^.]{0,20}\bdeposited\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Cash deposit"
            else -> null
        }
    }

    fun looksLikeSelfTransfer(text: String) = selfTransferRx.containsMatchIn(text)

    /**
     * swiggy@axisbank reads better as "Swiggy". A handle that is a phone number is left
     * whole, since a bare number is no clearer than the handle. Payments are grouped by the
     * stored vpa, never by this name, so shortening it cannot split a payee in two.
     */
    /**
     * The lazy capture stops at the first dot, so "To ramesh.k@okaxis" yields "ramesh".
     * A lone lower-case word is a handle fragment, not a brand that styles itself that way,
     * so give it a capital. Anything with a space or an existing capital is left alone.
     */
    private fun titleIfLower(name: String): String {
        if (name.isEmpty() || name.any { it.isWhitespace() || it.isUpperCase() }) return name
        if (name.none { it.isLetter() }) return name
        return name.substring(0, 1).uppercase() + name.substring(1)
    }

    /** How a payment known only by its UPI ID is shown: a shop's reads as a name, a person's stays whole. */
    fun handleName(vpa: String): String = titleIfLower(prettyHandle(vpa, StatementPayees.isPhone(vpa)))

    /**
     * A UPI app's notification: the title, the short line under it, and the longer text seen when it
     * is pulled open. The long text is used only to put a name to a payment the short one describes.
     */
    fun parseNotification(title: String?, text: String?, long: String?): ParsedTxn? {
        val short = parse(listOfNotNull(title, text).joinToString(". ")) ?: return null
        if (long.isNullOrBlank() || long == text || !com.spendpulse.data.Payee.isStandIn(short.merchant)) return short
        val full = parse(listOfNotNull(title, long).joinToString(". ")) ?: return short
        val same = full.amountPaise == short.amountPaise && full.isDebit == short.isDebit
        return if (same && !com.spendpulse.data.Payee.isStandIn(full.merchant)) full else short
    }

    private fun prettyHandle(name: String, handleIsPhone: Boolean): String {
        if (!name.contains('@') || handleIsPhone) return name
        val local = name.substringBefore('@').trim('.', '_', '-')
        val letters = local.count { it.isLetter() }
        // Mostly digits means it is an identifier, not a name: leave it alone.
        if (letters < 3 || letters < local.length - 2) return name
        // firstOrNull, not first: a local part with no letters threw and took the
        // SMS receiver down with it.
        val word = local.split('.', '_', '-').firstOrNull { part -> part.any { it.isLetter() } }
            ?: return name
        val head = word.substring(0, 1).uppercase()
        return head + word.substring(1)
    }

    /**
     * One alert names several things with the same prepositions: "Sent Rs.1500 from Kotak a/c
     * XX2211 to 9876543210@ybl" offers both "Kotak" and the payee. Take every candidate, drop
     * the ones naming an account, then prefer the direction that fits: money goes *to* a payee
     * on a debit and comes *from* or *by* one on a credit. Falls back to a shouted name.
     */
    private fun merchantOf(fullText: String, isDebit: Boolean, vpa: String?, bank: String?, handleIsPhone: Boolean): String {
        // Only the part of the alert that describes the payment; the help text comes after.
        val cut = helpTailRx.find(fullText)?.range?.first
        val text = if (cut != null && cut > 0) fullText.substring(0, cut) else fullText
        val hits = merchantRx.findAll(text)
            .map { it.groupValues[1].lowercase() to it.groupValues[2].trim().replace(maskedNameRx, "").trim('-', '.', ' ') }
            .filter { (_, name) -> name.length >= 2 && !notAPayeeRx.containsMatchIn(name) }
            .filter { (_, name) -> !name.equals(bank, ignoreCase = true) }
            // "A/C X7390 debited by 450.0 on 19Dec26" offers "450.0" as a payee. It is the
            // amount. Anything with no letter in it is a number, a date or a reference.
            .filter { (_, name) -> name.any { it.isLetter() } }
            .filter { (_, name) ->
                // "Rs 450" is the amount; "RS TRADERS" is a shop.
                name.lowercase() !in notAName && !currencyRx.containsMatchIn(name)
            }
            .toList()
        if (hits.isNotEmpty()) {
            val order = if (isDebit) listOf("to", "at", "towards", "by", "from")
            else listOf("from", "by", "at", "towards", "to")
            val picked = hits.minByOrNull { (prep, _) ->
                order.indexOf(prep).let { if (it < 0) order.size else it }
            }!!.second
            return titleIfLower(prettyHandle(picked, handleIsPhone))
        }
        // A merchant handle reads better as a name: swiggy@axisbank -> Swiggy. A person's
        // handle is left whole, because that is what groups their payments together.
        if (vpa != null) return prettyHandle(vpa, handleIsPhone)
        nameFromUpiPath(text)?.let { return titleIfLower(it) }
        nameFromInfo(text)?.let { return titleIfLower(it) }
        standIn(fullText, isDebit)?.let { return it }
        // "ICICI Bank Acct XX1156 debited..." must not yield "ICICI" as the merchant.
        val bankWords = bank?.split(' ', '&')?.map { it.uppercase() }?.toSet() ?: emptySet()
        val shouted = capsRx.findAll(text.replace(accountWordRx, " a/c ")).map { run ->
            run.value.split(Regex(" +")).map { it.trim('.', '-', '\'') }
                .filter { it !in capsStop && it !in shouts && it !in bankWords && !it.any { c -> c.isDigit() } }
                .joinToString(" ")
        }.firstOrNull { name -> name.split(' ').any { it.length >= 3 } }
        return shouted ?: "Unknown"
    }

    /** Every bank charge reads the same on screen: "Bank charge · <what>". The Home card finds them by this. */
    const val CHARGE_PREFIX = "Bank charge"

    /**
     * Fees the bank took rather than money the user spent: SMS alert fees, ATM fees,
     * minimum-balance penalties, card annual fees, late fees, bounce charges, interest.
     * Returns a short label for what it was, or null. Checked in order, most specific first.
     */
    private val chargeKinds: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\b(sms|alert)s?\s*(alert\s*)?(charges?|fees?)""") to "SMS alerts",
        Regex("""(?i)\b(min(imum)?\.?\s*(avg\.?\s*|average\s*)?bal(ance)?|non[-\s]?maint\w*|mab|amb)\b[^.]{0,30}?(charges?|penalty|fees?)""") to "Low balance penalty",
        Regex("""(?i)\batm\b[^.]{0,30}?(charges?|fees?)""") to "ATM fee",
        Regex("""(?i)\b(late\s*(payment)?|overdue)\s*(fees?|charges?)""") to "Late fee",
        Regex("""(?i)\b(annual|renewal|joining|amc)\s*(fees?|charges?)""") to "Card annual fee",
        Regex("""(?i)\b(cheque|chq|ecs|nach|mandate|emi)\s*(bounce|return|dishono(u)?r)\w*""") to "Bounce charge",
        Regex("""(?i)\b(finance|interest)\s*charges?|\binterest\s*(debited|charged)""") to "Interest charged",
        Regex("""(?i)\b(over\s*limit|forex\s*mark[-\s]?up|cross[-\s]?currency)\s*(fees?|charges?)?""") to "Card fee",
        Regex("""(?i)\b(debit\s*card|card)\s*(issuance|replacement)\s*(fees?|charges?)""") to "Card fee",
        Regex("""(?i)\b(service|processing|convenience)\s*(charges?|fees?)\b[^.]{0,20}?(debited|levied|recovered)""") to "Service charge"
    )

    fun chargeKindOf(text: String): String? = chargeKinds.firstOrNull { it.first.containsMatchIn(text) }?.second

    /** "Never share your OTP" is a footer on real debit alerts, not a sign the message carries one. */
    private val otpWarningRx = Regex(
        """\b(?:never|do\s*not|don['\u2019]?t)\s+(?:share|disclose)\b[^.!]*|\bnever\s+(?:asks?|calls?)\b[^.!]*""",
        RegexOption.IGNORE_CASE
    )
    /** A whole word only: "DOTPE" is a shop. */
    private val otpRx = Regex("""\b(?:OTP|one[\s-]?time\s+password)\b""", RegexOption.IGNORE_CASE)

    private fun carriesOtp(text: String): Boolean {
        val body = if (completedRx.containsMatchIn(text)) otpWarningRx.replace(text, " ") else text
        return otpRx.containsMatchIn(body)
    }

    private val failedRx = Regex("""\b(?:failed|declined|unsuccessful|could\s+not\s+be\s+(?:processed|completed))\b""", RegexOption.IGNORE_CASE)
    private val ifFailedRx = Regex("""\bif\b[^.!]*?\b(?:failed|declined|unsuccessful)\b""", RegexOption.IGNORE_CASE)
    /** Money actually coming back, as opposed to "will be refunded". */
    private val returnedRx = Regex("""(?<!\bbe\s)\b(?:credited|refunded|reversed)\b""", RegexOption.IGNORE_CASE)
    /** Wording that asks for, or announces, a payment that has not happened yet. */
    private val reminderRx = Regex(
        """\b(?:is|are)\s+(?:over)?due\b|\bdue\s+(?:on|by|date)\b|\b(?:please|pls|kindly)\s+pay\b|""" +
            """\bpay\s+(?:now|before|by)\b|\bensure\b[^.]{0,40}\bpaid\b|\bwill\s+be\s+(?:auto[-\s]?)?(?:debited|deducted|charged)\b""",
        RegexOption.IGNORE_CASE
    )
    private val completedRx = Regex(
        """(?<!\bbe\s)\b(?:debited|credited|spent|withdrawn|deducted|sent|transferred|trf)\b|\bpurchase\s+of\b|\bdr\.?\s+from\b|""" +
            """\b(?:you(?:'ve|\s+have)?\s+paid|paid\s+to|sent\s+to|payment\s+successful|received\s+your\s+payment)\b""",
        RegexOption.IGNORE_CASE
    )
    private val advertRx = Regex(
        """\b(?:apply\s+(?:now|today)|pre-?approved|avail\s+now|click\s+(?:here|now|to)|get\s+(?:up\s?to\s+)?(?:rs\.?|inr|\u20B9)|""" +
            """loan\s+(?:of\s+)?up\s?to|in\s+\d+\s+min(?:ute)?s)""",
        RegexOption.IGNORE_CASE
    )

    /** Failed payments, reminders and adverts name an amount and a verb, but no money moved. */
    private fun noMoneyMoved(text: String): Boolean {
        // "If the transaction failed, call us" is help text on a payment that went through.
        val told = ifFailedRx.replace(text, " ")
        if (failedRx.containsMatchIn(told) && !returnedRx.containsMatchIn(text) && chargeKindOf(text) == null) return true
        if (reminderRx.containsMatchIn(text) && !completedRx.containsMatchIn(text)) return true
        // A real alert names the account or a reference; an advert has neither.
        return advertRx.containsMatchIn(text) && accountOf(text) == null && !utrRx.containsMatchIn(text)
    }

    /** "Rahul paid you", "Priya has sent \u20B9200 to you": money coming in, despite "paid" and "sent". */
    private val toYouRx = Regex(
        """\b(?:paid|sent)\s+(?:you\b|(?:(?:\u20B9|rs\.?|inr)\s?)?[\d,]+(?:\.\d{1,2})?\s+to\s+you\b)|""" +
            """\bsent\s+(?:\u20B9|rs\.?|inr)\s?[\d,]+(?:\.\d{1,2})?\s+to\s+your\s+(?:\w+\s+){0,3}(?:a/c|account)\b""",
        RegexOption.IGNORE_CASE
    )
    private val payerRx = Regex("""(?:^|[.!]\s+)([A-Za-z][A-Za-z .]{1,29}?)\s+(?:has\s+)?(?:just\s+)?(?:paid|sent)\b""", RegexOption.IGNORE_CASE)
    private val emiLikeRx = Regex(
        """\b(?:emi|loan|nach|ecs|ach|mandate|auto[-\s]?(?:debit|pay)|instal?lment|standing\s+instruction)""",
        RegexOption.IGNORE_CASE
    )

    private val cardBillRx = Regex(
        """credit\s*card\b[^.]{0,30}?\b(?:bill|payment)\b|\btowards\b[^.]{0,40}?\bcredit\s*card|""" +
            """\bcc\s*(?:bill|payment)\b|\bcard\s*bill\s*payment\b|""" +
            """\bcred\.club@|""" +
            // The dot in "Rs 25,000.00" does not end the sentence.
            """\bpayment\b(?:[^.]|\.(?=\d)){0,50}?\b(?:received|credited)\b[^.]{0,30}?\bcredit\s*card|""" +
            """\bpayment\b(?:[^.]|\.(?=\d)){0,60}?\bcredit\s*card\b(?:[^.]|(?<=no)\.){0,30}?\breceived\b""",
        RegexOption.IGNORE_CASE
    )
    /** A purchase made with the card is never the paying off of it. */
    private val purchaseRx = Regex("""\b(?:spent|purchase)\b""", RegexOption.IGNORE_CASE)
    /** "Avl Bal Rs.12,000" is what is left, not what was paid. */
    private val balanceLeadRx = Regex("""(?:\bbal(?:ance)?|\blimit|\blmt)\s*(?:is|of|[:\-.=])?\s*$""", RegexOption.IGNORE_CASE)

    private fun paymentAmount(text: String): MatchResult? {
        val all = amountRx.findAll(text).toList()
        return all.firstOrNull { !balanceLeadRx.containsMatchIn(text.substring(maxOf(0, it.range.first - 25), it.range.first)) }
            ?: all.firstOrNull()
    }

    /**
     * A message that was skipped as failed or not yet paid. The wording test can be wrong, so
     * the app lists these for the user to decide. Adverts and OTPs are never listed.
     */
    fun skipped(text: String, sender: String? = null): ParsedTxn? {
        if (isLedgerApp(text, sender) || carriesOtp(text) || !noMoneyMoved(text)) return null
        if (advertRx.containsMatchIn(text)) return null
        val found = read(text, sender) ?: return null
        // Only the name is taken from the shortened wording; every other fact is from the message itself.
        return found.copy(merchant = read(nameOnly(text), sender)?.merchant ?: found.merchant)
    }

    /** "pay today to avoid charges", "pay now to continue": what paying is for, not who is paid. */
    private val purposeRx = Regex(
        """\bto\s+(?:avoid|prevent|continue|proceed|retry|restore|renew|ensure|maintain|pay|make)\b[^.,;!?\n]*""", RegexOption.IGNORE_CASE
    )
    /** "declined on your card due to insufficient funds". */
    private val causeRx = Regex(
        """(\b(?:failed|declined|unsuccessful)\b[^.!?\n]*?)\bdue\s+to\b[^.,;!?\n]*""", RegexOption.IGNORE_CASE
    )
    /** "to SWIGGY failed", "to Airtel is pending", "to RAVI but the transaction failed": the name has ended. */
    private val outcomeRx = Regex(
        """\s+(?:but\b|could\s+not\s+be\b|(?:(?:has|have|is|was)\s+(?:been\s+)?)?(?:failed|declined|unsuccessful|pending|overdue|due)\b)""",
        RegexOption.IGNORE_CASE
    )

    /** A failed payment or a reminder, without the wording that was being read as part of the name. */
    private fun nameOnly(text: String) =
        text.replace(purposeRx, " ").replace(causeRx, "$1 ").replace(outcomeRx, "\n")

    fun parse(text: String, sender: String? = null): ParsedTxn? =
        if (isLedgerApp(text, sender) || carriesOtp(text) || noMoneyMoved(text)) null else read(text, sender)

    private val ledgerTextRx = Regex("""khata\s*book|\bkbk\.|\bok\s?credit""", RegexOption.IGNORE_CASE)
    private val ledgerSenderRx = Regex("KHATA|KHTABK|KHATBK|OKCRED|OKCRDT")

    /**
     * Khatabook, OkCredit and the like text about a shop's credit book: no money has moved in any
     * account. A message from a known bank, or one naming an account number, is always kept, so a
     * real payment to one of these companies still counts.
     */
    fun isLedgerApp(text: String, sender: String?): Boolean {
        val code = sender?.uppercase()?.split('-')?.getOrNull(1) ?: return false
        if (code in banks || accountOf(text) != null) return false
        return ledgerSenderRx.containsMatchIn(code) || ledgerTextRx.containsMatchIn(text)
    }

    /** What an earlier version saved for a ledger-app message, so that entry can be found and removed. */
    fun ledgerEntry(text: String, sender: String?): ParsedTxn? =
        if (!isLedgerApp(text, sender) || carriesOtp(text) || noMoneyMoved(text)) null else read(text, sender)

    // "Salary account" only names the account, so it must not count.
    private val salaryRx = Regex("(?<![a-z])(salary|sal)(?![a-z])(?!\\s*(a/c|ac\\b|acct|account))", RegexOption.IGNORE_CASE)

    fun looksLikeSalary(text: String): Boolean = salaryRx.containsMatchIn(text)

    private fun read(text: String, sender: String?): ParsedTxn? {
        val amount = (paymentAmount(text) ?: bareAmountRx.find(text))
            ?.groupValues?.get(1)?.replace(",", "") ?: return null
        val paise = (amount.toBigDecimalOrNull()?.multiply(100.toBigDecimal())?.toLong()) ?: return null
        if (paise <= 0) return null

        val toYou = toYouRx.containsMatchIn(text)
        val isCredit = toYou || creditRx.containsMatchIn(text)
        val isDebit = !toYou && debitRx.containsMatchIn(text)
        if (!isCredit && !isDebit) return null

        val bank = bankOf(sender) ?: bankFromText(text)
        val vpa = namedHandleRx.find(text)?.groupValues?.get(2) ?: vpaRx.find(text)?.groupValues?.get(1)
        val debitFirst = isDebit && !isCredit ||
            (isDebit && isCredit && debitRx.find(text)!!.range.first < creditRx.find(text)!!.range.first)
        val local = vpa?.substringBefore('@')
        val handleIsPhone = local != null && phoneRx.matches(local)
        val cardBill = cardBillRx.containsMatchIn(text) && !purchaseRx.containsMatchIn(text)
        // A fee the bank took has no shop behind it; name it for what it was.
        val charge = if (debitFirst && vpa == null) chargeKindOf(text) else null
        val payer = if (toYou) payerRx.find(text)?.groupValues?.get(1)?.replace(Regex("^.*[A-Za-z]{3,}\\.\\s+"), "")?.trim() else null
        val merchant = if (charge != null) "$CHARGE_PREFIX \u00b7 $charge"
            else if (payer != null) titleIfLower(payer)
            else com.spendpulse.data.Payee.clean(
                namedRx.firstNotNullOfOrNull { rx ->
                    rx.find(text)?.groupValues?.get(1)?.trim()?.takeIf { n -> n.any { it.isLetter() } && !accountWordRx.containsMatchIn(n) }
                }?.let { prettyHandle(it, handleIsPhone) }
                    ?: merchantOf(text, debitFirst, vpa, bank, handleIsPhone)
                        .let { if (it == "Unknown" && cardBill) "Credit card bill" else it }
            ).let { if (vpa != null) titleIfLower(it) else it }

        // Treat it as a person when the handle is a phone number, when the payee itself is one,
        // or when there is a UPI handle and no known shop name behind it.
        val person = when {
            charge != null -> false
            local != null && phoneRx.matches(local) -> true
            phoneRx.containsMatchIn(merchant) -> true
            vpa != null && Categorizer.categorize(merchant) == "Other" -> true
            else -> false
        }

        return ParsedTxn(
            cardBill = cardBill,
            salary = !debitFirst && looksLikeSalary(text),
            amountPaise = paise,
            isDebit = debitFirst,
            merchant = merchant,
            account = ownAccountOf(text, debitFirst),
            utr = utrRx.find(text)?.groupValues?.get(1),
            vpa = vpa,
            isPerson = person,
            bank = bank,
            // The money for a card bill leaves the bank account, not the card.
            instrument = if (cardBill) Instrument.ACCOUNT else instrumentOf(text),
            selfTransfer = looksLikeSelfTransfer(text),
            emiLike = emiLikeRx.containsMatchIn(text)
        )
    }
}
