package com.spendpulse.data

/** The kinds of notification, each with its own switch in Profile. */
enum class NoticeType(val label: String) {
    PAID("Payments made"),
    RECEIVED("Money received"),
    BUDGET("Budget alerts"),
    DUE("Bills and EMIs due"),
    REVIEW("Messages to review"),
    CATEGORY("Needs a category")
}

/**
 * One line in the Notifications page. Amounts are kept as tokens, not text, so "Hide on open"
 * can mask them. [target] says what a tap opens: a payment id or nothing.
 */
data class Notice(
    val key: String,
    val at: Long,
    val type: NoticeType,
    val title: String,
    val body: String,
    val target: Long = 0,
    val read: Boolean = false
) {
    companion object {
        private val token = Regex("\\{p:(-?\\d+)\\}")

        fun amount(paise: Long) = "{p:$paise}"

        fun render(text: String, money: (Long) -> String): String =
            token.replace(text) { money(it.groupValues[1].toLong()) }

        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

        fun encode(n: Notice) = listOf(
            clean(n.key), n.at, n.type.name, clean(n.title), clean(n.body), n.target, n.read
        ).joinToString("\t")

        fun decode(row: String): Notice? {
            val f = row.split('\t')
            if (f.size != 7) return null
            return try {
                Notice(f[0], f[1].toLong(), NoticeType.valueOf(f[2]), f[3], f[4], f[5].toLong(), f[6].toBoolean())
            } catch (_: Exception) { null }
        }
    }
}
