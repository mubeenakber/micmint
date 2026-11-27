package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DailySpendAggregator
import com.example.model.Expense
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.SpendChartRange
import com.example.model.SupportedCurrency
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun DailySpendBarChartCard(
    expenses: List<Expense>,
    baseCurrency: SupportedCurrency,
    grouping: NumberGrouping,
    modifier: Modifier = Modifier
) {
    var selectedRange by remember { mutableStateOf(SpendChartRange.SEVEN_DAYS) }
    var selectedDayKey by remember { mutableStateOf<String?>(null) }

    val summary = remember(expenses, selectedRange) {
        DailySpendAggregator.aggregate(
            expenses = expenses,
            range = selectedRange
        )
    }

    val activePoint = remember(summary, selectedDayKey) {
        summary.points.firstOrNull { it.dayKey == selectedDayKey }
            ?: summary.points.lastOrNull { it.isToday && it.totalBaseMinor > 0L }
            ?: summary.peakPoint
    }

    val barProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 320),
        label = "dailyBarReveal"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    val zeroBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_spend_chart_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(primaryContainerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BarChart,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Daily Spending",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val totalText = MoneyFormatter.formatMinor(summary.totalBaseMinor, baseCurrency, grouping)
                        val avgText = MoneyFormatter.formatMinor(summary.averageDailyBaseMinor, baseCurrency, grouping)
                        Text(
                            text = "$totalText total • $avgText/day",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 7D / 30D segmented toggle
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        RangeChipButton(
                            label = "7D",
                            selected = selectedRange == SpendChartRange.SEVEN_DAYS,
                            onClick = {
                                selectedRange = SpendChartRange.SEVEN_DAYS
                                selectedDayKey = null
                            },
                            testTag = "spend_chart_range_7d",
                            contentDesc = "Show last 7 days spending"
                        )
                        RangeChipButton(
                            label = "30D",
                            selected = selectedRange == SpendChartRange.THIRTY_DAYS,
                            onClick = {
                                selectedRange = SpendChartRange.THIRTY_DAYS
                                selectedDayKey = null
                            },
                            testTag = "spend_chart_range_30d",
                            contentDesc = "Show last 30 days spending"
                        )
                    }
                }
            }

            if (summary.totalBaseMinor <= 0L) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "No spending recorded in the last ${selectedRange.days} days",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Log an expense by voice or text to visualize your daily habit bars.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Selected / highlight callout row
                activePoint?.let { point ->
                    val isManuallySelected = selectedDayKey == point.dayKey
                    val badgeLabel = when {
                        isManuallySelected -> point.fullDateLabel
                        point.isToday -> "Today"
                        else -> "Peak • ${point.fullDateLabel}"
                    }
                    Surface(
                        color = if (isManuallySelected) {
                            secondaryColor.copy(alpha = 0.14f)
                        } else {
                            primaryContainerColor.copy(alpha = 0.5f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_spend_selected_summary")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isManuallySelected) secondaryColor else primaryColor)
                                )
                                Text(
                                    text = "$badgeLabel • ${point.entryCount} ${if (point.entryCount == 1) "item" else "items"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = MoneyFormatter.formatMinor(point.totalBaseMinor, baseCurrency, grouping),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = if (isManuallySelected) secondaryColor else primaryColor
                            )
                        }
                    }
                }

                // Y-axis top scale & average legend
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Peak ${MoneyFormatter.formatMinor(summary.maxDayBaseMinor, baseCurrency, grouping)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(12.dp)
                                .height(2.dp)
                                .background(secondaryColor.copy(alpha = 0.85f))
                        )
                        Text(
                            text = "Daily avg",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val points = summary.points
                val maxMinor = summary.maxDayBaseMinor.coerceAtLeast(1L)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .testTag("daily_spend_bar_canvas")
                        .semantics {
                            contentDescription = "Daily spending bar chart for the last ${selectedRange.days} days"
                        }
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                if (points.isEmpty() || size.width <= 0) return@detectTapGestures
                                val slotWidth = size.width.toFloat() / points.size
                                val tappedIdx = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                                val tappedKey = points[tappedIdx].dayKey
                                selectedDayKey = if (selectedDayKey == tappedKey) null else tappedKey
                            }
                        }
                ) {
                    if (points.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas

                    val chartTopPad = 8.dp.toPx()
                    val chartBottomPad = 4.dp.toPx()
                    val usableHeight = (size.height - chartTopPad - chartBottomPad).coerceAtLeast(1f)
                    val baselineY = chartTopPad + usableHeight

                    // Horizontal grid lines (top, mid, baseline)
                    listOf(chartTopPad, chartTopPad + usableHeight * 0.5f, baselineY).forEach { y ->
                        drawLine(
                            color = outlineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Bars
                    val count = points.size
                    val slotWidth = size.width / count
                    val widthRatio = if (count <= 7) 0.56f else 0.64f
                    val minBarW = 3.dp.toPx()
                    val maxBarW = 28.dp.toPx()
                    val barWidth = (slotWidth * widthRatio).coerceIn(minBarW, maxBarW.coerceAtLeast(minBarW))
                    val cornerRad = (barWidth / 2f).coerceAtMost(7.dp.toPx())
                    val zeroHeight = 3.dp.toPx().coerceAtMost(usableHeight)
                    val minNonZeroHeight = 8.dp.toPx().coerceAtMost(usableHeight)

                    points.forEachIndexed { idx, point ->
                        val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                        val isSelected = selectedDayKey == point.dayKey
                        val fraction = (point.totalBaseMinor.toFloat() / maxMinor.toFloat()).coerceIn(0f, 1f)

                        if (point.totalBaseMinor <= 0L) {
                            drawRoundRect(
                                color = if (isSelected) secondaryColor.copy(alpha = 0.65f) else zeroBarColor,
                                topLeft = Offset(left, baselineY - zeroHeight),
                                size = Size(barWidth, zeroHeight),
                                cornerRadius = CornerRadius(cornerRad, cornerRad)
                            )
                        } else {
                            val rawHeight = (usableHeight * fraction * barProgress)
                                .coerceIn(minNonZeroHeight, usableHeight)
                            val top = baselineY - rawHeight
                            val barBrush = if (isSelected) {
                                Brush.verticalGradient(
                                    colors = listOf(secondaryColor, secondaryColor.copy(alpha = 0.72f)),
                                    startY = top,
                                    endY = baselineY
                                )
                            } else if (point.isToday) {
                                Brush.verticalGradient(
                                    colors = listOf(primaryColor, primaryColor.copy(alpha = 0.78f)),
                                    startY = top,
                                    endY = baselineY
                                )
                            } else {
                                Brush.verticalGradient(
                                    colors = listOf(
                                        primaryColor.copy(alpha = 0.85f),
                                        primaryColor.copy(alpha = 0.42f)
                                    ),
                                    startY = top,
                                    endY = baselineY
                                )
                            }
                            drawRoundRect(
                                brush = barBrush,
                                topLeft = Offset(left, top),
                                size = Size(barWidth, rawHeight),
                                cornerRadius = CornerRadius(cornerRad, cornerRad)
                            )
                        }
                    }

                    // Dashed average reference line
                    if (summary.averageDailyBaseMinor > 0L) {
                        val avgFraction = (summary.averageDailyBaseMinor.toFloat() / maxMinor.toFloat()).coerceIn(0f, 1f)
                        val avgY = baselineY - (usableHeight * avgFraction)
                        drawLine(
                            color = secondaryColor.copy(alpha = 0.85f),
                            start = Offset(0f, avgY),
                            end = Offset(size.width, avgY),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    }
                }

                // X-axis labels
                if (selectedRange == SpendChartRange.SEVEN_DAYS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        summary.points.forEach { point ->
                            val isHighlighted = selectedDayKey == point.dayKey || (selectedDayKey == null && point.isToday)
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = point.weekdayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isHighlighted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    // 30-day axis ticks: start, ~10d, ~20d, today
                    val tickIndices = listOf(0, 9, 19, summary.points.lastIndex)
                        .distinct()
                        .filter { it in summary.points.indices }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        tickIndices.forEach { idx ->
                            val point = summary.points[idx]
                            Text(
                                text = if (point.isToday) "Today" else point.dateLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (point.isToday) FontWeight.Bold else FontWeight.Normal,
                                color = if (point.isToday) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    contentDesc: String
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(11.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
