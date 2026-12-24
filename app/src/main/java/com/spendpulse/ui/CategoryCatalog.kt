package com.spendpulse.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

data class SubCategory(val name: String, val icon: ImageVector)

data class CategoryInfo(
    val name: String,
    val hint: String,
    val color: Long,
    val icon: ImageVector,
    val subs: List<SubCategory>
)

private infix fun String.shows(icon: ImageVector) = SubCategory(this, icon)

private fun cat(name: String, hint: String, color: Long, icon: ImageVector, vararg subs: SubCategory, others: Boolean = true) =
    CategoryInfo(name, hint, color, icon, subs.toList() + if (others) listOf("Others" shows Icons.Filled.MoreHoriz) else emptyList())

/** Subscriptions worth showing by their own mark. Fetched like merchant icons, and only when those are on. */
val brandDomains = mapOf(
    "Netflix" to "netflix.com", "Google One" to "one.google.com", "Amazon" to "amazon.in",
    "YouTube" to "youtube.com", "Spotify" to "spotify.com", "JioHotstar" to "hotstar.com",
    "Prime Video" to "primevideo.com", "Apple" to "apple.com", "SonyLIV" to "sonyliv.com",
    "Zee5" to "zee5.com", "Microsoft" to "microsoft.com", "ChatGPT" to "chatgpt.com",
    "Claude" to "claude.ai", "Canva" to "canva.com", "Adobe" to "adobe.com",
    "LinkedIn" to "linkedin.com", "Swiggy One" to "swiggy.com", "Zomato Gold" to "zomato.com",
    "Audible" to "audible.in", "Crunchyroll" to "crunchyroll.com", "PlayStation" to "playstation.com",
    "Notion" to "notion.so", "Dropbox" to "dropbox.com", "X Premium" to "x.com"
)

