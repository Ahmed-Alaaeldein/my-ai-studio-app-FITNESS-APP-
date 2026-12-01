package com.example.recipes.domain

import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import com.example.customfoods.domain.PORTION_LABEL_ONE_SERVING
import java.math.BigDecimal
import java.math.RoundingMode

const val RECIPE_CATEGORY = "Recipe"
const val RECIPE_PORTION_LABEL_ONE_SERVING = PORTION_LABEL_ONE_SERVING

data class RecipeIngredientCalculationInput(
    val foodId: String,
    val grams: Double,
    val nutrientsPer100g: Map<String, Double>
)

data class RecipeCalculationResult(
    val totalWeightG: Double,
    val servingGrams: Double,
    val nutrientsPer100g: Map<String, Double>,
    val perServingMacros: Map<String, Double>
) {
    val energyKcalPerServing: Double get() = perServingMacros[NUTRIENT_KEY_ENERGY_KCAL] ?: 0.0
    val proteinGPerServing: Double get() = perServingMacros[NUTRIENT_KEY_PROTEIN_G] ?: 0.0
    val carbsGPerServing: Double get() = perServingMacros[NUTRIENT_KEY_CARBS_G] ?: 0.0
    val fatGPerServing: Double get() = perServingMacros[NUTRIENT_KEY_FAT_G] ?: 0.0
}

fun roundToFourDecimals(value: Double): Double {
    if (!value.isFinite()) return 0.0
    return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).toDouble()
}

fun calculateRecipeNutrients(
    ingredients: List<RecipeIngredientCalculationInput>,
    servings: Int,
    cookedWeightG: Double? = null
): RecipeCalculationResult {
    val sumOfGrams = ingredients.sumOf { ingredient ->
        if (ingredient.grams.isFinite() && ingredient.grams > 0.0) ingredient.grams else 0.0
    }
    val effectiveTotalWeight = cookedWeightG ?: sumOfGrams

    if (!effectiveTotalWeight.isFinite() || effectiveTotalWeight <= 0.0) {
        return RecipeCalculationResult(
            totalWeightG = 0.0,
            servingGrams = 0.0,
            nutrientsPer100g = emptyMap(),
            perServingMacros = emptyMap()
        )
    }

    val totalsByKey = linkedMapOf<String, Double>()
    for (ingredient in ingredients) {
        if (!ingredient.grams.isFinite() || ingredient.grams <= 0.0) continue
        for ((key, amountPer100g) in ingredient.nutrientsPer100g) {
            if (!amountPer100g.isFinite() || amountPer100g < 0.0) continue
            val contributed = ingredient.grams * (amountPer100g / 100.0)
            totalsByKey[key] = (totalsByKey[key] ?: 0.0) + contributed
        }
    }

    val roundedTotalWeight = roundToFourDecimals(effectiveTotalWeight)
    val per100gMap = totalsByKey.mapValues { (_, totalAmount) ->
        roundToFourDecimals((totalAmount / effectiveTotalWeight) * 100.0)
    }
    val servingGrams = if (servings > 0) {
        roundToFourDecimals(effectiveTotalWeight / servings)
    } else {
        0.0
    }

    val macroKeys = listOf(
        NUTRIENT_KEY_ENERGY_KCAL,
        NUTRIENT_KEY_PROTEIN_G,
        NUTRIENT_KEY_CARBS_G,
        NUTRIENT_KEY_FAT_G
    )
    val perServingMacros = macroKeys.associateWith { key ->
        val per100 = per100gMap[key] ?: 0.0
        roundToFourDecimals((per100 * servingGrams) / 100.0)
    }

    return RecipeCalculationResult(
        totalWeightG = roundedTotalWeight,
        servingGrams = servingGrams,
        nutrientsPer100g = per100gMap,
        perServingMacros = perServingMacros
    )
}
