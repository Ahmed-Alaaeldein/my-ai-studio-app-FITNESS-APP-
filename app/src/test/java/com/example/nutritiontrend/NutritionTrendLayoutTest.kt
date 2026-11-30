package com.example.nutritiontrend

import android.app.Application
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.nutritiontrend.data.NutritionTrendRepository
import com.example.nutritiontrend.domain.DailyNutritionTotals
import com.example.nutritiontrend.domain.MacroSplitPercent
import com.example.nutritiontrend.domain.NutritionTrend
import com.example.nutritiontrend.domain.NutritionTrendSeriesPoint
import com.example.nutritiontrend.ui.NutritionTrendScreen
import com.example.nutritiontrend.ui.NutritionTrendUiState
import com.example.nutritiontrend.ui.NutritionTrendViewModel
import com.example.nutritiontrend.ui.ProgressNutritionTrendsRow
import com.example.nutritiontrend.ui.TrendWindow
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NutritionTrendLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val fixedToday = LocalDate.of(2026, 11, 20)
    private val fixedEpochDay = fixedToday.toEpochDay()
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

    private class FakeRepo(
        var totals: List<DailyNutritionTotals> = emptyList(),
        var fail: Boolean = false
    ) : NutritionTrendRepository {
        var callCount = 0
        override suspend fun loadDailyTotals(startEpochDay: Long, endEpochDay: Long): List<DailyNutritionTotals> {
            callCount++
            if (fail) throw RuntimeException("Simulated error")
            return totals
        }
    }

    private class LayoutFakeAppSettings(
        targetKcal: Double? = 2000.0
    ) : AppSettings {
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) {}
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
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(targetKcal)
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

    private fun sampleDailyTotals(): List<DailyNutritionTotals> {
        return (1..5).map { idx ->
            DailyNutritionTotals(
                epochDay = fixedEpochDay - idx.toLong(),
                kcal = 2100.0,
                proteinG = 130.0,
                carbsG = 210.0,
                fatG = 65.0,
                fiberG = 25.0,
                unresolvedEntries = if (idx == 1) 2 else 0
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `ready state at 320dp 2x font renders cleanly`() {
        val repo = FakeRepo(totals = sampleDailyTotals())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, fontScale = 2.0f)
            ) {
                WorkoutFitnessTheme {
                    NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("range_chip_7").assertIsDisplayed()
        composeRule.onNodeWithTag("range_chip_30").assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_trend_bar_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `ready state dark theme renders without clipping`() {
        val repo = FakeRepo(totals = sampleDailyTotals())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("range_chip_7").assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_trend_bar_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `empty state renders guidance message and no chart`() {
        val repo = FakeRepo(totals = emptyList())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }

        composeRule.onNodeWithText("Log at least one full day to see trends. Today is not counted.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_trend_bar_chart").assertDoesNotExist()
    }

    @Test
    fun `empty state with alternate data hints other range`() {
        // Only day -15 is logged (0 in 7d range, 1 in 30d range)
        val repo = FakeRepo(
            totals = listOf(
                DailyNutritionTotals(fixedEpochDay - 15L, 2000.0, 100.0, 200.0, 50.0, 20.0, 0)
            )
        )
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }

        // 7d is selected by default -> alternate has data
        composeRule.onNodeWithText("No logged days in this range. Try the other range.")
            .assertIsDisplayed()
    }

    @Test
    fun `error state retry button invokes callback`() {
        val repo = FakeRepo(totals = sampleDailyTotals(), fail = true)
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("retry_button").assertIsDisplayed()
        repo.fail = false
        composeRule.onNodeWithTag("retry_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nutrition_trend_bar_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp")
    fun `landscape renders cards without overlap`() {
        val repo = FakeRepo(totals = sampleDailyTotals())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("range_chip_7").assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_trend_bar_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `chart canvas has accessibility description`() {
        val repo = FakeRepo(totals = sampleDailyTotals())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nutrition_trend_bar_chart")
            .assertContentDescriptionContains("7-day nutrition trend", substring = true)
    }

    @Test
    fun `target label and fiber and skipped notes render`() {
        // Totals with skipped foods
        val repo = FakeRepo(totals = sampleDailyTotals())
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        // Target was 2000 kcal in LayoutFakeAppSettings
        composeRule.onNodeWithText("Target: 2000 kcal").performScrollTo().assertIsDisplayed()
        // Fiber note
        composeRule.onNodeWithText("Fiber: 25.0 g/day (based on 5 of 5 logged days)")
            .performScrollTo()
            .assertIsDisplayed()
        // Skipped entries note (idx=1 had 2 unresolved)
        composeRule.onNodeWithText("2 entries were skipped because their food is no longer available.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `absent target no fiber zero skipped hide extras`() {
        val totals = listOf(
            DailyNutritionTotals(
                epochDay = fixedEpochDay - 1L,
                kcal = 1900.0,
                proteinG = 120.0,
                carbsG = 200.0,
                fatG = 60.0,
                fiberG = null,
                unresolvedEntries = 0
            )
        )
        val repo = FakeRepo(totals = totals)
        val vm = NutritionTrendViewModel(repo, LayoutFakeAppSettings(targetKcal = null), fixedClock)

        composeRule.setContent {
            WorkoutFitnessTheme {
                NutritionTrendScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Target:", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("No fiber data").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("entries were skipped", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `progress entry row renders at 320dp 2x font scale`() {
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, fontScale = 2.0f)
            ) {
                WorkoutFitnessTheme {
                    ProgressNutritionTrendsRow(onOpenNutritionTrends = {})
                }
            }
        }

        composeRule.onNodeWithTag("progress_nutrition_trends_card").assertIsDisplayed()
    }

    @Test
    fun `progress entry row click invokes callback`() {
        var clicked = false
        composeRule.setContent {
            WorkoutFitnessTheme {
                ProgressNutritionTrendsRow(onOpenNutritionTrends = { clicked = true })
            }
        }

        composeRule.onNodeWithTag("progress_nutrition_trends_card").performClick()
        assertTrue(clicked)
    }
}
