package com.example.scanner.domain

import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OffNutritionBasisLabel
import com.example.scanner.data.OpenFoodFactsNutriments
import com.example.scanner.data.OpenFoodFactsProduct
import java.util.Locale

object OpenFoodFactsMapper {

    const val ATTRIBUTION_LINE = "Source: Open Food Facts (ODbL)"
    const val KJ_PER_KCAL = 4.184
    const val SALT_TO_SODIUM_DIVISOR = 2.5
    const val MAX_MASS_GRAMS_PER_100G = 100.0
    const val MAX_PLAUSIBLE_ENERGY_KCAL_PER_100G = 950.0
    const val MAX_CONSISTENT_MACRO_SUM_G = 105.0
    const val MAX_SERVING_LABEL_LENGTH = 60

    private val LIQUID_QUANTITY_REGEX = Regex("""(?i)(?:^|[\s\d.,/×x-])(ml|cl|l)\.?$""")

    fun map(
        product: OpenFoodFactsProduct,
        normalizedBarcode: String,
        fallbackUnknownName: String = "Product $normalizedBarcode"
    ): MappedOpenFoodFactsProduct {
        val brand = product.brands?.trim()?.takeIf { it.isNotEmpty() }
        val quantity = product.quantity?.trim()?.takeIf { it.isNotEmpty() }

        val resolvedName = product.productNameEn?.trim()?.takeIf { it.isNotEmpty() }
            ?: product.productName?.trim()?.takeIf { it.isNotEmpty() }
            ?: brand
            ?: fallbackUnknownName.trim().ifEmpty { normalizedBarcode }

        val nutritionBasisLabel = detectNutritionBasisLabel(quantity)
        val note = buildAttributionNote(brand = brand, quantity = quantity)

        val mappedNutrients = mapNutrients(product.nutriments)
        val nutrientsPer100g = mappedNutrients.nutrients
        val hasMissingCoreNutrients = CORE_NUTRIENT_KEYS.any { !nutrientsPer100g.containsKey(it) }
        val macroSumG = (nutrientsPer100g["protein_g"] ?: 0.0) +
            (nutrientsPer100g["carbs_g"] ?: 0.0) +
            (nutrientsPer100g["fat_g"] ?: 0.0)
        val hasInconsistentMacros = macroSumG > MAX_CONSISTENT_MACRO_SUM_G

        val servingQuantity = product.servingQuantityG?.takeIf { it.isFinite() && it > 0.0 }
        val servingSizeText = product.servingSize?.trim()?.takeIf { it.isNotEmpty() }
        val portions = buildPortions(servingSizeText, servingQuantity)

        return MappedOpenFoodFactsProduct(
            barcode = normalizedBarcode,
            name = resolvedName,
            brand = brand,
            quantity = quantity,
            note = note,
            category = DEFAULT_CATEGORY_CUSTOM,
            nutritionBasisLabel = nutritionBasisLabel,
            servingSizeText = servingSizeText,
            servingQuantityG = servingQuantity,
            nutrientsPer100g = nutrientsPer100g,
            portions = portions,
            hasMissingCoreNutrients = hasMissingCoreNutrients,
            hasInconsistentMacros = hasInconsistentMacros,
            hasImplausibleEnergy = mappedNutrients.hasImplausibleEnergy
        )
    }

    fun toCustomFoodDraft(mapped: MappedOpenFoodFactsProduct) = mapped.toCustomFoodDraft()

    fun detectNutritionBasisLabel(quantity: String?): OffNutritionBasisLabel {
        val trimmed = quantity?.trim() ?: return OffNutritionBasisLabel.PER_100G
        if (trimmed.isEmpty()) return OffNutritionBasisLabel.PER_100G
        return if (LIQUID_QUANTITY_REGEX.containsMatchIn(trimmed)) {
            OffNutritionBasisLabel.PER_100ML
        } else {
            OffNutritionBasisLabel.PER_100G
        }
    }

