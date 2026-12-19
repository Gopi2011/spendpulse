package com.spendpulse.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.spendpulse.SpendApp
import com.spendpulse.data.Source
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val sender = msgs.firstOrNull()?.originatingAddress
        if (!TxnParser.isBankSender(sender)) return          // ignore personal chats
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val parsed = TxnParser.parse(body, sender) ?: return

        val pending = goAsync()
        val repo = (context.applicationContext as SpendApp).repo
        CoroutineScope(Dispatchers.IO).launch {
            try { repo.ingest(parsed, Source.SMS) } finally { pending.finish() }
        }
    }
}
