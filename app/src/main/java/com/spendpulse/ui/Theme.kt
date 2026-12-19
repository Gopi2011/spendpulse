package com.spendpulse.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** SpendPulse is dark-first by design: ink-violet ground, marigold as the one bold surface. */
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

val DonutColors = listOf(
    Color(0xFFFFB323), Color(0xFFFF4D6D), Color(0xFF9B7BFF),
    Color(0xFF4FE0A8), Color(0xFFFF7A45), Color(0xFF5AA9FF)
)

@Composable
fun SpendTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Dark,
    shapes = Shapes(
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(28.dp)
    ),
    content = content
)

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
