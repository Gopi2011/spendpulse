package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendpulse.data.CategoryStore

/** The banner for categories and sub-categories: live counts and a row of icons riding a slow wave. */
@Composable
fun CategoryHeader(onClick: (() -> Unit)? = null) {
    val all by CategoryStore.all.collectAsState()
    val infos = all.map { categoryInfo(it) }
    val wave by rememberInfiniteTransition(label = "header")
        .animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "headerPhase")
    PastelCard(Pastel.LILAC, Modifier.fillMaxWidth(), onClick = onClick) {
        Text("Categories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(
            "${infos.size} categories \u00b7 ${infos.sumOf { it.subs.size }} sub-categories",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.SpaceBetween) {
            infos.take(6).forEachIndexed { i, info ->
                Box(
                    Modifier.pop(i)
                        .graphicsLayer { translationY = kotlin.math.sin(wave - i * .8f) * 4.dp.toPx() }
                        .size(40.dp).background(Color(info.color), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(info.icon, null, Modifier.size(22.dp), tint = Color.White) }
            }
        }
    }
}

/** A category's icon with two arcs of its colour turning round it. */
@Composable
fun OrbitIcon(icon: ImageVector, tint: Color) {
    val turn by rememberInfiniteTransition(label = "orbit")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "turn")
    Box(Modifier.size(54.dp).pop(0), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = 2.5.dp.toPx()
            val style = Stroke(line, cap = StrokeCap.Round)
            val inset = Offset(line / 2, line / 2)
            val box = androidx.compose.ui.geometry.Size(size.width - line, size.height - line)
            drawArc(tint, turn, 80f, false, inset, box, style = style)
            drawArc(tint.copy(alpha = .4f), turn + 180f, 80f, false, inset, box, style = style)
        }
        Box(Modifier.size(42.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White)
        }
    }
}
