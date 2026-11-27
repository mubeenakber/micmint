package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.MerchantRule
import com.example.model.SharedExpense
import com.example.model.SharedWallet
import com.example.model.UserProfile

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: String = "local_user",
    val displayName: String = "MicMint Personal",
    val defaultCurrency: String = "PKR",
    val language: String = "EN",
    val numberGrouping: String = "SOUTH_ASIAN",
    val whisperMode: Boolean = false,
    val quoteNotificationsEnabled: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    val streakDays: Long = 0L,
    val lastLoggedDay: String? = null,
    val completedGoalsCsv: String = ""
) {
    fun toDomain(): UserProfile = UserProfile(
        id = id,
        displayName = displayName,
        defaultCurrency = defaultCurrency,
        language = language,
        numberGrouping = numberGrouping,
        whisperMode = whisperMode,
        quoteNotificationsEnabled = quoteNotificationsEnabled,
        budgetAlertsEnabled = budgetAlertsEnabled,
        streakDays = streakDays,
        lastLoggedDay = lastLoggedDay,
        completedGoals = completedGoalsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    )
}

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val amountMinor: Long,
    val currency: String,
    val fxRateToBase: Double,
    val amountBaseMinor: Long,
    val merchant: String,
    val category: String,
    val note: String?,
    val source: String,
    val rawText: String?,
    val occurredAtMillis: Long,
    val needsReview: Boolean,
    val recurring: Boolean,
    val splitSummary: String?
) {
    fun toDomain(): Expense = Expense(
        id = id,
        amountMinor = amountMinor,
        currency = currency,
        fxRateToBase = fxRateToBase,
        amountBaseMinor = amountBaseMinor,
        merchant = merchant,
        category = category,
        note = note,
        source = source,
        rawText = rawText,
        occurredAtMillis = occurredAtMillis,
        needsReview = needsReview,
        recurring = recurring,
        splitSummary = splitSummary
    )
}

@Entity(tableName = "category_budgets")
data class CategoryBudgetEntity(
    @PrimaryKey val id: String,
    val category: String,
    val limitBaseMinor: Long,
    val currency: String,
    val rollover: Boolean
) {
    fun toDomain(): CategoryBudget = CategoryBudget(
        id = id,
        category = category,
        limitBaseMinor = limitBaseMinor,
        currency = currency,
        rollover = rollover
    )
}

@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    @PrimaryKey val id: String,
    val aliasNormalized: String,
    val canonicalMerchant: String,
    val category: String
) {
    fun toDomain(): MerchantRule = MerchantRule(
        id = id,
        aliasNormalized = aliasNormalized,
        canonicalMerchant = canonicalMerchant,
        category = category
    )
}

@Entity(tableName = "shared_wallets")
data class SharedWalletEntity(
    @PrimaryKey val id: String,
    val name: String,
    val currency: String,
    val monthlyBudgetMinor: Long,
    val memberLabelsCsv: String
) {
    fun toDomain(): SharedWallet = SharedWallet(
        id = id,
        name = name,
        currency = currency,
        monthlyBudgetMinor = monthlyBudgetMinor,
        memberLabels = memberLabelsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("Me") }
    )
}

@Entity(tableName = "shared_expenses")
data class SharedExpenseEntity(
    @PrimaryKey val id: String,
    val walletId: String,
    val paidByLabel: String,
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val category: String,
    val note: String?,
    val splitType: String,
    val settled: Boolean,
    val occurredAtMillis: Long
) {
    fun toDomain(): SharedExpense = SharedExpense(
        id = id,
        walletId = walletId,
        paidByLabel = paidByLabel,
        amountMinor = amountMinor,
        currency = currency,
        merchant = merchant,
        category = category,
        note = note,
        splitType = splitType,
        settled = settled,
        occurredAtMillis = occurredAtMillis
    )
}
