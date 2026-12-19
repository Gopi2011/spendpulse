package com.spendpulse.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TxnDao {
    @Insert suspend fun insert(t: Txn): Long
    @Update suspend fun update(t: Txn)

    @Query("SELECT * FROM transactions WHERE utr = :utr LIMIT 1")
    suspend fun byUtr(utr: String): Txn?

    @Query("""SELECT * FROM transactions
              WHERE amountPaise = :amt AND isDebit = :debit
              AND timestamp BETWEEN :from AND :to""")
    suspend fun candidates(amt: Long, debit: Boolean, from: Long, to: Long): List<Txn>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun all(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun allOnce(): List<Txn>

    @Query("SELECT * FROM transactions WHERE smsId = :id LIMIT 1")
    suspend fun bySmsId(id: Long): Txn?

    @Query("UPDATE transactions SET category = :c WHERE LOWER(merchant) = LOWER(:m)")
    suspend fun recategorize(m: String, c: String)
}
