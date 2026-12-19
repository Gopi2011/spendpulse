package com.spendpulse.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.Txn
import com.spendpulse.parser.Categorizer
import com.spendpulse.security.AppLock
import com.spendpulse.security.canUseBiometric
import com.spendpulse.security.promptBiometric
import java.text.DateFormat
import java.util.Date

private val pad = PaddingValues(16.dp)
private val gap = Arrangement.spacedBy(12.dp)

/** Hands the CSV to the phone's share sheet: mail, Drive, WhatsApp, whatever is installed. */
fun shareCsv(ctx: android.content.Context, csv: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "SpendPulse export")
        putExtra(Intent.EXTRA_TEXT, csv)
    }
    ctx.startActivity(Intent.createChooser(send, "Export transactions (CSV)"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: MainViewModel, lock: AppLock, activity: FragmentActivity, onLockNow: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var changingPin by remember { mutableStateOf(false) }
    val d by vm.state.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val sheetTxn by vm.sheetTxn.collectAsStateWithLifecycle()

    if (changingPin) { PinSetupScreen(lock, activity, allowSkip = false) { changingPin = false }; return }

    val tabs = listOf(
        "Home" to Icons.Filled.Home, "Activity" to Icons.AutoMirrored.Filled.List,
        "Budgets" to Icons.Filled.PieChart, "Settings" to Icons.Filled.Settings
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, contentDescription = label) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        },
        floatingActionButton = { if (tab < 2) FloatingActionButton(onClick = { showAdd = true }) { Text("+") } }
    ) { inner ->
        // Screens slide in from the side the tab sits on, so the move has a direction.
        AnimatedContent<Int>(
            targetState = tab,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(280)) { w -> if (forward) w / 5 else -w / 5 } + fadeIn(tween(220)))
                    .togetherWith(fadeOut(tween(110)))
            },
            modifier = Modifier.padding(inner), label = "tab"
        ) { current ->
            when (current) {
                0 -> HomeScreen(d, budgets, vm, { showAdd = true }) { tab = it }
                1 -> ActivityScreen(d, vm)
                2 -> BudgetsScreen(d, budgets, vm)
                else -> SettingsScreen(lock, activity, vm, onLockNow) { changingPin = true }
            }
        }
    }
    if (showAdd) AddCashDialog({ showAdd = false }) { a, w -> vm.addCash(a, w); showAdd = false }
    sheetTxn?.let { t ->
        TxnSheet(t, vm, onDismiss = { vm.selected.value = null }) { tab = 1 }
    }
}

@Composable
fun HomeScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel, onAddCash: () -> Unit, onTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) }
        item { TrackingCard() }
        item { HeroBlock(d, budgets["Total"]) }
        item { StatsRow(d, budgets["Total"]) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onAddCash, Modifier.weight(1f)) { Text("＋ Add cash") }
                FilledTonalButton({ onTab(2) }, Modifier.weight(1f)) { Text("◔ Budgets") }
                FilledTonalButton({ vm.export { shareCsv(ctx, it) } }, Modifier.weight(1f)) { Text("⇪ Export") }
            }
        }
        item { CategoryDonut(d.byCategory, d.spent) }
        item { RecurringCard(vm) }
        item { InsightsCard(d) }
        item { DailyChart(d.daily) }
        item {
            val subs by vm.recurring.collectAsStateWithLifecycle()
            RecentCard(d.txns.take(5), subs.map { it.merchant }, { vm.selected.value = it }) { onTab(1) }
        }
        item { TopMerchants(d.topMerchants) }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun RecentCard(items: List<Txn>, subs: List<String>, onOpen: (Long) -> Unit, onSeeAll: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onSeeAll) { Text("See all") }
            }
            if (items.isEmpty()) Text("Nothing here yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            items.forEachIndexed { i, t -> TxnLine(t, showDivider = i > 0, recurring = subs.contains(t.merchant), onClick = { onOpen(t.id) }) }
        }
    }
}

