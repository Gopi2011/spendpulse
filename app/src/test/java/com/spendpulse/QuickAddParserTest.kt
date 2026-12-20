package com.spendpulse

import com.spendpulse.parser.QuickAddParser
import org.junit.Assert.*
import org.junit.Test

class QuickAddParserTest {

    @Test fun voicePullsAmountMerchantAndCategory() {
        val a = QuickAddParser.parseVoice("120 auto")!!
        assertEquals(12000L, a.amountPaise)
        assertEquals("Auto", a.merchant)
        assertEquals("Commute", a.category)

        val b = QuickAddParser.parseVoice("auto-ku 120")!!
        assertEquals(12000L, b.amountPaise)
        assertEquals("Commute", b.category)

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

    @Test fun billFindsTotalAndShop() {
        val g = QuickAddParser.parseBill("MORE SUPERMARKET\nGSTIN 29ABCDE\nMilk 60.00\nBread 40.00\nTotal 100.00\nDate 18/12/2026")
        assertEquals(10000L, g.amountPaise)
        assertEquals("MORE SUPERMARKET", g.merchant)
        assertNotNull(g.dateMillis)

        val h = QuickAddParser.parseBill("Sri Krishna Cafe\nInvoice No 4432\nIdli 30\nSub Total Rs 50.00\nGrand Total Rs 55.00")
        assertEquals(5500L, h.amountPaise)
        assertEquals("Sri Krishna Cafe", h.merchant)
    }
}
