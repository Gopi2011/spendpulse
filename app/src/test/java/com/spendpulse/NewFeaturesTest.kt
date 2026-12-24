package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.Categorizer
import com.spendpulse.parser.QuickAddParser
import com.spendpulse.parser.StatementCsv
import com.spendpulse.parser.StatementRow
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Import, parser, category rule, review, edit and backup behaviour. */
class NewFeaturesTest {

    private val dao = WrongTotalsTest.FakeDao()
    private val repo = TxnRepository(
        dao,
        object : RuleDao {
            override suspend fun all() = emptyList<CategoryRule>()
            override suspend fun upsert(r: CategoryRule) {}
            override suspend fun renameCategory(from: String, to: String) {}
        },
        object : BudgetDao {
            override fun all(): Flow<List<Budget>> = flowOf(emptyList())
            override suspend fun upsert(b: Budget) {}
            override suspend fun delete(c: String) {}
            override suspend fun deleteWithSubs(c: String) {}
        },
        object : PersonDao {
            override fun all(): Flow<List<PersonLabel>> = flowOf(emptyList())
            override suspend fun upsert(l: PersonLabel) {}
        }
    )
    private val now = System.currentTimeMillis() - 3_600_000

    @Before fun reset() { DeletedTxns.clear(); ReviewInbox.clear() }

    private fun p(text: String) = TxnParser.parse(text, "VM-HDFCBK-S")

    @Test fun drCrColumnDecidesTheDirection() {
        val rows = StatementCsv.parse(
            "Date,Narration,Amount,Dr/Cr\n01/12/2026,SALARY,50000.00,CR\n02/12/2026,RENT,12000.00,DR\n"
        )
        assertEquals(listOf(false, true), rows.map { it.isDebit })
        assertEquals(listOf(5_000_000L, 1_200_000L), rows.map { it.amountPaise })
    }

    @Test fun twoIdenticalStatementRowsAreTwoPayments() = runBlocking {
        val row = StatementRow(now, "TEA STALL", 2_000, true, null)
        assertEquals(2, repo.importStatement(listOf(row, row)).added)
        assertEquals(0, repo.importStatement(listOf(row, row)).added)
        assertEquals(2, dao.rows.size)
    }

    @Test fun halfRupeesAreNotCutShort() {
        assertEquals(1_005L, QuickAddParser.parseVoice("10.05 tea")?.amountPaise)
        assertEquals(29_999L, QuickAddParser.parseVoice("299.99 book")?.amountPaise)
    }

    @Test fun balanceWrittenFirstIsNotTheAmount() {
        val t = p("Avl Bal Rs.12,000.00. Rs.250.00 debited from a/c XX1234 to SWIGGY. UPI Ref 412345678901")
        assertEquals(25_000L, t?.amountPaise)
    }

    @Test fun moreUpiAppsAreRead() {
        assertTrue(TxnParser.readsNotification("in.org.npci.upiapp", "Paid Rs.50"))
        assertTrue(TxnParser.readsNotification("com.naviapp", "Paid Rs.50"))
        assertTrue(TxnParser.readsNotification(TxnParser.AMAZON, "Rs.50 paid using Amazon Pay UPI"))
        assertFalse(TxnParser.readsNotification(TxnParser.AMAZON, "Deal of the day: Rs.499 only"))
        assertFalse(TxnParser.readsNotification("com.whatsapp", "Paid Rs.50 using UPI"))
    }

    @Test fun cardBillIsNotCountedTwice() = runBlocking {
        repo.ingest(p("Rs.900.00 spent on HDFC Bank Credit Card xx4321 at AMAZON on 01-12-26")!!, Source.SMS, now - 86_400_000)
        val bill = p("Rs.900.00 debited from A/c XX1234 towards HDFC Credit Card bill payment. Ref 512345678901")!!
        assertTrue(bill.cardBill)
        repo.ingest(bill, Source.SMS, now)
        val ack = p("Payment of Rs.900.00 received towards your Credit Card xx4321")!!
        assertFalse(ack.isDebit)
        repo.ingest(ack, Source.SMS, now + 60_000)
        assertEquals(90_000L, dao.rows.filter { it.isDebit && !it.excluded }.sumOf { it.amountPaise })
        assertEquals(0L, dao.rows.filter { !it.isDebit && !it.excluded }.sumOf { it.amountPaise })
    }

