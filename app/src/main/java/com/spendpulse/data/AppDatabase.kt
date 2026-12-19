package com.spendpulse.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration

class Converters {
    @TypeConverter fun fromSource(s: Source): String = s.name
    @TypeConverter fun toSource(s: String): Source = Source.valueOf(s)
    @TypeConverter fun fromInstrument(i: Instrument): String = i.name
    @TypeConverter fun toInstrument(s: String): Instrument = Instrument.valueOf(s)
}

/**
 * Schema history. Versions 1-5 were never released, so they are still allowed to wipe.
 * **Version 6 onwards must migrate.** Bumping the version without adding a Migration below
 * now throws on the next launch instead of silently deleting every transaction the user has.
 * That is deliberate: a crash in development is cheap, a wiped year of spending is not.
 *
 * To add version 7: write MIGRATION_6_7, add it to MIGRATIONS, bump the version number.
 */
@Database(
    entities = [Txn::class, CategoryRule::class, Budget::class, PersonLabel::class],
    version = 6,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): TxnDao
    abstract fun ruleDao(): RuleDao
    abstract fun budgetDao(): BudgetDao
    abstract fun personDao(): PersonDao

    companion object {
        /**
         * Example of the shape a real migration takes; add new ones here and never remove one.
         *
         * private val MIGRATION_6_7 = object : Migration(6, 7) {
         *     override fun migrate(db: SupportSQLiteDatabase) {
         *         db.execSQL("ALTER TABLE transactions ADD COLUMN tag TEXT")
         *     }
         * }
         */
        private val MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile private var inst: AppDatabase? = null

        fun get(ctx: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "spendpulse.db")
                .addMigrations(*MIGRATIONS)
                // Only the unreleased schemas may be thrown away.
                .fallbackToDestructiveMigrationFrom(1, 2, 3, 4, 5)
                .build().also { inst = it }
        }
    }
}
