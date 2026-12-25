package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** [carryFrom] is the epoch day of the first month whose leftover is carried; null means off. */
data class MonthSettings(
    val startDay: Int = 1,
    val carryFrom: Long? = null,
    /** The month starts on the day the last salary arrived. */
    val auto: Boolean = false,
    val salarySeen: Boolean = false
)

/** Money in, as the salary search sees it. */
data class Credit(val at: Long, val paise: Long, val markedSalary: Boolean)

/** One payment as the carry-forward sum sees it. */
data class CarryItem(val at: Long, val paise: Long, val isDebit: Boolean)

/**
 * The app's month. By default the calendar month; with a salary day of 26 it runs from the 26th
 * to the 25th and is named after the month it ends in.
 */
object MonthCycle {
    val settings = MutableStateFlow(MonthSettings())
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("month_cycle", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = prefs(ctx)
        settings.value = MonthSettings(
            p.getInt("start_day", 1).coerceIn(1, 31),
            if (p.contains("carry_from")) p.getLong("carry_from", 0L) else null,
            p.getBoolean("auto", false),
            p.getBoolean("salary_seen", false)
        )
    }

    fun setStartDay(ctx: Context, day: Int) {
        val d = day.coerceIn(1, 31)
        prefs(ctx).edit().putInt("start_day", d).putBoolean("auto", false).apply()
        settings.value = settings.value.copy(startDay = d, auto = false)
    }

    fun setAuto(ctx: Context) {
        prefs(ctx).edit().putBoolean("auto", true).putBoolean("salary_seen", false).apply()
        settings.value = settings.value.copy(auto = true, salarySeen = false)
    }

    /** In automatic mode, moves the start day to the day of the latest salary. */
    fun followSalary(ctx: Context, txns: List<Txn>, incomePaise: Long) {
        val now = settings.value
        if (!now.auto) return
        val found = latestSalary(
            txns.filter { !it.isDebit && !it.excluded }.map {
                Credit(it.timestamp, it.amountPaise, it.category == "Income" && it.subCategory == "Salary")
            },
            incomePaise
        ) ?: return
        val day = found.dayOfMonth
        if (day == now.startDay && now.salarySeen) return
        prefs(ctx).edit().putInt("start_day", day).putBoolean("salary_seen", true).apply()
        settings.value = now.copy(startDay = day, salarySeen = true)
    }

    /**
     * The date of the newest salary: a payment marked Income > Salary. With none marked, one of at
     * least 80% of the monthly income the user entered. Otherwise nothing, rather than a guess.
     */
    fun latestSalary(credits: List<Credit>, incomePaise: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val hit = credits.filter { it.markedSalary }.maxByOrNull { it.at }
            ?: credits.filter { incomePaise > 0 && it.paise >= incomePaise * 8 / 10 }.maxByOrNull { it.at }
        return hit?.let { date(it.at, zone) }
    }

    /** Turning it on starts with last month, so this month already shows what was left. */
    fun setCarry(ctx: Context, on: Boolean) {
        val from = if (on) start(-1, LocalDate.now(), settings.value.startDay).toEpochDay() else null
        prefs(ctx).edit().apply { if (from == null) remove("carry_from") else putLong("carry_from", from) }.apply()
        settings.value = settings.value.copy(carryFrom = from)
    }

    /** First day of the month [offset] months from the one holding [today]. */
    fun start(offset: Int, today: LocalDate, startDay: Int): LocalDate {
        val month = YearMonth.from(today)
        val current = if (today.isBefore(startIn(month, startDay))) month.minusMonths(1) else month
        return startIn(current.plusMonths(offset.toLong()), startDay)
    }

    /** A day the month is too short for (31 in April, 30 in February) means its last day. */
    private fun startIn(month: YearMonth, startDay: Int): LocalDate = month.atDay(minOf(startDay, month.lengthOfMonth()))

    fun millis(d: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun date(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** Start (inclusive) and end (exclusive) of a month, in millis. */
    fun range(offset: Int): Pair<Long, Long> {
        val today = LocalDate.now()
        val day = settings.value.startDay
        return millis(start(offset, today, day)) to millis(start(offset + 1, today, day))
    }

    /** 1 for the first day of the month that began at [startMs]. */
    fun dayIndex(ms: Long, startMs: Long): Int = ChronoUnit.DAYS.between(date(startMs), date(ms)).toInt() + 1

    /**
     * What was left over from the months from [from] up to the one starting at [until]. A month
     * that overspends eats into what was carried, but the balance never goes below zero.
     */
    fun carried(items: List<CarryItem>, from: LocalDate, until: LocalDate, startDay: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        var month = start(0, from, startDay)
        var balance = 0L
        while (month.isBefore(until)) {
            val a = millis(month, zone)
            val next = start(1, month, startDay)
            val b = millis(next, zone)
            val net = items.sumOf { if (it.at >= a && it.at < b) (if (it.isDebit) -it.paise else it.paise) else 0L }
            balance = (balance + net).coerceAtLeast(0L)
            month = next
        }
        return balance
    }
}
