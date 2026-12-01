package com.example.customfoods.ui

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.BarcodeNormalizer
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.CustomFoodValidationResult
import com.example.customfoods.domain.CustomFoodValidationWarning
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.DuplicateBarcodeError
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.energyFromMacros
import com.example.customfoods.domain.validateCustomFood
import com.example.foods.data.FoodDao
import com.example.foods.data.FoodsRepository
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.SaltEquivalent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.customfoods.domain.DEFAULT_CATEGORY_SUPPLEMENT
import com.example.customfoods.domain.PORTION_LABEL_ONE_SERVING
import com.example.customfoods.domain.ServingBasis
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID

data class PortionItemUi(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val gramsText: String
)

sealed interface SaltLabelError {
    data object InvalidNumber : SaltLabelError
    data object NegativeValue : SaltLabelError
    data object TooLarge : SaltLabelError
}

private val PLAIN_DECIMAL_REGEX = Regex("""^(\d+(\.\d*)?|\.\d+)$""")

fun parseFlexibleDouble(text: String): Double? {
    val clean = text.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    if (!PLAIN_DECIMAL_REGEX.matches(clean)) return null
    val num = clean.toDoubleOrNull() ?: return null
    if (!num.isFinite() || num < 0.0) return null
    return num
}

data class CustomFoodFormUiState(
    val isEditMode: Boolean = false,
    val foodId: String? = null,
    val name: String = "",
    val category: String = DEFAULT_CATEGORY_CUSTOM,
    val note: String = "",
    val barcode: String = "",
    val duplicateBarcodeError: DuplicateBarcodeError? = null,
    val isSupplement: Boolean = false,
    val supplementForm: String = "",
    val servingBasis: ServingBasis = ServingBasis.PER_100G,
    val servingGramsText: String = "100",
    val energyText: String = "",
    val proteinText: String = "",
    val carbsText: String = "",
    val fatText: String = "",
    val micronutrientValues: Map<String, String> = emptyMap(),
    val portions: List<PortionItemUi> = emptyList(),
    val catalogNutrients: List<NutrientEntity> = emptyList(),
    val micronutrientSearchQuery: String = "",
    val expandedCategories: Set<String> = emptySet(),
    val touchedFields: Set<String> = emptySet(),
    val saveAttempted: Boolean = false,
    val isDirty: Boolean = false,
    val showDiscardDialog: Boolean = false,
    val isSaving: Boolean = false,
    val saveSuccessFoodId: String? = null,
    val loadedPer100gNutrients: Map<String, Double> = emptyMap(),
    val loadedServingGrams: Double? = null,
    val editedNutrientKeys: Set<String> = emptySet(),
    val saltLabelText: String = "",
    val saltLabelError: SaltLabelError? = null
) {
    fun parseFlexibleDouble(text: String): Double? =
        com.example.customfoods.ui.parseFlexibleDouble(text)

    fun isValidNonNegativeFinite(text: String): Boolean {
        if (text.isBlank()) return true
        return parseFlexibleDouble(text) != null
    }

    val hasInvalidServingGrams: Boolean
        get() = servingBasis == ServingBasis.PER_SERVING && !isValidNonNegativeFinite(servingGramsText)

    val hasInvalidEnergy: Boolean
        get() = !isValidNonNegativeFinite(energyText)

    val hasInvalidProtein: Boolean
        get() = !isValidNonNegativeFinite(proteinText)

    val hasInvalidCarbs: Boolean
        get() = !isValidNonNegativeFinite(carbsText)

    val hasInvalidFat: Boolean
        get() = !isValidNonNegativeFinite(fatText)

    val invalidPortionIds: Set<String>
        get() = portions.filter { !isValidNonNegativeFinite(it.gramsText) }.map { it.id }.toSet()

    val invalidMicronutrientKeys: Set<String>
        get() = micronutrientValues.filter { (_, str) -> !isValidNonNegativeFinite(str) }.keys

    val hasAnyNumericFormatError: Boolean
        get() = hasInvalidServingGrams || hasInvalidEnergy || hasInvalidProtein || hasInvalidCarbs || hasInvalidFat || invalidPortionIds.isNotEmpty() || invalidMicronutrientKeys.isNotEmpty() || saltLabelError != null

    fun buildDraft(): CustomFoodDraft {
        val sGrams = if (servingBasis == ServingBasis.PER_100G) {
            100.0
        } else {
            parseFlexibleDouble(servingGramsText) ?: 0.0
        }

        val entered = mutableMapOf<String, Double>()
        parseFlexibleDouble(energyText)?.let { entered["energy_kcal"] = it }
        parseFlexibleDouble(proteinText)?.let { entered["protein_g"] = it }
        parseFlexibleDouble(carbsText)?.let { entered["carbs_g"] = it }
        parseFlexibleDouble(fatText)?.let { entered["fat_g"] = it }

        micronutrientValues.forEach { (key, str) ->
            parseFlexibleDouble(str)?.let { entered[key] = it }
        }

        val exactPer100g = mutableMapOf<String, Double>()
        if (isEditMode) {
            loadedPer100gNutrients.forEach { (key, originalValue) ->
                if (!editedNutrientKeys.contains(key) && entered.containsKey(key)) {
                    if (servingBasis == ServingBasis.PER_100G || (loadedServingGrams != null && sGrams == loadedServingGrams)) {
                        exactPer100g[key] = originalValue
                    }
                }
            }
        }

        val portionInputs = portions.map {
            CustomPortionInput(
                label = it.label.trim(),
                gramWeight = parseFlexibleDouble(it.gramsText) ?: 0.0
            )
        }

        return CustomFoodDraft(
            name = name.trim(),
            category = category.trim().ifEmpty { if (isSupplement) DEFAULT_CATEGORY_SUPPLEMENT else DEFAULT_CATEGORY_CUSTOM },
            note = note.trim().ifEmpty { null },
            barcode = BarcodeNormalizer.normalize(barcode),
            isSupplement = isSupplement,
            supplementForm = if (isSupplement) supplementForm.trim().ifEmpty { null } else null,
            servingBasis = servingBasis,
            servingGrams = sGrams,
            enteredNutrients = entered,
            exactPer100gNutrients = exactPer100g,
            portions = portionInputs
        )
    }

    val validationResult: CustomFoodValidationResult
        get() = validateCustomFood(buildDraft())

    val isSaveEnabled: Boolean
        get() = validationResult.isValid && !hasAnyNumericFormatError && !isSaving

    val hasMacrosEntered: Boolean
        get() {
            val p = parseFlexibleDouble(proteinText)
            val c = parseFlexibleDouble(carbsText)
            val f = parseFlexibleDouble(fatText)
            return p != null || c != null || f != null
        }

    val calculatedEnergyFromMacros: Double?
        get() {
            val p = parseFlexibleDouble(proteinText)
            val c = parseFlexibleDouble(carbsText)
            val f = parseFlexibleDouble(fatText)
            return if (p != null || c != null || f != null) {
                energyFromMacros(p, c, f)
            } else null
        }

    val hasEnergyMacroMismatchWarning: Boolean
        get() = validationResult.warnings.contains(CustomFoodValidationWarning.ENERGY_MACRO_MISMATCH)

    val maxSaltLabelGrams: Double?
        get() = when (servingBasis) {
            ServingBasis.PER_100G -> MAX_SALT_PER_100G_GRAMS
            ServingBasis.PER_SERVING -> parseFlexibleDouble(servingGramsText)?.takeIf { it > 0.0 }
        }

    fun isFieldVisibleError(field: String): Boolean {
        return saveAttempted || touchedFields.contains(field)
    }

    companion object {
        const val MAX_SALT_PER_100G_GRAMS = 100.0
        const val FIELD_NAME = "name"
        const val FIELD_SERVING = "serving"
        const val FIELD_ENERGY = "energy"
        const val FIELD_PROTEIN = "protein"
        const val FIELD_CARBS = "carbs"
        const val FIELD_FAT = "fat"
        const val FIELD_MACROS = "macros"
        const val FIELD_PORTIONS = "portions"
    }
}

