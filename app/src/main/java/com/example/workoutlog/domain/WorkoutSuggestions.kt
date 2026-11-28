package com.example.workoutlog.domain

import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutSetEntity

data class SuggestedSetValues(
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null
)

data class LastTimeData(
    val previousDateEpochDay: Long,
    val setsCount: Int,
    val firstSetWeightKg: Double?,
    val firstSetReps: Int?,
    val firstSetDurationSec: Int?
)

/**
 * Derives suggested values for a new set:
 * 1. If the exercise already has a set today: suggest the LAST set today.
 * 2. Else if exercise has plan values: suggest the plan values.
 * 3. Else if previous session exists: suggest the FIRST set of previous session.
 * 4. Otherwise: suggest nothing.
 */
fun suggestNextSet(
    todaySets: List<WorkoutSetEntity>,
    previousSession: PreviousSessionSummary?,
    planValues: SuggestedSetValues? = null
): SuggestedSetValues {
    if (todaySets.isNotEmpty()) {
        val lastSet = todaySets.last()
        return SuggestedSetValues(
            weightKg = lastSet.weightKg,
            reps = lastSet.reps,
            durationSeconds = lastSet.durationSeconds
        )
    }

    if (planValues != null && (planValues.weightKg != null || planValues.reps != null || planValues.durationSeconds != null)) {
        return SuggestedSetValues(
            weightKg = planValues.weightKg,
            reps = planValues.reps,
            durationSeconds = planValues.durationSeconds
        )
    }

    val prevSets = previousSession?.sets
    if (!prevSets.isNullOrEmpty()) {
        val firstSet = prevSets.first()
        return SuggestedSetValues(
            weightKg = firstSet.weightKg,
            reps = firstSet.reps,
            durationSeconds = firstSet.durationSeconds
        )
    }

    return SuggestedSetValues()
}

/**
 * Builds structured data for the "Last time" hint.
 */
fun buildLastTimeData(previousSession: PreviousSessionSummary?): LastTimeData? {
    if (previousSession == null) return null
    val sets = previousSession.sets
    if (sets.isEmpty()) return null

    val firstSet = sets.first()
    return LastTimeData(
        previousDateEpochDay = previousSession.session.date,
        setsCount = sets.size,
        firstSetWeightKg = firstSet.weightKg,
        firstSetReps = firstSet.reps,
        firstSetDurationSec = firstSet.durationSeconds
    )
}
