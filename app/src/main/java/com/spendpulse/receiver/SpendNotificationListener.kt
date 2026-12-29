package com.spendpulse.receiver

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.spendpulse.SpendApp
import com.spendpulse.data.ReviewInbox
import com.spendpulse.data.Source
import com.spendpulse.data.TxnRepository
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SpendNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** When each notification (by its key and text) was last read, to spot the same one posted again. */
    private val seen = HashMap<String, Long>()

    private fun postedBefore(key: String, text: String): Boolean = synchronized(seen) {
        val now = System.currentTimeMillis()
        seen.values.removeAll { now - it > REPOST_MS }
        val id = "$key|$text"
        val again = seen.containsKey(id)
        seen[id] = now
        again
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in TxnParser.appPackages) return   // nothing else is looked at
        // The bundle header that repeats the lines of the notifications beneath it.
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = sbn.notification.extras
        val text = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TEXT)
        ).joinToString(". ")
        if (!TxnParser.readsNotification(sbn.packageName, text)) return
        val parsed = TxnParser.parseNotification(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        )
        if (parsed == null) {
            TxnParser.skipped(text)?.let {
                ReviewInbox.load(applicationContext)
                // The notification's own time, so the same alert posted again is not a new message.
                val at = TxnRepository.alertTime(sbn.notification.`when`, System.currentTimeMillis())
                ReviewInbox.add(it, Source.NOTIFICATION, at, ReviewInbox.SKIPPED)
            }
            return
        }
        // Payment apps re-post one notification as it changes ("Paying...", "Paid"). Same
        // notification, same words, inside a minute: it is the one payment already counted.
        if (postedBefore(sbn.key, text)) return
        val repo = (applicationContext as SpendApp).repo
        // The notification's own time: `seen` is lost when the app is closed, and the same alert
        // posted again after that must land on the payment it already made.
        val at = TxnRepository.alertTime(sbn.notification.`when`, System.currentTimeMillis())
        scope.launch { repo.ingest(parsed, Source.NOTIFICATION, at) }
    }

    private companion object { const val REPOST_MS = 60_000L }
}
