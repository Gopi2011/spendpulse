package com.spendpulse.data

import android.content.Context
import com.spendpulse.parser.ParsedTxn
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
 */
object ReviewInbox {
    const val SKIPPED = "skipped"
    const val MERGED = "merged"
    private const val MAX = 30
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000

    private val _items = MutableStateFlow<List<ReviewItem>>(emptyList())
    val items: StateFlow<List<ReviewItem>> = _items
    private var prefs: android.content.SharedPreferences? = null

    @Synchronized
    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("review_inbox", Context.MODE_PRIVATE)
        prefs = p
        _items.value = p.getString("rows", "").orEmpty().split('\n').mapNotNull(::decode)
    }

    @Synchronized
    fun add(p: ParsedTxn, source: Source, at: Long, reason: String) {
        // The text and the app alert for one event arrive together: list it once.
        val seen = _items.value.any { it.paise == p.amountPaise && it.reason == reason && kotlin.math.abs(it.at - at) < 5 * 60_000L }
        if (seen) return
        val id = (_items.value.maxOfOrNull { it.id } ?: 0L) + 1
        val item = ReviewItem(id, at, p.amountPaise, p.isDebit, p.merchant, p.account, p.utr, p.bank, source, reason)
        save((listOf(item) + _items.value.filter { at - it.at < KEEP_MS }).take(MAX))
        NoticeStore.add(
            Notice(
                "review:$at:${item.paise}", at, NoticeType.REVIEW, "1 message to check",
                Notice.amount(item.paise) + " \u00b7 " + item.merchant
            )
        )
    }

    @Synchronized
    fun remove(id: Long) = save(_items.value.filterNot { it.id == id })

    @Synchronized
    fun clear() = save(emptyList())

    private fun save(list: List<ReviewItem>) {
        _items.value = list
        prefs?.edit()?.putString("rows", list.joinToString("\n", transform = ::encode))?.apply()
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
                f[0].toLong(), f[1].toLong(), f[2].toLong(), f[3].toBoolean(), f[4],
                f[5].ifEmpty { null }, f[6].ifEmpty { null }, f[7].ifEmpty { null }, Source.valueOf(f[8]), f[9]
            )
        } catch (_: Exception) { null }
    }
}
