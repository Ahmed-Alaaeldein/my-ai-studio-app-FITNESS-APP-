package com.example.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.WorkoutFitnessApplication
import com.example.di.AppViewModelProvider
import com.example.diary.ui.DayReportScreen
import com.example.diary.ui.DayReportViewModel
import com.example.diary.ui.DiaryScreen
import com.example.diary.ui.DiaryViewModel
import com.example.foods.ui.FoodDetailScreen
import com.example.foods.ui.FoodDetailViewModel
import com.example.foods.ui.FoodsScreen
import com.example.foods.ui.FoodsViewModel
import com.example.progress.ui.ProgressScreen
import com.example.progress.ui.ProgressViewModel
import com.example.settings.ui.InitialProfileSetupScreen
import com.example.settings.ui.ProfileEnergyScreen
import com.example.settings.ui.ProfileEnergyViewModel
import com.example.settings.ui.SettingsScreen
import com.example.settings.ui.SettingsViewModel
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.navigation.Screen
import com.example.workouts.ui.ExerciseDetailScreen
import com.example.workouts.ui.ExerciseDetailViewModel
import com.example.workouts.ui.WorkoutsScreen
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Wraps each main-tab destination with an opaque background container (a probable cause fix for
 * visual overlap while incoming and outgoing destinations coexist briefly during swaps) and
 * hooks first-frame / first-composition timing when diagnostics recording is enabled.
 *
 * The Box structure is identical whether recording is ON or OFF so toggling diagnostics never
 * alters composition structure or destination sizing.
 */
@Composable
fun TabSwitchWrapper(
    tabName: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("tab_destination_container_${tabName.lowercase(Locale.ROOT)}")
    ) {
        if (!com.example.settings.ui.TabSwitchDiagnosticsTracker.isEnabled) {
            content()
            return@Box
        }

        DisposableEffect(tabName) {
            onDispose {
                com.example.settings.ui.TabSwitchDiagnosticsTracker.onScreenDisposed(tabName)
            }
        }

        val isFirst = remember { BooleanArray(1) }
        val isPending = com.example.settings.ui.TabSwitchDiagnosticsTracker.isPendingSwitchTo(tabName)
        val startNano = if (!isFirst[0] && isPending) {
            com.example.settings.ui.TabSwitchDiagnosticsTracker.onScreenCompositionStart(tabName)
        } else null

        if (isPending && !isFirst[0]) {
            android.view.Choreographer.getInstance().postFrameCallback {
                com.example.settings.ui.TabSwitchDiagnosticsTracker.onFirstFrame(
                    tabName,
                    android.os.SystemClock.uptimeMillis()
                )
            }
        }

        SideEffect {
            if (!isFirst[0]) {
                isFirst[0] = true
                if (startNano != null) {
                    android.os.Trace.beginSection("ComposeFirst:$tabName")
                    try {
                        com.example.settings.ui.TabSwitchDiagnosticsTracker.onScreenCompositionEnd(tabName, startNano)
                    } finally {
                        android.os.Trace.endSection()
                    }
                }
            }
        }

        content()
    }
}

