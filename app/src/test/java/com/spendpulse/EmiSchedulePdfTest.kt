package com.spendpulse

import com.spendpulse.parser.EmiSchedulePdf
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EmiSchedulePdfTest {
    private val pdf = """
        AMORTIZATION DETAILS
        Selected Merchant :EXAMPLE STORE PVT LTD
        Processing Fees (Excluding Service tax):200.0
        Amortization schedule
        EMI nos. Transaction Status Payment Date Principal Amount Interest Amount Installment Amount
        1 POST 10-01-2027 16460.06 625.00 17085.06
        2 NEW 10-02-2027 16665.81 419.25 17085.06
        3 NEW 10-03-2027 16874.13 210.93 17085.06
    """.trimIndent()

    @Test fun readsTheWholeSchedule() {
        val s = EmiSchedulePdf.parse(pdf)!!
        assertEquals(3, s.parts.size)
        assertEquals(5_000_000L, s.principal)
        assertEquals(125518L, s.parts.sumOf { it.interest })
        assertEquals(20_000L, s.feePaise)
        assertEquals("EXAMPLE STORE PVT LTD", s.merchant)
        assertEquals(LocalDate.of(2027, 1, 10), s.parts.first().date)
        assertEquals(LocalDate.of(2027, 3, 10), s.parts.last().date)
    }

    @Test fun commasAndNamedMonthsAreRead() {
        val s = EmiSchedulePdf.parse("1 10-Jan-2027 1,18,000.50 1,500.25 1,19,500.75\n2 10-Feb-2027 1,18,750.75 750.00 1,19,500.75")!!
        assertEquals(11_950_075L, s.parts[0].paise)
        assertEquals(0L, s.feePaise)
    }

    @Test fun aScheduleThatDoesNotAddUpIsRefused() {
        assertNull(EmiSchedulePdf.parse(pdf.replace("419.25", "999.99")))
        assertNull(EmiSchedulePdf.parse(pdf.replace("3 NEW", "4 NEW")))
        assertNull(EmiSchedulePdf.parse(pdf.replace("10-03-2027", "10-03-2026")))
    }

    @Test fun anOrdinaryStatementIsNotASchedule() {
        assertNull(EmiSchedulePdf.parse("01/12/26 SWIGGY 340.00 9,660.00\n02/12/26 ACME 50,000.00 59,660.00"))
        assertNull(EmiSchedulePdf.parse(""))
    }
}
