package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.MerchantRule
import com.example.model.SharedExpense
import com.example.model.SharedWallet
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private const val TAG = "MicMintRepo"

class MicMintRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(context.applicationContext)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    fun observeExpenses(userId: String): Flow<List<Expense>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/expenses"
        emitAll(
            db.collection("users").document(uid).collection("expenses")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Expense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.occurredAtMillis }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeBudgets(userId: String): Flow<List<CategoryBudget>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/budgets"
        emitAll(
            db.collection("users").document(uid).collection("budgets")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CategoryBudget::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.category }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeMerchantRules(userId: String): Flow<List<MerchantRule>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/merchantRules"
        emitAll(
            db.collection("users").document(uid).collection("merchantRules")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MerchantRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.aliasNormalized }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSharedWallets(userId: String): Flow<List<SharedWallet>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "sharedWallets"
        emitAll(
            db.collection("sharedWallets")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSharedExpenses(walletId: String, userId: String): Flow<List<SharedExpense>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "sharedWallets/$walletId/expenses"
        emitAll(
            db.collection("sharedWallets").document(walletId).collection("expenses")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedExpense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.occurredAtMillis }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String?
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val profile = UserProfile(
                    userId = uid,
                    displayName = displayName.take(60).ifBlank { "MicMint User" },
                    email = email?.take(120)
                )
                docRef.set(profile.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        userId: String,
        defaultCurrency: String,
        language: String,
        numberGrouping: String,
        whisperMode: Boolean,
        quoteNotificationsEnabled: Boolean,
        budgetAlertsEnabled: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).update(
                mapOf(
                    "defaultCurrency" to defaultCurrency,
                    "language" to language,
                    "numberGrouping" to numberGrouping,
                    "whisperMode" to whisperMode,
                    "quoteNotificationsEnabled" to quoteNotificationsEnabled,
                    "budgetAlertsEnabled" to budgetAlertsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateStreakAndGoals(
        userId: String,
        streakDays: Long,
        lastLoggedDay: String?,
        completedGoals: List<String>
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updates = mutableMapOf<String, Any>(
                "streakDays" to streakDays.coerceIn(0L, 36500L),
                "completedGoals" to completedGoals.distinct().take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!lastLoggedDay.isNullOrBlank()) {
                updates["lastLoggedDay"] = lastLoggedDay.take(16)
            }
            db.collection("users").document(uid).update(updates)
                .addOnFailureListener { e -> handleFirestoreError(e, OperationType.UPDATE, docPath) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addExpense(userId: String, expense: Expense): Result<String> {
        var docPath = "users/$userId/expenses"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("expenses").document()
            docPath = docRef.path
            docRef.set(expense.toCreateMap(uid))
                .addOnFailureListener { e -> handleFirestoreError(e, OperationType.CREATE, docPath) }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateExpense(
        userId: String,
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
    ): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(expenseId.isNotBlank()) { "Expense ID required" }
            val updates = mutableMapOf<String, Any>(
                "amountMinor" to amountMinor.coerceIn(0L, 100_000_000_000L),
                "currency" to currency,
                "fxRateToBase" to fxRateToBase.coerceIn(0.0001, 100000.0),
                "amountBaseMinor" to amountBaseMinor.coerceIn(0L, 100_000_000_000L),
                "merchant" to merchant.trim().take(80).ifBlank { "Expense" },
                "category" to category.trim().take(40).ifBlank { "Other" },
                "needsReview" to needsReview,
                "recurring" to recurring,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!note.isNullOrBlank()) updates["note"] = note.trim().take(240)
            if (!splitSummary.isNullOrBlank()) updates["splitSummary"] = splitSummary.trim().take(160)
            db.collection("users").document(uid).collection("expenses").document(expenseId)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(expenseId.isNotBlank())
            db.collection("users").document(uid).collection("expenses").document(expenseId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertBudget(
        userId: String,
        existingBudgetId: String?,
        category: String,
        limitBaseMinor: Long,
        currency: String,
        rollover: Boolean
    ): Result<Unit> {
        val safeCategoryKey = category.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_").ifBlank { "other" }
        val docId = existingBudgetId?.takeIf { it.isNotBlank() } ?: "budget_$safeCategoryKey"
        val docPath = "users/$userId/budgets/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("budgets").document(docId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "category" to category.trim().take(40).ifBlank { "Other" },
                        "limitBaseMinor" to limitBaseMinor.coerceIn(100L, 100_000_000_000L),
                        "currency" to currency,
                        "rollover" to rollover,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val budget = CategoryBudget(
                    userId = uid,
                    category = category,
                    limitBaseMinor = limitBaseMinor,
                    currency = currency,
                    rollover = rollover
                )
                docRef.set(budget.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(userId: String, budgetId: String): Result<Unit> {
        val docPath = "users/$userId/budgets/$budgetId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("budgets").document(budgetId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertMerchantRule(
        userId: String,
        aliasNormalized: String,
        canonicalMerchant: String,
        category: String
    ): Result<Unit> {
        val cleanAlias = aliasNormalized.trim().lowercase(Locale.ROOT).take(80).ifBlank { "merchant" }
        val docId = "rule_" + cleanAlias.replace(Regex("[^a-z0-9]"), "_").take(64).ifBlank { "custom" }
        val docPath = "users/$userId/merchantRules/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("merchantRules").document(docId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "aliasNormalized" to cleanAlias,
                        "canonicalMerchant" to canonicalMerchant.trim().take(80).ifBlank { "Merchant" },
                        "category" to category.trim().take(40).ifBlank { "Other" },
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val rule = MerchantRule(
                    userId = uid,
                    aliasNormalized = cleanAlias,
                    canonicalMerchant = canonicalMerchant,
                    category = category
                )
                docRef.set(rule.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMerchantRule(userId: String, ruleId: String): Result<Unit> {
        val docPath = "users/$userId/merchantRules/$ruleId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("merchantRules").document(ruleId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createSharedWallet(
        userId: String,
        ownerLabel: String,
        name: String,
        currency: String,
        monthlyBudgetMinor: Long
    ): Result<SharedWallet> {
        var docPath = "sharedWallets"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val walletRef = db.collection("sharedWallets").document()
            docPath = walletRef.path
            val inviteCode = generateInviteCode()
            val wallet = SharedWallet(
                id = walletRef.id,
                ownerId = uid,
                name = name.trim().take(60).ifBlank { "Household Wallet" },
                inviteCode = inviteCode,
                currency = currency,
                monthlyBudgetMinor = monthlyBudgetMinor,
                memberUids = listOf(uid),
                memberLabels = listOf(ownerLabel.trim().take(40).ifBlank { "Owner" })
            )
            walletRef.set(wallet.toCreateMap(uid, ownerLabel)).await()
            db.collection("walletInvites").document(inviteCode).set(
                mapOf(
                    "walletId" to walletRef.id,
                    "walletName" to wallet.name,
                    "ownerId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(wallet)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinSharedWalletByCode(
        userId: String,
        memberLabel: String,
        rawInviteCode: String
    ): Result<SharedWallet> {
        val code = rawInviteCode.trim().uppercase(Locale.ROOT)
        var docPath = "walletInvites/$code"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(code.length in 6..16) { "Enter a valid invite code (6-16 chars)." }
            val inviteSnap = db.collection("walletInvites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("Invite code '$code' not found."))
            }
            val walletId = inviteSnap.getString("walletId")
                ?: return Result.failure(IllegalStateException("Invalid invite metadata."))
            docPath = "sharedWallets/$walletId"
            val walletRef = db.collection("sharedWallets").document(walletId)
            val walletSnap = walletRef.get().await()
            // Note: Non-member cannot read wallet before joining, so check if already member via invite or attempt join
            val existingWallet = if (walletSnap.exists()) {
                walletSnap.toObject(SharedWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null

            if (existingWallet != null && uid in existingWallet.memberUids) {
                return Result.success(existingWallet)
            }

            val cleanLabel = memberLabel.trim().take(40).ifBlank { "Partner" }
            walletRef.update(
                mapOf(
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "memberLabels" to FieldValue.arrayUnion(cleanLabel),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val joined = walletRef.get().await()
                .toObject(SharedWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: SharedWallet(id = walletId, name = inviteSnap.getString("walletName") ?: "Shared Wallet")
            Result.success(joined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addSharedExpense(
        wallet: SharedWallet,
        paidByUid: String,
        paidByLabel: String,
        amountMinor: Long,
        currency: String,
        merchant: String,
        category: String,
        note: String?,
        splitType: String
    ): Result<Unit> {
        var docPath = "sharedWallets/${wallet.id}/expenses"
        return try {
            val uid = requireUserId()
            check(uid == paidByUid)
            val docRef = db.collection("sharedWallets").document(wallet.id)
                .collection("expenses").document()
            docPath = docRef.path
            val shared = SharedExpense(
                walletId = wallet.id,
                memberUids = wallet.memberUids.ifEmpty { listOf(uid) },
                paidByUid = uid,
                paidByLabel = paidByLabel,
                amountMinor = amountMinor,
                currency = currency,
                merchant = merchant,
                category = category,
                note = note,
                splitType = splitType,
                settled = false,
                occurredAtMillis = System.currentTimeMillis()
            )
            docRef.set(shared.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleSharedExpenseSettled(
        walletId: String,
        expenseId: String,
        settled: Boolean
    ): Result<Unit> {
        val docPath = "sharedWallets/$walletId/expenses/$expenseId"
        return try {
            requireUserId()
            db.collection("sharedWallets").document(walletId)
                .collection("expenses").document(expenseId)
                .update(
                    mapOf(
                        "settled" to settled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSharedExpense(walletId: String, expenseId: String): Result<Unit> {
        val docPath = "sharedWallets/$walletId/expenses/$expenseId"
        return try {
            requireUserId()
            db.collection("sharedWallets").document(walletId)
                .collection("expenses").document(expenseId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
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

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString {
            repeat(6) {
                append(chars.random())
            }
        }
    }

    private fun unwrapAndLog(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    companion object {
        private fun createConfiguredFirestore(appContext: Context): FirebaseFirestore {
            val dbId = appContext.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(dbId)
            try {
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                }
            } catch (e: Exception) {
                Log.d(TAG, "Firestore persistent cache already initialized: ${e.message}")
            }
            return instance
        }
    }
}
