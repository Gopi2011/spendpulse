package com.spendpulse.work

import android.app.PendingIntent
import android.content.Intent
import com.spendpulse.ui.MainActivity
import com.spendpulse.R
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.spendpulse.data.AppDatabase
import com.spendpulse.data.Notice
import com.spendpulse.data.NoticeStore
import com.spendpulse.data.NoticeType
import com.spendpulse.data.SUB_BUDGET
import com.spendpulse.data.subBudgetKey
import com.spendpulse.ui.rupees
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * A budget you only find out about by opening the app is not much of a budget. Says something
 * when a category crosses 80% and again when it goes over, at most once each per month per
 * category so it never nags. Run after every new payment, and once a day as a safety net.
 */
object BudgetAlerts {
    private const val CHANNEL = "budgets"

    suspend fun check(ctx: Context) {
        try {
            val db = AppDatabase.get(ctx)
            val budgets = db.budgetDao().all().first()
            if (budgets.isEmpty()) return

            NoticeStore.load(ctx)
            com.spendpulse.data.MonthCycle.load(ctx)
            com.spendpulse.data.MoneyPlan.load(ctx)
            com.spendpulse.data.MonthCycle.followSalary(ctx, db.dao().allOnce(), com.spendpulse.data.MoneyPlan.plan.value.incomePaise)
            val (monthStart, monthEnd) = com.spendpulse.data.MonthCycle.range(0)

            val spent = db.dao().allOnce()
                // Instalments of an EMI are already saved for the months ahead, so the month's end matters too.
                .filter { it.isDebit && !it.excluded && it.timestamp in monthStart until monthEnd }
            val total = spent.sumOf { it.amountPaise }
            val byCategory = spent.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amountPaise } }

            val bySub = spent.filter { it.subCategory != null }
                .groupBy { subBudgetKey(it.category, it.subCategory!!) }
                .mapValues { (_, l) -> l.sumOf { it.amountPaise } }

            val marks = ctx.getSharedPreferences("budget_alerts", Context.MODE_PRIVATE)
            val monthKey = com.spendpulse.data.MonthCycle.date(monthStart).let { "${it.year}-${it.monthValue - 1}" }

            for (b in budgets) {
                if (b.limitPaise <= 0) continue
                val used = if (b.category == "Total") total else byCategory[b.category] ?: bySub[b.category] ?: 0L
                val share = used.toDouble() / b.limitPaise
                val stage = when {
                    share >= 1.0 -> "over"
                    share >= 0.8 -> "near"
                    else -> null
                } ?: continue

                val key = "$monthKey|${b.category}|$stage"
                if (marks.getBoolean(key, false)) continue
                marks.edit().putBoolean(key, true).apply()

                val name = if (b.category == "Total") "this month" else b.category.replace("$SUB_BUDGET", " \u00b7 ")
                if (!NoticeStore.enabled(NoticeType.BUDGET)) continue
                NoticeStore.add(
                    Notice(
                        "budget:$key", System.currentTimeMillis(), NoticeType.BUDGET,
                        if (stage == "over") "Over budget on $name" else "80% of your $name budget",
                        Notice.amount(used) + " of " + Notice.amount(b.limitPaise)
                    )
                )
                notify(
                    ctx, id = key.hashCode(),
                    title = if (stage == "over") "Over budget on $name" else "80% of your $name budget",
                    body = rupees(used) + " of " + rupees(b.limitPaise),
                    percent = (share * 100).toInt().coerceAtMost(100)
                )
            }
            return
        } catch (_: Throwable) {
            // a missed alert must never break anything
        }
    }

    private fun notify(ctx: Context, id: Int, title: String, body: String, percent: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        NotificationManagerCompat.from(ctx).notify(
            id,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setColor(0xFF217A57.toInt())
                .setLargeIcon(android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_dark))
                .setContentTitle(title)
                .setContentText(body)
                // A bar shows how much of the budget is gone without reading the figures.
                .setProgress(100, percent, false)
                .setContentIntent(
                    PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                )
                .setAutoCancel(true)
                .build()
        )
    }
}

class BudgetWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        BudgetAlerts.check(applicationContext)
        return Result.success()   // a missed alert must never retry-loop in the background
    }

    companion object {
        private const val WORK = "budget-check"

        /** Safe to call on every launch: the existing schedule is kept. */
        fun schedule(ctx: Context) {
            try {
                WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                    WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<BudgetWorker>(1, TimeUnit.DAYS).build()
                )
            } catch (_: Throwable) {
            }
        }
    }
}
