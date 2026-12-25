package com.spendpulse

import com.spendpulse.data.Notice
import com.spendpulse.data.NoticeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeTest {
    @Test fun amountsCanBeShownOrMasked() {
        val text = Notice.amount(25000) + " of " + Notice.amount(50000)
        assertEquals("250 of 500", Notice.render(text) { (it / 100).toString() })
        assertEquals("** of **", Notice.render(text) { "**" })
    }

    @Test fun survivesSaving() {
        val n = Notice("txn:7", 100, NoticeType.PAID, "Spent\tat\nShop", "Food", 7, true)
        assertEquals(n.copy(title = "Spent at Shop"), Notice.decode(Notice.encode(n)))
        assertNull(Notice.decode("bad row"))
    }
}