/** The built-in categories, keyed by the name a payment is stored under. */
val categoryCatalog: Map<String, CategoryInfo> by lazy {
    with(Icons.Filled) {
        listOf(
            cat("Food", "Eating out, Swiggy, Zomato etc.", 0xFFE53935, Restaurant,
                "Eating out" shows Restaurant, "Take away" shows TakeoutDining, "Tea & Coffee" shows Coffee,
                "Fast food" shows Fastfood, "Snacks" shows Cookie, "Breakfast" shows BreakfastDining,
                "Lunch" shows LunchDining, "Dinner" shows DinnerDining, "Groceries" shows ShoppingCart,
                "Fruits & Veg" shows Grass, "Meat & Eggs" shows Egg, "Bakery" shows BakeryDining,
                "Sweets" shows Icecream, "Drinks" shows LocalBar),
            cat("Groceries", "Daily needs and kitchen stock", 0xFF43A047, ShoppingBasket,
                "Groceries" shows ShoppingCart, "Fruits & Veg" shows Grass, "Meat & Eggs" shows Egg,
                "Dairy" shows LocalDrink, "Household" shows CleaningServices),
            cat("Transport", "Uber, Ola and other modes of transport", 0xFF1E88E5, DirectionsCar,
                "Uber" shows Hail, "Rapido" shows TwoWheeler, "Auto" shows ElectricRickshaw, "Cab" shows LocalTaxi,
                "Train" shows Train, "Metro" shows Subway, "Bus" shows DirectionsBus, "Fuel" shows LocalGasStation,
                "EV charging" shows EvStation, "Parking" shows LocalParking, "FASTag & Toll" shows Toll,
                "Service" shows CarRepair),
            cat("Shopping", "Clothes, gadgets, online orders", 0xFF8E24AA, ShoppingBag,
                "Clothes" shows Checkroom, "Electronics" shows Devices, "Mobile" shows Smartphone,
                "Accessories" shows Watch, "Jewellery" shows Diamond, "Online" shows ShoppingCart,
                "Books" shows MenuBook, "Kitchen" shows Kitchen),
            cat("Bills", "Electricity, internet, recharges", 0xFF00ACC1, Bolt,
                "Electricity" shows Bolt, "Internet" shows Wifi, "Mobile" shows Smartphone, "Water" shows WaterDrop,
                "Gas" shows PropaneTank, "DTH / Cable" shows Tv, "Waste" shows Delete),
            cat("Home & Rent", "Rent, repairs and running the house", 0xFF795548, Home,
                "Rent" shows Key, "Society" shows Apartment, "House help" shows CleaningServices,
                "Repairs" shows Handyman, "Furniture" shows Chair, "Appliances" shows Microwave,
                "Laundry" shows LocalLaundryService, "Garden" shows LocalFlorist),
            cat("Health", "Doctors, medicines and tests", 0xFF2E7D32, Favorite,
                "Medicines" shows Medication, "Doctor" shows MedicalServices, "Hospital" shows LocalHospital,
                "Lab tests" shows Biotech, "Dental" shows Masks, "Eye care" shows Visibility,
                "Vaccines" shows Vaccines, "Therapy" shows Psychology),
            cat("Entertainment", "Movies, games and nights out", 0xFFF4511E, Movie,
                "Movies" shows Movie, "Games" shows SportsEsports, "Concerts" shows MusicNote,
                "Events" shows ConfirmationNumber, "Party" shows Celebration, "Theme park" shows Attractions,
                "Hobbies" shows Palette),
            cat("Personal Care", "Salon, spa and self care", 0xFFD81B60, Spa,
                "Salon" shows ContentCut, "Spa" shows Spa, "Cosmetics" shows Brush, "Skin care" shows Face,
                "Toiletries" shows Soap),
            cat("Sports & Fitness", "Gym, classes and gear", 0xFF7CB342, FitnessCenter,
                "Gym" shows FitnessCenter, "Yoga" shows SelfImprovement, "Cricket" shows SportsCricket,
                "Badminton" shows SportsTennis, "Swimming" shows Pool, "Cycling" shows DirectionsBike,
                "Supplements" shows Blender),
            cat("Children", "Everything for the little ones", 0xFFF9A825, ChildCare,
                "Nutrition" shows Restaurant, "Necessities" shows ShoppingCart, "Toys" shows Toys,
                "Medical" shows MedicalServices, "Care" shows VolunteerActivism, "Tuition fee" shows MenuBook,
                "Clothes" shows Checkroom, "Activities" shows SportsSoccer),
            cat("Pet Care", "Looking after your furry friends", 0xFF8D6E63, Pets,
                "Food" shows SetMeal, "Toys" shows SportsBaseball, "Grooming" shows ContentCut, "Vet" shows Vaccines),
            cat("Education", "Fees, courses and books", 0xFF5E35B1, School,
                "School" shows School, "College" shows AccountBalance, "Courses" shows Laptop,
                "Tuition" shows MenuBook, "Books" shows Book, "Stationery" shows Edit, "Exams" shows Assignment),
            cat("Travel", "Trips, stays and tickets", 0xFF039BE5, Flight,
                "Flights" shows Flight, "Hotel" shows Hotel, "Train" shows Train, "Bus" shows DirectionsBus,
                "Rental" shows CarRental, "Tours" shows Tour, "Visa" shows Badge),
            cat("Business", "Costs of running your work", 0xFF546E7A, Work,
                "Salary" shows CurrencyRupee, "Inventory" shows Inventory2, "Rent" shows Store,
                "Logistics" shows LocalShipping, "Software" shows Laptop, "Marketing" shows Campaign,
                "Office" shows Print),
            cat("Gifts & Donations", "For friends, family and good causes", 0xFFC2185B, CardGiftcard,
                "Gifts" shows CardGiftcard, "Charity" shows VolunteerActivism, "Festival" shows Celebration,
                "Wedding" shows Favorite, "Religious" shows TempleHindu, "Flowers" shows LocalFlorist),
            cat("Subscriptions", "Netflix, Spotify and other renewals", 0xFF651FFF, Autorenew,
                *brandDomains.keys.map { it shows Subscriptions }.toTypedArray(),
                "Video" shows LiveTv, "Music" shows Headphones, "Apps" shows Apps, "Cloud" shows Cloud,
                "News" shows Newspaper, "Membership" shows CardMembership),
            cat("EMI / Loans", "Loan instalments and repayments", 0xFFF9A825, AccountBalance,
                "Home" shows Home, "Car" shows DirectionsCar, "Bike" shows TwoWheeler, "Personal" shows Person,
                "Gold" shows Diamond, "Education" shows School, "Card EMI" shows CreditCard),
            cat("Insurance & Tax", "Premiums and tax payments", 0xFF3949AB, Shield,
                "Health" shows HealthAndSafety, "Life" shows Shield, "Vehicle" shows DirectionsCar,
                "Home" shows Home, "Income tax" shows ReceiptLong, "Property tax" shows Apartment),
            cat("Investments", "Money put away to grow", 0xFF00897B, TrendingUp,
                "Mutual funds" shows PieChart, "Stocks" shows CandlestickChart, "Gold" shows Diamond,
                "FD / RD" shows Savings, "PPF / NPS" shows Elderly, "Property" shows Apartment),
            cat("Transfers", "Money sent to people or withdrawn", 0xFF3F51B5, SwapHoriz,
                "Family" shows FamilyRestroom, "Friends" shows Group, "Own account" shows SwapHoriz,
                "ATM cash" shows Atm, "Wallet" shows AccountBalanceWallet),
            cat("Income", "Salary and other money you receive", 0xFF009688, Payments,
                "Salary" shows CurrencyRupee, "Bonus" shows EmojiEvents, "Interest" shows Savings,
                "Refund" shows Replay, "Cashback" shows Redeem),
            cat("Other", "Anything that fits nowhere else", 0xFF757575, Category,
                "Bank fees" shows AccountBalance, "Fines" shows Gavel, "Lost" shows Help,
                "Misc" shows Category, others = false)
        ).associateBy { it.name }
    }
}

/** Icons and colours offered when the user makes or edits a category. */
val pickableIcons: Map<String, ImageVector> by lazy {
    categoryCatalog.values.associate { it.name to it.icon }
}
val pickableColors = listOf(
    0xFF00695C, 0xFFE53935, 0xFFD81B60, 0xFF8E24AA, 0xFF5E35B1, 0xFF1E88E5,
    0xFF00ACC1, 0xFF43A047, 0xFFF9A825, 0xFFF4511E, 0xFF795548, 0xFF546E7A
)
