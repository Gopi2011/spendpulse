package com.spendpulse.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.spendpulse.data.Txn

private class SubSpend(val name: String, val icon: ImageVector, val paise: Long)

/** A category with its budget; tapping it opens the sub-categories and what each has cost. */
@Composable
fun BudgetCategoryCard(name: String, txns: List<Txn>, spent: Long, limit: Long?, order: Int, onBudget: () -> Unit) {
    val info = categoryInfo(name)
    val tint = Color(info.color)
    var open by rememberSaveable(name) { mutableStateOf(false) }
    // Rises once when first shown, then stays still.
    var shown by rememberSaveable(name + "shown") { mutableStateOf(false) }
    val v = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            v.animateTo(1f, tween(700, order.coerceAtMost(6) * 90, FastOutSlowInEasing))
            shown = true
        }
    }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")

    val bySub = txns.filter { it.isDebit && !it.excluded && it.category == name }
        .groupBy { it.subCategory }.mapValues { (_, l) -> l.sumOf { it.amountPaise } }
    val known = info.subs.map { it.name }.toSet()
    val subs = info.subs.map { SubSpend(it.name, it.icon, bySub[it.name] ?: 0L) } +
        // Anything not filed under one of the listed names still has to add up.
        listOfNotNull(
            bySub.filterKeys { it !in known }.values.sum().takeIf { it > 0 }?.let { SubSpend("Not tagged", Icons.Filled.MoreHoriz, it) }
        )
    val used = subs.filter { it.paise > 0 }.sortedByDescending { it.paise }
    val unused = subs.filter { it.paise == 0L }
    val over = limit != null && spent > limit
    val warn = if (over) MaterialTheme.colorScheme.error else tint

    Surface(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = v.value
            translationY = (1f - v.value) * 40.dp.toPx()
            scaleX = .92f + .08f * v.value
            scaleY = scaleX
        },
        shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp
    ) {
        Column(Modifier.background(Brush.horizontalGradient(listOf(tint.copy(alpha = .20f), tint.copy(alpha = .03f)))).padding(14.dp)) {
            Row(Modifier.fillMaxWidth().pressable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                    // The ring is the share of the budget used.
                    val part = limit?.let { spent.toFloat() / it.coerceAtLeast(1) } ?: 0f
                    val sweep = part.coerceIn(0f, 1f) * v.value
                    Canvas(Modifier.fillMaxSize()) {
                        val line = 5.dp.toPx()
                        val at = Offset(line / 2, line / 2)
                        val box = Size(size.width - line, size.height - line)
                        drawArc(tint.copy(alpha = .18f), 0f, 360f, false, at, box, style = Stroke(line))
                        if (sweep > 0f) drawArc(warn, -90f, 360f * sweep, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
                    }
                    Box(Modifier.size(46.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                        Icon(info.icon, null, Modifier.size(25.dp).graphicsLayer { rotationZ = (1f - v.value) * -90f }, tint = Color.White)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rupees(spent), style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            limit == null -> "No budget yet"
                            over -> "${rupees(spent - limit)} over"
                            else -> "${rupees(limit - spent)} left \u00b7 ${(spent * 100f / limit.coerceAtLeast(1)).roundToInt()}% used"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.KeyboardArrowDown, if (open) "Close" else "Open", Modifier.graphicsLayer { rotationZ = turn })
            }
            AnimatedVisibility(
                open,
                enter = expandVertically(spring(dampingRatio = .8f)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Sub-categories with money in them get a row and a bar each.
                    used.forEachIndexed { i, s -> SubRow(s, spent, tint, i) }
                    unused.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { s -> SubCell(s, tint, Modifier.weight(1f)) }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    FilledTonalButton(onBudget, Modifier.fillMaxWidth()) { Text(if (limit == null) "Set budget" else "Change budget") }
                }
            }
        }
    }
}

/** A spent sub-category: its share of the category fills in once as the card opens. */
@Composable
private fun SubRow(sub: SubSpend, total: Long, tint: Color, index: Int) {
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) { v.animateTo(1f, tween(600, index.coerceAtMost(8) * 80, FastOutSlowInEasing)) }
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = v.value; translationY = (1f - v.value) * 16.dp.toPx() }
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
            Icon(sub.icon, null, Modifier.size(21.dp), tint = tint)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Row {
                Text(sub.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(rupees(sub.paise), fontWeight = FontWeight.ExtraBold)
            }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(tint.copy(alpha = .14f))) {
                val share = (sub.paise.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth(share * v.value).fillMaxHeight().background(tint, CircleShape))
            }
        }
    }
}

@Composable
private fun SubCell(sub: SubSpend, tint: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = .10f)),
            contentAlignment = Alignment.Center
        ) { Icon(sub.icon, null, Modifier.size(22.dp), tint = tint) }
        Text(
            sub.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}
