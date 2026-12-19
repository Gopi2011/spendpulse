package com.spendpulse.data

import com.spendpulse.parser.Categorizer
import com.spendpulse.parser.ParsedTxn
import com.spendpulse.parser.StatementRow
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

    companion object {
        const val WINDOW_MS = 2 * 60 * 1000L
        /** A statement row and a live alert for the same payment can be a day apart. */
        const val STATEMENT_WINDOW_MS = 36L * 60 * 60 * 1000L
        /** Your money leaving one of your accounts and landing in another. */
        const val TRANSFER_WINDOW_MS = 15L * 60 * 1000L
    }

    data class ImportResult(val added: Int, val alreadyKnown: Int, val unreadable: Int)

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
        markIfSelfTransfer(t.copy(id = id))
        if (source != Source.IMPORT) onNew(t.copy(id = id)) // live alerts only, not history
        return true
    }

    /**
     * Rows from a bank statement. Reconciles against what the alerts already captured so a
     * statement never doubles anything up: same reference wins outright, otherwise the same
     * amount and direction inside a day and a half. Anything left over is new history.
     */
    suspend fun importStatement(rows: List<StatementRow>): ImportResult {
        var added = 0
        var known = 0
        val map = ruleMap()
        for (r in rows) {
            val match = r.reference?.let { dao.byUtr(it) }
                ?: dao.candidates(
                    r.amountPaise, r.isDebit,
                    r.timestamp - STATEMENT_WINDOW_MS, r.timestamp + STATEMENT_WINDOW_MS
                ).firstOrNull()
            if (match != null) {
                // The statement often knows the reference when the SMS did not.
                if (match.utr == null && r.reference != null) dao.update(match.copy(utr = r.reference))
                known++
                continue
            }
            dao.insert(
                Txn(
                    amountPaise = r.amountPaise, isDebit = r.isDebit, merchant = r.description,
                    utr = r.reference, timestamp = r.timestamp,
                    category = Categorizer.categorize(r.description, map), source = Source.IMPORT
                )
            )
            added++
        }
        return ImportResult(added, known, 0)
    }

    /**
     * Moving ₹5,000 from your savings to your current account shows up twice: a debit from
     * one and a credit into the other. Neither is spending, so when the pair turns up within
     * a quarter of an hour both are left out of the totals. The user can undo it per entry.
     */
    private suspend fun markIfSelfTransfer(t: Txn) {
        val opposite = dao.candidates(
            t.amountPaise, !t.isDebit,
            t.timestamp - TRANSFER_WINDOW_MS, t.timestamp + TRANSFER_WINDOW_MS
        ).firstOrNull { it.id != t.id && !it.excluded && it.account != t.account }
            ?: return
        dao.update(t.copy(excluded = true, note = noteOr(t.note, "Transfer between your own accounts")))
        dao.update(opposite.copy(excluded = true, note = noteOr(opposite.note, "Transfer between your own accounts")))
    }

    private fun noteOr(existing: String, fallback: String) = existing.ifBlank { fallback }

    suspend fun addCash(amountPaise: Long, merchant: String, whenMillis: Long = System.currentTimeMillis()) {
        val m = merchant.ifBlank { "Cash" }
        dao.insert(
            Txn(
                amountPaise = amountPaise, isDebit = true, merchant = m,
                timestamp = whenMillis,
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
