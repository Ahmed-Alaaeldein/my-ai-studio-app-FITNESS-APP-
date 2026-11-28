package com.example.progress.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleError
import com.example.muscle3d.domain.Muscle3dBundleLoader
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapProvider
import com.example.progress.domain.ExerciseMuscleLink
import com.example.progress.domain.LoggedExerciseSets
import com.example.progress.domain.WeeklyMuscleVolumeCalculator
import com.example.progress.domain.WeeklyMuscleVolumeSummary
import com.example.progress.domain.WeeklyVolumeWindow
import com.example.settings.data.AppSettings
import com.example.settings.domain.Sex
import com.example.workoutlog.data.WorkoutLogRepository
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class ProgressUiState(
    val summary: WeeklyMuscleVolumeSummary,
    val selectedRegion: MuscleRegion? = null,
    val isLoading: Boolean = true,
    val isExerciseDataLoading: Boolean = false,
    val figureGender: FigureGender = FigureGender.MALE,
    val muscle3dBundleState: Muscle3dBundleState = Muscle3dBundleState.Idle,
    val fallback2dSide: FigureSide = FigureSide.FRONT
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressViewModel(
    private val workoutLogRepository: WorkoutLogRepository,
    private val exerciseRepository: ExerciseRepository,
    private val appSettings: AppSettings,
    private val glbAssetSource: GlbAssetSource? = null,
    private val meshMapProvider: Muscle3dMeshMapProvider? = null,
    private val todayEpochDayProvider: () -> Long = { LocalDate.now().toEpochDay() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private data class VolumeComputationResult(
        val summary: WeeklyMuscleVolumeSummary,
        val isLoading: Boolean,
        val isExerciseDataLoading: Boolean
    )

    private val initialWindow: WeeklyVolumeWindow =
        WeeklyVolumeWindow.last7Days(todayEpochDayProvider())

    private val _todayEpochDay = MutableStateFlow(initialWindow.endEpochDay)
    private val _muscleReloadTrigger = MutableStateFlow(0)
    private val _selectedRegion = MutableStateFlow<MuscleRegion?>(null)
    private val _fallback2dSide = MutableStateFlow(FigureSide.FRONT)
    private val _muscle3dBundleState = MutableStateFlow<Muscle3dBundleState>(Muscle3dBundleState.Idle)

    @Volatile
    private var cachedMusclesByKey: Map<String, List<ExerciseMuscleLink>>? = null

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

    private val volumeComputationFlow: Flow<VolumeComputationResult> =
        _todayEpochDay
            .flatMapLatest { todayEpochDay ->
                val window = WeeklyVolumeWindow.last7Days(todayEpochDay)
                combine(
                    workoutLogRepository.observeExerciseSetCountsInRange(
                        startEpochDay = window.startEpochDay,
                        endEpochDay = window.endEpochDay
                    ),
                    _muscleReloadTrigger
                ) { rows, _ ->
                    Pair(window, rows)
                }
            }
            .mapLatest { (window, rows) ->
                if (rows.isEmpty()) {
                    VolumeComputationResult(
                        summary = WeeklyMuscleVolumeSummary.empty(window),
                        isLoading = false,
                        isExerciseDataLoading = false
                    )
                } else {
                    val musclesByKey = loadExerciseMusclesIfNeeded()
                    if (musclesByKey.isEmpty()) {
                        // Condition 3 Option (b): do not call importAllPacks() from ProgressViewModel
                        // to avoid racing WorkoutsViewModel; do not cache the empty table so the next
                        // DB emission or ON_RESUME retries cleanly.
                        VolumeComputationResult(
                            summary = WeeklyMuscleVolumeSummary.empty(window),
                            isLoading = false,
                            isExerciseDataLoading = true
                        )
                    } else {
                        val logged = rows.map { row ->
                            LoggedExerciseSets(
                                exerciseKey = row.exerciseKey,
                                exerciseName = row.exerciseName,
                                setCount = row.setCount
                            )
                        }
                        val computed = withContext(ioDispatcher) {
                            WeeklyMuscleVolumeCalculator.compute(
                                window = window,
                                loggedExercises = logged,
                                musclesByExerciseKey = musclesByKey
                            )
                        }
                        VolumeComputationResult(
                            summary = computed,
                            isLoading = false,
                            isExerciseDataLoading = false
                        )
                    }
                }
            }

    val uiState: StateFlow<ProgressUiState> = combine(
        volumeComputationFlow,
        _selectedRegion,
        appSettings.profileSettings,
        _muscle3dBundleState,
        _fallback2dSide
    ) { volumeResult, selectedRegion, profile, bundleState, fallbackSide ->
        val gender = if (profile.sex == Sex.FEMALE) FigureGender.FEMALE else FigureGender.MALE
        ProgressUiState(
            summary = volumeResult.summary,
            selectedRegion = selectedRegion,
            isLoading = volumeResult.isLoading,
            isExerciseDataLoading = volumeResult.isExerciseDataLoading,
            figureGender = gender,
            muscle3dBundleState = bundleState,
            fallback2dSide = fallbackSide
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(0L),
        initialValue = ProgressUiState(
            summary = WeeklyMuscleVolumeSummary.empty(initialWindow),
            isLoading = true
        )
    )

    init {
        ensure3dBundleLoaded()
    }

    /**
     * Called on [androidx.lifecycle.Lifecycle.Event.ON_RESUME] so the 7-day rolling window rolls
     * forward across midnight and any pending exercise-muscle lookup retries once import finishes.
     */
    fun onScreenResumed() {
        val latestToday = todayEpochDayProvider()
        if (_todayEpochDay.value != latestToday) {
            _todayEpochDay.value = latestToday
        }
        if (cachedMusclesByKey == null) {
            _muscleReloadTrigger.value += 1
        }
    }

    fun on3dMeshPicked(nodeIndex: Int) {
        val ready = _muscle3dBundleState.value as? Muscle3dBundleState.Ready ?: return
        val mesh = ready.metadata.meshNodes.firstOrNull { it.nodeIndex == nodeIndex } ?: return
        val region = ready.meshMap.regionOf(mesh.rawName) ?: return
        _selectedRegion.value = region
    }

    fun onRegionSelected(region: MuscleRegion) {
        _selectedRegion.value = region
    }

    fun onClearSelectedRegion() {
        _selectedRegion.value = null
    }

    fun on2dSideSelected(side: FigureSide) {
        _fallback2dSide.value = side
    }

    fun on3dRendererError() {
        _muscle3dBundleState.value = Muscle3dBundleState.Error(Muscle3dBundleError.LoadFailed)
    }

    private fun ensure3dBundleLoaded() {
        val current = _muscle3dBundleState.value
        if (current is Muscle3dBundleState.Loading || current is Muscle3dBundleState.Ready) return
        val loader = bundleLoader
        if (loader == null) {
            _muscle3dBundleState.value = Muscle3dBundleState.Error(Muscle3dBundleError.LoadFailed)
            return
        }
        _muscle3dBundleState.value = Muscle3dBundleState.Loading
        viewModelScope.launch {
            _muscle3dBundleState.value = loader.load()
        }
    }

    private suspend fun loadExerciseMusclesIfNeeded(): Map<String, List<ExerciseMuscleLink>> {
        cachedMusclesByKey?.let { return it }
        val allRows = withContext(ioDispatcher) {
            exerciseRepository.getAllExerciseMuscles()
        }
        if (allRows.isEmpty()) return emptyMap()
        val grouped = allRows
            .groupBy { it.exerciseKey }
            .mapValues { (_, list) ->
                list.map { ExerciseMuscleLink(muscle = it.muscle, role = it.role) }
            }
        cachedMusclesByKey = grouped
        return grouped
    }
}
