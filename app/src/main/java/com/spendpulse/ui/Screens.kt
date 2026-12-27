package com.spendpulse.ui

import androidx.compose.material3.FilterChip
import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import com.spendpulse.data.CardAccount
import com.spendpulse.data.ExcelReport
import com.spendpulse.data.FilingUndo
import com.spendpulse.data.Reach
import com.spendpulse.data.SUB_BUDGET
import com.spendpulse.data.subBudgetKey
import com.spendpulse.security.Access
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.spendpulse.data.NoticeType
import com.spendpulse.data.SmsAlertFloor
import com.spendpulse.data.Txn
import com.spendpulse.parser.Categorizer
import com.spendpulse.security.AppLock
import kotlinx.coroutines.launch
import com.spendpulse.security.canUseBiometric
import com.spendpulse.security.promptBiometric
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private val pad = PaddingValues(16.dp)
private val gap = Arrangement.spacedBy(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
/** Names the user gave payees. Provided once at the root so every screen shows the same name. */
val LocalPayeeNames = compositionLocalOf<Map<String, String>> { emptyMap() }

/** What to call this payment's payee on screen: the user's name for it, else the alert's. */
@Composable
fun payeeName(t: Txn): String =
    com.spendpulse.data.Payee.label(t, LocalPayeeNames.current) ?: com.spendpulse.data.Payee.clean(t.merchant)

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
    var showFan by remember { mutableStateOf(false) }
    // The Quick Settings tile asks for "Add cash" to open the next time the app is on screen.
    val openCash by QuickAddBus.openCash.collectAsState()
    LaunchedEffect(openCash) { if (openCash) { tab = 0; showAdd = true; QuickAddBus.openCash.value = false } }
    // A tapped reminder asks for the Upcoming screen.
    val openDues by DuesBus.open.collectAsState()
    LaunchedEffect(openDues) { if (openDues) { tab = 6; DuesBus.open.value = false } }
    val d by vm.state.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val sheetTxn by vm.sheetTxn.collectAsStateWithLifecycle()

    if (changingPin) {
        BackHandler { changingPin = false }
        PinSetupScreen(lock, activity, allowSkip = false) { changingPin = false }
        return
    }
    // Back walks through the screens you came from. On Home it takes two presses to leave.
    var visited by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var shownTab by rememberSaveable { mutableIntStateOf(tab) }
    LaunchedEffect(tab) {
        if (tab == shownTab) return@LaunchedEffect
        // Home is the start, so arriving there forgets the trail.
        visited = if (tab == 0) emptyList() else (visited - tab - shownTab) + shownTab
        shownTab = tab
    }
    var lastBack by remember { mutableLongStateOf(0L) }
    BackHandler {
        val previous = visited.lastOrNull() ?: if (tab != 0) 0 else null
        if (previous != null) {
            visited = visited.dropLast(1)
            shownTab = previous
            tab = previous
        } else if (android.os.SystemClock.elapsedRealtime() - lastBack < 2_000) {
            activity.finish()
        } else {
            lastBack = android.os.SystemClock.elapsedRealtime()
            android.widget.Toast.makeText(activity, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val tabs = listOf(
        "Home" to Icons.Filled.Home, "Insights" to Icons.Filled.DateRange, "Activity" to Icons.AutoMirrored.Filled.List,
        "Budgets" to Icons.Filled.PieChart
    )
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BrandBar(onNotices = { tab = 7 }, onSettings = { tab = 4 })
        },
        bottomBar = { FloatingBar(tabs, tab, showFan, { if (it == 2) vm.resetActivity(); tab = it }) { showFan = true } }
    ) { inner ->
        // Changing tabs has no direction: one screen simply fades into the next.
        AnimatedContent<Int>(
            targetState = tab,
            transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(90))) },
            modifier = Modifier.padding(inner), label = "tab"
        ) { current ->
            // A fresh flag for each screen, so opening a tab never slides.
            val flag = remember { ScrollFlag() }
            CompositionLocalProvider(LocalScrollFlag provides flag) {
                Box(Modifier.fillMaxSize().nestedScroll(flag)) {
                    when (current) {
                        0 -> HomeScreen(d, budgets, vm) { tab = it }
                        1 -> InsightsScreen(d, budgets, vm) { tab = it }
                        2 -> ActivityScreen(d, vm)
                        3 -> BudgetsScreen(d, budgets, vm) { tab = 5 }
                        4 -> SettingsScreen(lock, activity, vm, onLockNow, { tab = 5 }) { changingPin = true }
                        6 -> DuesScreen(vm) { activity.onBackPressedDispatcher.onBackPressed() }
                        7 -> NoticesScreen { n ->
                            when (n.type) {
                                NoticeType.BUDGET -> tab = 3
                                NoticeType.DUE -> tab = 6
                                NoticeType.REVIEW -> tab = 0
                                else -> vm.selected.value = n.target
                            }
                            Unit
                        }
                        else -> CategoriesScreen(vm, { activity.onBackPressedDispatcher.onBackPressed() }) { name ->
                            // Show what is filed there, across all months.
                            vm.showOnly(name, TxnFilter.ALL, everyMonth = true); tab = 2
                        }
                    }
                }
            }
        }
    }
    QuickFan(showFan, vm, onDismiss = { showFan = false }) { showAdd = true }
    }
    if (showAdd) AddCashDialog({ showAdd = false }, { a, w, at, c, s -> vm.addCash(a, w, at, c, s); showAdd = false })
    sheetTxn?.let { t ->
        TxnSheet(t, vm, onDismiss = { vm.selected.value = null }) { tab = 2 }
    }
}

