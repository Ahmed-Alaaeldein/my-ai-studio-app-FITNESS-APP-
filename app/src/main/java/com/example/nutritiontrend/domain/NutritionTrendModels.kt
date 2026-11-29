package com.example.nutritiontrend.domain

/**
 * Aggregated nutrition totals for a single calendar day.
 *
 * @property epochDay The day as an epoch day number.
 * @property kcal Total energy in kilocalories from resolved foods.
 * @property proteinG Total protein in grams from resolved foods.
 * @property carbsG Total carbohydrates in grams from resolved foods.
 * @property fatG Total fat in grams from resolved foods.
 * @property fiberG Total dietary fiber in grams, or null if no logged food reported fiber.
 * @property unresolvedEntries Count of entries whose food could not be resolved.
 */
data class DailyNutritionTotals(
    val epochDay: Long,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double?,
    val unresolvedEntries: Int
)

/**
 * Macro split as percentages of calories from protein, carbohydrates, and fat.
 *
 * Energy conversion: 4 kcal/g protein, 4 kcal/g carbs, 9 kcal/g fat.
 * The percentages are normalized to sum to 100.0 over these three macros.
 */
data class MacroSplitPercent(
    val proteinPct: Double,
    val carbsPct: Double,
    val fatPct: Double
)

/**
 * A single daily point in the calorie trend series.
 *
 * @property epochDay The day as an epoch day number.
 * @property kcal Calorie total for the day, or null if the day was unlogged (to draw chart gaps).
 */
data class NutritionTrendSeriesPoint(
    val epochDay: Long,
    val kcal: Double?
)

/**
 * Aggregated nutrition trend over a specified window of complete days ending yesterday.
 *
 * @property windowDays Length of the window in days (e.g. 7 or 30).
 * @property startEpochDay First day of the window (today - windowDays).
 * @property endEpochDay Last day of the window (today - 1).
 * @property loggedDays Number of days in the window where total calories > 0.
 * @property avgKcal Average daily calories across logged days, or null if loggedDays == 0.
 * @property avgProteinG Average daily protein in grams across logged days, or null if loggedDays == 0.
 * @property avgCarbsG Average daily carbs in grams across logged days, or null if loggedDays == 0.
 * @property avgFatG Average daily fat in grams across logged days, or null if loggedDays == 0.
 * @property avgFiberG Average daily fiber in grams across days with fiber data, or null if fiberDaysWithData == 0.
 * @property fiberDaysWithData Number of logged days where at least one food reported fiber data.
 * @property macroSplit Calorie percentage breakdown across protein, carbs, and fat, or null if sum is 0.
 * @property series Exactly [windowDays] points in chronological order (startEpochDay to endEpochDay).
 * @property minKcal Minimum calories among logged days, or null if loggedDays == 0.
 * @property maxKcal Maximum calories among logged days, or null if loggedDays == 0.
 * @property targetDeltaKcal Difference between avgKcal (rounded to Int) and targetKcal, or null if either is missing.
 * @property daysAboveTarget Number of logged days where calories strictly exceeded targetKcal.
 * @property unresolvedEntryCount Total count of unresolvable food entries across the window.
 */
data class NutritionTrend(
    val windowDays: Int,
    val startEpochDay: Long,
    val endEpochDay: Long,
    val loggedDays: Int,
    val avgKcal: Double?,
    val avgProteinG: Double?,
    val avgCarbsG: Double?,
    val avgFatG: Double?,
    val avgFiberG: Double?,
    val fiberDaysWithData: Int,
    val macroSplit: MacroSplitPercent?,
    val series: List<NutritionTrendSeriesPoint>,
    val minKcal: Double?,
    val maxKcal: Double?,
    val targetDeltaKcal: Int?,
    val daysAboveTarget: Int,
    val unresolvedEntryCount: Int
)
