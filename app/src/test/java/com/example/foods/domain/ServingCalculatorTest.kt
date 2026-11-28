package com.example.foods.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServingCalculatorTest {

    @Test
    fun testNutrientAmountFor150g() {
        val per100gProtein = 20.0
        val grams = 150.0
        val calculated = ServingCalculator.nutrientAmount(per100g = per100gProtein, grams = grams)
        assertEquals(30.0, calculated, 0.0001)
    }

    @Test
    fun testNutrientAmountFor1g() {
        val per100gSodium = 500.0
        val grams = 1.0
        val calculated = ServingCalculator.nutrientAmount(per100g = per100gSodium, grams = grams)
        assertEquals(5.0, calculated, 0.0001)
    }

    @Test
    fun testUnitConversionFor3_5oz() {
        val amount = 3.5
        val grams = ServingCalculator.calculateGrams(amount = amount, unit = "oz")
        // 3.5 * 28.3495 = 99.22325
        assertEquals(99.22325, grams, 0.0001)
    }

    @Test
    fun testUnitConversionFor1CupPortion() {
        val amount = 2.0
        val cupGramWeight = 240.0 // 1 cup = 240g
        val grams = ServingCalculator.calculateGrams(
            amount = amount,
            unit = "1 cup",
            portionGramWeight = cupGramWeight
        )
        assertEquals(480.0, grams, 0.0001)
    }

    @Test
    fun testRoundingRulesForDisplay() {
        // Energy rounded to 0 decimals
        val energyDisplay = ServingCalculator.formatForDisplay("energy_kcal", 245.67)
        assertEquals("246", energyDisplay)

        val energyDisplayLow = ServingCalculator.formatForDisplay("energy_kcal", 180.2)
        assertEquals("180", energyDisplayLow)

        // Others rounded to 1 decimal place
        val proteinDisplay = ServingCalculator.formatForDisplay("protein_g", 15.46)
        assertEquals("15.5", proteinDisplay)

        val fiberDisplay = ServingCalculator.formatForDisplay("fiber_g", 3.12)
        assertEquals("3.1", fiberDisplay)
    }

    @Test
    fun testAmountValidation() {
        assertTrue(ServingCalculator.isValidAmount(0.1))
        assertTrue(ServingCalculator.isValidAmount(1.0))
        assertTrue(ServingCalculator.isValidAmount(150.5))
        assertFalse(ServingCalculator.isValidAmount(0.09))
        assertFalse(ServingCalculator.isValidAmount(0.0))
        assertFalse(ServingCalculator.isValidAmount(-5.0))
        assertFalse(ServingCalculator.isValidAmount(null))
        assertFalse(ServingCalculator.isValidAmount(Double.NaN))
    }
}
