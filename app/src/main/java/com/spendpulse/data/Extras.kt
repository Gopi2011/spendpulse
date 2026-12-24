package com.spendpulse.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** "Always categorize payments to <keyword> as <category>". keyword is lowercase. */
@Entity(tableName = "category_rules")
data class CategoryRule(@PrimaryKey val keyword: String, val category: String)

/** category = "Total" is the overall monthly budget. */
@Entity(tableName = "budgets")
data class Budget(@PrimaryKey val category: String, val limitPaise: Long)

/** A sub-category's budget is kept in the same table as "Category›Sub", so the schema stays. */
const val SUB_BUDGET = '\u203a'
fun subBudgetKey(category: String, sub: String) = "$category$SUB_BUDGET$sub"

/** A name the user typed for someone they pay, so "9876543210@ybl" can read "Amma". */
@Entity(tableName = "person_labels")
data class PersonLabel(@PrimaryKey val key: String, val name: String)

@Dao
interface PersonDao {
    @Query("SELECT * FROM person_labels") fun all(): Flow<List<PersonLabel>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(l: PersonLabel)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM category_rules") suspend fun all(): List<CategoryRule>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(r: CategoryRule)
    @Query("UPDATE category_rules SET category = :to WHERE category = :from")
    suspend fun renameCategory(from: String, to: String)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets") fun all(): Flow<List<Budget>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(b: Budget)
    @Query("DELETE FROM budgets WHERE category = :c") suspend fun delete(c: String)
    /** A category's own budget and those of its sub-categories. */
    @Query("DELETE FROM budgets WHERE category = :c OR substr(category, 1, length(:c) + 1) = :c || '\u203a'")
    suspend fun deleteWithSubs(c: String)
}
