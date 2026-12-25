package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * The payday plan. Income (0 means "use what arrived this month"), the set-asides, and which
 * payees pay each set-aside. Linking a payee once (the landlord's UPI handle, Amma's number,
 * Groww) makes every payment to them count toward that line, this month and every month,
 * so the plan ticks itself off without being told again.
 *
 * Kept in SharedPreferences like OwnAccounts, so it never touches the database schema.
 */
data class Plan(
    val incomePaise: Long = 0,
    val items: List<PlanItem> = emptyList(),
    val links: Map<String, String> = emptyMap()     // payee key -> item name
)

object MoneyPlan {
    private val _plan = MutableStateFlow(Plan())
    val plan: StateFlow<Plan> = _plan
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("money_plan", Context.MODE_PRIVATE)
        prefs = p
        _plan.value = try { decode(p.getString("plan", null)) } catch (_: Throwable) { Plan() }
    }

    fun save(plan: Plan) {
        // Drop links to set-asides that no longer exist.
        val names = plan.items.map { it.name }.toSet()
        val clean = plan.copy(links = plan.links.filterValues { it in names })
        _plan.value = clean
        prefs?.edit()?.putString("plan", encode(clean))?.apply()
    }

    /** Payments to this payee now count toward [item]; null unlinks. */
    fun link(t: Txn, item: String?) {
        val key = OwnAccounts.keyOf(t)
        if (key == "unknown") return
        val p = _plan.value
        save(p.copy(links = if (item == null) p.links - key else p.links + (key to item)))
    }

    fun itemFor(t: Txn): String? = _plan.value.links[OwnAccounts.keyOf(t)]

    private fun encode(p: Plan): String = JSONObject()
        .put("income", p.incomePaise)
        .put("items", JSONArray(p.items.map { JSONObject().put("name", it.name).put("paise", it.paise).putOpt("category", it.category).putOpt("sub", it.sub) }))
        .put("links", JSONObject(p.links))
        .toString()

    private fun decode(s: String?): Plan {
        if (s.isNullOrBlank()) return Plan()
        val o = JSONObject(s)
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = (0 until arr.length()).map { i ->
            val it = arr.getJSONObject(i); PlanItem(
                it.getString("name"), it.getLong("paise"),
                it.optString("category").ifEmpty { null }, it.optString("sub").ifEmpty { null }
            )
        }
        val lo = o.optJSONObject("links") ?: JSONObject()
        val links = lo.keys().asSequence().associateWith { lo.getString(it) }
        return Plan(o.optLong("income", 0), items, links)
    }
}

/** Pairs the user said are two real payments, so "Charged twice?" stops asking about them. */
object NotDuplicates {
    private val _pairs = MutableStateFlow<Set<String>>(emptySet())
    val pairs: StateFlow<Set<String>> = _pairs
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("not_duplicates", Context.MODE_PRIVATE)
        prefs = p
        _pairs.value = p.getStringSet("pairs", emptySet()).orEmpty()
    }

    fun keyOf(a: Long, b: Long) = "${minOf(a, b)}-${maxOf(a, b)}"

    fun add(a: Long, b: Long) {
        val next = _pairs.value + keyOf(a, b)
        _pairs.value = next
        prefs?.edit()?.putStringSet("pairs", next)?.apply()
    }
}
