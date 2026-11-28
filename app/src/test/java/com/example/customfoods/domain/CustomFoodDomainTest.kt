package com.example.customfoods.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomFoodDomainTest {

    @Test
    fun isCustomId_identifiesCustomPrefix() {
        assertTrue(isCustomId("CUSTOM:12345"))
        assertTrue(isCustomId("CUSTOM:abc-xyz"))
        assertFalse(isCustomId("01009"))
        assertFalse(isCustomId("CUSTOM"))
        assertFalse(isCustomId(""))
    }

    @Test
    fun per100g_handComputedFixtures() {
        assertEquals(400.0, per100g(120.0, 30.0), 0.001)
        assertEquals(2.0, per100g(5.0, 250.0), 0.001)
        assertEquals(50.0, per100g(25.0, 50.0), 0.001)
        assertEquals(40.0, per100g(12.0, 30.0), 0.001)
        assertEquals(0.0, per100g(0.0, 100.0), 0.001)
        assertEquals(0.0, per100g(10.0, 0.0), 0.001)
        assertEquals(0.0, per100g(10.0, -10.0), 0.001)
        assertEquals(0.0, per100g(-5.0, 100.0), 0.001)
    }

    @Test
    fun energyFromMacros_handComputedFixtures() {
        // null protein/fat and carbs 20 = 80.0
        assertEquals(80.0, energyFromMacros(proteinG = null, carbsG = 20.0, fatG = null), 0.001)

        // 10g P, 20g C, 5g F = (10 * 4) + (20 * 4) + (5 * 9) = 40 + 80 + 45 = 165.0
        assertEquals(165.0, energyFromMacros(proteinG = 10.0, carbsG = 20.0, fatG = 5.0), 0.001)

        // 100g pure fat = 900.0
        assertEquals(900.0, energyFromMacros(proteinG = 0.0, carbsG = 0.0, fatG = 100.0), 0.001)

        // 25g pure protein = 100.0
        assertEquals(100.0, energyFromMacros(proteinG = 25.0, carbsG = 0.0, fatG = 0.0), 0.001)

        // All zero / null
        assertEquals(0.0, energyFromMacros(proteinG = null, carbsG = null, fatG = null), 0.001)
    }

    @Test
    fun matchesCustomSearch_matchesTokensAndCategory() {
        assertTrue(matchesCustomSearch("Protein Powder", "Supplements", "protein"))
        assertTrue(matchesCustomSearch("Protein Powder", "Supplements", "POWDER"))
        assertTrue(matchesCustomSearch("Protein Powder", "Supplements", "supp"))
        assertTrue(matchesCustomSearch("Protein Powder", "Supplements", "protein supp"))
        assertFalse(matchesCustomSearch("Protein Powder", "Supplements", "banana"))
        assertTrue(matchesCustomSearch("Protein Powder", "Supplements", ""))
    }

    @Test
    fun validateCustomFood_validDraft() {
        val draft = CustomFoodDraft(
            name = "High Protein Oats",
            category = "Custom",
            servingGrams = 80.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 300.0,
                "protein_g" to 20.0,
                "carbs_g" to 40.0,
                "fat_g" to 5.0
            ),
            portions = listOf(
                CustomPortionInput("1 bowl", 80.0),
                CustomPortionInput("1/2 bowl", 40.0)
            )
        )
        val result = validateCustomFood(draft)
        assertTrue(result.isValid)
        assertTrue(result.errors.isEmpty())
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun validateCustomFood_emptyName() {
        val draft = CustomFoodDraft(
            name = "   ",
            servingGrams = 100.0,
            enteredNutrients = mapOf("energy_kcal" to 100.0)
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.EMPTY_NAME))
    }

    @Test
    fun validateCustomFood_invalidServing() {
        val draftZero = CustomFoodDraft(
            name = "Food",
            servingGrams = 0.0,
            enteredNutrients = mapOf("energy_kcal" to 100.0)
        )
        val resultZero = validateCustomFood(draftZero)
        assertFalse(resultZero.isValid)
        assertTrue(resultZero.errors.contains(CustomFoodValidationError.INVALID_SERVING))

        val draftNegative = CustomFoodDraft(
            name = "Food",
            servingGrams = -50.0,
            enteredNutrients = mapOf("energy_kcal" to 100.0)
        )
        val resultNegative = validateCustomFood(draftNegative)
        assertFalse(resultNegative.isValid)
        assertTrue(resultNegative.errors.contains(CustomFoodValidationError.INVALID_SERVING))
        assertTrue(resultNegative.errors.contains(CustomFoodValidationError.NEGATIVE_VALUE))
    }

    @Test
    fun validateCustomFood_missingEnergy() {
        val draft = CustomFoodDraft(
            name = "Food",
            servingGrams = 100.0,
            enteredNutrients = emptyMap()
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.MISSING_ENERGY))
    }

    @Test
    fun validateCustomFood_negativeValues() {
        val draft = CustomFoodDraft(
            name = "Food",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 100.0,
                "protein_g" to -5.0
            ),
            portions = listOf(
                CustomPortionInput("serving", -10.0)
            )
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.NEGATIVE_VALUE))
    }

    @Test
    fun validateCustomFood_energyExceedsMaximum() {
        // 950 kcal for 100g serving is > 900
        val draft = CustomFoodDraft(
            name = "Super Dense Food",
            servingGrams = 100.0,
            enteredNutrients = mapOf("energy_kcal" to 950.0)
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.ENERGY_EXCEEDS_MAXIMUM))
    }

    @Test
    fun validateCustomFood_macrosExceed100g() {
        // 50g protein + 40g carbs + 25g fat = 115g per 100g
        val draft = CustomFoodDraft(
            name = "Impossible Macros",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 500.0,
                "protein_g" to 50.0,
                "carbs_g" to 40.0,
                "fat_g" to 25.0
            )
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.MACROS_EXCEED_100G))
    }

    @Test
    fun validateCustomFood_portionsValidation() {
        // Empty label & duplicate labels
        val draft = CustomFoodDraft(
            name = "Food",
            servingGrams = 100.0,
            enteredNutrients = mapOf("energy_kcal" to 100.0),
            portions = listOf(
                CustomPortionInput("  ", 50.0),
                CustomPortionInput("Cup", 120.0),
                CustomPortionInput("cup", 240.0)
            )
        )
        val result = validateCustomFood(draft)
        assertFalse(result.isValid)
        assertTrue(result.errors.contains(CustomFoodValidationError.INVALID_PORTION))
        assertTrue(result.errors.contains(CustomFoodValidationError.DUPLICATE_PORTION_LABEL))
    }

    @Test
    fun validateCustomFood_energyMismatchWarning() {
        // 10g P, 20g C, 5g F = 165 kcal.
        // Entered 250 kcal -> diff 85 / 250 = 34% > 25% -> emits warning
        val draftWithWarning = CustomFoodDraft(
            name = "Mismatch Food",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 250.0,
                "protein_g" to 10.0,
                "carbs_g" to 20.0,
                "fat_g" to 5.0
            )
        )
        val resultWithWarning = validateCustomFood(draftWithWarning)
        assertTrue(resultWithWarning.isValid) // Warnings do not block saving
        assertTrue(resultWithWarning.warnings.contains(CustomFoodValidationWarning.ENERGY_MACRO_MISMATCH))

        // Entered 170 kcal -> diff 5 / 170 = 2.9% <= 25% -> no warning
        val draftClose = CustomFoodDraft(
            name = "Matching Food",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 170.0,
                "protein_g" to 10.0,
                "carbs_g" to 20.0,
                "fat_g" to 5.0
            )
        )
        val resultClose = validateCustomFood(draftClose)
        assertTrue(resultClose.isValid)
        assertTrue(resultClose.warnings.isEmpty())

        // Entered 0 kcal (with invalid serving or edge case) -> no division by zero
        val draftZero = CustomFoodDraft(
            name = "Zero Energy",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 0.0,
                "protein_g" to 10.0,
                "carbs_g" to 20.0,
                "fat_g" to 5.0
            )
        )
        val resultZero = validateCustomFood(draftZero)
        assertTrue(resultZero.warnings.isEmpty()) // No division by zero crash or false warning
    }
}
