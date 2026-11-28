package com.example.foods.ui

import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
import com.example.diary.domain.FoodCountTuple
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.foods.domain.FoodSourceFilterLogic
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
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
class FoodsRecentFrequentViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val fixedDate = LocalDate.of(2026, 6, 15)
    private val fixedEpochDay = fixedDate.toEpochDay()
    private val fixedClock: Clock = Clock.fixed(
        fixedDate.atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAppSettings(initialFilter: String = FoodSourceFilterLogic.FILTER_ALL) : AppSettings {
        private val _filter = MutableStateFlow(initialFilter)
        override val foodSourceFilter: StateFlow<String> = _filter
        override fun setFoodSourceFilter(source: String) { _filter.value = source }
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

    private class FakeFoodsRepository(
        foods: List<FoodEntity>,
        private val supplementIds: Set<String> = emptySet()
    ) : FoodsRepository {
        val foodMap = foods.associateBy { it.id }.toMutableMap()
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodMap[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodIds.mapNotNull { id -> foodMap[id]?.let { id to it } }.toMap()
        override suspend fun getSupplementFoodIds(foodIds: List<String>): Set<String> =
            foodIds.filter { it in supplementIds }.toSet()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class FakeCustomFoodsRepository(
        private val customFoods: List<CustomFoodEntity> = emptyList()
    ) : CustomFoodsRepository {
        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = flowOf(customFoods)
        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> = flowOf(customFoods)
        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> =
            flowOf(customFoods.firstOrNull { it.id == id })
        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? =
            customFoods.firstOrNull { it.id == id }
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

    private class FakeDiaryRepository(initialEntries: List<DiaryEntryEntity>) : DiaryRepository {
        val entriesFlow = MutableStateFlow(initialEntries)

        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(emptyList())
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0

        override fun observeRecentEntries(maxEpochDay: Long, limit: Int): Flow<List<DiaryEntryEntity>> =
            entriesFlow.map { list ->
                list.filter { it.date <= maxEpochDay }
                    .sortedWith(compareByDescending<DiaryEntryEntity> { it.loggedAt }.thenByDescending { it.id })
                    .take(limit)
            }

        override fun observeFrequentFoodCounts(
            minEpochDay: Long,
            maxEpochDay: Long,
            limit: Int
        ): Flow<List<FoodCountTuple>> = entriesFlow.map { list ->
            list.filter { it.date in minEpochDay..maxEpochDay }
                .groupBy { it.foodId }
                .map { (foodId, group) ->
                    FoodCountTuple(
                        food_id = foodId,
                        log_count = group.size,
                        max_logged_at = group.maxOf { it.loggedAt },
                        max_id = group.maxOf { it.id }
                    )
                }
                .sortedWith(
                    compareByDescending<FoodCountTuple> { it.log_count }
                        .thenByDescending { it.max_logged_at }
                        .thenByDescending { it.max_id }
                )
                .take(limit)
        }

        override suspend fun getLatestEntryForFood(foodId: String, maxEpochDay: Long): DiaryEntryEntity? {
            return entriesFlow.value
                .filter { it.foodId == foodId && it.date <= maxEpochDay }
                .sortedWith(compareByDescending<DiaryEntryEntity> { it.loggedAt }.thenByDescending { it.id })
                .firstOrNull()
        }
    }

    private fun food(id: String, source: String = "USDA_FOUNDATION") = FoodEntity(
        id = id,
        description = "Food $id",
        category = "Test",
        source = source
    )

    private fun entry(
        id: Long,
        foodId: String,
        date: Long = fixedEpochDay,
        loggedAt: Long = id * 100L,
        amount: Double = 1.0,
        unit: String = "g"
    ) = DiaryEntryEntity(
        id = id,
        date = date,
        meal = MealType.BREAKFAST.name,
        foodId = foodId,
        foodName = "Food $foodId",
        grams = 100.0,
        servingLabel = unit,
        servingAmount = amount,
        loggedAt = loggedAt
    )

    @Test
    fun recentAndFrequent_excludesRecentOverlap_andTopsUpFrequentTo10() = testScope.runTest {
        val foods = (1..22).map { food("f$it") }
        val entries = mutableListOf<DiaryEntryEntity>()
        var nextId = 1L

        // Recent 10: f1..f10 logged at timestamps 10_000..10_009 (f10 is newest)
        // Give f10..f8 high frequency too — they MUST be excluded from Frequent because they are in Recent!
        for (i in 1..10) {
            repeat(5) {
                entries.add(entry(id = nextId++, foodId = "f$i", loggedAt = 9_000L + i))
            }
            entries.add(entry(id = nextId++, foodId = "f$i", loggedAt = 10_000L + i, amount = i.toDouble(), unit = "cup"))
        }
        // Remaining 12 foods: f11..f22 logged older (so not in Recent top 10), with varying counts
        for (i in 11..22) {
            val count = 25 - i // f11 has 14, f12 has 13, ..., f22 has 3
            repeat(count) {
                entries.add(entry(id = nextId++, foodId = "f$i", loggedAt = 1_000L + i))
            }
        }

        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepository(foods),
            diaryRepository = FakeDiaryRepository(entries),
            customFoodsRepository = FakeCustomFoodsRepository(),
            appSettings = FakeAppSettings(),
            clock = fixedClock
        )
        val collectRecent = launch { vm.recentFoods.collect {} }
        val collectFreq = launch { vm.frequentFoods.collect {} }
        advanceUntilIdle()

        val recent = vm.recentFoods.value
        val frequent = vm.frequentFoods.value

        assertEquals(10, recent.size)
        assertEquals((10 downTo 1).map { "f$it" }, recent.map { it.food.id })
        assertEquals(10.0, recent.first().lastServingAmount, 0.001)
        assertEquals("cup", recent.first().lastServingLabel)

        assertEquals(10, frequent.size)
        assertEquals((11..20).map { "f$it" }, frequent.map { it.food.id })
        assertTrue(frequent.none { freqItem -> recent.any { it.food.id == freqItem.food.id } })

        collectRecent.cancel()
        collectFreq.cancel()
    }

    @Test
    fun frequentSection_isEmptyWhenAllFrequentFoodsAreAlreadyInRecent() = testScope.runTest {
        val foods = (1..5).map { food("f$it") }
        val entries = (1..5).map { i ->
            entry(id = i.toLong(), foodId = "f$i", loggedAt = 1_000L + i)
        }

        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepository(foods),
            diaryRepository = FakeDiaryRepository(entries),
            customFoodsRepository = FakeCustomFoodsRepository(),
            appSettings = FakeAppSettings(),
            clock = fixedClock
        )
        val collectRecent = launch { vm.recentFoods.collect {} }
        val collectFreq = launch { vm.frequentFoods.collect {} }
        advanceUntilIdle()

        assertEquals(5, vm.recentFoods.value.size)
        assertTrue(vm.frequentFoods.value.isEmpty())

        collectRecent.cancel()
        collectFreq.cancel()
    }

    @Test
    fun sourceFilter_customOverfetchesPastManyUsdaRows_andOmitsDeletedCustomFoods() = testScope.runTest {
        val foods = (1..25).map { food("usda_$it", source = "USDA_FOUNDATION") } +
            listOf(
                food("CUSTOM:1", source = "CUSTOM"),
                food("CUSTOM:2", source = "CUSTOM")
            )
        val entries = mutableListOf<DiaryEntryEntity>()
        var nextId = 1L
        // Older custom food logs (including CUSTOM:deleted which does not exist in FoodsRepository)
        entries.add(entry(id = nextId++, foodId = "CUSTOM:deleted", loggedAt = 9_999L))
        entries.add(entry(id = nextId++, foodId = "CUSTOM:1", loggedAt = 500L, amount = 2.0, unit = "scoop"))
        entries.add(entry(id = nextId++, foodId = "CUSTOM:2", loggedAt = 600L, amount = 3.0, unit = "tbsp"))
        // 25 newer USDA entries on top
        for (i in 1..25) {
            entries.add(entry(id = nextId++, foodId = "usda_$i", loggedAt = 1_000L + i))
        }

        val customFoods = listOf(
            CustomFoodEntity(id = "CUSTOM:1", name = "Food CUSTOM:1", isSupplement = true),
            CustomFoodEntity(id = "CUSTOM:2", name = "Food CUSTOM:2", isSupplement = false)
        )
        val settings = FakeAppSettings(FoodSourceFilterLogic.FILTER_CUSTOM)
        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepository(foods, supplementIds = setOf("CUSTOM:1")),
            diaryRepository = FakeDiaryRepository(entries),
            customFoodsRepository = FakeCustomFoodsRepository(customFoods),
            appSettings = settings,
            clock = fixedClock
        )
        val collectRecent = launch { vm.recentFoods.collect {} }
        val collectFreq = launch { vm.frequentFoods.collect {} }
        advanceUntilIdle()

        val customRecent = vm.recentFoods.value
        assertEquals(listOf("CUSTOM:2", "CUSTOM:1"), customRecent.map { it.food.id })
        assertTrue(customRecent[1].isSupplement)
        assertEquals(2.0, customRecent[1].lastServingAmount, 0.001)
        assertEquals("scoop", customRecent[1].lastServingLabel)

        collectRecent.cancel()
        collectFreq.cancel()
    }

    @Test
    fun futureEntriesIgnored_and60DayWindowRespected_withTieBreakOrder() = testScope.runTest {
        val foods = (1..14).map { food("f$it") }
        val entries = mutableListOf<DiaryEntryEntity>()
        var nextId = 1L

        // Fill Recent (10 foods) so remaining foods appear in Frequent
        for (i in 1..10) {
            entries.add(entry(id = nextId++, foodId = "f$i", date = fixedEpochDay, loggedAt = 50_000L + i))
        }

        // Future entry for f11 (today + 1): must be completely ignored by both Recent & Frequent!
        entries.add(entry(id = nextId++, foodId = "f11", date = fixedEpochDay + 1, loggedAt = 99_999L))

        // f12 logged 61 days ago (date = today - 61): outside 60-day Frequent window!
        repeat(5) {
            entries.add(entry(id = nextId++, foodId = "f12", date = fixedEpochDay - 61, loggedAt = 5_000L + it))
        }

        // f13 logged 60 days ago (date = today - 60): inclusive boundary -> counts! (2 times, loggedAt = 6_000)
        entries.add(entry(id = nextId++, foodId = "f13", date = fixedEpochDay - 60, loggedAt = 5_900L))
        entries.add(entry(id = nextId++, foodId = "f13", date = fixedEpochDay - 60, loggedAt = 6_000L))

        // f14 logged 10 days ago: 2 times, higher loggedAt = 7_000 -> beats f13 on tie-break!
        entries.add(entry(id = nextId++, foodId = "f14", date = fixedEpochDay - 10, loggedAt = 6_900L))
        entries.add(entry(id = nextId++, foodId = "f14", date = fixedEpochDay - 10, loggedAt = 7_000L))

        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepository(foods),
            diaryRepository = FakeDiaryRepository(entries),
            customFoodsRepository = FakeCustomFoodsRepository(),
            appSettings = FakeAppSettings(),
            clock = fixedClock
        )
        val collectRecent = launch { vm.recentFoods.collect {} }
        val collectFreq = launch { vm.frequentFoods.collect {} }
        advanceUntilIdle()

        val recentIds = vm.recentFoods.value.map { it.food.id }
        val frequentIds = vm.frequentFoods.value.map { it.food.id }

        assertTrue("f11" !in recentIds)
        assertEquals(listOf("f14", "f13"), frequentIds)

        collectRecent.cancel()
        collectFreq.cancel()
    }
}
