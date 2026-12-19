package com.spendpulse.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Source { SMS, NOTIFICATION, MANUAL, IMPORT }

/** Amounts are stored in paise to avoid floating point errors. */
@Entity(tableName = "transactions", indices = [Index("utr"), Index("timestamp"), Index("smsId")])
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val isDebit: Boolean,
    val merchant: String,
    val account: String? = null,   // last 4 digits
    val utr: String? = null,       // UPI/bank reference
    val timestamp: Long,
    val category: String,
    val source: Source,
    val excluded: Boolean = false, // own-account transfers etc.
    val smsId: Long? = null,       // id of the inbox SMS this came from (old-message import)
    val note: String = "",
    val splitWays: Int = 0,        // >1 when the bill was split; amountPaise is then your share
    val originalPaise: Long? = null
)
