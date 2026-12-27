package com.spendpulse.data

import com.spendpulse.parser.CardBill
import java.time.LocalDate
import java.time.YearMonth

/** What is owed and when, for EMIs and subscriptions. Free of Android so it can be tested. */
enum class DueKind { EMI, SUB }

data class Due(
    val id: String,
    val kind: DueKind,
    val name: String,
    val paise: Long,
    val day: Int,                  // day of month; 0 = not set yet, so due by the end of the month
    val first: Int,                // first month, as year * 12 + month (0-based)
    val everyMonths: Int = 1,
    val count: Int = 0,            // number of instalments; 0 = goes on until cancelled
    val trackFrom: Int = first,    // months before this one are taken as already paid
    val bank: String? = null,
    val autoRenew: Boolean = true,
    val cancelled: Boolean = false,
    val cancelSoon: Boolean = false,
    val fromPurchase: Boolean = false, // split from a purchase: the ledger already counts it
    val onCard: Boolean = false,       // charged to a card, so paying the card's bill pays it
    val card4: String? = null,         // that card's last four digits
    val since: LocalDate? = null       // the day of the purchase: no earlier bill can hold it
)

/** A payment seen in the ledger that may settle a due. */
data class Pay(val id: Long, val paise: Long, val date: LocalDate, val text: String, val bank: String?)

data class Period(val index: Int, val date: LocalDate, val key: String, val paid: Boolean, val pay: Pay?, val bill: CardBill? = null)

/**
 * The card bills that were paid. One bill holds the instalments of every EMI on that card, so each
 * takes its share until the amount paid runs out; and one bill settles one month of an EMI.
 */
class BillPool(private val bills: List<CardBill>) {
    private val left = bills.map { it.paise }.toLongArray()
    private val taken = mutableSetOf<Pair<Int, String>>()

    fun settle(due: Due, date: LocalDate): CardBill? {
        if (!due.onCard || due.bank == null) return null
        val i = bills.indices.filter { i ->
            val b = bills[i]
            left[i] >= due.paise && (i to due.id) !in taken && sameBank(b.bank, due.bank) &&
                (b.last4 == null || due.card4 == null || b.last4 == due.card4) &&
                (due.since == null || !b.date.isBefore(due.since)) &&
                // A bill comes some three weeks before its due date.
                !b.date.isBefore(date.minusDays(20)) && !b.date.isAfter(date.plusDays(25))
        }.minByOrNull { kotlin.math.abs(bills[it].date.toEpochDay() - date.toEpochDay()) } ?: return null
        left[i] -= due.paise
        taken.add(i to due.id)
        return bills[i]
    }

    /** "SBI" and "SBI Card" are one bank. */
    private fun sameBank(a: String, b: String) = a.startsWith(b, ignoreCase = true) || b.startsWith(a, ignoreCase = true)
}

enum class DueStatus { OVERDUE, EXPIRED, PENDING, PAID, LATER, DONE, CANCELLED }

data class DueItem(val due: Due, val period: Period, val periods: List<Period>, val status: DueStatus, val bank: String?)

object DueMath {
    fun monthIndex(d: LocalDate) = d.year * 12 + d.monthValue - 1

    fun dateOf(due: Due, k: Int): LocalDate {
        val m = due.first + k * due.everyMonths
        val month = YearMonth.of(m / 12, m % 12 + 1)
        return month.atDay(if (due.day <= 0) month.lengthOfMonth() else minOf(due.day, month.lengthOfMonth()))
    }

    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** An EMI is known by its exact amount; a subscription by its name, with room for a price change. */
    fun matches(due: Due, pay: Pay): Boolean = when (due.kind) {
        DueKind.EMI -> pay.paise == due.paise
        DueKind.SUB -> {
            val name = plain(due.name)
            name.length >= 3 && plain(pay.text).contains(name) &&
                kotlin.math.abs(pay.paise - due.paise) <= due.paise / 5
        }
    }

    /**
     * Every instalment or renewal up to a little past today. [overrides] holds what the person
     * said by hand and always wins over what the ledger suggests. [used] stops one payment from
     * settling two dues. An EMI on a card is also settled by a payment of that card's bill.
     */
    fun periods(due: Due, pays: List<Pay>, overrides: Map<String, Boolean>, today: LocalDate, used: MutableSet<Long>, bills: BillPool = BillPool(emptyList())): List<Period> {
        val out = mutableListOf<Period>()
        var k = 0
        while (k < 600) {
            if (due.count > 0 && k >= due.count) break
            val date = dateOf(due, k)
            val month = monthIndex(date)
            val key = "${due.id}|$month"
            val said = overrides[key]
            val pay = if (said == false || month < due.trackFrom || date.isAfter(today.plusDays(10))) null else
                pays.filter {
                    it.id !in used && matches(due, it) &&
                        !it.date.isBefore(date.minusDays(10)) && !it.date.isAfter(date.plusDays(20))
                }.minByOrNull { kotlin.math.abs(it.date.toEpochDay() - date.toEpochDay()) }
            if (pay != null) used.add(pay.id)
            val bill = if (pay != null || said == false || month < due.trackFrom || date.isAfter(today.plusDays(10))) null
                else bills.settle(due, date)
            out.add(Period(k, date, key, said ?: (pay != null || bill != null || month < due.trackFrom), pay, bill))
            // An open-ended due stops once it is safely in the future.
            if (due.count == 0 && date.isAfter(today.plusDays(45))) break
            k++
        }
        return out
    }

    fun item(due: Due, periods: List<Period>, today: LocalDate): DueItem {
        val bank = due.bank ?: periods.lastOrNull { it.pay?.bank != null }?.pay?.bank
        val now = monthIndex(today)
        if (due.cancelled) {
            val last = periods.firstOrNull { !it.date.isBefore(today) } ?: periods.last()
            return DueItem(due, last, periods, DueStatus.CANCELLED, bank)
        }
        val open = periods.firstOrNull { !it.paid }
            ?: return DueItem(due, periods.last(), periods, DueStatus.DONE, bank)
        val paidNow = periods.lastOrNull { it.paid && monthIndex(it.date) == now }
        return when {
            open.date.isBefore(today) -> {
                val status = if (due.kind == DueKind.SUB && !due.autoRenew) DueStatus.EXPIRED else DueStatus.OVERDUE
                DueItem(due, open, periods, status, bank)
            }
            monthIndex(open.date) == now || !open.date.isAfter(today.plusDays(7)) ->
                DueItem(due, open, periods, DueStatus.PENDING, bank)
            paidNow != null -> DueItem(due, paidNow, periods, DueStatus.PAID, bank)
            else -> DueItem(due, open, periods, DueStatus.LATER, bank)
        }
    }

    /** Money still owed this month, including anything late. */
    fun stillToPay(
        items: List<DueItem>, today: LocalDate, includePurchases: Boolean,
        /** The first day that belongs to the next month; the calendar month unless salary day says otherwise. */
        until: LocalDate = today.withDayOfMonth(1).plusMonths(1)
    ): Long =
        items.filter { !it.due.cancelled && it.status != DueStatus.EXPIRED && (includePurchases || !it.due.fromPurchase) }
            .sumOf { i -> i.periods.count { !it.paid && it.date.isBefore(until) } * i.due.paise }

    fun paidThisMonth(items: List<DueItem>, today: LocalDate): Long =
        items.sumOf { i -> i.periods.count { it.paid && monthIndex(it.date) == monthIndex(today) } * i.due.paise }
}
