package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.spendpulse.data.MoneyPlan
import com.spendpulse.data.Plan
import com.spendpulse.data.PlanAlloc
import com.spendpulse.data.PlanItem
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** One colour per set-aside, shared by the editor's bar, its rows and the jars. */
private val jarColors = listOf(
    Color(0xFFFF7A45), Color(0xFF9B7BFF), Color(0xFF4FE0A8),
    Color(0xFFFFB323), Color(0xFFFF4D6D), Color(0xFF6FA8F0)
)

internal class PlanRow(name: String, amount: String, val category: String? = null, val sub: String? = null) {
    var name by mutableStateOf(name)
    var amount by mutableStateOf(amount)
}

/**
 * Making or editing the plan, on a screen of its own. It opens as a circle growing out of the
 * button that was tapped; saving shows the salary being sorted into jars.
 */
@Composable
fun PlanScreen(d: Dashboard, plan: Plan, origin: Offset, onClose: () -> Unit) {
    var saved by remember { mutableStateOf<Plan?>(null) }
    val isNew = remember { plan.items.isEmpty() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // No grey scrim and no default dialog fade: the circle is the whole transition.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        val open = remember { Animatable(0f) }
        LaunchedEffect(Unit) { open.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        val tint = Pastel.GREEN.color
        Surface(
            Modifier.fillMaxSize().drawWithContent {
                val p = open.value
                val at = if (origin == Offset.Unspecified) center else origin
                val circle = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(at, (hypot(size.width, size.height) * p).coerceAtLeast(1f)))
                }
                clipPath(circle) {
                    this@drawWithContent.drawContent()
                    if (p < 1f) drawRect(tint, alpha = 1f - p)
                }
            },
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                val result = saved
                if (result == null) PlanForm(d, plan, isNew, onClose) { new ->
                    MoneyPlan.save(new)
                    // With nothing set aside or no income there is nothing to sort, so just go back.
                    if (planSummary(d, new) == null) onClose() else saved = new
                } else PlanSaved(d, result, onClose)
            }
        }
    }
}

/** Fades and lifts into place, a step after the one before. */
@Composable
private fun Modifier.rise(delayMs: Int): Modifier {
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) { v.animateTo(1f, tween(420, delayMs, FastOutSlowInEasing)) }
    return graphicsLayer {
        alpha = v.value
        translationY = (1f - v.value) * 26.dp.toPx()
    }
}

