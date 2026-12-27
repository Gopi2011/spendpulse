package com.spendpulse

import com.spendpulse.R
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
import com.spendpulse.data.Notice
import com.spendpulse.data.NoticeStore
import com.spendpulse.data.NoticeType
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
        try { com.spendpulse.data.DeletedTxns.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.ReviewInbox.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.Filing.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.NoticeStore.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.CategoryStore.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.BalanceStore.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.SimStore.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.MoneyPlan.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.MonthCycle.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.NotDuplicates.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.PendingLabels.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.EmiPlan.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.data.DueStore.load(this) } catch (_: Throwable) {}
        try { com.spendpulse.ui.AmountMask.load(this) } catch (_: Throwable) {}
        try {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, "New transactions", NotificationManager.IMPORTANCE_DEFAULT)
            )
        } catch (_: Throwable) {
        }
        Thread {
            try { kotlinx.coroutines.runBlocking { repo.mergeCommuteIntoTravel() } } catch (_: Throwable) {}
            try { kotlinx.coroutines.runBlocking { com.spendpulse.data.SmsImporter.nameUnknowns(this@SpendApp, repo) } } catch (_: Throwable) {}
            try { kotlinx.coroutines.runBlocking { repo.fillFromKnownPayees() } } catch (_: Throwable) {}
            try { kotlinx.coroutines.runBlocking { com.spendpulse.data.SmsImporter.removeLedgerEntries(this@SpendApp, repo) } } catch (_: Throwable) {}
            joinSavedCopiesOnce()
        }.apply { isDaemon = true }.start()
        // Budgets are checked once a day in the background, so an overrun reaches you
        // without having to open the app.
        com.spendpulse.work.BudgetWorker.schedule(this)
        com.spendpulse.work.DuesWorker.schedule(this)
        // App health for the admin page, on its own thread so start-up never waits on it.
        Thread {
            val count = try { AppDatabase.get(this).dao().countBlocking() } catch (_: Throwable) { -1 }
            Telemetry.report(this, count)
        }.apply { isDaemon = true }.start()
    }

    /** One time: joins payments that earlier versions saved twice, from the SMS and from the UPI app. */
    private fun joinSavedCopiesOnce() {
        try {
            val prefs = getSharedPreferences("app", Context.MODE_PRIVATE)
            if (prefs.getBoolean("copies_joined", false)) return
            kotlinx.coroutines.runBlocking { repo.joinSavedCopies(com.spendpulse.data.NotDuplicates.pairs.value) }
            prefs.edit().putBoolean("copies_joined", true).apply()
        } catch (_: Throwable) {
        }
    }

    /** Heads-up for every new payment. Amounts are hidden on the lock screen. */
    private fun notifyNew(t: Txn) {
        try {
            // Listed in the app first, so it is there even when phone notifications are refused.
            val type = when {
                !t.isDebit -> NoticeType.RECEIVED
                // With that switch off it is still a payment made, and listed as one.
                t.category == "Other" && !t.excluded && NoticeStore.enabled(NoticeType.CATEGORY) -> NoticeType.CATEGORY
                else -> NoticeType.PAID
            }
            val shown = NoticeStore.enabled(type)
            NoticeStore.add(
                Notice(
                    "txn:${t.id}", System.currentTimeMillis(), type,
                    (if (t.isDebit) "Spent " else "Received ") + Notice.amount(t.amountPaise) + (if (t.isDebit) " at " else " from ") + t.merchant,
                    if (type == NoticeType.CATEGORY) "Tap to pick a category" else t.category, t.id
                )
            )
            // Budgets have their own switch, so they are checked whatever this one says.
            checkBudgets()
            if (!shown) return
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val publicView = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle("New transaction").build()
            val n = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setColor(0xFF217A57.toInt())
                .setLargeIcon(android.graphics.BitmapFactory.decodeResource(this.resources, R.drawable.logo_dark))
                .setContentTitle((if (t.isDebit) "Spent " else "Received ") + rupees(t.amountPaise) + (if (t.isDebit) " at " else " from ") + t.merchant)
                .setContentText(t.category)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publicView)
                .setContentIntent(open).setAutoCancel(true).build()
            NotificationManagerCompat.from(this).notify(t.id.toInt(), n)
            salaryNudge(t)
        } catch (_: Throwable) {
        }
    }

    /** Says so as soon as a payment crosses a budget, without waiting for the daily check. */
    fun checkBudgets() {
        Thread {
            try { kotlinx.coroutines.runBlocking { com.spendpulse.work.BudgetAlerts.check(this@SpendApp) } } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()
    }

    /**
     * A big credit while a payday plan exists: one more notification with the plan's numbers,
     * so the split happens on payday rather than when the money has already gone.
     */
    private fun salaryNudge(t: Txn) {
        val plan = com.spendpulse.data.MoneyPlan.plan.value
        if (t.isDebit || t.excluded || plan.items.isEmpty() || t.amountPaise < 10_000_00L) return
        val income = if (plan.incomePaise > 0) plan.incomePaise else t.amountPaise
        val setAside = plan.items.sumOf { it.paise }
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setColor(0xFF217A57.toInt())
                .setLargeIcon(android.graphics.BitmapFactory.decodeResource(this.resources, R.drawable.logo_dark))
            .setContentTitle("Payday: " + rupees(t.amountPaise) + " arrived")
            .setContentText("Set aside " + rupees(setAside) + " first. " + rupees((income - setAside).coerceAtLeast(0)) + " is yours to spend this month.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                plan.items.joinToString("\n") { it.name + ": " + rupees(it.paise) } +
                    "\n" + rupees((income - setAside).coerceAtLeast(0)) + " free to spend this month."
            ))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build()
        NotificationManagerCompat.from(this).notify(-1 - t.id.toInt(), n)
    }

    companion object { const val CHANNEL = "transactions" }
}
