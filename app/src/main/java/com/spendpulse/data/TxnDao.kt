package com.spendpulse.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TxnDao {
    @Insert suspend fun insert(t: Txn): Long
    @Update suspend fun update(t: Txn)
    @Delete suspend fun delete(t: Txn)

    /** Removes an EMI's instalment rows, which all carry a utr of "emi:<id>:<n>". */
    @Query("DELETE FROM transactions WHERE utr LIKE :prefix")
    suspend fun deleteByUtrPrefix(prefix: String)

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): Txn?

    /** Both legs of a transfer, and a reversal, carry one reference, so the direction matters. */
    @Query("SELECT * FROM transactions WHERE utr = :utr AND isDebit = :debit LIMIT 1")
    suspend fun byUtr(utr: String, debit: Boolean): Txn?

    @Query("""SELECT * FROM transactions
              WHERE (amountPaise = :amt OR originalPaise = :amt) AND isDebit = :debit
              AND timestamp BETWEEN :from AND :to""")
    suspend fun candidates(amt: Long, debit: Boolean, from: Long, to: Long): List<Txn>

    @Query("SELECT COUNT(*) FROM transactions WHERE instrument = 'CREDIT_CARD' AND isDebit = 1 AND excluded = 0 AND timestamp >= :from")
    suspend fun cardSpends(from: Long): Int

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun all(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun allOnce(): List<Txn>

    @Query("SELECT * FROM transactions WHERE smsId = :id LIMIT 1")
    suspend fun bySmsId(id: Long): Txn?

    /** One inbox message is one payment: keeps the earliest row for each message id. */
    @Query("""DELETE FROM transactions WHERE smsId IS NOT NULL
              AND id NOT IN (SELECT MIN(id) FROM transactions WHERE smsId IS NOT NULL GROUP BY smsId)""")
    suspend fun deleteRepeatedInboxRows(): Int

    @Query("UPDATE transactions SET category = :to WHERE category = :from")
    suspend fun renameCategory(from: String, to: String)

    @Query("UPDATE transactions SET category = :c, subCategory = CASE WHEN category = :c THEN subCategory ELSE NULL END WHERE LOWER(merchant) = LOWER(:m)")
    suspend fun recategorize(m: String, c: String)

    /*
     * One column at a time. Writing a whole row from a copy the screen is holding meant two
     * edits in quick succession (a note, then a category) each put back the other's old
     * value: the note vanished and the payment asked to be noted again as if it were new.
     */
    /** What a fresh read of the original SMS decides. Never the user's own edits. */
    @Query("""UPDATE transactions SET account = :account, bank = :bank, instrument = :instrument,
              vpa = :vpa, isPerson = :isPerson, merchant = :merchant WHERE id = :id""")
    suspend fun repairParsed(
        id: Long, account: String?, bank: String?, instrument: Instrument,
        vpa: String?, isPerson: Boolean, merchant: String
    )

    /** Plain count for the health report; called from a background thread. */
    @Query("SELECT COUNT(*) FROM transactions")
    fun countBlocking(): Int

    @Query("UPDATE transactions SET merchant = :name WHERE id = :id")
    suspend fun setMerchant(id: Long, name: String)

    @Query("UPDATE transactions SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String)

    @Query("UPDATE transactions SET category = :category, subCategory = CASE WHEN category = :category THEN subCategory ELSE NULL END WHERE id = :id")
    suspend fun setCategory(id: Long, category: String)

    @Query("UPDATE transactions SET subCategory = :sub WHERE id = :id")
    suspend fun setSubCategory(id: Long, sub: String?)

    @Query("UPDATE transactions SET category = 'Other', subCategory = NULL WHERE category = :name")
    suspend fun dropCategory(name: String)

    @Query("UPDATE transactions SET excluded = :excluded WHERE id = :id")
    suspend fun setExcluded(id: Long, excluded: Boolean)

    @Query("UPDATE transactions SET amountPaise = :amount, originalPaise = :original, splitWays = :ways WHERE id = :id")
    suspend fun setSplit(id: Long, amount: Long, original: Long?, ways: Int)

    @Query("UPDATE transactions SET utr = :utr WHERE id = :id AND utr IS NULL")
    suspend fun fillUtr(id: Long, utr: String)

    /** Leaves out every payment to a payee the user has said is one of their own accounts. */
    @Query("""UPDATE transactions SET excluded = 1,
              note = CASE WHEN note = '' THEN :note ELSE note END
              WHERE (vpa IS NOT NULL AND LOWER(vpa) = LOWER(:key)) OR LOWER(merchant) = LOWER(:key)""")
    suspend fun excludePayee(key: String, note: String)

    /**
     * Undoes excludePayee for every payment to that payee. Only the ones it left out, recognised
     * by the note it wrote: a payment the user excluded by hand for another reason stays out.
     */
    @Query("""UPDATE transactions SET excluded = 0, note = ''
              WHERE note = :note
              AND ((vpa IS NOT NULL AND LOWER(vpa) = LOWER(:key)) OR LOWER(merchant) = LOWER(:key))""")
    suspend fun includePayee(key: String, note: String)

    /**
     * The category this payee was last given, by the user or by a rule, so a repeat payment
     * gets it automatically. "Other" is not an answer worth repeating.
     */
    @Query("""SELECT category FROM transactions
              WHERE category != 'Other'
              AND ((:vpa IS NOT NULL AND vpa = :vpa) OR LOWER(merchant) = LOWER(:merchant))
              ORDER BY timestamp DESC LIMIT 1""")
    suspend fun lastCategoryFor(merchant: String, vpa: String?): String?
}
