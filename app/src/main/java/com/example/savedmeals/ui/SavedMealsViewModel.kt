package com.example.savedmeals.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.diary.domain.aggregateDayMacros
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodsRepository
import com.example.savedmeals.data.RenameMealResult
import com.example.savedmeals.data.SaveMealResult
import com.example.savedmeals.data.SavedMealItemEntity
import com.example.savedmeals.data.SavedMealWithItems
import com.example.savedmeals.data.SavedMealsRepository
import com.example.savedmeals.domain.SavedMealItemDraft
import com.example.savedmeals.domain.SavedMealRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SavedMealUiItem(
    val id: Long,
    val name: String,
    val itemCount: Int,
    val totalCaloriesKcal: Double,
    val unavailableCount: Int,
    val items: List<SavedMealItemEntity>
)

data class SavedMealsSheetUiState(
    val isLoading: Boolean = true,
    val meals: List<SavedMealUiItem> = emptyList(),
    @StringRes val errorMessageResId: Int? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class SavedMealsViewModel(
    private val savedMealsRepository: SavedMealsRepository,
    private val foodsRepository: FoodsRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _saveErrorResId = MutableStateFlow<Int?>(null)
    val saveErrorResId: StateFlow<Int?> = _saveErrorResId.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _renameErrorResId = MutableStateFlow<Int?>(null)
    val renameErrorResId: StateFlow<Int?> = _renameErrorResId.asStateFlow()

    private val _isRenaming = MutableStateFlow(false)
    val isRenaming: StateFlow<Boolean> = _isRenaming.asStateFlow()

    val sheetState: StateFlow<SavedMealsSheetUiState> = savedMealsRepository
        .observeSavedMeals()
        .mapLatest { meals -> buildSheetState(meals) }
        .catch { e ->
            if (e is CancellationException) throw e
            emit(SavedMealsSheetUiState(isLoading = false, meals = emptyList()))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = SavedMealsSheetUiState(isLoading = true)
        )

    private suspend fun buildSheetState(savedMeals: List<SavedMealWithItems>): SavedMealsSheetUiState {
        if (savedMeals.isEmpty()) {
            return SavedMealsSheetUiState(isLoading = false, meals = emptyList())
        }

        val distinctFoodIds = savedMeals
            .flatMap { it.items }
            .map { it.foodId }
            .distinct()

        val existingFoods = mutableMapOf<String, FoodEntity>()
        val macroMap = mutableMapOf<String, FoodMacros>()

        if (distinctFoodIds.isNotEmpty()) {
            withContext(ioDispatcher) {
                for (chunk in distinctFoodIds.chunked(SQL_BIND_CHUNK_SIZE)) {
                    existingFoods.putAll(foodsRepository.getFoodsByIds(chunk))
                    macroMap.putAll(foodsRepository.getMacrosForFoodIds(chunk))
                }
            }
        }

        val uiItems = savedMeals.map { mealWithItems ->
            val sortedItems = SavedMealRules.sortItems(mealWithItems.items)
            val transientEntries = sortedItems.map { item ->
                DiaryEntryEntity(
                    id = 0L,
                    date = 0L,
                    meal = MealType.BREAKFAST.name,
                    foodId = item.foodId,
                    foodName = item.foodName,
                    grams = item.grams,
                    servingLabel = item.servingLabel,
                    servingAmount = item.servingAmount,
                    loggedAt = 0L
                )
            }
            val availableEntries = transientEntries.filter { existingFoods.containsKey(it.foodId) }
            val unavailableCount = transientEntries.size - availableEntries.size
            val summary = aggregateDayMacros(availableEntries, macroMap)

            SavedMealUiItem(
                id = mealWithItems.meal.id,
                name = mealWithItems.meal.name,
                itemCount = sortedItems.size,
                totalCaloriesKcal = summary.caloriesKcal,
                unavailableCount = unavailableCount,
                items = sortedItems
            )
        }

        return SavedMealsSheetUiState(isLoading = false, meals = uiItems)
    }

    fun clearSaveError() {
        _saveErrorResId.value = null
    }

    fun clearRenameError() {
        _renameErrorResId.value = null
    }

    fun submitSaveMeal(
        rawName: String,
        items: List<SavedMealItemDraft>,
        onSuccess: (savedName: String) -> Unit
    ) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _saveErrorResId.value = null
            try {
                when (savedMealsRepository.saveMeal(rawName, items)) {
                    is SaveMealResult.Success -> onSuccess(rawName.trim())
                    SaveMealResult.EmptyName -> _saveErrorResId.value = R.string.error_saved_meal_name_empty
                    SaveMealResult.NameTooLong -> _saveErrorResId.value = R.string.error_saved_meal_name_too_long
                    SaveMealResult.DuplicateName -> _saveErrorResId.value = R.string.error_saved_meal_name_duplicate
                    SaveMealResult.EmptyItems -> _saveErrorResId.value = R.string.error_saved_meal_empty_items
                    SaveMealResult.TooManyItems -> _saveErrorResId.value = R.string.error_saved_meal_too_many_items
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun submitRenameMeal(
        mealId: Long,
        rawNewName: String,
        onSuccess: () -> Unit
    ) {
        if (_isRenaming.value) return
        viewModelScope.launch {
            _isRenaming.value = true
            _renameErrorResId.value = null
            try {
                when (savedMealsRepository.renameMeal(mealId, rawNewName)) {
                    RenameMealResult.Success -> onSuccess()
                    RenameMealResult.EmptyName -> _renameErrorResId.value = R.string.error_saved_meal_name_empty
                    RenameMealResult.NameTooLong -> _renameErrorResId.value = R.string.error_saved_meal_name_too_long
                    RenameMealResult.DuplicateName -> _renameErrorResId.value = R.string.error_saved_meal_name_duplicate
                    RenameMealResult.NotFound -> onSuccess()
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isRenaming.value = false
            }
        }
    }

    fun deleteMeal(mealId: Long) {
        viewModelScope.launch {
            try {
                savedMealsRepository.deleteMeal(mealId)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun markMealUsed(mealId: Long) {
        viewModelScope.launch {
            try {
                savedMealsRepository.markMealUsed(mealId)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    companion object {
        const val SQL_BIND_CHUNK_SIZE = 500
    }
}
