package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The "go" arrow: a rounded arrow in a solid circle, so it reads as a button and not as a typed
 * character. It slides into place once. [turn] rotates it, for a row that opens downwards.
 */
@Composable
fun ArrowMark(modifier: Modifier = Modifier, size: Dp = 30.dp, turn: Float = 0f) {
    val slide = remember { Animatable(-1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessLow)) }
    Box(
        modifier.size(size).background(MaterialTheme.colorScheme.onSurface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null,
            Modifier.size(size * .6f).graphicsLayer {
                rotationZ = turn
                translationX = slide.value * 6.dp.toPx()
            },
            tint = MaterialTheme.colorScheme.surface
        )
    }
}
