package com.spendpulse.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The Activity filters, drawn like the app's bottom bar: a pastel pill slides to the chosen kind
 * and its icon jumps. The black round button, like Add, flips between this month and all months.
 */
@Composable
fun ActivityFilters(
    filter: TxnFilter, everyMonth: Boolean, count: Int,
    onFilter: (TxnFilter) -> Unit, onEveryMonth: (Boolean) -> Unit
) {
    val c = MaterialTheme.colorScheme
    val tone = when (filter) {
        TxnFilter.ALL -> Pastel.YELLOW
        TxnFilter.SPENT -> Pastel.PEACH
        TxnFilter.INCOME -> Pastel.GREEN
    }
    val back by animateColorAsState(tone.color, tween(300), label = "tone")
    val turn by animateFloatAsState(if (everyMonth) 360f else 0f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessLow), label = "turn")

    Column(Modifier.fillMaxWidth()) {
        Surface(shape = RoundedCornerShape(30.dp), color = c.surfaceVariant, shadowElevation = 6.dp) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                BoxWithConstraints(Modifier.weight(1f).height(58.dp)) {
                    val slot = maxWidth / TxnFilter.entries.size
                    val x by animateDpAsState(
                        slot * TxnFilter.entries.indexOf(filter),
                        spring(dampingRatio = .65f, stiffness = Spring.StiffnessMediumLow), label = "pill"
                    )
                    Box(Modifier.offset(x = x).width(slot).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(back))
                    Row(Modifier.fillMaxSize()) {
                        TxnFilter.entries.forEach { f ->
                            val on = f == filter
                            val icon = when (f) {
                                TxnFilter.ALL -> Icons.Filled.SwapVert
                                TxnFilter.SPENT -> Icons.Filled.ArrowUpward
                                TxnFilter.INCOME -> Icons.Filled.ArrowDownward
                            }
                            val jump by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .35f, stiffness = Spring.StiffnessLow), label = "jump")
                            Column(
                                Modifier.width(slot).fillMaxHeight().clip(RoundedCornerShape(22.dp)).pressable { onFilter(f) },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                            ) {
                                Icon(icon, null, Modifier.size(22.dp).graphicsLayer {
                                    scaleX = 1f + .2f * jump; scaleY = scaleX; translationY = -2.dp.toPx() * jump
                                }, tint = if (on) c.onSurface else c.onSurfaceVariant)
                                Text(
                                    f.label, style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                    color = if (on) c.onSurface else c.onSurfaceVariant
                                )
                            }
                        }
                    }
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
        AnimatedContent(
            everyMonth to count, Modifier.padding(top = 10.dp, start = 8.dp),
            transitionSpec = { (slideInVertically { it } + fadeIn()).togetherWith(slideOutVertically { -it } + fadeOut()) },
            label = "caption"
        ) { (all, n) ->
            Text(
                "$n ${if (n == 1) "payment" else "payments"} \u00b7 ${if (all) "All time" else "Selected month"}",
                style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant
            )
        }
    }
}
