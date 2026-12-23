@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.spendpulse.ui

import android.app.DatePickerDialog
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val editorDay = DateTimeFormatter.ofPattern("d MMM yyyy")

/** Each block fades up into place, one after another. Up and down only, never sideways. */
@Composable
private fun Rise(index: Int, content: @Composable ColumnScope.() -> Unit) {
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(90L + index * 70L)
        v.animateTo(1f, spring(dampingRatio = .7f, stiffness = Spring.StiffnessLow))
    }
    Column(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = v.value.coerceIn(0f, 1f)
            translationY = (1f - v.value) * 36.dp.toPx()
        },
        content = content
    )
}

/** One choice in a two-way switch; the chosen one fills and grows a little. */
@Composable
private fun Segment(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, tween(300), label = "segBack")
    val ink by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, tween(300), label = "segInk")
    val scale by animateFloatAsState(if (on) 1f else .94f, spring(dampingRatio = .45f), label = "segScale")
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.pressable(onClick)
            .clip(CircleShape).background(back).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = ink, fontWeight = FontWeight.ExtraBold) }
}

private val loanTypes = listOf(
    SubCategory("Bike loan", Icons.Filled.TwoWheeler),
    SubCategory("Car loan", Icons.Filled.DirectionsCar),
    SubCategory("Phone", Icons.Filled.Smartphone),
    SubCategory("Home loan", Icons.Filled.Home),
    SubCategory("Personal", Icons.Filled.Person)
)

/** A soft band of light that crosses the card every few seconds. */
@Composable
private fun Modifier.sheen(): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val light = Color.White.copy(alpha = if (dark) .08f else .5f)
    val phase by rememberInfiniteTransition(label = "sheen").animateFloat(
        -1f, 2f, infiniteRepeatable(tween(4500, easing = FastOutSlowInEasing)), label = "sheenPhase"
    )
    return drawWithContent {
        drawContent()
        val x = phase * size.width
        val band = size.width * .25f
        drawRect(Brush.linearGradient(listOf(Color.Transparent, light, Color.Transparent), Offset(x, 0f), Offset(x + band, band * .5f)))
    }
}

/** How much of the loan is paid, as a ring that springs to its new value. */
@Composable
private fun PaidRing(fraction: Float) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val f by animateFloatAsState(if (go) fraction.coerceIn(0f, 1f) else 0f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessLow), label = "ring")
    val ink = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .15f)
    Canvas(Modifier.size(72.dp)) {
        val line = 9.dp.toPx()
        val at = Offset(line / 2, line / 2)
        val box = Size(size.width - line, size.height - line)
        drawArc(track, 0f, 360f, false, at, box, style = Stroke(line))
        drawArc(ink, -90f, 360f * f.coerceIn(0f, 1f), false, at, box, style = Stroke(line, cap = StrokeCap.Round))
    }
}

/** Pieces that fly out from behind the tick and fade. */
@Composable
private fun Confetti() {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(900, easing = LinearOutSlowInEasing)) }
    Canvas(Modifier.size(240.dp)) {
        repeat(14) { i ->
            val angle = i * 2 * Math.PI / 14
            val far = size.width / 2 * t.value
            drawCircle(
                DonutColors[i % DonutColors.size], 5.dp.toPx() * (1f - .6f * t.value),
                center + Offset((kotlin.math.cos(angle) * far).toFloat(), (kotlin.math.sin(angle) * far).toFloat()),
                alpha = 1f - t.value
            )
        }
    }
}

