package com.spendpulse.ui

import com.spendpulse.data.SUB_BUDGET
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Indian digit grouping: the last three digits, then pairs. ₹1,50,000, not ₹150,000.
 * Done by hand because "%,d" groups in threes whatever the locale, and number formatting
 * through the platform varies by Android version.
 */
fun indianGroup(whole: Long): String {
    val neg = whole < 0
    val digits = kotlin.math.abs(whole).toString()
    if (digits.length <= 3) return (if (neg) "-" else "") + digits
    val head = digits.dropLast(3)
    val tail = digits.takeLast(3)
    val pairs = head.reversed().chunked(2).joinToString(",").reversed()
    return (if (neg) "-" else "") + pairs + "," + tail
}

/**
 * One switch, read by every amount in the app. When "Hide on open" in Profile is on, every
 * rupee value shows as dots instead, for opening the app in public. It survives restarts.
 */
object AmountMask {
    var hidden by mutableStateOf(false)
        private set
    private var prefs: android.content.SharedPreferences? = null
    fun load(ctx: android.content.Context) {
        if (prefs != null) return
        prefs = ctx.applicationContext.getSharedPreferences("amount_mask", android.content.Context.MODE_PRIVATE)
        hidden = hideOnOpen
    }
    /** Hides amounts now and on every launch; turning it off shows them again. */
    var hideOnOpen: Boolean
        get() = prefs?.getBoolean("hide_on_open", false) ?: false
        set(value) {
            prefs?.edit()?.putBoolean("hide_on_open", value)?.apply()
            hidden = value
        }
}

private const val MASK = "₹ ••••"

fun rupees(paise: Long): String {
    if (AmountMask.hidden) return MASK
    val r = paise / 100
    return if (r < 0) "-₹" + indianGroup(-r) else "₹" + indianGroup(r)
}

fun rupees2(paise: Long): String {
    if (AmountMask.hidden) return MASK
    val neg = paise < 0
    val a = kotlin.math.abs(paise)
    return (if (neg) "-₹" else "₹") + indianGroup(a / 100) + "." + (a % 100).toString().padStart(2, '0')
}

@Composable
fun MonthSwitcher(label: String, canGoNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit) {
    Surface(
        shape = CircleShape, color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(onPrev, enabled = true) { ArrowMark(size = 34.dp, arrow = Arrow.LEFT, description = "Previous month") }
            AnimatedContent(
                label,
                transitionSpec = {
                    (slideInVertically { it } + fadeIn()).togetherWith(slideOutVertically { -it } + fadeOut())
                },
                label = "month"
            ) { Text(it, style = MaterialTheme.typography.titleSmall) }
            IconButton(onNext, enabled = canGoNext) { ArrowMark(size = 34.dp, arrow = Arrow.RIGHT, enabled = canGoNext, description = "Next month") }
        }
    }
}

/** The budget Home measures against, and the spending that counts towards it. */
class HomeBudget(val limit: Long, val spent: Long, val fromCategories: Boolean, val fromPlan: Boolean = false)

/**
 * The Overall budget if there is one. Without it, the category budgets added up, counting only
 * what was spent in those categories. With no budgets at all, what My plan sets aside and what
 * has been paid towards it.
 */
fun homeBudget(d: Dashboard, budgets: Map<String, Long>, plan: com.spendpulse.data.Plan): HomeBudget? {
    budgets["Total"]?.let { return HomeBudget(it, d.spent, false) }
    val own = budgets.filterKeys { !it.contains(SUB_BUDGET) }
    if (own.isEmpty()) {
        val setAside = plan.items.sumOf { it.paise }
        if (setAside <= 0) return null
        val spends = d.txns.filter { it.isDebit && !it.excluded }
        val paid = com.spendpulse.data.PlanAlloc.paid(plan.items, spends) { plan.links[com.spendpulse.data.OwnAccounts.keyOf(it)] }
        return HomeBudget(setAside, paid.values.sum(), false, fromPlan = true)
    }
    return HomeBudget(own.values.sum(), d.byCategory.filter { it.first in own }.sumOf { it.second }, true)
}

