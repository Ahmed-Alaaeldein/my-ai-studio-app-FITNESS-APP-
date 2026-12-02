package com.example.customfoods.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.matchesCustomSearch
import com.example.diary.data.DiaryRepository
import com.example.recipes.data.RecipeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import com.example.R

enum class MyFoodsFilter {
    ALL,
    SUPPLEMENTS_ONLY
}

data class CustomFoodItemUi(
    val id: String,
    val name: String,
    val category: String,
    val caloriesKcal: Double,
    val note: String?,
    val isSupplement: Boolean = false,
    val supplementForm: String? = null
)

data class MyFoodsUiState(
    val foods: List<CustomFoodItemUi> = emptyList(),
    val searchQuery: String = "",
    val filter: MyFoodsFilter = MyFoodsFilter.ALL,
    val foodToDelete: CustomFoodItemUi? = null,
    val diaryUsageCount: Int = 0,
    val showDeleteDialog: Boolean = false,
    val isDeleting: Boolean = false,
    val snackbarMessageRes: Int? = null,
    val recipeFoodIds: Set<String> = emptySet(),
    val estimateFoodIds: Set<String> = emptySet()
)

class MyFoodsViewModel(
    private val customFoodsRepository: CustomFoodsRepository,
    private val diaryRepository: DiaryRepository,
    private val recipeRepository: RecipeRepository? = null
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _filter = MutableStateFlow(MyFoodsFilter.ALL)
    private val _dialogState = MutableStateFlow(
        DialogState(
            foodToDelete = null,
            diaryUsageCount = 0,
            showDeleteDialog = false,
            isDeleting = false,
            snackbarMessageRes = null
        )
    )

    private data class DialogState(
        val foodToDelete: CustomFoodItemUi?,
        val diaryUsageCount: Int,
        val showDeleteDialog: Boolean,
        val isDeleting: Boolean,
        val snackbarMessageRes: Int?
    )

    private data class RecipeIdSets(
        val recipeIds: Set<String> = emptySet(),
        val estimateIds: Set<String> = emptySet()
    )

    private val recipeIdSetsFlow = if (recipeRepository != null) {
        combine(
            recipeRepository.observeRecipeFoodIds(),
            recipeRepository.observeEstimateFoodIds()
        ) { recipeIds, estimateIds ->
            RecipeIdSets(recipeIds = recipeIds, estimateIds = estimateIds)
        }
    } else {
        flowOf(RecipeIdSets())
    }

    val uiState: StateFlow<MyFoodsUiState> = combine(
        customFoodsRepository.getAllCustomFoods(),
        recipeIdSetsFlow,
        _searchQuery,
        _filter,
        _dialogState
    ) { allFoods, recipeIdSets, query, filter, dialog ->
        val foodIds = allFoods.map { it.id }
        val macros = customFoodsRepository.getMacrosForFoodIds(foodIds)

        val items = allFoods.map { entity ->
            val kcal = macros[entity.id]?.energyKcal ?: 0.0
            CustomFoodItemUi(
                id = entity.id,
                name = entity.name,
                category = entity.category,
                caloriesKcal = kcal,
                note = entity.note,
                isSupplement = entity.isSupplement,
                supplementForm = entity.supplementForm
            )
        }

        val matchingSearch = if (query.trim().isEmpty()) {
            items
        } else {
            items.filter { matchesCustomSearch(it.name, it.category, query) }
        }

        val filtered = when (filter) {
            MyFoodsFilter.ALL -> matchingSearch
            MyFoodsFilter.SUPPLEMENTS_ONLY -> matchingSearch.filter { it.isSupplement }
        }

        MyFoodsUiState(
            foods = filtered,
            searchQuery = query,
            filter = filter,
            foodToDelete = dialog.foodToDelete,
            diaryUsageCount = dialog.diaryUsageCount,
            showDeleteDialog = dialog.showDeleteDialog,
            isDeleting = dialog.isDeleting,
            snackbarMessageRes = dialog.snackbarMessageRes,
            recipeFoodIds = recipeIdSets.recipeIds,
            estimateFoodIds = recipeIdSets.estimateIds
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MyFoodsUiState()
    )

    fun onSearchQueryChange(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun setFilter(filter: MyFoodsFilter) {
        _filter.value = filter
    }

    fun onDeleteClicked(food: CustomFoodItemUi) {
        viewModelScope.launch {
            val count = diaryRepository.countEntriesForFood(food.id)
            _dialogState.update {
                it.copy(
                    foodToDelete = food,
                    diaryUsageCount = count,
                    showDeleteDialog = true
                )
            }
        }
    }

    fun dismissDeleteDialog() {
        _dialogState.update {
            it.copy(
                foodToDelete = null,
                showDeleteDialog = false
            )
        }
    }

    fun confirmDelete() {
        val food = _dialogState.value.foodToDelete ?: return
        viewModelScope.launch {
            _dialogState.update { it.copy(isDeleting = true) }
            customFoodsRepository.deleteCustomFood(food.id)
            _dialogState.update {
                it.copy(
                    foodToDelete = null,
                    showDeleteDialog = false,
                    isDeleting = false,
                    snackbarMessageRes = R.string.msg_food_deleted
                )
            }
        }
    }

    fun clearSnackbar() {
        _dialogState.update { it.copy(snackbarMessageRes = null) }
    }
}
