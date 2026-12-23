package com.spendpulse.data

import android.content.Context
import org.json.JSONObject

/**
 * Scan-and-pay parks the chosen category and note here, keyed by the payee's UPI handle, at the
 * moment the user taps Pay. The payment itself lands seconds later as a bank or UPI-app alert;
 * ingest looks here by handle and applies the label, so the payment arrives already sorted.
 * One label per handle, dropped once used or after a day. SharedPreferences, no schema change.
 */
object PendingLabels {
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("pending_labels", Context.MODE_PRIVATE)
    }

    fun set(vpa: String, category: String, note: String) {
        val p = prefs ?: return
        val o = JSONObject().put("c", category).put("n", note).put("t", System.currentTimeMillis())
        p.edit().putString(vpa.lowercase(), o.toString()).apply()
    }

    data class Label(val category: String, val note: String)

    /** Returns and removes the label for this handle, if one was set in the last day. */
    fun take(vpa: String?): Label? {
        val p = prefs ?: return null
        val key = vpa?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val s = p.getString(key, null) ?: return null
        p.edit().remove(key).apply()
        return try {
            val o = JSONObject(s)
            if (System.currentTimeMillis() - o.optLong("t") > 86_400_000L) null
            else Label(o.getString("c").replace("Commute", "Travel"), o.optString("n"))
        } catch (_: Throwable) { null }
    }
}
