package com.spendpulse.data

import kotlinx.coroutines.flow.first
import com.spendpulse.parser.Categorizer
import com.spendpulse.parser.ParsedTxn
import com.spendpulse.parser.StatementPayees
import com.spendpulse.parser.StatementRow
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /**
     * Deciding "have I seen this payment?" and then saving it must not interleave with another
     * payment doing the same. A text, a UPI notification and the first-run inbox read can all
     * arrive together, and two that checked before either saved both saved: one payment, twice.
     */
    private val ingestLock = Mutex()

    val all = dao.all()
    val budgets = budgetDao.all()
    val personLabels = personDao.all()

    companion object {
        const val WINDOW_MS = 5 * 60 * 1000L
        const val SAME_SOURCE_MS = 90 * 1000L
        const val LEDGER_MATCH_MS = 2 * 60 * 1000L
        /** A bank's SMS can come well after the UPI app's alert, or the other way round. */
        const val LATE_MS = 30 * 60 * 1000L
        private const val OLDEST_ALERT_MS = 7L * 24 * 60 * 60 * 1000

        /**
         * When the payment behind a notification happened. The time the notification carries
         * ([shown]) stays the same when the app posts it again; the time it is read does not.
         */
        fun alertTime(shown: Long, now: Long): Long = if (shown in now - OLDEST_ALERT_MS..now) shown else now

        /** A statement row and a live alert for the same payment can be a day apart. */
        const val STATEMENT_WINDOW_MS = 36L * 60 * 60 * 1000L
        /** Your money leaving one of your accounts and landing in another. */
        const val TRANSFER_WINDOW_MS = 15L * 60 * 1000L
        /** A card with a purchase this recently is one whose spending is being tracked. */
        const val CARD_WINDOW_MS = 60L * 24 * 60 * 60 * 1000
    }

    data class ImportResult(val added: Int, val alreadyKnown: Int, val unreadable: Int, val named: Int = 0)

    /** Commute and Travel meant the same thing to people, so what was filed as Commute is now Travel. */
    suspend fun mergeCommuteIntoTravel() {
        dao.renameCategory("Commute", "Travel")
        rules.renameCategory("Commute", "Travel")
        val budgets = budgetDao.all().first().associateBy { it.category }
        val commute = budgets["Commute"] ?: return
        // Both budgets covered different spending, so the merged one is their sum.
        budgetDao.delete("Commute")
        budgetDao.upsert(Budget("Travel", commute.limitPaise + (budgets["Travel"]?.limitPaise ?: 0L)))
    }

    private suspend fun ruleMap() = rules.all().associate { it.keyword to it.category }

    /**
     * In order of how much it knows: what the user chose for this payee's new payments, then a rule
     * from an earlier version, then what this payee was filed under last time, then the merchant
     * keyword map. Learning from the last payment means a second payment to the same shop or person
     * lands where the user put the first, without asking.
     */
    private suspend fun chooseCategory(merchant: String, vpa: String?): String {
        Filing.pinFor(merchant, vpa)?.let { return it.category }
        val map = ruleMap()
        map[merchant.lowercase()]?.let { return it }
        // "Other" is not an answer worth repeating.
        history(merchant, vpa).firstOrNull { it.category != "Other" }?.let { return it.category }
        return Categorizer.categorize(merchant, map)
    }

    /** Every saved payment to this payee, newest first. */
    private suspend fun history(merchant: String, vpa: String?): List<Txn> =
        if (!Payee.isNamed(merchant) && vpa == null) emptyList()
        else dao.allOnce().filter { Payee.same(merchant, vpa, it.merchant, it.vpa) }

    private suspend fun chooseSub(merchant: String, vpa: String?, category: String): String? {
        Filing.pinFor(merchant, vpa)?.let { if (it.category == category) return it.sub }
        return history(merchant, vpa).firstOrNull { it.category == category && it.subCategory != null }?.subCategory
    }

    /**
     * Payments saved as new before their payee was recognised take the category already given
     * to that payee. Only unfiled ones are touched. Returns how many were filled.
     */
    suspend fun fillFromKnownPayees(): Int = ingestLock.withLock {
        val all = dao.allOnce()
        val filed = all.filter { it.category != "Other" }
        var count = 0
        for (t in all.filter { it.category == "Other" && it.subCategory == null }) {
            if (!Payee.isNamed(t.merchant) && t.vpa == null) continue
            val pin = Filing.pinFor(t.merchant, t.vpa)
            if (pin != null) {
                // Only what the user's own choice for this payee covers.
                if (pin.category == "Other" || t.timestamp < pin.since || t.id in Filing.state.own) continue
                dao.setCategory(t.id, pin.category)
                pin.sub?.let { dao.setSubCategory(t.id, it) }
                count++
                continue
            }
            val known = filed.firstOrNull { Payee.same(t.merchant, t.vpa, it.merchant, it.vpa) } ?: continue
            dao.setCategory(t.id, known.category)
            known.subCategory?.let { dao.setSubCategory(t.id, it) }
            count++
        }
        count
    }

    /**
     * Dedup: an inbox SMS is imported once (smsId). Same UTR = same transaction. Otherwise merge only
     * when amount + direction match within the window AND the alerts come from different sources.
     * Returns true when a new transaction was added. [now] is the event time (SMS date for imports).
     */
    suspend fun ingest(
        p: ParsedTxn, source: Source, now: Long = System.currentTimeMillis(), smsId: Long? = null
    ): Boolean = ingestLock.withLock { ingestLocked(p, source, now, smsId) }

    private suspend fun ingestLocked(
        p: ParsedTxn, source: Source, now: Long, smsId: Long?
    ): Boolean {
        if (smsId != null && dao.bySmsId(smsId) != null) return false
        val window = dao.candidates(p.amountPaise, p.isDebit, now - WINDOW_MS, now + WINDOW_MS)
            // Two different references are two different payments, however alike they look.
            .filter { it.utr == null || p.utr == null || it.utr == p.utr }
        val existing = p.utr?.let { dao.byUtr(it, p.isDebit) }
            // The usual case: the SMS and the UPI-app alert for one payment, each a different source.
            ?: window.firstOrNull {
                it.source != source && it.source != Source.MANUAL && it.source != Source.EMI &&
                    // Minutes apart and plainly naming two payees: two payments.
                    (kotlin.math.abs(it.timestamp - now) <= SAME_SOURCE_MS || !differentPayees(it, p))
            }
            // The same payment re-announced by a second app (both notifications, so the same
            // source): accept it only when it is the same payee and lands within a minute or two.
            ?: window.firstOrNull {
                it.source != Source.MANUAL && it.source != Source.EMI &&
                    kotlin.math.abs(it.timestamp - now) <= SAME_SOURCE_MS && samePayee(it, p)
            }
            ?: lateMatch(p, source, now)

        if (existing != null) {
            // Merged although the two alerts name different payees: the user may know better.
            if (source != Source.IMPORT && existing.source != source && differentPayees(existing, p)) {
                ReviewInbox.add(p, source, now, ReviewInbox.MERGED)
            }
            dao.update(
                existing.copy(
                    account = existing.account ?: p.account,
                    utr = existing.utr ?: p.utr,
                    smsId = existing.smsId ?: smsId,
                    // A payment first caught from a UPI app has no bank; the SMS that follows
                    // does. Not carrying it over left that payment on a card of its own.
                    bank = existing.bank ?: p.bank,
                    vpa = existing.vpa ?: p.vpa,
                    merchant = if (Payee.isStandIn(existing.merchant) && p.merchant != "Unknown") p.merchant else existing.merchant
                )
            )
            return false
        }
        // Scanning old messages must not bring back what the user deleted.
        if (source == Source.IMPORT && DeletedTxns.matches(p.amountPaise, p.isDebit, p.utr, smsId, now, WINDOW_MS)) return false
        // Nor may a UPI app posting the same alert again.
        if (source == Source.NOTIFICATION && DeletedTxns.matches(p.amountPaise, p.isDebit, p.utr, null, now, SAME_SOURCE_MS)) return false
        // A category and note the user picked when they scanned this payee's QR to pay.
        val pending = if (source != Source.IMPORT) PendingLabels.take(p.vpa) else null
        val category = pending?.category ?: if (p.salary) "Income" else chooseCategory(p.merchant, p.vpa)
        val fresh = Txn(
            amountPaise = p.amountPaise, isDebit = p.isDebit, merchant = p.merchant,
            account = p.account, utr = p.utr, timestamp = now,
            category = category, subCategory = if (p.salary) "Salary" else chooseSub(p.merchant, p.vpa, category),
            source = source, smsId = smsId,
            note = pending?.note.orEmpty(),
            vpa = p.vpa, isPerson = p.isPerson, bank = p.bank, instrument = p.instrument
        )
        // A payee the user has said is their own account never counts as spending; and the bank's
        // own monthly EMI auto-debit is left out, since the instalment is already in the ledger.
        val t = when {
            // The card company acknowledging a bill payment is not income. The bank's debit is
            // left out only when the card's purchases are being tracked, else nothing counts it.
            p.cardBill && (!p.isDebit || dao.cardSpends(now - CARD_WINDOW_MS) > 0) ->
                fresh.copy(excluded = true, note = "Credit card bill payment")
            OwnAccounts.isOwn(fresh) || p.selfTransfer ->
                fresh.copy(excluded = true, note = "Transfer between your own accounts")
            matchesRunningEmi(p, now) ->
                fresh.copy(excluded = true, note = "EMI instalment \u2014 already in your plan")
            else -> fresh
        }
        val id = dao.insert(t)
        markIfSelfTransfer(t.copy(id = id))
        if (source != Source.IMPORT) onNew(t.copy(id = id)) // live alerts only, not history
        return true
    }

    /**
     * The other half of a payment whose SMS and app alert came far apart. Only when the two surely
     * name one payee and the bank gave a reference: a second payment then has a reference of its own.
     */
    private suspend fun lateMatch(p: ParsedTxn, source: Source, now: Long): Txn? =
        dao.candidates(p.amountPaise, p.isDebit, now - LATE_MS, now + LATE_MS)
            .filter {
                onePayment(it.source, it.utr, source, p.utr) && Payee.surelySame(it.merchant, it.vpa, p.merchant, p.vpa)
            }
            .minByOrNull { kotlin.math.abs(it.timestamp - now) }

    /** One side is the bank's message, the other a UPI app's, and one reference at most between them. */
    private fun onePayment(a: Source, utrA: String?, b: Source, utrB: String?): Boolean {
        fun bank(s: Source) = s == Source.SMS || s == Source.IMPORT
        return (a == Source.NOTIFICATION && bank(b) || b == Source.NOTIFICATION && bank(a)) &&
            (utrA != null || utrB != null) && (utrA == null || utrB == null || utrA == utrB)
    }

    /**
     * Joins pairs that earlier versions saved as two: the bank's SMS and the UPI app's alert for one
     * payment. The entry the user has filed or written a note on is the one kept. A pair in
     * [bothReal], or with the user's work on both sides, is left alone. Returns how many were joined.
     */
    suspend fun joinSavedCopies(bothReal: Set<String>): Int = ingestLock.withLock {
        fun worked(t: Txn) = t.note.isNotBlank() || t.subCategory != null
        val rows = dao.allOnce().filter { !it.excluded && it.originalPaise == null }
        val gone = mutableSetOf<Long>()
        for (app in rows.filter { it.source == Source.NOTIFICATION }) {
            val bank = rows.filter {
                it.id !in gone && it.amountPaise == app.amountPaise && it.isDebit == app.isDebit &&
                    kotlin.math.abs(it.timestamp - app.timestamp) <= LATE_MS &&
                    onePayment(it.source, it.utr, app.source, app.utr) &&
                    Payee.surelySame(it.merchant, it.vpa, app.merchant, app.vpa) &&
                    NotDuplicates.keyOf(it.id, app.id) !in bothReal
            }.minByOrNull { kotlin.math.abs(it.timestamp - app.timestamp) } ?: continue
            if (worked(app) && worked(bank)) continue
            val (keep, drop) = if (worked(app)) app to bank else bank to app
            dao.update(
                keep.copy(
                    account = keep.account ?: drop.account, utr = keep.utr ?: drop.utr, smsId = keep.smsId ?: drop.smsId,
                    bank = keep.bank ?: drop.bank, vpa = keep.vpa ?: drop.vpa
                )
            )
            dao.delete(drop)
            gone.add(bank.id)
        }
        gone.size
    }

    /**
     * Deletes the entry one ledger-app message made: by its inbox id, or, for one caught as it
     * arrived, by the same amount, direction and name within a couple of minutes.
     */
    suspend fun removeLedgerEntry(p: ParsedTxn, smsId: Long, at: Long) = ingestLock.withLock {
        val row = dao.bySmsId(smsId)?.takeIf { it.source == Source.SMS || it.source == Source.IMPORT }
            ?: dao.candidates(p.amountPaise, p.isDebit, at - LEDGER_MATCH_MS, at + LEDGER_MATCH_MS)
                .firstOrNull { it.source == Source.SMS && it.smsId == null && it.merchant == p.merchant }
        if (row != null) dao.delete(row)
    }

    /**
     * Rows from a bank statement. Reconciles against what the alerts already captured so a
     * statement never doubles anything up: same reference wins outright, otherwise the same
     * amount and direction inside a day and a half. Anything left over is new history.
     */
    suspend fun importStatement(rows: List<StatementRow>): ImportResult = ingestLock.withLock {
        var added = 0
        var known = 0
        var named = 0
        // One saved payment can answer for one row only: two identical rows are two payments.
        val used = mutableSetOf<Long>()
        for (r in rows) {
            val byRef = r.reference?.let { dao.byUtr(it, r.isDebit) }
            val near = if (byRef != null) emptyList() else dao.candidates(
                r.amountPaise, r.isDebit,
                r.timestamp - STATEMENT_WINDOW_MS, r.timestamp + STATEMENT_WINDOW_MS
            ).filter { it.id !in used && (it.utr == null || r.reference == null || it.utr == r.reference) }
            val match = byRef ?: near.minByOrNull { kotlin.math.abs(it.timestamp - r.timestamp) }
            if (match != null) {
                used.add(match.id)
                // The statement often knows the reference, and whom it went to, when the SMS did not.
                // Without a shared reference it must be the only payment of that amount around
                // then, on both sides, or what is written here could be another payment's.
                val sure = byRef != null || near.size == 1 && rows.count {
                    it.amountPaise == r.amountPaise && it.isDebit == r.isDebit &&
                        kotlin.math.abs(it.timestamp - r.timestamp) <= 2 * STATEMENT_WINDOW_MS
                } == 1
                if (sure) {
                    if (match.utr == null && r.reference != null) dao.fillUtr(match.id, r.reference)
                    if (nameFromStatement(match, r)) named++
                }
                known++
                continue
            }
            val name = r.payee?.name ?: r.description
            val category = chooseCategory(name, null)
            used.add(
                dao.insert(
                    Txn(
                        amountPaise = r.amountPaise, isDebit = r.isDebit, merchant = name,
                        utr = r.reference, timestamp = r.timestamp,
                        category = category, subCategory = chooseSub(name, null, category),
                        source = Source.IMPORT
                    )
                )
            )
            added++
        }
        ImportResult(added, known, 0, named)
    }

    /** Puts the statement's payee on a payment still without one. Nothing that has a name is touched. */
    private suspend fun nameFromStatement(t: Txn, r: StatementRow): Boolean {
        val payee = r.payee ?: return false
        if (t.source == Source.MANUAL || t.source == Source.EMI) return false
        if (!unnamed(t) && !t.merchant.startsWith(Payee.ACCOUNT_PREFIX)) return false
        val name = payee.name ?: payee.vpa?.let { TxnParser.handleName(it) } ?: return false
        if (name.trim().lowercase() in junkNames || name.equals(t.merchant, ignoreCase = true)) return false
        // The UPI ID says little next to a name, but is all there is to group by without one.
        val vpa = t.vpa ?: payee.vpa.takeIf { payee.name == null }
        giveName(t, name, vpa, t.isPerson || t.vpa == null && vpa != null && StatementPayees.isPhone(vpa))
        return true
    }

    /** Names a payment, and files it as that payee is usually filed unless the user already has. */
    private suspend fun giveName(t: Txn, name: String, vpa: String?, person: Boolean) {
        dao.repairParsed(t.id, t.account, t.bank, t.instrument, vpa, person, name)
        if (t.category != "Other" || t.subCategory != null) return
        val category = chooseCategory(name, vpa)
        if (category == "Other") return
        dao.setCategory(t.id, category)
        chooseSub(name, vpa, category)?.let { dao.setSubCategory(t.id, it) }
    }

    /**
     * Earlier builds could read the same inbox message twice when two reads overlapped. Keeps
     * the first row for each message and removes the later copies. Returns how many went.
     */
    suspend fun removeRepeatedInboxRows(): Int = ingestLock.withLock { dao.deleteRepeatedInboxRows() }

    /**
     * Moving ₹5,000 from your savings to your current account shows up twice: a debit from
     * one and a credit into the other. Neither is spending, so when the pair turns up within
     * a quarter of an hour both are left out of the totals. The user can undo it per entry.
     */
    private suspend fun markIfSelfTransfer(t: Txn) {
        val opposite = dao.candidates(
            t.amountPaise, !t.isDebit,
            t.timestamp - TRANSFER_WINDOW_MS, t.timestamp + TRANSFER_WINDOW_MS
        ).filter { it.id != t.id && !it.excluded && it.account != t.account && it.amountPaise == t.amountPaise }
            .let { list ->
                // Both banks quote the same reference for one transfer. Failing that, pair only when
                // the references do not disagree and neither side is a shop we recognise.
                list.firstOrNull { t.utr != null && it.utr == t.utr }
                    ?: list.firstOrNull { (t.utr == null || it.utr == null) && !isShop(t) && !isShop(it) }
            }
            ?: return
        for (x in listOf(t, opposite)) {
            dao.setExcluded(x.id, true)
            if (x.note.isBlank()) dao.setNote(x.id, "Transfer between your own accounts")
        }
    }

    private fun isShop(t: Txn) = Categorizer.categorize(t.merchant) != "Other"

    suspend fun addCash(
        amountPaise: Long, merchant: String, whenMillis: Long = System.currentTimeMillis(),
        category: String? = null, subCategory: String? = null
    ) {
        val m = merchant.ifBlank { "Cash" }
        val chosen = category ?: Filing.pinFor(m, null)?.category ?: Categorizer.categorize(m, ruleMap())
        dao.insert(
            Txn(
                amountPaise = amountPaise, isDebit = true, merchant = m,
                timestamp = whenMillis,
                category = chosen, subCategory = subCategory ?: chooseSub(m, null, chosen),
                source = Source.MANUAL
            )
        )
    }

    /** The user says a listed message was a payment: saved as it stands, with no duplicate check. */
    suspend fun addReviewed(item: ReviewItem) = ingestLock.withLock {
        val category = chooseCategory(item.merchant, null)
        val id = dao.insert(
            Txn(
                amountPaise = item.paise, isDebit = item.isDebit, merchant = item.merchant,
                account = item.account, utr = item.utr, timestamp = item.at,
                category = category, subCategory = chooseSub(item.merchant, null, category),
                source = item.source, bank = item.bank
            )
        )
        ReviewInbox.remove(item.id)
        id
    }

    /**
     * Corrects what was misread. The original facts are remembered as deleted, so reading the
     * old message again does not add the wrong version back.
     */
    suspend fun edit(t: Txn, amountPaise: Long, isDebit: Boolean, whenMillis: Long) {
        val now = dao.byId(t.id) ?: return
        val amountChanged = amountPaise != now.amountPaise
        if (!amountChanged && isDebit == now.isDebit && whenMillis == now.timestamp) return
        if (now.smsId == null && (now.source == Source.SMS || now.source == Source.NOTIFICATION)) DeletedTxns.add(now)
        dao.update(
            now.copy(
                amountPaise = amountPaise, isDebit = isDebit, timestamp = whenMillis,
                // A new amount replaces any split of the old one.
                originalPaise = if (amountChanged) null else now.originalPaise,
                splitWays = if (amountChanged) 0 else now.splitWays
            )
        )
    }

    /** Files this payment only, with nothing learnt from it: what a note suggests. */
    suspend fun setCategory(t: Txn, category: String) = dao.setCategory(t.id, category)

    /** What the "Change which payments?" popup counts from. Null when the payment is gone. */
    suspend fun filingPlan(t: Txn): FilingPlan? {
        val now = dao.byId(t.id) ?: return null
        return FilingPlan(now, history(now.merchant, now.vpa), Filing.state.own)
    }

    /**
     * Files [t], and as many other payments to its payee as [reach] says, under [category] and [sub].
     * New payments follow when the reach covers them; otherwise they stay filed as they were until now.
     */
    suspend fun file(t: Txn, category: String, sub: String?, reach: Reach, includeOwn: Boolean = false): FilingUndo? =
        ingestLock.withLock {
            val plan = filingPlan(t) ?: return@withLock null
            val now = plan.t
            val before = Filing.state
            val rows = plan.hits(category, sub, reach, includeOwn)
            // Read before anything changes: it is learnt from the payments about to change.
            val usual = if (reach.covers) category else chooseCategory(now.merchant, now.vpa)
            val usualSub = if (reach.covers) sub else chooseSub(now.merchant, now.vpa, usual)
            for (x in rows) {
                dao.setCategory(x.id, category)
                dao.setSubCategory(x.id, sub)
            }
            if (Payee.isNamed(now.merchant) || now.vpa != null) {
                val since = when (reach) {
                    Reach.UPCOMING -> now.timestamp
                    Reach.PAST -> now.timestamp + 1
                    else -> 0L
                }
                val ids = rows.map { it.id }.toSet()
                Filing.pin(
                    PayeePin(now.merchant, now.vpa, usual, usualSub, since),
                    if (reach == Reach.ONE) before.own + ids else before.own - ids
                )
            }
            FilingUndo(rows, before)
        }

    suspend fun undoFiling(u: FilingUndo) = ingestLock.withLock {
        for (x in u.before) {
            dao.setCategory(x.id, x.category)
            dao.setSubCategory(x.id, x.subCategory)
        }
        Filing.set(u.state)
    }

    /** A user-made category goes; what was filed under it is kept, under Other. */
    suspend fun deleteCategory(name: String) {
        dao.dropCategory(name)
        rules.renameCategory(name, "Other")
        budgetDao.deleteWithSubs(name)
        CategoryStore.remove(name)
        Filing.dropCategory(name)
    }

    suspend fun toggleExcluded(t: Txn) = dao.setExcluded(t.id, !t.excluded)

    /** "This is my own account": leaves out this payment and every one to or from that payee. */
    suspend fun markOwnAccount(t: Txn) {
        val key = OwnAccounts.keyOf(t)
        // Those with a note of the user's own cannot be told apart by the note written here.
        val noted = dao.allOnce().filter { it.note.isNotBlank() && !it.excluded && OwnAccounts.holds(key, it) }
        OwnAccounts.add(key)
        OwnAccounts.remember(noted.map { it.id })
        dao.excludePayee(key, "Transfer between your own accounts")
    }

    suspend fun unmarkOwnAccount(t: Txn) {
        val key = OwnAccounts.keyOf(t)
        OwnAccounts.remove(key)
        dao.includePayee(key, "Transfer between your own accounts")
        val back = dao.allOnce().filter { it.id == t.id || it.id in OwnAccounts.remembered && OwnAccounts.holds(key, it) }.map { it.id }
        back.forEach { dao.setExcluded(it, false) }
        OwnAccounts.forget(back)
    }

    suspend fun setNote(t: Txn, note: String) = dao.setNote(t.id, note)

    /** Merchant names the old parser produced from help text. Safe to replace on a rebuild. */
    private val junkNames = setOf(
        "unknown", "block", "rs", "inr", "dispute", "debited", "credited", "us if not done by you",
        "report", "call", "sms", "fraud", "help", "customer", "amount", "account",
        "ist", "rrn", "ach", "inf", "inft", "nfs", "nfscash", "wdl"
    )

    /**
     * Re-reads a payment from its original SMS with today's parser. Corrects only what the
     * parser decides (account digits, bank, card type, handle) and a merchant name that is
     * "Unknown" or help-text junk. Category, note, split, exclusion and any name the user
     * typed are left exactly as they are. Returns true when something changed.
     */
    suspend fun repair(t: Txn, p: ParsedTxn): Boolean {
        val merchant = if (t.merchant.trim().lowercase() in junkNames && p.merchant != "Unknown") p.merchant else t.merchant
        val account = p.account ?: t.account
        val bank = p.bank ?: t.bank
        val vpa = p.vpa ?: t.vpa
        val changed = merchant != t.merchant || account != t.account || bank != t.bank ||
            vpa != t.vpa || p.instrument != t.instrument || p.isPerson != t.isPerson
        if (changed) dao.repairParsed(t.id, account, bank, p.instrument, vpa, p.isPerson, merchant)
        var excluded = false
        if (p.selfTransfer && !t.excluded) {
            dao.setExcluded(t.id, true)
            if (t.note.isBlank()) dao.setNote(t.id, "Transfer between your own accounts")
            excluded = true
        }
        return changed || excluded
    }

    /**
     * Names one payment still saved as "Unknown" or as a bare UPI handle, from its own message read with today's parser.
     * Nothing else is touched and nothing is added, so this is safe to run without being asked.
     * A payment caught as it arrived has no inbox id: its reference finds it, or being the only
     * unnamed one of that amount at that time.
     */
    suspend fun nameUnknown(p: ParsedTxn, smsId: Long, at: Long): Boolean = ingestLock.withLock {
        if (p.merchant.trim().lowercase() in junkNames || p.merchant.contains('@')) return@withLock false
        val t = dao.bySmsId(smsId) ?: p.utr?.let { dao.byUtr(it, p.isDebit) }
            ?: dao.candidates(p.amountPaise, p.isDebit, at - WINDOW_MS, at + WINDOW_MS)
                .filter { it.smsId == null && (it.utr == null || p.utr == null) && unnamed(it) }
                .singleOrNull()
        if (t == null || !unnamed(t)) return@withLock false
        if (t.source == Source.MANUAL || t.source == Source.EMI) return@withLock false
        giveName(t, p.merchant, t.vpa ?: p.vpa, t.isPerson || p.isPerson)
        true
    }

    suspend fun hasUnnamed(): Boolean = dao.allOnce().any(::unnamed)

    /** Names the user gave are kept apart from the payment, so a bare handle here is always the parser's doing. */
    private fun unnamed(t: Txn) =
        t.merchant.trim().lowercase() in junkNames || t.merchant.contains('@') && t.merchant.equals(t.vpa, ignoreCase = true)

    /** Two captures are the same payment when the handle matches, or the shop does when neither has a handle. */
    private fun samePayee(t: Txn, p: ParsedTxn): Boolean {
        if (t.vpa != null && p.vpa != null) return t.vpa.equals(p.vpa, ignoreCase = true)
        if (t.vpa == null && p.vpa == null) {
            return !Payee.isStandIn(t.merchant) && !Payee.isStandIn(p.merchant) && t.merchant.equals(p.merchant, ignoreCase = true)
        }
        return false
    }

    private fun differentPayees(t: Txn, p: ParsedTxn) = Payee.differ(t.merchant, t.vpa, p.merchant, p.vpa)

    /** Deletes one payment outright — for a stray duplicate the user wants gone, not just hidden. */
    suspend fun delete(t: Txn) {
        dao.delete(t)
        if (t.source != Source.MANUAL && t.source != Source.EMI) DeletedTxns.add(t)
    }

    suspend fun bySmsId(id: Long): Txn? = dao.bySmsId(id)

    /**
     * Turns a one-off charge into an EMI over [months]. The big charge is left out of spending,
     * and one instalment row is written for each month (this month and the next months), so every
     * month's total carries its share instead of the whole thing landing now.
     */
    suspend fun startEmi(original: Txn, parts: List<EmiPart>, category: String) {
        val n = parts.size
        if (n < 2) return
        val id = java.lang.Long.toString(System.currentTimeMillis(), 36)
        val label = original.merchant.ifBlank { "EMI" }

        dao.setExcluded(original.id, true)
        dao.setNote(original.id, "On EMI \u2014 split into $n months")

        val cal = java.util.Calendar.getInstance()
        val start = java.util.Calendar.getInstance()
        parts.forEachIndexed { i, part ->
            cal.timeInMillis = original.timestamp
            // A bank's schedule gives its own dates; otherwise the months run on from the purchase.
            if (part.date != null) cal.set(part.date.year, part.date.monthValue - 1, part.date.dayOfMonth)
            else cal.add(java.util.Calendar.MONTH, i)
            cal.set(java.util.Calendar.HOUR_OF_DAY, 12)
            cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0)
            if (i == 0) start.timeInMillis = cal.timeInMillis
            val row = Txn(
                amountPaise = part.paise, isDebit = true, merchant = label,
                account = original.account, utr = "emi:$id:$i", timestamp = cal.timeInMillis,
                category = category, source = Source.EMI, note = "EMI ${i + 1} of $n",
                vpa = original.vpa, bank = original.bank, instrument = original.instrument
            )
            dao.insert(row)
            // Kept apart from the instalment, whose amount must stay the one the bank announces.
            if (part.extra > 0) dao.insert(
                row.copy(
                    amountPaise = part.extra, utr = "emi:$id:x$i",
                    note = if (i == 0) "Fee and GST, EMI 1 of $n" else "GST, EMI ${i + 1} of $n"
                )
            )
        }
        EmiPlan.add(
            Emi(
                id = id, label = label, monthlyPaise = parts[0].paise, months = n, category = category,
                startYear = start.get(java.util.Calendar.YEAR), startMonth = start.get(java.util.Calendar.MONTH),
                originalId = original.id, matchKey = (original.vpa ?: original.merchant).lowercase(),
                createdAt = System.currentTimeMillis(),
                parts = if (parts.any { it.interest > 0 || it.extra > 0 }) parts else emptyList()
            )
        )
    }

    /** Undoes an EMI: removes its instalments and counts the original charge again. */
    suspend fun cancelEmi(emi: Emi) {
        dao.deleteByUtrPrefix("emi:${emi.id}:%")
        dao.byId(emi.originalId)?.let {
            dao.setExcluded(emi.originalId, false)
            if (it.note.startsWith("On EMI")) dao.setNote(emi.originalId, "")
        }
        EmiPlan.remove(emi.id)
    }

    /** The bank's own monthly EMI auto-debit, so it isn't counted on top of the instalment we made. */
    private fun matchesRunningEmi(p: ParsedTxn, now: Long): Boolean {
        // The same figure alone is not enough: an ordinary shop bill can equal the instalment.
        if (!p.isDebit || !p.emiLike) return false
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val y = cal.get(java.util.Calendar.YEAR); val mo = cal.get(java.util.Calendar.MONTH)
        return EmiPlan.all.value.any { e ->
            val month = EmiMath.elapsed(e.startYear, e.startMonth, e.months, y, mo)
            // With interest, the last instalment can be a few paise away from the others.
            month in 1..e.months && (e.monthlyPaise == p.amountPaise || e.parts.getOrNull(month - 1)?.paise == p.amountPaise)
        }
    }

    /** The second of a double charge: left out of spending, with a note saying why. Undo with Count it again. */
    suspend fun markDuplicate(t: Txn) {
        dao.setExcluded(t.id, true)
        if (t.note.isBlank()) dao.setNote(t.id, "Duplicate entry")
    }

    /**
     * Gives a payee a name of the user's choosing. With a UPI handle or a real merchant name
     * behind it, the name covers every payment to them, past and future. An alert that named
     * no one ("Unknown") has nothing to tie it to other payments, so only this one is renamed:
     * otherwise every Unknown would take the same name. Returns true when it covers them all.
     */
    suspend fun renamePayee(t: Txn, name: String): Boolean {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return false
        val shared = t.vpa != null || !t.merchant.equals("Unknown", ignoreCase = true)
        if (shared) personDao.upsert(PersonLabel(t.vpa ?: t.merchant.lowercase(), clean))
        else dao.setMerchant(t.id, clean)
        // "Unknown" renamed to "DMart" should land in Groceries without being asked.
        if (t.category == "Other") {
            val guess = Categorizer.categorize(clean, ruleMap())
            if (guess != "Other") dao.setCategory(t.id, guess)
        }
        return shared
    }

    /** Names whoever this payment went to. The name then stands for every payment to them. */
    suspend fun namePerson(t: Txn, name: String) =
        personDao.upsert(PersonLabel(t.vpa ?: t.merchant.lowercase(), name.trim()))

    /** Keeps your share only; the full bill is remembered so the split can be undone. */
    suspend fun split(t: Txn, ways: Int) {
        if (ways < 2) return
        val original = t.originalPaise ?: t.amountPaise
        dao.setSplit(t.id, original / ways, original, ways)
        if (t.note.isBlank()) dao.setNote(t.id, "Split $ways ways")
    }

    suspend fun unsplit(t: Txn) {
        val original = t.originalPaise ?: return
        dao.setSplit(t.id, original, null, 0)
    }
    suspend fun setBudget(category: String, paise: Long) = budgetDao.upsert(Budget(category, paise))
    suspend fun clearBudget(category: String) = budgetDao.delete(category)

    suspend fun allPayments(): List<Txn> = dao.allOnce()

    suspend fun exportCsv(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("date,merchant,category,type,amount_inr,account,source,excluded,note\n")
        dao.allOnce().forEach {
            sb.append(
                listOf(
                    fmt.format(Date(it.timestamp)), q(it.merchant), q(it.category),
                    if (it.isDebit) "debit" else "credit", "%.2f".format(it.amountPaise / 100.0),
                    it.account ?: "", it.source.name, it.excluded.toString(), q(it.note)
                ).joinToString(",")
            ).append('\n')
        }
        return sb.toString()
    }
}
