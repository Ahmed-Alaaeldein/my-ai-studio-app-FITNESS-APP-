package com.example.export.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.export.domain.ExportDatasetType
import com.example.export.domain.ExportDatePreset
import com.example.export.domain.ExportOutcome
import com.example.export.domain.localDateToUtcMillis
import com.example.export.domain.utcMillisToLocalDate
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing6
import com.example.ui.theme.Spacing8
import java.time.LocalDate

private enum class ExportDatePickerTarget {
    START,
    END
}

@Composable
fun ExportScreen(
    viewModel: ExportViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: suspend (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val createCsvDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        viewModel.onDocumentCreated(uri)
    }

    val createPdfDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        viewModel.onDocumentCreated(uri)
    }

    LaunchedEffect(uiState.lastOutcome) {
        when (val outcome = uiState.lastOutcome) {
            is ExportOutcome.Success -> {
                val message = if (outcome.datasetType.isPdf) {
                    if (outcome.exportedRows == 1) {
                        context.getString(R.string.export_pdf_status_success_single, outcome.fileName)
                    } else {
                        context.getString(
                            R.string.export_pdf_status_success,
                            outcome.fileName,
                            outcome.exportedRows
                        )
                    }
                } else {
                    context.getString(
                        R.string.export_status_success,
                        outcome.fileName,
                        outcome.exportedRows
                    )
                }
                onShowMessage(message)
            }
            is ExportOutcome.Cancelled -> {
                val resId = if (outcome.cleanedUpPartialFile) {
                    R.string.export_status_cancelled
                } else {
                    R.string.export_status_cancelled_partial
                }
                onShowMessage(context.getString(resId, outcome.fileName))
            }
            is ExportOutcome.Failure -> {
                val resId = if (outcome.cleanedUpPartialFile) {
                    R.string.export_status_failure
                } else {
                    R.string.export_status_failure_partial
                }
                onShowMessage(context.getString(resId, outcome.fileName))
            }
            ExportOutcome.Idle -> Unit
        }
    }

    ExportScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSelectPreset = viewModel::selectPreset,
        onCustomStartSelected = viewModel::setCustomStartDate,
        onCustomEndSelected = viewModel::setCustomEndDate,
        onIncludeEmptyDaysChanged = viewModel::setIncludeEmptyDays,
        onExportClick = { datasetType ->
            val request = viewModel.prepareExport(datasetType)
            if (request != null) {
                if (datasetType.isPdf) {
                    createPdfDocumentLauncher.launch(request.suggestedFileName)
                } else {
                    createCsvDocumentLauncher.launch(request.suggestedFileName)
                }
            }
        },
        onCancelExport = viewModel::cancelExport,
        onDismissOutcome = viewModel::dismissOutcome,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreenContent(
    uiState: ExportUiState,
    onNavigateBack: () -> Unit,
    onSelectPreset: (ExportDatePreset) -> Unit,
    onCustomStartSelected: (LocalDate) -> Unit,
    onCustomEndSelected: (LocalDate) -> Unit,
    onIncludeEmptyDaysChanged: (Boolean) -> Unit,
    onExportClick: (ExportDatasetType) -> Unit,
    onCancelExport: () -> Unit,
    onDismissOutcome: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pickerTarget by rememberSaveable { mutableStateOf<ExportDatePickerTarget?>(null) }
    var showExitConfirmDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = uiState.isExporting) {
        showExitConfirmDialog = true
    }

    LaunchedEffect(uiState.isExporting) {
        if (!uiState.isExporting) {
            showExitConfirmDialog = false
        }
    }

    if (showExitConfirmDialog && uiState.isExporting) {
        ExportExitConfirmDialog(
            onDismiss = { showExitConfirmDialog = false },
            onConfirmStop = {
                showExitConfirmDialog = false
                onCancelExport()
                onNavigateBack()
            }
        )
    }

    pickerTarget?.let { target ->
        val initialDate = if (target == ExportDatePickerTarget.START) {
            uiState.customStartDate
        } else {
            uiState.customEndDate
        }
        val titleText = if (target == ExportDatePickerTarget.START) {
            stringResource(R.string.export_picker_start_title)
        } else {
            stringResource(R.string.export_picker_end_title)
        }
        ExportUtcDatePickerDialog(
            title = titleText,
            initialDate = initialDate,
            onDismiss = { pickerTarget = null },
            onConfirm = { picked ->
                if (target == ExportDatePickerTarget.START) {
                    onCustomStartSelected(picked)
                } else {
                    onCustomEndSelected(picked)
                }
                pickerTarget = null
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
                .testTag("export_screen")
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = {
                        if (uiState.isExporting) {
                            showExitConfirmDialog = true
                        } else {
                            onNavigateBack()
                        }
                    },
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("export_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(Spacing8))

                Text(
                    text = stringResource(R.string.title_export_data),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Date range selection card
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_date_range_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.export_section_date_range),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        verticalArrangement = Arrangement.spacedBy(Spacing4),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PresetChip(
                            label = stringResource(R.string.export_preset_today),
                            selected = uiState.selectedPreset == ExportDatePreset.TODAY,
                            onClick = { onSelectPreset(ExportDatePreset.TODAY) },
                            testTag = "export_preset_today"
                        )
                        PresetChip(
                            label = stringResource(R.string.export_preset_last_7_days),
                            selected = uiState.selectedPreset == ExportDatePreset.LAST_7_DAYS,
                            onClick = { onSelectPreset(ExportDatePreset.LAST_7_DAYS) },
                            testTag = "export_preset_last_7_days"
                        )
                        PresetChip(
                            label = stringResource(R.string.export_preset_last_30_days),
                            selected = uiState.selectedPreset == ExportDatePreset.LAST_30_DAYS,
                            onClick = { onSelectPreset(ExportDatePreset.LAST_30_DAYS) },
                            testTag = "export_preset_last_30_days"
                        )
                        PresetChip(
                            label = stringResource(R.string.export_preset_all_time),
                            selected = uiState.selectedPreset == ExportDatePreset.ALL_TIME,
                            onClick = { onSelectPreset(ExportDatePreset.ALL_TIME) },
                            testTag = "export_preset_all_time"
                        )
                        PresetChip(
                            label = stringResource(R.string.export_preset_custom),
                            selected = uiState.selectedPreset == ExportDatePreset.CUSTOM,
                            onClick = { onSelectPreset(ExportDatePreset.CUSTOM) },
                            testTag = "export_preset_custom"
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    val rangeText = if (uiState.effectiveRange.startDate == uiState.effectiveRange.endDate) {
                        stringResource(
                            R.string.export_resolved_single_day,
                            uiState.effectiveRange.startDate.toString()
                        )
                    } else {
                        stringResource(
                            R.string.export_resolved_range,
                            uiState.effectiveRange.startDate.toString(),
                            uiState.effectiveRange.endDate.toString()
                        )
                    }
                    Text(
                        text = rangeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("export_resolved_range_text")
                    )

                    if (uiState.selectedPreset == ExportDatePreset.CUSTOM) {
                        Spacer(modifier = Modifier.height(Spacing12))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            verticalArrangement = Arrangement.spacedBy(Spacing8),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { pickerTarget = ExportDatePickerTarget.START },
                                shape = CardShape,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("export_custom_start_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Text(
                                    text = stringResource(
                                        R.string.export_custom_start_label,
                                        uiState.customStartDate.toString()
                                    )
                                )
                            }

                            OutlinedButton(
                                onClick = { pickerTarget = ExportDatePickerTarget.END },
                                shape = CardShape,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("export_custom_end_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Text(
                                    text = stringResource(
                                        R.string.export_custom_end_label,
                                        uiState.customEndDate.toString()
                                    )
                                )
                            }
                        }

                        if (uiState.isCustomRangeInvalid) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            Text(
                                text = stringResource(R.string.export_error_invalid_range),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("export_invalid_range_error")
                            )
                        }
                    }
                }
            }

            // Progress banner when exporting
            uiState.activeProgress?.let { progress ->
                Spacer(modifier = Modifier.height(Spacing16))
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_progress_card")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Text(
                            text = stringResource(R.string.export_progress_title, progress.fileName),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.height(Spacing8))
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_progress_bar")
                        )
                        Spacer(modifier = Modifier.height(Spacing8))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val countText = if (progress.totalEstimatedRows > 0) {
                                val progressResId = if (progress.datasetType.isPdf) {
                                    R.string.export_pdf_progress_pages
                                } else {
                                    R.string.export_progress_rows
                                }
                                stringResource(
                                    progressResId,
                                    progress.processedRows,
                                    progress.totalEstimatedRows
                                )
                            } else {
                                stringResource(R.string.export_progress_preparing)
                            }
                            Text(
                                text = countText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(Spacing8))
                            OutlinedButton(
                                onClick = onCancelExport,
                                shape = CardShape,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("export_cancel_button")
                            ) {
                                Text(text = stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
            }

            // Outcome status banner
            if (uiState.lastOutcome !is ExportOutcome.Idle) {
                Spacer(modifier = Modifier.height(Spacing16))
                ExportOutcomeCard(
                    outcome = uiState.lastOutcome,
                    onDismiss = onDismissOutcome
                )
            }

            // Empty range notice when neither dataset has logs in range
            val hasAnyData = uiState.availability.hasNutritionEntries || uiState.availability.hasWorkoutSessions
            if (!uiState.availability.isLoading && !uiState.isCustomRangeInvalid && !hasAnyData) {
                Spacer(modifier = Modifier.height(Spacing16))
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_empty_range_notice")
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        modifier = Modifier.padding(Spacing16)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.export_empty_range_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.export_empty_range_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Nutrition export card
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_nutrition_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.export_section_nutrition),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing4))

                    val nutritionCountText = if (uiState.availability.nutritionEntryCount > 0) {
                        stringResource(
                            R.string.export_nutrition_count,
                            uiState.availability.nutritionEntryCount
                        )
                    } else {
                        stringResource(R.string.export_nutrition_empty)
                    }
                    Text(
                        text = nutritionCountText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("export_nutrition_count_text")
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    Button(
                        onClick = { onExportClick(ExportDatasetType.NUTRITION_ENTRIES) },
                        enabled = uiState.canExport(ExportDatasetType.NUTRITION_ENTRIES),
                        shape = CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_nutrition_entries_button")
                    ) {
                        Text(text = stringResource(R.string.export_action_nutrition_entries))
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    OutlinedButton(
                        onClick = { onExportClick(ExportDatasetType.NUTRITION_DAILY_TOTALS) },
                        enabled = uiState.canExport(ExportDatasetType.NUTRITION_DAILY_TOTALS),
                        shape = CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_nutrition_daily_totals_button")
                    ) {
                        Text(text = stringResource(R.string.export_action_nutrition_daily_totals))
                    }

                    Spacer(modifier = Modifier.height(Spacing12))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .clickable {
                                onIncludeEmptyDaysChanged(!uiState.includeEmptyDays)
                            }
                            .padding(vertical = Spacing4)
                            .testTag("export_include_empty_days_row")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.export_include_empty_days_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.export_include_empty_days_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.includeEmptyDays,
                            onCheckedChange = onIncludeEmptyDaysChanged,
                            colors = appSwitchColors(),
                            thumbContent = appSwitchThumbContent(uiState.includeEmptyDays),
                            modifier = Modifier.testTag("export_include_empty_days_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    Text(
                        text = stringResource(R.string.export_f2_targets_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("export_targets_note")
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Workouts export card
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_workouts_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.export_section_workouts),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing4))

                    val workoutsCountText = if (uiState.availability.workoutSessionCount > 0) {
                        stringResource(
                            R.string.export_workouts_count,
                            uiState.availability.workoutSessionCount,
                            uiState.availability.workoutSetCount
                        )
                    } else {
                        stringResource(R.string.export_workouts_empty)
                    }
                    Text(
                        text = workoutsCountText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("export_workouts_count_text")
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    Button(
                        onClick = { onExportClick(ExportDatasetType.WORKOUT_SESSIONS) },
                        enabled = uiState.canExport(ExportDatasetType.WORKOUT_SESSIONS),
                        shape = CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_workout_sessions_button")
                    ) {
                        Text(text = stringResource(R.string.export_action_workout_sessions))
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    OutlinedButton(
                        onClick = { onExportClick(ExportDatasetType.WORKOUT_SETS) },
                        enabled = uiState.canExport(ExportDatasetType.WORKOUT_SETS),
                        shape = CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_workout_sets_button")
                    ) {
                        Text(text = stringResource(R.string.export_action_workout_sets))
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Printable PDF report card
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_pdf_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.export_section_pdf),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing4))

                    val pdfSubtitle = if (!uiState.availability.hasNutritionEntries && !uiState.availability.hasWorkoutSessions && !uiState.availability.isLoading) {
                        stringResource(R.string.export_pdf_empty_hint)
                    } else {
                        stringResource(R.string.export_pdf_description)
                    }
                    Text(
                        text = pdfSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("export_pdf_hint_text")
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    Button(
                        onClick = { onExportClick(ExportDatasetType.PRINTABLE_PDF_REPORT) },
                        enabled = uiState.canExport(ExportDatasetType.PRINTABLE_PDF_REPORT),
                        shape = CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_pdf_button")
                    ) {
                        Text(text = stringResource(R.string.export_action_create_pdf))
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing32))
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .testTag(testTag)
    )
}