    fun buildAttributionNote(
        brand: String?,
        quantity: String?,
        existingNote: String? = null
    ): String {
        val base = existingNote?.trim()
        if (!base.isNullOrEmpty()) {
            return if (base.contains(ATTRIBUTION_LINE, ignoreCase = true)) {
                base
            } else {
                "$base\n$ATTRIBUTION_LINE"
            }
        }
        val metaLine = listOfNotNull(
            brand?.trim()?.takeIf { it.isNotEmpty() },
            quantity?.trim()?.takeIf { it.isNotEmpty() }
        ).joinToString(" · ")
        return if (metaLine.isNotEmpty()) {
            "$metaLine\n$ATTRIBUTION_LINE"
        } else {
            ATTRIBUTION_LINE
        }
    }

    private data class MappedNutrientsResult(
        val nutrients: Map<String, Double>,
        val hasImplausibleEnergy: Boolean
    )

    private fun mapNutrients(n: OpenFoodFactsNutriments): MappedNutrientsResult {
        val result = linkedMapOf<String, Double>()

        // Energy order: energy-kcal_100g (kcal); else energy-kj_100g / 4.184; else energy_100g / 4.184.
        // Open Food Facts energy_100g is ALWAYS kJ; energy_unit is only a display hint.
        val rawEnergyKcal = sanitizeNonNegativeFinite(n.energyKcal100g)
            ?: sanitizeNonNegativeFinite(n.energyKj100g)?.let { it / KJ_PER_KCAL }
            ?: sanitizeNonNegativeFinite(n.energy100g)?.let { it / KJ_PER_KCAL }
        var hasImplausibleEnergy = false
        if (rawEnergyKcal != null) {
            if (rawEnergyKcal > MAX_PLAUSIBLE_ENERGY_KCAL_PER_100G) {
                hasImplausibleEnergy = true
            } else {
                result["energy_kcal"] = rawEnergyKcal
            }
        }

        // Core macros (g / 100 g)
        addMassGrams(result, "protein_g", n.proteins100g)
        addMassGrams(result, "carbs_g", n.carbohydrates100g)
        addMassGrams(result, "fat_g", n.fat100g)

        // Lipids & general
        addMassGrams(result, "saturated_fat_g", n.saturatedFat100g)
        addMassGrams(result, "monounsaturated_fat_g", n.monounsaturatedFat100g)
        addMassGrams(result, "polyunsaturated_fat_g", n.polyunsaturatedFat100g)
        addMassGrams(result, "trans_fat_g", n.transFat100g)
        addMassMilligramsFromGrams(result, "cholesterol_mg", n.cholesterol100g)
        addMassGrams(result, "fiber_g", n.fiber100g)
        addMassGrams(result, "sugars_g", n.sugars100g)
        addMassGrams(result, "added_sugars_g", n.addedSugars100g)
        addMassGrams(result, "starch_g", n.starch100g)
        addMassGrams(result, "alcohol_g", n.alcohol100g)
        addMassMilligramsFromGrams(result, "caffeine_mg", n.caffeine100g)

        // Sodium: prefer sodium_100g; otherwise derive from salt_100g / 2.5 (both converted g -> mg)
        val validSodiumG = sanitizeMassGramsPer100g(n.sodium100g)
        val validSaltG = sanitizeMassGramsPer100g(n.salt100g)
        if (validSodiumG != null) {
            result["sodium_mg"] = validSodiumG * 1_000.0
        } else if (validSaltG != null) {
            result["sodium_mg"] = (validSaltG / SALT_TO_SODIUM_DIVISOR) * 1_000.0
        }

        // Minerals (OFF _100g is g / 100 g)
        addMassMilligramsFromGrams(result, "calcium_mg", n.calcium100g)
        addMassMilligramsFromGrams(result, "iron_mg", n.iron100g)
        addMassMilligramsFromGrams(result, "potassium_mg", n.potassium100g)
        addMassMilligramsFromGrams(result, "magnesium_mg", n.magnesium100g)
        addMassMilligramsFromGrams(result, "phosphorus_mg", n.phosphorus100g)
        addMassMilligramsFromGrams(result, "zinc_mg", n.zinc100g)
        addMassMilligramsFromGrams(result, "copper_mg", n.copper100g)
        addMassMilligramsFromGrams(result, "manganese_mg", n.manganese100g)
        addMassMicrogramsFromGrams(result, "selenium_ug", n.selenium100g)

        // Vitamins (OFF _100g is g / 100 g)
        addMassMicrogramsFromGrams(result, "vitamin_a_ug", n.vitaminA100g)
        addMassMilligramsFromGrams(result, "vitamin_c_mg", n.vitaminC100g)
        addMassMicrogramsFromGrams(result, "vitamin_d_ug", n.vitaminD100g)
        addMassMilligramsFromGrams(result, "vitamin_e_mg", n.vitaminE100g)
        addMassMicrogramsFromGrams(result, "vitamin_k_ug", n.vitaminK100g)
        addMassMilligramsFromGrams(result, "vitamin_b1_mg", n.vitaminB1100g)
        addMassMilligramsFromGrams(result, "vitamin_b2_mg", n.vitaminB2100g)
        addMassMilligramsFromGrams(result, "vitamin_b3_mg", n.vitaminPp100g)
        addMassMilligramsFromGrams(result, "vitamin_b5_mg", n.pantothenicAcid100g)
        addMassMilligramsFromGrams(result, "vitamin_b6_mg", n.vitaminB6100g)
        addMassMicrogramsFromGrams(result, "biotin_ug", n.biotin100g)
        addMassMicrogramsFromGrams(result, "folate_ug", n.vitaminB9100g)
        addMassMicrogramsFromGrams(result, "vitamin_b12_ug", n.vitaminB12100g)

        return MappedNutrientsResult(nutrients = result, hasImplausibleEnergy = hasImplausibleEnergy)
    }

