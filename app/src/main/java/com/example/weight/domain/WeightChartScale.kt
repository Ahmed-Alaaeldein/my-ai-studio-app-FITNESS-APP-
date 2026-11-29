package com.example.weight.domain

import kotlin.math.max

data class ChartScale(
    val dataMinKg: Double,
    val dataMaxKg: Double,
    val paddedMinKg: Double,
    val paddedMaxKg: Double,
    val ticksKg: List<Double>
)

object WeightChartScaleCalculator {
    const val MIN_VISIBLE_SPAN_KG = 2.0
    private const val VERTICAL_PADDING_FRACTION = 0.10
    private const val TICK_COUNT = 4

    /**
     * Pure scaling function for the Compose Canvas weight trend chart.
     * Ensures a minimum visible span of 2.0 kg, applies 10% vertical padding,
     * and avoids division by zero even when all values are equal or there is only one day.
     */
    fun computeChartScale(points: List<SmoothedWeightPoint>): ChartScale {
        if (points.isEmpty()) {
            val defaultMin = 0.0
            val defaultMax = MIN_VISIBLE_SPAN_KG
            return ChartScale(
                dataMinKg = defaultMin,
                dataMaxKg = defaultMax,
                paddedMinKg = defaultMin,
                paddedMaxKg = defaultMax,
                ticksKg = buildTicks(defaultMin, defaultMax)
            )
        }

        var dataMin = Double.POSITIVE_INFINITY
        var dataMax = Double.NEGATIVE_INFINITY
        for (pt in points) {
            dataMin = minOf(dataMin, pt.rawWeightKg, pt.smoothedWeightKg)
            dataMax = maxOf(dataMax, pt.rawWeightKg, pt.smoothedWeightKg)
        }

        val rawSpan = (dataMax - dataMin).coerceAtLeast(0.0)
        val effectiveSpan = max(rawSpan, MIN_VISIBLE_SPAN_KG)
        val midpoint = (dataMin + dataMax) / 2.0
        val baseMin = midpoint - (effectiveSpan / 2.0)
        val baseMax = midpoint + (effectiveSpan / 2.0)
        val pad = effectiveSpan * VERTICAL_PADDING_FRACTION

        val rawPaddedMin = baseMin - pad
        val paddedMin = if (rawPaddedMin < 0.0) 0.0 else rawPaddedMin
        val paddedMax = max(baseMax + pad, paddedMin + MIN_VISIBLE_SPAN_KG)

        return ChartScale(
            dataMinKg = dataMin,
            dataMaxKg = dataMax,
            paddedMinKg = paddedMin,
            paddedMaxKg = paddedMax,
            ticksKg = buildTicks(paddedMin, paddedMax)
        )
    }

    private fun buildTicks(minKg: Double, maxKg: Double): List<Double> {
        val span = (maxKg - minKg).coerceAtLeast(MIN_VISIBLE_SPAN_KG)
        return (0 until TICK_COUNT).map { idx ->
            minKg + (span * idx.toDouble() / (TICK_COUNT - 1).toDouble())
        }
    }
}
