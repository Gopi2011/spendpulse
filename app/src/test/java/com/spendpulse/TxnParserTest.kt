package com.spendpulse

import com.spendpulse.parser.TxnParser
import org.junit.Assert.*
import org.junit.Test

class TxnParserTest {
    @Test fun parsesBankDebitSms() {
        val p = TxnParser.parse("Rs.250.00 debited from A/c XX1234 on 19-12-26 to SWIGGY. UPI Ref No 612345678901.")!!
        assertEquals(25000L, p.amountPaise)
        assertTrue(p.isDebit)
        assertEquals("1234", p.account)
        assertEquals("612345678901", p.utr)
    }
    @Test fun ignoresOtp() = assertNull(TxnParser.parse("Your OTP is 123456. Rs.500 payment"))
    @Test fun senderFilter() {
        assertTrue(TxnParser.isBankSender("VM-HDFCBK"))
        assertFalse(TxnParser.isBankSender("+919876543210"))
    }
}
