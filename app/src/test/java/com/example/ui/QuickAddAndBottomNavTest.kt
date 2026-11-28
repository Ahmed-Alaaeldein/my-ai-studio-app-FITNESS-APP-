package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.diary.data.MealType
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuickAddAndBottomNavTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `QuickAddNavigator resolves every sheet action with right destination meal and date`() {
        val diaryDay = LocalDate.of(2026, 10, 31).toEpochDay()
        val workoutDay = LocalDate.of(2026, 11, 2).toEpochDay()
        val dinnerTime = LocalTime.of(18, 30)
        val context = QuickAddContext(
            currentTime = dinnerTime,
            diaryEpochDay = diaryDay,
            workoutEpochDay = workoutDay
        )

        val logFood = QuickAddNavigator.resolve(QuickAddAction.LOG_FOOD, context)
        assertEquals("foods?meal=DINNER&epochDay=$diaryDay", logFood.route)
        assertTrue(logFood.isFoodsAddMode)
        assertNull(logFood.workoutsTabModeUpdate)

        val logExercise = QuickAddNavigator.resolve(QuickAddAction.LOG_EXERCISE, context)
        assertEquals("workouts_pick/$workoutDay", logExercise.route)
        assertFalse(logExercise.isFoodsAddMode)

        val customFood = QuickAddNavigator.resolve(QuickAddAction.CREATE_CUSTOM_FOOD, context)
        assertEquals("custom_food/new", customFood.route)

        val startRoutine = QuickAddNavigator.resolve(QuickAddAction.START_ROUTINE, context)
        assertEquals(Screen.Routines.route, startRoutine.route)
        assertEquals(WorkoutsTabMode.ROUTINES, startRoutine.workoutsTabModeUpdate)

        val scanBarcode = QuickAddNavigator.resolve(QuickAddAction.SCAN_BARCODE, context)
        assertEquals(
            "barcode_scanner?mode=FIND_AND_LOG&meal=DINNER&epochDay=$diaryDay",
            scanBarcode.route
        )
        assertFalse(scanBarcode.isFoodsAddMode)
        assertNull(scanBarcode.workoutsTabModeUpdate)
    }

    @Test
    fun `QuickAddSheet actions navigate real NavHost to exact destination with meal and date`() {
        val diaryDay = LocalDate.of(2026, 10, 31).toEpochDay()
        val workoutDay = LocalDate.of(2026, 11, 5).toEpochDay()
        val quickAddContext = QuickAddContext(
            currentTime = LocalTime.of(12, 15), // LUNCH
            diaryEpochDay = diaryDay,
            workoutEpochDay = workoutDay
        )

        lateinit var navController: NavHostController
        var updatedTabMode: WorkoutsTabMode? = null
        var sheetVisible by mutableStateOf(true)
        var capturedFoodsMeal: MealType? = null
        var capturedFoodsEpochDay: Long? = null
        var capturedWorkoutPickDay: Long? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                NavHost(navController = navController, startDestination = Screen.Diary.route) {
                    composable(Screen.Diary.route) { Text("Diary", modifier = Modifier.testTag("dest_diary")) }
                    composable(
                        route = Screen.Foods.route,
                        arguments = listOf(
                            navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                type = NavType.LongType
                                defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                            }
                        )
                    ) { entry ->
                        val parsed = FoodDiaryNavArgs.readFromBackStackEntry(entry)
                        capturedFoodsMeal = parsed.first
                        capturedFoodsEpochDay = parsed.second
                        Text("Foods:${parsed.first}:${parsed.second}", modifier = Modifier.testTag("dest_foods"))
                    }
                    composable(
                        route = Screen.WorkoutsPick.route,
                        arguments = listOf(navArgument("epochDay") { type = NavType.LongType })
                    ) { entry ->
                        capturedWorkoutPickDay = entry.arguments?.getLong("epochDay")
                        Text("Pick:$capturedWorkoutPickDay", modifier = Modifier.testTag("dest_workouts_pick"))
                    }
                    composable(
                        route = Screen.CustomFoodNew.route,
                        arguments = listOf(
                            navArgument("sourceFoodId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("barcode") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) {
                        Text("CustomNew", modifier = Modifier.testTag("dest_custom_food_new"))
                    }
                    composable(Screen.Routines.route) {
                        Text("Routines", modifier = Modifier.testTag("dest_routines"))
                    }
                    composable(
                        route = Screen.BarcodeScanner.route,
                        arguments = listOf(
                            navArgument(com.example.scanner.ui.BarcodeScannerViewModel.ARG_MODE) {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                type = NavType.LongType
                                defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                            }
                        )
                    ) { entry ->
                        val (meal, day) = FoodDiaryNavArgs.readFromBackStackEntry(entry)
                        val mode = entry.arguments?.getString(com.example.scanner.ui.BarcodeScannerViewModel.ARG_MODE)
                        Text(
                            "Scanner:$mode:$meal:$day",
                            modifier = Modifier.testTag("dest_barcode_scanner")
                        )
                    }
                }
                if (sheetVisible) {
                    QuickAddSheetContent(
                        context = quickAddContext,
                        onActionSelected = { action ->
                            sheetVisible = false
                            QuickAddNavigator.navigate(
                                navController = navController,
                                action = action,
                                context = quickAddContext,
                                onUpdateWorkoutsTabMode = { updatedTabMode = it }
                            )
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Log Food -> Foods add mode (LUNCH + diaryDay)
        composeRule.onNodeWithTag("quick_add_action_log_food").performClick()
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
        composeRule.onNodeWithTag("dest_foods").assertIsDisplayed()
        assertEquals(MealType.LUNCH, capturedFoodsMeal)
        assertEquals(diaryDay, capturedFoodsEpochDay)

        // 2. Log Exercise -> WorkoutsPick with workoutDay
        sheetVisible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_log_exercise").performClick()
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
        composeRule.onNodeWithTag("dest_workouts_pick").assertIsDisplayed()
        assertEquals(workoutDay, capturedWorkoutPickDay)

        // 3. Create Custom Food -> CustomFoodNew
        sheetVisible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_create_custom_food").performClick()
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
        composeRule.onNodeWithTag("dest_custom_food_new").assertIsDisplayed()

        // 4. Start Routine -> Routines + sets WorkoutsTabMode.ROUTINES
        sheetVisible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_start_routine").performClick()
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
        composeRule.onNodeWithTag("dest_routines").assertIsDisplayed()
        assertEquals(WorkoutsTabMode.ROUTINES, updatedTabMode)

        // 5. Scan barcode -> BarcodeScanner in FIND_AND_LOG mode with LUNCH + diaryDay
        sheetVisible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_scan_barcode").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
        composeRule.onNodeWithTag("dest_barcode_scanner")
            .assertIsDisplayed()
            .assertTextEquals("Scanner:FIND_AND_LOG:LUNCH:$diaryDay")
    }

    @Test
    fun `bottom bar Foods tab pops back from Foods subscreens and restores state across tabs`() {
        lateinit var navController: NavHostController
        var setSearchFromUi: ((String) -> Unit)? = null
        var openFoodsDetailFromUi: (() -> Unit)? = null
        var openMyFoodsFromUi: (() -> Unit)? = null
        var openCustomFoodFromUi: (() -> Unit)? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                Scaffold(
                    bottomBar = {
                        MainBottomBar(
                            navController = navController,
                            currentDestination = backStackEntry?.destination,
                            navBackStackEntry = backStackEntry,
                            workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                            onQuickAddClick = {}
                        )
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Screen.Diary.route,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(Screen.Diary.route) {
                            Text("Diary", modifier = Modifier.testTag("screen_diary"))
                        }
                        composable(
                            route = Screen.Foods.route,
                            arguments = listOf(
                                navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                    type = NavType.LongType
                                    defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                                }
                            )
                        ) { entry ->
                            val (meal, day) = FoodDiaryNavArgs.readFromBackStackEntry(entry)
                            var savedSearch by rememberSaveable { mutableStateOf("") }
                            setSearchFromUi = { savedSearch = it }
                            openFoodsDetailFromUi = { navController.navigate(Screen.FoodDetail.createRoute("F1", meal, day)) }
                            openMyFoodsFromUi = { navController.navigate(Screen.MyFoods.route) }
                            openCustomFoodFromUi = { navController.navigate(Screen.CustomFoodNew.createRoute()) }
                            Text(
                                text = "search=$savedSearch|meal=${meal?.name}|day=$day",
                                modifier = Modifier.testTag("screen_foods_state")
                            )
                        }
                        composable(
                            route = Screen.FoodDetail.route,
                            arguments = listOf(
                                navArgument("foodId") { type = NavType.StringType },
                                navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                    type = NavType.LongType
                                    defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                                }
                            )
                        ) {
                            Text("FoodDetail", modifier = Modifier.testTag("screen_food_detail"))
                        }
                        composable(Screen.MyFoods.route) {
                            Text("MyFoods", modifier = Modifier.testTag("screen_my_foods"))
                        }
                        composable(
                            route = Screen.CustomFoodNew.route,
                            arguments = listOf(
                                navArgument("sourceFoodId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) {
                            Text("CustomFood", modifier = Modifier.testTag("screen_custom_food"))
                        }
                        composable(Screen.Workouts.route) {
                            Text("Workouts", modifier = Modifier.testTag("screen_workouts"))
                        }
                        composable(Screen.Progress.route) {
                            Text("Progress", modifier = Modifier.testTag("screen_progress"))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Switch to Foods tab and enter search query
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { setSearchFromUi?.invoke("apple") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("search=apple|meal=null|day=null")

        // From food_detail -> tap Foods tab -> popBackStack(Screen.Foods.route, false) keeps search
        composeRule.runOnIdle { openFoodsDetailFromUi?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_food_detail").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("search=apple|meal=null|day=null")

        // From my_foods -> tap Foods tab -> popBackStack(Screen.Foods.route, false) keeps search
        composeRule.runOnIdle { openMyFoodsFromUi?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_my_foods").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("search=apple|meal=null|day=null")

        // From custom_food/new -> tap Foods tab -> popBackStack(Screen.Foods.route, false) keeps search
        composeRule.runOnIdle { openCustomFoodFromUi?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_custom_food").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("search=apple|meal=null|day=null")

        // Switch to Diary tab then back to Foods tab -> restoreState = true preserves "apple"
        composeRule.onNodeWithTag("tab_diary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_diary").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("search=apple|meal=null|day=null")
    }

    @Test
    fun `bottom bar Foods tab clears add mode on tap and never restores stale add mode args after leaving`() {
        val addDay = LocalDate.of(2026, 11, 14).toEpochDay()
        lateinit var navController: NavHostController
        var openDiaryAddModeFromUi: (() -> Unit)? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                Scaffold(
                    bottomBar = {
                        MainBottomBar(
                            navController = navController,
                            currentDestination = backStackEntry?.destination,
                            navBackStackEntry = backStackEntry,
                            workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                            onQuickAddClick = {}
                        )
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Screen.Diary.route,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(Screen.Diary.route) {
                            openDiaryAddModeFromUi = {
                                navController.navigate(Screen.Foods.createRoute(MealType.DINNER, addDay))
                            }
                            Text("Diary", modifier = Modifier.testTag("screen_diary"))
                        }
                        composable(
                            route = Screen.Foods.route,
                            arguments = listOf(
                                navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                    type = NavType.LongType
                                    defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                                }
                            )
                        ) { entry ->
                            val (meal, day) = FoodDiaryNavArgs.readFromBackStackEntry(entry)
                            Text(
                                text = "meal=${meal?.name}|day=$day",
                                modifier = Modifier.testTag("screen_foods_state")
                            )
                        }
                        composable(Screen.Workouts.route) {
                            Text("Workouts", modifier = Modifier.testTag("screen_workouts"))
                        }
                        composable(Screen.Progress.route) {
                            Text("Progress", modifier = Modifier.testTag("screen_progress"))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Case 1: Open Foods in add mode -> tap Foods tab -> opens plain Foods
        composeRule.runOnIdle { openDiaryAddModeFromUi?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("meal=DINNER|day=$addDay")

        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("meal=null|day=null")

        // Case 2: Open Foods in add mode -> switch to Workouts tab (saveState = false) -> tap Foods tab -> no stale args!
        composeRule.onNodeWithTag("tab_diary").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { openDiaryAddModeFromUi?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("meal=DINNER|day=$addDay")

        composeRule.onNodeWithTag("tab_workouts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_workouts").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_foods_state").assertTextEquals("meal=null|day=null")
    }

    @Test
    fun `bottomBar measured height includes 16dp raised crown so innerPadding clears Add button`() {
        var crownPx = 0f
        var minTargetPx = 0f
        composeRule.setContent {
            crownPx = with(LocalDensity.current) { 16.dp.toPx() }
            minTargetPx = with(LocalDensity.current) { 48.dp.toPx() }
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                val navController = rememberNavController()
                Box(modifier = Modifier.width(360.dp)) {
                    Scaffold(
                        bottomBar = {
                            MainBottomBar(
                                navController = navController,
                                currentDestination = null,
                                navBackStackEntry = null,
                                workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                                onQuickAddClick = {}
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .testTag("scaffold_content_box")
                        ) {
                            Text(
                                text = "BottomContent",
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .testTag("bottom_content_text")
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val containerBounds = composeRule.onNodeWithTag("bottom_navigation_container").fetchSemanticsNode().boundsInRoot
        val barBounds = composeRule.onNodeWithTag("bottom_navigation_bar").fetchSemanticsNode().boundsInRoot
        val addButtonBounds = composeRule.onNodeWithTag("bottom_bar_add_button").fetchSemanticsNode().boundsInRoot
        val contentBoxBounds = composeRule.onNodeWithTag("scaffold_content_box").fetchSemanticsNode().boundsInRoot
        val bottomTextBounds = composeRule.onNodeWithTag("bottom_content_text").fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithTag("bottom_bar_add_button").assertIsDisplayed()
        assertTrue(
            "Expected container height (${containerBounds.height}) to exceed bar height (${barBounds.height}) by ~16dp ($crownPx px)",
            containerBounds.height >= barBounds.height + crownPx - 1f
        )
        assertTrue(
            "Expected Add button width (${addButtonBounds.width}) and height (${addButtonBounds.height}) >= 48dp ($minTargetPx px)",
            addButtonBounds.width >= minTargetPx - 0.5f && addButtonBounds.height >= minTargetPx - 0.5f
        )
        assertTrue(
            "Expected Add button top (${addButtonBounds.top}) to sit at container top (${containerBounds.top}) above bar top (${barBounds.top})",
            addButtonBounds.top >= containerBounds.top - 1f && addButtonBounds.top < barBounds.top
        )
        assertTrue(
            "Expected Scaffold innerPadding content bottom (${contentBoxBounds.bottom}) and bottom text (${bottomTextBounds.bottom}) to clear Add button top (${addButtonBounds.top})",
            contentBoxBounds.bottom <= addButtonBounds.top + 0.5f && bottomTextBounds.bottom <= addButtonBounds.top + 0.5f
        )
    }

    @Test
    fun `QuickAddContext uses Diary selected date only when Diary is on screen and today otherwise`() {
        val today = LocalDate.now().toEpochDay()
        val selectedDiaryDay = LocalDate.now().minusDays(4).toEpochDay()
        val selectedWorkoutDay = LocalDate.now().minusDays(2).toEpochDay()
        val fixedTime = LocalTime.of(9, 30)

        // On Diary -> uses activeDiaryEpochDay; workoutEpochDay is today
        val onDiary = QuickAddNavigator.resolveContext(
            currentRoute = Screen.Diary.route,
            activeDiaryEpochDay = selectedDiaryDay,
            activeWorkoutEpochDay = selectedWorkoutDay,
            todayEpochDay = today,
            currentTime = fixedTime
        )
        assertEquals(selectedDiaryDay, onDiary.diaryEpochDay)
        assertEquals(today, onDiary.workoutEpochDay)

        // On Workout -> diaryEpochDay is today; workoutEpochDay uses activeWorkoutEpochDay
        val onWorkout = QuickAddNavigator.resolveContext(
            currentRoute = Screen.Workout.route,
            activeDiaryEpochDay = selectedDiaryDay,
            activeWorkoutEpochDay = selectedWorkoutDay,
            todayEpochDay = today,
            currentTime = fixedTime
        )
        assertEquals(today, onWorkout.diaryEpochDay)
        assertEquals(selectedWorkoutDay, onWorkout.workoutEpochDay)

        // On any other screen -> both diaryEpochDay and workoutEpochDay are today
        listOf(
            Screen.Foods.route,
            Screen.Workouts.route,
            Screen.Routines.route,
            Screen.Progress.route,
            Screen.DayReport.route,
            Screen.Settings.route,
            null
        ).forEach { route ->
            val ctx = QuickAddNavigator.resolveContext(
                currentRoute = route,
                activeDiaryEpochDay = selectedDiaryDay,
                activeWorkoutEpochDay = selectedWorkoutDay,
                todayEpochDay = today,
                currentTime = fixedTime
            )
            assertEquals("Expected today for diaryEpochDay on route=$route", today, ctx.diaryEpochDay)
            assertEquals("Expected today for workoutEpochDay on route=$route", today, ctx.workoutEpochDay)
        }

        // Compose NavHost verification: Diary -> LOG_FOOD uses selectedDiaryDay; Workouts/Progress -> LOG_FOOD uses today
        lateinit var navController: NavHostController
        var sheetVisible by mutableStateOf(false)
        var capturedFoodsDay: Long? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                Scaffold(
                    bottomBar = {
                        MainBottomBar(
                            navController = navController,
                            currentDestination = backStackEntry?.destination,
                            navBackStackEntry = backStackEntry,
                            workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                            onQuickAddClick = { sheetVisible = true }
                        )
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Screen.Diary.route,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(Screen.Diary.route) {
                            Text("Diary", modifier = Modifier.testTag("screen_diary"))
                        }
                        composable(
                            route = Screen.Foods.route,
                            arguments = listOf(
                                navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                    type = NavType.LongType
                                    defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                                }
                            )
                        ) { entry ->
                            capturedFoodsDay = FoodDiaryNavArgs.readFromBackStackEntry(entry).second
                            Text("Foods:$capturedFoodsDay", modifier = Modifier.testTag("screen_foods"))
                        }
                        composable(Screen.Workouts.route) {
                            Text("Workouts", modifier = Modifier.testTag("screen_workouts"))
                        }
                        composable(Screen.Progress.route) {
                            Text("Progress", modifier = Modifier.testTag("screen_progress"))
                        }
                    }
                    if (sheetVisible) {
                        val quickAddContext = QuickAddNavigator.resolveContext(
                            currentRoute = backStackEntry?.destination?.route,
                            activeDiaryEpochDay = selectedDiaryDay,
                            activeWorkoutEpochDay = selectedWorkoutDay,
                            todayEpochDay = today,
                            currentTime = fixedTime
                        )
                        QuickAddSheetContent(
                            context = quickAddContext,
                            onActionSelected = { action ->
                                sheetVisible = false
                                QuickAddNavigator.navigate(
                                    navController = navController,
                                    action = action,
                                    context = quickAddContext,
                                    onUpdateWorkoutsTabMode = {}
                                )
                            }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Open sheet on Diary -> Log food uses selectedDiaryDay
        composeRule.onNodeWithTag("bottom_bar_add_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_log_food").performClick()
        composeRule.waitForIdle()
        assertEquals(selectedDiaryDay, capturedFoodsDay)

        // Switch to Workouts -> open sheet -> Log food uses today
        composeRule.onNodeWithTag("tab_workouts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_workouts").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_bar_add_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_log_food").performClick()
        composeRule.waitForIdle()
        assertEquals(today, capturedFoodsDay)

        // Switch to Progress -> open sheet -> Log food uses today
        composeRule.onNodeWithTag("tab_progress").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_bar_add_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_add_action_log_food").performClick()
        composeRule.waitForIdle()
        assertEquals(today, capturedFoodsDay)
    }

    @Test
    fun `QuickAddSheet fifth row Scan barcode is reachable by scrolling at 320dp width and fontScale 2_0`() {
        val context = QuickAddContext(
            currentTime = LocalTime.of(13, 0),
            diaryEpochDay = LocalDate.now().toEpochDay(),
            workoutEpochDay = LocalDate.now().toEpochDay()
        )
        var selectedAction: QuickAddAction? = null

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(baseDensity.density, 2.0f)
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(320.dp).height(420.dp)) {
                        QuickAddSheetContent(
                            context = context,
                            onActionSelected = { selectedAction = it }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_add_action_scan_barcode")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(QuickAddAction.SCAN_BARCODE, selectedAction)
    }

    @Test
    fun `scanner route hides bottom bar and PICK_FOR_CUSTOM_FOOD returns barcode without losing form state`() {
        lateinit var navController: NavHostController

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val isScannerRoute = backStackEntry?.destination?.route == Screen.BarcodeScanner.route
                Scaffold(
                    bottomBar = {
                        if (!isScannerRoute) {
                            MainBottomBar(
                                navController = navController,
                                currentDestination = backStackEntry?.destination,
                                navBackStackEntry = backStackEntry,
                                workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                                onQuickAddClick = {}
                            )
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Screen.CustomFoodNew.createRoute(),
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(
                            route = Screen.CustomFoodNew.route,
                            arguments = listOf(
                                navArgument("sourceFoodId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument("barcode") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            var typedName by rememberSaveable { mutableStateOf("Greek Yogurt") }
                            var barcode by rememberSaveable { mutableStateOf("") }
                            val scannedBarcode by entry.savedStateHandle
                                .getStateFlow<String?>(
                                    com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE,
                                    null
                                )
                                .collectAsStateWithLifecycle()
                            LaunchedEffect(scannedBarcode) {
                                val code = scannedBarcode
                                if (code != null) {
                                    barcode = code
                                    entry.savedStateHandle.remove<String>(
                                        com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE
                                    )
                                }
                            }
                            Box(modifier = Modifier.fillMaxSize()) {
                                Text(
                                    text = "name=$typedName|barcode=$barcode",
                                    modifier = Modifier.testTag("custom_food_roundtrip_state")
                                )
                                Button(
                                    onClick = {
                                        navController.navigate(
                                            Screen.BarcodeScanner.createRoute(
                                                mode = com.example.scanner.ui.BarcodeScanMode.PICK_FOR_CUSTOM_FOOD
                                            )
                                        )
                                    },
                                    modifier = Modifier.testTag("open_scanner_for_form")
                                ) {
                                    Text("Scan")
                                }
                            }
                        }
                        composable(
                            route = Screen.BarcodeScanner.route,
                            arguments = listOf(
                                navArgument(com.example.scanner.ui.BarcodeScannerViewModel.ARG_MODE) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                                    type = NavType.LongType
                                    defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                                }
                            )
                        ) {
                            Button(
                                onClick = {
                                    navController.previousBackStackEntry?.savedStateHandle?.set(
                                        com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE,
                                        "0036000291452"
                                    )
                                    navController.popBackStack()
                                },
                                modifier = Modifier.testTag("pick_barcode_result")
                            ) {
                                Text("Pick")
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Bottom bar visible on CustomFoodNew
        assertEquals(1, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("open_scanner_for_form").performClick()
        composeRule.waitForIdle()

        // Bottom bar hidden on BarcodeScanner
        assertEquals(0, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)

        // Return barcode from scanner -> pops back, keeps typedName unchanged, restores bottom bar
        composeRule.onNodeWithTag("pick_barcode_result").performClick()
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("custom_food_roundtrip_state")
            .assertTextEquals("name=Greek Yogurt|barcode=0036000291452")
    }
}
