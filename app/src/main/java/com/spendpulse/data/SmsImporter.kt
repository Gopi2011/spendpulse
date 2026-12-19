package com.spendpulse.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.spendpulse.parser.TxnParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads old bank SMS from the inbox and adds them to the ledger. Safe to run repeatedly. */
object SmsImporter {
    /** Returns the number of new transactions added, or -1 if SMS permission is missing. */
    suspend fun run(ctx: Context, repo: TxnRepository, sinceMs: Long): Int = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext -1
        }
        var added = 0
        val cols = arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, cols, "${Telephony.Sms.DATE} >= ?",
            arrayOf(sinceMs.toString()), "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val sender = c.getString(1)
                val body = c.getString(2) ?: continue
                val date = c.getLong(3)
                if (!TxnParser.isBankSender(sender)) continue
                val parsed = TxnParser.parse(body, sender) ?: continue
                if (repo.ingest(parsed, Source.IMPORT, date, id)) added++
            }
        }
        added
    }
}