@Composable
private fun PlanForm(d: Dashboard, plan: Plan, isNew: Boolean, onClose: () -> Unit, onSave: (Plan) -> Unit) {
    var income by remember { mutableStateOf(if (plan.incomePaise > 0) (plan.incomePaise / 100).toString() else "") }
    val rows = remember { mutableStateListOf<PlanRow>().apply {
        addAll(plan.items.map { PlanRow(it.name, (it.paise / 100).toString(), it.category, it.sub) })
    } }
    var picking by remember { mutableStateOf(false) }
    if (picking) PlanCategoryPicker(rows, { c, sub -> rows.add(PlanRow(PlanAlloc.nameOf(c, sub), "", c, sub)); picking = false }) { picking = false }
    val presets = listOf("Rent", "Send home", "Savings / SIP", "EMI", "School fees", "Insurance")

    val typedIncome = (income.toLongOrNull() ?: 0L) * 100
    val base = if (typedIncome > 0) typedIncome else d.income
    val aside = rows.sumOf { (it.amount.toLongOrNull() ?: 0L) * 100 }
    val ready = rows.any { it.name.isNotBlank() && (it.amount.toLongOrNull() ?: 0L) > 0 }

    // Two small beats on the button the first time the plan has something worth saving.
    val beat = remember { Animatable(1f) }
    LaunchedEffect(ready) {
        if (ready) repeat(2) {
            beat.animateTo(1.04f, tween(220))
            beat.animateTo(1f, tween(220))
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.padding(top = 10.dp, bottom = 12.dp).rise(250), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClose) { Text("\u2190", fontSize = 20.sp) }
            Spacer(Modifier.width(12.dp))
            Text(if (isNew) "Make my plan" else "Edit my plan", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().rise(330)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when { base <= 0 -> "Set aside"; aside > base -> "More than your income"; else -> "Left after setting aside" },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            rupees(rolling(if (base > 0) abs(base - aside) else aside)),
                            fontSize = 34.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    ArtView(Art.COINS, Modifier.size(78.dp), delayMs = 500)
                }
                SplitBar(rows.map { (it.amount.toLongOrNull() ?: 0L) * 100 }, maxOf(base, aside))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                income, { income = it.filter(Char::isDigit) }, Modifier.fillMaxWidth().rise(410), shape = RoundedCornerShape(18.dp),
                label = { Text("Monthly income (\u20b9)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = { Text(if (d.income > 0) "Leave empty to use ${rupees(d.income)} received" else "e.g. 65000") }
            )
            Text(
                "Set aside first", style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 16.dp).rise(490)
            )
            rows.forEachIndexed { i, row ->
                if (row.category == null) key(row) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).rise(0).clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                        Arrangement.spacedBy(6.dp), Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(8.dp).height(34.dp).clip(CircleShape).background(jarColors[i % jarColors.size]))
                        OutlinedTextField(
                            row.name, { row.name = it }, Modifier.weight(1.3f), singleLine = true,
                            shape = RoundedCornerShape(14.dp), placeholder = { Text("Name") }
                        )
                        OutlinedTextField(
                            row.amount, { row.amount = it.filter(Char::isDigit) }, Modifier.weight(1f), singleLine = true,
                            shape = RoundedCornerShape(14.dp), placeholder = { Text("\u20b9") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        TextButton({ rows.remove(row) }) { Text("\u2715") }
                    }
                }
            }
            Column(Modifier.rise(570).padding(top = 8.dp, bottom = 12.dp)) {
                Text("Add", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                presets.filter { p -> rows.none { it.name.equals(p, true) } }.chunked(3).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.forEach { p ->
                            AssistChip(
                                onClick = { rows.add(PlanRow(p, "")) }, modifier = Modifier.bouncy(),
                                label = { Text(p, fontSize = 12.sp) }, shape = CircleShape
                            )
                        }
                    }
                }
                AssistChip(onClick = { rows.add(PlanRow("", "")) }, label = { Text("+ Other", fontSize = 12.sp) }, shape = CircleShape)
            }
            Text("Set aside by category", style = MaterialTheme.typography.labelLarge)
            PlanCategoryRows(rows)
            FilledTonalButton({ picking = true }, Modifier.fillMaxWidth().padding(vertical = 12.dp), shape = CircleShape) {
                Text("+ Add category / sub category")
            }
        }
        Button(
            {
                val items = rows.mapNotNull { r ->
                    val amount = r.amount.toLongOrNull() ?: return@mapNotNull null
                    if (r.name.isBlank() || amount <= 0) null
                    else PlanItem(if (r.category == null) r.name.trim().take(30) else r.name, amount * 100, r.category, r.sub)
                }.sortedBy { it.category == null }.distinctBy { it.name.lowercase() }
                onSave(plan.copy(incomePaise = (income.toLongOrNull() ?: 0L) * 100, items = items))
            },
            Modifier.fillMaxWidth().padding(vertical = 12.dp).height(54.dp).rise(650)
                .graphicsLayer { scaleX = beat.value; scaleY = beat.value },
            shape = CircleShape
        ) { Text("Save my plan", fontWeight = FontWeight.Medium) }
    }
}

/** The income as one bar, a coloured slice growing for each amount set aside. */
@Composable
private fun SplitBar(amounts: List<Long>, whole: Long) {
    val shares = List(amounts.size) { i ->
        animateFloatAsState(
            if (whole > 0) amounts[i].toFloat() / whole else 0f,
            spring(dampingRatio = .8f, stiffness = Spring.StiffnessLow), label = "slice"
        ).value
    }
    val track = MaterialTheme.colorScheme.background.copy(alpha = .7f)
    Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(14.dp).clip(CircleShape)) {
        drawRect(track)
        var x = 0f
        shares.forEachIndexed { i, share ->
            val w = size.width * share.coerceAtLeast(0f)
            if (w > 0f) drawRect(
                jarColors[i % jarColors.size], Offset(x, 0f),
                androidx.compose.ui.geometry.Size((w - 3.dp.toPx()).coerceAtLeast(1f), size.height)
            )
            x += w
        }
    }
}

