package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Every arrow in the app, drawn on a 24 x 24 grid so they all share one weight. */
enum class Arrow(val path: String) {
    GO("M5 12h13M13 6l6 6-6 6"),
    LEFT("M14 6l-6 6 6 6"),
    RIGHT("M10 6l6 6-6 6"),
    OPEN("M6 9l6 6 6-6"),
    UP("M12 19V6M6 11l6-6 6 6"),
    DOWN("M12 5v13M6 13l6 6 6-6"),
    UP_RIGHT("M8 16l8-8M9 8h7v7"),
    DOWN_LEFT("M16 8l-8 8M15 16H8V9")
}

/**
 * A rounded arrow in a solid circle: ink with a green arrow in light mode, swapped in dark mode.
 * The "go" arrow nudges forward. [turn] rotates it, for a row that opens downwards.
 */
@Composable
fun ArrowMark(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    turn: Float = 0f,
    arrow: Arrow = Arrow.GO,
    enabled: Boolean = true,
    description: String? = null,
    onInk: Boolean = false
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val ink = if (dark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val green = if (dark) MaterialTheme.colorScheme.primary else Color(0xFFC3E59C)
    // On an ink-coloured button the two colours swap, so the circle stays visible.
    val swap = dark != onInk
    val line = remember(arrow) { PathParser().parsePathString(arrow.path).toPath() }
    val nudge = if (arrow == Arrow.GO) {
        rememberInfiniteTransition(label = "go").animateFloat(
            0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "nudge"
        )
    } else null
    Box(
        modifier.size(size).alpha(if (enabled) 1f else .3f)
            .background(if (swap) green else ink, CircleShape)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size * .6f).graphicsLayer { rotationZ = turn }) {
            val unit = this.size.width / 24f
            translate(left = (nudge?.value ?: 0f) * 2.dp.toPx()) {
                scale(unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    drawPath(
                        line, if (swap) ink else green,
                        style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
    }
}
