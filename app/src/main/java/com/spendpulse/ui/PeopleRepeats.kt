package com.spendpulse.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Who you paid: a row of faces that pop in, then a bar for each. Tap anyone for their payments. */
@Composable
fun PeopleOrbit(people: List<PersonSpend>, onPick: (PersonSpend) -> Unit) {
    if (people.isEmpty()) return
    val take = people.take(6)
    val biggest = take.maxOf { it.totalPaise }.coerceAtLeast(1L)
    PastelCard(Pastel.LILAC, Modifier.fillMaxWidth().enter()) {
        Text("Sent to people", style = MaterialTheme.typography.titleSmall)
        Text(rupees(rolling(people.sumOf { it.totalPaise })), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            take.forEachIndexed { i, p ->
                var go by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(i * 100L); go = true }
                val pop by animateFloatAsState(
                    if (go) 1f else 0f, spring(dampingRatio = .4f, stiffness = Spring.StiffnessLow), label = "face"
                )
                Column(
                    Modifier.width(62.dp).graphicsLayer { scaleX = pop; scaleY = pop }.pressable { onPick(p) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(56.dp).background(DonutColors[i % DonutColors.size], CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Text(p.name.take(1).uppercase(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
                    Text(p.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
        take.forEachIndexed { i, p ->
            Column(Modifier.fillMaxWidth().enter(i + 1).pressable { onPick(p) }.padding(top = 12.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(
                        p.name + " · " + (if (p.count == 1) "1 payment" else "${p.count} payments"),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(rupees(p.totalPaise), style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(4.dp))
                FillBar(p.totalPaise.toFloat() / biggest, DonutColors[i % DonutColors.size])
            }
        }
    }
}

/** Monthly charges, each with a ring that fills as its day comes closer. */
@Composable
fun RepeatsCard(items: List<Recurring>, onPick: (Recurring) -> Unit) {
    if (items.isEmpty()) return
    val now = java.util.Calendar.getInstance()
    val today = now.get(java.util.Calendar.DAY_OF_MONTH)
    val length = now.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    fun wait(day: Int) = (day.coerceAtMost(length) - today).let { if (it < 0) it + length else it }
    // A long list stays short: the three due soonest, the rest one tap away.
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sorted = items.sortedBy { wait(it.day) }
    val shown = if (expanded) sorted else sorted.take(3)
    val soon = sorted.count { wait(it.day) <= 7 }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = .5f), label = "arrow")
    PastelCard(Pastel.YELLOW, Modifier.fillMaxWidth().enter().animateContentSize(spring(dampingRatio = .75f, stiffness = Spring.StiffnessMediumLow))) {
        Text("Repeats every month", style = MaterialTheme.typography.titleSmall)
        Text(rupees(rolling(items.sumOf { it.amountPaise })) + " a month", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text("${items.size} payments · $soon due in 7 days", style = MaterialTheme.typography.bodySmall)
        shown.forEachIndexed { i, r -> key(r.merchant) {
            val days = wait(r.day)
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).enter(if (i < 3) i + 1 else i - 2).pressable { onPick(r) }
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.background.copy(alpha = .65f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DueRing(days, length, if (i < 3) i else i - 3)
                Column(Modifier.weight(1f)) {
                    Text(r.merchant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (days) { 0 -> "Due today"; 1 -> "Due tomorrow"; else -> "In $days days" },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (days <= 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(rupees(r.amountPaise), fontWeight = FontWeight.ExtraBold)
            }
        } }
        if (sorted.size > 3) Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).pressable { expanded = !expanded }
                .clip(CircleShape).background(MaterialTheme.colorScheme.onSurface).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            val on = MaterialTheme.colorScheme.background
            Text(if (expanded) "Show less" else "Show all ${sorted.size}", style = MaterialTheme.typography.titleSmall, color = on)
            ArrowMark(Modifier.padding(start = 8.dp), size = 22.dp, turn = turn, arrow = Arrow.OPEN, onInk = true)
        }
    }
}

@Composable
private fun DueRing(days: Int, length: Int, index: Int) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(index * 120L); go = true }
    val sweep by animateFloatAsState(
        if (go) 360f * (1f - days.toFloat() / length) else 0f, tween(1100, easing = FastOutSlowInEasing), label = "ring"
    )
    val ink = MaterialTheme.colorScheme.onSurface
    val hot = if (days <= 3) MaterialTheme.colorScheme.error else ink
    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val line = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
            drawArc(ink.copy(alpha = .12f), 0f, 360f, false, style = line)
            drawArc(hot, -90f, sweep, false, style = line)
        }
        Text("$days", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}
