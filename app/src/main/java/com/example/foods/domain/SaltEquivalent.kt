package com.example.foods.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * EU food-labelling salt-equivalent conversion and formatting helper.
 *
 * Sodium remains the sole stored and targeted nutrient in all databases.
 * Salt (sodium chloride equivalent) is derived strictly as `sodium_mg * 2.5 / 1000`
 * (and inverted cleanly as `salt_g * 400`).
 */
object SaltEquivalent {

    /** EU salt-equivalent factor (`salt = sodium * 2.5`). */
    const val SALT_TO_SODIUM_FACTOR = 2.5

    private val SALT_FACTOR_BD = BigDecimal.valueOf(SALT_TO_SODIUM_FACTOR)
    private val MILLIGRAMS_PER_GRAM_BD = BigDecimal.valueOf(1_000L)
    private val SALT_TO_SODIUM_MULTIPLIER_BD = BigDecimal.valueOf(400L)
    private val DERIVED_SODIUM_MAX_SCALE = 2

    /**
     * Converts reported sodium in mg to salt equivalent in grams (`mg * 2.5 / 1000`).
     * Returns `null` when [sodiumMg] is missing (`null`), non-finite, or negative.
     */
    fun saltGramsFromSodiumMg(sodiumMg: Double?): Double? {
        return exactSaltBigDecimalFromSodiumMg(sodiumMg)?.toDouble()
    }

    /**
     * Converts salt equivalent in grams from a package label to sodium in mg (`g * 400`).
     * Returns `null` when [saltGrams] is `null`, non-finite, or negative.
     */
    fun sodiumMgFromSaltGrams(saltGrams: Double?): Double? {
        if (saltGrams == null || !saltGrams.isFinite() || saltGrams < 0.0) return null
        return BigDecimal.valueOf(saltGrams)
            .multiply(SALT_TO_SODIUM_MULTIPLIER_BD)
            .toDouble()
    }

    /**
     * Formats derived salt grams as a number-only, locale-safe string with no unit literal.
     *
     * Rules:
     * - Below 1 g: 2 decimal places (`RoundingMode.HALF_UP`), e.g. `"0.00"`, `"0.27"`, `"1.00"` (for `0.995`).
     * - From 1 g up: 1 decimal place (`RoundingMode.HALF_UP`), e.g. `"1.0"`, `"2.5"`, `"1.1"` (for `1.05`).
     */
    fun formatSaltGramsFromSodiumMg(sodiumMg: Double?, locale: Locale = Locale.US): String? {
        val exactSalt = exactSaltBigDecimalFromSodiumMg(sodiumMg) ?: return null
        return formatSaltBigDecimal(exactSalt, locale)
    }

    /**
     * Formats an already-derived salt value in grams as a number-only, locale-safe string.
     */
    fun formatSaltGramsValue(saltGrams: Double?, locale: Locale = Locale.US): String? {
        if (saltGrams == null || !saltGrams.isFinite() || saltGrams < 0.0) return null
        return formatSaltBigDecimal(BigDecimal.valueOf(saltGrams), locale)
    }

    /**
     * Formats the derived `sodium_mg` text for the Custom Food form from a typed salt amount (g):
     * `g * 400`, rounded `HALF_UP` to at most 2 decimals with trailing zeros trimmed (e.g. `"106"`, `"0.4"`, `"0"`).
     */
    fun formatDerivedSodiumText(saltGrams: Double?): String? {
        if (saltGrams == null || !saltGrams.isFinite() || saltGrams < 0.0) return null
        val sodiumBd = BigDecimal.valueOf(saltGrams)
            .multiply(SALT_TO_SODIUM_MULTIPLIER_BD)
            .setScale(DERIVED_SODIUM_MAX_SCALE, RoundingMode.HALF_UP)
        return if (sodiumBd.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            sodiumBd.stripTrailingZeros().toPlainString()
        }
    }

    private fun exactSaltBigDecimalFromSodiumMg(sodiumMg: Double?): BigDecimal? {
        if (sodiumMg == null || !sodiumMg.isFinite() || sodiumMg < 0.0) return null
        return BigDecimal.valueOf(sodiumMg)
            .multiply(SALT_FACTOR_BD)
            .divide(MILLIGRAMS_PER_GRAM_BD)
    }

    private fun formatSaltBigDecimal(saltBd: BigDecimal, locale: Locale): String {
        val scale = if (saltBd.compareTo(BigDecimal.ONE) < 0) 2 else 1
        val rounded = saltBd.setScale(scale, RoundingMode.HALF_UP)
        val pattern = if (scale == 2) "0.00" else "0.0"
        val symbols = DecimalFormatSymbols(locale)
        return DecimalFormat(pattern, symbols).apply {
            isGroupingUsed = false
            minimumFractionDigits = scale
            maximumFractionDigits = scale
        }.format(rounded)
    }
}
