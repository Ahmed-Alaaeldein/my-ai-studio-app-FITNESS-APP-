package com.example.weight

import com.example.weight.domain.SmoothedWeightPoint
import com.example.weight.domain.WeightChartRange
import com.example.weight.domain.WeightChartScaleCalculator
import com.example.weight.domain.WeightPoint
import com.example.weight.domain.WeightTrendCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightAverageTest {

    @Test
    fun `moving average empty list returns empty`() {
        val result = WeightTrendCalculator.calculate7DayMovingAverage(emptyList())
        assertTrue(result.isEmpty())
    }

    @Test
    fun `moving average single point equals raw`() {
        val result = WeightTrendCalculator.calculate7DayMovingAverage(
            listOf(WeightPoint(epochDay = 100L, weightKg = 74.5))
        )
        assertEquals(1, result.size)
        assertEquals(74.5, result[0].rawWeightKg, 0.0001)
        assertEquals(74.5, result[0].smoothedWeightKg, 0.0001)
    }

    @Test
    fun `moving average ignores points older than 6d`() {
        val result = WeightTrendCalculator.calculate7DayMovingAverage(
            listOf(
                WeightPoint(epochDay = 100L, weightKg = 80.0),
                WeightPoint(epochDay = 107L, weightKg = 70.0)
            )
        )
        assertEquals(2, result.size)
        assertEquals(70.0, result[1].smoothedWeightKg, 0.0001)
    }

    @Test
    fun `moving average averages points in 7d window`() {
        val result = WeightTrendCalculator.calculate7DayMovingAverage(
            listOf(
                WeightPoint(epochDay = 100L, weightKg = 80.0),
                WeightPoint(epochDay = 103L, weightKg = 78.0),
                WeightPoint(epochDay = 106L, weightKg = 76.0)
            )
        )
        assertEquals(80.0, result[0].smoothedWeightKg, 0.0001)
        assertEquals(79.0, result[1].smoothedWeightKg, 0.0001)
        assertEquals(78.0, result[2].smoothedWeightKg, 0.0001)
    }

    @Test
    fun `moving average handles unsorted input`() {
        val result = WeightTrendCalculator.calculate7DayMovingAverage(
            listOf(
                WeightPoint(epochDay = 106L, weightKg = 76.0),
                WeightPoint(epochDay = 100L, weightKg = 80.0),
                WeightPoint(epochDay = 103L, weightKg = 78.0)
            )
        )
        assertEquals(listOf(100L, 103L, 106L), result.map { it.epochDay })
        assertEquals(78.0, result[2].smoothedWeightKg, 0.0001)
    }

    @Test
    fun `first visible smoothed matches across ranges`() {
        val today = 200L
        val thirtyDayStart = today - 29L // 171
        val entries = listOf(
            WeightPoint(epochDay = thirtyDayStart - 4L, weightKg = 82.0),
            WeightPoint(epochDay = thirtyDayStart - 2L, weightKg = 81.0),
            WeightPoint(epochDay = thirtyDayStart, weightKg = 80.0),
            WeightPoint(epochDay = today, weightKg = 78.0)
        )
        val allSmoothed = WeightTrendCalculator.calculate7DayMovingAverage(entries)

        val range30 = WeightTrendCalculator.filterSmoothedPointsForRange(
            allSmoothed,
            WeightChartRange.DAYS_30,
            today
        )
        val range90 = WeightTrendCalculator.filterSmoothedPointsForRange(
            allSmoothed,
            WeightChartRange.DAYS_90,
            today
        )
        val rangeAll = WeightTrendCalculator.filterSmoothedPointsForRange(
            allSmoothed,
            WeightChartRange.ALL,
            today
        )

        val expectedAtDay171 = (82.0 + 81.0 + 80.0) / 3.0
        val p30 = range30.first { it.epochDay == thirtyDayStart }
        val p90 = range90.first { it.epochDay == thirtyDayStart }
        val pAll = rangeAll.first { it.epochDay == thirtyDayStart }

        assertEquals(expectedAtDay171, p30.smoothedWeightKg, 0.0001)
        assertEquals(p30.smoothedWeightKg, p90.smoothedWeightKg, 0.0001)
        assertEquals(p30.smoothedWeightKg, pAll.smoothedWeightKg, 0.0001)
    }

    @Test
    fun `change 7d exact minus 7 days match`() {
        val latest = WeightPoint(epochDay = 107L, weightKg = 74.2)
        val entries = listOf(
            WeightPoint(epochDay = 98L, weightKg = 76.0),
            WeightPoint(epochDay = 100L, weightKg = 75.0),
            latest
        )
        val delta = WeightTrendCalculator.compute7DayChange(latest, entries)
        assertNotNull(delta)
        assertEquals(-0.8, delta!!, 0.0001)
    }

    @Test
    fun `change 7d picks nearest within plus minus 3d`() {
        val latest = WeightPoint(epochDay = 107L, weightKg = 74.0)
        val entries = listOf(
            WeightPoint(epochDay = 97L, weightKg = 76.0), // -3d from target 100
            WeightPoint(epochDay = 102L, weightKg = 74.5), // +2d from target 100 (closer)
            latest
        )
        val delta = WeightTrendCalculator.compute7DayChange(latest, entries)
        assertNotNull(delta)
        assertEquals(-0.5, delta!!, 0.0001)
    }

    @Test
    fun `change 7d returns null outside 3d window`() {
        val latest = WeightPoint(epochDay = 107L, weightKg = 74.0)
        val entries = listOf(
            WeightPoint(epochDay = 96L, weightKg = 75.5), // -4d from 100
            WeightPoint(epochDay = 104L, weightKg = 74.2), // +4d from 100
            latest
        )
        assertNull(WeightTrendCalculator.compute7DayChange(latest, entries))
    }

    @Test
    fun `change 7d excludes latest entry itself`() {
        val latest = WeightPoint(epochDay = 107L, weightKg = 74.0)
        assertNull(WeightTrendCalculator.compute7DayChange(latest, listOf(latest)))
    }

    @Test
    fun `chart scale equal values enforces min span`() {
        val points = listOf(
            SmoothedWeightPoint(100L, 75.0, 75.0),
            SmoothedWeightPoint(101L, 75.0, 75.0)
        )
        val scale = WeightChartScaleCalculator.computeChartScale(points)
        assertEquals(75.0, scale.dataMinKg, 0.0001)
        assertEquals(75.0, scale.dataMaxKg, 0.0001)
        assertEquals(73.8, scale.paddedMinKg, 0.0001)
        assertEquals(76.2, scale.paddedMaxKg, 0.0001)
        assertEquals(4, scale.ticksKg.size)
        assertTrue(scale.paddedMaxKg - scale.paddedMinKg >= WeightChartScaleCalculator.MIN_VISIBLE_SPAN_KG)
    }

    @Test
    fun `chart scale single point avoids zero division`() {
        val scale = WeightChartScaleCalculator.computeChartScale(
            listOf(SmoothedWeightPoint(100L, 70.0, 70.0))
        )
        assertTrue(scale.paddedMaxKg > scale.paddedMinKg)
        assertTrue(scale.ticksKg.all { it.isFinite() })
    }

    @Test
    fun `chart scale narrow range expands to min span`() {
        val points = listOf(
            SmoothedWeightPoint(100L, 75.0, 75.0),
            SmoothedWeightPoint(101L, 75.8, 75.4)
        )
        val scale = WeightChartScaleCalculator.computeChartScale(points)
        // midpoint = 75.4, effectiveSpan = 2.0 -> base [74.4, 76.4] +- 0.2 pad -> [74.2, 76.6]
        assertEquals(74.2, scale.paddedMinKg, 0.0001)
        assertEquals(76.6, scale.paddedMaxKg, 0.0001)
    }

    @Test
    fun `chart scale normal range adds 10 percent pad`() {
        val points = listOf(
            SmoothedWeightPoint(100L, 70.0, 70.0),
            SmoothedWeightPoint(110L, 80.0, 79.0)
        )
        val scale = WeightChartScaleCalculator.computeChartScale(points)
        assertEquals(69.0, scale.paddedMinKg, 0.0001)
        assertEquals(81.0, scale.paddedMaxKg, 0.0001)
    }

    @Test
    fun `chart summary rate hidden under 14 days`() {
        val points = listOf(
            SmoothedWeightPoint(100L, 76.0, 76.0),
            SmoothedWeightPoint(113L, 75.0, 75.3)
        )
        val summary = WeightTrendCalculator.computeChartSummary(points)
        assertNotNull(summary)
        assertEquals(13, summary!!.spanDays)
        assertNull(summary.weeklyRateKg)
    }

    @Test
    fun `chart summary rate computed at 14 or more days`() {
        val points = listOf(
            SmoothedWeightPoint(100L, 76.0, 76.0),
            SmoothedWeightPoint(114L, 74.5, 75.0)
        )
        val summary = WeightTrendCalculator.computeChartSummary(points)
        assertNotNull(summary)
        assertEquals(14, summary!!.spanDays)
        assertNotNull(summary.weeklyRateKg)
        assertEquals(-0.5, summary.weeklyRateKg!!, 0.0001)
    }
}
