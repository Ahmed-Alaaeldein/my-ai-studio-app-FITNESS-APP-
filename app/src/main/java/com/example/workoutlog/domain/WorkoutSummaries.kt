package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import com.example.workoutlog.data.WorkoutExerciseWithSets
import com.example.workoutlog.data.WorkoutSetEntity

data class ExerciseSummary(
    val setsCount: Int,
    val totalReps: Int,
    val volumeKg: Double
) {
    fun displayVolume(unit: WeightUnit): String {
        return formatWeightDisplay(volumeKg, unit)
    }
}

data class WorkoutSummary(
    val exerciseCount: Int,
    val totalSets: Int,
    val totalReps: Int,
    val totalVolumeKg: Double
) {
    fun displayVolume(unit: WeightUnit): String {
        return formatWeightDisplay(totalVolumeKg, unit)
    }
}

/**
 * Calculates summary metrics for an exercise's sets.
 */
fun calculateExerciseSummary(sets: List<WorkoutSetEntity>): ExerciseSummary {
    val setsCount = sets.size
    var totalReps = 0
    var volumeKg = 0.0

    for (set in sets) {
        val reps = set.reps
        if (reps != null && reps > 0) {
            totalReps += reps
            val weight = set.weightKg
            if (weight != null && weight > 0.0) {
                volumeKg += weight * reps
            }
        }
    }

    return ExerciseSummary(
        setsCount = setsCount,
        totalReps = totalReps,
        volumeKg = volumeKg
    )
}

/**
 * Calculates summary metrics across all exercises in a workout day.
 */
fun calculateWorkoutSummary(exercises: List<WorkoutExerciseWithSets>): WorkoutSummary {
    var totalSets = 0
    var totalReps = 0
    var totalVolumeKg = 0.0

    for (exerciseWithSets in exercises) {
        val summary = calculateExerciseSummary(exerciseWithSets.sets)
        totalSets += summary.setsCount
        totalReps += summary.totalReps
        totalVolumeKg += summary.volumeKg
    }

    return WorkoutSummary(
        exerciseCount = exercises.size,
        totalSets = totalSets,
        totalReps = totalReps,
        totalVolumeKg = totalVolumeKg
    )
}
