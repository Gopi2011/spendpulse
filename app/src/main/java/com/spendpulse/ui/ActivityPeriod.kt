package com.spendpulse.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** How many payments Activity is showing, with the black round button that flips between this month and all months. */
@Composable
fun ActivityPeriod(everyMonth: Boolean, count: Int, onEveryMonth: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val turn by animateFloatAsState(if (everyMonth) 360f else 0f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessLow), label = "turn")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            everyMonth to count, Modifier.weight(1f).padding(start = 8.dp),
            transitionSpec = { (slideInVertically { it } + fadeIn()).togetherWith(slideOutVertically { -it } + fadeOut()) },
            label = "caption"
        ) { (all, n) ->
            Text(
                "$n ${if (n == 1) "payment" else "payments"} \u00b7 ${if (all) "All time" else "Selected month"}",
                style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant
            )
        }
        Box(
            Modifier.padding(start = 8.dp).size(52.dp).pressable { onEveryMonth(!everyMonth) }
                .clip(CircleShape).background(c.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.DateRange, if (everyMonth) "Show this month" else "Show all time",
                Modifier.graphicsLayer { rotationZ = turn }, tint = c.onPrimary
            )
        }
    }
}
