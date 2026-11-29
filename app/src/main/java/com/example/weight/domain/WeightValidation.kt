package com.example.weight.domain

import com.example.settings.domain.EnergyValidationConstants
import com.example.settings.domain.UnitConverters
import com.example.settings.domain.WeightUnit

sealed class WeightValidationResult {
    data class Valid(val weightKg: Double) : WeightValidationResult()
    data class Invalid(val error: WeightInputError) : WeightValidationResult()
}

enum class WeightInputError {
    EMPTY,
    INVALID_NUMBER,
    OUT_OF_RANGE,
    FUTURE_DATE
}

object WeightValidator {
    const val MAX_NOTE_LENGTH = 120
    private val MAX_TWO_DECIMALS_REGEX = Regex("""^\d+(?:\.\d{1,2})?$""")

    fun validateWeightInput(rawInput: String, unit: WeightUnit): WeightValidationResult {
        val clean = rawInput.trim().replace(',', '.')
        if (clean.isEmpty()) {
            return WeightValidationResult.Invalid(WeightInputError.EMPTY)
        }
        if (!MAX_TWO_DECIMALS_REGEX.matches(clean)) {
            return WeightValidationResult.Invalid(WeightInputError.INVALID_NUMBER)
        }
        val parsed = clean.toDoubleOrNull()
        if (parsed == null || !parsed.isFinite()) {
            return WeightValidationResult.Invalid(WeightInputError.INVALID_NUMBER)
        }
        val weightKg = when (unit) {
            WeightUnit.KG -> parsed
            WeightUnit.LB -> UnitConverters.lbToKg(parsed)
        }
        if (!weightKg.isFinite() ||
            weightKg < EnergyValidationConstants.WEIGHT_KG_MIN ||
            weightKg > EnergyValidationConstants.WEIGHT_KG_MAX
        ) {
            return WeightValidationResult.Invalid(WeightInputError.OUT_OF_RANGE)
        }
        return WeightValidationResult.Valid(weightKg)
    }

    fun sanitizeNote(rawNote: String): String? {
        val trimmed = rawNote.trim().take(MAX_NOTE_LENGTH)
        return trimmed.ifEmpty { null }
    }

    fun isFutureDate(epochDay: Long, todayEpochDay: Long): Boolean {
        return epochDay > todayEpochDay
    }
}
