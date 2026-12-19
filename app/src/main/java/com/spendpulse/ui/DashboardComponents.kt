package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun rupees(paise: Long) = "₹%,d".format(paise / 100)
fun rupees2(paise: Long) = "₹%,.2f".format(paise / 100.0)

@Composable
fun MonthSwitcher(label: String, canGoNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit) {
    Surface(
        shape = CircleShape, color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(onPrev, enabled = true) { Text("‹", fontSize = 20.sp) }
            Text(label, style = MaterialTheme.typography.titleSmall)
            IconButton(onNext, enabled = canGoNext) { Text("›", fontSize = 20.sp) }
        }
    }
}

/** The one bold surface in the app: a solid marigold block with the month's spend. */
@Composable
fun HeroBlock(d: Dashboard, limit: Long?) {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }
    val p = grow(1f, 750)
    val shown = (d.spent * p).toLong()
    val onSun = MaterialTheme.colorScheme.onPrimary

    Surface(
        shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primary,
        contentColor = onSun, modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Column(Modifier.padding(22.dp, 22.dp, 22.dp, 0.dp)) {
                Text(greeting, style = MaterialTheme.typography.bodyMedium, color = onSun.copy(alpha = .72f))
                Text(
                    rupees(shown),
                    fontSize = 52.sp, lineHeight = 54.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    "Spent in ${d.label.substringBefore(' ')}" +
                        if (d.prevSpent > 0) {
                            val pct = (d.spent - d.prevSpent) * 100 / d.prevSpent
                            "   ${if (pct > 0) "▲" else "▼"} ${kotlin.math.abs(pct)}% on last month"
                        } else "",
                    style = MaterialTheme.typography.bodySmall, color = onSun.copy(alpha = .82f)
                )
                if (limit != null) {
                    LinearProgressIndicator(
                        progress = { (d.spent.toFloat() / limit).coerceIn(0f, 1f) * p },
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(8.dp),
                        color = onSun, trackColor = onSun.copy(alpha = .18f),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                    Text(
                        if (d.spent > limit) "Over budget by ${rupees(d.spent - limit)}"
                        else "${rupees(d.spent)} of ${rupees(limit)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = onSun.copy(alpha = .82f), modifier = Modifier.padding(top = 7.dp)
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(18.dp)) {
                    Text("Income ${rupees(d.income)}", style = MaterialTheme.typography.bodySmall)
                    Text("Net ${rupees(d.income - d.spent)}", style = MaterialTheme.typography.bodySmall)
                }
            }
            SparkLine(d.daily, onSun, Modifier.fillMaxWidth().height(46.dp).padding(top = 10.dp))
        }
    }
}

@Composable
private fun SparkLine(daily: List<Long>, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    if (daily.isEmpty()) return
    val max = (daily.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val p = grow(1f, 900)
    Canvas(modifier) {
        val step = if (daily.size > 1) size.width / (daily.size - 1) else size.width
        val path = androidx.compose.ui.graphics.Path()
        val fill = androidx.compose.ui.graphics.Path().apply { moveTo(0f, size.height) }
        daily.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v.toFloat() / max) * (size.height - 6f) * p
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            fill.lineTo(x, y)
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, color.copy(alpha = .14f))
        drawPath(path, color.copy(alpha = .4f), style = Stroke(2.dp.toPx()))
    }
}

@Composable
fun CategoryDonut(byCategory: List<Pair<String, Long>>, total: Long) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val p = grow(1f, 950)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Where it went", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 18.dp.toPx()
                        val tl = Offset(w / 2, w / 2)
                        val sz = Size(size.width - w, size.height - w)
                        drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
                        var start = -90f
                        byCategory.forEachIndexed { i, (_, v) ->
                            val sweep = if (total > 0) 360f * v / total else 0f
                            drawArc(
                                DonutColors[i % DonutColors.size], start, (sweep - 4f).coerceAtLeast(1f) * p,
                                false, tl, sz, style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            )
                            start += sweep
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (byCategory.isEmpty()) Text("Nothing spent yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    byCategory.forEachIndexed { i, (c, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(DonutColors[i % DonutColors.size], RoundedCornerShape(3.dp)))
                            Spacer(Modifier.width(9.dp))
                            Text(c, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text("${if (total > 0) v * 100 / total else 0}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyChart(daily: List<Long>) {
    if (daily.isEmpty()) return
    val max = (daily.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val bar = MaterialTheme.colorScheme.secondary
    val peak = MaterialTheme.colorScheme.primary
    val p = grow(1f, 800)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Day by day", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(104.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
                daily.forEach { v ->
                    val frac = (v.toFloat() / max).coerceAtLeast(0.03f) * p
                    Box(
                        Modifier.weight(1f).fillMaxHeight(frac.coerceAtLeast(0.03f))
                            .background(if (v == max && v > 0) peak else bar, RoundedCornerShape(4.dp, 4.dp, 2.dp, 2.dp))
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), Arrangement.SpaceBetween) {
                Text("1", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Peak ${rupees(max)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${daily.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TopMerchants(items: List<Pair<String, Long>>) {
    if (items.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Top merchants", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            items.forEachIndexed { i, (m, v) ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("${i + 1}. $m", maxLines = 1)
                    Text(rupees(v), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun InsightsCard(d: Dashboard) {
    if (d.spent <= 0) return
    val elapsed = if (d.canGoNext) d.daily.size else java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH)
    val avg = d.spent / elapsed.coerceAtLeast(1)
    val biggest = d.txns.filter { it.isDebit && !it.excluded }.maxByOrNull { it.amountPaise }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Insights", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            InsightRow("Average a day", rupees(avg))
            if (!d.canGoNext) InsightRow("On track for", rupees(avg * d.daily.size))
            biggest?.let { InsightRow("Biggest hit", "${it.merchant} ${rupees(it.amountPaise)}") }
        }
    }
}

@Composable
private fun InsightRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Bold)
    }
}
