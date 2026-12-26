package com.spendpulse

import com.spendpulse.parser.StatementPayees
import com.spendpulse.parser.TxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatementPayeeTest {
    private fun name(s: String) = StatementPayees.of(s).name

    @Test fun findsTheNameInEachBanksOrder() {
        for (s in listOf(
            "UPI-RAVI KUMAR-RAVI@YBL-YESB0000001-412345678901-PAID VIA PHONEPE",
            "UPI-RAVI KUMAR-9876543210-2@YBL-HDFC0000001-412345678901-RENT",
            "TO TRANSFER-UPI/DR/412345678901/RAVI KUMAR/YESB/ravi@ybl/Rent",
            "WDL TFR UPI/DR/412345678901/RAVI KUMAR/YESB/ravi@ybl/Rent",
            "UPI/RAVI KUMAR/ravi@ybl/Payment from Ph/YES BANK/412345678901/ABC123",
            "UPI/P2A/412345678901/RAVI KUMAR/YES BANK/Rent",
            "NEFT DR-HDFC0001234-RAVI KUMAR-NETBANK, MUM-N123456789",
            "IMPS-412345678901-RAVI KUMAR-HDFC-XXXXXXXX1234-RENT"
        )) assertEquals(s, "RAVI KUMAR", name(s))
        assertEquals("SWIGGY", name("POS 416021XXXXXX1234 SWIGGY"))
    }

    /** What someone typed as a remark is not who they paid. */
    @Test fun aRemarkIsNotAName() {
        for (s in listOf(
            "UPI/412345678901/lunch/ravi@ybl/YES BANK", "UPI/412345678901/Payment from Ph/ravi@ybl/YES BANK",
            "UPI/ravi@ybl/lunch/YES BANK/412345678901", "MMT/IMPS/412345678901/rent/RAVI/HDFC", "UPI/412345678901/UPI", "INTEREST PAID"
        )) assertNull(s, name(s))
        assertEquals("ravi@ybl", StatementPayees.of("UPI/412345678901/lunch/ravi@ybl/YES BANK").vpa)
    }

    @Test fun theLongNotificationTextGivesTheName() {
        val p = TxnParser.parseNotification("Payment successful", "\u20B9500 paid. UPI Ref 412345678901", "\u20B9500 paid to Murugan Stores. UPI Ref 412345678901")!!
        assertEquals("Murugan Stores", p.merchant)
        assertEquals(50_000L, p.amountPaise)
    }

    /** An advert under a payment, or a payment only the long text mentions, changes nothing. */
    @Test fun theLongTextNeverMakesOrChangesAPayment() {
        val p = TxnParser.parseNotification(null, "\u20B9500 paid to Ravi", "\u20B9900 paid to Someone Else")!!
        assertEquals("Ravi" to 50_000L, p.merchant to p.amountPaise)
        assertEquals(50_000L, TxnParser.parseNotification(null, "\u20B9500 paid. UPI Ref 412345678901", "\u20B9900 paid to Someone Else")!!.amountPaise)
        assertNull(TxnParser.parseNotification("Rewards", "Tap to see", "\u20B9500 paid to Ravi"))
    }
}
