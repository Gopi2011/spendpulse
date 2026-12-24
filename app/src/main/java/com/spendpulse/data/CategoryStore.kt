package com.spendpulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The categories a transaction can carry: the built-in ones, plus any the user makes up.
 * Kept in SharedPreferences rather than Room so adding one never touches the schema.
 */
object CategoryStore {
    val builtIn = listOf(
        "Food", "Groceries", "Transport", "Shopping", "Bills", "Home & Rent", "Health",
        "Entertainment", "Personal Care", "Sports & Fitness", "Children", "Pet Care", "Education",
        "Travel", "Business", "Gifts & Donations", "Subscriptions", "EMI / Loans",
        "Insurance & Tax", "Investments", "Transfers", "Income", "Other"
    )

    /** What the user changed about a category: its look, and sub-categories of their own. */
    data class Custom(val color: Long? = null, val icon: String? = null, val subs: List<String> = emptyList())

    private val _custom = MutableStateFlow<Map<String, Custom>>(emptyMap())
    val custom: StateFlow<Map<String, Custom>> = _custom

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
        _custom.value = _all.value.mapNotNull { name ->
            val color = if (p.contains("color:$name")) p.getLong("color:$name", 0) else null
            val icon = p.getString("icon:$name", null)
            val subs = p.getString("subs:$name", "").orEmpty().split('\n').filter { it.isNotEmpty() }
            if (color == null && icon == null && subs.isEmpty()) null else name to Custom(color, icon, subs)
        }.toMap()
    }

    fun style(name: String, color: Long, icon: String?) {
        val old = _custom.value[name] ?: Custom()
        _custom.value = _custom.value + (name to old.copy(color = color, icon = icon ?: old.icon))
        prefs?.edit()?.putLong("color:$name", color)?.apply()
        if (icon != null) prefs?.edit()?.putString("icon:$name", icon)?.apply()
    }

    fun addSub(name: String, raw: String, existing: List<String>) {
        val tidy = raw.trim().replace(Regex("\\s+"), " ").replaceFirstChar { it.uppercase() }
        if (tidy.isEmpty() || existing.any { it.equals(tidy, true) }) return
        val old = _custom.value[name] ?: Custom()
        val next = old.copy(subs = old.subs + tidy)
        _custom.value = _custom.value + (name to next)
        prefs?.edit()?.putString("subs:$name", next.subs.joinToString("\n"))?.apply()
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

    /** Only user-made categories can go; the built-in ones stay. */
    fun remove(name: String) {
        if (builtIn.any { it.equals(name, true) }) return
        val next = _all.value.filterNot { it.equals(name, true) }
        _all.value = next
        _custom.value = _custom.value - name
        prefs?.edit()?.putString("extra", next.drop(builtIn.size).joinToString("\n"))
            ?.remove("color:$name")?.remove("icon:$name")?.remove("subs:$name")?.apply()
    }
}
