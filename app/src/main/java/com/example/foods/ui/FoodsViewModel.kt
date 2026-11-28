package com.example.foods.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.isCustomId
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.domain.RecentFrequentFoodUiItem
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
import java.time.Clock
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class FoodsViewModel(
    private val foodsRepository: FoodsRepository,
    private val diaryRepository: DiaryRepository,
    private val customFoodsRepository: CustomFoodsRepository,
    private val appSettings: AppSettings,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {

    constructor(
        foodsRepository: FoodsRepository,
        diaryRepository: DiaryRepository,
        customFoodsRepository: CustomFoodsRepository,
        appSettings: AppSettings
    ) : this(
        foodsRepository = foodsRepository,
        diaryRepository = diaryRepository,
        customFoodsRepository = customFoodsRepository,
        appSettings = appSettings,
        clock = Clock.systemDefaultZone()
    )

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

    private fun todayEpochDay(): Long = LocalDate.now(clock).toEpochDay()

    val recentAndFrequent: StateFlow<Pair<List<RecentFrequentFoodUiItem>, List<RecentFrequentFoodUiItem>>> =
        appSettings.foodSourceFilter.flatMapLatest { filter ->
            val today = todayEpochDay()
            val minEpochDay = today - 60
            val maxEpochDay = today
            combine(
                diaryRepository.observeRecentEntries(maxEpochDay, limit = 200),
                diaryRepository.observeFrequentFoodCounts(minEpochDay, maxEpochDay, limit = 100)
            ) { recentEntries, frequentTuples ->
                // 1. De-duplicate recent entries in order of appearance (DAO orders by logged_at DESC, id DESC)
                val firstEntryByFoodId = LinkedHashMap<String, DiaryEntryEntity>()
                for (entry in recentEntries) {
                    if (!firstEntryByFoodId.containsKey(entry.foodId)) {
                        firstEntryByFoodId[entry.foodId] = entry
                    }
                }

                val recentCandidateIds = firstEntryByFoodId.keys.toList()
                val frequentCandidateIds = frequentTuples.map { it.food_id }.distinct()
                val allCandidateIds = (recentCandidateIds + frequentCandidateIds).distinct()

                val foodEntityMap = foodsRepository.getFoodsByIds(allCandidateIds)

                fun matchesFilter(food: FoodEntity): Boolean {
                    return when (filter) {
                        FoodSourceFilterLogic.FILTER_ALL -> true
                        FoodSourceFilterLogic.FILTER_CUSTOM -> food.source == "CUSTOM" || isCustomId(food.id)
                        else -> food.source == filter
                    }
                }

                // Build Recent foods: up to 10
                val recentList = mutableListOf<RecentFrequentFoodUiItem>()
                val recentFoodIdsSet = mutableSetOf<String>()
                for (foodId in recentCandidateIds) {
                    if (recentList.size >= 10) break
                    val food = foodEntityMap[foodId] ?: continue
                    if (!matchesFilter(food)) continue
                    val entry = firstEntryByFoodId[foodId] ?: continue
                    recentList.add(
                        RecentFrequentFoodUiItem(
                            food = food,
                            lastServingAmount = entry.servingAmount,
                            lastServingLabel = entry.servingLabel,
                            isSupplement = false
                        )
                    )
                    recentFoodIdsSet.add(foodId)
                }

                // Build Frequent foods: up to 10, strictly excluding foods in recentList
                val frequentList = mutableListOf<RecentFrequentFoodUiItem>()
                for (tuple in frequentTuples) {
                    if (frequentList.size >= 10) break
                    val foodId = tuple.food_id
                    if (recentFoodIdsSet.contains(foodId)) continue
                    val food = foodEntityMap[foodId] ?: continue
                    if (!matchesFilter(food)) continue

                    val entry = firstEntryByFoodId[foodId]
                        ?: diaryRepository.getLatestEntryForFood(foodId, maxEpochDay)

                    frequentList.add(
                        RecentFrequentFoodUiItem(
                            food = food,
                            lastServingAmount = entry?.servingAmount ?: 100.0,
                            lastServingLabel = entry?.servingLabel ?: "g",
                            isSupplement = false,
                            logCount = tuple.log_count
                        )
                    )
                }

                val customIds = (recentList.map { it.food.id } + frequentList.map { it.food.id })
                    .filter { isCustomId(it) }
                val supplementIds = if (customIds.isNotEmpty()) {
                    foodsRepository.getSupplementFoodIds(customIds)
                } else {
                    emptySet()
                }

                val finalRecent = recentList.map { item ->
                    if (item.food.id in supplementIds) item.copy(isSupplement = true) else item
                }
                val finalFrequent = frequentList.map { item ->
                    if (item.food.id in supplementIds) item.copy(isSupplement = true) else item
                }

                Pair(finalRecent, finalFrequent)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = Pair(emptyList(), emptyList())
        )

    val recentFoods: StateFlow<List<RecentFrequentFoodUiItem>> = recentAndFrequent
        .map { it.first }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val frequentFoods: StateFlow<List<RecentFrequentFoodUiItem>> = recentAndFrequent
        .map { it.second }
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

    val supplementFoodIds: StateFlow<Set<String>> = combine(searchResults, recentFoods, frequentFoods) { results, recent, frequent ->
        val allIds = (results.map { it.id } + recent.map { it.food.id } + frequent.map { it.food.id }).distinct()
        val customIds = allIds.filter { isCustomId(it) }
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
