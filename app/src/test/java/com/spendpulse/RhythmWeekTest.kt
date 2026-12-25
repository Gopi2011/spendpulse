package com.spendpulse

import com.spendpulse.ui.firstPayments
import com.spendpulse.ui.weekOf
import org.junit.Assert.assertEquals
import org.junit.Test

class RhythmWeekTest {
    @Test fun `a day belongs to its block of seven`() {
        assertEquals(1..7, weekOf(1, 31))
        assertEquals(1..7, weekOf(7, 31))
        assertEquals(8..14, weekOf(8, 31))
        assertEquals(22..28, weekOf(25, 31))
    }

    @Test fun `the last week reaches back to stay full`() {
        assertEquals(25..31, weekOf(31, 31))
        assertEquals(24..30, weekOf(29, 30))
        assertEquals(22..28, weekOf(28, 28))
    }

    @Test fun `every day is inside its own week`() {
        for (days in 28..31) for (day in 1..days) assertEquals(true, day in weekOf(day, days))
    }

    @Test fun `show more starts with the first five, across days`() {
        val days = listOf(25 to listOf("a", "b", "c"), 24 to listOf("d", "e", "f"), 23 to listOf("g"))
        assertEquals(listOf(25 to listOf("a", "b", "c"), 24 to listOf("d", "e")), firstPayments(days, 5))
        assertEquals(days, firstPayments(days, 7))
    }
}
