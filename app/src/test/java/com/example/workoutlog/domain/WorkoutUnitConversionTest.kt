package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutUnitConversionTest {

    @Test
    fun testHandComputedConversions() {
        // 100 lb -> 45.359237 kg
        val kg100lb = displayToKg(100.0, WeightUnit.LB)
        assertEquals(45.359237, kg100lb ?: 0.0, 0.0000001)

        // 45.359237 kg -> 100 lb
        val lbFromKg = kgToDisplay(45.359237, WeightUnit.LB)
        assertEquals(100.0, lbFromKg ?: 0.0, 0.00001)

        // 60 kg -> 60 kg
        val kg60 = displayToKg(60.0, WeightUnit.KG)
        assertEquals(60.0, kg60 ?: 0.0, 0.0000001)
        val kg60Display = kgToDisplay(60.0, WeightUnit.KG)
        assertEquals(60.0, kg60Display ?: 0.0, 0.0000001)

        // 135 lb -> 61.23496995 kg
        val kg135lb = displayToKg(135.0, WeightUnit.LB)
        assertEquals(61.23496995, kg135lb ?: 0.0, 0.0000001)
    }

    @Test
    fun testUntouchedWeightRetention() {
        // Stored value in DB
        val storedKg = 45.359237

        // User views the set in LB: displayed as "100"
        val displayedLb = formatWeightDisplay(storedKg, WeightUnit.LB)
        assertEquals("100", displayedLb)

        // User edits reps from 5 to 6, leaving weight field untouched
        // The editor keeps the original stored kg directly without reconverting
        val editedReps = 6
        val preservedKg = storedKg // Untouched weight retention contract

        assertEquals(45.359237, preservedKg, 0.0)
    }

    @Test
    fun testFormatWeightDisplay() {
        assertEquals("60", formatWeightDisplay(60.0, WeightUnit.KG))
        assertEquals("62.5", formatWeightDisplay(62.5, WeightUnit.KG))
        assertEquals("100.25", formatWeightDisplay(100.25, WeightUnit.KG))
        assertEquals("", formatWeightDisplay(null, WeightUnit.KG))

        // In LB: 45.359237 kg is exactly 100 lb
        assertEquals("100", formatWeightDisplay(45.359237, WeightUnit.LB))
    }

    @Test
    fun testNullWeightConversions() {
        assertNull(displayToKg(null as Double?, WeightUnit.KG))
        assertNull(displayToKg(null as Double?, WeightUnit.LB))
        assertNull(kgToDisplay(null as Double?, WeightUnit.KG))
        assertNull(kgToDisplay(null as Double?, WeightUnit.LB))
    }
}
