package com.spendpulse

import com.spendpulse.data.NoticeStore
import com.spendpulse.data.ReviewInbox
import com.spendpulse.data.Source
import com.spendpulse.parser.ParsedTxn
import com.spendpulse.parser.TxnParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** "Check these": a message sent again is one card, and one already answered is not asked again. */
class ReviewRepeatTest {
    private val now = System.currentTimeMillis() - 3_600_000
    private val minute = 60_000L
    private val day = 24 * 60 * minute
    private val urgent = "URGENT: Rs 1,100 is due on your loan. Ignore if already paid."

    @Before fun reset() { ReviewInbox.reset(); NoticeStore.clear() }

    private fun list() = ReviewInbox.items.value
    private fun skipped(text: String, sender: String? = "VM-ABCFIN-S") = TxnParser.skipped(text, sender)!!
    private fun add(p: ParsedTxn, at: Long, source: Source = Source.SMS, reason: String = ReviewInbox.SKIPPED) =
        ReviewInbox.add(p, source, at, reason)
    private fun failed(ref: String?, name: String = "RAVI") =
        skipped("Rs.450.00 debited from A/c XX1234 to $name but the transaction failed." + (ref?.let { " Ref $it" } ?: ""), "VM-HDFCBK-S")

    @Test fun aShoutedWordIsNotTheName() {
        assertEquals("Unknown", skipped(urgent).merchant)
        // A real shouted name after it is still found.
        assertEquals("SWIGGY", TxnParser.parse("URGENT SWIGGY Rs.250.00 debited A/c XX1234", "VM-HDFCBK-S")!!.merchant)
    }

    @Test fun theNameStopsWhereTheWordingStarts() {
        val names = mapOf(
            "URGENT: Rs 1,100 is due on your loan. Please pay today to avoid charges, ignore if paid" to "Unknown",
            "Your EMI of Rs.1100 is overdue. Pay now to avoid late fee. Already paid? Ignore." to "EMI",
            "Your payment of Rs 1100 has failed. Please pay now to continue. Paid already? Ignore" to "Unknown",
            "Your UPI payment of Rs 500 to SWIGGY failed. Amount if debited will be refunded" to "SWIGGY",
            "Rs.450.00 debited from A/c XX1234 to RAVI but the transaction failed. Ref 612345678901" to "RAVI",
            "Payment of Rs 299 to Airtel is pending. Please pay to continue. Ignore if paid" to "Airtel",
            "Transaction of Rs.2000 at AMAZON declined on your Card XX1234 due to insufficient funds. Not paid" to "AMAZON",
            "Rs.1,100 will be debited from your a/c XX1234 on 30-Dec-26 towards NETFLIX. Maintain balance" to "NETFLIX"
        )
        for ((text, name) in names) assertEquals(text, name, skipped(text, "VM-HDFCBK-S").merchant)
        val ravi = failed("612345678901")
        assertEquals(listOf(45_000L, "1234", "612345678901"), listOf(ravi.amountPaise, ravi.account, ravi.utr))
    }

    @Test fun answeringClearsItFromTheBell() {
        add(skipped(urgent), now)
        add(skipped(urgent), now + day)
        add(failed("612345678901"), now)
        assertEquals(2, NoticeStore.items.value.count { !it.read })
        ReviewInbox.remove(list().first { it.paise == 110_000L }.id)
        assertEquals(1, NoticeStore.items.value.count { !it.read })
        ReviewInbox.clear()
        assertEquals(0, NoticeStore.items.value.count { !it.read })
    }

    @Test fun anIgnoredMessageDoesNotComeBack() {
        add(skipped(urgent), now)
        ReviewInbox.remove(list().single().id)
        for (gap in listOf(minute, 10 * minute, day, 20 * day)) add(skipped(urgent), now + gap)
        assertTrue(list().isEmpty())
        assertEquals("the bell counts it once", 1, NoticeStore.items.value.size)
    }

    @Test fun ignoreAllIsRememberedToo() {
        add(skipped(urgent), now)
        add(failed("612345678901"), now)
        ReviewInbox.clear()
        add(skipped(urgent), now + day)
        add(failed("612345678901"), now + day)
        assertTrue(list().isEmpty())
    }

    @Test fun repeatedRemindersAreOneCardWithTheLatestTime() {
        repeat(4) { add(skipped(urgent), now + it * day) }
        assertEquals(now + 3 * day, list().single().at)
        assertEquals(1, NoticeStore.items.value.size)
    }

    @Test fun nextMonthsBillIsAskedAboutAgain() {
        add(skipped(urgent), now)
        ReviewInbox.clear()
        add(skipped(urgent), now + 28 * day)
        assertEquals(1, list().size)
    }

    @Test fun anotherFailedPaymentIsStillShown() {
        add(failed("612345678901"), now)
        ReviewInbox.clear()
        add(failed("612345678902"), now + minute)
        assertEquals("612345678902", list().single().utr)
        add(failed(null, "MEENA"), now + day)
        assertEquals(2, list().size)
    }

    @Test fun anotherAmountOrSenderIsStillShown() {
        add(skipped(urgent), now)
        ReviewInbox.clear()
        add(skipped(urgent.replace("1,100", "1,200")), now + day)
        add(skipped(urgent, "VM-XYZCRD-S"), now + day)
        assertEquals(2, list().size)
    }

    @Test fun aMergedPaymentIsAskedAboutEachTime() {
        val p = TxnParser.parse("Rs.20.00 debited from A/c XX1234 to TEA STALL", "VM-HDFCBK-S")!!
        add(p, now, reason = ReviewInbox.MERGED)
        ReviewInbox.clear()
        add(p, now + minute, reason = ReviewInbox.MERGED)
        assertTrue(list().isEmpty())
        add(p, now + day, reason = ReviewInbox.MERGED)
        assertEquals(1, list().size)
    }
}
