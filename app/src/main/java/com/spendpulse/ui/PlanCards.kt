package com.spendpulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.MoneyPlan
import com.spendpulse.data.OwnAccounts
import com.spendpulse.data.Plan
import com.spendpulse.data.PlanItem
import com.spendpulse.data.Txn
import com.spendpulse.parser.TxnParser
import java.text.DateFormat
import java.util.Date

private val Mint = Color(0xFF4FE0A8)
private val Coral = Color(0xFFFF4D6D)
private val Orange = Color(0xFFFF7A45)
private val Iris = Color(0xFF9B7BFF)
private val Marigold = Color(0xFFFFB323)

// ───────────────────────────── Charged twice? ─────────────────────────────

/**
 * Asks about the newest likely double charge. One question at a time keeps it calm; the
 * next pair shows once this one is answered.
 */
@Composable
fun ChargedTwiceCard(vm: MainViewModel) {
    val pairs by vm.chargedTwice.collectAsStateWithLifecycle()
    val (first, second) = pairs.firstOrNull() ?: return
    val time = DateFormat.getTimeInstance(DateFormat.SHORT)
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(first.timestamp))
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Coral.copy(alpha = .12f)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Coral.copy(alpha = .4f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Charged twice?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Coral)
                Text(
                    "same payment, 2 times", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Coral,
                    modifier = Modifier.clip(CircleShape).background(Coral.copy(alpha = .16f)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text(
                "${rupees(second.amountPaise)} to ${payeeName(second)} went out twice, about a minute apart on $date.",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
            )
            // The two payments, shown identical under one coral bracket so the doubling is plain.
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(Coral))
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(first, second).forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface).padding(horizontal = 13.dp, vertical = 10.dp),
                            Arrangement.SpaceBetween, Alignment.CenterVertically
                        ) {
                            Text(time.format(Date(t.timestamp)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(payeeName(t), Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(rupees(t.amountPaise), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text(
                "If the money really left twice, ask the shop or your bank to return one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)
            )
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.keepBoth(first, second) }, Modifier.weight(1f), shape = CircleShape) {
                    Text("Both are real")
                }
                Button({ vm.dropDuplicate(second) }, Modifier.weight(1f), shape = CircleShape) {
                    Text("Count it once")
                }
            }
            if (pairs.size > 1) Text(
                "${pairs.size - 1} more to check after this one",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

// ───────────────────────────── Bank charges ─────────────────────────────

/** "₹1,180 lost to bank charges this year", broken down by kind. Hidden when there are none. */
@Composable
fun BankChargesCard(vm: MainViewModel, onSeeAll: () -> Unit) {
    val list by vm.bankCharges.collectAsStateWithLifecycle()
    if (list.isEmpty()) return
    val total = list.sumOf { it.amountPaise }
    val byKind = list.groupBy { it.merchant.substringAfter("\u00b7").trim().ifEmpty { "Other" } }
        .map { (k, l) -> Triple(k, l.size, l.sumOf { it.amountPaise }) }
        .sortedByDescending { it.third }
    val top = byKind.first().third.coerceAtLeast(1)
    Card(Modifier.fillMaxWidth().clickable { vm.query.value = TxnParser.CHARGE_PREFIX; onSeeAll() }) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "TAKEN BY YOUR BANK THIS YEAR", fontSize = 12.sp, letterSpacing = 0.4.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(rupees2(total), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Coral, modifier = Modifier.padding(vertical = 2.dp))
            Text(
                "in fees and penalties \u2014 not things you bought",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            byKind.forEach { (kind, n, sum) ->
                Column(Modifier.padding(vertical = 5.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                        Row {
                            Text(kind, style = MaterialTheme.typography.bodyMedium)
                            Text("  \u00d7 $n", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(rupees2(sum), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier.fillMaxWidth().height(7.dp).padding(top = 1.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            Modifier.fillMaxWidth((sum.toFloat() / top).coerceIn(0.05f, 1f)).fillMaxHeight()
                                .clip(CircleShape).background(Brush.horizontalGradient(listOf(Coral, Orange)))
                        )
                    }
                }
            }
            val tip = chargeTip(byKind.first().first)
            if (tip != null) Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp))
                    .background(Marigold.copy(alpha = .12f)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("\uD83D\uDCA1", fontSize = 13.sp)
                Text(tip, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "See all bank charges \u2192", color = Marigold, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

/** One practical line for the biggest kind of charge. General guidance, not bank-specific rules. */
private fun chargeTip(kind: String): String? = when (kind) {
    "Low balance penalty" -> "Keep the minimum balance, or ask the bank to move you to a zero-balance account."
    "Late fee", "Interest charged" -> "Add the card's due date as a bill so a reminder comes before it."
    "ATM fee" -> "Free ATM withdrawals are limited each month; UPI to a shop avoids the fee."
    "SMS alerts" -> "Some banks waive SMS fees if you switch alerts to email or the app."
    "Card annual fee" -> "Many banks waive the annual fee if you ask, or after enough spending."
    else -> null
}

// ───────────────────────────── Payday plan ─────────────────────────────

data class PlanSummary(
    val income: Long,
    val setAside: Long,
    val paidPerItem: Map<String, Long>,
    val outside: Long,          // spending not linked to any set-aside
    val leftToSpend: Long,      // income - set-asides - outside
)

/** The plan worked out against this month's payments. Null when there is no plan yet. */
fun planSummary(d: Dashboard, plan: Plan): PlanSummary? {
    if (plan.items.isEmpty()) return null
    val income = if (plan.incomePaise > 0) plan.incomePaise else d.income
    if (income <= 0) return null
    val spends = d.txns.filter { it.isDebit && !it.excluded }
    val paid = HashMap<String, Long>()
    var linked = 0L
    for (t in spends) {
        val item = plan.links[OwnAccounts.keyOf(t)] ?: continue
        paid[item] = (paid[item] ?: 0L) + t.amountPaise
        linked += t.amountPaise
    }
    val setAside = plan.items.sumOf { it.paise }
    val outside = d.spent - linked
    return PlanSummary(income, setAside, paid, outside, income - setAside - outside)
}

@Composable
fun PaydayPlanCard(d: Dashboard) {
    val plan by MoneyPlan.plan.collectAsState()
    var editing by remember { mutableStateOf(false) }
    if (editing) PlanEditor(plan, d.income) { editing = false }
    val s = planSummary(d, plan)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Payday plan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextButton({ editing = true }) { Text(if (plan.items.isEmpty()) "Make my plan" else "Edit") }
            }
            if (plan.items.isEmpty() || s == null) {
                Text(
                    if (plan.items.isEmpty())
                        "When salary comes, set aside rent, money home and savings first. What is left is yours to spend, and safe-a-day uses it."
                    else "No income this month yet. Add your monthly income in Edit, or wait for the salary SMS.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            val over = s.leftToSpend < 0
            Text(
                "${rupees(s.income)} in" + (if (plan.incomePaise > 0) "" else " this month") + ", split like this:",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            // One bar for where the salary goes: set aside, spent elsewhere, and what is left.
            val inc = s.income.coerceAtLeast(1)
            val asideF = (s.setAside.toFloat() / inc).coerceIn(0f, 1f)
            val outF = (s.outside.toFloat() / inc).coerceIn(0f, 1f - asideF)
            val leftF = (1f - asideF - outF).coerceAtLeast(0f)
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Row(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                if (asideF > 0.001f) Box(Modifier.weight(asideF).fillMaxHeight().background(Iris))
                if (outF > 0.001f) Box(Modifier.weight(outF).fillMaxHeight().background(muted))
                if (leftF > 0.001f) Box(Modifier.weight(leftF).fillMaxHeight().background(if (over) Coral else Mint))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(14.dp)) {
                PlanKey(Iris, "Set aside ${rupees(s.setAside)}")
                PlanKey(muted, "Spent ${rupees(s.outside)}")
                if (over) PlanKey(Coral, "Over ${rupees(-s.leftToSpend)}") else PlanKey(Mint, "Left ${rupees(s.leftToSpend)}")
            }
            HorizontalDivider(Modifier.padding(top = 14.dp), color = MaterialTheme.colorScheme.outline)
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                Arrangement.SpaceBetween, Alignment.Bottom
            ) {
                Text(if (over) "Over by" else "Left to spend", fontWeight = FontWeight.SemiBold)
                Text(rupees(kotlin.math.abs(s.leftToSpend)), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = if (over) Coral else Mint)
            }
            if (d.isCurrentMonth && !over) Text(
                "that\u2019s ${rupees(s.leftToSpend / d.daysLeft.coerceAtLeast(1))} a day for the next ${d.daysLeft} " +
                    (if (d.daysLeft == 1) "day" else "days"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "SET ASIDE FIRST", fontSize = 12.sp, letterSpacing = 0.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
            )
            plan.items.forEach { item ->
                val paid = s.paidPerItem[item.name] ?: 0L
                val done = paid >= item.paise
                val linked = plan.links.values.contains(item.name)
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(
                            (if (done) "\u2713 " else "") + item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (done) Mint else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (done) "Done" else "${rupees(paid)} of ${rupees(item.paise)}",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                            color = if (done) Mint else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (paid.toFloat() / item.paise.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp), color = Mint,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    if (!linked) Text(
                        "Open the payment that pays this and pick \u201c${item.name}\u201d under Part of my plan.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.PlanKey(dot: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(dot))
        Text(label, Modifier.padding(start = 6.dp), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}


@Composable
private fun PlanEditor(plan: Plan, detectedIncome: Long, onClose: () -> Unit) {
    var income by remember { mutableStateOf(if (plan.incomePaise > 0) (plan.incomePaise / 100).toString() else "") }
    val rows = remember { mutableStateListOf<Pair<String, String>>().apply {
        addAll(plan.items.map { it.name to (it.paise / 100).toString() })
    } }
    val presets = listOf("Rent", "Send home", "Savings / SIP", "EMI", "School fees", "Insurance")

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Payday plan") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScrollSafe()) {
                OutlinedTextField(
                    income, { income = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(),
                    label = { Text("Monthly income (\u20b9)") }, singleLine = true,
                    placeholder = { Text(if (detectedIncome > 0) "Leave empty to use ${rupees(detectedIncome)} received" else "e.g. 65000") }
                )
                Text("Set aside first", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                rows.forEachIndexed { i, (name, amt) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        OutlinedTextField(name, { rows[i] = it to amt }, Modifier.weight(1.3f), singleLine = true, placeholder = { Text("Name") })
                        OutlinedTextField(amt, { rows[i] = name to it.filter(Char::isDigit) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("\u20b9") })
                        TextButton({ rows.removeAt(i) }) { Text("\u2715") }
                    }
                }
                Text("Add", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                presets.filter { p -> rows.none { it.first.equals(p, true) } }.chunked(3).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.forEach { p ->
                            AssistChip(onClick = { rows.add(p to "") }, label = { Text(p, fontSize = 12.sp) }, shape = CircleShape)
                        }
                    }
                }
                AssistChip(onClick = { rows.add("" to "") }, label = { Text("+ Other", fontSize = 12.sp) }, shape = CircleShape)
            }
        },
        confirmButton = {
            Button({
                val items = rows.mapNotNull { (n, a) ->
                    val amount = a.toLongOrNull() ?: return@mapNotNull null
                    if (n.isBlank() || amount <= 0) null else PlanItem(n.trim().take(30), amount * 100)
                }.distinctBy { it.name.lowercase() }
                MoneyPlan.save(plan.copy(incomePaise = (income.toLongOrNull() ?: 0L) * 100, items = items))
                onClose()
            }, shape = CircleShape) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } }
    )
}

/** Scroll for the plan editor when the keyboard is up; Column has no scroll by default. */
@Composable
private fun Modifier.verticalScrollSafe(): Modifier =
    this.verticalScroll(androidx.compose.foundation.rememberScrollState())

/** In the payment sheet: which set-aside this payee pays. Shown only once a plan exists. */
@Composable
fun PlanChips(t: Txn) {
    val plan by MoneyPlan.plan.collectAsState()
    if (plan.items.isEmpty() || !t.isDebit || OwnAccounts.keyOf(t) == "unknown") return
    val current = plan.links[OwnAccounts.keyOf(t)]
    Text(
        "Part of my plan?", style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)
    )
    plan.items.chunked(3).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { item ->
                FilterChip(
                    selected = current == item.name, shape = CircleShape,
                    onClick = { MoneyPlan.link(t, if (current == item.name) null else item.name) },
                    label = { Text(item.name, maxLines = 1) }
                )
            }
        }
    }
    Text(
        "Every payment to ${payeeName(t)} will count toward it, this month and later.",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}
