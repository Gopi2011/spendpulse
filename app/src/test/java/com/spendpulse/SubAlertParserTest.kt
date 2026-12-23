package com.spendpulse

import com.spendpulse.parser.SubAlertParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SubAlertParserTest {
    @Test fun autopay() {
        val a = SubAlertParser.parse("Rs.649 will be debited on 05-01-27 for Netflix UPI AutoPay.", "VM-HDFCBK")!!
        assertEquals("Netflix", a.name)
        assertEquals(64900L, a.paise)
        assertEquals(LocalDate.of(2027, 1, 5), a.due)
        assertTrue(a.upcoming)
    }

    @Test fun mobilePlan() {
        val a = SubAlertParser.parse("Your plan of Rs 299 on this number expires on 12-Jan-2027.", "JX-JIOPAY")!!
        assertEquals("Jio", a.name)
        assertFalse(a.autoRenew)
    }

    @Test fun ignored() {
        assertNull(SubAlertParser.parse("Get Netflix free with Rs 999 plan. Offer ends on 01-01-27.", "AD-AIRTEL"))
        assertNull(SubAlertParser.parse("Rs 200 debited from a/c XX1111 to Swiggy.", "VM-HDFCBK"))
    }
}
