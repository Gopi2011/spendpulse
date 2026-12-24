package com.spendpulse.data

import android.content.Context

/**
 * What the user has deleted, so "Scan old messages" does not put it back. Only the facts needed
 * to recognise the message again. SharedPreferences, so no database schema change.
 */
object DeletedTxns {
    private const val MAX = 500
    private var entries: List<String> = emptyList()
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("deleted_txns", Context.MODE_PRIVATE)
        prefs = p
        entries = p.getString("rows", "").orEmpty().split('\n').filter { it.isNotEmpty() }
    }

    fun add(t: Txn) {
        val row = listOf(t.originalPaise ?: t.amountPaise, t.isDebit, t.timestamp, t.utr.orEmpty(), t.smsId ?: "")
            .joinToString("|")
        entries = (entries + row).takeLast(MAX)
        prefs?.edit()?.putString("rows", entries.joinToString("\n"))?.apply()
    }

    /** Same inbox message, same reference, or the same amount and direction within [windowMs]. */
    fun matches(paise: Long, isDebit: Boolean, utr: String?, smsId: Long?, at: Long, windowMs: Long): Boolean =
        entries.any { row ->
            val f = row.split('|')
            if (f.size < 5) return@any false
            val oldUtr = f[3].ifEmpty { null }
            when {
                smsId != null && f[4] == smsId.toString() -> true
                f[1] != isDebit.toString() -> false
                utr != null && oldUtr != null -> utr == oldUtr
                else -> f[0] == paise.toString() && kotlin.math.abs((f[2].toLongOrNull() ?: 0L) - at) <= windowMs
            }
        }

    /** For tests. */
    fun clear() { entries = emptyList() }
}
