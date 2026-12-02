package com.example.savedmeals.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.diary.data.MealType
import com.example.diary.ui.DiaryEntryUiItem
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
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SavedMealsLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fixedDate = LocalDate.of(2026, 11, 25)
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

    private class FakeSavedMealsRepo(
        initial: List<SavedMealWithItems> = emptyList()
    ) : SavedMealsRepository {
        val mealsFlow = MutableStateFlow(initial)
        private var nextId = (initial.maxOfOrNull { it.meal.id } ?: 0L) + 1L

        override fun observeSavedMeals(): Flow<List<SavedMealWithItems>> = mealsFlow

        override suspend fun getSavedMeal(id: Long): SavedMealWithItems? =
            mealsFlow.value.firstOrNull { it.meal.id == id }

        override suspend fun saveMeal(rawName: String, items: List<SavedMealItemDraft>): SaveMealResult {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return SaveMealResult.EmptyName
            if (trimmed.length > SavedMealRules.MAX_NAME_LENGTH) return SaveMealResult.NameTooLong
            if (items.isEmpty()) return SaveMealResult.EmptyItems
            if (items.size > SavedMealRules.MAX_ITEMS_PER_MEAL) return SaveMealResult.TooManyItems
            if (mealsFlow.value.any { it.meal.name.equals(trimmed, ignoreCase = true) }) {
                return SaveMealResult.DuplicateName
            }
            val id = nextId++
            val meal = SavedMealEntity(id = id, name = trimmed, createdAt = 1_000L)
            val entities = SavedMealRules.buildOrderedItems(id, items)
            mealsFlow.value = listOf(SavedMealWithItems(meal, entities)) + mealsFlow.value
            return SaveMealResult.Success(id)
        }

        override suspend fun renameMeal(id: Long, rawNewName: String): RenameMealResult {
            val trimmed = rawNewName.trim()
            if (trimmed.isEmpty()) return RenameMealResult.EmptyName
            if (trimmed.length > SavedMealRules.MAX_NAME_LENGTH) return RenameMealResult.NameTooLong
            val duplicate = mealsFlow.value.any { it.meal.id != id && it.meal.name.equals(trimmed, ignoreCase = true) }
            if (duplicate) return RenameMealResult.DuplicateName
            mealsFlow.value = mealsFlow.value.map {
                if (it.meal.id == id) it.copy(meal = it.meal.copy(name = trimmed)) else it
            }
            return RenameMealResult.Success
        }

        override suspend fun deleteMeal(id: Long) {
            mealsFlow.value = mealsFlow.value.filterNot { it.meal.id == id }
        }

        override suspend fun markMealUsed(id: Long) {}
    }

    private class FakeDiaryRepo(initial: List<DiaryEntryEntity> = emptyList()) : DiaryRepository {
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

    private class FakeFoodsRepo(
        private val existingFoodIds: Set<String> = setOf("oats")
    ) : FoodsRepository {
        private val oats = FoodEntity("oats", "Oats", "Grains", "USDA_FOUNDATION")
        private val oatsMacros = FoodMacros(energyKcal = 380.0, proteinG = 13.0, carbsG = 67.0, fatG = 7.0)

        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> =
            flowOf(if (id in existingFoodIds) oats.copy(id = id) else null)
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> =
            foodIds.filter { it in existingFoodIds }.associateWith { oatsMacros }
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodIds.filter { it in existingFoodIds }.associateWith { oats.copy(id = it) }
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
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

    private class FakeRefRepo : ReferenceValuesRepository {
        override fun getReferenceValues(): ReferenceValuesData = ReferenceValuesData()
        override fun getNutrientCatalog(): List<NutrientCatalogItem> = emptyList()
        override fun isReferenceDataAvailable(): Boolean = true
    }

    private class FakeTargetsRepo : NutrientTargetsRepository {
        override val targetStorageData: StateFlow<TargetStorageData> = MutableStateFlow(TargetStorageData())
        override fun saveTargetStorageData(data: TargetStorageData) {}
        override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {}
        override fun updateMacroSettings(settings: MacroTargetSettings) {}
        override fun updateHighlightedNutrients(keys: List<String>) {}
        override fun resetAllTargetsToDefaults() {}
    }

    private fun buildDiaryVm(
        entries: List<DiaryEntryEntity>,
        existingFoodIds: Set<String> = setOf("oats")
    ): Pair<DiaryViewModel, FakeDiaryRepo> {
        val repo = FakeDiaryRepo(entries)
        val vm = DiaryViewModel(
            diaryRepository = repo,
            foodsRepository = FakeFoodsRepo(existingFoodIds),
            appSettings = FakeAppSettings(),
            referenceValuesRepository = FakeRefRepo(),
            nutrientTargetsRepository = FakeTargetsRepo(),
            clock = fixedClock
        )
        return vm to repo
    }

    private fun diaryUiEntry(index: Int = 1) = DiaryEntryUiItem(
        id = index.toLong(),
        foodId = "oats",
        foodName = "Oats $index",
        servingLabel = "cup",
        servingAmount = 1.0,
        grams = 50.0,
        caloriesKcal = 190.0
    )

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun populatedMealMenuShowsSaveAndAdd320dp2x() {
        val entry = DiaryEntryEntity(
            id = 1L,
            date = fixedDate.toEpochDay(),
            meal = MealType.BREAKFAST.name,
            foodId = "oats",
            foodName = "Oats",
            grams = 100.0,
            servingLabel = "g",
            servingAmount = 100.0,
            loggedAt = 100L
        )
        val (vm, _) = buildDiaryVm(listOf(entry))
        val isDark = mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (isDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    DiaryScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("meal_actions_breakfast").performScrollTo().performClick()
        composeRule.waitForIdle()

        for (dark in listOf(false, true)) {
            composeRule.runOnIdle { isDark.value = dark }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("menu_item_save_meal_breakfast").assertIsDisplayed().assertIsEnabled()
            composeRule.onNodeWithTag("menu_item_add_saved_meal_breakfast").assertIsDisplayed().assertIsEnabled()
            composeRule.onNodeWithText(context.getString(R.string.action_save_as_meal)).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.action_add_saved_meal)).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun emptyMealMenuDisablesSaveShowsAdd320dp2x() {
        val (vm, _) = buildDiaryVm(emptyList())
        val isDark = mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (isDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    DiaryScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("meal_actions_lunch").performScrollTo().performClick()
        composeRule.waitForIdle()

        for (dark in listOf(false, true)) {
            composeRule.runOnIdle { isDark.value = dark }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("menu_item_save_meal_lunch").assertIsDisplayed().assertIsNotEnabled()
            composeRule.onNodeWithText(context.getString(R.string.save_meal_disabled_empty)).assertIsDisplayed()
            composeRule.onNodeWithTag("menu_item_add_saved_meal_lunch").assertIsDisplayed().assertIsEnabled()
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun savedMealsSheetEmptyAndPopulated320dp2x() {
        val mealWithUnavailable = SavedMealWithItems(
            meal = SavedMealEntity(id = 7L, name = "Morning Oats & Shake", createdAt = 100L),
            items = listOf(
                SavedMealItemEntity(1L, 7L, 0, "oats", "Oats", 1.0, "cup", 50.0),
                SavedMealItemEntity(2L, 7L, 1, "deleted_food", "Old Bar", 1.0, "bar", 40.0)
            )
        )
        val repo = FakeSavedMealsRepo(emptyList())
        val vm = SavedMealsViewModel(repo, FakeFoodsRepo(setOf("oats")), ioDispatcher = testDispatcher)
        val isDark = mutableStateOf(false)
        var selectedCount = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (isDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    SavedMealsBottomSheet(
                        onDismiss = {},
                        onSelectMeal = { selectedCount = it.size },
                        viewModel = vm
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Empty state in Light & Dark
        for (dark in listOf(false, true)) {
            composeRule.runOnIdle { isDark.value = dark }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("saved_meals_empty_state").assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.saved_meals_empty_state)).assertIsDisplayed()
        }

        // Populated state with 2 items, 190 kcal (from 50g oats), 1 unavailable
        repo.mealsFlow.value = listOf(mealWithUnavailable)
        composeRule.waitForIdle()

        for (dark in listOf(false, true)) {
            composeRule.runOnIdle { isDark.value = dark }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("saved_meals_list")
                .performScrollToNode(hasTestTag("saved_meal_row_7"))
            composeRule.onNodeWithTag("saved_meal_row_7", useUnmergedTree = true)
                .printToLog("SAVED_MEAL_ROW")
            composeRule.onNodeWithTag("saved_meal_row_7").assertIsDisplayed()
            val summaryNode = composeRule.onNodeWithTag("saved_meal_summary_7", useUnmergedTree = true)
            summaryNode.performScrollTo().assertIsDisplayed()
            val summaryBounds = summaryNode.fetchSemanticsNode().boundsInRoot
            println("SAVED_MEAL_SUMMARY_BOUNDS=$summaryBounds")
            assertTrue("saved_meal_summary_7 must have positive bounds", summaryBounds.width > 0f && summaryBounds.height > 0f)
            summaryNode.assert(
                SemanticsMatcher("summary has items, kcal, unavailable") { node ->
                    val text = node.config[SemanticsProperties.Text].joinToString(" ") { it.text }
                    text.contains("2 items") && text.contains("190 kcal") && text.contains("1 unavailable")
                }
            )
            composeRule.onNodeWithTag("saved_meal_menu_btn_7")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        composeRule.onNodeWithTag("saved_meal_row_7").performClick()
        assertEquals(2, selectedCount)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun saveMealDialogErrorsAndSubmit320dp2x() {
        val existingMeal = SavedMealWithItems(
            meal = SavedMealEntity(id = 1L, name = "Post Workout", createdAt = 100L),
            items = listOf(SavedMealItemEntity(1L, 1L, 0, "oats", "Oats", 1.0, "cup", 50.0))
        )
        val repo = FakeSavedMealsRepo(listOf(existingMeal))
        val vm = SavedMealsViewModel(repo, FakeFoodsRepo(), ioDispatcher = testDispatcher)
        val entriesState = mutableStateOf(listOf(diaryUiEntry(1)))
        val isDark = mutableStateOf(false)
        var savedName: String? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (isDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    SaveMealDialog(
                        entries = entriesState.value,
                        onDismiss = {},
                        onSaved = { savedName = it },
                        viewModel = vm
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Duplicate name error in Dark & Light
        composeRule.onNodeWithTag("save_meal_name_input").performTextInput("post workout")
        composeRule.onNodeWithTag("save_meal_confirm_button").performClick()
        composeRule.waitForIdle()

        for (dark in listOf(false, true)) {
            composeRule.runOnIdle { isDark.value = dark }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("save_meal_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("save_meal_error_text").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.error_saved_meal_name_duplicate)).assertIsDisplayed()
        }

        // Valid name saves cleanly
        composeRule.onNodeWithTag("save_meal_name_input").performTextClearance()
        composeRule.onNodeWithTag("save_meal_name_input").performTextInput("  Morning Bowl  ")
        composeRule.onNodeWithTag("save_meal_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Morning Bowl", savedName)

        // > 50 items shows limit error and disables save
        val over50 = (1..51).map { diaryUiEntry(it) }
        composeRule.runOnIdle { entriesState.value = over50 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.error_saved_meal_too_many_items)).assertIsDisplayed()
        composeRule.onNodeWithTag("save_meal_confirm_button").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun renameAndDeleteDialogsFitAt320dp2x() {
        val meal1 = SavedMealWithItems(
            meal = SavedMealEntity(id = 1L, name = "Quick Oats", createdAt = 200L),
            items = listOf(SavedMealItemEntity(1L, 1L, 0, "oats", "Oats", 1.0, "cup", 50.0))
        )
        val meal2 = SavedMealWithItems(
            meal = SavedMealEntity(id = 2L, name = "Dinner Plate", createdAt = 100L),
            items = listOf(SavedMealItemEntity(2L, 2L, 0, "oats", "Oats", 2.0, "cup", 100.0))
        )
        val repo = FakeSavedMealsRepo(listOf(meal1, meal2))
        val vm = SavedMealsViewModel(repo, FakeFoodsRepo(), ioDispatcher = testDispatcher)
        val isDark = mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2.0f)) {
                WorkoutFitnessTheme(
                    themeMode = if (isDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    SavedMealsBottomSheet(
                        onDismiss = {},
                        onSelectMeal = {},
                        viewModel = vm
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Open overflow -> Rename
        composeRule.onNodeWithTag("saved_meal_menu_btn_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("saved_meal_rename_1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("rename_saved_meal_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("rename_saved_meal_input").performTextClearance()
        composeRule.onNodeWithTag("rename_saved_meal_input").performTextInput("dinner plate")
        composeRule.onNodeWithTag("rename_saved_meal_confirm").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_saved_meal_error").performScrollTo().assertIsDisplayed()

        // Valid rename closes dialog and updates list
        composeRule.onNodeWithTag("rename_saved_meal_input").performTextClearance()
        composeRule.onNodeWithTag("rename_saved_meal_input").performTextInput("Power Oats")
        composeRule.onNodeWithTag("rename_saved_meal_confirm").performClick()
        composeRule.waitForIdle()
        assertEquals("Power Oats", repo.mealsFlow.value.first { it.meal.id == 1L }.meal.name)

        // Switch to dark theme and open Delete confirmation
        composeRule.runOnIdle { isDark.value = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("saved_meal_menu_btn_2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("saved_meal_delete_2").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delete_saved_meal_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_saved_meal_confirm").performClick()
        composeRule.waitForIdle()
        assertTrue(repo.mealsFlow.value.none { it.meal.id == 2L })
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun savedMealAddShowsAddedSnackbarAndUndo() {
        val (vm, repo) = buildDiaryVm(emptyList(), existingFoodIds = setOf("oats"))
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                DiaryScreen(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        vm.addSavedMealEntries(
            mealType = MealType.BREAKFAST,
            items = listOf(
                SavedMealItemEntity(1L, 1L, 0, "oats", "Oats", 1.0, "cup", 50.0),
                SavedMealItemEntity(2L, 1L, 1, "missing", "Gone", 1.0, "g", 10.0)
            )
        )
        composeRule.waitForIdle()

        assertEquals(1, repo.store.value.size)
        val expectedText = context.getString(R.string.saved_meal_added_with_skips_single_add, 1)
        composeRule.onNodeWithText(expectedText).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_undo)).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(repo.store.value.isEmpty())
    }
}
