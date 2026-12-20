package com.spendpulse.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** Which look the person asked for. System follows the phone's own light/dark setting. */
enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** The saved choice. Read once at start-up and again whenever it is changed in Settings. */
object ThemePref {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        mode = try {
            ThemeMode.valueOf(prefs(ctx).getString("theme_mode", null) ?: ThemeMode.SYSTEM.name)
        } catch (_: Throwable) { ThemeMode.SYSTEM }
    }

    fun set(ctx: Context, m: ThemeMode) {
        mode = m
        try { prefs(ctx).edit().putString("theme_mode", m.name).apply() } catch (_: Throwable) {}
    }
}

/** Ink-violet ground, marigold as the one bold surface. */
private val Dark = darkColorScheme(
    primary = Color(0xFFFFB323),              // marigold: hero block, active tab
    onPrimary = Color(0xFF1A1206),
    primaryContainer = Color(0xFF1F1830),
    onPrimaryContainer = Color(0xFFF2EDFA),
    secondary = Color(0xFF9B7BFF),            // iris: charts
    secondaryContainer = Color(0xFF1F1830),   // tonal buttons
    onSecondaryContainer = Color(0xFFF2EDFA),
    tertiary = Color(0xFF4FE0A8),             // mint: income, under budget
    background = Color(0xFF0C0912),
    onBackground = Color(0xFFF2EDFA),
    surface = Color(0xFF161122),
    onSurface = Color(0xFFF2EDFA),
    surfaceVariant = Color(0xFF1F1830),
    onSurfaceVariant = Color(0xFF9A90B0),
    surfaceContainer = Color(0xFF161122),
    surfaceContainerHigh = Color(0xFF1F1830),
    surfaceContainerHighest = Color(0xFF161122),
    outline = Color(0xFF2B2340),
    outlineVariant = Color(0xFF2B2340),
    error = Color(0xFFFF4D6D),
    errorContainer = Color(0xFF3A1020),
    onErrorContainer = Color(0xFFFFD9E0)
)

/**
 * The same palette on paper. Marigold is too pale to read as text on white, so the accent
 * deepens to burnt amber; the hero block and the tonal containers keep the warm tint.
 */
private val Light = lightColorScheme(
    primary = Color(0xFFB36B00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE8BD),
    onPrimaryContainer = Color(0xFF2B1A00),
    secondary = Color(0xFF6B4FD6),
    secondaryContainer = Color(0xFFE9E3FB),
    onSecondaryContainer = Color(0xFF241552),
    tertiary = Color(0xFF0E8F63),
    background = Color(0xFFFAF8FD),
    onBackground = Color(0xFF1B1626),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1626),
    surfaceVariant = Color(0xFFEFEAF7),
    onSurfaceVariant = Color(0xFF5E5675),
    surfaceContainer = Color(0xFFE9E3F3),
    surfaceContainerHigh = Color(0xFFEFEAF7),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFFD5CCE4),
    outlineVariant = Color(0xFFE2DBEE),
    error = Color(0xFFD62F4F),
    errorContainer = Color(0xFFFFE0E6),
    onErrorContainer = Color(0xFF5A0A1E)
)

val DonutColors = listOf(
    Color(0xFFFFB323), Color(0xFFFF4D6D), Color(0xFF9B7BFF),
    Color(0xFF4FE0A8), Color(0xFFFF7A45), Color(0xFF5AA9FF)
)

/** Brass, like the real thing. The contacts are a darker tone of the same metal. */
val ChipGold = Color(0xFFD9A94A)
val ChipGoldInk = Color(0xFF8A6520)

/**
 * Approximate brand colours so an account is recognised the way it is in a wallet.
 * Matched by eye from each bank's own palette; no logos or trademarked assets are used.
 */
