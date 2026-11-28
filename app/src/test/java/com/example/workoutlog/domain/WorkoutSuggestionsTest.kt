package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WorkoutSuggestionsTest {

    @Test
    fun testSuggestNextSet_CaseA_earlierSetInSameSession() {
        val existingSets = listOf(
            WorkoutSetEntity(id = 1, workoutExerciseId = 1, position = 0, weightKg = 80.0, reps = 10, durationSeconds = null),
            WorkoutSetEntity(id = 2, workoutExerciseId = 1, position = 1, weightKg = 85.0, reps = 8, durationSeconds = null)
        )
        val previousSession = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 1, date = 19700),
            sets = listOf(WorkoutSetEntity(id = 10, workoutExerciseId = 5, position = 0, weightKg = 70.0, reps = 12))
        )

        val suggestion = suggestNextSet(existingSets, previousSession)
        // Should copy last set of current session (Set 2: 85 kg, 8 reps)
        assertEquals(85.0, suggestion.weightKg ?: 0.0, 0.0001)
        assertEquals(8, suggestion.reps)
        assertNull(suggestion.durationSeconds)
    }

    @Test
    fun testSuggestNextSet_CaseB_firstSetInSessionWithPreviousSession() {
        val existingSets = emptyList<WorkoutSetEntity>()
        val previousSession = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 1, date = 19700),
            sets = listOf(
                WorkoutSetEntity(id = 10, workoutExerciseId = 5, position = 0, weightKg = 75.0, reps = 10),
                WorkoutSetEntity(id = 11, workoutExerciseId = 5, position = 1, weightKg = 75.0, reps = 10)
            )
        )

        val suggestion = suggestNextSet(existingSets, previousSession)
        // Should copy first set of previous session (75 kg, 10 reps)
        assertEquals(75.0, suggestion.weightKg ?: 0.0, 0.0001)
        assertEquals(10, suggestion.reps)
        assertNull(suggestion.durationSeconds)
    }

    @Test
    fun testSuggestNextSet_CaseC_brandNewExercise() {
        val existingSets = emptyList<WorkoutSetEntity>()
        val previousSession: PreviousSessionSummary? = null

        val suggestion = suggestNextSet(existingSets, previousSession)
        // Should be completely empty
        assertNull(suggestion.weightKg)
        assertNull(suggestion.reps)
        assertNull(suggestion.durationSeconds)
    }

    @Test
    fun testBuildLastTimeData_formats() {
        // 1. Weight + reps
        val summary1 = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 1, date = 19800),
            sets = listOf(
                WorkoutSetEntity(id = 1, workoutExerciseId = 1, position = 0, weightKg = 60.0, reps = 8),
                WorkoutSetEntity(id = 2, workoutExerciseId = 1, position = 1, weightKg = 60.0, reps = 8),
                WorkoutSetEntity(id = 3, workoutExerciseId = 1, position = 2, weightKg = 60.0, reps = 8)
            )
        )
        val lastTime1 = buildLastTimeData(summary1)
        assertEquals(60.0, lastTime1?.firstSetWeightKg ?: 0.0, 0.0001)
        assertEquals(8, lastTime1?.firstSetReps)
        assertNull(lastTime1?.firstSetDurationSec)
        assertEquals(3, lastTime1?.setsCount)
        assertEquals(19800L, lastTime1?.previousDateEpochDay)

        // 2. Reps only (bodyweight)
        val summary2 = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 2, date = 19800),
            sets = listOf(
                WorkoutSetEntity(id = 4, workoutExerciseId = 1, position = 0, weightKg = null, reps = 12)
            )
        )
        val lastTime2 = buildLastTimeData(summary2)
        assertNull(lastTime2?.firstSetWeightKg)
        assertEquals(12, lastTime2?.firstSetReps)

        // 3. Duration only
        val summary3 = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 3, date = 19800),
            sets = listOf(
                WorkoutSetEntity(id = 5, workoutExerciseId = 1, position = 0, weightKg = null, reps = null, durationSeconds = 60)
            )
        )
        val lastTime3 = buildLastTimeData(summary3)
        assertNull(lastTime3?.firstSetWeightKg)
        assertNull(lastTime3?.firstSetReps)
        assertEquals(60, lastTime3?.firstSetDurationSec)

        // 4. Weight + duration
        val summary4 = PreviousSessionSummary(
            session = com.example.workoutlog.data.WorkoutSessionEntity(id = 4, date = 19800),
            sets = listOf(
                WorkoutSetEntity(id = 6, workoutExerciseId = 1, position = 0, weightKg = 20.0, reps = null, durationSeconds = 45)
            )
        )
        val lastTime4 = buildLastTimeData(summary4)
        assertEquals(20.0, lastTime4?.firstSetWeightKg ?: 0.0, 0.0001)
        assertEquals(45, lastTime4?.firstSetDurationSec)
    }
}
