package com.example.workouts.ui.bodymap

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import com.example.muscle3d.domain.ANATOMY_GROUP_INITIAL_CAP
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.MemorySnapshotProvider
import com.example.muscle3d.domain.Muscle3dAnatomyNames
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.ui.Muscle3dLabScreen
import com.example.muscle3d.ui.Muscle3dLabUiState
import com.example.muscle3d.ui.Muscle3dLabViewModel
import com.example.muscle3d.ui.Muscle3dRenderMode
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.ThemeMode
import com.example.ui.theme.Muscle3dPrimaryColor
import com.example.ui.theme.Muscle3dSecondaryColor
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 9G end-to-end UI, behavior, and strict Phase 10E layout matrix tests covering:
 * - Workouts 3D layer peeling (Condition 1: ABS peels OBLIQUES, restore switch, ABS -> CHEST -> ABS)
 * - Exercise Detail 3D layer peeling + tapped SELECTED highlight (Condition 3) + legend palette
 * - Workouts 3D & Exercise Detail 3D region-level Isolate / Hide / Show all (in-memory only)
 * - Exercise Detail expandable "Muscles in this group" with 8-name cap + "Show N more" (Condition 4)
 * - 3D Lab debug-only collapsible 17-region coverage table (Condition 2)
 * - Strict Phase 10E layout matrix at 320 dp x fontScale 1.0 / 1.3 / 2.0 x Light / Dark
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase9GPolishBatchUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    // Exact glTF node names from app/src/main/assets/models/muscle3d_mesh_map.json
    private val testGlbNodeNames = listOf(
        "Rectus abdominis muscle.l",                     // 0 -> ABS
        "Rectus abdominis muscle.r",                     // 1 -> ABS
        "External abdominal oblique muscle.l",           // 2 -> OBLIQUES
        "External abdominal oblique muscle.r",           // 3 -> OBLIQUES
        "Clavicular head of pectoralis major muscle.l",  // 4 -> CHEST
        "Long head of biceps brachii.l",                 // 5 -> BICEPS
        "Brachioradialis muscle.l",                      // 6 -> FOREARM
        "Abductor hallucis.l"                            // 7 -> unmapped
    )

    private class FakeViewportRecorder : Muscle3dViewportFactory {
        var lastState: Muscle3dViewportState? = null
        var lastCallbacks: Muscle3dViewportCallbacks? = null

        @androidx.compose.runtime.Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            lastState = state
            lastCallbacks = callbacks
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("fake_9g_3d_viewport")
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
                    instructions = """["Curl ribs toward pelvis."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:russian_twist",
                    source = "pack_a",
                    sourceId = "russian_twist",
                    name = "Russian Twist",
                    nameSearch = "russian twist",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "waist",
                    force = "pull",
                    mechanic = "compound",
                    instructions = """["Rotate torso side to side."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:wrist_curl",
                    source = "pack_a",
                    sourceId = "wrist_curl",
                    name = "Barbell Wrist Curl",
                    nameSearch = "barbell wrist curl",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "lower arms",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = """["Curl wrists upward smoothly."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:unlabeled_stretch",
                    source = "pack_a",
                    sourceId = "unlabeled_stretch",
                    name = "General Stretch",
                    nameSearch = "general stretch",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "stretching",
                    level = "beginner",
                    bodyPart = "full body",
                    force = null,
                    mechanic = null,
                    instructions = """["Stretch gently."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                // Crunch: ABS primary + FOREARM secondary (exercises both layer peel and >8 cap anatomy)
                ExerciseMuscleEntity("pack_a:crunch", "abdominals", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:crunch", "forearms", "SECONDARY"),
                // Russian twist: ABS + OBLIQUES (must NOT auto-peel OBLIQUES)
                ExerciseMuscleEntity("pack_a:russian_twist", "abdominals", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:russian_twist", "obliques", "SECONDARY"),
                // Wrist curl: FOREARM primary (> 8 anatomical muscles)
                ExerciseMuscleEntity("pack_a:wrist_curl", "forearms", "PRIMARY")
            )
        )
    }

    private fun createValidGlbSource(): GlbAssetSource {
        val bytes = Muscle3dMeshMapTest.buildSyntheticGlb(testGlbNodeNames)
        return object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(bytes)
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
        scrollToParent: Boolean = true,
        requireDisplayed: Boolean = true
    ) {
        val interaction = composeRule.onNodeWithTag(parentTag)
        if (scrollToParent) {
            interaction.performScrollTo()
        }
        val parentNode = if (requireDisplayed) {
            interaction.assertIsDisplayed().fetchSemanticsNode()
        } else {
            interaction.fetchSemanticsNode()
        }
        val parentRect = parentNode.boundsInRoot
        assertTrue("Expected $parentTag left >= 0, was ${parentRect.left}", parentRect.left >= -1f)
        assertTrue(
            "Expected $parentTag right (${parentRect.right}) <= $maxWidthPx",
            parentRect.right <= maxWidthPx + 1f
        )

        val textNodes = composeRule.onAllNodes(
            (hasTestTag(parentTag) or hasAnyAncestor(hasTestTag(parentTag))) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue("Expected text nodes for $parentTag", textNodes.isNotEmpty())

        textNodes.forEach { semanticsNode ->
            val nodeRect = semanticsNode.boundsInRoot
            assertTrue(
                "Text node left (${nodeRect.left}) outside parent $parentTag (${parentRect.left})",
                nodeRect.left >= parentRect.left - 1.5f
            )
            assertTrue(
                "Text node right (${nodeRect.right}) outside parent $parentTag (${parentRect.right})",
                nodeRect.right <= parentRect.right + 1.5f
            )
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

    private fun assertMinTouchTarget48dp(
        tag: String,
        density: Density,
        scrollToNode: Boolean = false
    ) {
        val interaction = composeRule.onNodeWithTag(tag)
        if (scrollToNode) {
            interaction.performScrollTo()
        }
        val node = interaction.assertIsDisplayed().fetchSemanticsNode()
        val minPx = with(density) { 48.dp.toPx() }
        val touchBounds = node.touchBoundsInRoot
        assertTrue(
            "Expected $tag touch height (${touchBounds.height}px) >= 48dp (${minPx}px)",
            touchBounds.height >= minPx - 1f
        )
        assertTrue(
            "Expected $tag touch width (${touchBounds.width}px) >= 48dp (${minPx}px)",
            touchBounds.width >= minPx - 1f
        )
    }

    // -------------------------------------------------------------------------
    // CONDITION 1 + CHECK B + CHECK C: Workouts 3D Layer Peeling & Region Visibility
    // -------------------------------------------------------------------------

    @Test
    fun `Check B and C - Workouts 3D peels OBLIQUES on ABS, restores on toggle, resets on ABS to CHEST, and supports Isolate Hide Show all in-memory`() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val keysBefore = prefs.all.keys.toSet()

        val fakeViewport = FakeViewportRecorder()
        val vm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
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

        composeRule.waitUntil(3_000L) { vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }
        composeRule.waitForIdle()

        // No region selected initially -> no peel row, no visibility controls, all 8 nodes visible
        assertEquals(0, composeRule.onAllNodesWithTag("workouts_3d_peel_row").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("workouts_3d_visibility_controls").fetchSemanticsNodes().size)
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Select ABS -> OBLIQUES (nodes 2 & 3) are auto-peeled, peel row & checked switch appear
        composeRule.runOnUiThread { vm.selectRegion(MuscleRegion.ABS) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_3d_peel_row").assertIsDisplayed()
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsDisplayed().assertIsOn()
        assertEquals(setOf(0, 1, 4, 5, 6, 7), fakeViewport.lastState?.visibleNodeIndices)

        // Toggle restore switch OFF -> OBLIQUES (nodes 2 & 3) restored
        composeRule.onNodeWithTag("workouts_3d_peel_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsOff()
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Change region ABS -> CHEST -> peel row disappears, OBLIQUES remains visible
        composeRule.runOnUiThread { vm.selectRegion(MuscleRegion.CHEST) }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("workouts_3d_peel_row").fetchSemanticsNodes().size)
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Switch back CHEST -> ABS -> auto-peel re-applies cleanly
        composeRule.runOnUiThread { vm.selectRegion(MuscleRegion.ABS) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsOn()
        assertEquals(setOf(0, 1, 4, 5, 6, 7), fakeViewport.lastState?.visibleNodeIndices)

        // Region-level Isolate on ABS -> only ABS nodes (0, 1) visible
        composeRule.onNodeWithTag("workouts_3d_action_isolate").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(0, 1), fakeViewport.lastState?.visibleNodeIndices)

        // Hide ABS -> ABS (0, 1) and peeled OBLIQUES (2, 3) excluded
        composeRule.onNodeWithTag("workouts_3d_action_hide").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(4, 5, 6, 7), fakeViewport.lastState?.visibleNodeIndices)

        // Show all -> restores ALL muscles including peeled OBLIQUES and toggles peel switch off
        composeRule.onNodeWithTag("workouts_3d_action_show_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsOff()
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Zero new SharedPreferences keys persisted
        assertEquals(keysBefore, prefs.all.keys.toSet())
    }

    // -------------------------------------------------------------------------
    // CONDITION 3 + CHECK B + CHECK C: Exercise Detail 3D Peel, SELECTED Style, Isolate/Hide/Show All
    // -------------------------------------------------------------------------

    @Test
    fun `Check B and C - Exercise Detail 3D peels OBLIQUES on ABS-only exercise, styles tapped region SELECTED, and supports Isolate Hide Show all`() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val keysBefore = prefs.all.keys.toSet()

        val fakeViewport = FakeViewportRecorder()
        val vm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:crunch")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                ExerciseDetailScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        // Palette check: PRIMARY and SECONDARY match single-source Color.kt tokens
        val initialMode = fakeViewport.lastState?.renderMode as? Muscle3dRenderMode.RegionStyled
        assertNotNull(initialMode)
        assertEquals(Muscle3dPrimaryColor.toArgb(), initialMode!!.palette.primaryArgb)
        assertEquals(Muscle3dSecondaryColor.toArgb(), initialMode.palette.secondaryArgb)

        // Crunch targets ABS primary + FOREARM secondary (no OBLIQUES) -> OBLIQUES (2, 3) auto-peeled
        composeRule.onNodeWithTag("exercise_detail_3d_peel_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_detail_3d_peel_switch").assertIsOn()
        assertEquals(setOf(0, 1, 4, 5, 6, 7), fakeViewport.lastState?.visibleNodeIndices)

        // Restore OBLIQUES via switch
        composeRule.onNodeWithTag("exercise_detail_3d_peel_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_detail_3d_peel_switch").assertIsOff()
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Before tapping a mesh, region visibility controls are not shown
        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_3d_visibility_controls").fetchSemanticsNodes().size)

        // Condition 3: tap CHEST node (index 4) -> CHEST must be styled SELECTED so Isolate/Hide act on a highlighted region
        composeRule.runOnUiThread { vm.on3dMeshPicked(4) }
        composeRule.waitForIdle()
        val modeAfterTap = fakeViewport.lastState?.renderMode as? Muscle3dRenderMode.RegionStyled
        assertNotNull(modeAfterTap)
        val stylesAfterTap = modeAfterTap!!.nodeStyles
        assertEquals(Muscle3dMeshStyle.SELECTED, stylesAfterTap[4])
        assertEquals(Muscle3dMeshStyle.PRIMARY, stylesAfterTap[0])
        assertEquals(Muscle3dMeshStyle.SECONDARY, stylesAfterTap[6])

        // Isolate CHEST -> only node 4 visible
        composeRule.onNodeWithTag("exercise_detail_3d_action_isolate").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(4), fakeViewport.lastState?.visibleNodeIndices)

        // Hide CHEST -> all except node 4 visible
        composeRule.onNodeWithTag("exercise_detail_3d_action_hide").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(0, 1, 2, 3, 5, 6, 7), fakeViewport.lastState?.visibleNodeIndices)

        // Show all -> restores all 8 nodes
        composeRule.onNodeWithTag("exercise_detail_3d_action_show_all").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Zero new SharedPreferences keys persisted
        assertEquals(keysBefore, prefs.all.keys.toSet())
    }

    @Test
    fun `Check B - Exercise Detail 3D does not peel OBLIQUES when exercise also targets OBLIQUES`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val fakeViewport = FakeViewportRecorder()
        val vm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:russian_twist")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ExerciseDetailScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_3d_peel_row").fetchSemanticsNodes().size)
        assertEquals((0..7).toSet(), fakeViewport.lastState?.visibleNodeIndices)
    }

    // -------------------------------------------------------------------------
    // CONDITION 4 + CHECK D: Expandable "Muscles in this group" with 8-name cap
    // -------------------------------------------------------------------------

    @Test
    fun `Check D - Exercise Detail anatomy group starts collapsed, caps each region at 8 names, and expands via Show N more`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_2D)
        val meshMapProvider = createSharedMeshMapProvider()
        val vm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:wrist_curl")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = Dispatchers.Unconfined
        )

        var currentDensity = Density(1f, 1f)
        composeRule.setContent {
            currentDensity = LocalDensity.current
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ExerciseDetailScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    viewportFactory = FakeViewportRecorder()
                )
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.anatomyGroups.isNotEmpty()
        }
        composeRule.waitForIdle()

        val successState = vm.uiState.value as ExerciseDetailUiState.Success
        val forearmGroup = successState.anatomyGroups.first { it.region == MuscleRegion.FOREARM }
        assertTrue(
            "FOREARM must have > $ANATOMY_GROUP_INITIAL_CAP names for Condition 4 test",
            forearmGroup.names.size > ANATOMY_GROUP_INITIAL_CAP
        )

        // Collapsed by default
        composeRule.onNodeWithTag("exercise_detail_anatomy_section").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("exercise_detail_anatomy_content").fetchSemanticsNodes().size)

        // Expand section
        composeRule.onNodeWithTag("exercise_detail_anatomy_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_detail_anatomy_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_detail_anatomy_group_FOREARM").performScrollTo().assertIsDisplayed()

        // Initially capped at 8 names -> Show N more button visible with >= 48 dp target
        assertMinTouchTarget48dp("exercise_detail_anatomy_show_more_FOREARM", currentDensity, scrollToNode = true)
        val cappedNode = composeRule.onNodeWithTag("exercise_detail_anatomy_group_FOREARM").fetchSemanticsNode()
        val cappedText = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("exercise_detail_anatomy_group_FOREARM")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().joinToString("\n") { it.config[SemanticsProperties.Text].joinToString("") }
        assertTrue("First name should appear when capped", cappedText.contains(forearmGroup.names.first()))
        assertFalse(
            "Last name beyond 8-name cap should not appear before clicking Show N more",
            cappedText.contains(forearmGroup.names.last())
        )
        assertNotNull(cappedNode)

        // Click "Show N more" -> all names shown, button switches to "Show fewer"
        composeRule.onNodeWithTag("exercise_detail_anatomy_show_more_FOREARM").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertMinTouchTarget48dp("exercise_detail_anatomy_show_less_FOREARM", currentDensity, scrollToNode = true)
        val expandedText = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("exercise_detail_anatomy_group_FOREARM")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().joinToString("\n") { it.config[SemanticsProperties.Text].joinToString("") }
        assertTrue("Last name must appear after expanding Show N more", expandedText.contains(forearmGroup.names.last()))
    }

    // -------------------------------------------------------------------------
    // CONDITION 2 + CHECK E: 3D Lab Debug-Only Collapsible Coverage Table
    // -------------------------------------------------------------------------

    @Test
    fun `Check E - 3D Lab shows collapsible 17-region coverage table in debug builds and hides it when isDebugBuild is false`() {
        val fakeMemory = object : MemorySnapshotProvider {
            override fun currentAllocatedBytes(): Long = 10_000_000L
        }
        val debugVm = Muscle3dLabViewModel(
            assetSource = createValidGlbSource(),
            memorySnapshotProvider = fakeMemory,
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 100L },
            exerciseRepository = exerciseRepository,
            isDebugBuild = true
        )
        val releaseVm = Muscle3dLabViewModel(
            assetSource = createValidGlbSource(),
            memorySnapshotProvider = fakeMemory,
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 100L },
            exerciseRepository = exerciseRepository,
            isDebugBuild = false
        )

        val currentVm = mutableStateOf(debugVm)
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                androidx.compose.runtime.key(currentVm.value) {
                    Muscle3dLabScreen(
                        viewModel = currentVm.value,
                        onNavigateBack = {},
                        viewportFactory = FakeViewportRecorder()
                    )
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = debugVm.uiState.value as? Muscle3dLabUiState.Ready
            s != null && s.coverageReport != null
        }
        composeRule.waitForIdle()

        val report = (debugVm.uiState.value as Muscle3dLabUiState.Ready).coverageReport!!
        assertEquals(4, report.totalExercises)
        assertEquals(1, report.exercisesWithoutMuscleData)
        assertEquals(18, report.rows.size)

        // Card visible and collapsed by default
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("debug_coverage")
        composeRule.onNodeWithTag("muscle_3d_coverage_card").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_coverage_table").fetchSemanticsNodes().size)

        // Expand table -> all 17 MuscleRegion rows composed
        composeRule.onNodeWithTag("muscle_3d_coverage_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_coverage_table").assertExists()
        for (region in MuscleRegion.entries) {
            composeRule.onNodeWithTag("muscle_3d_coverage_row_${region.name}").assertExists()
        }

        // Switch to non-debug ViewModel -> coverage card completely hidden
        composeRule.runOnUiThread { currentVm.value = releaseVm }
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) { releaseVm.uiState.value is Muscle3dLabUiState.Ready }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_coverage_card").fetchSemanticsNodes().size)
    }

    // -------------------------------------------------------------------------
    // CHECK F: Strict Phase 10E Layout Matrix (320 dp x 1.0/1.3/2.0 x Light/Dark)
    // -------------------------------------------------------------------------

    @Test
    fun `Check F - Workouts 3D peel row and region visibility controls pass strict 320dp layout matrix`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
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
                    Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                        WorkoutsScreen(
                            viewModel = vm,
                            onExerciseClick = {},
                            viewportFactory = FakeViewportRecorder()
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) { vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }
        composeRule.runOnUiThread { vm.selectRegion(MuscleRegion.ABS) }
        composeRule.waitForIdle()

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("workouts_3d_peel_row", maxWidthPx, scrollToParent = false)
            assertMinTouchTarget48dp("workouts_3d_peel_switch", currentDensity)
            assertStrictTextLayout("workouts_3d_visibility_controls", maxWidthPx, scrollToParent = false)
            assertMinTouchTarget48dp("workouts_3d_action_isolate", currentDensity)
            assertMinTouchTarget48dp("workouts_3d_action_hide", currentDensity)
            assertMinTouchTarget48dp("workouts_3d_action_show_all", currentDensity)
        }
    }

    @Test
    fun `Check F - Exercise Detail 3D peel, visibility controls, and expanded anatomy group with Show N more pass strict 320dp layout matrix`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:crunch")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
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
                    Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                        ExerciseDetailScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            viewportFactory = FakeViewportRecorder()
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? ExerciseDetailUiState.Success
            s != null && s.muscle3dBundleState is Muscle3dBundleState.Ready && s.anatomyGroups.isNotEmpty()
        }
        composeRule.runOnUiThread { vm.on3dMeshPicked(4) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_detail_anatomy_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("exercise_detail_3d_peel_row", maxWidthPx)
            assertMinTouchTarget48dp("exercise_detail_3d_peel_switch", currentDensity, scrollToNode = true)
            assertStrictTextLayout("exercise_detail_3d_visibility_controls", maxWidthPx)
            assertMinTouchTarget48dp("exercise_detail_3d_action_isolate", currentDensity, scrollToNode = true)
            assertMinTouchTarget48dp("exercise_detail_3d_action_hide", currentDensity, scrollToNode = true)
            assertMinTouchTarget48dp("exercise_detail_3d_action_show_all", currentDensity, scrollToNode = true)
            assertStrictTextLayout("exercise_muscles_legend", maxWidthPx)

            assertStrictTextLayout("exercise_detail_anatomy_toggle", maxWidthPx)
            assertMinTouchTarget48dp("exercise_detail_anatomy_toggle", currentDensity, scrollToNode = true)
            assertStrictTextLayout("exercise_detail_anatomy_note", maxWidthPx)
            assertStrictTextLayout("exercise_detail_anatomy_group_ABS", maxWidthPx)
            assertStrictTextLayout("exercise_detail_anatomy_group_FOREARM", maxWidthPx)
            assertStrictTextLayout("exercise_detail_anatomy_show_more_FOREARM", maxWidthPx)
            assertMinTouchTarget48dp("exercise_detail_anatomy_show_more_FOREARM", currentDensity, scrollToNode = true)
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h3200dp")
    fun `Check F - 3D Lab expanded debug coverage table passes strict 320dp layout matrix`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        val fakeMemory = object : MemorySnapshotProvider {
            override fun currentAllocatedBytes(): Long = 10_000_000L
        }
        val vm = Muscle3dLabViewModel(
            assetSource = createValidGlbSource(),
            memorySnapshotProvider = fakeMemory,
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 100L },
            exerciseRepository = exerciseRepository,
            isDebugBuild = true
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
                    Box(modifier = Modifier.width(320.dp).height(3000.dp)) {
                        Muscle3dLabScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            viewportFactory = FakeViewportRecorder()
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            val s = vm.uiState.value as? Muscle3dLabUiState.Ready
            s != null && s.coverageReport != null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("debug_coverage")
        composeRule.onNodeWithTag("muscle_3d_coverage_toggle").performClick()
        composeRule.waitForIdle()

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("debug_coverage")
            assertStrictTextLayout("muscle_3d_coverage_toggle", maxWidthPx, scrollToParent = false)
            assertMinTouchTarget48dp("muscle_3d_coverage_toggle", currentDensity)
            for (region in MuscleRegion.entries) {
                assertStrictTextLayout(
                    parentTag = "muscle_3d_coverage_row_${region.name}",
                    maxWidthPx = maxWidthPx,
                    scrollToParent = false,
                    requireDisplayed = true
                )
            }
        }
    }
}
