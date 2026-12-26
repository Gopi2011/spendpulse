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

    /** One account, written six ways. Each used to risk a card of its own. */
    @Test fun lastFourDigitsWhicheverWayTheyAreWritten() {
        for (text in listOf(
            "Rs.450 debited from a/c XX4821 on 19-12-26 to SWIGGY",
            "Rs.450 debited from A/C XX964821 on 19-12-26 to SWIGGY",   // used to give 9648
            "Rs.450 debited from a/c no. XXXX4821 to SWIGGY",
            "Paid \u20B9450 to Swiggy from HDFC Bank \u2022\u20224821",          // GPay bullets, used to give nothing
            "Paid \u20B9450 to Swiggy using HDFC Bank **4821",
            "Rs.450 spent on Card ending 4821 at SWIGGY"
        )) assertEquals(text, "4821", TxnParser.parse(text, "VM-HDFCBK-S")!!.account)
    }

    /** A UPI app's notification has no bank sender ID, so the bank comes from the words. */
    @Test fun bankFromANotification() {
        assertEquals("HDFC Bank", TxnParser.parse("Paid \u20B9450 to Swiggy from HDFC Bank \u2022\u20224821")!!.bank)
        assertEquals("SBI", TxnParser.parse("\u20B91,200 paid to DMART from State Bank of India \u2022\u20227390")!!.bank)
        assertEquals("Indian Bank", TxnParser.parse("Paid \u20B980 to Chai stall from Indian Bank \u2022\u20223344")!!.bank)
    }

    @Test fun selfTransferWording() {
        for (text in listOf(
            "Rs.5000 debited from a/c XX4821 for self transfer to a/c XX7390",
            "IMPS-SELF Rs.5000 debited from a/c XX4821",
            "Rs.5000 transferred to your own a/c XX7390",                // used to be dropped entirely
            "Rs.5000 debited from a/c XX4821 SELF TRF ref 123456789012"
        )) assertTrue(text, TxnParser.parse(text, "VM-HDFCBK-S")!!.selfTransfer)
        assertFalse(TxnParser.parse("Rs.450 debited from a/c XX4821 to SELFIE STUDIO", "VM-HDFCBK-S")!!.selfTransfer)
    }

    /**
     * The help text at the end of an alert was being read as the merchant: "Call ... to block"
     * gave "Block", "debited by Rs" gave "Rs", "Report to us" gave "us if not done by you".
     */
    @Test fun helpTextIsNeverTheMerchant() {
        assertEquals("SWIGGY", TxnParser.parse(
            "Rs.450.00 spent on HDFC Bank Card x4821 at SWIGGY on 2026-12-19. Not you? Call 18002586161 to block",
            "VM-HDFCBK-S")!!.merchant)
        assertEquals("DMART", TxnParser.parse(
            "Dear UPI user A/C X7390 debited by 450.0 on date 19Dec26 trf to DMART Refno 123456789012. If not u? call 1800111109 to dispute. -SBI",
            "AD-SBIUPI-S")!!.merchant)
        // These two name no payee at all, so Unknown is the honest answer, not a help-text word.
        for (text in listOf(
            "Your a/c XX4821 is debited by Rs.450.00 on 19-12-26. Not you? Call 18002586161 to block",
            "Rs.780.00 debited from your a/c XX3344 on 18-12-26. Report to us if not done by you. -Indian Bank"
        )) assertEquals(text, "Unknown", TxnParser.parse(text, "VM-HDFCBK-S")!!.merchant)
    }

    /** IOB writes "for payee X for Rs."; with no to/at/towards in front, X came out as Unknown. */
    @Test fun nameAfterForPayee() {
        val p = TxnParser.parse(
            "Your a/c XXXXX76 debited for payee District M for Rs. 347.20 on 2026-12-26, ref 672673528969.If not you, report to your bank immediately-IOB.",
            "VM-IOBCHN-S")!!
        assertEquals("District M", p.merchant)
        assertEquals(34720L, p.amountPaise)
        assertTrue(p.isDebit)
        assertEquals("672673528969", p.utr)
        assertEquals("RAVI KUMAR S", TxnParser.parse(
            "Your a/c XXXXX76 debited for payee RAVI KUMAR S for Rs. 50.00 on 2026-12-26, ref 672673528970.If not you, report to your bank immediately-IOB.",
            "VM-IOBCHN-S")!!.merchant)
    }

    private fun nameOf(text: String, sender: String? = "VM-HDFCBK-S") = TxnParser.parse(text, sender)!!.merchant

    @Test fun iobNamesWithAHandleOrPunctuation() {
        val p = TxnParser.parse(
            "Your a/c no. XXXXX76 is credited by Rs.906.00 on 2026-12-20 17, from RAVI KUMAR-9876543210@ybl(UPI Ref no 560699645381).Payer Remark - lunch -IOB",
            "VM-IOBCHN-S")!!
        assertEquals("RAVI KUMAR", p.merchant)
        assertEquals("9876543210@ybl", p.vpa)
        assertFalse(p.isDebit)
        for (name in listOf("K. RAMESH", "A2B (VELACHERY), CHENNAI", "7 STAR TEA STALL")) assertEquals(name, nameOf(
            "Your a/c XXXXX76 debited for payee $name for Rs. 50.00 on 2026-12-26, ref 672673528970.If not you, report to your bank immediately-IOB.",
            "VM-IOBCHN-S"))
    }

    /** Words that follow the name were read as part of it, or stopped it being read at all. */
    @Test fun nameEndsWhereTheBanksWordsBegin() {
        assertEquals("Chai Point", nameOf("A/c X0000 debited INR 125.00 Dt 01-12-26 12:00:00 to Chai Point thru UPI:100000000001.Bal INR 900.00-PNB", "VM-PNBSMS-S"))
        assertEquals("Chai Point", nameOf("A/c X0000 credited INR 125.00 From Chai Point/UPI:100000000001. Bal INR 900.00-PNB", "VM-PNBSMS-S"))
        assertEquals("Ravi Kumar", nameOf("Rs. 100 sent from a/c xx2743 on 17-Dec-26 to Ravi Kumar (UPI Ref: 100000000001). Not you? Call 1800"))
        assertEquals("Ravi Kumar", nameOf("Rs.1500.00 transferred from A/c ...1234 to:Ravi Kumar. Total Bal:Rs.15000.00CR", "VM-BOBTXN-S"))
        assertEquals("K. Ramesh", nameOf("Dear UPI user A/C X7390 debited by 450.0 on date 19Dec26 trf to K. Ramesh Refno 123456789012. -SBI", "AD-SBIUPI-S"))
        assertEquals("M. K. STORES", nameOf("Acct XX123 Dr. INR 80.00 on 18/12/2026 to M. K. STORES; UPI: 100000000006; Bal INR 3,669.50", "AD-CANBNK-S"))
        assertEquals("RS TRADERS", nameOf("Your A/c XX1111 has been credited with INR 500.00 by RS TRADERS. JK BANK"))
        assertEquals("முருகன் ஸ்டோர்ஸ்", nameOf("Paid \u20B9250 to முருகன் ஸ்டோர்ஸ். From HDFC Bank \u2022\u20224821", null))
    }

    @Test fun cardAndInfoAlertsNameTheShop() {
        assertEquals("Swiggy", nameOf("INR 500.00 spent using ICICI Bank Card XX5678 on 06-Dec-26 on Swiggy. Avl Limit: INR 1,50,000.00.", "JD-ICICIB-S"))
        assertEquals("Blinkit", nameOf("Spent INR 174\nAxis Bank Card no. XX7441\n13-12-26 21:35:56 IST\nBlinkit\nAvl Limit: INR 6652.78\nNot you? SMS BLOCK 7441", "AX-AXISBK-S"))
        assertEquals("BAJAJ FINSERV", nameOf("ICICI Bank Acc XX710 debited Rs. 4,500.00 on 10-Dec-26 InfoACH*BAJAJ FINSERV.Avl Bal Rs. 50,000.00", "JD-ICICIB-S"))
        assertEquals("JOHN DOE", nameOf("INR 25,000.00 deposited to A/c XXX1234 towards UPI/CR/C224513287910/JOHN DOE/u on 03-DEC-2026 . Clear Bal is INR 30,123.00", "VM-BDNBNK-S"))
    }

    /** No name in the message, but it does say which account, or that it was cash. */
    @Test fun saysWhatItCanWhenNoOneIsNamed() {
        val p = TxnParser.parse("Your a/c no. XXXXX76 is debited for Rs.500.00 on 2026-12-20 and credited to a/c no. XXXXX4321 (UPI Ref no 560699645383) -IOB", "VM-IOBCHN-S")!!
        assertEquals("Account ending 4321", p.merchant)
        assertNull(p.account)                       // 4321 is theirs, not the user's
        assertEquals("ATM withdrawal", nameOf("ICICI Bank Acc XX921 debited Rs. 10,000.00 on 20-Dec-26 NFSCASH WDL. Avb Bal Rs. 3,943.84.", "JD-ICICIB-S"))
        assertEquals("Unknown", nameOf("Rs.500.00 debited from A/c XX1111 on 09-Dec-26. Avl Bal Rs.900.00"))
    }

    /** A UPI autopay mandate number looks like a handle but changes every time. */
    @Test fun mandateNumberIsNotAHandle() = assertNull(TxnParser.parse(
        "Your A/c has been debited towards Google Play for INR 15.00 on 21-12-26. 0a1b2c3d4e5f60718293a4b5c6d7e8f9@ptaxis - Axis Bank", "AX-AXISBK-S")!!.vpa)

    /** Canara shouts "DEBITED"; the payee is the last named part of the UPI path. */
    @Test fun nameFromAUpiPath() = assertEquals("SWIGGY", TxnParser.parse(
        "An amount of INR 450.00 has been DEBITED to your account XXX4821 on 19/12/2026 towards UPI/412345678901/SWIGGY. Total Avail.bal INR 52300.00. - Canara Bank",
        "AD-CANBNK-S")!!.merchant)

    /** Bank of Baroda writes Dr. and Cr.; the alert used to be dropped for having no direction. */
    @Test fun drAndCrAreDirections() {
        val p = TxnParser.parse(
            "Rs.450.00 Dr. from A/C XXXXXX4821 and Cr. to swiggy@axisbank. Ref:412345678901. AvlBal:Rs52300.00. Not you? Call 18005700 -BOB",
            "VM-BOBTXN-S")!!
        assertTrue(p.isDebit)
        assertEquals("Swiggy", p.merchant)
        assertEquals("4821", p.account)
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

    @Test fun bankChargesAreNamedForWhatTheyAre() {
        val cases = mapOf(
            "Rs.17.70 debited from A/c XX1234 towards SMS alert charges for the quarter. -SBI" to "SMS alerts",
            "Rs.590.00 debited from a/c **4821 on 15-12-26 towards Non Maintenance of Minimum Average Balance charges." to "Low balance penalty",
            "Your Acct XX1156 is debited with INR 21.00 for ATM transaction charges on 14-Dec-26." to "ATM fee",
            "Rs.1,300.00 debited to your HDFC Bank Credit Card XX4821 towards Late Payment Fee." to "Late fee",
            "INR 2,341.50 debited towards Finance Charges on your ICICI Bank Credit Card XX0099" to "Interest charged"
        )
        for ((sms, kind) in cases) {
            val p = TxnParser.parse(sms, "VM-SBIINB")!!
            assertEquals(TxnParser.CHARGE_PREFIX + " \u00b7 " + kind, p.merchant)
            assertEquals(false, p.isPerson)
        }
    }

    @Test fun ordinaryPaymentsAreNotCharges() {
        listOf(
            "Rs.450.00 spent on HDFC Bank Card x4821 at SWIGGY on 2026-12-19. Not you? Call 18002586161 to block",
            "Rs 2000.00 withdrawn at ATM S1ANBN12 from A/c XX1156 on 18-Dec-26. Avl Bal Rs 10,234.00",
            "INR 999.00 debited from A/c XX9921 for annual membership AMAZON PRIME. UPI Ref 412311112222"
        ).forEach { sms ->
            val m = TxnParser.parse(sms, "VM-HDFCBK")?.merchant.orEmpty()
            assertEquals(false, m.startsWith(TxnParser.CHARGE_PREFIX))
        }
    }

    @Test fun ignoresLedgerAppMessages() {
        val khata = "Ravi Stores added Rs.500 received from you. Balance Rs.200. View on Khatabook: https://kbk.link/abc"
        assertNull(TxnParser.parse(khata, "VM-KHATAB-S"))
        assertNull(TxnParser.skipped(khata, "VM-KHATAB-S"))
        assertNotNull(TxnParser.ledgerEntry(khata, "VM-KHATAB-S"))
    }

    @Test fun keepsRealPaymentToALedgerCompany() {
        assertNotNull(TxnParser.parse("Rs.299.00 debited from a/c XX4821 to KHATABOOK UPI Ref 123456789012.", "VM-HDFCBK-S"))
    }
}
