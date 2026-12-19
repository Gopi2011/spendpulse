package com.spendpulse.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Merchant icons are fetched from an icon service at display time, never bundled with the app:
 * the picture stays the merchant's own. Only a domain is ever sent, and only for merchants in
 * this list, so payments to people and to local shops never touch the network.
 */
private val merchantDomains = mapOf(
    "swiggy" to "swiggy.com", "instamart" to "swiggy.com", "zomato" to "zomato.com",
    "netflix" to "netflix.com", "hotstar" to "hotstar.com", "prime" to "primevideo.com",
    "spotify" to "spotify.com", "youtube" to "youtube.com",
    "amazon" to "amazon.in", "flipkart" to "flipkart.com", "myntra" to "myntra.com",
    "ajio" to "ajio.com", "nykaa" to "nykaa.com", "lenskart" to "lenskart.com",
    "meesho" to "meesho.com", "snapdeal" to "snapdeal.com",
    "uber" to "uber.com", "ola" to "olacabs.com", "rapido" to "rapido.bike",
    "irctc" to "irctc.co.in", "redbus" to "redbus.in", "indigo" to "goindigo.in",
    "makemytrip" to "makemytrip.com", "bookmyshow" to "bookmyshow.com",
    "dmart" to "dmart.in", "blinkit" to "blinkit.com", "zepto" to "zeptonow.com",
    "bigbasket" to "bigbasket.com", "licious" to "licious.in",
    "jio" to "jio.com", "airtel" to "airtel.in", "vodafone" to "myvi.in",
    "paytm" to "paytm.com", "phonepe" to "phonepe.com", "cred" to "cred.club",
    "zerodha" to "zerodha.com", "groww" to "groww.in",
    "pharmeasy" to "pharmeasy.in", "apollo" to "apollopharmacy.in",
    "dominos" to "dominos.co.in", "mcdonald" to "mcdonaldsindia.com", "kfc" to "kfc.co.in",
    "starbucks" to "starbucks.in", "bescom" to "bescom.karnataka.gov.in"
)

/** The icon for a merchant we recognise, or null, which leaves the coloured initial in place. */
fun merchantIconUrl(merchant: String): String? {
    if (!MerchantIcons.enabled) return null
    val key = merchant.lowercase()
    val domain = merchantDomains.entries.firstOrNull { key.contains(it.key) }?.value ?: return null
    return "https://icons.duckduckgo.com/ip3/$domain.ico"
}

/**
 * The switch for the above. On by default. Turning it off keeps the app entirely offline,
 * which is what it is the rest of the time.
 */
object MerchantIcons {
    var enabled by mutableStateOf(true)
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        enabled = try { prefs(ctx).getBoolean("merchant_icons", true) } catch (_: Throwable) { true }
    }

    fun set(ctx: Context, on: Boolean) {
        enabled = on
        try { prefs(ctx).edit().putBoolean("merchant_icons", on).apply() } catch (_: Throwable) {}
    }
}
