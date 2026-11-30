package com.example.nutritiontrend.ui

import com.example.nutritiontrend.domain.MacroSplitPercent
import com.example.nutritiontrend.domain.NutritionTrendSeriesPoint
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

data class BarChartBar(
    val epochDay: Long,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isLogged: Boolean,
    val kcal: Double?
)

data class BarChartYTick(
    val value: Double,
    val y: Float
)

data class BarChartXLabel(
    val epochDay: Long,
    val x: Float
)

data class BarChartLayout(
    val maxY: Double,
    val plotLeft: Float,
    val plotRight: Float,
    val plotTop: Float,
    val plotBottom: Float,
    val yTicks: List<BarChartYTick>,
    val targetLineY: Float?,
    val targetKcal: Int?,
    val bars: List<BarChartBar>,
    val xLabels: List<BarChartXLabel>
)

data class MacroSplitWhole(
    val proteinPct: Int,
    val carbsPct: Int,
    val fatPct: Int
)

object NutritionTrendMath {

    /**
     * Largest-remainder rounding of double macro percentages into whole integers summing to 100.
     * Ties are broken deterministically in the fixed order: protein, carbs, fat.
     */
    fun roundMacroSplitToWholePercents(split: MacroSplitPercent?): MacroSplitWhole? {
        if (split == null) return null

        val p = split.proteinPct
        val c = split.carbsPct
        val f = split.fatPct

        if (p <= 0.0 && c <= 0.0 && f <= 0.0) return null

        val raw = listOf(p, c, f)
        val floored = raw.map { floor(it).toInt() }.toMutableList()
        val remainders = raw.mapIndexed { idx, value -> idx to (value - floor(value)) }

        val sumFloored = floored.sum()
        var needed = 100 - sumFloored

        // Deterministic sort: remainder descending, then index ascending (0=protein, 1=carbs, 2=fat)
        val sortedIndices = remainders.sortedWith(
            compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first }
        )

        for (item in sortedIndices) {
            if (needed <= 0) break
            floored[item.first] += 1
            needed--
        }

        return MacroSplitWhole(
            proteinPct = floored[0],
            carbsPct = floored[1],
            fatPct = floored[2]
        )
    }

    /**
     * Computes a round, aesthetic upper bound for the Y axis.
     */
    fun computeNiceMaxY(maxKcal: Double, targetKcal: Int?): Double {
        val targetD = targetKcal?.toDouble() ?: 0.0
        val peak = max(maxKcal, targetD)
        if (peak <= 0.0) return 2000.0

        val padded = peak * 1.1
        val step = when {
            padded <= 500.0 -> 100.0
            padded <= 1500.0 -> 200.0
            padded <= 3000.0 -> 250.0
            else -> 500.0
        }
        return ceil(padded / step) * step
    }

    /**
     * Computes the numeric geometry for the Compose Canvas bar chart.
     * Contains NO String or formatted text fields (Condition D1).
     */
    fun computeBarChartLayout(
        series: List<NutritionTrendSeriesPoint>,
        targetKcal: Int?,
        widthPx: Float,
        heightPx: Float,
        paddingStartPx: Float,
        paddingEndPx: Float,
        paddingTopPx: Float,
        paddingBottomPx: Float
    ): BarChartLayout {
        val plotLeft = paddingStartPx
        val plotRight = max(plotLeft, widthPx - paddingEndPx)
        val plotTop = paddingTopPx
        val plotBottom = max(plotTop, heightPx - paddingBottomPx)
        val plotWidth = max(0f, plotRight - plotLeft)
        val plotHeight = max(0f, plotBottom - plotTop)

        val maxDataKcal = series.mapNotNull { it.kcal }.maxOrNull() ?: 0.0
        val maxY = computeNiceMaxY(maxDataKcal, targetKcal)

        // 3 Y-ticks: 0, middle, max
        val yTicks = listOf(
            BarChartYTick(value = maxY, y = plotTop),
            BarChartYTick(value = maxY / 2.0, y = plotTop + (plotHeight / 2f)),
            BarChartYTick(value = 0.0, y = plotBottom)
        )

        // Target line
        val targetLineY = if (targetKcal != null && targetKcal > 0 && maxY > 0.0) {
            val ratio = (targetKcal.toFloat() / maxY.toFloat()).coerceIn(0f, 1f)
            plotBottom - (ratio * plotHeight)
        } else {
            null
        }

        if (series.isEmpty() || plotWidth <= 0f) {
            return BarChartLayout(
                maxY = maxY,
                plotLeft = plotLeft,
                plotRight = plotRight,
                plotTop = plotTop,
                plotBottom = plotBottom,
                yTicks = yTicks,
                targetLineY = targetLineY,
                targetKcal = targetKcal,
                bars = emptyList(),
                xLabels = emptyList()
            )
        }

        val slotWidth = plotWidth / series.size.toFloat()
        val barWidth = (slotWidth * 0.65f).coerceAtLeast(1f)

        val bars = series.mapIndexed { idx, point ->
            val centerX = plotLeft + (idx + 0.5f) * slotWidth
            val left = centerX - barWidth / 2f
            val right = centerX + barWidth / 2f
            val isLogged = point.kcal != null && point.kcal > 0.0
            val top = if (isLogged && maxY > 0.0) {
                val ratio = (point.kcal!!.toFloat() / maxY.toFloat()).coerceIn(0f, 1f)
                plotBottom - (ratio * plotHeight)
            } else {
                plotBottom
            }
            BarChartBar(
                epochDay = point.epochDay,
                left = left,
                top = top,
                right = right,
                bottom = plotBottom,
                isLogged = isLogged,
                kcal = point.kcal
            )
        }

        // Density check for X-axis labels: select 2 to 4 evenly spaced dates
        val labelIndices = when {
            series.size <= 7 -> listOf(0, series.size / 2, series.size - 1).distinct()
            series.size <= 14 -> listOf(0, series.size / 2, series.size - 1).distinct()
            else -> listOf(0, series.size / 3, (series.size * 2) / 3, series.size - 1).distinct()
        }

        val xLabels = labelIndices.mapNotNull { idx ->
            series.getOrNull(idx)?.let { point ->
                val centerX = plotLeft + (idx + 0.5f) * slotWidth
                BarChartXLabel(epochDay = point.epochDay, x = centerX)
            }
        }

        return BarChartLayout(
            maxY = maxY,
            plotLeft = plotLeft,
            plotRight = plotRight,
            plotTop = plotTop,
            plotBottom = plotBottom,
            yTicks = yTicks,
            targetLineY = targetLineY,
            targetKcal = targetKcal,
            bars = bars,
            xLabels = xLabels
        )
    }
}
