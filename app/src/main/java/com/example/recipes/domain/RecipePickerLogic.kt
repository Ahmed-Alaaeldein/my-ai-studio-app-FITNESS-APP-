package com.example.recipes.domain

import com.example.foods.data.FoodEntity

fun filterPickerFoods(
    candidates: List<FoodEntity>,
    alreadyAddedIds: Set<String>,
    selfFoodId: String? = null
): List<FoodEntity> {
    return candidates.filter { food ->
        food.id != selfFoodId && food.id !in alreadyAddedIds
    }
}

fun canAddRecipeIngredient(
    foodId: String,
    alreadyAddedIds: Set<String>,
    selfFoodId: String? = null
): Boolean {
    if (alreadyAddedIds.size >= MAX_RECIPE_INGREDIENTS) return false
    if (selfFoodId != null && foodId == selfFoodId) return false
    if (foodId in alreadyAddedIds) return false
    return true
}

fun isRecipeIngredientLimitReached(currentCount: Int): Boolean =
    currentCount >= MAX_RECIPE_INGREDIENTS
