package com.example.routines.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.routines.data.RoutineExerciseEntity
import com.example.routines.data.RoutineRepository
import com.example.routines.data.RoutineWithExercises
import com.example.routines.domain.RoutineNameDraft
import com.example.routines.domain.RoutineNameError
import com.example.routines.domain.RoutineNoteDraft
import com.example.routines.domain.RoutineValidation
import com.example.settings.data.AppSettings
import com.example.settings.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RoutineEditorUiState(
    val routineId: Long,
    val routineWithExercises: RoutineWithExercises? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val showPlanDialog: Boolean = false,
    val editingExercise: RoutineExerciseEntity? = null,
    val showRemoveDialog: Boolean = false,
    val exercisePendingRemove: RoutineExerciseEntity? = null,
    val nameDraft: String = "",
    val noteDraft: String = "",
    val nameError: RoutineNameError? = null,
    val isInitialized: Boolean = false
)

private data class PlanDialogState(
    val show: Boolean,
    val exercise: RoutineExerciseEntity?
)

private data class RemoveDialogState(
    val show: Boolean,
    val exercise: RoutineExerciseEntity?
)

data class EditorDraftState(
    val name: String = "",
    val note: String = "",
    val isNameModified: Boolean = false,
    val isNoteModified: Boolean = false,
    val error: RoutineNameError? = null
)

