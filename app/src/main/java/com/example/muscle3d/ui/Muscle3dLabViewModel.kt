package com.example.muscle3d.ui

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.muscle3d.domain.AndroidMemorySnapshotProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.GlbMetadata
import com.example.muscle3d.domain.GlbParseResult
import com.example.muscle3d.domain.GlbParser
import com.example.muscle3d.domain.MemorySnapshotProvider
import com.example.muscle3d.domain.MeshSideFilter
import com.example.muscle3d.domain.Muscle3dError
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dMeshFilter
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.muscle3d.domain.Muscle3dMeshMapResult
import com.example.muscle3d.domain.Muscle3dMetrics
import com.example.muscle3d.domain.Muscle3dSelectionState
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.muscle3d.domain.SubmuscleLabCoverage
import com.example.muscle3d.domain.SubmuscleLabCoverageReport
import com.example.muscle3d.domain.SubmuscleMap
import com.example.muscle3d.domain.SubmuscleMapProvider
import com.example.muscle3d.domain.SubmuscleMapResult
import com.example.muscle3d.domain.SubmuscleMeshCoverageRow
import com.example.muscle3d.domain.SubmuscleMeshRegionSection
import com.example.muscle3d.domain.SubmuscleMeshSortMode
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMappingMode
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.domain.ExerciseMuscleEntry
import com.example.workouts.domain.MuscleRegionCoverage
import com.example.workouts.domain.MuscleRegionCoverageReport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class SubmuscleMeshCoverageUiState(
    val isExpanded: Boolean = false,
    val sortMode: SubmuscleMeshSortMode = SubmuscleMeshSortMode.BY_REGION,
    val expandedRegionKeys: Set<String> = emptySet(),
    val mappedMeshCount: Int = 0,
    val totalMeshCount: Int = 0,
    val regionSections: List<SubmuscleMeshRegionSection> = emptyList(),
    val flatRows: List<SubmuscleMeshCoverageRow> = emptyList()
)

sealed interface Muscle3dLabUiState {
    data object Loading : Muscle3dLabUiState

    data class Error(
        val error: Muscle3dError
    ) : Muscle3dLabUiState

    data class Ready(
        val glbPayload: GlbBytePayload,
        val metadata: GlbMetadata,
        val selection: Muscle3dSelectionState,
        val filteredMeshes: List<GlbMeshNode>,
        val searchQuery: String,
        val sideFilter: MeshSideFilter,
        val metrics: Muscle3dMetrics,
        val gestureDebug: Muscle3dGestureDebugState,
        val resetCameraTrigger: Int,
        val coverageReport: MuscleRegionCoverageReport? = null,
        val submuscleCoverageReport: SubmuscleLabCoverageReport? = null,
        val meshCoverageUi: SubmuscleMeshCoverageUiState? = null,
        val selectedMuscleInfo: MuscleInfoEntry? = null
    ) : Muscle3dLabUiState
}

private sealed interface InternalLoadState {
    data object Loading : InternalLoadState
    data class Error(val error: Muscle3dError) : InternalLoadState
    data class Loaded(
        val glbPayload: GlbBytePayload,
        val metadata: GlbMetadata,
        val parseAndReadTimeMs: Long,
        val baselineMemoryBytes: Long
    ) : InternalLoadState
}

