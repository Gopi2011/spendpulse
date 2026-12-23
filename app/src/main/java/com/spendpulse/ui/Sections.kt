package com.spendpulse.ui

import com.spendpulse.parser.TxnParser
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.EmiMath
import com.spendpulse.data.Txn
import java.util.Calendar

/** 0 to 1 once, after a delay. */
@Composable
private fun grow(delayMs: Int = 0): Float {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val v by animateFloatAsState(if (go) 1f else 0f, tween(800, delayMs, FastOutSlowInEasing), label = "grow")
    return v
}

@Composable
private fun SoftRow(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = .65f)).padding(12.dp),
        content = content
    )
}

/** Fees and penalties: one split bar that sweeps in, then each kind. */
@Composable
fun BankChargesCard(vm: MainViewModel, onSeeAll: () -> Unit) {
    val list by vm.bankCharges.collectAsStateWithLifecycle()
    if (list.isEmpty()) return
    val total = list.sumOf { it.amountPaise }
    val byKind = list.groupBy { it.merchant.substringAfter("\u00b7").trim().ifEmpty { "Other" } }
        .map { (k, l) -> Triple(k, l.size, l.sumOf { it.amountPaise }) }
        .sortedByDescending { it.third }
    val sweep = grow(200)
    PastelCard(Pastel.PINK, Modifier.fillMaxWidth().enter().pressable { vm.query.value = TxnParser.CHARGE_PREFIX; onSeeAll() }) {
        Text("Taken by your bank this year", style = MaterialTheme.typography.titleSmall)
        Text(rupees2(total), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Text("in fees and penalties, not things you bought", style = MaterialTheme.typography.bodySmall)
        Row(
            Modifier.padding(vertical = 12.dp).fillMaxWidth(sweep.coerceAtLeast(.01f)).height(16.dp).clip(CircleShape),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            byKind.forEachIndexed { i, (_, _, sum) ->
                Box(Modifier.weight(sum.coerceAtLeast(1L).toFloat()).fillMaxHeight().background(DonutColors[i % DonutColors.size]))
            }
        }
        byKind.forEachIndexed { i, (kind, n, sum) ->
            SoftRow(Modifier.padding(bottom = 8.dp).enter(i + 1)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(DonutColors[i % DonutColors.size], CircleShape))
                    Text("$kind  \u00d7 $n", Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(rupees2(sum), fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        chargeTip(byKind.first().first)?.let { Text("\uD83D\uDCA1 $it", style = MaterialTheme.typography.bodySmall) }
        Text("See all bank charges \u2192", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
    }
}

/** Each EMI as a row of steps, one per month, lighting up in turn. */
@Composable
fun EmisCard(vm: MainViewModel, d: Dashboard) {
    val emis by vm.emis.collectAsStateWithLifecycle()
    if (emis.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val cal = Calendar.getInstance()
    val nowY = cal.get(Calendar.YEAR); val nowMo = cal.get(Calendar.MONTH)
    val monthly = emis.filter { EmiMath.elapsed(it.startYear, it.startMonth, it.months, nowY, nowMo) in 1..it.months }
        .sumOf { it.monthlyPaise }
    val shown = if (expanded) emis else emis.take(3)

    PastelCard(Pastel.BLUE, Modifier.fillMaxWidth().enter().animateContentSize(spring(dampingRatio = .75f, stiffness = Spring.StiffnessMediumLow))) {
        Text("EMIs running", style = MaterialTheme.typography.titleSmall)
        if (monthly > 0) Text(rupees(rolling(monthly)) + " a month", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        shown.forEach { e -> key(e) {
            val done = EmiMath.elapsed(e.startYear, e.startMonth, e.months, nowY, nowMo)
            val left = (e.months - done).coerceAtLeast(0)
            val next = if (left > 0) {
                val c = Calendar.getInstance().apply { set(e.startYear, e.startMonth, 1); add(Calendar.MONTH, done) }
                " \u00b7 next in " + java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(c.time)
            } else ""
            val lit = grow(250) * done
            SoftRow(Modifier.padding(top = 10.dp).enter(1)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(e.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${rupees(e.monthlyPaise)}/mo", fontWeight = FontWeight.ExtraBold)
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(e.months.coerceIn(1, 24)) { m ->
                        // Longer plans share the 24 steps between their months.
                        val on = m < lit * e.months.coerceIn(1, 24) / e.months.coerceAtLeast(1)
                        Box(
                            Modifier.weight(1f).height(10.dp).clip(CircleShape).background(
                                if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .12f)
                            )
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(
                        if (left > 0) "Paid $done of ${e.months} \u00b7 $left left$next" else "Finished \u2713",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelMedium
                    )
                    TextButton({ vm.cancelEmi(e) }) { Text("Remove", style = MaterialTheme.typography.labelMedium) }
                }
            }
        } }
        if (emis.size > 3) TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(if (expanded) "Show less" else "Show all ${emis.size}")
        }
        Text("Each EMI adds its monthly share to this month, so your total stays real.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall)
    }
}

/** The newest payments as a clean list, sliding in one after another. */
@Composable
fun RecentCard(items: List<Txn>, subs: List<String>, onOpen: (Long) -> Unit, onSeeAll: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Recent activity", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onSeeAll) { Text("See all") }
        }
        if (items.isEmpty()) Text("Nothing here yet", style = MaterialTheme.typography.bodyMedium)
        items.forEachIndexed { i, t -> key(t.id) {
            val inPlace = grow(i * 110)
            Box(Modifier.graphicsLayer {
                translationX = (1f - inPlace) * size.width
                alpha = inPlace
            }) {
                TxnLine(t, showDivider = i > 0, recurring = subs.contains(t.merchant), onClick = { onOpen(t.id) })
            }
        } }
    }
}

/** Where most money went: the top three on a podium that rises, the rest listed under it. */
@Composable
fun TopMerchants(items: List<Pair<String, Long>>) {
    if (items.isEmpty()) return
    PastelCard(Pastel.PEACH, Modifier.fillMaxWidth().enter()) {
        Text("Top merchants", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            listOf(1, 0, 2).filter { it < items.size }.forEach { rank ->
                val (name, value) = items[rank]
                val up = grow(300 + rank * 180)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Text(rupees(value), style = MaterialTheme.typography.titleSmall)
                    Box(
                        Modifier.padding(top = 4.dp).fillMaxWidth().height(listOf(112, 82, 60)[rank].dp)
                            .graphicsLayer { scaleY = up; transformOrigin = TransformOrigin(.5f, 1f) }
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                            .background(DonutColors[rank % DonutColors.size]),
                        contentAlignment = Alignment.Center
                    ) { Text("${rank + 1}", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
                }
            }
        }
        items.drop(3).forEachIndexed { i, (name, value) ->
            SoftRow(Modifier.padding(top = 8.dp).enter(i + 1)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("${i + 4}. $name", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rupees(value), fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
