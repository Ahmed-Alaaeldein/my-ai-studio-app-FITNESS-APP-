package com.example.foods.domain

import java.util.Locale

object ServingCalculator {

    const val GRAMS_PER_OUNCE = 28.3495
    const val MINIMUM_AMOUNT = 0.1

    /**
     * Calculates the nutrient amount based on per-100g density and weight in grams.
     * nutrientAmount(per100g, grams) = per100g * grams / 100.0
     */
    fun nutrientAmount(per100g: Double, grams: Double): Double {
        return (per100g * grams) / 100.0
    }

    /**
     * Converts a serving amount in a specified unit into total weight in grams.
     * @param amount User input number (must be >= 0.1)
     * @param unit "g", "oz", or custom portion label
     * @param portionGramWeight Gram weight of the portion if unit is a custom portion, or null
     */
    fun calculateGrams(
        amount: Double,
        unit: String,
        portionGramWeight: Double? = null
    ): Double {
        return when (unit.lowercase()) {
            "g", "grams" -> amount
            "oz", "ounces" -> amount * GRAMS_PER_OUNCE
            else -> {
                if (portionGramWeight != null && portionGramWeight > 0.0) {
                    amount * portionGramWeight
                } else {
                    amount
                }
            }
        }
    }

    /**
     * Checks if the amount is a valid positive decimal (minimum 0.1).
     */
    fun isValidAmount(amount: Double?): Boolean {
        return amount != null && !amount.isNaN() && !amount.isInfinite() && amount >= MINIMUM_AMOUNT
    }

    /**
     * Formats nutrient value for display.
     * Energy (kcal): 0 decimal places.
     * Others: 1 decimal place.
     */
    fun formatForDisplay(nutrientKey: String, amount: Double): String {
        return if (nutrientKey == "energy_kcal" || nutrientKey.contains("energy") || nutrientKey.contains("calorie")) {
            String.format(Locale.US, "%.0f", amount)
        } else {
            String.format(Locale.US, "%.1f", amount)
        }
    }

    /**
     * Formats grams for display (1 decimal place).
     */
    fun formatGramsDisplay(grams: Double): String {
        return String.format(Locale.US, "%.1f", grams)
    }
}
