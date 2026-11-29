package com.example.nutritiontrend.domain

import kotlin.math.roundToInt

object NutritionTrendCalculator {

    private const val KCAL_PER_G_PROTEIN = 4.0
    private const val KCAL_PER_G_CARBS = 4.0
    private const val KCAL_PER_G_FAT = 9.0

    /**
     * Computes nutrition trends for a window of [windowDays] complete days ending yesterday ([todayEpochDay] - 1).
     *
     * Window: [[todayEpochDay] - [windowDays], [todayEpochDay] - 1] inclusive.
     * Today ([todayEpochDay]) and future-dated entries are excluded.
     *
     * @param dailyTotals Raw daily nutrition totals from repository.
     * @param windowDays Number of days in the window (e.g. 7 or 30).
     * @param todayEpochDay The current day as an epoch day number.
     * @param targetKcal Optional daily calorie target in kilocalories.
     * @return Aggregated [NutritionTrend].
     */
    fun computeNutritionTrend(
        dailyTotals: List<DailyNutritionTotals>,
        windowDays: Int,
        todayEpochDay: Long,
        targetKcal: Int? = null
    ): NutritionTrend {
        require(windowDays > 0) { "windowDays must be greater than 0: $windowDays" }

        val endEpochDay = todayEpochDay - 1L
        val startEpochDay = todayEpochDay - windowDays.toLong()

        // Filter and aggregate entries that fall strictly within [startEpochDay, endEpochDay]
        val totalsByDay = mutableMapOf<Long, DailyNutritionTotals>()
        var unresolvedEntryCount = 0

        for (item in dailyTotals) {
            if (item.epochDay in startEpochDay..endEpochDay) {
                unresolvedEntryCount += item.unresolvedEntries
                val existing = totalsByDay[item.epochDay]
                if (existing == null) {
                    totalsByDay[item.epochDay] = item
                } else {
                    totalsByDay[item.epochDay] = DailyNutritionTotals(
                        epochDay = item.epochDay,
                        kcal = existing.kcal + item.kcal,
                        proteinG = existing.proteinG + item.proteinG,
                        carbsG = existing.carbsG + item.carbsG,
                        fatG = existing.fatG + item.fatG,
                        fiberG = when {
                            existing.fiberG != null && item.fiberG != null -> existing.fiberG + item.fiberG
                            existing.fiberG != null -> existing.fiberG
                            else -> item.fiberG
                        },
                        unresolvedEntries = existing.unresolvedEntries + item.unresolvedEntries
                    )
                }
            }
        }

        // A logged day is a day inside the window whose total calories > 0
        val loggedEntries = totalsByDay.values.filter { it.kcal > 0.0 }
        val loggedDays = loggedEntries.size

        val avgKcal: Double?
        val avgProteinG: Double?
        val avgCarbsG: Double?
        val avgFatG: Double?
        val minKcal: Double?
        val maxKcal: Double?
        val macroSplit: MacroSplitPercent?

        if (loggedDays > 0) {
            val countD = loggedDays.toDouble()
            val cal = loggedEntries.sumOf { it.kcal } / countD
            val pro = loggedEntries.sumOf { it.proteinG } / countD
            val carb = loggedEntries.sumOf { it.carbsG } / countD
            val fat = loggedEntries.sumOf { it.fatG } / countD

            avgKcal = cal
            avgProteinG = pro
            avgCarbsG = carb
            avgFatG = fat
            minKcal = loggedEntries.minOf { it.kcal }
            maxKcal = loggedEntries.maxOf { it.kcal }

            val proteinKcal = pro * KCAL_PER_G_PROTEIN
            val carbsKcal = carb * KCAL_PER_G_CARBS
            val fatKcal = fat * KCAL_PER_G_FAT
            val totalMacroKcal = proteinKcal + carbsKcal + fatKcal

            macroSplit = if (totalMacroKcal > 0.0) {
                MacroSplitPercent(
                    proteinPct = (proteinKcal / totalMacroKcal) * 100.0,
                    carbsPct = (carbsKcal / totalMacroKcal) * 100.0,
                    fatPct = (fatKcal / totalMacroKcal) * 100.0
                )
            } else {
                null
            }
        } else {
            avgKcal = null
            avgProteinG = null
            avgCarbsG = null
            avgFatG = null
            minKcal = null
            maxKcal = null
            macroSplit = null
        }

        // Fiber coverage: count of logged days where at least one food reported fiber data
        val loggedDaysWithFiber = loggedEntries.filter { it.fiberG != null }
        val fiberDaysWithData = loggedDaysWithFiber.size
        val avgFiberG = if (fiberDaysWithData > 0) {
            loggedDaysWithFiber.sumOf { it.fiberG!! } / fiberDaysWithData.toDouble()
        } else {
            null
        }

        // Series: exactly windowDays points in date order, null on unlogged days
        val series = (startEpochDay..endEpochDay).map { epochDay ->
            val dayTotals = totalsByDay[epochDay]
            val kcal = if (dayTotals != null && dayTotals.kcal > 0.0) dayTotals.kcal else null
            NutritionTrendSeriesPoint(epochDay = epochDay, kcal = kcal)
        }

        // Target comparison
        val targetDeltaKcal = if (avgKcal != null && targetKcal != null) {
            avgKcal.roundToInt() - targetKcal
        } else {
            null
        }

        val daysAboveTarget = if (targetKcal != null) {
            loggedEntries.count { it.kcal > targetKcal.toDouble() }
        } else {
            0
        }

        return NutritionTrend(
            windowDays = windowDays,
            startEpochDay = startEpochDay,
            endEpochDay = endEpochDay,
            loggedDays = loggedDays,
            avgKcal = avgKcal,
            avgProteinG = avgProteinG,
            avgCarbsG = avgCarbsG,
            avgFatG = avgFatG,
            avgFiberG = avgFiberG,
            fiberDaysWithData = fiberDaysWithData,
            macroSplit = macroSplit,
            series = series,
            minKcal = minKcal,
            maxKcal = maxKcal,
            targetDeltaKcal = targetDeltaKcal,
            daysAboveTarget = daysAboveTarget,
            unresolvedEntryCount = unresolvedEntryCount
        )
    }
}
