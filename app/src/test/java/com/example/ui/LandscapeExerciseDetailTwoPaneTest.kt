package com.example.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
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
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.ui.ExerciseDetailScreen
import com.example.workouts.ui.ExerciseDetailUiState
import com.example.workouts.ui.ExerciseDetailViewModel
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
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapeExerciseDetailTwoPaneTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private val testGlbNodeNames = listOf(
        "Rectus abdominis muscle.l",                     // 0 -> ABS
        "Rectus abdominis muscle.r",                     // 1 -> ABS
        "External abdominal oblique muscle.l",           // 2 -> OBLIQUES (auto-peeled on ABS exercise)
        "External abdominal oblique muscle.r",           // 3 -> OBLIQUES
        "Brachioradialis muscle.l"                       // 4 -> FOREARM
    )

    private class DragConsumingFakeViewportFactory : Muscle3dViewportFactory {
        var lastCallbacks: Muscle3dViewportCallbacks? = null
        var dragEventsConsumed: Int = 0

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            lastCallbacks = callbacks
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
                    .testTag("fake_ex_detail_3d_viewport")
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
                    key = "pack_a:crunch",
                    source = "pack_a",
                    sourceId = "crunch",
                    name = "Abdominal Crunch",
                    nameSearch = "abdominal crunch",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "waist",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = """["Lie on your back with knees bent.", "Curl your ribs toward your pelvis and pause.", "Lower slowly with control."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("pack_a:crunch", "abdominals", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:crunch", "forearms", "SECONDARY")
            )
        )
    }

    private fun createViewModel(): ExerciseDetailViewModel {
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
                        "Rectus abdominis muscle" to MuscleInfoEntry(
                            name = "Rectus abdominis muscle",
                            origin = "Pubic symphysis and pubic crest",
                            insertion = "Xiphoid process and costal cartilages of ribs 5-7",
                            action = "Flexes the lumbar spine and tilts the pelvis posteriorly"
                        )
                    )
                )
            )
        }
        return ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:crunch")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = meshMapProvider,
            ioDispatcher = Dispatchers.Unconfined,
            muscleInfoProvider = muscleInfoProvider
        )
    }

    @Test
    fun `two-pane landscape matrix 800x360 and 915x412 across fontScale 1_0 2_0 and Light Dark verifies bounds order scroll and drag isolation`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val fakeViewport = DragConsumingFakeViewportFactory()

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
                            .testTag("ex_detail_root_box")
                    ) {
                        ExerciseDetailScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            viewportFactory = fakeViewport
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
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

            val density = Density(composeRule.density.density, fs)
            val rootBounds = composeRule.onNodeWithTag("ex_detail_root_box").fetchSemanticsNode().boundsInRoot
            val leftPane = composeRule.onNodeWithTag("exercise_detail_left_pane").assertIsDisplayed().fetchSemanticsNode()
            val rightPane = composeRule.onNodeWithTag("exercise_detail_right_pane").assertIsDisplayed().fetchSemanticsNode()

            // Side-by-side non-overlapping inside root
            assertTrue(
                "Expected leftPane right (${leftPane.boundsInRoot.right}) <= rightPane left (${rightPane.boundsInRoot.left}) for $w x $h",
                leftPane.boundsInRoot.right <= rightPane.boundsInRoot.left + 1f
            )
            assertTrue(
                "Expected leftPane inside root bounds for $w x $h",
                leftPane.boundsInRoot.left >= rootBounds.left - 1f && leftPane.boundsInRoot.bottom <= rootBounds.bottom + 1f
            )
            assertTrue(
                "Expected rightPane inside root bounds for $w x $h",
                rightPane.boundsInRoot.right <= rootBounds.right + 1f && rightPane.boundsInRoot.bottom <= rootBounds.bottom + 1f
            )

            // Left pane has NO vertical scroll action
            assertFalse(
                "Left pane must not scroll",
                SemanticsActions.ScrollBy in leftPane.config
            )

            // Media is square and matches budgeted side: (h - 64 TopAppBar - 16 padding) at 0 inset
            val mediaBounds = composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed().getUnclippedBoundsInRoot()
            val mediaWidth = mediaBounds.right - mediaBounds.left
            val mediaHeight = mediaBounds.bottom - mediaBounds.top
            val expectedSide = if (h == 360.dp) 280f else 332f
            assertEquals("Media must be square at $w x $h", mediaWidth.value, mediaHeight.value, 1.5f)
            assertEquals("Media side must match budget at $w x $h", expectedSide, mediaWidth.value, 4.0f)

            // Q1 exact vertical order in right pane:
            // Add to Workout < ExerciseMusclesFigure < Metadata Card < Instructions < Footer
            val addTop = composeRule.onNodeWithTag("exercise_detail_add_to_workout").getUnclippedBoundsInRoot().top
            val figTop = composeRule.onNodeWithTag("exercise_trained_muscles_card").getUnclippedBoundsInRoot().top
            val metaTop = composeRule.onNodeWithTag("exercise_detail_metadata_card").getUnclippedBoundsInRoot().top
            val instrTop = composeRule.onNodeWithTag("exercise_detail_instructions_header").getUnclippedBoundsInRoot().top
            val footerTop = composeRule.onNodeWithTag("exercise_detail_footer_notice").getUnclippedBoundsInRoot().top
            assertTrue("Expected Add($addTop) < Figure($figTop)", addTop < figTop)
            assertTrue("Expected Figure($figTop) < Metadata($metaTop)", figTop < metaTop)
            assertTrue("Expected Metadata($metaTop) < Instructions($instrTop)", metaTop < instrTop)
            assertTrue("Expected Instructions($instrTop) < Footer($footerTop)", instrTop < footerTop)

            // 3D viewport height is clamped into compact range [140dp, 210dp)
            val vpBounds = composeRule.onNodeWithTag("exercise_detail_muscle_3d_container").getUnclippedBoundsInRoot()
            val vpHeight = vpBounds.bottom - vpBounds.top
            assertTrue("Expected 3D viewport height >= 140dp, got $vpHeight", vpHeight >= 139.dp)
            assertTrue("Expected 3D viewport height < 210dp, got $vpHeight", vpHeight < 210.dp)

            // Dragging inside the 3D viewport consumes drag and does NOT scroll the right pane
            composeRule.onNodeWithTag("exercise_detail_muscle_3d_container").performScrollTo()
            composeRule.waitForIdle()
            val scrollBefore = rightPane.config[SemanticsProperties.VerticalScrollAxisRange].value()
            val consumedBefore = fakeViewport.dragEventsConsumed
            composeRule.onNodeWithTag("fake_ex_detail_3d_viewport").performTouchInput {
                swipeUp()
            }
            composeRule.waitForIdle()
            val scrollAfter = composeRule.onNodeWithTag("exercise_detail_right_pane")
                .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("Expected fake viewport to consume drag events", fakeViewport.dragEventsConsumed > consumedBefore)
            assertEquals("Right pane scroll must stay unchanged on 3D viewport drag ($w x $h fs=$fs)", scrollBefore, scrollAfter, 0.5f)

            // Min touch targets >= 48dp on key interactive controls
            val minPx = with(density) { 48.dp.toPx() }
            listOf(
                "exercise_detail_add_to_workout",
                "muscle_map_mode_2d",
                "muscle_map_mode_3d",
                "exercise_detail_3d_peel_switch"
            ).forEach { tag ->
                val node = composeRule.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode()
                assertTrue(
                    "Expected $tag touchHeight ${node.touchBoundsInRoot.height} >= $minPx ($w x $h fs=$fs)",
                    node.touchBoundsInRoot.height >= minPx - 1f
                )
            }

            // Right pane scrolls cleanly all the way down to footer
            composeRule.onNodeWithTag("exercise_detail_footer_notice").performScrollTo().assertIsDisplayed()

            // Reset right scroll back toward top for next iteration cleanly
            composeRule.onNodeWithTag("exercise_detail_add_to_workout").performScrollTo()
            composeRule.waitForIdle()
        }

        // Verify 2D mode switch + front/back figures + legend work inside right pane
        composeRule.onNodeWithTag("muscle_map_mode_2d").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_muscles_front_figure").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_muscles_back_figure").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_muscles_legend").performScrollTo().assertIsDisplayed()

        // Switch back to 3D and verify mesh tap -> MuscleInfoCard + Isolate/Hide/Show All
        composeRule.onNodeWithTag("muscle_map_mode_3d").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { fakeViewport.lastCallbacks?.onMeshPicked(0) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_info_header").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_info_body").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_detail_3d_action_isolate").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_detail_3d_action_show_all").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `MainShell 800x360 with NavigationRail and 24dp status inset lays out two-pane ExerciseDetail with 256dp square media`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val fakeViewport = DragConsumingFakeViewportFactory()

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val snackbarHostState = remember { SnackbarHostState() }
                Box(
                    modifier = Modifier
                        .width(800.dp)
                        .height(360.dp)
                        .testTag("shell_host_box")
                ) {
                    MainShell(
                        navController = navController,
                        currentDestination = backStackEntry?.destination,
                        navBackStackEntry = backStackEntry,
                        workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                        hideNavChrome = false,
                        snackbarHostState = snackbarHostState,
                        onQuickAddClick = {}
                    ) { navModifier ->
                        NavHost(
                            navController = navController,
                            startDestination = Screen.ExerciseDetail.route,
                            modifier = navModifier
                        ) {
                            composable(Screen.ExerciseDetail.route) {
                                ExerciseDetailScreen(
                                    viewModel = vm,
                                    onNavigateBack = {},
                                    viewportFactory = fakeViewport
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        // MainNavigationRail is present alongside two-pane ExerciseDetail (~720dp content width)
        composeRule.onNodeWithTag("landscape_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_detail_left_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_detail_right_pane").assertIsDisplayed()

        // Inject a 24dp top status bar inset via ViewCompat on decorView -> media should adapt to ~256dp
        val statusBarPx = with(composeRule.density) { 24.dp.roundToPx() }
        composeRule.runOnUiThread {
            val compat = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(composeRule.activity.window.decorView, compat)
        }
        composeRule.waitForIdle()

        val leftPane = composeRule.onNodeWithTag("exercise_detail_left_pane").fetchSemanticsNode().boundsInRoot
        val rightPane = composeRule.onNodeWithTag("exercise_detail_right_pane").fetchSemanticsNode().boundsInRoot
        assertTrue(leftPane.right <= rightPane.left + 1f)
        val mediaBounds = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
        val mediaSideDp = (mediaBounds.right - mediaBounds.left).value
        assertEquals(256f, mediaSideDp, 4.0f)
    }

    @Test
    fun `narrow 500x360 falls back to single column with capped media and 320x800 portrait preserves original order`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = createViewModel()
        val fakeViewport = DragConsumingFakeViewportFactory()

        var boxWidth by mutableStateOf(500.dp)
        var boxHeight by mutableStateOf(360.dp)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(
                    modifier = Modifier
                        .width(boxWidth)
                        .height(boxHeight)
                ) {
                    ExerciseDetailScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        viewportFactory = fakeViewport
                    )
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        // 500x360 narrow fallback -> no two-pane tags, media capped cleanly below 296dp content height
        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_left_pane").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_right_pane").fetchSemanticsNodes().size)
        val compactMediaBounds = composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed().getUnclippedBoundsInRoot()
        val compactMediaHeight = compactMediaBounds.bottom - compactMediaBounds.top
        assertTrue("Expected compact fallback media height < 296dp, got $compactMediaHeight", compactMediaHeight < 296.dp)
        composeRule.onNodeWithTag("exercise_detail_footer_notice").performScrollTo().assertIsDisplayed()

        // 320x800 portrait -> no two-pane tags, exact original portrait order preserved:
        // Media < Add < Metadata < Figure < Instructions < Footer
        composeRule.runOnIdle {
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_left_pane").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_right_pane").fetchSemanticsNodes().size)

        val mediaTop = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot().top
        val addTop = composeRule.onNodeWithTag("exercise_detail_add_to_workout").getUnclippedBoundsInRoot().top
        val metaTop = composeRule.onNodeWithTag("exercise_detail_metadata_card").getUnclippedBoundsInRoot().top
        val figTop = composeRule.onNodeWithTag("exercise_trained_muscles_card").getUnclippedBoundsInRoot().top
        val instrTop = composeRule.onNodeWithTag("exercise_detail_instructions_header").getUnclippedBoundsInRoot().top
        val footerTop = composeRule.onNodeWithTag("exercise_detail_footer_notice").getUnclippedBoundsInRoot().top

        assertTrue("Expected portrait Media($mediaTop) < Add($addTop)", mediaTop < addTop)
        assertTrue("Expected portrait Add($addTop) < Metadata($metaTop)", addTop < metaTop)
        assertTrue("Expected portrait Metadata($metaTop) < Figure($figTop)", metaTop < figTop)
        assertTrue("Expected portrait Figure($figTop) < Instructions($instrTop)", figTop < instrTop)
        assertTrue("Expected portrait Instructions($instrTop) < Footer($footerTop)", instrTop < footerTop)
    }
}