@Composable
fun MainScreen(
    isFirstRunDone: Boolean = true,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val app = context.applicationContext as WorkoutFitnessApplication
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val startupResult = app.container.backupRestoreRepository.consumeStartupRestoreResult()
        if (startupResult != null) {
            val messageRes = when (startupResult) {
                com.example.backup.domain.StartupRestoreResult.RESTORED ->
                    R.string.backup_restore_result_restored
                com.example.backup.domain.StartupRestoreResult.UNDONE ->
                    R.string.backup_restore_result_undone
                com.example.backup.domain.StartupRestoreResult.RESTORED_AFTER_INTERRUPTION ->
                    R.string.backup_restore_result_interrupted_recovered
                com.example.backup.domain.StartupRestoreResult.ROLLED_BACK_ERROR ->
                    R.string.backup_restore_result_rolled_back
                com.example.backup.domain.StartupRestoreResult.ROLLBACK_FAILED ->
                    R.string.backup_restore_result_rollback_failed
            }
            snackbarHostState.showSnackbar(context.getString(messageRes))
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner) {
        val window = (context as? Activity)?.window
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    com.example.settings.ui.TabSwitchDiagnosticsTracker.setWindow(window)
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    com.example.settings.ui.TabSwitchDiagnosticsTracker.setWindow(null)
                }
                else -> Unit
            }
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            com.example.settings.ui.TabSwitchDiagnosticsTracker.setWindow(window)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.example.settings.ui.TabSwitchDiagnosticsTracker.setWindow(null)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    var showQuickAddSheet by rememberSaveable { mutableStateOf(false) }
    var activeDiaryEpochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var activeWorkoutEpochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }

    if (showQuickAddSheet) {
        val quickAddContext = QuickAddNavigator.resolveContext(
            currentRoute = navBackStackEntry?.destination?.route,
            activeDiaryEpochDay = activeDiaryEpochDay,
            activeWorkoutEpochDay = activeWorkoutEpochDay
        )
        QuickAddSheet(
            context = quickAddContext,
            onDismiss = { showQuickAddSheet = false },
            onActionSelected = { action ->
                showQuickAddSheet = false
                QuickAddNavigator.navigate(
                    navController = navController,
                    action = action,
                    context = quickAddContext,
                    onUpdateWorkoutsTabMode = { mode ->
                        app.container.appSettings.setWorkoutsTabMode(mode)
                    }
                )
            }
        )
    }

    val hideBottomBar = navBackStackEntry?.destination?.route == Screen.BarcodeScanner.route ||
        navBackStackEntry?.destination?.route == Screen.Muscle3dLab.route ||
        navBackStackEntry?.destination?.route == Screen.ExportData.route ||
        navBackStackEntry?.destination?.route == Screen.BackupRestore.route ||
        navBackStackEntry?.destination?.route == Screen.WeightLog.route ||
        navBackStackEntry?.destination?.route == Screen.NutritionTrends.route ||
        navBackStackEntry?.destination?.route == Screen.RecipeEditor.route

    com.example.workoutlog.timer.RestTimerAlertHost(
        restTimer = app.container.restTimerController,
        lifecycleOwner = lifecycleOwner
    )

    MainShell(
        navController = navController,
        currentDestination = navBackStackEntry?.destination,
        navBackStackEntry = navBackStackEntry,
        workoutsTabModeProvider = { app.container.appSettings.workoutsTabMode.value },
        hideNavChrome = hideBottomBar,
        snackbarHostState = snackbarHostState,
        onQuickAddClick = { showQuickAddSheet = true },
        modifier = modifier
    ) { navModifier ->
        NavHost(
            navController = navController,
            startDestination = if (!isFirstRunDone) Screen.InitialSetup.route else Screen.Diary.route,
            modifier = navModifier
        ) {
            composable(Screen.InitialSetup.route) {
                InitialProfileSetupScreen(
                    onCalculateTarget = {
                        app.container.appSettings.setFirstRunDone(true)
                        navController.navigate(Screen.Profile.route) {
                            popUpTo(Screen.InitialSetup.route) { inclusive = true }
                        }
                    },
                    onSkip = {
                        app.container.appSettings.setFirstRunDone(true)
                        navController.navigate(Screen.Diary.route) {
                            popUpTo(Screen.InitialSetup.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(
                route = Screen.Diary.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                TabSwitchWrapper(tabName = "Diary") {
                    val viewModel: DiaryViewModel = viewModel(factory = AppViewModelProvider.Factory)
                    val diaryEpochDay by viewModel.selectedEpochDay.collectAsStateWithLifecycle()
                    LaunchedEffect(diaryEpochDay) {
                        activeDiaryEpochDay = diaryEpochDay
                    }
                    DiaryScreen(
                        viewModel = viewModel,
                        onNavigateToSettings = {
                            navController.navigate(Screen.Settings.route)
                        },
                        onNavigateToProfile = {
                            navController.navigate(Screen.Profile.route)
                        },
                        onNavigateToWeightLog = {
                            navController.navigate(Screen.WeightLog.route)
                        },
                        onNavigateToDayReport = { epochDay ->
                            navController.navigate(Screen.DayReport.createRoute(epochDay))
                        },
                        onNavigateToFoodDetail = { foodId ->
                            navController.navigate(Screen.FoodDetail.createRoute(foodId))
                        },
                        onAddFoodToMeal = { meal, epochDay ->
                            navController.navigate(Screen.Foods.createRoute(meal = meal, epochDay = epochDay))
                        },
                        snackbarHostState = snackbarHostState
                    )
                }
            }
            composable(Screen.Settings.route) {
                val viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigateToProfile = {
                        navController.navigate(Screen.Profile.route)
                    },
                    onNavigateToTargets = {
                        navController.navigate(Screen.Targets.route)
                    },
                    onNavigateToLicenses = {
                        navController.navigate(Screen.Licenses.route)
                    },
                    onNavigateToMuscle3dLab = {
                        navController.navigate(Screen.Muscle3dLab.route)
                    },
                    onNavigateToExportData = {
                        navController.navigate(Screen.ExportData.route)
                    },
                    onNavigateToBackupRestore = {
                        navController.navigate(Screen.BackupRestore.route)
                    },
                    onNavigateToHealthConnect = {
                        navController.navigate(Screen.HealthConnect.route)
                    },
                    onNavigateToDiagnostics = {
                        navController.navigate(Screen.Diagnostics.route)
                    }
                )
            }
            composable(Screen.Diagnostics.route) {
                com.example.settings.ui.DiagnosticsScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Screen.Licenses.route) {
                com.example.settings.ui.LicensesScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Screen.ExportData.route) {
                val viewModel: com.example.export.ui.ExportViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.export.ui.ExportScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onShowMessage = { message ->
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message)
                    }
                )
            }
            composable(Screen.BackupRestore.route) {
                val viewModel: com.example.backup.ui.BackupRestoreViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.backup.ui.BackupRestoreScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onShowMessage = { message ->
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message)
                    }
                )
            }
            composable(Screen.HealthConnect.route) {
                val viewModel: com.example.healthconnect.ui.HealthConnectViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.healthconnect.ui.HealthConnectScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onShowMessage = { message ->
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message)
                    }
                )
            }
            composable(Screen.Muscle3dLab.route) {
                val viewModel: com.example.muscle3d.ui.Muscle3dLabViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.muscle3d.ui.Muscle3dLabScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Screen.Targets.route) {
                val viewModel: com.example.targets.ui.TargetsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.targets.ui.TargetsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigateToProfile = {
                        navController.navigate(Screen.Profile.route)
                    }
                )
            }
            composable(Screen.Profile.route) {
                val viewModel: ProfileEnergyViewModel = viewModel(factory = AppViewModelProvider.Factory)
                ProfileEnergyScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        if (navController.previousBackStackEntry == null) {
                            navController.navigate(Screen.Diary.route) {
                                popUpTo(Screen.Profile.route) { inclusive = true }
                            }
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onTargetSaved = { message ->
                        if (navController.previousBackStackEntry == null) {
                            navController.navigate(Screen.Diary.route) {
                                popUpTo(Screen.Profile.route) { inclusive = true }
                            }
                        } else {
                            navController.popBackStack()
                        }
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(message)
                        }
                    }
                )
            }
            composable(Screen.DayReport.route) {
                val viewModel: DayReportViewModel = viewModel(factory = AppViewModelProvider.Factory)
                DayReportScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigateToTargets = {
                        navController.navigate(Screen.Targets.route)
                    }
                )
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
                ),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) { backStackEntry ->
                TabSwitchWrapper(tabName = "Foods") {
                    val (addMeal, addEpochDay) = FoodDiaryNavArgs.readFromBackStackEntry(backStackEntry)
                    val viewModel: FoodsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                    FoodsScreen(
                        viewModel = viewModel,
                        addToMeal = addMeal,
                        addToEpochDay = addEpochDay,
                        onFoodSelected = { foodId ->
                            navController.navigate(
                                Screen.FoodDetail.createRoute(
                                    foodId = foodId,
                                    meal = addMeal,
                                    epochDay = addEpochDay
                                )
                            )
                        },
                        onFoodSelectedWithPrefill = { foodId, amount, unit ->
                            navController.navigate(
                                Screen.FoodDetail.createRoute(
                                    foodId = foodId,
                                    meal = addMeal,
                                    epochDay = addEpochDay,
                                    amount = amount,
                                    unit = unit
                                )
                            )
                        },
                        onCreateFood = {
                            navController.navigate(Screen.CustomFoodNew.createRoute())
                        },
                        onMyFoodsClick = {
                            navController.navigate(Screen.MyFoods.route)
                        }
                    )
                }
            }
            composable(
                route = Screen.FoodDetail.route,
                arguments = listOf(
                    navArgument("foodId") {
                        type = NavType.StringType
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
                val viewModel: FoodDetailViewModel = viewModel(factory = AppViewModelProvider.Factory)
                FoodDetailScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onCreateCustomFood = { sourceFoodId ->
                        navController.navigate(Screen.CustomFoodNew.createRoute(sourceFoodId))
                    },
                    onEditCustomFood = { customFoodId ->
                        val targetRoute = if (viewModel.uiState.value.isRecipe) {
                            Screen.RecipeEditor.createRoute(customFoodId)
                        } else {
                            Screen.CustomFoodEdit.createRoute(customFoodId)
                        }
                        navController.navigate(targetRoute)
                    }
                )
            }
            composable(
                route = Screen.FoodDetail.routeWithPrefill,
                arguments = listOf(
                    navArgument("foodId") {
                        type = NavType.StringType
                    },
                    navArgument(FoodDiaryNavArgs.ARG_MEAL) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument(FoodDiaryNavArgs.ARG_EPOCH_DAY) {
                        type = NavType.LongType
                        defaultValue = FoodDiaryNavArgs.NO_EPOCH_DAY
                    },
                    navArgument(FoodDiaryNavArgs.ARG_AMOUNT) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument(FoodDiaryNavArgs.ARG_UNIT) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                val viewModel: FoodDetailViewModel = viewModel(factory = AppViewModelProvider.Factory)
                FoodDetailScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onCreateCustomFood = { sourceFoodId ->
                        navController.navigate(Screen.CustomFoodNew.createRoute(sourceFoodId))
                    },
                    onEditCustomFood = { customFoodId ->
                        val targetRoute = if (viewModel.uiState.value.isRecipe) {
                            Screen.RecipeEditor.createRoute(customFoodId)
                        } else {
                            Screen.CustomFoodEdit.createRoute(customFoodId)
                        }
                        navController.navigate(targetRoute)
                    }
                )
            }
            composable(Screen.MyFoods.route) {
                val viewModel: com.example.customfoods.ui.MyFoodsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.customfoods.ui.MyFoodsScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onCreateFood = { navController.navigate(Screen.CustomFoodNew.createRoute()) },
                    onEditFood = { foodId -> navController.navigate(Screen.CustomFoodEdit.createRoute(foodId)) },
                    onFoodClick = { foodId -> navController.navigate(Screen.FoodDetail.createRoute(foodId)) },
                    onCreateRecipe = { navController.navigate(Screen.RecipeEditor.createRoute()) },
                    onEditRecipe = { foodId -> navController.navigate(Screen.RecipeEditor.createRoute(foodId)) }
                )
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
            ) { backStackEntry ->
                val viewModel: com.example.customfoods.ui.CustomFoodFormViewModel = viewModel(factory = AppViewModelProvider.Factory)
                val scannedBarcode by backStackEntry.savedStateHandle
                    .getStateFlow<String?>(com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE, null)
                    .collectAsStateWithLifecycle()
                LaunchedEffect(scannedBarcode) {
                    val barcode = scannedBarcode
                    if (barcode != null) {
                        viewModel.onBarcodeScanned(barcode)
                        backStackEntry.savedStateHandle.remove<String>(
                            com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE
                        )
                    }
                }
                com.example.customfoods.ui.CustomFoodScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onFoodSaved = { savedId ->
                        navController.popBackStack()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.msg_food_saved))
                        }
                    },
                    onScanBarcodeClick = {
                        navController.navigate(
                            Screen.BarcodeScanner.createRoute(
                                mode = com.example.scanner.ui.BarcodeScanMode.PICK_FOR_CUSTOM_FOOD
                            )
                        )
                    }
                )
            }
            composable(
                route = Screen.CustomFoodEdit.route,
                arguments = listOf(
                    navArgument("foodId") {
                        type = NavType.StringType
                    }
                )
            ) { backStackEntry ->
                val viewModel: com.example.customfoods.ui.CustomFoodFormViewModel = viewModel(factory = AppViewModelProvider.Factory)
                val scannedBarcode by backStackEntry.savedStateHandle
                    .getStateFlow<String?>(com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE, null)
                    .collectAsStateWithLifecycle()
                LaunchedEffect(scannedBarcode) {
                    val barcode = scannedBarcode
                    if (barcode != null) {
                        viewModel.onBarcodeScanned(barcode)
                        backStackEntry.savedStateHandle.remove<String>(
                            com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE
                        )
                    }
                }
                com.example.customfoods.ui.CustomFoodScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onFoodSaved = { savedId ->
                        navController.popBackStack()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.msg_food_updated))
                        }
                    },
                    onScanBarcodeClick = {
                        navController.navigate(
                            Screen.BarcodeScanner.createRoute(
                                mode = com.example.scanner.ui.BarcodeScanMode.PICK_FOR_CUSTOM_FOOD
                            )
                        )
                    }
                )
            }
            composable(
                route = Screen.RecipeEditor.route,
                arguments = listOf(
                    navArgument("foodId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                val viewModel: com.example.recipes.ui.RecipeEditorViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.recipes.ui.RecipeEditorScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { _, isEditMode ->
                        navController.popBackStack()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(
                                    if (isEditMode) R.string.recipe_msg_updated else R.string.recipe_msg_saved
                                )
                            )
                        }
                    }
                )
            }
            composable(
                route = Screen.BarcodeScanner.route,
                arguments = listOf(
                    navArgument(com.example.scanner.ui.BarcodeScannerViewModel.ARG_MODE) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = com.example.scanner.ui.BarcodeScanMode.FIND_AND_LOG.name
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
                val viewModel: com.example.scanner.ui.BarcodeScannerViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.scanner.ui.BarcodeScannerScreen(
                    viewModel = viewModel,
                    onClose = { navController.popBackStack() },
                    onFoodFound = { foodId, meal, epochDay ->
                        navController.navigate(
                            Screen.FoodDetail.createRoute(
                                foodId = foodId,
                                meal = meal,
                                epochDay = epochDay
                            )
                        ) {
                            popUpTo(Screen.BarcodeScanner.route) { inclusive = true }
                        }
                    },
                    onBarcodePicked = { barcode ->
                        navController.previousBackStackEntry?.savedStateHandle?.set(
                            com.example.scanner.ui.BarcodeScannerViewModel.KEY_SCANNED_BARCODE,
                            barcode
                        )
                        navController.popBackStack()
                    },
                    onCreateCustomFoodWithBarcode = { barcode ->
                        navController.navigate(
                            Screen.CustomFoodNew.createRoute(barcode = barcode)
                        ) {
                            popUpTo(Screen.BarcodeScanner.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(
                route = Screen.Workouts.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                TabSwitchWrapper(tabName = "Workouts") {
                    val viewModel: WorkoutsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                    WorkoutsScreen(
                        viewModel = viewModel,
                        onExerciseClick = { exerciseKey ->
                            navController.navigate(Screen.ExerciseDetail.createRoute(exerciseKey))
                        },
                        onNavigateToWorkout = {
                            app.container.appSettings.setWorkoutsTabMode(com.example.settings.data.WorkoutsTabMode.WORKOUT)
                            val today = java.time.LocalDate.now().toEpochDay()
                            navController.navigate(Screen.Workout.createRoute(today)) {
                                popUpTo(Screen.Workouts.route) { inclusive = true }
                            }
                        },
                        onTabSelected = { mode ->
                            app.container.appSettings.setWorkoutsTabMode(mode)
                            when (mode) {
                                com.example.settings.data.WorkoutsTabMode.WORKOUT -> {
                                    val today = java.time.LocalDate.now().toEpochDay()
                                    navController.navigate(Screen.Workout.createRoute(today)) {
                                        popUpTo(Screen.Workouts.route) { inclusive = true }
                                    }
                                }
                                com.example.settings.data.WorkoutsTabMode.ROUTINES -> {
                                    navController.navigate(Screen.Routines.route) {
                                        popUpTo(Screen.Workouts.route) { inclusive = true }
                                    }
                                }
                                com.example.settings.data.WorkoutsTabMode.LIBRARY -> { /* already here */ }
                            }
                        }
                    )
                }
            }
            composable(
                route = Screen.WorkoutsPick.route,
                arguments = listOf(
                    navArgument("epochDay") {
                        type = NavType.LongType
                    }
                )
            ) { backStackEntry ->
                val epochDay = backStackEntry.arguments?.getLong("epochDay") ?: java.time.LocalDate.now().toEpochDay()
                val viewModel: WorkoutsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                WorkoutsScreen(
                    viewModel = viewModel,
                    pickDate = epochDay,
                    onExerciseClick = { exerciseKey ->
                        navController.navigate(Screen.ExerciseDetail.createRoute(exerciseKey))
                    },
                    onExercisePicked = { key, name ->
                        coroutineScope.launch {
                            app.container.workoutLogRepository.addExerciseToDay(epochDay, key, name)
                            navController.popBackStack()
                        }
                    }
                )
            }
            composable(
                route = Screen.WorkoutsPickRoutine.route,
                arguments = listOf(
                    navArgument("routineId") {
                        type = NavType.LongType
                    }
                )
            ) { backStackEntry ->
                val routineId = backStackEntry.arguments?.getLong("routineId") ?: 0L
                val viewModel: WorkoutsViewModel = viewModel(factory = AppViewModelProvider.Factory)
                WorkoutsScreen(
                    viewModel = viewModel,
                    pickRoutineId = routineId,
                    onExerciseClick = { exerciseKey ->
                        navController.navigate(Screen.ExerciseDetail.createRoute(exerciseKey))
                    },
                    onExercisePicked = { key, name ->
                        coroutineScope.launch {
                            app.container.routineRepository.addExerciseToRoutine(routineId, key, name)
                            navController.popBackStack()
                        }
                    }
                )
            }
            composable(
                route = Screen.Workout.route,
                arguments = listOf(
                    navArgument("epochDay") {
                        type = NavType.LongType
                        defaultValue = java.time.LocalDate.now().toEpochDay()
                    }
                ),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) { backStackEntry ->
                val epochDay = backStackEntry.arguments?.getLong("epochDay") ?: java.time.LocalDate.now().toEpochDay()
                LaunchedEffect(epochDay) {
                    activeWorkoutEpochDay = epochDay
                }
                val viewModel: com.example.workoutlog.ui.WorkoutViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.workoutlog.ui.WorkoutScreen(
                    viewModel = viewModel,
                    onNavigateToLibrary = {
                        app.container.appSettings.setWorkoutsTabMode(com.example.settings.data.WorkoutsTabMode.LIBRARY)
                        navController.navigate(Screen.Workouts.route) {
                            popUpTo(Screen.Workout.route) { inclusive = true }
                        }
                    },
                    onTabSelected = { mode ->
                        app.container.appSettings.setWorkoutsTabMode(mode)
                        when (mode) {
                            com.example.settings.data.WorkoutsTabMode.LIBRARY -> {
                                navController.navigate(Screen.Workouts.route) {
                                    popUpTo(Screen.Workout.route) { inclusive = true }
                                }
                            }
                            com.example.settings.data.WorkoutsTabMode.ROUTINES -> {
                                navController.navigate(Screen.Routines.route) {
                                    popUpTo(Screen.Workout.route) { inclusive = true }
                                }
                            }
                            com.example.settings.data.WorkoutsTabMode.WORKOUT -> { /* already here */ }
                        }
                    },
                    onAddExercise = { day ->
                        navController.navigate(Screen.WorkoutsPick.createRoute(day))
                    },
                    onExerciseClick = { exerciseKey ->
                        navController.navigate(Screen.ExerciseDetail.createRoute(exerciseKey))
                    },
                    onRoutineStarted = { result ->
                        val res = context.resources
                        val addedStr = res.getQuantityString(R.plurals.start_routine_added, result.addedCount, result.addedCount)
                        val updatedStr = res.getQuantityString(R.plurals.start_routine_updated, result.updatedCount, result.updatedCount)
                        val unchangedStr = res.getQuantityString(R.plurals.start_routine_unchanged, result.unchangedCount, result.unchangedCount)
                        val msg = context.getString(
                            R.string.msg_routine_started_result,
                            result.routineName,
                            addedStr,
                            updatedStr,
                            unchangedStr
                        )
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(
                                message = msg,
                                duration = androidx.compose.material3.SnackbarDuration.Short
                            )
                        }
                    },
                    onRoutineCreated = { routineId ->
                        navController.navigate(Screen.RoutineEditor.createRoute(routineId))
                    }
                )
            }
            composable(
                route = Screen.Routines.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                val viewModel: com.example.routines.ui.RoutinesViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.routines.ui.RoutinesScreen(
                    viewModel = viewModel,
                    onTabSelected = { mode ->
                        app.container.appSettings.setWorkoutsTabMode(mode)
                        when (mode) {
                            com.example.settings.data.WorkoutsTabMode.LIBRARY -> {
                                navController.navigate(Screen.Workouts.route) {
                                    popUpTo(Screen.Routines.route) { inclusive = true }
                                }
                            }
                            com.example.settings.data.WorkoutsTabMode.WORKOUT -> {
                                val today = java.time.LocalDate.now().toEpochDay()
                                navController.navigate(Screen.Workout.createRoute(today)) {
                                    popUpTo(Screen.Routines.route) { inclusive = true }
                                }
                            }
                            com.example.settings.data.WorkoutsTabMode.ROUTINES -> { /* already here */ }
                        }
                    },
                    onOpenRoutine = { routineId ->
                        navController.navigate(Screen.RoutineEditor.createRoute(routineId))
                    },
                    onRoutineStarted = { result ->
                        val today = java.time.LocalDate.now().toEpochDay()
                        val res = context.resources
                        val addedStr = res.getQuantityString(R.plurals.start_routine_added, result.addedCount, result.addedCount)
                        val updatedStr = res.getQuantityString(R.plurals.start_routine_updated, result.updatedCount, result.updatedCount)
                        val unchangedStr = res.getQuantityString(R.plurals.start_routine_unchanged, result.unchangedCount, result.unchangedCount)
                        val msg = context.getString(
                            R.string.msg_routine_started_result,
                            result.routineName,
                            addedStr,
                            updatedStr,
                            unchangedStr
                        )
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val snackResult = snackbarHostState.showSnackbar(
                                message = msg,
                                actionLabel = context.getString(R.string.action_open),
                                withDismissAction = true,
                                duration = androidx.compose.material3.SnackbarDuration.Short
                            )
                            if (snackResult == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                app.container.appSettings.setWorkoutsTabMode(com.example.settings.data.WorkoutsTabMode.WORKOUT)
                                navController.navigate(Screen.Workout.createRoute(today))
                            }
                        }
                    }
                )
            }
            composable(
                route = Screen.RoutineEditor.route,
                arguments = listOf(
                    navArgument("routineId") {
                        type = NavType.LongType
                    }
                )
            ) {
                val viewModel: com.example.routines.ui.RoutineEditorViewModel = viewModel(factory = AppViewModelProvider.Factory)
                com.example.routines.ui.RoutineEditorScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onAddExercise = { routineId ->
                        navController.navigate(Screen.WorkoutsPickRoutine.createRoute(routineId))
                    }
                )
            }
            composable(
                route = Screen.ExerciseDetail.route,
                arguments = listOf(
                    navArgument("key") {
                        type = NavType.StringType
                    }
                )
            ) {
                val viewModel: ExerciseDetailViewModel = viewModel(factory = AppViewModelProvider.Factory)
                ExerciseDetailScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onAddToWorkout = { key, name ->
                        val today = java.time.LocalDate.now().toEpochDay()
                        coroutineScope.launch {
                            val added = app.container.workoutLogRepository.addExerciseToDay(today, key, name)
                            val msg = if (added != null) {
                                context.getString(R.string.msg_added_to_today_workout)
                            } else {
                                context.getString(R.string.msg_already_in_today_workout)
                            }
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = msg,
                                actionLabel = context.getString(R.string.action_open),
                                withDismissAction = true,
                                duration = androidx.compose.material3.SnackbarDuration.Short
                            )
                            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                app.container.appSettings.setWorkoutsTabMode(com.example.settings.data.WorkoutsTabMode.WORKOUT)
                                navController.navigate(Screen.Workout.createRoute(today))
                            }
                        }
                    }
                )
            }
            composable(
                route = Screen.Progress.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                TabSwitchWrapper(tabName = "Progress") {
                    val viewModel: ProgressViewModel = viewModel(factory = AppViewModelProvider.Factory)
                    ProgressScreen(
                        viewModel = viewModel,
                        onOpenWeightLog = {
                            navController.navigate(Screen.WeightLog.route)
                        },
                        onOpenNutritionTrends = {
                            navController.navigate(Screen.NutritionTrends.route)
                        }
                    )
                }
            }
            composable(Screen.WeightLog.route) {
                val viewModel: com.example.weight.ui.WeightLogViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.weight.ui.WeightLogScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(Screen.NutritionTrends.route) {
                val viewModel: com.example.nutritiontrend.ui.NutritionTrendViewModel =
                    viewModel(factory = AppViewModelProvider.Factory)
                com.example.nutritiontrend.ui.NutritionTrendScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
fun MainShell(
    navController: NavHostController,
    currentDestination: NavDestination?,
    navBackStackEntry: NavBackStackEntry?,
    workoutsTabModeProvider: () -> com.example.settings.data.WorkoutsTabMode,
    hideNavChrome: Boolean,
    snackbarHostState: SnackbarHostState,
    onQuickAddClick: () -> Unit,
    modifier: Modifier = Modifier,
    navHostContent: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscapeCompact = isLandscapeCompactWindow(maxWidth = maxWidth, maxHeight = maxHeight)
        Row(modifier = Modifier.fillMaxSize()) {
            if (isLandscapeCompact && !hideNavChrome) {
                MainNavigationRail(
                    navController = navController,
                    currentDestination = currentDestination,
                    navBackStackEntry = navBackStackEntry,
                    workoutsTabModeProvider = workoutsTabModeProvider,
                    onQuickAddClick = onQuickAddClick
                )
            }
            val contentWindowInsets = if (isLandscapeCompact && !hideNavChrome) {
                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
            } else {
                WindowInsets.safeDrawing
            }
            Scaffold(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentWindowInsets = contentWindowInsets,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!isLandscapeCompact && !hideNavChrome) {
                        MainBottomBar(
                            navController = navController,
                            currentDestination = currentDestination,
                            navBackStackEntry = navBackStackEntry,
                            workoutsTabModeProvider = workoutsTabModeProvider,
                            onQuickAddClick = onQuickAddClick
                        )
                    }
                }
            ) { innerPadding ->
                val navModifier = if (isLandscapeCompact) {
                    Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                } else {
                    Modifier.padding(innerPadding)
                }
                navHostContent(navModifier)
            }
        }
    }
}
