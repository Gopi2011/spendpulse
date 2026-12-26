package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.StatementCsv
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Payments saved as "Unknown" by an older version are named from their own message after an update. */
class NameUnknownsTest {
    private val rows = mutableListOf<Txn>()

    private fun change(id: Any?, f: (Txn) -> Txn) = rows.indices.forEach { if (rows[it].id == id) rows[it] = f(rows[it]) }

    /** Only what these flows call; the matching mirrors the SQL. */
    private val dao = Proxy.newProxyInstance(TxnDao::class.java.classLoader, arrayOf(TxnDao::class.java)) { _, m, a ->
        when (m.name) {
            "all" -> flowOf(rows)
            "allOnce" -> rows.reversed()
            "bySmsId" -> rows.firstOrNull { it.smsId == a[0] }
            "byUtr" -> rows.firstOrNull { it.utr == a[0] && it.isDebit == a[1] }
            "candidates" -> rows.filter { it.amountPaise == a[0] && it.isDebit == a[1] && it.timestamp in (a[2] as Long)..(a[3] as Long) }
            "insert" -> { val id = rows.size + 1L; rows.add((a[0] as Txn).copy(id = id)); id }
            "update" -> { val t = a[0] as Txn; change(t.id) { t } }
            "setCategory" -> change(a[0]) { it.copy(category = a[1] as String) }
            "setSubCategory" -> change(a[0]) { it.copy(subCategory = a[1] as String?) }
            "repairParsed" -> change(a[0]) {
                it.copy(
                    account = a[1] as String?, bank = a[2] as String?, instrument = a[3] as Instrument,
                    vpa = a[4] as String?, isPerson = a[5] as Boolean, merchant = a[6] as String
                )
            }
            "fillUtr" -> change(a[0]) { it.copy(utr = a[1] as String?) }
            "setExcluded", "setNote" -> Unit
            else -> error(m.name)
        }
    } as TxnDao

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

    private val at = 1_790_000_000_000L

    private fun saved(merchant: String = "Unknown", smsId: Long? = null, utr: String? = null, category: String = "Other", vpa: String? = null) =
        rows.add(Txn(rows.size + 1L, 34_720, true, merchant, utr = utr, timestamp = at, category = category, source = Source.SMS, smsId = smsId, vpa = vpa))

    private fun iob(payee: String) = TxnParser.parse(
        "Your a/c XXXXX76 debited for payee $payee for Rs. 347.20 on 2026-12-26, ref 672673528969.If not you, report to your bank immediately-IOB.",
        "VM-IOBCHN-S"
    )!!

    @Test fun namedByInboxIdReferenceOrTime() = runBlocking {
        saved(smsId = 7)
        assertTrue(repo.nameUnknown(iob("DMART"), 7, at))
        saved(utr = "672673528969")
        assertTrue(repo.nameUnknown(iob("DMART"), 8, at + 3_600_000))
        saved()
        assertTrue(repo.nameUnknown(iob("DMART").copy(utr = null), 9, at + 60_000))
        assertEquals(listOf("DMART", "DMART", "DMART"), rows.map { it.merchant })
        assertEquals(listOf("Groceries", "Groceries", "Groceries"), rows.map { it.category })
        assertFalse(repo.hasUnnamed())
    }

    @Test fun nothingElseIsTouchedOrAdded() = runBlocking {
        saved("Milk man", smsId = 1, category = "Food")       // a name the user typed
        assertFalse(repo.nameUnknown(iob("DMART"), 1, at))
        assertFalse(repo.nameUnknown(iob("DMART").copy(amountPaise = 5), 2, at))   // no such payment
        saved(smsId = 3, category = "Travel")                 // unnamed, but filed by the user
        assertTrue(repo.nameUnknown(iob("DMART"), 3, at))
        assertEquals(listOf("Food", "Travel"), rows.map { it.category })
        assertEquals("Milk man", rows[0].merchant)
        assertEquals(2, rows.size)
    }

    /** Two unnamed payments of one amount at one time: no telling which is which, so neither is guessed. */
    @Test fun doesNotGuessBetweenTwo() = runBlocking {
        saved(); saved()
        assertFalse(repo.nameUnknown(iob("DMART").copy(utr = null), 9, at))
        assertEquals(listOf("Unknown", "Unknown"), rows.map { it.merchant })
    }

