package com.spendpulse

import com.spendpulse.parser.BillPiece
import com.spendpulse.parser.QuickAddParser
import org.junit.Assert.*
import org.junit.Test

class QuickAddParserTest {

    @Test fun voicePullsAmountMerchantAndCategory() {
        val a = QuickAddParser.parseVoice("120 auto")!!
        assertEquals(12000L, a.amountPaise)
        assertEquals("Auto", a.merchant)
        assertEquals("Travel", a.category)

        val b = QuickAddParser.parseVoice("auto-ku 120")!!
        assertEquals(12000L, b.amountPaise)
        assertEquals("Travel", b.category)

        val c = QuickAddParser.parseVoice("spent 250 at dmart")!!
        assertEquals(25000L, c.amountPaise)
        assertEquals("Dmart", c.merchant)
        assertEquals("Groceries", c.category)
    }

    @Test fun voiceWithoutAnAmountIsNothing() {
        assertNull(QuickAddParser.parseVoice("hello how are you"))
    }

    @Test fun upiQrReadsPayeeAndAmount() {
        val fixed = QuickAddParser.parseUpiQr("upi://pay?pa=dmart@okhdfc&pn=DMart%20Retail&am=250.00&cu=INR")!!
        assertEquals("dmart@okhdfc", fixed.vpa)
        assertEquals("DMart Retail", fixed.name)
        assertEquals(25000L, fixed.amountPaise)

        val static = QuickAddParser.parseUpiQr("upi://pay?pa=ramya@ybl&pn=Ramya&cu=INR")!!
        assertEquals("ramya@ybl", static.vpa)
        assertNull(static.amountPaise)

        assertNull(QuickAddParser.parseUpiQr("https://example.com/foo"))
    }

    @Test fun payLinkKeepsEveryFieldOfAMerchantQr() {
        val qr = "upi://pay?pa=dmart@okhdfc&pn=DMart%20Retail&mc=5411&tr=TXN8841&tid=AB12&url=https%3A%2F%2Fdmart.in%2Fbill&cu=INR"
        val link = QuickAddParser.buildUpiLink(QuickAddParser.parseUpiQr(qr)!!, 25000, "milk")
        assertTrue(link.startsWith("upi://pay?pa=dmart@okhdfc&pn=DMart%20Retail&mc=5411&tr=TXN8841&tid=AB12&url=https%3A%2F%2Fdmart.in%2Fbill&cu=INR"))
        assertTrue(link.contains("&am=250.00"))
        assertTrue(link.contains("&tn=milk"))
        assertFalse(link.contains("%40"))
    }

    @Test fun payLinkForPersonalQrAddsAmountAndNote() {
        val link = QuickAddParser.buildUpiLink(QuickAddParser.parseUpiQr("upi://pay?pa=ramya@ybl&pn=Ramya")!!, 22000, "tea & snacks")
        assertEquals("upi://pay?pa=ramya@ybl&pn=Ramya&am=220.00&cu=INR&tn=tea%20%26%20snacks", link)
    }

    @Test fun payLinkKeepsAFixedAmountAndNeverEditsASignedQr() {
        val fixed = QuickAddParser.buildUpiLink(QuickAddParser.parseUpiQr("upi://pay?pa=shop@icici&pn=Shop&am=99.00&cu=INR&sign=ABC123==")!!, 9900, "x")
        assertEquals("upi://pay?pa=shop@icici&pn=Shop&am=99.00&cu=INR&sign=ABC123==", fixed)
    }

    @Test fun payLinkReadsBackToTheSamePayee() {
        val t = QuickAddParser.parseUpiQr("upi://pay?pa=sree.kumar-1@okaxis&pn=Sreekumar%20B&mc=0000")!!
        val back = QuickAddParser.parseUpiQr(QuickAddParser.buildUpiLink(t, 22000, ""))!!
        assertEquals("sree.kumar-1@okaxis", back.vpa)
        assertEquals("Sreekumar B", back.name)
        assertEquals(22000L, back.amountPaise)
    }

    @Test fun billFindsTotalAndShop() {
        val g = QuickAddParser.parseBill("MORE SUPERMARKET\nGSTIN 29ABCDE\nMilk 60.00\nBread 40.00\nTotal 100.00\nDate 18/12/2026")
        assertEquals(10000L, g.amountPaise)
        assertEquals("MORE SUPERMARKET", g.merchant)
        assertNotNull(g.dateMillis)

        val h = QuickAddParser.parseBill("Sri Krishna Cafe\nInvoice No 4432\nIdli 30\nSub Total Rs 50.00\nGrand Total Rs 55.00")
        assertEquals(5500L, h.amountPaise)
        assertEquals("Sri Krishna Cafe", h.merchant)
    }

