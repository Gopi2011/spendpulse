package com.spendpulse.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import com.spendpulse.security.Access
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.OwnAccounts
import com.spendpulse.data.Instrument
import com.spendpulse.data.SmsAlertFloor
import com.spendpulse.data.Txn
import com.spendpulse.parser.Categorizer
import com.spendpulse.security.AppLock
import com.spendpulse.security.canUseBiometric
import com.spendpulse.security.promptBiometric
import java.text.DateFormat
import java.util.Calendar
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
/** Names the user gave payees. Provided once at the root so every screen shows the same name. */
val LocalPayeeNames = compositionLocalOf<Map<String, String>> { emptyMap() }

/** What to call this payment's payee on screen: the user's name for it, else the alert's. */
@Composable
fun payeeName(t: Txn): String =
    LocalPayeeNames.current[t.vpa ?: t.merchant.lowercase()] ?: t.merchant

@Composable
fun AppRoot(vm: MainViewModel, lock: AppLock, activity: FragmentActivity, onLockNow: () -> Unit) {
    val names by vm.payeeNames.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalPayeeNames provides names) {
        AppRootBody(vm, lock, activity, onLockNow)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRootBody(vm: MainViewModel, lock: AppLock, activity: FragmentActivity, onLockNow: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var changingPin by remember { mutableStateOf(false) }
    // The Quick Settings tile asks for "Add cash" to open the next time the app is on screen.
    val openCash by QuickAddBus.openCash.collectAsState()
    LaunchedEffect(openCash) { if (openCash) { tab = 0; showAdd = true; QuickAddBus.openCash.value = false } }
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
        topBar = {
            val masked = AmountMask.hidden
            TopAppBar(
                title = { Text("SpendPulse", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton({ AmountMask.toggle() }) {
                        Icon(
                            if (masked) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (masked) "Show amounts" else "Hide amounts"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, contentDescription = label) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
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
    if (showAdd) AddCashDialog({ showAdd = false }, { a, w, at -> vm.addCash(a, w, at); showAdd = false })
    sheetTxn?.let { t ->
        TxnSheet(t, vm, onDismiss = { vm.selected.value = null }) { tab = 1 }
    }
}

@Composable
fun HomeScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel, onAddCash: () -> Unit, onTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    // Dot colours follow the category order, so a category keeps its colour across the charts.
    val allCategories by CategoryStore.all.collectAsState()
    // A voice phrase or a scanned bill opens the Add cash sheet already filled in.
    var prefill by remember { mutableStateOf<Pair<String, String>?>(null) }
    var payTarget by remember { mutableStateOf<com.spendpulse.parser.UpiTarget?>(null) }
    Box {
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) }
        // One item for the status cards: each of them draws nothing when it has nothing to say,
        // and as separate items every empty one still added a 12dp gap under the green chip.
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
                TrackingCard()
                SmallPaymentsNotice()
                ChargedTwiceCard(vm)
                NoteNudge(d, vm)
            }
        }
        item { HeroBlock(d, budgets["Total"]) }
        item { CardsRow(vm) { onTab(1) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onAddCash, Modifier.weight(1f)) { Text("＋ Add cash") }
                FilledTonalButton({ onTab(2) }, Modifier.weight(1f)) { Text("◔ Budgets") }
                FilledTonalButton({ vm.export { shareCsv(ctx, it) } }, Modifier.weight(1f)) { Text("⇪ Export") }
            }
        }
        item {
            QuickCaptureRow(
                onVoice = { q -> prefill = (q.amountPaise / 100).toString() to q.merchant },
                onBill = { b -> prefill = (b.amountPaise?.let { (it / 100).toString() } ?: "") to (b.merchant ?: "") },
                onScanPay = { t -> payTarget = t }
            )
        }
        item { DayByDay(d, allCategories) { t -> vm.selected.value = t.id } }
        item {
            val plan by com.spendpulse.data.MoneyPlan.plan.collectAsState()
            StatsRow(d, budgets["Total"], planSummary(d, plan)?.leftToSpend)
        }
        item { MoneyFlow(d) }
        item {
            val people by vm.people.collectAsStateWithLifecycle()
            PeopleOrbit(people) { p -> vm.showPerson(p); onTab(1) }
        }
        item { RecurringCard(vm) }
        item { BankChargesCard(vm) { onTab(1) } }
        item { EmisCard(vm, d) }
        item {
            val subs by vm.recurring.collectAsStateWithLifecycle()
            RecentCard(d.txns.take(5), subs.map { it.merchant }, { vm.selected.value = it }) { onTab(1) }
        }
        item { TopMerchants(d.topMerchants) }
        item { Spacer(Modifier.height(72.dp)) }
    }
    prefill?.let { (amt, who) ->
        AddCashDialog({ prefill = null }, { a, w, at -> vm.addCash(a, w, at); prefill = null }, amt, who)
    }
    payTarget?.let { t -> ScanPayDialog(t) { payTarget = null } }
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
            MerchantMark(t.merchant)
            Column(Modifier.weight(1f)) {
                Text(payeeName(t), fontWeight = FontWeight.SemiBold, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(t.category)
                    if (recurring) Chip("repeats", MaterialTheme.colorScheme.secondary)
                    if (t.splitWays > 1) Chip("split ${t.splitWays}")
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.timestamp)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (t.note.isNotBlank()) Text(
                    "\u201C" + t.note + "\u201D",
                    style = MaterialTheme.typography.labelMedium,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp)
                )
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
fun StatsRow(d: Dashboard, limit: Long?, planLeft: Long? = null) {
    // A payday plan knows best what is left; then a budget; then the month's income. Without
    // any of them there is nothing honest to divide, so the tile says what would make it work.
    val ceiling = planLeft?.let { it + d.spent } ?: limit ?: d.income.takeIf { it > 0 }
    val perDay = d.spent / d.elapsedDays.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        if (d.isCurrentMonth) {
            if (ceiling != null) StatTile(
                "Safe a day", rupees(((ceiling - d.spent) / d.daysLeft.coerceAtLeast(1)).coerceAtLeast(0)),
                "${d.daysLeft} " + (if (d.daysLeft == 1) "day" else "days") + " left", Modifier.weight(1f)
            ) else StatTile("Safe a day", "\u2014", "set a budget", Modifier.weight(1f))
        } else {
            StatTile("Biggest day", rupees(d.daily.maxOrNull() ?: 0L), "that month", Modifier.weight(1f))
        }
        StatTile("No-spend", d.noSpendDays.toString(), if (d.noSpendDays == 1) "day" else "days", Modifier.weight(1f))
        StatTile("Average", rupees(perDay), "a day", Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, value: String, foot: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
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

/**
 * The payment that just landed, before you forget what it was for. UPI transfers to a person
 * carry no merchant name, so a note is the only thing that will make sense of them later.
 */
@Composable
fun NoteNudge(d: Dashboard, vm: MainViewModel) {
    // Only the single most recent untagged payment, and EMI instalments are never asked about.
    val target = remember(d.txns) {
        d.txns.filter {
            it.isDebit && it.note.isBlank() && !it.excluded &&
                it.source != com.spendpulse.data.Source.EMI &&
                (it.isPerson || it.category == "Other") &&
                System.currentTimeMillis() - it.timestamp < 48L * 60 * 60 * 1000
        }.maxByOrNull { it.timestamp }
    } ?: return
    var note by remember(target.id) { mutableStateOf("") }
    var done by remember(target.id) { mutableStateOf(false) }
    if (done) return

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                rupees(target.amountPaise) + " to " + payeeName(target),
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "What was this for?",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                OutlinedTextField(
                    note, { note = it }, Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                    placeholder = { Text("e.g. trip amount") }, singleLine = true
                )
                Button(
                    {
                        if (note.isNotBlank()) {
                            vm.setNote(target, note)
                            Categorizer.fromNote(note)?.let { hint ->
                                val made = CategoryStore.add(hint)
                                if (made != target.category) vm.setCategory(target, made, false)
                            }
                            done = true
                        } else done = true
                    },
                    shape = CircleShape
                ) { Text(if (note.isBlank()) "Skip" else "Save") }
            }
            if (note.isNotBlank()) Categorizer.fromNote(note)?.let { hint ->
                Text(
                    "Filing it under " + hint + ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

/** Tap any transaction: recategorize, add a note, split the bill, or leave it out of totals. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TxnSheet(t: Txn, vm: MainViewModel, onDismiss: () -> Unit, onGoToActivity: () -> Unit) {
    val subs by vm.recurring.collectAsStateWithLifecycle()
    var note by remember(t.id) { mutableStateOf(t.note) }
    var personName by remember(t.id) { mutableStateOf("") }
    var askRule by remember(t.id) { mutableStateOf<String?>(null) }
    var emiOpen by remember(t.id) { mutableStateOf(false) }
    var confirmDelete by remember(t.id) { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = { vm.setNote(t, note); onDismiss() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                Column {
                    Text(payeeName(t), style = MaterialTheme.typography.titleLarge)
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
            val allCats by CategoryStore.all.collectAsState()
            var adding by remember { mutableStateOf(false) }
            var newCat by remember { mutableStateOf("") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allCats.forEach { c ->
                    FilterChip(
                        selected = c == t.category, shape = CircleShape, label = { Text(c) },
                        onClick = { if (c != t.category) askRule = c }
                    )
                }
                FilterChip(
                    selected = adding, shape = CircleShape, label = { Text("+ New") },
                    onClick = { adding = !adding }
                )
            }
            if (adding) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    OutlinedTextField(
                        newCat, { newCat = it }, Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                        placeholder = { Text("Name it \u2014 Trip, Rent, Gifts\u2026") }, singleLine = true
                    )
                    Button(
                        {
                            val made = CategoryStore.add(newCat)
                            if (made.isNotEmpty()) { newCat = ""; adding = false; if (made != t.category) askRule = made }
                        },
                        shape = CircleShape
                    ) { Text("Add") }
                }
            }

            SheetLabel(if (t.isPerson) "Who is this?" else "Payee name")
            val shown = payeeName(t)
            val sharedName = t.vpa != null || !t.merchant.equals("Unknown", ignoreCase = true)
            var renamed by remember(t.id) { mutableStateOf<String?>(null) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                OutlinedTextField(
                    personName, { personName = it; renamed = null }, Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                    placeholder = { Text(if (shown == "Unknown") "Who was this? e.g. Milk man" else shown) },
                    singleLine = true
                )
                Button(
                    {
                        if (personName.isNotBlank()) vm.renamePayee(t, personName) { all ->
                            renamed = if (all) "Saved for every payment to them." else "Saved for this payment."
                            personName = ""
                        }
                    },
                    shape = CircleShape
                ) { Text("Save") }
            }
            Text(
                renamed ?: if (sharedName) "The name covers every payment to them, now and later."
                else "This alert named no one, so only this payment gets the name.",
                style = MaterialTheme.typography.labelSmall,
                color = if (renamed != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )

            PlanChips(t)

            SheetLabel("Note")
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
                placeholder = { Text("What was this for? e.g. trip amount") }, singleLine = true
            )

            val hinted = Categorizer.fromNote(note)
            if (hinted != null && !hinted.equals(t.category, true)) {
                val fresh = allCats.none { it.equals(hinted, true) }
                Spacer(Modifier.height(10.dp))
                Button(
                    { askRule = CategoryStore.add(hinted) },
                    shape = CircleShape
                ) { Text((if (fresh) "Create \u201C" else "Use \u201C") + hinted + "\u201D") }
                Text(
                    "Your note reads like " + hinted +
                        (if (fresh) ", which you do not have yet." else "."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Text(
                "Notes are searchable in Activity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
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

            val own by OwnAccounts.keys.collectAsState()
            val isOwn = OwnAccounts.keyOf(t) in own
            if (t.merchant != "Unknown") {
                TextButton(
                    { if (isOwn) vm.unmarkOwnAccount(t) else vm.markOwnAccount(t) },
                    Modifier.fillMaxWidth().padding(top = 16.dp)
                ) {
                    Text(
                        if (isOwn) "Not my own account \u2014 count it again"
                        else "This is my own account \u2014 leave it out of spending"
                    )
                }
                if (!isOwn) Text(
                    "Every payment to or from this payee will be left out, including future ones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            // A big one-off charge can be spread over months so it doesn't swamp this month.
            if (t.isDebit && t.source != com.spendpulse.data.Source.EMI && !isOwn && t.amountPaise >= 3_00_000L) {
                TextButton({ emiOpen = true }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("Pay in instalments (EMI)")
                }
            }
            if (t.source == com.spendpulse.data.Source.EMI) Text(
                "Part of your ${t.merchant} EMI \u00b7 ${t.note}. Manage it from the EMIs card on Home.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.toggleExcluded(t) }, Modifier.weight(1f), shape = CircleShape) {
                    Text(if (t.excluded) "Count it again" else "Leave out")
                }
                Button({ vm.setNote(t, note); onDismiss() }, Modifier.weight(1f), shape = CircleShape) { Text("Done") }
            }
            // Delete, for a stray duplicate of the same payment. Two taps so it isn't by accident.
            TextButton(
                { if (confirmDelete) { vm.delete(t); onDismiss() } else confirmDelete = true },
                Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Text(
                    if (confirmDelete) "Tap again to delete this entry" else "Delete (it's a duplicate)",
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (emiOpen) EmiDialog(t, vm) { emiOpen = false; onDismiss() }
        }
    }

    askRule?.let { c ->
        AlertDialog(
            onDismissRequest = { askRule = null },
            title = { Text("Change category to $c?") },
            text = { Text("Always categorize payments to ${payeeName(t)} as $c?") },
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
            val card by vm.cardKey.collectAsStateWithLifecycle()
            card?.let {
                val parts = it.split("|")
                AssistChip(
                    onClick = { vm.clearCard() },
                    label = { Text(parts[0] + (parts.getOrNull(1)?.takeIf { d4 -> d4 != "-" }?.let { d4 -> "  ••$d4" } ?: "") + "   ✕") },
                    shape = CircleShape
                )
            }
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
            text = { Text("Always categorize payments to ${payeeName(t)} as $c?") },
            confirmButton = { TextButton(onClick = { vm.setCategory(t, c, true); pending = null }) { Text("Always") } },
            dismissButton = { TextButton(onClick = { vm.setCategory(t, c, false); pending = null }) { Text("Just this one") } }
        )
    }
}

@Composable
fun BudgetsScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel) {
    var editing by remember { mutableStateOf<String?>(null) }
    val keys = listOf("Total") + CategoryStore.all.collectAsState().value
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) }
        item { PaydayPlanCard(d) }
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
                        val tone = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("${rupees(spent)} of ${rupees(limit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (over) "${rupees(spent - limit)} over" else "${rupees(limit - spent)} left",
                                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = tone
                            )
                        }
                        LinearProgressIndicator(
                            progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp),
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, gapSize = 0.dp,
                            drawStopIndicator = {}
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
        item { AlertFloorCard(vm) }
        item { Text("Appearance", style = MaterialTheme.typography.titleMedium) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThemeMode.values().forEach { m ->
                            ThemeTile(m, ThemePref.mode == m, Modifier.weight(1f)) { ThemePref.set(ctx, m) }
                        }
                    }
                    Text(
                        "System follows your phone's light or dark setting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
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
                    if (bio) {
                        var kindKey by remember { mutableStateOf(lock.biometricKind ?: "fp") }
                        Spacer(Modifier.height(10.dp))
                        Text("Show on the lock screen", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("face" to "Face", "fp" to "Fingerprint").forEach { (key, label) ->
                                FilterChip(
                                    selected = kindKey == key,
                                    onClick = { lock.biometricKind = key; kindKey = key },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Text(
                            "Your phone decides which it can actually do. SpendPulse asks for whichever " +
                                "you pick here and falls back to the PIN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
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
                    var importMsg by remember { mutableStateOf("") }
                    val pick = rememberLauncherForActivityResult(
                        ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri == null) return@rememberLauncherForActivityResult
                        importMsg = "Reading\u2026"
                        try {
                            val text = ctx.contentResolver.openInputStream(uri)
                                ?.bufferedReader()?.use { it.readText() }.orEmpty()
                            if (text.isBlank()) importMsg = "That file was empty."
                            else vm.importStatement(text) { importMsg = it }
                        } catch (e: Throwable) {
                            importMsg = "Could not open that file."
                        }
                    }
                    TextButton(onClick = {
                        importMsg = ""
                        // Some file pickers label CSV as text/plain or give it no type at all.
                        pick.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                    }) { Text("Import a bank statement (CSV)") }
                    Text(
                        "From 1 January 2027 banks stop texting for UPI payments of \u20B9500 and under, " +
                            "so a monthly statement import keeps the small ones in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (importMsg.isNotBlank()) Text(
                        importMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline)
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
                    var rebuilding by remember { mutableStateOf(false) }
                    TextButton(enabled = !rebuilding, onClick = {
                        rebuilding = true
                        scanMsg = "Reading your inbox again\u2026"
                        vm.rebuildFromInbox { r ->
                            rebuilding = false
                            scanMsg = when {
                                r == null -> "Allow SMS access first (Settings > Apps > SpendPulse > Permissions)."
                                r.fixed == 0 && r.added == 0 -> "Everything already matches your messages."
                                else -> "Corrected ${r.fixed} payments and added ${r.added} that were missed. " +
                                    "Your categories, notes and names were kept."
                            }
                        }
                    }) { Text(if (rebuilding) "Rebuilding\u2026" else "Rebuild from inbox (fixes stray cards and names)") }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Show merchant icons")
                            Text(
                                "Fetches each shop's own icon. Only the shop's web address is sent.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = MerchantIcons.enabled,
                            onCheckedChange = { MerchantIcons.set(ctx, it) }
                        )
                    }
                    var health by remember { mutableStateOf(com.spendpulse.Telemetry.enabled(ctx)) }
                    if (com.spendpulse.Telemetry.PROJECT_ID.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Send app health to the developer")
                            Text(
                                "Build, phone model, whether SMS and notification access are on, how many " +
                                    "payments were found, and crash reports. Never amounts, shops, banks or messages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = health, onCheckedChange = { health = it; com.spendpulse.Telemetry.setEnabled(ctx, it) })
                    }
                    if (health && com.spendpulse.Telemetry.PROJECT_ID.isNotBlank()) {
                        var who by remember { mutableStateOf(com.spendpulse.Telemetry.name(ctx)) }
                        OutlinedTextField(
                            who, { who = it; com.spendpulse.Telemetry.setName(ctx, it) },
                            Modifier.fillMaxWidth().padding(top = 6.dp), shape = MaterialTheme.shapes.small,
                            label = { Text("Your name for the developer (optional)") }, singleLine = true
                        )
                    }
                    TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                        Text("UPI notification access")
                    }
                }
            }
        }
        item {
            Text(
                "Your transactions stay on this device. SpendPulse does not upload them.\n" +
                    "Deleting a bank message from your inbox does not remove the expense: it was saved when the alert arrived.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AddCashDialog(
    onDismiss: () -> Unit, onSave: (Double, String, Long) -> Unit,
    initialAmount: String = "", initialMerchant: String = ""
) {
    var amt by remember { mutableStateOf(initialAmount) }
    var who by remember { mutableStateOf(initialMerchant) }
    var err by remember { mutableStateOf(false) }
    // Cash is usually entered after the fact, so the date has to be editable.
    var at by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var picking by remember { mutableStateOf(false) }
    val dayLabel = remember(at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) }

    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = at)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    // The picker works in UTC midnight; keep the time of day already on the entry.
                    picker.selectedDateMillis?.let { at = it + localNoonOffset() }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ picking = false }) { Text("Cancel") } }
        ) { DatePicker(state = picker) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add cash expense") },
        text = {
            Column {
                OutlinedTextField(amt, { amt = it; err = false }, label = { Text("Amount (₹)") }, singleLine = true, isError = err,
                    supportingText = { if (err) Text("Enter an amount greater than 0") })
                OutlinedTextField(who, { who = it }, label = { Text("Paid to") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text("Date · " + dayLabel) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amt.toDoubleOrNull()
                if (a != null && a > 0) onSave(a, who, at) else err = true
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Midday in the phone's own zone, so a date picked in UTC lands on the same calendar day here. */
private fun localNoonOffset(): Long {
    val c = Calendar.getInstance()
    return 12L * 60 * 60 * 1000 - c.get(Calendar.ZONE_OFFSET) - c.get(Calendar.DST_OFFSET)
}

@Composable
fun TrackingCard() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var late by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    // Some phones record the change a moment after Settings closes, so look once more.
    LaunchedEffect(tick) { kotlinx.coroutines.delay(1_200); late++ }
    val sms = remember(tick, late) { Access.sms(ctx) }
    val listener = remember(tick, late) { Access.notifications(ctx) }

    if (sms && listener) {
        val ok = MaterialTheme.colorScheme.tertiary
        Surface(shape = CircleShape, color = ok.copy(alpha = .14f)) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(8.dp).background(ok, CircleShape))
                Text("Auto-tracking on: bank SMS and UPI alerts", style = MaterialTheme.typography.labelMedium, color = ok)
            }
        }
        return
    }
    // First run: open the picture guide by itself once. Afterwards it is a button away.
    var guide by remember { mutableStateOf(!SetupGuideSeen.get(ctx)) }
    // Counted as seen the moment it opens. Leaving for Settings can end the app before the
    // guide is closed, and it was then offered again on every start.
    LaunchedEffect(Unit) { SetupGuideSeen.set(ctx) }
    if (guide) SetupGuide { SetupGuideSeen.set(ctx); guide = false }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Finish setup for automatic tracking", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("Turn on both to add bank alerts for you.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            // Says which one is still off, so a permission that was granted is visibly ticked.
            AccessRow("Bank SMS access", sms, if (sms) "" else Access.smsDetail(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            }
            AccessRow("UPI notification access", listener, if (listener) "" else Access.notificationsDetail(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            TextButton(onClick = { guide = true }) { Text("Show me how, step by step") }
            // Android 13 restricted notification-listener access for sideloaded apps, and
            // Android 15 did the same for SMS. The toggle stays greyed out until the user
            // taps "Allow restricted settings", which is buried in the app-info overflow menu.
            if (!sms || !listener) Text(
                "Greyed out? Android blocks these for apps installed outside the Play Store. " +
                    "On that screen tap \u22EE (top right) \u2192 Allow restricted settings, then come back.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** One permission: a ticked or crossed circle, what is wrong if it is off, and a button to fix it. */
@Composable
private fun AccessRow(label: String, on: Boolean, detail: String, onFix: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val tone = if (on) c.tertiary else c.error
    Surface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp), color = c.surface) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(28.dp).background(tone, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (on) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(16.dp), tint = c.surface)
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                Text(
                    if (on) "On" else if (detail.isEmpty()) "Off" else "Off: $detail",
                    style = MaterialTheme.typography.bodySmall, color = tone
                )
            }
            if (!on) Button(onClick = onFix, shape = CircleShape) { Text("Turn on") }
        }
    }
}

/** A small picture of the look it picks: left half and right half show the two grounds. */
@Composable
private fun ThemeTile(mode: ThemeMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val paper = Color(0xFFF7F4EE)
    val ink = Color(0xFF15120D)
    val grounds = when (mode) {
        ThemeMode.SYSTEM -> listOf(paper, ink)
        ThemeMode.LIGHT -> listOf(paper, paper)
        ThemeMode.DARK -> listOf(ink, ink)
    }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) c.primaryContainer else Color.Transparent)
            .border(2.dp, if (selected) c.primary else c.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp))) {
            grounds.forEach { g ->
                val dark = g == ink
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(g).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.fillMaxWidth(.7f).height(8.dp).background(if (dark) Color(0xFF5A5040) else Color(0xFFD9CFBD), RoundedCornerShape(4.dp)))
                    Box(Modifier.fillMaxWidth().height(18.dp).background(if (dark) Color(0xFF2A251C) else Color.White, RoundedCornerShape(5.dp)))
                }
            }
        }
        Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onPrimaryContainer else c.onSurface)
    }
}

