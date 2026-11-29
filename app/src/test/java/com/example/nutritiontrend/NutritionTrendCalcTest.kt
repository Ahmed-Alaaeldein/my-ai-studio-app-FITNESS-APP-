package com.example.nutritiontrend

import com.example.nutritiontrend.domain.DailyNutritionTotals
import com.example.nutritiontrend.domain.MacroSplitPercent
import com.example.nutritiontrend.domain.NutritionTrend
import com.example.nutritiontrend.domain.NutritionTrendCalculator
import com.example.nutritiontrend.domain.NutritionTrendSeriesPoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NutritionTrendCalcTest {

    private val today = 1000L

    @Test
    fun `empty input returns null avgs and zero logged`() {
        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = emptyList(),
            windowDays = 7,
            todayEpochDay = today,
            targetKcal = 2000
        )

        assertEquals(7, trend.windowDays)
        assertEquals(993L, trend.startEpochDay)
        assertEquals(999L, trend.endEpochDay)
        assertEquals(0, trend.loggedDays)
        assertNull(trend.avgKcal)
        assertNull(trend.avgProteinG)
        assertNull(trend.avgCarbsG)
        assertNull(trend.avgFatG)
        assertNull(trend.avgFiberG)
        assertEquals(0, trend.fiberDaysWithData)
        assertNull(trend.macroSplit)
        assertNull(trend.minKcal)
        assertNull(trend.maxKcal)
        assertNull(trend.targetDeltaKcal)
        assertEquals(0, trend.daysAboveTarget)
        assertEquals(0, trend.unresolvedEntryCount)
        assertEquals(7, trend.series.size)
        assertTrue(trend.series.all { it.kcal == null })
    }

    @Test
    fun `seven day window excludes today and older days`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 992L, kcal = 2500.0, proteinG = 150.0, carbsG = 250.0, fatG = 70.0, fiberG = 30.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 993L, kcal = 2000.0, proteinG = 120.0, carbsG = 200.0, fatG = 60.0, fiberG = 25.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 999L, kcal = 2200.0, proteinG = 140.0, carbsG = 220.0, fatG = 65.0, fiberG = 28.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 1000L, kcal = 3000.0, proteinG = 180.0, carbsG = 300.0, fatG = 90.0, fiberG = 40.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(2, trend.loggedDays)
        assertEquals(2100.0, trend.avgKcal!!, 0.001)
        assertEquals(2000.0, trend.minKcal!!, 0.001)
        assertEquals(2200.0, trend.maxKcal!!, 0.001)
        assertEquals(993L, trend.startEpochDay)
        assertEquals(999L, trend.endEpochDay)
    }

    @Test
    fun `thirty day window includes yday to thirty back`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 969L, kcal = 2400.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 970L, kcal = 1800.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 999L, kcal = 2200.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 30,
            todayEpochDay = today
        )

        assertEquals(30, trend.windowDays)
        assertEquals(970L, trend.startEpochDay)
        assertEquals(999L, trend.endEpochDay)
        assertEquals(2, trend.loggedDays)
        assertEquals(2000.0, trend.avgKcal!!, 0.001)
    }

    @Test
    fun `future dated entries excluded from window`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 998L, kcal = 2000.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 1001L, kcal = 5000.0, proteinG = 200.0, carbsG = 400.0, fatG = 100.0, fiberG = 50.0, unresolvedEntries = 5)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(1, trend.loggedDays)
        assertEquals(2000.0, trend.avgKcal!!, 0.001)
        assertEquals(0, trend.unresolvedEntryCount)
    }

    @Test
    fun `unlogged days omitted from avg and null in series`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 995L, kcal = 2100.0, proteinG = 130.0, carbsG = 210.0, fatG = 70.0, fiberG = 25.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 997L, kcal = 2300.0, proteinG = 150.0, carbsG = 230.0, fatG = 75.0, fiberG = 35.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(2, trend.loggedDays)
        assertEquals(7, trend.series.size)
        val seriesMap = trend.series.associate { it.epochDay to it.kcal }
        assertNull(seriesMap[993L])
        assertNull(seriesMap[994L])
        assertEquals(2100.0, seriesMap[995L]!!, 0.001)
        assertNull(seriesMap[996L])
        assertEquals(2300.0, seriesMap[997L]!!, 0.001)
        assertNull(seriesMap[998L])
        assertNull(seriesMap[999L])
    }

    @Test
    fun `zero kcal day not counted as logged day`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 995L, kcal = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, fiberG = null, unresolvedEntries = 1),
            DailyNutritionTotals(epochDay = 996L, kcal = 2000.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 25.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(1, trend.loggedDays)
        assertEquals(2000.0, trend.avgKcal!!, 0.001)
        assertEquals(1, trend.unresolvedEntryCount)
        assertNull(trend.series.first { it.epochDay == 995L }.kcal)
    }

    @Test
    fun `averages divide by logged days not window days`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 995L, kcal = 1800.0, proteinG = 120.0, carbsG = 180.0, fatG = 60.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 996L, kcal = 2200.0, proteinG = 160.0, carbsG = 220.0, fatG = 70.0, fiberG = 30.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(2, trend.loggedDays)
        assertEquals(2000.0, trend.avgKcal!!, 0.001)
        assertEquals(140.0, trend.avgProteinG!!, 0.001)
        assertEquals(200.0, trend.avgCarbsG!!, 0.001)
        assertEquals(65.0, trend.avgFatG!!, 0.001)
        assertEquals(25.0, trend.avgFiberG!!, 0.001)
        assertEquals(2, trend.fiberDaysWithData)
    }

    @Test
    fun `macro split uses 4 4 9 and sums to 100`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 995L, kcal = 2000.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertNotNull(trend.macroSplit)
        val split = trend.macroSplit!!
        // 100g * 4 = 400 kcal
        // 200g * 4 = 800 kcal
        // 50g * 9 = 450 kcal
        // Total macro kcal = 1650 kcal
        assertEquals((400.0 / 1650.0) * 100.0, split.proteinPct, 0.001)
        assertEquals((800.0 / 1650.0) * 100.0, split.carbsPct, 0.001)
        assertEquals((450.0 / 1650.0) * 100.0, split.fatPct, 0.001)
        assertEquals(100.0, split.proteinPct + split.carbsPct + split.fatPct, 1e-9)
    }

    @Test
    fun `macro split is null when macro kcal sums to zero`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 995L, kcal = 50.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, fiberG = null, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(1, trend.loggedDays)
        assertNull(trend.macroSplit)
    }

    @Test
    fun `macro split doubles sum to 100 within epsilon`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 993L, kcal = 1950.0, proteinG = 137.3, carbsG = 189.7, fatG = 53.4, fiberG = 24.1, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 994L, kcal = 2120.0, proteinG = 142.1, carbsG = 221.8, fatG = 61.2, fiberG = 29.5, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 998L, kcal = 1880.0, proteinG = 125.4, carbsG = 175.2, fatG = 48.9, fiberG = 18.2, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertNotNull(trend.macroSplit)
        val split = trend.macroSplit!!
        val sum = split.proteinPct + split.carbsPct + split.fatPct
        assertTrue("Sum $sum deviates from 100.0 by more than 1e-9", abs(sum - 100.0) < 1e-9)
    }

    @Test
    fun `series ordered oldest to newest with min and max`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 998L, kcal = 2500.0, proteinG = 150.0, carbsG = 250.0, fatG = 75.0, fiberG = 30.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 993L, kcal = 1800.0, proteinG = 110.0, carbsG = 190.0, fatG = 55.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 995L, kcal = 2100.0, proteinG = 130.0, carbsG = 210.0, fatG = 65.0, fiberG = 25.0, unresolvedEntries = 0)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        val expectedDates = (993L..999L).toList()
        assertEquals(expectedDates, trend.series.map { it.epochDay })
        assertEquals(1800.0, trend.minKcal!!, 0.001)
        assertEquals(2500.0, trend.maxKcal!!, 0.001)
    }

    @Test
    fun `target delta signed and days above counted`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 993L, kcal = 1900.0, proteinG = 120.0, carbsG = 200.0, fatG = 60.0, fiberG = 20.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 994L, kcal = 2200.0, proteinG = 140.0, carbsG = 220.0, fatG = 70.0, fiberG = 25.0, unresolvedEntries = 0),
            DailyNutritionTotals(epochDay = 995L, kcal = 2400.0, proteinG = 150.0, carbsG = 240.0, fatG = 75.0, fiberG = 30.0, unresolvedEntries = 0)
        )
        // Average kcal = 2166.666... -> rounds to 2167

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today,
            targetKcal = 2000
        )

        // 2167 - 2000 = +167
        assertEquals(167, trend.targetDeltaKcal)
        // 2200 and 2400 are strictly > 2000 -> 2 days
        assertEquals(2, trend.daysAboveTarget)
    }

    @Test
    fun `target delta null when target or logged missing`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 993L, kcal = 1900.0, proteinG = 120.0, carbsG = 200.0, fatG = 60.0, fiberG = 20.0, unresolvedEntries = 0)
        )

        val noTargetTrend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today,
            targetKcal = null
        )
        assertNull(noTargetTrend.targetDeltaKcal)
        assertEquals(0, noTargetTrend.daysAboveTarget)

        val noLoggedTrend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = emptyList(),
            windowDays = 7,
            todayEpochDay = today,
            targetKcal = 2000
        )
        assertNull(noLoggedTrend.targetDeltaKcal)
        assertEquals(0, noLoggedTrend.daysAboveTarget)
    }

    @Test
    fun `unresolved entry count sums across window days`() {
        val entries = listOf(
            DailyNutritionTotals(epochDay = 990L, kcal = 2000.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 10),
            DailyNutritionTotals(epochDay = 993L, kcal = 2000.0, proteinG = 100.0, carbsG = 200.0, fatG = 50.0, fiberG = 20.0, unresolvedEntries = 2),
            DailyNutritionTotals(epochDay = 994L, kcal = 1800.0, proteinG = 90.0, carbsG = 180.0, fatG = 45.0, fiberG = 15.0, unresolvedEntries = 3),
            DailyNutritionTotals(epochDay = 1000L, kcal = 2200.0, proteinG = 110.0, carbsG = 210.0, fatG = 55.0, fiberG = 22.0, unresolvedEntries = 5)
        )

        val trend = NutritionTrendCalculator.computeNutritionTrend(
            dailyTotals = entries,
            windowDays = 7,
            todayEpochDay = today
        )

        assertEquals(5, trend.unresolvedEntryCount)
    }
}
