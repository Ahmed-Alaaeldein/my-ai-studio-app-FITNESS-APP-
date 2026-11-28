package com.example.diary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplementSubtotalsTest {

    @Test
    fun evaluateSupplementUl_belowUl_calculatesPercentageAndNotAbove() {
        // Magnesium UL is 350 mg for supplements. Subtotal: 300 mg (below UL)
        val result = evaluateSupplementUl(
            nutrientKey = "magnesium_mg",
            supplementSubtotal = 300.0,
            ulAmount = 350.0,
            ulScope = "supplement_only",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.BELOW_UL, result.status)
        assertEquals(300.0, result.subtotal, 0.001)
        assertNotNull(result.percentage)
        assertEquals(300.0 / 350.0 * 100.0, result.percentage!!, 0.01) // 85.71%
        assertFalse(result.isAboveUl)
    }

    @Test
    fun evaluateSupplementUl_aboveUl_calculatesPercentageAndFlagsAbove() {
        // Magnesium UL is 350 mg for supplements. Subtotal: 500 mg (above UL)
        val result = evaluateSupplementUl(
            nutrientKey = "magnesium_mg",
            supplementSubtotal = 500.0,
            ulAmount = 350.0,
            ulScope = "supplement_only",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.ABOVE_UL, result.status)
        assertEquals(500.0, result.subtotal, 0.001)
        assertNotNull(result.percentage)
        assertEquals(500.0 / 350.0 * 100.0, result.percentage!!, 0.01) // 142.86%
        assertTrue(result.isAboveUl)
    }

    @Test
    fun evaluateSupplementUl_noSupplements_returnsMutedStatusWithoutPercentage() {
        // User logged food only, no supplements
        val result = evaluateSupplementUl(
            nutrientKey = "magnesium_mg",
            supplementSubtotal = 0.0,
            ulAmount = 350.0,
            ulScope = "supplement_only",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.NO_SUPPLEMENTS, result.status)
        assertEquals(0.0, result.subtotal, 0.001)
        assertNull(result.percentage)
        assertFalse(result.isAboveUl)
    }

    @Test
    fun evaluateSupplementUl_customMax_returnsCustomMaxSubtotalOnlyWithoutPercentage() {
        // User set custom target max of 400 mg. Custom max applies to day total, not supplement-only
        val result = evaluateSupplementUl(
            nutrientKey = "magnesium_mg",
            supplementSubtotal = 500.0,
            ulAmount = 400.0,
            ulScope = "supplement_only",
            isDefaultMax = false
        )

        assertEquals(SupplementUlStatus.CUSTOM_MAX, result.status)
        assertEquals(500.0, result.subtotal, 0.001)
        assertNull(result.percentage)
        assertFalse(result.isAboveUl)
    }

    @Test
    fun evaluateSupplementUl_folateExemption_returnsFolateExemptWithoutPercentage() {
        // Folate UL (1000 µg) applies to synthetic folic acid only; exempt from percentage against total folate
        val result = evaluateSupplementUl(
            nutrientKey = "folate_ug",
            supplementSubtotal = 600.0,
            ulAmount = 1000.0,
            ulScope = "supplement_only",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.FOLATE_EXEMPT, result.status)
        assertEquals(600.0, result.subtotal, 0.001)
        assertNull(result.percentage)
        assertFalse(result.isAboveUl)
    }

    @Test
    fun evaluateSupplementUl_generalUl_returnsNotApplicable() {
        // Calcium or Vitamin C where UL applies to total intake (ulScope != "supplement_only")
        val result = evaluateSupplementUl(
            nutrientKey = "calcium_mg",
            supplementSubtotal = 500.0,
            ulAmount = 2500.0,
            ulScope = "all",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.NOT_APPLICABLE, result.status)
        assertNull(result.percentage)
        assertFalse(result.isAboveUl)
    }

    @Test
    fun calculateSupplementSubtotal_handComputedMagnesiumScenario() {
        // Food 1: Spinach (whole food) -> 150 mg magnesium
        // Food 2: Magnesium supplement -> 500 mg magnesium
        val contributions = listOf(
            FoodNutrientContribution(
                foodName = "Spinach, raw",
                loggedAmountDisplay = "2 cups (60 g)",
                contributionAmount = 150.0,
                foodId = "11457"
            ),
            FoodNutrientContribution(
                foodName = "Magnesium Glycinate",
                loggedAmountDisplay = "2 capsules (2 g)",
                contributionAmount = 500.0,
                foodId = "CUSTOM:mag-gly-1"
            )
        )

        val supplementFoodIds = setOf("CUSTOM:mag-gly-1")

        val subtotal = calculateSupplementSubtotal(contributions, supplementFoodIds)
        assertEquals(500.0, subtotal, 0.001)

        val totalAmount = contributions.sumOf { it.contributionAmount }
        assertEquals(650.0, totalAmount, 0.001)

        val eval = evaluateSupplementUl(
            nutrientKey = "magnesium_mg",
            supplementSubtotal = subtotal,
            ulAmount = 350.0,
            ulScope = "supplement_only",
            isDefaultMax = true
        )

        assertEquals(SupplementUlStatus.ABOVE_UL, eval.status)
        assertTrue(eval.isAboveUl)
        assertEquals(500.0 / 350.0 * 100.0, eval.percentage!!, 0.01) // 142.86%
    }
}
