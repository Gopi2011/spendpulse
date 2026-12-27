package com.spendpulse.data

import com.spendpulse.parser.Categorizer

/**
 * One person or shop reaches the app under several spellings: "RAVI KUMAR" from one bank,
 * "Mr RAVI KUMAR" from another, "ravikumar@okaxis" over UPI. These say when they are one.
 */
object Payee {
    private val lead = Regex("""^(?:(?:vpa|transfer from|transfer to|(?:neft|rtgs|imps) by|sender|beneficiary|mr|mrs|ms|shri|smt)\b\.?\s*)+""", RegexOption.IGNORE_CASE)

    /** What a payment is called when the bank says where the money went but not to whom. */
    const val ATM = "ATM withdrawal"
    const val ACCOUNT_PREFIX = "Account ending "

    /** No real name yet, so one that arrives later (the UPI app's alert) should take its place. */
    fun isStandIn(merchant: String) =
        merchant.equals("Unknown", ignoreCase = true) || merchant == ATM || merchant.startsWith(ACCOUNT_PREFIX)

    /** The payee's name without the bank's wording around it. */
    fun clean(name: String): String = name.trim().replace(lead, "").trim().ifEmpty { name.trim() }

    /** Words that make a name a business, or the bank's own wording, rather than someone. */
    private val notSomeone = Regex(
        """\b(?:stores?|mart|shops?|trad(?:ers?|ing)|enterprises?|agenc(?:y|ies)|hotels?|lodge|mess|bhavan|foods?|caterers?|bakers?|""" +
            """sweets|stall|bar|wines?|tasmac|textiles?|silks|jewell?er(?:s|y)|sal(?:o|oo)n|studio|beauty|tailors?|laundry|""" +
            """hardwares?|electricals?|mobiles?|communications?|xerox|print(?:s|ers?)|stationer(?:s|y)|motors?|garage|works|fuels?|bunk|""" +
            """gas|station|travels?|tours?|transport|logistics|courier|ltd|limited|pvt|private|llp|inc|company|corporation|corp|""" +
            """india|services?|solutions?|technolog(?:y|ies)|systems|industries|centre|center|house|world|zone|online|digital|""" +
            """school|college|university|academy|institute|trust|foundation|temple|church|club|gym|fitness|association|govt|""" +
            """government|municipal|board|department|finance|financial|finserv|capital|securities|broking|bank|payments?|pay|""" +
            """paytm|phonepe|gpay|google|razorpay|billdesk|payu|cashfree|upi|neft|imps|rtgs|nach|ach|transfer|refund|""" +
            """autopay|mandate|statement|entry|card|bill|charges?|fees?|sbi|hdfc|icici|axis|kotak|idfc|canara)\b""",
        RegexOption.IGNORE_CASE
    )
    private val nameRx = Regex("""[\p{L}\p{M}][\p{L}\p{M}.' ]{2,39}""")
    private val sentTo = setOf("Other", "Transfers", "Gifts & Donations")

    /**
     * Money sent to a person. The parser knows when the alert gives a UPI handle; many banks give
     * only a name ("RAVI KUMAR credited. UPI:4123..."), so a bank transfer to what reads as a
     * name counts too. Filing it under a shopping category says it was a shop after all.
     */
    fun isPerson(t: Txn): Boolean {
        if (t.isPerson) return true
        if (t.vpa != null || t.utr == null || t.source == Source.MANUAL || t.source == Source.EMI) return false
        if (t.instrument != Instrument.ACCOUNT) return false
        if (t.category in CategoryStore.builtIn && t.category !in sentTo) return false
        val name = clean(t.merchant)
        return isNamed(name) && !isStandIn(name) && nameRx.matches(name) && name.split(' ').size <= 4 &&
            !notSomeone.containsMatchIn(name) && Categorizer.keywordCategory(name) == "Other"
    }

    /** "Unknown" and unnamed cash stand for no one in particular. */
    fun isNamed(merchant: String) =
        !merchant.equals("Unknown", ignoreCase = true) && !merchant.equals("Cash", ignoreCase = true)

    /** Spelling-proof form of a name or UPI handle; null when too short or bare digits to trust. */
    private fun id(name: String): String? {
        if (!isNamed(name)) return null
        val key = clean(name).substringBefore('@').lowercase().filter { it.isLetterOrDigit() }
        return key.takeIf { it.length >= 5 && it.any(Char::isLetter) }
    }

