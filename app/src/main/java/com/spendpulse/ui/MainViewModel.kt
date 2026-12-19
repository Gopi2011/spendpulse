package com.spendpulse.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spendpulse.SpendApp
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
    val byCategory: List<Pair<String, Long>> = emptyList(),
    val topMerchants: List<Pair<String, Long>> = emptyList(),
    val txns: List<Txn> = emptyList()
)

/** A merchant that charges about the same amount in three or more separate months. */
data class Recurring(val merchant: String, val amountPaise: Long, val day: Int, val category: String)

enum class TxnFilter(val label: String) { ALL("All"), SPENT("Spent"), INCOME("Income") }

private fun monthRange(offset: Int): Pair<Long, Long> {
    val c = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.MONTH, offset)
    }
    val start = c.timeInMillis
    c.add(Calendar.MONTH, 1)
    return start to c.timeInMillis
}

private fun dayOf(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_MONTH)
private fun monthKey(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }
    .let { it.get(Calendar.YEAR) * 100 + it.get(Calendar.MONTH) }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as SpendApp).repo
    private val offset = MutableStateFlow(0)
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(TxnFilter.ALL)
    val allTime = MutableStateFlow(false)
    val selected = MutableStateFlow<Long?>(null)   // id of the transaction shown in the detail sheet

    val state = combine(repo.all, offset) { list, off ->
        val (start, end) = monthRange(off)
        val (pStart, pEnd) = monthRange(off - 1)
        val month = list.filter { it.timestamp in start until end }
        val spent = month.filter { it.isDebit && !it.excluded }
        val prevSpent = list.filter { it.isDebit && !it.excluded && it.timestamp in pStart until pEnd }.sumOf { it.amountPaise }

        val cal = Calendar.getInstance().apply { timeInMillis = start }
        val len = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daily = LongArray(len)
        spent.forEach { daily[dayOf(it.timestamp) - 1] += it.amountPaise }

        val thisMonth = off == 0
        val today = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        val elapsed = if (thisMonth) today else len

        Dashboard(
            label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(start)),
            canGoNext = off < 0,
            spent = spent.sumOf { it.amountPaise },
            income = month.filter { !it.isDebit && !it.excluded }.sumOf { it.amountPaise },
            prevSpent = prevSpent,
            daily = daily.toList(),
            elapsedDays = elapsed.coerceAtLeast(1),
            daysLeft = if (thisMonth) (len - today + 1).coerceAtLeast(1) else 1,
            noSpendDays = (0 until elapsed).count { daily[it] == 0L },
            byCategory = spent.groupBy { it.category }.map { (c, l) -> c to l.sumOf { it.amountPaise } }.sortedByDescending { it.second },
            topMerchants = spent.groupBy { it.merchant }.map { (m, l) -> m to l.sumOf { it.amountPaise } }.sortedByDescending { it.second }.take(5),
            txns = month
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Dashboard())

    val budgets = repo.budgets.map { l -> l.associate { it.category to it.limitPaise } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Subscription finder. For each merchant it tries every payment as the "usual" amount and counts
     * how many separate months have a payment within 12% of it, so one odd payment to the same shop
     * does not hide a real subscription.
     */
    val recurring = repo.all.map { list ->
        list.filter { it.isDebit }.groupBy { it.merchant }.mapNotNull { (merchant, l) ->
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

    val visible = combine(repo.all, state, query, filter, allTime) { all, d, q, f, every ->
        (if (every) all else d.txns).filter { t ->
            (q.isBlank() || t.merchant.contains(q, true) || t.category.contains(q, true) || t.note.contains(q, true)) &&
                when (f) { TxnFilter.ALL -> true; TxnFilter.SPENT -> t.isDebit; TxnFilter.INCOME -> !t.isDebit }
        }.sortedByDescending { it.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The transaction behind the detail sheet, kept live so edits show immediately. */
    val sheetTxn = combine(repo.all, selected) { all, id -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun prevMonth() { offset.value -= 1 }
    fun nextMonth() { if (offset.value < 0) offset.value += 1 }

    fun addCash(rupees: Double, merchant: String) = viewModelScope.launch { repo.addCash((rupees * 100).toLong(), merchant) }
    fun toggleExcluded(t: Txn) = viewModelScope.launch { repo.toggleExcluded(t) }
    fun setCategory(t: Txn, c: String, remember: Boolean) = viewModelScope.launch { repo.setCategory(t, c, remember) }
    fun setNote(t: Txn, note: String) = viewModelScope.launch { repo.setNote(t, note) }
    fun split(t: Txn, ways: Int) = viewModelScope.launch { repo.split(t, ways) }
    fun unsplit(t: Txn) = viewModelScope.launch { repo.unsplit(t) }
    fun setBudget(cat: String, rupees: Double) = viewModelScope.launch { repo.setBudget(cat, (rupees * 100).toLong()) }
    fun clearBudget(cat: String) = viewModelScope.launch { repo.clearBudget(cat) }
    fun scanOldMessages(days: Int, onDone: (Int) -> Unit) = viewModelScope.launch {
        onDone(SmsImporter.run(getApplication(), repo, System.currentTimeMillis() - days * 86_400_000L))
    }
    fun export(onReady: (String) -> Unit) = viewModelScope.launch { onReady(repo.exportCsv()) }
}