@Composable
fun HomeScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel, onTab: (Int) -> Unit) {
    // One figure for every card on this screen, so they cannot disagree.
    val plan by com.spendpulse.data.MoneyPlan.plan.collectAsState()
    val budget = homeBudget(d, budgets, plan)
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { Box(Modifier.enter(0)) { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) } }
        // One item for the status cards: each of them draws nothing when it has nothing to say,
        // and as separate items every empty one still added a 12dp gap under the green chip.
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
                TrackingCard()
                ReviewCard(vm)
                SmallPaymentsNotice()
                ChargedTwiceCard(vm)
                NoteNudge(d, vm)
            }
        }
        item { Box(Modifier.enter(0)) { HeroBlock(d, budget) } }
        if (d.isCurrentMonth) item { Box(Modifier.enter(1)) { DuesHomeCard(vm, d, budget) { onTab(6) } } }
        item { Box(Modifier.enter(1)) { HomeTiles(d, budget, { onTab(1) }, { onTab(3) }) } }
        if (d.prevByCategory.isNotEmpty()) item { Box(Modifier.enter(2)) { CompareCard(d) { onTab(1) } } }
        item {
            val subs by vm.recurring.collectAsStateWithLifecycle()
            RecentCard(d.txns.take(5), subs.map { it.merchant }, { vm.selected.value = it }) { onTab(2) }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

/** Everything about where the money went, kept off Home so that stays simple. */
@Composable
fun InsightsScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel, onTab: (Int) -> Unit) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val rhythm = rememberRhythm(d)
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(state = scroll, contentPadding = pad, verticalArrangement = gap) {
        item { Text("Spending", Modifier.enter(0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        item { Box(Modifier.enter(0)) { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Overview", "People & cards", "Bills").forEachIndexed { i, label ->
                    FilterChip(selected = section == i, onClick = { section = i }, label = { Text(label) }, shape = CircleShape)
                }
            }
        }
        if (section == 0) {
            // Folding a long list goes back to the rhythm card, the fourth item here.
            dailyRhythm(rhythm, onLess = { scope.launch { scroll.scrollToItem(3) } }) { t -> vm.selected.value = t.id }
            // Keyed, so they stay put while the list above them grows and shrinks.
            item(key = "stats") {
                val plan by com.spendpulse.data.MoneyPlan.plan.collectAsState()
                StatsRow(d, budgets["Total"], planSummary(d, plan)?.leftToSpend)
            }
            item(key = "flow") { MoneyFlow(d) }
            item(key = "merchants") { TopMerchants(d.txns) { vm.selected.value = it } }
        }
        if (section == 1) {
            item { CardsRow(vm) { onTab(2) } }
            item {
                val people by vm.people.collectAsStateWithLifecycle()
                val cards by vm.cards.collectAsStateWithLifecycle()
                PeopleOrbit(people) { p -> vm.showPerson(p); onTab(2) }
                if (people.isEmpty() && cards.isEmpty()) Text("No cards or payments to people this month.")
            }
        }
        if (section == 2) {
            item { RecurringCard(vm) { onTab(2) } }
            item { BankChargesCard(vm) { onTab(2) } }
            item { EmisCard(vm, d) }
        }
        item { Spacer(Modifier.height(72.dp)) }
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
                .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
                .padding(vertical = 13.dp)
                .alpha(if (t.excluded) .45f else 1f),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).background(pastelFor(t.category).color, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                val sub = subIcon(t)
                if (sub != null) SubMark(t.category, sub, 36.dp)
                else if (merchantDomain(t.merchant) != null) MerchantMark(t.merchant)
                else ArtView(artFor(t.category), Modifier.size(34.dp), float = false)
            }
            Column(Modifier.weight(1f)) {
                Text(payeeName(t), fontWeight = FontWeight.SemiBold, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(t.category + (t.subCategory?.let { " \u00b7 $it" } ?: ""))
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
                fontWeight = FontWeight.Medium,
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
    val ceiling = planLeft?.let { it + d.spent } ?: limit ?: (d.income + d.carried).takeIf { it > 0 }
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
    val tone = when (label) { "No-spend" -> Pastel.PEACH; "Average" -> Pastel.LILAC; else -> Pastel.YELLOW }
    Card(modifier.enter(1), colors = CardDefaults.cardColors(containerColor = tone.color)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
            Text(foot, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun RecurringCard(vm: MainViewModel, onOpen: () -> Unit) {
    val subs by vm.recurring.collectAsStateWithLifecycle()
    RepeatsCard(subs) {
        // Show this merchant's payments in Activity, across all months.
        vm.showOnly(it.merchant, TxnFilter.ALL, everyMonth = true); onOpen()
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

    Card(Modifier.fillMaxWidth().enter()) {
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
                                if (made != target.category) vm.setCategory(target, made)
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
    val firstNote = remember(t.id) { t.note }
    // Only a note that was typed here: the app may have written one of its own since this opened.
    fun saveNote() { if (note != firstNote) vm.setNote(t, note) }
    var personName by remember(t.id) { mutableStateOf("") }
    var emiOpen by remember(t.id) { mutableStateOf(false) }
    var confirmDelete by remember(t.id) { mutableStateOf(false) }
    var editOpen by remember(t.id) { mutableStateOf(false) }
    // The category and sub-category just picked, waiting for the popup's answer.
    var refile by remember(t.id) { mutableStateOf<Pair<String, String?>?>(null) }
    var undo by remember(t.id) { mutableStateOf<FilingUndo?>(null) }
    // Without a payee there are no other payments to ask about.
    val knownPayee = t.vpa != null || com.spendpulse.data.Payee.isNamed(t.merchant)
    fun pick(category: String, sub: String?) {
        if (knownPayee) refile = category to sub
        else vm.file(t, category, sub, Reach.ONE) { undo = it }
    }

    ModalBottomSheet(onDismissRequest = { saveNote(); onDismiss() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            PastelCard(pastelFor(t.category), Modifier.fillMaxWidth().enter()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val sub = subIcon(t)
                    if (sub != null) SubMark(t.category, sub, 92.dp)
                    else ArtView(artFor(t.category), Modifier.size(92.dp))
                    Text(payeeName(t), style = MaterialTheme.typography.titleLarge)
                    Text(
                        (if (t.isDebit) "\u2212" else "+") + rupees(t.amountPaise),
                        fontSize = 34.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.timestamp)) +
                            (if (subs.any { it.merchant == t.merchant }) " · repeats monthly" else "") +
                            (t.account?.let { " · XX$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            SheetLabel("Category")
            if (knownPayee) Text(
                "You choose which payments to this payee change.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            val allCats by CategoryStore.all.collectAsState()
            var adding by remember { mutableStateOf(false) }
            var newCat by remember { mutableStateOf("") }
            val info = categoryInfo(t.category)
            if (info.subs.isNotEmpty()) LazyRow(Modifier.padding(bottom = 8.dp)) {
                items(info.subs.size) { i ->
                    val s = info.subs[i]
                    SubTile(s, info.name == "Subscriptions", selected = s.name == t.subCategory, color = Color(info.color)) {
                        pick(t.category, if (s.name == t.subCategory) null else s.name)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allCats.forEach { c ->
                    FilterChip(
                        selected = c == t.category, shape = CircleShape, label = { Text(c) },
                        onClick = { if (c != t.category) pick(c, null) }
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
                            if (made.isNotEmpty()) { newCat = ""; adding = false; if (made != t.category) pick(made, null) }
                        },
                        shape = CircleShape
                    ) { Text("Add") }
                }
            }

            undo?.let { u -> FilingUndoBar(u) { vm.undoFiling(u); undo = null } }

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
                    { pick(CategoryStore.add(hinted), null) },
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
                "Part of your ${t.merchant} EMI \u00b7 ${t.note}. " + emiMakeUp(t) + "Manage it from the EMIs card on Home.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.toggleExcluded(t) }, Modifier.weight(1f), shape = CircleShape) {
                    Text(if (t.excluded) "Count it again" else "Leave out")
                }
                Button({ saveNote(); onDismiss() }, Modifier.weight(1f), shape = CircleShape) { Text("Done") }
            }
            // An EMI instalment is managed from its plan, so it is not edited on its own.
            if (t.source != com.spendpulse.data.Source.EMI) TextButton({ editOpen = true }, Modifier.fillMaxWidth()) {
                Text("Edit amount, date or spent/received")
            }
            if (editOpen) EditEntryDialog(t, { paise, debit, at -> vm.editEntry(t, paise, debit, at) }) { editOpen = false }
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
            refile?.let { (category, sub) ->
                FilingSheet(t, category, sub, vm, { undo = it }) { refile = null }
            }
            if (emiOpen) EmiDialog(t, vm) { emiOpen = false; onDismiss() }
        }
    }
}

@Composable
private fun SheetLabel(text: String) = Text(
    text, style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp).enter(2)
)

@Composable
fun ActivityScreen(d: Dashboard, vm: MainViewModel) {
    val visible by vm.visible.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val everyMonth by vm.allTime.collectAsStateWithLifecycle()

    fun dayName(ts: Long) = java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()).format(Date(ts))
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { Text("Activity", Modifier.enter(0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        item {
            if (everyMonth) Text("Everything, all months", style = MaterialTheme.typography.titleSmall)
            else MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth)
        }
        item { ActivitySummary(visible, filter) }
        item {
            val card by vm.cardKey.collectAsStateWithLifecycle()
            val accounts by vm.cards.collectAsStateWithLifecycle()
            card?.let {
                val picked = accounts.firstOrNull { c -> c.key == it }
                val bank = picked?.bank?.takeIf { b -> b != "Other" } ?: "Account"
                val digits = listOfNotNull(picked?.last4, picked?.debitLast4).joinToString("") { d4 -> "  ••$d4" }
                AssistChip(
                    onClick = { vm.clearCard() },
                    label = { Text("$bank$digits   ✕") },
                    shape = CircleShape
                )
            }
        }
        item {
            OutlinedTextField(
                query, { vm.query.value = it }, Modifier.fillMaxWidth().enter(1), shape = CircleShape,
                placeholder = { Text("Search name, category or note") }, singleLine = true
            )
        }
        item {
            Box(Modifier.enter(2)) {
                ActivityFilters(filter, everyMonth, visible.size, { vm.filter.value = it }, { vm.allTime.value = it })
            }
        }
        if (visible.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ArtView(Art.RECEIPT, Modifier.size(110.dp))
                Text("No transactions match.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        itemsIndexed(visible, key = { _, t -> t.id }) { i, t ->
            Column(Modifier.animateItem()) {
                // A heading each time the day changes.
                if (i == 0 || dayName(visible[i - 1].timestamp) != dayName(t.timestamp)) Text(
                    dayName(t.timestamp), Modifier.padding(top = 4.dp, bottom = 8.dp).enter(if (i < 6) i else 0), style = MaterialTheme.typography.titleSmall
                )
                Box(
                    Modifier.fillMaxWidth().enter(if (i < 6) i else 0).clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 14.dp)
                ) {
                    TxnLine(t, showDivider = false, recurring = false, onClick = { vm.selected.value = t.id })
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
fun BudgetsScreen(d: Dashboard, budgets: Map<String, Long>, vm: MainViewModel, onCategories: () -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    // Categories the user made come first, newest on top, so a new one is seen straight away.
    // Then the everyday ones, and any other that has a payment or a budget.
    val everyday = listOf("Food", "Groceries", "Travel", "Bills", "Shopping", "Entertainment", "Health", "Other")
    val used by vm.usedCategories.collectAsStateWithLifecycle()
    val (own, standard) = CategoryStore.all.collectAsState().value.partition { it !in CategoryStore.builtIn }
    val keys = listOf("Total") + own.reversed() +
        standard.filter { c ->
            c in everyday || c in used || budgets[c] != null || budgets.keys.any { it.startsWith(subBudgetKey(c, "")) }
        }
    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { MonthSwitcher(d.label, d.canGoNext, vm::prevMonth, vm::nextMonth) }
        item { PaydayPlanCard(d) }
        item { ActionRow("All categories", onClick = onCategories) }
        item {
            OverallBudgetCard(
                d.spent, budgets["Total"], if (d.isCurrentMonth) d.daysLeft.coerceAtLeast(1) else 0
            ) { editing = "Total" }
        }
        itemsIndexed(keys.drop(1), key = { _, k -> k }) { i, key ->
            val spent = d.byCategory.firstOrNull { it.first == key }?.second ?: 0L
            val prefix = subBudgetKey(key, "")
            val subLimits = budgets.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }
            BudgetCategoryCard(
                key, d.txns, spent, budgets[key], i, subLimits,
                onSubBudget = { editing = subBudgetKey(key, it) }
            ) { editing = key }
        }
    }
    editing?.let { cat ->
        key(cat) {
            BudgetScreen(
                key = cat,
                spent = when {
                    cat == "Total" -> d.spent
                    SUB_BUDGET in cat -> d.txns.filter {
                        it.isDebit && !it.excluded && it.subCategory != null && subBudgetKey(it.category, it.subCategory!!) == cat
                    }.sumOf { it.amountPaise }
                    else -> d.byCategory.firstOrNull { it.first == cat }?.second ?: 0L
                },
                limit = budgets[cat],
                daysLeft = if (d.isCurrentMonth) d.daysLeft.coerceAtLeast(1) else 0,
                parentLimit = if (SUB_BUDGET in cat) budgets[cat.substringBefore(SUB_BUDGET)] else null,
                siblings = if (SUB_BUDGET in cat) {
                    val prefix = subBudgetKey(cat.substringBefore(SUB_BUDGET), "")
                    budgets.filterKeys { it != cat && it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }
                } else emptyMap(),
                onSave = { vm.setBudget(cat, it) },
                onRemove = { vm.clearBudget(cat) },
                onClose = { editing = null }
            )
        }
    }
}

@Composable
fun SettingsScreen(lock: AppLock, activity: FragmentActivity, vm: MainViewModel, onLockNow: () -> Unit, onCategories: () -> Unit, onChangePin: () -> Unit) {
    val ctx = LocalContext.current
    val bioAvailable = remember { canUseBiometric(ctx) }
    var bio by remember { mutableStateOf(lock.biometricEnabled) }
    var scanMsg by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = pad, verticalArrangement = gap) {
        item { Text("Profile", Modifier.enter(0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        item { ProfileHeader() }
        item { QuickChoices() }
        item { NoticeSwitches() }
        item { SmsLimitsGroup(vm) }
        item { CategoryHeader(onClick = onCategories) }
        item {
            SettingsGroup("Appearance", "Light, dark or like your phone", Art.PALETTE, Pastel.LILAC, 1) {
                    ThemePicker()
                    Text(
                        "System follows your phone's light or dark setting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
            }
        }
        item {
            SettingsGroup("Security", "PIN, fingerprint and face", Art.LOCK, Pastel.BLUE, 2) {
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
                    ScreenCaptureSwitch(activity)
                    ActionRow(if (lock.hasPin) "Change PIN" else "Set a PIN", onClick = onChangePin)
                    if (lock.hasPin) ActionRow("Lock now", onClick = onLockNow)
            }
        }
        item {
            SettingsGroup("Your data", "Import, export and permissions", Art.FOLDER, Pastel.PEACH, 3) {
                    var importMsg by remember { mutableStateOf("") }
                    StatementImport(vm) { importMsg = it }
                    Text(
                        "From 1 January 2027 banks stop texting for UPI payments of \u20B9500 and under, " +
                            "so a monthly statement import keeps the small ones in. It also finds names for payments saved as Unknown.",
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
                    var pdfMonthOnly by rememberSaveable { mutableStateOf(true) }
                    var pdfMsg by remember { mutableStateOf("") }
                    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
                        if (uri != null) vm.exportPdf(uri, pdfMonthOnly) { ok ->
                            pdfMsg = if (ok) "PDF saved." else "Could not save the PDF. Please try again."
                        }
                    }
                    ActionRow("Export this month (PDF)") {
                        pdfMonthOnly = true
                        ExternalTask.starting()
                        savePdf.launch("SpendPulse month.pdf")
                    }
                    ActionRow("Export all payments (PDF)") {
                        pdfMonthOnly = false
                        ExternalTask.starting()
                        savePdf.launch("SpendPulse all payments.pdf")
                    }
                    if (pdfMsg.isNotBlank()) Text(
                        pdfMsg, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp)
                    )
                    var excelMsg by remember { mutableStateOf("") }
                    val saveExcel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExcelReport.MIME)) { uri ->
                        if (uri != null) vm.exportExcel(uri) { ok ->
                            excelMsg = if (ok) "Excel file saved." else "Could not save the Excel file. Please try again."
                        }
                    }
                    ActionRow("Save all payments (Excel)") {
                        ExternalTask.starting()
                        saveExcel.launch("SpendPulse payments.xlsx")
                    }
                    ActionRow("Share Excel (WhatsApp, email)") {
                        vm.excelToShare { file ->
                            excelMsg = if (file != null && shareExcel(ctx, file)) "" else "Could not share the Excel file. Please try again."
                        }
                    }
                    if (excelMsg.isNotBlank()) Text(
                        excelMsg, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp)
                    )
                    BackupSection()
                    ActionRow("Scan old messages (last 90 days)") {
                        vm.scanOldMessages(90) { n ->
                            scanMsg = when {
                                n < 0 -> "Allow SMS access first (Settings > Apps > SpendPulse > Permissions)."
                                n == 0 -> "No new bank messages found."
                                else -> "Added $n transactions from old messages."
                            }
                        }
                    }
                    scanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp)) }
                    var rebuilding by remember { mutableStateOf(false) }
                    ActionRow(if (rebuilding) "Rebuilding\u2026" else "Rebuild from inbox (fixes stray cards and names)", enabled = !rebuilding) {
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
                    }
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
                    ActionRow("UPI notification access") { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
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

/** Opens the phone's share list for the file. False when that could not be done. */
private fun shareExcel(ctx: android.content.Context, file: java.io.File): Boolean = try {
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(ExcelReport.MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "SpendPulse payments")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The share list itself needs this to be allowed to show the file.
    send.clipData = android.content.ClipData.newRawUri(file.name, uri)
    ExternalTask.starting()
    ctx.startActivity(Intent.createChooser(send, "Share Excel file"))
    true
} catch (_: Exception) {
    false
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AddCashDialog(
    onDismiss: () -> Unit, onSave: (Double, String, Long, String?, String?) -> Unit,
    initialAmount: String = "", initialMerchant: String = "", initialAt: Long? = null
) {
    var amt by remember { mutableStateOf(initialAmount) }
    var who by remember { mutableStateOf(initialMerchant) }
    var err by remember { mutableStateOf(false) }
    // Null means "Auto": the category is worked out from who was paid.
    var category by remember { mutableStateOf<String?>(null) }
    var subCategory by remember { mutableStateOf<String?>(null) }
    val cats by CategoryStore.all.collectAsState()
    // Cash is usually entered after the fact, so the date has to be editable.
    val now = remember { System.currentTimeMillis() }
    var at by remember { mutableLongStateOf(initialAt ?: now) }
    var picking by remember { mutableStateOf(false) }
    val dayLabel = remember(at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) }
    val yesterday = now - 24L * 60 * 60 * 1000
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val isToday = dayLabel == format.format(Date(now))
    val isYesterday = dayLabel == format.format(Date(yesterday))
    fun press(key: String) {
        err = false
        amt = when {
            key == "\u232B" -> amt.dropLast(1)
            key == "." -> if ('.' in amt) amt else amt.ifEmpty { "0" } + "."
            '.' in amt && amt.substringAfter('.').length >= 2 -> amt
            amt.length >= 9 -> amt
            amt == "0" -> key
            else -> amt + key
        }
    }

    if (picking) {
        // The picker works in UTC, so shift by the offset or an early-morning entry shows the day before.
        val picker = rememberDatePickerState(initialSelectedDateMillis = at + java.util.TimeZone.getDefault().getOffset(at))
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PastelCard(Pastel.GREEN, Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Add cash expense", style = MaterialTheme.typography.titleSmall)
                        Text("\u20B9" + amt.ifEmpty { "0" }, fontSize = 38.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (err) Text("Enter an amount greater than 0", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    ArtView(Art.WALLET, Modifier.size(72.dp))
                }
            }
            OutlinedTextField(who, { who = it }, Modifier.fillMaxWidth(), label = { Text("Paid to") },
                singleLine = true, shape = RoundedCornerShape(18.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(isToday, { at = now }, { Text("Today") }, shape = CircleShape)
                FilterChip(isYesterday, { at = yesterday }, { Text("Yesterday") }, shape = CircleShape)
                FilterChip(!isToday && !isYesterday, { picking = true },
                    { Text(if (isToday || isYesterday) "Pick date" else dayLabel) }, shape = CircleShape)
            }
            Text("Category", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(category == null, { category = null; subCategory = null }, { Text("Auto") }, shape = CircleShape)
                cats.forEach { c ->
                    FilterChip(category == c, { category = c; subCategory = null }, { Text(c) }, shape = CircleShape)
                }
            }
            category?.let { picked ->
                val info = categoryInfo(picked)
                if (info.subs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    info.subs.forEach { s ->
                        SubTile(s, info.name == "Subscriptions", selected = s.name == subCategory, color = Color(info.color)) {
                            subCategory = if (s.name == subCategory) null else s.name
                        }
                    }
                }
            }
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "\u232B")).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        Box(
                            Modifier.weight(1f).height(50.dp).pressable { press(key) }.clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) { Text(key, fontSize = 22.sp, fontWeight = FontWeight.Medium) }
                    }
                }
            }
            Button(
                onClick = {
                    val a = amt.toDoubleOrNull()
                    if (a != null && a > 0) onSave(a, who, at, category, subCategory) else err = true
                },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = CircleShape
            ) { Text("Save expense", fontWeight = FontWeight.Medium) }
        }
    }
}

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
    Card(Modifier.fillMaxWidth().enter(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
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

/** System, Light and Dark first; the colour themes open underneath. */
@Composable
private fun ThemePicker() {
    val ctx = LocalContext.current
    var more by rememberSaveable { mutableStateOf(false) }
    val picked = ThemePref.mode
    val all = ThemeMode.values().toList()
    @Composable
    fun row(modes: List<ThemeMode>, columns: Int) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            modes.forEach { m -> ThemeTile(m, picked == m, Modifier.weight(1f)) { ThemePref.set(ctx, m) } }
            repeat(columns - modes.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    row(all.take(3), 3)
    TextButton({ more = !more }, Modifier.fillMaxWidth()) {
        Text(
            when {
                more -> "Show less"
                picked.ordinal >= 3 -> "${picked.label} selected \u00b7 Show more"
                else -> "Show more themes"
            }
        )
    }
    androidx.compose.animation.AnimatedVisibility(more) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { all.drop(3).chunked(4).forEach { row(it, 4) } }
    }
}

/** A small picture of the look it picks: left half and right half show the two grounds. */
@Composable
private fun ThemeTile(mode: ThemeMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val paper = Color(0xFFF1F4F2)
    val ink = Color(0xFF0E1311)
    val grounds = when {
        mode == ThemeMode.SYSTEM -> listOf(paper, ink)
        mode.ground != null -> List(2) { Color(mode.ground) }
        mode.dark -> listOf(ink, ink)
        else -> listOf(paper, paper)
    }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) c.primaryContainer else Color.Transparent)
            .border(2.dp, if (selected) c.primary else c.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp))) {
            grounds.forEach { g ->
                val dark = g == ink || mode.dark
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(g).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.fillMaxWidth(.7f).height(8.dp).background(mode.accent?.let { Color(it) } ?: if (dark) Color(0xFF5A5040) else Color(0xFFD9CFBD), RoundedCornerShape(4.dp)))
                    Box(Modifier.fillMaxWidth().height(18.dp).background(mode.hero?.let { Color(it) } ?: if (dark) Color(0xFF2A251C) else Color.White, RoundedCornerShape(5.dp)))
                }
            }
        }
        Text(mode.label, maxLines = 1, style = MaterialTheme.typography.labelMedium, color = if (selected) c.onPrimaryContainer else c.onSurface)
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

    Card(Modifier.fillMaxWidth().enter()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Sent to people", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(rupees(total), fontWeight = FontWeight.Medium)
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
        val balances by com.spendpulse.data.BalanceStore.all.collectAsStateWithLifecycle()
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(cards) { _, c ->
                BankCard(card = c, balance = balanceFor(c, balances), selected = selected == c.key) {
                    vm.toggleCard(c); onSeeTransactions()
                }
            }
        }
    }
}

/** The newest balance SMS for this card: a joined card has more than one number to look under. */
internal fun balanceFor(
    card: CardAccount, balances: Map<String, com.spendpulse.data.BalanceStore.Saved>
): com.spendpulse.data.BalanceStore.Saved? {
    val credit = card.instrument == com.spendpulse.data.Instrument.CREDIT_CARD
    return com.spendpulse.data.CardPairs.numbers(card)
        .mapNotNull { balances[com.spendpulse.data.BalanceStore.key(it, credit)] }
        .maxByOrNull { it.at }
}

/** The bank's colour with a two-colour wave along the foot; chip, numbers, balance and spending. */
@Composable
private fun BankCard(
    card: CardAccount, balance: com.spendpulse.data.BalanceStore.Saved?, selected: Boolean, onClick: () -> Unit
) {
    val accent = bankColor(card.bank)
    val ink = onBankColor(accent)
    val soft = ink.copy(alpha = .8f)
    val credit = card.instrument == com.spendpulse.data.Instrument.CREDIT_CARD
    val wave = if (credit) Color(0xFFD98B3A) else Color(0xFF17A094)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = accent,
        contentColor = ink,
        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
        modifier = Modifier.width(300.dp).height(230.dp).enter().pressable(onClick)
    ) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .22f))))
                drawOval(wave.copy(alpha = .85f), Offset(-size.width * .24f, size.height * .76f), Size(size.width * .99f, size.height * .94f))
                drawOval(Color.White.copy(alpha = .15f), Offset(size.width * .35f, size.height * .81f), Size(size.width * .95f, size.height * .89f))
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 13.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BankBadge(card.bank)
                    Text(card.bank, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        if (card.debitLast4 != null) "Debit + account" else card.instrument.label,
                        style = MaterialTheme.typography.labelMedium, color = soft
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.SpaceBetween, Alignment.Top) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EmvChip()
                        ContactlessMark(ink)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            balance?.let { rupees(it.paise) } ?: "Not in your SMS yet",
                            fontSize = if (balance == null) 15.sp else 25.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                        Text(
                            if (credit) "Available limit" else "Current balance",
                            style = MaterialTheme.typography.labelMedium, color = soft
                        )
                        balance?.let {
                            Text("Updated " + balanceTime(it.at), style = MaterialTheme.typography.labelSmall, color = soft)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                val numbers = when {
                    card.last4 == null -> listOf("No card number in the alert")
                    card.debitLast4 != null -> listOf("Account •••• ${card.last4}", "Card •••• ${card.debitLast4}")
                    card.instrument == com.spendpulse.data.Instrument.ACCOUNT -> listOf("Account •••• ${card.last4}")
                    else -> listOf("Card •••• ${card.last4}")
                }
                numbers.forEach { Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(
                        "Spent " + rupees(card.spentPaise) + " this month",
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (card.count == 1) "1 payment" else "${card.count} payments",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

/**
 * The bank's own icon, from the same list the EMI screen uses. Where there is none, or it cannot
 * be loaded, nothing is shown in its place.
 */
@Composable
private fun BankBadge(bank: String) {
    val domain = (if (MerchantIcons.enabled) lenderDomains[bank] else null) ?: return
    val ctx = LocalContext.current
    var backup by remember(domain) { mutableStateOf(false) }
    val painter = coil.compose.rememberAsyncImagePainter(
        coil.request.ImageRequest.Builder(ctx)
            .data(if (backup) "https://icons.duckduckgo.com/ip3/$domain.ico" else "https://www.google.com/s2/favicons?domain=$domain&sz=128")
            // A size of its own, so it loads before anything is on screen to measure.
            .size(128)
            .build()
    )
    val state = painter.state
    if (state is coil.compose.AsyncImagePainter.State.Error && !backup) LaunchedEffect(domain) { backup = true }
    if (state !is coil.compose.AsyncImagePainter.State.Success) return
    Box(
        Modifier.padding(end = 8.dp).size(30.dp).background(Color.White, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Image(painter, bank, Modifier.size(22.dp).clip(RoundedCornerShape(4.dp)))
    }
}

/** The gold square every card carries. Generic card furniture, not any bank's artwork. */
@Composable
private fun EmvChip() {
    Canvas(Modifier.size(34.dp, 26.dp).background(ChipGold, RoundedCornerShape(5.dp))) {
        val w = 1.4.dp.toPx()
        listOf(.37f, .63f).forEach { drawLine(ChipGoldInk, Offset(size.width * it, 0f), Offset(size.width * it, size.height), w) }
        listOf(.33f, .67f).forEach { drawLine(ChipGoldInk, Offset(0f, size.height * it), Offset(size.width, size.height * it), w) }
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

private fun balanceTime(at: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val then = java.time.Instant.ofEpochMilli(at).atZone(zone)
    val day = when (then.toLocalDate()) {
        java.time.LocalDate.now() -> "today"
        java.time.LocalDate.now().minusDays(1) -> "yesterday"
        else -> then.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
    }
    return day + ", " + then.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
}

/**
 * The merchant's own icon where we can fetch one, and the coloured initial everywhere else.
 * The initial also stands in while the icon loads and whenever it fails, so a row never
 * sits empty and the list does not jump about.
 */
@Composable
fun MerchantMark(merchant: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val mark = merchantColor(merchant)
    val domain = merchantDomain(merchant)
    val letter: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(merchant.take(1).uppercase(), fontWeight = FontWeight.Medium, color = mark)
        }
    }
    Box(
        Modifier.size(size).background(mark.copy(alpha = .18f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (domain == null) letter()
        else SiteIcon(domain, merchant, Modifier.size(size * 0.6f).clip(RoundedCornerShape(7.dp)), letter)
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
        Modifier.fillMaxWidth().enter(),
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
