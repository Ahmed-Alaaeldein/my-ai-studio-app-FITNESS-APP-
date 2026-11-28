package com.example.routines.domain

import com.example.settings.domain.WeightUnit
import com.example.workoutlog.domain.formatWeightDisplay

object RoutinePlanFormatter {

    fun formatPlanSummary(
        sets: Int?,
        reps: Int?,
        weightKg: Double?,
        durationSeconds: Int?,
        unit: WeightUnit,
        formatSets: (Int) -> String,
        formatReps: (Int) -> String,
        unitLabel: String
    ): String? {
        val parts = mutableListOf<String>()

        if (sets != null) {
            parts.add(formatSets(sets))
        }

        if (reps != null) {
            parts.add(formatReps(reps))
        }

        if (weightKg != null) {
            val formattedWeight = formatWeightDisplay(weightKg, unit)
            parts.add("$formattedWeight $unitLabel")
        }

        if (durationSeconds != null) {
            parts.add("${durationSeconds}s")
        }

        if (parts.isEmpty()) return null
        return parts.joinToString(" x ")
    }
}
