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
}
