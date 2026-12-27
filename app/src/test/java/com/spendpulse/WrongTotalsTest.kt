package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.ParsedTxn
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The fourteen scenarios that used to give wrong totals. */
class WrongTotalsTest {

    internal class FakeDao : TxnDao {
        val rows = mutableListOf<Txn>()
        private var next = 1L
        private fun edit(id: Long, f: (Txn) -> Txn) {
            val i = rows.indexOfFirst { it.id == id }
            if (i >= 0) rows[i] = f(rows[i])
        }
        override suspend fun insert(t: Txn): Long { val id = next++; rows.add(t.copy(id = id)); return id }
        override suspend fun update(t: Txn) = edit(t.id) { t }
        override suspend fun delete(t: Txn) { rows.removeAll { it.id == t.id } }
        override suspend fun deleteByUtrPrefix(prefix: String) {}
        override suspend fun byId(id: Long) = rows.firstOrNull { it.id == id }
        override suspend fun byUtr(utr: String, debit: Boolean) = rows.firstOrNull { it.utr == utr && it.isDebit == debit }
        override suspend fun candidates(amt: Long, debit: Boolean, from: Long, to: Long) =
            rows.filter { (it.amountPaise == amt || it.originalPaise == amt) && it.isDebit == debit && it.timestamp in from..to }
        override fun all(): Flow<List<Txn>> = flowOf(rows)
        override suspend fun cardSpends(from: Long) = rows.count { it.instrument == Instrument.CREDIT_CARD && it.isDebit && !it.excluded && it.timestamp >= from }
        override suspend fun allOnce() = rows.toList()
        override suspend fun bySmsId(id: Long) = rows.firstOrNull { it.smsId == id }
        override suspend fun deleteRepeatedInboxRows() = 0
        override suspend fun renameCategory(from: String, to: String) {}
        override suspend fun repairParsed(id: Long, account: String?, bank: String?, instrument: Instrument, vpa: String?, isPerson: Boolean, merchant: String) {}
        override fun countBlocking() = rows.size
        override suspend fun setMerchant(id: Long, name: String) {}
        override suspend fun setNote(id: Long, note: String) = edit(id) { it.copy(note = note) }
        override suspend fun setCategory(id: Long, category: String) {}
        override suspend fun setSubCategory(id: Long, sub: String?) {}
        override suspend fun dropCategory(name: String) {}
        override suspend fun setExcluded(id: Long, excluded: Boolean) = edit(id) { it.copy(excluded = excluded) }
        override suspend fun setSplit(id: Long, amount: Long, original: Long?, ways: Int) =
            edit(id) { it.copy(amountPaise = amount, originalPaise = original, splitWays = ways) }
        override suspend fun fillUtr(id: Long, utr: String) {}
        private fun edit(match: (Txn) -> Boolean, f: (Txn) -> Txn) = rows.replaceAll { if (match(it)) f(it) else it }
        private fun isPayee(t: Txn, key: String) = t.vpa.equals(key, true) || t.merchant.equals(key, true)
        override suspend fun excludePayee(key: String, note: String) =
            edit({ isPayee(it, key) }) { it.copy(excluded = true, note = it.note.ifEmpty { note }) }
        override suspend fun includePayee(key: String, note: String) =
            edit({ it.note == note && isPayee(it, key) }) { it.copy(excluded = false, note = "") }
    }

    private val rules = object : RuleDao {
        override suspend fun all() = emptyList<CategoryRule>()
        override suspend fun upsert(r: CategoryRule) {}
        override suspend fun renameCategory(from: String, to: String) {}
    }
    private val budgets = object : BudgetDao {
        override fun all(): Flow<List<Budget>> = flowOf(emptyList())
        override suspend fun upsert(b: Budget) {}
        override suspend fun delete(c: String) {}
        override suspend fun deleteWithSubs(c: String) {}
    }
    private val people = object : PersonDao {
        override fun all(): Flow<List<PersonLabel>> = flowOf(emptyList())
        override suspend fun upsert(l: PersonLabel) {}
    }

    private val dao = FakeDao()
    private val repo = TxnRepository(dao, rules, budgets, people)
    private val start = System.currentTimeMillis() - 3_600_000

    @Before fun reset() = DeletedTxns.clear()

    private fun parse(text: String, sender: String? = "VM-HDFCBK-S"): ParsedTxn? = TxnParser.parse(text, sender)

    private fun ingest(text: String, source: Source = Source.SMS, atSec: Long = 0, smsId: Long? = null) = runBlocking {
        val sender = if (source == Source.NOTIFICATION) null else "VM-HDFCBK-S"
        repo.ingest(parse(text, sender)!!, source, start + atSec * 1000, smsId)
    }

    private fun spent() = dao.rows.filter { it.isDebit && !it.excluded }.sumOf { it.amountPaise }

    @Test fun otpWarningDoesNotHideADebit() {
        assertNotNull(parse("Rs.450.00 debited from a/c XX4821 to SWIGGY. Never share your OTP with anyone."))
        assertNull(parse("123456 is your OTP for a payment of Rs.500 at Amazon. Do not share it."))
    }

    @Test fun otpInsideAMerchantName() {
        assertNotNull(parse("Rs.250.00 debited from a/c XX4821 to DOTPE CAFE. UPI Ref 412345678901"))
    }

    @Test fun moneySentToYouIsIncome() {
        for (s in listOf("Rahul paid you \u20B9500.00", "Priya has sent \u20B9200 to you")) assertFalse(s, parse(s, null)!!.isDebit)
        assertTrue(parse("You paid \u20B9450 to Swiggy", null)!!.isDebit)
    }

