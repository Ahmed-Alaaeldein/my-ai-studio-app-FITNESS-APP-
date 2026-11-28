package com.example.foods.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.customfoods.data.CustomFoodsRepository
import com.example.diary.data.DiaryRepository
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.domain.FoodSourceFilterLogic
import com.example.foods.domain.SourceMenuItem
import com.example.settings.data.AppSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class FoodsViewModel(
    private val foodsRepository: FoodsRepository,
    private val diaryRepository: DiaryRepository,
    private val customFoodsRepository: CustomFoodsRepository,
    private val appSettings: AppSettings
) : ViewModel() {

    val customFoodsCount: StateFlow<Int> = customFoodsRepository.getAllCustomFoods()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    val sourceFilter: StateFlow<String> = appSettings.foodSourceFilter

    val sourceMenuItems: StateFlow<List<SourceMenuItem>> = combine(
        foodsRepository.getFoodSourceCounts(),
        customFoodsRepository.getAllCustomFoods()
    ) { dbSources, customFoods ->
        FoodSourceFilterLogic.buildSourceMenuItems(dbSources, customFoods.size)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = listOf(
            SourceMenuItem(
                key = FoodSourceFilterLogic.FILTER_ALL,
                displayNameKey = FoodSourceFilterLogic.FILTER_ALL,
                count = null
            )
        )
    )

    init {
        viewModelScope.launch {
            combine(
                foodsRepository.getFoodSourceCounts(),
                customFoodsRepository.getAllCustomFoods()
            ) { dbSources, customFoods ->
                Pair(dbSources, customFoods.size)
            }.collect { (dbSources, customCount) ->
                val currentFilter = appSettings.foodSourceFilter.value
                if (currentFilter != FoodSourceFilterLogic.FILTER_ALL) {
                    if (currentFilter == FoodSourceFilterLogic.FILTER_CUSTOM) {
                        if (customCount == 0) {
                            appSettings.setFoodSourceFilter(FoodSourceFilterLogic.FILTER_ALL)
                        }
                    } else {
                        // DB source: only reset if the loaded list is not empty and lacks currentFilter
                        if (dbSources.isNotEmpty() && dbSources.none { it.source == currentFilter }) {
                            appSettings.setFoodSourceFilter(FoodSourceFilterLogic.FILTER_ALL)
                        }
                    }
                }
            }
        }
    }

    fun setSourceFilter(source: String) {
        appSettings.setFoodSourceFilter(source)
    }

    fun resetFilterToAll() {
        appSettings.setFoodSourceFilter(FoodSourceFilterLogic.FILTER_ALL)
    }

    val importState = foodsRepository.importState

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val minEpochDay = LocalDate.now().toEpochDay() - 30

    val recentFoods: StateFlow<List<FoodEntity>> = diaryRepository.getRecentFoodIds(minEpochDay)
        .map { ids ->
            if (ids.isEmpty()) {
                emptyList()
            } else {
                val foodMap = foodsRepository.getFoodsByIds(ids)
                ids.mapNotNull { foodMap[it] }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val searchResults: StateFlow<List<FoodEntity>> = combine(_searchQuery, appSettings.foodSourceFilter) { query, filter ->
        Pair(query, filter)
    }.flatMapLatest { (query, filter) ->
        foodsRepository.searchFoods(query, filter)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val supplementFoodIds: StateFlow<Set<String>> = combine(searchResults, recentFoods) { results, recent ->
        val allIds = (results.map { it.id } + recent.map { it.id }).distinct()
        val customIds = allIds.filter { com.example.customfoods.domain.isCustomId(it) }
        if (customIds.isNotEmpty()) {
            foodsRepository.getSupplementFoodIds(customIds)
        } else {
            emptySet()
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptySet()
    )

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun clearSearch() {
        _searchQuery.value = ""
    }

    fun retryImport() {
        viewModelScope.launch {
            foodsRepository.initializeDatabase()
        }
    }
}
