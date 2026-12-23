package com.spendpulse

import com.spendpulse.parser.StatementPdf
import org.junit.Assert.*
import org.junit.Test

class StatementPdfTest {
    @Test fun runningBalanceDecidesDirection() {
        val s = StatementPdf.parse(
            """
            Opening Balance 10,000.00
            01/12/26 UPI-SWIGGY-swiggy@axisb-412345678901 01/12/26 340.00 9,660.00
            02/12/26 NEFT CR-ACME PAYROLL 02/12/26 50,000.00 59,660.00
            03/12/26 UPI-RAMESH STORE 120.50 59,539.50
            """.trimIndent()
        )
        assertEquals(listOf(true, false, true), s.rows.map { it.isDebit })
        assertEquals(listOf(34000L, 5000000L, 12050L), s.rows.map { it.amountPaise })
        assertEquals("SWIGGY", s.rows[0].description)
        assertEquals("412345678901", s.rows[0].reference)
        assertEquals(0, s.unsure)
    }

    @Test fun newestFirstAndUnknownOldestRow() {
        val s = StatementPdf.parse(
            """
            05 Dec 2026 ZOMATO 200.00 1,300.00
            04 Dec 2026 REFUND AMAZON 500.00 1,500.00
            03 Dec 2026 SHOP 100.00 1,000.00
            """.trimIndent()
        )
        assertEquals(2, s.rows.size)
        assertEquals(1, s.unsure)
        assertEquals(listOf(false, true), s.rows.map { it.isDebit })
    }

    @Test fun cardStatementAndWrappedNarration() {
        val s = StatementPdf.parse(
            """
            01/12/2026 AMAZON PAY INDIA 1,299.00
            02/12/2026 PAYMENT RECEIVED 5,000.00 Cr
            03/12/2026 NETFLIX
            COM MUMBAI
            04/12/2026 BOOKMYSHOW 450.00
            Page 1 of 2
            """.trimIndent()
        )
        assertEquals(listOf(true, false, true), s.rows.map { it.isDebit })
    }

    @Test fun nothingReadableGivesNothing() {
        assertTrue(StatementPdf.parse("Dear customer, please find your statement").rows.isEmpty())
    }
}
