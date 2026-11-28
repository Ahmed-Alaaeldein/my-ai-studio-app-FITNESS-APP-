package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit

sealed class ValidationError {
    object WeightOutOfRange : ValidationError()
    object RepsOutOfRange : ValidationError()
    object DurationOutOfRange : ValidationError()
    object NeedsRepsOrDuration : ValidationError()
}

data class SetValidationResult(
    val isValid: Boolean,
    val parsedWeightKg: Double?,
    val parsedReps: Int?,
    val parsedDurationSec: Int?,
    val weightError: ValidationError? = null,
    val repsError: ValidationError? = null,
    val durationError: ValidationError? = null,
    val generalError: ValidationError? = null
)

/**
 * Parses decimal string with tolerance for comma or period.
 */
fun parseTolerantDecimal(input: String?): Double? {
    if (input.isNullOrBlank()) return null
    val sanitized = input.trim().replace(',', '.')
    return sanitized.toDoubleOrNull()
}

/**
 * Validates set inputs given the current user weight unit.
 */
fun validateSetInput(
    weightText: String?,
    repsText: String?,
    durationText: String?,
    unit: WeightUnit,
    originalWeightKg: Double? = null,
    isWeightTouched: Boolean = true
): SetValidationResult {
    var weightError: ValidationError? = null
    var repsError: ValidationError? = null
    var durationError: ValidationError? = null
    var generalError: ValidationError? = null

    // Weight validation: optional, but if entered must be finite and 0..1000 kg
    val parsedWeightKg: Double? = if (!isWeightTouched && originalWeightKg != null) {
        originalWeightKg
    } else {
        val trimmed = weightText?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            null
        } else {
            val displayVal = parseTolerantDecimal(trimmed)
            if (displayVal == null || displayVal < 0.0 || !displayVal.isFinite()) {
                weightError = ValidationError.WeightOutOfRange
                null
            } else {
                val inKg = displayToKg(displayVal, unit)
                if (inKg < 0.0 || inKg > 1000.0) {
                    weightError = ValidationError.WeightOutOfRange
                    null
                } else {
                    inKg
                }
            }
        }
    }

    // Reps validation: optional if duration is provided, but if present must be 1..999
    val trimmedReps = repsText?.trim().orEmpty()
    val parsedReps: Int? = if (trimmedReps.isEmpty()) {
        null
    } else {
        val repsVal = trimmedReps.toIntOrNull()
        if (repsVal == null || repsVal < 1 || repsVal > 999) {
            repsError = ValidationError.RepsOutOfRange
            null
        } else {
            repsVal
        }
    }

    // Duration validation: optional if reps is provided, but if present must be 1..86400
    val trimmedDuration = durationText?.trim().orEmpty()
    val parsedDuration: Int? = if (trimmedDuration.isEmpty()) {
        null
    } else {
        val durVal = trimmedDuration.toIntOrNull()
        if (durVal == null || durVal < 1 || durVal > 86400) {
            durationError = ValidationError.DurationOutOfRange
            null
        } else {
            durVal
        }
    }

    // A valid set requires reps OR duration
    if (parsedReps == null && parsedDuration == null) {
        if (repsError == null && durationError == null) {
            generalError = ValidationError.NeedsRepsOrDuration
        }
    }

    val isValid = weightError == null && repsError == null && durationError == null && generalError == null
    return SetValidationResult(
        isValid = isValid,
        parsedWeightKg = if (weightError == null) parsedWeightKg else null,
        parsedReps = parsedReps,
        parsedDurationSec = parsedDuration,
        weightError = weightError,
        repsError = repsError,
        durationError = durationError,
        generalError = generalError
    )
}
