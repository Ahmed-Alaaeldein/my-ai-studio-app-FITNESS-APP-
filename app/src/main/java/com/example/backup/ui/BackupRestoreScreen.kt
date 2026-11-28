package com.example.backup.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.backup.domain.BackupArchiveSpec
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupProgress
import com.example.backup.domain.BackupSummary
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun BackupRestoreScreen(
    viewModel: BackupRestoreViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: suspend (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupArchiveSpec.MIME_TYPE_CREATE)
    ) { uri ->
        viewModel.onCreateDocumentResult(uri)
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.onOpenDocumentResult(uri)
    }

    LaunchedEffect(uiState.lastOutcome) {
        when (val outcome = uiState.lastOutcome) {
            is BackupOutcome.BackupSuccess -> {
                onShowMessage(context.getString(R.string.backup_status_success, outcome.fileName))
                viewModel.dismissOutcome()
            }
            is BackupOutcome.BackupCancelled -> {
                val resId = if (outcome.cleanedUpPartialFile) {
                    R.string.backup_status_cancelled
                } else {
                    R.string.backup_status_cancelled_partial
                }
                onShowMessage(context.getString(resId))
                viewModel.dismissOutcome()
            }
            BackupOutcome.UndoCopyCleared -> {
                onShowMessage(context.getString(R.string.backup_action_undo_cleared))
                viewModel.dismissOutcome()
            }
            BackupOutcome.Idle,
            is BackupOutcome.Failure -> Unit
        }
    }

    BackupRestoreScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onBackupClick = { createBackupLauncher.launch(viewModel.suggestedBackupFileName()) },
        onRestoreClick = { openBackupLauncher.launch(BackupArchiveSpec.MIME_TYPES_OPEN) },
        onConfirmRestore = viewModel::confirmPendingRestore,
        onDismissRestoreConfirm = viewModel::dismissRestoreConfirmation,
        onRequestUndoConfirm = viewModel::requestUndoConfirm,
        onConfirmUndo = viewModel::confirmUndoRestore,
        onDismissUndoConfirm = viewModel::dismissUndoConfirm,
        onClearUndoCopy = viewModel::clearUndoSafetyCopy,
        onCancelActive = viewModel::cancelActiveOperation,
        onDismissError = viewModel::dismissOutcome,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupRestoreScreenContent(
    uiState: BackupRestoreUiState,
    onNavigateBack: () -> Unit,
    onBackupClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onConfirmRestore: () -> Unit,
    onDismissRestoreConfirm: () -> Unit,
    onRequestUndoConfirm: () -> Unit,
    onConfirmUndo: () -> Unit,
    onDismissUndoConfirm: () -> Unit,
    onClearUndoCopy: () -> Unit,
    onCancelActive: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showExitConfirmDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = uiState.isBusy) {
        showExitConfirmDialog = true
    }

    LaunchedEffect(uiState.isBusy) {
        if (!uiState.isBusy) {
            showExitConfirmDialog = false
        }
    }

    if (showExitConfirmDialog && uiState.isBusy) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text(text = stringResource(R.string.backup_exit_confirm_title)) },
            text = { Text(text = stringResource(R.string.backup_exit_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirmDialog = false
                        onCancelActive()
                        onNavigateBack()
                    },
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("backup_exit_confirm_stop")
                ) {
                    Text(text = stringResource(R.string.backup_exit_stop))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitConfirmDialog = false },
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("backup_exit_keep_running")
                ) {
                    Text(text = stringResource(R.string.backup_exit_keep_running))
                }
            }
        )
    }

    uiState.pendingConfirmation?.let { summary ->
        RestoreConfirmationDialog(
            summary = summary,
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestoreConfirm
        )
    }

    if (uiState.showUndoConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissUndoConfirm,
            title = { Text(text = stringResource(R.string.backup_undo_confirm_title)) },
            text = { Text(text = stringResource(R.string.backup_undo_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = onConfirmUndo,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("backup_undo_confirm_button")
                ) {
                    Text(text = stringResource(R.string.backup_undo_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissUndoConfirm,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("backup_undo_cancel_button")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing16, vertical = Spacing8),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = ScreenMaxWidth)
                .testTag("backup_restore_screen")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = {
                        if (uiState.isBusy) {
                            showExitConfirmDialog = true
                        } else {
                            onNavigateBack()
                        }
                    },
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("backup_restore_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(Spacing8))

                Text(
                    text = stringResource(R.string.title_backup_restore),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.height(Spacing12))

            // Unencrypted backup notice banner
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_unencrypted_warning_card")
            ) {
                Row(
                    modifier = Modifier.padding(Spacing16),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(end = Spacing12)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.backup_warning_unencrypted_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.height(Spacing4))
                        Text(
                            text = stringResource(R.string.backup_warning_unencrypted_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Active progress banner
            uiState.activeProgress?.let { progress ->
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_progress_card")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Text(
                            text = progressLabel(progress),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(Spacing8))
                        if (progress is BackupProgress.WritingArchive) {
                            LinearProgressIndicator(
                                progress = { progress.percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(modifier = Modifier.height(Spacing8))
                        OutlinedButton(
                            onClick = onCancelActive,
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("backup_cancel_active_button")
                        ) {
                            Text(text = stringResource(R.string.action_cancel))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(Spacing16))
            }

            // Failure banner if any
            (uiState.lastOutcome as? BackupOutcome.Failure)?.let { failure ->
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_error_card")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Text(
                            text = stringResource(errorMessageRes(failure.reason)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(Spacing8))
                        TextButton(
                            onClick = onDismissError,
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("backup_dismiss_error_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_close),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(Spacing16))
            }

            // Main Backup & Restore actions card
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_actions_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.backup_status_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(Spacing8))

                    val formattedDate = remember(uiState.lastBackupTimestampMs) {
                        formatTimestampForDisplay(uiState.lastBackupTimestampMs)
                    }
                    Text(
                        text = if (formattedDate != null) {
                            stringResource(R.string.backup_last_date_label, formattedDate)
                        } else {
                            stringResource(R.string.backup_last_date_never)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("backup_last_date_text")
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    Text(
                        text = stringResource(R.string.backup_includes_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(Spacing16))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        verticalArrangement = Arrangement.spacedBy(Spacing8),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onBackupClick,
                            enabled = !uiState.isBusy,
                            shape = CardShape,
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("backup_now_button")
                        ) {
                            Text(text = stringResource(R.string.backup_action_now))
                        }

                        OutlinedButton(
                            onClick = onRestoreClick,
                            enabled = !uiState.isBusy,
                            shape = CardShape,
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("restore_from_file_button")
                        ) {
                            Text(text = stringResource(R.string.backup_action_restore))
                        }
                    }
                }
            }

            // Conditional Undo restore card
            if (uiState.hasUndoSafetyCopy) {
                Spacer(modifier = Modifier.height(Spacing16))

                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_undo_card")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = Spacing8)
                            )
                            Text(
                                text = stringResource(R.string.backup_undo_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(Spacing8))
                        Text(
                            text = stringResource(R.string.backup_undo_card_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("backup_undo_private_storage_notice")
                        )
                        Spacer(modifier = Modifier.height(Spacing12))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing12),
                            verticalArrangement = Arrangement.spacedBy(Spacing8),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = onRequestUndoConfirm,
                                enabled = !uiState.isBusy,
                                shape = CardShape,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("backup_undo_button")
                            ) {
                                Text(text = stringResource(R.string.backup_action_undo_restore))
                            }
                            TextButton(
                                onClick = onClearUndoCopy,
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("backup_clear_undo_button")
                            ) {
                                Text(text = stringResource(R.string.backup_action_clear_undo_copy))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing32))
        }
    }
}

@Composable
private fun RestoreConfirmationDialog(
    summary: BackupSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.backup_confirm_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing4)) {
                Text(
                    text = stringResource(R.string.backup_confirm_dialog_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(Spacing4))
                Text(
                    text = stringResource(R.string.backup_confirm_summary_file, summary.fileName),
                    style = MaterialTheme.typography.bodySmall
                )
                val formattedUtc = remember(summary.createdUtc) {
                    formatIsoInstantForDisplay(summary.createdUtc)
                }
                Text(
                    text = stringResource(R.string.backup_confirm_summary_created, formattedUtc),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(
                        R.string.backup_confirm_summary_version,
                        summary.appVersionName,
                        summary.appVersionCode
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(R.string.backup_confirm_summary_diary, summary.diaryEntriesCount),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(
                        R.string.backup_confirm_summary_workouts,
                        summary.workoutSessionsCount,
                        summary.workoutSetsCount
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(R.string.backup_confirm_summary_routines, summary.routinesCount),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(
                        R.string.backup_confirm_summary_custom_foods,
                        summary.customFoodsCount
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .testTag("backup_restore_confirm_button")
            ) {
                Text(text = stringResource(R.string.backup_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .testTag("backup_restore_cancel_button")
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun progressLabel(progress: BackupProgress): String {
    return when (progress) {
        BackupProgress.CreatingSnapshot -> stringResource(R.string.backup_progress_creating_snapshot)
        is BackupProgress.WritingArchive ->
            stringResource(R.string.backup_progress_writing_archive, progress.percent)
        BackupProgress.ReadingAndValidating -> stringResource(R.string.backup_progress_reading_file)
        BackupProgress.CreatingSafetyCopy -> stringResource(R.string.backup_progress_creating_safety_copy)
        BackupProgress.StagingRestore -> stringResource(R.string.backup_progress_staging_restore)
        BackupProgress.PreparingUndo -> stringResource(R.string.backup_progress_preparing_undo)
    }
}

private fun errorMessageRes(reason: BackupErrorReason): Int {
    return when (reason) {
        BackupErrorReason.INSUFFICIENT_STORAGE -> R.string.backup_error_insufficient_storage
        BackupErrorReason.DATABASE_BUSY -> R.string.backup_error_database_busy
        BackupErrorReason.INVALID_FORMAT -> R.string.backup_error_invalid_format
        BackupErrorReason.WRONG_APP -> R.string.backup_error_wrong_app
        BackupErrorReason.NEWER_VERSION -> R.string.backup_error_newer_version
        BackupErrorReason.CORRUPT_OR_TAMPERED -> R.string.backup_error_corrupt
        BackupErrorReason.IO_ERROR -> R.string.backup_error_io
        BackupErrorReason.SAFETY_MISSING -> R.string.backup_error_safety_missing
    }
}

internal fun formatTimestampForDisplay(epochMs: Long): String? {
    if (epochMs <= 0L) return null
    return runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
    }.getOrNull()
}

private fun formatIsoInstantForDisplay(isoUtc: String): String {
    return runCatching {
        val instant = Instant.parse(isoUtc)
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }.getOrDefault(isoUtc)
}
