package com.example.workoutlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.routines.data.StartRoutineMode
import com.example.routines.domain.routineNameErrorMessageRes
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workoutlog.data.WorkoutSetEntity
import com.example.workoutlog.domain.LastTimeData
import com.example.workoutlog.domain.formatWeightDisplay
import com.example.workoutlog.timer.RestTimerUiSnapshot
import com.example.workouts.domain.toDisplayExerciseName
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel,
    onNavigateToLibrary: () -> Unit,
    onAddExercise: (epochDay: Long) -> Unit,
    onExerciseClick: ((String) -> Unit)? = null,
    onTabSelected: (com.example.settings.data.WorkoutsTabMode) -> Unit = {},
    onRoutineStarted: ((com.example.routines.data.RoutineStartResult) -> Unit)? = null,
    onRoutineCreated: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val restTimer = viewModel.restTimer
    val lifecycleOwner = LocalLifecycleOwner.current
    val isResumedRef = remember { mutableStateOf(false) }

    DisposableEffect(restTimer, lifecycleOwner) {
        restTimer?.syncExpired(allowVibrate = false)
        isResumedRef.value = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> isResumedRef.value = false
                Lifecycle.Event.ON_RESUME -> {
                    restTimer?.syncExpired(allowVibrate = false)
                    isResumedRef.value = true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isResumedRef.value = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val timerSnapshot by remember(restTimer) {
        restTimer?.observeCountdown(isResumed = { isResumedRef.value })
            ?: flowOf(RestTimerUiSnapshot.Idle)
    }.collectAsStateWithLifecycle(initialValue = RestTimerUiSnapshot.Idle)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Switch: "Library | Workout | Routines"
        com.example.workouts.ui.WorkoutsTabSwitch(
            currentTab = com.example.settings.data.WorkoutsTabMode.WORKOUT,
            onTabSelected = { mode ->
                if (mode == com.example.settings.data.WorkoutsTabMode.LIBRARY) {
                    onNavigateToLibrary()
                }
                onTabSelected(mode)
            }
        )

        // Date Header Navigation
        WorkoutDateHeader(
            formattedDate = uiState.formattedDate,
            isToday = uiState.isToday,
            onPreviousDay = viewModel::previousDay,
            onNextDay = viewModel::nextDay,
            onGoToToday = viewModel::goToToday,
            onStartRestTimer = { restTimer?.start() }
        )

        // Workout Content
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.exercises.isEmpty()) {
                EmptyWorkoutState(
                    onAddExercise = { onAddExercise(uiState.epochDay) },
                    onStartRoutine = viewModel::requestStartRoutine
                )
            } else {
                WorkoutContentList(
                    uiState = uiState,
                    onAddSet = { exerciseId, suggested -> viewModel.addSet(exerciseId, suggested) },
                    onUpdateSet = { setId, weight, reps, duration, origKg, isTouched ->
                        viewModel.updateSet(setId, weight, reps, duration, origKg, isTouched)
                    },
                    onDeleteSet = viewModel::deleteSet,
                    onToggleUseDuration = viewModel::toggleUseDuration,
                    onRequestDeleteExercise = viewModel::requestDeleteExercise,
                    onUpdateExerciseNote = viewModel::updateExerciseNote,
                    onUpdateSessionNote = { note ->
                        val sId = uiState.session?.session?.id
                        if (sId != null) viewModel.updateSessionNote(sId, note)
                    },
                    onAddExercise = { onAddExercise(uiState.epochDay) },
                    onRequestDeleteWorkout = viewModel::requestDeleteWorkout,
                    onRequestStartRoutine = viewModel::requestStartRoutine,
                    onRequestSaveRoutine = viewModel::requestSaveRoutine,
                    onExerciseClick = onExerciseClick
                )
            }
        }

        RestTimerBar(
            snapshot = timerSnapshot,
            onAdjustSeconds = { delta ->
                restTimer?.addSeconds(delta, allowVibrate = isResumedRef.value)
            },
            onSkip = { restTimer?.stop() },
            onDismiss = { restTimer?.dismissFinished() }
        )

        // Delete Workout Dialog
        if (uiState.showDeleteDialog) {
            val totalExercises = uiState.exercises.size
            val totalSets = uiState.workoutSummary.totalSets
            AlertDialog(
                onDismissRequest = viewModel::cancelDeleteWorkout,
                title = { Text(stringResource(R.string.dialog_delete_workout_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            pluralStringResource(
                                R.plurals.dialog_delete_workout_message,
                                totalExercises,
                                totalExercises,
                                totalSets
                            )
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::confirmDeleteWorkout,
                        modifier = Modifier.testTag("dialog_confirm_delete_workout")
                    ) {
                        Text(stringResource(R.string.dialog_delete_workout_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::cancelDeleteWorkout) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Remove Exercise Dialog
        if (uiState.exerciseToDelete != null) {
            AlertDialog(
                onDismissRequest = viewModel::cancelDeleteExercise,
                title = { Text(stringResource(R.string.dialog_delete_exercise_title)) },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::confirmDeleteExercise,
                        modifier = Modifier.testTag("dialog_confirm_delete_exercise")
                    ) {
                        Text(stringResource(R.string.dialog_delete_exercise_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::cancelDeleteExercise) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Start Routine Dialog
        if (uiState.showStartRoutineDialog) {
            AlertDialog(
                onDismissRequest = viewModel::cancelStartRoutine,
                title = { Text(stringResource(R.string.dialog_select_routine_title)) },
                text = {
                    if (uiState.availableRoutines.isEmpty()) {
                        Text(stringResource(R.string.routines_empty_title))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing8)) {
                            items(uiState.availableRoutines, key = { it.id }) { routine ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("routine_select_item_${routine.id}")
                                        .clickable {
                                            viewModel.confirmStartRoutine(routine.id) { result ->
                                                onRoutineStarted?.invoke(result)
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(Spacing12)) {
                                        Text(routine.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            pluralStringResource(
                                                R.plurals.routines_exercise_count,
                                                routine.exerciseCount,
                                                routine.exerciseCount
                                            ),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = viewModel::cancelStartRoutine,
                        modifier = Modifier.testTag("dialog_select_routine_cancel")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Save Routine Dialog
        if (uiState.showSaveRoutineDialog) {
            var saveName by remember { mutableStateOf("") }
            val saveErrorMsg = routineNameErrorMessageRes(uiState.saveRoutineError)?.let { stringResource(it) }
                ?: if (uiState.saveRoutineIsEmptyWorkout) stringResource(R.string.error_routine_empty_workout) else null
            AlertDialog(
                onDismissRequest = viewModel::cancelSaveRoutine,
                title = { Text(stringResource(R.string.dialog_save_workout_routine_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Spacing8)
                    ) {
                        OutlinedTextField(
                            value = saveName,
                            onValueChange = { saveName = it },
                            label = { Text(stringResource(R.string.label_routine_name)) },
                            isError = saveErrorMsg != null,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_save_routine_name")
                        )
                        if (saveErrorMsg != null) {
                            Text(
                                text = saveErrorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.confirmSaveRoutine(saveName) { id ->
                                onRoutineCreated?.invoke(id)
                            }
                        },
                        modifier = Modifier.testTag("dialog_save_routine_confirm")
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::cancelSaveRoutine,
                        modifier = Modifier.testTag("dialog_save_routine_cancel")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Start Routine Conflict Dialog
        if (uiState.showStartConflictDialog && uiState.pendingStartConflict != null) {
            val conflict = uiState.pendingStartConflict!!
            AlertDialog(
                onDismissRequest = viewModel::cancelStartConflict,
                title = { Text(stringResource(R.string.dialog_start_routine_conflict_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            pluralStringResource(
                                R.plurals.dialog_start_routine_conflict_message,
                                conflict.totalExercises,
                                conflict.totalExercises,
                                conflict.unloggedToRemoveCount,
                                conflict.keptWithSetsCount
                            )
                        )
                    }
                },
                confirmButton = {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        verticalArrangement = Arrangement.spacedBy(Spacing4)
                    ) {
                        TextButton(
                            onClick = { viewModel.confirmStartConflict(StartRoutineMode.REPLACE_UNLOGGED) },
                            modifier = Modifier.testTag("dialog_conflict_replace")
                        ) {
                            Text(stringResource(R.string.action_start_routine_replace_unlogged))
                        }
                        TextButton(
                            onClick = { viewModel.confirmStartConflict(StartRoutineMode.ADD) },
                            modifier = Modifier.testTag("dialog_conflict_add")
                        ) {
                            Text(stringResource(R.string.action_start_routine_add))
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::cancelStartConflict,
                        modifier = Modifier.testTag("dialog_conflict_cancel")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun WorkoutDateHeader(
    formattedDate: String,
    isToday: Boolean,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToToday: () -> Unit,
    onStartRestTimer: () -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing8, vertical = Spacing8)
            .testTag("workout_date_navigation_header")
    ) {
        IconButton(
            onClick = onPreviousDay,
            modifier = Modifier.testTag("workout_prev_day")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_prev_day)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .clickable { onGoToToday() }
        ) {
            Text(
                text = formattedDate,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            if (isToday) {
                Text(
                    text = stringResource(R.string.label_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        IconButton(
            onClick = onStartRestTimer,
            modifier = Modifier.testTag("workout_start_rest_timer")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_timer),
                contentDescription = stringResource(R.string.rest_timer_action_start)
            )
        }

        IconButton(
            onClick = onNextDay,
            modifier = Modifier.testTag("workout_next_day")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.action_next_day)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyWorkoutState(
    onAddExercise: () -> Unit,
    onStartRoutine: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing16)
            .testTag("workout_empty_state")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing16)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_workouts),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = stringResource(R.string.workout_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.workout_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                Button(
                    onClick = onAddExercise,
                    modifier = Modifier.testTag("workout_empty_add_exercise")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(stringResource(R.string.action_add_exercise))
                }
                OutlinedButton(
                    onClick = onStartRoutine,
                    modifier = Modifier.testTag("workout_empty_start_routine")
                ) {
                    Text(stringResource(R.string.action_start_a_routine))
                }
            }
        }
    }
}

@Composable
private fun WorkoutContentList(
    uiState: WorkoutUiState,
    onAddSet: (Long, com.example.workoutlog.domain.SuggestedSetValues) -> Unit,
    onUpdateSet: (Long, String?, String?, String?, Double?, Boolean) -> Boolean,
    onDeleteSet: (Long) -> Unit,
    onToggleUseDuration: (Long) -> Unit,
    onRequestDeleteExercise: (Long) -> Unit,
    onUpdateExerciseNote: (Long, String?) -> Unit,
    onUpdateSessionNote: (String?) -> Unit,
    onAddExercise: () -> Unit,
    onRequestDeleteWorkout: () -> Unit,
    onRequestStartRoutine: () -> Unit,
    onRequestSaveRoutine: () -> Unit,
    onExerciseClick: ((String) -> Unit)?
) {
    val unitLabel = stringResource(if (uiState.weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb)
    val setsLabel = pluralStringResource(R.plurals.workout_set_count, uiState.workoutSummary.totalSets, uiState.workoutSummary.totalSets)
    val repsLabel = pluralStringResource(R.plurals.workout_rep_count, uiState.workoutSummary.totalReps, uiState.workoutSummary.totalReps)
    val volumeStr = uiState.workoutSummary.displayVolume(uiState.weightUnit)

    val daySummaryLine = if (uiState.workoutSummary.totalVolumeKg > 0.0) {
        stringResource(R.string.workout_summary_line, setsLabel, repsLabel, volumeStr, unitLabel)
    } else {
        stringResource(R.string.workout_summary_no_volume, setsLabel, repsLabel)
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = Spacing16, vertical = Spacing8),
        verticalArrangement = Arrangement.spacedBy(Spacing16),
        modifier = Modifier.fillMaxSize()
    ) {
        // Day Summary Banner
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing12)
                ) {
                    Text(
                        text = daySummaryLine,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).testTag("workout_day_summary")
                    )

                    var dayMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { dayMenuExpanded = true },
                            modifier = Modifier.testTag("workout_day_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.content_desc_exercise_menu)
                            )
                        }
                        DropdownMenu(
                            expanded = dayMenuExpanded,
                            onDismissRequest = { dayMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_start_a_routine)) },
                                onClick = {
                                    dayMenuExpanded = false
                                    onRequestStartRoutine()
                                },
                                modifier = Modifier.testTag("workout_menu_start_routine")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_save_as_routine)) },
                                onClick = {
                                    dayMenuExpanded = false
                                    onRequestSaveRoutine()
                                },
                                modifier = Modifier.testTag("workout_menu_save_routine")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.action_delete_workout),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    dayMenuExpanded = false
                                    onRequestDeleteWorkout()
                                },
                                modifier = Modifier.testTag("workout_menu_delete_workout")
                            )
                        }
                    }

                    IconButton(
                        onClick = onRequestDeleteWorkout,
                        modifier = Modifier.testTag("delete_workout_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.action_delete_workout),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Exercises Blocks
        items(
            items = uiState.exercises,
            key = { it.exerciseId }
        ) { block ->
            ExerciseBlockCard(
                block = block,
                weightUnit = uiState.weightUnit,
                unitLabel = unitLabel,
                onAddSet = { onAddSet(block.exerciseId, block.suggestedValues) },
                onUpdateSet = onUpdateSet,
                onDeleteSet = onDeleteSet,
                onToggleUseDuration = { onToggleUseDuration(block.exerciseId) },
                onRequestDeleteExercise = { onRequestDeleteExercise(block.exerciseId) },
                onUpdateExerciseNote = { note -> onUpdateExerciseNote(block.exerciseId, note) },
                onExerciseClick = onExerciseClick
            )
        }

        // Day Note Field
        item {
            var sessionNoteText by remember(uiState.session?.session?.id) {
                mutableStateOf(uiState.session?.session?.note.orEmpty())
            }
            OutlinedTextField(
                value = sessionNoteText,
                onValueChange = {
                    sessionNoteText = it
                    onUpdateSessionNote(it)
                },
                label = { Text(stringResource(R.string.label_workout_note)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workout_session_note")
            )
        }

        // Add Exercise Button at bottom
        item {
            Button(
                onClick = onAddExercise,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workout_add_exercise_bottom")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(Spacing8))
                Text(stringResource(R.string.action_add_exercise))
            }
            Spacer(modifier = Modifier.height(Spacing16))
        }
    }
}

@Composable
private fun ExerciseBlockCard(
    block: ExerciseBlockUiModel,
    weightUnit: WeightUnit,
    unitLabel: String,
    onAddSet: () -> Unit,
    onUpdateSet: (Long, String?, String?, String?, Double?, Boolean) -> Boolean,
    onDeleteSet: (Long) -> Unit,
    onToggleUseDuration: () -> Unit,
    onRequestDeleteExercise: () -> Unit,
    onUpdateExerciseNote: (String?) -> Unit,
    onExerciseClick: ((String) -> Unit)?
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("workout_exercise_block_${block.exerciseId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12)
        ) {
            // Exercise Header Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = toDisplayExerciseName(block.exerciseName),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("exercise_menu_${block.exerciseId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.content_desc_exercise_menu)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_use_duration)) },
                            onClick = {
                                onToggleUseDuration()
                                menuExpanded = false
                            }
                        )
                        if (onExerciseClick != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_view_exercise_details)) },
                                onClick = {
                                    menuExpanded = false
                                    onExerciseClick(block.exerciseKey)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.action_remove_exercise),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRequestDeleteExercise()
                            }
                        )
                    }
                }
            }

            // Last Time Hint
            val lastTime = block.lastTimeData
            if (lastTime != null) {
                LastTimeHintView(
                    lastTime = lastTime,
                    weightUnit = weightUnit,
                    unitLabel = unitLabel
                )
            }

            // Plan summary if set
            val res = LocalContext.current.resources
            val setsFormat: (Int) -> String = { count ->
                res.getQuantityString(R.plurals.workout_set_count, count, count)
            }
            val repsFormat: (Int) -> String = { count ->
                res.getQuantityString(R.plurals.workout_rep_count, count, count)
            }
            val planText = com.example.routines.domain.RoutinePlanFormatter.formatPlanSummary(
                sets = block.planSets,
                reps = block.planReps,
                weightKg = block.planWeightKg,
                durationSeconds = block.planDurationSeconds,
                unit = weightUnit,
                formatSets = setsFormat,
                formatReps = repsFormat,
                unitLabel = unitLabel
            )
            if (planText != null) {
                Text(
                    text = stringResource(R.string.label_plan_prefix, planText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .padding(bottom = Spacing4)
                        .testTag("workout_exercise_plan_${block.exerciseId}")
                )
            }

            Spacer(modifier = Modifier.height(Spacing8))

            // Sets Table Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing4)
            ) {
                Text(
                    text = stringResource(R.string.label_set_number),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(36.dp)
                )
                Text(
                    text = stringResource(R.string.format_label_with_unit, stringResource(R.string.label_weight), unitLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(Spacing8))
                Text(
                    text = stringResource(R.string.label_reps_input),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (block.showDuration) {
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(
                        text = stringResource(R.string.label_duration_sec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.width(36.dp))
            }

            // Sets Rows
            block.sets.forEachIndexed { index, set ->
                SetRowView(
                    set = set,
                    displayIndex = index + 1,
                    weightUnit = weightUnit,
                    showDuration = block.showDuration,
                    onUpdate = onUpdateSet,
                    onDelete = { onDeleteSet(set.id) }
                )
            }

            Spacer(modifier = Modifier.height(Spacing8))

            // Add Set Button
            OutlinedButton(
                onClick = onAddSet,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exercise_add_set_${block.exerciseId}")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(Spacing8))
                Text(stringResource(R.string.action_add_set))
            }

            Spacer(modifier = Modifier.height(Spacing8))

            // Exercise Note Field
            var noteText by remember(block.exerciseId) { mutableStateOf(block.note.orEmpty()) }
            OutlinedTextField(
                value = noteText,
                onValueChange = {
                    noteText = it
                    onUpdateExerciseNote(it)
                },
                label = { Text(stringResource(R.string.label_exercise_note)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exercise_note_${block.exerciseId}")
            )

            // Exercise Summary Line
            val exerciseSetsLabel = pluralStringResource(R.plurals.workout_set_count, block.summary.setsCount, block.summary.setsCount)
            val exerciseRepsLabel = pluralStringResource(R.plurals.workout_rep_count, block.summary.totalReps, block.summary.totalReps)
            val exerciseVolumeStr = block.summary.displayVolume(weightUnit)

            val exerciseSummaryText = if (block.summary.volumeKg > 0.0) {
                stringResource(R.string.workout_summary_line, exerciseSetsLabel, exerciseRepsLabel, exerciseVolumeStr, unitLabel)
            } else {
                stringResource(R.string.workout_summary_no_volume, exerciseSetsLabel, exerciseRepsLabel)
            }

            Text(
                text = exerciseSummaryText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = Spacing8)
                    .testTag("exercise_summary_${block.exerciseId}")
            )
        }
    }
}

@Composable
private fun LastTimeHintView(
    lastTime: LastTimeData,
    weightUnit: WeightUnit,
    unitLabel: String
) {
    val dateStr = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
        .withLocale(Locale.getDefault())
        .format(LocalDate.ofEpochDay(lastTime.previousDateEpochDay))
    val setsStr = pluralStringResource(R.plurals.workout_set_count, lastTime.setsCount, lastTime.setsCount)

    val firstSetDesc = when {
        lastTime.firstSetWeightKg != null && lastTime.firstSetReps != null -> {
            val w = formatWeightDisplay(lastTime.firstSetWeightKg, weightUnit)
            stringResource(R.string.workout_last_time_weight_reps, w, unitLabel, lastTime.firstSetReps)
        }
        lastTime.firstSetWeightKg != null && lastTime.firstSetDurationSec != null -> {
            val w = formatWeightDisplay(lastTime.firstSetWeightKg, weightUnit)
            stringResource(R.string.workout_last_time_weight_duration, w, unitLabel, lastTime.firstSetDurationSec)
        }
        lastTime.firstSetReps != null -> {
            stringResource(R.string.workout_last_time_reps_only, lastTime.firstSetReps)
        }
        lastTime.firstSetDurationSec != null -> {
            stringResource(R.string.workout_last_time_duration_only, lastTime.firstSetDurationSec)
        }
        else -> ""
    }

    if (firstSetDesc.isNotEmpty()) {
        Text(
            text = stringResource(R.string.workout_last_time_format, dateStr, setsStr, firstSetDesc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = Spacing4)
        )
    }
}

@Composable
private fun SetRowView(
    set: WorkoutSetEntity,
    displayIndex: Int,
    weightUnit: WeightUnit,
    showDuration: Boolean,
    onUpdate: (Long, String?, String?, String?, Double?, Boolean) -> Boolean,
    onDelete: () -> Unit
) {
    var weightStr by remember(set.id, set.weightKg, weightUnit) {
        mutableStateOf(set.weightKg?.let { formatWeightDisplay(it, weightUnit) } ?: "")
    }
    var repsStr by remember(set.id, set.reps) {
        mutableStateOf(set.reps?.toString() ?: "")
    }
    var durationStr by remember(set.id, set.durationSeconds) {
        mutableStateOf(set.durationSeconds?.toString() ?: "")
    }

    var isWeightTouched by remember(set.id) { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing4)
    ) {
        Text(
            text = stringResource(R.string.label_set_row_number, displayIndex),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(36.dp)
        )

        // Weight Input
        OutlinedTextField(
            value = weightStr,
            onValueChange = {
                weightStr = it
                isWeightTouched = true
                onUpdate(set.id, it, repsStr, durationStr, set.weightKg, true)
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("set_weight_${set.id}")
        )

        Spacer(modifier = Modifier.width(Spacing8))

        // Reps Input
        OutlinedTextField(
            value = repsStr,
            onValueChange = {
                repsStr = it
                onUpdate(set.id, weightStr, it, durationStr, set.weightKg, isWeightTouched)
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("set_reps_${set.id}")
        )

        if (showDuration) {
            Spacer(modifier = Modifier.width(Spacing8))
            OutlinedTextField(
                value = durationStr,
                onValueChange = {
                    durationStr = it
                    onUpdate(set.id, weightStr, repsStr, it, set.weightKg, isWeightTouched)
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("set_duration_${set.id}")
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .size(36.dp)
                .testTag("delete_set_${set.id}")
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.content_desc_delete_set),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}
