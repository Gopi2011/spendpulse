package com.spendpulse.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.spendpulse.parser.CardBillParser
import com.spendpulse.parser.EmiAlert
import com.spendpulse.parser.EmiAlertParser
import com.spendpulse.parser.SubAlert
import com.spendpulse.parser.SubAlertParser
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Turns EMI and subscription messages into entries on the Upcoming screen, and paid card bills into paid EMIs. */
object EmiFetcher {
    /** Safe to run on every launch: an EMI is added once, and a removed one stays removed. */
    suspend fun scan(ctx: Context) = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return@withContext
        DueStore.load(ctx)
        var newBill = false
        val since = System.currentTimeMillis() - 90L * 86_400_000L
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0)
                val body = c.getString(1) ?: continue
                if (!TxnParser.isBankSender(sender)) continue
                val received = Instant.ofEpochMilli(c.getLong(2)).atZone(ZoneId.systemDefault()).toLocalDate()
                CardBillParser.parse(body, sender, received)?.let { if (DueStore.addBill(it)) newBill = true }
                val emi = EmiAlertParser.parse(body, sender)
                if (emi != null) add(emi, received)
                else SubAlertParser.parse(body, sender)?.let { add(it, received) }
            }
        }
        if (newBill) com.spendpulse.work.DuesWorker.clearPaid(ctx)
    }

    fun add(alert: SubAlert, received: LocalDate) {
        val today = LocalDate.now()
        val date = alert.due ?: if (alert.upcoming) return else received
        // Older than one full cycle: it may well have been stopped since.
        if (date.isBefore(today.minusDays(alert.everyMonths * 31L + 14))) return
        val id = "sms:sub:" + alert.name
        val data = DueStore.data.value
        if (id in data.dismissed) return
        val month = DueMath.monthIndex(date)
        val old = data.dues.firstOrNull { it.id == id }
        if (old != null) {
            // A newer notice moves the date and price along.
            if (alert.upcoming && !date.isBefore(today) && !old.cancelled) {
                val next = old.copy(paise = alert.paise, day = date.dayOfMonth, first = month, trackFrom = month)
                if (next != old) DueStore.put(next)
            }
            return
        }
        if (data.dues.any { it.kind == DueKind.SUB && it.name.contains(alert.name, ignoreCase = true) }) return
        DueStore.put(
            Due(
                id = id, kind = DueKind.SUB, name = alert.name, paise = alert.paise, day = date.dayOfMonth,
                first = month, everyMonths = alert.everyMonths,
                trackFrom = maxOf(month, DueMath.monthIndex(today)), autoRenew = alert.autoRenew
            )
        )
    }

    fun add(alert: EmiAlert, received: LocalDate) {
        val today = LocalDate.now()
        val date = alert.due ?: if (alert.upcoming) return else received
        // An old message may belong to a loan that has since ended.
        if (date.isBefore(today.minusDays(45))) return
        val id = "sms:" + alert.lender + ":" + (alert.account ?: alert.paise.toString())
        val data = DueStore.data.value
        if (id in data.dismissed) return
        val old = data.dues.firstOrNull { it.id == id }
        if (old != null) {
            if (old.paise != alert.paise && alert.upcoming && !date.isBefore(today)) DueStore.put(old.copy(paise = alert.paise))
            return
        }
        // Already added by hand: do not list the same EMI twice.
        if (data.dues.any { it.kind == DueKind.EMI && it.paise == alert.paise }) return
        // Nor when it is a purchase already split into this very instalment.
        if (EmiPlan.all.value.any { it.monthlyPaise == alert.paise }) return
        val month = maxOf(DueMath.monthIndex(date), DueMath.monthIndex(today))
        DueStore.put(
            Due(
                id = id, kind = DueKind.EMI,
                name = alert.lender + " loan" + (alert.account?.let { " \u2022\u2022$it" } ?: ""),
                paise = alert.paise, day = date.dayOfMonth, first = month, count = 0,
                trackFrom = month, bank = alert.lender
            )
        )
    }
}