    @Test fun failedRemindersAndAdvertsAreNotPayments() {
        assertNull(parse("Payment of Rs.999 to AMAZON failed. Amount if debited will be refunded in 3 days."))
        assertNull(parse("Transaction of Rs.5000 on your Card XX4821 was declined. No amount debited."))
        assertNull(parse("Your bill of Rs.1200 is due. Please ensure it is paid by 30-12-26."))
        assertNull(parse("Get Rs.500000 loan credited to your account in 5 mins! Apply now", "VM-BAJAJF-P"))
    }

    @Test fun realPaymentsStillCount() {
        listOf(
            "Rs.500 debited from a/c XX4821 to SHOP. If transaction failed, call 1800123456.",
            "Sent Rs.500.00 from Kotak Bank AC X1234 to abc@ybl on 24-12-26. Not you? Call 1800",
            "Alert: purchase of Rs.500 on your Credit Card XX4821. Total payment due on 05-01-27.",
            "Rs.1500 debited from a/c XX4821 towards loan EMI. Next EMI is due on 05-01-27.",
            "Rs.200 Dr. from A/C XXXXXX4821 and Cr. to abc@ybl. Ref:412345678901. Never share OTP/PIN.",
            "A/C X7390 debited by 450.0 on date 19Dec26 trf to RAMESH Refno 412345678901. If not u? call 1800",
            "Rs.118 debited from a/c XX4821 as cheque return charges for failed ECS",
            "You have received Rs.500 in a/c XX4821. T&C apply."
        ).forEach { assertNotNull(it, parse(it)) }
    }

    @Test fun emiAmountAloneDoesNotExcludeAShopBill() {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = start }
        EmiPlan.add(Emi("t", "Phone", 100000, 6, "Shopping", c.get(1), c.get(2), 99, "croma", 0))
        try {
            ingest("Rs.1000 debited from a/c XX4821 to DMART UPI Ref 555555555555")
            assertEquals(100000, spent())
            ingest("Rs.1000 debited from a/c XX4821 by NACH towards loan EMI", atSec = 600)
            assertEquals(100000, spent())
        } finally { EmiPlan.remove("t") }
    }

    @Test fun unrelatedInAndOutAreNotASelfTransfer() {
        ingest("Rs.500 credited to a/c XX7390 by Rahul UPI Ref 333333333333")
        ingest("Rs.500 debited from a/c XX4821 to DMART UPI Ref 444444444444", atSec = 600)
        assertEquals(50000, spent())
    }

    @Test fun ownTransferSharingAReference() {
        ingest("Rs.5000 debited from a/c XX4821 to 9999999999@ybl UPI Ref 412345678901")
        ingest("Rs.5000 credited to a/c XX7390 UPI Ref 412345678901", atSec = 10)
        assertEquals(2, dao.rows.size)
        assertTrue(dao.rows.all { it.excluded })
    }

    @Test fun reversalIsKept() {
        ingest("Rs.800 debited from a/c XX4821 to SHOP UPI Ref 512345678901")
        ingest("Rs.800 credited to a/c XX4821 as reversal of UPI Ref 512345678901", atSec = 600)
        assertEquals(1, dao.rows.count { !it.isDebit })
    }

    @Test fun twoTeasWithTwoReferences() {
        ingest("Rs.20 debited from a/c XX4821 to RAJU TEA UPI Ref 111111111112")
        ingest("Rs.20 debited from a/c XX4821 to RAJU TEA UPI Ref 222222222223", atSec = 60)
        assertEquals(2, dao.rows.size)
    }

    @Test fun twoShopsMinutesApartButOnePaymentStillMerges() {
        ingest("Rs.100 debited from a/c XX4821 to CHAI POINT UPI Ref 111111111111")
        ingest("You paid \u20B9100 to Metro Parking", Source.NOTIFICATION, atSec = 120)
        assertEquals(2, dao.rows.size)
        ingest("Rs.450 debited from a/c XX4821 to SWIGGY UPI Ref 123456789012", atSec = 900)
        ingest("You paid \u20B9450 to Swiggy", Source.NOTIFICATION, atSec = 905)
        assertEquals(3, dao.rows.size)
    }

    @Test fun rescanAfterASplit() = runBlocking<Unit> {
        val sms = "Rs.900 debited from a/c XX4821 to PIZZA HUT"
        ingest(sms)
        repo.split(dao.rows[0], 3)
        ingest(sms, Source.IMPORT, smsId = 7)
        assertEquals(1, dao.rows.size)
        assertEquals(30000, spent())
    }

    @Test fun rescanAfterADelete() = runBlocking<Unit> {
        val sms = "Rs.900 debited from a/c XX4821 to PIZZA HUT"
        ingest(sms)
        repo.delete(dao.rows[0])
        ingest(sms, Source.IMPORT, smsId = 7)
        assertTrue(dao.rows.isEmpty())
        // A new payment of the same amount the next day is still recorded.
        ingest(sms, atSec = 86_400)
        assertEquals(1, dao.rows.size)
    }

    @Test fun undoingAnOwnAccountCountsEveryPaymentAgain() = runBlocking<Unit> {
        for (i in 1..4) ingest("Rs.${i}00 debited from a/c XX4821 to VPA myself@okaxis UPI Ref 11111111111$i", atSec = i * 1000L)
        repo.setNote(dao.rows[1], "for the trip")
        repo.toggleExcluded(dao.rows[2])
        repo.setNote(dao.rows[2], "not mine")
        repo.markOwnAccount(dao.rows[0])
        assertEquals(0, spent())
        repo.setNote(dao.rows[0], "")
        repo.unmarkOwnAccount(dao.rows[0])
        // The one left out by hand before stays out.
        assertEquals(listOf(false, false, true, false), dao.rows.map { it.excluded })
        assertEquals("for the trip", dao.rows[1].note)
    }
}
