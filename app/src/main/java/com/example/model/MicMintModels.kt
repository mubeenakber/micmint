package com.example.model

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

data class UserProfile(
    val id: String = "local_user",
    val displayName: String = "MicMint Personal",
    val defaultCurrency: String = "PKR",
    val language: String = "EN",
    val numberGrouping: String = "SOUTH_ASIAN",
    val whisperMode: Boolean = false,
    val quoteNotificationsEnabled: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    val streakDays: Long = 0L,
    val lastLoggedDay: String? = null,
    val completedGoals: List<String> = emptyList()
)

data class Expense(
    val id: String = "",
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
    val splitSummary: String? = null
)

data class CategoryBudget(
    val id: String = "",
    val category: String = "",
    val limitBaseMinor: Long = 0L,
    val currency: String = "PKR",
    val rollover: Boolean = false
)

data class MerchantRule(
    val id: String = "",
    val aliasNormalized: String = "",
    val canonicalMerchant: String = "",
    val category: String = "Other"
)

data class SharedWallet(
    val id: String = "",
    val name: String = "",
    val currency: String = "PKR",
    val monthlyBudgetMinor: Long = 0L,
    val memberLabels: List<String> = emptyList()
)

data class SharedExpense(
    val id: String = "",
    val walletId: String = "",
    val paidByLabel: String = "",
    val amountMinor: Long = 0L,
    val currency: String = "PKR",
    val merchant: String = "",
    val category: String = "Other",
    val note: String? = null,
    val splitType: String = "EQUAL",
    val settled: Boolean = false,
    val occurredAtMillis: Long = 0L
)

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
