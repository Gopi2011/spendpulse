package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The notifications kept on this phone. SharedPreferences, so no database schema change. */
object NoticeStore {
    private const val MAX = 60
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000

    private val _items = MutableStateFlow<List<Notice>>(emptyList())
    val items: StateFlow<List<Notice>> = _items
    private var prefs: android.content.SharedPreferences? = null

    @Synchronized
    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("notices", Context.MODE_PRIVATE)
        prefs = p
        _items.value = p.getString("rows", "").orEmpty().split('\n').mapNotNull(Notice::decode)
    }

    fun enabled(type: NoticeType) = prefs?.getBoolean("on_${type.name}", true) ?: true

    fun setEnabled(type: NoticeType, on: Boolean) {
        prefs?.edit()?.putBoolean("on_${type.name}", on)?.apply()
    }

    /** Lists it once per key, newest first, unless its type is switched off. */
    @Synchronized
    fun add(n: Notice) {
        if (!enabled(n.type) || _items.value.any { it.key == n.key }) return
        save((listOf(n) + _items.value.filter { n.at - it.at < KEEP_MS }).take(MAX))
    }

    @Synchronized
    fun markRead(key: String) = save(_items.value.map { if (it.key == key) it.copy(read = true) else it })

    @Synchronized
    fun markAllRead() = save(_items.value.map { it.copy(read = true) })

    @Synchronized
    fun clear() = save(emptyList())

    private fun save(list: List<Notice>) {
        _items.value = list
        prefs?.edit()?.putString("rows", list.joinToString("\n", transform = Notice::encode))?.apply()
    }
}
