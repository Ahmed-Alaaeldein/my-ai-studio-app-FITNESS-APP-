package com.example.workouts.ui.bodymap

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Managed3dSession
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.ui.Muscle3dRenderMode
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
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.ExerciseDetailScreen
import com.example.workouts.ui.ExerciseDetailUiState
import com.example.workouts.ui.ExerciseDetailViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
@Config(sdk = [36])
class Phase9FIntegrationAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private val testGlbNodeNames = listOf(
        "Long head of biceps brachii.l",                 // node 0 -> BICEPS
        "Latissimus dorsi muscle.r",                     // node 1 -> UPPER_BACK
        "Clavicular head of pectoralis major muscle.l",  // node 2 -> CHEST
        "Long head of triceps brachii.r",                // node 3 -> TRICEPS
        "Abductor hallucis.l"                            // node 4 -> unmapped
    )

    private class FakeViewportRecorder(
        private val coordinator: Muscle3dSessionCoordinator = Muscle3dSessionCoordinator.shared
    ) : Muscle3dViewportFactory {
        var lastState: Muscle3dViewportState? = null
        var lastCallbacks: Muscle3dViewportCallbacks? = null
        val activeSessions = mutableListOf<Int>()
        val destroyedSessions = mutableListOf<Int>()
        private val nextId = AtomicInteger(1)

        @androidx.compose.runtime.Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            lastState = state
            lastCallbacks = callbacks
            DisposableEffect(Unit) {
                val id = nextId.getAndIncrement()
                var destroyed = false
                val handle = Managed3dSession {
                    if (!destroyed) {
                        destroyed = true
                        activeSessions.remove(id)
                        destroyedSessions.add(id)
                    }
                }
                coordinator.activate(handle)
                activeSessions.add(id)
                onDispose {
                    handle.destroy()
                    coordinator.deactivate(handle)
                }
            }
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("fake_3d_viewport_surface")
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
        runBlocking { seedExercises() }
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        // Ensure coordinator is clean after each test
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
                    key = "pack_a:bench_press",
                    source = "pack_a",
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
                    instructions = """["Lower bar to chest.","Press up smoothly."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:pull_up",
                    source = "pack_a",
                    sourceId = "pull_up",
                    name = "Pull Up",
                    nameSearch = "pull up",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = "back",
                    force = "pull",
                    mechanic = "compound",
                    instructions = """["Grip bar wider than shoulders.","Pull chest to bar."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:bicep_curl",
                    source = "pack_a",
                    sourceId = "bicep_curl",
                    name = "Dumbbell Bicep Curl",
                    nameSearch = "dumbbell bicep curl",
                    equipment = "dumbbell",
                    equipmentRaw = "dumbbell",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "arms",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = """["Curl dumbbells toward shoulders."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("pack_a:bench_press", "chest", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:bench_press", "triceps", "SECONDARY"),
                ExerciseMuscleEntity("pack_a:pull_up", "lats", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:pull_up", "biceps", "SECONDARY"),
                ExerciseMuscleEntity("pack_a:bicep_curl", "biceps", "PRIMARY")
            )
        )
    }

    private fun createValidGlbSource(readCounter: AtomicInteger = AtomicInteger(0)): GlbAssetSource {
        val bytes = Muscle3dMeshMapTest.buildSyntheticGlb(testGlbNodeNames)
        return object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult {
                readCounter.incrementAndGet()
                return GlbAssetLoadResult.Found(bytes)
            }
        }
    }

    private fun createMissingGlbSource(): GlbAssetSource {
        return object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Missing(assetPath)
        }
    }

    private fun createSharedMeshMapProvider(): CachedMuscle3dMeshMapProvider {
        val context = RuntimeEnvironment.getApplication()
        return CachedMuscle3dMeshMapProvider(
            source = AssetManagerMeshMapSource(context),
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    private fun assertStrictTextLayout(
        parentTag: String,
        maxWidthPx: Float,
        scrollToParent: Boolean = true
    ) {
        val interaction = composeRule.onNodeWithTag(parentTag)
        if (scrollToParent) {
            interaction.performScrollTo()
        }
        val parentNode = interaction.assertIsDisplayed().fetchSemanticsNode()
        val rect = parentNode.boundsInRoot
        assertTrue("Expected $parentTag left >= 0, was ${rect.left}", rect.left >= -1f)
        assertTrue(
            "Expected $parentTag right (${rect.right}) <= $maxWidthPx",
            rect.right <= maxWidthPx + 1f
        )

        val selfAndDescendantTexts = composeRule.onAllNodes(
            (hasTestTag(parentTag) or hasAnyAncestor(hasTestTag(parentTag))) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue("Expected text nodes for $parentTag", selfAndDescendantTexts.isNotEmpty())

        selfAndDescendantTexts.forEach { semanticsNode ->
            val layouts = mutableListOf<TextLayoutResult>()
            semanticsNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue(
                "Expected TextLayoutResult for ${semanticsNode.config[SemanticsProperties.Text]}",
                layouts.isNotEmpty()
            )
            layouts.forEach { layout ->
                assertFalse("Height overflow for '${layout.layoutInput.text}'", layout.didOverflowHeight)
                for (i in 0 until layout.lineCount) {
                    assertFalse("Line $i ellipsized for '${layout.layoutInput.text}'", layout.isLineEllipsized(i))
                    val lineWidth = layout.getLineRight(i) - layout.getLineLeft(i)
                    assertTrue(
                        "Line $i width ($lineWidth) exceeds layout width (${layout.size.width}) for '${layout.layoutInput.text}'",
                        lineWidth <= layout.size.width + 1f
                    )
                }
                if (layout.lineCount == 1) {
                    assertTrue(
                        "Single-line intrinsic width (${layout.multiParagraph.maxIntrinsicWidth}) exceeds layout width (${layout.size.width}) for '${layout.layoutInput.text}'",
                        layout.multiParagraph.maxIntrinsicWidth <= layout.size.width + 1f
                    )
                }
                if (layout.layoutInput.constraints.hasFixedWidth) {
                    assertFalse("Visual overflow for '${layout.layoutInput.text}'", layout.hasVisualOverflow)
                    assertFalse("Width overflow for '${layout.layoutInput.text}'", layout.didOverflowWidth)
                }
            }
        }
    }

    private fun assertMinTouchTarget48dp(tag: String, density: Density) {
        val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
        val minPx = with(density) { 48.dp.toPx() }
        assertTrue(
            "Expected $tag height (${node.boundsInRoot.height}px) >= 48dp (${minPx}px)",
            node.boundsInRoot.height >= minPx - 1f
        )
    }

    // -------------------------------------------------------------------------
    // CHECK C: End-to-end integration tests (Workouts + ExerciseDetail + Persistence + Fallback + Coordinator)
    // -------------------------------------------------------------------------

    @Test
    fun `Check C - default is 2D with zero 3D reads, toggle persists across settings, 3D pick filters identically to 2D`() {
        val glbReads = AtomicInteger(0)
        val meshMapProvider = createSharedMeshMapProvider()
        val fakeViewport = FakeViewportRecorder()
        val vm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(glbReads),
            meshMapProvider = meshMapProvider,
            ioDispatcher = Dispatchers.Unconfined
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                WorkoutsScreen(
                    viewModel = vm,
                    onExerciseClick = {},
                    viewportFactory = fakeViewport
                )
            }
        }
        composeRule.waitUntil(3_000L) { vm.uiState.value.exercises.size == 3 }
        composeRule.waitForIdle()

        // Default is 2D, 3D GLB not touched yet
        assertEquals(MuscleMapDisplayMode.MODE_2D, vm.uiState.value.muscleMapDisplayMode)
        assertEquals(0, glbReads.get())
        composeRule.onNodeWithTag("muscle_map_toggle_front").assertIsDisplayed()

        // Switch to 3D via segmented button
        composeRule.onNodeWithTag("muscle_map_mode_3d").performClick()
        composeRule.waitUntil(3_000L) { vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }
        composeRule.waitForIdle()

        // Persisted in real DefaultAppSettings
        assertEquals(MuscleMapDisplayMode.MODE_3D, appSettings.muscleMapDisplayMode.value)
        val freshSettings = DefaultAppSettings(RuntimeEnvironment.getApplication())
        assertEquals(MuscleMapDisplayMode.MODE_3D, freshSettings.muscleMapDisplayMode.value)
        assertEquals(1, glbReads.get())

        // Front/Back switch is hidden in 3D Ready mode; 3D container is displayed with null glbPayload (Condition 2)
        composeRule.onNodeWithTag("workouts_muscle_3d_container").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_toggle_front").assertDoesNotExist()
        val viewportState = requireNotNull(fakeViewport.lastState)
        assertNull("Condition 2: styled 3D viewport state must not carry GLB bytes", viewportState.glbPayload)
        assertEquals("models/muscles_male.glb", viewportState.glbAssetPath)

        // Pick mapped BICEPS mesh (node 0) -> filters to Dumbbell Bicep Curl identically to 2D
        composeRule.runOnUiThread {
            fakeViewport.lastCallbacks?.onMeshPicked(0)
        }
        composeRule.waitUntil(3_000L) { vm.uiState.value.selectedRegion == MuscleRegion.BICEPS }
        composeRule.waitUntil(3_000L) { vm.uiState.value.exercises.map { it.key } == listOf("pack_a:bicep_curl") }
        composeRule.waitForIdle()

        val styledMode = fakeViewport.lastState?.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.SELECTED, styledMode.nodeStyles[0])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, styledMode.nodeStyles[1])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, styledMode.nodeStyles[4])

        // Pick unmapped mesh (node 4: Masseter.l) -> no-op
        composeRule.runOnUiThread {
            fakeViewport.lastCallbacks?.onMeshPicked(4)
        }
        composeRule.waitForIdle()
        assertEquals(MuscleRegion.BICEPS, vm.uiState.value.selectedRegion)
        assertEquals(listOf("pack_a:bicep_curl"), vm.uiState.value.exercises.map { it.key })

        // Pick BICEPS mesh again -> toggles off filter, restores all 3 exercises
        composeRule.runOnUiThread {
            fakeViewport.lastCallbacks?.onMeshPicked(0)
        }
        composeRule.waitUntil(3_000L) { vm.uiState.value.selectedRegion == null }
        composeRule.waitUntil(3_000L) { vm.uiState.value.exercises.size == 3 }
    }

    @Test
    fun `Check C - ExerciseDetail 3D applies PRIMARY SECONDARY NEUTRAL styles, BACK facing yaw, and tapped caption`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val fakeViewport = FakeViewportRecorder()
        val detailVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:pull_up")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ExerciseDetailScreen(
                    viewModel = detailVm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }
        composeRule.waitUntil(3_000L) {
            val s = detailVm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("exercise_detail_muscle_3d_container").performScrollTo().assertIsDisplayed()
        val vpState = requireNotNull(fakeViewport.lastState)
        assertNull("Condition 2: ExerciseDetail viewport must not carry GLB bytes", vpState.glbPayload)
        assertEquals("Pull-up primary UPPER_BACK must open facing BACK (π)", Math.PI, vpState.initialYawRad, 1e-9)

        val renderMode = vpState.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.PRIMARY, renderMode.nodeStyles[1])   // Latissimus dorsi muscle.r
        assertEquals(Muscle3dMeshStyle.SECONDARY, renderMode.nodeStyles[0]) // Long head of biceps brachii.l
        assertEquals(Muscle3dMeshStyle.NEUTRAL, renderMode.nodeStyles[2])   // Clavicular head of pectoralis major muscle.l
        assertEquals(Muscle3dMeshStyle.NEUTRAL, renderMode.nodeStyles[4])   // Abductor hallucis.l (unmapped)

        // Tap mapped mesh -> caption shows raw name + region label
        composeRule.runOnUiThread { fakeViewport.lastCallbacks?.onMeshPicked(0) }
        composeRule.waitForIdle()
        val successAfterMapped = detailVm.uiState.value as ExerciseDetailUiState.Success
        assertEquals("Long head of biceps brachii.l", successAfterMapped.tappedMeshCaption?.rawMeshName)
        assertEquals(MuscleRegion.BICEPS, successAfterMapped.tappedMeshCaption?.region)
        composeRule.onNodeWithTag("exercise_detail_3d_caption").performScrollTo().assertIsDisplayed()

        // Tap unmapped mesh -> caption shows raw name only
        composeRule.runOnUiThread { fakeViewport.lastCallbacks?.onMeshPicked(4) }
        composeRule.waitForIdle()
        val successAfterUnmapped = detailVm.uiState.value as ExerciseDetailUiState.Success
        assertEquals("Abductor hallucis.l", successAfterUnmapped.tappedMeshCaption?.rawMeshName)
        assertNull(successAfterUnmapped.tappedMeshCaption?.region)

        // Switch back to 2D -> clears caption and hides 3D
        composeRule.onNodeWithTag("muscle_map_mode_2d").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(MuscleMapDisplayMode.MODE_2D, appSettings.muscleMapDisplayMode.value)
        composeRule.onNodeWithTag("exercise_detail_muscle_3d_container").assertDoesNotExist()
        composeRule.onNodeWithTag("exercise_muscles_front_figure").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Check C - missing GLB falls back cleanly to 2D with error line on both Workouts and ExerciseDetail`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val workoutsVm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createMissingGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        val detailVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:bench_press")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createMissingGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        val showDetail = mutableStateOf(false)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                if (!showDetail.value) {
                    WorkoutsScreen(
                        viewModel = workoutsVm,
                        onExerciseClick = {},
                        viewportFactory = FakeViewportRecorder()
                    )
                } else {
                    ExerciseDetailScreen(
                        viewModel = detailVm,
                        onNavigateBack = {},
                        viewportFactory = FakeViewportRecorder()
                    )
                }
            }
        }

        // Workouts fallback
        composeRule.waitUntil(3_000L) { workoutsVm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Error }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_fallback_message").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_toggle_front").assertIsDisplayed()

        // ExerciseDetail fallback
        showDetail.value = true
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            val s = detailVm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Error
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_fallback_message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_muscles_front_figure").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_muscles_back_figure").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Check C Condition 5 - mounting second fake 3D viewport destroys stale first session without throwing`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val coordinator = Muscle3dSessionCoordinator()
        val staleDestroyed = AtomicInteger(0)
        val staleHandle = Managed3dSession { staleDestroyed.incrementAndGet() }
        coordinator.activate(staleHandle)
        assertTrue(coordinator.hasActiveSession())

        val fakeViewport = FakeViewportRecorder(coordinator)
        val workoutsVm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        val mounted = mutableStateOf(true)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                if (mounted.value) {
                    WorkoutsScreen(
                        viewModel = workoutsVm,
                        onExerciseClick = {},
                        viewportFactory = fakeViewport
                    )
                }
            }
        }
        composeRule.waitUntil(3_000L) { workoutsVm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }
        composeRule.waitForIdle()

        // Stale session destroyed before fakeViewport session became active
        assertEquals(1, staleDestroyed.get())
        assertEquals(1, fakeViewport.activeSessions.size)
        assertTrue(coordinator.hasActiveSession())

        // Leaving 3D disposes cleanly and leaves 0 active sessions
        mounted.value = false
        composeRule.waitForIdle()
        assertTrue(fakeViewport.activeSessions.isEmpty())
        assertFalse(coordinator.hasActiveSession())
    }

    // -------------------------------------------------------------------------
    // CHECK D: Layout matrix (320 dp x fontScale 1.0 / 1.3 / 2.0 x Light / Dark)
    // + Condition 3 (strict Phase 10E text overflow checks, >= 48 dp targets)
    // + Condition 4 (fixed 3D viewport height < full screen at fontScale 2.0)
    // -------------------------------------------------------------------------

    @Test
    fun `Check D - Workouts 3D Ready and Fallback pass strict layout matrix across 320dp, fontScales 1_0 1_3 2_0, Light and Dark`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        // Condition 4 height rule checks: fixed 360 dp on tall screens, smaller on short screens
        assertEquals(360.dp, computeMuscle3dViewportHeight(800.dp))
        assertEquals(288.dp, computeMuscle3dViewportHeight(640.dp))
        assertEquals(200.dp, computeMuscle3dViewportHeight(400.dp))

        val currentCombo = mutableStateOf(combos.first())
        val currentVm = mutableStateOf<WorkoutsViewModel?>(null)
        val fakeViewport = FakeViewportRecorder()
        var currentDensity = Density(1f, 1f)
        var maxWidthPx = 320f
        var measuredRootHeightDp = 470.dp

        composeRule.setContent {
            val (fontScale, themeMode) = currentCombo.value
            val base = LocalDensity.current
            val scaled = Density(base.density, fontScale)
            currentDensity = scaled
            maxWidthPx = with(scaled) { 320.dp.toPx() }

            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        modifier = Modifier.width(320.dp).fillMaxSize()
                    ) {
                        measuredRootHeightDp = maxHeight
                        currentVm.value?.let { vm ->
                            WorkoutsScreen(
                                viewModel = vm,
                                onExerciseClick = {},
                                viewportFactory = fakeViewport
                            )
                        }
                    }
                }
            }
        }

        // 1. Test 3D Ready across all 6 combinations
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val readyVm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        currentVm.value = readyVm
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) { readyVm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("muscle_map_mode_switch", maxWidthPx, scrollToParent = false)
            assertMinTouchTarget48dp("muscle_map_mode_2d", currentDensity)
            assertMinTouchTarget48dp("muscle_map_mode_3d", currentDensity)
            assertStrictTextLayout("workouts_muscle_3d_hint", maxWidthPx, scrollToParent = false)

            // Condition 4: 3D container has fixed computed height and never fills full screen
            val containerBounds = composeRule.onNodeWithTag("workouts_muscle_3d_container")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
            val expectedHeightPx = with(currentDensity) { computeMuscle3dViewportHeight(measuredRootHeightDp).toPx() }
            val actualRootHeightPx = with(currentDensity) { measuredRootHeightDp.toPx() }
            assertEquals(
                "Condition 4: Workouts 3D container height mismatch at $combo",
                expectedHeightPx,
                containerBounds.height,
                2f
            )
            assertTrue(
                "Condition 4: Workouts 3D container (${containerBounds.height}px) must not fill screen (${actualRootHeightPx}px) at $combo",
                containerBounds.height < actualRootHeightPx * 0.6f
            )
        }

        // 2. Test 3D Missing-GLB Fallback across all 6 combinations
        val fallbackVm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createMissingGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        currentVm.value = fallbackVm
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) { fallbackVm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Error }

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("muscle_map_mode_switch", maxWidthPx, scrollToParent = false)
            assertMinTouchTarget48dp("muscle_map_mode_2d", currentDensity)
            assertMinTouchTarget48dp("muscle_map_mode_3d", currentDensity)
            assertStrictTextLayout("muscle_3d_fallback_message", maxWidthPx, scrollToParent = false)
        }
    }

    @Test
    fun `Check D - ExerciseDetail 3D Ready with caption and Fallback pass strict layout matrix across 320dp, fontScales 1_0 1_3 2_0, Light and Dark`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        val currentCombo = mutableStateOf(combos.first())
        val currentVm = mutableStateOf<ExerciseDetailViewModel?>(null)
        val fakeViewport = FakeViewportRecorder()
        var currentDensity = Density(1f, 1f)
        var maxWidthPx = 320f
        var screenHeightPx = 640f

        composeRule.setContent {
            val (fontScale, themeMode) = currentCombo.value
            val base = LocalDensity.current
            val scaled = Density(base.density, fontScale)
            currentDensity = scaled
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            screenHeightPx = with(scaled) { 640.dp.toPx() }

            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp).height(640.dp)) {
                        currentVm.value?.let { vm ->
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

        // 1. Test 3D Ready + tapped mesh caption across all 6 combinations
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val readyVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:pull_up")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        currentVm.value = readyVm
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            val s = readyVm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.runOnUiThread { readyVm.on3dMeshPicked(0) } // Long head of biceps brachii.l (Biceps)
        composeRule.waitForIdle()

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            // Condition 4: fixed viewport height strictly smaller than screen height
            val containerBounds = composeRule.onNodeWithTag("exercise_detail_muscle_3d_container")
                .performScrollTo()
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
            assertTrue(
                "Condition 4: ExerciseDetail 3D container (${containerBounds.height}px) must not fill screen (${screenHeightPx}px) at $combo",
                containerBounds.height < screenHeightPx * 0.6f
            )

            assertStrictTextLayout("exercise_detail_3d_caption", maxWidthPx)
            assertStrictTextLayout("exercise_detail_3d_hint", maxWidthPx)
            assertStrictTextLayout("exercise_muscles_legend", maxWidthPx)
            assertStrictTextLayout("muscle_map_mode_switch", maxWidthPx)
            assertMinTouchTarget48dp("muscle_map_mode_2d", currentDensity)
            assertMinTouchTarget48dp("muscle_map_mode_3d", currentDensity)
        }

        // 2. Test 3D Missing-GLB Fallback across all 6 combinations
        val fallbackVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:bench_press")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createMissingGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        currentVm.value = fallbackVm
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            val s = fallbackVm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Error
        }

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("muscle_3d_fallback_message", maxWidthPx)
            assertStrictTextLayout("exercise_muscles_legend", maxWidthPx)
            assertStrictTextLayout("muscle_map_mode_switch", maxWidthPx)
            assertMinTouchTarget48dp("muscle_map_mode_2d", currentDensity)
            assertMinTouchTarget48dp("muscle_map_mode_3d", currentDensity)
        }
    }
}
