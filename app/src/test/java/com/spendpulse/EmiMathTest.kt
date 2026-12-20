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
}