/** After saving: coins drop, the jars fill, then what is left to spend. */
@Composable
private fun PlanSaved(d: Dashboard, plan: Plan, onDone: () -> Unit) {
    val s = planSummary(d, plan) ?: return
    // One jar for each category, however many sub categories it has.
    val jars = plan.items.groupBy { it.category ?: it.name }.map { (name, list) -> PlanItem(name, list.sumOf { it.paise }) }
    val biggest = jars.maxOf { it.paise }.coerceAtLeast(1)
    val over = s.leftToSpend < 0

    val answer = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1900)
        answer.animateTo(1f, spring(dampingRatio = .55f, stiffness = Spring.StiffnessMediumLow))
    }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().rise(0)) {
                Text(
                    "PLAN SAVED", Modifier.fillMaxWidth(), fontSize = 12.sp, letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center
                )
                Text(
                    rupees(s.income), Modifier.fillMaxWidth(), fontSize = 40.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                )
                Text(
                    "income, sorted into jars", Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
                )
            }
            jars.chunked(3).forEachIndexed { line, items ->
                FallingCoins(items.size, 300 + line * 450)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    items.forEachIndexed { i, item ->
                        val n = line * 3 + i
                        Jar(
                            item, jarColors[n % jarColors.size], .85f * item.paise / biggest,
                            200 + n * 100, Modifier.weight(1f)
                        )
                    }
                    repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(vertical = 18.dp)
                    .graphicsLayer {
                        alpha = answer.value.coerceIn(0f, 1f)
                        scaleX = .5f + .5f * answer.value
                        scaleY = .5f + .5f * answer.value
                    }
                    .clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primary).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val ink = MaterialTheme.colorScheme.onPrimary
                Text(if (over) "Over your plan by" else "Left to spend", color = ink, style = MaterialTheme.typography.bodySmall)
                Text(rupees(abs(s.leftToSpend)), color = ink, fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                if (d.isCurrentMonth && !over) Text(
                    "${rupees(s.leftToSpend / d.daysLeft.coerceAtLeast(1))} a day for the next ${d.daysLeft} " +
                        (if (d.daysLeft == 1) "day" else "days"),
                    color = ink, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Button(onDone, Modifier.fillMaxWidth().height(54.dp), shape = CircleShape) {
            Text("Done", fontWeight = FontWeight.Medium)
        }
    }
}

/** One coin over each jar in the row below, falling one after another. */
@Composable
private fun FallingCoins(count: Int, delayMs: Int) {
    val coins = List(count) { remember { Animatable(0f) } }
    LaunchedEffect(Unit) {
        coins.forEachIndexed { i, c ->
            launch { c.animateTo(1f, tween(800, delayMs + i * 180, FastOutLinearInEasing)) }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(58.dp)) {
        val gap = 12.dp.toPx()
        val column = (size.width - gap * 2) / 3
        val r = 12.dp.toPx()
        coins.forEachIndexed { i, c ->
            val p = c.value
            if (p > 0f && p < 1f) {
                val at = Offset(i * (column + gap) + column / 2, r + (size.height - r * 2) * p)
                val fade = ((1f - p) * 4f).coerceAtMost(1f)
                drawCircle(Color(0xFFFFB323), r, at, alpha = fade)
                drawCircle(Color(0xFFC98A0C), r, at, alpha = fade, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Jar(item: PlanItem, color: Color, level: Float, delayMs: Int, modifier: Modifier) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fill.animateTo(level, tween(1000, delayMs + 700, FastOutSlowInEasing)) }
    val ink = MaterialTheme.colorScheme.onBackground
    val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 28.dp, bottomEnd = 28.dp)
    Column(modifier.rise(delayMs), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(68.dp).height(12.dp).clip(CircleShape).background(ink))
        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(116.dp).border(3.dp, ink, shape).clip(shape), Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(fill.value.coerceIn(0f, 1f)).background(color))
        }
        Text(item.name, Modifier.padding(top = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(rupees(item.paise), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