/**
 * Money sent to people rather than shops, as a bar per person. Tapping a bar opens Activity
 * filtered to that person, which is the detail view.
 */
@Composable
fun PeopleCard(vm: MainViewModel) {
    val people by vm.people.collectAsStateWithLifecycle()
    if (people.isEmpty()) return
    val biggest = people.first().totalPaise.coerceAtLeast(1)
    val total = people.sumOf { it.totalPaise }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Sent to people", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(rupees(total), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            people.take(6).forEachIndexed { i, p ->
                val width = grow((p.totalPaise.toFloat() / biggest).coerceIn(0.04f, 1f), 700, i * 70)
                Column(
                    Modifier.fillMaxWidth().clickable { vm.showPerson(p) }.padding(vertical = 7.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(p.name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        Text(rupees(p.totalPaise), fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier.fillMaxWidth().height(10.dp).padding(top = 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    ) {
                        Box(
                            Modifier.fillMaxWidth(width).fillMaxHeight()
                                .background(DonutColors[i % DonutColors.size], CircleShape)
                        )
                    }
                    Text(
                        if (p.count == 1) "1 payment" else "${p.count} payments",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
            Text(
                "Tap anyone to see every payment",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/**
 * One card per bank account, laid out like the plastic itself so three accounts are told
 * apart at a glance. Tapping one filters every list to it; tapping it again clears that.
 */
@Composable
fun CardsRow(vm: MainViewModel, onSeeTransactions: () -> Unit) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val selected by vm.cardKey.collectAsStateWithLifecycle()
    if (cards.isEmpty()) return

    Column {
        Text(
            "Your accounts", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(cards) { _, c ->
                BankCard(card = c, selected = selected == c.key) {
                    vm.toggleCard(c); onSeeTransactions()
                }
            }
        }
    }
}

@Composable
private fun BankCard(card: CardAccount, selected: Boolean, onClick: () -> Unit) {
    val accent = bankColor(card.bank)
    val onAccent = onBankColor(accent)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = accent,
        contentColor = onAccent,
        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
        modifier = Modifier.width(252.dp).height(158.dp).clickable { onClick() }
    ) {
        Box {
            // A tonal disc for depth, drawn in the card's own ink. The Surface clips it.
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    onAccent.copy(alpha = .09f),
                    radius = 86.dp.toPx(),
                    center = Offset(size.width + 20.dp.toPx(), -24.dp.toPx())
                )
            }
            Column(Modifier.padding(horizontal = 17.dp, vertical = 16.dp), Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                    Text(card.bank, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(card.instrument.label, style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EmvChip(onAccent)
                    ContactlessMark(onAccent)
                }
                Text(
                    card.last4?.let { "•••• •••• •••• $it" } ?: "No card number in the alert",
                    fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp
                )
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                    Column {
                        Text("Spent this month", style = MaterialTheme.typography.labelMedium)
                        Text(rupees(card.spentPaise), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text(
                        if (card.count == 1) "1 payment" else "${card.count} payments",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

/** The gold square every card carries. Generic card furniture, not any bank's artwork. */
@Composable
private fun EmvChip(@Suppress("UNUSED_PARAMETER") tint: Color) {
    Box(Modifier.size(34.dp, 26.dp).background(ChipGold, RoundedCornerShape(5.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            val ink = ChipGoldInk
            val w = 1.4.dp.toPx()
            drawLine(ink, Offset(size.width * .37f, 0f), Offset(size.width * .37f, size.height), w)
            drawLine(ink, Offset(size.width * .63f, 0f), Offset(size.width * .63f, size.height), w)
            drawLine(ink, Offset(0f, size.height * .33f), Offset(size.width, size.height * .33f), w)
            drawLine(ink, Offset(0f, size.height * .67f), Offset(size.width, size.height * .67f), w)
        }
    }
}

/** The contactless arcs. */
@Composable
private fun ContactlessMark(tint: Color) {
    Canvas(Modifier.size(17.dp, 22.dp)) {
        val stroke = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        listOf(.30f, .46f, .62f).forEach { f ->
            val r = size.height * f
            drawArc(
                color = tint.copy(alpha = .6f), startAngle = -50f, sweepAngle = 100f, useCenter = false,
                topLeft = Offset(-r * .5f, size.height / 2 - r),
                size = Size(r * 2, r * 2), style = stroke
            )
        }
    }
}

/**
 * The merchant's own icon where we can fetch one, and the coloured initial everywhere else.
 * The initial also stands in while the icon loads and whenever it fails, so a row never
 * sits empty and the list does not jump about.
 */
@Composable
fun MerchantMark(merchant: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val mark = merchantColor(merchant)
    val url = merchantIconUrl(merchant)
    val letter: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(merchant.take(1).uppercase(), fontWeight = FontWeight.Bold, color = mark)
        }
    }
    Box(
        Modifier.size(size).background(mark.copy(alpha = .18f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (url == null) letter()
        else coil.compose.SubcomposeAsyncImage(
            model = url,
            contentDescription = merchant,
            modifier = Modifier.size(size * 0.6f).clip(RoundedCornerShape(7.dp)),
            loading = { letter() },
            error = { letter() }
        )
    }
}

/**
 * Small payments are the gap the January 2027 rule opens up. Banks only have to text above
 * Rs 500, so without the notification listener a chai or an auto fare leaves no trace at all.
 * The warning only appears when the listener is off, because that is the only time it is true.
 */
@Composable
fun SmallPaymentsNotice() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var late by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(tick) { kotlinx.coroutines.delay(1_200); late++ }
    val listening = remember(tick, late) { Access.notifications(ctx) }
    if (listening) return

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                if (SmsAlertFloor.inForce()) "Payments under ₹500 are going unrecorded"
                else "Payments under ₹500 stop being texted on 1 January",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                "Banks only have to send an SMS for amounts above ₹500. Most have stopped below " +
                    "that, so SpendPulse needs UPI notification access to catch small payments.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(top = 6.dp)
            )
            TextButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }) { Text("Turn on notification access") }
        }
    }
}

/** What each of your banks will and will not text you about. */
@Composable
fun AlertFloorCard(vm: MainViewModel) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    if (cards.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(
                "SMS from 1 January 2027", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // The floor is set per bank, so a bank with two cards is still one line.
            cards.map { it.bank }.filter { it != "Other" }.distinct().forEach { bank ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(bank, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "above " + rupees(SmsAlertFloor.forBank(bank)) + " only",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                "Anything at or below those amounts arrives through UPI notifications instead, " +
                    "or on your statement at the end of the month.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
