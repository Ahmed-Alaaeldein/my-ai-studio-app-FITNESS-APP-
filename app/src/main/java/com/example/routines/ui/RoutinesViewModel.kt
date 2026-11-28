package com.example.routines.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.routines.data.RoutineCreateResult
import com.example.routines.data.RoutineRenameResult
import com.example.routines.data.RoutineRepository
import com.example.routines.data.RoutineStartResult
import com.example.routines.data.RoutineSummary
import com.example.routines.data.StartRoutineMode
import com.example.routines.domain.RoutineNameError
import com.example.workoutlog.data.WorkoutLogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class StartConflictInfo(
    val routineId: Long,
    val routineName: String,
    val epochDay: Long,
    val totalExercises: Int,
    val unloggedToRemoveCount: Int,
    val keptWithSetsCount: Int
)

data class RoutinesUiState(
    val routines: List<RoutineSummary> = emptyList(),
    val showCreateDialog: Boolean = false,
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val showStartConflictDialog: Boolean = false,
    val pendingStartConflict: StartConflictInfo? = null,
    val selectedRoutine: RoutineSummary? = null,
    val routinePendingDelete: RoutineSummary? = null,
    val createNameError: RoutineNameError? = null,
    val renameNameError: RoutineNameError? = null,
    val isInitialized: Boolean = false
)

private data class RoutinesAuxState(
    val selectedRoutine: RoutineSummary?,
    val routinePendingDelete: RoutineSummary?,
    val createNameError: RoutineNameError?,
    val renameNameError: RoutineNameError?,
    val showStartConflictDialog: Boolean,
    val pendingStartConflict: StartConflictInfo?
)

private data class RoutinesConflictState(
    val showStartConflictDialog: Boolean,
    val pendingStartConflict: StartConflictInfo?
)

private data class RoutinesErrorsState(
    val createNameError: RoutineNameError?,
    val renameNameError: RoutineNameError?
)

