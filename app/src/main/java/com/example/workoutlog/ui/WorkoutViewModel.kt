package com.example.workoutlog.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.routines.data.RoutineCreateResult
import com.example.routines.data.RoutineRepository
import com.example.routines.data.RoutineStartResult
import com.example.routines.data.RoutineSummary
import com.example.routines.data.StartRoutineMode
import com.example.routines.domain.RoutineNameError
import com.example.routines.ui.StartConflictInfo
import com.example.settings.data.AppSettings
import com.example.settings.domain.WeightUnit
import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutExerciseWithSets
import com.example.workoutlog.data.WorkoutLogRepository
import com.example.workoutlog.data.WorkoutSessionWithExercises
import com.example.workoutlog.data.WorkoutSetEntity
import com.example.workoutlog.domain.ExerciseSummary
import com.example.workoutlog.domain.LastTimeData
import com.example.workoutlog.domain.SuggestedSetValues
import com.example.workoutlog.domain.WorkoutSummary
import com.example.workoutlog.domain.buildLastTimeData
import com.example.workoutlog.domain.calculateExerciseSummary
import com.example.workoutlog.domain.calculateWorkoutSummary
import com.example.workoutlog.domain.formatWeightDisplay
import com.example.workoutlog.domain.kgToDisplay
import com.example.workoutlog.domain.suggestNextSet
import com.example.workoutlog.domain.validateSetInput
import com.example.workoutlog.timer.RestTimerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

data class SetRowUiModel(
    val id: Long,
    val position: Int,
    val weightText: String,
    val repsText: String,
    val durationText: String,
    val originalWeightKg: Double?,
    val isWeightTouched: Boolean,
    val isRepsTouched: Boolean,
    val isDurationTouched: Boolean,
    val weightError: String? = null,
    val repsError: String? = null,
    val durationError: String? = null,
    val generalError: String? = null
)

data class ExerciseBlockUiModel(
    val exerciseId: Long,
    val exerciseKey: String,
    val exerciseName: String,
    val position: Int,
    val note: String?,
    val sets: List<WorkoutSetEntity>,
    val summary: ExerciseSummary,
    val lastTimeData: LastTimeData?,
    val suggestedValues: SuggestedSetValues,
    val showDuration: Boolean,
    val planSets: Int? = null,
    val planReps: Int? = null,
    val planWeightKg: Double? = null,
    val planDurationSeconds: Int? = null
)

data class WorkoutUiState(
    val epochDay: Long,
    val formattedDate: String,
    val isToday: Boolean,
    val weightUnit: WeightUnit,
    val session: WorkoutSessionWithExercises? = null,
    val exercises: List<ExerciseBlockUiModel> = emptyList(),
    val workoutSummary: WorkoutSummary = WorkoutSummary(0, 0, 0, 0.0),
    val showDeleteDialog: Boolean = false,
    val exerciseToDelete: Long? = null,
    val showStartRoutineDialog: Boolean = false,
    val showStartConflictDialog: Boolean = false,
    val pendingStartConflict: StartConflictInfo? = null,
    val showSaveRoutineDialog: Boolean = false,
    val availableRoutines: List<RoutineSummary> = emptyList(),
    val saveRoutineError: RoutineNameError? = null,
    val saveRoutineIsEmptyWorkout: Boolean = false,
    val isInitialized: Boolean = false
)

private data class RoutineDialogsState(
    val showStartRoutineDialog: Boolean,
    val showStartConflictDialog: Boolean,
    val pendingStartConflict: StartConflictInfo?,
    val showSaveRoutineDialog: Boolean,
    val saveRoutineError: RoutineNameError?
)

private data class WorkoutDialogsState(
    val showDeleteDialog: Boolean,
    val exerciseToDelete: Long?,
    val showStartRoutineDialog: Boolean,
    val showStartConflictDialog: Boolean,
    val pendingStartConflict: StartConflictInfo?,
    val showSaveRoutineDialog: Boolean,
    val saveRoutineError: RoutineNameError?,
    val saveRoutineIsEmptyWorkout: Boolean
)

