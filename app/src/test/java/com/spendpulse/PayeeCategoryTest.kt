package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class PayeeCategoryTest {
    private val rows = mutableListOf<Txn>()
    private val saved = mutableMapOf<String, String>()

    private fun change(match: (Txn) -> Boolean, f: (Txn) -> Txn) =
        rows.indices.forEach { if (match(rows[it])) rows[it] = f(rows[it]) }

    /** Only what these flows call; the matching mirrors the SQL. */
    @Suppress("UNCHECKED_CAST")
    private val dao = Proxy.newProxyInstance(TxnDao::class.java.classLoader, arrayOf(TxnDao::class.java)) { _, m, a ->
        when (m.name) {
            "all" -> flowOf(rows)
            "insert" -> { val id = rows.size + 1L; rows.add((a[0] as Txn).copy(id = id)); id }
            "byId" -> rows.firstOrNull { it.id == a[0] as Long }
            "setCategory" -> change({ it.id == a[0] as Long }) {
                it.copy(category = a[1] as String, subCategory = it.subCategory.takeIf { _ -> it.category == a[1] })
            }
            "setSubCategory" -> change({ it.id == a[0] as Long }) { it.copy(subCategory = a[1] as String?) }
            "allOnce" -> rows.reversed()
            "candidates" -> emptyList<Txn>()
            "byUtr", "bySmsId" -> null
            "setExcluded", "setNote" -> Unit
            else -> error(m.name)
        }
    } as TxnDao

    private val repo = TxnRepository(
        dao,
        object : RuleDao {
            override suspend fun all() = saved.map { CategoryRule(it.key, it.value) }
            override suspend fun upsert(r: CategoryRule) { saved[r.keyword] = r.category }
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

    @org.junit.Before fun reset() = Filing.set(Filing.State())

    private suspend fun cash(name: String) = repo.addCash(10_000, name)

    @Test fun categoryAndSubCoverPastAndFuture() = runBlocking {
        cash("Ravi Stores"); cash("Ravi Stores"); cash("Someone Else")
        repo.file(rows[0], "Food", null, Reach.ALL)
        repo.file(rows[0], rows[0].category, "Lunch", Reach.ALL)
        cash("Ravi Stores")
        assertEquals(listOf("Food", "Food", "Food"), listOf(rows[0], rows[1], rows[3]).map { it.category })
        assertEquals(listOf("Lunch", "Lunch", "Lunch"), listOf(rows[0], rows[1], rows[3]).map { it.subCategory })
        assertNull(rows[2].subCategory)
    }

    @Test fun changingCategoryDropsTheOldSub() = runBlocking {
        cash("Ravi Stores"); cash("Ravi Stores")
        repo.file(rows[0], "Food", null, Reach.ALL)
        repo.file(rows[0], rows[0].category, "Lunch", Reach.ALL)
        repo.file(rows[0], "Travel", null, Reach.ALL)
        cash("Ravi Stores")
        assertEquals(setOf("Travel"), rows.map { it.category }.toSet())
        assertEquals(setOf(null), rows.map { it.subCategory }.toSet())
    }

    @Test fun unnamedCashIsNotOnePayee() = runBlocking {
        cash(""); cash("")
        val before = rows[1].category
        repo.file(rows[0], "Food", null, Reach.ALL)
        repo.file(rows[0], rows[0].category, "Lunch", Reach.ALL)
        assertEquals(before, rows[1].category)
        assertNull(rows[1].subCategory)
    }

    private fun alert(text: String) = runBlocking {
        repo.ingest(TxnParser.parse(text, "VM-HDFCBK-S")!!, Source.IMPORT, System.currentTimeMillis() - rows.size * 3_600_000L)
    }

    @Test fun oneSpellingAsAnother() {
        assert(Payee.same("RAVI KUMAR", null, "Mr Ravi Kumar", null))
        assert(Payee.same("RAVI KUMAR", null, "Ravikumar", "ravikumar@okaxis"))
        assert(!Payee.same("Ravi Kumar", "ravi1@okaxis", "Ravikumar", "ravi2@ybl"))
        assert(!Payee.same("RAVI KUMAR", null, "RAVI SHARMA", null))
        assert(!Payee.same("Unknown", null, "Unknown", null))
    }

    @Test fun namesFromOtherWordingsAreRead() {
        fun name(s: String) = TxnParser.parse(s, "VM-HDFCBK-S")!!.merchant
        assertEquals("RAVI KUMAR", name("ICICI Bank Acct XX821 debited for Rs 500.00 on 24-Dec-26; RAVI KUMAR credited. UPI:412345678906."))
        assertEquals("RAVI KUMAR", name("Rs.500.00 credited to a/c XX4821 by a/c linked to mobile 9876543210-RAVI KUMAR (IMPS Ref 412345678904)"))
        assertEquals("RAVI KUMAR", name("Dear UPI user A/C X4821 debited by 500.0 on date 24Dec26 trf to Mr RAVI KUMAR Refno 412345678905. -SBI"))
        assertEquals("Ravikumar", name("Rs.500.00 debited from a/c XX4821 to VPA ravikumar@okaxis. UPI Ref 412345678902"))
    }

    @Test fun nextPaymentToAKnownPersonIsAlreadyFiled() = runBlocking {
        alert("Sent Rs.500.00 From HDFC Bank A/C *4821 To RAVI KUMAR On 24/12/26 Ref 412345678901")
        repo.file(rows[0], "Food", null, Reach.ALL)
        repo.file(rows[0], rows[0].category, "Lunch", Reach.ALL)
        alert("Rs.700.00 credited to a/c XX4821 from VPA ravikumar@okaxis (UPI Ref No 412345678903)")
        assertEquals("Food", rows[1].category)
        assertEquals("Lunch", rows[1].subCategory)
        assertEquals("Ravi bro", Payee.label(rows[1], mapOf("ravi kumar" to "Ravi bro")))
    }

    @Test fun alreadySavedNewOnesAreFilled() = runBlocking {
        cash("Ravi Kumar")
        rows.add(rows[0].copy(id = 2, merchant = "Mr RAVI KUMAR", category = "Other", subCategory = null))
        rows[0] = rows[0].copy(category = "Food", subCategory = "Lunch")
        assertEquals(1, repo.fillFromKnownPayees())
        assertEquals("Food", rows[1].category)
        assertEquals("Lunch", rows[1].subCategory)
    }
}

class TopPayeeTest {
    private fun t(name: String, paise: Long) = com.spendpulse.data.Txn(
        amountPaise = paise, isDebit = true, merchant = name, timestamp = 0, category = "Other",
        source = com.spendpulse.data.Source.SMS
    )

    @org.junit.Test fun spellingsAndUnknownsShareOneEntry() {
        val top = com.spendpulse.data.Payee.top(
            listOf(t("RAVI KUMAR", 100), t("Mr RAVI KUMAR", 200), t("Unknown", 10), t("Unknown", 20), t("DMart", 250)), emptyMap()
        )
        org.junit.Assert.assertEquals(listOf("RAVI KUMAR", "DMart", "Unknown"), top.map { it.first })
        org.junit.Assert.assertEquals(2, top[0].second.size)
    }

    @org.junit.Test fun usesTheNameTheUserGave() {
        val top = com.spendpulse.data.Payee.top(listOf(t("RAVI KUMAR", 100)), mapOf("ravi kumar" to "Appa"))
        org.junit.Assert.assertEquals("Appa", top[0].first)
    }
}
