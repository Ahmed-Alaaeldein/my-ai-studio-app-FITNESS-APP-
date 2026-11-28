package com.example.workouts.ui.bodymap

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Managed3dSession
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.ui.Muscle3dLabScreen
import com.example.muscle3d.ui.Muscle3dLabViewModel
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.muscle3d.ui.ResumedOnly3dViewportHost
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigateOnBottomTabSelected
import com.example.ui.navigation.Screen
import com.example.ui.theme.LightMuscle3dBackground
import com.example.ui.theme.Muscle3dSelectedColor
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.WorkoutsScreen
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase9F1FixBatchUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private class ManualLifecycleOwner(initialState: Lifecycle.State) : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply {
            currentState = initialState
        }
        override val lifecycle: Lifecycle get() = registry

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }

    private class SessionCountingFakeViewport(
        private val coordinator: Muscle3dSessionCoordinator
    ) : Muscle3dViewportFactory {
        var createdCount = 0
        var destroyedCount = 0
        var currentActiveCount = 0
        var maxConcurrentActive = 0
        var maxCoordinatorHeld = 0
        private val nextId = AtomicInteger(1)

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            DisposableEffect(Unit) {
                nextId.getAndIncrement()
                createdCount++
                var destroyed = false
                val handle = Managed3dSession {
                    if (!destroyed) {
                        destroyed = true
                        destroyedCount++
                        currentActiveCount--
                    }
                }
                coordinator.activate(handle)
                currentActiveCount++
                maxConcurrentActive = max(maxConcurrentActive, currentActiveCount)
                val coordinatorHeld = if (coordinator.hasActiveSession()) 1 else 0
                maxCoordinatorHeld = max(maxCoordinatorHeld, coordinatorHeld)

                onDispose {
                    handle.destroy()
                    coordinator.deactivate(handle)
                }
            }
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("fake_3d_resumed_surface")
            )
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)

        exerciseDb = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val noopReader = object : AssetPackReader {
            override fun listPackFolders(): List<String> = emptyList()
            override fun readManifest(folder: String): String? = null
            override fun openExercisesStream(folder: String): java.io.InputStream? = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean = false
        }
        exerciseRepository = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        runBlocking { seedMinimalExercise() }
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        Muscle3dSessionCoordinator.shared.activeSessionOrNull()?.let {
            it.destroy()
            Muscle3dSessionCoordinator.shared.deactivate(it)
        }
        Dispatchers.resetMain()
    }

    private suspend fun seedMinimalExercise() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity(
                source = "pack_a",
                dataVersion = 1,
                displayName = "Pack A",
                mediaType = "NONE",
                mediaFolder = "media",
                packFolder = "pack_a"
            )
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "pack_a:squat",
                    source = "pack_a",
                    sourceId = "squat",
                    name = "Barbell Back Squat",
                    nameSearch = "barbell back squat",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = "legs",
                    force = "push",
                    mechanic = "compound",
                    instructions = """["Squat down with control."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("pack_a:squat", "quadriceps", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:squat", "hamstrings", "SECONDARY"),
                ExerciseMuscleEntity("pack_a:squat", "adductors", "SECONDARY"),
                ExerciseMuscleEntity("pack_a:squat", "lower back", "SECONDARY")
            )
        )
    }

    private fun dummyViewportState() = Muscle3dViewportState(
        glbPayload = null,
        meshes = emptyList(),
        selectedNodeIndex = null,
        visibleNodeIndices = emptySet(),
        backgroundColorArgb = LightMuscle3dBackground.toArgb(),
        highlightColorArgb = Muscle3dSelectedColor.toArgb(),
        resetCameraTrigger = 0
    )

    private fun noopCallbacks() = object : Muscle3dViewportCallbacks {
        override fun onMeshPicked(nodeIndex: Int) {}
        override fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double) {}
        override fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long) {}
        override fun onRendererError() {}
    }

    // -------------------------------------------------------------------------
    // CHECK B/C (Condition 3): Single session creation path on RESUMED only
    // -------------------------------------------------------------------------

    @Test
    fun `Check B C Condition 3 - RESUMED to STARTED to RESUMED creates 2 sessions, destroys 2, coordinator max 1`() {
        val coordinator = Muscle3dSessionCoordinator()
        val fakeViewport = SessionCountingFakeViewport(coordinator)
        val owner = ManualLifecycleOwner(Lifecycle.State.STARTED)
        val mounted = mutableStateOf(true)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                if (mounted.value) {
                    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                        ResumedOnly3dViewportHost(
                            viewportFactory = fakeViewport,
                            state = dummyViewportState(),
                            callbacks = noopCallbacks(),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // While STARTED (not RESUMED): placeholder shown, 0 sessions created
        composeRule.onNodeWithTag("muscle_3d_paused_placeholder").assertIsDisplayed()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertDoesNotExist()
        assertEquals(0, fakeViewport.createdCount)
        assertFalse(coordinator.hasActiveSession())

        // Move to RESUMED -> session #1 created
        composeRule.runOnUiThread { owner.moveTo(Lifecycle.State.RESUMED) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_3d_paused_placeholder").assertDoesNotExist()
        assertEquals(1, fakeViewport.createdCount)
        assertEquals(0, fakeViewport.destroyedCount)
        assertEquals(1, fakeViewport.currentActiveCount)
        assertTrue(coordinator.hasActiveSession())

        // Drop RESUMED -> STARTED -> session #1 destroyed immediately, placeholder restored
        composeRule.runOnUiThread { owner.moveTo(Lifecycle.State.STARTED) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_paused_placeholder").assertIsDisplayed()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertDoesNotExist()
        assertEquals(1, fakeViewport.createdCount)
        assertEquals(1, fakeViewport.destroyedCount)
        assertEquals(0, fakeViewport.currentActiveCount)
        assertFalse(coordinator.hasActiveSession())

        // Return STARTED -> RESUMED -> session #2 created
        composeRule.runOnUiThread { owner.moveTo(Lifecycle.State.RESUMED) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertIsDisplayed()
        assertEquals(2, fakeViewport.createdCount)
        assertEquals(1, fakeViewport.destroyedCount)
        assertEquals(1, fakeViewport.currentActiveCount)
        assertTrue(coordinator.hasActiveSession())

        // Leave composition -> session #2 destroyed
        mounted.value = false
        composeRule.waitForIdle()
        assertEquals(2, fakeViewport.createdCount)
        assertEquals(2, fakeViewport.destroyedCount)
        assertEquals(0, fakeViewport.currentActiveCount)
        assertEquals(1, fakeViewport.maxConcurrentActive)
        assertEquals(1, fakeViewport.maxCoordinatorHeld)
        assertFalse(coordinator.hasActiveSession())
    }

    @Test
    fun `Check B C Condition 6 - bottom tab NavHost with None transitions switches Workouts to Diary cleanly`() {
        val coordinator = Muscle3dSessionCoordinator()
        val fakeViewport = SessionCountingFakeViewport(coordinator)
        lateinit var navController: NavHostController

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                NavHost(
                    navController = navController,
                    startDestination = Screen.Diary.route
                ) {
                    composable(
                        route = Screen.Diary.route,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        Text("Diary screen", modifier = Modifier.testTag("tab_diary_content"))
                    }
                    composable(
                        route = Screen.Foods.route,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        Text("Foods screen", modifier = Modifier.testTag("tab_foods_content"))
                    }
                    composable(
                        route = Screen.Workouts.route,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        Box(modifier = Modifier.fillMaxSize().testTag("tab_workouts_content")) {
                            ResumedOnly3dViewportHost(
                                viewportFactory = fakeViewport,
                                state = dummyViewportState(),
                                callbacks = noopCallbacks(),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    composable(
                        route = Screen.Progress.route,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        Text("Progress screen", modifier = Modifier.testTag("tab_progress_content"))
                    }
                }
                // Keep reference alive for state updates
                backStackEntry?.destination?.route
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_diary_content").assertIsDisplayed()
        assertEquals(0, fakeViewport.currentActiveCount)

        // Diary -> Workouts (3D active)
        composeRule.runOnUiThread {
            navigateOnBottomTabSelected(
                navController = navController,
                screen = Screen.Workouts,
                selected = false,
                currentDestination = navController.currentBackStackEntry?.destination,
                navBackStackEntry = navController.currentBackStackEntry,
                workoutsTabMode = WorkoutsTabMode.LIBRARY
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertIsDisplayed()
        assertEquals(1, fakeViewport.currentActiveCount)

        // Workouts -> Diary (3D immediately unmounted & destroyed, Diary visible)
        composeRule.runOnUiThread {
            navigateOnBottomTabSelected(
                navController = navController,
                screen = Screen.Diary,
                selected = false,
                currentDestination = navController.currentBackStackEntry?.destination,
                navBackStackEntry = navController.currentBackStackEntry,
                workoutsTabMode = WorkoutsTabMode.LIBRARY
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_diary_content").assertIsDisplayed()
        composeRule.onNodeWithTag("fake_3d_resumed_surface").assertDoesNotExist()
        assertEquals(0, fakeViewport.currentActiveCount)
        assertFalse(coordinator.hasActiveSession())

        // Diary -> Workouts -> Foods -> Progress
        composeRule.runOnUiThread {
            navigateOnBottomTabSelected(
                navController = navController,
                screen = Screen.Workouts,
                selected = false,
                currentDestination = navController.currentBackStackEntry?.destination,
                navBackStackEntry = navController.currentBackStackEntry,
                workoutsTabMode = WorkoutsTabMode.LIBRARY
            )
        }
        composeRule.waitForIdle()
        assertEquals(1, fakeViewport.currentActiveCount)

        composeRule.runOnUiThread {
            navigateOnBottomTabSelected(
                navController = navController,
                screen = Screen.Foods,
                selected = false,
                currentDestination = navController.currentBackStackEntry?.destination,
                navBackStackEntry = navController.currentBackStackEntry,
                workoutsTabMode = WorkoutsTabMode.LIBRARY
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_foods_content").assertIsDisplayed()
        assertEquals(0, fakeViewport.currentActiveCount)
        assertEquals(2, fakeViewport.createdCount)
        assertEquals(2, fakeViewport.destroyedCount)
        assertEquals(1, fakeViewport.maxCoordinatorHeld)
    }

    // -------------------------------------------------------------------------
    // CHECK A / Condition 2: Lab debug line displays "mapped N / M"
    // -------------------------------------------------------------------------

    @Test
    fun `Check A Condition 2 - 3D Lab debug line shows mapped N of M count`() {
        val nodeNames = listOf(
            "Long head of biceps brachii.l",
            "Latissimus dorsi muscle.r",
            "Rectus femoris muscle.r",
            "Long head of triceps brachii.r"
        )
        val glbBytes = Muscle3dMeshMapTest.buildSyntheticGlb(nodeNames)
        val source = object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        val vm = Muscle3dLabViewModel(
            assetSource = source,
            memorySnapshotProvider = { 10_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 15L }
        )
        val fakeViewport = Muscle3dViewportFactory { state, callbacks, modifier ->
            DisposableEffect(state.meshes.size) {
                callbacks.onGestureDebugUpdated(
                    Muscle3dGestureDebugState(
                        mappedEntityCount = state.meshes.size,
                        totalMeshCount = state.meshes.size
                    )
                )
                onDispose {}
            }
            Box(modifier = modifier.fillMaxSize().testTag("fake_lab_viewport"))
        }

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Muscle3dLabScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }
        composeRule.waitUntil(3_000L) {
            composeRule.onAllNodesWithTag("muscle_3d_debug_line").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_debug_line")
            .assertIsDisplayed()
            .assertTextContains("mapped 4 / 4", substring = true)
    }

    // -------------------------------------------------------------------------
    // CHECK E (Condition 7): Chip + "Include secondary muscles" switch wrap matrix
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h800dp")
    fun `Check E Condition 7 - longest region names wrap cleanly at 320dp, fontScale 1_0 1_3 2_0, Light and Dark`() {
        val longRegions = listOf(
            MuscleRegion.ADDUCTORS,
            MuscleRegion.HAMSTRING,
            MuscleRegion.QUADRICEPS,
            MuscleRegion.LOWER_BACK,
            MuscleRegion.UPPER_BACK
        )
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        val validGlbBytes = Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf("Long head of biceps brachii.l")
        )
        val vm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = object : GlbAssetSource {
                override val assetPath: String = "models/muscles_male.glb"
                override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(validGlbBytes)
            },
            meshMapProvider = CachedMuscle3dMeshMapProvider(
                source = AssetManagerMeshMapSource(RuntimeEnvironment.getApplication()),
                ioDispatcher = Dispatchers.Unconfined
            ),
            ioDispatcher = Dispatchers.Unconfined
        )

        val currentCombo = mutableStateOf(combos.first())
        var currentDensity = Density(1f, 1f)
        var maxWidthPx = 320f

        composeRule.setContent {
            val (fontScale, themeMode) = currentCombo.value
            val base = LocalDensity.current
            val scaled = Density(base.density, fontScale)
            currentDensity = scaled
            maxWidthPx = with(scaled) { 320.dp.toPx() }

            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .width(320.dp)
                            .height(800.dp)
                    ) {
                        WorkoutsScreen(
                            viewModel = vm,
                            onExerciseClick = {},
                            viewportFactory = SessionCountingFakeViewport(Muscle3dSessionCoordinator())
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        for (region in longRegions) {
            composeRule.runOnUiThread {
                // Ensure this exact region is selected (selectRegion toggles if already selected)
                if (vm.uiState.value.selectedRegion != region) {
                    vm.selectRegion(region)
                }
            }
            composeRule.waitUntil(3_000L) { vm.uiState.value.selectedRegion == region }

            for (combo in combos) {
                val (fontScale, themeMode) = combo
                currentCombo.value = combo
                composeRule.waitForIdle()

                val labelTag = "region=$region fontScale=$fontScale theme=$themeMode"
                val cardBounds = composeRule.onNodeWithTag("muscle_map_card")
                    .performScrollTo()
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot

                val rowBounds = composeRule.onNodeWithTag("muscle_map_selection_row")
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot

                assertTrue("[$labelTag] row left >= card left", rowBounds.left >= cardBounds.left - 1f)
                assertTrue("[$labelTag] row right <= card right", rowBounds.right <= cardBounds.right + 1f)
                assertTrue("[$labelTag] row right <= 320dp", rowBounds.right <= maxWidthPx + 1f)

                // Strict Phase 10E assertions on every text node in the selection row (chip + secondary label)
                val rowTextNodes = composeRule.onAllNodes(
                    (hasTestTag("muscle_map_selection_row") or hasAnyAncestor(hasTestTag("muscle_map_selection_row"))) and
                        SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                    useUnmergedTree = true
                ).fetchSemanticsNodes()
                assertTrue("[$labelTag] expected text nodes in selection row", rowTextNodes.size >= 2)

                for (textNode in rowTextNodes) {
                    val tBounds = textNode.boundsInRoot
                    assertTrue(
                        "[$labelTag] text left (${tBounds.left}) >= row left (${rowBounds.left})",
                        tBounds.left >= rowBounds.left - 1f
                    )
                    assertTrue(
                        "[$labelTag] text right (${tBounds.right}) <= row right (${rowBounds.right})",
                        tBounds.right <= rowBounds.right + 1f
                    )
                    assertTrue(
                        "[$labelTag] text right (${tBounds.right}) <= card right (${cardBounds.right})",
                        tBounds.right <= cardBounds.right + 1f
                    )

                    val layouts = mutableListOf<TextLayoutResult>()
                    textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                    assertTrue("[$labelTag] expected TextLayoutResult", layouts.isNotEmpty())
                    for (layout in layouts) {
                        assertFalse("[$labelTag] height overflow for '${layout.layoutInput.text}'", layout.didOverflowHeight)
                        for (i in 0 until layout.lineCount) {
                            assertFalse(
                                "[$labelTag] line $i ellipsized for '${layout.layoutInput.text}'",
                                layout.isLineEllipsized(i)
                            )
                            val lineWidth = layout.getLineRight(i) - layout.getLineLeft(i)
                            assertTrue(
                                "[$labelTag] line $i width ($lineWidth) > layout width (${layout.size.width})",
                                lineWidth <= layout.size.width + 1f
                            )
                        }
                        if (layout.lineCount == 1) {
                            assertTrue(
                                "[$labelTag] single-line intrinsic width exceeds layout width for '${layout.layoutInput.text}'",
                                layout.multiParagraph.maxIntrinsicWidth <= layout.size.width + 1f
                            )
                        }
                        if (layout.layoutInput.constraints.hasFixedWidth) {
                            assertFalse("[$labelTag] visual overflow", layout.hasVisualOverflow)
                            assertFalse("[$labelTag] width overflow", layout.didOverflowWidth)
                        }
                    }
                }

                // Switch stays fully inside BOTH the row and the card bounds, and has >= 48 dp touch target
                val switchNode = composeRule.onNodeWithTag("muscle_map_secondary_switch")
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                val switchBounds = switchNode.boundsInRoot
                val switchTouchBounds = switchNode.touchBoundsInRoot
                val minTargetPx = with(currentDensity) { 48.dp.toPx() }
                assertTrue(
                    "[$labelTag] switch left (${switchBounds.left}) >= row left (${rowBounds.left})",
                    switchBounds.left >= rowBounds.left - 1f
                )
                assertTrue(
                    "[$labelTag] switch right (${switchBounds.right}) <= row right (${rowBounds.right})",
                    switchBounds.right <= rowBounds.right + 1f
                )
                assertTrue(
                    "[$labelTag] switch right (${switchBounds.right}) <= card right (${cardBounds.right})",
                    switchBounds.right <= cardBounds.right + 1f
                )
                assertTrue(
                    "[$labelTag] switch right (${switchBounds.right}) <= 320dp ($maxWidthPx)",
                    switchBounds.right <= maxWidthPx + 1f
                )
                assertTrue(
                    "[$labelTag] switch touch width (${switchTouchBounds.width}) >= 48dp ($minTargetPx)",
                    switchTouchBounds.width >= minTargetPx - 1f
                )
                assertTrue(
                    "[$labelTag] switch touch height (${switchTouchBounds.height}) >= 48dp ($minTargetPx)",
                    switchTouchBounds.height >= minTargetPx - 1f
                )

                // Condition 7: at fontScale 2.0, assert the label wraps to > 1 line and switch stays inside card
                if (fontScale >= 2.0f) {
                    val secLabelNode = composeRule.onNodeWithTag("muscle_map_secondary_label", useUnmergedTree = true)
                        .assertIsDisplayed()
                        .fetchSemanticsNode()
                    val secLayouts = mutableListOf<TextLayoutResult>()
                    secLabelNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(secLayouts)
                    assertTrue("[$labelTag] expected TextLayoutResult on secondary label", secLayouts.isNotEmpty())
                    assertTrue(
                        "[$labelTag] expected secondary label to wrap to > 1 line at fontScale 2.0, " +
                            "got lineCount=${secLayouts.first().lineCount} " +
                            "(layoutW=${secLayouts.first().size.width}, intrinsicW=${secLayouts.first().multiParagraph.maxIntrinsicWidth}, " +
                            "rowW=${rowBounds.width}, cardW=${cardBounds.width}, switchW=${switchBounds.width}, " +
                            "fontSize=${secLayouts.first().layoutInput.style.fontSize}, density=${secLayouts.first().layoutInput.density})",
                        secLayouts.first().lineCount > 1
                    )
                    assertTrue(
                        "[$labelTag] switch bottom (${switchBounds.bottom}) <= card bottom (${cardBounds.bottom})",
                        switchBounds.bottom <= cardBounds.bottom + 1f
                    )
                }
            }
        }
    }
}
