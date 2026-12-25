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
    /**
     * A debit card spends from a bank account, so the two are one card. First by SIM: a number
     * whose messages show exactly one account and one debit card. Then by bank, where it has
     * exactly one of each and the SIMs do not say they are apart.
     */
    fun merge(cards: List<CardAccount>): List<CardAccount> {
        val own = cards.filter { it.last4 != null && it.instrument != Instrument.CREDIT_CARD }
        val bySim = own.filter { it.sim != null }.groupBy { it.sim }.values.mapNotNull { pairOf(it) }
        val done = bySim.flatMap { listOf(it.first.key, it.second.key) }.toSet()
        val byBank = own.filter { it.key !in done && it.bank != "Other" }.groupBy { it.bank }.values
            .mapNotNull { pairOf(it) }
            .filter { (account, debit) -> account.sim == null || debit.sim == null || account.sim == debit.sim }
        val joined = bySim + byBank
        val gone = joined.flatMap { listOf(it.first.key, it.second.key) }.toSet()
        return cards.filter { it.key !in gone } + joined.map { (account, debit) ->
            account.copy(
                key = account.key + "+" + debit.last4,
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
