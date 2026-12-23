package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Extra details for an EMI made from a purchase: its due day and bank. */
data class EmiMeta(val day: Int = 0, val bank: String? = null, val trackFrom: Int = 0)

data class DueData(
    val dues: List<Due> = emptyList(),               // added by hand
    val paid: Map<String, Boolean> = emptyMap(),     // "dueId|month" -> what the person said
    val meta: Map<String, EmiMeta> = emptyMap(),
    val dismissed: Set<String> = emptySet()          // fetched EMIs the person removed
)

/** SharedPreferences, so no database schema change. */
object DueStore {
    private val _data = MutableStateFlow(DueData())
    val data: StateFlow<DueData> = _data
    private var prefs: android.content.SharedPreferences? = null

    @Synchronized
    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("dues", Context.MODE_PRIVATE)
        prefs = p
        _data.value = try { decode(p.getString("data", null)) } catch (_: Throwable) { DueData() }
    }

    fun put(due: Due) = save(_data.value.copy(dues = _data.value.dues.filterNot { it.id == due.id } + due))
    fun remove(id: String) = save(
        _data.value.copy(
            dues = _data.value.dues.filterNot { it.id == id },
            paid = _data.value.paid.filterKeys { !it.startsWith("$id|") },
            meta = _data.value.meta - id,
            dismissed = if (id.startsWith("sms:")) _data.value.dismissed + id else _data.value.dismissed
        )
    )
    fun setPaid(key: String, paid: Boolean) = save(_data.value.copy(paid = _data.value.paid + (key to paid)))
    fun setMeta(emiId: String, meta: EmiMeta) = save(_data.value.copy(meta = _data.value.meta + (emiId to meta)))

    /** Everything owed, from both kinds of EMI and the subscriptions, matched against the ledger. */
    fun items(data: DueData, emis: List<Emi>, txns: List<Txn>, today: LocalDate): List<DueItem> {
        val now = DueMath.monthIndex(today)
        val zone = ZoneId.systemDefault()
        val pays = txns.asSequence()
            .filter {
                it.isDebit && it.source != Source.EMI &&
                    // The bank's own auto-debit for a split purchase is left out of spending, but it is the proof of payment.
                    (!it.excluded || it.note.startsWith("EMI instalment"))
            }
            .map { Pay(it.id, it.amountPaise, Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate(), it.merchant + " " + it.vpa.orEmpty(), it.bank) }
            .toList()
        val byId = txns.associateBy { it.id }
        val split = emis.map { e ->
            val m = data.meta[e.id] ?: EmiMeta()
            Due(
                id = e.id, kind = DueKind.EMI, name = e.label, paise = e.monthlyPaise,
                day = m.day, first = e.startYear * 12 + e.startMonth, count = e.months,
                trackFrom = if (m.day == 0 || m.trackFrom == 0) now else m.trackFrom,
                bank = m.bank ?: byId[e.originalId]?.bank, fromPurchase = true
            )
        }
        val used = mutableSetOf<Long>()
        return (split + data.dues)
            .map { d -> d to DueMath.periods(d, pays, data.paid, today, used) }
            .filter { it.second.isNotEmpty() }
            .map { (d, p) -> DueMath.item(d, p, today) }
            .sortedBy { it.period.date }
    }

    private fun save(d: DueData) {
        _data.value = d
        prefs?.edit()?.putString("data", encode(d))?.apply()
    }

    private fun encode(d: DueData): String = JSONObject()
        .put("dues", JSONArray(d.dues.map {
            JSONObject()
                .put("id", it.id).put("kind", it.kind.name).put("name", it.name).put("paise", it.paise)
                .put("day", it.day).put("first", it.first).put("every", it.everyMonths).put("count", it.count)
                .put("from", it.trackFrom).put("bank", it.bank ?: "").put("auto", it.autoRenew)
                .put("off", it.cancelled).put("soon", it.cancelSoon)
        }))
        .put("dismissed", JSONArray(d.dismissed.toList()))
        .put("paid", JSONObject().apply { d.paid.forEach { (k, v) -> put(k, v) } })
        .put("meta", JSONObject().apply {
            d.meta.forEach { (k, v) -> put(k, JSONObject().put("day", v.day).put("bank", v.bank ?: "").put("from", v.trackFrom)) }
        })
        .toString()

    private fun decode(s: String?): DueData {
        if (s.isNullOrBlank()) return DueData()
        val root = JSONObject(s)
        val arr = root.optJSONArray("dues") ?: JSONArray()
        val dues = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Due(
                id = o.getString("id"), kind = DueKind.valueOf(o.getString("kind")), name = o.getString("name"),
                paise = o.getLong("paise"), day = o.getInt("day"), first = o.getInt("first"),
                everyMonths = o.optInt("every", 1), count = o.optInt("count", 0), trackFrom = o.optInt("from", o.getInt("first")),
                bank = o.optString("bank").takeIf { it.isNotEmpty() }, autoRenew = o.optBoolean("auto", true),
                cancelled = o.optBoolean("off"), cancelSoon = o.optBoolean("soon")
            )
        }
        val paid = root.optJSONObject("paid")?.let { o -> o.keys().asSequence().associateWith { o.getBoolean(it) } } ?: emptyMap()
        val meta = root.optJSONObject("meta")?.let { o ->
            o.keys().asSequence().associateWith { k ->
                val m = o.getJSONObject(k)
                EmiMeta(m.optInt("day"), m.optString("bank").takeIf { it.isNotEmpty() }, m.optInt("from"))
            }
        } ?: emptyMap()
        val gone = root.optJSONArray("dismissed")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        return DueData(dues, paid, meta, gone)
    }
}
