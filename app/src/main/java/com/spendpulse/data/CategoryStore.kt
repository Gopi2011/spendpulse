package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The categories a transaction can carry: six built in, plus any the user makes up.
 * Kept in SharedPreferences rather than Room so adding one never touches the schema.
 */
object CategoryStore {
    val builtIn = listOf(
        "Food", "Groceries", "Travel", "Bills", "Shopping",
        "Entertainment", "Health", "Other"
    )

    private val _all = MutableStateFlow(builtIn)
    val all: StateFlow<List<String>> = _all
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("categories", Context.MODE_PRIVATE)
        prefs = p
        val saved = p.getString("extra", "").orEmpty()
            .split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        // A category the user made before it became built in (Travel, from a note) must not
        // now appear twice.
        _all.value = builtIn + saved.filter { e -> builtIn.none { it.equals(e, true) } && !e.equals("Commute", true) }.distinct()
    }

    /** Adds the category if it is genuinely new. Returns the canonical spelling either way. */
    fun add(raw: String): String {
        val tidy = raw.trim().replace(Regex("\\s+"), " ")
            .replaceFirstChar { it.uppercase() }
        if (tidy.isEmpty()) return ""
        _all.value.firstOrNull { it.equals(tidy, true) }?.let { return it }
        val next = _all.value + tidy
        _all.value = next
        prefs?.edit()?.putString("extra", next.drop(builtIn.size).joinToString("\n"))?.apply()
        return tidy
    }

    /** Only user-made categories can go; the six built-in ones stay. */
    fun remove(name: String) {
        if (builtIn.any { it.equals(name, true) }) return
        val next = _all.value.filterNot { it.equals(name, true) }
        _all.value = next
        prefs?.edit()?.putString("extra", next.drop(builtIn.size).joinToString("\n"))?.apply()
    }
}
