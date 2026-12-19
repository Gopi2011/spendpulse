package com.spendpulse

import com.spendpulse.parser.Categorizer
import org.junit.Assert.assertEquals
import org.junit.Test

class CategorizerTest {
    @Test fun keywordMap() = assertEquals("Food", Categorizer.categorize("SWIGGY"))
    @Test fun userRuleWins() = assertEquals("Groceries", Categorizer.categorize("Ramesh Kirana", mapOf("ramesh" to "Groceries")))
    @Test fun unknownIsOther() = assertEquals("Other", Categorizer.categorize("Some Shop"))
}
