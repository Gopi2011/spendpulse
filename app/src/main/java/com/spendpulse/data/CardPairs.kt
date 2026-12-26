package com.spendpulse.data

/** One bank account or card, with what went out of it this month. */
data class CardAccount(
    val key: String,
    val bank: String,
    val last4: String?,
    val instrument: Instrument,
    val spentPaise: Long,
    val count: Int,
    /** Set when a debit card is shown together with the account it spends from. */
    val debitLast4: String? = null,
    /** The SIM its bank messages arrive on, when the inbox says. */
    val sim: Int? = null
)

object CardPairs {
    /** Every number payments may carry for this card: its own, a shorter spelling of it, its debit card's. */
    fun numbers(card: CardAccount): List<String> = card.key.substringAfter('|').split('+')

    /**
     * The cards worth showing: one for each account, and only where the bank has said what is in it.
     * Leaving out an account with no balance can leave a bank with one account and one debit card,
     * which then belong together, so they are looked at once more.
     */
    fun shown(cards: List<CardAccount>, hasBalance: (CardAccount) -> Boolean): List<CardAccount> =
        merge(merge(cards).filter(hasBalance))

    /** Some alerts give only the last three digits, so "612" and "5612" at one bank are one account. */
    private fun joinSpellings(cards: List<CardAccount>): List<CardAccount> {
        val into = HashMap<String, String>()
        for (c in cards) {
            val short = c.last4?.takeIf { it.length == 3 } ?: continue
            val whole = cards.filter {
                it.last4.orEmpty().length > 3 && it.last4.orEmpty().endsWith(short) && it.instrument == c.instrument &&
                    (it.bank == c.bank || it.bank == "Other" || c.bank == "Other")
            }.singleOrNull() ?: continue
            into[c.key] = whole.key
        }
        return cards.filter { it.key !in into }.map { c ->
            cards.filter { into[it.key] == c.key }.fold(c) { a, b ->
                a.copy(
                    key = a.key + "+" + numbers(b).joinToString("+"),
                    bank = if (a.bank == "Other") b.bank else a.bank,
                    spentPaise = a.spentPaise + b.spentPaise, count = a.count + b.count, sim = a.sim ?: b.sim
                )
            }
        }
    }

    /**
     * A debit card spends from a bank account, so the two are one card. First by SIM: a number
     * whose messages show exactly one account and one debit card, in all or at one bank. Then by
     * bank, where it has exactly one of each and the SIMs do not say they are apart.
     */
    fun merge(found: List<CardAccount>): List<CardAccount> {
        val cards = joinSpellings(found)
        val own = cards.filter { it.last4 != null && it.instrument != Instrument.CREDIT_CARD && it.debitLast4 == null }
        val onSim = own.filter { it.sim != null }.groupBy { it.sim }.values
        // Several banks can text the same number, so a SIM is also looked at one bank at a time.
        val bySim = onSim.flatMap { sim ->
            pairOf(sim)?.let { listOf(it) }
                ?: sim.filter { it.bank != "Other" }.groupBy { it.bank }.values.mapNotNull { pairOf(it) }
        }
        val done = bySim.flatMap { listOf(it.first.key, it.second.key) }.toSet()
        val byBank = own.filter { it.key !in done && it.bank != "Other" }.groupBy { it.bank }.values
            .mapNotNull { pairOf(it) }
            .filter { (account, debit) -> account.sim == null || debit.sim == null || account.sim == debit.sim }
        val joined = bySim + byBank
        val gone = joined.flatMap { listOf(it.first.key, it.second.key) }.toSet()
        return cards.filter { it.key !in gone } + joined.map { (account, debit) ->
            account.copy(
                key = account.key + "+" + numbers(debit).joinToString("+"),
                bank = if (account.bank == "Other") debit.bank else account.bank,
                spentPaise = account.spentPaise + debit.spentPaise,
                count = account.count + debit.count,
                debitLast4 = debit.last4
            )
        }
    }

    private fun pairOf(group: List<CardAccount>): Pair<CardAccount, CardAccount>? {
        if (group.size != 2) return null
        val account = group.singleOrNull { it.instrument == Instrument.ACCOUNT } ?: return null
        val debit = group.singleOrNull { it.instrument == Instrument.DEBIT_CARD } ?: return null
        return account to debit
    }

    /** Whether a payment grouped under [single] ("acct|1234") shows when [selected] is tapped. */
    fun matches(selected: String, single: String?): Boolean =
        single != null && single.substringAfter('|') in selected.substringAfter('|').split('+')
}
