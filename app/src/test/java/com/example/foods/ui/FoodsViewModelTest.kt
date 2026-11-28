package com.example.foods.ui

import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.settings.data.AppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class FoodsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class TestAppSettings(initialFilter: String = "ALL") : AppSettings {
        private val _filter = MutableStateFlow(initialFilter)
        override val foodSourceFilter: StateFlow<String> = _filter

        override fun setFoodSourceFilter(source: String) {
            _filter.value = source
        }

        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) {}

        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) {}
        override val profileSettings: StateFlow<ProfileSettings> = MutableStateFlow(ProfileSettings())
        override fun updateProfileSettings(settings: ProfileSettings) {}
        override val profileSaved: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setProfileSaved(saved: Boolean) {}
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setFirstRunDone(done: Boolean) {}
        override fun isFirstRunDoneSync(): Boolean = true
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(null)
        override fun setCalorieTargetKcal(target: Double?) {}
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setEnergyMigrationPromptDone(done: Boolean) {}
        override val workoutsTabMode: StateFlow<com.example.settings.data.WorkoutsTabMode> = MutableStateFlow(com.example.settings.data.WorkoutsTabMode.LIBRARY)
        override fun setWorkoutsTabMode(mode: com.example.settings.data.WorkoutsTabMode) {}
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) {}
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {}
    }

    private class TestFoodsRepository : FoodsRepository {
        val sourceCountsFlow = MutableSharedFlow<List<FoodSourceCount>>(replay = 1)
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)

        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = sourceCountsFlow

        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(null)
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> = emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class TestCustomFoodsRepository : CustomFoodsRepository {
        val customFoodsFlow = MutableSharedFlow<List<CustomFoodEntity>>(replay = 1)
        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = customFoodsFlow
        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> = flowOf(emptyList())
        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> = flowOf(null)
        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? = null
        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> = emptyMap()
        override fun getPortions(foodId: String): Flow<List<CustomFoodPortionEntity>> = flowOf(emptyList())
        override suspend fun getPortionsDirect(foodId: String): List<CustomFoodPortionEntity> = emptyList()
        override fun getNutrients(foodId: String): Flow<List<CustomFoodNutrientEntity>> = flowOf(emptyList())
        override suspend fun getNutrientsDirect(foodId: String): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getSupplementFoodIds(ids: List<String>): Set<String> = emptySet()
        override suspend fun saveCustomFood(draft: CustomFoodDraft, existingId: String?): String = "CUSTOM:1"
        override suspend fun deleteCustomFood(id: String) {}
    }

    private class TestDiaryRepository : DiaryRepository {
        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(emptyList())
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0
    }

    @Test
    fun remembered_filter_is_kept_while_loading() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "USDA_SR_LEGACY")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        // Create viewModel without emitting to sourceCountsFlow yet (loading state)
        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)
        testScheduler.advanceUntilIdle()

        // Filter is preserved while loading
        assertEquals("USDA_SR_LEGACY", viewModel.sourceFilter.value)
    }

    @Test
    fun remembered_filter_is_kept_when_loaded_list_contains_it() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "USDA_SR_LEGACY")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)

        // Emit loaded sources that contain USDA_SR_LEGACY
        foodsRepo.sourceCountsFlow.emit(listOf(FoodSourceCount("USDA_SR_LEGACY", 7793)))
        customRepo.customFoodsFlow.emit(emptyList())
        testScheduler.advanceUntilIdle()

        assertEquals("USDA_SR_LEGACY", viewModel.sourceFilter.value)
    }

    @Test
    fun remembered_filter_falls_back_to_ALL_when_loaded_list_lacks_it() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "USDA_SR_LEGACY")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)

        // Emit loaded sources that do NOT contain USDA_SR_LEGACY (only USDA_FOUNDATION)
        foodsRepo.sourceCountsFlow.emit(listOf(FoodSourceCount("USDA_FOUNDATION", 163)))
        customRepo.customFoodsFlow.emit(emptyList())
        testScheduler.advanceUntilIdle()

        assertEquals("ALL", viewModel.sourceFilter.value)
    }

    @Test
    fun remembered_filter_CUSTOM_falls_back_to_ALL_when_custom_count_is_zero() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "CUSTOM")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)

        // Emit loaded sources with 0 custom foods
        foodsRepo.sourceCountsFlow.emit(listOf(FoodSourceCount("USDA_SR_LEGACY", 7793)))
        customRepo.customFoodsFlow.emit(emptyList())
        testScheduler.advanceUntilIdle()

        assertEquals("ALL", viewModel.sourceFilter.value)
    }

    @Test
    fun remembered_filter_CUSTOM_is_kept_when_custom_count_is_greater_than_zero() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "CUSTOM")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)

        // Emit loaded sources with 1 custom food
        foodsRepo.sourceCountsFlow.emit(listOf(FoodSourceCount("USDA_SR_LEGACY", 7793)))
        customRepo.customFoodsFlow.emit(listOf(CustomFoodEntity(id = "CUSTOM:1", name = "My Protein Bar", category = "Custom")))
        testScheduler.advanceUntilIdle()

        assertEquals("CUSTOM", viewModel.sourceFilter.value)
    }

    @Test
    fun resetFilterToAll_resets_filter_to_ALL() = testScope.runTest {
        val appSettings = TestAppSettings(initialFilter = "USDA_SR_LEGACY")
        val foodsRepo = TestFoodsRepository()
        val customRepo = TestCustomFoodsRepository()
        val diaryRepo = TestDiaryRepository()

        val viewModel = FoodsViewModel(foodsRepo, diaryRepo, customRepo, appSettings)
        viewModel.resetFilterToAll()

        assertEquals("ALL", viewModel.sourceFilter.value)
    }
}
