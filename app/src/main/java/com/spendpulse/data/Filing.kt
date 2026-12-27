package com.spendpulse.data

import android.content.Context

/** Which payments to a payee a new category or sub-category is for. */
enum class Reach(val covers: Boolean) { ONE(false), UPCOMING(true), PAST(false), ALL(true) }

/** How new payments to a payee are filed. [since]: older unfiled ones are left as they are. */
data class PayeePin(val merchant: String, val vpa: String?, val category: String, val sub: String?, val since: Long)

/**
 * What the user chose in the "Change which payments?" popup: how each payee's new payments are
 * filed, and the payments filed on their own ("Only this one"), which a wider change later on
 * must not touch. SharedPreferences, so no database schema change.
 */
object Filing {
    data class State(val pins: List<PayeePin> = emptyList(), val own: Set<Long> = emptySet())

    @Volatile var state = State()
        private set
    private var prefs: android.content.SharedPreferences? = null

    @Synchronized
    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("filing", Context.MODE_PRIVATE)
        prefs = p
        state = State(
            p.getString("pins", "").orEmpty().split('\n').mapNotNull(::decode),
            p.getStringSet("own", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        )
    }

    fun pinFor(merchant: String, vpa: String?): PayeePin? =
        if (!Payee.isNamed(merchant) && vpa == null) null
        else state.pins.firstOrNull { Payee.same(merchant, vpa, it.merchant, it.vpa) }

    fun pin(p: PayeePin, own: Set<Long>) =
        set(State(listOf(p) + state.pins.filterNot { Payee.same(p.merchant, p.vpa, it.merchant, it.vpa) }, own))

    /** The category is gone, so new payments that would have had it go to Other. */
    fun dropCategory(name: String) =
        set(state.copy(pins = state.pins.map { if (it.category == name) it.copy(category = "Other", sub = null) else it }))

    @Synchronized
    fun set(next: State) {
        state = next
        prefs?.edit()?.putString("pins", next.pins.joinToString("\n", transform = ::encode))
            ?.putStringSet("own", next.own.map { it.toString() }.toSet())?.apply()
    }

    private fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ')

    internal fun encode(p: PayeePin) =
        listOf(clean(p.merchant), clean(p.vpa), clean(p.category), clean(p.sub), p.since).joinToString("\t")

    internal fun decode(row: String): PayeePin? {
        val f = row.split('\t')
        if (f.size != 5) return null
        return PayeePin(f[0], f[1].ifEmpty { null }, f[2], f[3].ifEmpty { null }, f[4].toLongOrNull() ?: return null)
    }
}

/** One payment about to be refiled, with every saved payment to the same payee, itself included. */
class FilingPlan(val t: Txn, private val same: List<Txn>, private val own: Set<Long>) {
    private fun differing(category: String, sub: String?, reach: Reach) = same.filter {
        it.id != t.id && when (reach) {
            Reach.ONE -> false
            Reach.UPCOMING -> it.timestamp >= t.timestamp
            Reach.PAST -> it.timestamp <= t.timestamp
            Reach.ALL -> true
        } && when {
            it.category != category -> true
            // A new category picked without a sub-category says nothing against the one a payment has.
            sub == null && category != t.category -> false
            else -> it.subCategory != sub
        }
    }

    /** The payments that change. Those filed on their own are left out unless [includeOwn]. */
    fun hits(category: String, sub: String?, reach: Reach, includeOwn: Boolean = false): List<Txn> =
        listOf(t) + differing(category, sub, reach).filter { includeOwn || it.id !in own }

    /** How many are left out because the user filed them on their own. */
    fun keptOwn(category: String, sub: String?, reach: Reach): Int = differing(category, sub, reach).count { it.id in own }
}

/** Everything one change replaced, to put it back. */
class FilingUndo(val before: List<Txn>, val state: Filing.State)
