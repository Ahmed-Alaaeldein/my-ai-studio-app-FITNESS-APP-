package com.example.workouts.ui.bodymap

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dLayerPeeling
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
import com.example.workouts.domain.BodyFigureParseResult
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.normalizeMuscleToRegion
import com.example.workouts.domain.parseBodyFigure
import com.example.workouts.domain.regionsOf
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
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 9H test suite for the 3D-only [MuscleRegion.HIP_FLEXORS] region:
 * - Check B: alias normalization (case & whitespace insensitive) + 2D non-tappable / no-highlight safety
 * - Check C + Addition 2: Workouts 3D tap-to-filter on HIP_FLEXORS + switching 3D -> 2D preserves chip & list
 * - Check D: multi-covering layer peeling (HIP_FLEXORS -> ABS + OBLIQUES) pure + UI restore
 * - Check F: strict Phase 10E layout matrix for multi-region "Peeled: Abs, Obliques" row (320dp x 1.0/1.3/2.0 x Light/Dark)
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase9HHipFlexorsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    // Exact glTF node names from the updated 18-region muscle3d_mesh_map.json
    private val testGlbNodeNames = listOf(
        "Rectus abdominis muscle.l",                     // 0 -> ABS
        "Rectus abdominis muscle.r",                     // 1 -> ABS
        "External abdominal oblique muscle.l",           // 2 -> OBLIQUES
        "External abdominal oblique muscle.r",           // 3 -> OBLIQUES
        "Iliacus muscle.l",                              // 4 -> HIP_FLEXORS
        "Psoas major.r",                                 // 5 -> HIP_FLEXORS
        "Sartorius muscle.l",                            // 6 -> HIP_FLEXORS
        "Clavicular head of pectoralis major muscle.l",  // 7 -> CHEST
        "Abductor hallucis.l"                            // 8 -> unmapped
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
                    .testTag("fake_9h_3d_viewport")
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
                    key = "pack_a:hanging_leg_raise",
                    source = "pack_a",
                    sourceId = "hanging_leg_raise",
                    name = "Hanging Leg Raise",
                    nameSearch = "hanging leg raise",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = "waist",
                    force = "pull",
                    mechanic = "compound",
                    instructions = """["Hang from bar and raise legs smoothly."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "pack_a:psoas_march",
                    source = "pack_a",
                    sourceId = "psoas_march",
                    name = "Banded Psoas March",
                    nameSearch = "banded psoas march",
                    equipment = "bands",
                    equipmentRaw = "bands",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "hips",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = """["Drive one knee upward against band resistance."]""",
                    mediaType = "NONE"
                ),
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
                    instructions = """["Press barbell up cleanly."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("pack_a:hanging_leg_raise", "hip flexors", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:psoas_march", "psoas", "PRIMARY"),
                ExerciseMuscleEntity("pack_a:bench_press", "chest", "PRIMARY")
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
        scrollToParent: Boolean = true
    ) {
        val interaction = composeRule.onNodeWithTag(parentTag)
        if (scrollToParent) {
            interaction.performScrollTo()
        }
        val parentNode = interaction.assertIsDisplayed().fetchSemanticsNode()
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
            assertTrue("Expected TextLayoutResult", layouts.isNotEmpty())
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
    // CHECK B + ADDITION 1: Aliases (case/whitespace) & 2D non-tappable safety
    // -------------------------------------------------------------------------

    @Test
    fun `Check B Addition 1 - all HIP_FLEXORS aliases normalize case- and whitespace-insensitively`() {
        val cases = listOf(
            "hip flexors",
            "  Hip Flexors  ",
            "HIP FLEXORS",
            "hip flexor",
            "  Hip Flexor\t",
            "HIP FLEXOR",
            "psoas",
            " Psoas ",
            "PSOAS",
            "iliacus",
            "\nIliacus  ",
            "ILIACUS"
        )
        for (raw in cases) {
            assertEquals("Expected '$raw' -> HIP_FLEXORS", MuscleRegion.HIP_FLEXORS, normalizeMuscleToRegion(raw))
        }

        val resolved = regionsOf(
            primary = listOf("  Hip Flexor "),
            secondary = listOf("PSOAS", "abs")
        )
        assertEquals(setOf(MuscleRegion.HIP_FLEXORS), resolved.primary)
        assertEquals(setOf(MuscleRegion.ABS), resolved.secondary)
    }

    @Test
    fun `Check B - HIP_FLEXORS has no 2D shape, never appears in 2D prepared regions, and 2D Exercise Detail renders safely`() {
        assertTrue(MuscleRegion.HIP_FLEXORS.slugs.isEmpty())
        assertNull(MuscleRegion.fromSlug("hip-flexors"))
        assertNull(MuscleRegion.fromSlug("hip_flexors"))
        assertNull(MuscleRegion.fromSlug("hip flexors"))

        val context = RuntimeEnvironment.getApplication()
        for (gender in FigureGender.entries) {
            for (side in FigureSide.entries) {
                val json = requireNotNull(loadFigureAsset(context, gender, side))
                val parsed = parseBodyFigure(json) as BodyFigureParseResult.Success
                val prepared = prepareFigure(parsed.figure)
                assertFalse(
                    "HIP_FLEXORS must never be a tappable 2D region in $gender/$side",
                    prepared.preparedRegions.any { it.muscleRegion == MuscleRegion.HIP_FLEXORS }
                )
            }
        }

        // 2D Exercise Detail for a HIP_FLEXORS-only exercise renders without crash and shows text
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_2D)
        val vm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:hanging_leg_raise")),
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
                    viewportFactory = FakeViewportRecorder()
                )
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value is ExerciseDetailUiState.Success &&
                composeRule.onAllNodesWithTag("exercise_trained_muscles_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        val success = vm.uiState.value as ExerciseDetailUiState.Success
        assertEquals(setOf(MuscleRegion.HIP_FLEXORS), success.primaryRegions)
        composeRule.onNodeWithTag("exercise_trained_muscles_card").performScrollTo().assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // CHECK D: Pure Multi-Covering Layer Peeling (HIP_FLEXORS -> ABS + OBLIQUES)
    // -------------------------------------------------------------------------

    @Test
    fun `Check D - HIP_FLEXORS peels ABS and OBLIQUES unless each covering region is itself targeted`() {
        assertEquals(
            setOf(MuscleRegion.ABS, MuscleRegion.OBLIQUES),
            Muscle3dLayerPeeling.autoPeeledRegions(primaryRegions = setOf(MuscleRegion.HIP_FLEXORS))
        )
        assertEquals(
            setOf(MuscleRegion.ABS, MuscleRegion.OBLIQUES),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.CHEST),
                secondaryRegions = setOf(MuscleRegion.HIP_FLEXORS)
            )
        )
        // ABS targeted too -> only OBLIQUES peeled
        assertEquals(
            setOf(MuscleRegion.OBLIQUES),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.HIP_FLEXORS),
                secondaryRegions = setOf(MuscleRegion.ABS)
            )
        )
        // OBLIQUES targeted too -> only ABS peeled
        assertEquals(
            setOf(MuscleRegion.ABS),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.HIP_FLEXORS, MuscleRegion.OBLIQUES)
            )
        )
        // Both ABS and OBLIQUES targeted -> nothing peeled
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.HIP_FLEXORS, MuscleRegion.ABS),
                secondaryRegions = setOf(MuscleRegion.OBLIQUES)
            )
        )
        // Existing ABS-only rule still peels OBLIQUES only
        assertEquals(
            setOf(MuscleRegion.OBLIQUES),
            Muscle3dLayerPeeling.autoPeeledRegions(primaryRegions = setOf(MuscleRegion.ABS))
        )
    }

    // -------------------------------------------------------------------------
    // CHECK C + CHECK D + ADDITION 2: Workouts 3D tap HIP_FLEXORS -> peel ABS+OBLIQUES -> switch 3D to 2D
    // -------------------------------------------------------------------------

    @Test
    fun `Check C D Addition 2 - Workouts 3D tap HIP_FLEXORS filters library, peels ABS and OBLIQUES, and switching to 2D keeps chip and list without crashing`() {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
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
        assertEquals(3, vm.uiState.value.exercises.size)

        // Tap node 4 ("Iliacus muscle.l" -> HIP_FLEXORS) in 3D
        composeRule.runOnUiThread { vm.on3dMeshPicked(4) }
        composeRule.waitForIdle()

        assertEquals(MuscleRegion.HIP_FLEXORS, vm.uiState.value.selectedRegion)
        assertEquals(
            setOf("pack_a:hanging_leg_raise", "pack_a:psoas_march"),
            vm.uiState.value.exercises.map { it.key }.toSet()
        )

        // Style resolver highlights all 3 HIP_FLEXORS nodes (4, 5, 6) as SELECTED
        val mode = fakeViewport.lastState?.renderMode as? Muscle3dRenderMode.RegionStyled
        assertNotNull(mode)
        assertEquals(Muscle3dMeshStyle.SELECTED, mode!!.nodeStyles[4])
        assertEquals(Muscle3dMeshStyle.SELECTED, mode.nodeStyles[5])
        assertEquals(Muscle3dMeshStyle.SELECTED, mode.nodeStyles[6])

        // Multi-covering peel: ABS (0,1) and OBLIQUES (2,3) excluded; row shows "Peeled: Abs, Obliques"
        assertEquals(setOf(4, 5, 6, 7, 8), fakeViewport.lastState?.visibleNodeIndices)
        composeRule.onNodeWithTag("workouts_3d_peel_label")
            .assertIsDisplayed()
            .assertTextContains("Abs, Obliques", substring = true)
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsOn()

        // Toggle peel OFF -> restores both ABS and OBLIQUES
        composeRule.onNodeWithTag("workouts_3d_peel_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workouts_3d_peel_switch").assertIsOff()
        assertEquals((0..8).toSet(), fakeViewport.lastState?.visibleNodeIndices)

        // Addition 2: Switch 3D -> 2D while HIP_FLEXORS is selected -> no crash, chip shows "Hip Flexors", filtered list preserved
        composeRule.onNodeWithTag("muscle_map_mode_2d").performClick()
        composeRule.waitForIdle()

        assertEquals(MuscleMapDisplayMode.MODE_2D, vm.uiState.value.muscleMapDisplayMode)
        assertEquals(MuscleRegion.HIP_FLEXORS, vm.uiState.value.selectedRegion)
        assertEquals(
            setOf("pack_a:hanging_leg_raise", "pack_a:psoas_march"),
            vm.uiState.value.exercises.map { it.key }.toSet()
        )
        composeRule.onNodeWithTag("muscle_map_figure").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_selected_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Hip Flexors", substring = true)
    }

    // -------------------------------------------------------------------------
    // CHECK F: Strict Phase 10E Layout Matrix for Multi-Region "Peeled: Abs, Obliques"
    // -------------------------------------------------------------------------

    @Test
    fun `Check F - Multi-region Peeled Abs Obliques row passes strict 320dp layout matrix in Workouts 3D and Exercise Detail 3D`() {
        val combos = listOf(
            1.0f to ThemeMode.LIGHT,
            1.0f to ThemeMode.DARK,
            1.3f to ThemeMode.LIGHT,
            1.3f to ThemeMode.DARK,
            2.0f to ThemeMode.LIGHT,
            2.0f to ThemeMode.DARK
        )

        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val workoutsVm = WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )
        val detailVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "pack_a:hanging_leg_raise")),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = createValidGlbSource(),
            meshMapProvider = createSharedMeshMapProvider(),
            ioDispatcher = Dispatchers.Unconfined
        )

        val currentCombo = mutableStateOf(combos.first())
        val showDetail = mutableStateOf(false)
        var currentDensity = Density(1f, 1f)
        var maxWidthPx = 320f
        val fakeViewport = FakeViewportRecorder()

        composeRule.setContent {
            val (fontScale, themeMode) = currentCombo.value
            val base = LocalDensity.current
            val scaled = Density(base.density, fontScale)
            currentDensity = scaled
            maxWidthPx = with(scaled) { 320.dp.toPx() }

            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                        if (showDetail.value) {
                            ExerciseDetailScreen(
                                viewModel = detailVm,
                                onNavigateBack = {},
                                viewportFactory = fakeViewport
                            )
                        } else {
                            WorkoutsScreen(
                                viewModel = workoutsVm,
                                onExerciseClick = {},
                                viewportFactory = fakeViewport
                            )
                        }
                    }
                }
            }
        }

        // 1. Workouts 3D with HIP_FLEXORS selected -> "Peeled: Abs, Obliques" + "Hip Flexors" chip
        composeRule.waitUntil(3_000L) { workoutsVm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready }
        composeRule.runOnUiThread { workoutsVm.selectRegion(MuscleRegion.HIP_FLEXORS) }
        composeRule.waitForIdle()

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("workouts_3d_peel_row", maxWidthPx, scrollToParent = true)
            assertMinTouchTarget48dp("workouts_3d_peel_switch", currentDensity, scrollToNode = true)
            assertStrictTextLayout("muscle_map_selected_chip", maxWidthPx, scrollToParent = true)
        }

        // 2. Exercise Detail 3D for HIP_FLEXORS exercise -> "Peeled: Abs, Obliques"
        composeRule.runOnUiThread { showDetail.value = true }
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            val s = detailVm.uiState.value as? ExerciseDetailUiState.Success
            s != null &&
                s.muscle3dBundleState is Muscle3dBundleState.Ready &&
                composeRule.onAllNodesWithTag("exercise_detail_3d_peel_row").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(setOf(4, 5, 6, 7, 8), fakeViewport.lastState?.visibleNodeIndices)

        for (combo in combos) {
            currentCombo.value = combo
            composeRule.waitForIdle()

            assertStrictTextLayout("exercise_detail_3d_peel_row", maxWidthPx)
            assertMinTouchTarget48dp("exercise_detail_3d_peel_switch", currentDensity, scrollToNode = true)
        }
    }
}
