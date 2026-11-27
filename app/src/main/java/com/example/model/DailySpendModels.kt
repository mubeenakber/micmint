package com.example.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class SpendChartRange(val days: Int, val label: String) {
    SEVEN_DAYS(7, "7 Days"),
    THIRTY_DAYS(30, "30 Days")
}

data class DailySpendPoint(
    val dayKey: String,
    val weekdayLabel: String,
    val dateLabel: String,
    val fullDateLabel: String,
    val totalBaseMinor: Long,
    val entryCount: Int,
    val isToday: Boolean
)

data class DailySpendSummary(
    val range: SpendChartRange,
    val points: List<DailySpendPoint>,
    val totalBaseMinor: Long,
    val averageDailyBaseMinor: Long,
    val peakPoint: DailySpendPoint?,
    val maxDayBaseMinor: Long
)

object DailySpendAggregator {

    fun aggregate(
        expenses: List<Expense>,
        range: SpendChartRange,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): DailySpendSummary {
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val weekdayFmt = SimpleDateFormat("EEE", locale)
        val shortDateFmt = SimpleDateFormat("MMM d", locale)
        val fullDateFmt = SimpleDateFormat("EEE, MMM d", locale)

        val endCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayKey = keyFmt.format(endCal.time)

        val startCal = (endCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -(range.days - 1))
        }
        val windowStartMs = startCal.timeInMillis
        val windowEndExclusiveMs = (endCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis

        val totalsByKey = HashMap<String, Long>()
        val countsByKey = HashMap<String, Int>()
        expenses.forEach { expense ->
            val occurred = expense.occurredAtMillis
            if (occurred in windowStartMs until windowEndExclusiveMs) {
                val key = keyFmt.format(Date(occurred))
                totalsByKey[key] = (totalsByKey[key] ?: 0L) + expense.amountBaseMinor.coerceAtLeast(0L)
                countsByKey[key] = (countsByKey[key] ?: 0) + 1
            }
        }

        val points = ArrayList<DailySpendPoint>(range.days)
        val cursor = startCal.clone() as Calendar
        repeat(range.days) {
            val date = cursor.time
            val key = keyFmt.format(date)
            val isToday = key == todayKey
            points.add(
                DailySpendPoint(
                    dayKey = key,
                    weekdayLabel = if (isToday) "Today" else weekdayFmt.format(date),
                    dateLabel = shortDateFmt.format(date),
                    fullDateLabel = if (isToday) "Today (${shortDateFmt.format(date)})" else fullDateFmt.format(date),
                    totalBaseMinor = totalsByKey[key] ?: 0L,
                    entryCount = countsByKey[key] ?: 0,
                    isToday = isToday
                )
            )
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }

        val totalBaseMinor = points.sumOf { it.totalBaseMinor }
        val averageDailyBaseMinor = if (points.isNotEmpty()) totalBaseMinor / points.size else 0L
        val peakPoint = points.filter { it.totalBaseMinor > 0L }.maxByOrNull { it.totalBaseMinor }
        val maxDayBaseMinor = points.maxOfOrNull { it.totalBaseMinor } ?: 0L

        return DailySpendSummary(
            range = range,
            points = points,
            totalBaseMinor = totalBaseMinor,
            averageDailyBaseMinor = averageDailyBaseMinor,
            peakPoint = peakPoint,
            maxDayBaseMinor = maxDayBaseMinor
        )
    }
}