    private fun ids(merchant: String, vpa: String?) = setOfNotNull(id(merchant), vpa?.let(::id))

    fun same(merchantA: String, vpaA: String?, merchantB: String, vpaB: String?): Boolean {
        if (vpaA != null && vpaB != null && vpaA.equals(vpaB, ignoreCase = true)) return true
        if (isNamed(merchantA) && merchantA.equals(merchantB, ignoreCase = true)) return true
        // Two different UPI handles are two payees, however alike the names.
        if (vpaA != null && vpaB != null) return false
        return ids(merchantA, vpaA).any { it in ids(merchantB, vpaB) }
    }

    /**
     * The words of a readable name, or null when there is none: a handle, a number and "Unknown"
     * prove nothing about who was paid.
     */
    private fun words(name: String): Set<String>? {
        if (isStandIn(name) || name.contains('@') || name.any { it.isDigit() }) return null
        return name.lowercase().split(Regex("[^a-z]+")).filter { it.length >= 3 }.toSet().ifEmpty { null }
    }

    /** One word cut short, or one name spelt two ways in English: "manickam" and "manikyam". */
    private fun alike(a: String, b: String): Boolean {
        if (a.startsWith(b) || b.startsWith(a)) return true
        val short = minOf(a.length, b.length)
        return short >= 5 && a[0] == b[0] && distance(a, b) <= (if (short >= 7) 2 else 1)
    }

    /** How many letters must be added, dropped or changed to turn [a] into [b]. */
    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }

    /** Both sides name a readable payee and share no word. */
    fun differ(merchantA: String, vpaA: String?, merchantB: String, vpaB: String?): Boolean {
        if (vpaA != null && vpaB != null) return !vpaA.equals(vpaB, ignoreCase = true)
        val a = words(merchantA) ?: return false
        val b = words(merchantB) ?: return false
        return a.none { x -> b.any { y -> alike(x, y) } }
    }

    /**
     * Surely the same payee: one UPI handle, or every word of the shorter name is in the longer.
     * Sharing "Kumar" is not enough.
     */
    fun surelySame(merchantA: String, vpaA: String?, merchantB: String, vpaB: String?): Boolean {
        if (vpaA != null && vpaB != null) return vpaA.equals(vpaB, ignoreCase = true)
        val a = words(merchantA) ?: return false
        val b = words(merchantB) ?: return false
        val (few, many) = if (a.size <= b.size) a to b else b to a
        return few.all { x -> many.any { y -> alike(x, y) } }
    }

    /** The [count] payees most money went to, each with its payments, however it was spelled. */
    fun top(txns: List<Txn>, names: Map<String, String>, count: Int = 5): List<Pair<String, List<Txn>>> {
        val groups = mutableListOf<MutableList<Txn>>()
        for (t in txns.filter { it.isDebit && !it.excluded }) {
            val group = groups.firstOrNull { g ->
                g.any { it.merchant.equals(t.merchant, ignoreCase = true) || same(it.merchant, it.vpa, t.merchant, t.vpa) } ||
                    label(t, names)?.let { n -> g.any { label(it, names) == n } } == true
            }
            if (group != null) group.add(t) else groups.add(mutableListOf(t))
        }
        return groups.sortedByDescending { g -> g.sumOf { it.amountPaise } }.take(count).map { g ->
            (g.firstNotNullOfOrNull { label(it, names) } ?: clean(g.first().merchant)) to g
        }
    }

    /**
     * How a payee is usually filed: the category most of these payments carry, and the sub-category
     * when at least half of those share one. Being filed at all beats "Other" only on a tie.
     */
    fun usualFiling(list: List<Txn>): Pair<String, String?> {
        val byCategory = list.groupBy { it.category }
        val (category, filed) = byCategory.entries
            .maxWithOrNull(compareBy({ it.value.size }, { it.key != "Other" })) ?: return "Other" to null
        val sub = filed.mapNotNull { it.subCategory }.groupingBy { it }.eachCount().maxByOrNull { it.value }
        return category to sub?.takeIf { it.value * 2 >= filed.size }?.key
    }

    /** The name the user gave this payee, under whichever spelling it was saved. */
    fun label(t: Txn, names: Map<String, String>): String? {
        names[t.vpa ?: t.merchant.lowercase()]?.let { return it }
        val mine = ids(t.merchant, t.vpa)
        return names.entries.firstOrNull { (key, _) ->
            (t.vpa == null || !key.contains('@')) && id(key)?.let { it in mine } == true
        }?.value
    }
}
