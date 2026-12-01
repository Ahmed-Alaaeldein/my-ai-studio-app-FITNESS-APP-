package com.example.recipes.domain

import com.example.foods.data.FoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipePickerLogicTest {

    private fun food(id: String, name: String) = FoodEntity(
        id = id,
        description = name,
        category = "General",
        source = "USDA"
    )

    @Test
    fun excludesSelfFoodIdFromPickerCandidates() {
        val candidates = listOf(
            food("CUSTOM:self", "My Chili"),
            food("usda_beans", "Kidney Beans"),
            food("usda_tomato", "Tomatoes")
        )

        val filtered = filterPickerFoods(
            candidates = candidates,
            alreadyAddedIds = emptySet(),
            selfFoodId = "CUSTOM:self"
        )

        assertEquals(listOf("usda_beans", "usda_tomato"), filtered.map { it.id })
        assertFalse(canAddRecipeIngredient("CUSTOM:self", emptySet(), "CUSTOM:self"))
        assertTrue(canAddRecipeIngredient("usda_beans", emptySet(), "CUSTOM:self"))
    }

    @Test
    fun excludesAlreadyAddedIngredientsFromPicker() {
        val candidates = listOf(
            food("usda_oats", "Rolled Oats"),
            food("usda_milk", "Whole Milk"),
            food("CUSTOM:honey", "Raw Honey")
        )
        val added = setOf("usda_oats", "CUSTOM:honey")

        val filtered = filterPickerFoods(
            candidates = candidates,
            alreadyAddedIds = added,
            selfFoodId = null
        )

        assertEquals(listOf("usda_milk"), filtered.map { it.id })
        assertFalse(canAddRecipeIngredient("usda_oats", added, null))
        assertTrue(canAddRecipeIngredient("usda_milk", added, null))
    }

    @Test
    fun blocksAddingPastFortyIngredientLimit() {
        val fullSet = (1..MAX_RECIPE_INGREDIENTS).map { "usda_$it" }.toSet()
        val underLimitSet = (1 until MAX_RECIPE_INGREDIENTS).map { "usda_$it" }.toSet()

        assertTrue(isRecipeIngredientLimitReached(MAX_RECIPE_INGREDIENTS))
        assertFalse(isRecipeIngredientLimitReached(MAX_RECIPE_INGREDIENTS - 1))
        assertFalse(canAddRecipeIngredient("usda_new", fullSet, null))
        assertTrue(canAddRecipeIngredient("usda_new", underLimitSet, null))
    }
}
