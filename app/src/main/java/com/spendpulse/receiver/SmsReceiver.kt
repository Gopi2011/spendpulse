package com.spendpulse.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.spendpulse.SpendApp
import com.spendpulse.data.DueStore
import com.spendpulse.data.EmiFetcher
import com.spendpulse.data.ReviewInbox
import com.spendpulse.data.Source
import com.spendpulse.parser.CardBillParser
import com.spendpulse.parser.EmiAlertParser
import com.spendpulse.parser.SubAlertParser
import com.spendpulse.parser.TxnParser
import com.spendpulse.work.DuesWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val sender = msgs.firstOrNull()?.originatingAddress
        if (!TxnParser.isBankSender(sender)) return          // ignore personal chats
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        com.spendpulse.data.BalanceStore.note(context, body, System.currentTimeMillis())
        com.spendpulse.data.SimStore.note(context, body, intent.getIntExtra("subscription", -1))
        val emi = EmiAlertParser.parse(body, sender)
        if (emi != null) {
            DueStore.load(context)
            EmiFetcher.add(emi, LocalDate.now())
            // A reminder says money will leave; it is not a payment yet.
            if (emi.upcoming) return
        } else {
            val plan = SubAlertParser.parse(body, sender)
            if (plan != null) {
                DueStore.load(context)
                EmiFetcher.add(plan, LocalDate.now())
                if (plan.upcoming) return
            }
        }
        val parsed = TxnParser.parse(body, sender)
        if (parsed == null) {
            TxnParser.skipped(body, sender)?.let {
                ReviewInbox.load(context)
                ReviewInbox.add(it, Source.SMS, System.currentTimeMillis(), ReviewInbox.SKIPPED)
            }
            return
        }

        val billPaid = CardBillParser.parse(body, sender, LocalDate.now())?.let {
            DueStore.load(context)
            DueStore.addBill(it)
        } ?: false

        val pending = goAsync()
        val repo = (context.applicationContext as SpendApp).repo
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repo.ingest(parsed, Source.SMS)
                if (billPaid) DuesWorker.clearPaid(context)
            } finally { pending.finish() }
        }
    }
}
