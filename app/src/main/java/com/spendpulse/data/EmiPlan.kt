package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One running EMI: a big buy spread over months, with its instalments already in the ledger. */
data class Emi(
    val id: String,
    val label: String,
    val monthlyPaise: Long,
    val months: Int,
    val category: String,
    val startYear: Int,
    val startMonth: Int,        // 0-based
    val originalId: Long,       // the one-off charge this came from, so cancelling can restore it
    val matchKey: String?,      // payee handle/name, to spot the bank's monthly auto-debit
    val createdAt: Long,
    val parts: List<EmiPart> = emptyList()   // month by month, for an EMI with interest or charges
)

/**
 * The EMIs the user is running. The instalments themselves are real rows in the ledger (one per
 * month, so every month's total and budget just include them); this store keeps the summary for
 * the "EMIs running" card and for matching the bank's monthly auto-debit. SharedPreferences, so
 * no database schema change.
 */
object EmiPlan {
    private val _all = MutableStateFlow<List<Emi>>(emptyList())
    val all: StateFlow<List<Emi>> = _all
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("emi_plans", Context.MODE_PRIVATE)
        prefs = p
        _all.value = try { decode(p.getString("emis", null)) } catch (_: Throwable) { emptyList() }
    }

    fun add(emi: Emi) { save(_all.value + emi) }
    fun remove(id: String) { save(_all.value.filterNot { it.id == id }) }

    private fun save(list: List<Emi>) {
        _all.value = list
        prefs?.edit()?.putString("emis", encode(list))?.apply()
    }

    private fun encode(list: List<Emi>) = JSONArray(list.map {
        JSONObject()
            .put("id", it.id).put("label", it.label).put("monthly", it.monthlyPaise)
            .put("months", it.months).put("category", it.category)
            .put("sy", it.startYear).put("sm", it.startMonth)
            .put("oid", it.originalId).put("mk", it.matchKey ?: "").put("at", it.createdAt)
            .put("parts", JSONArray(it.parts.map { p -> JSONArray(listOf(p.principal, p.interest, p.extra)) }))
    }).toString()

    private fun decode(s: String?): List<Emi> {
        if (s.isNullOrBlank()) return emptyList()
        val arr = JSONArray(s)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Emi(
                o.getString("id"), o.getString("label"), o.getLong("monthly"), o.getInt("months"),
                o.getString("category").replace("Commute", "Travel"), o.getInt("sy"), o.getInt("sm"), o.optLong("oid", 0),
                o.optString("mk").takeIf { it.isNotEmpty() }, o.optLong("at"),
                o.optJSONArray("parts")?.let { a ->
                    (0 until a.length()).map { k -> a.getJSONArray(k).let { p -> EmiPart(p.getLong(0), p.getLong(1), p.getLong(2)) } }
                }.orEmpty()
            )
        }
    }
}
