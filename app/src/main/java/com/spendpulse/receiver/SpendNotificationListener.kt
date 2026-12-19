package com.spendpulse.receiver

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.spendpulse.SpendApp
import com.spendpulse.data.Source
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SpendNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in TxnParser.appPackages) return
        val extras = sbn.notification.extras
        val text = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TEXT)
        ).joinToString(". ")
        val parsed = TxnParser.parse(text) ?: return
        val repo = (applicationContext as SpendApp).repo
        scope.launch { repo.ingest(parsed, Source.NOTIFICATION) }
    }
}