/** One transaction line: coloured initial, name, chips, amount. Tapping opens the detail sheet. */
@Composable
fun TxnLine(
    t: Txn,
    showDivider: Boolean,
    recurring: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Column {
        if (showDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(
            Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
                .padding(vertical = 13.dp)
                .alpha(if (t.excluded) .45f else 1f),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    t.merchant.take(1).uppercase(), fontWeight = FontWeight.Bold,
                    color = DonutColors[Categorizer.categories.indexOf(t.category).coerceAtLeast(0) % DonutColors.size]
                )
            }
            Column(Modifier.weight(1f)) {
                Text(t.merchant, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(t.category)
                    if (recurring) Chip("repeats", MaterialTheme.colorScheme.secondary)
                    if (t.splitWays > 1) Chip("split ${t.splitWays}")
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.timestamp)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                (if (t.isDebit) "\u2212" else "+") + rupees(t.amountPaise),
                fontWeight = FontWeight.Bold,
                textDecoration = if (t.excluded) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                color = if (t.isDebit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun Chip(text: String, tint: androidx.compose.ui.graphics.Color? = null) {
    Surface(shape = CircleShape, color = tint?.copy(alpha = .16f) ?: MaterialTheme.colorScheme.surfaceVariant) {
        Text(
            text, Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = tint ?: MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Two numbers people check daily: what is safe to spend, and how many days cost nothing. */
@Composable
fun StatsRow(d: Dashboard, limit: Long?) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (limit != null) {
            val left = limit - d.spent
            StatTile(
                "Safe to spend a day", rupees((left / d.daysLeft).coerceAtLeast(0)),
                "for ${d.daysLeft} more " + if (d.daysLeft == 1) "day" else "days", Modifier.weight(1f)
            )
        }
        StatTile("No-spend days", d.noSpendDays.toString(), "this month", Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, value: String, foot: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 3.dp))
            Text(foot, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun RecurringCard(vm: MainViewModel) {
    val subs by vm.recurring.collectAsStateWithLifecycle()
    if (subs.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Repeats every month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            subs.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                    Modifier.fillMaxWidth().clickable { vm.query.value = r.merchant }.padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Autorenew, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary) }
                    Column(Modifier.weight(1f)) {
                        Text(r.merchant, fontWeight = FontWeight.SemiBold)
                        Text("next around the ${r.day}th", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(rupees(r.amountPaise), fontWeight = FontWeight.Bold)
                }
            }
            Text(
                "${rupees(subs.sumOf { it.amountPaise })} a month in all",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Tap any transaction: recategorize, add a note, split the bill, or leave it out of totals. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TxnSheet(t: Txn, vm: MainViewModel, onDismiss: () -> Unit, onGoToActivity: () -> Unit) {
    val subs by vm.recurring.collectAsStateWithLifecycle()
    var note by remember(t.id) { mutableStateOf(t.note) }
    var askRule by remember(t.id) { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = { vm.setNote(t, note); onDismiss() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                Column {
                    Text(t.merchant, style = MaterialTheme.typography.titleLarge)
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.timestamp)) +
                            (if (subs.any { it.merchant == t.merchant }) " · repeats monthly" else "") +
                            (t.account?.let { " · XX$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    (if (t.isDebit) "\u2212" else "+") + rupees(t.amountPaise),
                    fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                    color = if (t.isDebit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary
                )
            }

            SheetLabel("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Categorizer.categories.forEach { c ->
                    FilterChip(
                        selected = c == t.category, shape = CircleShape, label = { Text(c) },
                        onClick = { if (c != t.category) askRule = c }
                    )
                }
            }

            SheetLabel("Note")
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
                placeholder = { Text("What was this for?") }, singleLine = true
            )

            SheetLabel("Split the bill")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 3, 4, 5).forEach { n ->
                    FilterChip(
                        selected = t.splitWays == n, shape = CircleShape,
                        label = { Text("÷ $n") }, onClick = { vm.split(t, n) }
                    )
                }
                if (t.splitWays > 1) OutlinedButton({ vm.unsplit(t) }, shape = CircleShape) { Text("Undo split") }
            }
            if (t.splitWays > 1 && t.originalPaise != null) {
                Text(
                    "Your share of ${rupees(t.originalPaise)}, split ${t.splitWays} ways",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 9.dp)
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.toggleExcluded(t) }, Modifier.weight(1f), shape = CircleShape) {
                    Text(if (t.excluded) "Count it again" else "Leave out")
                }
                Button({ vm.setNote(t, note); onDismiss() }, Modifier.weight(1f), shape = CircleShape) { Text("Done") }
            }
        }
    }

    askRule?.let { c ->
        AlertDialog(
            onDismissRequest = { askRule = null },
            title = { Text("Change category to $c?") },
            text = { Text("Always categorize payments to ${t.merchant} as $c?") },
            confirmButton = { TextButton({ vm.setCategory(t, c, true); askRule = null }) { Text("Always") } },
            dismissButton = { TextButton({ vm.setCategory(t, c, false); askRule = null }) { Text("Just this one") } }
        )
    }
}

@Composable
private fun SheetLabel(text: String) = Text(
    text, style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp)
)

@Composable
fun ActivityScreen(d: Dashboard, vm: MainViewModel) {
    val visible by vm.visible.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val everyMonth by vm.allTime.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Pair<Txn, String>?>(null) }

    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item {
            if (everyMonth) Text("Everything, all months", style = MaterialTheme.typography.titleSmall)
            else MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth)
        }
        item {
            OutlinedTextField(
                query, { vm.query.value = it }, Modifier.fillMaxWidth(), shape = CircleShape,
                placeholder = { Text("Search name, category or note") }, singleLine = true
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TxnFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { vm.filter.value = f }, label = { Text(f.label) }, shape = CircleShape)
                }
                FilterChip(
                    selected = everyMonth, onClick = { vm.allTime.value = !everyMonth },
                    label = { Text("All time") }, shape = CircleShape
                )
            }
        }
        if (visible.isEmpty()) item { Text("No transactions match.", style = MaterialTheme.typography.bodyMedium) }
        items(visible, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().animateItem()) {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    TxnLine(t, showDivider = false, recurring = false, onClick = { vm.selected.value = t.id })
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }

    pending?.let { (t, c) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Change category to $c?") },
            text = { Text("Always categorize payments to ${t.merchant} as $c?") },
            confirmButton = { TextButton(onClick = { vm.setCategory(t, c, true); pending = null }) { Text("Always") } },
            dismissButton = { TextButton(onClick = { vm.setCategory(t, c, false); pending = null }) { Text("Just this one") } }
        )
    }
}

