package com.spendpulse.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves everything to a password-protected file the user chooses, and reads it back. */
object Backup {
    /** The settings files that are part of the user's data. The PIN is not one of them. */
    private val files = listOf(
        "categories", "own_accounts", "emi_plans", "money_plan", "not_duplicates", "dues",
        "deleted_txns", "review_inbox"
    )

    suspend fun save(ctx: Context, uri: Uri, password: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val dao = AppDatabase.get(ctx).backupDao()
            val snapshot = Snapshot(
                dao.txns(), dao.rules(), dao.budgets(), dao.people(),
                files.associateWith { name ->
                    val values = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all
                    values.mapNotNull { (k, v) -> v?.let { k to (it as Any) } }.toMap()
                }
            )
            val bytes = BackupCodec.seal(BackupJson.encode(snapshot).toByteArray(), password)
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes); true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /** Opens the file without changing anything. Null: wrong password or not a backup. */
    suspend fun read(ctx: Context, uri: Uri, password: String): Snapshot? = withContext(Dispatchers.IO) {
        try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            BackupCodec.open(bytes, password)?.let { BackupJson.decode(String(it)) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Replaces what is on the phone with the backup. The app must be restarted afterwards,
     * because the settings are already held in memory.
     */
    suspend fun restore(ctx: Context, s: Snapshot): Boolean = withContext(Dispatchers.IO) {
        try {
            val db = AppDatabase.get(ctx)
            val dao = db.backupDao()
            db.withTransaction {
                dao.clearTxns(); dao.clearRules(); dao.clearBudgets(); dao.clearPeople()
                dao.addTxns(s.txns); dao.addRules(s.rules); dao.addBudgets(s.budgets); dao.addPeople(s.people)
            }
            files.forEach { name ->
                val edit = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
                s.prefs[name].orEmpty().forEach { (key, v) ->
                    when (v) {
                        is Boolean -> edit.putBoolean(key, v)
                        is Int -> edit.putInt(key, v)
                        is Long -> edit.putLong(key, v)
                        is Float -> edit.putFloat(key, v)
                        is Set<*> -> edit.putStringSet(key, v.map { it.toString() }.toSet())
                        else -> edit.putString(key, v.toString())
                    }
                }
                edit.commit()
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
