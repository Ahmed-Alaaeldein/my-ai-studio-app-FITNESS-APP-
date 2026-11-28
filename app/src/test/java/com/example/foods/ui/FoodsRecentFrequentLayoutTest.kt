package com.example.foods.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.R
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
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FoodsRecentFrequentLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fixedDate = LocalDate.of(2026, 6, 15)
    private val fixedClock: Clock = Clock.fixed(fixedDate.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)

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

    private class FakeCustomRepo : CustomFoodsRepository {
        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = flowOf(emptyList())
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

    private class FakeFoodsRepo(private val foods: List<FoodEntity>) : FoodsRepository {
        private val map = foods.associateBy { it.id }
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> =
            flowOf(if (query.isBlank()) emptyList() else foods.filter { it.description.contains(query, ignoreCase = true) })
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(map[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> =
            flowOf(listOf(FoodPortionEntity(id = 1L, foodId = foodId, label = "cup", gramWeight = 150.0, sortOrder = 0)))
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodIds.mapNotNull { id -> map[id]?.let { id to it } }.toMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class FakeDiaryRepo(
        private val recent: List<DiaryEntryEntity>,
        private val frequent: List<FoodCountTuple>,
        private val defaultEpochDay: Long
    ) : DiaryRepository {
        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(emptyList())
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0
        override fun observeRecentEntries(maxEpochDay: Long, limit: Int): Flow<List<DiaryEntryEntity>> = flowOf(recent)
        override fun observeFrequentFoodCounts(minEpochDay: Long, maxEpochDay: Long, limit: Int): Flow<List<FoodCountTuple>> = flowOf(frequent)
        override suspend fun getLatestEntryForFood(foodId: String, maxEpochDay: Long): DiaryEntryEntity? =
            recent.firstOrNull { it.foodId == foodId }
                ?: DiaryEntryEntity(99L, defaultEpochDay - 5, MealType.LUNCH.name, foodId, foodId, 75.0, "cup", 0.5, 100L)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun emptySearch_showsRecentAndFrequentWithLastServing_tappingPassesPrefill_typingHidesSections() {
        val recentFood = FoodEntity("f_recent", "Greek Yogurt", "Dairy", "USDA_FOUNDATION")
        val freqFood = FoodEntity("f_freq", "Rolled Oats", "Grains", "USDA_FOUNDATION")

        val recentEntry = DiaryEntryEntity(
            id = 1L,
            date = fixedDate.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "f_recent",
            foodName = "Greek Yogurt",
            grams = 200.0,
            servingLabel = "g",
            servingAmount = 200.0,
            loggedAt = 10_000L
        )
        val frequentTuple = FoodCountTuple(
            food_id = "f_freq",
            log_count = 12,
            max_logged_at = 5_000L,
            max_id = 2L
        )

        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepo(listOf(recentFood, freqFood)),
            diaryRepository = FakeDiaryRepo(listOf(recentEntry), listOf(frequentTuple), fixedDate.toEpochDay()),
            customFoodsRepository = FakeCustomRepo(),
            appSettings = FakeAppSettings(),
            clock = fixedClock
        )

        var clickedPrefill: Triple<String, Double, String>? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    FoodsScreen(
                        viewModel = vm,
                        onFoodSelected = {},
                        onFoodSelectedWithPrefill = { id, amt, unit ->
                            clickedPrefill = Triple(id, amt, unit)
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recent_foods_header").assertIsDisplayed()
        composeRule.onNodeWithTag("frequent_foods_header").assertIsDisplayed()
        composeRule.onNodeWithText("Greek Yogurt").assertIsDisplayed()
        composeRule.onNodeWithText("Rolled Oats").assertIsDisplayed()

        // Tap recent food -> prefill passes (f_recent, 200.0, "g")
        composeRule.onNodeWithTag("food_item_f_recent").performClick()
        assertEquals(Triple("f_recent", 200.0, "g"), clickedPrefill)

        // Tap frequent food -> prefill passes (f_freq, 0.5, "cup")
        composeRule.onNodeWithTag("food_item_f_freq").performClick()
        assertEquals(Triple("f_freq", 0.5, "cup"), clickedPrefill)

        // Typing hides Recent & Frequent headers and shows search results
        composeRule.onNodeWithTag("foods_search_field").performTextReplacement("Yogurt")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_foods_header").assertDoesNotExist()
        composeRule.onNodeWithTag("frequent_foods_header").assertDoesNotExist()
        composeRule.onNodeWithTag("foods_results_list").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun landscape_emptyBoth_showsPromptCardAndNoFrequentHeader() {
        val vm = FoodsViewModel(
            foodsRepository = FakeFoodsRepo(emptyList()),
            diaryRepository = FakeDiaryRepo(emptyList(), emptyList(), fixedDate.toEpochDay()),
            customFoodsRepository = FakeCustomRepo(),
            appSettings = FakeAppSettings(),
            clock = fixedClock
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                FoodsScreen(viewModel = vm, onFoodSelected = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recent_foods_header").assertDoesNotExist()
        composeRule.onNodeWithTag("frequent_foods_header").assertDoesNotExist()
        composeRule.onNodeWithTag("foods_prompt_card").assertIsDisplayed()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun foodDetailViewModel_prefillsValidPortion_andFallsBackWhenUnitMissing() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val oats = FoodEntity("oats", "Oats", "Grains", "USDA_FOUNDATION")
            val foodsRepo = FakeFoodsRepo(listOf(oats))
            val diaryRepo = FakeDiaryRepo(emptyList(), emptyList(), fixedDate.toEpochDay())

            // Valid unit ("cup")
            val validVm = FoodDetailViewModel(
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        "foodId" to "oats",
                        FoodDiaryNavArgs.ARG_AMOUNT to "1.5",
                        FoodDiaryNavArgs.ARG_UNIT to "cup"
                    )
                ),
                foodsRepository = foodsRepo,
                diaryRepository = diaryRepo
            )
            assertEquals("1.5", validVm.amountInput.value)
            assertEquals("cup", validVm.selectedUnit.value)

            // Missing/removed portion ("deleted_scoop") -> falls back to 100 g
            val fallbackVm = FoodDetailViewModel(
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        "foodId" to "oats",
                        FoodDiaryNavArgs.ARG_AMOUNT to "2",
                        FoodDiaryNavArgs.ARG_UNIT to "deleted_scoop"
                    )
                ),
                foodsRepository = foodsRepo,
                diaryRepository = diaryRepo
            )
            assertEquals("100", fallbackVm.amountInput.value)
            assertEquals("g", fallbackVm.selectedUnit.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun screenFoodDetail_createRoute_preservesLegacyAndPrefillRoundTrips() {
        val legacyRoute = com.example.ui.navigation.Screen.FoodDetail.createRoute(
            foodId = "TEST_1",
            meal = MealType.BREAKFAST,
            epochDay = 20_000L
        )
        assertEquals("food_detail/TEST_1?meal=BREAKFAST&epochDay=20000", legacyRoute)

        val prefillRoute = com.example.ui.navigation.Screen.FoodDetail.createRoute(
            foodId = "TEST_1",
            meal = MealType.LUNCH,
            epochDay = 20_001L,
            amount = 1.5,
            unit = "1 cup (chopped)"
        )
        assertEquals(
            "food_detail/TEST_1/prefill?meal=LUNCH&epochDay=20001&amount=1.5&unit=1%20cup%20(chopped)",
            prefillRoute
        )

        val handle = SavedStateHandle(
            mapOf(
                FoodDiaryNavArgs.ARG_AMOUNT to "1.5",
                FoodDiaryNavArgs.ARG_UNIT to "1%20cup%20(chopped)"
            )
        )
        val (parsedAmount, parsedUnit) = FoodDiaryNavArgs.readPrefillServing(handle)
        assertEquals(1.5, parsedAmount ?: 0.0, 0.001)
        assertEquals("1 cup (chopped)", parsedUnit)
    }
}
