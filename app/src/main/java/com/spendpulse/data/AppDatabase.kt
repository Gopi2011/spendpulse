package com.spendpulse.data

import android.content.Context
import androidx.room.*

class Converters {
    @TypeConverter fun fromSource(s: Source): String = s.name
    @TypeConverter fun toSource(s: String): Source = Source.valueOf(s)
    @TypeConverter fun fromInstrument(i: Instrument): String = i.name
    @TypeConverter fun toInstrument(s: String): Instrument = Instrument.valueOf(s)
}

// v6 adds bank and instrument (v5 payee vpa, person flag, person labels (v4 note/split/original, v3 smsId + IMPORT, v2 rules + budgets). Destructive migration is fine for an unreleased starter;
// write real migrations before shipping.
@Database(entities = [Txn::class, CategoryRule::class, Budget::class, PersonLabel::class], version = 6, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): TxnDao
    abstract fun ruleDao(): RuleDao
    abstract fun budgetDao(): BudgetDao
    abstract fun personDao(): PersonDao

    companion object {
        @Volatile private var inst: AppDatabase? = null
        fun get(ctx: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "spendpulse.db")
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
