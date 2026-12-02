package com.example.foods.ui

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.domain.SaltEquivalent
import com.example.foods.domain.ServingCalculator
import com.example.ui.navigation.FoodDiaryNavArgs
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class CalculatedNutrientItem(
    val key: String,
    val name: String,
    val unit: String,
    val group: String,
    val displayOrder: Int,
    val amount: Double?,
    val formattedDisplay: String,
    val saltEquivalentGrams: Double? = null
)

data class FoodDetailUiState(
    val food: FoodEntity? = null,
    val portions: List<FoodPortionEntity> = emptyList(),
    val amountInput: String = "100",
    val selectedUnit: String = "g",
    val selectedMeal: MealType = MealType.BREAKFAST,
    val selectedDate: LocalDate = LocalDate.now(),
    val calculatedGrams: Double = 100.0,
    val isAmountValid: Boolean = true,
    val groupedNutrients: Map<String, List<CalculatedNutrientItem>> = emptyMap(),
    val isCustomFood: Boolean = false,
    val isSupplement: Boolean = false,
    val supplementForm: String? = null,
    val isRecipe: Boolean = false,
    val isEstimateRecipe: Boolean = false
)

sealed interface FoodDetailEvent {
    data class AddedToDiary(val foodName: String, val mealName: String) : FoodDetailEvent
    data class Error(@StringRes val messageResId: Int) : FoodDetailEvent
}

private data class FoodReferenceData(
    val food: FoodEntity? = null,
    val portions: List<FoodPortionEntity> = emptyList(),
    val nutrients: List<FoodNutrientDetail> = emptyList(),
    val isSupplement: Boolean = false,
    val supplementForm: String? = null,
    val isRecipe: Boolean = false,
    val isEstimateRecipe: Boolean = false
)

private data class RecipeFlags(
    val isRecipe: Boolean = false,
    val isEstimate: Boolean = false
)

private data class ServingInputData(
    val amountStr: String,
    val unit: String,
    val meal: MealType,
    val date: LocalDate
)

class FoodDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val foodsRepository: FoodsRepository,
    private val diaryRepository: DiaryRepository,
    private val customFoodsRepository: com.example.customfoods.data.CustomFoodsRepository? = null,
    private val recipeRepository: com.example.recipes.data.RecipeRepository? = null
) : ViewModel() {

    private val rawFoodId: String = checkNotNull(savedStateHandle["foodId"])
    val foodId: String = try {
        java.net.URLDecoder.decode(rawFoodId, "UTF-8")
    } catch (_: Exception) {
        rawFoodId
    }
    val isCustom: Boolean = com.example.customfoods.domain.isCustomId(foodId)

    private val prefillArgs = FoodDiaryNavArgs.readPrefillServing(savedStateHandle)

    private val _amountInput = MutableStateFlow(
        prefillArgs.first?.let {
            String.format(java.util.Locale.ROOT, "%.4f", it).trimEnd('0').trimEnd('.')
        } ?: "100"
    )
    val amountInput: StateFlow<String> = _amountInput.asStateFlow()

    private val _selectedUnit = MutableStateFlow(prefillArgs.second ?: "g")
    val selectedUnit: StateFlow<String> = _selectedUnit.asStateFlow()

    private val initialNavArgs = FoodDiaryNavArgs.readFromSavedStateHandle(savedStateHandle)

    private val _selectedMeal = MutableStateFlow(initialNavArgs.first ?: MealType.BREAKFAST)
    val selectedMeal: StateFlow<MealType> = _selectedMeal.asStateFlow()

    private val _selectedDate = MutableStateFlow(initialNavArgs.second ?: LocalDate.now())
    val selectedDate: StateFlow<LocalDate> = _selectedDate.asStateFlow()

    private val _eventChannel = Channel<FoodDetailEvent>()
    val events = _eventChannel.receiveAsFlow()

    private val customFoodFlow = if (isCustom && customFoodsRepository != null) {
        customFoodsRepository.getCustomFoodById(foodId)
    } else {
        kotlinx.coroutines.flow.flowOf(null)
    }

    private val recipeFlagsFlow: Flow<RecipeFlags> = if (isCustom && recipeRepository != null) {
        combine(
            recipeRepository.observeRecipeFoodIds(),
            recipeRepository.observeEstimateFoodIds()
        ) { recipeIds, estimateIds ->
            RecipeFlags(
                isRecipe = foodId in recipeIds,
                isEstimate = foodId in estimateIds
            )
        }
    } else {
        kotlinx.coroutines.flow.flowOf(RecipeFlags())
    }

    private val foodReferenceFlow: Flow<FoodReferenceData> = combine(
        foodsRepository.getFoodById(foodId),
        foodsRepository.getPortions(foodId),
        foodsRepository.getNutrients(foodId),
        customFoodFlow,
        recipeFlagsFlow
    ) { food, portions, nutrients, customFood, recipeFlags ->
        FoodReferenceData(
            food = food,
            portions = portions,
            nutrients = nutrients,
            isSupplement = customFood?.isSupplement ?: false,
            supplementForm = customFood?.supplementForm,
            isRecipe = recipeFlags.isRecipe,
            isEstimateRecipe = recipeFlags.isEstimate
        )
    }

    init {
        viewModelScope.launch {
            foodsRepository.getFoodById(foodId).collectLatest { food ->
                if (food == null) {
                    _eventChannel.send(FoodDetailEvent.Error(R.string.food_no_longer_available))
                }
            }
        }
        val requestedUnit = prefillArgs.second
        if (requestedUnit != null) {
            viewModelScope.launch {
                val ref = foodReferenceFlow.firstOrNull { it.food != null }
                if (ref != null) {
                    val standardUnits = setOf("g", "grams", "oz", "ounces")
                    val isStandard = standardUnits.any { it.equals(requestedUnit, ignoreCase = true) }
                    val matchesPortion = ref.portions.any { it.label.equals(requestedUnit, ignoreCase = true) }
                    if (!isStandard && !matchesPortion) {
                        _selectedUnit.value = "g"
                        _amountInput.value = "100"
                    }
                }
            }
        }
    }

    private val servingInputFlow: Flow<ServingInputData> = combine(
        _amountInput,
        _selectedUnit,
        _selectedMeal,
        _selectedDate
    ) { amount, unit, meal, date ->
        ServingInputData(amount, unit, meal, date)
    }

    val uiState: StateFlow<FoodDetailUiState> = combine(
        foodReferenceFlow,
        servingInputFlow
    ) { ref, input ->
        val parsedAmount = input.amountStr.toDoubleOrNull()
        val isValid = ServingCalculator.isValidAmount(parsedAmount)
        val validAmount = if (isValid && parsedAmount != null) parsedAmount else 0.0

        val portionWeight = ref.portions.firstOrNull { it.label == input.unit }?.gramWeight
        val totalGrams = if (isValid) {
            ServingCalculator.calculateGrams(
                amount = validAmount,
                unit = input.unit,
                portionGramWeight = portionWeight
            )
        } else {
            0.0
        }

        val calculatedItems = ref.nutrients.map { item ->
            val computedAmount = if (item.amountPer100g != null) {
                ServingCalculator.nutrientAmount(
                    per100g = item.amountPer100g,
                    grams = totalGrams
                )
            } else {
                null
            }
            CalculatedNutrientItem(
                key = item.nutrientKey,
                name = item.nutrientName,
                unit = item.unit,
                group = item.group,
                displayOrder = item.displayOrder,
                amount = computedAmount,
                formattedDisplay = if (computedAmount != null) {
                    ServingCalculator.formatForDisplay(item.nutrientKey, computedAmount)
                } else {
                    "–"
                },
                saltEquivalentGrams = if (item.nutrientKey == "sodium_mg" && computedAmount != null) {
                    SaltEquivalent.saltGramsFromSodiumMg(computedAmount)
                } else {
                    null
                }
            )
        }

        val grouped = calculatedItems.groupBy { it.group }

        FoodDetailUiState(
            food = ref.food,
            portions = ref.portions,
            amountInput = input.amountStr,
            selectedUnit = input.unit,
            selectedMeal = input.meal,
            selectedDate = input.date,
            calculatedGrams = totalGrams,
            isAmountValid = isValid,
            groupedNutrients = grouped,
            isCustomFood = isCustom,
            isSupplement = ref.isSupplement,
            supplementForm = ref.supplementForm,
            isRecipe = ref.isRecipe,
            isEstimateRecipe = ref.isEstimateRecipe
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FoodDetailUiState()
    )

    fun onAmountChanged(newAmount: String) {
        _amountInput.value = newAmount
    }

    fun onUnitSelected(unit: String) {
        _selectedUnit.value = unit
        // Reset amount: "100" when the unit is g, "1" for oz or any portion
        _amountInput.value = if (unit.equals("g", ignoreCase = true)) "100" else "1"
    }

    fun onMealSelected(meal: MealType) {
        _selectedMeal.value = meal
    }

    fun onDateSelected(date: LocalDate) {
        _selectedDate.value = date
    }

    fun addToDiary() {
        val currentState = uiState.value
        val food = currentState.food ?: return
        val parsedAmount = currentState.amountInput.toDoubleOrNull()

        if (!ServingCalculator.isValidAmount(parsedAmount) || parsedAmount == null) {
            viewModelScope.launch {
                _eventChannel.send(FoodDetailEvent.Error(R.string.error_invalid_amount))
            }
            return
        }

        viewModelScope.launch {
            val entry = DiaryEntryEntity(
                date = currentState.selectedDate.toEpochDay(),
                meal = currentState.selectedMeal.name,
                foodId = food.id,
                foodName = food.description,
                grams = currentState.calculatedGrams,
                servingLabel = currentState.selectedUnit,
                servingAmount = parsedAmount,
                loggedAt = System.currentTimeMillis()
            )
            diaryRepository.insertEntry(entry)
            _eventChannel.send(FoodDetailEvent.AddedToDiary(food.description, currentState.selectedMeal.name))
        }
    }
}
