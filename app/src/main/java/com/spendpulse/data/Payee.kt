package com.spendpulse.data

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

    /** The name the user gave this payee, under whichever spelling it was saved. */
    fun label(t: Txn, names: Map<String, String>): String? {
        names[t.vpa ?: t.merchant.lowercase()]?.let { return it }
        val mine = ids(t.merchant, t.vpa)
        return names.entries.firstOrNull { (key, _) ->
            (t.vpa == null || !key.contains('@')) && id(key)?.let { it in mine } == true
        }?.value
    }
}
