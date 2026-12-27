package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Payees the user has said are their own accounts: their SBI savings, their own UPI handle,
 * a wallet in their name. Money moving to or from one of these is not spending, so every
 * such payment is left out of the totals, now and when new ones arrive.
 *
 * Pairing a debit with a matching credit catches many self-transfers on its own, but only
 * when both banks send an alert inside fifteen minutes. One tap on a payee covers the rest.
 *
 * Kept in SharedPreferences, so marking one never touches the database schema.
 */
object OwnAccounts {
    private val _keys = MutableStateFlow<Set<String>>(emptySet())
    val keys: StateFlow<Set<String>> = _keys
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("own_accounts", Context.MODE_PRIVATE)
        prefs = p
        noted = p.getStringSet("noted", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        _keys.value = p.getStringSet("keys", emptySet()).orEmpty().map { it.lowercase() }.toSet()
    }

    /** What identifies a payee: the UPI handle when there is one, else the name on the alert. */
    fun keyOf(t: Txn): String = (t.vpa ?: t.merchant).trim().lowercase()

    /** Whether a payment belongs to the payee marked by [key], matched as the database does it. */
    fun holds(key: String, t: Txn): Boolean = t.vpa.equals(key, ignoreCase = true) || t.merchant.equals(key, ignoreCase = true)

    /** Payments that had a note of the user's own when their payee was marked, to count again if it is undone. */
    val remembered: Set<Long> get() = noted
    private var noted: Set<Long> = emptySet()

    fun remember(ids: List<Long>) = keep(noted + ids)
    fun forget(ids: List<Long>) = keep(noted - ids.toSet())

    private fun keep(ids: Set<Long>) {
        noted = ids
        prefs?.edit()?.putStringSet("noted", ids.map { it.toString() }.toSet())?.apply()
    }

    fun isOwn(t: Txn): Boolean = keyOf(t) in _keys.value

    fun add(key: String) {
        val k = key.trim().lowercase()
        if (k.isEmpty() || k == "unknown") return
        val next = _keys.value + k
        _keys.value = next
        prefs?.edit()?.putStringSet("keys", next)?.apply()
    }

    fun remove(key: String) {
        val next = _keys.value - key.trim().lowercase()
        _keys.value = next
        prefs?.edit()?.putStringSet("keys", next)?.apply()
    }
}
