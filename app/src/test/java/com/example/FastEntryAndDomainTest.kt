package com.example

import com.example.model.DailySpendAggregator
import com.example.model.Expense
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.QuoteCatalog
import com.example.model.SpendChartRange
import com.example.model.SupportedCurrency
import com.example.parser.FastEntryPlan
import com.example.parser.FastEntryResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.system.measureTimeMillis

class FastEntryAndDomainTest {

    @Test
    fun simplePhraseSavesInstantlyAndSchedulesAiCategorizationWhenOnline() {
        val onlinePlan = FastEntryResolver.resolve(
            rawText = "chai 150",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = true,
            preferAi = true
        )
        assertTrue(onlinePlan is FastEntryPlan.InstantSave)
        val save = onlinePlan as FastEntryPlan.InstantSave
        assertEquals(1, save.drafts.size)
        assertEquals(15_000L, save.drafts[0].amountMinor)
        assertEquals("Dining", save.drafts[0].category)
        assertTrue(save.shouldRefineWithAi)

        val offlinePlan = FastEntryResolver.resolve(
            rawText = "netflix 1500",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = false,
            preferAi = true
        )
        assertTrue(offlinePlan is FastEntryPlan.InstantSave)
        assertFalse((offlinePlan as FastEntryPlan.InstantSave).shouldRefineWithAi)
    }

    @Test
    fun complexPhraseSavesImmediatelyAndSchedulesBackgroundAiRefinementOnline() {
        val onlinePlan = FastEntryResolver.resolve(
            rawText = "Burger 800, taxi 350, and 200 for water",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = true,
            preferAi = true
        )
        assertTrue(onlinePlan is FastEntryPlan.InstantSave)
        val onlineSave = onlinePlan as FastEntryPlan.InstantSave
        assertEquals(3, onlineSave.drafts.size)
        assertTrue(onlineSave.shouldRefineWithAi)

        val offlinePlan = FastEntryResolver.resolve(
            rawText = "Burger 800, taxi 350, and 200 for water",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = false,
            preferAi = true
        )
        assertTrue(offlinePlan is FastEntryPlan.InstantSave)
        assertFalse((offlinePlan as FastEntryPlan.InstantSave).shouldRefineWithAi)
    }

    @Test
    fun phraseWithoutAmountFallsBackToAiOnlyWhenOnline() {
        val onlineFallback = FastEntryResolver.resolve(
            rawText = "lunch with team at office",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = true,
            preferAi = true
        )
        assertEquals(FastEntryPlan.RequiresAiFallback(canCallAi = true), onlineFallback)

        val offlineFallback = FastEntryResolver.resolve(
            rawText = "lunch with team at office",
            defaultCurrency = SupportedCurrency.PKR,
            learnedRules = emptyList(),
            isOnline = false,
            preferAi = true
        )
        assertEquals(FastEntryPlan.RequiresAiFallback(canCallAi = false), offlineFallback)
    }

    @Test
    fun fastEntryResolves100EntriesUnder200Millis() {
        val inputs = listOf(
            "chai 150",
            "do hazaar ka grocery",
            "Spent $14 on burger at McDonald's",
            "Burger 800, taxi 350, and 200 for water",
            "Rs 1200 petrol"
        )
        // Warm up regex & lexicon objects once
        FastEntryResolver.resolve("chai 100", SupportedCurrency.PKR, emptyList(), true, true)

        val elapsedMs = measureTimeMillis {
            repeat(100) { idx ->
                val text = inputs[idx % inputs.size]
                val plan = FastEntryResolver.resolve(
                    rawText = text,
                    defaultCurrency = SupportedCurrency.PKR,
                    learnedRules = emptyList(),
                    isOnline = true,
                    preferAi = true
                )
                assertTrue(plan is FastEntryPlan.InstantSave)
            }
        }
        assertTrue("Expected < 200ms for 100 entries, took ${elapsedMs}ms", elapsedMs < 200L)
    }

