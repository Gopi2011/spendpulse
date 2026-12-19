package com.spendpulse

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.spendpulse.data.AppDatabase
import com.spendpulse.data.Txn
import com.spendpulse.data.TxnRepository
import com.spendpulse.ui.MainActivity
import com.spendpulse.ui.rupees

class SpendApp : Application() {
    val repo: TxnRepository by lazy {
        val db = AppDatabase.get(this)
        TxnRepository(db.dao(), db.ruleDao(), db.budgetDao(), ::notifyNew)
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "New transactions", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Heads-up for every new payment. Amounts are hidden on the lock screen. */
    private fun notifyNew(t: Txn) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val publicView = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_info_details).setContentTitle("New transaction").build()
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle((if (t.isDebit) "Spent " else "Received ") + rupees(t.amountPaise) + (if (t.isDebit) " at " else " from ") + t.merchant)
            .setContentText(t.category)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publicView)
            .setContentIntent(open).setAutoCancel(true).build()
        NotificationManagerCompat.from(this).notify(t.id.toInt(), n)
    }

    companion object { const val CHANNEL = "transactions" }
}
