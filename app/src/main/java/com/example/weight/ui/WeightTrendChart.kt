package com.example.weight.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.weight.domain.ChartScale
import com.example.weight.domain.SmoothedWeightPoint
import com.example.weight.domain.WeightChartRange
import com.example.weight.domain.WeightFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeightTrendChart(
    points: List<SmoothedWeightPoint>,
    scale: ChartScale,
    range: WeightChartRange,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier
) {
    val unitLabel = stringResource(
        if (weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )
    val rangeLabel = stringResource(
        when (range) {
            WeightChartRange.DAYS_30 -> R.string.weight_chart_range_30d
            WeightChartRange.DAYS_90 -> R.string.weight_chart_range_90d
            WeightChartRange.ALL -> R.string.weight_chart_range_all
        }
    )
    val accessibilityDesc = if (points.isEmpty()) {
        stringResource(R.string.weight_chart_accessibility_empty, rangeLabel)
    } else {
        val entriesLabel = pluralStringResource(
            R.plurals.weight_chart_entries_count,
            points.size,
            points.size
        )
        val startStr = WeightFormatter.formatWeightNumber(points.first().rawWeightKg, weightUnit)
        val currentStr = WeightFormatter.formatWeightNumber(points.last().rawWeightKg, weightUnit)
        stringResource(
            R.string.weight_chart_accessibility_summary,
            rangeLabel,
            entriesLabel,
            startStr,
            unitLabel,
            currentStr
        )
    }

    if (points.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .height(160.dp)
                .semantics { contentDescription = accessibilityDesc }
                .testTag("weight_trend_chart_empty")
        ) {
            Text(
                text = stringResource(R.string.weight_chart_empty_range),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val lineColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.secondary
    val dotCenterColor = MaterialTheme.colorScheme.surface
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val tickLabels = remember(scale, weightUnit) {
        scale.ticksKg.asReversed().map { tickKg ->
            WeightFormatter.formatWeightNumber(tickKg, weightUnit)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = accessibilityDesc }
            .testTag("weight_trend_chart")
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing12),
            verticalArrangement = Arrangement.spacedBy(Spacing4),
            modifier = Modifier.fillMaxWidth()
        ) {
            LegendItem(
                color = lineColor,
                label = stringResource(R.string.weight_chart_legend_smoothed)
            )
            LegendItem(
                color = dotColor,
                label = stringResource(R.string.weight_chart_legend_raw)
            )
        }

        Spacer(modifier = Modifier.height(Spacing8))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val availableWidth = maxWidth
            val dateFormatter = remember(Locale.getDefault()) {
                DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
            }
            val xAxisIndices = remember(points.size, availableWidth, fontScale) {
                computeXAxisLabelIndices(
                    pointCount = points.size,
                    availableWidthDp = availableWidth.value,
                    fontScale = fontScale
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .height(180.dp)
                            .padding(end = Spacing8)
                    ) {
                        tickLabels.forEach { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(180.dp)
                            .drawWithCache {
                                val minKg = scale.paddedMinKg
                                val maxKg = scale.paddedMaxKg
                                val ySpan = (maxKg - minKg).coerceAtLeast(0.0001)
                                val padH = 8.dp.toPx()
                                val padV = 10.dp.toPx()
                                val plotW = (size.width - (padH * 2f)).coerceAtLeast(1f)
                                val plotH = (size.height - (padV * 2f)).coerceAtLeast(1f)

                                val minDay = points.first().epochDay
                                val maxDay = points.last().epochDay
                                val daySpan = (maxDay - minDay).coerceAtLeast(1L)

                                val smoothedCoords = ArrayList<Offset>(points.size)
                                val rawCoords = ArrayList<Offset>(points.size)

                                for (pt in points) {
                                    val xNorm = if (points.size == 1 || maxDay == minDay) {
                                        0.5f
                                    } else {
                                        ((pt.epochDay - minDay).toDouble() / daySpan.toDouble()).toFloat()
                                    }
                                    val x = padH + (xNorm * plotW)

                                    val ySmoothNorm = ((pt.smoothedWeightKg - minKg) / ySpan).toFloat().coerceIn(0f, 1f)
                                    val ySmooth = padV + ((1f - ySmoothNorm) * plotH)
                                    smoothedCoords.add(Offset(x, ySmooth))

                                    val yRawNorm = ((pt.rawWeightKg - minKg) / ySpan).toFloat().coerceIn(0f, 1f)
                                    val yRaw = padV + ((1f - yRawNorm) * plotH)
                                    rawCoords.add(Offset(x, yRaw))
                                }

                                val linePath = Path().apply {
                                    smoothedCoords.forEachIndexed { idx, offset ->
                                        if (idx == 0) moveTo(offset.x, offset.y)
                                        else lineTo(offset.x, offset.y)
                                    }
                                }

                                val gridYPositions = scale.ticksKg.map { tickKg ->
                                    val norm = ((tickKg - minKg) / ySpan).toFloat().coerceIn(0f, 1f)
                                    padV + ((1f - norm) * plotH)
                                }

                                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)
                                val gridStrokeWidth = 1.dp.toPx()
                                val lineStroke = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                                val outerDotRadius = 4.dp.toPx()
                                val innerDotRadius = 2.dp.toPx()

                                onDrawBehind {
                                    for (gridY in gridYPositions) {
                                        drawLine(
                                            color = gridColor,
                                            start = Offset(0f, gridY),
                                            end = Offset(size.width, gridY),
                                            strokeWidth = gridStrokeWidth,
                                            pathEffect = dashEffect
                                        )
                                    }
                                    if (smoothedCoords.size >= 2) {
                                        drawPath(
                                            path = linePath,
                                            color = lineColor,
                                            style = lineStroke
                                        )
                                    }
                                    for (dot in rawCoords) {
                                        drawCircle(
                                            color = dotColor,
                                            radius = outerDotRadius,
                                            center = dot
                                        )
                                        drawCircle(
                                            color = dotCenterColor,
                                            radius = innerDotRadius,
                                            center = dot
                                        )
                                    }
                                }
                            }
                    )
                }

                Spacer(modifier = Modifier.height(Spacing4))

                Row(
                    horizontalArrangement = if (xAxisIndices.size == 1) Arrangement.Center else Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 40.dp)
                ) {
                    xAxisIndices.forEach { idx ->
                        val dateText = LocalDate.ofEpochDay(points[idx].epochDay).format(dateFormatter)
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (points.size == 1) {
            Spacer(modifier = Modifier.height(Spacing4))
            Text(
                text = stringResource(R.string.weight_chart_single_point_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("weight_chart_single_point_hint")
            )
        }
    }
}

@Composable
private fun LegendItem(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color = color, shape = CircleShape)
        )
        Spacer(modifier = Modifier.width(Spacing4))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun computeXAxisLabelIndices(
    pointCount: Int,
    availableWidthDp: Float,
    fontScale: Float
): List<Int> {
    if (pointCount <= 0) return emptyList()
    if (pointCount == 1) return listOf(0)
    val maxLabels = when {
        availableWidthDp / maxOf(1f, fontScale) < 220f -> 2
        availableWidthDp / maxOf(1f, fontScale) < 340f -> 3
        else -> 4
    }.coerceAtMost(pointCount)

    if (maxLabels <= 2 || pointCount == 2) {
        return listOf(0, pointCount - 1).distinct()
    }
    val indices = LinkedHashSet<Int>()
    for (step in 0 until maxLabels) {
        val idx = (step * (pointCount - 1)) / (maxLabels - 1)
        indices.add(idx)
    }
    return indices.toList()
}
