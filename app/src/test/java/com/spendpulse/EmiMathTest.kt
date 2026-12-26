package com.spendpulse

import com.spendpulse.data.EmiMath
import org.junit.Assert.*
import org.junit.Test

class EmiMathTest {

    @Test fun splitAddsBackToTheTotal() {
        val even = EmiMath.split(12_000_000L, 6)   // ₹1,20,000 over 6
        assertTrue(even.all { it == 2_000_000L })
        assertEquals(12_000_000L, even.sum())

        val uneven = EmiMath.split(10_000_000L, 6) // ₹1,00,000 over 6
        assertEquals(10_000_000L, uneven.sum())
        assertEquals(1_666_670L, uneven.last())
    }

    @Test fun elapsedCountsInstalmentsDue() {
        assertEquals(1, EmiMath.elapsed(2026, 11, 6, 2026, 11)) // same month
        assertEquals(2, EmiMath.elapsed(2026, 11, 6, 2027, 0))  // next month
        assertEquals(6, EmiMath.elapsed(2026, 11, 6, 2027, 4))  // last month
        assertEquals(6, EmiMath.elapsed(2026, 11, 6, 2027, 9))  // past the end, capped
        assertEquals(0, EmiMath.elapsed(2026, 11, 6, 2026, 10)) // before it started
    }

    /** ₹50,000 at 15% over 3 months, worked out separately. */
    @Test fun interestIsChargedOnWhatIsStillOwed() {
        val parts = EmiMath.schedule(5_000_000L, 3, 15.0)
        assertEquals(listOf(1646006L, 1666581L, 1687413L), parts.map { it.principal })
        assertEquals(listOf(62500L, 41925L, 21093L), parts.map { it.interest })
        assertEquals(15.0, EmiMath.rateOf(parts), 0.0)
    }

    @Test fun noInterestIsThePlainSplit() {
        val parts = EmiMath.withCharges(EmiMath.schedule(10_000_000L, 6, 0.0), 0, 18.0)
        assertEquals(EmiMath.split(10_000_000L, 6), parts.map { it.paise })
        assertTrue(parts.all { it.interest == 0L && it.extra == 0L })
        assertEquals(0.0, EmiMath.rateOf(parts), 0.0)
    }

    @Test fun feeFallsInTheFirstMonthAndGstOnEachInterest() {
        val parts = EmiMath.withCharges(EmiMath.schedule(5_000_000L, 3, 15.0), 20_000L, 18.0)
        assertEquals(20_000L + 3_600L + 11250L, parts[0].extra)
        assertEquals(7547L, parts[1].extra)
        // The instalment itself stays the figure the bank announces.
        assertEquals(1708506L, parts[0].paise)
    }

    @Test fun everyPlanPaysBackThePrincipal() {
        for (months in listOf(3, 6, 9, 12, 18, 24)) for (rate in listOf(0.0, 1.0, 13.5, 24.0, 100.0)) for (total in listOf(300_000L, 9_999_999L, 50_000_001L)) {
            val parts = EmiMath.schedule(total, months, rate)
            assertEquals(months, parts.size)
            assertEquals(total, parts.sumOf { it.principal })
            assertTrue(parts.all { it.principal > 0 && it.interest >= 0 })
            assertTrue("rounding stays under a rupee", kotlin.math.abs(parts.last().paise - parts.first().paise) < 100)
        }
    }
}