    @Test fun aBareHandleGetsItsName() = runBlocking {
        saved("KUMAR-9876543210@ybl", smsId = 4, vpa = "KUMAR-9876543210@ybl")
        assertTrue(repo.nameUnknown(iob("RAVI KUMAR"), 4, at))
        assertEquals("RAVI KUMAR", rows[0].merchant)
    }

    /** The bank says only "a/c ending 4321"; the UPI app's alert a moment later has the name. */
    @Test fun aRealNameReplacesAStandIn() = runBlocking {
        val sms = TxnParser.parse("Your a/c no. XXXXX76 is debited for Rs.500.00 on 2026-12-20 and credited to a/c no. XXXXX4321 (UPI Ref no 560699645383) -IOB", "VM-IOBCHN-S")!!
        repo.ingest(sms, Source.SMS, at)
        assertEquals("Account ending 4321", rows.single().merchant)
        repo.ingest(TxnParser.parse("You paid \u20B9500.00 to Murugan Stores")!!, Source.NOTIFICATION, at + 20_000)
        assertEquals("Murugan Stores", rows.single().merchant)
    }

    @Test fun twoCashWithdrawalsStayTwo() = runBlocking {
        val p = TxnParser.parse("ICICI Bank Acc XX921 debited Rs. 10,000.00 on 20-Dec-26 NFS CASH WDL. Avb Bal Rs. 3,943.84.", "JD-ICICIB-S")!!
        repo.ingest(p, Source.SMS, at)
        repo.ingest(p, Source.SMS, at + 60_000)
        assertEquals(2, rows.size)
    }

    private val day = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(java.util.Date(at))
    private fun statement(vararg narrations: String) = StatementCsv.parse(
        "Date,Narration,Chq./Ref.No.,Withdrawal Amt.,Deposit Amt.\n" + narrations.joinToString("\n") { "$day,$it,347.20," }
    )

    /** The bank's SMS gave the UPI number and no name; its statement has both. */
    @Test fun aStatementNamesAnUnknownPayment() = runBlocking {
        saved(utr = "672673528969")
        val r = repo.importStatement(statement("UPI-RAVI KUMAR-RAVI@YBL-YESB0000001-672673528969-PAID,0000672673528969"))
        assertEquals(listOf(0, 1, 1), listOf(r.added, r.alreadyKnown, r.named))
        assertEquals("RAVI KUMAR", rows.single().merchant)
        // Reading the same statement again changes nothing.
        assertEquals(0, repo.importStatement(statement("UPI-RAVI KUMAR-RAVI@YBL-YESB0000001-672673528969-PAID,0000672673528969")).named)
    }

    @Test fun aStatementNamesAShopAndFilesIt() = runBlocking {
        saved()
        assertEquals(1, repo.importStatement(statement("UPI/DR/672673528969/DMART/HDFC/dmart@hdfcbank/bill,")).named)
        assertEquals("DMART" to "Groceries", rows.single().let { it.merchant to it.category })
        assertEquals("672673528969", rows.single().utr)
    }

    @Test fun aNameAlreadyThereIsKept() = runBlocking {
        saved("Milk man", utr = "672673528969")
        assertEquals(0, repo.importStatement(statement("UPI-RAVI KUMAR-RAVI@YBL-YESB0000001-672673528969-PAID,")).named)
        assertEquals("Milk man", rows.single().merchant)
    }

    /** Two payments of one amount that day and no shared number: either name could be wrong. */
    @Test fun aStatementDoesNotGuessBetweenTwo() = runBlocking {
        saved(); saved()
        repeat(2) {
            val r = repo.importStatement(statement("UPI-RAVI KUMAR-RAVI@YBL-YESB0000001-672673528969-PAID,", "UPI-DMART-DMART@YBL-YESB0000001-672673528970-PAID,"))
            assertEquals(listOf(0, 0), listOf(r.added, r.named))
        }
        assertEquals(listOf("Unknown", "Unknown"), rows.map { it.merchant })
    }
}
