package com.example.recipes.ui

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.customfoods.domain.MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G
import com.example.customfoods.domain.MAX_CUSTOM_FOOD_MACROS_G_PER_100G
import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import com.example.customfoods.ui.parseFlexibleDouble
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodsRepository
import com.example.recipes.data.RecipeDao
import com.example.recipes.data.RecipeDraft
import com.example.recipes.data.RecipeIngredientDraft
import com.example.recipes.data.RecipeRepository
import com.example.recipes.data.SaveRecipeResult
import com.example.recipes.domain.MAX_RECIPE_INGREDIENTS
import com.example.recipes.domain.RecipeIngredientCalculationInput
import com.example.recipes.domain.RecipeRuleIngredient
import com.example.recipes.domain.RecipeRuleValidationError
import com.example.recipes.domain.canAddRecipeIngredient
import com.example.recipes.domain.calculateRecipeNutrients
import com.example.recipes.domain.filterPickerFoods
import com.example.recipes.domain.isRecipeIngredientLimitReached
import com.example.recipes.domain.validateRecipeDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.util.Locale
import kotlin.math.abs

data class RecipeIngredientUiItem(
    val foodId: String,
    val name: String,
    val gramsText: String,
    val isUnavailable: Boolean = false
)

data class RecipePickerResultUi(
    val food: FoodEntity,
    val energyKcalPer100g: Double?
)

data class RecipeErrorMessage(
    @param:StringRes val messageRes: Int,
    val argInt: Int? = null,
    val argStr: String? = null
)

data class RecipePreviewUi(
    val servings: Int = 1,
    val totalWeightG: Double = 0.0,
    val rawIngredientWeightG: Double = 0.0,
    val servingGrams: Double = 0.0,
    val energyKcalPerServing: Double = 0.0,
    val proteinGPerServing: Double = 0.0,
    val carbsGPerServing: Double = 0.0,
    val fatGPerServing: Double = 0.0,
    val energyKcalPer100g: Double? = null,
    val hasCalculation: Boolean = false
)

data class RecipeEditorUiState(
    val isEditMode: Boolean = false,
    val foodId: String? = null,
    val isLoading: Boolean = false,
    val isNotFound: Boolean = false,
    val name: String = "",
    val servingsText: String = "1",
    val cookedWeightText: String = "",
    val ingredients: List<RecipeIngredientUiItem> = emptyList(),
    val preview: RecipePreviewUi = RecipePreviewUi(),
    val showPartialEnergyNotice: Boolean = false,
    val showCookedWeightNotice: Boolean = false,
    val cookedWeightNoticeEnteredG: Double? = null,
    val cookedWeightNoticeRawSumG: Double? = null,
    val hasUnavailableIngredients: Boolean = false,
    val isIngredientLimitReached: Boolean = false,
    val blockingError: RecipeErrorMessage? = null,
    val saveAttempted: Boolean = false,
    val saveErrorMessage: RecipeErrorMessage? = null,
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val showDiscardDialog: Boolean = false,
    val showEditConfirmDialog: Boolean = false,
    val isPickerOpen: Boolean = false,
    val pickerQuery: String = "",
    val pickerResults: List<RecipePickerResultUi> = emptyList(),
    val pendingFocusFoodId: String? = null,
    val showBundledNotice: Boolean = false
) {
    val isSaveButtonEnabled: Boolean
        get() = !isSaving && !isLoading && !isNotFound && blockingError == null
}

sealed interface RecipeEditorEvent {
    data class Saved(val foodId: String, val isEditMode: Boolean) : RecipeEditorEvent
    data object NavigateBack : RecipeEditorEvent
}

private data class RecipeSnapshot(
    val name: String = "",
    val servingsText: String = "1",
    val cookedWeightText: String = "",
    val ingredients: List<Pair<String, String>> = emptyList()
)

