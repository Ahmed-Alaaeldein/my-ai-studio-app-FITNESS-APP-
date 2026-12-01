package com.example.recipes.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeRulesTest {

    @Test
    fun validRecipeDraftPassesValidation() {
        val errors = validateRecipeDraft(
            name = "Chicken Bowl",
            ingredients = listOf(
                RecipeRuleIngredient("usda_1", 150.0),
                RecipeRuleIngredient("CUSTOM:2", 200.0)
            ),
            servings = 2,
            cookedWeightG = 340.0,
            selfFoodId = "CUSTOM:recipe_1"
        )
        assertTrue(errors.isEmpty())
    }

    @Test
    fun emptyNameIsRejected() {
        val errors = validateRecipeDraft(
            name = "",
            ingredients = listOf(RecipeRuleIngredient("usda_1", 100.0)),
            servings = 1
        )
        assertEquals(listOf(RecipeRuleValidationError.EmptyName), errors)
    }

    @Test
    fun blankNameWithWhitespaceIsRejected() {
        val errors = validateRecipeDraft(
            name = "   \t\n ",
            ingredients = listOf(RecipeRuleIngredient("usda_1", 100.0)),
            servings = 1
        )
        assertEquals(listOf(RecipeRuleValidationError.EmptyName), errors)
    }

    @Test
    fun emptyIngredientsListIsRejected() {
        val errors = validateRecipeDraft(
            name = "Soup",
            ingredients = emptyList(),
            servings = 2
        )
        assertEquals(listOf(RecipeRuleValidationError.EmptyIngredients), errors)
    }

    @Test
    fun moreThanFortyIngredientsIsRejected() {
        val ingredients = (1..41).map { RecipeRuleIngredient("f_$it", 10.0) }
        val errors = validateRecipeDraft(
            name = "Big Pot",
            ingredients = ingredients,
            servings = 4
        )
        assertEquals(listOf(RecipeRuleValidationError.TooManyIngredients), errors)
    }

    @Test
    fun ingredientGramsBelowMinimumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Salad",
            ingredients = listOf(RecipeRuleIngredient("f1", 0.05)),
            servings = 1
        )
        assertTrue(errors.any { it is RecipeRuleValidationError.InvalidIngredientGrams })
    }

    @Test
    fun ingredientGramsAboveMaximumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Salad",
            ingredients = listOf(RecipeRuleIngredient("f1", 10_000.1)),
            servings = 1
        )
        assertTrue(errors.any { it is RecipeRuleValidationError.InvalidIngredientGrams })
    }

    @Test
    fun servingsBelowMinimumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Salad",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = 0
        )
        assertEquals(listOf(RecipeRuleValidationError.InvalidServings(0)), errors)
    }

    @Test
    fun servingsAboveMaximumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Salad",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = 101
        )
        assertEquals(listOf(RecipeRuleValidationError.InvalidServings(101)), errors)
    }

    @Test
    fun cookedWeightBelowMinimumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Reduction",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = 1,
            cookedWeightG = 0.9
        )
        assertEquals(listOf(RecipeRuleValidationError.InvalidCookedWeight(0.9)), errors)
    }

    @Test
    fun cookedWeightAboveMaximumIsRejected() {
        val errors = validateRecipeDraft(
            name = "Banquet",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = 1,
            cookedWeightG = 50_000.1
        )
        assertEquals(listOf(RecipeRuleValidationError.InvalidCookedWeight(50_000.1)), errors)
    }

    @Test
    fun duplicateIngredientFoodIdIsRejected() {
        val errors = validateRecipeDraft(
            name = "Oats",
            ingredients = listOf(
                RecipeRuleIngredient("usda_1", 50.0),
                RecipeRuleIngredient("usda_1", 30.0)
            ),
            servings = 1
        )
        assertEquals(listOf(RecipeRuleValidationError.DuplicateIngredient("usda_1")), errors)
    }

    @Test
    fun selfReferencingIngredientIsRejected() {
        val errors = validateRecipeDraft(
            name = "Recursive Stew",
            ingredients = listOf(RecipeRuleIngredient("CUSTOM:self_1", 100.0)),
            servings = 2,
            selfFoodId = "CUSTOM:self_1"
        )
        assertEquals(listOf(RecipeRuleValidationError.SelfReferencingIngredient("CUSTOM:self_1")), errors)
    }

    @Test
    fun boundaryGramsAcceptedAtLimits() {
        val minErrors = validateRecipeDraft(
            name = "Spice",
            ingredients = listOf(RecipeRuleIngredient("f1", MIN_INGREDIENT_GRAMS)),
            servings = 1
        )
        val maxErrors = validateRecipeDraft(
            name = "Bulk",
            ingredients = listOf(RecipeRuleIngredient("f1", MAX_INGREDIENT_GRAMS)),
            servings = 1
        )
        assertTrue(minErrors.isEmpty())
        assertTrue(maxErrors.isEmpty())
    }

    @Test
    fun boundaryServingsAcceptedAtLimits() {
        val minErrors = validateRecipeDraft(
            name = "Single",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = MIN_RECIPE_SERVINGS
        )
        val maxErrors = validateRecipeDraft(
            name = "Party",
            ingredients = listOf(RecipeRuleIngredient("f1", 100.0)),
            servings = MAX_RECIPE_SERVINGS
        )
        assertTrue(minErrors.isEmpty())
        assertTrue(maxErrors.isEmpty())
    }

    @Test
    fun boundaryCookedWeightAcceptedAtLimits() {
        val minErrors = validateRecipeDraft(
            name = "Tiny",
            ingredients = listOf(RecipeRuleIngredient("f1", 10.0)),
            servings = 1,
            cookedWeightG = MIN_COOKED_WEIGHT_G
        )
        val maxErrors = validateRecipeDraft(
            name = "Large",
            ingredients = listOf(RecipeRuleIngredient("f1", 10_000.0)),
            servings = 1,
            cookedWeightG = MAX_COOKED_WEIGHT_G
        )
        assertTrue(minErrors.isEmpty())
        assertTrue(maxErrors.isEmpty())
    }
}