@Composable
private fun ExportOutcomeCard(
    outcome: ExportOutcome,
    onDismiss: () -> Unit
) {
    val isError = outcome is ExportOutcome.Failure
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("export_outcome_banner")
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(Spacing16)
        ) {
            if (isError) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = contentColor
                )
                Spacer(modifier = Modifier.width(Spacing12))
            }
            Column(modifier = Modifier.weight(1f)) {
                when (outcome) {
                    is ExportOutcome.Success -> {
                        val successText = if (outcome.datasetType.isPdf) {
                            if (outcome.exportedRows == 1) {
                                stringResource(
                                    R.string.export_pdf_status_success_single,
                                    outcome.fileName
                                )
                            } else {
                                stringResource(
                                    R.string.export_pdf_status_success,
                                    outcome.fileName,
                                    outcome.exportedRows
                                )
                            }
                        } else {
                            stringResource(
                                R.string.export_status_success,
                                outcome.fileName,
                                outcome.exportedRows
                            )
                        }
                        Text(
                            text = successText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor
                        )
                        if (outcome.missingFoodEntriesCount > 0) {
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(
                                    R.string.export_status_missing_foods,
                                    outcome.missingFoodEntriesCount
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = contentColor,
                                modifier = Modifier.testTag("export_missing_foods_note")
                            )
                        }
                    }
                    is ExportOutcome.Cancelled -> {
                        val resId = if (outcome.cleanedUpPartialFile) {
                            R.string.export_status_cancelled
                        } else {
                            R.string.export_status_cancelled_partial
                        }
                        Text(
                            text = stringResource(resId, outcome.fileName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor
                        )
                    }
                    is ExportOutcome.Failure -> {
                        val resId = if (outcome.cleanedUpPartialFile) {
                            R.string.export_status_failure
                        } else {
                            R.string.export_status_failure_partial
                        }
                        Text(
                            text = stringResource(resId, outcome.fileName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor
                        )
                    }
                    ExportOutcome.Idle -> Unit
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(MinTouchTarget)
                    .testTag("export_dismiss_outcome_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.export_content_desc_dismiss_status),
                    tint = contentColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportUtcDatePickerDialog(
    title: String,
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = localDateToUtcMillis(initialDate)
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = CardShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = Spacing6,
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .padding(Spacing16)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("export_date_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing12)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing4)
                )
                DatePicker(
                    state = datePickerState,
                    title = null,
                    headline = null,
                    showModeToggle = false
                )
                Spacer(modifier = Modifier.height(Spacing8))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_date_picker_cancel")
                    ) {
                        Text(text = stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(Spacing8))
                    Button(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { millis ->
                                onConfirm(utcMillisToLocalDate(millis))
                            }
                        },
                        enabled = datePickerState.selectedDateMillis != null,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_date_picker_confirm")
                    ) {
                        Text(text = stringResource(R.string.export_action_ok))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportExitConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmStop: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = CardShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = Spacing6,
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .padding(Spacing16)
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag("export_exit_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing16)
            ) {
                Text(
                    text = stringResource(R.string.export_exit_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = Spacing8)
                )
                Text(
                    text = stringResource(R.string.export_exit_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(Spacing16))
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_exit_dialog_continue")
                    ) {
                        Text(text = stringResource(R.string.export_exit_dialog_continue))
                    }
                    Spacer(modifier = Modifier.width(Spacing8))
                    Button(
                        onClick = onConfirmStop,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("export_exit_dialog_stop")
                    ) {
                        Text(text = stringResource(R.string.export_exit_dialog_stop))
                    }
                }
            }
        }
    }
}
