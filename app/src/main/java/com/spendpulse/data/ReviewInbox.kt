package com.spendpulse.data

import android.content.Context
import com.spendpulse.parser.ParsedTxn
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A message the app was not sure about, waiting for the user to add it or ignore it. */
data class ReviewItem(
    val id: Long,
    val at: Long,
    val paise: Long,
    val isDebit: Boolean,
    val merchant: String,
    val account: String?,
    val utr: String?,
    val bank: String?,
    val source: Source,
    val reason: String
)

/**
 * Holds what was skipped or merged on a judgement call, so a wrong call can be put right.
 * The message text itself is not kept. SharedPreferences, so no database schema change.
 *
 * What the user has answered is remembered too, so the same message sent again is not asked twice.
 */
object ReviewInbox {
    const val SKIPPED = "skipped"
    const val MERGED = "merged"
    private const val MAX = 30
    private const val MAX_ANSWERED = 200
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val KEEP_MS = 30 * DAY_MS
    /** The text and the app alert for one event arrive together. */
    private const val SAME_EVENT_MS = 5 * 60_000L
    /** Under a month, so next month's bill for the same amount is asked about again. */
    private const val REPEAT_MS = 25 * DAY_MS

    private val _items = MutableStateFlow<List<ReviewItem>>(emptyList())
    val items: StateFlow<List<ReviewItem>> = _items
    /** Ignored or added already. Never shown. */
    private var answered: List<ReviewItem> = emptyList()
    private var prefs: android.content.SharedPreferences? = null

    @Synchronized
    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("review_inbox", Context.MODE_PRIVATE)
        prefs = p
        _items.value = p.getString("rows", "").orEmpty().split('\n').mapNotNull(::decode)
        answered = p.getString("answered", "").orEmpty().split('\n').mapNotNull(::decode)
    }

    @Synchronized
    fun add(p: ParsedTxn, source: Source, at: Long, reason: String) {
        val item = ReviewItem(0, at, p.amountPaise, p.isDebit, p.merchant, p.account, p.utr, p.bank, source, reason)
        if (answered.any { same(it, item) }) return
        val waiting = _items.value.firstOrNull { same(it, item) }
        if (waiting != null) {
            // The same reminder on a later day: one card, showing when it last came.
            if (at - waiting.at >= SAME_EVENT_MS) {
                save(listOf(waiting.copy(at = at, utr = waiting.utr ?: item.utr)) + _items.value.filterNot { it.id == waiting.id })
            }
            return
        }
        val id = (_items.value.maxOfOrNull { it.id } ?: 0L) + 1
        save((listOf(item.copy(id = id)) + _items.value.filter { at - it.at < KEEP_MS }).take(MAX))
        NoticeStore.add(
            Notice(
                "review:$at:${item.paise}", at, NoticeType.REVIEW, "1 message to check",
                Notice.amount(item.paise) + " \u00b7 " + item.merchant
            )
        )
    }

    /** Whether [b] is the message [a] sent again, rather than another payment. */
    private fun same(a: ReviewItem, b: ReviewItem): Boolean {
        if (a.paise != b.paise || a.isDebit != b.isDebit || a.reason != b.reason) return false
        // Two different references are two different payments, however alike they look.
        if (a.utr != null && b.utr != null) return a.utr == b.utr
        val apart = kotlin.math.abs(a.at - b.at)
        if (apart < SAME_EVENT_MS) return true
        // A merged alert is a real payment, so a later one like it must still be asked about.
        if (a.reason != SKIPPED || apart >= REPEAT_MS || !a.merchant.equals(b.merchant, ignoreCase = true)) return false
        // With no name to go by, it must at least be the same sender.
        return Payee.isNamed(a.merchant) || (a.bank == b.bank && a.source == b.source)
    }

    /** Takes a message off the list once the user has ignored it or added it. */
    @Synchronized
    fun remove(id: Long) = answer(_items.value.filter { it.id == id })

    /** "Ignore all". */
    @Synchronized
    fun clear() = answer(_items.value)

    /** For tests. */
    @Synchronized
    fun reset() {
        answered = emptyList()
        save(emptyList())
    }

    private fun answer(done: List<ReviewItem>) {
        val oldest = System.currentTimeMillis() - KEEP_MS
        answered = (done + answered.filter { it.at > oldest }).take(MAX_ANSWERED)
        save(_items.value - done.toSet())
        // Answered, so the bell stops counting it too.
        for (paise in done.map { it.paise }.toSet() - _items.value.map { it.paise }.toSet()) {
            NoticeStore.items.value
                .filter { !it.read && it.type == NoticeType.REVIEW && it.key.endsWith(":$paise") }
                .forEach { NoticeStore.markRead(it.key) }
        }
    }

    private fun save(list: List<ReviewItem>) {
        _items.value = list
        prefs?.edit()
            ?.putString("rows", list.joinToString("\n", transform = ::encode))
            ?.putString("answered", answered.joinToString("\n", transform = ::encode))
            ?.apply()
    }

    private fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ')

    private fun encode(i: ReviewItem) = listOf(
        i.id, i.at, i.paise, i.isDebit, clean(i.merchant), clean(i.account), clean(i.utr), clean(i.bank), i.source.name, i.reason
    ).joinToString("\t")

    private fun decode(row: String): ReviewItem? {
        val f = row.split('\t')
        if (f.size != 10) return null
        return try {
            ReviewItem(
                f[0].toLong(), f[1].toLong(), f[2].toLong(), f[3].toBoolean(),
                // Saved by an earlier version, which took a shouted "URGENT" for the name.
                if (TxnParser.isShout(f[4])) "Unknown" else f[4],
                f[5].ifEmpty { null }, f[6].ifEmpty { null }, f[7].ifEmpty { null }, Source.valueOf(f[8]), f[9]
            )
        } catch (_: Exception) { null }
    }
}
