package com.spendpulse

import com.spendpulse.parser.EmiAlertParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EmiAlertParserTest {
    @Test fun reminder() {
        val a = EmiAlertParser.parse("Your EMI of Rs.4,500 for Loan A/c XX1234 is due on 05-01-27. Keep sufficient balance.", "VM-HDFCBK")!!
        assertEquals(450000L, a.paise)
        assertEquals("HDFC Bank", a.lender)
        assertEquals("1234", a.account)
        assertEquals(LocalDate.of(2027, 1, 5), a.due)
        assertTrue(a.upcoming)
    }

    @Test fun lender() {
        val a = EmiAlertParser.parse("EMI of INR 2,199 will be debited on 3-Jan-2027 towards Bajaj Finance loan.", "AD-BAJAJF-S")!!
        assertEquals("Bajaj Finserv", a.lender)
        assertEquals(LocalDate.of(2027, 1, 3), a.due)
    }

    @Test fun debit() {
        val a = EmiAlertParser.parse("Rs 8,750.00 debited from a/c XX9911 towards EMI on 05-12-26.", "VM-ICICIB")!!
        assertFalse(a.upcoming)
    }

    @Test fun ignored() {
        assertNull(EmiAlertParser.parse("Convert your purchase of Rs 20,000 into EMI. Offer valid today.", "VM-HDFCBK"))
        assertNull(EmiAlertParser.parse("EMI of Rs 4,500 bounced. Pay now.", "VM-HDFCBK"))
        assertNull(EmiAlertParser.parse("Rs 500 debited from a/c XX1111 to Swiggy.", "VM-HDFCBK"))
    }

    @Test fun debitNamingNextDateIsStillAPayment() {
        val a = EmiAlertParser.parse("Rs 4,500 debited from a/c XX9911 towards EMI. Next EMI due on 05-01-27.", "VM-HDFCBK")!!
        assertFalse(a.upcoming)
    }

    @Test fun warningFooterIsNotABounce() {
        assertNotNull(EmiAlertParser.parse("EMI of Rs 4,500 is due on 05-01-27. Keep balance to avoid bounce charges.", "VM-HDFCBK"))
        assertNotNull(EmiAlertParser.parse("EMI of Rs 3,200 is due on 07-01-27. T&C apply.", "VM-ICICIB"))
    }
}
