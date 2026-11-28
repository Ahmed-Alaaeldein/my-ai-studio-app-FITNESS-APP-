package com.example.routines.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.routines.data.RoutineExerciseEntity
import com.example.routines.domain.RoutinePlanFormatter
import com.example.routines.domain.routineNameErrorMessageRes
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workoutlog.domain.POUNDS_TO_KG
import com.example.workoutlog.domain.formatWeightDisplay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineEditorScreen(
    viewModel: RoutineEditorViewModel,
    onNavigateBack: () -> Unit,
    onAddExercise: (routineId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val routineWithExercises = uiState.routineWithExercises
    val routine = routineWithExercises?.routine
    val exercises = routineWithExercises?.exercises.orEmpty()

    val unitLabel = stringResource(if (uiState.weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb)

    BackHandler {
        viewModel.onLeave()
        onNavigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(routine?.name ?: stringResource(R.string.title_workouts)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.onLeave()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("routine_editor_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(Spacing16),
                verticalArrangement = Arrangement.spacedBy(Spacing16),
                modifier = Modifier.fillMaxSize()
            ) {
                // Routine Name & Note
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing12)) {
                        OutlinedTextField(
                            value = uiState.nameDraft,
                            onValueChange = viewModel::onNameTextChanged,
                            label = { Text(stringResource(R.string.label_routine_name)) },
                            isError = uiState.nameError != null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { viewModel.trySaveName() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routine_editor_name")
                        )
                        val errorRes = routineNameErrorMessageRes(uiState.nameError)
                        if (errorRes != null) {
                            Text(
                                text = stringResource(errorRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        OutlinedTextField(
                            value = uiState.noteDraft,
                            onValueChange = viewModel::onNoteTextChanged,
                            label = { Text(stringResource(R.string.label_routine_note)) },
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routine_editor_note")
                        )
                    }
                }

                // Add Exercise Button
                item {
                    Button(
                        onClick = { onAddExercise(uiState.routineId) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("routine_editor_add_exercise")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(Spacing8))
                        Text(stringResource(R.string.action_add_exercise))
                    }
                }

                // Exercises List
                itemsIndexed(
                    items = exercises,
                    key = { _, item -> item.id }
                ) { index, exerciseItem ->
                    RoutineExerciseCard(
                        exercise = exerciseItem,
                        index = index,
                        totalCount = exercises.size,
                        weightUnit = uiState.weightUnit,
                        unitLabel = unitLabel,
                        onMoveUp = { viewModel.moveExerciseUp(exerciseItem.id) },
                        onMoveDown = { viewModel.moveExerciseDown(exerciseItem.id) },
                        onPlanClick = { viewModel.requestEditPlan(exerciseItem) },
                        onRemoveClick = { viewModel.requestRemoveExercise(exerciseItem) }
                    )
                }
            }
        }

        // Plan Dialog
        if (uiState.showPlanDialog && uiState.editingExercise != null) {
            val ex = uiState.editingExercise!!
            RoutinePlanDialog(
                exercise = ex,
                weightUnit = uiState.weightUnit,
                unitLabel = unitLabel,
                onDismiss = viewModel::cancelEditPlan,
                onConfirm = { sets, reps, weightText, duration, origKg, isTouched ->
                    viewModel.savePlan(
                        setsText = sets,
                        repsText = reps,
                        weightText = weightText,
                        durationText = duration,
                        isWeightTouched = isTouched
                    )
                },
                onClear = viewModel::clearPlan
            )
        }

        // Remove Exercise Dialog
        if (uiState.showRemoveDialog && uiState.exercisePendingRemove != null) {
            val ex = uiState.exercisePendingRemove!!
            AlertDialog(
                onDismissRequest = viewModel::cancelRemoveExercise,
                title = { Text(stringResource(R.string.dialog_delete_exercise_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(ex.exerciseName)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::confirmRemoveExercise,
                        modifier = Modifier.testTag("dialog_remove_exercise_confirm")
                    ) {
                        Text(
                            stringResource(R.string.dialog_delete_exercise_confirm),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::cancelRemoveExercise,
                        modifier = Modifier.testTag("dialog_remove_exercise_cancel")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun RoutineExerciseCard(
    exercise: RoutineExerciseEntity,
    index: Int,
    totalCount: Int,
    weightUnit: WeightUnit,
    unitLabel: String,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onPlanClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("routine_exercise_card_${exercise.id}")
    ) {
        Column(modifier = Modifier.padding(Spacing12)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = exercise.exerciseName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                // Move Up
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.testTag("routine_exercise_up_${exercise.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.action_move_up)
                    )
                }

                // Move Down
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < totalCount - 1,
                    modifier = Modifier.testTag("routine_exercise_down_${exercise.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.action_move_down)
                    )
                }

                // Remove
                IconButton(
                    onClick = onRemoveClick,
                    modifier = Modifier.testTag("routine_exercise_remove_${exercise.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_remove_exercise),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Plan Summary Row
            val res = LocalContext.current.resources
            val setsFormat: (Int) -> String = { count ->
                res.getQuantityString(R.plurals.workout_set_count, count, count)
            }
            val repsFormat: (Int) -> String = { count ->
                res.getQuantityString(R.plurals.workout_rep_count, count, count)
            }
            val planText = RoutinePlanFormatter.formatPlanSummary(
                sets = exercise.plannedSets,
                reps = exercise.plannedReps,
                weightKg = exercise.plannedWeightKg,
                durationSeconds = exercise.plannedDurationSeconds,
                unit = weightUnit,
                formatSets = setsFormat,
                formatReps = repsFormat,
                unitLabel = unitLabel
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing4)
            ) {
                if (planText != null) {
                    Text(
                        text = stringResource(R.string.label_plan_prefix, planText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("routine_exercise_plan_summary_${exercise.id}")
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                OutlinedButton(
                    onClick = onPlanClick,
                    modifier = Modifier.testTag("routine_exercise_plan_${exercise.id}")
                ) {
                    Text(stringResource(R.string.action_plan))
                }
            }
        }
    }
}

@Composable
private fun RoutinePlanDialog(
    exercise: RoutineExerciseEntity,
    weightUnit: WeightUnit,
    unitLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (sets: String?, reps: String?, weight: String?, duration: String?, origKg: Double?, isTouched: Boolean) -> Boolean,
    onClear: () -> Unit
) {
    var setsText by remember { mutableStateOf(exercise.plannedSets?.toString().orEmpty()) }
    var repsText by remember { mutableStateOf(exercise.plannedReps?.toString().orEmpty()) }
    var weightText by remember {
        mutableStateOf(
            if (exercise.plannedWeightKg != null) {
                formatWeightDisplay(exercise.plannedWeightKg, weightUnit)
            } else ""
        )
    }
    var durationText by remember { mutableStateOf(exercise.plannedDurationSeconds?.toString().orEmpty()) }
    var isWeightTouched by remember { mutableStateOf(false) }

    var setsError by remember { mutableStateOf<String?>(null) }
    var repsError by remember { mutableStateOf<String?>(null) }
    var weightError by remember { mutableStateOf<String?>(null) }
    var durationError by remember { mutableStateOf<String?>(null) }

    val setsRangeErrorMsg = stringResource(R.string.error_plan_sets_range)
    val repsRangeErrorMsg = stringResource(R.string.error_plan_reps_range)
    val weightRangeErrorMsg = stringResource(R.string.error_plan_weight_range)
    val durationRangeErrorMsg = stringResource(R.string.error_plan_duration_range)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_plan_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                Text(
                    text = exercise.exerciseName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Sets
                OutlinedTextField(
                    value = setsText,
                    onValueChange = {
                        setsText = it
                        setsError = null
                    },
                    label = { Text(stringResource(R.string.label_planned_sets)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = setsError != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_plan_sets")
                )
                if (setsError != null) {
                    Text(setsError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                // Reps
                OutlinedTextField(
                    value = repsText,
                    onValueChange = {
                        repsText = it
                        repsError = null
                    },
                    label = { Text(stringResource(R.string.label_planned_reps)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = repsError != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_plan_reps")
                )
                if (repsError != null) {
                    Text(repsError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                // Weight
                OutlinedTextField(
                    value = weightText,
                    onValueChange = {
                        weightText = it
                        isWeightTouched = true
                        weightError = null
                    },
                    label = { Text(stringResource(R.string.label_planned_weight, unitLabel)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = weightError != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_plan_weight")
                )
                if (weightError != null) {
                    Text(weightError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                // Duration
                OutlinedTextField(
                    value = durationText,
                    onValueChange = {
                        durationText = it
                        durationError = null
                    },
                    label = { Text(stringResource(R.string.label_planned_duration)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = durationError != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_plan_duration")
                )
                if (durationError != null) {
                    Text(durationError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val success = onConfirm(
                        setsText.ifBlank { null },
                        repsText.ifBlank { null },
                        weightText.ifBlank { null },
                        durationText.ifBlank { null },
                        exercise.plannedWeightKg,
                        isWeightTouched
                    )
                    if (!success) {
                        // Check which fields are invalid
                        val trimmedSets = setsText.trim()
                        if (trimmedSets.isNotEmpty()) {
                            val s = trimmedSets.toIntOrNull()
                            if (s == null || s < 1 || s > 20) setsError = setsRangeErrorMsg
                        }
                        val trimmedReps = repsText.trim()
                        if (trimmedReps.isNotEmpty()) {
                            val r = trimmedReps.toIntOrNull()
                            if (r == null || r < 1 || r > 999) repsError = repsRangeErrorMsg
                        }
                        val trimmedDuration = durationText.trim()
                        if (trimmedDuration.isNotEmpty()) {
                            val d = trimmedDuration.toIntOrNull()
                            if (d == null || d < 1 || d > 86400) durationError = durationRangeErrorMsg
                        }
                        val trimmedWeight = weightText.trim().replace(',', '.')
                        if (trimmedWeight.isNotEmpty()) {
                            val w = trimmedWeight.toDoubleOrNull()
                            val maxW = if (weightUnit == WeightUnit.KG) 1000.0 else 1000.0 / POUNDS_TO_KG
                            if (w == null || w < 0.0 || w > maxW) weightError = weightRangeErrorMsg
                        }
                    }
                },
                modifier = Modifier.testTag("dialog_plan_confirm")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing4),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("dialog_plan_clear")
                ) {
                    Text(stringResource(R.string.action_clear))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dialog_plan_cancel")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}