    @Test
    fun quoteCatalogHasBilingualQuotesAndDailySelection() {
        assertTrue(QuoteCatalog.quotes.isNotEmpty())
        assertEquals(
            QuoteCatalog.quotes.size,
            QuoteCatalog.quotes.map { it.id }.distinct().size
        )
        QuoteCatalog.quotes.forEach { q ->
            assertTrue(q.quote.isNotBlank())
            assertTrue(q.urduTranslation.isNotBlank())
            assertTrue(q.iqPrinciple.isNotBlank())
            assertTrue(q.actionTip.isNotBlank())
        }
        val today = QuoteCatalog.quoteForToday()
        assertTrue(today in QuoteCatalog.quotes)
    }

    @Test
    fun currencyConversionAndFormattingAreAccurate() {
        assertEquals(1.0, SupportedCurrency.fxRate(SupportedCurrency.PKR, SupportedCurrency.PKR), 0.0001)
        assertEquals(50_000L, SupportedCurrency.convertMinor(50_000L, SupportedCurrency.PKR, SupportedCurrency.PKR))

        val convertedUsdToPkr = SupportedCurrency.convertMinor(
            amountMinor = 1000L, // $10.00
            from = SupportedCurrency.USD,
            to = SupportedCurrency.PKR
        )
        assertEquals(278_500L, convertedUsdToPkr) // Rs 2,785

        assertEquals(
            "$ 14.50",
            MoneyFormatter.formatMinor(1450L, SupportedCurrency.USD, NumberGrouping.STANDARD)
        )
        assertEquals(
            "Rs 1,25,000",
            MoneyFormatter.formatMinor(12_500_000L, SupportedCurrency.PKR, NumberGrouping.SOUTH_ASIAN)
        )
    }

    @Test
    fun aggregatesDailySpendingOver7DaysAnd30DaysAccurately() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 27, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis
        val dayMs = 86_400_000L

        val expenses = listOf(
            Expense(id = "e1", merchant = "Chai", amountMinor = 15_000L, amountBaseMinor = 15_000L, occurredAtMillis = nowMs),
            Expense(id = "e2", merchant = "Lunch", amountMinor = 55_000L, amountBaseMinor = 55_000L, occurredAtMillis = nowMs - 2 * 3_600_000L),
            Expense(id = "e3", merchant = "Fuel", amountMinor = 120_000L, amountBaseMinor = 120_000L, occurredAtMillis = nowMs - 3L * dayMs),
            Expense(id = "e4", merchant = "Grocery", amountMinor = 200_000L, amountBaseMinor = 200_000L, occurredAtMillis = nowMs - 20L * dayMs),
            Expense(id = "e5", merchant = "Old", amountMinor = 500_000L, amountBaseMinor = 500_000L, occurredAtMillis = nowMs - 35L * dayMs)
        )

        val weekSummary = DailySpendAggregator.aggregate(expenses, SpendChartRange.SEVEN_DAYS, nowMs)
        assertEquals(7, weekSummary.points.size)
        assertTrue(weekSummary.points.last().isToday)
        assertEquals(70_000L, weekSummary.points.last().totalBaseMinor)
        assertEquals(2, weekSummary.points.last().entryCount)
        assertEquals(190_000L, weekSummary.totalBaseMinor)
        assertEquals(120_000L, weekSummary.maxDayBaseMinor)
        assertEquals(120_000L, weekSummary.peakPoint?.totalBaseMinor)
        assertEquals(190_000L / 7L, weekSummary.averageDailyBaseMinor)

        val monthSummary = DailySpendAggregator.aggregate(expenses, SpendChartRange.THIRTY_DAYS, nowMs)
        assertEquals(30, monthSummary.points.size)
        assertTrue(monthSummary.points.last().isToday)
        assertEquals(390_000L, monthSummary.totalBaseMinor)
        assertEquals(200_000L, monthSummary.maxDayBaseMinor)
        assertEquals(390_000L / 30L, monthSummary.averageDailyBaseMinor)
    }
}
