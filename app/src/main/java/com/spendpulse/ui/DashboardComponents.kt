package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Indian digit grouping: the last three digits, then pairs. ₹1,50,000, not ₹150,000.
 * Done by hand because "%,d" groups in threes whatever the locale, and number formatting
 * through the platform varies by Android version.
 */
fun indianGroup(whole: Long): String {
    val neg = whole < 0
    val digits = kotlin.math.abs(whole).toString()
    if (digits.length <= 3) return (if (neg) "-" else "") + digits
    val head = digits.dropLast(3)
    val tail = digits.takeLast(3)
    val pairs = head.reversed().chunked(2).joinToString(",").reversed()
    return (if (neg) "-" else "") + pairs + "," + tail
}

/**
 * One switch, read by every amount in the app. When the eye in the top bar is off, every
 * rupee value shows as dots instead, for opening the app in public. It survives restarts.
 */
object AmountMask {
    var hidden by mutableStateOf(false)
        private set
    private var prefs: android.content.SharedPreferences? = null
    fun load(ctx: android.content.Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("amount_mask", android.content.Context.MODE_PRIVATE)
        prefs = p
        hidden = p.getBoolean("hidden", false)
    }
    fun toggle() {
        hidden = !hidden
        prefs?.edit()?.putBoolean("hidden", hidden)?.apply()
    }
}

private const val MASK = "₹ ••••"

fun rupees(paise: Long): String {
    if (AmountMask.hidden) return MASK
    val r = paise / 100
    return if (r < 0) "-₹" + indianGroup(-r) else "₹" + indianGroup(r)
}

fun rupees2(paise: Long): String {
    if (AmountMask.hidden) return MASK
    val neg = paise < 0
    val a = kotlin.math.abs(paise)
    return (if (neg) "-₹" else "₹") + indianGroup(a / 100) + "." + (a % 100).toString().padStart(2, '0')
}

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

/** The month's spend on a card: the total, a bar against the budget (or income), and two tiles. */
@Composable
fun HeroBlock(d: Dashboard, limit: Long?) {
    val c = MaterialTheme.colorScheme
    val p = grow(1f, 750)
    val shown = (d.spent * p).toLong()
    // The bar runs against the budget when one is set, otherwise against what came in.
    val cap = limit ?: d.income.takeIf { it > 0 }
    val over = limit != null && d.spent > limit

    Surface(shape = RoundedCornerShape(28.dp), color = c.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Spent in ${d.label.substringBefore(' ')}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            Text(
                rupees(shown),
                fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, color = c.onSurface
            )
            if (cap != null) {
                LinearProgressIndicator(
                    progress = { (d.spent.toFloat() / cap).coerceIn(0f, 1f) * p },
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    color = if (over) c.error else c.primary, trackColor = c.surfaceVariant,
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(
                        when {
                            limit != null && over -> "Over budget by ${rupees(d.spent - limit)}"
                            limit != null -> "${rupees(d.spent)} of ${rupees(limit)}"
                            else -> "${d.spent * 100 / cap}% of income used"
                        },
                        style = MaterialTheme.typography.bodySmall, color = if (over) c.error else c.onSurfaceVariant
                    )
                    Text(
                        rupees(d.spent / d.elapsedDays.coerceAtLeast(1)) + " a day",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant
                    )
                }
            }
            if (d.prevSpent > 0) {
                val pct = (d.spent - d.prevSpent) * 100 / d.prevSpent
                Text(
                    "${if (pct > 0) "▲" else "▼"} ${kotlin.math.abs(pct)}% on last month",
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                StatTile("Income", "+" + rupees(d.income), c.tertiary, Modifier.weight(1f))
                StatTile("Left", rupees(d.income - d.spent), c.onSurface, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = valueColor)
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


/**
 * The month as a calendar rather than 31 thin bars. A grid shows weekends, quiet stretches and
 * the one bad day at a glance, which a row of bars never did, and it takes less room.
 */
@Composable
fun MonthCalendar(d: Dashboard, onDay: (Int) -> Unit) {
    if (d.daily.isEmpty()) return
    val max = (d.daily.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val iris = MaterialTheme.colorScheme.secondary
    val peakColor = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant

    val cells = List(d.firstWeekdayMon) { 0 } + (1..d.daily.size).toList()
    val weeks = cells.chunked(7)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Every day this month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Peak ${rupees(max)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                    Text(
                        it, Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), Arrangement.spacedBy(5.dp)) {
                    (0 until 7).forEach { i ->
                        val day = week.getOrNull(i) ?: 0
                        if (day == 0) Spacer(Modifier.weight(1f).aspectRatio(1f))
                        else {
                            val spent = d.daily[day - 1]
                            val ahead = d.isCurrentMonth && day > d.today
                            val isPeak = spent == max && spent > 0L
                            val fill = when {
                                ahead -> Color.Transparent
                                isPeak -> peakColor
                                spent == 0L -> empty
                                else -> iris.copy(alpha = (0.22f + 0.78f * (spent.toFloat() / max)).coerceIn(0.22f, 1f))
                            }
                            Box(
                                Modifier.weight(1f).aspectRatio(1f)
                                    .background(fill, RoundedCornerShape(10.dp))
                                    .then(
                                        if (d.isCurrentMonth && day == d.today)
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp))
                                        else Modifier
                                    )
                                    .clickable(enabled = !ahead) { onDay(day) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    day.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        ahead -> MaterialTheme.colorScheme.outline
                                        isPeak -> MaterialTheme.colorScheme.onPrimary
                                        spent.toFloat() / max > 0.55f -> Color.White
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                val elapsed = if (d.isCurrentMonth) d.today else d.daily.size
                MiniStat("A day", rupees(d.spent / elapsed.coerceAtLeast(1)), Modifier.weight(1f))
                MiniStat("Nothing spent", "${d.noSpendDays} days", Modifier.weight(1f))
                if (d.isCurrentMonth)
                    MiniStat("On track for", rupees(d.spent / elapsed.coerceAtLeast(1) * d.daily.size), Modifier.weight(1f))
            }
            Text(
                "Tap a day to see what went out", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/**
 * Categories as a ranked list with one proportion strip on top. Easier to compare than a pie,
 * and the rows carry the amounts, so no separate legend is needed.
 */
@Composable
fun CategoryRanked(byCategory: List<Pair<String, Long>>, total: Long, onPick: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Where it went", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.spacedBy(3.dp)) {
                if (byCategory.isEmpty())
                    Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)))
                byCategory.forEachIndexed { i, (_, v) ->
                    Box(
                        Modifier.weight((v.toFloat() / total.coerceAtLeast(1)).coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .background(DonutColors[i % DonutColors.size], RoundedCornerShape(3.dp))
                    )
                }
            }
            if (byCategory.isEmpty())
                Text("Nothing spent yet", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            byCategory.forEachIndexed { i, (name, v) ->
                val share = if (total > 0) v.toFloat() / total else 0f
                val width = grow(share, 750, i * 70)
                Column(Modifier.fillMaxWidth().clickable { onPick(name) }.padding(vertical = 9.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(DonutColors[i % DonutColors.size], RoundedCornerShape(3.dp)))
                            Spacer(Modifier.width(9.dp))
                            Text(name)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(rupees(v), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(7.dp))
                            Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box(
                        Modifier.fillMaxWidth().height(8.dp).padding(top = 0.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(99.dp))
                    ) {
                        Box(Modifier.fillMaxWidth(width).fillMaxHeight()
                            .background(DonutColors[i % DonutColors.size], RoundedCornerShape(99.dp)))
                    }
                }
            }
        }
    }
}
