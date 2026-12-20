package com.spendpulse

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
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
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the last crash on disk so the next launch can show it. A phone gives us no other way
 * to see a stack trace without a computer and USB debugging.
 */
object CrashLog {
    private const val FILE = "last-crash.txt"
    fun file(ctx: Context) = File(ctx.filesDir, FILE)
    fun read(ctx: Context): String? = try {
        val f = file(ctx)
        if (f.exists()) f.readText() else null
    } catch (_: Throwable) { null }
    fun clear(ctx: Context) { try { file(ctx).delete() } catch (_: Throwable) {} }

    fun install(ctx: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                file(ctx).writeText(
                    buildString {
                        appendLine("SpendPulse crash")
                        appendLine("${Build.MANUFACTURER} ${Build.MODEL}")
                        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        appendLine("thread: ${thread.name}")
                        appendLine()
                        append(trace)
                    }
                )
            } catch (_: Throwable) {
                // never let the reporter hide the real crash
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

class SpendApp : Application() {
    val repo: TxnRepository by lazy {
        val db = AppDatabase.get(this)
        TxnRepository(db.dao(), db.ruleDao(), db.budgetDao(), db.personDao(), ::notifyNew)
    }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)          // first, so it catches everything after it
        // Loaded here, not in the activity: an SMS can arrive with no screen open, and the
        // receiver must already know which payees are the user's own accounts.
        try { com.spendpulse.data.OwnAccounts.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.CategoryStore.load(this) } catch (_: Throwable) {}
        try {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, "New transactions", NotificationManager.IMPORTANCE_DEFAULT)
            )
        } catch (_: Throwable) {
        }
        // Budgets are checked once a day in the background, so an overrun reaches you
        // without having to open the app.
        com.spendpulse.work.BudgetWorker.schedule(this)
    }

    /** Heads-up for every new payment. Amounts are hidden on the lock screen. */
    private fun notifyNew(t: Txn) {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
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
        } catch (_: Throwable) {
        }
    }

    companion object { const val CHANNEL = "transactions" }
}
