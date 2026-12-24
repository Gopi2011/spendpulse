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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** Which look the person asked for. System follows the phone's own light/dark setting. */
/**
 * Which look the person asked for. System follows the phone's own light/dark setting. The first
 * three are always shown; the colour themes after them sit behind "Show more".
 */
enum class ThemeMode(
    val label: String, val dark: Boolean = false, val ground: Long? = null, val soft: Long? = null,
    val ink: Long? = null, val hero: Long? = null, val accent: Long? = null
) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark", true),
    OCEAN("Ocean", false, 0xFFF3F8FF, 0xFFE3EEFC, 0xFF102A43, 0xFFC5E0FF, 0xFF2F6BD0),
    MINT("Mint", false, 0xFFF2FBF7, 0xFFE0F4EA, 0xFF0F2E22, 0xFFB5EBD3, 0xFF1F7A52),
    PEACH("Peach", false, 0xFFFFF8F3, 0xFFFDEADD, 0xFF3B2016, 0xFFFFD0B0, 0xFFB4501C),
    LILAC("Lilac", false, 0xFFF9F7FF, 0xFFEDE8FF, 0xFF251C45, 0xFFE2D8FF, 0xFF6B4FD8),
    ROSE("Rose", false, 0xFFFFF6F8, 0xFFFFE6EC, 0xFF401824, 0xFFFFCEDA, 0xFFB83258),
    LEMON("Lemon", false, 0xFFFFFDF2, 0xFFFFF5CC, 0xFF332B08, 0xFFFFE6A8, 0xFF7A5A00),
    SKY("Sky", false, 0xFFF1FCFD, 0xFFDDF4F7, 0xFF07313A, 0xFFB8ECF4, 0xFF076B7A),
    SAND("Sand", false, 0xFFFAF6EF, 0xFFEFE6D6, 0xFF33291A, 0xFFE8D6B3, 0xFF7A5A1C),
    SLATE("Slate", false, 0xFFF5F6F8, 0xFFE7EAEF, 0xFF1C2430, 0xFFCFD6E2, 0xFF46566E),
    MIDNIGHT("Midnight", true, 0xFF000000, 0xFF121417, 0xFFF2F2F2, 0xFF182F4D, 0xFF6FA8F0),
    FOREST("Forest", true, 0xFF0B1A12, 0xFF14291D, 0xFFE6F5EC, 0xFF1F4A32, 0xFF7DD3A0),
    GRAPE("Grape", true, 0xFF150E22, 0xFF241938, 0xFFF1EAFF, 0xFF3D2A66, 0xFFB69BFF),
    COFFEE("Coffee", true, 0xFF1A120D, 0xFF2B1F17, 0xFFF6EBDD, 0xFF4A3426, 0xFFE0A870),
    SUNSET("Sunset", true, 0xFF1F0F14, 0xFF331A22, 0xFFFFECEF, 0xFF5C2633, 0xFFFF8A65);
}

/** The saved choice. Read once at start-up and again whenever it is changed in Settings. */
object ThemePref {
    var mode by mutableStateOf(ThemeMode.LIGHT)
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        mode = try {
            ThemeMode.valueOf(prefs(ctx).getString("theme_mode", null) ?: ThemeMode.LIGHT.name)
        } catch (_: Throwable) { ThemeMode.LIGHT }
    }

    fun set(ctx: Context, m: ThemeMode) {
        mode = m
        try { prefs(ctx).edit().putString("theme_mode", m.name).apply() } catch (_: Throwable) {}
    }
}

/** White paper, near-black ink, pastel cards. */
private val Dark = darkColorScheme(
    primary = Color(0xFFC3E59C),
    onPrimary = Color(0xFF10200F),
    primaryContainer = Color(0xFF24401F),
    onPrimaryContainer = Color(0xFFDDF5C4),
    secondary = Color(0xFF6FA8F0),
    secondaryContainer = Color(0xFF222B27),
    onSecondaryContainer = Color(0xFFEDF3F0),
    tertiary = Color(0xFF7DD3A0),
    background = Color(0xFF0E1311),
    onBackground = Color(0xFFEDF3F0),
    surface = Color(0xFF141A17),
    onSurface = Color(0xFFEDF3F0),
    surfaceVariant = Color(0xFF1E2622),
    onSurfaceVariant = Color(0xFF9CABA4),
    surfaceContainer = Color(0xFF171E1B),
    surfaceContainerHigh = Color(0xFF1A221E),
    surfaceContainerHighest = Color(0xFF1A221E),
    outline = Color(0xFF2C3631),
    outlineVariant = Color(0xFF2C3631),
    error = Color(0xFFFF9A90),
    errorContainer = Color(0xFF3A1A17),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val Light = lightColorScheme(
    primary = Color(0xFF14201C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDF2C6),
    onPrimaryContainer = Color(0xFF14201C),
    secondary = Color(0xFF2F6BD0),
    secondaryContainer = Color(0xFFECF0ED),
    onSecondaryContainer = Color(0xFF14201C),
    tertiary = Color(0xFF1F7A52),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF14201C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14201C),
    surfaceVariant = Color(0xFFF1F4F2),
    onSurfaceVariant = Color(0xFF63706A),
    surfaceContainer = Color(0xFFF4F6F5),
    surfaceContainerHigh = Color(0xFFF7F9F8),
    surfaceContainerHighest = Color(0xFFF4F6F5),
    outline = Color(0xFFE3E8E5),
    outlineVariant = Color(0xFFE9EDEB),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFFE0DB),
    onErrorContainer = Color(0xFF410002)
)

val DonutColors = listOf(
    Color(0xFF2F6BD0), Color(0xFFF2785C), Color(0xFF3E9B72),
    Color(0xFFF2B134), Color(0xFF8B6FD6), Color(0xFF6FA8F0)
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

private val Type = Typography().let {
    it.copy(
        headlineLarge = it.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.Medium),
        titleSmall = it.titleSmall.copy(fontWeight = FontWeight.Medium)
    )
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
        else -> mode.dark
    }
    val base = if (dark) Dark else Light
    val scheme = if (mode.ground == null) base else {
        val ground = Color(mode.ground)
        val soft = Color(mode.soft!!)
        val ink = Color(mode.ink!!)
        val hero = Color(mode.hero!!)
        base.copy(
            primary = Color(mode.accent!!), onPrimary = if (dark) ground else Color.White,
            primaryContainer = hero, onPrimaryContainer = ink,
            background = ground, onBackground = ink, surface = ground, onSurface = ink,
            surfaceVariant = soft, onSurfaceVariant = ink.copy(alpha = .75f),
            secondaryContainer = soft, onSecondaryContainer = ink,
            surfaceContainer = soft, surfaceContainerHigh = soft, surfaceContainerHighest = soft,
            outline = ink.copy(alpha = .14f), outlineVariant = ink.copy(alpha = .10f)
        )
    }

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
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(32.dp)
        ),
        typography = Type,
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