    /** A restaurant bill photographed at a slant, in the column order the text reader gives. */
    private fun slantedBill(total: String) = listOf(
        "Date: 11/10/25" to listOf(79, 309, 357, 304, 34), "Cashier: admin" to listOf(76, 392, 355, 385, 29),
        "Item" to listOf(79, 471, 165, 471, 27),
        "Kadai Mushroom" to listOf(87, 572, 394, 565, 33), "Tandoori Roti" to listOf(88, 630, 333, 624, 34),
        "(TANDOORI ROTI" to listOf(97, 677, 417, 664, 36), "PLAIN)" to listOf(99, 721, 224, 718, 38),
        "Crispy Corn" to listOf(112, 881, 322, 872, 33), "Hara Bara Kabab" to listOf(116, 938, 418, 919, 34),
        "Dine In: 14" to listOf(427, 295, 648, 286, 27), "Bill No.: 5135" to listOf(434, 377, 677, 369, 28),
        "Qty. Price Amount" to listOf(433, 460, 781, 446, 34),
        "1" to listOf(467, 555, 482, 555, 27), "2" to listOf(468, 614, 487, 614, 31),
        "355.00 355.00" to listOf(514, 550, 785, 542, 34), "65.00 130.00" to listOf(539, 608, 787, 600, 33),
        "325.00 325.00" to listOf(527, 851, 798, 842, 31), "315.00 315.00" to listOf(530, 907, 802, 899, 32),
        "Total Qty: 8" to listOf(339, 1226, 551, 1217, 31),
        "Sub" to listOf(598, 1188, 665, 1188, 28), "Total" to listOf(580, 1235, 668, 1231, 30),
        "CGST 2.5%" to listOf(453, 1284, 666, 1279, 31), "SGST 2.5%" to listOf(452, 1330, 667, 1326, 32),
        "Round off" to listOf(457, 1416, 597, 1415, 24), "Grand Total" to listOf(326, 1463, 596, 1462, 36),
        "1345.00" to listOf(675, 1205, 826, 1204, 32), "33.63" to listOf(724, 1273, 831, 1273, 31),
        "33.63" to listOf(724, 1322, 831, 1322, 31), "-0.26" to listOf(761, 1411, 839, 1411, 26),
        total to listOf(612, 1458, 838, 1455, 36)
    ).map { (t, p) -> BillPiece(t, p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4].toFloat()) }

    @Test fun slantedBillGoesBackIntoRows() {
        val rows = QuickAddParser.billRows(slantedBill("\u20b91412.00")).lines()
        assertTrue(rows.toString(), "Kadai Mushroom 1 355.00 355.00" in rows)
        assertTrue(rows.toString(), "Tandoori Roti 2 65.00 130.00" in rows)
        assertTrue(rows.toString(), "Grand Total \u20b91412.00" in rows)
        assertEquals("", QuickAddParser.billRows(emptyList()))
    }

    @Test fun slantedBillGivesTheGrandTotal() {
        // The rupee sign read properly, dropped, and misread as a digit or letter; the dot as a comma.
        listOf("\u20b91412.00", "1412.00", "21412.00", "71412,00", "R1412.00", "\u20b9 1,412.00", "2 1412.00").forEach {
            assertEquals(it, 141200L, QuickAddParser.parseBill(QuickAddParser.billRows(slantedBill(it))).amountPaise)
        }
    }

    @Test fun billTotalIsNotACountATaxRateOrAPhoneNumber() {
        fun amount(s: String) = QuickAddParser.parseBill(s).amountPaise
        assertNull(amount("Shop\nTotal Qty: 8"))
        assertEquals(134500L, amount("Shop\nTotal 8 1345.00\n9094004000"))
        assertEquals(50000L, amount("Shop\nTotal (incl. GST): Rs. 500"))
        assertEquals(12550L, amount("Shop\nTotal\n125.5"))
        assertNull(amount("Shop\nTotal 9094004000"))
        // Real totals that merely start with a 2 stay as they are.
        assertEquals(210000L, amount("Shop\nSub Total 2000.00\nGST 5% 100.00\nGrand Total 2100.00"))
        assertEquals(210500L, amount("Shop\nRice 1000.00\nOil 1000.00\nSalt 105.00\nTotal 2105.00"))
        assertEquals(2141200L, amount("Shop\nSub Total 20392.00\nGrand Total 21412.00"))
    }
}
