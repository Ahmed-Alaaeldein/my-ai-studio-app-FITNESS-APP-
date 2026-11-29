package com.example.nutritiontrend.data

import com.example.diary.data.DiaryRepository
import com.example.diary.domain.aggregateDayMacros
import com.example.diary.domain.aggregateDayNutrients
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodsRepository
import com.example.nutritiontrend.domain.DailyNutritionTotals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface NutritionTrendRepository {
    /**
     * Loads aggregated daily nutrition totals for each day with diary entries in [[startEpochDay], [endEpochDay]].
     *
     * @return List containing exactly one [DailyNutritionTotals] per day that has diary entries, ordered by date ascending.
     */
    suspend fun loadDailyTotals(startEpochDay: Long, endEpochDay: Long): List<DailyNutritionTotals>
}

class DefaultNutritionTrendRepository(
    private val diaryRepository: DiaryRepository,
    private val foodsRepository: FoodsRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : NutritionTrendRepository {

    override suspend fun loadDailyTotals(startEpochDay: Long, endEpochDay: Long): List<DailyNutritionTotals> {
        if (startEpochDay > endEpochDay) return emptyList()

        return withContext(ioDispatcher) {
            val entries = diaryRepository.getEntriesInRange(startEpochDay, endEpochDay)
            if (entries.isEmpty()) return@withContext emptyList()

            val distinctFoodIds = entries.map { it.foodId }.distinct()

            val existingFoods = mutableMapOf<String, FoodEntity>()
            val macroMap = mutableMapOf<String, FoodMacros>()
            val amountsByFood = mutableListOf<FoodNutrientAmount>()

            for (chunk in distinctFoodIds.chunked(SQL_BIND_CHUNK_SIZE)) {
                existingFoods.putAll(foodsRepository.getFoodsByIds(chunk))
                macroMap.putAll(foodsRepository.getMacrosForFoodIds(chunk))
                amountsByFood.addAll(foodsRepository.getNutrientsForFoodIds(chunk))
            }

            val fiberNutrientList = foodsRepository.getAllReportableNutrients()
                .filter { it.key == FIBER_NUTRIENT_KEY }

            val entriesByDay = entries.groupBy { it.date }
            val result = ArrayList<DailyNutritionTotals>(entriesByDay.size)

            for (epochDay in entriesByDay.keys.sorted()) {
                val dayEntries = entriesByDay[epochDay].orEmpty()
                val availableEntries = dayEntries.filter { existingFoods.containsKey(it.foodId) }
                val fallbackOrphanCount = dayEntries.size - availableEntries.size

                val dayMacros = aggregateDayMacros(availableEntries, macroMap)

                val fiberResult = if (fiberNutrientList.isNotEmpty()) {
                    aggregateDayNutrients(
                        entries = dayEntries,
                        existingFoods = existingFoods,
                        amountsByFood = amountsByFood,
                        nutrients = fiberNutrientList
                    )
                } else {
                    null
                }

                val fiberAmount = fiberResult?.categories
                    ?.flatMap { it.nutrients }
                    ?.firstOrNull { it.nutrientKey == FIBER_NUTRIENT_KEY }
                    ?.totalAmount

                val orphanCount = fiberResult?.orphanEntriesCount ?: fallbackOrphanCount

                result.add(
                    DailyNutritionTotals(
                        epochDay = epochDay,
                        kcal = dayMacros.caloriesKcal,
                        proteinG = dayMacros.proteinG,
                        carbsG = dayMacros.carbsG,
                        fatG = dayMacros.fatG,
                        fiberG = fiberAmount,
                        unresolvedEntries = orphanCount
                    )
                )
            }

            result
        }
    }

    companion object {
        private const val SQL_BIND_CHUNK_SIZE = 500
        private const val FIBER_NUTRIENT_KEY = "fiber_g"
    }
}
