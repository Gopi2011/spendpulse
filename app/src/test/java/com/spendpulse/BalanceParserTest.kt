package com.spendpulse

import com.spendpulse.parser.BalanceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceParserTest {
    private fun paise(body: String) = BalanceParser.parse(body)?.paise

    @Test fun readsTheCommonWordings() {
        assertEquals(2_458_000L, paise("Rs.450.00 debited from A/c XX4821. Avl Bal Rs.24,580.00"))
        assertEquals(123_456L, paise("A/c **4821 credited. Available Balance: INR 1,234.56"))
        assertEquals(500_000L, paise("Sent Rs.20 from A/C x4821. Bal:Rs 5000. Not you? Call 1800"))
        assertEquals(1_234_50L, paise("Rs 10 Dr. from A/C XXXXXX4821. AvlBal:Rs1234.5"))
        assertEquals(987_600L, paise("Available balance in your A/c XX4821 is Rs. 9,876.00"))
    }

    @Test fun readsACardLimitSeparately() {
        val b = BalanceParser.parse("Spent Rs.850 on Card XX9013. Avl Lmt: INR 68,200.00")!!
        assertEquals(6_820_000L, b.paise)
        assertEquals(true, b.isLimit)
        assertEquals("9013", b.account)
    }

    @Test fun leavesOtherFiguresAlone() {
        assertNull(paise("Maintain minimum balance of Rs.10,000 in A/c XX4821"))
        assertNull(paise("Total outstanding balance Rs.4,000 on Card XX9013"))
        assertNull(paise("Your total credit limit on Card XX9013 is now Rs.1,00,000"))
        assertNull(paise("OTP 123456 for Rs.500 on Card XX9013. Avl Lmt Rs.100"))
        assertNull(paise("Avl Bal Rs.500"))
    }
}
