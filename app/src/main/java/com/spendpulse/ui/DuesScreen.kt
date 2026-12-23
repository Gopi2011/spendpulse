@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.spendpulse.ui

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** A reminder notification asks for the Upcoming screen through this. */
object DuesBus {
    val open = MutableStateFlow(false)
}

/** Banks and lenders offered for an EMI, with the domain their icon comes from. */
private val lenderDomains = linkedMapOf(
    "HDFC Bank" to "hdfcbank.com", "SBI" to "sbi.co.in", "ICICI Bank" to "icicibank.com",
    "Axis Bank" to "axisbank.com", "Kotak" to "kotak.com", "IDFC First" to "idfcfirstbank.com",
    "IndusInd" to "indusind.com", "Yes Bank" to "yesbank.in", "Federal Bank" to "federalbank.co.in",
    "PNB" to "pnbindia.in", "Canara Bank" to "canarabank.com", "Bank of Baroda" to "bankofbaroda.in",
    "Union Bank" to "unionbankofindia.co.in", "Bank of India" to "bankofindia.co.in",
    "IDBI Bank" to "idbibank.in", "AU Bank" to "aubank.in", "RBL Bank" to "rblbank.com",
    "SBI Card" to "sbicard.com", "Bajaj Finserv" to "bajajfinserv.in", "HDB Finance" to "hdbfs.com",
    "Tata Capital" to "tatacapital.com"
)

private val shortDay = DateTimeFormatter.ofPattern("d MMM")
private val fullDay = DateTimeFormatter.ofPattern("d MMM yyyy")
private val monthName = DateTimeFormatter.ofPattern("MMMM")

/**
 * A subscription shows its own icon, an EMI its bank's. Fetched like merchant icons, and only
 * when those are on; a coloured badge with the name stands in otherwise.
 */
@Composable
private fun DueMark(due: Due, bank: String?, size: Dp = 42.dp) {
    val brand = brandDomains.entries.firstOrNull { due.name.contains(it.key, ignoreCase = true) }?.value
    val domain = when {
        !MerchantIcons.enabled -> null
        due.kind == DueKind.SUB -> brand ?: merchantDomain(due.name)
        else -> lenderDomains[bank]
    }
    val label = if (due.kind == DueKind.EMI && bank != null) bank.substringBefore(' ').take(5).uppercase()
        else due.name.take(1).uppercase()
    val tint = if (due.kind == DueKind.EMI && bank != null) bankColor(bank) else merchantColor(due.name)
    val badge: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(tint), contentAlignment = Alignment.Center) {
            Text(label, color = onBankColor(tint), fontWeight = FontWeight.ExtraBold, fontSize = if (label.length > 1) 10.sp else 18.sp, maxLines = 1)
        }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
        if (domain == null) badge()
        else SiteIcon(domain, bank ?: due.name, Modifier.fillMaxSize(), badge)
    }
}

