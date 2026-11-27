package com.example

import com.example.model.MerchantRule
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.SupportedCurrency
import com.example.parser.LocalLexiconParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLexiconParserTest {

    @Test
    fun parsesRomanUrduNumberWordsAndLexicon() {
        val drafts = LocalLexiconParser.parse("do hazaar ka grocery", SupportedCurrency.PKR)
        assertEquals(1, drafts.size)
        assertEquals(200_000L, drafts[0].amountMinor)
        assertEquals("Groceries", drafts[0].category)
        assertEquals(SupportedCurrency.PKR, drafts[0].currency)
    }

    @Test
    fun skipsUnitQuantitiesAndPicksPrice() {
        val drafts = LocalLexiconParser.parse("do kilo aloo 400", SupportedCurrency.PKR)
        assertEquals(1, drafts.size)
        assertEquals(40_000L, drafts[0].amountMinor)
        assertEquals("Groceries", drafts[0].category)
    }

    @Test
    fun splitsMultiExpensePhrase() {
        val drafts = LocalLexiconParser.parse(
            "Burger 800, taxi 350, and 200 for water",
            SupportedCurrency.PKR
        )
        assertEquals(3, drafts.size)
        assertEquals(80_000L, drafts[0].amountMinor)
        assertEquals("Dining", drafts[0].category)
        assertEquals(35_000L, drafts[1].amountMinor)
        assertEquals("Transport", drafts[1].category)
        assertEquals(20_000L, drafts[2].amountMinor)
        assertEquals("Dining", drafts[2].category)
    }

    @Test
    fun prioritizesLearnedMerchantRules() {
        val rules = listOf(
            MerchantRule(
                id = "r1",
                userId = "u1",
                aliasNormalized = "chai stop",
                canonicalMerchant = "Chai Stop DHA",
                category = "Household Services"
            )
        )
        val drafts = LocalLexiconParser.parse("chai stop 250", SupportedCurrency.PKR, rules)
        assertEquals(1, drafts.size)
        assertEquals("Chai Stop DHA", drafts[0].merchant)
        assertEquals("Household Services", drafts[0].category)
    }

    @Test
    fun parsesBankSmsAlert() {
        val draft = LocalLexiconParser.parseBankSms(
            "PKR 1,450.00 debited from your HBL card at Foodpanda on 26-Nov",
            SupportedCurrency.PKR
        )
        assertNotNull(draft)
        assertEquals(145_000L, draft!!.amountMinor)
        assertEquals("Foodpanda", draft.merchant)
        assertEquals("Dining", draft.category)
    }

    @Test
    fun formatsSouthAsianLakhCroreGrouping() {
        val formatted = MoneyFormatter.formatMinor(
            amountMinor = 125_000_00L,
            currency = SupportedCurrency.PKR,
            grouping = NumberGrouping.SOUTH_ASIAN
        )
        assertTrue(formatted.contains("1,25,000"))
    }
}