class RoutineEditorViewModel(
    savedStateHandle: SavedStateHandle,
    private val routineRepository: RoutineRepository,
    private val appSettings: AppSettings
) : ViewModel() {

    val routineId: Long = run {
        when (val arg = savedStateHandle.get<Any>("routineId")) {
            is Long -> arg
            is Number -> arg.toLong()
            is String -> arg.toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    private val _showPlanDialog = MutableStateFlow(false)
    private val _editingExercise = MutableStateFlow<RoutineExerciseEntity?>(null)
    private val _showRemoveDialog = MutableStateFlow(false)
    private val _exercisePendingRemove = MutableStateFlow<RoutineExerciseEntity?>(null)

    private val _draftState = MutableStateFlow(EditorDraftState())

    val nameDraft = RoutineNameDraft(
        initialText = "",
        saveAction = { validName ->
            routineRepository.renameRoutine(routineId, validName)
        }
    )

    val noteDraft = RoutineNoteDraft(
        initialText = "",
        saveAction = { validNote ->
            routineRepository.setRoutineNote(routineId, validNote)
        }
    )

    private val planDialogFlow = combine(
        _showPlanDialog,
        _editingExercise
    ) { show, ex -> PlanDialogState(show, ex) }

    private val removeDialogFlow = combine(
        _showRemoveDialog,
        _exercisePendingRemove
    ) { show, ex -> RemoveDialogState(show, ex) }

    val uiState: StateFlow<RoutineEditorUiState> = combine(
        routineRepository.observeRoutine(routineId),
        appSettings.profileSettings,
        _draftState,
        planDialogFlow,
        removeDialogFlow
    ) { routineData, profile, draft, plan, remove ->
        val routine = routineData?.routine
        val displayName = if (draft.isNameModified) draft.name else routine?.name.orEmpty()
        val displayNote = if (draft.isNoteModified) draft.note else routine?.note.orEmpty()

        RoutineEditorUiState(
            routineId = routineId,
            routineWithExercises = routineData,
            weightUnit = profile.weightUnit,
            showPlanDialog = plan.show,
            editingExercise = plan.exercise,
            showRemoveDialog = remove.show,
            exercisePendingRemove = remove.exercise,
            nameDraft = displayName,
            noteDraft = displayNote,
            nameError = draft.error,
            isInitialized = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = RoutineEditorUiState(routineId = routineId)
    )

    fun onNameTextChanged(newText: String) {
        nameDraft.onTextChanged(newText)
        _draftState.value = _draftState.value.copy(
            name = newText,
            isNameModified = true,
            error = nameDraft.error
        )
    }

    fun onNoteTextChanged(newText: String) {
        noteDraft.onTextChanged(newText)
        _draftState.value = _draftState.value.copy(
            note = newText,
            isNoteModified = true
        )
    }

    suspend fun saveNameDraft(): Boolean {
        val allRoutines = routineRepository.observeAllRoutines().firstOrNull().orEmpty()
        val existingNames = allRoutines.filter { it.id != routineId }.map { it.name }
        val currentSavedName = uiState.value.routineWithExercises?.routine?.name
        val success = nameDraft.trySave(existingNames, currentSavedName)
        _draftState.value = _draftState.value.copy(error = nameDraft.error)
        return success
    }

    fun trySaveName() {
        viewModelScope.launch {
            saveNameDraft()
        }
    }

    suspend fun performLeave() {
        val allRoutines = routineRepository.observeAllRoutines().firstOrNull().orEmpty()
        val existingNames = allRoutines.filter { it.id != routineId }.map { it.name }
        val currentSavedName = uiState.value.routineWithExercises?.routine?.name
        val currentSavedNote = uiState.value.routineWithExercises?.routine?.note
        if (_draftState.value.isNameModified) {
            nameDraft.onLeave(existingNames, currentSavedName)
        }
        if (_draftState.value.isNoteModified) {
            noteDraft.onLeave(currentSavedNote)
        }
    }

    fun onLeave() {
        viewModelScope.launch {
            performLeave()
        }
    }

    fun moveExerciseUp(exerciseId: Long) {
        viewModelScope.launch {
            routineRepository.moveExerciseUp(exerciseId)
        }
    }

    fun moveExerciseDown(exerciseId: Long) {
        viewModelScope.launch {
            routineRepository.moveExerciseDown(exerciseId)
        }
    }

    fun requestRemoveExercise(exercise: RoutineExerciseEntity) {
        _exercisePendingRemove.value = exercise
        _showRemoveDialog.value = true
    }

    fun cancelRemoveExercise() {
        _exercisePendingRemove.value = null
        _showRemoveDialog.value = false
    }

    fun confirmRemoveExercise() {
        val ex = _exercisePendingRemove.value ?: return
        viewModelScope.launch {
            routineRepository.removeExerciseFromRoutine(ex.id)
            _exercisePendingRemove.value = null
            _showRemoveDialog.value = false
        }
    }

    fun requestEditPlan(exercise: RoutineExerciseEntity) {
        _editingExercise.value = exercise
        _showPlanDialog.value = true
    }

    fun cancelEditPlan() {
        _editingExercise.value = null
        _showPlanDialog.value = false
    }

    fun savePlan(
        setsText: String?,
        repsText: String?,
        weightText: String?,
        durationText: String?,
        note: String? = null,
        isWeightTouched: Boolean
    ): Boolean {
        val ex = _editingExercise.value ?: return false
        val currentUnit = appSettings.profileSettings.value.weightUnit
        val validation = RoutineValidation.validatePlanInput(
            setsText = setsText,
            repsText = repsText,
            weightText = weightText,
            durationText = durationText,
            unit = currentUnit,
            originalWeightKg = ex.plannedWeightKg,
            isWeightTouched = isWeightTouched
        )

        if (!validation.isValid) {
            return false
        }

        viewModelScope.launch {
            routineRepository.setExercisePlan(
                routineExerciseId = ex.id,
                sets = validation.parsedSets,
                reps = validation.parsedReps,
                weightKg = validation.parsedWeightKg,
                durationSec = validation.parsedDurationSec,
                note = note ?: ex.note
            )
            _editingExercise.value = null
            _showPlanDialog.value = false
        }
        return true
    }

    fun clearPlan() {
        val ex = _editingExercise.value ?: return
        viewModelScope.launch {
            routineRepository.setExercisePlan(
                routineExerciseId = ex.id,
                sets = null,
                reps = null,
                weightKg = null,
                durationSec = null,
                note = ex.note
            )
            _editingExercise.value = null
            _showPlanDialog.value = false
        }
    }

    fun addExercise(exerciseKey: String, exerciseName: String) {
        viewModelScope.launch {
            routineRepository.addExerciseToRoutine(routineId, exerciseKey, exerciseName)
        }
    }
}
