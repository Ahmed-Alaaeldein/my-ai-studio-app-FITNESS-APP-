package com.example.recipes.domain

import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeCalculatorTest {

    @Test
    fun twoIngredientsWithDifferentKeysAreSummed() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "usda_oats",
                grams = 100.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 389.0,
                    NUTRIENT_KEY_PROTEIN_G to 16.9,
                    NUTRIENT_KEY_CARBS_G to 66.3,
                    NUTRIENT_KEY_FAT_G to 6.9
                )
            ),
            RecipeIngredientCalculationInput(
                foodId = "usda_milk",
                grams = 200.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 42.0,
                    NUTRIENT_KEY_PROTEIN_G to 3.4,
                    NUTRIENT_KEY_CARBS_G to 5.0,
                    NUTRIENT_KEY_FAT_G to 1.0,
                    "calcium_mg" to 125.0
                )
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 2)

        assertEquals(300.0, result.totalWeightG, 0.0001)
        assertEquals(150.0, result.servingGrams, 0.0001)
        // (389 + 84) / 300 * 100 = 157.6667
        assertEquals(157.6667, result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0001)
        // (16.9 + 6.8) / 300 * 100 = 7.9
        assertEquals(7.9, result.nutrientsPer100g.getValue(NUTRIENT_KEY_PROTEIN_G), 0.0001)
        // (66.3 + 10.0) / 300 * 100 = 25.4333
        assertEquals(25.4333, result.nutrientsPer100g.getValue(NUTRIENT_KEY_CARBS_G), 0.0001)
        // (6.9 + 2.0) / 300 * 100 = 2.9667
        assertEquals(2.9667, result.nutrientsPer100g.getValue(NUTRIENT_KEY_FAT_G), 0.0001)
        // 250 / 300 * 100 = 83.3333
        assertEquals(83.3333, result.nutrientsPer100g.getValue("calcium_mg"), 0.0001)
    }

    @Test
    fun cookedWeightOverridesSumOfGrams() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "rice",
                grams = 100.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 360.0,
                    NUTRIENT_KEY_CARBS_G to 80.0
                )
            ),
            RecipeIngredientCalculationInput(
                foodId = "water",
                grams = 200.0,
                nutrientsPer100g = emptyMap()
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 2, cookedWeightG = 240.0)

        assertEquals(240.0, result.totalWeightG, 0.0001)
        assertEquals(120.0, result.servingGrams, 0.0001)
        // 360 kcal total diluted across 240 g = 150 kcal/100 g
        assertEquals(150.0, result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0001)
        assertEquals(33.3333, result.nutrientsPer100g.getValue(NUTRIENT_KEY_CARBS_G), 0.0001)
    }

    @Test
    fun servingsSplitPortionWeightEvenly() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "beef",
                grams = 500.0,
                nutrientsPer100g = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 250.0)
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 4)

        assertEquals(500.0, result.totalWeightG, 0.0001)
        assertEquals(125.0, result.servingGrams, 0.0001)
        assertEquals(312.5, result.energyKcalPerServing, 0.0001)
    }

    @Test
    fun keyReportedByOnlyOneIngredientIsPreserved() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "a",
                grams = 100.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 100.0,
                    "vitamin_c_mg" to 60.0
                )
            ),
            RecipeIngredientCalculationInput(
                foodId = "b",
                grams = 100.0,
                nutrientsPer100g = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 200.0)
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 1)

        assertTrue(result.nutrientsPer100g.containsKey("vitamin_c_mg"))
        assertEquals(30.0, result.nutrientsPer100g.getValue("vitamin_c_mg"), 0.0001)
        assertFalse(result.nutrientsPer100g.containsKey("zinc_mg"))
    }

    @Test
    fun nutrientsPer100gAreRoundedToFourDecimals() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "a",
                grams = 100.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 100.0,
                    NUTRIENT_KEY_PROTEIN_G to 1.0
                )
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 3, cookedWeightG = 300.0)

        assertEquals(33.3333, result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0)
        assertEquals(0.3333, result.nutrientsPer100g.getValue(NUTRIENT_KEY_PROTEIN_G), 0.0)
    }

    @Test
    fun zeroTotalWeightReturnsZeroWithoutDividing() {
        val emptyResult = calculateRecipeNutrients(emptyList(), servings = 2)
        assertEquals(0.0, emptyResult.totalWeightG, 0.0)
        assertEquals(0.0, emptyResult.servingGrams, 0.0)
        assertTrue(emptyResult.nutrientsPer100g.isEmpty())
        assertEquals(0.0, emptyResult.energyKcalPerServing, 0.0)

        val zeroCooked = calculateRecipeNutrients(
            listOf(RecipeIngredientCalculationInput("a", 50.0, mapOf(NUTRIENT_KEY_ENERGY_KCAL to 100.0))),
            servings = 1,
            cookedWeightG = 0.0
        )
        assertEquals(0.0, zeroCooked.totalWeightG, 0.0)
        assertEquals(0.0, zeroCooked.servingGrams, 0.0)
        assertTrue(zeroCooked.nutrientsPer100g.isEmpty())
    }

    @Test
    fun verySmallGramsCalculateAccurately() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "spice",
                grams = 0.1,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 300.0,
                    "sodium_mg" to 120.0
                )
            ),
            RecipeIngredientCalculationInput(
                foodId = "base",
                grams = 99.9,
                nutrientsPer100g = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 100.0)
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 1)

        assertEquals(100.0, result.totalWeightG, 0.0001)
        assertEquals(100.2, result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0001)
        assertEquals(0.12, result.nutrientsPer100g.getValue("sodium_mg"), 0.0001)
    }

    @Test
    fun perServingMacrosMatchPer100gMultiplication() {
        val ingredients = listOf(
            RecipeIngredientCalculationInput(
                foodId = "chicken",
                grams = 150.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 165.0,
                    NUTRIENT_KEY_PROTEIN_G to 31.0,
                    NUTRIENT_KEY_CARBS_G to 0.0,
                    NUTRIENT_KEY_FAT_G to 3.6
                )
            ),
            RecipeIngredientCalculationInput(
                foodId = "rice",
                grams = 200.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 130.0,
                    NUTRIENT_KEY_PROTEIN_G to 2.7,
                    NUTRIENT_KEY_CARBS_G to 28.0,
                    NUTRIENT_KEY_FAT_G to 0.3
                )
            )
        )

        val result = calculateRecipeNutrients(ingredients, servings = 3)

        assertEquals(
            roundToFourDecimals(result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL) * result.servingGrams / 100.0),
            result.energyKcalPerServing,
            0.0001
        )
        assertEquals(
            roundToFourDecimals(result.nutrientsPer100g.getValue(NUTRIENT_KEY_PROTEIN_G) * result.servingGrams / 100.0),
            result.proteinGPerServing,
            0.0001
        )
        assertEquals(
            roundToFourDecimals(result.nutrientsPer100g.getValue(NUTRIENT_KEY_CARBS_G) * result.servingGrams / 100.0),
            result.carbsGPerServing,
            0.0001
        )
        assertEquals(
            roundToFourDecimals(result.nutrientsPer100g.getValue(NUTRIENT_KEY_FAT_G) * result.servingGrams / 100.0),
            result.fatGPerServing,
            0.0001
        )
    }

    @Test
    fun largeRecipeWithFortyIngredientsCalculates() {
        val ingredients = (1..40).map { idx ->
            RecipeIngredientCalculationInput(
                foodId = "food_$idx",
                grams = 25.0,
                nutrientsPer100g = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 100.0 + idx,
                    NUTRIENT_KEY_PROTEIN_G to 5.0
                )
            )
        }

        val result = calculateRecipeNutrients(ingredients, servings = 10)

        assertEquals(1000.0, result.totalWeightG, 0.0001)
        assertEquals(100.0, result.servingGrams, 0.0001)
        // Average energy = 100 + 20.5 = 120.5
        assertEquals(120.5, result.nutrientsPer100g.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0001)
        assertEquals(5.0, result.nutrientsPer100g.getValue(NUTRIENT_KEY_PROTEIN_G), 0.0001)
    }
}
