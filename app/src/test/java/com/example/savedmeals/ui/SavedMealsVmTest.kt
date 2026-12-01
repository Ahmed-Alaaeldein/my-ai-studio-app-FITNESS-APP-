package com.example.savedmeals.ui

import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
import com.example.diary.ui.CopySource
import com.example.diary.ui.DiaryUiEvent
import com.example.diary.ui.DiaryViewModel
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.savedmeals.data.RenameMealResult
import com.example.savedmeals.data.SaveMealResult
import com.example.savedmeals.data.SavedMealEntity
import com.example.savedmeals.data.SavedMealItemEntity
import com.example.savedmeals.data.SavedMealWithItems
import com.example.savedmeals.data.SavedMealsRepository
import com.example.savedmeals.domain.SavedMealItemDraft
import com.example.savedmeals.domain.SavedMealRules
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class SavedMealsVmTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val fixedInstant = Instant.parse("2026-11-25T09:00:00Z")
    private val fixedClock: Clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)
    private val todayEpochDay = LocalDate.now(fixedClock).toEpochDay()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSavedMealsRepo(
        initial: List<SavedMealWithItems> = emptyList()
    ) : SavedMealsRepository {
        val mealsFlow = MutableStateFlow(initial)
        private var nextMealId = (initial.maxOfOrNull { it.meal.id } ?: 0L) + 1L
        private var nextItemId = 100L
        var throwOnSave: Throwable? = null
        var lastUsedMarkedId: Long? = null

        override fun observeSavedMeals(): Flow<List<SavedMealWithItems>> = mealsFlow

        override suspend fun getSavedMeal(id: Long): SavedMealWithItems? =
            mealsFlow.value.firstOrNull { it.meal.id == id }

        override suspend fun saveMeal(rawName: String, items: List<SavedMealItemDraft>): SaveMealResult {
            throwOnSave?.let { throw it }
            if (items.isEmpty()) return SaveMealResult.EmptyItems
            if (items.size > SavedMealRules.MAX_ITEMS_PER_MEAL) return SaveMealResult.TooManyItems
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return SaveMealResult.EmptyName
            if (trimmed.length > SavedMealRules.MAX_NAME_LENGTH) return SaveMealResult.NameTooLong
            if (mealsFlow.value.any { it.meal.name.equals(trimmed, ignoreCase = true) }) {
                return SaveMealResult.DuplicateName
            }
            val id = nextMealId++
            val entity = SavedMealEntity(id = id, name = trimmed, createdAt = 1_000L, lastUsedAt = null)
            val itemEntities = items.mapIndexed { idx, draft ->
                SavedMealItemEntity(
                    id = nextItemId++,
                    mealId = id,
                    position = idx,
                    foodId = draft.foodId,
                    foodName = draft.foodName,
                    servingAmount = draft.servingAmount,
                    servingLabel = draft.servingLabel,
                    grams = draft.grams
                )
            }
            mealsFlow.value = listOf(SavedMealWithItems(entity, itemEntities)) + mealsFlow.value
            return SaveMealResult.Success(id)
        }

        override suspend fun renameMeal(id: Long, rawNewName: String): RenameMealResult {
            val existing = mealsFlow.value.firstOrNull { it.meal.id == id } ?: return RenameMealResult.NotFound
            val trimmed = rawNewName.trim()
            if (trimmed.isEmpty()) return RenameMealResult.EmptyName
            if (trimmed.length > SavedMealRules.MAX_NAME_LENGTH) return RenameMealResult.NameTooLong
            val otherDuplicate = mealsFlow.value.any {
                it.meal.id != id && it.meal.name.equals(trimmed, ignoreCase = true)
            }
            if (otherDuplicate) return RenameMealResult.DuplicateName
            mealsFlow.value = mealsFlow.value.map {
                if (it.meal.id == id) it.copy(meal = existing.meal.copy(name = trimmed)) else it
            }
            return RenameMealResult.Success
        }

        override suspend fun deleteMeal(id: Long) {
            mealsFlow.value = mealsFlow.value.filterNot { it.meal.id == id }
        }

        override suspend fun markMealUsed(id: Long) {
            lastUsedMarkedId = id
        }
    }

    private class CountingFoodsRepo(
        foods: List<FoodEntity>,
        private val macrosMap: Map<String, FoodMacros>
    ) : FoodsRepository {
        private val foodMap = foods.associateBy { it.id }
        val getFoodsByIdsCalls = mutableListOf<List<String>>()
        val getMacrosCalls = mutableListOf<List<String>>()

        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodMap[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())

        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
            getMacrosCalls.add(foodIds)
            return foodIds.mapNotNull { id -> macrosMap[id]?.let { id to it } }.toMap()
        }

        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> {
            getFoodsByIdsCalls.add(foodIds)
            return foodIds.mapNotNull { id -> foodMap[id]?.let { id to it } }.toMap()
        }

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class FakeDiaryRepo : DiaryRepository {
        val store = MutableStateFlow<List<DiaryEntryEntity>>(emptyList())
        var copyCallCount = 0
        var lastCopiedEntries: List<DiaryEntryEntity> = emptyList()
        var lastDeletedIds: List<Long> = emptyList()
        var throwOnCopy: Throwable? = null
        private var nextId = 10L

        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> =
            store.map { list -> list.filter { it.date == epochDay } }

        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0
        override suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity> =
            store.value.filter { it.date == epochDay }

        override suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity> =
            store.value.filter { it.date == epochDay && it.meal == meal }

        override suspend fun copyEntries(entries: List<DiaryEntryEntity>): List<Long> {
            throwOnCopy?.let { throw it }
            copyCallCount++
            lastCopiedEntries = entries
            val inserted = entries.map { it.copy(id = nextId++) }
            store.value = store.value + inserted
            return inserted.map { it.id }
        }

        override suspend fun deleteEntriesByIds(ids: List<Long>) {
            lastDeletedIds = ids
            val idSet = ids.toSet()
            store.value = store.value.filterNot { it.id in idSet }
        }
    }

    private class StubAppSettings : AppSettings {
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

    private class StubRefRepo : ReferenceValuesRepository {
        override fun getReferenceValues(): ReferenceValuesData = ReferenceValuesData()
        override fun getNutrientCatalog(): List<NutrientCatalogItem> = emptyList()
        override fun isReferenceDataAvailable(): Boolean = true
    }

    private class StubTargetsRepo : NutrientTargetsRepository {
        override val targetStorageData: StateFlow<TargetStorageData> = MutableStateFlow(TargetStorageData())
        override fun saveTargetStorageData(data: TargetStorageData) {}
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }

    private fun food(id: String) = FoodEntity(id, "Food $id", "General", "USDA_FOUNDATION")

    private fun savedItem(
        id: Long,
        mealId: Long,
        pos: Int,
        foodId: String,
        grams: Double = 100.0
    ) = SavedMealItemEntity(
        id = id,
        mealId = mealId,
        position = pos,
        foodId = foodId,
        foodName = "Food $foodId",
        servingAmount = 1.0,
        servingLabel = "serving",
        grams = grams
    )

    @Test
    fun chunkedLookupWith1200FoodsMakes3CallsMax500() = runTest {
        val allIds = (1..1200).map { "f_$it" }
        val foods = allIds.map { food(it) }
        val macros = allIds.associateWith { FoodMacros(energyKcal = 100.0, proteinG = 5.0, carbsG = 10.0, fatG = 2.0) }
        val countingFoodsRepo = CountingFoodsRepo(foods, macros)

        val meals = (0 until 24).map { m ->
            val mealId = (m + 1).toLong()
            val items = (0 until 50).map { pos ->
                val fId = allIds[m * 50 + pos]
                savedItem(id = (m * 50 + pos + 1).toLong(), mealId = mealId, pos = pos, foodId = fId, grams = 100.0)
            }
            SavedMealWithItems(
                meal = SavedMealEntity(id = mealId, name = "Meal $mealId", createdAt = 100L),
                items = items
            )
        }

        val repo = FakeSavedMealsRepo(meals)
        val vm = SavedMealsViewModel(repo, countingFoodsRepo, ioDispatcher = testDispatcher)

        val state = vm.sheetState.first { !it.isLoading }
        assertEquals(24, state.meals.size)
        assertEquals(3, countingFoodsRepo.getFoodsByIdsCalls.size)
        assertEquals(3, countingFoodsRepo.getMacrosCalls.size)
        assertTrue(countingFoodsRepo.getFoodsByIdsCalls.all { it.size <= 500 })
        assertTrue(countingFoodsRepo.getMacrosCalls.all { it.size <= 500 })
        assertEquals(5000.0, state.meals[0].totalCaloriesKcal, 0.001)
    }

    @Test
    fun sheetStateUsesAggregateMacrosAndCountsMissing() = runTest {
        val foods = listOf(food("oats"))
        val macros = mapOf("oats" to FoodMacros(energyKcal = 380.0, proteinG = 13.0, carbsG = 67.0, fatG = 7.0))
        val foodsRepo = CountingFoodsRepo(foods, macros)
        val meal = SavedMealWithItems(
            meal = SavedMealEntity(id = 1L, name = "Breakfast", createdAt = 100L),
            items = listOf(
                savedItem(1L, 1L, 0, "oats", grams = 50.0),
                savedItem(2L, 1L, 1, "deleted_custom", grams = 100.0)
            )
        )
        val vm = SavedMealsViewModel(FakeSavedMealsRepo(listOf(meal)), foodsRepo, ioDispatcher = testDispatcher)

        val state = vm.sheetState.first { !it.isLoading }
        assertEquals(1, state.meals.size)
        assertEquals(2, state.meals[0].itemCount)
        assertEquals(1, state.meals[0].unavailableCount)
        assertEquals(190.0, state.meals[0].totalCaloriesKcal, 0.001)
    }

    @Test
    fun saveMealValidatesAndInsertsThroughRepo() = runTest {
        val repo = FakeSavedMealsRepo()
        val vm = SavedMealsViewModel(repo, CountingFoodsRepo(emptyList(), emptyMap()), ioDispatcher = testDispatcher)
        var savedName: String? = null
        val drafts = listOf(SavedMealItemDraft("f1", "Oats", 1.0, "cup", 80.0))

        vm.submitSaveMeal("  Quick Oats  ", drafts) { savedName = it }

        assertEquals("Quick Oats", savedName)
        assertNull(vm.saveErrorResId.value)
        assertEquals(1, repo.mealsFlow.value.size)
        assertEquals("Quick Oats", repo.mealsFlow.value[0].meal.name)
    }

    @Test
    fun saveMealFailsWhenItemCountExceedsFifty() = runTest {
        val repo = FakeSavedMealsRepo()
        val vm = SavedMealsViewModel(repo, CountingFoodsRepo(emptyList(), emptyMap()), ioDispatcher = testDispatcher)
        var called = false
        val drafts = (1..51).map { SavedMealItemDraft("f$it", "Food $it", 1.0, "g", 10.0) }

        vm.submitSaveMeal("Too Big", drafts) { called = true }

        assertFalse(called)
        assertEquals(R.string.error_saved_meal_too_many_items, vm.saveErrorResId.value)
        assertTrue(repo.mealsFlow.value.isEmpty())
    }

    @Test
    fun renameMealUpdatesNameSuccessfully() = runTest {
        val repo = FakeSavedMealsRepo(
            listOf(SavedMealWithItems(SavedMealEntity(1L, "Old Name", 100L), emptyList()))
        )
        val vm = SavedMealsViewModel(repo, CountingFoodsRepo(emptyList(), emptyMap()), ioDispatcher = testDispatcher)
        var completed = false

        vm.submitRenameMeal(1L, "  New Name  ") { completed = true }

        assertTrue(completed)
        assertNull(vm.renameErrorResId.value)
        assertEquals("New Name", repo.mealsFlow.value[0].meal.name)
    }

    @Test
    fun deleteMealRemovesMealAndCascadesItems() = runTest {
        val repo = FakeSavedMealsRepo(
            listOf(SavedMealWithItems(SavedMealEntity(1L, "Meal A", 100L), listOf(savedItem(1L, 1L, 0, "oats"))))
        )
        val vm = SavedMealsViewModel(repo, CountingFoodsRepo(emptyList(), emptyMap()), ioDispatcher = testDispatcher)

        vm.deleteMeal(1L)

        assertTrue(repo.mealsFlow.value.isEmpty())
    }

    @Test
    fun addSavedMealInsertsEntriesInTransaction() = runTest {
        val diaryRepo = FakeDiaryRepo()
        val foodsRepo = CountingFoodsRepo(
            listOf(food("f1"), food("f2")),
            mapOf(
                "f1" to FoodMacros(100.0, 10.0, 10.0, 2.0),
                "f2" to FoodMacros(200.0, 20.0, 5.0, 10.0)
            )
        )
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepo,
            foodsRepository = foodsRepo,
            appSettings = StubAppSettings(),
            referenceValuesRepository = StubRefRepo(),
            nutrientTargetsRepository = StubTargetsRepo(),
            clock = fixedClock
        )
        val events = mutableListOf<DiaryUiEvent>()
        val job = backgroundScope.launch(testDispatcher) { diaryVm.events.collect { events.add(it) } }

        val items = listOf(savedItem(1L, 1L, 0, "f1", 50.0), savedItem(2L, 1L, 1, "f2", 150.0))
        diaryVm.addSavedMealEntries(MealType.DINNER, items)

        assertEquals(1, diaryRepo.copyCallCount)
        assertEquals(2, diaryRepo.store.value.size)
        assertTrue(diaryRepo.lastCopiedEntries.all { it.id == 0L })
        assertTrue(diaryRepo.store.value.all { it.date == todayEpochDay && it.meal == MealType.DINNER.name })
        assertEquals(fixedInstant.toEpochMilli(), diaryRepo.store.value[0].loggedAt)
        assertEquals(fixedInstant.toEpochMilli() + 1L, diaryRepo.store.value[1].loggedAt)

        val copyEvent = events.filterIsInstance<DiaryUiEvent.ShowCopyResult>().single()
        assertEquals(2, copyEvent.copiedCount)
        assertEquals(0, copyEvent.skippedCount)
        assertTrue(copyEvent.canUndo)
        assertEquals(CopySource.SAVED_MEAL, copyEvent.source)
        job.cancel()
    }

    @Test
    fun addSavedMealSkipsMissingFoodsAndReportsCount() = runTest {
        val diaryRepo = FakeDiaryRepo()
        val foodsRepo = CountingFoodsRepo(listOf(food("f1")), emptyMap())
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepo,
            foodsRepository = foodsRepo,
            appSettings = StubAppSettings(),
            referenceValuesRepository = StubRefRepo(),
            nutrientTargetsRepository = StubTargetsRepo(),
            clock = fixedClock
        )
        val events = mutableListOf<DiaryUiEvent>()
        val job = backgroundScope.launch(testDispatcher) { diaryVm.events.collect { events.add(it) } }

        val items = listOf(savedItem(1L, 1L, 0, "f1"), savedItem(2L, 1L, 1, "missing_food"))
        diaryVm.addSavedMealEntries(MealType.LUNCH, items)

        assertEquals(1, diaryRepo.store.value.size)
        val copyEvent = events.filterIsInstance<DiaryUiEvent.ShowCopyResult>().single()
        assertEquals(1, copyEvent.copiedCount)
        assertEquals(1, copyEvent.skippedCount)
        assertTrue(copyEvent.canUndo)
        assertEquals(CopySource.SAVED_MEAL, copyEvent.source)
        job.cancel()
    }

    @Test
    fun undoAddSavedMealDeletesCreatedIds() = runTest {
        val diaryRepo = FakeDiaryRepo()
        val foodsRepo = CountingFoodsRepo(listOf(food("f1"), food("f2")), emptyMap())
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepo,
            foodsRepository = foodsRepo,
            appSettings = StubAppSettings(),
            referenceValuesRepository = StubRefRepo(),
            nutrientTargetsRepository = StubTargetsRepo(),
            clock = fixedClock
        )

        val items = listOf(savedItem(1L, 1L, 0, "f1"), savedItem(2L, 1L, 1, "f2"))
        diaryVm.addSavedMealEntries(MealType.BREAKFAST, items)
        val createdIds = diaryRepo.store.value.map { it.id }
        assertEquals(2, createdIds.size)

        diaryVm.undoCopy()

        assertEquals(createdIds, diaryRepo.lastDeletedIds)
        assertTrue(diaryRepo.store.value.isEmpty())
    }

    @Test
    fun cancellationDuringAddDoesNotProduceErrorState() = runTest {
        val repo = FakeSavedMealsRepo().apply {
            throwOnSave = CancellationException("cancelled")
        }
        val foodsRepo = CountingFoodsRepo(listOf(food("f1")), emptyMap())
        val savedVm = SavedMealsViewModel(repo, foodsRepo, ioDispatcher = testDispatcher)
        savedVm.submitSaveMeal("Meal", listOf(SavedMealItemDraft("f1", "Food", 1.0, "g", 10.0))) {}
        assertNull(savedVm.saveErrorResId.value)
        assertFalse(savedVm.isSaving.value)

        val diaryRepo = FakeDiaryRepo().apply {
            throwOnCopy = CancellationException("cancelled")
        }
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepo,
            foodsRepository = foodsRepo,
            appSettings = StubAppSettings(),
            referenceValuesRepository = StubRefRepo(),
            nutrientTargetsRepository = StubTargetsRepo(),
            clock = fixedClock
        )
        val events = mutableListOf<DiaryUiEvent>()
        val job = backgroundScope.launch(testDispatcher) { diaryVm.events.collect { events.add(it) } }

        diaryVm.addSavedMealEntries(MealType.SNACKS, listOf(savedItem(1L, 1L, 0, "f1")))

        assertTrue(events.isEmpty())
        assertNull(diaryVm.activeUndoSession.value)
        job.cancel()
    }
}