private data class WorkoutAuxState(
    val durationToggled: Set<Long>,
    val prevSessions: Map<String, PreviousSessionSummary?>,
    val dialogs: WorkoutDialogsState,
    val routines: List<RoutineSummary>
)

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val workoutLogRepository: WorkoutLogRepository,
    private val appSettings: AppSettings,
    private val routineRepository: RoutineRepository? = null,
    val restTimer: RestTimerController? = null,
    private val logError: (String, Throwable) -> Unit = { msg, t ->
        try {
            android.util.Log.e("WorkoutViewModel", msg, t)
        } catch (_: RuntimeException) {
        }
    }
) : ViewModel() {

    private val initialEpochDay: Long = run {
        when (val arg = savedStateHandle.get<Any>("epochDay")) {
            is Long -> arg
            is Number -> arg.toLong()
            is String -> arg.toLongOrNull() ?: LocalDate.now().toEpochDay()
            else -> LocalDate.now().toEpochDay()
        }
    }

    private val _currentEpochDay = MutableStateFlow(initialEpochDay)
    val currentEpochDay: StateFlow<Long> = _currentEpochDay.asStateFlow()

    private val _showDeleteWorkoutDialog = MutableStateFlow(false)
    val showDeleteWorkoutDialog: StateFlow<Boolean> = _showDeleteWorkoutDialog.asStateFlow()

    private val _exercisePendingDelete = MutableStateFlow<Long?>(null)
    val exercisePendingDelete: StateFlow<Long?> = _exercisePendingDelete.asStateFlow()

    private val _showStartRoutineDialog = MutableStateFlow(false)
    val showStartRoutineDialog: StateFlow<Boolean> = _showStartRoutineDialog.asStateFlow()

    private val _showStartConflictDialog = MutableStateFlow(false)
    private val _pendingStartConflict = MutableStateFlow<StartConflictInfo?>(null)

    private val _showSaveRoutineDialog = MutableStateFlow(false)
    val showSaveRoutineDialog: StateFlow<Boolean> = _showSaveRoutineDialog.asStateFlow()

    private val _saveRoutineError = MutableStateFlow<RoutineNameError?>(null)
    private val _saveRoutineIsEmptyWorkout = MutableStateFlow(false)

    private var pendingStartResultCallback: ((RoutineStartResult) -> Unit)? = null

    // Exercise ids that have toggled duration field display
    private val _durationToggledExercises = MutableStateFlow<Set<Long>>(emptySet())

    // Previous session summaries cache keyed by exerciseKey
    private val _previousSessions = MutableStateFlow<Map<String, PreviousSessionSummary?>>(emptyMap())

    private val routinesFlow = routineRepository?.observeAllRoutines() ?: flowOf(emptyList())

    val uiState: StateFlow<WorkoutUiState> = _currentEpochDay.flatMapLatest { epochDay ->
        val sessionFlow = workoutLogRepository.observeWorkout(epochDay)
        val profileFlow = appSettings.profileSettings

        val routineDialogsFlow = combine(
            _showStartRoutineDialog,
            _showStartConflictDialog,
            _pendingStartConflict,
            _showSaveRoutineDialog,
            _saveRoutineError
        ) { showStart, showConflict, conflictInfo, showSave, saveErr ->
            RoutineDialogsState(showStart, showConflict, conflictInfo, showSave, saveErr)
        }

        val dialogsFlow = combine(
            _showDeleteWorkoutDialog,
            _exercisePendingDelete,
            _saveRoutineIsEmptyWorkout,
            routineDialogsFlow
        ) { showDelete, pendingEx, isEmptyWorkout, rDialogs ->
            WorkoutDialogsState(
                showDeleteDialog = showDelete,
                exerciseToDelete = pendingEx,
                showStartRoutineDialog = rDialogs.showStartRoutineDialog,
                showStartConflictDialog = rDialogs.showStartConflictDialog,
                pendingStartConflict = rDialogs.pendingStartConflict,
                showSaveRoutineDialog = rDialogs.showSaveRoutineDialog,
                saveRoutineError = rDialogs.saveRoutineError,
                saveRoutineIsEmptyWorkout = isEmptyWorkout
            )
        }

        val auxFlow = combine(
            _durationToggledExercises,
            _previousSessions,
            dialogsFlow,
            routinesFlow
        ) { durationToggled, prevSessions, dialogs, routines ->
            WorkoutAuxState(durationToggled, prevSessions, dialogs, routines)
        }

        combine(
            sessionFlow,
            profileFlow,
            auxFlow
        ) { session, profile, aux ->
            val durationToggled = aux.durationToggled
            val prevSessions = aux.prevSessions
            val dialogs = aux.dialogs
            val routines = aux.routines

            val weightUnit = profile.weightUnit
            val exercisesWithSets = session?.exercises.orEmpty().sortedWith(compareBy({ it.exercise.position }, { it.exercise.id }))

            val blocks = exercisesWithSets.map { item ->
                val ex = item.exercise
                val sets = item.sets.sortedWith(compareBy({ it.position }, { it.id }))
                val summary = calculateExerciseSummary(sets)
                val prev = prevSessions[ex.exerciseKey]
                val lastTime = buildLastTimeData(prev)
                val planValues = SuggestedSetValues(
                    weightKg = ex.planWeightKg,
                    reps = ex.planReps,
                    durationSeconds = ex.planDurationSeconds
                )
                val suggested = suggestNextSet(sets, prev, planValues)
                val hasDurationSets = sets.any { it.durationSeconds != null }
                val showDuration = durationToggled.contains(ex.id) || hasDurationSets || ex.planDurationSeconds != null

                ExerciseBlockUiModel(
                    exerciseId = ex.id,
                    exerciseKey = ex.exerciseKey,
                    exerciseName = ex.exerciseName,
                    position = ex.position,
                    note = ex.note,
                    sets = sets,
                    summary = summary,
                    lastTimeData = lastTime,
                    suggestedValues = suggested,
                    showDuration = showDuration,
                    planSets = ex.planSets,
                    planReps = ex.planReps,
                    planWeightKg = ex.planWeightKg,
                    planDurationSeconds = ex.planDurationSeconds
                )
            }

            val workoutSummary = calculateWorkoutSummary(exercisesWithSets)
            val todayEpochDay = LocalDate.now().toEpochDay()
            val formattedDate = formatDateHeader(epochDay)

            WorkoutUiState(
                epochDay = epochDay,
                formattedDate = formattedDate,
                isToday = epochDay == todayEpochDay,
                weightUnit = weightUnit,
                session = session,
                exercises = blocks,
                workoutSummary = workoutSummary,
                showDeleteDialog = dialogs.showDeleteDialog,
                exerciseToDelete = dialogs.exerciseToDelete,
                showStartRoutineDialog = dialogs.showStartRoutineDialog,
                showStartConflictDialog = dialogs.showStartConflictDialog,
                pendingStartConflict = dialogs.pendingStartConflict,
                showSaveRoutineDialog = dialogs.showSaveRoutineDialog,
                availableRoutines = routines,
                saveRoutineError = dialogs.saveRoutineError,
                saveRoutineIsEmptyWorkout = dialogs.saveRoutineIsEmptyWorkout,
                isInitialized = true
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = WorkoutUiState(
            epochDay = initialEpochDay,
            formattedDate = formatDateHeader(initialEpochDay),
            isToday = initialEpochDay == LocalDate.now().toEpochDay(),
            weightUnit = WeightUnit.KG
        )
    )

    init {
        // Observe exercises to fetch previous session data
        viewModelScope.launch {
            _currentEpochDay.collect { epochDay ->
                loadPreviousSessionsForDay(epochDay)
            }
        }
    }

    private suspend fun loadPreviousSessionsForDay(epochDay: Long) {
        val currentSession = workoutLogRepository.getWorkout(epochDay)
        val keys = currentSession?.exercises?.map { it.exercise.exerciseKey }?.distinct().orEmpty()
        val map = mutableMapOf<String, PreviousSessionSummary?>()
        for (key in keys) {
            map[key] = workoutLogRepository.findPreviousSessionSets(key, epochDay)
        }
        _previousSessions.value = map
    }

    fun onDateChanged(newDate: Long) {
        _currentEpochDay.value = newDate
        _showDeleteWorkoutDialog.value = false
        _exercisePendingDelete.value = null
    }

    fun previousDay() {
        onDateChanged(_currentEpochDay.value - 1)
    }

    fun nextDay() {
        onDateChanged(_currentEpochDay.value + 1)
    }

    fun goToToday() {
        onDateChanged(LocalDate.now().toEpochDay())
    }

    fun toggleUseDuration(exerciseId: Long) {
        _durationToggledExercises.update { current ->
            if (current.contains(exerciseId)) current - exerciseId else current + exerciseId
        }
    }

    fun addSet(exerciseId: Long, suggested: SuggestedSetValues) {
        viewModelScope.launch {
            val newId = try {
                workoutLogRepository.addSet(
                    exerciseId = exerciseId,
                    weightKg = suggested.weightKg,
                    reps = suggested.reps,
                    durationSeconds = suggested.durationSeconds
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("addSet failed", e)
                return@launch
            }
            if (newId > 0L && appSettings.restTimerAutoStart.value) {
                restTimer?.start()
            }
        }
    }

    fun updateSet(
        setId: Long,
        weightText: String?,
        repsText: String?,
        durationText: String?,
        originalWeightKg: Double?,
        isWeightTouched: Boolean
    ): Boolean {
        val currentUnit = appSettings.profileSettings.value.weightUnit
        val validation = validateSetInput(
            weightText = weightText,
            repsText = repsText,
            durationText = durationText,
            unit = currentUnit,
            originalWeightKg = originalWeightKg,
            isWeightTouched = isWeightTouched
        )

        if (!validation.isValid) {
            return false
        }

        viewModelScope.launch {
            workoutLogRepository.editSet(
                setId = setId,
                weightKg = validation.parsedWeightKg,
                reps = validation.parsedReps,
                durationSeconds = validation.parsedDurationSec
            )
        }
        return true
    }

    fun deleteSet(setId: Long) {
        viewModelScope.launch {
            workoutLogRepository.deleteSet(setId)
        }
    }

    fun requestDeleteExercise(exerciseId: Long) {
        _exercisePendingDelete.value = exerciseId
    }

    fun confirmDeleteExercise() {
        val id = _exercisePendingDelete.value ?: return
        viewModelScope.launch {
            workoutLogRepository.deleteExercise(id)
            _exercisePendingDelete.value = null
        }
    }

    fun cancelDeleteExercise() {
        _exercisePendingDelete.value = null
    }

    fun updateExerciseNote(exerciseId: Long, note: String?) {
        viewModelScope.launch {
            workoutLogRepository.setExerciseNote(exerciseId, note)
        }
    }

    fun updateSessionNote(sessionId: Long, note: String?) {
        viewModelScope.launch {
            workoutLogRepository.setSessionNote(sessionId, note)
        }
    }

    fun requestDeleteWorkout() {
        _showDeleteWorkoutDialog.value = true
    }

    fun cancelDeleteWorkout() {
        _showDeleteWorkoutDialog.value = false
    }

    fun confirmDeleteWorkout() {
        viewModelScope.launch {
            workoutLogRepository.deleteWorkout(_currentEpochDay.value)
            _showDeleteWorkoutDialog.value = false
        }
    }

    fun requestStartRoutine() {
        _showStartRoutineDialog.value = true
    }

    fun cancelStartRoutine() {
        _showStartRoutineDialog.value = false
    }

    fun confirmStartRoutine(routineId: Long, onResult: (RoutineStartResult) -> Unit = {}) {
        val repo = routineRepository ?: return
        viewModelScope.launch {
            val session = workoutLogRepository.getWorkout(_currentEpochDay.value)
            val dayExercises = session?.exercises.orEmpty()
            if (dayExercises.isEmpty()) {
                val result = repo.startRoutine(routineId, _currentEpochDay.value, StartRoutineMode.ADD)
                _showStartRoutineDialog.value = false
                loadPreviousSessionsForDay(_currentEpochDay.value)
                onResult(result)
            } else {
                val routineData = repo.getRoutine(routineId)
                val routineName = routineData?.routine?.name.orEmpty()
                val routineKeys = routineData?.exercises?.map { it.exerciseKey }.orEmpty().toSet()

                val totalExercises = dayExercises.size
                val withSetsCount = dayExercises.count { it.sets.isNotEmpty() }
                val unloggedToRemove = dayExercises.count { it.sets.isEmpty() && it.exercise.exerciseKey !in routineKeys }

                pendingStartResultCallback = onResult
                _pendingStartConflict.value = StartConflictInfo(
                    routineId = routineId,
                    routineName = routineName,
                    epochDay = _currentEpochDay.value,
                    totalExercises = totalExercises,
                    unloggedToRemoveCount = unloggedToRemove,
                    keptWithSetsCount = withSetsCount
                )
                _showStartRoutineDialog.value = false
                _showStartConflictDialog.value = true
            }
        }
    }

    fun confirmStartConflict(mode: StartRoutineMode) {
        val repo = routineRepository ?: return
        val conflict = _pendingStartConflict.value ?: return
        val callback = pendingStartResultCallback
        viewModelScope.launch {
            val result = repo.startRoutine(conflict.routineId, conflict.epochDay, mode)
            _showStartConflictDialog.value = false
            _pendingStartConflict.value = null
            pendingStartResultCallback = null
            loadPreviousSessionsForDay(conflict.epochDay)
            callback?.invoke(result)
        }
    }

    fun cancelStartConflict() {
        _showStartConflictDialog.value = false
        _pendingStartConflict.value = null
        pendingStartResultCallback = null
    }

    fun requestSaveRoutine() {
        _showSaveRoutineDialog.value = true
        _saveRoutineError.value = null
        _saveRoutineIsEmptyWorkout.value = false
    }

    fun cancelSaveRoutine() {
        _showSaveRoutineDialog.value = false
        _saveRoutineError.value = null
        _saveRoutineIsEmptyWorkout.value = false
    }

    fun confirmSaveRoutine(name: String, onCreated: (Long) -> Unit = {}) {
        val repo = routineRepository ?: return
        viewModelScope.launch {
            val result = repo.saveWorkoutAsRoutine(_currentEpochDay.value, name)
            when (result) {
                is RoutineCreateResult.Success -> {
                    _showSaveRoutineDialog.value = false
                    _saveRoutineError.value = null
                    _saveRoutineIsEmptyWorkout.value = false
                    onCreated(result.routineId)
                }
                is RoutineCreateResult.EmptyName -> {
                    _saveRoutineError.value = RoutineNameError.EMPTY
                    _saveRoutineIsEmptyWorkout.value = false
                }
                is RoutineCreateResult.TooLong -> {
                    _saveRoutineError.value = RoutineNameError.TOO_LONG
                    _saveRoutineIsEmptyWorkout.value = false
                }
                is RoutineCreateResult.DuplicateName -> {
                    _saveRoutineError.value = RoutineNameError.DUPLICATE
                    _saveRoutineIsEmptyWorkout.value = false
                }
                is RoutineCreateResult.EmptyWorkout -> {
                    _saveRoutineError.value = null
                    _saveRoutineIsEmptyWorkout.value = true
                }
            }
        }
    }

    private fun formatDateHeader(epochDay: Long): String {
        val localDate = LocalDate.ofEpochDay(epochDay)
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
        return localDate.format(formatter)
    }
}