class RoutinesViewModel(
    private val routineRepository: RoutineRepository,
    private val workoutLogRepository: WorkoutLogRepository? = null
) : ViewModel() {

    private val _showCreateDialog = MutableStateFlow(false)
    private val _showRenameDialog = MutableStateFlow(false)
    private val _showDeleteDialog = MutableStateFlow(false)
    private val _showStartConflictDialog = MutableStateFlow(false)
    private val _pendingStartConflict = MutableStateFlow<StartConflictInfo?>(null)
    private val _selectedRoutine = MutableStateFlow<RoutineSummary?>(null)
    private val _routinePendingDelete = MutableStateFlow<RoutineSummary?>(null)
    private val _createNameError = MutableStateFlow<RoutineNameError?>(null)
    private val _renameNameError = MutableStateFlow<RoutineNameError?>(null)

    private var pendingStartResultCallback: ((RoutineStartResult) -> Unit)? = null

    private val conflictFlow = combine(
        _showStartConflictDialog,
        _pendingStartConflict
    ) { showConflict, conflictInfo ->
        RoutinesConflictState(showConflict, conflictInfo)
    }

    private val errorsFlow = combine(
        _createNameError,
        _renameNameError
    ) { cErr, rErr ->
        RoutinesErrorsState(cErr, rErr)
    }

    private val auxFlow = combine(
        _selectedRoutine,
        _routinePendingDelete,
        errorsFlow,
        conflictFlow
    ) { sel, del, errs, conflict ->
        RoutinesAuxState(
            selectedRoutine = sel,
            routinePendingDelete = del,
            createNameError = errs.createNameError,
            renameNameError = errs.renameNameError,
            showStartConflictDialog = conflict.showStartConflictDialog,
            pendingStartConflict = conflict.pendingStartConflict
        )
    }

    val uiState: StateFlow<RoutinesUiState> = combine(
        routineRepository.observeAllRoutines(),
        _showCreateDialog,
        _showRenameDialog,
        _showDeleteDialog,
        auxFlow
    ) { routines, showCreate, showRename, showDelete, aux ->
        RoutinesUiState(
            routines = routines,
            showCreateDialog = showCreate,
            showRenameDialog = showRename,
            showDeleteDialog = showDelete,
            showStartConflictDialog = aux.showStartConflictDialog,
            pendingStartConflict = aux.pendingStartConflict,
            selectedRoutine = aux.selectedRoutine,
            routinePendingDelete = aux.routinePendingDelete,
            createNameError = aux.createNameError,
            renameNameError = aux.renameNameError,
            isInitialized = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = RoutinesUiState()
    )

    fun requestCreateRoutine() {
        _createNameError.value = null
        _showCreateDialog.value = true
    }

    fun cancelCreateRoutine() {
        _createNameError.value = null
        _showCreateDialog.value = false
    }

    fun confirmCreateRoutine(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val result = routineRepository.createRoutine(name)
            when (result) {
                is RoutineCreateResult.EmptyName -> {
                    _createNameError.value = RoutineNameError.EMPTY
                }
                is RoutineCreateResult.TooLong -> {
                    _createNameError.value = RoutineNameError.TOO_LONG
                }
                is RoutineCreateResult.DuplicateName -> {
                    _createNameError.value = RoutineNameError.DUPLICATE
                }
                is RoutineCreateResult.Success -> {
                    _createNameError.value = null
                    _showCreateDialog.value = false
                    onCreated(result.routineId)
                }
                else -> {
                    _createNameError.value = RoutineNameError.EMPTY
                }
            }
        }
    }

    fun requestRenameRoutine(routine: RoutineSummary) {
        _selectedRoutine.value = routine
        _renameNameError.value = null
        _showRenameDialog.value = true
    }

    fun cancelRenameRoutine() {
        _selectedRoutine.value = null
        _renameNameError.value = null
        _showRenameDialog.value = false
    }

    fun confirmRenameRoutine(newName: String) {
        val routine = _selectedRoutine.value ?: return
        viewModelScope.launch {
            val result = routineRepository.renameRoutine(routine.id, newName)
            when (result) {
                is RoutineRenameResult.EmptyName -> {
                    _renameNameError.value = RoutineNameError.EMPTY
                }
                is RoutineRenameResult.TooLong -> {
                    _renameNameError.value = RoutineNameError.TOO_LONG
                }
                is RoutineRenameResult.DuplicateName -> {
                    _renameNameError.value = RoutineNameError.DUPLICATE
                }
                is RoutineRenameResult.Success -> {
                    _renameNameError.value = null
                    _selectedRoutine.value = null
                    _showRenameDialog.value = false
                }
                is RoutineRenameResult.NotFound -> {
                    _selectedRoutine.value = null
                    _showRenameDialog.value = false
                }
            }
        }
    }

    fun duplicateRoutine(routineId: Long) {
        viewModelScope.launch {
            routineRepository.duplicateRoutine(routineId)
        }
    }

    fun requestDeleteRoutine(routine: RoutineSummary) {
        _routinePendingDelete.value = routine
        _showDeleteDialog.value = true
    }

    fun cancelDeleteRoutine() {
        _routinePendingDelete.value = null
        _showDeleteDialog.value = false
    }

    fun confirmDeleteRoutine() {
        val routine = _routinePendingDelete.value ?: return
        viewModelScope.launch {
            routineRepository.deleteRoutine(routine.id)
            _routinePendingDelete.value = null
            _showDeleteDialog.value = false
        }
    }

    fun startRoutineForToday(routineId: Long, onResult: (RoutineStartResult) -> Unit) {
        startRoutine(routineId, LocalDate.now().toEpochDay(), onResult)
    }

    fun startRoutine(routineId: Long, epochDay: Long = LocalDate.now().toEpochDay(), onResult: (RoutineStartResult) -> Unit) {
        viewModelScope.launch {
            val session = workoutLogRepository?.getWorkout(epochDay)
            val dayExercises = session?.exercises.orEmpty()
            if (dayExercises.isEmpty()) {
                val result = routineRepository.startRoutine(routineId, epochDay, StartRoutineMode.ADD)
                onResult(result)
            } else {
                val routineData = routineRepository.getRoutine(routineId)
                val routineName = routineData?.routine?.name.orEmpty()
                val routineKeys = routineData?.exercises?.map { it.exerciseKey }.orEmpty().toSet()

                val totalExercises = dayExercises.size
                val withSetsCount = dayExercises.count { it.sets.isNotEmpty() }
                val unloggedToRemove = dayExercises.count { it.sets.isEmpty() && it.exercise.exerciseKey !in routineKeys }

                pendingStartResultCallback = onResult
                _pendingStartConflict.value = StartConflictInfo(
                    routineId = routineId,
                    routineName = routineName,
                    epochDay = epochDay,
                    totalExercises = totalExercises,
                    unloggedToRemoveCount = unloggedToRemove,
                    keptWithSetsCount = withSetsCount
                )
                _showStartConflictDialog.value = true
            }
        }
    }

    fun confirmStartConflict(mode: StartRoutineMode) {
        val conflict = _pendingStartConflict.value ?: return
        val callback = pendingStartResultCallback
        viewModelScope.launch {
            val result = routineRepository.startRoutine(conflict.routineId, conflict.epochDay, mode)
            _showStartConflictDialog.value = false
            _pendingStartConflict.value = null
            pendingStartResultCallback = null
            callback?.invoke(result)
        }
    }

    fun cancelStartConflict() {
        _showStartConflictDialog.value = false
        _pendingStartConflict.value = null
        pendingStartResultCallback = null
    }
}
