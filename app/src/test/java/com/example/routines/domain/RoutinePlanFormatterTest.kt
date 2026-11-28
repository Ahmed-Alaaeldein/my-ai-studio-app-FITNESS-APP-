package com.example.routines.domain

import com.example.settings.domain.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutinePlanFormatterTest {

    private val setsFormatter: (Int) -> String = { "$it sets" }
    private val repsFormatter: (Int) -> String = { "$it reps" }

    @Test
    fun formatPlanSummary_allNull_returnsNull() {
        val result = RoutinePlanFormatter.formatPlanSummary(
            sets = null,
            reps = null,
            weightKg = null,
            durationSeconds = null,
            unit = WeightUnit.KG,
            formatSets = setsFormatter,
            formatReps = repsFormatter,
            unitLabel = "kg"
        )
        assertNull(result)
    }

    @Test
    fun formatPlanSummary_setsAndReps() {
        val result = RoutinePlanFormatter.formatPlanSummary(
            sets = 3,
            reps = 10,
            weightKg = null,
            durationSeconds = null,
            unit = WeightUnit.KG,
            formatSets = setsFormatter,
            formatReps = repsFormatter,
            unitLabel = "kg"
        )
        assertEquals("3 sets x 10 reps", result)
    }

    @Test
    fun formatPlanSummary_setsRepsAndWeight_kg() {
        val result = RoutinePlanFormatter.formatPlanSummary(
            sets = 4,
            reps = 8,
            weightKg = 80.0,
            durationSeconds = null,
            unit = WeightUnit.KG,
            formatSets = setsFormatter,
            formatReps = repsFormatter,
            unitLabel = "kg"
        )
        assertEquals("4 sets x 8 reps x 80 kg", result)
    }

    @Test
    fun formatPlanSummary_setsRepsAndWeight_lb() {
        // 80 kg = 176.3698... lb -> rounded to 176.37
        val result = RoutinePlanFormatter.formatPlanSummary(
            sets = 4,
            reps = 8,
            weightKg = 80.0,
            durationSeconds = null,
            unit = WeightUnit.LB,
            formatSets = setsFormatter,
            formatReps = repsFormatter,
            unitLabel = "lb"
        )
        assertEquals("4 sets x 8 reps x 176.37 lb", result)
    }

    @Test
    fun formatPlanSummary_setsAndDuration() {
        val result = RoutinePlanFormatter.formatPlanSummary(
            sets = 3,
            reps = null,
            weightKg = null,
            durationSeconds = 45,
            unit = WeightUnit.KG,
            formatSets = setsFormatter,
            formatReps = repsFormatter,
            unitLabel = "kg"
        )
        assertEquals("3 sets x 45s", result)
    }
}
