package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

enum class SupportedCurrency(
    val code: String,
    val symbol: String,
    val displayName: String,
    val approxPerUsd: Double,
    val showDecimals: Boolean = true
) {
    PKR("PKR", "Rs", "Pakistani Rupee", 278.5, false),
    USD("USD", "$", "US Dollar", 1.0, true),
    INR("INR", "₹", "Indian Rupee", 84.5, false),
    AED("AED", "AED", "UAE Dirham", 3.67, true),
    GBP("GBP", "£", "British Pound", 0.79, true),
    EUR("EUR", "€", "Euro", 0.92, true),
    SAR("SAR", "SAR", "Saudi Riyal", 3.75, true);

    companion object {
        fun fromCode(raw: String?): SupportedCurrency =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: PKR

        fun fxRate(from: SupportedCurrency, to: SupportedCurrency): Double {
            if (from == to) return 1.0
            return to.approxPerUsd / from.approxPerUsd
        }

        fun convertMinor(amountMinor: Long, from: SupportedCurrency, to: SupportedCurrency): Long {
            if (from == to) return amountMinor
            return (amountMinor.toDouble() * fxRate(from, to)).roundToLong()
        }
    }
}

enum class AppLanguage(val code: String, val label: String, val speechLocale: String) {
    EN("EN", "English", "en-US"),
    UR("UR", "Urdu / Roman Urdu", "ur-PK"),
    PA("PA", "Punjabi (پنجابی / ਗੁਰਮੁਖੀ)", "pa-IN");

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: EN
    }
}

enum class NumberGrouping(val code: String, val label: String) {
    STANDARD("STANDARD", "Standard (100,000)"),
    SOUTH_ASIAN("SOUTH_ASIAN", "Lakh / Crore (1,00,000)");

    companion object {
        fun fromCode(raw: String?): NumberGrouping =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: SOUTH_ASIAN
    }
}

enum class ExpenseSource(val code: String) {
    VOICE("VOICE"),
    TEXT("TEXT"),
    RECEIPT("RECEIPT"),
    SMS("SMS");