    @Test fun cardBillCountsWhenCardPurchasesAreNotTracked() = runBlocking {
        repo.ingest(p("Rs.900.00 debited from A/c XX1234 towards HDFC Credit Card bill payment. Ref 512345678901")!!, Source.SMS, now)
        assertFalse(dao.rows.single().excluded)
    }

    @Test fun aCardPurchaseIsNotABillPayment() {
        assertFalse(p("Rs.900.00 spent on HDFC Bank Credit Card xx4321 at AMAZON. Payment of bill due later")!!.cardBill)
    }

    @Test fun categoryRulesMatchWholeWords() {
        val rules = mapOf("om" to "Rent")
        assertNotEquals("Rent", Categorizer.categorize("Zomato", rules))
        assertEquals("Rent", Categorizer.categorize("OM Stores", rules))
    }

    @Test fun skippedMessageCanBeAddedByHand() = runBlocking {
        val text = "Rs.450.00 debited from A/c XX1234 to RAVI but the transaction failed. Ref 612345678901"
        assertNull(p(text))
        val skipped = TxnParser.skipped(text, "VM-HDFCBK-S")!!
        ReviewInbox.add(skipped, Source.SMS, now, ReviewInbox.SKIPPED)
        ReviewInbox.add(skipped, Source.NOTIFICATION, now + 1_000, ReviewInbox.SKIPPED)
        assertEquals(1, ReviewInbox.items.value.size)
        repo.addReviewed(ReviewInbox.items.value.single())
        assertEquals(45_000L, dao.rows.single().amountPaise)
        assertTrue(ReviewInbox.items.value.isEmpty())
    }

    @Test fun anOtpIsNeverListed() {
        assertNull(TxnParser.skipped("123456 is your OTP for payment of Rs.450.00. Do not share it.", "VM-HDFCBK-S"))
    }

    @Test fun editedAmountStaysEditedAfterAReread() = runBlocking {
        val parsed = p("Rs.250.00 debited from a/c XX1234 to SWIGGY. UPI Ref 412345678901")!!
        repo.ingest(parsed, Source.SMS, now)
        repo.edit(dao.rows.single(), 26_000, true, now)
        assertEquals(26_000L, dao.rows.single().amountPaise)
        repo.ingest(parsed, Source.IMPORT, now)
        assertEquals(1, dao.rows.size)
    }

    @Test fun backupNeedsTheRightPassword() {
        val sealed = BackupCodec.seal("secret data".toByteArray(), "correct-horse")
        assertEquals("secret data", BackupCodec.open(sealed, "correct-horse")?.let { String(it) })
        assertNull(BackupCodec.open(sealed, "wrong-password"))
        sealed[sealed.size - 1] = (sealed.last() + 1).toByte()
        assertNull(BackupCodec.open(sealed, "correct-horse"))
    }

    @Test fun backupKeepsEveryValueAndType() {
        val snapshot = Snapshot(
            listOf(Txn(id = 7, amountPaise = 12_345, isDebit = true, merchant = "A \"B\"", account = null, utr = "1",
                timestamp = now, category = "Food", source = Source.MANUAL, note = "n", originalPaise = 24_690, splitWays = 2)),
            listOf(CategoryRule("om", "Rent")), listOf(Budget("Total", 100)), listOf(PersonLabel("k", "Ravi")),
            mapOf("x" to mapOf("b" to true, "i" to 1, "l" to 1L, "f" to 1.5f, "s" to "t", "set" to setOf("a", "b")))
        )
        assertEquals(snapshot, BackupJson.decode(BackupJson.encode(snapshot)))
    }
}
