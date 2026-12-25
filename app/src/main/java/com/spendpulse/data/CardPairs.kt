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
    val debitLast4: String? = null
)

object CardPairs {
    /**
     * A debit card spends from a bank account, so the two are one card. Joined only where a bank
     * has exactly one of each: with more, no SMS says which belongs to which.
     */
    fun merge(cards: List<CardAccount>): List<CardAccount> {
        val joined = cards.filter { it.bank != "Other" && it.last4 != null && it.instrument != Instrument.CREDIT_CARD }
            .groupBy { it.bank }.values
            .mapNotNull { pair ->
                val account = pair.singleOrNull { it.instrument == Instrument.ACCOUNT }
                val debit = pair.singleOrNull { it.instrument == Instrument.DEBIT_CARD }
                if (pair.size != 2 || account == null || debit == null) null else account to debit
            }
        val gone = joined.flatMap { listOf(it.first.key, it.second.key) }.toSet()
        return cards.filter { it.key !in gone } + joined.map { (account, debit) ->
            account.copy(
                key = account.key + "+" + debit.last4,
                spentPaise = account.spentPaise + debit.spentPaise,
                count = account.count + debit.count,
                debitLast4 = debit.last4
            )
        }
    }

    /** Whether a payment grouped under [single] ("acct|1234") shows when [selected] is tapped. */
    fun matches(selected: String, single: String?): Boolean =
        single != null && single.substringAfter('|') in selected.substringAfter('|').split('+')
}
