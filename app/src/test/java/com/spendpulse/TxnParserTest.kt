package com.spendpulse

import com.spendpulse.data.Instrument
import com.spendpulse.parser.TxnParser
import org.junit.Assert.*
import org.junit.Test

/**
 * Each case is worded the way a real Indian bank alert is worded. Four of them caught
 * live bugs: the merchant came out as the bank's own name, a salary credit came out as
 * "Unknown", a UPI transfer to a person was filed under the bank, and a bare "UPI:<ref>"
 * lost its reference number, which is what the deduplicator matches on first.
 */
class TxnParserTest {

    @Test fun parsesBankDebitSms() {
        val p = TxnParser.parse(
            "Rs.450.00 debited from a/c XX4821 on 19-12-26 to SWIGGY UPI Ref 123456789012.",
            "VM-HDFCBK-S"
        )!!
        assertEquals(45000L, p.amountPaise)
        assertTrue(p.isDebit)
        assertEquals("SWIGGY", p.merchant)
        assertEquals("4821", p.account)
        assertEquals("123456789012", p.utr)
        assertEquals("HDFC Bank", p.bank)
    }

    @Test fun handlesThousandsSeparatorAndPaise() {
        val p = TxnParser.parse(
            "Dear Customer, INR 1,250.50 debited from A/c no. XX7390 on 19/12/26 towards AMAZON. " +
                "UPI Ref No 987654321098 -SBI",
            "AD-SBIUPI-S"
        )!!
        assertEquals(125050L, p.amountPaise)
        assertEquals("AMAZON", p.merchant)
        assertEquals("7390", p.account)
    }

    /** The merchant is shouted mid-sentence and the reference has no "Ref" in front of it. */
    @Test fun findsMerchantAndRefWithoutAPreposition() {
        val p = TxnParser.parse(
            "ICICI Bank Acct XX1156 debited for Rs 2,300.00 on 19-Dec-26; UBER credited. UPI:412345678901",
            "JD-ICICIB-S"
        )!!
        assertTrue(p.isDebit)                       // "debited" comes before "credited"
        assertEquals("UBER", p.merchant)            // not "ICICI"
        assertEquals("412345678901", p.utr)
    }

    @Test fun creditNamesItsSource() {
        val p = TxnParser.parse(
            "Rs.52000.00 credited to a/c XX4821 on 01-12-26 by SALARY. Ref 555666777888",
            "VM-HDFCBK-S"
        )!!
        assertFalse(p.isDebit)
        assertEquals("SALARY", p.merchant)          // not "Unknown"
    }

    @Test fun readsCreditCardSpend() {
        val p = TxnParser.parse(
            "INR 199 spent on your Axis Bank Credit Card XX5521 at NETFLIX on 12-12-26",
            "AX-AXISBK-S"
        )!!
        assertEquals(Instrument.CREDIT_CARD, p.instrument)
        assertEquals("NETFLIX", p.merchant)
    }

    /** "from <bank> ... to <payee>" must pick the payee, not the bank. */
    @Test fun upiToAPersonIsFiledUnderThePerson() {
        val p = TxnParser.parse(
            "Sent Rs.1500 from Kotak a/c XX2211 to 9876543210@ybl on 19-12-26. UPI Ref 223344556677",
            "VK-KOTAKB-S"
        )!!
        assertEquals("9876543210@ybl", p.merchant)  // not "Kotak"
        assertEquals("9876543210@ybl", p.vpa)
        assertTrue(p.isPerson)
    }

    /** "from your <bank> a/c" is an account, not a payee; "at DMART" is the payee. */
    @Test fun skipsTheAccountPhraseAndTakesTheShop() {
        val p = TxnParser.parse(
            "Rs.780.00 debited from your Indian Bank a/c XX3344 on 18-12-26 at DMART. Ref 334455667788",
            "AD-INDBNK-S"
        )!!
        assertEquals("DMART", p.merchant)           // not "your Indian Bank"
        assertEquals("Indian Bank", p.bank)
    }

    /** SBI leaves the currency off: without a bare-amount rule the alert was dropped whole. */
    @Test fun readsAnAmountWithNoCurrency() {
        val p = TxnParser.parse(
            "Dear UPI user A/C X7390 debited by 450.0 on date 19Dec26 trf to SWIGGY Refno 123456789012. -SBI",
            "AD-SBIUPI-S"
        )!!
        assertEquals(45000L, p.amountPaise)
        assertEquals("SWIGGY", p.merchant)
    }

    /** A shop's handle becomes a name; a person's stays whole so their payments group. */
    @Test fun handlesReadAsNames() {
        assertEquals(
            "Swiggy",
            TxnParser.parse("Sent Rs.450.00 from Kotak Bank AC X2211 to swiggy@axisbank on 19-12-26.", "VK-KOTAKB-S")!!.merchant
        )
        assertEquals(
            "9876543210@ybl",
            TxnParser.parse("Sent Rs.1500 from Kotak a/c XX2211 to 9876543210@ybl on 19-12-26.", "VK-KOTAKB-S")!!.merchant
        )
    }

    /** A local part with no letters once threw and took the SMS receiver down with it. */
    @Test fun oddHandlesDoNotThrow() {
        for (text in listOf(
            "Sent Rs.10 from a/c X1 to 123.456@ybl on 19-12-26",
            "Sent Rs.10 from a/c X1 to ...@ybl on 19-12-26",
            "Paid Rs.10 to a@b on 19-12-26"
        )) TxnParser.parse(text, "VM-HDFCBK-S")
    }

    @Test fun ignoresOtp() =
        assertNull(TxnParser.parse("OTP 458213 for your transaction of Rs.5000. Do not share."))

    @Test fun ignoresAnAlertWithNoDirection() =
        assertNull(TxnParser.parse("Your a/c XX4821 balance is Rs.12,300.00", "VM-HDFCBK-S"))

    @Test fun senderFilter() {
        assertTrue(TxnParser.isBankSender("VM-HDFCBK"))
        assertTrue(TxnParser.isBankSender("JD-ICICIB-S"))
        assertFalse(TxnParser.isBankSender("+919876543210"))
    }

    @Test fun knowsTheBankFromTheSenderId() {
        assertEquals("Indian Bank", TxnParser.bankOf("AD-INDBNK-S"))
        assertEquals("Bank of Baroda", TxnParser.bankOf("VM-BOBTXN"))
        assertEquals("SBI", TxnParser.bankOf("AD-SBIUPI-S"))
    }
}
