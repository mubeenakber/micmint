package com.example.parser

import com.example.model.MerchantRule
import com.example.model.ParsedExpenseDraft
import com.example.model.SupportedCurrency

sealed interface FastEntryPlan {
    data class InstantSave(
        val drafts: List<ParsedExpenseDraft>,
        val shouldRefineWithAi: Boolean
    ) : FastEntryPlan

    data class RequiresAiFallback(
        val canCallAi: Boolean
    ) : FastEntryPlan
}

object FastEntryResolver {
    fun resolve(
        rawText: String,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule>,
        isOnline: Boolean,
        preferAi: Boolean
    ): FastEntryPlan {
        val localDrafts = LocalLexiconParser.parse(rawText, defaultCurrency, learnedRules)
            .filter { it.amountMinor > 0L }

        return if (localDrafts.isNotEmpty()) {
            val needsRefinement = isOnline && preferAi &&
                (LocalLexiconParser.isComplexPhrase(rawText) || localDrafts.any { it.needsReview })
            FastEntryPlan.InstantSave(
                drafts = localDrafts,
                shouldRefineWithAi = needsRefinement
            )
        } else {
            FastEntryPlan.RequiresAiFallback(canCallAi = isOnline && preferAi)
        }
    }
}