class CustomFoodFormViewModel(
    savedStateHandle: SavedStateHandle,
    private val customFoodsRepository: CustomFoodsRepository,
    private val foodsRepository: FoodsRepository,
    private val foodDao: FoodDao,
    private val application: Application
) : ViewModel() {

    private val rawFoodId: String? = savedStateHandle.get<String>("foodId")
    private val rawSourceFoodId: String? = savedStateHandle.get<String>("sourceFoodId")
    private val rawBarcode: String? = savedStateHandle.get<String>("barcode")

    val foodId: String? = rawFoodId?.let { decodeParam(it) }
    val sourceFoodId: String? = rawSourceFoodId?.let { decodeParam(it) }
    private val initialBarcode: String? = rawBarcode
        ?.let { decodeParam(it).trim() }
        ?.takeIf { it.isNotEmpty() && !(it.startsWith("{") && it.endsWith("}")) }
        ?.let { BarcodeNormalizer.normalize(it) ?: it }
    val isEditMode: Boolean = foodId != null

    private val _uiState = MutableStateFlow(
        CustomFoodFormUiState(
            isEditMode = isEditMode,
            foodId = foodId,
            barcode = if (!isEditMode && initialBarcode != null) initialBarcode else "",
            isDirty = !isEditMode && initialBarcode != null
        )
    )
    val uiState: StateFlow<CustomFoodFormUiState> = _uiState.asStateFlow()

    init {
        loadCatalogNutrients()
        if (foodId != null) {
            loadExistingCustomFood(foodId)
        } else if (sourceFoodId != null) {
            loadSourceFood(sourceFoodId)
        }
    }

    private fun decodeParam(param: String): String {
        return try {
            URLDecoder.decode(param, "UTF-8")
        } catch (_: Exception) {
            param
        }
    }

    private fun loadCatalogNutrients() {
        viewModelScope.launch {
            val allNutrients = foodDao.getAllCatalogNutrients()
            _uiState.update { it.copy(catalogNutrients = allNutrients) }
        }
    }

    private fun loadExistingCustomFood(id: String) {
        viewModelScope.launch {
            val food = customFoodsRepository.getCustomFoodByIdDirect(id) ?: return@launch
            val nutrients = customFoodsRepository.getNutrientsDirect(id)
            val portions = customFoodsRepository.getPortionsDirect(id)

            val isSupp = food.isSupplement
            val suppForm = food.supplementForm ?: ""
            val servingPortion = portions.firstOrNull { it.label.trim().equals(PORTION_LABEL_ONE_SERVING, ignoreCase = true) }
            val hasServingPortion = isSupp && servingPortion != null
            val servingWeight = if (hasServingPortion) servingPortion!!.gramWeight else 100.0
            val initialServingGrams = if (hasServingPortion) {
                formatDouble(servingWeight)
            } else {
                "100"
            }
            val initialBasis = if (hasServingPortion) ServingBasis.PER_SERVING else ServingBasis.PER_100G

            val nutrientMap = mutableMapOf<String, String>()
            val loadedPer100g = mutableMapOf<String, Double>()
            var energyVal = ""
            var proteinVal = ""
            var carbsVal = ""
            var fatVal = ""
            val categoriesWithData = mutableSetOf<String>()

            nutrients.forEach { n ->
                loadedPer100g[n.nutrientKey] = n.amountPer100g
                val displayAmount = if (initialBasis == ServingBasis.PER_SERVING) {
                    (n.amountPer100g * servingWeight) / 100.0
                } else {
                    n.amountPer100g
                }
                val formatted = formatDouble(displayAmount)
                when (n.nutrientKey) {
                    "energy_kcal" -> energyVal = formatted
                    "protein_g" -> proteinVal = formatted
                    "carbs_g" -> carbsVal = formatted
                    "fat_g" -> fatVal = formatted
                    else -> {
                        nutrientMap[n.nutrientKey] = formatted
                    }
                }
            }

            // Find categories for micronutrients with data
            val catalog = foodDao.getAllCatalogNutrients()
            catalog.forEach { catNutrient ->
                if (nutrientMap.containsKey(catNutrient.key)) {
                    categoriesWithData.add(catNutrient.group)
                }
            }

            val portionItems = portions.map {
                PortionItemUi(
                    id = it.id.toString(),
                    label = it.label,
                    gramsText = formatDouble(it.gramWeight)
                )
            }

            _uiState.update {
                it.copy(
                    isEditMode = true,
                    foodId = id,
                    name = food.name,
                    category = food.category,
                    note = food.note ?: "",
                    barcode = food.barcode ?: "",
                    duplicateBarcodeError = null,
                    isSupplement = isSupp,
                    supplementForm = suppForm,
                    servingBasis = initialBasis,
                    servingGramsText = initialServingGrams,
                    energyText = energyVal,
                    proteinText = proteinVal,
                    carbsText = carbsVal,
                    fatText = fatVal,
                    micronutrientValues = nutrientMap,
                    portions = portionItems,
                    expandedCategories = categoriesWithData,
                    isDirty = false,
                    loadedPer100gNutrients = loadedPer100g,
                    loadedServingGrams = if (initialBasis == ServingBasis.PER_SERVING) servingWeight else 100.0,
                    editedNutrientKeys = emptySet(),
                    saltLabelText = "",
                    saltLabelError = null
                )
            }
        }
    }

    private fun loadSourceFood(sourceId: String) {
        viewModelScope.launch {
            val food = foodsRepository.getFoodById(sourceId).first() ?: return@launch
            val nutrients = foodsRepository.getNutrients(sourceId).first()
            val portions = foodsRepository.getPortions(sourceId).first()

            val nutrientMap = mutableMapOf<String, String>()
            var energyVal = ""
            var proteinVal = ""
            var carbsVal = ""
            var fatVal = ""
            val categoriesWithData = mutableSetOf<String>()

            nutrients.forEach { n ->
                val amt = n.amountPer100g
                if (amt != null && amt >= 0.0) {
                    val formatted = formatDouble(amt)
                    when (n.nutrientKey) {
                        "energy_kcal" -> energyVal = formatted
                        "protein_g" -> proteinVal = formatted
                        "carbs_g" -> carbsVal = formatted
                        "fat_g" -> fatVal = formatted
                        else -> {
                            nutrientMap[n.nutrientKey] = formatted
                            categoriesWithData.add(n.group)
                        }
                    }
                }
            }

            val portionItems = portions.map {
                PortionItemUi(
                    id = it.id.toString(),
                    label = it.label,
                    gramsText = formatDouble(it.gramWeight)
                )
            }

            val cloneName = application.getString(R.string.custom_food_clone_name_format, food.description)

            _uiState.update {
                it.copy(
                    isEditMode = false,
                    foodId = null,
                    name = cloneName,
                    category = food.category,
                    note = "",
                    servingBasis = ServingBasis.PER_100G,
                    servingGramsText = "100",
                    energyText = energyVal,
                    proteinText = proteinVal,
                    carbsText = carbsVal,
                    fatText = fatVal,
                    micronutrientValues = nutrientMap,
                    portions = portionItems,
                    expandedCategories = categoriesWithData,
                    isDirty = true
                )
            }
        }
    }

    private fun formatDouble(value: Double): String {
        if (!value.isFinite()) return ""
        return if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    fun onNameChange(newName: String) {
        _uiState.update {
            it.copy(
                name = newName,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_NAME,
                isDirty = true
            )
        }
    }

    fun onCategoryChange(newCategory: String) {
        _uiState.update {
            it.copy(
                category = newCategory,
                isDirty = true
            )
        }
    }

    fun onNoteChange(newNote: String) {
        _uiState.update {
            it.copy(
                note = newNote,
                isDirty = true
            )
        }
    }

    fun onBarcodeChange(newBarcode: String) {
        _uiState.update {
            it.copy(
                barcode = newBarcode,
                duplicateBarcodeError = null,
                isDirty = true
            )
        }
    }

    fun onBarcodeScanned(scannedBarcode: String) {
        val normalized = BarcodeNormalizer.normalize(scannedBarcode) ?: scannedBarcode.trim()
        _uiState.update {
            it.copy(
                barcode = normalized,
                duplicateBarcodeError = null,
                isDirty = true
            )
        }
    }

    fun onIsSupplementChanged(isSupplement: Boolean) {
        _uiState.update { current ->
            val newCategory = if (isSupplement && (current.category == DEFAULT_CATEGORY_CUSTOM || current.category.isBlank())) {
                DEFAULT_CATEGORY_SUPPLEMENT
            } else current.category

            val newServingBasis = if (isSupplement) ServingBasis.PER_SERVING else current.servingBasis
            val newServingGrams = if (isSupplement && (current.servingGramsText == "100" || current.servingGramsText.isBlank())) "1" else current.servingGramsText
            val newEnergy = if (isSupplement && current.energyText.isBlank()) "0" else current.energyText

            current.copy(
                isSupplement = isSupplement,
                category = newCategory,
                servingBasis = newServingBasis,
                servingGramsText = newServingGrams,
                energyText = newEnergy,
                saltLabelText = if (isSupplement) "" else current.saltLabelText,
                saltLabelError = if (isSupplement) null else current.saltLabelError,
                isDirty = true
            )
        }
    }

    fun onSupplementFormChanged(form: String) {
        val trimmed = if (form.length > 60) form.take(60) else form
        _uiState.update { it.copy(supplementForm = trimmed, isDirty = true) }
    }

    fun onServingBasisChange(newBasis: ServingBasis) {
        if (_uiState.value.isEditMode || _uiState.value.isSupplement) return // Fixed if edit mode or supplement
        _uiState.update { current ->
            val updated = current.copy(
                servingBasis = newBasis,
                touchedFields = current.touchedFields + CustomFoodFormUiState.FIELD_SERVING,
                isDirty = true
            )
            if (updated.saltLabelText.trim().isNotEmpty()) {
                applySaltLabelInput(updated, updated.saltLabelText)
            } else {
                updated
            }
        }
    }

    fun onServingGramsChange(newGramsText: String) {
        if (_uiState.value.isEditMode && !_uiState.value.isSupplement) return
        _uiState.update { current ->
            val updated = current.copy(
                servingGramsText = newGramsText,
                touchedFields = current.touchedFields + CustomFoodFormUiState.FIELD_SERVING,
                isDirty = true
            )
            if (!updated.isSupplement && updated.saltLabelText.trim().isNotEmpty()) {
                applySaltLabelInput(updated, updated.saltLabelText)
            } else {
                updated
            }
        }
    }

    fun onEnergyChange(newEnergy: String) {
        _uiState.update {
            it.copy(
                energyText = newEnergy,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_ENERGY,
                editedNutrientKeys = it.editedNutrientKeys + "energy_kcal",
                isDirty = true
            )
        }
    }

    fun onProteinChange(newProtein: String) {
        _uiState.update {
            it.copy(
                proteinText = newProtein,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_PROTEIN + CustomFoodFormUiState.FIELD_MACROS,
                editedNutrientKeys = it.editedNutrientKeys + "protein_g",
                isDirty = true
            )
        }
    }

    fun onCarbsChange(newCarbs: String) {
        _uiState.update {
            it.copy(
                carbsText = newCarbs,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_CARBS + CustomFoodFormUiState.FIELD_MACROS,
                editedNutrientKeys = it.editedNutrientKeys + "carbs_g",
                isDirty = true
            )
        }
    }

    fun onFatChange(newFat: String) {
        _uiState.update {
            it.copy(
                fatText = newFat,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_FAT + CustomFoodFormUiState.FIELD_MACROS,
                editedNutrientKeys = it.editedNutrientKeys + "fat_g",
                isDirty = true
            )
        }
    }

    fun calculateEnergyFromMacrosAction() {
        val calc = _uiState.value.calculatedEnergyFromMacros ?: return
        _uiState.update {
            it.copy(
                energyText = String.format(Locale.US, "%.0f", calc),
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_ENERGY,
                editedNutrientKeys = it.editedNutrientKeys + "energy_kcal",
                isDirty = true
            )
        }
    }

    fun onMicronutrientChange(nutrientKey: String, newValue: String) {
        _uiState.update {
            val updated = it.micronutrientValues.toMutableMap()
            if (newValue.trim().isEmpty()) {
                updated.remove(nutrientKey)
            } else {
                updated[nutrientKey] = newValue
            }
            it.copy(
                micronutrientValues = updated,
                editedNutrientKeys = it.editedNutrientKeys + nutrientKey,
                saltLabelText = if (nutrientKey == "sodium_mg") "" else it.saltLabelText,
                saltLabelError = if (nutrientKey == "sodium_mg") null else it.saltLabelError,
                isDirty = true
            )
        }
    }

    /**
     * Converts package-label salt (g) into sodium (mg) live without storing salt as a nutrient.
     * - Blank input clears helper error and leaves sodium untouched.
     * - Negative, malformed, or over-limit (> 100 g per 100 g, or > serving grams per serving)
     *   input keeps the last valid sodium intact and emits a typed [SaltLabelError],
     *   disabling save until corrected or cleared.
     * - Valid input preserves [newSaltText] cleanly (no re-entrant modification) and updates `sodium_mg`.
     */
    fun onSaltLabelChange(newSaltText: String) {
        _uiState.update { current ->
            applySaltLabelInput(current, newSaltText)
        }
    }

    private fun applySaltLabelInput(
        current: CustomFoodFormUiState,
        newSaltText: String
    ): CustomFoodFormUiState {
        val trimmed = newSaltText.trim()
        if (trimmed.isEmpty()) {
            return current.copy(
                saltLabelText = newSaltText,
                saltLabelError = null
            )
        }

        if (trimmed.startsWith('-')) {
            val magnitude = trimmed.drop(1)
            val err = if (current.parseFlexibleDouble(magnitude) != null) {
                SaltLabelError.NegativeValue
            } else {
                SaltLabelError.InvalidNumber
            }
            return current.copy(
                saltLabelText = newSaltText,
                saltLabelError = err,
                isDirty = true
            )
        }

        val parsedSalt = current.parseFlexibleDouble(newSaltText)
        if (parsedSalt == null) {
            return current.copy(
                saltLabelText = newSaltText,
                saltLabelError = SaltLabelError.InvalidNumber,
                isDirty = true
            )
        }

        val limit = current.maxSaltLabelGrams
        if (limit != null && parsedSalt > limit) {
            return current.copy(
                saltLabelText = newSaltText,
                saltLabelError = SaltLabelError.TooLarge,
                isDirty = true
            )
        }

        val derivedSodiumText = SaltEquivalent.formatDerivedSodiumText(parsedSalt)
        val updatedMicronutrients = current.micronutrientValues.toMutableMap()
        if (derivedSodiumText != null) {
            updatedMicronutrients["sodium_mg"] = derivedSodiumText
        }
        return current.copy(
            saltLabelText = newSaltText,
            saltLabelError = null,
            micronutrientValues = updatedMicronutrients,
            editedNutrientKeys = current.editedNutrientKeys + "sodium_mg",
            isDirty = true
        )
    }

    fun onMicronutrientSearchQueryChange(query: String) {
        _uiState.update { it.copy(micronutrientSearchQuery = query) }
    }

    fun toggleCategoryExpanded(group: String) {
        _uiState.update {
            val set = it.expandedCategories.toMutableSet()
            if (set.contains(group)) {
                set.remove(group)
            } else {
                set.add(group)
            }
            it.copy(expandedCategories = set)
        }
    }

    fun addPortion() {
        _uiState.update {
            val updated = it.portions.toMutableList()
            updated.add(PortionItemUi(label = "", gramsText = ""))
            it.copy(
                portions = updated,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_PORTIONS,
                isDirty = true
            )
        }
    }

    fun updatePortion(id: String, newLabel: String, newGramsText: String) {
        _uiState.update {
            val updated = it.portions.map { p ->
                if (p.id == id) p.copy(label = newLabel, gramsText = newGramsText) else p
            }
            it.copy(
                portions = updated,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_PORTIONS,
                isDirty = true
            )
        }
    }

    fun removePortion(id: String) {
        _uiState.update {
            val updated = it.portions.filterNot { p -> p.id == id }
            it.copy(
                portions = updated,
                touchedFields = it.touchedFields + CustomFoodFormUiState.FIELD_PORTIONS,
                isDirty = true
            )
        }
    }

    fun onSave() {
        _uiState.update { it.copy(saveAttempted = true, duplicateBarcodeError = null) }
        val draft = _uiState.value.buildDraft()
        val validation = validateCustomFood(draft)
        if (!validation.isValid || _uiState.value.hasAnyNumericFormatError) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            when (
                val result = customFoodsRepository.saveCustomFoodWithResult(
                    draft = draft,
                    existingId = if (isEditMode) foodId else null
                )
            ) {
                is SaveCustomFoodResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            saveSuccessFoodId = result.foodId,
                            duplicateBarcodeError = null
                        )
                    }
                }
                is SaveCustomFoodResult.DuplicateBarcode -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            duplicateBarcodeError = DuplicateBarcodeError(
                                existingFoodId = result.existingFoodId,
                                existingFoodName = result.existingFoodName,
                                barcode = result.barcode
                            )
                        )
                    }
                }
            }
        }
    }

    fun showDiscardDialog() {
        _uiState.update { it.copy(showDiscardDialog = true) }
    }

    fun dismissDiscardDialog() {
        _uiState.update { it.copy(showDiscardDialog = false) }
    }
}
