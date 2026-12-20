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
    val selfTransfer: Boolean = false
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
    private val vpaRx = Regex("""\b([A-Za-z0-9.\-_]{2,30}@[a-z]{2,12})\b""")
    /** A 10-digit Indian mobile number standing on its own, not part of a longer reference. */
    private val phoneRx = Regex("""(?<![0-9])([6-9][0-9]{9})(?![0-9])""")
    private val merchantRx = Regex("""(\bto\b|\bat\b|\btowards\b|\bfrom\b|\bby\b)\s+([A-Za-z0-9@._&' -]{2,30}?)(?=\s+(?:on|via|ref|upi|using|a/c|acct|\.|,)|[.,;]|$)""", RegexOption.IGNORE_CASE)

    /** A phrase naming an account rather than a payee: "from your Indian Bank a/c XX3344". */
    private val notAPayeeRx = Regex("""\b(a/c|acct|account|bank|card|wallet|upi|ref|utr|balance|avl|your|my)\b""", RegexOption.IGNORE_CASE)

    /** Last resort: Indian alerts often shout the merchant. Everything here is never a merchant. */
    private val capsRx = Regex("""\b([A-Z][A-Z0-9&.'-]{2,24})\b""")
    private val capsStop = setOf(
        "INR", "RS", "UPI", "REF", "UTR", "OTP", "NEFT", "IMPS", "RTGS", "ATM", "POS", "NOT",
        "YOU", "CALL", "SMS", "BANK", "ACCT", "AVL", "BAL", "CR", "DR", "TXN", "INFO", "DEAR",
        "DEBITED", "CREDITED", "AMOUNT", "ACCOUNT", "TOTAL", "AVAIL", "BALANCE", "CUSTOMER",
        "BLOCK", "BLOCKUPI", "DISPUTE", "FRAUD", "REPORT", "HELP", "YOUR", "FROM", "THE", "USER",
        "TRANSACTION", "PAYMENT", "SPENT", "SENT", "PAID", "TRF", "REFNO", "CARD", "DEBIT", "CREDIT",
        "P2M", "P2A", "MMT", "VPA", "LTD", "PVT", "CUST", "ID", "IF", "AND", "FOR", "ON", "AT", "TO"
    )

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

    private fun nameFromUpiPath(text: String): String? {
        val path = upiPathRx.find(text)?.value ?: return null
        return path.split('/').drop(1).map { it.trim().trimEnd('.', ',', ';', ':') }
            .lastOrNull { part -> part.length >= 2 && part.lowercase() !in pathSkip && part.any { it.isLetter() } && !part.contains('@') }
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
            .map { it.groupValues[1].lowercase() to it.groupValues[2].trim().trim('-', '.', ' ') }
            .filter { (_, name) -> name.length >= 2 && !notAPayeeRx.containsMatchIn(name) }
            .filter { (_, name) -> !name.equals(bank, ignoreCase = true) }
            // "A/C X7390 debited by 450.0 on 19Dec26" offers "450.0" as a payee. It is the
            // amount. Anything with no letter in it is a number, a date or a reference.
            .filter { (_, name) -> name.any { it.isLetter() } }
            .filter { (_, name) ->
                val first = name.lowercase().split(' ', '.').firstOrNull().orEmpty()
                name.lowercase() !in notAName && first !in setOf("rs", "inr", "rupees", "\u20B9")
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
        // "ICICI Bank Acct XX1156 debited..." must not yield "ICICI" as the merchant.
        val bankWords = bank?.split(' ', '&')?.map { it.uppercase() }?.toSet() ?: emptySet()
        val shouted = capsRx.findAll(text).map { it.groupValues[1] }
            .filter { it !in capsStop && it.uppercase() !in bankWords && !it.any { c -> c.isDigit() } }
            .firstOrNull()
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

    fun parse(text: String, sender: String? = null): ParsedTxn? {
        if (text.contains("OTP", ignoreCase = true)) return null
        val amount = (amountRx.find(text) ?: bareAmountRx.find(text))
            ?.groupValues?.get(1)?.replace(",", "") ?: return null
        val paise = (amount.toBigDecimalOrNull()?.multiply(100.toBigDecimal())?.toLong()) ?: return null
        if (paise <= 0) return null

        val isCredit = creditRx.containsMatchIn(text)
        val isDebit = debitRx.containsMatchIn(text)
        if (!isCredit && !isDebit) return null

        val bank = bankOf(sender) ?: bankFromText(text)
        val vpa = vpaRx.find(text)?.groupValues?.get(1)
        val debitFirst = isDebit && !isCredit ||
            (isDebit && isCredit && debitRx.find(text)!!.range.first < creditRx.find(text)!!.range.first)
        val local = vpa?.substringBefore('@')
        val handleIsPhone = local != null && phoneRx.matches(local)
        // A fee the bank took has no shop behind it; name it for what it was.
        val charge = if (debitFirst && vpa == null) chargeKindOf(text) else null
        val merchant = if (charge != null) "$CHARGE_PREFIX \u00b7 $charge"
            else merchantOf(text, debitFirst, vpa, bank, handleIsPhone)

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
            amountPaise = paise,
            isDebit = debitFirst,
            merchant = merchant,
            account = accountOf(text),
            utr = utrRx.find(text)?.groupValues?.get(1),
            vpa = vpa,
            isPerson = person,
            bank = bank,
            instrument = instrumentOf(text),
            selfTransfer = looksLikeSelfTransfer(text)
        )
    }
}
