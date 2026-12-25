package com.spendpulse

import com.spendpulse.data.CarryItem
import com.spendpulse.data.Credit
import com.spendpulse.data.MonthCycle
import com.spendpulse.parser.TxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MonthCycleTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private fun flow(date: LocalDate, rupees: Long, debit: Boolean) =
        CarryItem(MonthCycle.millis(date, zone) + 3_600_000, rupees * 100, debit)

    @Test fun dayOneIsTheCalendarMonth() {
        assertEquals(d(2026, 12, 1), MonthCycle.start(0, d(2026, 12, 24), 1))
        assertEquals(d(2026, 11, 1), MonthCycle.start(-1, d(2026, 12, 24), 1))
    }

    @Test fun salaryDayMovesTheMonth() {
        assertEquals(d(2026, 11, 26), MonthCycle.start(0, d(2026, 12, 25), 26))
        assertEquals(d(2026, 12, 26), MonthCycle.start(0, d(2026, 12, 26), 26))
        assertEquals(d(2025, 12, 26), MonthCycle.start(0, d(2026, 1, 3), 26))
    }

    @Test fun lateDaysFallOnTheLastDayOfShortMonths() {
        assertEquals(d(2026, 1, 31), MonthCycle.start(0, d(2026, 2, 27), 31))
        assertEquals(d(2026, 2, 28), MonthCycle.start(0, d(2026, 2, 28), 31))
        assertEquals(d(2026, 3, 31), MonthCycle.start(1, d(2026, 2, 28), 31))
        assertEquals(d(2026, 4, 30), MonthCycle.start(0, d(2026, 4, 30), 31))
    }

    @Test fun leftoverCarriesAndNeverGoesNegative() {
        val items = listOf(
            flow(d(2026, 9, 5), 1000, false), flow(d(2026, 9, 9), 400, true),   // +600
            flow(d(2026, 10, 9), 900, true),                                     // overspends: 0
            flow(d(2026, 11, 2), 500, false), flow(d(2026, 11, 30), 200, true),  // +300
            flow(d(2026, 12, 2), 9999, false)                                    // the month on screen
        )
        assertEquals(30_000L, MonthCycle.carried(items, d(2026, 9, 1), d(2026, 12, 1), 1, zone))
        assertEquals(60_000L, MonthCycle.carried(items, d(2026, 9, 1), d(2026, 10, 1), 1, zone))
        assertEquals(0L, MonthCycle.carried(items, d(2026, 12, 1), d(2026, 12, 1), 1, zone))
    }

    @Test fun salaryIsFoundByMarkThenByAmountAndNeverGuessed() {
        fun c(date: LocalDate, rupees: Long, marked: Boolean) = Credit(MonthCycle.millis(date, zone), rupees * 100, marked)
        val credits = listOf(c(d(2026, 11, 28), 70000, true), c(d(2026, 12, 3), 60000, false))
        assertEquals(d(2026, 11, 28), MonthCycle.latestSalary(credits, 70_000_00, zone))
        assertEquals(d(2026, 12, 3), MonthCycle.latestSalary(credits.drop(1), 70_000_00, zone))
        assertEquals(null, MonthCycle.latestSalary(credits.drop(1), 0, zone))
    }

    @Test fun salaryWording() {
        assertTrue(TxnParser.looksLikeSalary("INR 70,000 credited to A/c XX12 by NEFT-SAL DEC"))
        assertTrue(TxnParser.looksLikeSalary("Salary of Rs 70000 credited"))
        assertFalse(TxnParser.looksLikeSalary("Rs 500 credited to your Salary Account XX12"))
        assertFalse(TxnParser.looksLikeSalary("Rs 500 credited from Salma"))
    }
}