    companion object {
        fun fromCode(raw: String?): ExpenseSource =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

enum class SplitType(val code: String, val label: String) {
    EQUAL("EQUAL", "Split 50/50"),
    PAYER_TREATS("PAYER_TREATS", "Paid for Group"),
    REIMBURSE("REIMBURSE", "Owed Back 100%");

    companion object {
        fun fromCode(raw: String?): SplitType =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: EQUAL
    }
}

object MicMintCategories {
    val defaultCategories = listOf(
        "Groceries",
        "Dining",
        "Transport",
        "Bills & Top-ups",
        "Household Services",
        "Shopping",
        "Health",
        "Giving & Savings",
        "Travel",
        "Other"
    )
}

object MoneyFormatter {
    fun formatMinor(
        amountMinor: Long,
        currency: SupportedCurrency,
        grouping: NumberGrouping = NumberGrouping.STANDARD
    ): String {
        val major = amountMinor / 100.0
        val whole = amountMinor / 100L
        val cents = kotlin.math.abs(amountMinor % 100L)
        val formattedWhole = if (grouping == NumberGrouping.SOUTH_ASIAN) {
            formatSouthAsian(whole)
        } else {
            NumberFormat.getNumberInstance(Locale.US).format(whole)
        }
        return if (!currency.showDecimals && cents == 0L) {
            "${currency.symbol} $formattedWhole"
        } else {
            val dec = DecimalFormat("00").format(cents)
            "${currency.symbol} $formattedWhole.$dec"
        }
    }

    private fun formatSouthAsian(value: Long): String {
        val sign = if (value < 0) "-" else ""
        val str = kotlin.math.abs(value).toString()
        if (str.length <= 3) return "$sign$str"
        val lastThree = str.takeLast(3)
        val rest = str.dropLast(3)
        val groupedRest = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$sign$groupedRest,$lastThree"
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "MicMint User",
    val email: String? = null,
    val defaultCurrency: String = "PKR",
    val language: String = "EN",
    val numberGrouping: String = "SOUTH_ASIAN",
    val whisperMode: Boolean = false,
    val quoteNotificationsEnabled: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    val streakDays: Long = 0L,
    val lastLoggedDay: String? = null,
    val completedGoals: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "displayName" to displayName.take(60).ifBlank { "MicMint User" },
            "email" to email?.take(120),
            "defaultCurrency" to SupportedCurrency.fromCode(defaultCurrency).code,
            "language" to AppLanguage.fromCode(language).code,
            "numberGrouping" to NumberGrouping.fromCode(numberGrouping).code,
            "whisperMode" to whisperMode,
            "quoteNotificationsEnabled" to quoteNotificationsEnabled,
            "budgetAlertsEnabled" to budgetAlertsEnabled,
            "streakDays" to streakDays.coerceIn(0L, 36500L),
            "lastLoggedDay" to lastLoggedDay?.take(16),
            "completedGoals" to completedGoals.take(20),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val amountMinor: Long = 0L,
    val currency: String = "PKR",
    val fxRateToBase: Double = 1.0,
    val amountBaseMinor: Long = 0L,
    val merchant: String = "",
    val category: String = "Other",
    val note: String? = null,
    val source: String = "TEXT",
    val rawText: String? = null,
    val occurredAtMillis: Long = 0L,
    val needsReview: Boolean = false,
    val recurring: Boolean = false,
    val splitSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "amountMinor" to amountMinor.coerceIn(0L, 100_000_000_000L),
            "currency" to SupportedCurrency.fromCode(currency).code,
            "fxRateToBase" to fxRateToBase.coerceIn(0.0001, 100000.0),
            "amountBaseMinor" to amountBaseMinor.coerceIn(0L, 100_000_000_000L),
            "merchant" to merchant.trim().take(80).ifBlank { "Expense" },
            "category" to category.trim().take(40).ifBlank { "Other" },
            "note" to note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
            "source" to ExpenseSource.fromCode(source).code,
            "rawText" to rawText?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            "occurredAtMillis" to occurredAtMillis.coerceAtLeast(0L),
            "needsReview" to needsReview,
            "recurring" to recurring,
            "splitSummary" to splitSummary?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class CategoryBudget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "",
    val limitBaseMinor: Long = 0L,
    val currency: String = "PKR",
    val rollover: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "category" to category.trim().take(40).ifBlank { "Other" },
        "limitBaseMinor" to limitBaseMinor.coerceIn(100L, 100_000_000_000L),
        "currency" to SupportedCurrency.fromCode(currency).code,
        "rollover" to rollover,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class MerchantRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val aliasNormalized: String = "",
    val canonicalMerchant: String = "",
    val category: String = "Other",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "aliasNormalized" to aliasNormalized.trim().lowercase(Locale.ROOT).take(80).ifBlank { "merchant" },
        "canonicalMerchant" to canonicalMerchant.trim().take(80).ifBlank { "Merchant" },
        "category" to category.trim().take(40).ifBlank { "Other" },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SharedWallet(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val inviteCode: String = "",
    val currency: String = "PKR",
    val monthlyBudgetMinor: Long = 0L,
    val memberUids: List<String> = emptyList(),
    val memberLabels: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String, ownerLabel: String): Map<String, Any> = mapOf(
        "ownerId" to ownerUid,
        "name" to name.trim().take(60).ifBlank { "Household Wallet" },
        "inviteCode" to inviteCode.trim().take(16),
        "currency" to SupportedCurrency.fromCode(currency).code,
        "monthlyBudgetMinor" to monthlyBudgetMinor.coerceIn(0L, 100_000_000_000L),
        "memberUids" to listOf(ownerUid),
        "memberLabels" to listOf(ownerLabel.trim().take(40).ifBlank { "Member" }),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SharedExpense(
    @DocumentId val id: String = "",
    val walletId: String = "",
    val memberUids: List<String> = emptyList(),
    val paidByUid: String = "",
    val paidByLabel: String = "",
    val amountMinor: Long = 0L,
    val currency: String = "PKR",
    val merchant: String = "",
    val category: String = "Other",
    val note: String? = null,
    val splitType: String = "EQUAL",
    val settled: Boolean = false,
    val occurredAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(payerUid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "walletId" to walletId,
            "memberUids" to memberUids.take(10),
            "paidByUid" to payerUid,
            "paidByLabel" to paidByLabel.trim().take(60).ifBlank { "Member" },
            "amountMinor" to amountMinor.coerceIn(0L, 100_000_000_000L),
            "currency" to SupportedCurrency.fromCode(currency).code,
            "merchant" to merchant.trim().take(80).ifBlank { "Shared Expense" },
            "category" to category.trim().take(40).ifBlank { "Other" },
            "note" to note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
            "splitType" to SplitType.fromCode(splitType).code,
            "settled" to settled,
            "occurredAtMillis" to occurredAtMillis.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

data class ParsedExpenseDraft(
    val amountMinor: Long,
    val currency: SupportedCurrency,
    val merchant: String,
    val category: String,
    val note: String? = null,
    val splitSummary: String? = null,
    val confidence: Double = 0.85,
    val needsReview: Boolean = false,
    val parsedByAi: Boolean = false
)

data class BudgetStatus(
    val budget: CategoryBudget,
    val spentBaseMinor: Long,
    val remainingBaseMinor: Long,
    val percentUsed: Float
)

data class MilestoneBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean
)

data class GoalStep(
    val id: String,
    val title: String,
    val subtitle: String,
    val completed: Boolean
)
