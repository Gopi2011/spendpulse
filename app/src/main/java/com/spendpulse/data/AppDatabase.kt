package com.spendpulse.data

import android.content.Context
import androidx.room.*

class Converters {
    @TypeConverter fun fromSource(s: Source): String = s.name
    @TypeConverter fun toSource(s: String): Source = Source.valueOf(s)
}

// v4 adds note, split and original amount (v3 added smsId + IMPORT, v2 rules + budgets). Destructive migration is fine for an unreleased starter;
// write real migrations before shipping.
@Database(entities = [Txn::class, CategoryRule::class, Budget::class], version = 4, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): TxnDao
    abstract fun ruleDao(): RuleDao
    abstract fun budgetDao(): BudgetDao

    companion object {
        @Volatile private var inst: AppDatabase? = null
        fun get(ctx: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "spendpulse.db")
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