@Composable
fun BudgetsScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel) {
    var editing by remember { mutableStateOf<String?>(null) }
    val keys = listOf("Total") + Categorizer.categories
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) }
        items(keys) { key ->
            val limit = budgets[key]
            val spent = if (key == "Total") d.spent else d.byCategory.firstOrNull { it.first == key }?.second ?: 0L
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(if (key == "Total") "Overall" else key, style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { editing = key }) { Text(if (limit == null) "Set budget" else "Edit") }
                    }
                    if (limit == null) Text("Spent ${rupees(spent)}", style = MaterialTheme.typography.bodySmall)
                    else {
                        val frac = (spent.toFloat() / limit).coerceIn(0f, 1f)
                        val over = spent > limit
                        Text(
                            "${rupees(spent)} of ${rupees(limit)}" + (if (over) " · over by ${rupees(spent - limit)}" else ""),
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        LinearProgressIndicator(
                            progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            color = when { over -> MaterialTheme.colorScheme.error; frac >= 0.8f -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.primary }
                        )
                    }
                }
            }
        }
    }
    editing?.let { key ->
        var text by remember(key) { mutableStateOf(budgets[key]?.let { (it / 100).toString() } ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Monthly budget: " + if (key == "Total") "Overall" else key) },
            text = { OutlinedTextField(text, { text = it }, label = { Text("Amount (₹)") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { text.toDoubleOrNull()?.takeIf { it > 0 }?.let { vm.setBudget(key, it); editing = null } }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (budgets[key] != null) TextButton(onClick = { vm.clearBudget(key); editing = null }) { Text("Remove") }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
fun SettingsScreen(lock: AppLock, activity: FragmentActivity, vm: MainViewModel, onLockNow: () -> Unit, onChangePin: () -> Unit) {
    val ctx = LocalContext.current
    val bioAvailable = remember { canUseBiometric(ctx) }
    var bio by remember { mutableStateOf(lock.biometricEnabled) }
    var scanMsg by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { Text("Security", style = MaterialTheme.typography.titleMedium) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Fingerprint or face unlock")
                            if (!bioAvailable) Text("Not set up on this device", style = MaterialTheme.typography.bodySmall)
                            else if (!lock.hasPin) Text("Create a PIN first", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = bio, enabled = bioAvailable && lock.hasPin,
                            onCheckedChange = { on ->
                                if (on) promptBiometric(activity) { lock.biometricEnabled = true; bio = true }
                                else { lock.biometricEnabled = false; bio = false }
                            }
                        )
                    }
                    TextButton(onClick = onChangePin) { Text(if (lock.hasPin) "Change PIN" else "Set a PIN") }
                    if (lock.hasPin) TextButton(onClick = onLockNow) { Text("Lock now") }
                }
            }
        }
        item { Text("Data", style = MaterialTheme.typography.titleMedium) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    TextButton(onClick = {
                        vm.export { shareCsv(ctx, it) }
                    }) { Text("Export transactions (CSV)") }
                    TextButton(onClick = {
                        vm.scanOldMessages(90) { n ->
                            scanMsg = when {
                                n < 0 -> "Allow SMS access first (Settings > Apps > SpendPulse > Permissions)."
                                n == 0 -> "No new bank messages found."
                                else -> "Added $n transactions from old messages."
                            }
                        }
                    }) { Text("Scan old messages (last 90 days)") }
                    scanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp)) }
                    TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                        Text("UPI notification access")
                    }
                }
            }
        }
        item { Text("Your transactions stay on this device. SpendPulse does not upload them.", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun AddCashDialog(onDismiss: () -> Unit, onSave: (Double, String) -> Unit) {
    var amt by remember { mutableStateOf("") }
    var who by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add cash expense") },
        text = {
            Column {
                OutlinedTextField(amt, { amt = it; err = false }, label = { Text("Amount (₹)") }, singleLine = true, isError = err,
                    supportingText = { if (err) Text("Enter an amount greater than 0") })
                OutlinedTextField(who, { who = it }, label = { Text("Paid to") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amt.toDoubleOrNull()
                if (a != null && a > 0) onSave(a, who) else err = true
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun TrackingCard() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val sms = remember(tick) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val listener = remember(tick) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }

    if (sms && listener) {
        Text("● Auto-tracking on · bank SMS and UPI alerts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        return
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Finish setup for automatic tracking", style = MaterialTheme.typography.titleSmall)
            if (!sms) TextButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            }) { Text("Allow SMS access") }
            if (!listener) TextButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }) { Text("Allow UPI notification access") }
        }
    }
}
