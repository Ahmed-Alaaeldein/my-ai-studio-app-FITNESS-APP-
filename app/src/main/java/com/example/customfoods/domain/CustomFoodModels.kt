package com.example.customfoods.domain

enum class CustomFoodValidationError {
    EMPTY_NAME,
    MISSING_ENERGY,
    NEGATIVE_VALUE,
    ENERGY_EXCEEDS_MAXIMUM,
    MACROS_EXCEED_100G,
    INVALID_PORTION,
    DUPLICATE_PORTION_LABEL,
    INVALID_SERVING
}

enum class CustomFoodValidationWarning {
    ENERGY_MACRO_MISMATCH
}

data class CustomFoodValidationResult(
    val errors: List<CustomFoodValidationError> = emptyList(),
    val warnings: List<CustomFoodValidationWarning> = emptyList()
) {
    val isValid: Boolean get() = errors.isEmpty()
}

const val PORTION_LABEL_ONE_SERVING = "1 serving"
const val DEFAULT_CATEGORY_CUSTOM = "Custom"
const val DEFAULT_CATEGORY_SUPPLEMENT = "Supplement"

enum class ServingBasis {
    PER_100G,
    PER_SERVING
}

data class CustomPortionInput(
    val label: String,
    val gramWeight: Double
)

data class DuplicateBarcodeError(
    val existingFoodId: String,
    val existingFoodName: String,
    val barcode: String
)

sealed interface SaveCustomFoodResult {
    data class Success(val foodId: String) : SaveCustomFoodResult
    data class DuplicateBarcode(
        val existingFoodId: String,
        val existingFoodName: String,
        val barcode: String
    ) : SaveCustomFoodResult
}

data class CustomFoodDraft(
    val name: String,
    val category: String = DEFAULT_CATEGORY_CUSTOM,
    val note: String? = null,
    val barcode: String? = null,
    val isSupplement: Boolean = false,
    val supplementForm: String? = null,
    val servingBasis: ServingBasis = ServingBasis.PER_100G,
    val servingGrams: Double = 100.0,
    val enteredNutrients: Map<String, Double> = emptyMap(),
    val exactPer100gNutrients: Map<String, Double> = emptyMap(),
    val portions: List<CustomPortionInput> = emptyList()
)
