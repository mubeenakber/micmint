package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MicMintDao {

    @Query("SELECT * FROM user_profile WHERE id = 'local_user' LIMIT 1")
    fun observeUserProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 'local_user' LIMIT 1")
    suspend fun getUserProfileOnce(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserProfile(profile: UserProfileEntity)

    @Query("SELECT * FROM expenses ORDER BY occurredAtMillis DESC")
    fun observeExpenses(): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Query(
        """
        UPDATE expenses SET
            amountMinor = :amountMinor,
            currency = :currency,
            fxRateToBase = :fxRateToBase,
            amountBaseMinor = :amountBaseMinor,
            merchant = :merchant,
            category = :category,
            note = :note,
            needsReview = :needsReview,
            recurring = :recurring,
            splitSummary = :splitSummary
        WHERE id = :expenseId
        """
    )
    suspend fun updateExpenseFields(
        expenseId: String,
        amountMinor: Long,
        currency: String,
        fxRateToBase: Double,
        amountBaseMinor: Long,
        merchant: String,
        category: String,
        note: String?,
        needsReview: Boolean,
        recurring: Boolean,
        splitSummary: String?
    )

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpenseById(expenseId: String)

    @Query("SELECT * FROM category_budgets ORDER BY category ASC")
    fun observeBudgets(): Flow<List<CategoryBudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: CategoryBudgetEntity)

    @Query("DELETE FROM category_budgets WHERE id = :budgetId")
    suspend fun deleteBudgetById(budgetId: String)

    @Query("SELECT * FROM merchant_rules ORDER BY aliasNormalized ASC")
    fun observeMerchantRules(): Flow<List<MerchantRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMerchantRule(rule: MerchantRuleEntity)

    @Query("DELETE FROM merchant_rules WHERE id = :ruleId")
    suspend fun deleteMerchantRuleById(ruleId: String)

    @Query("SELECT * FROM shared_wallets ORDER BY name ASC")
    fun observeSharedWallets(): Flow<List<SharedWalletEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSharedWallet(wallet: SharedWalletEntity)

    @Query("SELECT * FROM shared_expenses WHERE walletId = :walletId ORDER BY occurredAtMillis DESC")
    fun observeSharedExpenses(walletId: String): Flow<List<SharedExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSharedExpense(expense: SharedExpenseEntity)

    @Query("UPDATE shared_expenses SET settled = :settled WHERE id = :expenseId")
    suspend fun updateSharedExpenseSettled(expenseId: String, settled: Boolean)

    @Query("DELETE FROM shared_expenses WHERE id = :expenseId")
    suspend fun deleteSharedExpenseById(expenseId: String)
}
