package com.example.workouts.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleError
import com.example.muscle3d.domain.Muscle3dBundleLoader
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dLayerPeeling
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.muscle3d.domain.Muscle3dMeshMapResult
import com.example.muscle3d.domain.Muscle3dRegionVisibilityState
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.muscle3d.domain.SubmuscleDropdownSection
import com.example.muscle3d.domain.SubmuscleGroup
import com.example.muscle3d.domain.SubmuscleMap
import com.example.muscle3d.domain.SubmuscleMapProvider
import com.example.muscle3d.domain.SubmuscleMapResult
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.domain.Sex
import com.example.workouts.data.ExerciseListItem
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.data.FilterOption
import com.example.workouts.data.SourceFilterOption
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.rawNamesFor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class WorkoutsUiState(
    val isImporting: Boolean = false,
    val importError: Boolean = false,
    val searchQuery: String = "",
    val selectedSource: String = "ALL",
    val selectedMuscle: String = "ALL",
    val selectedEquipment: String = "ALL",
    val selectedRegion: MuscleRegion? = null,
    val includeSecondary: Boolean = false,
    val figureSide: FigureSide = FigureSide.FRONT,
    val figureGender: FigureGender = FigureGender.MALE,
    val isMuscleMapCollapsed: Boolean = false,
    val muscleMapDisplayMode: MuscleMapDisplayMode = MuscleMapDisplayMode.MODE_2D,
    val muscle3dBundleState: Muscle3dBundleState = Muscle3dBundleState.Idle,
    val autoPeeledRegions: Set<MuscleRegion> = emptySet(),
    val isLayerPeelActive: Boolean = true,
    val regionVisibility: Muscle3dRegionVisibilityState = Muscle3dRegionVisibilityState(),
    val exercises: List<ExerciseListItem> = emptyList(),
    val sourceOptions: List<SourceFilterOption> = emptyList(),
    val muscleOptions: List<FilterOption> = emptyList(),
    val equipmentOptions: List<FilterOption> = emptyList(),
    val muscleMappingMode: MuscleMappingMode = MuscleMappingMode.GROUPS,
    val submuscleMap: SubmuscleMap? = null,
    val selectedSubmuscleGroups: List<SubmuscleGroup> = emptyList(),
    val selectedSubmuscleFallbackRegion: MuscleRegion? = null,
    val tappedMuscleInfo: MuscleInfoEntry? = null,
    val detailedMuscleDropdownSections: List<SubmuscleDropdownSection>? = null
) {
    val effectivePeeledRegions: Set<MuscleRegion>
        get() = if (isLayerPeelActive) autoPeeledRegions else emptySet()
    val isAnyFilterActive: Boolean
        get() = searchQuery.isNotBlank() ||
            selectedSource != "ALL" ||
            selectedMuscle != "ALL" ||
            selectedEquipment != "ALL" ||
            selectedRegion != null ||
            selectedSubmuscleGroups.isNotEmpty() ||
            includeSecondary
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutsViewModel(
    private val exerciseRepository: ExerciseRepository,
    private val appSettings: AppSettings,
    private val glbAssetSource: GlbAssetSource? = null,
    private val meshMapProvider: Muscle3dMeshMapProvider? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val submuscleMapProvider: SubmuscleMapProvider? = null,
    private val muscleInfoProvider: MuscleInfoProvider? = null
) : ViewModel() {

    companion object {
        @Volatile
        var hasImportedInProcess: Boolean = false
    }

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _tappedMuscleInfo = MutableStateFlow<MuscleInfoEntry?>(null)
    @Volatile
    private var cachedMuscleInfoMap: MuscleInfoMap? = null
    private var resolveMuscleInfoJob: Job? = null
    private val muscleInfoToken = AtomicLong(0L)

    private val _importError = MutableStateFlow(false)
    val importError: StateFlow<Boolean> = _importError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedSource = MutableStateFlow(appSettings.exerciseSourceFilter.value)
    val selectedSource: StateFlow<String> = _selectedSource.asStateFlow()

    private val _selectedMuscle = MutableStateFlow("ALL")
    val selectedMuscle: StateFlow<String> = _selectedMuscle.asStateFlow()

    private val _selectedEquipment = MutableStateFlow("ALL")
    val selectedEquipment: StateFlow<String> = _selectedEquipment.asStateFlow()

    private val _selectedRegion = MutableStateFlow<MuscleRegion?>(null)
    val selectedRegion: StateFlow<MuscleRegion?> = _selectedRegion.asStateFlow()

    private val _includeSecondary = MutableStateFlow(false)
    val includeSecondary: StateFlow<Boolean> = _includeSecondary.asStateFlow()

    private val _figureSide = MutableStateFlow(FigureSide.FRONT)
    val figureSide: StateFlow<FigureSide> = _figureSide.asStateFlow()

    private val _muscle3dBundleState = MutableStateFlow<Muscle3dBundleState>(Muscle3dBundleState.Idle)
    val muscle3dBundleState: StateFlow<Muscle3dBundleState> = _muscle3dBundleState.asStateFlow()

    private val _isLayerPeelActive = MutableStateFlow(true)
    private val _regionVisibility = MutableStateFlow(Muscle3dRegionVisibilityState())

    private val _isScreenVisible = MutableStateFlow(false)
    private val _submuscleMap = MutableStateFlow<SubmuscleMap?>(null)
    private val _meshMap = MutableStateFlow<Muscle3dMeshMap?>(null)
    private val _selectedSubmuscleGroupIds = MutableStateFlow<List<String>>(emptyList())
    private val _selectedFrom3dTap = MutableStateFlow(false)

    private data class DetailedDropdownCacheKey(
        val submuscleMap: SubmuscleMap,
        val importedKeys: Set<String>,
        val source: String,
        val includeSecondary: Boolean,
        val meshMap: Muscle3dMeshMap?
    )

    @Volatile
    private var detailedDropdownCache: Pair<DetailedDropdownCacheKey, List<SubmuscleDropdownSection>>? = null

    private val bundleLoader: Muscle3dBundleLoader? =
        if (glbAssetSource != null && meshMapProvider != null) {
            Muscle3dBundleLoader(
                glbAssetSource = glbAssetSource,
                meshMapProvider = meshMapProvider,
                ioDispatcher = ioDispatcher
            )
        } else {
            null
        }

    private val sourceOptions = exerciseRepository.getSourceCounts()

    private val muscleOptions = _selectedSource.flatMapLatest { source ->
        exerciseRepository.getPrimaryMuscleCounts(source)
    }

    private val equipmentOptions = _selectedSource.flatMapLatest { source ->
        exerciseRepository.getEquipmentCounts(source)
    }

    private val shouldCollectExerciseKeysFlow: Flow<Boolean> = combine(
        appSettings.muscleMappingMode,
        _isScreenVisible
    ) { mode, visible ->
        mode == MuscleMappingMode.DETAILED && visible
    }.distinctUntilChanged()

    private val importedExerciseKeysFlow: Flow<Set<String>?> =
        shouldCollectExerciseKeysFlow.flatMapLatest { shouldCollect ->
            if (shouldCollect) {
                exerciseRepository.observeAllExerciseKeys()
                    .map<List<String>, Set<String>?> { it.toSet() }
            } else {
                flowOf(null)
            }
        }

    private data class DetailedMatchDecision(
        val mappingMode: MuscleMappingMode,
        val submuscleMap: SubmuscleMap?,
        val selectedGroups: List<SubmuscleGroup>,
        val fallbackRegion: MuscleRegion?,
        val useRegionSql: Boolean,
        val orderedSubmuscleKeys: List<String>?,
        val primaryKeySet: Set<String>
    )

    private data class DetailedStateBundle(
        val decision: DetailedMatchDecision,
        val dropdownSections: List<SubmuscleDropdownSection>?
    )

    private data class FilterParamsWithDropdown(
        val params: FilterParams,
        val dropdownSections: List<SubmuscleDropdownSection>?
    )

    private val detailedBundleFlow: Flow<DetailedStateBundle> = combine(
        combine(
            appSettings.muscleMappingMode,
            _selectedRegion,
            _includeSecondary
        ) { mode, region, incSec -> Triple(mode, region, incSec) }.distinctUntilChanged(),
        combine(
            _selectedSubmuscleGroupIds,
            _selectedFrom3dTap,
            _submuscleMap
        ) { ids, from3d, map -> Triple(ids, from3d, map) }.distinctUntilChanged(),
        combine(
            _selectedSource,
            _meshMap
        ) { source, meshMap -> Pair(source, meshMap) }.distinctUntilChanged(),
        importedExerciseKeysFlow.distinctUntilChanged()
    ) { base, sub, sourceAndMesh, importedKeys ->
        val mode = base.first
        val region = base.second
        val includeSecondary = base.third
        val groupIds = sub.first
        val from3d = sub.second
        val map = sub.third
        val source = sourceAndMesh.first
        val meshMap = sourceAndMesh.second

        val decision = if (mode != MuscleMappingMode.DETAILED || !from3d || (region == null && groupIds.isEmpty())) {
            DetailedMatchDecision(
                mappingMode = mode,
                submuscleMap = if (mode == MuscleMappingMode.DETAILED) map else null,
                selectedGroups = emptyList(),
                fallbackRegion = null,
                useRegionSql = true,
                orderedSubmuscleKeys = null,
                primaryKeySet = emptySet()
            )
        } else {
            val resolvedGroups = if (map != null) {
                groupIds.mapNotNull { map.group(it) }
            } else {
                emptyList()
            }
            if (map != null && resolvedGroups.isNotEmpty()) {
                val matches = map.matchExercisesForGroups(
                    groupIds = resolvedGroups.map { it.id }.toSet(),
                    includeSecondary = includeSecondary
                )
                val sourcePrefix = if (source == "ALL") null else "$source:"
                val matchedInDb = if (importedKeys != null) {
                    matches.allOrderedKeys.filter { key ->
                        key in importedKeys && (sourcePrefix == null || key.startsWith(sourcePrefix))
                    }
                } else {
                    emptyList()
                }
                if (matchedInDb.isNotEmpty()) {
                    DetailedMatchDecision(
                        mappingMode = mode,
                        submuscleMap = map,
                        selectedGroups = resolvedGroups,
                        fallbackRegion = null,
                        useRegionSql = false,
                        orderedSubmuscleKeys = matchedInDb,
                        primaryKeySet = matches.primaryKeys.toSet()
                    )
                } else {
                    DetailedMatchDecision(
                        mappingMode = mode,
                        submuscleMap = map,
                        selectedGroups = resolvedGroups,
                        fallbackRegion = region,
                        useRegionSql = true,
                        orderedSubmuscleKeys = null,
                        primaryKeySet = emptySet()
                    )
                }
            } else {
                DetailedMatchDecision(
                    mappingMode = mode,
                    submuscleMap = map,
                    selectedGroups = emptyList(),
                    fallbackRegion = region,
                    useRegionSql = true,
                    orderedSubmuscleKeys = null,
                    primaryKeySet = emptySet()
                )
            }
        }

        val dropdownSections = if (mode == MuscleMappingMode.DETAILED && map != null && importedKeys != null) {
            val cacheKey = DetailedDropdownCacheKey(map, importedKeys, source, includeSecondary, meshMap)
            val cached = detailedDropdownCache
            if (cached != null && cached.first == cacheKey) {
                cached.second
            } else {
                map.buildDetailedDropdownSections(
                    importedKeys = importedKeys,
                    selectedSource = source,
                    includeSecondary = includeSecondary,
                    meshMap = meshMap
                ).also { built ->
                    detailedDropdownCache = cacheKey to built
                }
            }
        } else {
            null
        }

        DetailedStateBundle(
            decision = decision,
            dropdownSections = dropdownSections
        )
    }.distinctUntilChanged()

    private val exercisesAndDecision: Flow<Triple<List<ExerciseListItem>, DetailedMatchDecision, List<SubmuscleDropdownSection>?>> = combine(
        combine(_searchQuery, _selectedSource) { query, source -> Pair(query, source) },
        combine(_selectedMuscle, _selectedEquipment) { muscle, equipment -> Pair(muscle, equipment) },
        combine(_selectedRegion, _includeSecondary) { region, incSec -> Pair(region, incSec) },
        detailedBundleFlow
    ) { baseFilter, filterOpts, regionOpts, detailedBundle ->
        FilterParamsWithDropdown(
            params = FilterParams(
                query = baseFilter.first.trim(),
                source = baseFilter.second,
                muscle = filterOpts.first,
                equipment = filterOpts.second,
                region = regionOpts.first,
                includeSecondary = regionOpts.second,
                decision = detailedBundle.decision
            ),
            dropdownSections = detailedBundle.dropdownSections
        )
    }.flatMapLatest { (params, dropdownSections) ->
        val decision = params.decision
        val effectiveMuscle = if (decision.mappingMode == MuscleMappingMode.DETAILED && !decision.useRegionSql) {
            "ALL"
        } else {
            params.muscle
        }
        val rawMuscles = if (decision.useRegionSql) {
            params.region?.let { rawNamesFor(it) }.orEmpty()
        } else {
            emptyList()
        }
        val baseFlow = exerciseRepository.getExercisesFiltered(
            query = params.query.lowercase(),
            source = params.source,
            muscle = effectiveMuscle,
            equipment = params.equipment,
            regionMuscles = rawMuscles,
            includeSecondary = params.includeSecondary
        )
        val targetKeys = decision.orderedSubmuscleKeys
        if (targetKeys == null) {
            baseFlow.map { Triple(it, decision, dropdownSections) }
        } else {
            val allowedSet = targetKeys.toSet()
            val primarySet = decision.primaryKeySet
            baseFlow.map { list ->
                val sorted = list.filter { it.key in allowedSet }
                    .sortedBy { if (it.key in primarySet) 0 else 1 }
                Triple(sorted, decision, dropdownSections)
            }
        }
    }

    private data class FilterParams(
        val query: String,
        val source: String,
        val muscle: String,
        val equipment: String,
        val region: MuscleRegion?,
        val includeSecondary: Boolean,
        val decision: DetailedMatchDecision
    )

    private data class FigureSubState(
        val region: MuscleRegion?,
        val includeSecondary: Boolean,
        val side: FigureSide,
        val gender: FigureGender,
        val isCollapsed: Boolean,
        val displayMode: MuscleMapDisplayMode,
        val bundle3dState: Muscle3dBundleState,
        val autoPeeledRegions: Set<MuscleRegion>,
        val isLayerPeelActive: Boolean,
        val regionVisibility: Muscle3dRegionVisibilityState,
        val tappedMuscleInfo: MuscleInfoEntry?
    )

    private val figureSubStateFlow = combine(
        combine(_selectedRegion, _includeSecondary) { region, incSec -> Pair(region, incSec) },
        combine(_figureSide, appSettings.muscleMapCollapsed) { side, collapsed -> Pair(side, collapsed) },
        appSettings.profileSettings,
        combine(appSettings.muscleMapDisplayMode, _muscle3dBundleState) { mode, bundle -> Pair(mode, bundle) },
        combine(_isLayerPeelActive, _regionVisibility, _tappedMuscleInfo) { peelActive, vis, info ->
            Triple(peelActive, vis, info)
        }
    ) { reg, sideCol, profile, mode3d, vis3d ->
        val gender = if (profile.sex == Sex.FEMALE) FigureGender.FEMALE else FigureGender.MALE
        val autoPeeled = Muscle3dLayerPeeling.autoPeeledRegions(
            primaryRegions = setOfNotNull(reg.first)
        )
        FigureSubState(
            region = reg.first,
            includeSecondary = reg.second,
            side = sideCol.first,
            gender = gender,
            isCollapsed = sideCol.second,
            displayMode = mode3d.first,
            bundle3dState = mode3d.second,
            autoPeeledRegions = autoPeeled,
            isLayerPeelActive = vis3d.first,
            regionVisibility = vis3d.second,
            tappedMuscleInfo = vis3d.third
        )
    }

    private fun clearTappedMuscleInfo() {
        muscleInfoToken.incrementAndGet()
        resolveMuscleInfoJob?.cancel()
        _tappedMuscleInfo.value = null
    }

    private fun resolveMuscleInfoForMesh(rawMeshName: String) {
        val token = muscleInfoToken.incrementAndGet()
        resolveMuscleInfoJob?.cancel()
        val provider = muscleInfoProvider ?: run {
            _tappedMuscleInfo.value = null
            return
        }
        val cached = cachedMuscleInfoMap
        if (cached != null) {
            _tappedMuscleInfo.value = cached.infoForMesh(rawMeshName)
            return
        }
        resolveMuscleInfoJob = viewModelScope.launch {
            val res = withContext(ioDispatcher) {
                provider.getMuscleInfo()
            }
            if (!isActive || token != muscleInfoToken.get()) return@launch
            if (res is MuscleInfoResult.Success) {
                cachedMuscleInfoMap = res.map
                _tappedMuscleInfo.value = res.map.infoForMesh(rawMeshName)
            } else {
                _tappedMuscleInfo.value = null
            }
        }
    }

    val uiState: StateFlow<WorkoutsUiState> = combine(
        combine(_isImporting, _importError, _searchQuery, _selectedSource) { importing, error, query, source ->
            Quad1(importing, error, query, source)
        },
        combine(_selectedMuscle, _selectedEquipment) { muscle, equipment ->
            Pair(muscle, equipment)
        },
        combine(sourceOptions, muscleOptions, equipmentOptions) { sources, muscles, equipment ->
            Triple(sources, muscles, equipment)
        },
        figureSubStateFlow,
        exercisesAndDecision
    ) { quad1, filters, options, figureState, exerciseAndDecision ->
        val decision = exerciseAndDecision.second
        WorkoutsUiState(
            isImporting = quad1.importing,
            importError = quad1.error,
            searchQuery = quad1.query,
            selectedSource = quad1.source,
            selectedMuscle = filters.first,
            selectedEquipment = filters.second,
            selectedRegion = figureState.region,
            includeSecondary = figureState.includeSecondary,
            figureSide = figureState.side,
            figureGender = figureState.gender,
            isMuscleMapCollapsed = figureState.isCollapsed,
            muscleMapDisplayMode = figureState.displayMode,
            muscle3dBundleState = figureState.bundle3dState,
            autoPeeledRegions = figureState.autoPeeledRegions,
            isLayerPeelActive = figureState.isLayerPeelActive,
            regionVisibility = figureState.regionVisibility,
            sourceOptions = options.first,
            muscleOptions = options.second,
            equipmentOptions = options.third,
            exercises = exerciseAndDecision.first,
            muscleMappingMode = decision.mappingMode,
            submuscleMap = decision.submuscleMap,
            selectedSubmuscleGroups = decision.selectedGroups,
            selectedSubmuscleFallbackRegion = decision.fallbackRegion,
            tappedMuscleInfo = figureState.tappedMuscleInfo,
            detailedMuscleDropdownSections = exerciseAndDecision.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = WorkoutsUiState(
            selectedSource = _selectedSource.value,
            isMuscleMapCollapsed = appSettings.muscleMapCollapsed.value,
            muscleMapDisplayMode = appSettings.muscleMapDisplayMode.value,
            muscleMappingMode = appSettings.muscleMappingMode.value,
            tappedMuscleInfo = null
        )
    )

    init {
        if (hasImportedInProcess) {
            validateRememberedSource()
        } else {
            triggerImportIfNeeded()
        }
        viewModelScope.launch {
            combine(appSettings.muscleMapDisplayMode, appSettings.muscleMapCollapsed) { mode, collapsed ->
                Pair(mode, collapsed)
            }.collect { (mode, collapsed) ->
                if (mode == MuscleMapDisplayMode.MODE_3D && !collapsed) {
                    ensure3dBundleLoaded()
                } else if (mode != MuscleMapDisplayMode.MODE_3D) {
                    clearTappedMuscleInfo()
                }
            }
        }
        if (submuscleMapProvider != null) {
            viewModelScope.launch {
                var previousMode = appSettings.muscleMappingMode.value
                appSettings.muscleMappingMode.collect { mode ->
                    if (mode != previousMode) {
                        previousMode = mode
                        clearTappedMuscleInfo()
                        _selectedMuscle.value = "ALL"
                        if (mode == MuscleMappingMode.GROUPS && _selectedSubmuscleGroupIds.value.isNotEmpty()) {
                            _selectedRegion.value = null
                        }
                    }
                    if (mode == MuscleMappingMode.DETAILED) {
                        if (_submuscleMap.value == null) {
                            val res = submuscleMapProvider.getSubmuscleMap()
                            if (res is SubmuscleMapResult.Success) {
                                _submuscleMap.value = res.map
                            }
                        }
                        if (_meshMap.value == null && meshMapProvider != null) {
                            val res = meshMapProvider.getMeshMap()
                            if (res is Muscle3dMeshMapResult.Success) {
                                _meshMap.value = res.meshMap
                            }
                        }
                    } else if (mode == MuscleMappingMode.GROUPS) {
                        _selectedSubmuscleGroupIds.value = emptyList()
                        _selectedFrom3dTap.value = false
                    }
                }
            }
        } else {
            viewModelScope.launch {
                var previousMode = appSettings.muscleMappingMode.value
                appSettings.muscleMappingMode.collect { mode ->
                    if (mode != previousMode) {
                        previousMode = mode
                        clearTappedMuscleInfo()
                        _selectedMuscle.value = "ALL"
                    }
                }
            }
        }
    }

    fun setScreenVisible(visible: Boolean) {
        _isScreenVisible.value = visible
    }

    fun triggerImportIfNeeded() {
        if (hasImportedInProcess) return
        performImport()
    }

    fun retryImport() {
        performImport()
    }

    private fun performImport() {
        viewModelScope.launch {
            _isImporting.value = true
            _importError.value = false
            try {
                exerciseRepository.importAllPacks()
                hasImportedInProcess = true
                validateRememberedSource()
            } catch (_: Exception) {
                _importError.value = true
            } finally {
                _isImporting.value = false
            }
        }
    }

    private fun validateRememberedSource() {
        viewModelScope.launch {
            val sources = exerciseRepository.getSourceCountsList()
            val remembered = _selectedSource.value
            if (remembered != "ALL" && sources.none { it.source == remembered }) {
                _selectedSource.value = "ALL"
                appSettings.setExerciseSourceFilter("ALL")
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onClearSearch() {
        _searchQuery.value = ""
    }

    fun onSourceSelected(source: String) {
        if (_selectedSource.value != source) {
            _selectedSource.value = source
            appSettings.setExerciseSourceFilter(source)
            // Reset cascading filters to ALL
            _selectedMuscle.value = "ALL"
            _selectedEquipment.value = "ALL"
            clearTappedMuscleInfo()
        }
    }

    fun onMuscleSelected(muscle: String) {
        _selectedMuscle.value = muscle
    }

    fun onDetailedMuscleGroupSelected(groupId: String?) {
        if (appSettings.muscleMappingMode.value != MuscleMappingMode.DETAILED) return
        clearTappedMuscleInfo()
        _selectedMuscle.value = "ALL"
        val normalizedId = groupId?.trim()?.takeIf { it.isNotEmpty() && !it.equals("ALL", ignoreCase = true) }
        if (normalizedId == null) {
            _selectedSubmuscleGroupIds.value = emptyList()
            _selectedFrom3dTap.value = false
            _selectedRegion.value = null
            return
        }
        val subMap = _submuscleMap.value ?: return
        if (subMap.group(normalizedId) == null) return
        val meshMap = _meshMap.value
            ?: (_muscle3dBundleState.value as? Muscle3dBundleState.Ready)?.meshMap
        val resolvedRegion = subMap.regionForGroup(normalizedId, meshMap)
        _selectedSubmuscleGroupIds.value = listOf(normalizedId)
        _selectedFrom3dTap.value = true
        _selectedRegion.value = resolvedRegion
        _isLayerPeelActive.value = true
    }

    fun onEquipmentSelected(equipment: String) {
        _selectedEquipment.value = equipment
    }

    fun selectRegion(region: MuscleRegion?) {
        _selectedSubmuscleGroupIds.value = emptyList()
        _selectedFrom3dTap.value = false
        clearTappedMuscleInfo()
        val next = if (_selectedRegion.value == region) null else region
        if (next != _selectedRegion.value) {
            _selectedRegion.value = next
            _isLayerPeelActive.value = true
        }
    }

    fun setIncludeSecondary(include: Boolean) {
        _includeSecondary.value = include
    }

    fun toggleIncludeSecondary() {
        _includeSecondary.value = !_includeSecondary.value
    }

    fun setFigureSide(side: FigureSide) {
        _figureSide.value = side
    }

    fun toggleFigureSide() {
        _figureSide.value = if (_figureSide.value == FigureSide.FRONT) FigureSide.BACK else FigureSide.FRONT
    }

    fun setMuscleMapCollapsed(collapsed: Boolean) {
        appSettings.setMuscleMapCollapsed(collapsed)
    }

    fun toggleMuscleMapCollapsed() {
        appSettings.setMuscleMapCollapsed(!appSettings.muscleMapCollapsed.value)
    }

    fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {
        appSettings.setMuscleMapDisplayMode(mode)
        clearTappedMuscleInfo()
        if (mode == MuscleMapDisplayMode.MODE_3D && !appSettings.muscleMapCollapsed.value) {
            ensure3dBundleLoaded()
        } else if (mode == MuscleMapDisplayMode.MODE_2D) {
            _regionVisibility.value = Muscle3dRegionVisibilityState()
            _isLayerPeelActive.value = true
            _selectedSubmuscleGroupIds.value = emptyList()
            _selectedFrom3dTap.value = false
        }
    }

    fun setLayerPeelActive(active: Boolean) {
        _isLayerPeelActive.value = active
    }

    fun on3dToggleIsolateSelectedRegion() {
        val region = _selectedRegion.value ?: return
        _regionVisibility.value = _regionVisibility.value.toggleIsolate(region)
    }

    fun on3dToggleHideSelectedRegion() {
        val region = _selectedRegion.value ?: return
        _regionVisibility.value = _regionVisibility.value.toggleHide(region)
    }

    fun on3dShowAllRegions() {
        _regionVisibility.value = _regionVisibility.value.showAll()
        _isLayerPeelActive.value = false
    }

    fun on3dMeshPicked(nodeIndex: Int) {
        val ready = _muscle3dBundleState.value as? Muscle3dBundleState.Ready ?: return
        val mesh = ready.metadata.meshNodes.firstOrNull { it.nodeIndex == nodeIndex } ?: return
        val region = ready.meshMap.regionOf(mesh.rawName)
        if (appSettings.muscleMappingMode.value != MuscleMappingMode.DETAILED) {
            val targetRegion = region ?: run {
                clearTappedMuscleInfo()
                return
            }
            if (_selectedFrom3dTap.value && _selectedRegion.value == targetRegion) {
                _selectedRegion.value = null
                _selectedFrom3dTap.value = false
                clearTappedMuscleInfo()
            } else {
                _selectedSubmuscleGroupIds.value = emptyList()
                _selectedRegion.value = targetRegion
                _selectedFrom3dTap.value = true
                _isLayerPeelActive.value = true
                resolveMuscleInfoForMesh(mesh.rawName)
            }
            return
        }

        val groupIds = _submuscleMap.value?.groupIdsForMesh(mesh.rawName).orEmpty()
        if (groupIds.isNotEmpty()) {
            if (_selectedFrom3dTap.value && _selectedSubmuscleGroupIds.value == groupIds) {
                _selectedSubmuscleGroupIds.value = emptyList()
                _selectedFrom3dTap.value = false
                _selectedRegion.value = null
                clearTappedMuscleInfo()
            } else {
                _selectedMuscle.value = "ALL"
                _selectedSubmuscleGroupIds.value = groupIds
                _selectedFrom3dTap.value = true
                _selectedRegion.value = region
                _isLayerPeelActive.value = true
                resolveMuscleInfoForMesh(mesh.rawName)
            }
        } else {
            val targetRegion = region ?: run {
                clearTappedMuscleInfo()
                return
            }
            val hadSubmuscleSelection = _selectedSubmuscleGroupIds.value.isNotEmpty()
            _selectedSubmuscleGroupIds.value = emptyList()
            if (!hadSubmuscleSelection && _selectedFrom3dTap.value && _selectedRegion.value == targetRegion) {
                _selectedFrom3dTap.value = false
                _selectedRegion.value = null
                clearTappedMuscleInfo()
            } else {
                _selectedMuscle.value = "ALL"
                _selectedFrom3dTap.value = true
                _selectedRegion.value = targetRegion
                _isLayerPeelActive.value = true
                clearTappedMuscleInfo()
            }
        }
    }

    fun on3dRendererError() {
        _muscle3dBundleState.value = Muscle3dBundleState.Error(Muscle3dBundleError.LoadFailed)
    }

    private fun ensure3dBundleLoaded() {
        if (_muscle3dBundleState.value !is Muscle3dBundleState.Idle) return
        val loader = bundleLoader
        if (loader == null) {
            _muscle3dBundleState.value = Muscle3dBundleState.Error(
                Muscle3dBundleError.ModelMissing(AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH)
            )
            return
        }
        _muscle3dBundleState.value = Muscle3dBundleState.Loading
        viewModelScope.launch {
            val loaded = loader.load()
            if (loaded is Muscle3dBundleState.Ready) {
                _meshMap.value = loaded.meshMap
            }
            _muscle3dBundleState.value = loaded
        }
    }

    fun onClearFilters() {
        _searchQuery.value = ""
        _selectedSource.value = "ALL"
        appSettings.setExerciseSourceFilter("ALL")
        _selectedMuscle.value = "ALL"
        _selectedEquipment.value = "ALL"
        _selectedRegion.value = null
        _selectedSubmuscleGroupIds.value = emptyList()
        _selectedFrom3dTap.value = false
        clearTappedMuscleInfo()
        _includeSecondary.value = false
        _regionVisibility.value = Muscle3dRegionVisibilityState()
        _isLayerPeelActive.value = true
    }

    private data class Quad1(
        val importing: Boolean,
        val error: Boolean,
        val query: String,
        val source: String
    )
}
