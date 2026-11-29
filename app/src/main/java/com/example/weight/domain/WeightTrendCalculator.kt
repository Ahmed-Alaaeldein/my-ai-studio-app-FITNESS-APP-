package com.example.weight.domain

import kotlin.math.abs

data class WeightPoint(
    val epochDay: Long,
    val weightKg: Double
)

data class SmoothedWeightPoint(
    val epochDay: Long,
    val rawWeightKg: Double,
    val smoothedWeightKg: Double
)

enum class WeightChartRange(val days: Int?) {
    DAYS_30(30),
    DAYS_90(90),
    ALL(null)
}

data class WeightChartSummary(
    val startRawKg: Double,
    val currentRawKg: Double,
    val changeKg: Double,
    val spanDays: Int,
    val entryCount: Int,
    val weeklyRateKg: Double?
)

object WeightTrendCalculator {

    /**
     * Calculates a 7-calendar-day smoothed moving average for each weight point.
     *
     * Window definition:
     * For an entry on day D, the smoothing window covers [D - 6, D] (the entry's day
     * and the 6 calendar days before it, 7 calendar days inclusive).
     *
     * Smoothing is computed over all available historical entries prior to clipping
     * to the display range, ensuring that the first visible point of a 30-day or 90-day
     * window has an identical smoothed value as in the "All" range.
     */
    fun calculate7DayMovingAverage(entries: List<WeightPoint>): List<SmoothedWeightPoint> {
        if (entries.isEmpty()) return emptyList()
        val sorted = entries.sortedBy { it.epochDay }
        val result = ArrayList<SmoothedWeightPoint>(sorted.size)
        var windowStartIdx = 0
        var runningSum = 0.0

        for (i in sorted.indices) {
            val current = sorted[i]
            runningSum += current.weightKg
            val minDay = current.epochDay - 6L
            while (windowStartIdx <= i && sorted[windowStartIdx].epochDay < minDay) {
                runningSum -= sorted[windowStartIdx].weightKg
                windowStartIdx++
            }
            val count = (i - windowStartIdx + 1).coerceAtLeast(1)
            result.add(
                SmoothedWeightPoint(
                    epochDay = current.epochDay,
                    rawWeightKg = current.weightKg,
                    smoothedWeightKg = runningSum / count.toDouble()
                )
            )
        }
        return result
    }

    /**
     * Clips already-smoothed points to [range] ending on [todayEpochDay].
     */
    fun filterSmoothedPointsForRange(
        allSmoothedPoints: List<SmoothedWeightPoint>,
        range: WeightChartRange,
        todayEpochDay: Long
    ): List<SmoothedWeightPoint> {
        val days = range.days ?: return allSmoothedPoints
        val startEpochDay = todayEpochDay - (days.toLong() - 1L)
        return allSmoothedPoints.filter { it.epochDay in startEpochDay..todayEpochDay }
    }

    /**
     * Compares [latestEntry] with the entry closest to `(latestEntry.epochDay - 7)`,
     * only if that entry is within +/-3 calendar days of the target day and is not [latestEntry] itself.
     * Returns null when no qualifying comparison entry exists.
     */
    fun compute7DayChange(
        latestEntry: WeightPoint?,
        allEntries: List<WeightPoint>
    ): Double? {
        if (latestEntry == null) return null
        val targetEpochDay = latestEntry.epochDay - 7L
        val minDay = targetEpochDay - 3L
        val maxDay = targetEpochDay + 3L

        val closest = allEntries
            .asSequence()
            .filter { it.epochDay != latestEntry.epochDay && it.epochDay in minDay..maxDay }
            .minWithOrNull(
                compareBy<WeightPoint> { abs(it.epochDay - targetEpochDay) }
                    .thenByDescending { it.epochDay }
            ) ?: return null

        return latestEntry.weightKg - closest.weightKg
    }

    /**
     * Builds the chart summary statistics from visible [points].
     * Weekly rate uses the smoothed first and last points and appears only when span >= 14 days.
     */
    fun computeChartSummary(points: List<SmoothedWeightPoint>): WeightChartSummary? {
        if (points.size < 2) return null
        val first = points.first()
        val last = points.last()
        val spanDays = (last.epochDay - first.epochDay).coerceAtLeast(0L).toInt()
        val rawChangeKg = last.rawWeightKg - first.rawWeightKg
        val weeklyRateKg = if (spanDays >= 14) {
            (last.smoothedWeightKg - first.smoothedWeightKg) / (spanDays.toDouble() / 7.0)
        } else {
            null
        }
        return WeightChartSummary(
            startRawKg = first.rawWeightKg,
            currentRawKg = last.rawWeightKg,
            changeKg = rawChangeKg,
            spanDays = spanDays,
            entryCount = points.size,
            weeklyRateKg = weeklyRateKg
        )
    }
}
