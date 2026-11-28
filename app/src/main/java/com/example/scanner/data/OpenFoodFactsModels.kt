package com.example.scanner.data

import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.customfoods.domain.ServingBasis

enum class OnlineLookupError {
    NO_CONNECTION,
    TIMEOUT,
    SERVER_ERROR,
    INVALID_RESPONSE,
    RATE_LIMITED
}

enum class OffNutritionBasisLabel {
    PER_100G,
    PER_100ML
}

data class OpenFoodFactsNutriments(
    val energyKcal100g: Double? = null,
    val energyKj100g: Double? = null,
    val energy100g: Double? = null,
    val energyUnit: String? = null,
    val proteins100g: Double? = null,
    val carbohydrates100g: Double? = null,
    val fat100g: Double? = null,
    val saturatedFat100g: Double? = null,
    val monounsaturatedFat100g: Double? = null,
    val polyunsaturatedFat100g: Double? = null,
    val transFat100g: Double? = null,
    val cholesterol100g: Double? = null,
    val fiber100g: Double? = null,
    val sugars100g: Double? = null,
    val addedSugars100g: Double? = null,
    val starch100g: Double? = null,
    val alcohol100g: Double? = null,
    val caffeine100g: Double? = null,
    val sodium100g: Double? = null,
    val salt100g: Double? = null,
    val calcium100g: Double? = null,
    val iron100g: Double? = null,
    val potassium100g: Double? = null,
    val magnesium100g: Double? = null,
    val phosphorus100g: Double? = null,
    val zinc100g: Double? = null,
    val copper100g: Double? = null,
    val manganese100g: Double? = null,
    val selenium100g: Double? = null,
    val vitaminA100g: Double? = null,
    val vitaminC100g: Double? = null,
    val vitaminD100g: Double? = null,
    val vitaminE100g: Double? = null,
    val vitaminK100g: Double? = null,
    val vitaminB1100g: Double? = null,
    val vitaminB2100g: Double? = null,
    val vitaminPp100g: Double? = null,
    val pantothenicAcid100g: Double? = null,
    val vitaminB6100g: Double? = null,
    val biotin100g: Double? = null,
    val vitaminB9100g: Double? = null,
    val vitaminB12100g: Double? = null
)

data class OpenFoodFactsProduct(
    val code: String,
    val productNameEn: String? = null,
    val productName: String? = null,
    val brands: String? = null,
    val quantity: String? = null,
    val servingSize: String? = null,
    val servingQuantityG: Double? = null,
    val nutriments: OpenFoodFactsNutriments = OpenFoodFactsNutriments()
)

sealed interface OpenFoodFactsResult {
    data class Found(
        val product: OpenFoodFactsProduct,
        val queriedBarcode: String
    ) : OpenFoodFactsResult

    data class NotFound(
        val barcode: String
    ) : OpenFoodFactsResult

    data class Error(
        val error: OnlineLookupError
    ) : OpenFoodFactsResult
}

data class MappedOpenFoodFactsProduct(
    val barcode: String,
    val name: String,
    val brand: String? = null,
    val quantity: String? = null,
    val note: String,
    val category: String = DEFAULT_CATEGORY_CUSTOM,
    val nutritionBasisLabel: OffNutritionBasisLabel = OffNutritionBasisLabel.PER_100G,
    val servingSizeText: String? = null,
    val servingQuantityG: Double? = null,
    val nutrientsPer100g: Map<String, Double> = emptyMap(),
    val portions: List<CustomPortionInput> = emptyList(),
    val hasMissingCoreNutrients: Boolean = false,
    val hasInconsistentMacros: Boolean = false,
    val hasImplausibleEnergy: Boolean = false
) {
    val showIncompleteBanner: Boolean
        get() = hasMissingCoreNutrients || hasInconsistentMacros || hasImplausibleEnergy

    fun toCustomFoodDraft(): CustomFoodDraft {
        return CustomFoodDraft(
            name = name,
            category = category,
            note = note,
            barcode = barcode,
            isSupplement = false,
            supplementForm = null,
            servingBasis = ServingBasis.PER_100G,
            servingGrams = 100.0,
            enteredNutrients = nutrientsPer100g,
            exactPer100gNutrients = nutrientsPer100g,
            portions = portions
        )
    }
}

interface OpenFoodFactsClient {
    suspend fun fetchProduct(barcode: String): OpenFoodFactsResult
}
