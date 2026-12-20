package com.spendpulse.ui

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

/**
 * The month as plain bars, the same as the approved preview: one bar per day, built from a
 * block per payment in its category colour, on a straight (not squashed) scale so a tall bar
 * really is a big day. A dashed line marks the daily average. Past days with no spending get
 * a mint dot, today a ring, days still to come a faint dot. Tap a day to see its payments,
 * then tap one to open it.
 */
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
    val avg = if (lastDay > 0) (1..lastDay).sumOf { totals[it] ?: 0L } / lastDay else 0L
    val top = (totals.values.maxOrNull() ?: 0L).coerceAtLeast(maxOf(avg, 1L))
    val biggest = totals.maxByOrNull { it.value }
    var picked by remember(d.label) { mutableStateOf<Int?>(null) }

    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val mint = Color(0xFF5EE6B0)
    val orange = Color(0xFFFF9A3D)
    val measurer = rememberTextMeasurer()
    val tick = TextStyle(fontSize = 10.sp, color = muted)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Day by day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (avg > 0) Text("avg ${rupees(avg)} a day", style = MaterialTheme.typography.labelMedium, color = muted)
            }
            if (biggest != null && biggest.value > 0) {
                Text(
                    "Biggest day: ${biggest.key} \u00b7 ${rupees(biggest.value)} \u00b7 " +
                        "${byDay[biggest.key]?.size ?: 0} payments",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .pointerInput(days) {
                        detectTapGestures { at ->
                            val left = 4.dp.toPx(); val w = size.width - 8.dp.toPx()
                            val slot = w / days
                            val day = ((at.x - left) / slot).toInt() + 1
                            if (day in 1..days) picked = if (picked == day) null else day
                        }
                    }
            ) {
                val left = 4.dp.toPx()
                val w = size.width - 8.dp.toPx()
                val floor = size.height - 18.dp.toPx()
                val ceiling = 6.dp.toPx()
                val slot = w / days
                val barW = (slot * 0.62f).coerceAtMost(14.dp.toPx())
                val gap = 1.dp.toPx()

                drawLine(ink.copy(alpha = .10f), Offset(left, floor), Offset(left + w, floor), 1f)
                for (day in 1..days) {
                    val cx = left + slot * (day - 0.5f)
                    val list = byDay[day].orEmpty()
                    val isPicked = picked == day
                    if (list.isEmpty()) {
                        when {
                            d.isCurrentMonth && day == d.today ->
                                drawCircle(orange, 3.5.dp.toPx(), Offset(cx, floor - 5.dp.toPx()), style = Stroke(1.6.dp.toPx()))
                            d.isCurrentMonth && day > d.today ->
                                drawCircle(ink.copy(alpha = .12f), 1.6.dp.toPx(), Offset(cx, floor - 4.dp.toPx()))
                            else -> drawCircle(mint, 2.4.dp.toPx(), Offset(cx, floor - 4.dp.toPx()))
                        }
                    } else {
                        var y = floor
                        // biggest payment at the bottom, smaller ones stacked on it
                        for (t in list) {
                            val h = (t.amountPaise.toFloat() / top) * (floor - ceiling)
                            val c = categoryColor(t.category, categoryOrder)
                            val alpha = if (picked == null || isPicked) 1f else .35f
                            drawRect(
                                c.copy(alpha = alpha), Offset(cx - barW / 2, y - h + if (h > 2 * gap) gap else 0f),
                                Size(barW, (h - if (h > 2 * gap) gap else 0f).coerceAtLeast(1f))
                            )
                            y -= h
                        }
                        if (d.isCurrentMonth && day == d.today)
                            drawCircle(orange, 3.dp.toPx(), Offset(cx, y - 6.dp.toPx()), style = Stroke(1.6.dp.toPx()))
                    }
                    if (day == 1 || day == 8 || day == 15 || day == 22 || day == 29) {
                        val lay = measurer.measure("$day", tick)
                        drawText(lay, topLeft = Offset(cx - lay.size.width / 2f, floor + 4.dp.toPx()))
                    }
                }
                if (avg > 0) {
                    val ay = floor - (avg.toFloat() / top) * (floor - ceiling)
                    drawLine(
                        ink.copy(alpha = .45f), Offset(left, ay), Offset(left + w, ay), 1.2.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )
                }
            }

            // legend: only the categories that appear this month
            val present = remember(spends) { spends.map { it.category }.distinct() }
            if (present.isNotEmpty()) {
                FlowRowLegend(present.map { it to categoryColor(it, categoryOrder) } +
                    listOf("No spend" to mint, "Today" to orange))
            }

            val sel = picked
            if (sel != null) {
                val list = byDay[sel].orEmpty()
                Spacer(Modifier.height(10.dp))
                Text(
                    if (list.isEmpty()) "Day $sel \u00b7 nothing spent"
                    else "Day $sel \u00b7 ${rupees(totals[sel] ?: 0)} \u00b7 ${list.size} payments",
                    style = MaterialTheme.typography.labelLarge
                )
                list.take(6).forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().pointerInput(t.id) { detectTapGestures { onPick(t) } }.padding(vertical = 6.dp),
                        Arrangement.SpaceBetween, Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(categoryColor(t.category, categoryOrder), RoundedCornerShape(2.dp)))
                            Spacer(Modifier.width(8.dp))
                            Text(payeeName(t), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(rupees(t.amountPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (list.size > 6) Text("+ ${list.size - 6} more in Activity", style = MaterialTheme.typography.bodySmall, color = muted)
            } else {
                Text(
                    "Tap a day to see its payments.",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun FlowRowLegend(items: List<Pair<String, Color>>) {
    // simple wrapping legend without the experimental FlowRow
    Column(Modifier.padding(top = 10.dp)) {
        items.chunked(4).forEach { row ->
            Row(Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (name, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(c, RoundedCornerShape(2.dp)))
                        Spacer(Modifier.width(4.dp))
                        Text(name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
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

    Card(Modifier.fillMaxWidth()) {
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

    Card(Modifier.fillMaxWidth()) {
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

/**
 * Who you paid, as an orbit: you in the middle, each person a node on the ring,
 * sized and linked by how much went their way. Tap a node for their payments.
 */
@Composable
fun PeopleOrbit(people: List<PersonSpend>, onPick: (PersonSpend) -> Unit) {
    if (people.isEmpty()) return
    val take = people.take(6)
    val biggest = take.maxOf { it.totalPaise }.coerceAtLeast(1L)
    val total = people.sumOf { it.totalPaise }
    val marigold = MaterialTheme.colorScheme.primary
    val onMarigold = MaterialTheme.colorScheme.onPrimary
    val ink = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val placed = remember { Hits<PersonSpend>() }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "Sent to people", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(rupees(total), fontWeight = FontWeight.Bold)
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(232.dp)
                    .pointerInput(take) {
                        detectTapGestures { at ->
                            placed.items
                                .filter { (c, r, _) -> hypot(c.x - at.x, c.y - at.y) <= r + 12f }
                                .minByOrNull { (c, _, _) -> hypot(c.x - at.x, c.y - at.y) }
                                ?.let { onPick(it.third) }
                        }
                    }
            ) {
                val ox = size.width / 2f
                val oy = size.height / 2f - 4.dp.toPx()
                val ring = 68.dp.toPx()
                val hub = 25.dp.toPx()

                // the dashed ring
                drawCircle(
                    ink.copy(alpha = .10f), ring, Offset(ox, oy),
                    style = Stroke(
                        width = 1f,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                            floatArrayOf(2.dp.toPx(), 6.dp.toPx())
                        )
                    )
                )

                val out = ArrayList<Triple<Offset, Float, PersonSpend>>(take.size)
                take.forEachIndexed { i, p ->
                    val angle = Math.toRadians(-90.0 + 360.0 / take.size * i)
                    val px = ox + ring * cos(angle).toFloat()
                    val py = oy + ring * sin(angle).toFloat()
                    val share = sqrt(p.totalPaise.toFloat() / biggest)
                    val r = 10.dp.toPx() + share * 12.dp.toPx()
                    val c = DonutColors[i % DonutColors.size]

                    drawLine(
                        c.copy(alpha = .38f), Offset(ox, oy), Offset(px, py),
                        strokeWidth = 1.2.dp.toPx() + (p.totalPaise.toFloat() / biggest) * 4.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                    drawCircle(c.copy(alpha = .14f), r + 7.dp.toPx(), Offset(px, py))
                    drawCircle(c.copy(alpha = .92f), r, Offset(px, py))

                    // name above, amount below, nudged inward so neither runs off the card
                    val above = py <= oy
                    val lx = px.coerceIn(34.dp.toPx(), size.width - 34.dp.toPx())
                    val nameY = if (above) py - r - 26.dp.toPx() else py + r + 6.dp.toPx()
                    val amtY = if (above) py - r - 13.dp.toPx() else py + r + 19.dp.toPx()
                    val short = if (p.name.length > 11) p.name.take(10) + "\u2026" else p.name

                    centredText(measurer, short, lx, nameY, 11.5.sp.value, ink.copy(alpha = .92f), true)
                    centredText(measurer, rupees(p.totalPaise), lx, amtY, 11.sp.value, ink.copy(alpha = .55f), false)
                    out.add(Triple(Offset(px, py), r, p))
                }
                placed.items = out

                // "You" at the centre, drawn last so it sits over the links
                drawCircle(marigold.copy(alpha = .16f), hub + 8.dp.toPx(), Offset(ox, oy))
                drawCircle(marigold, hub, Offset(ox, oy))
                centredText(measurer, "You", ox, oy - 7.dp.toPx(), 12.sp.value, onMarigold, true)
            }
            Text(
                "Tap anyone to see every payment",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Canvas has no text-align, so measure first and shift left by half the width. */
private fun DrawScope.centredText(
    measurer: TextMeasurer,
    text: String,
    cx: Float,
    y: Float,
    sizeSp: Float,
    color: Color,
    bold: Boolean
) {
    val style = TextStyle(
        fontSize = sizeSp.sp, color = color,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = TextAlign.Center
    )
    val laid = measurer.measure(text, style)
    drawText(laid, topLeft = Offset(cx - laid.size.width / 2f, y))
}

/** Day of the month for a timestamp, without dragging Calendar into the draw loop. */
private fun dayOfMonth(ts: Long): Int =
    java.util.Calendar.getInstance().apply { timeInMillis = ts }.get(java.util.Calendar.DAY_OF_MONTH)
