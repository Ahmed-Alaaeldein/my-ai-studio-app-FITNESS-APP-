package com.example.weight

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.ui.DiaryScreen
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
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.domain.WeightUnit
import com.example.targets.data.NutrientTargetsRepository
import com.example.targets.data.ReferenceValuesRepository
import com.example.targets.domain.MacroTargetSettings
import com.example.targets.domain.NutrientCatalogItem
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.ReferenceValuesData
import com.example.targets.domain.TargetStorageData
import com.example.ui.QuickAddAction
import com.example.ui.QuickAddContext
import com.example.ui.QuickAddSheetContent
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.weight.data.WeightEntryEntity
import com.example.weight.ui.ProgressBodyWeightCardContent
import com.example.weight.ui.ProgressWeightCardUiState
import com.example.weight.ui.WeightLogScreen
import com.example.weight.ui.WeightLogViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WeightLogLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fixedToday = LocalDate.of(2026, 11, 20)
    private val fixedClock: Clock = Clock.fixed(
        fixedToday.atStartOfDay(ZoneOffset.UTC).toInstant(),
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

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `weight log portrait renders form chart history`() {
        val today = fixedToday.toEpochDay()
        val repo = FakeWeightRepository(
            listOf(
                WeightEntryEntity(id = 1L, date = today - 20L, weightKg = 76.0, note = "start"),
                WeightEntryEntity(id = 2L, date = today, weightKg = 74.5, note = "today")
            )
        )
        val vm = WeightLogViewModel(repo, FakeWeightAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                WeightLogScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weight_log_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_entry_form_card").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_save_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("weight_log_list").performScrollToKey("trend_chart_card")
        composeRule.onNodeWithTag("weight_trend_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_trend_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_chart_weekly_rate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_log_list").performScrollToKey(2L)
        composeRule.onNodeWithTag("weight_history_item_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_edit_2")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("weight_delete_2")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `weight log 320dp 2x font dark has no clip`() {
        val today = fixedToday.toEpochDay()
        val repo = FakeWeightRepository(
            listOf(
                WeightEntryEntity(id = 1L, date = today - 7L, weightKg = 75.5),
                WeightEntryEntity(id = 2L, date = today, weightKg = 74.8, note = "morning")
            )
        )
        val vm = WeightLogViewModel(repo, FakeWeightAppSettings(), fixedClock)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    WeightLogScreen(viewModel = vm, onNavigateBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weight_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_save_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("weight_log_list").performScrollToKey("trend_chart_card")
        composeRule.onNodeWithTag("weight_range_days_30").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_range_all").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_trend_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_log_list").performScrollToKey(2L)
        composeRule.onNodeWithTag("weight_history_item_2").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `weight log landscape and chart semantics`() {
        val today = fixedToday.toEpochDay()
        val repo = FakeWeightRepository(
            listOf(
                WeightEntryEntity(id = 1L, date = today - 5L, weightKg = 75.2),
                WeightEntryEntity(id = 2L, date = today, weightKg = 74.9)
            )
        )
        val vm = WeightLogViewModel(repo, FakeWeightAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                WeightLogScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weight_log_list").performScrollToKey("trend_chart_card")
        composeRule.onNodeWithTag("weight_trend_chart")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("has chart summary contentDescription") { node ->
                    val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString(" ")
                        .orEmpty()
                    desc.contains("30d") && desc.contains("75.2") && desc.contains("74.9")
                }
            )
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `progress weight card 320dp 2x light and dark`() {
        val today = fixedToday.toEpochDay()
        val emptyState = ProgressWeightCardUiState(
            latestWeightKg = null,
            latestEpochDay = null,
            sevenDayChangeKg = null,
            weightUnit = WeightUnit.KG,
            todayEpochDay = today
        )
        val populatedState = ProgressWeightCardUiState(
            latestWeightKg = 74.2,
            latestEpochDay = today,
            sevenDayChangeKg = -0.6,
            weightUnit = WeightUnit.KG,
            todayEpochDay = today
        )

        val darkMode = androidx.compose.runtime.mutableStateOf(false)
        val populated = androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (darkMode.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    ProgressBodyWeightCardContent(
                        uiState = if (populated.value) populatedState else emptyState,
                        onOpenWeightLog = {}
                    )
                }
            }
        }

        for (isDark in listOf(false, true)) {
            for (isPopulated in listOf(false, true)) {
                composeRule.runOnIdle {
                    darkMode.value = isDark
                    populated.value = isPopulated
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("progress_body_weight_card").assertIsDisplayed()
                composeRule.onNodeWithTag("progress_log_weight_button")
                    .assertIsDisplayed()
                    .assertHeightIsAtLeast(48.dp)
                if (isPopulated) {
                    composeRule.onNodeWithTag("progress_weight_latest_value", useUnmergedTree = true).assertIsDisplayed()
                    composeRule.onNodeWithTag("progress_weight_7d_change", useUnmergedTree = true).assertIsDisplayed()
                } else {
                    composeRule.onNodeWithTag("progress_weight_empty_text", useUnmergedTree = true).assertIsDisplayed()
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `progress weight card height under 96dp at 1x`() {
        val today = fixedToday.toEpochDay()
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressBodyWeightCardContent(
                    uiState = ProgressWeightCardUiState(
                        latestWeightKg = 74.2,
                        latestEpochDay = today,
                        sevenDayChangeKg = -0.4,
                        weightUnit = WeightUnit.KG,
                        todayEpochDay = today
                    ),
                    onOpenWeightLog = {}
                )
            }
        }
        composeRule.waitForIdle()
        val bounds = composeRule.onNodeWithTag("progress_body_weight_card").getUnclippedBoundsInRoot()
        val heightDp = bounds.bottom - bounds.top
        assertTrue("Expected card height <= 96dp, was $heightDp", heightDp <= 96.dp)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `diary prompt 320dp 2x wraps three buttons`() {
        val settings = FakeWeightAppSettings().apply { setProfileSaved(false) }
        val diaryVm = DiaryViewModel(
            diaryRepository = EmptyDiaryRepo(),
            foodsRepository = EmptyFoodsRepo(),
            appSettings = settings,
            referenceValuesRepository = EmptyRefRepo(),
            nutrientTargetsRepository = EmptyTargetsRepo(),
            clock = fixedClock
        )
        var weightLogClicks = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    DiaryScreen(
                        viewModel = diaryVm,
                        onNavigateToWeightLog = { weightLogClicks++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("profile_prompt_card").assertIsDisplayed()
        composeRule.onNodeWithTag("enter_details_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("diary_prompt_log_weight_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("not_now_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        assertEquals(1, weightLogClicks)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `quick add sheet shows log weight action`() {
        var selectedAction: QuickAddAction? = null
        val quickAddContext = QuickAddContext(
            currentTime = LocalTime.of(9, 0),
            diaryEpochDay = fixedToday.toEpochDay(),
            workoutEpochDay = fixedToday.toEpochDay()
        )
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                QuickAddSheetContent(
                    context = quickAddContext,
                    onActionSelected = { selectedAction = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_add_action_log_weight")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(QuickAddAction.LOG_WEIGHT, selectedAction)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `profile dialog derived vs custom text`() {
        val baseProfile = ProfileSettings(
            sex = com.example.settings.domain.Sex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 80.0,
            weightUnit = WeightUnit.KG
        )
        val settings = FakeWeightAppSettings(baseProfile)
        val derivedKcal = com.example.settings.domain.calculateDailyTarget(baseProfile.toProfileData())!!
            .dailyTargetKcal
        settings.setCalorieTargetKcal(kotlin.math.round(derivedKcal))

        val repo = FakeWeightRepository()
        val vm = WeightLogViewModel(repo, settings, fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                WeightLogScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        vm.onWeightInputChanged("76.0")
        vm.saveEntry()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weight_profile_link_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_profile_dialog_message").assert(
            SemanticsMatcher("derived dialog mentions kcal") { node ->
                val txt = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
                txt.contains("kcal")
            }
        )
        composeRule.onNodeWithTag("weight_profile_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(76.0, settings.profileSettings.value.weightKg!!, 0.0001)

        // Now switch to CUSTOM kcal target and save 72.0 -> no kcal line
        settings.setCalorieTargetKcal(2100.0)
        vm.onWeightInputChanged("72.0")
        vm.saveEntry()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weight_profile_link_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_profile_dialog_message").assert(
            SemanticsMatcher("custom dialog omits kcal") { node ->
                val txt = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
                !txt.contains("kcal")
            }
        )
        composeRule.onNodeWithTag("weight_profile_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(72.0, settings.profileSettings.value.weightKg!!, 0.0001)
        assertEquals(2100.0, settings.calorieTargetKcal.value!!, 0.0001)
    }

    private fun <T> androidx.compose.ui.semantics.SemanticsConfiguration.getOrNull(
        key: androidx.compose.ui.semantics.SemanticsPropertyKey<T>
    ): T? = if (contains(key)) get(key) else null

    private class EmptyDiaryRepo : DiaryRepository {
        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(emptyList())
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntryById(id: Long) {}
        override suspend fun countEntriesForFood(foodId: String): Int = 0
        override suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity> = emptyList()
        override suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity> = emptyList()
        override suspend fun copyEntries(entries: List<DiaryEntryEntity>): List<Long> = emptyList()
        override suspend fun deleteEntriesByIds(ids: List<Long>) {}
    }

    private class EmptyFoodsRepo : FoodsRepository {
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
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

    private class EmptyRefRepo : ReferenceValuesRepository {
        override fun getReferenceValues(): ReferenceValuesData = ReferenceValuesData()
        override fun getNutrientCatalog(): List<NutrientCatalogItem> = emptyList()
        override fun isReferenceDataAvailable(): Boolean = true
    }

    private class EmptyTargetsRepo : NutrientTargetsRepository {
        override val targetStorageData: StateFlow<TargetStorageData> = MutableStateFlow(TargetStorageData())
        override fun saveTargetStorageData(data: TargetStorageData) {}
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }
}
