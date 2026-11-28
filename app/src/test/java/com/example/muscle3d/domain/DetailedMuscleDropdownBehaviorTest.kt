package com.example.muscle3d.domain

import android.content.Context
import android.os.Looper
import androidx.room.Room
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
import com.example.workouts.ui.WorkoutsUiState
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.CoroutineScope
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DetailedMuscleDropdownBehaviorTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var repo: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var inlineSubmuscleMapProvider: SubmuscleMapProvider
    private lateinit var inlineMuscleInfoProvider: MuscleInfoProvider

    private val testGlbBytes: ByteArray by lazy {
        Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf(
                "Soleus muscle.l",                          // 0 -> SOLEUS / CALVES
                "Lateral head of gastrocnemius.l",          // 1 -> GASTROCNEMIUS / CALVES
                "Sternocostal head of pectoralis major muscle.l", // 2 -> PEC_STERNAL / CHEST
                "Clavicular head of pectoralis major muscle.l",   // 3 -> PEC_CLAVICULAR / CHEST
                "Long head of biceps brachii.l"             // 4 -> BICEPS_BRACHII / BICEPS
            )
        )
    }

    private fun fakeGlbSource(): GlbAssetSource = object : GlbAssetSource {
        override val assetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH
        override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(testGlbBytes)
    }

    private fun buildInlineMeshMapJson(): String = """
        {
          "version": 1,
          "model": "test",
          "source": "inline",
          "note": "inline",
          "regions": {
            "CHEST": [
              "Sternocostal head of pectoralis major muscle.l",
              "Clavicular head of pectoralis major muscle.l"
            ],
            "BICEPS": [
              "Long head of biceps brachii.l"
            ],
            "CALVES": [
              "Soleus muscle.l",
              "Lateral head of gastrocnemius.l"
            ]
          },
          "unmapped": []
        }
    """.trimIndent()

    private fun buildInlineSubmuscleJson(): String = """
        {
          "version": 4,
          "scope": "dropdown-behavior-fixture",
          "note": "inline fixture",
          "groups": {
            "PEC_STERNAL": {
              "label": "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
              "meshes": ["Sternocostal head of pectoralis major muscle.l"]
            },
            "PEC_CLAVICULAR": {
              "label": "Upper chest (clavicular head)",
              "meshes": ["Clavicular head of pectoralis major muscle.l"]
            },
            "BICEPS_BRACHII": {
              "label": "Biceps brachii (both heads)",
              "meshes": ["Long head of biceps brachii.l"]
            },
            "SOLEUS": {
              "label": "Soleus",
              "meshes": ["Soleus muscle.l"]
            },
            "GASTROCNEMIUS": {
              "label": "Gastrocnemius",
              "meshes": ["Lateral head of gastrocnemius.l"]
            }
          },
          "exercises": {
            "PHOTOSET:001": { "p": ["SOLEUS"], "s": ["GASTROCNEMIUS"], "c": "high" },
            "PHOTOSET:002": { "p": ["PEC_STERNAL"], "s": ["PEC_CLAVICULAR"], "c": "high" },
            "GIFSET:001": { "p": ["GASTROCNEMIUS"], "s": ["SOLEUS"], "c": "high" },
            "GIFSET:002": { "p": ["SOLEUS"], "s": [], "c": "medium" },
            "GIFSET:003": { "p": ["BICEPS_BRACHII"], "s": ["PEC_STERNAL"], "c": "medium" },
            "GIFSET:004": { "p": ["PEC_STERNAL"], "s": ["SOLEUS"], "c": "high" }
          }
        }
    """.trimIndent()

    private fun buildInlineMuscleInfoJson(): String = """
        {
          "version": 1,
          "note": "inline",
          "muscles": {
            "Soleus muscle": {
              "name": "Soleus",
              "origin": "Posterior fibula and soleal line of tibia",
              "insertion": "Posterior calcaneus via Achilles tendon",
              "action": "Plantarflexes ankle"
            }
          }
        }
    """.trimIndent()

    private class CountingMeshMapSource(
        private val jsonText: String
    ) : Muscle3dMeshMapSource {
        override val assetPath: String = "inline_mesh_map.json"
        val readCalls = AtomicInteger(0)
        override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult {
            readCalls.incrementAndGet()
            return Muscle3dMeshMapLoadResult.Found(jsonText)
        }
    }

    private fun createMeshMapProvider(source: Muscle3dMeshMapSource = CountingMeshMapSource(buildInlineMeshMapJson())): CachedMuscle3dMeshMapProvider =
        CachedMuscle3dMeshMapProvider(source = source, ioDispatcher = testDispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)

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
        inlineSubmuscleMapProvider = CachedSubmuscleMapProvider(
            source = object : SubmuscleMapSource {
                override val assetPath: String = "inline_submuscle_map.json"
                override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult =
                    SubmuscleMapLoadResult.Found(buildInlineSubmuscleJson())
            },
            ioDispatcher = testDispatcher
        )
        inlineMuscleInfoProvider = CachedMuscleInfoProvider(
            source = object : MuscleInfoSource {
                override val assetPath: String = "inline_muscle_info.json"
                override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult =
                    MuscleInfoLoadResult.Found(buildInlineMuscleInfoJson())
            },
            ioDispatcher = testDispatcher
        )
        runBlocking { seedExercises() }
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        Dispatchers.resetMain()
    }

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity("PHOTOSET", 1, "Photo Pack", "PHOTOS", "images", "photos")
        )
        dao.insertPackMeta(
            ExercisePackMetaEntity("GIFSET", 1, "GIF Pack", "GIF", "media", "gif")
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity("PHOTOSET:001", "PHOTOSET", "001", "Seated Calf Raise", "seated calf raise", "machine", "machine", null, null, "lower legs", null, null, "[]", "NONE"),
                ExerciseRecordEntity("PHOTOSET:002", "PHOTOSET", "002", "Bench Press", "bench press", "barbell", "barbell", null, null, "chest", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:001", "GIFSET", "001", "Standing Calf Raise", "standing calf raise", "bodyweight", "bodyweight", null, null, "lower legs", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:002", "GIFSET", "002", "Donkey Calf Raise", "donkey calf raise", "dumbbell", "dumbbell", null, null, "lower legs", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:003", "GIFSET", "003", "Dumbbell Curl", "dumbbell curl", "dumbbell", "dumbbell", null, null, "upper arms", null, null, "[]", "NONE"),
                ExerciseRecordEntity("GIFSET:004", "GIFSET", "004", "Cable Fly", "cable fly", "cable", "cable", null, null, "chest", null, null, "[]", "NONE")
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("PHOTOSET:001", "calves", "PRIMARY"),
                ExerciseMuscleEntity("PHOTOSET:002", "chest", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:001", "calves", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:002", "calves", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:003", "biceps", "PRIMARY"),
                ExerciseMuscleEntity("GIFSET:004", "chest", "PRIMARY")
            )
        )
    }

    private fun createVm(
        repository: ExerciseRepository = repo,
        submuscleProvider: SubmuscleMapProvider? = inlineSubmuscleMapProvider,
        meshProvider: Muscle3dMeshMapProvider? = createMeshMapProvider(),
        infoProvider: MuscleInfoProvider? = inlineMuscleInfoProvider
    ): WorkoutsViewModel = WorkoutsViewModel(
        exerciseRepository = repository,
        appSettings = appSettings,
        glbAssetSource = fakeGlbSource(),
        meshMapProvider = meshProvider,
        ioDispatcher = testDispatcher,
        submuscleMapProvider = submuscleProvider,
        muscleInfoProvider = infoProvider
    )

    private suspend fun <T> Flow<T>.firstWithTimeout(
        timeoutMs: Long = 10_000L,
        predicate: (T) -> Boolean
    ): T = withTimeout(timeoutMs) {
        first { value ->
            shadowOf(Looper.getMainLooper()).idle()
            predicate(value)
        }
    }

    private fun CoroutineScope.collectState(vm: WorkoutsViewModel) =
        launch(testDispatcher) { vm.uiState.collect {} }

    @Test
    fun c1_groupsMode_regionTapKeepsCoarseSelectedMuscle_and_detailedSectionsAreNull() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout { it.exercises.size == 6 }
        vm.onMuscleSelected("biceps")
        val bicepsState = vm.uiState.firstWithTimeout { it.selectedMuscle == "biceps" && it.exercises.size == 1 }
        assertNull(bicepsState.detailedMuscleDropdownSections)

        // Groups mode 2D region tap preserves coarse selectedMuscle (byte-for-byte 12E.1 behaviour)
        vm.selectRegion(MuscleRegion.BICEPS)
        val afterRegion = vm.uiState.firstWithTimeout { it.selectedRegion == MuscleRegion.BICEPS }
        assertEquals("biceps", afterRegion.selectedMuscle)
        assertNull(afterRegion.detailedMuscleDropdownSections)

        job.cancel()
    }

    @Test
    fun c1_detailedMode_selectGroupClearsCoarseMuscle_and_allClearsBoth() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout { it.exercises.size == 6 }
        vm.onMuscleSelected("biceps")
        vm.uiState.firstWithTimeout { it.selectedMuscle == "biceps" }

        // Transitioning to DETAILED clears stale coarse muscle and populates detailed sections
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val detailedInit = vm.uiState.firstWithTimeout {
            it.muscleMappingMode == MuscleMappingMode.DETAILED && it.detailedMuscleDropdownSections != null
        }
        assertEquals("ALL", detailedInit.selectedMuscle)

        // Even if coarse selectedMuscle were manually set while in Detailed, picking a detailed group clears it
        vm.onMuscleSelected("calves")
        vm.onDetailedMuscleGroupSelected("PEC_STERNAL")
        val afterPick = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("PEC_STERNAL")
        }
        assertEquals("ALL", afterPick.selectedMuscle)
        assertEquals(listOf("GIFSET:004", "PHOTOSET:002"), afterPick.exercises.map { it.key }.sorted())

        // Picking "All" clears group, region, and coarse muscle
        vm.onDetailedMuscleGroupSelected(null)
        val afterAll = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.isEmpty() && it.selectedRegion == null && it.exercises.size == 6
        }
        assertEquals("ALL", afterAll.selectedMuscle)

        // Detailed 3D mesh tap also clears any coarse selectedMuscle
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        vm.uiState.firstWithTimeout { it.muscle3dBundleState is Muscle3dBundleState.Ready }
        vm.onMuscleSelected("chest")
        vm.on3dMeshPicked(4) // Long head of biceps brachii.l -> BICEPS_BRACHII
        val after3dTap = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("BICEPS_BRACHII")
        }
        assertEquals("ALL", after3dTap.selectedMuscle)

        job.cancel()
    }

    @Test
    fun c7_countsEqualListLength_forAll_Photoset_and_Gifset_withSecondaryOffAndOn() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        for (source in listOf("ALL", "PHOTOSET", "GIFSET")) {
            vm.onSourceSelected(source)
            for (incSec in listOf(false, true)) {
                vm.setIncludeSecondary(incSec)
                val menuState: WorkoutsUiState = vm.uiState.firstWithTimeout {
                    it.selectedSource == source &&
                        it.includeSecondary == incSec &&
                        it.detailedMuscleDropdownSections != null
                }
                val options = menuState.detailedMuscleDropdownSections!!.flatMap { it.options }
                assertTrue("Expected non-empty options for $source / incSec=$incSec", options.isNotEmpty())

                for (opt in options) {
                    vm.onDetailedMuscleGroupSelected(opt.groupId)
                    val selectedState = vm.uiState.firstWithTimeout {
                        it.selectedSource == source &&
                            it.includeSecondary == incSec &&
                            it.selectedSubmuscleGroups.map { g -> g.id } == listOf(opt.groupId) &&
                            it.exercises.size == opt.count
                    }
                    assertEquals(
                        "Count mismatch for $source / incSec=$incSec / ${opt.groupId}",
                        opt.count,
                        selectedState.exercises.size
                    )
                    assertNull(selectedState.selectedSubmuscleFallbackRegion)
                }
                vm.onDetailedMuscleGroupSelected(null)
            }
        }

        // Verify p-then-s ordering specifically on SOLEUS in ALL with includeSecondary = true:
        // Primary: PHOTOSET:001, GIFSET:002; Secondary: GIFSET:001, GIFSET:004
        vm.onSourceSelected("ALL")
        vm.setIncludeSecondary(true)
        vm.onDetailedMuscleGroupSelected("SOLEUS")
        val soleusState = vm.uiState.firstWithTimeout {
            it.selectedSource == "ALL" &&
                it.includeSecondary &&
                it.selectedSubmuscleGroups.map { g -> g.id } == listOf("SOLEUS") &&
                it.exercises.size == 4
        }
        assertEquals(
            setOf("PHOTOSET:001", "GIFSET:002"),
            soleusState.exercises.take(2).map { it.key }.toSet()
        )
        assertEquals(
            setOf("GIFSET:001", "GIFSET:004"),
            soleusState.exercises.drop(2).map { it.key }.toSet()
        )

        job.cancel()
    }

    @Test
    fun c2_sourceChange_preservesSubmuscleSelection_andShowsFallbackWhenEmptyInNewSource() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout { it.detailedMuscleDropdownSections != null }
        // Select BICEPS_BRACHII (only exists in GIFSET:003, 0 in PHOTOSET)
        vm.onDetailedMuscleGroupSelected("BICEPS_BRACHII")
        val gifPicked = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("BICEPS_BRACHII") &&
                it.exercises.map { ex -> ex.key } == listOf("GIFSET:003")
        }
        assertNull(gifPicked.selectedSubmuscleFallbackRegion)

        // Switch source to PHOTOSET -> submuscle selection stays intact, fallback notice triggers
        vm.onSourceSelected("PHOTOSET")
        val afterSourceChange = vm.uiState.firstWithTimeout {
            it.selectedSource == "PHOTOSET" && it.selectedSubmuscleFallbackRegion == MuscleRegion.BICEPS
        }
        assertEquals(listOf("BICEPS_BRACHII"), afterSourceChange.selectedSubmuscleGroups.map { it.id })
        assertEquals("ALL", afterSourceChange.selectedMuscle)
        assertTrue(afterSourceChange.exercises.isEmpty())

        job.cancel()
    }

    @Test
    fun c3_dropdownPick_matches3dTapState_andSubsequent3dTapSameGroupTogglesOff() = runBlocking {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout {
            it.muscle3dBundleState is Muscle3dBundleState.Ready && it.detailedMuscleDropdownSections != null
        }

        // Pick SOLEUS from dropdown
        vm.onDetailedMuscleGroupSelected("SOLEUS")
        val afterPick = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("SOLEUS")
        }
        assertEquals(MuscleRegion.CALVES, afterPick.selectedRegion)
        assertEquals(true, afterPick.isLayerPeelActive)

        // Tap Soleus muscle.l (node 0 -> ["SOLEUS"]) on 3D model -> toggles selection OFF
        vm.on3dMeshPicked(0)
        val afterSecondTap = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.isEmpty() && it.selectedRegion == null
        }
        assertEquals(6, afterSecondTap.exercises.size)

        job.cancel()
    }

    @Test
    fun c10_dropdownPick_clearsMuscleInfoCard_andShowsNone() = runBlocking {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout {
            it.muscle3dBundleState is Muscle3dBundleState.Ready && it.detailedMuscleDropdownSections != null
        }

        // Tap Soleus muscle.l -> Muscle info card appears
        vm.on3dMeshPicked(0)
        val withCard = vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }
        assertEquals("Soleus", withCard.tappedMuscleInfo?.name)

        // Pick another group from dropdown -> card clears
        vm.onDetailedMuscleGroupSelected("PEC_STERNAL")
        val afterPick = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("PEC_STERNAL") &&
                it.tappedMuscleInfo == null
        }
        assertNull(afterPick.tappedMuscleInfo)

        // Pick "All" -> still null
        vm.onDetailedMuscleGroupSelected(null)
        val afterAll = vm.uiState.firstWithTimeout { it.selectedSubmuscleGroups.isEmpty() }
        assertNull(afterAll.tappedMuscleInfo)

        job.cancel()
    }

    @Test
    fun crossFilters_chipClear_and_switchBackToGroups() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createVm()
        vm.setScreenVisible(true)
        val job = collectState(vm)

        vm.uiState.firstWithTimeout { it.detailedMuscleDropdownSections != null }

        // Select SOLEUS (3 exercises across PHOTOSET/GIFSET) then apply equipment and search
        vm.onDetailedMuscleGroupSelected("SOLEUS")
        vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.map { g -> g.id } == listOf("SOLEUS") && it.exercises.size == 2
        }

        vm.onEquipmentSelected("dumbbell")
        val withEquipment = vm.uiState.firstWithTimeout {
            it.selectedEquipment == "dumbbell" && it.exercises.map { ex -> ex.key } == listOf("GIFSET:002")
        }
        assertEquals(1, withEquipment.exercises.size)

        vm.onSearchQueryChanged("donkey")
        val withSearch = vm.uiState.firstWithTimeout {
            it.searchQuery == "donkey" && it.exercises.map { ex -> ex.key } == listOf("GIFSET:002")
        }
        assertEquals(1, withSearch.exercises.size)

        // Chip clear (X -> selectRegion(null)) clears detailed selection
        vm.selectRegion(null)
        val afterChipClear = vm.uiState.firstWithTimeout {
            it.selectedSubmuscleGroups.isEmpty() && it.selectedRegion == null
        }
        assertEquals("dumbbell", afterChipClear.selectedEquipment)

        // Re-select and switch back to GROUPS -> detailed selection clears and coarse sections return (null detailed sections)
        vm.onClearFilters()
        vm.onDetailedMuscleGroupSelected("PEC_STERNAL")
        vm.uiState.firstWithTimeout { it.selectedSubmuscleGroups.isNotEmpty() }

        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val backToGroups = vm.uiState.firstWithTimeout {
            it.muscleMappingMode == MuscleMappingMode.GROUPS && it.detailedMuscleDropdownSections == null
        }
        assertTrue(backToGroups.selectedSubmuscleGroups.isEmpty())
        assertNull(backToGroups.selectedRegion)
        assertTrue(backToGroups.muscleOptions.isNotEmpty())

        job.cancel()
    }

    @Test
    fun c5_meshMapProvider_skippedInGroupsMode_andParsedOnceInDetailed3d() = runBlocking {
        // 1. GROUPS mode: zero reads of meshMapProvider
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_2D)
        val groupsSource = CountingMeshMapSource(buildInlineMeshMapJson())
        val groupsVm = createVm(meshProvider = createMeshMapProvider(groupsSource))
        groupsVm.setScreenVisible(true)
        val gJob = collectState(groupsVm)
        groupsVm.uiState.firstWithTimeout { it.exercises.size == 6 }
        assertEquals(0, groupsSource.readCalls.get())
        gJob.cancel()

        // 2. DETAILED + 3D mode: init + bundleLoader share CachedMuscle3dMeshMapProvider -> exactly 1 read/parse
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val detailedSource = CountingMeshMapSource(buildInlineMeshMapJson())
        val detailedVm = createVm(meshProvider = createMeshMapProvider(detailedSource))
        detailedVm.setScreenVisible(true)
        val dJob = collectState(detailedVm)
        detailedVm.uiState.firstWithTimeout {
            it.muscle3dBundleState is Muscle3dBundleState.Ready && it.detailedMuscleDropdownSections != null
        }
        assertEquals(1, detailedSource.readCalls.get())
        dJob.cancel()
    }

    @Test
    fun c6_observeAllExerciseKeys_hasSingleCollectorInDetailedVisibleOnly() = runBlocking {
        val activeCollectors = AtomicInteger(0)
        val spyRepo = object : ExerciseRepository by repo {
            override fun observeAllExerciseKeys(): Flow<List<String>> =
                repo.observeAllExerciseKeys()
                    .onStart { activeCollectors.incrementAndGet() }
                    .onCompletion { activeCollectors.decrementAndGet() }
        }
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val vm = createVm(repository = spyRepo)
        val job = collectState(vm)

        vm.setScreenVisible(true)
        vm.uiState.firstWithTimeout { it.exercises.size == 6 }
        assertEquals(0, activeCollectors.get())

        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        vm.uiState.firstWithTimeout {
            it.muscleMappingMode == MuscleMappingMode.DETAILED && it.detailedMuscleDropdownSections != null
        }
        assertEquals(1, activeCollectors.get())

        vm.setScreenVisible(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, activeCollectors.get())

        job.cancel()
    }

    @Test
    fun c8_fallback_whenSubmuscleMapFailsOrNull_and_zeroImportedKeys() = runBlocking {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val failingProvider = object : SubmuscleMapProvider {
            override suspend fun getSubmuscleMap(): SubmuscleMapResult =
                SubmuscleMapResult.Failure(SubmuscleMapError.MalformedJson)
        }
        val failedVm = createVm(submuscleProvider = failingProvider)
        failedVm.setScreenVisible(true)
        val fJob = collectState(failedVm)

        val failedState = failedVm.uiState.firstWithTimeout {
            it.muscleMappingMode == MuscleMappingMode.DETAILED && it.exercises.size == 6
        }
        assertNull(failedState.submuscleMap)
        assertNull(failedState.detailedMuscleDropdownSections)
        assertTrue(failedState.muscleOptions.isNotEmpty())
        fJob.cancel()

        // Zero imported exercises -> non-null empty sections list, no crash
        exerciseDb.clearAllTables()
        val emptyVm = createVm()
        emptyVm.setScreenVisible(true)
        val eJob = collectState(emptyVm)
        val emptyState = emptyVm.uiState.firstWithTimeout {
            it.muscleMappingMode == MuscleMappingMode.DETAILED &&
                it.detailedMuscleDropdownSections != null
        }
        assertTrue(emptyState.detailedMuscleDropdownSections!!.isEmpty())
        eJob.cancel()
    }
}