/** The month's spend on the wallet card: the total, a bar against the budget, money in and left. */
@Composable
fun HeroBlock(d: Dashboard, budget: HomeBudget?) {
    val limit = budget?.limit
    val used = budget?.spent ?: d.spent
    val cap = limit ?: (d.income + d.carried).takeIf { it > 0 }
    val over = limit != null && used > limit
    val budgetNote = when {
        limit != null && over -> (if (budget.fromPlan) "Over plan by " else "Over budget by ") + rupees(used - limit)
        limit != null -> "of ${rupees(limit)} " + when { budget.fromPlan -> "in your plan"; budget.fromCategories -> "category budgets"; else -> "budget" }
        cap != null -> "${d.spent * 100 / cap}% of ${if (d.carried > 0) "money" else "income"} used"
        else -> null
    }
    BalanceCard(
        title = "Spent in ${d.label.substringBefore(' ')}",
        amount = rupees(rolling(d.spent)),
        note = listOfNotNull(budgetNote, d.carried.takeIf { it > 0 }?.let { "${rupees(it)} carried over" }, "${rupees(d.spent / d.elapsedDays.coerceAtLeast(1))} a day").joinToString(" · ").ifEmpty { null },
        fraction = cap?.let { used.toFloat() / it.coerceAtLeast(1) },
        over = over,
        inLabel = "Income", inValue = rupees(d.income),
        // With a budget set, "left" means left of the budget, the same figure the Budget tile shows.
        outLabel = if (over) "Over" else if (budget?.fromPlan == true) "Plan left" else if (limit != null) "Budget left" else "Left",
        outValue = rupees(if (limit != null) kotlin.math.abs(limit - used) else d.income + d.carried - d.spent)
    )
}

@Composable
fun HomeTiles(d: Dashboard, budget: HomeBudget?, onSpending: () -> Unit, onBudget: () -> Unit) {
    val count = d.txns.count { it.isDebit && !it.excluded }
    val upTo = if (d.isCurrentMonth) d.today.coerceIn(0, d.daily.size) else d.daily.size
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniCard(Pastel.BLUE, "Spending", rupees(d.spent), if (count == 1) "1 payment" else "$count payments", Modifier.weight(1f), onSpending) {
            Spark(d.daily.take(upTo).takeLast(10), MaterialTheme.colorScheme.secondary, Modifier.fillMaxWidth().height(46.dp))
        }
        val left = budget?.let { it.limit - it.spent }
        MiniCard(
            Pastel.PEACH, "Budget",
            if (left == null) "Not set" else rupees(kotlin.math.abs(left)),
            when { left == null -> "Tap to set one"; left < 0 -> "over"; budget?.fromPlan == true -> "left in your plan"; budget?.fromCategories == true -> "left in categories"; else -> "left this month" },
            Modifier.weight(1f), onBudget
        ) {
            ArtView(Art.COINS, Modifier.size(56.dp).align(Alignment.End))
            if (budget != null) FillBar(budget.spent.toFloat() / budget.limit.coerceAtLeast(1), MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** One row: how the month compares with last month, and the category behind most of it. */
@Composable
fun CompareCard(d: Dashboard, onOpen: () -> Unit) {
    val now = d.byCategory.toMap()
    val total = now.values.sum() - d.prevByCategory.values.sum()
    // The biggest mover in the same direction as the total, so the two read together.
    val top = (now.keys + d.prevByCategory.keys)
        .map { it to (now[it] ?: 0L) - (d.prevByCategory[it] ?: 0L) }
        .filter { (_, diff) -> if (total >= 0) diff > 0 else diff < 0 }
        .maxByOrNull { kotlin.math.abs(it.second) }
    PastelCard(Pastel.BLUE, Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (total == 0L) "Same as last month"
                    else rupees(kotlin.math.abs(total)) + (if (total > 0) " more" else " less") + " than last month",
                    style = MaterialTheme.typography.titleSmall
                )
                top?.let { (name, diff) ->
                    Text(
                        name + (if (diff > 0) " \u25B2 " else " \u25BC ") + rupees(kotlin.math.abs(diff)),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            ArrowMark()
        }
    }
}

/** The week view: pick a day, see what went out, tap a payment to open it. */
@Composable
fun DailyRhythm(d: Dashboard, onPick: (com.spendpulse.data.Txn) -> Unit) {
    if (d.daily.isEmpty()) return
    val byDay = remember(d.txns) {
        d.txns.filter { it.isDebit && !it.excluded }.groupBy { d.indexOf(it.timestamp) }
    }
    val names = listOf("M", "T", "W", "T", "F", "S", "S")
    val days = d.daily.indices.map { i ->
        val list = byDay[i + 1].orEmpty()
        RhythmDay(i + 1, names[(d.firstWeekdayMon + i) % 7], list.sumOf { it.amountPaise }, list.size, d.dayNumber(i + 1))
    }
    var selected by remember(d.label) { mutableIntStateOf(if (d.isCurrentMonth) d.today else 1) }
    val day = days.getOrNull(selected - 1) ?: days.first()
    val list = byDay[day.day].orEmpty().sortedByDescending { it.amountPaise }
    var month by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val order by com.spendpulse.data.CategoryStore.all.collectAsState()
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !month, onClick = { month = false }, label = { Text("Week") }, shape = CircleShape)
            FilterChip(selected = month, onClick = { month = true }, label = { Text("Whole month") }, shape = CircleShape)
        }
        if (month) DayByDay(d, order, onPick) else {
        RhythmCard(
            days = days,
            today = if (d.isCurrentMonth) d.today else null,
            selected = day.day,
            title = if (d.isCurrentMonth && day.day == d.today) "Today" else d.dayName(day.day),
            amount = rupees(rolling(day.total)),
            foot = when (day.count) { 0 -> "Nothing spent"; 1 -> "1 payment"; else -> "${day.count} payments" },
            art = list.firstOrNull()?.let { artFor(it.category) } ?: Art.COINS
        ) { selected = it }
        if (list.isNotEmpty()) Card(Modifier.fillMaxWidth().enter()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                list.take(4).forEachIndexed { i, t -> TxnLine(t, showDivider = i > 0, onClick = { onPick(t) }) }
                if (list.size > 4) Text(
                    "+ ${list.size - 4} more in Activity",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp)
                )
            }
        }
        }
    }
}

