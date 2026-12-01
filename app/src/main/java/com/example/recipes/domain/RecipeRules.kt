package com.example.recipes.domain

import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.validateCustomFood

const val MIN_RECIPE_INGREDIENTS = 1
const val MAX_RECIPE_INGREDIENTS = 40
const val MIN_INGREDIENT_GRAMS = 0.1
const val MAX_INGREDIENT_GRAMS = 10_000.0
const val MIN_RECIPE_SERVINGS = 1
const val MAX_RECIPE_SERVINGS = 100
const val MIN_COOKED_WEIGHT_G = 1.0
const val MAX_COOKED_WEIGHT_G = 50_000.0

data class RecipeRuleIngredient(
    val foodId: String,
    val grams: Double
)

sealed interface RecipeRuleValidationError {
    data object EmptyName : RecipeRuleValidationError
    data object EmptyIngredients : RecipeRuleValidationError
    data object TooManyIngredients : RecipeRuleValidationError
    data class InvalidIngredientGrams(val foodId: String, val grams: Double) : RecipeRuleValidationError
    data class InvalidServings(val servings: Int) : RecipeRuleValidationError
    data class InvalidCookedWeight(val cookedWeightG: Double) : RecipeRuleValidationError
    data class DuplicateIngredient(val foodId: String) : RecipeRuleValidationError
    data class SelfReferencingIngredient(val foodId: String) : RecipeRuleValidationError
}

fun validateRecipeDraft(
    name: String,
    ingredients: List<RecipeRuleIngredient>,
    servings: Int,
    cookedWeightG: Double? = null,
    selfFoodId: String? = null
): List<RecipeRuleValidationError> {
    val errors = mutableListOf<RecipeRuleValidationError>()

    val customNameCheck = validateCustomFood(
        CustomFoodDraft(
            name = name,
            servingGrams = 100.0,
            enteredNutrients = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 0.0)
        )
    )
    if (CustomFoodValidationError.EMPTY_NAME in customNameCheck.errors) {
        errors.add(RecipeRuleValidationError.EmptyName)
    }

    if (ingredients.size < MIN_RECIPE_INGREDIENTS) {
        errors.add(RecipeRuleValidationError.EmptyIngredients)
    } else if (ingredients.size > MAX_RECIPE_INGREDIENTS) {
        errors.add(RecipeRuleValidationError.TooManyIngredients)
    }

    val seenFoodIds = HashSet<String>()
    for (ingredient in ingredients) {
        if (!ingredient.grams.isFinite() ||
            ingredient.grams < MIN_INGREDIENT_GRAMS ||
            ingredient.grams > MAX_INGREDIENT_GRAMS
        ) {
            errors.add(RecipeRuleValidationError.InvalidIngredientGrams(ingredient.foodId, ingredient.grams))
        }
        if (selfFoodId != null && ingredient.foodId == selfFoodId) {
            errors.add(RecipeRuleValidationError.SelfReferencingIngredient(ingredient.foodId))
        }
        if (!seenFoodIds.add(ingredient.foodId)) {
            errors.add(RecipeRuleValidationError.DuplicateIngredient(ingredient.foodId))
        }
    }

    if (servings < MIN_RECIPE_SERVINGS || servings > MAX_RECIPE_SERVINGS) {
        errors.add(RecipeRuleValidationError.InvalidServings(servings))
    }

    if (cookedWeightG != null &&
        (!cookedWeightG.isFinite() ||
            cookedWeightG < MIN_COOKED_WEIGHT_G ||
            cookedWeightG > MAX_COOKED_WEIGHT_G)
    ) {
        errors.add(RecipeRuleValidationError.InvalidCookedWeight(cookedWeightG))
    }

    return errors
}
