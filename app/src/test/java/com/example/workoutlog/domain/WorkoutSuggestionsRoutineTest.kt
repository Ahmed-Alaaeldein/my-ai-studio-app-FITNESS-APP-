package com.example.workoutlog.domain

import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutSessionEntity
import com.example.workoutlog.data.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutSuggestionsRoutineTest {

    @Test
    fun suggestNextSet_case1_todayHasSets_takesLastSetToday_ignoresPlan() {
        val todaySets = listOf(
            WorkoutSetEntity(workoutExerciseId = 1, position = 0, weightKg = 70.0, reps = 10),
            WorkoutSetEntity(workoutExerciseId = 1, position = 1, weightKg = 75.0, reps = 8)
        )
        val plan = SuggestedSetValues(weightKg = 60.0, reps = 12)
        val prev = PreviousSessionSummary(
            session = WorkoutSessionEntity(date = 19000),
            sets = listOf(WorkoutSetEntity(workoutExerciseId = 5, position = 0, weightKg = 80.0, reps = 5))
        )

        val result = suggestNextSet(todaySets, prev, plan)
        // Must take last set today (75 kg, 8 reps)
        assertEquals(75.0, result.weightKg ?: 0.0, 0.0001)
        assertEquals(8, result.reps)
    }

    @Test
    fun suggestNextSet_case2_todayEmpty_hasPlan_takesPlanValues() {
        val todaySets = emptyList<WorkoutSetEntity>()
        val plan = SuggestedSetValues(weightKg = 85.0, reps = 6, durationSeconds = null)
        val prev = PreviousSessionSummary(
            session = WorkoutSessionEntity(date = 19000),
            sets = listOf(WorkoutSetEntity(workoutExerciseId = 5, position = 0, weightKg = 80.0, reps = 5))
        )

        val result = suggestNextSet(todaySets, prev, plan)
        // Must take plan values over previous session
        assertEquals(85.0, result.weightKg ?: 0.0, 0.0001)
        assertEquals(6, result.reps)
        assertNull(result.durationSeconds)
    }

    @Test
    fun suggestNextSet_case3_todayEmpty_noPlan_hasPreviousSession_takesFirstSetPrevious() {
        val todaySets = emptyList<WorkoutSetEntity>()
        val plan = SuggestedSetValues(weightKg = null, reps = null, durationSeconds = null)
        val prev = PreviousSessionSummary(
            session = WorkoutSessionEntity(date = 19000),
            sets = listOf(
                WorkoutSetEntity(workoutExerciseId = 5, position = 0, weightKg = 100.0, reps = 5),
                WorkoutSetEntity(workoutExerciseId = 5, position = 1, weightKg = 105.0, reps = 3)
            )
        )

        val result = suggestNextSet(todaySets, prev, plan)
        // Takes first set of previous session (100 kg, 5 reps)
        assertEquals(100.0, result.weightKg ?: 0.0, 0.0001)
        assertEquals(5, result.reps)
    }

    @Test
    fun suggestNextSet_case4_todayEmpty_noPlan_noPrevious_returnsEmpty() {
        val todaySets = emptyList<WorkoutSetEntity>()
        val plan = SuggestedSetValues(weightKg = null, reps = null, durationSeconds = null)
        val prev: PreviousSessionSummary? = null

        val result = suggestNextSet(todaySets, prev, plan)
        assertNull(result.weightKg)
        assertNull(result.reps)
        assertNull(result.durationSeconds)
    }
}
