package com.example.settings.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.AssetManagerSubmuscleMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.CachedSubmuscleMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.domain.SubmuscleMapLoadResult
import com.example.muscle3d.domain.SubmuscleMapProvider
import com.example.muscle3d.domain.SubmuscleMapSource
import com.example.muscle3d.domain.SubmuscleMeshSortMode
import com.example.muscle3d.ui.Muscle3dLabScreen
import com.example.muscle3d.ui.Muscle3dLabUiState
import com.example.muscle3d.ui.Muscle3dLabViewModel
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
class SubmuscleSettingsAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var inlineSubmuscleMapProvider: SubmuscleMapProvider
    private lateinit var realSubmuscleMapProvider: CachedSubmuscleMapProvider
    private lateinit var meshMapProvider: CachedMuscle3dMeshMapProvider
    private lateinit var viewModelStore: ViewModelStore
    private val showContent = mutableStateOf(true)
    private var contentMounted = false

    private val testGlbBytes: ByteArray by lazy {
        Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf(
                "Soleus muscle.l",                    // 0 -> SOLEUS / CALVES
                "Soleus muscle.r",                    // 1 -> SOLEUS / CALVES
                "Lateral head of gastrocnemius.l",    // 2 -> GASTROCNEMIUS / CALVES
                "Tibialis posterior muscle.l",        // 3 -> TIBIALIS_POSTERIOR (no seeded DB match) / CALVES
                "Long head of triceps brachii.l",     // 4 -> TRICEPS_BRACHII + TRICEPS_LONG_HEAD / TRICEPS
                "(Abdominal part of pectoralis major muscle).l", // 5 -> PEC_STERNAL / CHEST
                "Piriformis muscle.l",                // 6 -> HIP_ROTATORS_DEEP / GLUTEAL
                "Anconeus muscle.l",                  // 7 -> unmapped in TRICEPS
                "Buccinator.l"                        // 8 -> unassigned region, unmapped
            )
        )
    }

    private fun buildInlineUiFixtureJson(): String = """
        {
          "version": 2,
          "scope": "inline-ui-fixture",
          "note": "inline UI fixture immune to asset batch updates",
          "groups": {
            "GASTROCNEMIUS": {
              "label": "Gastrocnemius",
              "meshes": ["Lateral head of gastrocnemius.l", "Lateral head of gastrocnemius.r"]
            },
            "SOLEUS": {
              "label": "Soleus",
              "meshes": ["Soleus muscle.l", "Soleus muscle.r"]
            },
            "TIBIALIS_POSTERIOR": {
              "label": "Tibialis posterior",
              "meshes": ["Tibialis posterior muscle.l", "Tibialis posterior muscle.r"]
            },
            "TRICEPS_BRACHII": {
              "label": "Triceps brachii (all heads)",
              "meshes": ["Lateral head of triceps brachii.l", "Long head of triceps brachii.l", "Medial head of triceps brachii.l"]
            },
            "TRICEPS_LONG_HEAD": {
              "label": "Triceps long head",
              "meshes": ["Long head of triceps brachii.l", "Long head of triceps brachii.r"]
            },
            "DELT_ANTERIOR": {
              "label": "Front deltoid",
              "meshes": ["Clavicular part of deltoid muscle.l", "Clavicular part of deltoid muscle.r"]
            },
            "DELT_LATERAL": {
              "label": "Side deltoid",
              "meshes": ["Acromial part of deltoid muscle.l", "Acromial part of deltoid muscle.r"]
            },
            "ROTATOR_EXTERNAL": {
              "label": "Rotator cuff: external rotators (infraspinatus, teres minor)",
              "meshes": ["Infraspinatus muscle.l", "Teres minor muscle.l"]
            },
            "SUPRASPINATUS": {
              "label": "Supraspinatus",
              "meshes": ["Supraspinatus muscle.l", "Supraspinatus muscle.r"]
            },
            "SUBSCAPULARIS": {
              "label": "Subscapularis",
              "meshes": ["Subscapularis muscle.l", "Subscapularis muscle.r"]
            },
            "PEC_STERNAL": {
              "label": "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
              "meshes": [
                "(Abdominal part of pectoralis major muscle).l",
                "(Abdominal part of pectoralis major muscle).r",
                "Sternocostal head of pectoralis major muscle.l",
                "Sternocostal head of pectoralis major muscle.r"
              ]
            },
            "LATS": {
              "label": "Latissimus dorsi",
              "meshes": ["Latissimus dorsi muscle.l", "Latissimus dorsi muscle.r"]
            },
            "RHOMBOIDS": {
              "label": "Rhomboids",
              "meshes": ["Rhomboid major muscle.l", "Rhomboid minor muscle.l"]
            },
            "TRAP_MIDDLE": {
              "label": "Middle trapezius",
              "meshes": ["Transverse part of trapezius muscle.l", "Transverse part of trapezius muscle.r"]
            },
            "TERES_MAJOR": {
              "label": "Teres major",
              "meshes": ["Teres major muscle.l", "Teres major muscle.r"]
            },
            "BICEPS_BRACHII": {
              "label": "Biceps brachii (both heads)",
              "meshes": ["Long head of biceps brachii.l", "Short head of biceps brachii.l"]
            },
            "DELT_POSTERIOR": {
              "label": "Rear deltoid",
              "meshes": ["Scapular spinal part of deltoid muscle.l", "Scapular spinal part of deltoid muscle.r"]
            },
            "GLUTE_MAX": {
              "label": "Gluteus maximus",
              "meshes": ["Gluteus maximus muscle.l", "Gluteus maximus muscle.r"]
            },
            "QUAD_VASTI": {
              "label": "Vastus muscles (lateralis, medialis, intermedius)",
              "meshes": ["Vastus lateralis muscle.l", "Vastus lateralis muscle.r"]
            },
            "ADDUCTORS_GROUP": {
              "label": "Hip adductors (adductor magnus, longus, brevis, gracilis, pectineus)",
              "meshes": ["(Adductor minimus).l", "(Adductor minimus).r"]
            },
            "RECTUS_FEMORIS": {
              "label": "Rectus femoris",
              "meshes": ["Rectus femoris muscle.l", "Rectus femoris muscle.r"]
            },
            "HAMSTRINGS": {
              "label": "Hamstrings (biceps femoris, semitendinosus, semimembranosus)",
              "meshes": ["Long head of biceps femoris muscle.l", "Long head of biceps femoris muscle.r"]
            },
            "GLUTE_MED_MIN": {
              "label": "Gluteus medius and minimus, tensor fasciae latae (hip abductors)",
              "meshes": ["Gluteus medius muscle.l", "Gluteus medius muscle.r"]
            },
            "HIP_ROTATORS_DEEP": {
              "label": "Deep hip rotators (piriformis, gemelli, obturators, quadratus femoris)",
              "meshes": ["Piriformis muscle.l", "Piriformis muscle.r"]
            }
          },
          "exercises": {
            "GIFSET:0088": { "p": ["SOLEUS"], "s": [], "c": "high" },
            "GIFSET:0108": { "p": ["GASTROCNEMIUS"], "s": ["SOLEUS"], "c": "high" },
            "GIFSET:0018": { "p": ["TRICEPS_LONG_HEAD", "TRICEPS_BRACHII"], "s": [], "c": "medium" },
            "GIFSET:4003": {
              "p": ["DELT_ANTERIOR", "DELT_LATERAL", "TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"],
              "s": ["ROTATOR_EXTERNAL", "SUPRASPINATUS", "SUBSCAPULARIS"],
              "c": "medium"
            },
            "GIFSET:4004": {
              "p": ["LATS", "RHOMBOIDS"],
              "s": ["TRAP_MIDDLE", "TERES_MAJOR", "BICEPS_BRACHII", "DELT_POSTERIOR"],
              "c": "high"
            },
            "GIFSET:4005": {
              "p": ["PEC_STERNAL"],
              "s": [],
              "c": "high"
            },
            "GIFSET:4006": {
              "p": ["QUAD_VASTI", "GLUTE_MAX", "ADDUCTORS_GROUP"],
              "s": ["RECTUS_FEMORIS", "HAMSTRINGS", "GLUTE_MED_MIN", "HIP_ROTATORS_DEEP"],
              "c": "medium"
            }
          }
        }
    """.trimIndent()

    private class FakeViewportFactory : Muscle3dViewportFactory {
        var latestState: Muscle3dViewportState? = null
        var latestCallbacks: Muscle3dViewportCallbacks? = null

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            latestState = state
            latestCallbacks = callbacks
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("fake_submuscle_viewport")
            )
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
        viewModelStore = ViewModelStore()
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
        exerciseRepository = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        inlineSubmuscleMapProvider = CachedSubmuscleMapProvider(
            source = object : SubmuscleMapSource {
                override val assetPath: String = "inline_ui_fixture"
                override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult =
                    SubmuscleMapLoadResult.Found(buildInlineUiFixtureJson())
            },
            ioDispatcher = Dispatchers.Unconfined
        )
        realSubmuscleMapProvider = CachedSubmuscleMapProvider(
            source = AssetManagerSubmuscleMapSource(context),
            ioDispatcher = Dispatchers.Unconfined
        )
        meshMapProvider = CachedMuscle3dMeshMapProvider(
            source = AssetManagerMeshMapSource(context),
            ioDispatcher = Dispatchers.Unconfined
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
            try {
                viewModelStore.clear()
            } finally {
                try {
                    exerciseDb.close()
                    Muscle3dSessionCoordinator.shared.activeSessionOrNull()?.let {
                        it.destroy()
                        Muscle3dSessionCoordinator.shared.deactivate(it)
                    }
                } finally {
                    Dispatchers.resetMain()
                }
            }
        }
    }

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity(
                source = "GIFSET",
                dataVersion = 1,
                displayName = "GIF Pack",
                mediaType = "GIF",
                mediaFolder = "media",
                packFolder = "gif"
            )
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "GIFSET:0088",
                    source = "GIFSET",
                    sourceId = "0088",
                    name = "Seated Calf Raise",
                    nameSearch = "seated calf raise",
                    equipment = "leverage machine",
                    equipmentRaw = "leverage machine",
                    category = null,
                    level = null,
                    bodyPart = "lower legs",
                    force = null,
                    mechanic = null,
                    instructions = """["Raise heels while seated."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:0108",
                    source = "GIFSET",
                    sourceId = "0108",
                    name = "Standing Calf Raise",
                    nameSearch = "standing calf raise",
                    equipment = "bodyweight",
                    equipmentRaw = "bodyweight",
                    category = null,
                    level = null,
                    bodyPart = "lower legs",
                    force = null,
                    mechanic = null,
                    instructions = """["Raise heels while standing."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:0018",
                    source = "GIFSET",
                    sourceId = "0018",
                    name = "Overhead Triceps Extension",
                    nameSearch = "overhead triceps extension",
                    equipment = "dumbbell",
                    equipmentRaw = "dumbbell",
                    category = null,
                    level = null,
                    bodyPart = "upper arms",
                    force = null,
                    mechanic = null,
                    instructions = """["Extend dumbbell overhead."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:4003",
                    source = "GIFSET",
                    sourceId = "4003",
                    name = "Compound Overhead Press Fixture",
                    nameSearch = "compound overhead press fixture",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = null,
                    level = null,
                    bodyPart = "shoulders",
                    force = null,
                    mechanic = null,
                    instructions = """["Press overhead with controlled scapula."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:4004",
                    source = "GIFSET",
                    sourceId = "4004",
                    name = "Shotgun Row Fixture",
                    nameSearch = "shotgun row fixture",
                    equipment = "cable",
                    equipmentRaw = "cable",
                    category = null,
                    level = null,
                    bodyPart = "back",
                    force = null,
                    mechanic = null,
                    instructions = """["Pull cable handle across toward ribs."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:4005",
                    source = "GIFSET",
                    sourceId = "4005",
                    name = "Chest Press Fixture",
                    nameSearch = "chest press fixture",
                    equipment = "leverage machine",
                    equipmentRaw = "leverage machine",
                    category = null,
                    level = null,
                    bodyPart = "chest",
                    force = null,
                    mechanic = null,
                    instructions = """["Press handles forward."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:4006",
                    source = "GIFSET",
                    sourceId = "4006",
                    name = "Cossack Squat Fixture",
                    nameSearch = "cossack squat fixture",
                    equipment = "bodyweight",
                    equipmentRaw = "bodyweight",
                    category = null,
                    level = null,
                    bodyPart = "upper legs",
                    force = null,
                    mechanic = null,
                    instructions = """["Shift laterally into a deep single-leg squat."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0088", muscle = "calves", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0108", muscle = "calves", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0018", muscle = "triceps", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:4003", muscle = "shoulders", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:4003", muscle = "triceps", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:4004", muscle = "upper back", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:4005", muscle = "chest", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:4006", muscle = "quads", role = "PRIMARY")
            )
        )
    }

    private fun setMountedContent(
        fontScale: Float = 1.0f,
        themeMode: ThemeMode = ThemeMode.LIGHT,
        content: @Composable () -> Unit
    ) {
        contentMounted = true
        composeRule.setContent {
            if (showContent.value) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
                ) {
                    WorkoutFitnessTheme(themeMode = themeMode) {
                        Box(modifier = Modifier.width(320.dp)) {
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun createSettingsVm(): SettingsViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(appSettings) as T
        }
        return ViewModelProvider(viewModelStore, factory)["settings", SettingsViewModel::class.java]
    }

    private fun createWorkoutsVm(): WorkoutsViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WorkoutsViewModel(
                    exerciseRepository = exerciseRepository,
                    appSettings = appSettings,
                    glbAssetSource = fakeGlbSource(),
                    meshMapProvider = meshMapProvider,
                    ioDispatcher = Dispatchers.Unconfined,
                    submuscleMapProvider = inlineSubmuscleMapProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["workouts", WorkoutsViewModel::class.java]
    }

    private fun createDetailVm(exerciseKey: String = "GIFSET:0108", storeKey: String = "detail"): ExerciseDetailViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ExerciseDetailViewModel(
                    savedStateHandle = SavedStateHandle(mapOf("key" to exerciseKey)),
                    exerciseRepository = exerciseRepository,
                    appSettings = appSettings,
                    glbAssetSource = fakeGlbSource(),
                    meshMapProvider = meshMapProvider,
                    ioDispatcher = Dispatchers.Unconfined,
                    submuscleMapProvider = inlineSubmuscleMapProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[storeKey, ExerciseDetailViewModel::class.java]
    }

    private fun createLabVm(
        storeKey: String = "lab",
        mapProvider: SubmuscleMapProvider = realSubmuscleMapProvider,
        meshProvider: Muscle3dMeshMapProvider? = null
    ): Muscle3dLabViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return Muscle3dLabViewModel(
                    assetSource = fakeGlbSource(),
                    memorySnapshotProvider = { 10_000_000L },
                    ioDispatcher = Dispatchers.Unconfined,
                    clockMs = { 50L },
                    exerciseRepository = exerciseRepository,
                    isDebugBuild = false,
                    appSettings = appSettings,
                    submuscleMapProvider = mapProvider,
                    meshMapProvider = meshProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[storeKey, Muscle3dLabViewModel::class.java]
    }

    @Test
    fun `Condition 1 & 2 - Settings Muscle mapping switch defaults to Groups and persists Detailed`() {
        val settingsVm = createSettingsVm()
        setMountedContent {
            SettingsScreen(
                viewModel = settingsVm,
                onNavigateBack = {},
                onNavigateToProfile = {},
                onNavigateToTargets = {}
            )
        }

        composeRule.onNodeWithTag("settings_muscle_mapping_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Switch between major muscle groups and detailed sub-muscle mapping (beta, being expanded).")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_mapping_option_groups").assertIsSelected()
        composeRule.onNodeWithTag("muscle_mapping_option_detailed").assertIsNotSelected()

        composeRule.onNodeWithTag("muscle_mapping_option_detailed").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_mapping_option_detailed").assertIsSelected()
        assertEquals(MuscleMappingMode.DETAILED, appSettings.muscleMappingMode.value)

        // Fresh DefaultAppSettings instance reads persisted Detailed value
        val reloaded = DefaultAppSettings(context)
        assertEquals(MuscleMappingMode.DETAILED, reloaded.muscleMappingMode.value)
    }

    @Test
    fun `Condition 2, 3, 4 - UI renders fallback notice, Exercise Detail submuscle metadata & caption, and non-debug 3D Lab table`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val fakeViewport = FakeViewportFactory()

        // Switch between Workouts (0), Exercise Detail (1), and 3D Lab (2) inside a single setContent
        val screenSelector = mutableStateOf(0)
        val workoutsVm = createWorkoutsVm()
        val detailVm = createDetailVm()
        val labVm = createLabVm()
        setMountedContent {
            when (screenSelector.value) {
                0 -> WorkoutsScreen(
                    viewModel = workoutsVm,
                    onExerciseClick = {},
                    viewportFactory = fakeViewport
                )
                1 -> ExerciseDetailScreen(
                    viewModel = detailVm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
                else -> Muscle3dLabScreen(
                    viewModel = labVm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("fake_submuscle_viewport").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle { workoutsVm.on3dMeshPicked(3) } // Tibialis posterior -> empty -> fallback notice
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_map_selected_chip")
            .assertIsDisplayed()
            .assertTextContains("Tibialis posterior", substring = true)
        composeRule.onNodeWithTag("workouts_submuscle_fallback_notice")
            .assertIsDisplayed()
            .assertTextContains("No exercise targets this muscle specifically. Showing exercises for Calves.")

        composeRule.runOnIdle { screenSelector.value = 1 }
        composeRule.waitForIdle()

        // 2. Exercise Detail sub-muscle labels & caption
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            detailVm.uiState.value is ExerciseDetailUiState.Success &&
                composeRule.onAllNodesWithTag("exercise_detail_submuscle_primary").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("exercise_detail_submuscle_primary")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Gastrocnemius", substring = true)
        composeRule.onNodeWithTag("exercise_detail_submuscle_secondary")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Soleus", substring = true)

        composeRule.runOnIdle { detailVm.on3dMeshPicked(0) } // Soleus muscle.l
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_detail_3d_caption")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Soleus muscle.l (Soleus)")

        // 3. 3D Lab non-debug second coverage table (collapsed by default, expands with N of M diagnostic)
        composeRule.runOnIdle { screenSelector.value = 2 }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            labVm.uiState.value is Muscle3dLabUiState.Ready &&
                composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("submuscle_coverage")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_card").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_submuscle_coverage_table").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_table").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_3d_submuscle_unmatched_line")
            .assertIsDisplayed()
            .assertTextContains("Map keys not found in the imported exercises:", substring = true)
        composeRule.onNodeWithTag("muscle_3d_submuscle_confidence_line").assertIsDisplayed()
    }

    private fun verifyLayoutMatrix(fontScale: Float, themeMode: ThemeMode) {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val settingsVm = createSettingsVm()
        val labVm = createLabVm()
        val fakeViewport = FakeViewportFactory()
        val showLab = mutableStateOf(false)

        setMountedContent(fontScale = fontScale, themeMode = themeMode) {
            if (!showLab.value) {
                SettingsScreen(
                    viewModel = settingsVm,
                    onNavigateBack = {},
                    onNavigateToProfile = {},
                    onNavigateToTargets = {}
                )
            } else {
                Muscle3dLabScreen(
                    viewModel = labVm,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        val maxRightDp = 321.dp
        composeRule.onNodeWithTag("settings_muscle_mapping_card").performScrollTo().assertIsDisplayed()
        for (tag in listOf("muscle_mapping_option_groups", "muscle_mapping_option_detailed")) {
            val b = composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $fontScale/$themeMode: $b", b.right <= maxRightDp)
            assertTrue("$tag left clipped at $fontScale/$themeMode: $b", b.left >= (-1).dp)
            assertTrue("$tag touch height < 48dp: $b", (b.bottom - b.top) >= 47.dp)
        }

        composeRule.runOnIdle { showLab.value = true }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("submuscle_coverage")
        composeRule.waitForIdle()
        val toggleBounds = composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_toggle").getUnclippedBoundsInRoot()
        assertTrue("Toggle clipped at $fontScale/$themeMode: $toggleBounds", toggleBounds.right <= maxRightDp)
        assertTrue("Toggle touch height < 48dp: $toggleBounds", (toggleBounds.bottom - toggleBounds.top) >= 47.dp)

        composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_toggle").performClick()
        composeRule.waitForIdle()
        for (tag in listOf("muscle_3d_submuscle_unmatched_line", "muscle_3d_submuscle_confidence_line", "muscle_3d_submuscle_row_SOLEUS")) {
            val b = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $fontScale/$themeMode: $b", b.right <= maxRightDp)
            assertTrue("$tag left clipped at $fontScale/$themeMode: $b", b.left >= (-1).dp)
            assertTrue("$tag height collapsed at $fontScale/$themeMode: $b", b.bottom > b.top)
        }
    }

    private fun verifyDetail4Plus3LayoutMatrix(fontScale: Float, themeMode: ThemeMode) {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val detailVm = createDetailVm(exerciseKey = "GIFSET:4003", storeKey = "detail_4plus3_${fontScale}_${themeMode.name}")
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = fontScale, themeMode = themeMode) {
            ExerciseDetailScreen(
                viewModel = detailVm,
                onNavigateBack = {},
                viewportFactory = fakeViewport
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            detailVm.uiState.value is ExerciseDetailUiState.Success &&
                composeRule.onAllNodesWithTag("exercise_detail_submuscle_primary").fetchSemanticsNodes().isNotEmpty()
        }

        val maxRightDp = 321.dp
        for (tag in listOf("exercise_detail_submuscle_primary", "exercise_detail_submuscle_secondary")) {
            val b = composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $fontScale/$themeMode: $b", b.right <= maxRightDp)
            assertTrue("$tag left clipped at $fontScale/$themeMode: $b", b.left >= (-1).dp)
            assertTrue("$tag height collapsed at $fontScale/$themeMode: $b", b.bottom > b.top)
        }

        composeRule.runOnIdle { detailVm.on3dMeshPicked(4) } // Long head of triceps brachii.l -> multi-group caption
        composeRule.waitForIdle()
        val captionBounds = composeRule.onNodeWithTag("exercise_detail_3d_caption")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue("Caption right clipped at $fontScale/$themeMode: $captionBounds", captionBounds.right <= maxRightDp)
        assertTrue("Caption left clipped at $fontScale/$themeMode: $captionBounds", captionBounds.left >= (-1).dp)
        assertTrue("Caption collapsed at $fontScale/$themeMode: $captionBounds", captionBounds.bottom > captionBounds.top)
    }

    @Test
    fun `Layout matrix 1_0x Light - Settings and Lab Detailed UI fit 320dp`() = verifyLayoutMatrix(1.0f, ThemeMode.LIGHT)

    @Test
    fun `Layout matrix 1_3x Dark - Settings and Lab Detailed UI fit 320dp`() = verifyLayoutMatrix(1.3f, ThemeMode.DARK)

    @Test
    fun `Layout matrix 2_0x Light - Settings and Lab Detailed UI fit 320dp`() = verifyLayoutMatrix(2.0f, ThemeMode.LIGHT)

    @Test
    fun `C4 Layout matrix 1_0x Light - ExerciseDetail 4 primary plus 3 secondary labels fit 320dp`() =
        verifyDetail4Plus3LayoutMatrix(1.0f, ThemeMode.LIGHT)

    @Test
    fun `C4 Layout matrix 1_3x Dark - ExerciseDetail 4 primary plus 3 secondary labels fit 320dp`() =
        verifyDetail4Plus3LayoutMatrix(1.3f, ThemeMode.DARK)

    @Test
    fun `C4 Layout matrix 2_0x Light - ExerciseDetail 4 primary plus 3 secondary labels fit 320dp`() =
        verifyDetail4Plus3LayoutMatrix(2.0f, ThemeMode.LIGHT)

    @Test
    fun `C5 - Workouts multi-group InputChip fits 320dp at fontScale 2_0 without clipping trailing clear icon`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val workoutsVm = createWorkoutsVm()
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            WorkoutsScreen(
                viewModel = workoutsVm,
                onExerciseClick = {},
                viewportFactory = fakeViewport
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("fake_submuscle_viewport").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnIdle { workoutsVm.on3dMeshPicked(4) } // Long head of triceps brachii.l -> two long group labels
        composeRule.waitForIdle()

        val maxRightDp = 321.dp
        val chipBounds = composeRule.onNodeWithTag("muscle_map_selected_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("InputChip right clipped at 2.0x: $chipBounds", chipBounds.right <= maxRightDp)
        assertTrue("InputChip left clipped at 2.0x: $chipBounds", chipBounds.left >= (-1).dp)
        assertTrue("InputChip touch height < 48dp at 2.0x: $chipBounds", (chipBounds.bottom - chipBounds.top) >= 47.dp)

        val clearBounds = composeRule.onNodeWithContentDescription("Clear muscle selection")
            .getUnclippedBoundsInRoot()
        assertTrue("Clear icon squashed/collapsed at 2.0x: $clearBounds", (clearBounds.right - clearBounds.left) >= 12.dp)
        assertTrue("Clear icon clipped past chip right edge at 2.0x: clear=$clearBounds chip=$chipBounds", clearBounds.right <= chipBounds.right + 1.dp)
        assertTrue("Clear icon clipped past 320dp at 2.0x: $clearBounds", clearBounds.right <= maxRightDp)
    }

    private fun verifyDetail2Plus4LayoutMatrix(fontScale: Float, themeMode: ThemeMode) {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val detailVm = createDetailVm(exerciseKey = "GIFSET:4004", storeKey = "detail_2plus4_${fontScale}_${themeMode.name}")
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = fontScale, themeMode = themeMode) {
            ExerciseDetailScreen(
                viewModel = detailVm,
                onNavigateBack = {},
                viewportFactory = fakeViewport
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            detailVm.uiState.value is ExerciseDetailUiState.Success &&
                composeRule.onAllNodesWithTag("exercise_detail_submuscle_primary").fetchSemanticsNodes().isNotEmpty()
        }

        val maxRightDp = 321.dp
        composeRule.onNodeWithTag("exercise_detail_submuscle_primary")
            .performScrollTo()
            .assertTextContains("Latissimus dorsi, Rhomboids", substring = true)
        composeRule.onNodeWithTag("exercise_detail_submuscle_secondary")
            .performScrollTo()
            .assertTextContains("Middle trapezius, Teres major, Biceps brachii (both heads), Rear deltoid", substring = true)

        for (tag in listOf("exercise_detail_submuscle_primary", "exercise_detail_submuscle_secondary")) {
            val b = composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $fontScale/$themeMode: $b", b.right <= maxRightDp)
            assertTrue("$tag left clipped at $fontScale/$themeMode: $b", b.left >= (-1).dp)
            assertTrue("$tag height collapsed at $fontScale/$themeMode: $b", b.bottom > b.top)
        }
    }

    @Test
    fun `12C C1 Layout matrix 1_0x Light - ExerciseDetail 2 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail2Plus4LayoutMatrix(1.0f, ThemeMode.LIGHT)

    @Test
    fun `12C C1 Layout matrix 1_3x Dark - ExerciseDetail 2 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail2Plus4LayoutMatrix(1.3f, ThemeMode.DARK)

    @Test
    fun `12C C1 Layout matrix 2_0x Light - ExerciseDetail 2 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail2Plus4LayoutMatrix(2.0f, ThemeMode.LIGHT)

    @Test
    fun `12C C1 - Workouts 74-char PEC_STERNAL InputChip wraps and keeps 48dp touch target and clear icon at 320dp 2_0x`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val workoutsVm = createWorkoutsVm()
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            WorkoutsScreen(
                viewModel = workoutsVm,
                onExerciseClick = {},
                viewportFactory = fakeViewport
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("fake_submuscle_viewport").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnIdle { workoutsVm.on3dMeshPicked(5) } // (Abdominal part of pectoralis major muscle).l -> PEC_STERNAL
        composeRule.waitForIdle()

        val expectedLabel = "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)"
        assertEquals(74, expectedLabel.length)

        val maxRightDp = 321.dp
        val chipNode = composeRule.onNodeWithTag("muscle_map_selected_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(expectedLabel)
        val chipBounds = chipNode.getUnclippedBoundsInRoot()
        assertTrue("PEC_STERNAL InputChip right clipped at 2.0x: $chipBounds", chipBounds.right <= maxRightDp)
        assertTrue("PEC_STERNAL InputChip left clipped at 2.0x: $chipBounds", chipBounds.left >= (-1).dp)
        assertTrue("PEC_STERNAL InputChip touch height < 48dp at 2.0x: $chipBounds", (chipBounds.bottom - chipBounds.top) >= 47.dp)

        val clearBounds = composeRule.onNodeWithContentDescription("Clear muscle selection")
            .getUnclippedBoundsInRoot()
        assertTrue("Clear icon squashed/collapsed at 2.0x: $clearBounds", (clearBounds.right - clearBounds.left) >= 12.dp)
        assertTrue("Clear icon clipped past chip right edge at 2.0x: clear=$clearBounds chip=$chipBounds", clearBounds.right <= chipBounds.right + 1.dp)
        assertTrue("Clear icon clipped past 320dp at 2.0x: $clearBounds", clearBounds.right <= maxRightDp)
    }

    @Test
    fun `12C C3 - Lab coverage structurally displays PEC_STERNAL row within 320dp at 2_0x without pinning counts`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val labVm = createLabVm(
            storeKey = "lab_12c_c3",
            mapProvider = inlineSubmuscleMapProvider
        )
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            Muscle3dLabScreen(
                viewModel = labVm,
                onNavigateBack = {},
                viewportFactory = fakeViewport
            )
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            labVm.uiState.value is Muscle3dLabUiState.Ready &&
                composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("submuscle_coverage")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_submuscle_coverage_toggle").performClick()
        composeRule.waitForIdle()

        val rowBounds = composeRule.onNodeWithTag("muscle_3d_submuscle_row_PEC_STERNAL")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(
                hasAnyDescendant(
                    hasText(
                        "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
                        substring = true
                    )
                )
            )
            .getUnclippedBoundsInRoot()
        assertTrue("PEC_STERNAL Lab row right clipped at 2.0x: $rowBounds", rowBounds.right <= 321.dp)
        assertTrue("PEC_STERNAL Lab row left clipped at 2.0x: $rowBounds", rowBounds.left >= (-1).dp)
        assertTrue("PEC_STERNAL Lab row height collapsed at 2.0x: $rowBounds", rowBounds.bottom > rowBounds.top)
    }

    private fun verifyDetail3Plus4LayoutMatrix(fontScale: Float, themeMode: ThemeMode) {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val detailVm = createDetailVm(exerciseKey = "GIFSET:4006", storeKey = "detail_3plus4_${fontScale}_${themeMode.name}")
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = fontScale, themeMode = themeMode) {
            ExerciseDetailScreen(
                viewModel = detailVm,
                onNavigateBack = {},
                viewportFactory = fakeViewport
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            detailVm.uiState.value is ExerciseDetailUiState.Success &&
                composeRule.onAllNodesWithTag("exercise_detail_submuscle_primary").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("exercise_detail_submuscle_primary")
            .performScrollTo()
            .assertTextContains(
                "Vastus muscles (lateralis, medialis, intermedius), Gluteus maximus, Hip adductors (adductor magnus, longus, brevis, gracilis, pectineus)",
                substring = true
            )
        composeRule.onNodeWithTag("exercise_detail_submuscle_secondary")
            .performScrollTo()
            .assertTextContains(
                "Deep hip rotators (piriformis, gemelli, obturators, quadratus femoris)",
                substring = true
            )

        val maxRightDp = 321.dp
        for (tag in listOf("exercise_detail_submuscle_primary", "exercise_detail_submuscle_secondary")) {
            val b = composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $fontScale/$themeMode: $b", b.right <= maxRightDp)
            assertTrue("$tag left clipped at $fontScale/$themeMode: $b", b.left >= (-1).dp)
            assertTrue("$tag height collapsed at $fontScale/$themeMode: $b", b.bottom > b.top)
        }
    }

    @Test
    fun `12D C7 Layout matrix 1_0x Light - ExerciseDetail 3 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail3Plus4LayoutMatrix(1.0f, ThemeMode.LIGHT)

    @Test
    fun `12D C7 Layout matrix 1_3x Dark - ExerciseDetail 3 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail3Plus4LayoutMatrix(1.3f, ThemeMode.DARK)

    @Test
    fun `12D C7 Layout matrix 2_0x Light - ExerciseDetail 3 primary plus 4 secondary labels fit 320dp`() =
        verifyDetail3Plus4LayoutMatrix(2.0f, ThemeMode.LIGHT)

    @Test
    fun `12D C7 - Workouts 70-char HIP_ROTATORS_DEEP InputChip wraps and keeps 48dp touch target and clear icon at 320dp 2_0x`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val workoutsVm = createWorkoutsVm()
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            WorkoutsScreen(
                viewModel = workoutsVm,
                onExerciseClick = {},
                viewportFactory = fakeViewport
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("fake_submuscle_viewport").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnIdle { workoutsVm.on3dMeshPicked(6) } // Piriformis muscle.l -> HIP_ROTATORS_DEEP
        composeRule.waitForIdle()

        val expectedLabel = "Deep hip rotators (piriformis, gemelli, obturators, quadratus femoris)"
        assertEquals(70, expectedLabel.length)

        val maxRightDp = 321.dp
        val chipBounds = composeRule.onNodeWithTag("muscle_map_selected_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(expectedLabel)
            .getUnclippedBoundsInRoot()
        assertTrue("HIP_ROTATORS_DEEP InputChip right clipped at 2.0x: $chipBounds", chipBounds.right <= maxRightDp)
        assertTrue("HIP_ROTATORS_DEEP InputChip left clipped at 2.0x: $chipBounds", chipBounds.left >= (-1).dp)
        assertTrue("HIP_ROTATORS_DEEP InputChip touch height < 48dp at 2.0x: $chipBounds", (chipBounds.bottom - chipBounds.top) >= 47.dp)

        val clearBounds = composeRule.onNodeWithContentDescription("Clear muscle selection")
            .getUnclippedBoundsInRoot()
        assertTrue("Clear icon collapsed at 2.0x: $clearBounds", (clearBounds.right - clearBounds.left) >= 12.dp)
        assertTrue("Clear icon clipped past chip right edge at 2.0x: clear=$clearBounds chip=$chipBounds", clearBounds.right <= chipBounds.right + 1.dp)
        assertTrue("Clear icon clipped past 320dp at 2.0x: $clearBounds", clearBounds.right <= maxRightDp)
    }

    @Test
    fun `12D C1 C4 - Lab per-mesh coverage card starts collapsed, composes only expanded region rows as direct LazyColumn items, and fits 320dp at 2_0x`() {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val labVm = createLabVm(
            storeKey = "lab_12d_mesh_ui",
            mapProvider = inlineSubmuscleMapProvider,
            meshProvider = meshMapProvider
        )
        val fakeViewport = FakeViewportFactory()

        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            Muscle3dLabScreen(
                viewModel = labVm,
                onNavigateBack = {},
                viewportFactory = fakeViewport
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val ready = labVm.uiState.value as? Muscle3dLabUiState.Ready
            ready?.meshCoverageUi != null &&
                composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }

        // Scroll to the collapsed per-mesh coverage card: regions & mesh rows must not exist yet
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("submuscle_mesh_coverage_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_coverage_card").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_mesh_coverage_note").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_mesh_region_header_TRICEPS").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_mesh_cov_row_Long head of triceps brachii.l").fetchSemanticsNodes().size)

        val toggleBounds = composeRule.onNodeWithTag("muscle_3d_mesh_coverage_toggle").getUnclippedBoundsInRoot()
        assertTrue("Mesh coverage toggle < 48dp: $toggleBounds", (toggleBounds.bottom - toggleBounds.top) >= 47.dp)
        assertTrue("Mesh coverage toggle clipped at 2.0x: $toggleBounds", toggleBounds.right <= 321.dp)

        // Expand card -> note & sort chips appear, regions appear, but mesh rows inside collapsed regions stay uncomposed
        composeRule.onNodeWithTag("muscle_3d_mesh_coverage_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_coverage_note")
            .assertIsDisplayed()
            .assertTextContains("detailed map only", substring = true)
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_mesh_cov_row_Long head of triceps brachii.l").fetchSemanticsNodes().size)

        for (chipTag in listOf(
            "muscle_3d_mesh_sort_by_region",
            "muscle_3d_mesh_sort_exercises_desc",
            "muscle_3d_mesh_sort_name_asc",
            "muscle_3d_mesh_sort_unmapped_first"
        )) {
            val cb = composeRule.onNodeWithTag(chipTag).getUnclippedBoundsInRoot()
            assertTrue("$chipTag touch height < 48dp at 2.0x: $cb", (cb.bottom - cb.top) >= 47.dp)
            assertTrue("$chipTag clipped at 2.0x: $cb", cb.right <= 321.dp)
        }

        // Scroll to and expand TRICEPS region -> shows mapped (Long head of triceps) & unmapped (Anconeus) rows
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_cov_region_TRICEPS")
        composeRule.waitForIdle()
        val tricepsHeaderBounds = composeRule.onNodeWithTag("muscle_3d_mesh_region_header_TRICEPS").getUnclippedBoundsInRoot()
        assertTrue("Region header < 48dp at 2.0x: $tricepsHeaderBounds", (tricepsHeaderBounds.bottom - tricepsHeaderBounds.top) >= 47.dp)
        assertTrue("Region header clipped at 2.0x: $tricepsHeaderBounds", tricepsHeaderBounds.right <= 321.dp)

        composeRule.onNodeWithTag("muscle_3d_mesh_region_header_TRICEPS").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list")
            .performScrollToKey("mesh_cov_row_Long head of triceps brachii.l")
        composeRule.waitForIdle()
        val mappedRowBounds = composeRule.onNodeWithTag("muscle_3d_mesh_cov_row_Long head of triceps brachii.l")
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("Mapped", substring = true)))
            .getUnclippedBoundsInRoot()
        assertTrue("Mapped row clipped at 2.0x: $mappedRowBounds", mappedRowBounds.right <= 321.dp)

        composeRule.onNodeWithTag("muscle_3d_ready_list")
            .performScrollToKey("mesh_cov_row_Anconeus muscle.l")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_cov_row_Anconeus muscle.l")
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("Unmapped", substring = true)))

        // Switch sort mode to Unmapped first -> unassigned Buccinator.l renders directly as a flat item
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("submuscle_mesh_coverage_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_sort_unmapped_first")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_sort_unmapped_first").assertIsSelected()

        composeRule.onNodeWithTag("muscle_3d_ready_list")
            .performScrollToKey("mesh_cov_flat_Buccinator.l")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_cov_row_Buccinator.l")
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("Unassigned", substring = true)))
            .assert(hasAnyDescendant(hasText("Unmapped", substring = true)))
    }
}
