package com.example.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.diary.data.UserDatabase
import com.example.diary.ui.DayReportScreen
import com.example.diary.ui.DayReportViewModel
import com.example.diary.ui.DiaryEntryUiItem
import com.example.diary.ui.DiaryScreen
import com.example.diary.ui.DiaryViewModel
import com.example.diary.ui.components.EditEntryDialog
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.routines.data.DefaultRoutineRepository
import com.example.routines.data.RoutineCreateResult
import com.example.routines.ui.RoutineEditorScreen
import com.example.routines.ui.RoutineEditorViewModel
import com.example.routines.ui.RoutinesScreen
import com.example.routines.ui.RoutinesViewModel
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.settings.ui.InitialProfileSetupScreen
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.targets.domain.NutrientCatalogItem
import com.example.targets.domain.NutrientDefaultResult
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.ui.HighlightedNutrientsDialog
import com.example.targets.ui.NutrientHelpSheetContent
import com.example.targets.ui.NutrientRowUiState
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workoutlog.ui.WorkoutScreen
import com.example.workoutlog.ui.WorkoutViewModel
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.ui.WorkoutsScreen
import com.example.workouts.ui.WorkoutsViewModel
import com.example.workouts.ui.bodymap.computeMuscle3dViewportHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class LandscapeWorkoutAndDiaryDialogsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDatabase: UserDatabase
    private lateinit var exerciseDatabase: ExerciseDatabase
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var diaryRepository: DefaultDiaryRepository
    private lateinit var workoutLogRepository: DefaultWorkoutLogRepository
    private lateinit var routineRepository: DefaultRoutineRepository
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var referenceValuesRepository: DefaultReferenceValuesRepository
    private lateinit var targetsRepository: DefaultNutrientTargetsRepository

    private class StubFoodsRepository(
        initialState: ImportState = ImportState.Importing(0.35f)
    ) : FoodsRepository {
        private val _importState = MutableStateFlow(initialState)
        override val importState: StateFlow<ImportState> = _importState.asStateFlow()
        fun setState(state: ImportState) { _importState.value = state }

        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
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

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        WorkoutsViewModel.hasImportedInProcess = true
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).edit().clear().commit()

        userDatabase = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
            .build()
        exerciseDatabase = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
            .build()

        appSettings = DefaultAppSettings(context)
        diaryRepository = DefaultDiaryRepository(userDatabase.diaryDao())
        workoutLogRepository = DefaultWorkoutLogRepository(userDatabase.workoutLogDao())
        routineRepository = DefaultRoutineRepository(userDatabase, workoutLogRepository)
        val dao = exerciseDatabase.exerciseDao()
        exerciseRepository = DefaultExerciseRepository(
            dao,
            ExerciseImporter(
                dao,
                object : AssetPackReader {
                    override fun listPackFolders() = emptyList<String>()
                    override fun readManifest(folder: String) = null
                    override fun openExercisesStream(folder: String) = null
                    override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
                }
            )
        )
        referenceValuesRepository = DefaultReferenceValuesRepository(context)
        targetsRepository = DefaultNutrientTargetsRepository(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        userDatabase.close()
        exerciseDatabase.close()
    }

    @Test
    fun `WorkoutsScreen clamps compact viewport and keeps dropdowns usable`(): Unit = runBlocking {
        assertEquals(162.dp, computeMuscle3dViewportHeight(360.dp))
        assertEquals(360.dp, computeMuscle3dViewportHeight(800.dp))

        val dao = exerciseDatabase.exerciseDao()
        dao.insertPackMeta(ExercisePackMetaEntity("SRC1", 1, "Source 1", "GIF", "media", "src1"))
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "SRC1:01",
                    source = "SRC1",
                    sourceId = "01",
                    name = "Bench Press",
                    nameSearch = "bench press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = null,
                    level = null,
                    bodyPart = "chest",
                    force = null,
                    mechanic = null,
                    instructions = "[]",
                    mediaType = "GIF"
                )
            )
        )
        dao.insertMuscles(listOf(ExerciseMuscleEntity("SRC1:01", "chest", "PRIMARY")))

        val workoutsVm = WorkoutsViewModel(exerciseRepository, appSettings, ioDispatcher = testDispatcher)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(800.dp).height(360.dp)) {
                    WorkoutsScreen(viewModel = workoutsVm, onExerciseClick = {})
                }
            }
        }
        withTimeout(10_000) { composeRule.waitForIdle() }

        composeRule.onNodeWithTag("muscle_map_card").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("filters")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_muscle_filter").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_muscle_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_muscle_option_all").performClick()
    }

    @Test
    fun `WorkoutScreen RoutinesScreen and RoutineEditorScreen empty states lists and dialogs work at 800x360 fontScale 2_0`(): Unit = runBlocking {
        // Seed 12 routines for StartRoutineDialog scrolling + RoutinesList bottom padding
        val createdIds = (1..12).map { i ->
            (routineRepository.createRoutine("Landscape Routine $i") as RoutineCreateResult.Success).routineId
        }
        val firstRoutineId = createdIds.first()
        routineRepository.addExerciseToRoutine(
            routineId = firstRoutineId,
            exerciseKey = "SRC1:01",
            exerciseName = "Bench Press"
        )
        val routineWithExercises = routineRepository.getRoutine(firstRoutineId)!!
        val firstRoutineExerciseId = routineWithExercises.exercises.first().id

        val workoutVm = WorkoutViewModel(
            savedStateHandle = SavedStateHandle(mapOf("epochDay" to 20000L)),
            workoutLogRepository = workoutLogRepository,
            appSettings = appSettings,
            routineRepository = routineRepository
        )
        val routinesVm = RoutinesViewModel(routineRepository, workoutLogRepository)
        val editorVm = RoutineEditorViewModel(
            savedStateHandle = SavedStateHandle(mapOf("routineId" to firstRoutineId)),
            routineRepository = routineRepository,
            appSettings = appSettings
        )

        var mode by mutableStateOf("workout_empty")
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(800.dp).height(360.dp)) {
                        when (mode) {
                            "workout_empty" -> WorkoutScreen(
                                viewModel = workoutVm,
                                onNavigateToLibrary = {},
                                onAddExercise = {}
                            )
                            "routines" -> RoutinesScreen(
                                viewModel = routinesVm,
                                onTabSelected = {},
                                onOpenRoutine = {},
                                onRoutineStarted = {}
                            )
                            "editor" -> RoutineEditorScreen(
                                viewModel = editorVm,
                                onNavigateBack = {},
                                onAddExercise = {}
                            )
                        }
                    }
                }
            }
        }
        withTimeout(10_000) { composeRule.waitForIdle() }

        // 1. WorkoutScreen EmptyState + StartRoutineDialog with 12 routines -> cancel still displayed & clickable
        composeRule.onNodeWithTag("workout_empty_add_exercise").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("workout_empty_start_routine").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_select_routine_cancel").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 2. Log one exercise in workout so SaveRoutineDialog & StartConflictDialog can be opened
        workoutLogRepository.addExerciseToDay(20000L, "SRC1:01", "Bench Press")
        composeRule.waitForIdle()
        workoutVm.requestSaveRoutine()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_save_routine_cancel").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        workoutVm.confirmStartRoutine(firstRoutineId) {}
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_conflict_replace").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_conflict_cancel").assertIsDisplayed().performClick()

        // 3. RoutinesScreen list & conflict dialog
        composeRule.runOnIdle { mode = "routines" }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(createdIds.last())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("routine_card_${createdIds.last()}").assertIsDisplayed()

        // 4. RoutineEditorScreen plan dialog scrolls to Confirm / Clear / Cancel
        composeRule.runOnIdle { mode = "editor" }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(firstRoutineExerciseId)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("routine_exercise_plan_$firstRoutineExerciseId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_plan_confirm").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_plan_cancel").assertIsDisplayed().performClick()
    }

    @Test
    fun `Diary EditEntry HighlightedNutrients NutrientHelp InitialProfileSetup and DayReport work at 800x360 fontScale 2_0`(): Unit = runBlocking {
        val today = LocalDate.now().toEpochDay()
        val foodsStub = StubFoodsRepository(ImportState.Importing(0.42f))
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepository,
            foodsRepository = foodsStub,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = targetsRepository
        )
        val dayReportVm = DayReportViewModel(
            savedStateHandle = SavedStateHandle(mapOf("epochDay" to today.toString())),
            diaryRepository = diaryRepository,
            foodsRepository = foodsStub,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = targetsRepository
        )

        val dummyEntry = DiaryEntryUiItem(
            id = 1L,
            foodId = "F1",
            foodName = "Landscape Oatmeal",
            servingLabel = "g",
            servingAmount = 100.0,
            grams = 100.0,
            caloriesKcal = 350.0,
            isAvailable = true,
            displayCalories = "350 kcal"
        )
        val dummyCatalog = (1..15).map { idx ->
            NutrientCatalogItem(
                key = "nut_$idx",
                name = "Landscape Nutrient $idx",
                unit = "mg",
                group = "Vitamins",
                hasData = true,
                displayOrder = idx
            )
        }
        val dummyHelpRow = NutrientRowUiState(
            item = dummyCatalog.first(),
            defaultInfo = NutrientDefaultResult(
                defaultTarget = 90.0,
                defaultMax = 2000.0,
                targetType = "RDA",
                maxName = "UL",
                ulScope = "supplement_only",
                band = "19-30 y",
                note = "Long explanatory reference note that wraps across multiple lines in compact landscape with fontScale 2.0."
            ),
            setting = NutrientTargetSetting(key = "nut_1"),
            effectiveTarget = 90.0,
            effectiveMax = 2000.0,
            isMacroRow = false,
            isEnergyRow = false
        )

        var section by mutableStateOf("diary")
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(800.dp).height(360.dp)) {
                        when (section) {
                            "diary" -> DiaryScreen(viewModel = diaryVm)
                            "edit_dialog" -> EditEntryDialog(dummyEntry, {}, {}, {})
                            "highlighted_dialog" -> HighlightedNutrientsDialog(dummyCatalog, listOf("nut_1"), {}, {})
                            "help_sheet" -> NutrientHelpSheetContent(dummyHelpRow, {})
                            "initial_setup" -> InitialProfileSetupScreen({}, {})
                            "day_report" -> DayReportScreen(dayReportVm, {}, {})
                        }
                    }
                }
            }
        }
        withTimeout(10_000) { composeRule.waitForIdle() }

        // Diary Importing & Error
        composeRule.onNodeWithTag("diary_import_progress_bar").assertIsDisplayed()
        composeRule.runOnIdle { foodsStub.setState(ImportState.Error("fail")) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("retry_import_button").performScrollTo().assertIsDisplayed()

        // EditEntryDialog confirm & dismiss actions stay visible
        composeRule.runOnIdle { section = "edit_dialog" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_save_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_cancel_button").assertIsDisplayed()

        // HighlightedNutrientsDialog Done button stays clickable even with 15 nutrients at 360dp @ 2.0x
        composeRule.runOnIdle { section = "highlighted_dialog" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("highlighted_dialog_done_button").assertIsDisplayed().performClick()

        // NutrientHelpSheetContent scrolls to close button
        composeRule.runOnIdle { section = "help_sheet" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("help_sheet_close_button").performScrollTo().assertIsDisplayed()

        // InitialProfileSetupScreen scrolls to calculate and skip buttons
        composeRule.runOnIdle { section = "initial_setup" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("initial_setup_calculate_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("initial_setup_skip_button").performScrollTo().assertIsDisplayed()

        // DayReportScreen scrollable in compact landscape
        composeRule.runOnIdle { section = "day_report" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("day_report_title").assertIsDisplayed()
    }
}
