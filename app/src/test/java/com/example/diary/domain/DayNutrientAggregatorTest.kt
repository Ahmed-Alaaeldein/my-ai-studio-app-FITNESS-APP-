package com.example.diary.domain

import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.NutrientEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayNutrientAggregatorTest {

    private val tolerance = 0.01

    private val sampleNutrients = listOf(
        NutrientEntity(
            key = "energy_kcal",
            name = "Energy",
            unit = "kcal",
            group = "General",
            displayOrder = 1,
            hasData = true
        ),
        NutrientEntity(
            key = "protein_g",
            name = "Protein",
            unit = "g",
            group = "General",
            displayOrder = 2,
            hasData = true
        ),
        NutrientEntity(
            key = "vitamin_c_mg",
            name = "Vitamin C",
            unit = "mg",
            group = "Vitamins",
            displayOrder = 10,
            hasData = true
        ),
        NutrientEntity(
            key = "vitamin_d_ug",
            name = "Vitamin D",
            unit = "ug",
            group = "Vitamins",
            displayOrder = 11,
            hasData = true
        ),
        NutrientEntity(
            key = "calcium_mg",
            name = "Calcium",
            unit = "mg",
            group = "Minerals",
            displayOrder = 20,
            hasData = true
        )
    )

    private val foodEgg = FoodEntity(
        id = "food_egg",
        description = "Egg, whole, raw",
        category = "Dairy and Egg Products",
        source = "USDA_SR_LEGACY"
    )

    private val foodChicken = FoodEntity(
        id = "food_chicken",
        description = "Chicken breast, grilled",
        category = "Poultry Products",
        source = "USDA_SR_LEGACY"
    )

    private val existingFoods = mapOf(
        foodEgg.id to foodEgg,
        foodChicken.id to foodChicken
    )

    private fun createDiaryEntry(
        id: Long,
        foodId: String,
        foodName: String,
        grams: Double,
        servingAmount: Double = 1.0,
        servingLabel: String = "serving"
    ) = DiaryEntryEntity(
        id = id,
        date = LocalDate.of(2026, 10, 27).toEpochDay(),
        meal = "BREAKFAST",
        foodId = foodId,
        foodName = foodName,
        servingAmount = servingAmount,
        servingLabel = servingLabel,
        grams = grams
    )

    @Test
    fun emptyDay_returnsEmptyResult() {
        val result = aggregateDayNutrients(
            entries = emptyList(),
            existingFoods = existingFoods,
            amountsByFood = emptyList(),
            nutrients = sampleNutrients
        )
        assertTrue(result.categories.isEmpty())
        assertEquals(0, result.totalAvailableEntriesCount)
        assertEquals(0, result.orphanEntriesCount)
    }

    @Test
    fun twoFoods_bothReportingNutrient_sumsContributions() {
        // Egg (100g, 13g protein per 100g -> 13.0g)
        // Chicken (200g, 30g protein per 100g -> 60.0g)
        // Total protein = 73.0g, coverage = 2 of 2
        val entries = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 100.0),
            createDiaryEntry(2, foodChicken.id, foodChicken.description, 200.0)
        )
        val amounts = listOf(
            FoodNutrientAmount(foodEgg.id, "protein_g", 13.0),
            FoodNutrientAmount(foodChicken.id, "protein_g", 30.0)
        )

        val result = aggregateDayNutrients(entries, existingFoods, amounts, sampleNutrients)
        assertEquals(1, result.categories.size)
        assertEquals("General", result.categories[0].group)

        val protein = result.categories[0].nutrients.first { it.nutrientKey == "protein_g" }
        assertEquals(73.0, protein.totalAmount, tolerance)
        assertEquals(2, protein.reportingEntriesCount)
        assertEquals(2, protein.totalAvailableEntriesCount)
        assertEquals(2, protein.contributions.size)
    }

    @Test
    fun onlyOneReporting_coverageOneOfTwo_andNoDataList() {
        // Egg has Vitamin C (0 mg/100g -> not in DB or null)
        // Orange/Chicken has Vitamin C (50 mg/100g in 100g = 50 mg)
        val entries = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 100.0),
            createDiaryEntry(2, foodChicken.id, foodChicken.description, 100.0)
        )
        val amounts = listOf(
            FoodNutrientAmount(foodChicken.id, "vitamin_c_mg", 50.0)
            // egg does NOT report vitamin_c_mg
        )

        val result = aggregateDayNutrients(entries, existingFoods, amounts, sampleNutrients)
        val vitCategory = result.categories.first { it.group == "Vitamins" }
        val vitC = vitCategory.nutrients.first { it.nutrientKey == "vitamin_c_mg" }

        assertEquals(50.0, vitC.totalAmount, tolerance)
        assertEquals(1, vitC.reportingEntriesCount)
        assertEquals(2, vitC.totalAvailableEntriesCount)
        assertEquals(1, vitC.contributions.size)
        assertEquals(listOf(foodEgg.description), vitC.noDataFoodNames)
    }

    @Test
    fun noneReporting_nutrientAbsentFromList() {
        val entries = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 100.0)
        )
        // Only reports energy_kcal; vitamin_d and calcium not reported
        val amounts = listOf(
            FoodNutrientAmount(foodEgg.id, "energy_kcal", 143.0)
        )

        val result = aggregateDayNutrients(entries, existingFoods, amounts, sampleNutrients)
        val allKeys = result.categories.flatMap { it.nutrients }.map { it.nutrientKey }

        assertTrue(allKeys.contains("energy_kcal"))
        assertFalse(allKeys.contains("vitamin_d_ug"))
        assertFalse(allKeys.contains("calcium_mg"))
    }

    @Test
    fun sameFoodLoggedTwice_contributionsSummedAndListedTwice() {
        val entries = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 50.0), // 0.5 * 10 = 5g
            createDiaryEntry(2, foodEgg.id, foodEgg.description, 100.0) // 1.0 * 10 = 10g
        )
        val amounts = listOf(
            FoodNutrientAmount(foodEgg.id, "protein_g", 10.0)
        )

        val result = aggregateDayNutrients(entries, existingFoods, amounts, sampleNutrients)
        val protein = result.categories.first().nutrients.first()

        assertEquals(15.0, protein.totalAmount, tolerance)
        assertEquals(2, protein.reportingEntriesCount)
        assertEquals(2, protein.totalAvailableEntriesCount)
        assertEquals(2, protein.contributions.size)
    }

    @Test
    fun orphanedEntry_excludedFromTotals_andCountedSeparately() {
        // food_orphan does NOT exist in existingFoods map
        val entries = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 100.0),
            createDiaryEntry(2, "food_orphan", "Old Sample Food", 100.0)
        )
        val amounts = listOf(
            FoodNutrientAmount(foodEgg.id, "protein_g", 13.0),
            FoodNutrientAmount("food_orphan", "protein_g", 25.0)
        )

        val result = aggregateDayNutrients(entries, existingFoods, amounts, sampleNutrients)
        assertEquals(1, result.totalAvailableEntriesCount)
        assertEquals(1, result.orphanEntriesCount)

        val protein = result.categories.first().nutrients.first()
        // Must exclude orphan food from total
        assertEquals(13.0, protein.totalAmount, tolerance)
        assertEquals(1, protein.reportingEntriesCount)
        assertEquals(1, protein.totalAvailableEntriesCount)
    }

    @Test
    fun newFoodAdded_changesResult() {
        val entries1 = listOf(
            createDiaryEntry(1, foodEgg.id, foodEgg.description, 100.0)
        )
        val amounts1 = listOf(
            FoodNutrientAmount(foodEgg.id, "protein_g", 13.0)
        )

        val result1 = aggregateDayNutrients(entries1, existingFoods, amounts1, sampleNutrients)
        val protein1 = result1.categories.first().nutrients.first { it.nutrientKey == "protein_g" }
        assertEquals(13.0, protein1.totalAmount, tolerance)

        // Add chicken
        val entries2 = entries1 + createDiaryEntry(2, foodChicken.id, foodChicken.description, 100.0)
        val amounts2 = amounts1 + FoodNutrientAmount(foodChicken.id, "protein_g", 30.0)

        val result2 = aggregateDayNutrients(entries2, existingFoods, amounts2, sampleNutrients)
        val protein2 = result2.categories.first().nutrients.first { it.nutrientKey == "protein_g" }
        assertEquals(43.0, protein2.totalAmount, tolerance)
        assertEquals(2, protein2.reportingEntriesCount)
    }
}
