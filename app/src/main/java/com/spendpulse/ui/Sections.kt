package com.spendpulse.ui

import com.spendpulse.parser.TxnParser
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.unit.Dp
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
    // Shown even with nothing to list, so the card does not look like it went missing.
    if (list.isEmpty()) {
        PastelCard(Pastel.PINK, Modifier.fillMaxWidth().enter()) {
            Text("Taken by your bank this year", style = MaterialTheme.typography.titleSmall)
            Text(rupees2(0), fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "No fees or penalties found in your bank messages this year.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        return
    }
    val total = list.sumOf { it.amountPaise }
    val byKind = list.groupBy { it.merchant.substringAfter("\u00b7").trim().ifEmpty { "Other" } }
        .map { (k, l) -> Triple(k, l.size, l.sumOf { it.amountPaise }) }
        .sortedByDescending { it.third }
    val sweep = grow(200)
    PastelCard(Pastel.PINK, Modifier.fillMaxWidth().enter().pressable { vm.query.value = TxnParser.CHARGE_PREFIX; onSeeAll() }) {
        Text("Taken by your bank this year", style = MaterialTheme.typography.titleSmall)
        Text(rupees2(total), fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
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
                    Text(rupees2(sum), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        chargeTip(byKind.first().first)?.let { Text("\uD83D\uDCA1 $it", style = MaterialTheme.typography.bodySmall) }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("See all bank charges", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleSmall)
            ArrowMark(size = 26.dp)
        }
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
        if (monthly > 0) Text(rupees(rolling(monthly)) + " a month", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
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
                    Text("${rupees(e.monthlyPaise)}/mo", fontWeight = FontWeight.SemiBold)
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
            Box(Modifier.enter(i)) {
                TxnLine(t, showDivider = i > 0, recurring = subs.contains(t.merchant), onClick = { onOpen(t.id) })
            }
        } }
    }
}

/**
 * Where most money went: the top five circle a centre that names one of them at a time.
 * Tapping a merchant, in the ring or the list, keeps it in the centre and shows its payments;
 * one with a single payment goes straight to that payment.
 */
@Composable
fun TopMerchants(txns: List<Txn>, onOpen: (Long) -> Unit) {
    val names = LocalPayeeNames.current
    val groups = remember(txns, names) { com.spendpulse.data.Payee.top(txns, names) }
    if (groups.isEmpty()) return
    val items = groups.map { (name, list) -> name to list.sumOf { it.amountPaise } }
    val spent = groups.map { it.second }
    val filing = remember(groups) { groups.map { com.spendpulse.data.Payee.usualFiling(it.second) } }
    var selected by remember(items) { mutableIntStateOf(0) }
    var picked by remember(items) { mutableStateOf(false) }
    // One round, then it rests on the biggest so the figures can be read.
    LaunchedEffect(items, picked) {
        if (picked || items.size < 2) return@LaunchedEffect
        for (i in 1..items.size) {
            kotlinx.coroutines.delay(2_000)
            selected = i % items.size
        }
    }
    // The payments themselves, not the merchant's place in the list: naming one of them can move it.
    var shown by remember { mutableStateOf<Pair<String, Set<Long>>?>(null) }
    fun choose(i: Int) {
        selected = i
        picked = true
        val list = spent.getOrNull(i).orEmpty()
        if (list.size == 1) onOpen(list.first().id)
        else if (list.isNotEmpty()) shown = items[i].first to list.map { it.id }.toSet()
    }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { turn.animateTo(360f, tween(items.size * 2_000, easing = LinearEasing)) }
    val up = grow(1f, 900)
    val tones = listOf(Pastel.LILAC, Pastel.YELLOW, Pastel.PEACH, Pastel.PINK, Pastel.BLUE)
    val ring = Pastel.GREEN.color

    Column(Modifier.fillMaxWidth().enter()) {
        Text("Top merchants", style = MaterialTheme.typography.titleMedium)
        Box(Modifier.fillMaxWidth().height(330.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(300.dp).graphicsLayer { scaleX = up; scaleY = up }.background(ring.copy(alpha = .18f), CircleShape))
            Box(Modifier.size(216.dp).graphicsLayer { scaleX = up; scaleY = up }.background(ring.copy(alpha = .34f), CircleShape))
            val (name, value) = items[selected.coerceIn(0, items.lastIndex)]
            val count = spent.getOrNull(selected)?.size ?: 0
            Column(
                Modifier.size(156.dp).graphicsLayer { scaleX = up; scaleY = up }.clip(CircleShape).background(ring)
                    .clickable(onClickLabel = "Show payments") { choose(selected.coerceIn(0, items.lastIndex)) }.padding(12.dp),
                Arrangement.Center, Alignment.CenterHorizontally
            ) {
                Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(rupees(value), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(if (count == 1) "1 payment" else "$count payments", style = MaterialTheme.typography.labelSmall)
            }
            items.forEachIndexed { i, (merchant, _) ->
                val on = i == selected
                val size by animateDpAsState(if (on) 70.dp else 54.dp, spring(dampingRatio = .5f), label = "size")
                Box(
                    Modifier
                        // Placed in the layout step, so the turning does not redraw the whole card.
                        .offset {
                            val a = Math.toRadians((turn.value + i * 360f / items.size - 90f).toDouble())
                            val r = 129.dp.toPx() * up
                            IntOffset((r * kotlin.math.cos(a)).roundToInt(), (r * kotlin.math.sin(a)).roundToInt())
                        }
                        .size(size).graphicsLayer { scaleX = up; scaleY = up }.clip(CircleShape).background(tones[i % tones.size].color)
                        .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .clickable(onClickLabel = merchant) { choose(i) },
                    contentAlignment = Alignment.Center
                ) {
                    filing.getOrNull(i)?.let { (category, sub) -> FilingMark(category, sub, size * .62f) }
                }
            }
        }
        items.forEachIndexed { i, (name, value) ->
            val on = i == selected
            val back by animateColorAsState(if (on) tones[i % tones.size].color else Color.Transparent, label = "row")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(back)
                    .clickable { choose(i) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                filing.getOrNull(i)?.let { (category, sub) -> FilingMark(category, sub, 28.dp) }
                Spacer(Modifier.width(10.dp))
                Text(
                    "${i + 1}. $name", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                )
                Text(rupees(value), fontWeight = FontWeight.SemiBold)
            }
        }
    }
    shown?.let { (name, ids) ->
        MerchantPayments(name, txns.filter { it.id in ids }.sortedByDescending { it.timestamp }, onOpen) { shown = null }
    }
}

/** The sub-category's icon where there is one, else the category's. Only an unfiled payee keeps the receipt. */
@Composable
private fun FilingMark(category: String, sub: String?, size: Dp) {
    val info = categoryInfo(category)
    val match = info.subs.firstOrNull { it.name == sub }
    when {
        match != null -> SubMark(category, match, size)
        // Many categories have no picture of their own; their icon says more than a receipt.
        category != "Other" && artFor(category) == Art.RECEIPT -> Box(
            Modifier.size(size).clip(CircleShape).background(Color(info.color)), contentAlignment = Alignment.Center
        ) { Icon(info.icon, category, Modifier.size(size * .56f), tint = Color.White) }
        else -> ArtView(artFor(category), Modifier.size(size), float = false)
    }
}

/** Every payment behind one top merchant. Tapping one opens its details over this list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MerchantPayments(name: String, list: List<Txn>, onOpen: (Long) -> Unit, onDismiss: () -> Unit) {
    // The last one was deleted from its details.
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            item {
                Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    rupees(list.filterNot { it.excluded }.sumOf { it.amountPaise }) + " \u00b7 " +
                        if (list.size == 1) "1 payment" else "${list.size} payments",
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                TxnLine(t, showDivider = i > 0, onClick = { onOpen(t.id) })
            }
        }
    }
}
