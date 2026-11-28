package com.example.routines.domain

import com.example.settings.domain.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineValidationTest {

    @Test
    fun validateRoutineName_emptyOrBlank_returnsEmptyName() {
        assertEquals(RoutineNameValidationResult.EmptyName, RoutineValidation.validateRoutineName("", emptyList()))
        assertEquals(RoutineNameValidationResult.EmptyName, RoutineValidation.validateRoutineName("   ", emptyList()))
    }

    @Test
    fun validateRoutineName_valid60Chars_returnsValidTrimmed() {
        val name60 = "A".repeat(60)
        val result = RoutineValidation.validateRoutineName("  $name60  ", emptyList())
        assertTrue(result is RoutineNameValidationResult.Valid)
        assertEquals(name60, (result as RoutineNameValidationResult.Valid).trimmedName)
    }

    @Test
    fun validateRoutineName_61Chars_returnsTooLong() {
        val name61 = "A".repeat(61)
        val result = RoutineValidation.validateRoutineName(name61, emptyList())
        assertEquals(RoutineNameValidationResult.TooLong, result)
    }

    @Test
    fun validateRoutineName_duplicateCaseInsensitive_returnsDuplicate() {
        val existing = listOf("Push Day", "Pull Day", "Leg Day")
        assertEquals(
            RoutineNameValidationResult.DuplicateName,
            RoutineValidation.validateRoutineName("push day", existing)
        )
        assertEquals(
            RoutineNameValidationResult.DuplicateName,
            RoutineValidation.validateRoutineName("  LEG DAY  ", existing)
        )
    }

    @Test
    fun validateRoutineName_sameNameOnRename_isValid() {
        val existing = listOf("Push Day", "Pull Day")
        val result = RoutineValidation.validateRoutineName("push day", existing, currentRoutineName = "Push Day")
        assertTrue(result is RoutineNameValidationResult.Valid)
    }

    @Test
    fun validatePlanInput_allEmpty_isValidWithNulls() {
        val result = RoutineValidation.validatePlanInput(
            setsText = "",
            repsText = null,
            weightText = "   ",
            durationText = "",
            unit = WeightUnit.KG,
            originalWeightKg = null,
            isWeightTouched = false
        )
        assertTrue(result.isValid)
        assertNull(result.parsedSets)
        assertNull(result.parsedReps)
        assertNull(result.parsedWeightKg)
        assertNull(result.parsedDurationSec)
    }

    @Test
    fun validatePlanInput_validInputsWithCommaDecimal_parsesCorrectly() {
        val result = RoutineValidation.validatePlanInput(
            setsText = "4",
            repsText = "12",
            weightText = "82,5",
            durationText = "60",
            unit = WeightUnit.KG,
            originalWeightKg = null,
            isWeightTouched = true
        )
        assertTrue(result.isValid)
        assertEquals(4, result.parsedSets)
        assertEquals(12, result.parsedReps)
        assertEquals(82.5, result.parsedWeightKg ?: 0.0, 0.0001)
        assertEquals(60, result.parsedDurationSec)
    }

    @Test
    fun validatePlanInput_ranges_catchesOutOfRange() {
        // Sets out of range
        val setsLow = RoutineValidation.validatePlanInput("0", null, null, null, WeightUnit.KG, null, false)
        assertFalse(setsLow.isValid)
        assertNotNull(setsLow.setsError)

        val setsHigh = RoutineValidation.validatePlanInput("21", null, null, null, WeightUnit.KG, null, false)
        assertFalse(setsHigh.isValid)
        assertNotNull(setsHigh.setsError)

        // Reps out of range
        val repsLow = RoutineValidation.validatePlanInput(null, "0", null, null, WeightUnit.KG, null, false)
        assertFalse(repsLow.isValid)
        assertNotNull(repsLow.repsError)

        val repsHigh = RoutineValidation.validatePlanInput(null, "1000", null, null, WeightUnit.KG, null, false)
        assertFalse(repsHigh.isValid)
        assertNotNull(repsHigh.repsError)

        // Duration out of range
        val durLow = RoutineValidation.validatePlanInput(null, null, null, "0", WeightUnit.KG, null, false)
        assertFalse(durLow.isValid)
        assertNotNull(durLow.durationError)

        val durHigh = RoutineValidation.validatePlanInput(null, null, null, "86401", WeightUnit.KG, null, false)
        assertFalse(durHigh.isValid)
        assertNotNull(durHigh.durationError)

        // Weight out of range (> 1000 kg)
        val weightHigh = RoutineValidation.validatePlanInput(null, null, "1001", null, WeightUnit.KG, null, true)
        assertFalse(weightHigh.isValid)
        assertNotNull(weightHigh.weightError)
    }

    @Test
    fun validatePlanInput_untouchedWeight_retainsExactOriginalKg() {
        val exactOriginalKg = 61.23456789
        val result = RoutineValidation.validatePlanInput(
            setsText = null,
            repsText = null,
            weightText = "135", // Display text in LB or formatted
            durationText = null,
            unit = WeightUnit.LB,
            originalWeightKg = exactOriginalKg,
            isWeightTouched = false
        )
        assertTrue(result.isValid)
        assertEquals(exactOriginalKg, result.parsedWeightKg ?: 0.0, 0.0)
    }
}
