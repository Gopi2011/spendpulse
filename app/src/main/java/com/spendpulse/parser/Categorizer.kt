package com.spendpulse.parser

object Categorizer {
    val categories = listOf("Food", "Commute", "Groceries", "Bills", "Shopping", "Other")

    private val keywords = mapOf(
        "Food" to listOf("swiggy", "zomato", "cafe", "restaurant", "dominos", "mcdonald", "kfc"),
        "Commute" to listOf("uber", "ola", "rapido", "irctc", "redbus", "metro", "fuel", "petrol"),
        "Groceries" to listOf("dmart", "blinkit", "zepto", "bigbasket", "kirana", "instamart"),
        "Bills" to listOf("bescom", "apspdcl", "jio", "airtel", "vi ", "electricity", "broadband", "recharge"),
        "Shopping" to listOf("amazon", "flipkart", "myntra", "ajio")
    )

    /** User-learned rules (merchant -> category) take priority; load from DB in a later phase. */
    fun categorize(merchant: String, userRules: Map<String, String> = emptyMap()): String {
        val m = merchant.lowercase()
        userRules.entries.firstOrNull { m.contains(it.key.lowercase()) }?.let { return it.value }
        return keywords.entries.firstOrNull { (_, words) -> words.any { m.contains(it) } }?.key ?: "Other"
    }
}
