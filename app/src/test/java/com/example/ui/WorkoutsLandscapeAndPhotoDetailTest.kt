package com.example.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Managed3dSession
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.ui.WorkoutsScreen
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class WorkoutsLandscapeAndPhotoDetailTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private val testGlbNodeNames = listOf(
        "Long head of biceps brachii.l",                // 0 -> BICEPS
        "Latissimus dorsi muscle.r",                    // 1 -> UPPER_BACK
        "Clavicular head of pectoralis major muscle.l", // 2 -> CHEST
        "Long head of triceps brachii.r",               // 3 -> TRICEPS
        "Rectus abdominis muscle.l"                     // 4 -> ABS
    )

    private class DragAndCreationSpyViewportFactory(
        private val coordinator: Muscle3dSessionCoordinator = Muscle3dSessionCoordinator.shared
    ) : Muscle3dViewportFactory {
        var lastState: Muscle3dViewportState? = null
        var lastCallbacks: Muscle3dViewportCallbacks? = null
        var dragEventsConsumed: Int = 0
        val sessionCreateCount = AtomicInteger(0)

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            lastState = state
            lastCallbacks = callbacks
            DisposableEffect(Unit) {
                sessionCreateCount.incrementAndGet()
                val handle = Managed3dSession {}
                coordinator.activate(handle)
                onDispose {
                    handle.destroy()
                    coordinator.deactivate(handle)
                }
            }
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { change ->
                                    if (change.position != change.previousPosition) {
                                        dragEventsConsumed++
                                    }
                                    change.consume()
                                }
                                if (event.changes.all { !it.pressed }) break
                            }
                        }
                    }
                    .testTag("fake_workouts_3d_viewport")
            )
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)

        exerciseDb = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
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
        runBlocking {
            withTimeout(10_000) {
                seedExercises()
            }
        }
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

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity("SRC1", 1, "Source 1", "GIF", "media", "src1")
        )
        val records = mutableListOf(
            ExerciseRecordEntity(
                key = "SRC1:bench_press",
                source = "SRC1",
                sourceId = "bench_press",
                name = "Barbell Bench Press",
                nameSearch = "barbell bench press",
                equipment = "barbell",
                equipmentRaw = "barbell",
                category = "strength",
                level = "beginner",
                bodyPart = "chest",
                force = "push",
                mechanic = "compound",
                instructions = "[]",
                mediaType = "GIF"
            ),
            ExerciseRecordEntity(
                key = "SRC1:incline_fly",
                source = "SRC1",
                sourceId = "incline_fly",
                name = "Dumbbell Chest Fly",
                nameSearch = "dumbbell chest fly",
                equipment = "dumbbell",
                equipmentRaw = "dumbbell",
                category = "strength",
                level = "beginner",
                bodyPart = "chest",
                force = "push",
                mechanic = "isolation",
                instructions = "[]",
                mediaType = "GIF"
            )
        )
        val muscles = mutableListOf(
            ExerciseMuscleEntity("SRC1:bench_press", "chest", "PRIMARY"),
            ExerciseMuscleEntity("SRC1:bench_press", "triceps", "SECONDARY"),
            ExerciseMuscleEntity("SRC1:incline_fly", "chest", "PRIMARY")
        )
        for (i in 1..10) {
            val key = "SRC1:row_$i"
            records += ExerciseRecordEntity(
                key = key,
                source = "SRC1",
                sourceId = "row_$i",
                name = "Cable Row $i",
                nameSearch = "cable row $i",
                equipment = "cable",
                equipmentRaw = "cable",
                category = "strength",
                level = "beginner",
                bodyPart = "back",
                force = "pull",
                mechanic = "compound",
                instructions = "[]",
                mediaType = "GIF"
            )
            muscles += ExerciseMuscleEntity(key, "upper back", "PRIMARY")
        }
        dao.insertExercises(records)
        dao.insertMuscles(muscles)
    }

    private fun createViewModel(): WorkoutsViewModel {
        val context = RuntimeEnvironment.getApplication()
        val glbBytes = Muscle3dMeshMapTest.buildSyntheticGlb(testGlbNodeNames)
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        val meshMapProvider = CachedMuscle3dMeshMapProvider(
            source = AssetManagerMeshMapSource(context),
            ioDispatcher = Dispatchers.Unconfined
        )
        val muscleInfoProvider = object : MuscleInfoProvider {
            override suspend fun getMuscleInfo(): MuscleInfoResult = MuscleInfoResult.Success(
                MuscleInfoMap(
                    version = 1,
                    note = "test",
                    muscles = mapOf(
                        "Clavicular head of pectoralis major muscle" to MuscleInfoEntry(
                            name = "Clavicular head of pectoralis major muscle",
                            origin = "Medial half of clavicle",
                            insertion = "Lateral lip of intertubercular sulcus of humerus",
                            action = "Flexes, adducts, and medially rotates the arm"
                        )
                    )
                )
            )
        }
        return WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = meshMapProvider,
            ioDispatcher = Dispatchers.Unconfined,
            muscleInfoProvider = muscleInfoProvider
        )
    }

    @Test
    fun `pure constants and helpers verify two-pane split fractions viewport heights and trigger rule`() {
        assertEquals(0.45f, WORKOUTS_TWO_PANE_LEFT_FRACTION, 0.0001f)
        assertEquals(0.55f, WORKOUTS_TWO_PANE_RIGHT_FRACTION, 0.0001f)
        assertEquals(12.dp, WORKOUTS_TWO_PANE_GAP)
        assertEquals(72.dp, WORKOUTS_TWO_PANE_RESERVED_CONTROLS_HEIGHT)
        assertEquals(180.dp, WORKOUTS_TWO_PANE_VIEWPORT_MIN_HEIGHT)
        assertEquals(300.dp, WORKOUTS_TWO_PANE_VIEWPORT_MAX_HEIGHT)

        // Exact landscape heights
        assertEquals(240.dp, computeWorkoutsLandscapeViewportHeight(312.dp)) // 360 - 48 tab bar
        assertEquals(216.dp, computeWorkoutsLandscapeViewportHeight(288.dp)) // 360 - 48 - 24 inset
        assertEquals(292.dp, computeWorkoutsLandscapeViewportHeight(364.dp)) // 412 - 48 tab bar
        assertEquals(180.dp, computeWorkoutsLandscapeViewportHeight(200.dp)) // min clamp
        assertEquals(300.dp, computeWorkoutsLandscapeViewportHeight(450.dp)) // max clamp

        // Trigger parity with 12G rail
        assertTrue(isLandscapeCompactWindow(800.dp, 360.dp))
        assertTrue(isLandscapeCompactWindow(720.dp, 360.dp))
        assertTrue(isLandscapeCompactWindow(480.dp, 479.dp))
        assertFalse(isLandscapeCompactWindow(320.dp, 800.dp))
        assertFalse(isLandscapeCompactWindow(479.dp, 360.dp))
        assertFalse(isLandscapeCompactWindow(600.dp, 480.dp))
    }

    @Test
    fun `K3 portrait structure unchanged at 320x800 across fontScale 1_0 and 2_0 keeps single LazyColumn and zero two-pane tags`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val spy = DragAndCreationSpyViewportFactory()

        var fontScaleState by mutableStateOf(1.0f)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                        WorkoutsScreen(
                            viewModel = vm,
                            onExerciseClick = {},
                            viewportFactory = spy
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.exercises.size == 12
        }
        composeRule.waitForIdle()

        listOf(1.0f, 2.0f).forEach { fs ->
            composeRule.runOnIdle { fontScaleState = fs }
            composeRule.waitForIdle()

            assertEquals(0, composeRule.onAllNodesWithTag("workouts_library_left_pane").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("workouts_library_right_pane").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("workouts_library_right_list").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("workouts_left_controls_scroll").fetchSemanticsNodes().size)

            assertEquals(1, composeRule.onAllNodes(hasScrollToKeyAction()).fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("muscle_map_card").assertIsDisplayed()
            composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("filters")
            composeRule.waitForIdle()
            composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("muscle_map")
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `K1 and K4 landscape matrix 800x360 and 915x412 verifies two panes viewport height visible controls and drag isolation`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val spy = DragAndCreationSpyViewportFactory()

        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)
        var fontScaleState by mutableStateOf(1.0f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    Box(
                        modifier = Modifier
                            .width(boxWidth)
                            .height(boxHeight)
                            .testTag("workouts_root_box")
                    ) {
                        WorkoutsScreen(
                            viewModel = vm,
                            onExerciseClick = {},
                            viewportFactory = spy
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.exercises.size == 12
        }
        composeRule.waitForIdle()

        val configs = listOf(
            Triple(800.dp, 360.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.DARK)),
            Triple(915.dp, 412.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(915.dp, 412.dp, Pair(2.0f, ThemeMode.LIGHT))
        )

        configs.forEach { (w, h, style) ->
            val (fs, theme) = style
            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
                themeState = theme
            }
            composeRule.waitForIdle()

            val rootBounds = composeRule.onNodeWithTag("workouts_root_box").getUnclippedBoundsInRoot()
            val tabsBounds = composeRule.onNodeWithTag("workouts_tab_switch").assertIsDisplayed().getUnclippedBoundsInRoot()
            val leftPane = composeRule.onNodeWithTag("workouts_library_left_pane").assertIsDisplayed().fetchSemanticsNode()
            val rightPane = composeRule.onNodeWithTag("workouts_library_right_pane").assertIsDisplayed().fetchSemanticsNode()

            // Tab row stays pinned above both panes
            assertTrue(tabsBounds.bottom <= leftPane.boundsInRoot.top.let { px ->
                with(composeRule.density) { px.toDp() }
            } + 2.dp)
            assertTrue(leftPane.boundsInRoot.right <= rightPane.boundsInRoot.left + 1f)
            assertTrue(rightPane.boundsInRoot.right <= with(composeRule.density) { rootBounds.right.toPx() } + 1f)

            // ~45% / 55% split ratio check
            val leftDp = with(composeRule.density) { (leftPane.boundsInRoot.right - leftPane.boundsInRoot.left).toDp() }
            val rightDp = with(composeRule.density) { (rightPane.boundsInRoot.right - rightPane.boundsInRoot.left).toDp() }
            val expectedLeftDp = (w - 32.dp - WORKOUTS_TWO_PANE_GAP) * WORKOUTS_TWO_PANE_LEFT_FRACTION
            assertEquals("Left pane width ~45% for $w x $h", expectedLeftDp.value, leftDp.value, 4f)
            assertTrue("Right pane ($rightDp) must exceed left pane ($leftDp)", rightDp > leftDp)

            // Fixed viewport height (232 dp on 360dp with 56dp TabRow, 284 dp on 412dp) and NO scroll ancestor (K4)
            val vpBounds = composeRule.onNodeWithTag("workouts_muscle_3d_container").assertIsDisplayed().getUnclippedBoundsInRoot()
            val tabHeightDp = tabsBounds.bottom - tabsBounds.top
            val expectedVpHeight = computeWorkoutsLandscapeViewportHeight(h - tabHeightDp)
            assertEquals(expectedVpHeight.value, (vpBounds.bottom - vpBounds.top).value, 2f)
            assertEquals(
                "3D viewport must NOT sit inside any scroll container",
                0,
                composeRule.onAllNodes(
                    androidx.compose.ui.test.hasTestTag("workouts_muscle_3d_container") and
                        hasAnyAncestor(hasScrollAction())
                ).fetchSemanticsNodes().size
            )

            // K1: 2D|3D switch + collapse button visible WITHOUT scrolling and inside left pane
            val leftPaneDp = composeRule.onNodeWithTag("workouts_library_left_pane").getUnclippedBoundsInRoot()
            listOf("muscle_map_mode_2d", "muscle_map_mode_3d", "muscle_map_collapse_toggle").forEach { tag ->
                val b = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("$tag top >= leftPane.top", b.top >= leftPaneDp.top - 1.dp)
                assertTrue("$tag bottom <= leftPane.bottom at $w x $h fs=$fs ($b vs $leftPaneDp)", b.bottom <= leftPaneDp.bottom + 1.dp)
            }

            // K4: Vertical swipe inside 3D viewport is consumed by 3D and leaves both scroll owners at 0
            val controlsScrollNode = composeRule.onNodeWithTag("workouts_left_controls_scroll").fetchSemanticsNode()
            val leftScrollBefore = controlsScrollNode.config[SemanticsProperties.VerticalScrollAxisRange].value()
            val rightListNode = composeRule.onNodeWithTag("workouts_library_right_list").fetchSemanticsNode()
            val rightScrollBefore = rightListNode.config[SemanticsProperties.VerticalScrollAxisRange].value()
            val consumedBefore = spy.dragEventsConsumed
            composeRule.onNodeWithTag("fake_workouts_3d_viewport").performTouchInput { swipeUp() }
            composeRule.waitForIdle()
            assertTrue(spy.dragEventsConsumed > consumedBefore)
            assertEquals(
                leftScrollBefore,
                composeRule.onNodeWithTag("workouts_left_controls_scroll").fetchSemanticsNode()
                    .config[SemanticsProperties.VerticalScrollAxisRange].value(),
                0.5f
            )
            assertEquals(
                rightScrollBefore,
                composeRule.onNodeWithTag("workouts_library_right_list").fetchSemanticsNode()
                    .config[SemanticsProperties.VerticalScrollAxisRange].value(),
                0.5f
            )

            // Right list scrolls cleanly down to the last seeded exercise without disturbing left viewport
            composeRule.onNodeWithTag("workouts_library_right_list").performScrollToKey("SRC1:row_10")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("exercise_row_SRC1:row_10").assertIsDisplayed()
            composeRule.onNodeWithTag("workouts_library_right_list").performScrollToKey("search")
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `K1 and K4 muscle tap auto-scrolls chip into view and viewport creates once across tap search 2D-3D switch and rotation`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val spy = DragAndCreationSpyViewportFactory()

        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                    WorkoutsScreen(
                        viewModel = vm,
                        onExerciseClick = {},
                        viewportFactory = spy
                    )
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.exercises.size == 12
        }
        composeRule.waitForIdle()
        assertEquals(1, spy.sessionCreateCount.get())

        // 1. Tap CHEST mesh (node 2): filters right list, updates chip, and auto-scrolls left controls so chip is visible
        composeRule.runOnIdle { spy.lastCallbacks?.onMeshPicked(2) }
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) { vm.uiState.value.exercises.size == 2 }
        composeRule.waitForIdle()

        val leftPaneBounds = composeRule.onNodeWithTag("workouts_library_left_pane").getUnclippedBoundsInRoot()
        val chipBounds = composeRule.onNodeWithTag("muscle_map_selected_chip")
            .assertIsDisplayed()
            .assertTextContains("Chest")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Selection chip must be scrolled into view inside left pane ($chipBounds vs $leftPaneBounds)",
            chipBounds.top >= leftPaneBounds.top - 1.dp && chipBounds.bottom <= leftPaneBounds.bottom + 1.dp
        )

        // Isolate / Hide / Show all controls are reachable by scrolling left pane
        composeRule.onNodeWithTag("workouts_3d_action_isolate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("workouts_3d_action_hide").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("workouts_3d_action_show_all").performScrollTo().assertIsDisplayed()
        assertEquals(1, spy.sessionCreateCount.get())

        // 2. Type in right-pane search: filters further without recreating 3D viewport
        composeRule.onNodeWithTag("exercise_search").performTextInput("Bench")
        composeRule.waitUntil(3_000L) { vm.uiState.value.exercises.size == 1 }
        composeRule.waitForIdle()
        assertEquals("Barbell Bench Press", vm.uiState.value.exercises.first().name)
        assertEquals(1, spy.sessionCreateCount.get())

        // 3. Switch 3D -> 2D (BodyMapFigure displays + Front|Back reachable) and back to 3D
        composeRule.onNodeWithTag("muscle_map_mode_2d").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_map_figure").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_toggle_front").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_toggle_back").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("muscle_map_mode_3d").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_muscle_3d_container").assertIsDisplayed()
        val createsAfter3dReturn = spy.sessionCreateCount.get()
        assertEquals(2, createsAfter3dReturn) // 1 initial + 1 explicit user switch back from 2D -> 3D

        // 4. Rotate 800x360 -> 360x800 -> 800x360: preserves Chest selection, 3D mode, and "Bench" search
        composeRule.runOnIdle {
            boxWidth = 360.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_map_selected_chip").assertIsDisplayed().assertTextContains("Chest")

        composeRule.runOnIdle {
            boxWidth = 800.dp
            boxHeight = 360.dp
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_map_selected_chip").assertIsDisplayed().assertTextContains("Chest")
        assertEquals("Bench", vm.uiState.value.searchQuery)
        assertEquals(MuscleMapDisplayMode.MODE_3D, vm.uiState.value.muscleMapDisplayMode)
    }
}
