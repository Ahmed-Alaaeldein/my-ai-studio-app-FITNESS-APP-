package com.example.workouts.ui

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.CachedSubmuscleMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapLoadResult
import com.example.muscle3d.domain.Muscle3dMeshMapSource
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.domain.SubmuscleMapLoadResult
import com.example.muscle3d.domain.SubmuscleMapParser
import com.example.muscle3d.domain.SubmuscleMapProvider
import com.example.muscle3d.domain.SubmuscleMapResult
import com.example.muscle3d.domain.SubmuscleMapSource
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailedMuscleDropdownUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var repo: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var submuscleMapProvider: SubmuscleMapProvider
    private lateinit var meshMapProvider: CachedMuscle3dMeshMapProvider
    private val showContent = mutableStateOf(true)
    private var contentMounted = false

    private val testGlbBytes: ByteArray by lazy {
        Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf(
                "(Abdominal part of pectoralis major muscle).l", // 0 -> PEC_STERNAL / CHEST
                "Long head of triceps brachii.l",                // 1 -> TRICEPS_BRACHII + TRICEPS_LONG_HEAD / TRICEPS
                "Piriformis muscle.l",                           // 2 -> HIP_ROTATORS_DEEP / GLUTEAL
                "Soleus muscle.l",                               // 3 -> SOLEUS / CALVES
                "External abdominal oblique muscle.l",           // 4 -> OBLIQUES / OBLIQUES
                "Long head of biceps brachii.l",                 // 5 -> BICEPS_BRACHII / BICEPS
                "Lateral head of deltoid.l"                      // 6 -> DELT_LATERAL / DELTOIDS
            )
        )
    }

    private fun buildInlineMeshMapJson(): String = """
        {
          "version": 1,
          "model": "test",
          "source": "inline",
          "note": "inline",
          "regions": {
            "CHEST": ["(Abdominal part of pectoralis major muscle).l"],
            "OBLIQUES": ["External abdominal oblique muscle.l"],
            "BICEPS": ["Long head of biceps brachii.l"],
            "TRICEPS": ["Long head of triceps brachii.l"],
            "DELTOIDS": ["Lateral head of deltoid.l"],
            "GLUTEAL": ["Piriformis muscle.l"],
            "CALVES": ["Soleus muscle.l"]
          },
          "unmapped": []
        }
    """.trimIndent()

    private fun buildInlineSubmuscleJson(): String = """
        {
          "version": 4,
          "scope": "dropdown-ui-fixture",
          "note": "inline UI fixture with 70-char labels",
          "groups": {
            "PEC_STERNAL": {
              "label": "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
              "meshes": ["(Abdominal part of pectoralis major muscle).l"]
            },
            "OBLIQUES": {
              "label": "Obliques",
              "meshes": ["External abdominal oblique muscle.l"]
            },
            "BICEPS_BRACHII": {
              "label": "Biceps brachii (both heads)",
              "meshes": ["Long head of biceps brachii.l"]
            },
            "TRICEPS_BRACHII": {
              "label": "Triceps brachii (all heads)",
              "meshes": ["Long head of triceps brachii.l"]
            },
            "TRICEPS_LONG_HEAD": {
              "label": "Triceps long head",
              "meshes": ["Long head of triceps brachii.l"]
            },
            "DELT_LATERAL": {
              "label": "Side deltoid",
              "meshes": ["Lateral head of deltoid.l"]
            },
            "HIP_ROTATORS_DEEP": {
              "label": "Deep hip rotators (piriformis, gemelli, obturators, quadratus femoris)",
              "meshes": ["Piriformis muscle.l"]
            },
            "SOLEUS": {
              "label": "Soleus",
              "meshes": ["Soleus muscle.l"]
            }
          },
          "exercises": {
            "GIFSET:101": { "p": ["PEC_STERNAL"], "s": [], "c": "high" },
            "GIFSET:102": { "p": ["OBLIQUES"], "s": [], "c": "high" },
            "GIFSET:103": { "p": ["BICEPS_BRACHII"], "s": [], "c": "high" },
            "GIFSET:104": { "p": ["TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"], "s": [], "c": "medium" },
            "GIFSET:105": { "p": ["DELT_LATERAL"], "s": [], "c": "high" },
            "GIFSET:106": { "p": ["HIP_ROTATORS_DEEP"], "s": [], "c": "medium" },
            "GIFSET:107": { "p": ["SOLEUS"], "s": [], "c": "high" }
          }
        }
    """.trimIndent()

    private class FakeViewportFactory : Muscle3dViewportFactory {
        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            Box(modifier = modifier.testTag("fake_dropdown_ui_viewport"))
        }
    }

    private fun fakeGlbSource(): GlbAssetSource = object : GlbAssetSource {
        override val assetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH
        override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(testGlbBytes)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)
        showContent.value = true
        contentMounted = false

        exerciseDb = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val noopReader = object : AssetPackReader {
            override fun listPackFolders(): List<String> = emptyList()
            override fun readManifest(folder: String): String? = null
            override fun openExercisesStream(folder: String): InputStream? = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean = false
        }
        repo = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        submuscleMapProvider = CachedSubmuscleMapProvider(
            source = object : SubmuscleMapSource {
                override val assetPath: String = "inline_ui_map"
                override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult =
                    SubmuscleMapLoadResult.Found(buildInlineSubmuscleJson())
            },
            ioDispatcher = testDispatcher
        )
        meshMapProvider = CachedMuscle3dMeshMapProvider(
            source = object : Muscle3dMeshMapSource {
                override val assetPath: String = "inline_ui_mesh_map"
                override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult =
                    Muscle3dMeshMapLoadResult.Found(buildInlineMeshMapJson())
            },
            ioDispatcher = testDispatcher
        )
        runBlocking { seedExercises() }
    }

    @After
    fun tearDown() {
        try {
            if (contentMounted) {
                composeRule.runOnIdle { showContent.value = false }
                composeRule.waitForIdle()
            }
        } finally {
            exerciseDb.close()
            Muscle3dSessionCoordinator.shared.activeSessionOrNull()?.let {
                it.destroy()
                Muscle3dSessionCoordinator.shared.deactivate(it)
            }
            Dispatchers.resetMain()
        }
    }

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(ExercisePackMetaEntity("GIFSET", 1, "GIF Pack", "GIF", "media", "gif"))
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity("GIFSET:101", "GIFSET", "101", "Chest Press", "chest press", "machine", "machine", null, null, "chest", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:102", "GIFSET", "102", "Side Bend", "side bend", "dumbbell", "dumbbell", null, null, "waist", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:103", "GIFSET", "103", "Biceps Curl", "biceps curl", "barbell", "barbell", null, null, "upper arms", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:104", "GIFSET", "104", "Triceps Extension", "triceps extension", "dumbbell", "dumbbell", null, null, "upper arms", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:105", "GIFSET", "105", "Lateral Raise", "lateral raise", "dumbbell", "dumbbell", null, null, "shoulders", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:106", "GIFSET", "106", "Clamshell", "clamshell", "bodyweight", "bodyweight", null, null, "glutes", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:107", "GIFSET", "107", "Seated Calf Raise", "seated calf raise", "machine", "machine", null, null, "lower legs", null, null, "[]", "NONE")
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("GIFSET:101", "chest", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:102", "obliques", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:103", "biceps", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:104", "triceps", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:105", "delts", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:106", "glutes", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:107", "calves", "PRIMARY")
            )
        )
    }

    private fun mountScreen(
        fontScale: Float,
        themeMode: ThemeMode,
        vm: WorkoutsViewModel
    ) {
        contentMounted = true
        val fakeViewport = FakeViewportFactory()
        composeRule.setContent {
            if (showContent.value) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
                ) {
                    WorkoutFitnessTheme(themeMode = themeMode) {
                        Box(modifier = Modifier.width(320.dp).height(800.dp)) {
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
    }

    private fun verifyMatrixCell(fontScale: Float, themeMode: ThemeMode) {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = WorkoutsViewModel(
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = fakeGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = submuscleMapProvider
        )
        mountScreen(fontScale, themeMode, vm)

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.detailedMuscleDropdownSections != null
        }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("filters")
        composeRule.waitForIdle()

        val maxRightDp = 321.dp
        val buttonBounds = composeRule.onNodeWithTag("exercise_muscle_filter")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Button clipped at $fontScale/$themeMode: $buttonBounds", buttonBounds.right <= maxRightDp)
        assertTrue("Button left clipped at $fontScale/$themeMode: $buttonBounds", buttonBounds.left >= (-1).dp)
        assertTrue("Button height < 48dp at $fontScale/$themeMode: $buttonBounds", (buttonBounds.bottom - buttonBounds.top) >= 47.dp)

        // Open menu
        composeRule.onNodeWithTag("exercise_muscle_filter").performClick()
        composeRule.waitForIdle()

        val menuBounds = composeRule.onNodeWithTag("exercise_muscle_menu")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Menu right clipped past 320dp at $fontScale/$themeMode: $menuBounds", menuBounds.right <= maxRightDp)
        assertTrue("Menu left clipped at $fontScale/$themeMode: $menuBounds", menuBounds.left >= (-1).dp)
        assertTrue("Menu height collapsed at $fontScale/$themeMode: $menuBounds", menuBounds.bottom > menuBounds.top)

        // Check region heading accessibility & wrapping bounds
        composeRule.onNodeWithTag("exercise_muscle_region_header_CHEST")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()

        val chestHeaderBounds = composeRule.onNodeWithTag("exercise_muscle_region_header_CHEST")
            .getUnclippedBoundsInRoot()
        assertTrue("Chest header clipped at $fontScale/$themeMode: $chestHeaderBounds", chestHeaderBounds.right <= maxRightDp)

        // Check 74-char item fits menu bounds and >= 48dp touch height
        val pecBounds = composeRule.onNodeWithTag("exercise_muscle_option_PEC_STERNAL")
            .assertIsDisplayed()
            .assertTextContains(
                "Mid and lower chest (sternocostal and abdominal parts of pectoralis major) (1)"
            )
            .getUnclippedBoundsInRoot()
        assertTrue("PEC_STERNAL item clipped at $fontScale/$themeMode: $pecBounds", pecBounds.right <= maxRightDp)
        assertTrue("PEC_STERNAL item touch height < 48dp at $fontScale/$themeMode: $pecBounds", (pecBounds.bottom - pecBounds.top) >= 47.dp)

        // Scroll menu to distant region (CALVES) to verify scrolling at 2.0x inside capped height
        composeRule.onNodeWithTag("exercise_muscle_option_SOLEUS")
            .performScrollTo()
            .assertIsDisplayed()
        val soleusBounds = composeRule.onNodeWithTag("exercise_muscle_option_SOLEUS").getUnclippedBoundsInRoot()
        assertTrue("SOLEUS item clipped at $fontScale/$themeMode: $soleusBounds", soleusBounds.right <= maxRightDp)

        // Select 74-char item -> menu closes, chip appears, button displays ellipsized single line within 320dp
        composeRule.onNodeWithTag("exercise_muscle_option_PEC_STERNAL")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("filters")
        composeRule.waitForIdle()

        val selectedButtonBounds = composeRule.onNodeWithTag("exercise_muscle_filter")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Selected button clipped at $fontScale/$themeMode: $selectedButtonBounds", selectedButtonBounds.right <= maxRightDp)
        assertTrue("Selected button height < 48dp at $fontScale/$themeMode: $selectedButtonBounds", (selectedButtonBounds.bottom - selectedButtonBounds.top) >= 47.dp)
        composeRule.onNodeWithTag("exercise_muscle_filter_label", useUnmergedTree = true)
            .assertTextContains("Muscle: Mid and lower chest", substring = true)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("muscle_map")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_map_selected_chip")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun c11_layoutMatrix_1_0x_Light() = verifyMatrixCell(1.0f, ThemeMode.LIGHT)

    @Test
    fun c11_layoutMatrix_1_0x_Dark() = verifyMatrixCell(1.0f, ThemeMode.DARK)

    @Test
    fun c11_layoutMatrix_1_3x_Light() = verifyMatrixCell(1.3f, ThemeMode.LIGHT)

    @Test
    fun c11_layoutMatrix_1_3x_Dark() = verifyMatrixCell(1.3f, ThemeMode.DARK)

    @Test
    fun c11_layoutMatrix_2_0x_Light() = verifyMatrixCell(2.0f, ThemeMode.LIGHT)

    @Test
    fun c11_layoutMatrix_2_0x_Dark() = verifyMatrixCell(2.0f, ThemeMode.DARK)

    @Test
    fun c4_multiGroup3dSelection_showsPlusNLabel_and_fullJoinedContentDescription() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = WorkoutsViewModel(
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = fakeGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = submuscleMapProvider
        )
        mountScreen(2.0f, ThemeMode.LIGHT, vm)

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.detailedMuscleDropdownSections != null
        }

        // Tap Long head of triceps brachii.l (node 1 -> TRICEPS_BRACHII, TRICEPS_LONG_HEAD)
        composeRule.runOnIdle { vm.on3dMeshPicked(1) }
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("filters")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("exercise_muscle_filter_label", useUnmergedTree = true)
            .assertTextContains("Muscle: Triceps brachii (all heads) +1")

        composeRule.onNodeWithTag("exercise_muscle_filter")
            .assert(
                SemanticsMatcher("full multi-group contentDescription") { node ->
                    val desc = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                    desc.any {
                        it.contains("Triceps brachii (all heads)") &&
                            it.contains("Triceps long head")
                    }
                }
            )
    }

    @Test
    fun c8_openMenuFallsBackToCoarseWhileDeferred_andRecomposesCleanlyWhenMapArrives() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val gate = CompletableDeferred<Unit>()
        val parsedMap = (SubmuscleMapParser.parse(buildInlineSubmuscleJson()) as SubmuscleMapResult.Success).map
        val deferredProvider = object : SubmuscleMapProvider {
            override suspend fun getSubmuscleMap(): SubmuscleMapResult {
                gate.await()
                return SubmuscleMapResult.Success(parsedMap)
            }
        }
        val vm = WorkoutsViewModel(
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = fakeGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = deferredProvider
        )
        mountScreen(1.0f, ThemeMode.LIGHT, vm)

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.muscleOptions.isNotEmpty()
        }

        // Open menu BEFORE map finishes loading -> coarse items shown (no empty-menu flash)
        composeRule.onNodeWithTag("exercise_muscle_filter").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Biceps (1)").assertIsDisplayed()

        // Release map while menu stays open -> recomposes cleanly with Detailed groups
        gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("exercise_muscle_option_BICEPS_BRACHII")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("exercise_muscle_option_BICEPS_BRACHII")
            .assertTextContains("Biceps brachii (both heads) (1)")
    }
}
