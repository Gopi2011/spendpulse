package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Remembers whether the screen on show has been scrolled up or down yet. */
class ScrollFlag : NestedScrollConnection {
    var scrolled = false
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y != 0f) scrolled = true
        return Offset.Zero
    }
}

val LocalScrollFlag = staticCompositionLocalOf<ScrollFlag?> { null }

/**
 * What scrolling brings into view slides in from the right, every time, up or down.
 * What is already there when a screen or tab opens only fades in.
 */
fun Modifier.enter(index: Int = 0): Modifier = composed {
    val flag = LocalScrollFlag.current
    val slide = remember { flag?.scrolled == true }
    val v = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(seen) {
        // Waits until it is really on screen: the list builds some items before they show.
        if (seen) v.animateTo(
            1f,
            if (slide) tween(450, easing = FastOutSlowInEasing) else tween(250, index.coerceIn(0, 6) * 40)
        )
    }
    onGloballyPositioned { if (!seen && it.boundsInWindow().height > 0f) seen = true }
        .graphicsLayer {
            alpha = v.value
            if (slide) translationX = (1f - v.value) * size.width
        }
}

/** A tap target that sinks a little under the finger and springs back. */
fun Modifier.pressable(onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) .95f else 1f,
        spring(dampingRatio = .5f, stiffness = Spring.StiffnessMedium), label = "press"
    )
    graphicsLayer { scaleX = s; scaleY = s }
        .clickable(source, LocalIndication.current, onClick = onClick)
}

/** Money that counts up to its value, and rolls to the new one when it changes. */
@Composable
fun rolling(target: Long): Long {
    val v = remember { Animatable(0f) }
    var from by remember { mutableLongStateOf(0L) }
    var to by remember { mutableLongStateOf(0L) }
    LaunchedEffect(target) {
        from = from + ((to - from) * v.value.toDouble()).toLong()
        to = target
        v.snapTo(0f)
        v.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    return if (v.value >= 1f) to else from + ((to - from) * v.value.toDouble()).toLong()
}

/** Shrinks while a finger is on it, without taking the tap away from the button. */
fun Modifier.bouncy(): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(
        if (down) .9f else 1f,
        spring(dampingRatio = .45f, stiffness = Spring.StiffnessMedium), label = "bouncy"
    )
    graphicsLayer { scaleX = s; scaleY = s }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                down = true
                waitForUpOrCancellation()
                down = false
            }
        }
}

/** Icons spring up from small with a little turn, one after another. Plays once. */
fun Modifier.pop(index: Int = 0): Modifier = composed {
    var shown by rememberSaveable { mutableStateOf(false) }
    val v = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            kotlinx.coroutines.delay(300L + index.coerceIn(0, 6) * 80L)
            v.animateTo(1f, spring(dampingRatio = .4f, stiffness = Spring.StiffnessLow))
            shown = true
        }
    }
    graphicsLayer {
        scaleX = v.value
        scaleY = v.value
        rotationZ = (1f - v.value) * -35f
    }
}
