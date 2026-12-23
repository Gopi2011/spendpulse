package com.spendpulse.parser

import java.time.LocalDate

/** A subscription or mobile plan named in an SMS. [autoRenew] is false for a prepaid plan that just ends. */
data class SubAlert(
    val name: String, val paise: Long, val due: LocalDate?, val upcoming: Boolean,
    val everyMonths: Int, val autoRenew: Boolean
)

object SubAlertParser {
    /** How a service is written in a message, to the name it is listed under. */
    private val services = linkedMapOf(
        "netflix" to "Netflix", "amazon prime" to "Amazon Prime", "prime video" to "Amazon Prime",
        "hotstar" to "Hotstar", "spotify" to "Spotify", "youtube" to "YouTube", "sonyliv" to "SonyLIV",
        "zee5" to "ZEE5", "apple" to "Apple", "google one" to "Google One", "google play" to "Google Play",
        "swiggy one" to "Swiggy One", "zomato gold" to "Zomato Gold", "linkedin" to "LinkedIn",
        "chatgpt" to "ChatGPT", "openai" to "ChatGPT", "claude" to "Claude", "canva" to "Canva",
        "adobe" to "Adobe", "microsoft" to "Microsoft"
    )
    private val operators = linkedMapOf("jio" to "Jio", "airtel" to "Airtel", "vodafone" to "Vi Recharge", "vi" to "Vi Recharge", "bsnl" to "BSNL")

    private val skipRx = Regex("""(?i)\b(otp|offer|cashback|get|win|free|subscribe now|recharge now with|failed|declined|cancell?ed|revoked|paused)\b""")
    private val autopayRx = Regex("""(?i)\b(auto\s*-?pay|mandate|subscription|membership|renew(s|al|ed)?|standing instruction|e-?mandate)\b""")
    private val planRx = Regex("""(?i)\b(plan|pack|validity|recharge)\b""")
    private val endsRx = Regex("""(?i)\b(expir(es|ing|y)|valid\s+(till|until|up\s?to)|ends?\s+on)""")
    private val comingRx = Regex("""(?i)\b(will\s+be\s+(debited|deducted|charged|renewed|auto)|renews?\s+on|due\s+(on|by)|upcoming|scheduled)""")
    private val doneRx = Regex("""(?i)\b(debited|deducted|charged|paid|successful(ly)?|renewed)\b""")
    private val amountRx = Regex("""(?i)(?:INR|Rs\.?|₹)\s?([\d,]+(?:\.\d{1,2})?)""")
    private val yearlyRx = Regex("""(?i)\b(annual(ly)?|yearly|per\s+year|365\s*days)\b""")
    private val quarterlyRx = Regex("""(?i)\b(quarterly|84\s*days|90\s*days|3\s*months)\b""")

    private fun has(text: String, word: String) = Regex("(?i)\\b" + Regex.escape(word) + "\\b").containsMatchIn(text)

    fun parse(text: String, sender: String?): SubAlert? {
        if (skipRx.containsMatchIn(AlertWords.withoutFooter(text))) return null
        val amount = amountRx.find(text)?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull() ?: return null
        val paise = amount.multiply(100.toBigDecimal()).toLong()
        if (paise <= 0) return null
        val every = when {
            yearlyRx.containsMatchIn(text) -> 12
            quarterlyRx.containsMatchIn(text) -> 3
            else -> 1
        }
        val due = AlertDates.first(text)

        val service = services.entries.firstOrNull { has(text, it.key) }?.value
        if (service != null && autopayRx.containsMatchIn(text)) {
            val upcoming = comingRx.containsMatchIn(text) && !AlertWords.settled(text)
            if (!upcoming && !doneRx.containsMatchIn(text)) return null
            return SubAlert(service, paise, due, upcoming, every, true)
        }
        // The operator's own message about the plan on this phone.
        val code = sender?.uppercase()?.split('-')?.getOrNull(1).orEmpty()
        val operator = operators.entries.firstOrNull { code.startsWith(it.key.uppercase()) }?.value ?: return null
        if (due == null || !planRx.containsMatchIn(text) || !endsRx.containsMatchIn(text)) return null
        return SubAlert(operator, paise, due, true, every, false)
    }
}
