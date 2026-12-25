package com.spendpulse.data

/**
 * One thing set aside from the salary. With a [category] (and perhaps a [sub] category) the
 * payments filed there count by themselves; without one, payees are linked by hand.
 */
data class PlanItem(val name: String, val paise: Long, val category: String? = null, val sub: String? = null)

/** Which plan line each payment counts toward. Every payment counts once at most. */
object PlanAlloc {
    fun nameOf(category: String, sub: String?) = if (sub == null) category else "$category \u00b7 $sub"

    /** Paid per item name. A hand-made link wins, then the sub category, then the whole category. */
    fun paid(items: List<PlanItem>, spends: List<Txn>, linkOf: (Txn) -> String?): Map<String, Long> {
        val names = items.map { it.name }.toSet()
        val paid = HashMap<String, Long>()
        for (t in spends) {
            val item = linkOf(t)?.takeIf { it in names }
                ?: items.firstOrNull { it.category == t.category && it.sub != null && it.sub == t.subCategory }?.name
                ?: items.firstOrNull { it.category == t.category && it.sub == null }?.name
                ?: continue
            paid[item] = (paid[item] ?: 0L) + t.amountPaise
        }
        return paid
    }

    /** Money the plan still holds for EMIs and subscriptions, so their dues are not taken off twice. */
    fun heldForDues(items: List<PlanItem>, paid: Map<String, Long>): Long =
        items.filter { it.category == "EMI / Loans" || it.category == "Subscriptions" }
            .sumOf { (it.paise - (paid[it.name] ?: 0L)).coerceAtLeast(0L) }

    /** How far the categories have gone past what was set aside for them, taken as a whole each. */
    fun overspent(items: List<PlanItem>, paid: Map<String, Long>): Long =
        items.filter { it.category != null }.groupBy { it.category }.values.sumOf { group ->
            (group.sumOf { paid[it.name] ?: 0L } - group.sumOf { it.paise }).coerceAtLeast(0L)
        }
}
