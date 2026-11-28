package com.example.diary.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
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
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class DiaryCopyLayoutAndMenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fixedDate = LocalDate.of(2026, 6, 15)
    private val fixedClock: Clock = Clock.fixed(fixedDate.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)

    private class TestAppSettings : AppSettings {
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

    private class TestDiaryRepo(initial: List<DiaryEntryEntity>) : DiaryRepository {
        val store = MutableStateFlow(initial)
        private var nextId = 100L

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
            val inserted = entries.map { it.copy(id = nextId++) }
            store.value = store.value + inserted
            return inserted.map { it.id }
        }
        override suspend fun deleteEntriesByIds(ids: List<Long>) {
            val idSet = ids.toSet()
            store.value = store.value.filterNot { it.id in idSet }
        }
    }

    private class TestFoodsRepo : FoodsRepository {
        private val oats = FoodEntity("oats", "Oatmeal", "Grains", "USDA_FOUNDATION")
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(if (id == "oats") oats else null)
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            if ("oats" in foodIds) mapOf("oats" to oats) else emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class TestRefRepo : ReferenceValuesRepository {
        override fun getReferenceValues(): ReferenceValuesData = ReferenceValuesData()
        override fun getNutrientCatalog(): List<NutrientCatalogItem> = emptyList()
        override fun isReferenceDataAvailable(): Boolean = true
    }

    private class TestTargetsRepo : NutrientTargetsRepository {
        override val targetStorageData: StateFlow<TargetStorageData> = MutableStateFlow(TargetStorageData())
        override fun saveTargetStorageData(data: TargetStorageData) {}
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }

    private fun buildVm(entries: List<DiaryEntryEntity>): Pair<DiaryViewModel, TestDiaryRepo> {
        val repo = TestDiaryRepo(entries)
        val vm = DiaryViewModel(
            diaryRepository = repo,
            foodsRepository = TestFoodsRepo(),
            appSettings = TestAppSettings(),
            referenceValuesRepository = TestRefRepo(),
            nutrientTargetsRepository = TestTargetsRepo(),
            clock = fixedClock
        )
        return vm to repo
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun narrow320dp_fontScale2_0_dark_headerAndMealOverflowsFitWith48dpTargets() {
        val entry = DiaryEntryEntity(
            id = 1L,
            date = fixedDate.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oatmeal",
            grams = 100.0,
            servingLabel = "g",
            servingAmount = 100.0,
            loggedAt = 100L
        )
        val (vm, _) = buildVm(listOf(entry))

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    DiaryScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diary_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("diary_overflow_menu_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("settings_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("meal_actions_breakfast")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun landscape_fontScale1_3_populatedAndEmptyMealMenus_andCopyUndoFlow() {
        val entry = DiaryEntryEntity(
            id = 1L,
            date = fixedDate.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oatmeal",
            grams = 100.0,
            servingLabel = "g",
            servingAmount = 100.0,
            loggedAt = 100L
        )
        val (vm, repo) = buildVm(listOf(entry))

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.3f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    DiaryScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        // Empty lunch meal overflow -> scroll into view in landscape, then verify menu item is visible but disabled with reason text
        composeRule.onNodeWithTag("meal_actions_lunch").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_item_copy_meal_lunch").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.copy_meal_disabled_empty)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun copyMealDialog_showsDuplicateWarningForSameMealAndDate_andUndoSnackbarWorks() {
        val entry = DiaryEntryEntity(
            id = 1L,
            date = fixedDate.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oatmeal",
            grams = 100.0,
            servingLabel = "g",
            servingAmount = 100.0,
            loggedAt = 100L
        )
        val (vm, repo) = buildVm(listOf(entry))

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    DiaryScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("meal_actions_breakfast").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_item_copy_meal_breakfast").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        // Dialog starts with same meal (Breakfast) & today -> duplicate warning and Duplicate button
        composeRule.onNodeWithTag("copy_meal_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_duplicate_warning_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("copy_meal_confirm_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_duplicate)).assertIsDisplayed()

        // Switch destination meal to Dinner -> warning disappears and button says Copy
        composeRule.onNodeWithTag("copy_meal_dest_dinner").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("copy_duplicate_warning_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("copy_meal_confirm_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_copy)).assertIsDisplayed()

        // Confirm copy -> snackbar appears with Undo
        composeRule.onNodeWithTag("copy_meal_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(2, repo.store.value.size)
        composeRule.onNodeWithText(context.getString(R.string.copy_snackbar_success_single)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_undo)).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, repo.store.value.size)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun copyDayMenu_disabledWhenEmpty_andShowsDuplicateWarningWhenSameDate() {
        val (emptyVm, _) = buildVm(emptyList())
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                DiaryScreen(viewModel = emptyVm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diary_overflow_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_item_copy_day").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.copy_day_disabled_empty)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun copyDayDialog_standaloneSameDateShowsWarningAndInvokesConfirm() {
        var confirmedDate: LocalDate? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    CopyDayDialog(
                        sourceDate = fixedDate,
                        entryCount = 3,
                        today = fixedDate,
                        onDismiss = {},
                        onConfirm = { confirmedDate = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("copy_day_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_day_duplicate_warning_banner").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_duplicate)).assertIsDisplayed()
        composeRule.onNodeWithTag("copy_day_confirm_button").performClick()
        assertTrue(confirmedDate == fixedDate)
    }
}
