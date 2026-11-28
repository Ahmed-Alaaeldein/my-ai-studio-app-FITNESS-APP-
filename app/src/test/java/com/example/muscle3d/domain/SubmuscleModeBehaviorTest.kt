package com.example.muscle3d.domain

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import com.example.muscle3d.ui.Muscle3dLabUiState
import com.example.muscle3d.ui.Muscle3dLabViewModel
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.ExerciseDetailUiState
import com.example.workouts.ui.ExerciseDetailViewModel
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.robolectric.Shadows.shadowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SubmuscleModeBehaviorTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var baseRepo: DefaultExerciseRepository
    private lateinit var spyRepo: CountingExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var inlineSubmuscleMapProvider: SubmuscleMapProvider
    private lateinit var realSubmuscleMapProvider: CachedSubmuscleMapProvider
    private lateinit var meshMapProvider: CachedMuscle3dMeshMapProvider
    private lateinit var viewModelStore: ViewModelStore

    private val testGlbBytes: ByteArray by lazy {
        Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf(
                "Soleus muscle.l",                    // 0 -> SOLEUS / CALVES
                "Soleus muscle.r",                    // 1 -> SOLEUS / CALVES
                "Lateral head of gastrocnemius.l",    // 2 -> GASTROCNEMIUS / CALVES
                "Tibialis posterior muscle.l",        // 3 -> TIBIALIS_POSTERIOR / CALVES
                "Long head of biceps brachii.l",      // 4 -> omitted from inline fixture / BICEPS
                "Brachioradialis muscle.l",           // 5 -> BRACHIORADIALIS / FOREARM
                "Long head of triceps brachii.l",     // 6 -> TRICEPS_BRACHII + TRICEPS_LONG_HEAD / TRICEPS
                "Lateral head of triceps brachii.l",  // 7 -> TRICEPS_BRACHII / TRICEPS
                "(Abdominal part of pectoralis major muscle).l", // 8 -> PEC_STERNAL / CHEST
                "Pectoralis minor muscle.l",          // 9 -> omitted from inline fixture / CHEST fallback
                "(Adductor minimus).l",               // 10 -> ADDUCTORS_GROUP / ADDUCTORS
                "Rectus femoris muscle.l",            // 11 -> RECTUS_FEMORIS / QUADRICEPS
                "Vastus lateralis muscle.l"           // 12 -> QUAD_VASTI / QUADRICEPS
            )
        )
    }

    private fun buildInlineFixtureJson(): String = """
        {
          "version": 2,
          "scope": "inline-behavior-fixture",
          "note": "inline test fixture immune to asset batch updates",
          "groups": {
            "GASTROCNEMIUS": {
              "label": "Gastrocnemius",
              "meshes": ["Lateral head of gastrocnemius.l", "Lateral head of gastrocnemius.r", "Medial head of gastrocnemius.l", "Medial head of gastrocnemius.r"]
            },
            "SOLEUS": {
              "label": "Soleus",
              "meshes": ["Soleus muscle.l", "Soleus muscle.r"]
            },
            "TIBIALIS_POSTERIOR": {
              "label": "Tibialis posterior",
              "meshes": ["Tibialis posterior muscle.l", "Tibialis posterior muscle.r"]
            },
            "BRACHIORADIALIS": {
              "label": "Brachioradialis",
              "meshes": ["Brachioradialis muscle.l", "Brachioradialis muscle.r"]
            },
            "TRICEPS_BRACHII": {
              "label": "Triceps brachii (all heads)",
              "meshes": [
                "Lateral head of triceps brachii.l",
                "Lateral head of triceps brachii.r",
                "Long head of triceps brachii.l",
                "Long head of triceps brachii.r",
                "Medial head of triceps brachii.l",
                "Medial head of triceps brachii.r"
              ]
            },
            "TRICEPS_LONG_HEAD": {
              "label": "Triceps long head",
              "meshes": [
                "Long head of triceps brachii.l",
                "Long head of triceps brachii.r"
              ]
            },
            "DELT_ANTERIOR": {
              "label": "Front deltoid",
              "meshes": ["Clavicular part of deltoid muscle.l", "Clavicular part of deltoid muscle.r"]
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
            "PEC_CLAVICULAR": {
              "label": "Upper chest (clavicular head of pectoralis major)",
              "meshes": [
                "Clavicular head of pectoralis major muscle.l",
                "Clavicular head of pectoralis major muscle.r"
              ]
            },
            "ADDUCTORS_GROUP": {
              "label": "Hip adductors (adductor magnus, longus, brevis, gracilis, pectineus)",
              "meshes": [
                "(Adductor minimus).l",
                "(Adductor minimus).r"
              ]
            },
            "RECTUS_FEMORIS": {
              "label": "Rectus femoris",
              "meshes": ["Rectus femoris muscle.l", "Rectus femoris muscle.r"]
            },
            "QUAD_VASTI": {
              "label": "Vastus muscles (lateralis, medialis, intermedius)",
              "meshes": ["Vastus lateralis muscle.l", "Vastus lateralis muscle.r"]
            }
          },
          "exercises": {
            "GIFSET:0088": { "p": ["SOLEUS"], "s": [], "c": "high" },
            "GIFSET:0108": { "p": ["GASTROCNEMIUS"], "s": ["SOLEUS"], "c": "high" },
            "GIFSET:0018": { "p": ["TRICEPS_LONG_HEAD", "TRICEPS_BRACHII"], "s": [], "c": "medium" },
            "GIFSET:0030": { "p": ["TRICEPS_BRACHII"], "s": [], "c": "high" },
            "GIFSET:0086": { "p": ["DELT_ANTERIOR"], "s": ["TRICEPS_BRACHII"], "c": "high" },
            "GIFSET:0025": { "p": ["PEC_STERNAL"], "s": ["PEC_CLAVICULAR"], "c": "high" },
            "GIFSET:0047": { "p": ["PEC_CLAVICULAR"], "s": ["PEC_STERNAL"], "c": "high" },
            "GIFSET:0155": { "p": ["PEC_STERNAL", "PEC_CLAVICULAR"], "s": [], "c": "high" },
            "GIFSET:0024": { "p": ["QUAD_VASTI"], "s": ["RECTUS_FEMORIS"], "c": "high" },
            "PHOTOSET:Leg_Extensions": { "p": ["RECTUS_FEMORIS"], "s": [], "c": "high" },
            "GIFSET:3142": { "p": ["QUAD_VASTI", "ADDUCTORS_GROUP"], "s": ["RECTUS_FEMORIS"], "c": "high" }
          }
        }
    """.trimIndent()

    private fun fakeGlbSource(): GlbAssetSource = object : GlbAssetSource {
        override val assetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH
        override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(testGlbBytes)
    }

    private class CountingExerciseRepository(
        private val delegate: ExerciseRepository
    ) : ExerciseRepository by delegate {
        val subscriptionCount = AtomicInteger(0)
        val activeCollectors = AtomicInteger(0)

        override fun observeAllExerciseKeys(): Flow<List<String>> {
            return delegate.observeAllExerciseKeys()
                .onStart {
                    subscriptionCount.incrementAndGet()
                    activeCollectors.incrementAndGet()
                }
                .onCompletion {
                    activeCollectors.decrementAndGet()
                }
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)
        viewModelStore = ViewModelStore()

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
        baseRepo = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        spyRepo = CountingExerciseRepository(baseRepo)
        inlineSubmuscleMapProvider = CachedSubmuscleMapProvider(
            source = object : SubmuscleMapSource {
                override val assetPath: String = "inline_fixture"
                override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult =
                    SubmuscleMapLoadResult.Found(buildInlineFixtureJson())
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
            viewModelStore.clear()
        } finally {
            try {
                exerciseDb.close()
            } finally {
                Dispatchers.resetMain()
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
                    key = "GIFSET:9999",
                    source = "GIFSET",
                    sourceId = "9999",
                    name = "Barbell Curl",
                    nameSearch = "barbell curl",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = null,
                    level = null,
                    bodyPart = "upper arms",
                    force = null,
                    mechanic = null,
                    instructions = """["Curl barbell upward."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:0018",
                    source = "GIFSET",
                    sourceId = "0018",
                    name = "Dumbbell Overhead Triceps Extension",
                    nameSearch = "dumbbell overhead triceps extension",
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
                    key = "GIFSET:0030",
                    source = "GIFSET",
                    sourceId = "0030",
                    name = "Cable Pushdown",
                    nameSearch = "cable pushdown",
                    equipment = "cable",
                    equipmentRaw = "cable",
                    category = null,
                    level = null,
                    bodyPart = "upper arms",
                    force = null,
                    mechanic = null,
                    instructions = """["Push cable down."]""",
                    mediaType = "NONE"
                ),
                ExerciseRecordEntity(
                    key = "GIFSET:0086",
                    source = "GIFSET",
                    sourceId = "0086",
                    name = "Barbell Shoulder Press",
                    nameSearch = "barbell shoulder press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = null,
                    level = null,
                    bodyPart = "shoulders",
                    force = null,
                    mechanic = null,
                    instructions = """["Press barbell overhead."]""",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0088", muscle = "calves", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0108", muscle = "calves", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:9999", muscle = "biceps", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0018", muscle = "triceps", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0030", muscle = "triceps", role = "PRIMARY"),
                ExerciseMuscleEntity(exerciseKey = "GIFSET:0086", muscle = "shoulders", role = "PRIMARY")
            )
        )
    }

    private fun createWorkoutsVm(
        key: String = "workouts",
        mapProvider: SubmuscleMapProvider = inlineSubmuscleMapProvider
    ): WorkoutsViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WorkoutsViewModel(
                    exerciseRepository = spyRepo,
                    appSettings = appSettings,
                    glbAssetSource = fakeGlbSource(),
                    meshMapProvider = meshMapProvider,
                    ioDispatcher = Dispatchers.Unconfined,
                    submuscleMapProvider = mapProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[key, WorkoutsViewModel::class.java]
    }

    private fun createDetailVm(
        exerciseKey: String,
        storeKey: String = "detail",
        mapProvider: SubmuscleMapProvider = inlineSubmuscleMapProvider
    ): ExerciseDetailViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ExerciseDetailViewModel(
                    savedStateHandle = SavedStateHandle(mapOf("key" to exerciseKey)),
                    exerciseRepository = spyRepo,
                    appSettings = appSettings,
                    glbAssetSource = fakeGlbSource(),
                    meshMapProvider = meshMapProvider,
                    ioDispatcher = Dispatchers.Unconfined,
                    submuscleMapProvider = mapProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[storeKey, ExerciseDetailViewModel::class.java]
    }

    private fun createLabVm(
        isDebugBuild: Boolean = false,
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
                    exerciseRepository = spyRepo,
                    isDebugBuild = isDebugBuild,
                    appSettings = appSettings,
                    submuscleMapProvider = mapProvider,
                    meshMapProvider = meshProvider
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[storeKey, Muscle3dLabViewModel::class.java]
    }

    private suspend fun drainCoroutinesAndLooper() {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        yield()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun `Condition 5 - observeAllExerciseKeys is NOT collected in GROUPS or when screens are invisible`() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val workoutsVm = createWorkoutsVm("w1")
        val labVm = createLabVm(isDebugBuild = false, storeKey = "l1")

        val workoutsJob = launch(testDispatcher) { workoutsVm.uiState.collect {} }
        val labJob = launch(testDispatcher) { labVm.uiState.collect {} }
        drainCoroutinesAndLooper()

        // Even if screens are visible, GROUPS mode must never subscribe to observeAllExerciseKeys
        workoutsVm.setScreenVisible(true)
        labVm.setScreenVisible(true)
        drainCoroutinesAndLooper()
        assertEquals(0, spyRepo.subscriptionCount.get())
        assertEquals(0, spyRepo.activeCollectors.get())

        // Hidden screens in DETAILED mode also must not subscribe
        workoutsVm.setScreenVisible(false)
        labVm.setScreenVisible(false)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        drainCoroutinesAndLooper()
        assertEquals(0, spyRepo.subscriptionCount.get())
        assertEquals(0, spyRepo.activeCollectors.get())

        // Visible + DETAILED subscribes cleanly (once per screen)
        workoutsVm.setScreenVisible(true)
        drainCoroutinesAndLooper()
        assertEquals(1, spyRepo.activeCollectors.get())
        labVm.setScreenVisible(true)
        drainCoroutinesAndLooper()
        assertEquals(2, spyRepo.activeCollectors.get())

        // Leaving screen or switching back to GROUPS cancels collection immediately
        labVm.setScreenVisible(false)
        drainCoroutinesAndLooper()
        assertEquals(1, spyRepo.activeCollectors.get())
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        drainCoroutinesAndLooper()
        assertEquals(0, spyRepo.activeCollectors.get())

        workoutsJob.cancel()
        labJob.cancel()
    }

    @Test
    fun `Condition 2 - Workouts Detailed mode respects Include secondary toggle and falls back to region only when empty`() = runBlocking {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)

        val vm = createWorkoutsVm()
        vm.setScreenVisible(true)
        val collector = launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.first {
            it.muscle3dBundleState is Muscle3dBundleState.Ready && it.submuscleMap != null
        }

        // Tap Soleus muscle.l (node 0): GIFSET:0088 is primary SOLEUS; GIFSET:0108 is secondary SOLEUS
        vm.on3dMeshPicked(0)
        val soleusPrimaryOnly = vm.uiState.first {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("SOLEUS") &&
                it.exercises.map { ex -> ex.key } == listOf("GIFSET:0088")
        }
        assertFalse(soleusPrimaryOnly.includeSecondary)
        assertNull(soleusPrimaryOnly.selectedSubmuscleFallbackRegion)

        // Toggle Include secondary ON: primary first (0088), then secondary (0108)
        vm.setIncludeSecondary(true)
        val soleusWithSecondary = vm.uiState.first {
            it.includeSecondary &&
                it.exercises.map { ex -> ex.key } == listOf("GIFSET:0088", "GIFSET:0108")
        }
        assertNull(soleusWithSecondary.selectedSubmuscleFallbackRegion)

        // Tap Tibialis posterior muscle.l (node 3): 0 exercises in seeded DB -> falls back to CALVES region with notice
        vm.on3dMeshPicked(3)
        val tibPostFallback = vm.uiState.first {
            it.selectedSubmuscleFallbackRegion == MuscleRegion.CALVES &&
                it.exercises.map { ex -> ex.key }.sorted() == listOf("GIFSET:0088", "GIFSET:0108")
        }
        assertEquals(listOf("TIBIALIS_POSTERIOR"), tibPostFallback.selectedSubmuscleGroups.map { it.id })

        // Tap Long head of biceps brachii.l (node 4, omitted from inline fixture) -> falls back to BICEPS region with notice
        vm.on3dMeshPicked(4)
        val bicepsFallback = vm.uiState.first {
            it.selectedSubmuscleFallbackRegion == MuscleRegion.BICEPS &&
                it.selectedSubmuscleGroups.isEmpty() &&
                it.exercises.map { ex -> ex.key } == listOf("GIFSET:9999")
        }
        assertEquals(MuscleRegion.BICEPS, bicepsFallback.selectedRegion)

        // Switch back to GROUPS mode: clears detailed state and behaves identically to Groups
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        drainCoroutinesAndLooper()
        vm.on3dMeshPicked(0)
        val groupsState = vm.uiState.first {
            it.muscleMappingMode == MuscleMappingMode.GROUPS &&
                it.selectedRegion == MuscleRegion.CALVES &&
                it.exercises.map { ex -> ex.key }.sorted() == listOf("GIFSET:0088", "GIFSET:0108")
        }
        assertTrue(groupsState.selectedSubmuscleGroups.isEmpty())
        assertNull(groupsState.selectedSubmuscleFallbackRegion)

        collector.cancel()
    }

    @Test
    fun `Condition 3 - ExerciseDetail Detailed mode highlights submuscle groups and falls back on unmapped meshes`() = runBlocking {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)

        // GIFSET:0108 has primary=GASTROCNEMIUS, secondary=SOLEUS in inline fixture
        val mappedVm = createDetailVm("GIFSET:0108", storeKey = "detail_mapped")
        val collector = launch(testDispatcher) { mappedVm.uiState.collect {} }

        val state = mappedVm.uiState.first {
            it is ExerciseDetailUiState.Success &&
                it.usesDetailedExerciseHighlight &&
                it.muscle3dBundleState is Muscle3dBundleState.Ready
        } as ExerciseDetailUiState.Success
        assertEquals(listOf("GASTROCNEMIUS"), state.detailedPrimaryGroups.map { it.id })
        assertEquals(listOf("SOLEUS"), state.detailedSecondaryGroups.map { it.id })
        assertTrue("Soleus muscle.l" in state.detailedSecondaryMeshes)
        assertTrue("Lateral head of gastrocnemius.l" in state.detailedPrimaryMeshes)

        // Tap mapped mesh Soleus muscle.l (node 0) -> caption includes sub-muscle label and highlights soleus meshes
        mappedVm.on3dMeshPicked(0)
        val afterSoleusTap = mappedVm.uiState.first {
            it is ExerciseDetailUiState.Success && it.tappedMeshCaption?.rawMeshName == "Soleus muscle.l"
        } as ExerciseDetailUiState.Success
        assertEquals(listOf("Soleus"), afterSoleusTap.tappedMeshCaption?.submuscleGroupLabels)
        assertEquals(setOf("Soleus muscle.l", "Soleus muscle.r"), afterSoleusTap.tappedSubmuscleMeshes)

        // Tap unmapped mesh in inline fixture Long head of biceps brachii.l (node 4) -> empty submuscle labels, falls back to BICEPS region
        mappedVm.on3dMeshPicked(4)
        val afterBicepsTap = mappedVm.uiState.first {
            it is ExerciseDetailUiState.Success && it.tappedMeshCaption?.rawMeshName == "Long head of biceps brachii.l"
        } as ExerciseDetailUiState.Success
        assertTrue(afterBicepsTap.tappedMeshCaption?.submuscleGroupLabels.orEmpty().isEmpty())
        assertEquals(MuscleRegion.BICEPS, afterBicepsTap.tappedMeshCaption?.region)
        assertTrue(afterBicepsTap.tappedSubmuscleMeshes.isEmpty())

        // Unmapped exercise (GIFSET:9999) preserves region-level highlighting
        val unmappedVm = createDetailVm("GIFSET:9999", storeKey = "detail_unmapped")
        val unmappedCollector = launch(testDispatcher) { unmappedVm.uiState.collect {} }
        val unmappedState = unmappedVm.uiState.first { it is ExerciseDetailUiState.Success } as ExerciseDetailUiState.Success
        assertFalse(unmappedState.usesDetailedExerciseHighlight)
        assertTrue(unmappedState.detailedPrimaryGroups.isEmpty())

        collector.cancel()
        unmappedCollector.cancel()
    }

    @Test
    fun `C4 - Workouts and ExerciseDetail multi-group mesh tap lists both groups primary before secondary without duplicates`() = runBlocking {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)

        val workoutsVm = createWorkoutsVm(key = "workouts_multigroup")
        workoutsVm.setScreenVisible(true)
        val workoutsCollector = launch(testDispatcher) { workoutsVm.uiState.collect {} }
        workoutsVm.uiState.first {
            it.muscle3dBundleState is Muscle3dBundleState.Ready && it.submuscleMap != null
        }

        // Tap Long head of triceps brachii.l (node 6 -> TRICEPS_BRACHII + TRICEPS_LONG_HEAD)
        workoutsVm.on3dMeshPicked(6)
        val primaryOnly = workoutsVm.uiState.first {
            it.selectedSubmuscleGroups.map { g -> g.id }.toSet() == setOf("TRICEPS_BRACHII", "TRICEPS_LONG_HEAD") &&
                !it.includeSecondary &&
                it.exercises.isNotEmpty()
        }
        // Alphabetical within primary: Cable Pushdown (0030), Dumbbell Overhead Triceps Extension (0018); 0018 appears once despite being in both groups
        assertEquals(listOf("GIFSET:0030", "GIFSET:0018"), primaryOnly.exercises.map { it.key })

        // Toggle Include secondary ON -> primary (0030, 0018) before secondary (0086), zero duplicates
        workoutsVm.setIncludeSecondary(true)
        val withSecondary = workoutsVm.uiState.first {
            it.includeSecondary && it.exercises.size == 3
        }
        assertEquals(listOf("GIFSET:0030", "GIFSET:0018", "GIFSET:0086"), withSecondary.exercises.map { it.key })

        // ExerciseDetail for GIFSET:0018 shows both primary groups and multi-group tap highlights union of both groups' meshes
        val detailVm = createDetailVm("GIFSET:0018", storeKey = "detail_multigroup")
        val detailCollector = launch(testDispatcher) { detailVm.uiState.collect {} }
        val detailReady = detailVm.uiState.first {
            it is ExerciseDetailUiState.Success &&
                it.usesDetailedExerciseHighlight &&
                it.muscle3dBundleState is Muscle3dBundleState.Ready
        } as ExerciseDetailUiState.Success
        assertEquals(listOf("TRICEPS_LONG_HEAD", "TRICEPS_BRACHII"), detailReady.detailedPrimaryGroups.map { it.id })

        detailVm.on3dMeshPicked(6)
        val afterTricepsTap = detailVm.uiState.first {
            it is ExerciseDetailUiState.Success && it.tappedMeshCaption?.rawMeshName == "Long head of triceps brachii.l"
        } as ExerciseDetailUiState.Success
        assertEquals(
            listOf("Triceps brachii (all heads)", "Triceps long head"),
            afterTricepsTap.tappedMeshCaption?.submuscleGroupLabels
        )
        assertTrue("Lateral head of triceps brachii.l" in afterTricepsTap.tappedSubmuscleMeshes)
        assertTrue("Long head of triceps brachii.l" in afterTricepsTap.tappedSubmuscleMeshes)
        assertTrue("Medial head of triceps brachii.l" in afterTricepsTap.tappedSubmuscleMeshes)

        workoutsCollector.cancel()
        detailCollector.cancel()
    }

    @Test
    fun `Condition 4 - SubmuscleLabCoverage computes pack splits, confidence, N of M unmatched keys, and non-debug lab report`() = runBlocking {
        val realMap = (realSubmuscleMapProvider.getSubmuscleMap() as SubmuscleMapResult.Success).map
        val seededKeys = setOf("GIFSET:0088", "GIFSET:0108", "GIFSET:9999", "GIFSET:0018", "GIFSET:0030", "GIFSET:0086")

        // Partial imported keys -> N unmatched > 0
        val partialReport = SubmuscleLabCoverage.compute(
            submuscleMap = realMap,
            importedExerciseKeys = setOf("GIFSET:0088", "GIFSET:0108", "PHOTOSET:Seated_Calf_Raise")
        )
        assertEquals(realMap.exercises.size, partialReport.mapTotalExercises)
        assertTrue(partialReport.unmatchedKeysCount > 0)
        assertTrue(partialReport.unmatchedKeysPreview.size <= SubmuscleLabCoverage.UNMATCHED_PREVIEW_LIMIT)
        assertEquals(
            realMap.exercises.size,
            partialReport.confidenceCounts.high + partialReport.confidenceCounts.medium + partialReport.confidenceCounts.low
        )
        val soleusRow = partialReport.rows.first { it.group.id == "SOLEUS" }
        assertEquals(listOf("PHOTOSET", "GIFSET"), soleusRow.packCounts.map { it.pack })
        assertTrue(soleusRow.packCounts.sumOf { it.primaryCount } > 0)

        // Full matching keys -> N == 0
        val fullReport = SubmuscleLabCoverage.compute(
            submuscleMap = realMap,
            importedExerciseKeys = realMap.exercises.keys
        )
        assertEquals(0, fullReport.unmatchedKeysCount)
        assertTrue(fullReport.unmatchedKeysPreview.isEmpty())

        // Lab VM exposes submuscleCoverageReport even with isDebugBuild = false ONLY when DETAILED && visible
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val labVm = createLabVm(isDebugBuild = false, storeKey = "lab_release", mapProvider = realSubmuscleMapProvider)
        labVm.setScreenVisible(true)
        val labJob = launch(testDispatcher) { labVm.uiState.collect {} }
        val ready = labVm.uiState.first {
            it is Muscle3dLabUiState.Ready && it.submuscleCoverageReport != null
        } as Muscle3dLabUiState.Ready
        assertNull("Debug region table stays gated on BuildConfig.DEBUG", ready.coverageReport)
        val vmReport = ready.submuscleCoverageReport
        assertNotNull("Detailed lab table must not be gated on BuildConfig.DEBUG", vmReport)
        val expectedMatchedInDb = seededKeys.count { it in realMap.exercises }
        assertEquals(realMap.exercises.size - expectedMatchedInDb, vmReport!!.unmatchedKeysCount)

        labJob.cancel()
    }

    @Test
    fun `12C - inline parentheses mesh tap, Pec cross-reference ordering, and unmapped chest fallback work in Detailed mode`() = runBlocking {
        withTimeout(10_000) {
            val dao = exerciseDb.exerciseDao()
            dao.insertExercises(
                listOf(
                    ExerciseRecordEntity(
                        key = "GIFSET:0025",
                        source = "GIFSET",
                        sourceId = "0025",
                        name = "Bench Press",
                        nameSearch = "bench press",
                        equipment = "barbell",
                        equipmentRaw = "barbell",
                        category = null,
                        level = null,
                        bodyPart = "chest",
                        force = null,
                        mechanic = null,
                        instructions = """["Press barbell from chest."]""",
                        mediaType = "NONE"
                    ),
                    ExerciseRecordEntity(
                        key = "GIFSET:0047",
                        source = "GIFSET",
                        sourceId = "0047",
                        name = "Incline Barbell Bench Press",
                        nameSearch = "incline barbell bench press",
                        equipment = "barbell",
                        equipmentRaw = "barbell",
                        category = null,
                        level = null,
                        bodyPart = "chest",
                        force = null,
                        mechanic = null,
                        instructions = """["Press barbell on incline bench."]""",
                        mediaType = "NONE"
                    ),
                    ExerciseRecordEntity(
                        key = "GIFSET:0155",
                        source = "GIFSET",
                        sourceId = "0155",
                        name = "Chest Dip",
                        nameSearch = "chest dip",
                        equipment = "bodyweight",
                        equipmentRaw = "bodyweight",
                        category = null,
                        level = null,
                        bodyPart = "chest",
                        force = null,
                        mechanic = null,
                        instructions = """["Dip with forward lean."]""",
                        mediaType = "NONE"
                    )
                )
            )
            dao.insertMuscles(
                listOf(
                    ExerciseMuscleEntity(exerciseKey = "GIFSET:0025", muscle = "chest", role = "PRIMARY"),
                    ExerciseMuscleEntity(exerciseKey = "GIFSET:0047", muscle = "chest", role = "PRIMARY"),
                    ExerciseMuscleEntity(exerciseKey = "GIFSET:0155", muscle = "chest", role = "PRIMARY")
                )
            )

            appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
            appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)

            val workoutsVm = createWorkoutsVm(key = "workouts_12c")
            workoutsVm.setScreenVisible(true)
            val workoutsCollector = launch(testDispatcher) { workoutsVm.uiState.collect {} }
            workoutsVm.uiState.first {
                it.muscle3dBundleState is Muscle3dBundleState.Ready && it.submuscleMap != null
            }

            // Tap parentheses mesh "(Abdominal part of pectoralis major muscle).l" (node 8) -> PEC_STERNAL primary only
            workoutsVm.on3dMeshPicked(8)
            val primaryOnly = workoutsVm.uiState.first {
                it.selectedSubmuscleGroups.map { g -> g.id } == listOf("PEC_STERNAL") &&
                    !it.includeSecondary &&
                    it.exercises.map { ex -> ex.key } == listOf("GIFSET:0025", "GIFSET:0155")
            }
            assertNull(primaryOnly.selectedSubmuscleFallbackRegion)

            // Toggle Include secondary ON -> primary (0025, 0155) before secondary (0047), zero duplicates
            workoutsVm.setIncludeSecondary(true)
            val withSecondary = workoutsVm.uiState.first {
                it.includeSecondary &&
                    it.exercises.map { ex -> ex.key } == listOf("GIFSET:0025", "GIFSET:0155", "GIFSET:0047")
            }
            assertNull(withSecondary.selectedSubmuscleFallbackRegion)

            // Tap unmapped CHEST mesh "Pectoralis minor muscle.l" (node 9) -> falls back to CHEST region with notice
            workoutsVm.on3dMeshPicked(9)
            val chestFallback = workoutsVm.uiState.first {
                it.selectedSubmuscleFallbackRegion == MuscleRegion.CHEST &&
                    it.selectedSubmuscleGroups.isEmpty() &&
                    it.exercises.map { ex -> ex.key } == listOf("GIFSET:0025", "GIFSET:0155", "GIFSET:0047")
            }
            assertEquals(MuscleRegion.CHEST, chestFallback.selectedRegion)

            // ExerciseDetail for GIFSET:0047: tapping parentheses mesh highlights PEC_STERNAL meshes and formats caption
            val detailVm = createDetailVm("GIFSET:0047", storeKey = "detail_12c_pec")
            val detailCollector = launch(testDispatcher) { detailVm.uiState.collect {} }
            detailVm.uiState.first {
                it is ExerciseDetailUiState.Success &&
                    it.usesDetailedExerciseHighlight &&
                    it.muscle3dBundleState is Muscle3dBundleState.Ready
            }
            detailVm.on3dMeshPicked(8)
            val afterTap = detailVm.uiState.first {
                it is ExerciseDetailUiState.Success &&
                    it.tappedMeshCaption?.rawMeshName == "(Abdominal part of pectoralis major muscle).l"
            } as ExerciseDetailUiState.Success
            assertEquals(
                listOf("Mid and lower chest (sternocostal and abdominal parts of pectoralis major)"),
                afterTap.tappedMeshCaption?.submuscleGroupLabels
            )
            assertTrue("(Abdominal part of pectoralis major muscle).l" in afterTap.tappedSubmuscleMeshes)
            assertTrue("(Abdominal part of pectoralis major muscle).r" in afterTap.tappedSubmuscleMeshes)
            assertTrue("Sternocostal head of pectoralis major muscle.l" in afterTap.tappedSubmuscleMeshes)

            workoutsCollector.cancel()
            detailCollector.cancel()
        }
    }

    @Test
    fun `12D - inline adductor minimus, quad primary-before-secondary, and lazy Lab per-mesh ViewModel state`() = runBlocking {
        withTimeout(10_000) {
            val dao = exerciseDb.exerciseDao()
            dao.insertPackMeta(
                ExercisePackMetaEntity(
                    source = "PHOTOSET",
                    dataVersion = 1,
                    displayName = "Photo Pack",
                    mediaType = "PHOTO",
                    mediaFolder = "images",
                    packFolder = "photoset"
                )
            )
            dao.insertExercises(
                listOf(
                    ExerciseRecordEntity(
                        key = "GIFSET:0024",
                        source = "GIFSET",
                        sourceId = "0024",
                        name = "Barbell Back Squat",
                        nameSearch = "barbell back squat",
                        equipment = "barbell",
                        equipmentRaw = "barbell",
                        category = null,
                        level = null,
                        bodyPart = "upper legs",
                        force = null,
                        mechanic = null,
                        instructions = """["Squat down with barbell."]""",
                        mediaType = "NONE"
                    ),
                    ExerciseRecordEntity(
                        key = "PHOTOSET:Leg_Extensions",
                        source = "PHOTOSET",
                        sourceId = "Leg_Extensions",
                        name = "Leg Extensions",
                        nameSearch = "leg extensions",
                        equipment = "machine",
                        equipmentRaw = "machine",
                        category = null,
                        level = null,
                        bodyPart = "upper legs",
                        force = null,
                        mechanic = null,
                        instructions = """["Extend knees on machine."]""",
                        mediaType = "NONE"
                    ),
                    ExerciseRecordEntity(
                        key = "GIFSET:3142",
                        source = "GIFSET",
                        sourceId = "3142",
                        name = "Sumo Squat",
                        nameSearch = "sumo squat",
                        equipment = "bodyweight",
                        equipmentRaw = "bodyweight",
                        category = null,
                        level = null,
                        bodyPart = "upper legs",
                        force = null,
                        mechanic = null,
                        instructions = """["Squat with wide stance."]""",
                        mediaType = "NONE"
                    )
                )
            )
            dao.insertMuscles(
                listOf(
                    ExerciseMuscleEntity(exerciseKey = "GIFSET:0024", muscle = "quads", role = "PRIMARY"),
                    ExerciseMuscleEntity(exerciseKey = "PHOTOSET:Leg_Extensions", muscle = "quads", role = "PRIMARY"),
                    ExerciseMuscleEntity(exerciseKey = "GIFSET:3142", muscle = "adductors", role = "PRIMARY")
                )
            )

            // 1. Groups mode & invisible Detailed must keep meshCoverageUi == null
            appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
            val labVm = createLabVm(
                isDebugBuild = false,
                storeKey = "lab_12d_mesh",
                mapProvider = inlineSubmuscleMapProvider,
                meshProvider = meshMapProvider
            )
            val labJob = launch(testDispatcher) { labVm.uiState.collect {} }
            labVm.setScreenVisible(true)
            drainCoroutinesAndLooper()
            val groupsLab = labVm.uiState.first { it is Muscle3dLabUiState.Ready } as Muscle3dLabUiState.Ready
            assertEquals(null, groupsLab.meshCoverageUi)

            labVm.setScreenVisible(false)
            appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
            drainCoroutinesAndLooper()
            val hiddenLab = labVm.uiState.first { it is Muscle3dLabUiState.Ready } as Muscle3dLabUiState.Ready
            assertEquals(null, hiddenLab.meshCoverageUi)

            // Making Lab visible in DETAILED populates meshCoverageUi (collapsed by default) and keeps sort/region state in VM
            labVm.setScreenVisible(true)
            val readyMeshLab = labVm.uiState.first {
                it is Muscle3dLabUiState.Ready && it.meshCoverageUi != null
            } as Muscle3dLabUiState.Ready
            val collapsedUi = readyMeshLab.meshCoverageUi!!
            assertFalse(collapsedUi.isExpanded)
            assertTrue(collapsedUi.totalMeshCount > 0)
            assertTrue(collapsedUi.mappedMeshCount > 0)
            assertTrue(collapsedUi.regionSections.isEmpty())

            labVm.onToggleMeshCoverageExpanded()
            val expandedUi = labVm.uiState.first {
                it is Muscle3dLabUiState.Ready && it.meshCoverageUi?.isExpanded == true
            } as Muscle3dLabUiState.Ready
            assertEquals(SubmuscleMeshSortMode.BY_REGION, expandedUi.meshCoverageUi?.sortMode)
            assertTrue(expandedUi.meshCoverageUi!!.regionSections.isNotEmpty())

            labVm.onToggleMeshCoverageRegion("ADDUCTORS")
            val regionExpanded = labVm.uiState.first {
                it is Muscle3dLabUiState.Ready && "ADDUCTORS" in (it.meshCoverageUi?.expandedRegionKeys ?: emptySet())
            } as Muscle3dLabUiState.Ready
            assertTrue("ADDUCTORS" in regionExpanded.meshCoverageUi!!.expandedRegionKeys)

            labVm.onMeshCoverageSortModeChange(SubmuscleMeshSortMode.EXERCISES_DESC)
            val sortedUi = labVm.uiState.first {
                it is Muscle3dLabUiState.Ready && it.meshCoverageUi?.sortMode == SubmuscleMeshSortMode.EXERCISES_DESC
            } as Muscle3dLabUiState.Ready
            assertTrue(sortedUi.meshCoverageUi!!.flatRows.isNotEmpty())
            labJob.cancel()

            // 2. Workouts & Detail 12D inline flow: Adductor minimus & Quad / Rectus femoris
            appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
            val workoutsVm = createWorkoutsVm(key = "workouts_12d")
            workoutsVm.setScreenVisible(true)
            val workoutsCollector = launch(testDispatcher) { workoutsVm.uiState.collect {} }
            workoutsVm.uiState.first {
                it.muscle3dBundleState is Muscle3dBundleState.Ready && it.submuscleMap != null
            }

            // Tap "(Adductor minimus).l" (node 10) -> ADDUCTORS_GROUP
            workoutsVm.on3dMeshPicked(10)
            val addMatched = workoutsVm.uiState.first {
                it.selectedSubmuscleGroups.map { g -> g.id } == listOf("ADDUCTORS_GROUP") &&
                    it.exercises.map { ex -> ex.key } == listOf("GIFSET:3142")
            }
            assertNull(addMatched.selectedSubmuscleFallbackRegion)

            // Tap "Rectus femoris muscle.l" (node 11): primary only -> Leg Extensions
            workoutsVm.on3dMeshPicked(11)
            val rfPrimary = workoutsVm.uiState.first {
                it.selectedSubmuscleGroups.map { g -> g.id } == listOf("RECTUS_FEMORIS") &&
                    !it.includeSecondary &&
                    it.exercises.map { ex -> ex.key } == listOf("PHOTOSET:Leg_Extensions")
            }
            assertNull(rfPrimary.selectedSubmuscleFallbackRegion)

            // Toggle includeSecondary ON -> Leg Extensions (primary) before Barbell Back Squat + Sumo Squat (secondary), zero dupes
            workoutsVm.setIncludeSecondary(true)
            val rfWithSec = workoutsVm.uiState.first {
                it.includeSecondary && it.exercises.size == 3
            }
            assertEquals("PHOTOSET:Leg_Extensions", rfWithSec.exercises.first().key)
            assertEquals(3, rfWithSec.exercises.map { it.key }.distinct().size)

            // Exercise Detail tap on "(Adductor minimus).l" formats caption with ADDUCTORS_GROUP label
            val detailVm = createDetailVm("GIFSET:3142", storeKey = "detail_12d_add")
            val detailCollector = launch(testDispatcher) { detailVm.uiState.collect {} }
            detailVm.uiState.first {
                it is ExerciseDetailUiState.Success &&
                    it.usesDetailedExerciseHighlight &&
                    it.muscle3dBundleState is Muscle3dBundleState.Ready
            }
            detailVm.on3dMeshPicked(10)
            val afterAddTap = detailVm.uiState.first {
                it is ExerciseDetailUiState.Success &&
                    it.tappedMeshCaption?.rawMeshName == "(Adductor minimus).l"
            } as ExerciseDetailUiState.Success
            assertEquals(
                listOf("Hip adductors (adductor magnus, longus, brevis, gracilis, pectineus)"),
                afterAddTap.tappedMeshCaption?.submuscleGroupLabels
            )
            assertTrue("(Adductor minimus).r" in afterAddTap.tappedSubmuscleMeshes)

            workoutsCollector.cancel()
            detailCollector.cancel()
        }
    }
}
