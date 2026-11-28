package com.example.workoutlog.domain

import com.example.settings.domain.WeightUnit
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure weight unit conversions.
 * Exact conversion factor: 1 lb = 0.45359237 kg.
 */
const val POUNDS_TO_KG = 0.45359237

fun kgToDisplay(kg: Double, unit: WeightUnit): Double {
    return when (unit) {
        WeightUnit.KG -> kg
        WeightUnit.LB -> kg / POUNDS_TO_KG
    }
}

fun kgToDisplay(kg: Double?, unit: WeightUnit): Double? = kg?.let { kgToDisplay(it, unit) }

fun displayToKg(value: Double, unit: WeightUnit): Double {
    return when (unit) {
        WeightUnit.KG -> value
        WeightUnit.LB -> value * POUNDS_TO_KG
    }
}

fun displayToKg(value: Double?, unit: WeightUnit): Double? = value?.let { displayToKg(it, unit) }

/**
 * Formats a stored weight (in kg) into the user's display unit.
 * Display values are rounded to at most 2 decimal places with trailing zeros removed.
 * Stored values are never altered.
 */
fun formatWeightDisplay(kg: Double, unit: WeightUnit): String {
    val displayVal = kgToDisplay(kg, unit)
    val bd = BigDecimal.valueOf(displayVal).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
    return bd.toPlainString()
}

fun formatWeightDisplay(kg: Double?, unit: WeightUnit): String = kg?.let { formatWeightDisplay(it, unit) } ?: ""
