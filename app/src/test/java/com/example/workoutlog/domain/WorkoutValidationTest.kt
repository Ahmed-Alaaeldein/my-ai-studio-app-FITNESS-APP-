package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutValidationTest {

    @Test
    fun testWeightValidationLimits_kg() {
        // Valid bounds in KG: 0 to 1000
        val res0 = validateSetInput("0", "10", null, WeightUnit.KG)
        assertTrue(res0.isValid)
        assertEquals(0.0, res0.parsedWeightKg ?: -1.0, 0.0001)

        val res1000 = validateSetInput("1000", "10", null, WeightUnit.KG)
        assertTrue(res1000.isValid)
        assertEquals(1000.0, res1000.parsedWeightKg ?: -1.0, 0.0001)

        val resBlank = validateSetInput("", "10", null, WeightUnit.KG)
        assertTrue(resBlank.isValid)
        assertNull(resBlank.parsedWeightKg)

        // Invalid: negative or over 1000 kg
        val resNeg = validateSetInput("-1", "10", null, WeightUnit.KG)
        assertEquals(ValidationError.WeightOutOfRange, resNeg.weightError)

        val resOver = validateSetInput("1000.1", "10", null, WeightUnit.KG)
        assertEquals(ValidationError.WeightOutOfRange, resOver.weightError)

        val resText = validateSetInput("abc", "10", null, WeightUnit.KG)
        assertEquals(ValidationError.WeightOutOfRange, resText.weightError)
    }

    @Test
    fun testWeightValidationLimits_lb() {
        // Valid bounds in LB: 0 to 2204.62 (1000 kg)
        val res0 = validateSetInput("0", "10", null, WeightUnit.LB)
        assertTrue(res0.isValid)
        assertEquals(0.0, res0.parsedWeightKg ?: -1.0, 0.0001)

        val res2204 = validateSetInput("2204.62", "10", null, WeightUnit.LB)
        assertTrue(res2204.isValid)

        // Over max limit in LB
        val resOverLb = validateSetInput("2205", "10", null, WeightUnit.LB)
        assertEquals(ValidationError.WeightOutOfRange, resOverLb.weightError)

        // Negative in LB
        val resNegLb = validateSetInput("-5", "10", null, WeightUnit.LB)
        assertEquals(ValidationError.WeightOutOfRange, resNegLb.weightError)
    }

    @Test
    fun testCommaAndDotDecimalsAccepted() {
        val resDot = validateSetInput("62.5", "8", null, WeightUnit.KG)
        assertTrue(resDot.isValid)
        assertEquals(62.5, resDot.parsedWeightKg ?: 0.0, 0.0001)

        val resComma = validateSetInput("62,5", "8", null, WeightUnit.KG)
        assertTrue(resComma.isValid)
        assertEquals(62.5, resComma.parsedWeightKg ?: 0.0, 0.0001)
    }

    @Test
    fun testRepsValidationLimits() {
        // Valid reps: 1..999
        val res1 = validateSetInput("50", "1", null, WeightUnit.KG)
        assertTrue(res1.isValid)
        assertEquals(1, res1.parsedReps)

        val res999 = validateSetInput("50", "999", null, WeightUnit.KG)
        assertTrue(res999.isValid)
        assertEquals(999, res999.parsedReps)

        // Invalid reps
        val res0 = validateSetInput("50", "0", null, WeightUnit.KG)
        assertEquals(ValidationError.RepsOutOfRange, res0.repsError)

        val resNeg = validateSetInput("50", "-5", null, WeightUnit.KG)
        assertEquals(ValidationError.RepsOutOfRange, resNeg.repsError)

        val res1000 = validateSetInput("50", "1000", null, WeightUnit.KG)
        assertEquals(ValidationError.RepsOutOfRange, res1000.repsError)
    }

    @Test
    fun testDurationValidationLimits() {
        // Valid duration: 1..86400
        val res1 = validateSetInput(null, null, "1", WeightUnit.KG)
        assertTrue(res1.isValid)
        assertEquals(1, res1.parsedDurationSec)

        val res86400 = validateSetInput(null, null, "86400", WeightUnit.KG)
        assertTrue(res86400.isValid)
        assertEquals(86400, res86400.parsedDurationSec)

        // Invalid duration
        val res0 = validateSetInput(null, null, "0", WeightUnit.KG)
        assertEquals(ValidationError.DurationOutOfRange, res0.durationError)

        val resNeg = validateSetInput(null, null, "-10", WeightUnit.KG)
        assertEquals(ValidationError.DurationOutOfRange, resNeg.durationError)

        val resOver = validateSetInput(null, null, "86401", WeightUnit.KG)
        assertEquals(ValidationError.DurationOutOfRange, resOver.durationError)
    }

    @Test
    fun testRepsOrDurationRequired() {
        // Both null/blank -> NeedsRepsOrDuration general error
        val resEmpty = validateSetInput("50", "", "", WeightUnit.KG)
        assertEquals(ValidationError.NeedsRepsOrDuration, resEmpty.generalError)

        // Either reps or duration present -> valid
        val resReps = validateSetInput("50", "5", null, WeightUnit.KG)
        assertTrue(resReps.isValid)

        val resDur = validateSetInput("50", null, "30", WeightUnit.KG)
        assertTrue(resDur.isValid)

        // Both present -> valid
        val resBoth = validateSetInput("50", "5", "30", WeightUnit.KG)
        assertTrue(resBoth.isValid)
    }
}
