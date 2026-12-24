@file:OptIn(ExperimentalMaterial3Api::class)

package com.spendpulse.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spendpulse.data.SUB_BUDGET
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Check

/**
 * Set or change one monthly budget. [key] is a category name, "Total" for the whole month,
 * or a sub-category key from [subBudgetKey].
 * Everything animates in once as the page opens, then rests.
 */
@Composable
internal fun BudgetScreen(
    key: String,
    spent: Long,
    limit: Long?,
    daysLeft: Int,          // 0 for a month that is over
    parentLimit: Long?,     // for a sub-category: its category's budget
    siblings: Map<String, Long>,   // and the budgets of the other sub-categories
    onSave: (Double) -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit
) {
    val total = key == "Total"
    val subName = key.substringAfter(SUB_BUDGET, "").ifEmpty { null }
    val info = if (total) null else categoryInfo(key.substringBefore(SUB_BUDGET))
    val tint = info?.let { Color(it.color) } ?: Color(0xFF2E8A62)
    val icon = info?.subs?.firstOrNull { it.name == subName }?.icon ?: info?.icon ?: Icons.Filled.AccountBalanceWallet

    var text by remember { mutableStateOf(limit?.let { (it / 100).toString() } ?: "") }
    var saved by remember { mutableStateOf(false) }
    val amount = (text.toLongOrNull() ?: 0L) * 100
    val over = amount > 0 && spent > amount
    val cat = key.substringBefore(SUB_BUDGET)
    val accent by animateColorAsState(if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, label = "accent")

    // The ring draws itself on opening, then follows the amount being typed.
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val part by animateFloatAsState(
        if (go && amount > 0) (spent.toFloat() / amount).coerceIn(0f, 1f) else 0f,
        spring(dampingRatio = .75f, stiffness = Spring.StiffnessLow), label = "part"
    )

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClose) { Icon(Icons.Filled.Close, "Close") }
                        Column {
                            Text(if (total) "Overall budget" else "${subName ?: key} budget", style = MaterialTheme.typography.titleLarge)
                            if (subName != null) Text("in ${key.substringBefore(SUB_BUDGET)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Rise(0) {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                                    .background(pastelFor(cat).color).sheen().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f)
                                Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
                                    Canvas(Modifier.fillMaxSize()) {
                                        val line = 14.dp.toPx()
                                        val at = Offset(line / 2, line / 2)
                                        val box = Size(size.width - line, size.height - line)
                                        drawArc(track, 0f, 360f, false, at, box, style = Stroke(line))
                                        val angle = 360f * part.coerceIn(0f, 1f)
                                        if (angle > 0f) drawArc(accent, -90f, angle, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
                                    }
                                    ArtView(artFor(cat), Modifier.size(104.dp))
                                    // The category's (or sub-category's) own mark, as on the Budget tab.
                                    Box(
                                        Modifier.align(Alignment.BottomEnd).size(46.dp).pop().clip(CircleShape).background(tint),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(icon, null, Modifier.size(25.dp), tint = Color.White) }
                                }
                                Text(
                                    rupees(rolling(spent)), Modifier.padding(top = 12.dp),
                                    fontSize = 30.sp, fontWeight = FontWeight.ExtraBold
                                )
                                Text("spent this month", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    when {
                                        amount <= 0 -> "Type an amount to see what is left"
                                        over -> "${rupees(spent - amount)} over this budget"
                                        daysLeft > 0 -> "${rupees(amount - spent)} left \u00b7 ${rupees((amount - spent) / daysLeft)} a day"
                                        else -> "${rupees(amount - spent)} left"
                                    },
                                    Modifier.padding(top = 10.dp), color = accent,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                        if (subName != null) Rise(1) {
                            SubPlanCard(cat, subName, amount, parentLimit, siblings)
                        }
                        Rise(2) {
                            OutlinedTextField(
                                text, { text = it.filter(Char::isDigit).take(9) }, Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp), singleLine = true,
                                textStyle = MaterialTheme.typography.headlineSmall,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                prefix = { Text("\u20b9 ") },
                                label = { Text("Monthly budget") }
                            )
                        }
                        Rise(3) {
                            Text("Quick pick", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                            listOf(listOf(1000L, 3000L, 5000L), listOf(10000L, 20000L, 50000L)).forEach { line ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    line.forEach { r ->
                                        FilterChip(
                                            selected = amount == r * 100, onClick = { text = r.toString() },
                                            label = {
                                                Text("\u20b9" + indianGroup(r), Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                            },
                                            modifier = Modifier.weight(1f).bouncy(), shape = CircleShape
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(
                            { saved = true; onSave(amount / 100.0) },
                            Modifier.fillMaxWidth().height(54.dp).bouncy(),
                            enabled = !saved && amount > 0, shape = CircleShape
                        ) { Text(if (limit == null) "Set budget" else "Save budget", fontWeight = FontWeight.ExtraBold) }
                        if (limit != null) TextButton({ onRemove(); onClose() }, enabled = !saved) { Text("Remove budget") }
                    }
                }
                if (saved) SavedBurst(onClose)
            }
        }
    }
}

/**
 * Where this sub-category's budget sits inside its category's: one bar shared between all of
 * them, which re-divides as the amount is typed.
 */
@Composable
private fun SubPlanCard(category: String, name: String, amount: Long, parentLimit: Long?, siblings: Map<String, Long>) {
    val info = categoryInfo(category)
    val tint = Color(info.color)
    val planned = amount + siblings.values.sum()
    val whole = maxOf(parentLimit ?: 0L, planned).coerceAtLeast(1L)
    val over = parentLimit != null && planned > parentLimit
    // This one in the category's full colour, the others in paler steps of it.
    val parts = listOf(Triple(name, amount, tint)) + siblings.entries.mapIndexed { i, e ->
        Triple(e.key, e.value, tint.copy(alpha = (.62f - i * .12f).coerceAtLeast(.22f)))
    }
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(18.dp)
    ) {
        Text("$category plan".uppercase(), fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
        Text(
            when {
                parentLimit == null -> "${rupees(planned)} planned"
                over -> "${rupees(planned - parentLimit)} more than the $category budget"
                else -> "${rupees(parentLimit - planned)} still free of ${rupees(parentLimit)}"
            },
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        var full by remember { mutableIntStateOf(0) }
        Row(
            Modifier.padding(vertical = 12.dp).fillMaxWidth().height(18.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
                .onSizeChanged { full = it.width }
        ) {
            parts.forEach { (label, paise, color) ->
                key(label) {
                    val share by animateFloatAsState(
                        if (go) paise.toFloat() / whole else 0f,
                        spring(dampingRatio = .75f, stiffness = Spring.StiffnessLow), label = "share"
                    )
                    val width = share.coerceIn(0f, 1f)
                    if (width > .001f) Box(Modifier.layout { measurable, constraints ->
                        val px = (constraints.maxWidth.takeIf { it != Constraints.Infinity } ?: 0)
                        val w = (full * width).toInt().coerceAtMost(px)
                        val placed = measurable.measure(Constraints.fixed(w, constraints.maxHeight))
                        layout(w, constraints.maxHeight) { placed.place(0, 0) }
                    }.background(color))
                }
            }
        }
        parts.forEach { (label, paise, color) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                Text(label, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                Text(rupees(paise), fontWeight = FontWeight.ExtraBold)
            }
        }
        if (parentLimit == null) Text(
            "Set a budget for $category to see what is still free.",
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A tick with confetti, then the page closes by itself. */
@Composable
private fun SavedBurst(onDone: () -> Unit) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessMediumLow))
        delay(600)
        onDone()
    }
    Box(contentAlignment = Alignment.Center) {
        Confetti()
        Box(
            Modifier.size(96.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                .clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Check, "Saved", Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}
