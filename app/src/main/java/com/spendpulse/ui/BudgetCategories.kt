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
import androidx.compose.material3.Button
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.spendpulse.data.Txn

private class SubSpend(val name: String, val icon: ImageVector, val paise: Long)

/** A category with its budget; tapping it opens the sub-categories and what each has cost. */
@Composable
fun BudgetCategoryCard(
    name: String, txns: List<Txn>, spent: Long, limit: Long?, order: Int,
    subLimits: Map<String, Long>, onSubBudget: (String) -> Unit, onBudget: () -> Unit
) {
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
    // One with a budget gets a full row even before anything is spent on it.
    val used = subs.filter { it.paise > 0 || subLimits[it.name] != null }.sortedByDescending { it.paise }
    val unused = subs.filter { it.paise == 0L && subLimits[it.name] == null }
    val over = limit != null && spent > limit
    val red = MaterialTheme.colorScheme.error
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.background
    val part = limit?.let { spent.toFloat() / it.coerceAtLeast(1) } ?: 0f

    Column(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = v.value
            translationY = (1f - v.value) * 40.dp.toPx()
            scaleX = .92f + .08f * v.value
            scaleY = scaleX
        }.clip(RoundedCornerShape(28.dp)).background(pastelFor(name).color).animateContentSize(spring(dampingRatio = .8f)).padding(16.dp)
    ) {
        Column(Modifier.pressable { open = !open }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                    Icon(info.icon, null, Modifier.size(27.dp).graphicsLayer { rotationZ = (1f - v.value) * -90f }, tint = Color.White)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rupees(rolling(spent)), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                }
                ArtView(artFor(name), Modifier.size(62.dp), delayMs = order.coerceAtMost(6) * 90)
            }
            if (limit != null) {
                Spacer(Modifier.height(10.dp))
                FillBar(part, if (over) red else ink)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        limit == null -> "No budget yet"
                        over -> "${rupees(spent - limit)} over ${rupees(limit)}"
                        else -> "${rupees(limit - spent)} left of ${rupees(limit)} \u00b7 ${(part * 100).roundToInt()}% used"
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                    color = if (over) red else ink.copy(alpha = .75f)
                )
                Box(Modifier.size(32.dp).clip(CircleShape).background(paper.copy(alpha = .7f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.KeyboardArrowDown, if (open) "Close" else "Open", Modifier.graphicsLayer { rotationZ = turn })
                }
            }
        }
        if (open) Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Over budget first, so what needs a look is at the top.
            used.sortedByDescending { x -> subLimits[x.name]?.let { x.paise > it } == true }.forEachIndexed { i, x ->
                SubLine(x, name, spent, subLimits[x.name], tint, i, if (x.name in known) ({ onSubBudget(x.name) }) else null)
            }
            // Those with nothing spent yet stay small, four to a row.
            if (unused.isNotEmpty()) {
                Text("Nothing spent yet \u00b7 tap to set a budget", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = .7f))
                unused.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { x -> SubChip(x, tint, Modifier.weight(1f)) { onSubBudget(x.name) } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Button(onBudget, Modifier.fillMaxWidth().height(48.dp).bouncy(), shape = CircleShape) {
                Text(if (limit == null) "Set budget" else "Change budget", fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** One sub-category: what was spent, where it stands in words, and a plain button for its budget. */
@Composable
private fun SubLine(sub: SubSpend, category: String, total: Long, limit: Long?, tint: Color, index: Int, onClick: (() -> Unit)?) {
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(index.coerceAtMost(8) * 70L)
        v.animateTo(1f, spring(dampingRatio = .75f, stiffness = Spring.StiffnessLow))
    }
    val over = limit != null && sub.paise > limit
    val red = MaterialTheme.colorScheme.error
    val share = (sub.paise.toFloat() / (limit ?: total).coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { alpha = v.value.coerceIn(0f, 1f); translationY = (1f - v.value) * 24.dp.toPx() }
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(tint.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                Icon(sub.icon, null, Modifier.size(22.dp), tint = tint)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(sub.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        limit == null -> "${(share * 100).roundToInt()}% of $category spending"
                        over -> "${rupees(sub.paise - limit)} over budget"
                        else -> "${rupees(limit - sub.paise)} left of ${rupees(limit)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (over) FontWeight.Bold else FontWeight.Normal,
                    color = if (over) red else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(rupees(sub.paise), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(tint.copy(alpha = .14f))) {
                // Solid once there is a budget to measure against; pale when it is only a share.
                val fill = if (over) red else if (limit == null) tint.copy(alpha = .4f) else tint
                Box(Modifier.fillMaxWidth((share * v.value).coerceIn(0f, 1f)).fillMaxHeight().background(fill, CircleShape))
            }
            if (onClick != null) Text(
                if (limit == null) "+ Budget" else "Edit",
                Modifier.padding(start = 10.dp).clip(CircleShape)
                    .background(if (limit == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = if (limit == null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SubChip(sub: SubSpend, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) { Icon(sub.icon, null, Modifier.size(22.dp), tint = tint) }
        Text(
            sub.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

/** The whole month's budget: a ring that fills once, what is left, and what that allows a day. */
@Composable
fun OverallBudgetCard(spent: Long, limit: Long?, daysLeft: Int, onClick: () -> Unit) {
    val over = limit != null && spent > limit
    val red = MaterialTheme.colorScheme.error
    val ink = MaterialTheme.colorScheme.onSurface
    val part = limit?.let { spent.toFloat() / it.coerceAtLeast(1) } ?: 0f
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val sweep by animateFloatAsState(
        if (go) part.coerceIn(0f, 1f) else 0f,
        spring(dampingRatio = .75f, stiffness = Spring.StiffnessVeryLow), label = "overall"
    )
    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().enter().sheen(), onClick) {
        Text("OVERALL", fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(rupees(rolling(spent)), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(
                    when {
                        limit == null -> "Tap to set a monthly budget"
                        over -> "${rupees(spent - limit)} over ${rupees(limit)}"
                        else -> "${rupees(limit - spent)} left of ${rupees(limit)}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = if (over) red else ink.copy(alpha = .75f)
                )
                if (limit != null && !over && daysLeft > 0) Text(
                    "${rupees((limit - spent) / daysLeft)} a day", Modifier.padding(top = 8.dp)
                        .clip(CircleShape).background(MaterialTheme.colorScheme.background.copy(alpha = .7f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Box(Modifier.size(124.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val line = 11.dp.toPx()
                    val at = Offset(line / 2, line / 2)
                    val box = Size(size.width - line, size.height - line)
                    drawArc(ink.copy(alpha = .10f), 0f, 360f, false, at, box, style = Stroke(line))
                    val angle = 360f * sweep.coerceIn(0f, 1f)
                    if (angle > 0f) drawArc(if (over) red else ink, -90f, angle, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
                }
                ArtView(Art.COINS, Modifier.size(78.dp))
            }
        }
    }
}
