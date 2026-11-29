package com.example.weight.domain

import com.example.settings.domain.EnergyValidationConstants
import com.example.settings.domain.UnitConverters
import com.example.settings.domain.WeightUnit
import java.util.Locale
import kotlin.math.abs

object WeightFormatter {

    fun toDisplayValue(weightKg: Double, unit: WeightUnit): Double {
        return when (unit) {
            WeightUnit.KG -> weightKg
            WeightUnit.LB -> UnitConverters.kgToLb(weightKg)
        }
    }

    fun formatWeightNumber(
        weightKg: Double,
        unit: WeightUnit,
        locale: Locale = Locale.getDefault()
    ): String {
        val display = toDisplayValue(weightKg, unit)
        return String.format(locale, "%.1f", display)
    }

    fun formatSignedDeltaNumber(
        deltaKg: Double,
        unit: WeightUnit,
        locale: Locale = Locale.getDefault()
    ): String {
        val display = toDisplayValue(deltaKg, unit)
        return when {
            display <= -0.05 -> "\u2212" + String.format(locale, "%.1f", abs(display))
            display >= 0.05 -> "+" + String.format(locale, "%.1f", display)
            else -> String.format(locale, "%.1f", 0.0)
        }
    }

    fun formatMinBound(unit: WeightUnit, locale: Locale = Locale.getDefault()): String {
        val value = toDisplayValue(EnergyValidationConstants.WEIGHT_KG_MIN, unit)
        return String.format(locale, "%.1f", value)
    }

    fun formatMaxBound(unit: WeightUnit, locale: Locale = Locale.getDefault()): String {
        val value = toDisplayValue(EnergyValidationConstants.WEIGHT_KG_MAX, unit)
        return String.format(locale, "%.1f", value)
    }

    fun formatForEditInput(
        weightKg: Double,
        unit: WeightUnit,
        locale: Locale = Locale.getDefault()
    ): String {
        val display = toDisplayValue(weightKg, unit)
        val sep = java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator
        val formatted = String.format(locale, "%.2f", display)
        return if (formatted.contains(sep)) {
            formatted.trimEnd('0').trimEnd(sep)
        } else {
            formatted
        }
    }
}
