package com.example.diary.ui

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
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
import com.example.settings.data.AppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.domain.Sex
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.targets.data.NutrientTargetsRepository
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.RadarAxisState
import com.example.targets.domain.RadarChartData
import com.example.targets.domain.TargetStorageData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DayReportRadarWiringTest {

    private class FakeDiaryRepository : DiaryRepository {
        val entries = mutableListOf<DiaryEntryEntity>()

        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(entries)
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(entries.firstOrNull { it.id == id })
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long {
            entries.add(entry)
            return entry.id
        }
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = entries.count { it.foodId == foodId }
    }

    private class FakeFoodsRepository : FoodsRepository {
        val foodsMap = mutableMapOf<String, FoodEntity>()
        val amounts = mutableListOf<FoodNutrientAmount>()
        val reportableNutrients = mutableListOf<NutrientEntity>()
        val supplements = mutableSetOf<String>()

        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodsMap[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> = foodsMap.filterKeys { it in foodIds }
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = amounts.filter { it.foodId in foodIds }
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = reportableNutrients
        override suspend fun getSupplementFoodIds(foodIds: List<String>): Set<String> = supplements.filter { it in foodIds }.toSet()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }
    private class FakeAppSettings : AppSettings {
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) {}
        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) {}
        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) {}
        val profileFlow = MutableStateFlow(
            ProfileSettings(
                sex = Sex.MALE,
                ageYears = 35,
                weightKg = 80.0
            )
        )
        override val profileSettings: StateFlow<ProfileSettings> = profileFlow
        override fun updateProfileSettings(settings: ProfileSettings) { profileFlow.value = settings }
        override val profileSaved: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setProfileSaved(saved: Boolean) {}
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setFirstRunDone(done: Boolean) {}
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(2000.0)
        override fun setCalorieTargetKcal(target: Double?) {}
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setEnergyMigrationPromptDone(done: Boolean) {}
        override fun isFirstRunDoneSync(): Boolean = true
        override val workoutsTabMode: StateFlow<com.example.settings.data.WorkoutsTabMode> = MutableStateFlow(com.example.settings.data.WorkoutsTabMode.LIBRARY)
        override fun setWorkoutsTabMode(mode: com.example.settings.data.WorkoutsTabMode) {}
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) {}
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {}
    }

    private class FakeNutrientTargetsRepository(
        initialData: TargetStorageData = TargetStorageData()
    ) : NutrientTargetsRepository {
        private val _data = MutableStateFlow(initialData)
        override val targetStorageData: StateFlow<TargetStorageData> = _data.asStateFlow()
        override fun saveTargetStorageData(data: TargetStorageData) { _data.value = data }
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: com.example.targets.domain.MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }

    private lateinit var app: Application
    private lateinit var fakeDiary: FakeDiaryRepository
    private lateinit var fakeFoods: FakeFoodsRepository
    private lateinit var fakeSettings: FakeAppSettings
    private lateinit var fakeTargets: FakeNutrientTargetsRepository
    private lateinit var refRepo: DefaultReferenceValuesRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        fakeDiary = FakeDiaryRepository()
        fakeFoods = FakeFoodsRepository()
        fakeSettings = FakeAppSettings()
        fakeTargets = FakeNutrientTargetsRepository(TargetStorageData()) // DEFAULT TargetStorageData: 8 highlighted, empty nutrients map
        refRepo = DefaultReferenceValuesRepository(app)

        fakeFoods.reportableNutrients.addAll(
            listOf(
                NutrientEntity(key = "fiber_g", name = "Fiber", unit = "g", group = "General", displayOrder = 1, hasData = true),
                NutrientEntity(key = "iron_mg", name = "Iron", unit = "mg", group = "Minerals", displayOrder = 2, hasData = true),
                NutrientEntity(key = "magnesium_mg", name = "Magnesium", unit = "mg", group = "Minerals", displayOrder = 3, hasData = true),
                NutrientEntity(key = "vitamin_a_ug", name = "Vitamin A", unit = "ug", group = "Vitamins", displayOrder = 4, hasData = true),
                NutrientEntity(key = "vitamin_c_mg", name = "Vitamin C", unit = "mg", group = "Vitamins", displayOrder = 5, hasData = true),
                NutrientEntity(key = "vitamin_b12_ug", name = "Vitamin B12", unit = "ug", group = "Vitamins", displayOrder = 6, hasData = true),
                NutrientEntity(key = "folate_ug", name = "Folate", unit = "ug", group = "Vitamins", displayOrder = 7, hasData = true),
                NutrientEntity(key = "potassium_mg", name = "Potassium", unit = "mg", group = "Minerals", displayOrder = 8, hasData = true)
            )
        )
    }

    @Test
    fun test_radar_wiring_with_one_supplement_reporting_magnesium_400mg() = runBlocking {
        val today = LocalDate.now()
        val foodId = "CUSTOM:mag-supp"

        // 1. One diary entry with one supplement reporting only magnesium: 400 mg (target is 420 mg for male 35)
        fakeDiary.entries.add(
            DiaryEntryEntity(
                id = 1L,
                date = today.toEpochDay(),
                meal = "BREAKFAST",
                foodId = foodId,
                foodName = "Magnesium Supplement",
                grams = 1.0,
                servingLabel = "1 serving",
                servingAmount = 1.0,
                loggedAt = 1000L
            )
        )

        fakeFoods.foodsMap[foodId] = FoodEntity(
            id = foodId,
            description = "Magnesium Supplement",
            category = "Supplement",
            source = "CUSTOM"
        )
        fakeFoods.supplements.add(foodId)
        fakeFoods.amounts.add(
            FoodNutrientAmount(
                foodId = foodId,
                nutrientKey = "magnesium_mg",
                amountPer100g = 40000.0 // 40000 mg/100g * 1.0 g = 400 mg
            )
        )

        val handle = SavedStateHandle(mapOf("epochDay" to today.toEpochDay().toString()))
        val viewModel = DayReportViewModel(
            savedStateHandle = handle,
            diaryRepository = fakeDiary,
            foodsRepository = fakeFoods,
            appSettings = fakeSettings,
            referenceValuesRepository = refRepo,
            nutrientTargetsRepository = fakeTargets
        )

        val job = launch { viewModel.uiState.collect {} }
        kotlinx.coroutines.yield()
        ShadowLooper.idleMainLooper()
        kotlinx.coroutines.yield()

        val state = viewModel.uiState.value

        // Assert radar is RadarChartData.Ready with 8 axes
        assertTrue(
            "Expected RadarChartData.Ready but was ${state.radarChartData::class.simpleName}",
            state.radarChartData is RadarChartData.Ready
        )

        val ready = state.radarChartData as RadarChartData.Ready
        assertEquals("Expected 8 axes on radar chart", 8, ready.axes.size)

        // Assert 8 axes are in the highlighted-list order
        val expectedKeys = TargetStorageData().highlighted
        val actualKeys = ready.axes.map { it.key }
        assertEquals("Axes must be in the exact highlighted-list order", expectedKeys, actualKeys)

        // Assert magnesium axis: VALUE at about 95.2 percent, NOT OVER_MAX
        val magnesiumAxis = ready.axes.first { it.key == "magnesium_mg" }
        assertEquals("Magnesium target should be 420 mg", 420.0, magnesiumAxis.targetAmount ?: 0.0, 0.01)
        assertEquals("Magnesium amount should be 400 mg", 400.0, magnesiumAxis.rawAmount, 0.01)
        assertEquals("Magnesium axis state must be VALUE", RadarAxisState.VALUE, magnesiumAxis.state)
        assertNotEquals("Must NOT be OVER_MAX because supplement-only limit is not applied to food totals", RadarAxisState.OVER_MAX, magnesiumAxis.state)
        assertEquals(
            "Magnesium percent of target must be ~95.2% (400 / 420 * 100)",
            95.238,
            magnesiumAxis.percentOfTarget ?: 0.0,
            0.1
        )

        // Assert other 7 axes are NOT_REPORTED
        val otherAxes = ready.axes.filter { it.key != "magnesium_mg" }
        assertEquals(7, otherAxes.size)
        otherAxes.forEach { axis ->
            assertEquals(
                "Axis ${axis.key} must have state NOT_REPORTED",
                RadarAxisState.NOT_REPORTED,
                axis.state
            )
        }

        job.cancel()
    }

    @Test
    fun test_radar_wiring_with_empty_day_gives_EmptyDay_with_8_axes() = runBlocking {
        val today = LocalDate.now()
        fakeDiary.entries.clear() // Empty day

        val handle = SavedStateHandle(mapOf("epochDay" to today.toEpochDay().toString()))
        val viewModel = DayReportViewModel(
            savedStateHandle = handle,
            diaryRepository = fakeDiary,
            foodsRepository = fakeFoods,
            appSettings = fakeSettings,
            referenceValuesRepository = refRepo,
            nutrientTargetsRepository = fakeTargets
        )

        val job = launch { viewModel.uiState.collect {} }
        kotlinx.coroutines.yield()
        ShadowLooper.idleMainLooper()
        kotlinx.coroutines.yield()

        val state = viewModel.uiState.value

        // Assert radar is RadarChartData.EmptyDay with 8 axes
        assertTrue(
            "Expected RadarChartData.EmptyDay but was ${state.radarChartData::class.simpleName}",
            state.radarChartData is RadarChartData.EmptyDay
        )

        val emptyDay = state.radarChartData as RadarChartData.EmptyDay
        assertEquals("Expected 8 axes on empty day radar chart", 8, emptyDay.axes.size)

        val expectedKeys = TargetStorageData().highlighted
        val actualKeys = emptyDay.axes.map { it.key }
        assertEquals("Axes on EmptyDay must be in the exact highlighted-list order", expectedKeys, actualKeys)

        job.cancel()
    }
}