/**
 * ViewModel for the experimental 3D muscle test lab.
 *
 * Follows L1: every value shown on screen is an input to the [combine] that produces [uiState].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Muscle3dLabViewModel(
    private val assetSource: GlbAssetSource,
    private val memorySnapshotProvider: MemorySnapshotProvider = AndroidMemorySnapshotProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val exerciseRepository: ExerciseRepository? = null,
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val appSettings: AppSettings? = null,
    private val submuscleMapProvider: SubmuscleMapProvider? = null,
    private val meshMapProvider: Muscle3dMeshMapProvider? = null,
    private val muscleInfoProvider: MuscleInfoProvider? = null
) : ViewModel() {

    private val loadIdGenerator = AtomicLong(1L)
    private var loadJob: Job? = null

    private val _loadState = MutableStateFlow<InternalLoadState>(InternalLoadState.Loading)
    private val _selectionState = MutableStateFlow(Muscle3dSelectionState())
    private val _searchQuery = MutableStateFlow("")
    private val _sideFilter = MutableStateFlow(MeshSideFilter.ALL)
    private val _avgFrameTimeMs = MutableStateFlow<Double?>(null)
    private val _gpuLoadTimeMs = MutableStateFlow(0L)
    private val _memoryDeltaBytes = MutableStateFlow(0L)
    private val _gestureDebug = MutableStateFlow(Muscle3dGestureDebugState())
    private val _resetCameraTrigger = MutableStateFlow(0)
    private val _coverageReport = MutableStateFlow<MuscleRegionCoverageReport?>(null)
    private val _isScreenVisible = MutableStateFlow(false)
    private val _isMeshCoverageExpanded = MutableStateFlow(false)
    private val _meshCoverageSortMode = MutableStateFlow(SubmuscleMeshSortMode.BY_REGION)
    private val _expandedMeshCoverageRegions = MutableStateFlow<Set<String>>(emptySet())
    private val _selectedMuscleInfo = MutableStateFlow<MuscleInfoEntry?>(null)

    @Volatile
    private var cachedMuscleInfoMap: MuscleInfoMap? = null
    private var resolveMuscleInfoJob: Job? = null
    private val muscleInfoToken = AtomicLong(0L)

    private fun clearSelectedMuscleInfo() {
        muscleInfoToken.incrementAndGet()
        resolveMuscleInfoJob?.cancel()
        _selectedMuscleInfo.value = null
    }

    private fun resolveMuscleInfoForMesh(rawMeshName: String) {
        val token = muscleInfoToken.incrementAndGet()
        resolveMuscleInfoJob?.cancel()
        val provider = muscleInfoProvider ?: run {
            _selectedMuscleInfo.value = null
            return
        }
        val cached = cachedMuscleInfoMap
        if (cached != null) {
            _selectedMuscleInfo.value = cached.entryForMesh(rawMeshName)
            return
        }
        resolveMuscleInfoJob = viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                provider.getMuscleInfo()
            }
            if (!isActive || token != muscleInfoToken.get()) return@launch
            if (result is MuscleInfoResult.Success) {
                cachedMuscleInfoMap = result.map
                _selectedMuscleInfo.value = result.map.entryForMesh(rawMeshName)
            } else {
                _selectedMuscleInfo.value = null
            }
        }
    }

    private val mappingModeFlow: StateFlow<MuscleMappingMode> =
        appSettings?.muscleMappingMode ?: MutableStateFlow(MuscleMappingMode.GROUPS)

    private val loadedMeshNamesFlow: Flow<List<String>> = _loadState
        .map { load ->
            if (load is InternalLoadState.Loaded) {
                load.metadata.meshNodes.map { it.rawName }.filter { it.isNotBlank() }.distinct()
            } else {
                emptyList()
            }
        }
        .distinctUntilChanged()

    private val shouldCollectSubmuscleFlow: Flow<Boolean> =
        if (exerciseRepository == null || submuscleMapProvider == null) {
            flowOf(false)
        } else {
            combine(mappingModeFlow, _isScreenVisible) { mode, visible ->
                mode == MuscleMappingMode.DETAILED && visible
            }.distinctUntilChanged()
        }

    private data class CoverageAndMeshUi(
        val report: SubmuscleLabCoverageReport?,
        val meshUi: SubmuscleMeshCoverageUiState?
    )

    private val submuscleAndMeshCoverageFlow: Flow<CoverageAndMeshUi> =
        if (exerciseRepository == null || submuscleMapProvider == null) {
            flowOf(CoverageAndMeshUi(report = null, meshUi = null))
        } else {
            shouldCollectSubmuscleFlow.flatMapLatest { shouldCollect ->
                if (!shouldCollect) {
                    flowOf(CoverageAndMeshUi(report = null, meshUi = null))
                } else {
                    val mapsFlow = flow {
                        val bundle = withContext(ioDispatcher) {
                            val subRes = submuscleMapProvider.getSubmuscleMap()
                            val map = (subRes as? SubmuscleMapResult.Success)?.map
                            val meshMapRes = meshMapProvider?.getMeshMap()
                            val meshMap = (meshMapRes as? Muscle3dMeshMapResult.Success)?.meshMap
                            Pair(map, meshMap)
                        }
                        emit(bundle)
                    }

                    val meshBundleFlow = combine(mapsFlow, loadedMeshNamesFlow) { maps, meshNames ->
                        Triple(maps.first, maps.second, meshNames)
                    }.flatMapLatest { (map, meshMap, meshNames) ->
                        flow {
                            if (map == null) {
                                emit(Pair<SubmuscleMap?, List<SubmuscleMeshCoverageRow>>(null, emptyList()))
                            } else {
                                val rows = withContext(ioDispatcher) {
                                    SubmuscleLabCoverage.computeMeshRows(
                                        submuscleMap = map,
                                        meshMap = meshMap,
                                        allMeshNames = meshNames
                                    )
                                }
                                emit(Pair(map, rows))
                            }
                        }
                    }

                    val reportAndRowsFlow = combine(
                        exerciseRepository.observeAllExerciseKeys(),
                        meshBundleFlow
                    ) { keys, (map, meshRows) ->
                        val report = map?.let {
                            SubmuscleLabCoverage.compute(
                                submuscleMap = it,
                                importedExerciseKeys = keys.toSet(),
                                precomputedMeshRows = meshRows
                            )
                        }
                        Pair(meshRows, report)
                    }

                    reportAndRowsFlow.flatMapLatest { (meshRows, report) ->
                        if (meshRows.isEmpty()) {
                            flowOf(CoverageAndMeshUi(report = report, meshUi = null))
                        } else {
                            val mappedCount = meshRows.count { it.inDetailedMap }
                            combine(
                                _isMeshCoverageExpanded,
                                _meshCoverageSortMode,
                                _expandedMeshCoverageRegions
                            ) { isExpanded, sortMode, expandedRegions ->
                                val organized = if (isExpanded) {
                                    SubmuscleLabCoverage.organizeMeshCoverage(
                                        rows = meshRows,
                                        sortMode = sortMode
                                    )
                                } else {
                                    null
                                }
                                CoverageAndMeshUi(
                                    report = report,
                                    meshUi = SubmuscleMeshCoverageUiState(
                                        isExpanded = isExpanded,
                                        sortMode = sortMode,
                                        expandedRegionKeys = expandedRegions,
                                        mappedMeshCount = mappedCount,
                                        totalMeshCount = meshRows.size,
                                        regionSections = organized?.regionSections.orEmpty(),
                                        flatRows = organized?.flatRows.orEmpty()
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

    val uiState: StateFlow<Muscle3dLabUiState> = combine(
        combine(_loadState, _selectionState, _searchQuery, _sideFilter) { load, selection, query, side ->
            QuadLoad(load, selection, query, side)
        },
        combine(_avgFrameTimeMs, _gpuLoadTimeMs, _memoryDeltaBytes, _gestureDebug) { avg, gpu, mem, gesture ->
            QuadMetrics(avg, gpu, mem, gesture)
        },
        combine(_resetCameraTrigger, _coverageReport, _selectedMuscleInfo) { resetTrigger, coverageReport, selectedMuscleInfo ->
            Triple(resetTrigger, coverageReport, selectedMuscleInfo)
        },
        submuscleAndMeshCoverageFlow
    ) { loadQuad, metricsQuad, resetAndCoverage, submusclePair ->
        val (resetTrigger, coverageReport, selectedMuscleInfo) = resetAndCoverage
        when (val load = loadQuad.load) {
            InternalLoadState.Loading -> Muscle3dLabUiState.Loading
            is InternalLoadState.Error -> Muscle3dLabUiState.Error(load.error)
            is InternalLoadState.Loaded -> Muscle3dLabUiState.Ready(
                glbPayload = load.glbPayload,
                metadata = load.metadata,
                selection = loadQuad.selection,
                filteredMeshes = Muscle3dMeshFilter.filter(
                    meshes = loadQuad.selection.meshes,
                    query = loadQuad.searchQuery,
                    sideFilter = loadQuad.sideFilter
                ),
                searchQuery = loadQuad.searchQuery,
                sideFilter = loadQuad.sideFilter,
                metrics = Muscle3dMetrics(
                    loadTimeMs = load.parseAndReadTimeMs + metricsQuad.gpuLoadTimeMs,
                    meshCount = load.metadata.meshCount,
                    triangleCount = load.metadata.triangleCount,
                    avgFrameTimeMs = metricsQuad.avgFrameTimeMs,
                    memoryDeltaBytes = metricsQuad.memoryDeltaBytes
                ),
                gestureDebug = metricsQuad.gestureDebug,
                resetCameraTrigger = resetTrigger,
                coverageReport = coverageReport,
                submuscleCoverageReport = submusclePair.report,
                meshCoverageUi = submusclePair.meshUi,
                selectedMuscleInfo = selectedMuscleInfo
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = Muscle3dLabUiState.Loading
    )

    init {
        loadModel()
        loadDebugCoverageIfEnabled()
    }

    fun setScreenVisible(visible: Boolean) {
        _isScreenVisible.value = visible
    }

    fun onToggleMeshCoverageExpanded() {
        _isMeshCoverageExpanded.value = !_isMeshCoverageExpanded.value
    }

    fun onMeshCoverageSortModeChange(mode: SubmuscleMeshSortMode) {
        _meshCoverageSortMode.value = mode
    }

    fun onToggleMeshCoverageRegion(regionKey: String) {
        val current = _expandedMeshCoverageRegions.value
        _expandedMeshCoverageRegions.value = if (regionKey in current) {
            current - regionKey
        } else {
            current + regionKey
        }
    }

    private fun loadDebugCoverageIfEnabled() {
        val repo = exerciseRepository ?: return
        if (!isDebugBuild) return
        viewModelScope.launch {
            val report = withContext(ioDispatcher) {
                try {
                    val total = repo.getExerciseCount()
                    val muscles = repo.getAllExerciseMuscles().map { entity ->
                        ExerciseMuscleEntry(
                            exerciseKey = entity.exerciseKey,
                            muscle = entity.muscle,
                            role = entity.role
                        )
                    }
                    MuscleRegionCoverage.compute(entries = muscles, totalExerciseCount = total)
                } catch (_: Throwable) {
                    null
                }
            }
            if (report != null) {
                _coverageReport.value = report
                Log.d(TAG, MuscleRegionCoverage.formatLogTable(report))
            }
        }
    }

    fun loadModel() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _loadState.value = InternalLoadState.Loading
            _selectionState.value = Muscle3dSelectionState()
            clearSelectedMuscleInfo()
            _searchQuery.value = ""
            _sideFilter.value = MeshSideFilter.ALL
            _avgFrameTimeMs.value = null
            _gpuLoadTimeMs.value = 0L
            _memoryDeltaBytes.value = 0L
            _gestureDebug.value = Muscle3dGestureDebugState()

            val baselineMem = memorySnapshotProvider.currentAllocatedBytes()
            val startMs = clockMs()

            val assetResult = withContext(ioDispatcher) {
                assetSource.readGlbBytes()
            }

            when (assetResult) {
                is GlbAssetLoadResult.Missing -> {
                    _loadState.value = InternalLoadState.Error(
                        Muscle3dError.ModelFileMissing(assetResult.assetPath)
                    )
                }
                is GlbAssetLoadResult.Failed -> {
                    _loadState.value = InternalLoadState.Error(Muscle3dError.LoadFailed)
                }
                is GlbAssetLoadResult.Found -> {
                    val parseResult = withContext(ioDispatcher) {
                        GlbParser.parse(assetResult.bytes)
                    }
                    val elapsedMs = (clockMs() - startMs).coerceAtLeast(0L)
                    val afterParseMem = memorySnapshotProvider.currentAllocatedBytes()
                    val deltaBytes = (afterParseMem - baselineMem).coerceAtLeast(0L)

                    when (parseResult) {
                        is GlbParseResult.Failure -> {
                            _loadState.value = InternalLoadState.Error(
                                Muscle3dError.InvalidGlbModel(parseResult.error)
                            )
                        }
                        is GlbParseResult.Success -> {
                            _selectionState.value = Muscle3dSelectionState.fromMetadata(parseResult.metadata)
                            _memoryDeltaBytes.value = deltaBytes
                            _loadState.value = InternalLoadState.Loaded(
                                glbPayload = GlbBytePayload(
                                    bytes = assetResult.bytes,
                                    loadId = loadIdGenerator.getAndIncrement()
                                ),
                                metadata = parseResult.metadata,
                                parseAndReadTimeMs = elapsedMs,
                                baselineMemoryBytes = baselineMem
                            )
                        }
                    }
                }
            }
        }
    }

    fun onMeshListItemClick(nodeIndex: Int) {
        val currentSelected = _selectionState.value.selectedNodeIndex
        _selectionState.value = _selectionState.value.selectMesh(nodeIndex)
        if (currentSelected == nodeIndex) {
            clearSelectedMuscleInfo()
        } else {
            val rawName = (_loadState.value as? InternalLoadState.Loaded)
                ?.metadata?.meshNodes?.firstOrNull { it.nodeIndex == nodeIndex }?.rawName
            if (rawName != null) {
                resolveMuscleInfoForMesh(rawName)
            } else {
                clearSelectedMuscleInfo()
            }
        }
    }

    fun onViewportMeshPicked(nodeIndex: Int) {
        _selectionState.value = _selectionState.value.selectOrKeep(nodeIndex)
        val rawName = (_loadState.value as? InternalLoadState.Loaded)
            ?.metadata?.meshNodes?.firstOrNull { it.nodeIndex == nodeIndex }?.rawName
        if (rawName != null) {
            resolveMuscleInfoForMesh(rawName)
        } else {
            clearSelectedMuscleInfo()
        }
    }

    fun onToggleIsolateSelected() {
        _selectionState.value = _selectionState.value.toggleIsolateSelected()
        clearSelectedMuscleInfo()
    }

    fun onToggleHideSelected() {
        _selectionState.value = _selectionState.value.toggleHideSelected()
        clearSelectedMuscleInfo()
    }

    fun onClearSelection() {
        _selectionState.value = _selectionState.value.copy(selectedNodeIndex = null, isIsolated = false)
        clearSelectedMuscleInfo()
    }

    fun onShowAll() {
        _selectionState.value = _selectionState.value.showAll()
    }

    fun onResetCamera() {
        _resetCameraTrigger.value = _resetCameraTrigger.value + 1
    }

    fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double) {
        if (avgFrameTimeMs.isFinite() && avgFrameTimeMs >= 0.0) {
            _avgFrameTimeMs.value = avgFrameTimeMs
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSideFilterChange(filter: MeshSideFilter) {
        _sideFilter.value = filter
    }

    fun onGestureDebugUpdated(debug: Muscle3dGestureDebugState) {
        _gestureDebug.value = debug
    }

    fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long) {
        val current = _loadState.value as? InternalLoadState.Loaded ?: return
        _gpuLoadTimeMs.value = gpuLoadTimeMs.coerceAtLeast(0L)
        _memoryDeltaBytes.value = (postLoadMemoryBytes - current.baselineMemoryBytes).coerceAtLeast(0L)
    }

    fun onRendererError() {
        _loadState.value = InternalLoadState.Error(Muscle3dError.LoadFailed)
    }

    private data class QuadLoad(
        val load: InternalLoadState,
        val selection: Muscle3dSelectionState,
        val searchQuery: String,
        val sideFilter: MeshSideFilter
    )

    private data class QuadMetrics(
        val avgFrameTimeMs: Double?,
        val gpuLoadTimeMs: Long,
        val memoryDeltaBytes: Long,
        val gestureDebug: Muscle3dGestureDebugState
    )

    companion object {
        private const val TAG = "Muscle3dLab"
    }
}