private data class RecipeFormState(
    val isLoading: Boolean = false,
    val isNotFound: Boolean = false,
    val name: String = "",
    val servingsText: String = "1",
    val cookedWeightText: String = "",
    val ingredients: List<RecipeIngredientUiItem> = emptyList(),
    val initialSnapshot: RecipeSnapshot = RecipeSnapshot(),
    val saveAttempted: Boolean = false,
    val saveErrorMessage: RecipeErrorMessage? = null,
    val isSaving: Boolean = false,
    val showDiscardDialog: Boolean = false,
    val showEditConfirmDialog: Boolean = false,
    val isPickerOpen: Boolean = false,
    val pendingFocusFoodId: String? = null,
    val showBundledNotice: Boolean = false
)

fun mapSaveRecipeErrorToMessage(
    result: SaveRecipeResult,
    ingredients: List<RecipeIngredientUiItem> = emptyList()
): RecipeErrorMessage? = when (result) {
    is SaveRecipeResult.Success -> null
    SaveRecipeResult.InvalidName -> RecipeErrorMessage(R.string.recipe_error_invalid_name)
    SaveRecipeResult.EmptyIngredients -> RecipeErrorMessage(R.string.recipe_error_empty_ingredients)
    SaveRecipeResult.TooManyIngredients ->
        RecipeErrorMessage(R.string.recipe_error_too_many_ingredients, argInt = MAX_RECIPE_INGREDIENTS)
    is SaveRecipeResult.InvalidGrams -> {
        val ingName = ingredients.firstOrNull { it.foodId == result.foodId }?.name ?: result.foodId
        RecipeErrorMessage(R.string.recipe_error_invalid_grams, argStr = ingName)
    }
    is SaveRecipeResult.InvalidServings -> RecipeErrorMessage(R.string.recipe_error_invalid_servings)
    is SaveRecipeResult.InvalidCookedWeight -> RecipeErrorMessage(R.string.recipe_error_invalid_cooked_weight)
    is SaveRecipeResult.DuplicateIngredient -> RecipeErrorMessage(R.string.recipe_error_duplicate_ingredient)
    is SaveRecipeResult.SelfReference -> RecipeErrorMessage(R.string.recipe_error_self_reference)
    is SaveRecipeResult.UnavailableIngredients -> RecipeErrorMessage(R.string.recipe_error_unavailable_ingredients)
    SaveRecipeResult.RecipeNotFound -> RecipeErrorMessage(R.string.recipe_error_not_found)
    SaveRecipeResult.NoEnergyData -> RecipeErrorMessage(R.string.recipe_error_no_energy_data)
    SaveRecipeResult.EnergyTooHigh -> RecipeErrorMessage(R.string.recipe_error_energy_too_high)
    SaveRecipeResult.MacrosExceed100g -> RecipeErrorMessage(R.string.recipe_error_macros_exceed_100g)
    is SaveRecipeResult.RejectedByCustomFoodRules ->
        RecipeErrorMessage(R.string.recipe_error_rejected_custom_rules)
    SaveRecipeResult.SaveFailed -> RecipeErrorMessage(R.string.recipe_error_save_failed)
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeEditorViewModel(
    savedStateHandle: SavedStateHandle,
    private val recipeRepository: RecipeRepository,
    private val foodsRepository: FoodsRepository
) : ViewModel() {

    private val rawFoodId: String? = savedStateHandle["foodId"]
    val editingFoodId: String? = rawFoodId?.takeIf { it.isNotBlank() }?.let { raw ->
        try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }
    val isEditMode: Boolean = editingFoodId != null

    private val _formState = MutableStateFlow(RecipeFormState(isLoading = isEditMode))
    private val _nutrientCache = MutableStateFlow<Map<String, Map<String, Double>>>(emptyMap())
    private val _pickerQuery = MutableStateFlow("")

    private val _events = Channel<RecipeEditorEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val pickerOpenFlow: Flow<Boolean> = _formState
        .map { it.isPickerOpen }
        .distinctUntilChanged()

    private val addedIngredientIdsFlow: Flow<Set<String>> = _formState
        .map { state -> state.ingredients.map { it.foodId }.toSet() }
        .distinctUntilChanged()

    private val pickerResultsFlow: Flow<List<RecipePickerResultUi>> = combine(
        pickerOpenFlow,
        _pickerQuery,
        addedIngredientIdsFlow
    ) { isOpen, query, addedIds ->
        Triple(isOpen, query, addedIds)
    }.flatMapLatest { (isOpen, query, addedIds) ->
        if (!isOpen || query.trim().isEmpty()) {
            flowOf(emptyList())
        } else {
            foodsRepository.searchFoods(query, null).flatMapLatest { foods ->
                val filtered = filterPickerFoods(foods, addedIds, editingFoodId)
                if (filtered.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    flow {
                        val ids = filtered.map { it.id }.distinct()
                        val nutrients = fetchNutrientsMap(ids)
                        emit(
                            filtered.map { food ->
                                RecipePickerResultUi(
                                    food = food,
                                    energyKcalPer100g = nutrients[food.id]?.get(NUTRIENT_KEY_ENERGY_KCAL)
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    val uiState: StateFlow<RecipeEditorUiState> = combine(
        _formState,
        _nutrientCache,
        _pickerQuery,
        pickerResultsFlow
    ) { form, nutrientCache, pickerQuery, pickerResults ->
        buildUiState(form, nutrientCache, pickerQuery, pickerResults)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecipeEditorUiState(
            isEditMode = isEditMode,
            foodId = editingFoodId,
            isLoading = isEditMode
        )
    )

    init {
        if (editingFoodId != null) {
            loadExistingRecipe(editingFoodId)
        }
    }

    private fun loadExistingRecipe(foodId: String) {
        viewModelScope.launch {
            try {
                val loaded = recipeRepository.loadRecipe(foodId)
                if (loaded == null) {
                    _formState.update {
                        it.copy(
                            isLoading = false,
                            isNotFound = true
                        )
                    }
                    return@launch
                }

                val ingredientIds = loaded.ingredients.map { it.foodId }.distinct()
                val nutrients = fetchNutrientsMap(ingredientIds)
                val cachedNutrients = ingredientIds.associateWith { nutrients[it] ?: emptyMap() }
                _nutrientCache.update { existing -> existing + cachedNutrients }

                val uiIngredients = loaded.ingredients.map { ing ->
                    RecipeIngredientUiItem(
                        foodId = ing.foodId,
                        name = ing.name,
                        gramsText = formatDecimalInput(ing.grams),
                        isUnavailable = ing.foodId in loaded.unavailableIngredientIds
                    )
                }
                val servingsStr = loaded.servings.toString()
                val cookedStr = loaded.cookedWeightG?.let(::formatDecimalInput) ?: ""
                val snapshot = RecipeSnapshot(
                    name = loaded.name,
                    servingsText = servingsStr,
                    cookedWeightText = cookedStr,
                    ingredients = uiIngredients.map { it.foodId to it.gramsText }
                )
                _formState.update {
                    it.copy(
                        isLoading = false,
                        isNotFound = false,
                        name = loaded.name,
                        servingsText = servingsStr,
                        cookedWeightText = cookedStr,
                        ingredients = uiIngredients,
                        initialSnapshot = snapshot,
                        showBundledNotice = loaded.source == "BUNDLED"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _formState.update {
                    it.copy(
                        isLoading = false,
                        isNotFound = true
                    )
                }
            }
        }
    }

    fun onNameChange(value: String) {
        _formState.update { state ->
            if (state.isSaving) state else state.copy(name = value, saveErrorMessage = null)
        }
    }

    fun onServingsChange(value: String) {
        if (!value.all { it.isDigit() }) return
        _formState.update { state ->
            if (state.isSaving) state else state.copy(servingsText = value, saveErrorMessage = null)
        }
    }

    fun onCookedWeightChange(value: String) {
        _formState.update { state ->
            if (state.isSaving) state else state.copy(cookedWeightText = value, saveErrorMessage = null)
        }
    }

    fun onIngredientGramsChange(foodId: String, gramsText: String) {
        _formState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    ingredients = state.ingredients.map { ing ->
                        if (ing.foodId == foodId) ing.copy(gramsText = gramsText) else ing
                    },
                    saveErrorMessage = null
                )
            }
        }
    }

    fun onRemoveIngredient(foodId: String) {
        _formState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    ingredients = state.ingredients.filterNot { it.foodId == foodId },
                    pendingFocusFoodId = if (state.pendingFocusFoodId == foodId) null else state.pendingFocusFoodId,
                    saveErrorMessage = null
                )
            }
        }
    }

    fun openIngredientPicker() {
        val current = _formState.value
        if (current.isSaving || current.isLoading || current.isNotFound) return
        if (isRecipeIngredientLimitReached(current.ingredients.size)) return
        _pickerQuery.value = ""
        _formState.update { it.copy(isPickerOpen = true) }
    }

    fun closeIngredientPicker() {
        _pickerQuery.value = ""
        _formState.update { it.copy(isPickerOpen = false) }
    }

    fun onPickerQueryChange(query: String) {
        _pickerQuery.value = query
    }

    fun onIngredientPicked(food: FoodEntity) {
        val current = _formState.value
        if (current.isSaving) return
        val currentIds = current.ingredients.map { it.foodId }.toSet()
        if (!canAddRecipeIngredient(food.id, currentIds, editingFoodId)) return

        val addedItem = RecipeIngredientUiItem(
            foodId = food.id,
            name = food.description,
            gramsText = "100",
            isUnavailable = false
        )
        _pickerQuery.value = ""
        _formState.update { state ->
            state.copy(
                ingredients = state.ingredients + addedItem,
                isPickerOpen = false,
                pendingFocusFoodId = food.id,
                saveErrorMessage = null
            )
        }

        if (!_nutrientCache.value.containsKey(food.id)) {
            viewModelScope.launch {
                val nutrients = fetchNutrientsMap(listOf(food.id))
                _nutrientCache.update { cache -> cache + nutrients }
            }
        }
    }

    fun consumePendingFocus() {
        _formState.update { it.copy(pendingFocusFoodId = null) }
    }

    fun onBackClicked() {
        val state = uiState.value
        if (state.isPickerOpen) {
            closeIngredientPicker()
            return
        }
        if (state.isDirty) {
            _formState.update { it.copy(showDiscardDialog = true) }
        } else {
            viewModelScope.launch {
                _events.send(RecipeEditorEvent.NavigateBack)
            }
        }
    }

    fun dismissDiscardDialog() {
        _formState.update { it.copy(showDiscardDialog = false) }
    }

    fun confirmDiscard() {
        _formState.update { it.copy(showDiscardDialog = false) }
        viewModelScope.launch {
            _events.send(RecipeEditorEvent.NavigateBack)
        }
    }

    fun dismissEditConfirmDialog() {
        _formState.update { it.copy(showEditConfirmDialog = false) }
    }

    fun onSaveClicked() {
        val snapshotState = uiState.value
        if (snapshotState.isSaving || snapshotState.isLoading || snapshotState.isNotFound) return
        if (snapshotState.blockingError != null) {
            _formState.update {
                it.copy(saveAttempted = true, saveErrorMessage = snapshotState.blockingError)
            }
            return
        }

        val form = _formState.value
        val validationError = validateFormInputs(form)
        if (validationError != null) {
            _formState.update {
                it.copy(saveAttempted = true, saveErrorMessage = validationError)
            }
            return
        }

        if (isEditMode) {
            _formState.update { it.copy(showEditConfirmDialog = true) }
            return
        }

        executeSave(form)
    }

    fun confirmEditSave() {
        val form = _formState.value
        if (form.isSaving || form.isLoading || form.isNotFound) return
        val snapshotState = uiState.value
        if (snapshotState.blockingError != null) {
            _formState.update {
                it.copy(
                    showEditConfirmDialog = false,
                    saveAttempted = true,
                    saveErrorMessage = snapshotState.blockingError
                )
            }
            return
        }
        val validationError = validateFormInputs(form)
        if (validationError != null) {
            _formState.update {
                it.copy(
                    showEditConfirmDialog = false,
                    saveAttempted = true,
                    saveErrorMessage = validationError
                )
            }
            return
        }

        _formState.update { it.copy(showEditConfirmDialog = false) }
        executeSave(_formState.value)
    }

    private fun executeSave(formSnapshot: RecipeFormState) {
        val servings = formSnapshot.servingsText.toIntOrNull() ?: return
        val cookedWeight = if (formSnapshot.cookedWeightText.isBlank()) {
            null
        } else {
            parseFlexibleDouble(formSnapshot.cookedWeightText) ?: return
        }
        val ingredientDrafts = formSnapshot.ingredients.mapNotNull { ing ->
            val grams = parseFlexibleDouble(ing.gramsText) ?: return@mapNotNull null
            RecipeIngredientDraft(
                foodId = ing.foodId,
                name = ing.name,
                grams = grams
            )
        }
        if (ingredientDrafts.size != formSnapshot.ingredients.size) return

        var started = false
        _formState.update { current ->
            if (current.isSaving) {
                current
            } else {
                started = true
                current.copy(
                    isSaving = true,
                    saveAttempted = true,
                    saveErrorMessage = null
                )
            }
        }
        if (!started) return

        val draft = RecipeDraft(
            name = formSnapshot.name.trim(),
            ingredients = ingredientDrafts,
            servings = servings,
            cookedWeightG = cookedWeight
        )

        viewModelScope.launch {
            val result = recipeRepository.saveRecipe(draft, existingFoodId = editingFoodId)
            when (result) {
                is SaveRecipeResult.Success -> {
                    _formState.update { it.copy(isSaving = false) }
                    _events.send(RecipeEditorEvent.Saved(result.foodId, isEditMode))
                }
                else -> {
                    val errorMsg = mapSaveRecipeErrorToMessage(result, formSnapshot.ingredients)
                    _formState.update {
                        it.copy(
                            isSaving = false,
                            saveErrorMessage = errorMsg
                        )
                    }
                }
            }
        }
    }

    private fun validateFormInputs(form: RecipeFormState): RecipeErrorMessage? {
        if (form.name.trim().isEmpty()) {
            return RecipeErrorMessage(R.string.recipe_error_invalid_name)
        }
        if (form.ingredients.isEmpty()) {
            return RecipeErrorMessage(R.string.recipe_error_empty_ingredients)
        }

        val servings = form.servingsText.toIntOrNull() ?: -1
        val cookedWeight = if (form.cookedWeightText.isBlank()) {
            null
        } else {
            parseFlexibleDouble(form.cookedWeightText)
                ?: return RecipeErrorMessage(R.string.recipe_error_invalid_cooked_weight)
        }

        val ruleIngredients = ArrayList<RecipeRuleIngredient>(form.ingredients.size)
        for (ing in form.ingredients) {
            val parsedGrams = parseFlexibleDouble(ing.gramsText)
            if (parsedGrams == null) {
                return RecipeErrorMessage(R.string.recipe_error_invalid_grams, argStr = ing.name)
            }
            ruleIngredients.add(RecipeRuleIngredient(ing.foodId, parsedGrams))
        }

        val errors = validateRecipeDraft(
            name = form.name,
            ingredients = ruleIngredients,
            servings = servings,
            cookedWeightG = cookedWeight,
            selfFoodId = editingFoodId
        )
        if (errors.isEmpty()) return null
        return mapRuleErrorToMessage(errors.first(), form.ingredients)
    }

    private fun mapRuleErrorToMessage(
        error: RecipeRuleValidationError,
        ingredients: List<RecipeIngredientUiItem>
    ): RecipeErrorMessage = when (error) {
        RecipeRuleValidationError.EmptyName -> RecipeErrorMessage(R.string.recipe_error_invalid_name)
        RecipeRuleValidationError.EmptyIngredients -> RecipeErrorMessage(R.string.recipe_error_empty_ingredients)
        RecipeRuleValidationError.TooManyIngredients ->
            RecipeErrorMessage(R.string.recipe_error_too_many_ingredients, argInt = MAX_RECIPE_INGREDIENTS)
        is RecipeRuleValidationError.InvalidIngredientGrams -> {
            val ingName = ingredients.firstOrNull { it.foodId == error.foodId }?.name ?: error.foodId
            RecipeErrorMessage(R.string.recipe_error_invalid_grams, argStr = ingName)
        }
        is RecipeRuleValidationError.InvalidServings -> RecipeErrorMessage(R.string.recipe_error_invalid_servings)
        is RecipeRuleValidationError.InvalidCookedWeight -> RecipeErrorMessage(R.string.recipe_error_invalid_cooked_weight)
        is RecipeRuleValidationError.DuplicateIngredient -> RecipeErrorMessage(R.string.recipe_error_duplicate_ingredient)
        is RecipeRuleValidationError.SelfReferencingIngredient -> RecipeErrorMessage(R.string.recipe_error_self_reference)
    }

    private fun buildUiState(
        form: RecipeFormState,
        nutrientCache: Map<String, Map<String, Double>>,
        pickerQuery: String,
        pickerResults: List<RecipePickerResultUi>
    ): RecipeEditorUiState {
        val currentSnapshot = RecipeSnapshot(
            name = form.name,
            servingsText = form.servingsText,
            cookedWeightText = form.cookedWeightText,
            ingredients = form.ingredients.map { it.foodId to it.gramsText }
        )
        val isDirty = !form.isLoading && !form.isNotFound && currentSnapshot != form.initialSnapshot

        val hasUnavailable = form.ingredients.any { it.isUnavailable }
        val servings = form.servingsText.toIntOrNull()?.takeIf { it > 0 } ?: 1
        val parsedCookedWeight = if (form.cookedWeightText.isBlank()) {
            null
        } else {
            parseFlexibleDouble(form.cookedWeightText)
        }

        val calcInputs = ArrayList<RecipeIngredientCalculationInput>(form.ingredients.size)
        var rawSumG = 0.0
        var withEnergyCount = 0
        for (ing in form.ingredients) {
            val grams = parseFlexibleDouble(ing.gramsText) ?: 0.0
            if (grams.isFinite() && grams > 0.0) {
                rawSumG += grams
            }
            val map = nutrientCache[ing.foodId] ?: emptyMap()
            val energy = map[NUTRIENT_KEY_ENERGY_KCAL]
            if (energy != null && energy.isFinite() && energy >= 0.0) {
                withEnergyCount++
            }
            calcInputs.add(
                RecipeIngredientCalculationInput(
                    foodId = ing.foodId,
                    grams = grams,
                    nutrientsPer100g = map
                )
            )
        }

        val calculation = calculateRecipeNutrients(
            ingredients = calcInputs,
            servings = servings,
            cookedWeightG = parsedCookedWeight?.takeIf { it > 0.0 }
        )
        val hasCalculation = form.ingredients.isNotEmpty() && calculation.totalWeightG > 0.0

        val energyPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_ENERGY_KCAL]
        val proteinPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_PROTEIN_G] ?: 0.0
        val carbsPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_CARBS_G] ?: 0.0
        val fatPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_FAT_G] ?: 0.0

        val showPartialEnergyNotice = form.ingredients.isNotEmpty() &&
            withEnergyCount > 0 &&
            withEnergyCount < form.ingredients.size

        val validEnteredCooked = parsedCookedWeight?.takeIf { it.isFinite() && it > 0.0 }
        val showCookedWeightNotice = validEnteredCooked != null &&
            rawSumG > 0.0 &&
            abs(validEnteredCooked - rawSumG) > 0.01

        val blockingError: RecipeErrorMessage? = when {
            hasUnavailable -> RecipeErrorMessage(R.string.recipe_error_unavailable_ingredients)
            hasCalculation && (energyPer100g == null || energyPer100g < 0.0) ->
                RecipeErrorMessage(R.string.recipe_error_no_energy_data)
            hasCalculation && energyPer100g != null && energyPer100g > MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G ->
                RecipeErrorMessage(R.string.recipe_error_energy_too_high)
            hasCalculation && (proteinPer100g + carbsPer100g + fatPer100g) > MAX_CUSTOM_FOOD_MACROS_G_PER_100G ->
                RecipeErrorMessage(R.string.recipe_error_macros_exceed_100g)
            else -> null
        }

        val preview = RecipePreviewUi(
            servings = servings,
            totalWeightG = calculation.totalWeightG,
            rawIngredientWeightG = rawSumG,
            servingGrams = calculation.servingGrams,
            energyKcalPerServing = calculation.energyKcalPerServing,
            proteinGPerServing = calculation.proteinGPerServing,
            carbsGPerServing = calculation.carbsGPerServing,
            fatGPerServing = calculation.fatGPerServing,
            energyKcalPer100g = energyPer100g,
            hasCalculation = hasCalculation
        )

        return RecipeEditorUiState(
            isEditMode = isEditMode,
            foodId = editingFoodId,
            isLoading = form.isLoading,
            isNotFound = form.isNotFound,
            name = form.name,
            servingsText = form.servingsText,
            cookedWeightText = form.cookedWeightText,
            ingredients = form.ingredients,
            preview = preview,
            showPartialEnergyNotice = showPartialEnergyNotice,
            showCookedWeightNotice = showCookedWeightNotice,
            cookedWeightNoticeEnteredG = validEnteredCooked,
            cookedWeightNoticeRawSumG = if (showCookedWeightNotice) rawSumG else null,
            hasUnavailableIngredients = hasUnavailable,
            isIngredientLimitReached = isRecipeIngredientLimitReached(form.ingredients.size),
            blockingError = blockingError,
            saveAttempted = form.saveAttempted,
            saveErrorMessage = form.saveErrorMessage,
            isDirty = isDirty,
            isSaving = form.isSaving,
            showDiscardDialog = form.showDiscardDialog,
            showEditConfirmDialog = form.showEditConfirmDialog,
            isPickerOpen = form.isPickerOpen,
            pickerQuery = pickerQuery,
            pickerResults = pickerResults,
            pendingFocusFoodId = form.pendingFocusFoodId,
            showBundledNotice = form.showBundledNotice
        )
    }

    private suspend fun fetchNutrientsMap(foodIds: List<String>): Map<String, Map<String, Double>> {
        if (foodIds.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, MutableMap<String, Double>>()
        foodIds.distinct().chunked(SQL_BIND_CHUNK_SIZE).forEach { chunk ->
            val rows = foodsRepository.getNutrientsForFoodIds(chunk)
            for (row in rows) {
                if (!row.amountPer100g.isFinite() || row.amountPer100g < 0.0) continue
                result.getOrPut(row.foodId) { LinkedHashMap() }[row.nutrientKey] = row.amountPer100g
            }
        }
        return result
    }

    private fun formatDecimalInput(value: Double): String {
        if (!value.isFinite()) return ""
        val formatted = String.format(Locale.US, "%.4f", value)
            .trimEnd('0')
            .trimEnd('.')
        return if (formatted.isEmpty()) "0" else formatted
    }

    companion object {
        private const val SQL_BIND_CHUNK_SIZE = 500
    }
}
