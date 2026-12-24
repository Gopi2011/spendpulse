package com.spendpulse.parser

object Categorizer {
    val categories = listOf(
        "Food", "Groceries", "Travel", "Bills", "Shopping",
        "Entertainment", "Health", "Other"
    )

    /*
     * Who is what, for Indian payments. Matched at the start of a word, not anywhere inside
     * one: plain substring matching would read "premium" as an EMI and "Steam" as tea.
     * Longest phrase wins, so "amazon prime" is Entertainment before "amazon" is Shopping.
     */
    private val keywords: List<Pair<String, String>> = listOf(
        "Food" to listOf(
            "swiggy", "zomato", "eatsure", "faasos", "behrouz", "box8", "dominos", "domino's",
            "pizza hut", "pizzahut", "mcdonald", "kfc", "burger king", "subway", "starbucks",
            "chaayos", "chai point", "cafe coffee day", "ccd", "haldiram", "barbeque nation",
            "wow momo", "cafe", "restaurant", "bakery", "biryani", "dhaba", "juice", "chai",
            "coffee", "sweets", "canteen", "food", "eatery", "kitchen", "tiffin", "bistro"
        ),
        "Groceries" to listOf(
            "dmart", "d mart", "avenue supermarts", "blinkit", "grofers", "zepto", "bigbasket",
            "bb now", "instamart", "jiomart", "more retail", "more supermarket", "reliance fresh",
            "reliance smart", "spencer", "natures basket", "nature's basket", "ratnadeep",
            "kirana", "supermarket", "grocery", "groceries", "provision", "vegetable", "fruits",
            "dairy", "milk", "country delight", "milkbasket", "nandini", "aavin", "amul"
        ),
        "Travel" to listOf(
            "uber", "ola", "olacabs", "rapido", "namma yatri", "bluesmart", "metro", "bmtc",
            "best bus", "fastag", "toll", "parking", "petrol", "diesel", "fuel", "indian oil",
            "iocl", "hpcl", "bharat petroleum", "bpcl", "shell", "nayara", "cab", "taxi",
            "auto", "autorickshaw", "auto rickshaw", "rickshaw", "share auto", "bus",
            "irctc", "makemytrip", "goibibo", "cleartrip", "yatra", "ixigo", "easemytrip",
            "redbus", "abhibus", "ksrtc", "msrtc", "tsrtc", "apsrtc", "indigo", "air india",
            "vistara", "akasa", "spicejet", "airbnb", "oyo", "treebo", "fabhotels",
            "booking.com", "agoda", "thomas cook", "airport", "railway"
        ),
        "Bills" to listOf(
            "bank charge",
            "bescom", "tneb", "tangedco", "msedcl", "mahadiscom", "bses", "tata power",
            "adani electricity", "apspdcl", "tsspdcl", "cesc", "electricity", "water board",
            "bwssb", "indane", "hp gas", "bharat gas", "mahanagar gas", "lpg", "jio", "airtel",
            "vodafone", "bsnl", "act fibernet", "hathway", "broadband", "recharge", "postpaid",
            "prepaid", "dth", "tata play", "tatasky", "dish tv", "sun direct", "lic",
            "insurance", "premium", "emi", "loan", "cred", "credit card bill", "rent",
            "maintenance", "society"
        ),
        "Shopping" to listOf(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "snapdeal",
            "croma", "reliance digital", "vijay sales", "decathlon", "ikea", "pepperfry",
            "urban ladder", "lenskart", "firstcry", "westside", "pantaloons", "max fashion",
            "lifestyle", "shoppers stop", "trends", "uniqlo", "zara", "h&m", "apple store",
            "samsung", "mall", "fashion", "electronics", "footwear"
        ),
        "Entertainment" to listOf(
            "netflix", "amazon prime", "prime video", "hotstar", "disney", "jiocinema",
            "sonyliv", "zee5", "spotify", "gaana", "wynk", "youtube", "apple music",
            "bookmyshow", "pvr", "inox", "cinepolis", "steam", "playstation", "xbox",
            "google play", "dream11", "my11circle", "movie", "cinema"
        ),
        "Health" to listOf(
            "apollo", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "practo",
            "hospital", "clinic", "pharmacy", "medical", "medicals", "chemist", "diagnostic",
            "pathlab", "lal path", "thyrocare", "cult.fit", "cultfit", "healthifyme", "dental",
            "doctor", "nursing home"
        )
    ).flatMap { (cat, words) -> words.map { it to cat } }
        .sortedByDescending { it.first.length }

    private val compiled: List<Pair<Regex, String>> by lazy {
        keywords.map { (raw, cat) ->
            val kw = raw.lowercase().replace('_', ' ').replace('.', ' ')
            // Up to five letters must end the word, allowing a plural ("ola" but not "cola",
            // "steam" but not "steamed"). A long brand may run on ("mcdonald" in "McDonalds").
            val tail = if (kw.length <= 5) "(?:'?s)?\\b" else ""
            Regex("(?:^|[^a-z0-9])" + Regex.escape(kw) + tail, RegexOption.IGNORE_CASE) to cat
        }
    }

    /** The category a keyword alone would give, or "Other". */
    fun keywordCategory(merchant: String): String {
        val m = merchant.lowercase().replace('_', ' ').replace('.', ' ')
        return compiled.firstOrNull { it.first.containsMatchIn(m) }?.second ?: "Other"
    }

    /**
     * What a note tends to mean. The category need not exist yet: accepting the hint
     * creates it, which is how "trip amount" to a friend becomes a Travel category.
     */
    private val noteHints = listOf(
        Regex("\\b(trip|travel|flight|train|hotel|holiday|cab fare)\\b") to "Travel",
        Regex("\\b(rent|deposit|maintenance)\\b") to "Home & Rent",
        Regex("\\b(gift|birthday|wedding|anniversary)\\b") to "Gifts & Donations",
        Regex("\\b(loan|lent|borrow|repay|settle|owed)\\b") to "Lending",
        Regex("\\b(medical|doctor|medicine|pharmacy|hospital|clinic)\\b") to "Health",
        Regex("\\b(school|fees|tuition|course|books)\\b") to "Education",
        Regex("\\b(petrol|diesel|fuel|parking|toll)\\b") to "Travel",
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
        // Whole words only: a rule for "om" must not catch "Zomato". The longest rule wins.
        userRules.entries.sortedByDescending { it.key.length }.firstOrNull {
            Regex("(?<![a-z0-9])" + Regex.escape(it.key.lowercase()) + "(?![a-z0-9])").containsMatchIn(m)
        }?.let { return it.value }
        return keywordCategory(merchant)
    }
}