    private fun sanitizeNonNegativeFinite(value: Double?): Double? {
        if (value == null || !value.isFinite() || value < 0.0) return null
        return value
    }

    private fun sanitizeMassGramsPer100g(value: Double?): Double? {
        val valid = sanitizeNonNegativeFinite(value) ?: return null
        return if (valid > MAX_MASS_GRAMS_PER_100G) null else valid
    }

    private fun addMassGrams(out: MutableMap<String, Double>, key: String, rawG: Double?) {
        val valid = sanitizeMassGramsPer100g(rawG) ?: return
        out[key] = valid
    }

    private fun addMassMilligramsFromGrams(out: MutableMap<String, Double>, key: String, rawG: Double?) {
        val valid = sanitizeMassGramsPer100g(rawG) ?: return
        out[key] = valid * 1_000.0
    }

    private fun addMassMicrogramsFromGrams(out: MutableMap<String, Double>, key: String, rawG: Double?) {
        val valid = sanitizeMassGramsPer100g(rawG) ?: return
        out[key] = valid * 1_000_000.0
    }

    private fun buildPortions(
        servingSizeText: String?,
        servingQuantityG: Double?
    ): List<CustomPortionInput> {
        val portions = mutableListOf(CustomPortionInput(label = "100 g", gramWeight = 100.0))
        if (servingQuantityG != null && servingQuantityG.isFinite() && servingQuantityG > 0.0) {
            val fallbackLabel = "1 serving (${formatNumber(servingQuantityG)} g)"
            val label = servingSizeText
                ?.takeIf { it.isNotEmpty() && it.length <= MAX_SERVING_LABEL_LENGTH }
                ?: fallbackLabel
            if (!label.equals("100 g", ignoreCase = true)) {
                portions.add(CustomPortionInput(label = label, gramWeight = servingQuantityG))
            }
        }
        return portions
    }

    private fun formatNumber(value: Double): String {
        return if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }

    private val CORE_NUTRIENT_KEYS = listOf(
        "energy_kcal",
        "protein_g",
        "carbs_g",
        "fat_g"
    )
}
