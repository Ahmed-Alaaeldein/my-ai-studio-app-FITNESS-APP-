package com.example.workouts.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dAnatomyNames
import com.example.muscle3d.domain.Muscle3dBundleError
import com.example.muscle3d.domain.Muscle3dBundleLoader
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dFacingRule
import com.example.muscle3d.domain.Muscle3dLayerPeeling
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.muscle3d.domain.Muscle3dMeshMapResult
import com.example.muscle3d.domain.Muscle3dRegionVisibilityState
import com.example.muscle3d.domain.MuscleRegionAnatomyGroup
import com.example.muscle3d.domain.SubmuscleGroup
import com.example.muscle3d.domain.SubmuscleMap
import com.example.muscle3d.domain.SubmuscleMapProvider
import com.example.muscle3d.domain.SubmuscleMapResult
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.domain.Sex
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.workouts.data.ExerciseListItem
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.regionsOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicLong

data class Muscle3dTappedCaption(
    val rawMeshName: String,
    val region: MuscleRegion?,
    val submuscleGroupLabels: List<String> = emptyList()
)

sealed interface ExerciseDetailUiState {
    object Loading : ExerciseDetailUiState
    object NotFound : ExerciseDetailUiState
    data class Success(
        val exercise: ExerciseRecordEntity,
        val primaryMuscles: List<String>,
        val secondaryMuscles: List<String>,
        val primaryRegions: Set<MuscleRegion>,
        val secondaryRegions: Set<MuscleRegion>,
        val mediaList: List<ExerciseMediaEntity>,
        val packMeta: ExercisePackMetaEntity?,
        val instructionsList: List<String>,
        val figureGender: FigureGender = FigureGender.MALE,
        val muscleMapDisplayMode: MuscleMapDisplayMode = MuscleMapDisplayMode.MODE_2D,
        val muscle3dBundleState: Muscle3dBundleState = Muscle3dBundleState.Idle,
        val initialYawRad: Double = Muscle3dFacingRule.FRONT_YAW_RAD,
        val tappedMeshCaption: Muscle3dTappedCaption? = null,
        val anatomyGroups: List<MuscleRegionAnatomyGroup> = emptyList(),
        val autoPeeledRegions: Set<MuscleRegion> = emptySet(),
        val isLayerPeelActive: Boolean = true,
        val regionVisibility: Muscle3dRegionVisibilityState = Muscle3dRegionVisibilityState(),
        val muscleMappingMode: MuscleMappingMode = MuscleMappingMode.GROUPS,
        val detailedPrimaryGroups: List<SubmuscleGroup> = emptyList(),
        val detailedSecondaryGroups: List<SubmuscleGroup> = emptyList(),
        val detailedPrimaryMeshes: Set<String> = emptySet(),
        val detailedSecondaryMeshes: Set<String> = emptySet(),
        val tappedSubmuscleMeshes: Set<String> = emptySet(),
        val submuscleMap: SubmuscleMap? = null,
        val tappedMuscleInfo: MuscleInfoEntry? = null
    ) : ExerciseDetailUiState {
        val effectivePeeledRegions: Set<MuscleRegion>
            get() = if (isLayerPeelActive) autoPeeledRegions else emptySet()
        val usesDetailedExerciseHighlight: Boolean
            get() = muscleMappingMode == MuscleMappingMode.DETAILED &&
                (detailedPrimaryGroups.isNotEmpty() || detailedSecondaryGroups.isNotEmpty())
    }
}

class ExerciseDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val exerciseRepository: ExerciseRepository,
    private val appSettings: AppSettings? = null,
    private val glbAssetSource: GlbAssetSource? = null,
    private val meshMapProvider: Muscle3dMeshMapProvider? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val submuscleMapProvider: SubmuscleMapProvider? = null,
    private val muscleInfoProvider: MuscleInfoProvider? = null
) : ViewModel() {

    private val rawKey: String? = savedStateHandle.get<String>("key")
    private val decodedKey: String? = rawKey?.let {
        try {
            URLDecoder.decode(it, "UTF-8")
        } catch (_: Exception) {
            it
        }
    }

    private val fallbackDisplayMode = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
    private val displayModeFlow: StateFlow<MuscleMapDisplayMode> =
        appSettings?.muscleMapDisplayMode ?: fallbackDisplayMode
    private val fallbackMappingMode = MutableStateFlow(MuscleMappingMode.GROUPS)
    private val mappingModeFlow: StateFlow<MuscleMappingMode> =
        appSettings?.muscleMappingMode ?: fallbackMappingMode

    private val _muscle3dBundleState = MutableStateFlow<Muscle3dBundleState>(Muscle3dBundleState.Idle)
    private val _tappedMeshCaption = MutableStateFlow<Muscle3dTappedCaption?>(null)
    private val _tappedSubmuscleMeshes = MutableStateFlow<Set<String>>(emptySet())
    private val _tappedMuscleInfo = MutableStateFlow<MuscleInfoEntry?>(null)
    private val _meshMap = MutableStateFlow<Muscle3dMeshMap?>(null)
    private val _submuscleMap = MutableStateFlow<SubmuscleMap?>(null)
    private val _isLayerPeelActive = MutableStateFlow(true)
    private val _regionVisibility = MutableStateFlow(Muscle3dRegionVisibilityState())

    @Volatile
    private var cachedMuscleInfoMap: MuscleInfoMap? = null
    private var resolveMuscleInfoJob: Job? = null
    private val muscleInfoToken = AtomicLong(0L)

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
            _tappedMuscleInfo.value = cached.entryForMesh(rawMeshName)
            return
        }
        resolveMuscleInfoJob = viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                provider.getMuscleInfo()
            }
            if (!isActive || token != muscleInfoToken.get()) return@launch
            if (result is MuscleInfoResult.Success) {
                cachedMuscleInfoMap = result.map
                _tappedMuscleInfo.value = result.map.entryForMesh(rawMeshName)
            } else {
                _tappedMuscleInfo.value = null
            }
        }
    }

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

    private val baseExerciseFlow = flow {
        if (decodedKey.isNullOrBlank()) {
            emit(ExerciseDetailUiState.NotFound)
            return@flow
        }

        val exercise = exerciseRepository.getExerciseByKey(decodedKey)
        if (exercise == null) {
            emit(ExerciseDetailUiState.NotFound)
            return@flow
        }

        val muscles = exerciseRepository.getMusclesForExercise(decodedKey)
        val media = exerciseRepository.getMediaForExercise(decodedKey)
        val packMeta = exerciseRepository.getPackMeta(exercise.source)

        val primary = muscles.filter { it.role == "PRIMARY" }.map { it.muscle }
        val secondary = muscles.filter { it.role == "SECONDARY" }.map { it.muscle }
        val regionsResult = regionsOf(primary, secondary)

        val instructions = mutableListOf<String>()
        try {
            val jsonArray = JSONArray(exercise.instructions)
            for (i in 0 until jsonArray.length()) {
                val step = jsonArray.optString(i, "").trim()
                if (step.isNotEmpty()) {
                    instructions.add(step)
                }
            }
        } catch (_: Exception) {
            // fallback
        }

        val figureGender = if (appSettings?.profileSettings?.value?.sex == Sex.FEMALE) {
            FigureGender.FEMALE
        } else {
            FigureGender.MALE
        }

        val autoPeeled = Muscle3dLayerPeeling.autoPeeledRegions(
            primaryRegions = regionsResult.primary,
            secondaryRegions = regionsResult.secondary
        )

        emit(
            ExerciseDetailUiState.Success(
                exercise = exercise,
                primaryMuscles = primary,
                secondaryMuscles = secondary,
                primaryRegions = regionsResult.primary,
                secondaryRegions = regionsResult.secondary,
                mediaList = media,
                packMeta = packMeta,
                instructionsList = instructions,
                figureGender = figureGender,
                initialYawRad = Muscle3dFacingRule.initialYawRad(regionsResult.primary),
                autoPeeledRegions = autoPeeled
            )
        )
    }

    private data class Detail3dControls(
        val caption: Muscle3dTappedCaption?,
        val tappedSubmuscleMeshes: Set<String>,
        val meshMap: Muscle3dMeshMap?,
        val submuscleMap: SubmuscleMap?,
        val mappingMode: MuscleMappingMode,
        val isLayerPeelActive: Boolean,
        val regionVisibility: Muscle3dRegionVisibilityState,
        val tappedMuscleInfo: MuscleInfoEntry?
    )

    private val detail3dControlsFlow = combine(
        combine(_tappedMeshCaption, _tappedSubmuscleMeshes, _tappedMuscleInfo) { caption, subMeshes, muscleInfo ->
            Triple(caption, subMeshes, muscleInfo)
        },
        combine(_meshMap, _submuscleMap, mappingModeFlow) { meshMap, subMap, mappingMode ->
            Triple(meshMap, subMap, mappingMode)
        },
        _isLayerPeelActive,
        _regionVisibility
    ) { tapInfo, mapInfo, peelActive, visibility ->
        Detail3dControls(
            caption = tapInfo.first,
            tappedSubmuscleMeshes = tapInfo.second,
            tappedMuscleInfo = tapInfo.third,
            meshMap = mapInfo.first,
            submuscleMap = mapInfo.second,
            mappingMode = mapInfo.third,
            isLayerPeelActive = peelActive,
            regionVisibility = visibility
        )
    }

    val uiState: StateFlow<ExerciseDetailUiState> = combine(
        baseExerciseFlow,
        displayModeFlow,
        _muscle3dBundleState,
        detail3dControlsFlow
    ) { base, mode, bundleState, controls ->
        when (base) {
            is ExerciseDetailUiState.Success -> {
                val activeMeshMap = controls.meshMap
                    ?: (bundleState as? Muscle3dBundleState.Ready)?.meshMap
                val anatomyGroups = if (activeMeshMap != null) {
                    Muscle3dAnatomyNames.buildAnatomyGroups(
                        primaryRegions = base.primaryRegions,
                        secondaryRegions = base.secondaryRegions,
                        meshMap = activeMeshMap
                    )
                } else {
                    emptyList()
                }
                val activeSubMap = if (controls.mappingMode == MuscleMappingMode.DETAILED) {
                    controls.submuscleMap
                } else {
                    null
                }
                val entry = activeSubMap?.exerciseEntry(base.exercise.key)
                val detailedPrimary = entry?.primaryGroupIds?.mapNotNull { activeSubMap.group(it) }.orEmpty()
                val primaryIdSet = entry?.primaryGroupIds?.toSet().orEmpty()
                val detailedSecondary = entry?.secondaryGroupIds
                    ?.filter { it !in primaryIdSet }
                    ?.mapNotNull { activeSubMap.group(it) }
                    .orEmpty()
                val detailedPrimaryMeshes = if (entry != null) {
                    activeSubMap.meshesForGroups(entry.primaryGroupIds)
                } else {
                    emptySet()
                }
                val detailedSecondaryMeshes = if (entry != null) {
                    activeSubMap.meshesForGroups(entry.secondaryGroupIds.filter { it !in primaryIdSet })
                } else {
                    emptySet()
                }

                base.copy(
                    muscleMapDisplayMode = mode,
                    muscle3dBundleState = bundleState,
                    tappedMeshCaption = controls.caption,
                    anatomyGroups = anatomyGroups,
                    isLayerPeelActive = controls.isLayerPeelActive,
                    regionVisibility = controls.regionVisibility,
                    muscleMappingMode = controls.mappingMode,
                    detailedPrimaryGroups = detailedPrimary,
                    detailedSecondaryGroups = detailedSecondary,
                    detailedPrimaryMeshes = detailedPrimaryMeshes,
                    detailedSecondaryMeshes = detailedSecondaryMeshes,
                    tappedSubmuscleMeshes = if (controls.mappingMode == MuscleMappingMode.DETAILED) {
                        controls.tappedSubmuscleMeshes
                    } else {
                        emptySet()
                    },
                    submuscleMap = activeSubMap,
                    tappedMuscleInfo = controls.tappedMuscleInfo
                )
            }
            else -> base
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = ExerciseDetailUiState.Loading
    )

    init {
        if (meshMapProvider != null) {
            viewModelScope.launch {
                val result = meshMapProvider.getMeshMap()
                if (result is Muscle3dMeshMapResult.Success) {
                    _meshMap.value = result.meshMap
                }
            }
        }
        viewModelScope.launch {
            mappingModeFlow.collect { mode ->
                clearTappedMuscleInfo()
                if (submuscleMapProvider != null) {
                    if (mode == MuscleMappingMode.DETAILED && _submuscleMap.value == null) {
                        val res = submuscleMapProvider.getSubmuscleMap()
                        if (res is SubmuscleMapResult.Success) {
                            _submuscleMap.value = res.map
                        }
                    } else if (mode == MuscleMappingMode.GROUPS) {
                        _tappedSubmuscleMeshes.value = emptySet()
                    }
                } else if (mode == MuscleMappingMode.GROUPS) {
                    _tappedSubmuscleMeshes.value = emptySet()
                }
            }
        }
        viewModelScope.launch {
            displayModeFlow.collect { mode ->
                if (mode == MuscleMapDisplayMode.MODE_3D) {
                    ensure3dBundleLoaded()
                } else {
                    _tappedMeshCaption.value = null
                    _tappedSubmuscleMeshes.value = emptySet()
                    clearTappedMuscleInfo()
                    _regionVisibility.value = Muscle3dRegionVisibilityState()
                    _isLayerPeelActive.value = true
                }
            }
        }
    }

    fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {
        if (appSettings != null) {
            appSettings.setMuscleMapDisplayMode(mode)
        } else {
            fallbackDisplayMode.value = mode
        }
        if (mode == MuscleMapDisplayMode.MODE_3D) {
            ensure3dBundleLoaded()
        } else {
            _tappedMeshCaption.value = null
            _tappedSubmuscleMeshes.value = emptySet()
            clearTappedMuscleInfo()
            _regionVisibility.value = Muscle3dRegionVisibilityState()
            _isLayerPeelActive.value = true
        }
    }

    fun setLayerPeelActive(active: Boolean) {
        _isLayerPeelActive.value = active
    }

    fun on3dToggleIsolateTappedRegion() {
        val region = _tappedMeshCaption.value?.region ?: return
        _regionVisibility.value = _regionVisibility.value.toggleIsolate(region)
    }

    fun on3dToggleHideTappedRegion() {
        val region = _tappedMeshCaption.value?.region ?: return
        _regionVisibility.value = _regionVisibility.value.toggleHide(region)
    }

    fun on3dShowAllRegions() {
        _regionVisibility.value = _regionVisibility.value.showAll()
        _isLayerPeelActive.value = false
    }

    fun on3dMeshPicked(nodeIndex: Int) {
        val ready = _muscle3dBundleState.value as? Muscle3dBundleState.Ready ?: return
        val mesh = ready.metadata.meshNodes.firstOrNull { it.nodeIndex == nodeIndex } ?: return

        // Tapping the same mesh toggles selection off (Condition C1)
        if (_tappedMeshCaption.value?.rawMeshName == mesh.rawName) {
            _tappedMeshCaption.value = null
            _tappedSubmuscleMeshes.value = emptySet()
            clearTappedMuscleInfo()
            return
        }

        resolveMuscleInfoForMesh(mesh.rawName)

        val region = ready.meshMap.regionOf(mesh.rawName)
        if (mappingModeFlow.value == MuscleMappingMode.DETAILED) {
            val subMap = _submuscleMap.value
            val groups = subMap?.groupsForMesh(mesh.rawName).orEmpty()
            _tappedSubmuscleMeshes.value = if (groups.isNotEmpty() && subMap != null) {
                subMap.meshesForGroups(groups.map { it.id })
            } else {
                emptySet()
            }
            _tappedMeshCaption.value = Muscle3dTappedCaption(
                rawMeshName = mesh.rawName,
                region = region,
                submuscleGroupLabels = groups.map { it.label }
            )
        } else {
            _tappedSubmuscleMeshes.value = emptySet()
            _tappedMeshCaption.value = Muscle3dTappedCaption(
                rawMeshName = mesh.rawName,
                region = region
            )
        }
    }

    fun on3dClearSelection() {
        _tappedMeshCaption.value = null
        _tappedSubmuscleMeshes.value = emptySet()
        clearTappedMuscleInfo()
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
            _muscle3dBundleState.value = loader.load()
        }
    }
}
