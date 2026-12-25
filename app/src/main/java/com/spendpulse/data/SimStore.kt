package com.spendpulse.data

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Which SIM each account or card number's bank SMS arrive on. Belongs to this phone only. */
object SimStore {
    private const val FILE = "card_sims"
    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow<Map<String, Int>>(emptyMap())
    val all: StateFlow<Map<String, Int>> = state

    @Synchronized
    fun load(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        state.value = p.all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()
    }

    /** A new message only fills a gap, so one odd alert cannot move a card to the other SIM. */
    @Synchronized
    fun note(ctx: Context, body: String, sim: Int) {
        if (sim < 0) return
        val last4 = TxnParser.accountOf(body) ?: return
        if (prefs == null) load(ctx)
        if (last4 in state.value) return
        prefs?.edit()?.putInt(last4, sim)?.apply()
        state.value = state.value + (last4 to sim)
    }

    /** One time: each number goes to the SIM most of its messages in the past year came to. */
    @Synchronized
    fun scanOnce(ctx: Context) {
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return
            val app = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
            if (app.getBoolean("sims_scanned", false)) return
            if (prefs == null) load(ctx)
            val seen = HashMap<String, HashMap<Int, Int>>()
            val since = System.currentTimeMillis() - 365L * 86_400_000L
            ctx.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.SUBSCRIPTION_ID),
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (!TxnParser.isBankSender(c.getString(0))) continue
                    val last4 = TxnParser.accountOf(c.getString(1) ?: continue) ?: continue
                    if (c.isNull(2) || c.getInt(2) < 0) continue
                    val counts = seen.getOrPut(last4) { HashMap() }
                    counts[c.getInt(2)] = (counts[c.getInt(2)] ?: 0) + 1
                }
                val found = seen.mapValues { (_, counts) -> counts.maxByOrNull { it.value }!!.key }
                prefs?.edit()?.apply { found.forEach { (k, v) -> putInt(k, v) } }?.apply()
                state.value = state.value + found
                app.edit().putBoolean("sims_scanned", true).apply()
            }
        } catch (_: Throwable) {
        }
    }
}
