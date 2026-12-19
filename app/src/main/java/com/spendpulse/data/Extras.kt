package com.spendpulse.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** "Always categorize payments to <keyword> as <category>". keyword is lowercase. */
@Entity(tableName = "category_rules")
data class CategoryRule(@PrimaryKey val keyword: String, val category: String)

/** category = "Total" is the overall monthly budget. */
@Entity(tableName = "budgets")
data class Budget(@PrimaryKey val category: String, val limitPaise: Long)

@Dao
interface RuleDao {
    @Query("SELECT * FROM category_rules") suspend fun all(): List<CategoryRule>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(r: CategoryRule)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets") fun all(): Flow<List<Budget>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(b: Budget)
    @Query("DELETE FROM budgets WHERE category = :c") suspend fun delete(c: String)
}
