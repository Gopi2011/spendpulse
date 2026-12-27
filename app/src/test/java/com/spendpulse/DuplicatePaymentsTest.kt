package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** One payment told twice, by the bank's SMS and by the UPI app, must be one entry. */
class DuplicatePaymentsTest {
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
    private val dao = WrongTotalsTest.FakeDao()
    private val repo = TxnRepository(dao, rules, budgets, people)
    private val start = System.currentTimeMillis() - 3_600_000L

    private val bankSms = "Rs.500.00 debited from a/c XX4821 to T A MANIKYAM UPI Ref 612345678901"
    private val appAlert = "You paid \u20B9500 to Manickam"

    @Before fun reset() = DeletedTxns.clear()

    private fun ingest(text: String, source: Source, atMin: Double = 0.0) = runBlocking {
        val sender = if (source == Source.NOTIFICATION) null else "VM-HDFCBK-S"
        repo.ingest(TxnParser.parse(text, sender)!!, source, start + (atMin * 60_000).toLong())
    }

    @Test fun oneNameSpeltTwoWaysIsOnePayment() {
        ingest(bankSms, Source.SMS)
        ingest(appAlert, Source.NOTIFICATION, atMin = 3.0)
        assertEquals(1, dao.rows.size)
    }

    @Test fun lateBankSmsJoinsTheAppAlert() {
        ingest(appAlert, Source.NOTIFICATION)
        ingest(bankSms, Source.SMS, atMin = 20.0)
        assertEquals("612345678901", dao.rows.single().utr)
    }

    @Test fun repostedNotificationKeepsItsFirstTime() {
        val now = start + 40 * 60_000L
        assertEquals(start, TxnRepository.alertTime(start, now))
        // No time of its own, or a time that makes no sense: when it was read.
        assertEquals(now, TxnRepository.alertTime(0, now))
        assertEquals(now, TxnRepository.alertTime(now + 3_600_000L, now))
        assertEquals(now, TxnRepository.alertTime(now - 30L * 86_400_000L, now))
    }

    @Test fun aDeletedCopyStaysDeletedWhenTheAppRepostsIt() = runBlocking<Unit> {
        ingest(appAlert, Source.NOTIFICATION)
        repo.delete(dao.rows.single())
        ingest(appAlert, Source.NOTIFICATION)
        assertTrue(dao.rows.isEmpty())
        // Paying the same person the same amount later is a new payment.
        ingest(appAlert, Source.NOTIFICATION, atMin = 30.0)
        assertEquals(1, dao.rows.size)
    }

    @Test fun deletingTheCopyDoesNotHideTheBankSms() = runBlocking<Unit> {
        ingest(appAlert, Source.NOTIFICATION)
        repo.delete(dao.rows.single())
        ingest(bankSms, Source.SMS, atMin = 1.0)
        assertEquals(1, dao.rows.size)
    }

    @Test fun differentPeopleAreStillTwoPayments() {
        ingest(bankSms, Source.SMS)
        ingest("You paid \u20B9500 to Murugan", Source.NOTIFICATION, atMin = 3.0)
        ingest("You paid \u20B9500 to Manikandan", Source.NOTIFICATION, atMin = 4.0)
        assertEquals(3, dao.rows.size)
    }

    @Test fun sharedSurnameIsNotEnoughForALateMatch() {
        ingest("Rs.500.00 debited from a/c XX4821 to RAVI KUMAR UPI Ref 612345678901", Source.SMS)
        ingest("You paid \u20B9500 to Suresh Kumar", Source.NOTIFICATION, atMin = 20.0)
        assertEquals(2, dao.rows.size)
    }

    @Test fun payingTheSamePersonTwiceIsTwoPayments() {
        ingest(bankSms, Source.SMS)
        ingest(appAlert, Source.NOTIFICATION, atMin = 0.1)
        ingest(appAlert, Source.NOTIFICATION, atMin = 10.0)
        ingest(bankSms.replace("612345678901", "698765432109"), Source.SMS, atMin = 10.1)
        assertEquals(2, dao.rows.size)
    }

    private fun saved(name: String, source: Source, atMin: Int, utr: String? = null, note: String = "", sub: String? = null) =
        runBlocking {
            dao.insert(Txn(amountPaise = 50_000, isDebit = true, merchant = name, utr = utr, timestamp = start + atMin * 60_000L,
                category = if (sub == null) "Other" else "Home & Rent", subCategory = sub, source = source, note = note))
        }

    @Test fun copiesAlreadySavedAreJoinedAndTheUsersOwnIsKept() = runBlocking<Unit> {
        saved("T A MANIKYAM", Source.SMS, 0, "612345678901", "mutton", "House help")
        saved("Manickam", Source.NOTIFICATION, 3)
        assertEquals(1, repo.joinSavedCopies(emptySet()))
        assertEquals("mutton", dao.rows.single().note)
        assertEquals("House help", dao.rows.single().subCategory)
    }

    @Test fun theFiledCopyKeepsTheBankReference() = runBlocking<Unit> {
        saved("T A MANIKYAM", Source.SMS, 0, "612345678901")
        saved("Manickam", Source.NOTIFICATION, 3, note = "mutton", sub = "House help")
        repo.joinSavedCopies(emptySet())
        assertEquals("mutton", dao.rows.single().note)
        assertEquals("612345678901", dao.rows.single().utr)
    }

    @Test fun savedPaymentsThatMayBeRealAreLeft() = runBlocking<Unit> {
        val a = saved("T A MANIKYAM", Source.SMS, 0, "612345678901")
        val b = saved("Manickam", Source.NOTIFICATION, 3)
        // The user said both are real.
        assertEquals(0, repo.joinSavedCopies(setOf(NotDuplicates.keyOf(a, b))))
        dao.rows.clear()
        saved("T A MANIKYAM", Source.SMS, 0, "612345678901", note = "mutton")
        saved("Manickam", Source.NOTIFICATION, 3, note = "chicken")
        assertEquals(0, repo.joinSavedCopies(emptySet()))
        dao.rows.clear()
        saved("T A MANIKYAM", Source.SMS, 0, "612345678901")
        saved("Manickam", Source.SMS, 3, "698765432109")
        assertEquals(0, repo.joinSavedCopies(emptySet()))
    }
}
