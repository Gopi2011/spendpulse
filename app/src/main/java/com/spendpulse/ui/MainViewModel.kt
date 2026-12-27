package com.spendpulse.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spendpulse.SpendApp
import com.spendpulse.data.CardAccount
import com.spendpulse.data.CardPairs
import com.spendpulse.data.Instrument
import com.spendpulse.data.CarryItem
import com.spendpulse.data.MonthCycle
import com.spendpulse.data.SmsImporter
import com.spendpulse.data.Txn
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Dashboard(
    val label: String = "",
    val canGoNext: Boolean = false,
    val spent: Long = 0,
    val income: Long = 0,
    val prevSpent: Long = 0,
    val daily: List<Long> = emptyList(),
    val elapsedDays: Int = 1,
    val daysLeft: Int = 1,
    val noSpendDays: Int = 0,
    val firstWeekdayMon: Int = 0,   // 0 = the month starts on a Monday
    val isCurrentMonth: Boolean = true,
    val today: Int = 1,
    val byCategory: List<Pair<String, Long>> = emptyList(),
    /** Last month's spend by category, up to the same day of the month, so the two compare fairly. */
    val prevByCategory: Map<String, Long> = emptyMap(),
    val topMerchants: List<Pair<String, Long>> = emptyList(),
    val txns: List<Txn> = emptyList(),
    /** When this month began, and left over from earlier months (0 unless carry forward is on). */
    val startMs: Long = 0,
    val carried: Long = 0
) {
    /** 1 for the first day of this month. */
    fun indexOf(ms: Long): Int = MonthCycle.dayIndex(ms, startMs)
    /** The calendar date number shown for day [index]. */
    fun dayNumber(index: Int): Int = MonthCycle.date(startMs).plusDays(index - 1L).dayOfMonth
    /** "26 November" style name for day [index]. */
    fun dayName(index: Int): String = java.time.format.DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
        .format(MonthCycle.date(startMs).plusDays(index - 1L))
}

/** Money sent to one person this month: their key, what to call them, and the payments. */
data class PersonSpend(
    val key: String,
    val name: String,
    val totalPaise: Long,
    val count: Int
)

/** A merchant that charges about the same amount in three or more separate months. */
data class Recurring(val merchant: String, val amountPaise: Long, val day: Int, val category: String)

enum class TxnFilter(val label: String) { ALL("All"), SPENT("Spent"), INCOME("Income") }

private fun monthRange(offset: Int): Pair<Long, Long> = MonthCycle.range(offset)

