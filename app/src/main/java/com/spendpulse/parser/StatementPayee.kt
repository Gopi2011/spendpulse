package com.spendpulse.parser

/** Who a statement row says was paid. [name] is readable; [vpa] is the UPI ID when the row has one. */
data class StatementPayee(val name: String?, val vpa: String?)

/**
 * Finds the payee in a bank's narration. Banks stack the channel, reference, name, bank, UPI ID
 * and remark in their own order ("UPI-RAVI KUMAR-ravi@ybl-YESB0000001-4123...-PAID",
 * "WDL TFR UPI/DR/4123.../RAVI KUM/YESB/ravi@ybl/Rent"). What is left once the known parts are
 * gone starts with the name. Says nothing rather than pass a remark off as a name.
 */
object StatementPayees {
    private val handleRx = Regex("""^[\w.\-]{2,}@[a-z]{0,20}$""", RegexOption.IGNORE_CASE)
    private val ifscRx = Regex("""^[A-Z]{4}0[A-Z0-9]{3,}$""", RegexOption.IGNORE_CASE)
    private val channelRx = Regex("""\b(?:upi|neft|imps|rtgs|tfr|transfer|mmt|inft?|ach|nach|ecs|tpt|cms|netbank(?:ing)?|p2a|p2m|p2v|mob)\b""", RegexOption.IGNORE_CASE)
    private val markRx = Regex("""^(?:dr|cr|d|c|to|by|from|ref|txn|sent|rcvd|self|rev|chrg|xx+\w*|na|null)$""", RegexOption.IGNORE_CASE)
    private val bankRx = Regex(
        """\bbank\b|^(?:sbi|hdfc|icici|idfc|axis|kotak|canara|pnb|sbin|icic|utib|kkbk|yesb|idfb|idib|ioba|cnrb|punb|barb|ubin|bkid|cbin|ibkl|indb|fdrl|kvbl|ciub|tmbl|airp|pytm|jiop|aubl|ratn|esfb|ujvn|sibl|dbss|citi|hsbc|scbl|ucba|mahb|psib|kvgb|sury|ici)$""",
        RegexOption.IGNORE_CASE
    )
    private val remarkRx = Regex(
        """^(?:payment|paid|paying|pay|sent|send(?:ing)?|using|via|collect|request|mandate|autopay|no\s+remarks?|money|gpay|google\s*pay|phonepe|paytm|bhim|cred|upi\S*)\b.*""",
        RegexOption.IGNORE_CASE
    )
    private val posRx = Regex("""^\s*(?:POS|ECOM|PUR(?:CHASE)?)\s+(?:DR\s+)?[\dXx*]{6,}\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val phoneRx = Regex("""^(?:91)?[6-9]\d{9}$""")

    fun of(narration: String): StatementPayee {
        posRx.find(narration)?.let { return StatementPayee(tidyName(it.groupValues[1]), null) }
        val upi = Regex("""\bUPI\b""", RegexOption.IGNORE_CASE).containsMatchIn(narration)
        val transfer = Regex("""\b(?:NEFT|IMPS|RTGS)\b""", RegexOption.IGNORE_CASE).containsMatchIn(narration)
        if (!upi && !transfer) return StatementPayee(null, null)

        // A slash, or a hyphen, but never the hyphen inside a UPI ID when slashes do the separating.
        val parts = (if (narration.count { it == '/' } >= 2) narration.split('/') else narration.split('-', '/'))
            .map { it.trim() }.filter { it.isNotEmpty() }
        val at = parts.indexOfFirst { handleRx.matches(it) }
        val vpa = parts.getOrNull(at)?.takeIf { !it.endsWith("@") }
        // "MMT/IMPS/4123/rent/RAVI/HDFC": the remark comes before the name, and either may be missing.
        if (parts.first().equals("MMT", ignoreCase = true)) return StatementPayee(null, vpa)

        val i = parts.indices.firstOrNull { k ->
            val p = parts[k]
            !handleRx.matches(p) && !ifscRx.matches(p) && !channelRx.containsMatchIn(p) && !markRx.matches(p) &&
                !bankRx.containsMatchIn(p) && p.none { it.isDigit() } && p.count { it.isLetter() } >= 3
        } ?: return StatementPayee(null, vpa)
        // "UPI/4123.../lunch/ravi@ybl/YES BANK" gives a remark where others give the name.
        val remark = remarkRx.matches(parts[i]) || i > at && at >= 0 ||
            i + 1 == at && i > 0 && parts[i - 1].all { it.isDigit() }
        return StatementPayee(if (remark) null else tidyName(parts[i]), vpa)
    }

    /** A UPI ID that is a mobile number belongs to someone, not to a shop. */
    fun isPhone(vpa: String) = phoneRx.matches(vpa.substringBefore('@').substringBefore('-'))

    private fun tidyName(raw: String): String? =
        raw.replace(Regex("""\s+"""), " ").trim(' ', '.', ',', '*').take(40).trim().takeIf { n -> n.count { it.isLetter() } >= 3 }
}
