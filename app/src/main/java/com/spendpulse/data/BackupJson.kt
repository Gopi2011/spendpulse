package com.spendpulse.data

import org.json.JSONArray
import org.json.JSONObject

/** Everything a backup holds. [prefs] is settings file name -> key -> value. */
data class Snapshot(
    val txns: List<Txn>,
    val rules: List<CategoryRule>,
    val budgets: List<Budget>,
    val people: List<PersonLabel>,
    val prefs: Map<String, Map<String, Any>>
)

/** Free of Android so it can be tested. */
object BackupJson {
    private const val FORMAT = 1

    fun encode(s: Snapshot): String = JSONObject()
        .put("format", FORMAT)
        .put("txns", JSONArray().also { a ->
            s.txns.forEach { t ->
                a.put(
                    JSONObject()
                        .put("id", t.id).put("amount", t.amountPaise).put("debit", t.isDebit)
                        .put("merchant", t.merchant).putOpt("account", t.account).putOpt("utr", t.utr)
                        .put("at", t.timestamp).put("category", t.category).put("source", t.source.name)
                        .put("excluded", t.excluded).putOpt("smsId", t.smsId).put("note", t.note)
                        .put("ways", t.splitWays).putOpt("original", t.originalPaise).putOpt("vpa", t.vpa)
                        .put("person", t.isPerson).putOpt("bank", t.bank).put("instrument", t.instrument.name)
                        .putOpt("sub", t.subCategory)
                )
            }
        })
        .put("rules", JSONArray().also { a -> s.rules.forEach { a.put(JSONObject().put("k", it.keyword).put("c", it.category)) } })
        .put("budgets", JSONArray().also { a -> s.budgets.forEach { a.put(JSONObject().put("c", it.category).put("l", it.limitPaise)) } })
        .put("people", JSONArray().also { a -> s.people.forEach { a.put(JSONObject().put("k", it.key).put("n", it.name)) } })
        .put("prefs", JSONObject().also { files ->
            s.prefs.forEach { (file, values) ->
                files.put(file, JSONObject().also { o ->
                    values.forEach { (key, v) ->
                        // Tagged with its type: a Long read back as an Int would crash the reader.
                        val tagged = when (v) {
                            is Boolean -> JSONObject().put("b", v)
                            is Int -> JSONObject().put("i", v)
                            is Long -> JSONObject().put("l", v)
                            is Float -> JSONObject().put("f", v.toDouble())
                            is Set<*> -> JSONObject().put("set", JSONArray().also { a -> v.forEach { a.put(it.toString()) } })
                            else -> JSONObject().put("s", v.toString())
                        }
                        o.put(key, tagged)
                    }
                })
            }
        })
        .toString()

    /** Throws on anything it does not understand, so nothing is replaced by half a backup. */
    fun decode(text: String): Snapshot {
        val root = JSONObject(text)
        require(root.getInt("format") == FORMAT) { "Made by a newer version of the app" }
        fun list(name: String): List<JSONObject> {
            val a = root.getJSONArray(name)
            return (0 until a.length()).map { a.getJSONObject(it) }
        }
        fun JSONObject.text(k: String): String? = if (has(k)) getString(k) else null
        fun JSONObject.number(k: String): Long? = if (has(k)) getLong(k) else null

        val txns = list("txns").map { o ->
            Txn(
                id = o.getLong("id"), amountPaise = o.getLong("amount"), isDebit = o.getBoolean("debit"),
                merchant = o.getString("merchant"), account = o.text("account"), utr = o.text("utr"),
                timestamp = o.getLong("at"), category = o.getString("category"),
                source = Source.valueOf(o.getString("source")), excluded = o.getBoolean("excluded"),
                smsId = o.number("smsId"), note = o.getString("note"), splitWays = o.getInt("ways"),
                originalPaise = o.number("original"), vpa = o.text("vpa"), isPerson = o.getBoolean("person"),
                bank = o.text("bank"), instrument = Instrument.valueOf(o.getString("instrument")),
                subCategory = o.text("sub")
            )
        }
        val files = root.getJSONObject("prefs")
        val prefs = files.keys().asSequence().map { it.toString() }.associateWith { file ->
            val o = files.getJSONObject(file)
            o.keys().asSequence().map { it.toString() }.associateWith { key ->
                val v = o.getJSONObject(key)
                val value: Any = when {
                    v.has("b") -> v.getBoolean("b")
                    v.has("i") -> v.getInt("i")
                    v.has("l") -> v.getLong("l")
                    v.has("f") -> v.getDouble("f").toFloat()
                    v.has("set") -> v.getJSONArray("set").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    else -> v.getString("s")
                }
                value
            }
        }
        return Snapshot(
            txns,
            list("rules").map { CategoryRule(it.getString("k"), it.getString("c")) },
            list("budgets").map { Budget(it.getString("c"), it.getLong("l")) },
            list("people").map { PersonLabel(it.getString("k"), it.getString("n")) },
            prefs
        )
    }
}
