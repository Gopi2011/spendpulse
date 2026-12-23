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
        Modifier.fillMaxWidth().enter(),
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

/** One practical line for the biggest kind of charge. General guidance, not bank-specific rules. */
internal fun chargeTip(kind: String): String? = when (kind) {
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

    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().enter()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MY PLAN", fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
                if (plan.items.isNotEmpty() && s != null) {
                    Text(rupees(rolling(kotlin.math.abs(s.leftToSpend))), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (s.leftToSpend < 0) "over your plan" else "left to spend", style = MaterialTheme.typography.bodySmall)
                } else Text("Pay yourself first", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            ArtView(Art.COINS, Modifier.size(84.dp))
        }
        Spacer(Modifier.height(12.dp))
        if (plan.items.isEmpty() || s == null) {
            Text(
                if (plan.items.isEmpty())
                    "When salary comes, set aside rent, money home and savings first. What is left is yours to spend."
                else "No income this month yet. Add your monthly income in Edit, or wait for the salary SMS.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            val over = s.leftToSpend < 0
            val ink = MaterialTheme.colorScheme.onSurface
            val paper = MaterialTheme.colorScheme.background
            val inc = s.income.coerceAtLeast(1)
            val asideF = (s.setAside.toFloat() / inc).coerceIn(0f, 1f)
            val outF = (s.outside.toFloat() / inc).coerceIn(0f, 1f - asideF)
            val leftF = (1f - asideF - outF).coerceAtLeast(0f)
            Row(Modifier.fillMaxWidth().height(18.dp).clip(CircleShape).background(paper.copy(alpha = .7f))) {
                if (asideF > 0.001f) Box(Modifier.weight(asideF).fillMaxHeight().background(ink))
                if (outF > 0.001f) Box(Modifier.weight(outF).fillMaxHeight().background(Coral))
                if (leftF > 0.001f) Box(Modifier.weight(leftF).fillMaxHeight())
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                PlanStat("Income", rupees(s.income), Modifier.weight(1f))
                PlanStat("Set aside", rupees(s.setAside), Modifier.weight(1f))
                PlanStat("Spent", rupees(s.outside), Modifier.weight(1f))
            }
            if (d.isCurrentMonth && !over) Text(
                "${rupees(s.leftToSpend / d.daysLeft.coerceAtLeast(1))} a day for the next ${d.daysLeft} " +
                    (if (d.daysLeft == 1) "day" else "days"),
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp)
            )
            plan.items.forEach { item ->
                val paid = s.paidPerItem[item.name] ?: 0L
                val done = paid >= item.paise
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp))
                        .background(paper.copy(alpha = .7f)).padding(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text((if (done) "\u2713 " else "") + item.name, fontWeight = FontWeight.Bold)
                        Text(if (done) "Done" else "${rupees(paid)} of ${rupees(item.paise)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    FillBar(paid.toFloat() / item.paise.coerceAtLeast(1), ink)
                    if (!plan.links.values.contains(item.name)) Text(
                        "Open the payment that pays this and pick \u201c${item.name}\u201d under Part of my plan.",
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button({ editing = true }, Modifier.fillMaxWidth().height(50.dp), shape = CircleShape) {
            Text(if (plan.items.isEmpty()) "Make my plan" else "Edit my plan", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PlanStat(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.background.copy(alpha = .7f)).padding(10.dp)
    ) {
        Text(label, fontSize = 10.sp, maxLines = 1)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}



@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PlanEditor(plan: Plan, detectedIncome: Long, onClose: () -> Unit) {
    var income by remember { mutableStateOf(if (plan.incomePaise > 0) (plan.incomePaise / 100).toString() else "") }
    val rows = remember { mutableStateListOf<Pair<String, String>>().apply {
        addAll(plan.items.map { it.name to (it.paise / 100).toString() })
    } }
    val presets = listOf("Rent", "Send home", "Savings / SIP", "EMI", "School fees", "Insurance")

    val typedIncome = (income.toLongOrNull() ?: 0L) * 100
    val base = if (typedIncome > 0) typedIncome else detectedIncome
    val aside = rows.sumOf { (it.second.toLongOrNull() ?: 0L) * 100 }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().verticalScrollSafe().padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
            PastelCard(Pastel.GREEN, Modifier.fillMaxWidth()) {
                Text("My plan", style = MaterialTheme.typography.titleSmall)
                Text(if (base > 0) rupees(kotlin.math.abs(base - aside)) else rupees(aside), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    when { base <= 0 -> "set aside"; aside > base -> "more than your income"; else -> "left after setting aside" },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    income, { income = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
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
            Spacer(Modifier.height(12.dp))
            Button({
                val items = rows.mapNotNull { (n, a) ->
                    val amount = a.toLongOrNull() ?: return@mapNotNull null
                    if (n.isBlank() || amount <= 0) null else PlanItem(n.trim().take(30), amount * 100)
                }.distinctBy { it.name.lowercase() }
                MoneyPlan.save(plan.copy(incomePaise = (income.toLongOrNull() ?: 0L) * 100, items = items))
                onClose()
            }, Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) { Text("Save my plan", fontWeight = FontWeight.Bold) }
        }
    }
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