@Composable
private fun StatusPill(item: DueItem, today: LocalDate) {
    val days = ChronoUnit.DAYS.between(today, item.period.date)
    val (text, back, ink) = when (item.status) {
        DueStatus.OVERDUE -> Triple("Overdue", Color(0xFFFFD9D4), Color(0xFFB3261E))
        DueStatus.EXPIRED -> Triple("Expired", Color(0xFFFFD9D4), Color(0xFFB3261E))
        DueStatus.PENDING -> Triple(
            when {
                item.due.day <= 0 || days > 7 -> "Pending"
                days == 0L -> "Today"
                days == 1L -> "Tomorrow"
                else -> "In $days days"
            }, Color(0xFFFFE6A8), Color(0xFF6B4E00)
        )
        DueStatus.PAID -> Triple("Paid", Color(0xFFDDF2C6), Color(0xFF24401F))
        DueStatus.DONE -> Triple("Finished", Color(0xFFDDF2C6), Color(0xFF24401F))
        DueStatus.LATER -> Triple("Later", Color(0xFFE3E8E5), Color(0xFF3B4640))
        DueStatus.CANCELLED -> Triple("Cancelled", Color(0xFFE3E8E5), Color(0xFF3B4640))
    }
    Surface(shape = CircleShape, color = back) {
        Text(text, Modifier.padding(horizontal = 9.dp, vertical = 2.dp), color = ink, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

private fun subtitle(item: DueItem): String {
    val due = item.due
    val date = item.period.date.format(shortDay)
    return if (due.kind == DueKind.EMI) {
        listOfNotNull(
            item.bank,
            if (due.count > 0) "${item.period.index + 1} of ${due.count}" else "from bank SMS",
            when {
                item.status == DueStatus.PAID -> "paid"
                due.day <= 0 -> "set a due date"
                else -> "due $date"
            }
        ).joinToString(" \u00b7 ")
    } else when (item.status) {
        DueStatus.PAID -> "Paid \u00b7 $date"
        DueStatus.EXPIRED -> "Ended $date"
        DueStatus.CANCELLED -> "Ends $date"
        else -> (if (due.autoRenew) "Renews " else "Expires ") + date
    }
}

@Composable
private fun DueRow(item: DueItem, today: LocalDate, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().pressable(onClick).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DueMark(item.due, item.bank)
        Column(Modifier.weight(1f)) {
            Text(item.due.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle(item), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rupees(item.due.paise), fontWeight = FontWeight.ExtraBold)
            StatusPill(item, today)
        }
    }
}

/** Safe to spend, and the next three dues, on Home. */
@Composable
fun DuesHomeCard(vm: MainViewModel, d: Dashboard, budget: Long?, onSeeAll: () -> Unit) {
    val all by vm.dues.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    if (all.isEmpty()) {
        PastelCard(Pastel.LILAC, Modifier.fillMaxWidth(), onClick = onSeeAll) {
            Text("EMIs and subscriptions", style = MaterialTheme.typography.titleSmall)
            Text("Track what is due and get reminded \u2192", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val base = budget?.takeIf { it > 0 } ?: d.income.takeIf { it > 0 }
        if (base != null) {
            // Purchases split into EMIs are already inside "spent", so they are not taken off twice.
            val owed = DueMath.stillToPay(all, today, includePurchases = false)
            val free = base - d.spent - owed
            PastelCard(Pastel.GREEN, Modifier.fillMaxWidth(), onClick = onSeeAll) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (free >= 0) "Safe to spend" else "Short this month by", style = MaterialTheme.typography.titleSmall)
                        Text(rupees(kotlin.math.abs(free)), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(
                            (if (budget != null && budget > 0) "of your budget" else "of this month's income") +
                                if (owed > 0) ", after ${rupees(owed)} of dues" else "",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    ArtView(Art.WALLET, Modifier.size(66.dp), float = false)
                }
                Spacer(Modifier.height(10.dp))
                FillBar((d.spent + owed).toFloat() / base, MaterialTheme.colorScheme.onSurface)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Coming up", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onSeeAll) { Text("See all") }
        }
        val next = all.filter { it.status == DueStatus.OVERDUE || it.status == DueStatus.EXPIRED || it.status == DueStatus.PENDING || it.status == DueStatus.LATER }.take(3)
        if (next.isEmpty()) Text("Nothing left to pay \u2713", style = MaterialTheme.typography.bodyMedium)
        next.forEach { DueRow(it, today, onClick = onSeeAll) }
    }
}

/** EMIs and subscriptions in one list. */
@Composable
fun DuesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val all by vm.dues.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var only by rememberSaveable { mutableStateOf("ALL") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var suggestion by remember { mutableStateOf<Recurring?>(null) }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { try { EmiFetcher.scan(ctx) } catch (_: Exception) {} }

    val shown = all.filter { only == "ALL" || it.due.kind.name == only }
    val names = all.filter { it.due.kind == DueKind.SUB }.map { it.due.name.lowercase() }
    // Payments that repeat month after month and look like a service.
    val found = if (only == "EMI") emptyList() else recurring.filter { r ->
        val known = brandDomains.keys.any { r.merchant.contains(it, ignoreCase = true) } || r.category == "Subscriptions"
        known && names.none { r.merchant.lowercase().contains(it) || it.contains(r.merchant.lowercase()) }
    }.take(3)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text("Upcoming", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    IconButton(enabled = !refreshing, onClick = {
                        scope.launch {
                            refreshing = true
                            val note = try {
                                if (ctx.checkSelfPermission(android.Manifest.permission.READ_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                                    "Allow SMS access to refresh"
                                else { EmiFetcher.scan(ctx); "Updated from your SMS" }
                            } catch (_: Exception) {
                                "Could not read SMS"
                            }
                            refreshing = false
                            Toast.makeText(ctx, note, Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Refresh, "Refresh from SMS")
                    }
                }
            }
            item {
                PastelCard(Pastel.PEACH, Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Still to pay in ${today.format(monthName)}", style = MaterialTheme.typography.titleSmall)
                            Text(rupees(DueMath.stillToPay(all, today, includePurchases = true)), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${rupees(DueMath.paidThisMonth(all, today))} already paid", style = MaterialTheme.typography.bodySmall)
                        }
                        ArtView(Art.COINS, Modifier.size(60.dp), float = false)
                    }
                }
            }
            item { WeekStrip(all, today) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All", "EMI" to "EMIs", "SUB" to "Subscriptions").forEach { (key, label) ->
                        FilterChip(selected = only == key, onClick = { only = key }, shape = CircleShape, label = { Text(label) })
                    }
                }
            }
            val sections = listOf(
                "Late" to setOf(DueStatus.OVERDUE, DueStatus.EXPIRED),
                "Pending" to setOf(DueStatus.PENDING),
                "Paid" to setOf(DueStatus.PAID),
                "Later" to setOf(DueStatus.LATER),
                "Ended" to setOf(DueStatus.DONE, DueStatus.CANCELLED)
            )
            sections.forEach { (title, statuses) ->
                val rows = shown.filter { it.status in statuses }
                if (rows.isNotEmpty()) {
                    item(key = title) { Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp)) }
                    items(rows, key = { it.due.id }) { item -> DueRow(item, today) { openId = item.due.id } }
                }
            }
            if (found.isNotEmpty()) {
                item(key = "found") { Text("Looks like a subscription", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)) }
                items(found, key = { "found:" + it.merchant }) { r ->
                    OutlinedButton(onClick = { suggestion = r; adding = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Add ${r.merchant} \u00b7 ${rupees(r.amountPaise)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (shown.isEmpty() && found.isEmpty()) item {
                Text(
                    "Nothing here yet. Tap + to add an EMI or a subscription.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
        FloatingActionButton(
            onClick = { suggestion = null; adding = true },
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp)
        ) { Icon(Icons.Filled.Add, "Add EMI or subscription") }
    }

    if (adding) DueEditor(null, suggestion, if (only == "EMI") DueKind.EMI else DueKind.SUB) { adding = false }
    all.firstOrNull { it.due.id == openId }?.let { item -> DueSheet(item, vm, today) { openId = null } }
}

@Composable
private fun WeekStrip(items: List<DueItem>, today: LocalDate) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0L..6L).forEach { i ->
            val day = today.plusDays(i)
            val due = items.any { item ->
                !item.due.cancelled && item.due.day > 0 && item.periods.any { !it.paid && it.date == day }
            }
            val on = i == 0L
            val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(day.dayOfWeek.name.take(1), color = ink, style = MaterialTheme.typography.labelSmall)
                Text("${day.dayOfMonth}", color = ink, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(6.dp).background(if (due) Color(0xFFE9A23B) else Color.Transparent, CircleShape))
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DueSheet(item: DueItem, vm: MainViewModel, today: LocalDate, onDismiss: () -> Unit) {
    val due = item.due
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val open = item.periods.firstOrNull { !it.paid }
    val lastPaid = item.periods.lastOrNull { it.paid }
    val emis by vm.emis.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DueMark(due, item.bank, 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(due.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    val every = when (due.everyMonths) { 1 -> "a month"; 3 -> "every 3 months"; else -> "a year" }
                    Text(listOfNotNull(item.bank, "${rupees(due.paise)} $every").joinToString(" \u00b7 "))
                }
                StatusPill(item, today)
            }
            Spacer(Modifier.height(14.dp))
            if (due.kind == DueKind.EMI && due.count == 0) {
                Detail("Due date", "Day ${due.day} of each month")
                item.periods.lastOrNull { it.pay != null }?.pay?.let { Detail("Last payment seen", it.date.format(fullDay)) }
                Text(
                    "Found in your bank messages. Tap Edit to add the total months.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (due.kind == DueKind.EMI) {
                val paidCount = item.periods.count { it.paid }
                item.periods.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p ->
                            val late = !p.paid && p.date.isBefore(today)
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(
                                    when {
                                        p.paid -> MaterialTheme.colorScheme.onSurface
                                        late -> Color(0xFFFFD9D4)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (p.paid) "\u2713" else "${p.index + 1}", fontWeight = FontWeight.ExtraBold,
                                    color = if (p.paid) MaterialTheme.colorScheme.surface else if (late) Color(0xFFB3261E) else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Detail("Paid", "$paidCount of ${due.count}")
                Detail("Left to pay", rupees((due.count - paidCount) * due.paise))
                Detail("Last instalment", item.periods.last().date.format(DateTimeFormatter.ofPattern("MMM yyyy")))
                Detail("Due date", if (due.day > 0) "Day ${due.day} of each month" else "Not set")
            } else {
                Detail("Cost in a year", rupees(due.paise * (12 / due.everyMonths)))
                Detail(if (due.autoRenew) "Next renewal" else "Expires", (open ?: item.period).date.format(fullDay))
                item.periods.lastOrNull { it.pay != null }?.pay?.let { Detail("Last payment seen", it.date.format(fullDay)) }
            }
            if (due.day > 0 && !due.cancelled) Detail("Reminders", "3 days and 1 day before")
            Spacer(Modifier.height(10.dp))

            if (open != null && !due.cancelled && DueMath.monthIndex(open.date) <= DueMath.monthIndex(today) + 1) {
                Button(onClick = { DueStore.setPaid(open.key, true) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Mark ${open.date.format(monthName)} paid")
                }
                Text(
                    "This only marks the reminder. It does not add a payment to your spending.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (lastPaid != null && DueMath.monthIndex(lastPaid.date) >= DueMath.monthIndex(today)) {
                TextButton(onClick = { DueStore.setPaid(lastPaid.key, false) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Mark ${lastPaid.date.format(monthName)} not paid")
                }
            }
            if (due.kind == DueKind.SUB) {
                if (due.cancelled) {
                    OutlinedButton(onClick = { DueStore.put(due.copy(cancelled = false)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("I still have it")
                    }
                } else {
                    Text("Do you still use it?", fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !due.cancelSoon, onClick = { DueStore.put(due.copy(cancelSoon = false)) }, shape = CircleShape, label = { Text("Yes, keep it") })
                        FilterChip(selected = due.cancelSoon, onClick = { DueStore.put(due.copy(cancelSoon = true)) }, shape = CircleShape, label = { Text("No, remind me to cancel") })
                    }
                    TextButton(onClick = { DueStore.put(due.copy(cancelled = true, cancelSoon = false)) }) { Text("I have cancelled it") }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton(onClick = { editing = true }) { Text(if (due.fromPurchase) "Set due date and bank" else "Edit") }
                TextButton(onClick = { removing = true }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (editing) DueEditor(item, null, due.kind) { editing = false }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove ${due.name}?") },
        text = {
            Text(
                if (due.fromPurchase) "The monthly instalments are removed and the original purchase counts again."
                else "Its reminders and paid marks are removed. Your payments stay."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (due.fromPurchase) emis.firstOrNull { it.id == due.id }?.let { vm.cancelEmi(it) }
                DueStore.remove(due.id)
                removing = false
                onDismiss()
            }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Keep") } }
    )
}

/** Add or change an EMI or subscription. For a split purchase only the date and bank can change. */
@Composable
private fun DueEditor(item: DueItem?, suggestion: Recurring?, startKind: DueKind, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val old = item?.due
    val today = LocalDate.now()
    val purchase = old?.fromPurchase == true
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
    var done by remember { mutableStateOf(item?.periods?.count { it.paid }?.toString() ?: "0") }
    var bank by remember { mutableStateOf(item?.bank) }
    var auto by remember { mutableStateOf(old?.autoRenew ?: true) }

    val paise = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong()
    val total = months.toIntOrNull() ?: 0
    val already = done.toIntOrNull() ?: 0
    val ready = date != null && (purchase || (name.isNotBlank() && paise > 0 && (kind == DueKind.SUB || (total in 1..600 && already in 0 until total))))

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (old == null) "Add" else "Edit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (old == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == DueKind.EMI, onClick = { kind = DueKind.EMI }, label = { Text("EMI") })
                    FilterChip(selected = kind == DueKind.SUB, onClick = { kind = DueKind.SUB }, label = { Text("Subscription") })
                }
                if (!purchase) {
                    OutlinedTextField(name, { name = it }, label = { Text(if (kind == DueKind.EMI) "Name, e.g. Bike loan" else "Name, e.g. Netflix") }, singleLine = true)
                    // The same services, with the same icons, as the Subscriptions category.
                    if (kind == DueKind.SUB && old == null) {
                        val info = categoryInfo("Subscriptions")
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            info.subs.filter { it.name != "Others" }.forEach { s ->
                                SubTile(s, brand = true, selected = name == s.name, color = Color(info.color)) { name = s.name }
                            }
                        }
                    }
                    OutlinedTextField(
                        amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text("Amount (\u20b9)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                OutlinedButton(
                    onClick = {
                        val from = date ?: today
                        DatePickerDialog(ctx, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) }, from.year, from.monthValue - 1, from.dayOfMonth).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(date?.let { "Next due: " + it.format(fullDay) } ?: "Choose next due date")
                }
                if (kind == DueKind.SUB) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "Monthly", 3 to "Quarterly", 12 to "Yearly").forEach { (n, label) ->
                            FilterChip(selected = every == n, onClick = { every = n }, label = { Text(label) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Renews automatically", Modifier.weight(1f))
                        Switch(checked = auto, onCheckedChange = { auto = it })
                    }
                } else {
                    if (!purchase) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            months, { v -> months = v.filter { it.isDigit() } }, label = { Text("Total months") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            done, { v -> done = v.filter { it.isDigit() } }, label = { Text("Already paid") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Bank or lender", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        lenderDomains.keys.forEach { b ->
                            FilterChip(selected = bank == b, onClick = { bank = if (bank == b) null else b }, label = { Text(b) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                val next = date ?: return@TextButton
                val month = DueMath.monthIndex(next)
                if (purchase && old != null) {
                    DueStore.setMeta(old.id, EmiMeta(next.dayOfMonth, bank, month))
                } else {
                    val emi = kind == DueKind.EMI
                    DueStore.put(
                        Due(
                            id = old?.id ?: ("d" + java.lang.Long.toString(System.currentTimeMillis(), 36)),
                            kind = kind, name = name.trim(), paise = paise, day = next.dayOfMonth,
                            first = if (emi) month - already else month,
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
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}
