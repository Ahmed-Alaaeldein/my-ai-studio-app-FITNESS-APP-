package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import com.example.workoutlog.data.WorkoutExerciseWithSets
import com.example.workoutlog.data.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutSummaryTest {

    @Test
    fun testHandComputedWorkoutSummary() {
        // Exercise with:
        // Set 1: 60 kg x 8
        // Set 2: 60 kg x 8
        // Set 3: 62.5 kg x 6
        // Set 4: bodyweight (null kg) x 12
        val sets = listOf(
            WorkoutSetEntity(id = 1, workoutExerciseId = 1, position = 0, weightKg = 60.0, reps = 8),
            WorkoutSetEntity(id = 2, workoutExerciseId = 1, position = 1, weightKg = 60.0, reps = 8),
            WorkoutSetEntity(id = 3, workoutExerciseId = 1, position = 2, weightKg = 62.5, reps = 6),
            WorkoutSetEntity(id = 4, workoutExerciseId = 1, position = 3, weightKg = null, reps = 12)
        )

        // Exercise summary
        val exerciseSummary = calculateExerciseSummary(sets)
        assertEquals(4, exerciseSummary.setsCount)
        assertEquals(34, exerciseSummary.totalReps)
        assertEquals(1335.0, exerciseSummary.volumeKg, 0.0001)
        assertEquals("1335", exerciseSummary.displayVolume(WeightUnit.KG))
        // 1335.0 kg / 0.45359237 = ~2943.17 lb
        assertEquals("2943.17", exerciseSummary.displayVolume(WeightUnit.LB))

        // Workout summary
        val exerciseWithSets = WorkoutExerciseWithSets(
            exercise = com.example.workoutlog.data.WorkoutExerciseEntity(
                id = 1,
                sessionId = 19800,
                exerciseKey = "bench_press",
                exerciseName = "Barbell Bench Press",
                position = 0,
                note = null
            ),
            sets = sets
        )
        val workoutSummary = calculateWorkoutSummary(listOf(exerciseWithSets))
        assertEquals(1, workoutSummary.exerciseCount)
        assertEquals(4, workoutSummary.totalSets)
        assertEquals(34, workoutSummary.totalReps)
        assertEquals(1335.0, workoutSummary.totalVolumeKg, 0.0001)
        assertEquals("1335", workoutSummary.displayVolume(WeightUnit.KG))
        assertEquals("2943.17", workoutSummary.displayVolume(WeightUnit.LB))
    }

    @Test
    fun testEmptySetsSummary() {
        val summary = calculateExerciseSummary(emptyList())
        assertEquals(0, summary.setsCount)
        assertEquals(0, summary.totalReps)
        assertEquals(0.0, summary.volumeKg, 0.0)
    }
}
