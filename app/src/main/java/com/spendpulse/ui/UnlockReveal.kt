package com.spendpulse.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Sign-in, PIN or fingerprint to Home: the theme colour spreads over the old screen, a wallet
 * pops up, and the whole thing fades to show Home. [onCovered] swaps the screen underneath.
 */
@Composable
fun UnlockReveal(onCovered: () -> Unit, onFinished: () -> Unit) {
    val spread = remember { Animatable(0f) }
    val pop = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    val covered by rememberUpdatedState(onCovered)
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        spread.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        launch { pop.animateTo(1f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessMediumLow)) }
        delay(550)
        covered()
        veil.animateTo(0f, tween(320))
        finished()
    }
    val colour = MaterialTheme.colorScheme.primaryContainer
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }
            // Swallows taps, so nothing under the colour can be pressed.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(colour, radius = hypot(size.width, size.height) / 2f * spread.value)
        }
        Column(
            Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(112.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                ArtView(Art.WALLET, Modifier.size(70.dp), float = false)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Welcome!", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
