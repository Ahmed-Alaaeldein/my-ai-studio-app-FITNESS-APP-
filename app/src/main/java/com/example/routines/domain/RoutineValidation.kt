package com.example.routines.domain

import com.example.R
import com.example.settings.domain.WeightUnit
import com.example.workoutlog.domain.POUNDS_TO_KG
import com.example.workoutlog.domain.displayToKg

enum class RoutineNameError {
    EMPTY,
    TOO_LONG,
    DUPLICATE
}

fun RoutineNameValidationResult.toError(): RoutineNameError? = when (this) {
    is RoutineNameValidationResult.EmptyName -> RoutineNameError.EMPTY
    is RoutineNameValidationResult.TooLong -> RoutineNameError.TOO_LONG
    is RoutineNameValidationResult.DuplicateName -> RoutineNameError.DUPLICATE
    is RoutineNameValidationResult.Valid -> null
}

fun routineNameErrorMessageRes(error: RoutineNameError?): Int? = when (error) {
    RoutineNameError.EMPTY -> R.string.error_routine_name_empty
    RoutineNameError.TOO_LONG -> R.string.error_routine_name_too_long
    RoutineNameError.DUPLICATE -> R.string.error_routine_name_duplicate
    null -> null
}

sealed class RoutineNameValidationResult {
    data class Valid(val trimmedName: String) : RoutineNameValidationResult()
    object EmptyName : RoutineNameValidationResult()
    object TooLong : RoutineNameValidationResult()
    object DuplicateName : RoutineNameValidationResult()
}

data class PlanValidationResult(
    val isValid: Boolean,
    val parsedSets: Int? = null,
    val parsedReps: Int? = null,
    val parsedWeightKg: Double? = null,
    val parsedDurationSec: Int? = null,
    val setsError: String? = null,
    val repsError: String? = null,
    val weightError: String? = null,
    val durationError: String? = null
)

object RoutineValidation {

    fun validateRoutineName(
        name: String,
        existingNames: List<String>,
        currentRoutineName: String? = null
    ): RoutineNameValidationResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return RoutineNameValidationResult.EmptyName
        }
        if (trimmed.length > 60) {
            return RoutineNameValidationResult.TooLong
        }

        // Renaming to its own name (even with case difference) is allowed
        if (currentRoutineName != null && trimmed.equals(currentRoutineName.trim(), ignoreCase = true)) {
            return RoutineNameValidationResult.Valid(trimmed)
        }

        val duplicate = existingNames.any { it.trim().equals(trimmed, ignoreCase = true) }
        if (duplicate) {
            return RoutineNameValidationResult.DuplicateName
        }

        return RoutineNameValidationResult.Valid(trimmed)
    }

    fun validatePlanInput(
        setsText: String?,
        repsText: String?,
        weightText: String?,
        durationText: String?,
        unit: WeightUnit,
        originalWeightKg: Double?,
        isWeightTouched: Boolean
    ): PlanValidationResult {
        var setsError: String? = null
        var repsError: String? = null
        var weightError: String? = null
        var durationError: String? = null

        var parsedSets: Int? = null
        val trimmedSets = setsText?.trim().orEmpty()
        if (trimmedSets.isNotEmpty()) {
            val s = trimmedSets.toIntOrNull()
            if (s == null || s < 1 || s > 20) {
                setsError = "Sets must be between 1 and 20"
            } else {
                parsedSets = s
            }
        }

        var parsedReps: Int? = null
        val trimmedReps = repsText?.trim().orEmpty()
        if (trimmedReps.isNotEmpty()) {
            val r = trimmedReps.toIntOrNull()
            if (r == null || r < 1 || r > 999) {
                repsError = "Reps must be between 1 and 999"
            } else {
                parsedReps = r
            }
        }

        var parsedDuration: Int? = null
        val trimmedDuration = durationText?.trim().orEmpty()
        if (trimmedDuration.isNotEmpty()) {
            val d = trimmedDuration.toIntOrNull()
            if (d == null || d < 1 || d > 86400) {
                durationError = "Duration must be between 1 and 86400 seconds"
            } else {
                parsedDuration = d
            }
        }

        var parsedWeightKg: Double? = null
        val trimmedWeight = weightText?.trim()?.replace(',', '.').orEmpty()
        if (trimmedWeight.isEmpty()) {
            parsedWeightKg = null
        } else if (!isWeightTouched && originalWeightKg != null) {
            // Untouched weight keeps exact stored kg
            parsedWeightKg = originalWeightKg
        } else {
            val w = trimmedWeight.toDoubleOrNull()
            val maxAllowedInUnit = if (unit == WeightUnit.KG) 1000.0 else 1000.0 / POUNDS_TO_KG
            if (w == null || w < 0.0 || w > maxAllowedInUnit) {
                weightError = "Weight must be between 0 and 1000 kg"
            } else {
                parsedWeightKg = displayToKg(w, unit)
            }
        }

        val isValid = setsError == null && repsError == null && weightError == null && durationError == null
        return PlanValidationResult(
            isValid = isValid,
            parsedSets = parsedSets,
            parsedReps = parsedReps,
            parsedWeightKg = parsedWeightKg,
            parsedDurationSec = parsedDuration,
            setsError = setsError,
            repsError = repsError,
            weightError = weightError,
            durationError = durationError
        )
    }
}
