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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import com.example.progress.domain.VolumeBand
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
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProgressViewModelAndUiTest {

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

    private fun createProgressViewModel(
        exerciseRepository: ExerciseRepository,
        glbAssetSource: GlbAssetSource,
        meshMapProvider: Muscle3dMeshMapProvider,
        todayEpochDayProvider: () -> Long
    ): ProgressViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProgressViewModel(
                    workoutLogRepository = workoutLogRepo,
                    exerciseRepository = exerciseRepository,
                    appSettings = appSettings,
                    glbAssetSource = glbAssetSource,
                    meshMapProvider = meshMapProvider,
                    todayEpochDayProvider = todayEpochDayProvider,
                    ioDispatcher = Dispatchers.Unconfined
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[ProgressViewModel::class.java]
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
        var importAllPacksCallCount: Int = 0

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
        override suspend fun importAllPacks(): List<ImportReport> {
            importAllPacksCallCount += 1
            return emptyList()
        }
    }

    private class FakeViewportFactory : Muscle3dViewportFactory {
        var latestState: Muscle3dViewportState? = null
        var latestCallbacks: Muscle3dViewportCallbacks? = null
        var activeSessions: Int = 0

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            latestState = state
            latestCallbacks = callbacks
            DisposableEffect(Unit) {
                activeSessions += 1
                onDispose { activeSessions -= 1 }
            }
            Box(modifier = modifier.testTag("fake_progress_3d_viewport")) {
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
        buf.putInt(0x46546C67) // glTF
        buf.putInt(2)
        buf.putInt(totalLen)
        buf.putInt(paddedLen)
        buf.putInt(0x4E4F534A) // JSON
        buf.put(paddedJson)
        return buf.array()
    }

    private fun fakeReadyAssets(): Pair<GlbAssetSource, Muscle3dMeshMapProvider> {
        val glbBytes = buildTestGlbBytes(
            listOf(
                "Pectoralis major.l",
                "Triceps brachii.l",
                "Rectus femoris.l",
                "Biceps brachii.l",
                "Iliacus muscle.l",
                "Sternum_unmapped"
            )
        )
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/test_muscles.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        val meshToRegion = mapOf(
            "Pectoralis major.l" to MuscleRegion.CHEST,
            "Triceps brachii.l" to MuscleRegion.TRICEPS,
            "Rectus femoris.l" to MuscleRegion.QUADRICEPS,
            "Biceps brachii.l" to MuscleRegion.BICEPS,
            "Iliacus muscle.l" to MuscleRegion.HIP_FLEXORS
        )
        val mapProvider = object : Muscle3dMeshMapProvider {
            override suspend fun getMeshMap(): Muscle3dMeshMapResult = Muscle3dMeshMapResult.Success(
                Muscle3dMeshMap(
                    version = 1,
                    model = "test_muscles.glb",
                    source = "test",
                    note = "ui test",
                    regionToMeshes = meshToRegion.entries.groupBy({ it.value }, { it.key }),
                    meshToRegion = meshToRegion,
                    unmappedNames = listOf("Sternum_unmapped")
                )
            )
        }
        return glbSource to mapProvider
    }

    private fun fakeMissingAssets(): Pair<GlbAssetSource, Muscle3dMeshMapProvider> {
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/missing.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Missing(assetPath)
        }
        val mapProvider = object : Muscle3dMeshMapProvider {
            override suspend fun getMeshMap(): Muscle3dMeshMapResult = Muscle3dMeshMapResult.Success(
                Muscle3dMeshMap(
                    version = 1,
                    model = "missing.glb",
                    source = "test",
                    note = "missing",
                    regionToMeshes = emptyMap(),
                    meshToRegion = emptyMap(),
                    unmappedNames = emptyList()
                )
            )
        }
        return glbSource to mapProvider
    }

    private fun waitForUiLoaded(
        viewModel: ProgressViewModel,
        expect3dReady: Boolean = true,
        fakeViewport: FakeViewportFactory? = null
    ) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            val state = viewModel.uiState.value
            val bundleDone = if (expect3dReady) {
                state.muscle3dBundleState is Muscle3dBundleState.Ready
            } else {
                state.muscle3dBundleState is Muscle3dBundleState.Error
            }
            !state.isLoading && bundleDone
        }
        composeRule.waitForIdle()
        if (expect3dReady && fakeViewport != null) {
            assertNotNull("Expected 3D viewport to render after waitForIdle", fakeViewport.latestState)
        }
    }

    @Test
    fun realUserDatabaseSqlColumnsAndHardSetRules() = runBlocking {
        // Condition 1: verify real SQLite schema columns on UserDatabase tables match Query 1 exactly.
        val db = userDb.openHelper.readableDatabase
        fun columnsOf(table: String): Set<String> {
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info($table)").use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    cols += cursor.getString(nameIdx)
                }
            }
            return cols
        }
        assertTrue(columnsOf("workout_sessions").containsAll(listOf("id", "date")))
        assertTrue(columnsOf("workout_exercises").containsAll(listOf("id", "session_id", "exercise_key", "exercise_name")))
        assertTrue(columnsOf("workout_sets").containsAll(listOf("id", "workout_exercise_id", "reps", "duration_seconds")))

        val today = 20_000L
        val startDay = today - 6L // 19994

        // Day today - 7 (outside window) -> excluded
        val oldEx = workoutLogRepo.addExerciseToDay(today - 7L, "bench", "Bench Press")!!
        workoutLogRepo.addSet(oldEx, weightKg = 80.0, reps = 8, durationSeconds = null)

        // Day today + 1 (future) -> excluded
        val futureEx = workoutLogRepo.addExerciseToDay(today + 1L, "bench", "Bench Press")!!
        workoutLogRepo.addSet(futureEx, weightKg = 80.0, reps = 8, durationSeconds = null)

        // Day today - 6 (inclusive start boundary) -> included
        val startEx = workoutLogRepo.addExerciseToDay(startDay, "bench", "Bench Press")!!
        workoutLogRepo.addSet(startEx, weightKg = 80.0, reps = 10, durationSeconds = null) // counted (1)

        // Day today (inclusive end boundary) -> test Condition 2 hard-set filtering rules
        val todayBench = workoutLogRepo.addExerciseToDay(today, "bench", "Bench Press")!!
        workoutLogRepo.addSet(todayBench, weightKg = 80.0, reps = 8, durationSeconds = null) // counted (2)
        workoutLogRepo.addSet(todayBench, weightKg = null, reps = null, durationSeconds = null) // EXCLUDED: both null
        workoutLogRepo.addSet(todayBench, weightKg = 60.0, reps = 0, durationSeconds = null) // EXCLUDED: weight-only reps=0
        workoutLogRepo.addSet(todayBench, weightKg = 60.0, reps = 0, durationSeconds = 0) // EXCLUDED: both 0

        // Timed set (durationSeconds > 0, reps = null) -> INCLUDED
        val plank = workoutLogRepo.addExerciseToDay(today, "plank", "Plank")!!
        workoutLogRepo.addSet(plank, weightKg = null, reps = null, durationSeconds = 60) // counted (1)
        workoutLogRepo.addSet(plank, weightKg = null, reps = null, durationSeconds = 0) // EXCLUDED

        // Planned exercise with zero logged sets -> EXCLUDED
        workoutLogRepo.addExerciseToDay(
            date = today,
            exerciseKey = "planned_only",
            exerciseName = "Planned Squat",
            planSets = 4,
            planReps = 10
        )

        val rows = workoutLogRepo.observeExerciseSetCountsInRange(startDay, today).first()
            .associateBy { it.exerciseKey }

        assertEquals(2, rows.size)
        assertEquals(2, rows["bench"]?.setCount)
        assertEquals("Bench Press", rows["bench"]?.exerciseName)
        assertEquals(1, rows["plank"]?.setCount)
        assertEquals("Plank", rows["plank"]?.exerciseName)
        assertNull(rows["planned_only"])
    }

    @Test
    fun emptyExerciseMusclesShowsLoadingWithoutCallingImportAndRecoversOnResume() {
        val today = 20_000L
        runBlocking {
            val exId = workoutLogRepo.addExerciseToDay(today, "bench", "Bench Press")!!
            repeat(4) { workoutLogRepo.addSet(exId, 80.0, 8, null) }
        }

        val fakeExercises = FakeExerciseRepository(muscles = emptyList())
        val (glb, map) = fakeReadyAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { today }
        )

        setMountedContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        // Condition 3 Option (b): ProgressViewModel must NOT call importAllPacks()
        assertEquals(0, fakeExercises.importAllPacksCallCount)
        assertTrue(viewModel.uiState.value.isExerciseDataLoading)
        assertEquals(0, viewModel.uiState.value.summary.unattributedSets)
        composeRule.onNodeWithTag("progress_exercise_data_loading_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Exercise data is loading").assertIsDisplayed()

        // Once exercise_muscles finishes populating, ON_RESUME retries cleanly
        fakeExercises.muscles = listOf(
            ExerciseMuscleEntity("bench", "chest", "PRIMARY"),
            ExerciseMuscleEntity("bench", "triceps", "SECONDARY")
        )
        viewModel.onScreenResumed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !viewModel.uiState.value.isExerciseDataLoading &&
                viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)?.weightedSets == 4.0
        }
        composeRule.waitForIdle()

        assertFalse(viewModel.uiState.value.isExerciseDataLoading)
        assertEquals(4.0, viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)!!.weightedSets, 1e-6)
        assertEquals(2.0, viewModel.uiState.value.summary.regionSummary(MuscleRegion.TRICEPS)!!.weightedSets, 1e-6)
    }

    @Test
    fun midnightRolloverOnResumeShifts7DayWindowAndUpdatesVolumes() {
        var currentDay = 20_000L
        runBlocking {
            // Day 19994 is inside [19994, 20000] but drops out when today becomes 20001 ([19995, 20001])
            val oldEx = workoutLogRepo.addExerciseToDay(19_994L, "bench", "Bench Press")!!
            repeat(6) { workoutLogRepo.addSet(oldEx, 80.0, 8, null) }

            val todayEx = workoutLogRepo.addExerciseToDay(20_000L, "bench", "Bench Press")!!
            repeat(4) { workoutLogRepo.addSet(todayEx, 80.0, 8, null) }
        }

        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(ExerciseMuscleEntity("bench", "chest", "PRIMARY"))
        )
        val (glb, map) = fakeReadyAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { currentDay }
        )

        setMountedContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        assertEquals(10.0, viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)!!.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_3, viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)!!.band)

        // Advance past midnight and simulate ON_RESUME
        currentDay = 20_001L
        viewModel.onScreenResumed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.summary.window.endEpochDay == 20_001L &&
                viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)?.weightedSets == 4.0
        }
        composeRule.waitForIdle()

        assertEquals(19_995L, viewModel.uiState.value.summary.window.startEpochDay)
        assertEquals(20_001L, viewModel.uiState.value.summary.window.endEpochDay)
        assertEquals(4.0, viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)!!.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_2, viewModel.uiState.value.summary.regionSummary(MuscleRegion.CHEST)!!.band)
    }

    @Test
    fun emptyWeekShowsNeutral3dModelAndEmptyStateNotice() {
        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(ExerciseMuscleEntity("bench", "chest", "PRIMARY"))
        )
        val (glb, map) = fakeReadyAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { 20_000L }
        )

        setMountedContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        composeRule.onNodeWithTag("fake_progress_3d_viewport").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_empty_week_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No workouts in the last 7 days").assertIsDisplayed()

        val renderMode = fakeViewport.latestState?.renderMode as? Muscle3dRenderMode.RegionStyled
        assertNotNull(renderMode)
        assertTrue(
            "Empty week must keep every 3D mesh NEUTRAL",
            renderMode!!.nodeStyles.values.all { it == Muscle3dMeshStyle.NEUTRAL }
        )
    }

    @Test
    fun populatedWeekShades3dBandsPreservesBandColorOnTapShowsTop3AndUnattributedAndReactsToNewSet() {
        val today = 20_000L
        var squatExerciseId = 0L
        runBlocking {
            val e1 = workoutLogRepo.addExerciseToDay(today, "bench", "Bench Press")!!
            repeat(5) { workoutLogRepo.addSet(e1, 80.0, 8, null) }

            val e2 = workoutLogRepo.addExerciseToDay(today - 1L, "incline", "Incline Press")!!
            repeat(3) { workoutLogRepo.addSet(e2, 60.0, 10, null) }

            val e3 = workoutLogRepo.addExerciseToDay(today - 2L, "dips", "Chest Dips")!!
            repeat(2) { workoutLogRepo.addSet(e3, 0.0, 12, null) }

            val e4 = workoutLogRepo.addExerciseToDay(today - 3L, "fly", "Cable Fly")!!
            repeat(1) { workoutLogRepo.addSet(e4, 15.0, 15, null) }

            squatExerciseId = workoutLogRepo.addExerciseToDay(today, "squat", "Back Squat")!!
            repeat(16) { workoutLogRepo.addSet(squatExerciseId, 100.0, 5, null) }

            val unmapped = workoutLogRepo.addExerciseToDay(today, "custom_unknown", "Sled Drag")!!
            repeat(2) { workoutLogRepo.addSet(unmapped, 50.0, 1, null) }
        }

        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(
                ExerciseMuscleEntity("bench", "chest", "PRIMARY"),
                ExerciseMuscleEntity("bench", "triceps", "SECONDARY"),
                ExerciseMuscleEntity("incline", "chest", "PRIMARY"),
                ExerciseMuscleEntity("incline", "triceps", "SECONDARY"),
                ExerciseMuscleEntity("dips", "chest", "PRIMARY"),
                ExerciseMuscleEntity("fly", "chest", "PRIMARY"),
                ExerciseMuscleEntity("squat", "quadriceps", "PRIMARY")
            )
        )
        val (glb, map) = fakeReadyAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { today }
        )

        setMountedContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        val initialMode = fakeViewport.latestState?.renderMode as Muscle3dRenderMode.RegionStyled
        // Chest = 5 + 3 + 2 + 1 = 11.0 -> BAND_3
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, initialMode.nodeStyles[0])
        // Triceps = 0.5 * (5 + 3) = 4.0 -> BAND_2
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2, initialMode.nodeStyles[1])
        // Quads = 16.0 -> BAND_4
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, initialMode.nodeStyles[2])
        // Biceps = 0 -> NEUTRAL; Sternum unmapped -> NEUTRAL
        assertEquals(Muscle3dMeshStyle.NEUTRAL, initialMode.nodeStyles[3])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, initialMode.nodeStyles[5])

        // Unattributed notice
        composeRule.onNodeWithTag("progress_unattributed_sets_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_unattributed_sets_text").assertTextContains("Unattributed sets: 2")

        // Condition 5: tap Chest mesh (nodeIndex 0) -> detail card shows Chest, 11 sets, top 3 exercises,
        // and 3D model keeps Chest's VOLUME_BAND_3 colour (NOT replaced with SELECTED).
        composeRule.runOnIdle {
            fakeViewport.latestCallbacks!!.onMeshPicked(0)
        }
        composeRule.waitForIdle()

        val afterTapMode = fakeViewport.latestState?.renderMode as Muscle3dRenderMode.RegionStyled
        assertEquals(
            "Condition 5: tapping a muscle on Progress must keep its volume-band hue with a boosted glow",
            Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED,
            afterTapMode.nodeStyles[0]
        )

        composeRule.onNodeWithTag("progress_selected_region_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_selected_region_title").assertTextContains("Chest")
        composeRule.onNodeWithTag("progress_selected_region_sets").assertTextContains("Weighted sets: 11")
        composeRule.onNode(hasTestTag("progress_top_exercise_0") and hasAnyDescendant(hasText("Bench Press"))).assertExists()
        composeRule.onNode(hasTestTag("progress_top_exercise_1") and hasAnyDescendant(hasText("Incline Press"))).assertExists()
        composeRule.onNode(hasTestTag("progress_top_exercise_2") and hasAnyDescendant(hasText("Chest Dips"))).assertExists()
        assertEquals(0, composeRule.onAllNodesWithTag("progress_top_exercise_3").fetchSemanticsNodes().size)

        // Clear selection returns tap hint
        composeRule.onNodeWithTag("progress_clear_selection_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("progress_tap_hint_card").performScrollTo().assertIsDisplayed()

        // Reactive Room update: logging one more set immediately updates Progress UI state
        runBlocking {
            workoutLogRepo.addSet(squatExerciseId, 100.0, 5, null)
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.summary.regionSummary(MuscleRegion.QUADRICEPS)?.weightedSets == 17.0
        }
        assertEquals(17.0, viewModel.uiState.value.summary.regionSummary(MuscleRegion.QUADRICEPS)!!.weightedSets, 1e-6)
    }

    @Test
    fun fallbackTo2dBodyMapWhen3dAssetsUnavailableHandlesHipFlexorsSafely() {
        val today = 20_000L
        runBlocking {
            val ex = workoutLogRepo.addExerciseToDay(today, "leg_raise", "Hanging Leg Raise")!!
            repeat(5) { workoutLogRepo.addSet(ex, null, 12, null) }
        }
        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(
                ExerciseMuscleEntity("leg_raise", "hip flexors", "PRIMARY"),
                ExerciseMuscleEntity("leg_raise", "abdominals", "SECONDARY")
            )
        )
        val (glb, map) = fakeMissingAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { today }
        )

        setMountedContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = false)

        composeRule.onNodeWithTag("muscle_3d_fallback_message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_2d_fallback_container").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_2d_side_back").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Selecting 3D-only HIP_FLEXORS in the list must not crash 2D fallback and shows detail card
        composeRule.onNodeWithTag("progress_region_row_hip_flexors").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("progress_selected_region_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress_selected_region_title").assertTextContains("Hip Flexors")
        composeRule.onNodeWithTag("progress_selected_region_sets").assertTextContains("Weighted sets: 5")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h800dp")
    fun phase10eStrictLayoutMatrixPortrait320dp() {
        val today = 20_000L
        runBlocking {
            val ex = workoutLogRepo.addExerciseToDay(today, "bench", "Barbell Bench Press")!!
            repeat(6) { workoutLogRepo.addSet(ex, 80.0, 8, null) }
            val unmapped = workoutLogRepo.addExerciseToDay(today, "sled", "Sled Push")!!
            workoutLogRepo.addSet(unmapped, 50.0, 1, null)
        }
        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(
                ExerciseMuscleEntity("bench", "chest", "PRIMARY"),
                ExerciseMuscleEntity("bench", "triceps", "SECONDARY")
            )
        )
        val (glb, map) = fakeReadyAssets()

        val portraitCases = listOf(
            Triple(1.0f, false, "320dp_1.0_light"),
            Triple(1.3f, false, "320dp_1.3_light"),
            Triple(2.0f, false, "320dp_2.0_light"),
            Triple(1.0f, true, "320dp_1.0_dark"),
            Triple(1.3f, true, "320dp_1.3_dark"),
            Triple(2.0f, true, "320dp_2.0_dark")
        )

        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { today }
        )
        viewModel.onRegionSelected(MuscleRegion.CHEST)

        val currentFontScale = mutableStateOf(1.0f)
        val currentDark = mutableStateOf(false)

        setMountedContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = currentFontScale.value
                )
            ) {
                WorkoutFitnessTheme(
                    themeMode = if (currentDark.value) ThemeMode.DARK else ThemeMode.LIGHT
                ) {
                    Box(modifier = Modifier.size(width = 320.dp, height = 800.dp)) {
                        ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
                    }
                }
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        for ((fontScale, isDark, label) in portraitCases) {
            composeRule.runOnIdle {
                currentFontScale.value = fontScale
                currentDark.value = isDark
            }
            composeRule.waitForIdle()

            val vpBounds = composeRule.onNodeWithTag("progress_3d_viewport_container").getUnclippedBoundsInRoot()
            val vpHeight = vpBounds.bottom - vpBounds.top
            assertTrue(
                "[$label] Fixed 3D viewport height ($vpHeight) must leave scrollable page area (<= 360.dp)",
                vpHeight <= 360.dp && vpHeight >= 200.dp
            )
            assertTrue(
                "[$label] 3D viewport right edge (${vpBounds.right}) must fit within 320.dp",
                vpBounds.right <= 321.dp
            )

            val resetBounds = composeRule.onNodeWithTag("progress_3d_reset_camera").performScrollTo().getUnclippedBoundsInRoot()
            assertTrue(
                "[$label] Reset camera button height (${resetBounds.bottom - resetBounds.top}) >= 48.dp",
                (resetBounds.bottom - resetBounds.top) >= 47.5.dp
            )

            val clearBounds = composeRule.onNodeWithTag("progress_clear_selection_button").performScrollTo().getUnclippedBoundsInRoot()
            assertTrue(
                "[$label] Clear selection button height (${clearBounds.bottom - clearBounds.top}) >= 48.dp",
                (clearBounds.bottom - clearBounds.top) >= 47.5.dp
            )

            val chestRowBounds = composeRule.onNodeWithTag("progress_region_row_chest").performScrollTo().getUnclippedBoundsInRoot()
            assertTrue(
                "[$label] Region row height (${chestRowBounds.bottom - chestRowBounds.top}) >= 48.dp",
                (chestRowBounds.bottom - chestRowBounds.top) >= 47.5.dp
            )
            assertTrue(
                "[$label] Region row right edge (${chestRowBounds.right}) must fit within 320.dp",
                chestRowBounds.right <= 321.dp
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w640dp-h360dp")
    fun phase10eStrictLayoutMatrixLandscape640x360() {
        val today = 20_000L
        runBlocking {
            val ex = workoutLogRepo.addExerciseToDay(today, "bench", "Barbell Bench Press")!!
            repeat(6) { workoutLogRepo.addSet(ex, 80.0, 8, null) }
        }
        val fakeExercises = FakeExerciseRepository(
            muscles = listOf(ExerciseMuscleEntity("bench", "chest", "PRIMARY"))
        )
        val (glb, map) = fakeReadyAssets()
        val fakeViewport = FakeViewportFactory()
        val viewModel = createProgressViewModel(
            exerciseRepository = fakeExercises,
            glbAssetSource = glb,
            meshMapProvider = map,
            todayEpochDayProvider = { today }
        )
        viewModel.onRegionSelected(MuscleRegion.CHEST)

        val currentDark = mutableStateOf(false)
        setMountedContent {
            WorkoutFitnessTheme(
                themeMode = if (currentDark.value) ThemeMode.DARK else ThemeMode.LIGHT
            ) {
                ProgressScreen(viewModel = viewModel, viewportFactory = fakeViewport)
            }
        }
        waitForUiLoaded(viewModel, expect3dReady = true, fakeViewport = fakeViewport)

        for (isDark in listOf(false, true)) {
            val label = if (isDark) "640x360_dark" else "640x360_light"
            composeRule.runOnIdle {
                currentDark.value = isDark
            }
            composeRule.waitForIdle()

            val vpBounds = composeRule.onNodeWithTag("progress_3d_viewport_container").getUnclippedBoundsInRoot()
            assertTrue(
                "[$label] Landscape 3D viewport must stay in left pane (right=${vpBounds.right})",
                vpBounds.right <= 330.dp
            )
            val titleBounds = composeRule.onNodeWithTag("progress_screen_title").getUnclippedBoundsInRoot()
            assertTrue(
                "[$label] Landscape right pane header must start right of left pane (left=${titleBounds.left})",
                titleBounds.left >= 300.dp
            )
            composeRule.onNodeWithTag("progress_selected_region_card").performScrollTo().assertIsDisplayed()
        }
    }
}
