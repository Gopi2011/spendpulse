package com.spendpulse.data

import com.spendpulse.parser.Categorizer
import com.spendpulse.parser.ParsedTxn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TxnRepository(
    private val dao: TxnDao,
    private val rules: RuleDao,
    private val budgetDao: BudgetDao,
    private val personDao: PersonDao,
    private val onNew: (Txn) -> Unit = {}
) {
    val all = dao.all()
    val budgets = budgetDao.all()
    val personLabels = personDao.all()

    companion object { const val WINDOW_MS = 2 * 60 * 1000L }

    private suspend fun ruleMap() = rules.all().associate { it.keyword to it.category }

    /**
     * Dedup: an inbox SMS is imported once (smsId). Same UTR = same transaction. Otherwise merge only
     * when amount + direction match within the window AND the alerts come from different sources.
     * Returns true when a new transaction was added. [now] is the event time (SMS date for imports).
     */
    suspend fun ingest(
        p: ParsedTxn, source: Source, now: Long = System.currentTimeMillis(), smsId: Long? = null
    ): Boolean {
        if (smsId != null && dao.bySmsId(smsId) != null) return false
        val existing = p.utr?.let { dao.byUtr(it) }
            ?: dao.candidates(p.amountPaise, p.isDebit, now - WINDOW_MS, now + WINDOW_MS)
                .firstOrNull { it.source != source && it.source != Source.MANUAL }

        if (existing != null) {
            dao.update(
                existing.copy(
                    account = existing.account ?: p.account,
                    utr = existing.utr ?: p.utr,
                    smsId = existing.smsId ?: smsId,
                    merchant = if (existing.merchant == "Unknown") p.merchant else existing.merchant
                )
            )
            return false
        }
        val t = Txn(
            amountPaise = p.amountPaise, isDebit = p.isDebit, merchant = p.merchant,
            account = p.account, utr = p.utr, timestamp = now,
            category = Categorizer.categorize(p.merchant, ruleMap()), source = source, smsId = smsId,
            vpa = p.vpa, isPerson = p.isPerson, bank = p.bank, instrument = p.instrument
        )
        val id = dao.insert(t)
        if (source != Source.IMPORT) onNew(t.copy(id = id)) // live alerts only, not history
        return true
    }

    suspend fun addCash(amountPaise: Long, merchant: String) {
        val m = merchant.ifBlank { "Cash" }
        dao.insert(
            Txn(
                amountPaise = amountPaise, isDebit = true, merchant = m,
                timestamp = System.currentTimeMillis(),
                category = Categorizer.categorize(m, ruleMap()), source = Source.MANUAL
            )
        )
    }

    /** remember = true also saves a rule and recategorizes every payment to the same merchant. */
    suspend fun setCategory(t: Txn, category: String, remember: Boolean) {
        dao.update(t.copy(category = category))
        if (remember && t.merchant != "Unknown") {
            rules.upsert(CategoryRule(t.merchant.lowercase(), category))
            dao.recategorize(t.merchant, category)
        }
    }

    suspend fun toggleExcluded(t: Txn) = dao.update(t.copy(excluded = !t.excluded))

    suspend fun setNote(t: Txn, note: String) = dao.update(t.copy(note = note))

    /** Names whoever this payment went to. The name then stands for every payment to them. */
    suspend fun namePerson(t: Txn, name: String) =
        personDao.upsert(PersonLabel(t.vpa ?: t.merchant.lowercase(), name.trim()))

    /** Keeps your share only; the full bill is remembered so the split can be undone. */
    suspend fun split(t: Txn, ways: Int) {
        if (ways < 2) return
        val original = t.originalPaise ?: t.amountPaise
        dao.update(
            t.copy(
                originalPaise = original, splitWays = ways, amountPaise = original / ways,
                note = if (t.note.isBlank()) "Split $ways ways" else t.note
            )
        )
    }

    suspend fun unsplit(t: Txn) {
        val original = t.originalPaise ?: return
        dao.update(t.copy(amountPaise = original, originalPaise = null, splitWays = 0))
    }
    suspend fun setBudget(category: String, paise: Long) = budgetDao.upsert(Budget(category, paise))
    suspend fun clearBudget(category: String) = budgetDao.delete(category)

    suspend fun exportCsv(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("date,merchant,category,type,amount_inr,account,source,excluded\n")
        dao.allOnce().forEach {
            sb.append(
                listOf(
                    fmt.format(Date(it.timestamp)), q(it.merchant), it.category,
                    if (it.isDebit) "debit" else "credit", "%.2f".format(it.amountPaise / 100.0),
                    it.account ?: "", it.source.name, it.excluded.toString()
                ).joinToString(",")
            ).append('\n')
        }
        return sb.toString()
    }
}
