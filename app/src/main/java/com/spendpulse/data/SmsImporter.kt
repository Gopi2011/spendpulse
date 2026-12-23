package com.spendpulse.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.spendpulse.parser.EmiAlertParser
import com.spendpulse.parser.SubAlertParser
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
                if (EmiAlertParser.parse(body, sender)?.upcoming == true || SubAlertParser.parse(body, sender)?.upcoming == true) continue
                val parsed = TxnParser.parse(body, sender) ?: continue
                if (repo.ingest(parsed, Source.IMPORT, date, id)) added++
            }
        }
        added
    }

    data class Rebuild(val fixed: Int, val added: Int)

    /**
     * Reads the inbox again with today's parser. A message that already made a payment
     * corrects that payment (see TxnRepository.repair); one the old parser dropped, such as
     * SBI's bare amounts or Bank of Baroda's Dr./Cr., is added. Null without SMS permission.
     */
    suspend fun rebuild(ctx: Context, repo: TxnRepository, sinceMs: Long): Rebuild? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext null
        }
        var fixed = 0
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
                if (EmiAlertParser.parse(body, sender)?.upcoming == true || SubAlertParser.parse(body, sender)?.upcoming == true) continue
                val parsed = try { TxnParser.parse(body, sender) } catch (_: Throwable) { null } ?: continue
                val existing = repo.bySmsId(id)
                if (existing != null) { if (repo.repair(existing, parsed)) fixed++ }
                else if (repo.ingest(parsed, Source.IMPORT, date, id)) added++
            }
        }
        Rebuild(fixed, added)
    }
}