private fun dayOf(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_MONTH)
private fun monthKey(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }
    .let { it.get(Calendar.YEAR) * 100 + it.get(Calendar.MONTH) }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as SpendApp).repo
    private val offset = MutableStateFlow(0)
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(TxnFilter.ALL)
    val allTime = MutableStateFlow(false)
    val cardKey = MutableStateFlow<String?>(null)   // one bank account or card, or all of them
    val selected = MutableStateFlow<Long?>(null)   // id of the transaction shown in the detail sheet

    init {
        viewModelScope.launch {
            combine(repo.all, com.spendpulse.data.MoneyPlan.plan, MonthCycle.settings) { list, plan, _ -> list to plan }
                .collect { (list, plan) -> MonthCycle.followSalary(getApplication<SpendApp>(), list, plan.incomePaise) }
        }
    }

    val state = combine(repo.all, offset, MonthCycle.settings) { list, off, cycle ->
        val (start, end) = monthRange(off)
        val (pStart, pEnd) = monthRange(off - 1)
        val month = list.filter { it.timestamp in start until end }
        val spent = month.filter { it.isDebit && !it.excluded }
        val prevSpent = list.filter { it.isDebit && !it.excluded && it.timestamp in pStart until pEnd }.sumOf { it.amountPaise }

        val cal = Calendar.getInstance().apply { timeInMillis = start }
        val len = MonthCycle.dayIndex(end - 1, start)
        val daily = LongArray(len)
        spent.forEach { daily[(MonthCycle.dayIndex(it.timestamp, start) - 1).coerceIn(0, len - 1)] += it.amountPaise }

        val thisMonth = off == 0
        val today = if (thisMonth) MonthCycle.dayIndex(System.currentTimeMillis(), start).coerceIn(1, len) else len
        val elapsed = if (thisMonth) today else len

        Dashboard(
            label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(end - 1)),
            startMs = start,
            carried = cycle.carryFrom?.let { from ->
                MonthCycle.carried(
                    list.filter { !it.excluded }.map { CarryItem(it.timestamp, it.amountPaise, it.isDebit) },
                    java.time.LocalDate.ofEpochDay(from), MonthCycle.date(start), cycle.startDay
                )
            } ?: 0L,
            canGoNext = off < 0,
            spent = spent.sumOf { it.amountPaise },
            income = month.filter { !it.isDebit && !it.excluded }.sumOf { it.amountPaise },
            prevSpent = prevSpent,
            daily = daily.toList(),
            elapsedDays = elapsed.coerceAtLeast(1),
            daysLeft = if (thisMonth) (len - today + 1).coerceAtLeast(1) else 1,
            noSpendDays = (0 until elapsed).count { daily[it] == 0L },
            firstWeekdayMon = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7,
            isCurrentMonth = thisMonth,
            today = today,
            byCategory = spent.groupBy { it.category }.map { (c, l) -> c to l.sumOf { it.amountPaise } }.sortedByDescending { it.second },
            topMerchants = spent.groupBy { it.merchant }.map { (m, l) -> m to l.sumOf { it.amountPaise } }.sortedByDescending { it.second }.take(5),
            prevByCategory = list.filter { it.isDebit && !it.excluded && it.timestamp in pStart until pEnd && MonthCycle.dayIndex(it.timestamp, pStart) <= elapsed }
                .groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amountPaise } },
            txns = month
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Dashboard())

    /** Every category any payment is filed under, in whichever month. */
    val usedCategories = repo.all.map { l -> l.filter { it.isDebit && !it.excluded }.map { it.category }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val budgets = repo.budgets.map { l -> l.associate { it.category to it.limitPaise } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Subscription finder. For each merchant it tries every payment as the "usual" amount and counts
     * how many separate months have a payment within 12% of it, so one odd payment to the same shop
     * does not hide a real subscription.
     */
    /**
     * The same amount to the same payee twice within ten minutes, with nothing (a different
     * UPI reference) proving they are separate. Usually a double tap or a retried payment that
     * went through both times. Last 30 days only; pairs the user cleared stay cleared.
     */
    val chargedTwice = combine(repo.all, com.spendpulse.data.NotDuplicates.pairs) { list, cleared ->
        val since = System.currentTimeMillis() - 30L * 86_400_000L
        list.asSequence()
            .filter { it.isDebit && !it.excluded && it.timestamp >= since && !it.merchant.equals("Unknown", true) }
            .groupBy { com.spendpulse.data.OwnAccounts.keyOf(it) to it.amountPaise }
            .values.flatMap { same ->
                same.sortedBy { it.timestamp }.zipWithNext().filter { (a, b) ->
                    b.timestamp - a.timestamp <= 10 * 60_000L &&
                        (a.utr == null || b.utr == null || a.utr != b.utr) &&
                        com.spendpulse.data.NotDuplicates.keyOf(a.id, b.id) !in cleared
                }
            }
            .sortedByDescending { it.second.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun keepBoth(a: Txn, b: Txn) = com.spendpulse.data.NotDuplicates.add(a.id, b.id)
    fun dropDuplicate(extra: Txn) = viewModelScope.launch { repo.markDuplicate(extra) }

    /** What the bank itself took this calendar year, by kind: SMS fees, penalties, late fees. */
    val bankCharges = repo.all.map { list ->
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        list.filter {
            it.isDebit && !it.excluded && it.timestamp >= cal.timeInMillis &&
                it.merchant.startsWith(com.spendpulse.parser.TxnParser.CHARGE_PREFIX)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recurring = repo.all.map { list ->
        list.filter { it.isDebit && it.source != com.spendpulse.data.Source.EMI }.groupBy { it.merchant }.mapNotNull { (merchant, l) ->
            val best = l.map { candidate ->
                val months = l.filter {
                    kotlin.math.abs(it.amountPaise - candidate.amountPaise).toDouble() / candidate.amountPaise < 0.12
                }.map { monthKey(it.timestamp) }.toSet()
                months.size to candidate
            }.maxByOrNull { it.first }
            if (best != null && best.first >= 3)
                Recurring(merchant, best.second.amountPaise, dayOf(best.second.timestamp), best.second.category)
            else null
        }.sortedByDescending { it.amountPaise }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Declared before `search`, which combines it: Kotlin initialises properties in source order. */
    val dayFilter = MutableStateFlow<Int?>(null)

    private data class Search(val q: String, val f: TxnFilter, val every: Boolean, val card: String?, val day: Int?)

    private val search = combine(query, filter, allTime, cardKey, dayFilter) { a ->
        Search(a[0] as String, a[1] as TxnFilter, a[2] as Boolean, a[3] as String?, a[4] as Int?)
    }

    val visible = combine(repo.all, state, search, repo.personLabels) { all, d, s, labels ->
        val (q, f, every, card, day) = s
        val named = labels.associate { it.key to it.name }
        val sole = soleAccounts(all)
        (if (every) all else d.txns).filter { t ->
            if (card != null && !CardPairs.matches(card, cardKeyOf(t, sole))) return@filter false
            if (day != null && d.indexOf(t.timestamp) != day) return@filter false
            // A name the user gave a payee counts as searchable text, so "Amma" finds
            // payments whose alert only ever said 9876543210@ybl.
            val label = com.spendpulse.data.Payee.label(t, named).orEmpty()
            val matches = q.isBlank() || t.merchant.contains(q, true) || t.category.contains(q, true) ||
                t.subCategory?.contains(q, true) == true ||
                t.note.contains(q, true) || t.vpa?.contains(q, true) == true || label.contains(q, true) ||
                // One person's payments can be spelled two ways: "RAVI KUMAR" and "ravikumar@okaxis".
                com.spendpulse.data.Payee.same(q, null, t.merchant, t.vpa)
            matches && when (f) { TxnFilter.ALL -> true; TxnFilter.SPENT -> t.isDebit; TxnFilter.INCOME -> !t.isDebit }
        }.sortedByDescending { it.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The transaction behind the detail sheet, kept live so edits show immediately. */
    val sheetTxn = combine(repo.all, selected) { all, id -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /**
     * Plenty of alerts name the bank but no account number ("debited from your account").
     * When a bank has exactly one number on record, those alerts belong to it; otherwise the
     * bank shows up twice, once with a number and once without. Two or more numbers and we
     * cannot tell which, so they stay on their own.
     *
     * This is a plain function, not a flow: an earlier version was a `stateIn` with
     * `WhileSubscribed`, which nothing ever collected, so its `.value` stayed an empty map
     * and the whole fix did nothing.
     */
    private fun soleAccounts(all: List<Txn>): Map<String, String> =
        all.asSequence().filter { it.account != null && it.bank != null }
            .groupBy({ it.bank!! }, { it.account!! })
            .mapValues { (_, accounts) -> accounts.distinct() }
            .filterValues { it.size == 1 }
            .mapValues { it.value.first() }

    /**
     * Groups a transaction onto its account card by the account's last four digits. Keying on
     * the bank as well split one account in two whenever an alert came from a UPI app, which
     * names the bank differently or not at all. Null when there is nothing to group on.
     */
    private fun cardKeyOf(t: Txn, sole: Map<String, String>): String? {
        // No account number anywhere for this payment means no card to show — don't invent one.
        val last4 = t.account ?: t.bank?.let { sole[it] } ?: return null
        return "acct|$last4"
    }

    /** Every account and card seen this month, whether or not its balance is known. */
    val everyCard = combine(state, repo.all, com.spendpulse.data.SimStore.all) { d, all, sims ->
        val sole = soleAccounts(all)
        d.txns.filter { it.isDebit && !it.excluded && (it.bank != null || it.account != null) }
            .groupBy { cardKeyOf(it, sole) }
            .filterKeys { it != null }
            .map { (key, list) ->
                CardAccount(
                    key = key!!,
                    // the bank most of this account's alerts named; a UPI app may name none
                    bank = list.mapNotNull { it.bank }.groupingBy { it }.eachCount()
                        .maxByOrNull { it.value }?.key ?: "Other",
                    last4 = list.firstNotNullOfOrNull { it.account },
                    // the same account can be worded both ways; go with whichever appears most
                    instrument = list.groupingBy { it.instrument }.eachCount().maxByOrNull { it.value }!!.key,
                    spentPaise = list.sumOf { it.amountPaise },
                    count = list.size,
                    sim = list.firstNotNullOfOrNull { it.account }?.let { sims[it] } ?: sims[key.substringAfter('|')]
                )
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** One card per account whose balance a bank SMS has given, biggest spender first. */
    val cards = combine(everyCard, com.spendpulse.data.BalanceStore.all) { found, balances ->
        CardPairs.shown(found) { balanceFor(it, balances) != null }.sortedByDescending { it.spentPaise }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Tapping a card shows only what went out of it. Tapping it again clears the filter. */
    /** Shows one day of the month on its own. */
    fun showDay(day: Int) { dayFilter.value = if (dayFilter.value == day) null else day; cardKey.value = null }
    fun clearDay() { dayFilter.value = null }

    fun toggleCard(c: CardAccount) { cardKey.value = if (cardKey.value == c.key) null else c.key }
    fun clearCard() { cardKey.value = null }

    /**
     * Payments to people this month, biggest first. One person stays one row even when the
     * alerts spell their name differently or only some of them give a UPI handle.
     */
    val people = combine(state, repo.personLabels) { d, labels ->
        val named = labels.associate { it.key to it.name }
        val payee = com.spendpulse.data.Payee
        payee.top(d.txns.filter { payee.isPerson(it) }, named, Int.MAX_VALUE).map { (name, list) ->
            PersonSpend(
                key = list.first().let { it.vpa ?: it.merchant.lowercase() },
                name = name,
                totalPaise = list.sumOf { it.amountPaise },
                count = list.size
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun namePerson(t: Txn, name: String) = viewModelScope.launch { repo.namePerson(t, name) }
    fun renamePayee(t: Txn, name: String, onDone: (Boolean) -> Unit = {}) =
        viewModelScope.launch { onDone(repo.renamePayee(t, name)) }

    /** The names the user gave payees, keyed the way PersonLabel stores them. */
    val payeeNames = repo.personLabels.map { list -> list.associate { it.key to it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Opens Activity showing just this person's payments. */
    /** Tapping the Activity tab starts it fresh: no search, no filter, no single card or day. */
    fun resetActivity() {
        query.value = ""; filter.value = TxnFilter.ALL; allTime.value = false
        clearCard(); clearDay()
    }

    fun showPerson(p: PersonSpend) = showOnly(p.name, TxnFilter.SPENT)

    /** Fills Activity's search. A card or day picked earlier would hide what is being asked for. */
    fun showOnly(text: String, kind: TxnFilter = filter.value, everyMonth: Boolean = allTime.value) {
        clearCard(); clearDay()
        query.value = text; filter.value = kind; allTime.value = everyMonth
    }

    fun prevMonth() { offset.value -= 1 }
    fun nextMonth() { if (offset.value < 0) offset.value += 1 }

    fun addCash(rupees: Double, merchant: String, whenMillis: Long, category: String? = null, subCategory: String? = null) =
        viewModelScope.launch {
            repo.addCash(Math.round(rupees * 100), merchant, whenMillis, category, subCategory)
            getApplication<SpendApp>().checkBudgets()
        }

    /** EMIs the user is running, for the Home card. */
    val emis = com.spendpulse.data.EmiPlan.all
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    /** EMIs and subscriptions with their status today. */
    val dues = combine(repo.all, com.spendpulse.data.DueStore.data, com.spendpulse.data.EmiPlan.all) { txns, data, plans ->
        com.spendpulse.data.DueStore.items(data, plans, txns, java.time.LocalDate.now())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun startEmi(t: Txn, parts: List<com.spendpulse.data.EmiPart>, category: String) = viewModelScope.launch { repo.startEmi(t, parts, category) }
    fun cancelEmi(emi: com.spendpulse.data.Emi) = viewModelScope.launch { repo.cancelEmi(emi) }
    fun toggleExcluded(t: Txn) = viewModelScope.launch { repo.toggleExcluded(t) }
    fun delete(t: Txn) = viewModelScope.launch { repo.delete(t) }
    fun markOwnAccount(t: Txn) = viewModelScope.launch { repo.markOwnAccount(t) }
    fun unmarkOwnAccount(t: Txn) = viewModelScope.launch { repo.unmarkOwnAccount(t) }
    fun setCategory(t: Txn, c: String) = viewModelScope.launch { repo.setCategory(t, c) }
    suspend fun filingPlan(t: Txn) = repo.filingPlan(t)
    fun file(
        t: Txn, category: String, sub: String?, reach: com.spendpulse.data.Reach, includeOwn: Boolean = false,
        onDone: (com.spendpulse.data.FilingUndo?) -> Unit
    ) = viewModelScope.launch { onDone(repo.file(t, category, sub, reach, includeOwn)) }
    fun undoFiling(u: com.spendpulse.data.FilingUndo) = viewModelScope.launch { repo.undoFiling(u) }
    fun deleteCategory(name: String) = viewModelScope.launch { repo.deleteCategory(name) }
    fun setNote(t: Txn, note: String) = viewModelScope.launch { repo.setNote(t, note) }
    fun split(t: Txn, ways: Int) = viewModelScope.launch { repo.split(t, ways) }
    fun unsplit(t: Txn) = viewModelScope.launch { repo.unsplit(t) }
    fun setBudget(cat: String, rupees: Double) = viewModelScope.launch { repo.setBudget(cat, Math.round(rupees * 100)) }
    fun clearBudget(cat: String) = viewModelScope.launch { repo.clearBudget(cat) }
    fun scanOldMessages(days: Int, onDone: (Int) -> Unit) = viewModelScope.launch {
        onDone(SmsImporter.run(getApplication(), repo, System.currentTimeMillis() - days * 86_400_000L))
    }
    /** Writes every payment to the place the person picked, as an Excel file. */
    fun exportExcel(uri: android.net.Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        onDone(withContext(Dispatchers.IO) {
            try {
                app.contentResolver.openOutputStream(uri, "wt")?.use { writeExcel(it); true } ?: false
            } catch (_: Exception) { false }
        })
    }

    /** Makes the Excel file in the app's own cache, ready to be handed to another app. Null if it failed. */
    fun excelToShare(onDone: (java.io.File?) -> Unit) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        onDone(withContext(Dispatchers.IO) {
            try {
                val folder = java.io.File(app.cacheDir, "shared")
                folder.deleteRecursively()      // the copy shared last time
                folder.mkdirs()
                java.io.File(folder, "SpendPulse payments.xlsx").also { f -> f.outputStream().use { writeExcel(it) } }
            } catch (_: Exception) { null }
        })
    }

    private suspend fun writeExcel(out: java.io.OutputStream) {
        val names = repo.personLabels.first().associate { it.key to it.name }
        com.spendpulse.data.ExcelReport.write(out, repo.allPayments(), names)
    }

    fun editEntry(t: Txn, paise: Long, isDebit: Boolean, at: Long) = viewModelScope.launch {
        repo.edit(t, paise, isDebit, at)
        getApplication<SpendApp>().checkBudgets()
    }
    fun addReviewed(item: com.spendpulse.data.ReviewItem) = viewModelScope.launch {
        repo.addReviewed(item)
        getApplication<SpendApp>().checkBudgets()
    }

    /** Writes the PDF report to the place the person picked: the month on screen, or everything. */
    fun exportPdf(uri: android.net.Uri, monthOnly: Boolean, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        val (start, end) = monthRange(offset.value)
        onDone(withContext(Dispatchers.IO) {
            try {
                val all = repo.allPayments()
                val rows = if (monthOnly) all.filter { it.timestamp in start until end } else all
                val period = if (monthOnly) SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(end - 1))
                    else "All payments"
                app.contentResolver.openOutputStream(uri, "wt")?.use {
                    com.spendpulse.data.PdfReport.write(it, rows, period, payeeNames.value)
                    true
                } ?: false
            } catch (_: Exception) { false }
        })
    }

    /** A year of inbox, re-read. Null means SMS permission is missing. */
    fun rebuildFromInbox(onDone: (SmsImporter.Rebuild?) -> Unit) = viewModelScope.launch {
        onDone(SmsImporter.rebuild(getApplication(), repo, System.currentTimeMillis() - 365L * 86_400_000L))
    }

    /**
     * Reads a picked statement, CSV or PDF, without adding anything, so the person can look first.
     * [needPassword] is true when a PDF is locked and the password was missing or wrong.
     */
    fun readStatement(uri: android.net.Uri, password: String, onDone: (StatementPreview) -> Unit) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        onDone(withContext(Dispatchers.IO) {
            try {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                if (bytes.size > 4 && String(bytes, 0, 4) == "%PDF") {
                    PDFBoxResourceLoader.init(app)
                    val text = PDDocument.load(bytes, password).use { doc ->
                        PDFTextStripper().apply { sortByPosition = true }.getText(doc)
                    }
                    val found = com.spendpulse.parser.StatementPdf.parse(text)
                    StatementPreview(found.rows, found.unsure, pdf = true)
                } else {
                    StatementPreview(com.spendpulse.parser.StatementCsv.parse(String(bytes)), pdf = false)
                }
            } catch (_: InvalidPasswordException) {
                StatementPreview(needPassword = true, pdf = true)
            } catch (_: Throwable) {
                StatementPreview(failed = true)
            }
        })
    }

    /** Reads the EMI schedule a bank gives as a PDF. Nothing is added; it only fills in the EMI screen. */
    fun readEmiPdf(uri: android.net.Uri, password: String, onDone: (EmiPdfResult) -> Unit) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        onDone(withContext(Dispatchers.IO) {
            try {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                PDFBoxResourceLoader.init(app)
                val text = PDDocument.load(bytes, password).use { doc ->
                    PDFTextStripper().apply { sortByPosition = true }.getText(doc)
                }
                EmiPdfResult(com.spendpulse.parser.EmiSchedulePdf.parse(text))
            } catch (_: InvalidPasswordException) {
                EmiPdfResult(needPassword = true)
            } catch (_: Throwable) {
                EmiPdfResult()
            }
        })
    }

    fun importStatement(rows: List<com.spendpulse.parser.StatementRow>, onDone: (String) -> Unit) = viewModelScope.launch {
        val r = repo.importStatement(rows)
        onDone(
            buildString {
                append("Read ")
                append(rows.size)
                append(if (rows.size == 1) " row. " else " rows. ")
                append("Added ")
                append(r.added)
                if (r.alreadyKnown > 0) {
                    append("; ")
                    append(r.alreadyKnown)
                    append(" already tracked")
                }
                if (r.named > 0) {
                    append("; found the name for ")
                    append(r.named)
                }
                append(".")
            }
        )
    }
}

/** [found] is null when the file held no EMI schedule, or could not be opened. */
data class EmiPdfResult(val found: com.spendpulse.parser.EmiSchedule? = null, val needPassword: Boolean = false)

data class StatementPreview(
    val rows: List<com.spendpulse.parser.StatementRow> = emptyList(),
    val unsure: Int = 0,
    val pdf: Boolean = false,
    val needPassword: Boolean = false,
    val failed: Boolean = false
)
