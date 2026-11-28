package com.example.muscle3d.domain

import android.content.Context
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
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
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.ExerciseDetailUiState
import com.example.workouts.ui.ExerciseDetailViewModel
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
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
class MuscleInfoBehaviorTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var repo: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var inlineMuscleInfoMap: MuscleInfoMap
    private lateinit var inlineMuscleInfoProvider: MuscleInfoProvider
    private lateinit var inlineSubmuscleMapProvider: SubmuscleMapProvider
    private lateinit var meshMapProvider: CachedMuscle3dMeshMapProvider

    private val testGlbBytes: ByteArray by lazy {
        Muscle3dMeshMapTest.buildSyntheticGlb(
            listOf(
                "Long head of biceps brachii.l",      // 0 -> BICEPS
                "Lateral head of triceps brachii.l",  // 1 -> TRICEPS
                "(Adductor minimus).l",               // 2 -> ADDUCTORS
                "Soleus muscle.l",                    // 3 -> CALVES
                "Unmapped unknown mesh.l"             // 4 -> UNMAPPED
            )
        )
    }

    private fun fakeGlbSource(): GlbAssetSource = object : GlbAssetSource {
        override val assetPath: String = "synthetic.glb"
        override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(testGlbBytes)
    }

    private class GatedMuscleInfoProvider(
        private val map: MuscleInfoMap
    ) : MuscleInfoProvider {
        val gate = CompletableDeferred<Unit>()
        val callCount = AtomicInteger(0)

        override suspend fun getMuscleInfo(): MuscleInfoResult {
            callCount.incrementAndGet()
            gate.await()
            return MuscleInfoResult.Success(map)
        }
    }

    private fun buildInlineMuscleInfoJson(): String = """
        {
          "version": 1,
          "note": "Inline test fixture",
          "muscles": {
            "Long head of biceps brachii": {
              "name": "Long head of biceps brachii",
              "origin": "Supraglenoid tubercle of scapula",
              "insertion": "Radial tuberosity",
              "action": "Flexes elbow and supinates forearm"
            },
            "Lateral head of triceps brachii": {
              "name": "Lateral head of triceps brachii",
              "origin": "Posterior surface of humerus",
              "insertion": "Olecranon of ulna",
              "action": "Extends forearm at elbow"
            },
            "(Adductor minimus)": {
              "name": "Adductor minimus",
              "origin": "Inferior pubic ramus",
              "insertion": "Linea aspera of femur",
              "action": "Adducts and laterally rotates thigh"
            }
          }
        }
    """.trimIndent()

    private fun buildInlineSubmuscleJson(): String = """
        {
          "version": 1,
          "scope": "test",
          "note": "test",
          "groups": {
            "BICEPS_GROUP": {
              "label": "Biceps brachii",
              "meshes": ["Long head of biceps brachii.l"]
            },
            "ADDUCTORS_GROUP": {
              "label": "Deep adductors",
              "meshes": ["(Adductor minimus).l"]
            }
          },
          "exercises": {
            "GIFSET:0001": {
              "p": ["BICEPS_GROUP"],
              "s": [],
              "c": "high"
            }
          }
        }
    """.trimIndent()

    private fun runBounded(block: suspend CoroutineScope.() -> Unit) = runBlocking {
        withTimeout(10_000L) {
            block()
        }
    }

    private suspend fun <T> Flow<T>.firstWithTimeout(predicate: suspend (T) -> Boolean = { true }): T =
        withTimeout(10_000L) {
            first(predicate)
        }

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

        val dao = exerciseDb.exerciseDao()
        runBounded {
            dao.insertPackMeta(
                ExercisePackMetaEntity(
                    source = "GIFSET",
                    dataVersion = 1,
                    displayName = "Default Pack",
                    mediaType = "NONE",
                    mediaFolder = "media",
                    packFolder = "default"
                )
            )
            dao.insertExercises(
                listOf(
                    ExerciseRecordEntity(
                        key = "GIFSET:0001",
                        source = "GIFSET",
                        sourceId = "0001",
                        name = "Bicep Curl",
                        nameSearch = "bicep curl",
                        equipment = "dumbbell",
                        equipmentRaw = "dumbbell",
                        category = null,
                        level = null,
                        bodyPart = "upper arms",
                        force = null,
                        mechanic = null,
                        instructions = """["Curl dumbbells."]""",
                        mediaType = "NONE"
                    )
                )
            )
        }

        inlineMuscleInfoMap = (MuscleInfoParser.parse(buildInlineMuscleInfoJson()) as MuscleInfoResult.Success).map
        inlineMuscleInfoProvider = CachedMuscleInfoProvider(
            source = object : MuscleInfoSource {
                override val assetPath: String = "inline_muscle_info.json"
                override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult =
                    MuscleInfoLoadResult.Found(buildInlineMuscleInfoJson())
            },
            ioDispatcher = testDispatcher
        )

        val parsedSub = SubmuscleMapParser.parse(buildInlineSubmuscleJson())
        assertTrue("Inline submuscle fixture must parse cleanly, got $parsedSub", parsedSub is SubmuscleMapResult.Success)
        inlineSubmuscleMapProvider = CachedSubmuscleMapProvider(
            source = object : SubmuscleMapSource {
                override val assetPath: String = "inline_submuscle.json"
                override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult =
                    SubmuscleMapLoadResult.Found(buildInlineSubmuscleJson())
            },
            ioDispatcher = testDispatcher
        )

        meshMapProvider = CachedMuscle3dMeshMapProvider(
            source = object : Muscle3dMeshMapSource {
                override val assetPath: String = AssetManagerMeshMapSource.DEFAULT_ASSET_PATH
                override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult {
                    val text = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                    return Muscle3dMeshMapLoadResult.Found(text)
                }
            },
            ioDispatcher = testDispatcher
        )
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        Dispatchers.resetMain()
    }

    private suspend fun drainCoroutinesAndLooper() {
        yield()
        shadowOf(Looper.getMainLooper()).idle()
        yield()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun createWorkoutsVm(
        customMuscleInfoProvider: MuscleInfoProvider? = inlineMuscleInfoProvider
    ): WorkoutsViewModel {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val vm = WorkoutsViewModel(
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = fakeGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = inlineSubmuscleMapProvider,
            muscleInfoProvider = customMuscleInfoProvider
        )
        vm.setScreenVisible(true)
        vm.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        return vm
    }

    private suspend fun collectReadyWorkouts(
        vm: WorkoutsViewModel,
        scope: CoroutineScope,
        waitForSubmuscleMap: Boolean = false
    ): Job {
        val collector = scope.launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.firstWithTimeout { state ->
            state.muscle3dBundleState is Muscle3dBundleState.Ready &&
                (!waitForSubmuscleMap || state.submuscleMap != null)
        }
        return collector
    }

    private fun createDetailVm(
        customMuscleInfoProvider: MuscleInfoProvider? = inlineMuscleInfoProvider
    ): ExerciseDetailViewModel {
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        val handle = SavedStateHandle(mapOf("key" to "GIFSET:0001"))
        val vm = ExerciseDetailViewModel(
            savedStateHandle = handle,
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = fakeGlbSource(),
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = inlineSubmuscleMapProvider,
            muscleInfoProvider = customMuscleInfoProvider
        )
        vm.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)
        return vm
    }

    private suspend fun collectReadyDetail(
        vm: ExerciseDetailViewModel,
        scope: CoroutineScope
    ): Job {
        val collector = scope.launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.firstWithTimeout { state ->
            state is ExerciseDetailUiState.Success && state.muscle3dBundleState is Muscle3dBundleState.Ready
        }
        return collector
    }

    private fun createLabVm(
        customMuscleInfoProvider: MuscleInfoProvider? = inlineMuscleInfoProvider
    ): Muscle3dLabViewModel {
        val vm = Muscle3dLabViewModel(
            assetSource = fakeGlbSource(),
            ioDispatcher = testDispatcher,
            exerciseRepository = repo,
            appSettings = appSettings,
            submuscleMapProvider = inlineSubmuscleMapProvider,
            meshMapProvider = meshMapProvider,
            muscleInfoProvider = customMuscleInfoProvider
        )
        vm.setScreenVisible(true)
        return vm
    }

    private suspend fun collectReadyLab(
        vm: Muscle3dLabViewModel,
        scope: CoroutineScope
    ): Job {
        val collector = scope.launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.firstWithTimeout { it is Muscle3dLabUiState.Ready }
        return collector
    }

    // =========================================================================
    // WorkoutsViewModel Tests (Condition C1)
    // =========================================================================

    @Test
    fun `Workouts - tap mapped mesh sets tappedMuscleInfo in Groups and Detailed mode`() = runBounded {
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        // 1. In GROUPS mode:
        vm.on3dMeshPicked(0) // Long head of biceps brachii.l
        val stateGroups = vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }
        assertNotNull("tappedMuscleInfo should be populated in GROUPS mode", stateGroups.tappedMuscleInfo)
        assertEquals("Long head of biceps brachii", stateGroups.tappedMuscleInfo?.name)
        assertEquals("Supraglenoid tubercle of scapula", stateGroups.tappedMuscleInfo?.origin)

        // 2. In DETAILED mode:
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        vm.uiState.firstWithTimeout { it.submuscleMap != null }
        vm.on3dMeshPicked(2) // (Adductor minimus).l
        val stateDetailed = vm.uiState.firstWithTimeout { it.tappedMuscleInfo?.name == "Adductor minimus" }
        assertNotNull("tappedMuscleInfo should be populated in DETAILED mode", stateDetailed.tappedMuscleInfo)
        assertEquals("Adductor minimus", stateDetailed.tappedMuscleInfo?.name)

        collector.cancel()
    }

    @Test
    fun `Workouts - tapping same mesh toggles selection off and clears tappedMuscleInfo`() = runBounded {
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        vm.on3dMeshPicked(0)
        drainCoroutinesAndLooper()
        val cleared = vm.uiState.firstWithTimeout { it.selectedRegion == null }
        assertNull("tappedMuscleInfo must be null after toggling off same mesh", cleared.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - in Detailed mode tapping same region toggles off and clears tappedMuscleInfo`() = runBounded {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this, waitForSubmuscleMap = true)

        vm.on3dMeshPicked(0) // Biceps mesh 0
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        // In 12C fix: tapping same group/region in Detailed mode toggles selection off
        vm.on3dMeshPicked(0)
        drainCoroutinesAndLooper()
        val cleared = vm.uiState.firstWithTimeout {
            it.selectedRegion == null && it.selectedSubmuscleGroups.isEmpty()
        }
        assertNull("tappedMuscleInfo must be null when region toggles off", cleared.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - clear chip and onClearFilters clear tappedMuscleInfo`() = runBounded {
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        // onClearRegion in UI calls selectRegion(null)
        vm.selectRegion(null)
        drainCoroutinesAndLooper()
        val clearedByChip = vm.uiState.firstWithTimeout { it.selectedRegion == null }
        assertNull("tappedMuscleInfo must be null after selectRegion(null)", clearedByChip.tappedMuscleInfo)

        // Re-select and clear via onClearFilters
        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }
        vm.onClearFilters()
        drainCoroutinesAndLooper()
        val clearedAll = vm.uiState.firstWithTimeout { it.selectedRegion == null }
        assertNull("tappedMuscleInfo must be null after onClearFilters", clearedAll.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - selectRegion from 2D map clears tappedMuscleInfo`() = runBounded {
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        vm.selectRegion(MuscleRegion.CHEST)
        drainCoroutinesAndLooper()
        val chestState = vm.uiState.firstWithTimeout { it.selectedRegion == MuscleRegion.CHEST }
        assertNull("tappedMuscleInfo must be null after selecting 2D region", chestState.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - switching 2D and 3D mode clears tappedMuscleInfo`() = runBounded {
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        vm.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_2D)
        drainCoroutinesAndLooper()
        val mode2d = vm.uiState.firstWithTimeout { it.muscleMapDisplayMode == MuscleMapDisplayMode.MODE_2D }
        assertNull("tappedMuscleInfo must be null after switching to 2D", mode2d.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - switching exercise source clears tappedMuscleInfo`() = runBounded {
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        vm.onSourceSelected("custom")
        drainCoroutinesAndLooper()
        val sourceChanged = vm.uiState.firstWithTimeout { it.selectedSource == "custom" }
        assertNull("tappedMuscleInfo must be null after changing exercise source", sourceChanged.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - mapping mode change clears tappedMuscleInfo`() = runBounded {
        appSettings.setMuscleMappingMode(MuscleMappingMode.GROUPS)
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        drainCoroutinesAndLooper()
        val detailed = vm.uiState.firstWithTimeout { it.muscleMappingMode == MuscleMappingMode.DETAILED }
        assertNull("tappedMuscleInfo must be null after mapping mode change", detailed.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - unmapped mesh tap and Detailed region fallback clear tappedMuscleInfo`() = runBounded {
        appSettings.setMuscleMappingMode(MuscleMappingMode.DETAILED)
        val vm = createWorkoutsVm()
        val collector = collectReadyWorkouts(vm, this, waitForSubmuscleMap = true)

        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }

        // Tap a mesh that has a region (CALVES) but is unmapped in submuscleMap -> falls back to region and clears info
        vm.on3dMeshPicked(3)
        drainCoroutinesAndLooper()
        val stateFallback = vm.uiState.firstWithTimeout { it.selectedRegion == MuscleRegion.CALVES }
        assertEquals(MuscleRegion.CALVES, stateFallback.selectedRegion)
        assertNull("tappedMuscleInfo must be null on unmapped-mesh fallback to region", stateFallback.tappedMuscleInfo)

        // Tap a completely unmapped mesh (no region, no group) -> leaves info null
        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }
        vm.on3dMeshPicked(4) // Unmapped unknown mesh.l
        drainCoroutinesAndLooper()
        val afterUnmapped = vm.uiState.firstWithTimeout { it.tappedMuscleInfo == null }
        assertNull("tappedMuscleInfo must be null for unmapped mesh without stem info", afterUnmapped.tappedMuscleInfo)

        collector.cancel()
    }

    // =========================================================================
    // ExerciseDetailViewModel Tests (Condition C1)
    // =========================================================================

    @Test
    fun `ExerciseDetail - tap mapped mesh sets tappedMuscleInfo and tapping same mesh clears it`() = runBounded {
        val vm = createDetailVm()
        val collector = collectReadyDetail(vm, this)

        val successInitial = vm.uiState.firstWithTimeout {
            it is ExerciseDetailUiState.Success && it.muscle3dBundleState is Muscle3dBundleState.Ready
        } as ExerciseDetailUiState.Success
        assertNull(successInitial.tappedMuscleInfo)

        // Tap mesh 0
        vm.on3dMeshPicked(0)
        val successTapped = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.tappedMuscleInfo != null
        } as ExerciseDetailUiState.Success
        assertEquals("Long head of biceps brachii", successTapped.tappedMuscleInfo?.name)

        // Tap same mesh again -> toggles off
        vm.on3dMeshPicked(0)
        drainCoroutinesAndLooper()
        val successCleared = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.tappedMeshCaption == null
        } as ExerciseDetailUiState.Success
        assertNull("tappedMuscleInfo must be null after tapping same mesh", successCleared.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `ExerciseDetail - on3dClearSelection and switching 2D clears tappedMuscleInfo`() = runBounded {
        val vm = createDetailVm()
        val collector = collectReadyDetail(vm, this)

        vm.on3dMeshPicked(0)
        val successTapped = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.tappedMuscleInfo != null
        } as ExerciseDetailUiState.Success
        assertNotNull(successTapped.tappedMuscleInfo)

        vm.on3dClearSelection()
        drainCoroutinesAndLooper()
        val successCleared = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.tappedMeshCaption == null
        } as ExerciseDetailUiState.Success
        assertNull(successCleared.tappedMuscleInfo)

        // Re-tap and switch 2D
        vm.on3dMeshPicked(0)
        vm.uiState.firstWithTimeout { (it as? ExerciseDetailUiState.Success)?.tappedMuscleInfo != null }
        vm.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_2D)
        drainCoroutinesAndLooper()
        val success2D = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.muscleMapDisplayMode == MuscleMapDisplayMode.MODE_2D
        } as ExerciseDetailUiState.Success
        assertNull(success2D.tappedMuscleInfo)

        collector.cancel()
    }

    // =========================================================================
    // Muscle3dLabViewModel Tests (Condition C1)
    // =========================================================================

    @Test
    fun `Lab - selecting mesh sets selectedMuscleInfo and deselecting clears it`() = runBounded {
        val vm = createLabVm()
        val collector = collectReadyLab(vm, this)

        val readyState = vm.uiState.firstWithTimeout { it is Muscle3dLabUiState.Ready } as Muscle3dLabUiState.Ready
        assertNull(readyState.selectedMuscleInfo)

        // Select nodeIndex 0 via viewport
        vm.onViewportMeshPicked(0)
        val readyPicked = vm.uiState.firstWithTimeout {
            (it as? Muscle3dLabUiState.Ready)?.selectedMuscleInfo != null
        } as Muscle3dLabUiState.Ready
        assertEquals("Long head of biceps brachii", readyPicked.selectedMuscleInfo?.name)

        // Tapping same item in list deselects it
        vm.onMeshListItemClick(0)
        drainCoroutinesAndLooper()
        val readyDeselected = vm.uiState.firstWithTimeout {
            (it as? Muscle3dLabUiState.Ready)?.selection?.selectedNodeIndex == null
        } as Muscle3dLabUiState.Ready
        assertNull("selectedMuscleInfo must be null after deselecting mesh", readyDeselected.selectedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Lab - isolate, hide, and clearSelection clear selectedMuscleInfo`() = runBounded {
        val vm = createLabVm()
        val collector = collectReadyLab(vm, this)

        // 1. Isolate clears info
        vm.onViewportMeshPicked(0)
        vm.uiState.firstWithTimeout { (it as? Muscle3dLabUiState.Ready)?.selectedMuscleInfo != null }
        vm.onToggleIsolateSelected()
        drainCoroutinesAndLooper()
        assertNull(
            "selectedMuscleInfo must be null after isolate",
            (vm.uiState.firstWithTimeout { (it as? Muscle3dLabUiState.Ready)?.selection?.isIsolated == true } as Muscle3dLabUiState.Ready).selectedMuscleInfo
        )

        // 2. Hide clears info
        vm.onViewportMeshPicked(0)
        vm.uiState.firstWithTimeout { (it as? Muscle3dLabUiState.Ready)?.selectedMuscleInfo != null }
        vm.onToggleHideSelected()
        drainCoroutinesAndLooper()
        assertNull(
            "selectedMuscleInfo must be null after hide",
            (vm.uiState.firstWithTimeout { 0 in (it as Muscle3dLabUiState.Ready).selection.hiddenNodeIndices } as Muscle3dLabUiState.Ready).selectedMuscleInfo
        )

        // 3. Clear selection clears info
        vm.onViewportMeshPicked(0)
        vm.uiState.firstWithTimeout { (it as? Muscle3dLabUiState.Ready)?.selectedMuscleInfo != null }
        vm.onClearSelection()
        drainCoroutinesAndLooper()
        assertNull(
            "selectedMuscleInfo must be null after onClearSelection",
            (vm.uiState.firstWithTimeout { (it as Muscle3dLabUiState.Ready).selection.selectedNodeIndex == null } as Muscle3dLabUiState.Ready).selectedMuscleInfo
        )

        collector.cancel()
    }

    // =========================================================================
    // Gated Provider / Race Condition Tests (Fix F4 & F5)
    // =========================================================================

    @Test
    fun `Workouts - gated provider keeps tappedMuscleInfo null when selection cleared before load completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createWorkoutsVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyWorkouts(vm, this)

        // Tap A while gate is held -> load starts and suspends
        vm.on3dMeshPicked(0)
        assertEquals(1, gatedProvider.callCount.get())
        assertNull(vm.uiState.first().tappedMuscleInfo)

        // Clear selection before gate completes (test clear chip)
        vm.selectRegion(null)
        // Release gate -> in-flight job must not repopulate tappedMuscleInfo
        gatedProvider.gate.complete(Unit)
        drainCoroutinesAndLooper()

        val stateAfterRelease = vm.uiState.first()
        assertNull(stateAfterRelease.selectedRegion)
        assertNull("tappedMuscleInfo must stay null after clearing before gated load completes", stateAfterRelease.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Workouts - gated provider shows B instead of A when B is tapped before A completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createWorkoutsVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyWorkouts(vm, this)

        // Tap A (BICEPS) while gate held
        vm.on3dMeshPicked(0)
        assertEquals(1, gatedProvider.callCount.get())
        assertNull(vm.uiState.first().tappedMuscleInfo)

        // Tap B (TRICEPS) while gate still held
        vm.on3dMeshPicked(1)
        assertEquals(2, gatedProvider.callCount.get())

        // Release gate -> must show B, not A
        gatedProvider.gate.complete(Unit)
        val finalState = vm.uiState.firstWithTimeout { it.tappedMuscleInfo != null }
        assertEquals(MuscleRegion.TRICEPS, finalState.selectedRegion)
        assertEquals("Lateral head of triceps brachii", finalState.tappedMuscleInfo?.name)

        collector.cancel()
    }

    @Test
    fun `ExerciseDetail - gated provider keeps tappedMuscleInfo null when cleared before load completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createDetailVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyDetail(vm, this)

        vm.on3dMeshPicked(0)
        assertEquals(1, gatedProvider.callCount.get())
        vm.on3dClearSelection()

        gatedProvider.gate.complete(Unit)
        drainCoroutinesAndLooper()

        val state = vm.uiState.first() as ExerciseDetailUiState.Success
        assertNull(state.tappedMeshCaption)
        assertNull("ExerciseDetail tappedMuscleInfo must stay null when cleared mid-load", state.tappedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `ExerciseDetail - gated provider shows B instead of A when B is tapped before A completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createDetailVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyDetail(vm, this)

        vm.on3dMeshPicked(0) // A
        vm.on3dMeshPicked(1) // B

        gatedProvider.gate.complete(Unit)
        val state = vm.uiState.firstWithTimeout {
            (it as? ExerciseDetailUiState.Success)?.tappedMuscleInfo != null
        } as ExerciseDetailUiState.Success
        assertEquals("Lateral head of triceps brachii", state.tappedMuscleInfo?.name)

        collector.cancel()
    }

    @Test
    fun `Lab - gated provider keeps selectedMuscleInfo null when cleared before load completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createLabVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyLab(vm, this)

        vm.onViewportMeshPicked(0)
        assertEquals(1, gatedProvider.callCount.get())
        vm.onClearSelection()

        gatedProvider.gate.complete(Unit)
        drainCoroutinesAndLooper()

        val state = vm.uiState.first() as Muscle3dLabUiState.Ready
        assertNull(state.selection.selectedNodeIndex)
        assertNull("Lab selectedMuscleInfo must stay null when cleared mid-load", state.selectedMuscleInfo)

        collector.cancel()
    }

    @Test
    fun `Lab - gated provider shows B instead of A when B is tapped before A completes`() = runBounded {
        val gatedProvider = GatedMuscleInfoProvider(inlineMuscleInfoMap)
        val vm = createLabVm(customMuscleInfoProvider = gatedProvider)
        val collector = collectReadyLab(vm, this)

        vm.onViewportMeshPicked(0) // A
        vm.onViewportMeshPicked(1) // B

        gatedProvider.gate.complete(Unit)
        val state = vm.uiState.firstWithTimeout {
            (it as? Muscle3dLabUiState.Ready)?.selectedMuscleInfo != null
        } as Muscle3dLabUiState.Ready
        assertEquals("Lateral head of triceps brachii", state.selectedMuscleInfo?.name)

        collector.cancel()
    }

    // =========================================================================
    // Silent Failure & Backward Compatibility Tests (Conditions C5, C6)
    // =========================================================================

    @Test
    fun `missing or corrupt muscle_info provider fails gracefully without errors`() = runBounded {
        val failingProvider = CachedMuscleInfoProvider(
            source = object : MuscleInfoSource {
                override val assetPath: String = "corrupt.json"
                override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult =
                    MuscleInfoLoadResult.Found("{ invalid corrupted json")
            },
            ioDispatcher = testDispatcher
        )

        val vm = createWorkoutsVm(customMuscleInfoProvider = failingProvider)
        val collector = collectReadyWorkouts(vm, this)

        vm.on3dMeshPicked(0)
        drainCoroutinesAndLooper()

        val state = vm.uiState.firstWithTimeout { it.selectedRegion == MuscleRegion.BICEPS }
        assertNull("tappedMuscleInfo should be null on parse failure", state.tappedMuscleInfo)
        assertEquals(MuscleRegion.BICEPS, state.selectedRegion)

        collector.cancel()
    }

    @Test
    fun `null provider defaults in constructors maintain API compatibility`() = runBounded {
        val glbSource = fakeGlbSource()
        val workoutsVm = WorkoutsViewModel(
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = inlineSubmuscleMapProvider
        )
        assertNotNull(workoutsVm)

        val detailVm = ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to "GIFSET:0001")),
            exerciseRepository = repo,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = meshMapProvider,
            ioDispatcher = testDispatcher,
            submuscleMapProvider = inlineSubmuscleMapProvider
        )
        assertNotNull(detailVm)

        val labVm = Muscle3dLabViewModel(
            assetSource = glbSource,
            ioDispatcher = testDispatcher,
            exerciseRepository = repo,
            appSettings = appSettings,
            submuscleMapProvider = inlineSubmuscleMapProvider,
            meshMapProvider = meshMapProvider
        )
        assertNotNull(labVm)
    }
}
