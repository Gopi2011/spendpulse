package com.spendpulse.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.Txn
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/* ------------------------------------------------------------------ *
 *  The three Home charts, ported from the preview.
 *  Everything is drawn with Canvas: no chart library, so the shapes
 *  match the preview exactly rather than approximately.
 * ------------------------------------------------------------------ */

/**
 * Where each dot ended up, kept outside Compose's snapshot system on purpose: the draw
 * pass fills it, and writing real state during draw invalidates the composition that is
 * drawing, which loops.
 */
private class Hits<T> {
    var items: List<Triple<Offset, Float, T>> = emptyList()
}

private fun categoryColor(name: String, order: List<String>): Color {
    val i = order.indexOfFirst { it.equals(name, true) }
    return DonutColors[(if (i < 0) 0 else i) % DonutColors.size]
}

/** The whole month as a calendar: the darker a day, the more went out. Tap one to see it. */
@Composable
fun DayByDay(d: Dashboard, categoryOrder: List<String>, onPick: (Txn) -> Unit) {
    val days = d.daily.size.coerceAtLeast(1)
    val spends = remember(d.txns) { d.txns.filter { it.isDebit && !it.excluded } }
    val byDay = remember(spends, days) {
        spends.groupBy { dayOfMonth(it.timestamp).coerceIn(1, days) }
            .mapValues { (_, l) -> l.sortedByDescending { it.amountPaise } }
    }
    val totals = remember(byDay) { byDay.mapValues { (_, l) -> l.sumOf { it.amountPaise } } }
    val lastDay = if (d.isCurrentMonth) d.today.coerceIn(1, days) else days
    val total = totals.values.sum()
    val top = (totals.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val quiet = (1..lastDay).count { (totals[it] ?: 0L) == 0L }
    var picked by remember(d.label) { mutableStateOf<Int?>(null) }
    val strong = MaterialTheme.colorScheme.secondary
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.background

    PastelCard(Pastel.LILAC, Modifier.fillMaxWidth().enter()) {
        Text("THIS MONTH", fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Medium)
        Text(rupees(total), fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonthStat("A day", rupees(total / lastDay.coerceAtLeast(1)), Modifier.weight(1f))
            MonthStat("Biggest", rupees(totals.values.maxOrNull() ?: 0L), Modifier.weight(1f))
            MonthStat("No-spend", "$quiet days", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), fontSize = 10.sp, textAlign = TextAlign.Center, color = ink.copy(alpha = .6f))
            }
        }
        val cells = List(d.firstWeekdayMon) { 0 } + (1..days).toList()
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    if (day == 0) Spacer(Modifier.weight(1f)) else {
                        val spent = totals[day] ?: 0L
                        val share = if (spent > 0) .25f + .75f * sqrt(spent.toFloat() / top) else 0f
                        val future = d.isCurrentMonth && day > d.today
                        val today = d.isCurrentMonth && day == d.today
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (share > 0f) strong.copy(alpha = share) else paper.copy(alpha = if (future) .25f else .7f))
                                .border(
                                    2.dp, if (picked == day) ink else if (today) Color(0xFFE8712A) else Color.Transparent,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = !future) { picked = if (picked == day) null else day },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$day", fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                color = if (share > .55f) paper else ink.copy(alpha = if (future) .35f else 1f))
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        val sel = picked
        if (sel == null) Text("Darker means more spent. Tap a day.", style = MaterialTheme.typography.bodySmall)
        else {
            val list = byDay[sel].orEmpty()
            Text(
                if (list.isEmpty()) "Day $sel \u00b7 nothing spent"
                else "Day $sel \u00b7 ${rupees(totals[sel] ?: 0)} \u00b7 ${list.size} payments",
                style = MaterialTheme.typography.labelLarge
            )
            list.take(6).forEach { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 8.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(categoryColor(t.category, categoryOrder), RoundedCornerShape(2.dp)))
                        Spacer(Modifier.width(8.dp))
                        Text(payeeName(t), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(rupees(t.amountPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            if (list.size > 6) Text("+ ${list.size - 6} more in Activity", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MonthStat(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.background.copy(alpha = .7f)).padding(10.dp)
    ) {
        Text(label, fontSize = 10.sp, maxLines = 1)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}


/**
 * Every payment this month as its own dot: across by day, up by size.
 * The vertical axis is a square root, so the many small payments spread
 * out instead of piling along the bottom. Tap a dot to open that payment.
 */
@Composable
fun PaymentSwarm(d: Dashboard, categoryOrder: List<String>, onPick: (Txn) -> Unit) {
    val spends = remember(d.txns) { d.txns.filter { it.isDebit && !it.excluded } }
    if (spends.isEmpty()) return
    val biggest = remember(spends) { spends.maxOf { it.amountPaise }.coerceAtLeast(1L) }
    val days = (d.daily.size).coerceAtLeast(1)
    val ink = MaterialTheme.colorScheme.onSurface

    // Laid out once per frame and reused by the tap handler, so a tap lands on what you see.
    val placed = remember { Hits<Txn>() }

    Card(Modifier.fillMaxWidth().enter()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "Every payment", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("${spends.size}", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(12.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .pointerInput(spends) {
                        detectTapGestures { at ->
                            placed.items
                                .filter { (c, r, _) -> hypot(c.x - at.x, c.y - at.y) <= r + 14f }
                                .minByOrNull { (c, _, _) -> hypot(c.x - at.x, c.y - at.y) }
                                ?.let { onPick(it.third) }
                        }
                    }
            ) {
                val left = 10.dp.toPx()
                val right = size.width - 10.dp.toPx()
                val floor = size.height - 14.dp.toPx()
                val ceiling = 20.dp.toPx()

                // three faint guide lines, as in the preview
                for (f in listOf(0f, 0.5f, 1f)) {
                    val y = floor - f * (floor - ceiling)
                    drawLine(ink.copy(alpha = .07f), Offset(left, y), Offset(right, y), 1f)
                }

                val out = ArrayList<Triple<Offset, Float, Txn>>(spends.size)
                // biggest first, so small dots land on top and stay tappable
                for (t in spends.sortedByDescending { it.amountPaise }) {
                    val day = dayOfMonth(t.timestamp).coerceIn(1, days)
                    val share = sqrt(t.amountPaise.toFloat() / biggest)
                    val x = left + (if (days > 1) (day - 1f) / (days - 1f) else 0f) * (right - left)
                    val y = floor - share * (floor - ceiling)
                    val r = 2.2.dp.toPx() + share * 5.5.dp.toPx()
                    val c = categoryColor(t.category, categoryOrder)
                    drawCircle(c.copy(alpha = .22f), r * 2.1f, Offset(x, y))
                    drawCircle(c, r, Offset(x, y))
                    out.add(Triple(Offset(x, y), r, t))
                }
                placed.items = out
            }
            Text(
                "Across: the day. Up: how much. Tap a dot for the payment.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/**
 * Where the money went, drawn as money leaving rather than as a share of a pie:
 * one marigold bar for everything spent, curved ribbons fanning out of it into a
 * bar per category. The legend carries the names, so no label can collide.
 */
@Composable
fun MoneyFlow(d: Dashboard) {
    if (d.spent <= 0 || d.byCategory.isEmpty()) return
    val marigold = MaterialTheme.colorScheme.primary

    data class Stream(val name: String, val value: Long, val color: Color)

    val streams = remember(d.byCategory, d.spent) {
        val top = d.byCategory.take(5).mapIndexed { i, (n, v) ->
            Stream(n, v, DonutColors[i % DonutColors.size])
        }
        val rest = d.spent - top.sumOf { it.value }
        if (rest > 0) top + Stream("Everything else", rest, DonutColors[5 % DonutColors.size]) else top
    }

    val flow = grow(1f, 1100, 200)
    Card(Modifier.fillMaxWidth().enter()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "Where it went", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    rupees(d.spent) + (if (d.income > 0) " of " + rupees(d.income) else ""),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.height(12.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(188.dp)
            ) {
                clipRect(right = size.width * flow) {
                val barW = 22.dp.toPx()
                val gap = 3.dp.toPx()
                val top = 8.dp.toPx()
                val srcX = 14.dp.toPx()
                val tgtX = size.width - 14.dp.toPx() - barW
                val midX = (srcX + barW + tgtX) / 2f
                val srcH = size.height - 16.dp.toPx() - (streams.size - 1).coerceAtLeast(0) * gap

                drawRoundRect(
                    marigold,
                    topLeft = Offset(srcX, top),
                    size = Size(barW, srcH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
                )

                var sy = top
                var ty = top
                for (s in streams) {
                    val hs = s.value.toFloat() / d.spent * srcH
                    val hgt = hs.coerceAtLeast(4.dp.toPx())
                    val ribbon = Path().apply {
                        moveTo(srcX + barW, sy)
                        cubicTo(midX, sy, midX, ty, tgtX, ty)
                        lineTo(tgtX, ty + hgt)
                        cubicTo(midX, ty + hgt, midX, sy + hs, srcX + barW, sy + hs)
                        close()
                    }
                    drawPath(
                        ribbon,
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0f to marigold.copy(alpha = .38f),
                            1f to s.color.copy(alpha = .80f),
                            startX = srcX + barW, endX = tgtX
                        )
                    )
                    drawRoundRect(
                        s.color,
                        topLeft = Offset(tgtX, ty),
                        size = Size(barW, hgt),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                    )
                    sy += hs
                    ty += hgt + gap
                }
                }
            }

            Spacer(Modifier.height(14.dp))
            // Two columns, so six categories fit without the names wrapping.
            streams.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                    pair.forEach { s ->
                        Row(
                            Modifier.weight(1f),
                            Arrangement.spacedBy(7.dp),
                            Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(9.dp).background(s.color, RoundedCornerShape(3.dp)))
                            Text(
                                s.name, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, modifier = Modifier.weight(1f)
                            )
                            Text(rupees(s.value), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(9.dp))
            }
            if (d.income > d.spent) Text(
                rupees(d.income - d.spent) + " of this month\u2019s income is still unspent",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Day of the month for a timestamp, without dragging Calendar into the draw loop. */
private fun dayOfMonth(ts: Long): Int =
    java.util.Calendar.getInstance().apply { timeInMillis = ts }.get(java.util.Calendar.DAY_OF_MONTH)
