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

    /**
     * What a note tends to mean. The category need not exist yet: accepting the hint
     * creates it, which is how "trip amount" to a friend becomes a Travel category.
     */
    private val noteHints = listOf(
        Regex("\\b(trip|travel|flight|train|hotel|holiday|cab fare)\\b") to "Travel",
        Regex("\\b(rent|deposit|maintenance)\\b") to "Rent",
        Regex("\\b(gift|birthday|wedding|anniversary)\\b") to "Gifts",
        Regex("\\b(loan|lent|borrow|repay|settle|owed)\\b") to "Lending",
        Regex("\\b(medical|doctor|medicine|pharmacy|hospital|clinic)\\b") to "Health",
        Regex("\\b(school|fees|tuition|course|books)\\b") to "Education",
        Regex("\\b(petrol|diesel|fuel|parking|toll)\\b") to "Commute",
        Regex("\\b(party|dinner|lunch|treat|snacks)\\b") to "Food",
        Regex("\\b(repair|service|plumber|electrician)\\b") to "Repairs"
    )

    /** The category a note points at, or null when it says nothing useful. */
    fun fromNote(note: String): String? {
        val n = note.lowercase()
        return noteHints.firstOrNull { it.first.containsMatchIn(n) }?.second
    }

    /** User-learned rules (merchant -> category) take priority; load from DB in a later phase. */
    fun categorize(merchant: String, userRules: Map<String, String> = emptyMap()): String {
        val m = merchant.lowercase()
        userRules.entries.firstOrNull { m.contains(it.key.lowercase()) }?.let { return it.value }
        return keywords.entries.firstOrNull { (_, words) -> words.any { m.contains(it) } }?.key ?: "Other"
    }
}
