package com.spendpulse.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.spendpulse.R
import com.spendpulse.data.AppDatabase
import com.spendpulse.data.DueItem
import com.spendpulse.data.DueKind
import com.spendpulse.data.DueStatus
import com.spendpulse.data.DueStore
import com.spendpulse.data.Notice
import com.spendpulse.data.NoticeStore
import com.spendpulse.data.NoticeType
import com.spendpulse.data.EmiPlan
import com.spendpulse.ui.MainActivity
import com.spendpulse.ui.rupees
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Once a day, around 9 in the morning: says when an EMI or renewal is three days off, when it is
 * due, and once more if it is late. Android may run it later than that.
 */
class DuesWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        try {
            val ctx = applicationContext
            DueStore.load(ctx)
            EmiPlan.load(ctx)
            NoticeStore.load(ctx)
            val today = LocalDate.now()
            val items = DueStore.items(DueStore.data.value, EmiPlan.all.value, AppDatabase.get(ctx).dao().allOnce(), today)
            for (item in items) remind(item, today)
        } catch (_: Throwable) {
            // a missed reminder must never retry-loop in the background
        }
        return Result.success()
    }

    private fun remind(item: DueItem, today: LocalDate) {
        val due = item.due
        if (item.status == DueStatus.CANCELLED || item.status == DueStatus.DONE) return
        val period = item.periods.firstOrNull { !it.paid } ?: return
        // Without a due day there is no date to count down to.
        if (due.day <= 0) return
        val days = ChronoUnit.DAYS.between(today, period.date)
        val stage = when {
            days < 0 -> "late"
            days <= 1 -> "now"
            days <= 3 -> "soon"
            else -> return
        }
        if (!NoticeStore.enabled(NoticeType.DUE)) return
        val marks = applicationContext.getSharedPreferences("due_alerts", Context.MODE_PRIVATE)
        val key = "${period.key}|$stage"
        if (marks.getBoolean(key, false)) return

        val whenText = when {
            days < 0L -> "was due ${-days} day${if (days == -1L) "" else "s"} ago"
            days == 0L -> "is due today"
            days == 1L -> "is due tomorrow"
            else -> "is due in $days days"
        }
        val sub = due.kind == DueKind.SUB
        val title = when {
            sub && due.cancelSoon && days >= 0 -> "Cancel ${due.name} before it renews"
            sub && !due.autoRenew && days < 0 -> "${due.name} has expired"
            sub && days == 0L -> "${due.name} renews today"
            sub && days == 1L -> "${due.name} renews tomorrow"
            sub && days > 1 -> "${due.name} renews in $days days"
            sub -> "No payment seen for ${due.name}"
            else -> "${due.name} EMI $whenText"
        }
        NoticeStore.add(
            Notice(
                "due:$key", System.currentTimeMillis(), NoticeType.DUE, title,
                Notice.amount(due.paise) + " \u00b7 " + period.date.dayOfMonth + "/" + period.date.monthValue
            )
        )
        if (notify(period.key, title, rupees(due.paise) + " \u00b7 " + period.date.dayOfMonth + "/" + period.date.monthValue)) {
            marks.edit().putBoolean(key, true).apply()
        }
    }

    private fun notify(periodKey: String, title: String, body: String): Boolean {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "EMI and subscription reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val id = periodKey.hashCode()
        val open = PendingIntent.getActivity(
            ctx, id, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_DUES, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun action(name: String) = PendingIntent.getBroadcast(
            ctx, id, Intent(ctx, DueActionReceiver::class.java).setAction(name).putExtra("key", periodKey).putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicView = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("Payment reminder").build()
        NotificationManagerCompat.from(ctx).notify(
            id,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setColor(0xFF217A57.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(open)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publicView)
                .addAction(0, "Paid", action(DueActionReceiver.PAID))
                .addAction(0, "Remind tomorrow", action(DueActionReceiver.LATER))
                .setAutoCancel(true)
                .build()
        )
        return true
    }

    companion object {
        private const val CHANNEL = "dues"
        private const val WORK = "dues-check"

        /** Takes down the reminders of EMIs that a card bill has just paid. */
        suspend fun clearPaid(ctx: Context) {
            try {
                EmiPlan.load(ctx)
                DueStore.items(DueStore.data.value, EmiPlan.all.value, AppDatabase.get(ctx).dao().allOnce(), LocalDate.now())
                    .flatMap { it.periods }.filter { it.bill != null && it.paid }
                    .forEach { NotificationManagerCompat.from(ctx).cancel(it.key.hashCode()) }
            } catch (_: Exception) {
            }
        }

        /** Safe to call on every launch: the existing schedule is kept. */
        fun schedule(ctx: Context) {
            try {
                val now = LocalDateTime.now()
                var next = now.toLocalDate().atTime(9, 0)
                if (!next.isAfter(now)) next = next.plusDays(1)
                WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                    WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<DuesWorker>(1, TimeUnit.DAYS)
                        .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                        .build()
                )
            } catch (_: Throwable) {
            }
        }
    }
}

/** The two buttons on a reminder. */
class DueActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        when (intent.action) {
            PAID -> { DueStore.load(context); DueStore.setPaid(key, true) }
            // Forget that this one was sent, so the next daily check says it again.
            LATER -> {
                val marks = context.getSharedPreferences("due_alerts", Context.MODE_PRIVATE)
                val edit = marks.edit()
                marks.all.keys.filter { it.startsWith("$key|") }.forEach { edit.remove(it) }
                edit.apply()
            }
        }
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra("id", 0))
    }

    companion object {
        const val PAID = "com.spendpulse.DUE_PAID"
        const val LATER = "com.spendpulse.DUE_LATER"
    }
}
