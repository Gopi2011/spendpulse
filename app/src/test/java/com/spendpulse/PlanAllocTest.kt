package com.spendpulse

import com.spendpulse.data.PlanAlloc
import com.spendpulse.data.PlanItem
import com.spendpulse.data.Source
import com.spendpulse.data.Txn
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanAllocTest {
    private fun t(paise: Long, category: String, sub: String? = null) =
        Txn(amountPaise = paise, isDebit = true, merchant = "x", timestamp = 0, category = category, source = Source.SMS, subCategory = sub)

    private val items = listOf(
        PlanItem("Food \u00b7 Lunch", 300, "Food", "Lunch"),
        PlanItem("Food", 200, "Food"),
        PlanItem("Send home", 500)
    )

    @Test fun subCategoryFirstThenCategory() {
        val paid = PlanAlloc.paid(items, listOf(t(100, "Food", "Lunch"), t(40, "Food", "Dinner"), t(9, "Travel"))) { null }
        assertEquals(mapOf("Food \u00b7 Lunch" to 100L, "Food" to 40L), paid)
    }

    @Test fun handLinkWins() {
        val paid = PlanAlloc.paid(items, listOf(t(100, "Food", "Lunch"))) { "Send home" }
        assertEquals(mapOf("Send home" to 100L), paid)
    }

    @Test fun duesAlreadyHeldByThePlan() {
        val plan = listOf(PlanItem("EMI / Loans", 1000, "EMI / Loans"), PlanItem("Food", 200, "Food"))
        assertEquals(600L, PlanAlloc.heldForDues(plan, mapOf("EMI / Loans" to 400L)))
        assertEquals(0L, PlanAlloc.heldForDues(plan, mapOf("EMI / Loans" to 1500L)))
    }

    @Test fun overspendingIsCountedPerCategory() {
        assertEquals(0L, PlanAlloc.overspent(items, mapOf("Food \u00b7 Lunch" to 450L)))
        assertEquals(50L, PlanAlloc.overspent(items, mapOf("Food \u00b7 Lunch" to 450L, "Food" to 100L, "Send home" to 900L)))
    }
}
