package com.spendpulse.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Source { SMS, NOTIFICATION, MANUAL, IMPORT, EMI }

/** What the money moved through. Taken from the wording of the alert. */
enum class Instrument(val label: String) {
    ACCOUNT("Bank account"), DEBIT_CARD("Debit card"), CREDIT_CARD("Credit card")
}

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
    val originalPaise: Long? = null,
    val vpa: String? = null,       // UPI handle or phone the money went to
    val isPerson: Boolean = false, // a person rather than a shop
    val bank: String? = null,      // "HDFC Bank", from the sender ID
    val instrument: Instrument = Instrument.ACCOUNT,
    val subCategory: String? = null
)