/**
 * The month as a calendar rather than 31 thin bars. A grid shows weekends, quiet stretches and
 * the one bad day at a glance, which a row of bars never did, and it takes less room.
 */
@Composable
fun MonthCalendar(d: Dashboard, onDay: (Int) -> Unit) {
    if (d.daily.isEmpty()) return
    val max = (d.daily.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val iris = MaterialTheme.colorScheme.secondary
    val peakColor = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant

    val cells = List(d.firstWeekdayMon) { 0 } + (1..d.daily.size).toList()
    val weeks = cells.chunked(7)

    Card(Modifier.fillMaxWidth().enter()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Every day this month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Peak ${rupees(max)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                    Text(
                        it, Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), Arrangement.spacedBy(5.dp)) {
                    (0 until 7).forEach { i ->
                        val day = week.getOrNull(i) ?: 0
                        if (day == 0) Spacer(Modifier.weight(1f).aspectRatio(1f))
                        else {
                            val spent = d.daily[day - 1]
                            val ahead = d.isCurrentMonth && day > d.today
                            val isPeak = spent == max && spent > 0L
                            val fill = when {
                                ahead -> Color.Transparent
                                isPeak -> peakColor
                                spent == 0L -> empty
                                else -> iris.copy(alpha = (0.22f + 0.78f * (spent.toFloat() / max)).coerceIn(0.22f, 1f))
                            }
                            Box(
                                Modifier.weight(1f).aspectRatio(1f)
                                    .background(fill, RoundedCornerShape(10.dp))
                                    .then(
                                        if (d.isCurrentMonth && day == d.today)
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp))
                                        else Modifier
                                    )
                                    .clickable(enabled = !ahead) { onDay(day) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    d.dayNumber(day).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isPeak) FontWeight.Medium else FontWeight.Normal,
                                    color = when {
                                        ahead -> MaterialTheme.colorScheme.outline
                                        isPeak -> MaterialTheme.colorScheme.onPrimary
                                        spent.toFloat() / max > 0.55f -> Color.White
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                val elapsed = if (d.isCurrentMonth) d.today else d.daily.size
                MiniStat("A day", rupees(d.spent / elapsed.coerceAtLeast(1)), Modifier.weight(1f))
                MiniStat("Nothing spent", "${d.noSpendDays} days", Modifier.weight(1f))
                if (d.isCurrentMonth)
                    MiniStat("On track for", rupees(d.spent / elapsed.coerceAtLeast(1) * d.daily.size), Modifier.weight(1f))
            }
            Text(
                "Tap a day to see what went out", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Categories as a ranked list with one proportion strip on top. Easier to compare than a pie,
 * and the rows carry the amounts, so no separate legend is needed.
 */
@Composable
fun CategoryRanked(byCategory: List<Pair<String, Long>>, total: Long, onPick: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().enter()) {
        Column(Modifier.padding(18.dp)) {
            Text("Where it went", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.spacedBy(3.dp)) {
                if (byCategory.isEmpty())
                    Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)))
                byCategory.forEachIndexed { i, (_, v) ->
                    Box(
                        Modifier.weight((v.toFloat() / total.coerceAtLeast(1)).coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .background(DonutColors[i % DonutColors.size], RoundedCornerShape(3.dp))
                    )
                }
            }
            if (byCategory.isEmpty())
                Text("Nothing spent yet", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            byCategory.forEachIndexed { i, (name, v) ->
                val share = if (total > 0) v.toFloat() / total else 0f
                val width = grow(share, 750, i * 70)
                Column(Modifier.fillMaxWidth().clickable { onPick(name) }.padding(vertical = 9.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(DonutColors[i % DonutColors.size], RoundedCornerShape(3.dp)))
                            Spacer(Modifier.width(9.dp))
                            Text(name)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(rupees(v), fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(7.dp))
                            Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box(
                        Modifier.fillMaxWidth().height(8.dp).padding(top = 0.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(99.dp))
                    ) {
                        Box(Modifier.fillMaxWidth(width).fillMaxHeight()
                            .background(DonutColors[i % DonutColors.size], RoundedCornerShape(99.dp)))
                    }
                }
            }
        }
    }
}
