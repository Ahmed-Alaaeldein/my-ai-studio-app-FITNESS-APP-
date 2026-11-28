package com.example.diary.ui

import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
import com.example.diary.domain.CopyDayRequest
import com.example.diary.domain.CopyMealRequest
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
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.targets.data.NutrientTargetsRepository
import com.example.targets.data.ReferenceValuesRepository
import com.example.targets.domain.MacroTargetSettings
import com.example.targets.domain.NutrientCatalogItem
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.ReferenceValuesData
import com.example.targets.domain.TargetStorageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DiaryCopyViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val day1 = LocalDate.of(2026, 6, 14)
    private val day2 = LocalDate.of(2026, 6, 15)
    private val fixedClock: Clock = Clock.fixed(Instant.ofEpochMilli(1_781_500_000_000L), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAppSettings : AppSettings {
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) {}
        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) {}
        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) {}
        override val profileSettings: StateFlow<ProfileSettings> = MutableStateFlow(ProfileSettings())
        override fun updateProfileSettings(settings: ProfileSettings) {}
        override val profileSaved: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setProfileSaved(saved: Boolean) {}
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setFirstRunDone(done: Boolean) {}
        override fun isFirstRunDoneSync(): Boolean = true
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(2000.0)
        override fun setCalorieTargetKcal(target: Double?) {}
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setEnergyMigrationPromptDone(done: Boolean) {}
        override val workoutsTabMode: StateFlow<WorkoutsTabMode> = MutableStateFlow(WorkoutsTabMode.LIBRARY)
        override fun setWorkoutsTabMode(mode: WorkoutsTabMode) {}
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) {}
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {}
        override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
        override fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {}
        override val muscleMappingMode: StateFlow<MuscleMappingMode> = MutableStateFlow(MuscleMappingMode.GROUPS)
        override fun setMuscleMappingMode(mode: MuscleMappingMode) {}
    }

    private class FakeReferenceValuesRepository : ReferenceValuesRepository {
        override fun getReferenceValues(): ReferenceValuesData = ReferenceValuesData()
        override fun getNutrientCatalog(): List<NutrientCatalogItem> = emptyList()
        override fun isReferenceDataAvailable(): Boolean = true
    }

    private class FakeNutrientTargetsRepository : NutrientTargetsRepository {
        override val targetStorageData: StateFlow<TargetStorageData> = MutableStateFlow(TargetStorageData())
        override fun saveTargetStorageData(data: TargetStorageData) {}
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }

    private class FakeFoodsRepository(
        foods: List<FoodEntity>,
        private val macrosMap: Map<String, FoodMacros> = emptyMap()
    ) : FoodsRepository {
        private val foodMap = foods.associateBy { it.id }
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodMap[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> =
            foodIds.mapNotNull { id -> macrosMap[id]?.let { id to it } }.toMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodIds.mapNotNull { id -> foodMap[id]?.let { id to it } }.toMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class FakeDiaryRepository(initial: List<DiaryEntryEntity>) : DiaryRepository {
        val store = MutableStateFlow(initial)
        private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> =
            store.map { list -> list.filter { it.date == epochDay }.sortedWith(compareBy({ it.loggedAt }, { it.id })) }

        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> =
            store.map { list -> list.firstOrNull { it.id == id } }

        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0

        override suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity> =
            store.value.filter { it.date == epochDay }.sortedWith(compareBy({ it.loggedAt }, { it.id }))

        override suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity> =
            store.value.filter { it.date == epochDay && it.meal == meal }.sortedWith(compareBy({ it.loggedAt }, { it.id }))

        override suspend fun copyEntries(entries: List<DiaryEntryEntity>): List<Long> {
            val inserted = entries.map { it.copy(id = nextId++) }
            store.value = store.value + inserted
            return inserted.map { it.id }
        }

        override suspend fun deleteEntriesByIds(ids: List<Long>) {
            val idSet = ids.toSet()
            store.value = store.value.filterNot { it.id in idSet }
        }
    }

    private fun food(id: String) = FoodEntity(
        id = id,
        description = "Food $id",
        category = "Cat",
        source = "USDA_FOUNDATION"
    )

    private fun createVm(
        diaryRepo: DiaryRepository,
        foodsRepo: FoodsRepository
    ) = DiaryViewModel(
        diaryRepository = diaryRepo,
        foodsRepository = foodsRepo,
        appSettings = FakeAppSettings(),
        referenceValuesRepository = FakeReferenceValuesRepository(),
        nutrientTargetsRepository = FakeNutrientTargetsRepository(),
        clock = fixedClock
    )

    @Test
    fun copyMeal_toAnotherDateAndMeal_appendsWithNewIdsAndPreservesNutrientTotals() = testScope.runTest {
        val oats = food("oats")
        val yogurt = food("yogurt")
        val chicken = food("chicken")
        val macros = mapOf(
            "oats" to FoodMacros(energyKcal = 380.0, proteinG = 13.0, carbsG = 67.0, fatG = 7.0),
            "yogurt" to FoodMacros(energyKcal = 60.0, proteinG = 10.0, carbsG = 4.0, fatG = 0.0),
            "chicken" to FoodMacros(energyKcal = 165.0, proteinG = 31.0, carbsG = 0.0, fatG = 3.6)
        )

        val existingDay2Lunch = DiaryEntryEntity(
            id = 50L,
            date = day2.toEpochDay(),
            meal = MealType.LUNCH.name,
            foodId = "chicken",
            foodName = "Chicken",
            grams = 200.0,
            servingLabel = "g",
            servingAmount = 200.0,
            loggedAt = 1_000L
        )
        val sourceBreakfast1 = DiaryEntryEntity(
            id = 10L,
            date = day1.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oats",
            grams = 50.0,
            servingLabel = "cup",
            servingAmount = 0.5,
            loggedAt = 500L
        )
        val sourceBreakfast2 = DiaryEntryEntity(
            id = 11L,
            date = day1.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "yogurt",
            foodName = "Yogurt",
            grams = 150.0,
            servingLabel = "g",
            servingAmount = 150.0,
            loggedAt = 510L
        )

        val diaryRepo = FakeDiaryRepository(listOf(sourceBreakfast1, sourceBreakfast2, existingDay2Lunch))
        val foodsRepo = FakeFoodsRepository(listOf(oats, yogurt, chicken), macros)
        val vm = createVm(diaryRepo, foodsRepo)

        val events = mutableListOf<DiaryUiEvent>()
        val collectUi = launch { vm.uiState.collect {} }
        val collectEvents = launch { vm.events.collect { events.add(it) } }
        advanceUntilIdle()

        vm.copyMeal(
            CopyMealRequest(
                sourceMeal = MealType.BREAKFAST,
                sourceDate = day1,
                destMeal = MealType.LUNCH,
                destDate = day2
            )
        )
        advanceUntilIdle()

        // Navigate to day2 (day1 -> day2 via nextDay; wait initial day is day2 because fixedClock is day2)
        assertEquals(day2.toEpochDay(), vm.uiState.value.epochDay)
        val lunchEntries = diaryRepo.getEntriesForDateAndMealSync(day2.toEpochDay(), MealType.LUNCH.name)
        assertEquals(3, lunchEntries.size)
        assertTrue(lunchEntries.any { it.id == 50L })
        val copiedOats = lunchEntries.first { it.foodId == "oats" }
        assertNotEquals(10L, copiedOats.id)
        assertEquals(fixedClock.millis(), copiedOats.loggedAt)
        assertEquals(0.5, copiedOats.servingAmount, 0.001)
        assertEquals("cup", copiedOats.servingLabel)
        assertEquals(50.0, copiedOats.grams, 0.001)

        // Nutrient totals parity check: chicken(330 kcal) + oats(190 kcal) + yogurt(90 kcal) = 610 kcal
        assertEquals(610.0, vm.uiState.value.totalCalories, 0.01)

        assertEquals(listOf(DiaryUiEvent.ShowCopyResult(copiedCount = 2, skippedCount = 0, canUndo = true)), events)

        // Undo removes ONLY the 2 copied rows, leaving existingDay2Lunch intact
        vm.undoCopy()
        advanceUntilIdle()

        val afterUndo = diaryRepo.getEntriesForDateAndMealSync(day2.toEpochDay(), MealType.LUNCH.name)
        assertEquals(listOf(existingDay2Lunch), afterUndo)
        assertEquals(330.0, vm.uiState.value.totalCalories, 0.01)
        assertNull(vm.activeUndoSession.value)
        assertEquals(DiaryUiEvent.ShowMessage(R.string.copy_undo_success), events.last())

        collectUi.cancel()
        collectEvents.cancel()
    }

    @Test
    fun copyMeal_sameMealSameDate_duplicatesEntries() = testScope.runTest {
        val oats = food("oats")
        val entry1 = DiaryEntryEntity(
            id = 1L,
            date = day2.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oats",
            grams = 100.0,
            servingLabel = "g",
            servingAmount = 100.0,
            loggedAt = 100L
        )
        val diaryRepo = FakeDiaryRepository(listOf(entry1))
        val vm = createVm(
            diaryRepo,
            FakeFoodsRepository(listOf(oats), mapOf("oats" to FoodMacros(energyKcal = 380.0, proteinG = 13.0, carbsG = 67.0, fatG = 7.0)))
        )
        val collectUi = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.copyMeal(
            CopyMealRequest(
                sourceMeal = MealType.BREAKFAST,
                sourceDate = day2,
                destMeal = MealType.BREAKFAST,
                destDate = day2
            )
        )
        advanceUntilIdle()

        val entries = diaryRepo.getEntriesForDateAndMealSync(day2.toEpochDay(), MealType.BREAKFAST.name)
        assertEquals(2, entries.size)
        assertEquals(760.0, vm.uiState.value.totalCalories, 0.01)

        collectUi.cancel()
    }

    @Test
    fun copyDay_skipsDeletedFoods_andHandlesPartialAndAllSkippedCases() = testScope.runTest {
        val oats = food("oats")
        val day1Entries = listOf(
            DiaryEntryEntity(1L, day1.toEpochDay(), MealType.BREAKFAST.name, "oats", "Oats", 100.0, "g", 100.0, 100L),
            DiaryEntryEntity(2L, day1.toEpochDay(), MealType.DINNER.name, "CUSTOM:deleted", "Gone", 100.0, "g", 100.0, 200L)
        )
        val diaryRepo = FakeDiaryRepository(day1Entries)
        val vm = createVm(diaryRepo, FakeFoodsRepository(listOf(oats)))
        val events = mutableListOf<DiaryUiEvent>()
        val collectEvents = launch { vm.events.collect { events.add(it) } }
        advanceUntilIdle()

        // Partial skip
        vm.copyDay(CopyDayRequest(sourceDate = day1, destDate = day2))
        advanceUntilIdle()

        val day2Copied = diaryRepo.getEntriesForDateSync(day2.toEpochDay())
        assertEquals(1, day2Copied.size)
        assertEquals("oats", day2Copied.first().foodId)
        assertEquals(MealType.BREAKFAST.name, day2Copied.first().meal)
        assertEquals(DiaryUiEvent.ShowCopyResult(copiedCount = 1, skippedCount = 1, canUndo = true), events.last())

        // All skipped: copying a day containing only deleted custom foods -> no Undo, copiedCount = 0
        val day3 = day2.plusDays(1)
        diaryRepo.store.value = diaryRepo.store.value + listOf(
            DiaryEntryEntity(3L, day3.toEpochDay(), MealType.SNACKS.name, "CUSTOM:gone_too", "Gone2", 50.0, "g", 50.0, 300L)
        )
        vm.copyDay(CopyDayRequest(sourceDate = day3, destDate = day2))
        advanceUntilIdle()

        val lastEvent = events.last() as DiaryUiEvent.ShowCopyResult
        assertEquals(0, lastEvent.copiedCount)
        assertEquals(1, lastEvent.skippedCount)
        assertFalse(lastEvent.canUndo)
        assertNull(vm.activeUndoSession.value)

        collectEvents.cancel()
    }
}