/** Add or change an EMI or subscription. For a split purchase only the date and bank can change. */
@Composable
internal fun DueEditor(item: DueItem?, suggestion: Recurring?, startKind: DueKind, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val old = item?.due
    val today = LocalDate.now()
    val purchase = old?.fromPurchase == true
    val openEnded = old != null && !purchase && old.kind == DueKind.EMI && old.count == 0
    val start = item?.periods?.firstOrNull { !it.paid }?.date?.takeIf { old?.day != 0 }
        ?: suggestion?.let { s ->
            val thisMonth = today.withDayOfMonth(minOf(s.day, today.lengthOfMonth()))
            if (thisMonth.isBefore(today)) thisMonth.plusMonths(1) else thisMonth
        }

    var kind by remember { mutableStateOf(old?.kind ?: if (suggestion != null) DueKind.SUB else startKind) }
    var name by remember { mutableStateOf(old?.name ?: suggestion?.merchant.orEmpty()) }
    var amount by remember { mutableStateOf(((old?.paise ?: suggestion?.amountPaise)?.let { p -> if (p % 100 == 0L) "${p / 100}" else "${p / 100.0}" }).orEmpty()) }
    var date by remember { mutableStateOf(start) }
    var every by remember { mutableIntStateOf(old?.everyMonths ?: 1) }
    var months by remember { mutableStateOf(old?.count?.takeIf { it > 0 }?.toString().orEmpty()) }
    var done by remember { mutableStateOf(if (openEnded) "0" else item?.periods?.count { it.paid }?.toString() ?: "0") }
    var bank by remember { mutableStateOf(item?.bank) }
    var auto by remember { mutableStateOf(old?.autoRenew ?: true) }
    var saved by remember { mutableStateOf(false) }

    val paise = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong()
    val total = months.toIntOrNull() ?: 0
    val already = done.toIntOrNull() ?: 0
    val emi = kind == DueKind.EMI
    val monthsOk = (total in 1..600 && already in 0 until total) || (openEnded && months.isBlank())
    val ready = date != null && (purchase || (name.isNotBlank() && paise > 0 && (!emi || monthsOk)))

    fun save() {
        val next = date ?: return
        val month = DueMath.monthIndex(next)
        if (purchase && old != null) {
            DueStore.setMeta(old.id, EmiMeta(next.dayOfMonth, bank, month))
        } else {
            DueStore.put(
                Due(
                    id = old?.id ?: ("d" + java.lang.Long.toString(System.currentTimeMillis(), 36)),
                    kind = kind, name = name.trim(), paise = paise, day = next.dayOfMonth,
                    // With no total months the instalments already tracked stay where they are.
                    first = when {
                        !emi -> month
                        openEnded && total == 0 -> old?.first ?: month
                        else -> month - already
                    },
                    everyMonths = if (emi) 1 else every,
                    count = if (emi) total else 0,
                    trackFrom = month,
                    bank = if (emi) bank else null,
                    autoRenew = emi || auto,
                    cancelled = old?.cancelled ?: false,
                    cancelSoon = old?.cancelSoon ?: false
                )
            )
        }
        saved = true
    }

    ModalBottomSheet(onDismissRequest = onDone, containerColor = MaterialTheme.colorScheme.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // A tick springs in once saved, then the sheet closes.
        AnimatedContent(
            targetState = saved,
            transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = .7f)) togetherWith fadeOut(tween(150)) },
            label = "saved"
        ) { isSaved ->
            if (isSaved) {
                val pop = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    pop.animateTo(1f, spring(dampingRatio = .4f, stiffness = Spring.StiffnessLow))
                    delay(450)
                    onDone()
                }
                Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(120.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(Modifier.wrapContentSize(unbounded = true)) { Confetti() }
                        Box(
                            Modifier.size(96.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                                .clip(CircleShape).background(Pastel.GREEN.color),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Filled.Check, null, Modifier.size(52.dp)) }
                    }
                    Text("Saved", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                }
            } else Column(
                Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Rise(0) {
                    Text(
                        if (old != null) "Edit" else if (emi) "New EMI" else "New subscription",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold
                    )
                    if (old == null) Row(
                        Modifier.padding(top = 10.dp).fillMaxWidth().clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)
                    ) {
                        Segment("EMI", emi, Modifier.weight(1f)) { kind = DueKind.EMI }
                        Segment("Subscription", !emi, Modifier.weight(1f)) { kind = DueKind.SUB }
                    }
                }

                // A live picture of what is being added.
                Rise(1) {
                    val tone by animateColorAsState((if (emi) Pastel.BLUE else Pastel.LILAC).color, tween(450), label = "tone")
                    val shown = rolling(paise)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tone).sheen().animateContentSize().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val title = name.ifBlank { if (emi) "Your EMI" else "Your subscription" }
                            AnimatedContent(
                                targetState = kind to (if (emi) bank.orEmpty() else name),
                                transitionSpec = { (scaleIn(spring(dampingRatio = .5f), initialScale = .3f) + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                                label = "mark"
                            ) { (k, _) ->
                                DueMark(Due("preview", k, title, paise, 0, 0, bank = bank), bank, 56.dp)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(title, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rupees(shown), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                Text(date?.let { "Next due " + it.format(editorDay) } ?: "Pick a due date", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (emi && total > 0 && !purchase) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                val paid = already.coerceIn(0, total)
                                PaidRing(paid.toFloat() / total)
                                Column {
                                    Text("$paid of $total paid", fontWeight = FontWeight.ExtraBold)
                                    Text("${rupees(paise * (total - paid))} left, ${total - paid} months", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                if (!purchase) Rise(2) {
                    // The same services, with the same icons, as the Subscriptions category.
                    if (!emi && old == null) {
                        val info = categoryInfo("Subscriptions")
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            info.subs.filter { it.name != "Others" }.forEachIndexed { i, s ->
                                SubTile(s, brand = true, selected = name == s.name, order = i, color = Color(info.color)) { name = s.name }
                            }
                        }
                    }
                    if (emi && old == null) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            loanTypes.forEachIndexed { i, s ->
                                SubTile(s, brand = false, selected = name == s.name, order = i, color = MaterialTheme.colorScheme.onSurface) { name = s.name }
                            }
                        }
                    }
                    OutlinedTextField(
                        name, { name = it }, label = { Text(if (emi) "Name, e.g. Bike loan" else "Name, e.g. Netflix") },
                        singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text("Amount") },
                        prefix = { Text("\u20b9 ") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                        textStyle = MaterialTheme.typography.headlineSmall,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }

                Rise(3) {
                    FilledTonalButton(
                        onClick = {
                            val from = date ?: today
                            DatePickerDialog(ctx, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) }, from.year, from.monthValue - 1, from.dayOfMonth).show()
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp).bouncy()
                    ) {
                        Icon(Icons.Filled.DateRange, null)
                        Spacer(Modifier.width(8.dp))
                        Text(date?.let { "Next due: " + it.format(editorDay) } ?: "Choose next due date")
                    }
                }

                Rise(4) {
                    AnimatedContent(
                        targetState = emi,
                        transitionSpec = { (fadeIn(tween(300)) + slideInVertically { it / 5 }) togetherWith fadeOut(tween(150)) },
                        label = "kind"
                    ) { isEmi ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isEmi) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(1 to "Monthly", 3 to "Quarterly", 12 to "Yearly").forEach { (n, label) ->
                                        FilterChip(selected = every == n, onClick = { every = n }, shape = CircleShape, label = { Text(label) }, modifier = Modifier.bouncy())
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Renews automatically", Modifier.weight(1f))
                                    Switch(checked = auto, onCheckedChange = { auto = it })
                                }
                            } else {
                                if (!purchase) {
                                    Text("How many months?", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("3", "6", "9", "12", "24", "36").forEach { n ->
                                            FilterChip(selected = months == n, onClick = { months = n }, shape = CircleShape, label = { Text(n) }, modifier = Modifier.bouncy())
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            months, { v -> months = v.filter { it.isDigit() } }, label = { Text("Total months") }, singleLine = true,
                                            shape = RoundedCornerShape(18.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            done, { v -> done = v.filter { it.isDigit() } }, label = { Text("Already paid") }, singleLine = true,
                                            shape = RoundedCornerShape(18.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                Text("Bank or lender", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    lenderDomains.keys.forEach { b ->
                                        FilterChip(selected = bank == b, onClick = { bank = if (bank == b) null else b }, shape = CircleShape, label = { Text(b) }, modifier = Modifier.bouncy())
                                    }
                                }
                            }
                        }
                    }
                }

                Rise(5) {
                    val grow by animateFloatAsState(if (ready) 1f else .96f, spring(dampingRatio = .35f), label = "ready")
                    Button(
                        enabled = ready, onClick = { save() },
                        modifier = Modifier.fillMaxWidth().height(56.dp).graphicsLayer { scaleX = grow; scaleY = grow }.bouncy()
                    ) { Text("Save", fontWeight = FontWeight.ExtraBold) }
                    TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                }
            }
        }
    }
}
