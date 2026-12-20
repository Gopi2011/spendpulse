package com.spendpulse

import com.spendpulse.parser.Categorizer
import org.junit.Assert.assertEquals
import org.junit.Test

class CategorizerTest {
    @Test fun keywordMap() = assertEquals("Food", Categorizer.categorize("SWIGGY"))
    @Test fun userRuleWins() = assertEquals("Groceries", Categorizer.categorize("Ramesh Kirana", mapOf("ramesh" to "Groceries")))
    @Test fun unknownIsOther() = assertEquals("Other", Categorizer.categorize("Some Shop"))

    /** The old map had 31 words, so most real payments fell through to Other. */
    @Test fun commonIndianMerchants() {
        val expected = mapOf(
            "Zomato" to "Food", "Starbucks" to "Food", "McDonalds" to "Food",
            "DMART BENGALURU" to "Groceries", "BLINKIT" to "Groceries", "Zepto" to "Groceries",
            "Rapido" to "Commute", "Indian Oil" to "Commute", "Namma Metro" to "Commute",
            "IRCTC" to "Travel", "MakeMyTrip" to "Travel", "Indigo" to "Travel",
            "Jio Recharge" to "Bills", "CRED" to "Bills", "BESCOM electricity" to "Bills",
            "Flipkart" to "Shopping", "Myntra" to "Shopping",
            "NETFLIX" to "Entertainment", "BookMyShow" to "Entertainment",
            "Apollo Pharmacy" to "Health", "PharmEasy" to "Health"
        )
        for ((m, c) in expected) assertEquals(m, c, Categorizer.categorize(m))
    }

    /** "amazon prime" is the longer phrase, so it wins over "amazon". */
    @Test fun longerPhraseWins() = assertEquals("Entertainment", Categorizer.categorize("Amazon Prime"))

    /** Substring matching read "Steamed" as Steam and "Cola" as Ola. Word starts only. */
    @Test fun noFalseFriends() {
        assertEquals("Other", Categorizer.categorize("Steamed Momos"))
        assertEquals("Other", Categorizer.categorize("Cola Corner"))
        assertEquals("Other", Categorizer.categorize("Taxila Books"))
    }
}
