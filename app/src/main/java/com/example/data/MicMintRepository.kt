package com.example.data

import android.content.Context
import com.example.data.local.CategoryBudgetEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.MerchantRuleEntity
import com.example.data.local.MicMintDao
import com.example.data.local.MicMintDatabase
import com.example.data.local.SharedExpenseEntity
import com.example.data.local.SharedWalletEntity
import com.example.data.local.UserProfileEntity
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseSource
import com.example.model.MerchantRule
import com.example.model.SharedExpense
import com.example.model.SharedWallet
import com.example.model.SplitType
import com.example.model.SupportedCurrency
import com.example.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

class MicMintRepository(
    private val dao: MicMintDao
) {
    constructor(context: Context) : this(
        MicMintDatabase.getInstance(context).micMintDao()
    )

    fun observeUserProfile(): Flow<UserProfile?> =
        dao.observeUserProfile().map { it?.toDomain() }

    fun observeExpenses(): Flow<List<Expense>> =
        dao.observeExpenses().map { list -> list.map { it.toDomain() } }

    fun observeBudgets(): Flow<List<CategoryBudget>> =
        dao.observeBudgets().map { list -> list.map { it.toDomain() } }

    fun observeMerchantRules(): Flow<List<MerchantRule>> =
        dao.observeMerchantRules().map { list -> list.map { it.toDomain() } }

    fun observeSharedWallets(): Flow<List<SharedWallet>> =
        dao.observeSharedWallets().map { list -> list.map { it.toDomain() } }

    fun observeSharedExpenses(walletId: String): Flow<List<SharedExpense>> =
        dao.observeSharedExpenses(walletId).map { list -> list.map { it.toDomain() } }

    suspend fun ensureUserProfile(): Result<Unit> = runSafe {
        if (dao.getUserProfileOnce() == null) {
            dao.upsertUserProfile(UserProfileEntity())
        }
    }

    suspend fun updateUserSettings(
        defaultCurrency: String,
        language: String,
        numberGrouping: String,
        whisperMode: Boolean,
        quoteNotificationsEnabled: Boolean,
        budgetAlertsEnabled: Boolean
    ): Result<Unit> = runSafe {
        val current = dao.getUserProfileOnce() ?: UserProfileEntity()
        dao.upsertUserProfile(
            current.copy(
                defaultCurrency = SupportedCurrency.fromCode(defaultCurrency).code,
                language = language,
                numberGrouping = numberGrouping,
                whisperMode = whisperMode,
                quoteNotificationsEnabled = quoteNotificationsEnabled,
                budgetAlertsEnabled = budgetAlertsEnabled
            )
        )
    }

    suspend fun updateStreakAndGoals(
        streakDays: Long,
        lastLoggedDay: String?,
        completedGoals: List<String>
    ): Result<Unit> = runSafe {
        val current = dao.getUserProfileOnce() ?: UserProfileEntity()
        dao.upsertUserProfile(
            current.copy(
                streakDays = streakDays.coerceIn(0L, 36500L),
                lastLoggedDay = lastLoggedDay?.take(16) ?: current.lastLoggedDay,
                completedGoalsCsv = completedGoals.distinct().take(20).joinToString(",")
            )
        )
    }

    suspend fun addExpense(expense: Expense): Result<String> = runSafe {
        val id = expense.id.ifBlank { UUID.randomUUID().toString() }
        dao.upsertExpense(
            ExpenseEntity(
                id = id,
                amountMinor = expense.amountMinor.coerceIn(0L, 100_000_000_000L),
                currency = SupportedCurrency.fromCode(expense.currency).code,
                fxRateToBase = expense.fxRateToBase.coerceIn(0.0001, 100000.0),
                amountBaseMinor = expense.amountBaseMinor.coerceIn(0L, 100_000_000_000L),
                merchant = expense.merchant.trim().take(80).ifBlank { "Expense" },
                category = expense.category.trim().take(40).ifBlank { "Other" },
                note = expense.note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
                source = ExpenseSource.fromCode(expense.source).code,
                rawText = expense.rawText?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                occurredAtMillis = expense.occurredAtMillis.coerceAtLeast(0L),
                needsReview = expense.needsReview,
                recurring = expense.recurring,
                splitSummary = expense.splitSummary?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
            )
        )
        id
    }

    suspend fun updateExpense(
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
    ): Result<Unit> = runSafe {
        require(expenseId.isNotBlank()) { "Expense ID required" }
        dao.updateExpenseFields(
            expenseId = expenseId,
            amountMinor = amountMinor.coerceIn(0L, 100_000_000_000L),
            currency = SupportedCurrency.fromCode(currency).code,
            fxRateToBase = fxRateToBase.coerceIn(0.0001, 100000.0),
            amountBaseMinor = amountBaseMinor.coerceIn(0L, 100_000_000_000L),
            merchant = merchant.trim().take(80).ifBlank { "Expense" },
            category = category.trim().take(40).ifBlank { "Other" },
            note = note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
            needsReview = needsReview,
            recurring = recurring,
            splitSummary = splitSummary?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
        )
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> = runSafe {
        require(expenseId.isNotBlank())
        dao.deleteExpenseById(expenseId)
    }

    suspend fun upsertBudget(
        existingBudgetId: String?,
        category: String,
        limitBaseMinor: Long,
        currency: String,
        rollover: Boolean
    ): Result<Unit> = runSafe {
        val safeCategoryKey = category.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]"), "_")
            .ifBlank { "other" }
        val docId = existingBudgetId?.takeIf { it.isNotBlank() } ?: "budget_$safeCategoryKey"
        dao.upsertBudget(
            CategoryBudgetEntity(
                id = docId,
                category = category.trim().take(40).ifBlank { "Other" },
                limitBaseMinor = limitBaseMinor.coerceIn(100L, 100_000_000_000L),
                currency = SupportedCurrency.fromCode(currency).code,
                rollover = rollover
            )
        )
    }

    suspend fun deleteBudget(budgetId: String): Result<Unit> = runSafe {
        dao.deleteBudgetById(budgetId)
    }

    suspend fun upsertMerchantRule(
        aliasNormalized: String,
        canonicalMerchant: String,
        category: String
    ): Result<Unit> = runSafe {
        val cleanAlias = aliasNormalized.trim().lowercase(Locale.ROOT).take(80).ifBlank { "merchant" }
        val docId = "rule_" + cleanAlias.replace(Regex("[^a-z0-9]"), "_").take(64).ifBlank { "custom" }
        dao.upsertMerchantRule(
            MerchantRuleEntity(
                id = docId,
                aliasNormalized = cleanAlias,
                canonicalMerchant = canonicalMerchant.trim().take(80).ifBlank { "Merchant" },
                category = category.trim().take(40).ifBlank { "Other" }
            )
        )
    }

    suspend fun deleteMerchantRule(ruleId: String): Result<Unit> = runSafe {
        dao.deleteMerchantRuleById(ruleId)
    }

    suspend fun createSharedWallet(
        name: String,
        currency: String,
        monthlyBudgetMinor: Long,
        memberLabels: List<String>
    ): Result<SharedWallet> = runSafe {
        val id = UUID.randomUUID().toString()
        val cleanMembers = memberLabels.map { it.trim().take(32) }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("Me", "Partner") }
        val entity = SharedWalletEntity(
            id = id,
            name = name.trim().take(60).ifBlank { "Household Ledger" },
            currency = SupportedCurrency.fromCode(currency).code,
            monthlyBudgetMinor = monthlyBudgetMinor.coerceIn(0L, 100_000_000_000L),
            memberLabelsCsv = cleanMembers.joinToString(",")
        )
        dao.upsertSharedWallet(entity)
        entity.toDomain()
    }

    suspend fun addSharedExpense(
        walletId: String,
        paidByLabel: String,
        amountMinor: Long,
        currency: String,
        merchant: String,
        category: String,
        note: String?,
        splitType: String
    ): Result<Unit> = runSafe {
        dao.upsertSharedExpense(
            SharedExpenseEntity(
                id = UUID.randomUUID().toString(),
                walletId = walletId,
                paidByLabel = paidByLabel.trim().take(60).ifBlank { "Me" },
                amountMinor = amountMinor.coerceIn(0L, 100_000_000_000L),
                currency = SupportedCurrency.fromCode(currency).code,
                merchant = merchant.trim().take(80).ifBlank { "Shared Expense" },
                category = category.trim().take(40).ifBlank { "Other" },
                note = note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
                splitType = SplitType.fromCode(splitType).code,
                settled = false,
                occurredAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleSharedExpenseSettled(expenseId: String, settled: Boolean): Result<Unit> = runSafe {
        dao.updateSharedExpenseSettled(expenseId, settled)
    }

    suspend fun deleteSharedExpense(expenseId: String): Result<Unit> = runSafe {
        dao.deleteSharedExpenseById(expenseId)
    }

    fun buildCsvExport(expenses: List<Expense>): String {
        val sb = StringBuilder()
        sb.appendLine("id,occurredAtMillis,merchant,category,amountMinor,currency,amountBaseMinor,source,recurring,needsReview,splitSummary,note")
        for (e in expenses) {
            val safeMerchant = e.merchant.replace("\"", "\"\"")
            val safeNote = (e.note ?: "").replace("\"", "\"\"")
            val safeSplit = (e.splitSummary ?: "").replace("\"", "\"\"")
            sb.appendLine(
                "${e.id},${e.occurredAtMillis},\"$safeMerchant\",\"${e.category}\",${e.amountMinor},${e.currency},${e.amountBaseMinor},${e.source},${e.recurring},${e.needsReview},\"$safeSplit\",\"$safeNote\""
            )
        }
        return sb.toString()
    }

    fun buildJsonExport(expenses: List<Expense>): String {
        val array = JSONArray()
        for (e in expenses) {
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("occurredAtMillis", e.occurredAtMillis)
                    put("merchant", e.merchant)
                    put("category", e.category)
                    put("amountMinor", e.amountMinor)
                    put("currency", e.currency)
                    put("amountBaseMinor", e.amountBaseMinor)
                    put("source", e.source)
                    put("recurring", e.recurring)
                    put("needsReview", e.needsReview)
                    if (!e.splitSummary.isNullOrBlank()) put("splitSummary", e.splitSummary)
                    if (!e.note.isNullOrBlank()) put("note", e.note)
                }
            )
        }
        return array.toString(2)
    }

    private inline fun <T> runSafe(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
