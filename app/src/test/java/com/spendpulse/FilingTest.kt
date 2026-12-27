package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/** The "Change which payments?" popup: what each choice changes, now and for new payments. */
class FilingTest {
    private val rows = mutableListOf<Txn>()
    private val start = System.currentTimeMillis() - 30L * 86_400_000L

    private fun change(id: Any?, f: (Txn) -> Txn) = rows.replaceAll { if (it.id == id) f(it) else it }

    private val dao = Proxy.newProxyInstance(TxnDao::class.java.classLoader, arrayOf(TxnDao::class.java)) { _, m, a ->
        when (m.name) {
            "all" -> flowOf(rows)
            "insert" -> { val id = rows.size + 1L; rows.add((a[0] as Txn).copy(id = id)); id }
            "byId" -> rows.firstOrNull { it.id == a[0] }
            "setCategory" -> change(a[0]) {
                it.copy(category = a[1] as String, subCategory = it.subCategory.takeIf { _ -> it.category == a[1] })
            }
            "setSubCategory" -> change(a[0]) { it.copy(subCategory = a[1] as String?) }
            "dropCategory" -> rows.replaceAll { if (it.category == a[0]) it.copy(category = "Other", subCategory = null) else it }
            "allOnce" -> rows.sortedByDescending { it.timestamp }
            "candidates" -> emptyList<Txn>()
            "byUtr", "bySmsId" -> null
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

    private fun pay(day: Int, name: String = "T A MANIKYAM") = runBlocking {
        val p = TxnParser.parse("Rs.500.00 debited from a/c XX4821 to $name UPI Ref 6123456789${10 + day}", "VM-HDFCBK-S")!!
        repo.ingest(p, Source.IMPORT, start + day * 86_400_000L)
    }

    private fun file(i: Int, category: String, sub: String?, reach: Reach, includeOwn: Boolean = false) =
        runBlocking { repo.file(rows[i], category, sub, reach, includeOwn)!! }

    private fun categories() = rows.map { it.category }

    /** Three payments to one person and one to another. */
    @Before fun setUp() {
        Filing.set(Filing.State())
        DeletedTxns.clear()
        pay(0); pay(1); pay(2); pay(2, "RAMESH")
        assertEquals(listOf("Other", "Other", "Other", "Other"), categories())
    }

    @Test fun onlyThisOne() {
        file(1, "Food", "Lunch", Reach.ONE)
        pay(5)
        assertEquals(listOf("Other", "Food", "Other", "Other", "Other"), categories())
        assertEquals("Lunch", rows[1].subCategory)
    }

    @Test fun onlyThisOneKeepsTheUsualForNewOnes() {
        file(0, "Food", "Lunch", Reach.ALL)
        file(2, "Travel", null, Reach.ONE)   // the newest, which new payments used to learn from
        pay(5)
        assertEquals("Food", rows[4].category)
        assertEquals("Lunch", rows[4].subCategory)
    }

    @Test fun thisAndUpcoming() {
        file(1, "Food", null, Reach.UPCOMING)
        pay(5)
        assertEquals(listOf("Other", "Food", "Food", "Other", "Food"), categories())
    }

    @Test fun thisAndPast() {
        file(1, "Food", null, Reach.PAST)
        pay(5)
        assertEquals(listOf("Food", "Food", "Other", "Other", "Other"), categories())
    }

    @Test fun allPayments() {
        file(1, "Food", "Lunch", Reach.ALL)
        pay(5)
        assertEquals(listOf("Food", "Food", "Food", "Other", "Food"), categories())
        assertEquals("Lunch", rows[4].subCategory)
    }

    @Test fun nextLaunchDoesNotSpreadTheChange() = runBlocking {
        for (reach in listOf(Reach.ONE, Reach.UPCOMING, Reach.PAST)) {
            setUpAgain()
            file(1, "Food", null, reach)
            val before = categories()
            repo.fillFromKnownPayees()
            assertEquals(reach.name, before, categories())
        }
    }

    private fun setUpAgain() { rows.clear(); setUp() }

    @Test fun ownChoicesAreKeptUnlessIncluded() {
        file(2, "Travel", null, Reach.ONE)
        val plan = runBlocking { repo.filingPlan(rows[0])!! }
        assertEquals(1, plan.keptOwn("Food", null, Reach.ALL))
        assertEquals(2, plan.hits("Food", null, Reach.ALL).size)
        assertEquals(3, plan.hits("Food", null, Reach.ALL, includeOwn = true).size)
        file(0, "Food", null, Reach.ALL)
        assertEquals("Travel", rows[2].category)
        file(0, "Bills", null, Reach.ALL, includeOwn = true)
        assertEquals("Bills", rows[2].category)
    }

    @Test fun aNewCategoryDoesNotWipeASubAlreadyThere() {
        file(0, "Food", "Lunch", Reach.ONE)
        file(1, "Food", null, Reach.ALL, includeOwn = true)
        assertEquals("Lunch", rows[0].subCategory)
    }

    @Test fun aSubCanBeChangedAndCleared() {
        file(0, "Food", "Lunch", Reach.ALL)
        file(0, "Food", "Bakery", Reach.UPCOMING)
        assertEquals(listOf("Bakery", "Bakery", "Bakery"), rows.take(3).map { it.subCategory })
        file(1, "Food", null, Reach.PAST)
        assertEquals(listOf(null, null, "Bakery"), rows.take(3).map { it.subCategory })
    }

    @Test fun undoPutsEverythingBack() = runBlocking {
        file(0, "Food", "Lunch", Reach.ALL)
        val rowsBefore = rows.toList()
        val state = Filing.state
        for (reach in Reach.values()) {
            repo.undoFiling(file(1, "Travel", null, reach, includeOwn = true))
            assertEquals(reach.name, rowsBefore, rows)
            assertEquals(state, Filing.state)
        }
    }

    @Test fun unknownPayeesAreNeverChangedTogether() {
        rows.clear()
        rows += Txn(id = 1, amountPaise = 1, isDebit = true, merchant = "Unknown", timestamp = 1, category = "Other", source = Source.SMS)
        rows += rows[0].copy(id = 2)
        assertEquals(1, file(0, "Food", null, Reach.ALL).before.size)
        assertEquals("Other", rows[1].category)
        assertTrue(Filing.state.pins.isEmpty())
    }

    @Test fun aDeletedCategoryIsNotUsedForNewPayments() = runBlocking<Unit> {
        file(0, "Mutton shop", null, Reach.ALL)
        repo.deleteCategory("Mutton shop")
        pay(5)
        assertEquals("Other", rows[4].category)
    }

    @Test fun choicesSurviveARestart() {
        val pin = PayeePin("T A MANIKYAM", null, "Food", "Lunch", 42)
        assertEquals(pin, Filing.decode(Filing.encode(pin)))
        assertNull(Filing.decode(""))
    }
}
