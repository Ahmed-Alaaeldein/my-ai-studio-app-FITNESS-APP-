package com.example.progress.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.muscle3d.domain.Muscle3dMeshMapResult
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.ui.Muscle3dRenderMode
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workoutlog.data.WorkoutLogRepository
import com.example.workouts.data.ExerciseListItem
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.data.FilterOption
import com.example.workouts.data.ImportReport
import com.example.workouts.data.SourceFilterOption
import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * UI & ViewModel tests for Phase 14B Progress muscle tap feedback:
 * - Verifies 3D RegionStyled nodeStyles switch to VOLUME_BAND_X_SELECTED / SELECTED on tap
 *   without changing asset path or recreating the viewport session.
 * - Verifies switching between regions and clearing selection restores base band styles.
 * - Verifies 2D fallback mode keeps figure mounted with updated selection semantics.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProgressMuscleTapFeedbackTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDb: UserDatabase
    private lateinit var workoutLogRepo: WorkoutLogRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var viewModelStore: ViewModelStore
    private val showContent = mutableStateOf(true)
    private var contentMounted = false

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        userDb = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        workoutLogRepo = DefaultWorkoutLogRepository(userDb.workoutLogDao())
        appSettings = DefaultAppSettings(context)
        viewModelStore = ViewModelStore()
        showContent.value = true
        contentMounted = false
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
                    userDb.close()
                } finally {
                    Dispatchers.resetMain()
                }
            }
        }
    }

    private fun setMountedContent(content: @Composable () -> Unit) {
        contentMounted = true
        composeRule.setContent {
            if (showContent.value) {
                content()
            }
        }
    }

    private class FakeExerciseRepository(
        var muscles: List<ExerciseMuscleEntity> = emptyList()
    ) : ExerciseRepository {
        override fun getExercisesFiltered(
            query: String,
            source: String,
            muscle: String,
            equipment: String,
            regionMuscles: List<String>,
            includeSecondary: Boolean
        ): Flow<List<ExerciseListItem>> = emptyFlow()

        override fun getSourceCounts(): Flow<List<SourceFilterOption>> = emptyFlow()
        override suspend fun getSourceCountsList(): List<SourceFilterOption> = emptyList()
        override fun getPrimaryMuscleCounts(source: String): Flow<List<FilterOption>> = emptyFlow()
        override fun getEquipmentCounts(source: String): Flow<List<FilterOption>> = emptyFlow()
        override suspend fun getExerciseByKey(key: String): ExerciseRecordEntity? = null
        override suspend fun getMusclesForExercise(key: String): List<ExerciseMuscleEntity> =
            muscles.filter { it.exerciseKey == key }

        override suspend fun getMediaForExercise(key: String): List<ExerciseMediaEntity> = emptyList()
        override suspend fun getPackMeta(source: String): ExercisePackMetaEntity? = null
        override suspend fun getExerciseCount(): Int = muscles.map { it.exerciseKey }.distinct().size
        override suspend fun getAllExerciseMuscles(): List<ExerciseMuscleEntity> = muscles
        override suspend fun importAllPacks(): List<ImportReport> = emptyList()
    }

    private class TapRecordingViewportFactory : Muscle3dViewportFactory {
        var latestState: Muscle3dViewportState? = null
        var latestCallbacks: Muscle3dViewportCallbacks? = null
        var activeSessions: Int = 0
        var sessionCreateCount: Int = 0

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            latestState = state
            latestCallbacks = callbacks
            DisposableEffect(Unit) {
                sessionCreateCount += 1
                activeSessions += 1
                onDispose { activeSessions -= 1 }
            }
            Box(modifier = modifier.testTag("fake_progress_3d_surface")) {
                Text(text = "3D")
            }
        }
    }

    private fun buildTestGlbBytes(meshNames: List<String>): ByteArray {
        val nodesJson = meshNames.mapIndexed { idx, name ->
            """{"name":"$name","mesh":$idx}"""
        }.joinToString(",")
        val meshesJson = meshNames.mapIndexed { idx, name ->
            """{"name":"$name","primitives":[{"attributes":{"POSITION":0}}]}"""
        }.joinToString(",")
        val json = """{"asset":{"version":"2.0"},"accessors":[{"count":3,"componentType":5126,"type":"VEC3"}],"nodes":[$nodesJson],"meshes":[$meshesJson]}"""
        val jsonRaw = json.toByteArray(StandardCharsets.UTF_8)
        val paddedLen = (jsonRaw.size + 3) and 3.inv()
        val paddedJson = ByteArray(paddedLen) { i -> if (i < jsonRaw.size) jsonRaw[i] else 0x20.toByte() }
        val totalLen = 12 + 8 + paddedLen
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46546C67)
        buf.putInt(2)
        buf.putInt(totalLen)
        buf.putInt(paddedLen)
        buf.putInt(0x4E4F534A)
        buf.put(paddedJson)
        return buf.array()
    }

    private fun createViewModel(
        today: Long,
        meshNames: List<String>,
        meshToRegion: Map<String, MuscleRegion>,
        forceBundleError: Boolean = false
    ): ProgressViewModel {
        runBlocking {
            val benchId = workoutLogRepo.addExerciseToDay(today, "bench", "Bench Press")!!
            repeat(11) { workoutLogRepo.addSet(benchId, 80.0, 8, null) }
            val squatId = workoutLogRepo.addExerciseToDay(today, "squat", "Back Squat")!!
            repeat(16) { workoutLogRepo.addSet(squatId, 100.0, 6, null) }
        }
        val repo = FakeExerciseRepository(
            muscles = listOf(
                ExerciseMuscleEntity("bench", "chest", "PRIMARY"),
                ExerciseMuscleEntity("bench", "triceps", "SECONDARY"),
                ExerciseMuscleEntity("squat", "quadriceps", "PRIMARY")
            )
        )
        val glbBytes = buildTestGlbBytes(meshNames)
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/test_muscles.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult {
                return if (forceBundleError) {
                    GlbAssetLoadResult.Missing(assetPath)
                } else {
                    GlbAssetLoadResult.Found(glbBytes)
                }
            }
        }
        val mapProvider = object : Muscle3dMeshMapProvider {
            override suspend fun getMeshMap(): Muscle3dMeshMapResult = Muscle3dMeshMapResult.Success(
                Muscle3dMeshMap(
                    version = 1,
                    model = "test_muscles.glb",
                    source = "test",
                    note = "phase 14B test",
                    regionToMeshes = meshToRegion.entries.groupBy({ it.value }, { it.key }),
                    meshToRegion = meshToRegion,
                    unmappedNames = emptyList()
                )
            )
        }
        return ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ProgressViewModel(
                        workoutLogRepository = workoutLogRepo,
                        exerciseRepository = repo,
                        appSettings = appSettings,
                        glbAssetSource = glbSource,
                        meshMapProvider = mapProvider,
                        todayEpochDayProvider = { today },
                        ioDispatcher = Dispatchers.Unconfined
                    ) as T
                }
            }
        )[ProgressViewModel::class.java]
    }

    @Test
    fun tappingBandedRegionAppliesBoostedStyleAcrossBilateralMeshesWithoutSessionRebuild() {
        val today = 20_500L
        val meshNames = listOf("pectoralis.l", "pectoralis.r", "triceps.l", "quads.l", "biceps.l")
        val meshToRegion = mapOf(
            "pectoralis.l" to MuscleRegion.CHEST,
            "pectoralis.r" to MuscleRegion.CHEST,
            "triceps.l" to MuscleRegion.TRICEPS,
            "quads.l" to MuscleRegion.QUADRICEPS,
            "biceps.l" to MuscleRegion.BICEPS
        )
        val viewModel = createViewModel(today, meshNames, meshToRegion)
        val fakeViewport = TapRecordingViewportFactory()

        setMountedContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(400.dp, 800.dp)) {
                        ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            val state = viewModel.uiState.value
            !state.isLoading && state.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()
        assertNotNull(fakeViewport.latestState)
        assertEquals(1, fakeViewport.sessionCreateCount)

        val initialAssetPath = fakeViewport.latestState!!.glbAssetPath
        val initialMode = fakeViewport.latestState!!.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, initialMode.nodeStyles[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, initialMode.nodeStyles[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2, initialMode.nodeStyles[2])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, initialMode.nodeStyles[3])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, initialMode.nodeStyles[4])

        // Tap Chest (left mesh = node 0) -> both left & right Chest become VOLUME_BAND_3_SELECTED
        composeRule.runOnIdle { fakeViewport.latestCallbacks!!.onMeshPicked(0) }
        composeRule.waitForIdle()

        assertEquals(1, fakeViewport.sessionCreateCount)
        assertEquals(1, fakeViewport.activeSessions)
        val afterChestTap = fakeViewport.latestState!!
        assertEquals(initialAssetPath, afterChestTap.glbAssetPath)
        val chestMode = afterChestTap.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED, chestMode.nodeStyles[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED, chestMode.nodeStyles[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2, chestMode.nodeStyles[2])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, chestMode.nodeStyles[3])

        // Tap Quads (node 3) -> Chest reverts to VOLUME_BAND_3, Quads becomes VOLUME_BAND_4_SELECTED
        composeRule.runOnIdle { fakeViewport.latestCallbacks!!.onMeshPicked(3) }
        composeRule.waitForIdle()

        assertEquals(1, fakeViewport.sessionCreateCount)
        val quadsMode = fakeViewport.latestState!!.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, quadsMode.nodeStyles[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4_SELECTED, quadsMode.nodeStyles[3])

        // Clear selection -> all regions return to base volume bands
        composeRule.onNodeWithTag("progress_clear_selection_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeViewport.sessionCreateCount)
        val clearedMode = fakeViewport.latestState!!.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, clearedMode.nodeStyles[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, clearedMode.nodeStyles[3])
    }

    @Test
    fun tappingZeroSetNeutralRegionAppliesStandardSelectedStyle() {
        val today = 20_501L
        val meshNames = listOf("pectoralis.l", "biceps.l")
        val meshToRegion = mapOf(
            "pectoralis.l" to MuscleRegion.CHEST,
            "biceps.l" to MuscleRegion.BICEPS
        )
        val viewModel = createViewModel(today, meshNames, meshToRegion)
        val fakeViewport = TapRecordingViewportFactory()

        setMountedContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    Box(modifier = Modifier.size(400.dp, 800.dp)) {
                        ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            val state = viewModel.uiState.value
            !state.isLoading && state.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        composeRule.waitForIdle()

        // Biceps has 0 sets (NEUTRAL) -> tapping Biceps highlights it with SELECTED
        composeRule.runOnIdle { fakeViewport.latestCallbacks!!.onMeshPicked(1) }
        composeRule.waitForIdle()

        val afterTap = fakeViewport.latestState!!.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(Muscle3dMeshStyle.SELECTED, afterTap.nodeStyles[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, afterTap.nodeStyles[0])
    }

    @Test
    fun tappingRegionIn2dFallbackUpdatesSelectionSemanticsAndShowsDetailCard() {
        val today = 20_502L
        val meshNames = listOf("pectoralis.l")
        val meshToRegion = mapOf("pectoralis.l" to MuscleRegion.CHEST)
        val viewModel = createViewModel(today, meshNames, meshToRegion, forceBundleError = true)
        val fakeViewport = TapRecordingViewportFactory()

        setMountedContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(400.dp, 800.dp)) {
                        ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            val state = viewModel.uiState.value
            !state.isLoading && state.muscle3dBundleState is Muscle3dBundleState.Error
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("progress_2d_fallback_container").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_map_figure").assertIsDisplayed()

        composeRule.runOnIdle { viewModel.onRegionSelected(MuscleRegion.CHEST) }
        composeRule.waitForIdle()

        val desc = composeRule.onNodeWithTag("muscle_map_figure")
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue("Expected selected region Chest in contentDescription, got: $desc", desc.contains("Chest"))
        composeRule.onNodeWithTag("progress_selected_region_card").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("progress_clear_selection_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("progress_tap_hint_card").performScrollTo().assertIsDisplayed()
    }
}
