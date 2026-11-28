package com.example.routines.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.routines.data.RoutineStartResult
import com.example.routines.data.RoutineSummary
import com.example.routines.data.StartRoutineMode
import com.example.routines.domain.routineNameErrorMessageRes
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workouts.ui.WorkoutsTabSwitch

@Composable
fun RoutinesScreen(
    viewModel: RoutinesViewModel,
    onTabSelected: (WorkoutsTabMode) -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onRoutineStarted: (RoutineStartResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            WorkoutsTabSwitch(
                currentTab = WorkoutsTabMode.ROUTINES,
                onTabSelected = onTabSelected
            )
        },
        floatingActionButton = {
            if (uiState.routines.isNotEmpty()) {
                FloatingActionButton(
                    onClick = viewModel::requestCreateRoutine,
                    modifier = Modifier.testTag("routines_create_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.action_create_routine)
                    )
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (uiState.routines.isEmpty()) {
                EmptyRoutinesState(
                    onCreateRoutine = viewModel::requestCreateRoutine
                )
            } else {
                RoutinesList(
                    routines = uiState.routines,
                    onOpenRoutine = onOpenRoutine,
                    onStartRoutine = { routineId ->
                        viewModel.startRoutineForToday(routineId, onRoutineStarted)
                    },
                    onRequestRename = viewModel::requestRenameRoutine,
                    onDuplicate = { routineId ->
                        viewModel.duplicateRoutine(routineId)
                    },
                    onRequestDelete = viewModel::requestDeleteRoutine
                )
            }
        }

        // Dialogs
        if (uiState.showCreateDialog) {
            val errorRes = routineNameErrorMessageRes(uiState.createNameError)
            CreateRoutineDialog(
                errorMessage = errorRes?.let { stringResource(it) },
                onConfirm = { name ->
                    viewModel.confirmCreateRoutine(name) { id ->
                        onOpenRoutine(id)
                    }
                },
                onDismiss = viewModel::cancelCreateRoutine
            )
        }

        if (uiState.showRenameDialog) {
            val selected = uiState.selectedRoutine
            if (selected != null) {
                val errorRes = routineNameErrorMessageRes(uiState.renameNameError)
                RenameRoutineDialog(
                    initialName = selected.name,
                    errorMessage = errorRes?.let { stringResource(it) },
                    onConfirm = { newName ->
                        viewModel.confirmRenameRoutine(newName)
                    },
                    onDismiss = viewModel::cancelRenameRoutine
                )
            }
        }

        if (uiState.showDeleteDialog) {
            val routine = uiState.routinePendingDelete
            if (routine != null) {
                AlertDialog(
                    onDismissRequest = viewModel::cancelDeleteRoutine,
                    title = { Text(stringResource(R.string.dialog_delete_routine_title)) },
                    text = {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                pluralStringResource(
                                    R.plurals.dialog_delete_routine_message,
                                    routine.exerciseCount,
                                    routine.name,
                                    routine.exerciseCount
                                )
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = viewModel::confirmDeleteRoutine,
                            modifier = Modifier.testTag("dialog_delete_routine_confirm")
                        ) {
                            Text(
                                stringResource(R.string.action_delete_routine),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = viewModel::cancelDeleteRoutine,
                            modifier = Modifier.testTag("dialog_delete_routine_cancel")
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }

        // Conflict Dialog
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
private fun EmptyRoutinesState(
    onCreateRoutine: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing16)
            .testTag("routines_empty_state")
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
                text = stringResource(R.string.routines_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.routines_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onCreateRoutine,
                modifier = Modifier.testTag("routines_empty_create_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(Spacing8))
                Text(stringResource(R.string.action_create_routine))
            }
        }
    }
}

@Composable
private fun RoutinesList(
    routines: List<RoutineSummary>,
    onOpenRoutine: (Long) -> Unit,
    onStartRoutine: (Long) -> Unit,
    onRequestRename: (RoutineSummary) -> Unit,
    onDuplicate: (Long) -> Unit,
    onRequestDelete: (RoutineSummary) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = Spacing16, top = Spacing16, end = Spacing16, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing12),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            items = routines,
            key = { it.id }
        ) { routine ->
            RoutineCard(
                routine = routine,
                onClick = { onOpenRoutine(routine.id) },
                onStart = { onStartRoutine(routine.id) },
                onRename = { onRequestRename(routine) },
                onDuplicate = { onDuplicate(routine.id) },
                onDelete = { onRequestDelete(routine) }
            )
        }
    }
}

@Composable
private fun RoutineCard(
    routine: RoutineSummary,
    onClick: () -> Unit,
    onStart: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("routine_card_${routine.id}")
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16)
        ) {
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.routines_exercise_count,
                        routine.exerciseCount,
                        routine.exerciseCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }

            // Start Routine Button
            OutlinedButton(
                onClick = onStart,
                modifier = Modifier.testTag("routine_start_button_${routine.id}")
            ) {
                Text(stringResource(R.string.action_start_routine))
            }

            // Options Overflow Menu
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("routine_menu_${routine.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.content_desc_routine_menu)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename_routine)) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("routine_menu_rename_${routine.id}")
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_duplicate_routine)) },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        },
                        modifier = Modifier.testTag("routine_menu_duplicate_${routine.id}")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.action_delete_routine),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("routine_menu_delete_${routine.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateRoutineDialog(
    errorMessage: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_create_routine_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_routine_name)) },
                    isError = errorMessage != null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_create_routine_name")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                modifier = Modifier.testTag("dialog_create_routine_confirm")
            ) {
                Text(stringResource(R.string.dialog_create_routine_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_create_routine_cancel")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun RenameRoutineDialog(
    initialName: String,
    errorMessage: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_rename_routine_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_routine_name)) },
                    isError = errorMessage != null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_rename_routine_name")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                modifier = Modifier.testTag("dialog_rename_routine_confirm")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_rename_routine_cancel")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
