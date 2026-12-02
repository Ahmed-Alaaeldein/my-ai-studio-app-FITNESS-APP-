package com.example.customfoods.domain

import kotlin.math.abs

const val CUSTOM_FOOD_ID_PREFIX = "CUSTOM:"
const val BUNDLED_FOOD_ID_PREFIX = "custom_bundled_"
const val NUTRIENT_KEY_ENERGY_KCAL = "energy_kcal"
const val NUTRIENT_KEY_PROTEIN_G = "protein_g"
const val NUTRIENT_KEY_CARBS_G = "carbs_g"
const val NUTRIENT_KEY_FAT_G = "fat_g"
const val MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G = 900.0
const val MAX_CUSTOM_FOOD_MACROS_G_PER_100G = 100.0

fun isCustomId(id: String): Boolean {
    return id.startsWith(CUSTOM_FOOD_ID_PREFIX) || id.startsWith(BUNDLED_FOOD_ID_PREFIX)
}

fun per100g(amount: Double, servingGrams: Double): Double {
    if (servingGrams <= 0.0 || amount < 0.0) return 0.0
    return (amount / servingGrams) * 100.0
}

fun energyFromMacros(
    proteinG: Double? = null,
    carbsG: Double? = null,
    fatG: Double? = null
): Double {
    val p = proteinG ?: 0.0
    val c = carbsG ?: 0.0
    val f = fatG ?: 0.0
    return (p * 4.0) + (c * 4.0) + (f * 9.0)
}

fun matchesCustomSearch(name: String, category: String, query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    val tokens = trimmed.lowercase().split("\\s+".toRegex()).filter { it.isNotEmpty() }
    val target = "${name.lowercase()} ${category.lowercase()}"
    return tokens.all { token -> target.contains(token) }
}

fun validateCustomFood(draft: CustomFoodDraft): CustomFoodValidationResult {
    val errors = mutableListOf<CustomFoodValidationError>()
    val warnings = mutableListOf<CustomFoodValidationWarning>()

    // 1. Food Name
    if (draft.name.trim().isEmpty()) {
        errors.add(CustomFoodValidationError.EMPTY_NAME)
    }

    // 2. Serving size validation
    if (draft.servingGrams <= 0.0) {
        errors.add(CustomFoodValidationError.INVALID_SERVING)
    }

    // 3. Negative values check
    val hasNegativeNutrient = draft.enteredNutrients.values.any { it < 0.0 }
    val hasNegativePortion = draft.portions.any { it.gramWeight < 0.0 }
    if (hasNegativeNutrient || hasNegativePortion || draft.servingGrams < 0.0) {
        errors.add(CustomFoodValidationError.NEGATIVE_VALUE)
    }

    // 4. Energy required
    val enteredEnergy = draft.enteredNutrients[NUTRIENT_KEY_ENERGY_KCAL]
    if (enteredEnergy == null || enteredEnergy < 0.0) {
        errors.add(CustomFoodValidationError.MISSING_ENERGY)
    }

    // Only perform per-100g conversions if servingGrams is valid (> 0)
    if (draft.servingGrams > 0.0) {
        // 5. Energy per 100g > 900
        if (enteredEnergy != null && enteredEnergy >= 0.0) {
            val energyPer100g = per100g(enteredEnergy, draft.servingGrams)
            if (energyPer100g > MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G) {
                errors.add(CustomFoodValidationError.ENERGY_EXCEEDS_MAXIMUM)
            }
        }

        // 6. Sum of macros per 100g > 100g
        val p = draft.enteredNutrients[NUTRIENT_KEY_PROTEIN_G] ?: 0.0
        val c = draft.enteredNutrients[NUTRIENT_KEY_CARBS_G] ?: 0.0
        val f = draft.enteredNutrients[NUTRIENT_KEY_FAT_G] ?: 0.0
        if (p >= 0.0 && c >= 0.0 && f >= 0.0) {
            val pPer100g = per100g(p, draft.servingGrams)
            val cPer100g = per100g(c, draft.servingGrams)
            val fPer100g = per100g(f, draft.servingGrams)
            if ((pPer100g + cPer100g + fPer100g) > MAX_CUSTOM_FOOD_MACROS_G_PER_100G) {
                errors.add(CustomFoodValidationError.MACROS_EXCEED_100G)
            }
        }
    }

    // 7. Portions validation
    val seenLabels = mutableSetOf<String>()
    var duplicatePortionFound = false
    var invalidPortionFound = false

    for (portion in draft.portions) {
        val trimmedLabel = portion.label.trim()
        if (trimmedLabel.isEmpty() || portion.gramWeight <= 0.0) {
            invalidPortionFound = true
        }
        val lowerLabel = trimmedLabel.lowercase()
        if (!seenLabels.add(lowerLabel) && trimmedLabel.isNotEmpty()) {
            duplicatePortionFound = true
        }
    }

    if (invalidPortionFound) {
        errors.add(CustomFoodValidationError.INVALID_PORTION)
    }
    if (duplicatePortionFound) {
        errors.add(CustomFoodValidationError.DUPLICATE_PORTION_LABEL)
    }

    // 8. Warning: Energy vs. macros mismatch (> 25% discrepancy)
    // Only check if energy > 0 and all three macros are entered
    val proteinEntered = draft.enteredNutrients[NUTRIENT_KEY_PROTEIN_G]
    val carbsEntered = draft.enteredNutrients[NUTRIENT_KEY_CARBS_G]
    val fatEntered = draft.enteredNutrients[NUTRIENT_KEY_FAT_G]

    if (enteredEnergy != null && enteredEnergy > 0.0 &&
        proteinEntered != null && proteinEntered >= 0.0 &&
        carbsEntered != null && carbsEntered >= 0.0 &&
        fatEntered != null && fatEntered >= 0.0
    ) {
        val calculatedEnergy = energyFromMacros(proteinEntered, carbsEntered, fatEntered)
        val diff = abs(enteredEnergy - calculatedEnergy)
        if ((diff / enteredEnergy) > 0.25) {
            warnings.add(CustomFoodValidationWarning.ENERGY_MACRO_MISMATCH)
        }
    }

    return CustomFoodValidationResult(errors = errors, warnings = warnings)
}
