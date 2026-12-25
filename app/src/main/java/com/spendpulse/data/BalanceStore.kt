package com.spendpulse.data

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.spendpulse.parser.BalanceParser
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The last balance each account's bank SMS stated, and when it arrived. Stays on the phone. */
object BalanceStore {
    data class Saved(val paise: Long, val at: Long)

    private const val FILE = "balances"
    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow<Map<String, Saved>>(emptyMap())
    val all: StateFlow<Map<String, Saved>> = state

    /** A credit card's remaining limit and a bank account's balance are kept apart. */
    fun key(last4: String, isLimit: Boolean) = last4 + if (isLimit) "|limit" else "|balance"

    @Synchronized
    fun load(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        state.value = p.all.mapNotNull { (k, v) ->
            val parts = (v as? String)?.split(':') ?: return@mapNotNull null
            val paise = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val at = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            k to Saved(paise, at)
        }.toMap()
    }

    /** Keeps what [body] states, unless a newer message has already been read. */
    @Synchronized
    fun note(ctx: Context, body: String, at: Long) {
        val found = BalanceParser.parse(body) ?: return
        if (prefs == null) load(ctx)
        val k = key(found.account, found.isLimit)
        val old = state.value[k]
        if (old != null && old.at >= at) return
        prefs?.edit()?.putString(k, "${found.paise}:$at")?.apply()
        state.value = state.value + (k to Saved(found.paise, at))
    }

    /** One time: picks up balances from the last 90 days of bank SMS. */
    fun scanOnce(ctx: Context) {
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return
            val app = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
            if (app.getBoolean("balances_scanned", false)) return
            val since = System.currentTimeMillis() - 90L * 86_400_000L
            ctx.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    if (!TxnParser.isBankSender(c.getString(0))) continue
                    note(ctx, c.getString(1) ?: continue, c.getLong(2))
                }
                app.edit().putBoolean("balances_scanned", true).apply()
            }
        } catch (_: Throwable) {
        }
    }
}