private val bankColors = mapOf(
    "HDFC Bank" to 0xFF004C8F, "SBI" to 0xFF2A2075, "SBI Card" to 0xFF1B3A93,
    "ICICI Bank" to 0xFFAE275F, "Axis Bank" to 0xFF97144D, "Kotak" to 0xFFED232A,
    "PNB" to 0xFF8E1537, "Canara Bank" to 0xFF00529B, "Union Bank" to 0xFFC8102E,
    "IDFC First" to 0xFF9C1D27, "Yes Bank" to 0xFF00518F, "IndusInd" to 0xFF98252B,
    "Federal Bank" to 0xFF0033A0, "RBL Bank" to 0xFFCF2027, "AU Bank" to 0xFFE72E4B,
    "Bank of India" to 0xFF017DC7, "Central Bank" to 0xFF1A4FA0, "UCO Bank" to 0xFF0B4EA2,
    "IOB" to 0xFF1C4E9D, "Bank of Maharashtra" to 0xFF0C4DA2, "KVB" to 0xFF00539F,
    "TMB" to 0xFF0F5FA6, "CSB" to 0xFF004B8D, "DBS" to 0xFFE4002B, "HSBC" to 0xFFDB0011,
    "Standard Chartered" to 0xFF0473EA, "Citi" to 0xFF056DAE, "Amex" to 0xFF006FCF,
    "Indian Bank" to 0xFF1B3F94, "Bank of Baroda" to 0xFFF05A28, "IDBI Bank" to 0xFF0C7C4B,
    "Karnataka Bank" to 0xFFC8102E, "South Indian Bank" to 0xFF00573F,
    "Bandhan Bank" to 0xFFE2231A, "J&K Bank" to 0xFF9B1B30, "Punjab & Sind Bank" to 0xFF8E1537,
    "Pluxee" to 0xFF1BA94C, "Sodexo" to 0xFF1BA94C
)

/** A bank's colour, or a stable colour from the app palette for one we do not know. */
fun bankColor(bank: String): Color =
    bankColors[bank]?.let { Color(it) }
        ?: DonutColors[kotlin.math.abs(bank.hashCode()) % DonutColors.size]

/** Brand colours run navy to bright pink, so the text on top has to follow the background. */
fun onBankColor(background: Color): Color =
    if (background.luminance() > 0.45f) Color(0xFF1A1206) else Color(0xFFFFFFFF)

/**
 * Brand colours for merchants people pay often, so a row is recognised before it is read.
 * Colours only, matched by eye: no logos or trademarked marks are reproduced. Values are kept
 * bright enough to carry on the app's dark surfaces.
 */
private val merchantColors = mapOf(
    "swiggy" to 0xFFFC8019, "zomato" to 0xFFE23744, "netflix" to 0xFFE50914,
    "amazon" to 0xFFFF9900, "flipkart" to 0xFF2874F0, "myntra" to 0xFFFF3F6C,
    "ajio" to 0xFF6B8CA3, "uber" to 0xFFB0B4B8, "ola" to 0xFFA8C62C,
    "rapido" to 0xFFF5C518, "irctc" to 0xFF4C6FD6, "redbus" to 0xFFD84E55,
    "dmart" to 0xFF1FA85C, "blinkit" to 0xFFF8CB46, "zepto" to 0xFF7C4DFF,
    "bigbasket" to 0xFF84C225, "instamart" to 0xFFFC8019,
    "jio" to 0xFF3A6BFF, "airtel" to 0xFFE40000,
    "paytm" to 0xFF00BAF2, "phonepe" to 0xFF8B5CF6, "cred" to 0xFFB0B4B8,
    "spotify" to 0xFF1DB954, "bescom" to 0xFF2FA8A0,
    "pluxee" to 0xFF1BA94C, "sodexo" to 0xFF1BA94C
)

/** A merchant's colour: its brand hue where we know it, otherwise one fixed by its name. */
fun merchantColor(merchant: String): Color {
    val key = merchant.lowercase()
    merchantColors.entries.firstOrNull { key.contains(it.key) }?.let { return Color(it.value) }
    return DonutColors[kotlin.math.abs(key.hashCode()) % DonutColors.size]
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SpendTheme(mode: ThemeMode = ThemePref.mode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val scheme = if (dark) Dark else Light

    // The window behind the app and the system bars follow the choice, or a light app would
    // sit under a dark status bar (and the other way round) when it differs from the phone's.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val ground = scheme.background.toArgb()
            window.setBackgroundDrawable(ColorDrawable(ground))
            window.statusBarColor = ground
            window.navigationBarColor = ground
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(28.dp)
        ),
        content = content
    )
}

/** Animates 0f -> target once on appearance. Drives bars, arcs, progress and count-ups. */
@Composable
fun grow(target: Float, duration: Int = 800, delay: Int = 0): Float {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val v by animateFloatAsState(
        targetValue = if (go) target else 0f,
        animationSpec = tween(duration, delay),
        label = "grow"
    )
    return v
}
