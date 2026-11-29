package com.example.weight.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing6
import com.example.ui.theme.Spacing8
import com.example.weight.data.WeightEntryEntity
import com.example.weight.domain.ProfileWeightPrompt
import com.example.weight.domain.WeightChartRange
import com.example.weight.domain.WeightFormatter
import com.example.weight.domain.WeightInputError
import com.example.weight.domain.WeightValidator
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightLogScreen(
    viewModel: WeightLogViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val dateFormatter = remember(Locale.getDefault()) {
        DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault())
    }
    val historyDateFormatter = remember(Locale.getDefault()) {
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is WeightLogEvent.Saved -> {
                    val dateStr = LocalDate.ofEpochDay(event.epochDay).format(historyDateFormatter)
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = context.getString(R.string.weight_snackbar_saved, dateStr),
                        duration = SnackbarDuration.Short
                    )
                }
                is WeightLogEvent.Updated -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = context.getString(R.string.weight_snackbar_updated),
                        duration = SnackbarDuration.Short
                    )
                }
                is WeightLogEvent.Deleted -> {
                    val dateStr = LocalDate.ofEpochDay(event.entry.date).format(historyDateFormatter)
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.weight_snackbar_deleted, dateStr),
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoDelete(event.entry)
                    }
                }
                is WeightLogEvent.Restored -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = context.getString(R.string.weight_snackbar_restored),
                        duration = SnackbarDuration.Short
                    )
                }
            }
        }
    }

    if (showDatePicker && !uiState.isEditing) {
        WeightUtcDatePickerDialog(
            initialDate = LocalDate.ofEpochDay(uiState.selectedEpochDay),
            todayEpochDay = uiState.todayEpochDay,
            onDismiss = { showDatePicker = false },
            onConfirm = { pickedDate ->
                viewModel.onDateSelected(pickedDate.toEpochDay())
                showDatePicker = false
            }
        )
    }

    uiState.profilePrompt?.let { prompt ->
        ProfileWeightLinkDialog(
            prompt = prompt,
            weightUnit = uiState.weightUnit,
            onConfirm = viewModel::confirmProfileWeightUpdate,
            onDismiss = viewModel::dismissProfileWeightPrompt
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("weight_log_screen"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_weight_log),
                        modifier = Modifier.testTag("weight_log_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weight_log_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing12),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth)
                    .padding(horizontal = Spacing16, vertical = Spacing12)
                    .testTag("weight_log_list")
            ) {
                item(key = "form_card") {
                    WeightEntryFormCard(
                        uiState = uiState,
                        dateFormatter = dateFormatter,
                        onWeightChange = viewModel::onWeightInputChanged,
                        onOpenDatePicker = { showDatePicker = true },
                        onNoteChange = viewModel::onNoteInputChanged,
                        onSave = viewModel::saveEntry,
                        onCancelEdit = viewModel::cancelEditing
                    )
                }

                item(key = "trend_chart_card") {
                    WeightTrendCard(
                        uiState = uiState,
                        onRangeSelected = viewModel::onRangeSelected
                    )
                }

                item(key = "history_header") {
                    Text(
                        text = stringResource(R.string.weight_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .padding(top = Spacing4)
                            .testTag("weight_history_title")
                    )
                }

                if (uiState.historyEntries.isEmpty()) {
                    item(key = "history_empty") {
                        Card(
                            shape = CardShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ),
                            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("weight_history_empty")
                        ) {
                            Text(
                                text = stringResource(R.string.weight_history_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(Spacing16)
                            )
                        }
                    }
                } else {
                    items(
                        items = uiState.historyEntries,
                        key = { it.id }
                    ) { entry ->
                        WeightHistoryItemCard(
                            entry = entry,
                            todayEpochDay = uiState.todayEpochDay,
                            weightUnit = uiState.weightUnit,
                            dateFormatter = historyDateFormatter,
                            onEdit = { viewModel.startEditing(entry) },
                            onDelete = { viewModel.deleteEntry(entry) }
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(Spacing16))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeightEntryFormCard(
    uiState: WeightLogUiState,
    dateFormatter: DateTimeFormatter,
    onWeightChange: (String) -> Unit,
    onOpenDatePicker: () -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancelEdit: () -> Unit
) {
    val unitLabel = stringResource(
        if (uiState.weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )
    val selectedDateStr = LocalDate.ofEpochDay(uiState.selectedEpochDay).format(dateFormatter)

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weight_entry_form_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing12),
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16)
        ) {
            Text(
                text = stringResource(
                    if (uiState.isEditing) R.string.weight_log_form_edit_title
                    else R.string.weight_log_form_add_title
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("weight_form_title")
            )

            if (uiState.isEditing) {
                Text(
                    text = stringResource(R.string.weight_log_edit_date_note, selectedDateStr),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("weight_edit_date_note")
                )
            }

            OutlinedTextField(
                value = uiState.weightInput,
                onValueChange = onWeightChange,
                label = { Text(stringResource(R.string.weight_log_input_label, unitLabel)) },
                placeholder = { Text(stringResource(R.string.weight_log_input_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = uiState.weightError != null,
                supportingText = uiState.weightError?.let { error ->
                    {
                        val msg = when (error) {
                            WeightInputError.EMPTY -> stringResource(R.string.weight_error_empty)
                            WeightInputError.INVALID_NUMBER -> stringResource(R.string.weight_error_invalid_number)
                            WeightInputError.OUT_OF_RANGE -> stringResource(
                                R.string.weight_error_out_of_range,
                                WeightFormatter.formatMinBound(uiState.weightUnit),
                                WeightFormatter.formatMaxBound(uiState.weightUnit),
                                unitLabel
                            )
                            WeightInputError.FUTURE_DATE -> stringResource(R.string.weight_error_future_date)
                        }
                        Text(text = msg, modifier = Modifier.testTag("weight_input_error"))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weight_input_field")
            )

            Column(verticalArrangement = Arrangement.spacedBy(Spacing4)) {
                Text(
                    text = stringResource(R.string.weight_log_date_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenDatePicker,
                    enabled = !uiState.isEditing,
                    shape = CardShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTarget)
                        .testTag("weight_date_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = null
                        )
                        Text(text = selectedDateStr)
                    }
                }
                if (uiState.dateError == WeightInputError.FUTURE_DATE) {
                    Text(
                        text = stringResource(R.string.weight_error_future_date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("weight_date_error")
                    )
                }
            }

            OutlinedTextField(
                value = uiState.noteInput,
                onValueChange = onNoteChange,
                label = { Text(stringResource(R.string.weight_log_note_label)) },
                placeholder = { Text(stringResource(R.string.weight_log_note_hint)) },
                singleLine = true,
                supportingText = {
                    Text(
                        text = stringResource(
                            R.string.weight_log_note_counter,
                            uiState.noteInput.length,
                            WeightValidator.MAX_NOTE_LENGTH
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weight_note_field")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing8),
                verticalArrangement = Arrangement.spacedBy(Spacing8),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onSave,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("weight_save_button")
                ) {
                    Text(
                        text = stringResource(
                            if (uiState.isEditing) R.string.weight_action_update
                            else R.string.weight_action_save
                        )
                    )
                }
                if (uiState.isEditing) {
                    OutlinedButton(
                        onClick = onCancelEdit,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("weight_cancel_edit_button")
                    ) {
                        Text(text = stringResource(R.string.weight_action_cancel_edit))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeightTrendCard(
    uiState: WeightLogUiState,
    onRangeSelected: (WeightChartRange) -> Unit
) {
    val unitLabel = stringResource(
        if (uiState.weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weight_trend_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing12),
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(Spacing8),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.weight_chart_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    WeightChartRange.entries.forEach { range ->
                        val labelRes = when (range) {
                            WeightChartRange.DAYS_30 -> R.string.weight_chart_range_30d
                            WeightChartRange.DAYS_90 -> R.string.weight_chart_range_90d
                            WeightChartRange.ALL -> R.string.weight_chart_range_all
                        }
                        FilterChip(
                            selected = uiState.selectedRange == range,
                            onClick = { onRangeSelected(range) },
                            label = { Text(text = stringResource(labelRes)) },
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("weight_range_${range.name.lowercase()}")
                        )
                    }
                }
            }

            WeightTrendChart(
                points = uiState.visibleChartPoints,
                scale = uiState.chartScale,
                range = uiState.selectedRange,
                weightUnit = uiState.weightUnit
            )

            uiState.chartSummary?.let { summary ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weight_chart_summary")
                ) {
                    Text(
                        text = stringResource(
                            R.string.weight_chart_summary_start,
                            WeightFormatter.formatWeightNumber(summary.startRawKg, uiState.weightUnit),
                            unitLabel
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.weight_chart_summary_current,
                            WeightFormatter.formatWeightNumber(summary.currentRawKg, uiState.weightUnit),
                            unitLabel
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.weight_chart_summary_change,
                            WeightFormatter.formatSignedDeltaNumber(summary.changeKg, uiState.weightUnit),
                            unitLabel
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    summary.weeklyRateKg?.let { rateKg ->
                        Text(
                            text = stringResource(
                                R.string.weight_chart_summary_rate,
                                WeightFormatter.formatSignedDeltaNumber(rateKg, uiState.weightUnit),
                                unitLabel
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("weight_chart_weekly_rate")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeightHistoryItemCard(
    entry: WeightEntryEntity,
    todayEpochDay: Long,
    weightUnit: WeightUnit,
    dateFormatter: DateTimeFormatter,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val unitLabel = stringResource(
        if (weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )
    val weightStr = WeightFormatter.formatWeightNumber(entry.weightKg, weightUnit)
    val dateStr = formatRelativeWeightDate(entry.date, todayEpochDay, dateFormatter)

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weight_history_item_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing16, end = Spacing8, top = Spacing8, bottom = Spacing8)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing4),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.progress_weight_latest_format, weightStr, unitLabel),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!entry.note.isNullOrBlank()) {
                    Text(
                        text = entry.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(MinTouchTarget)
                        .testTag("weight_edit_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.weight_action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(MinTouchTarget)
                        .testTag("weight_delete_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.weight_action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileWeightLinkDialog(
    prompt: ProfileWeightPrompt,
    weightUnit: WeightUnit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val unitLabel = stringResource(
        if (weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )
    val weightStr = WeightFormatter.formatWeightNumber(prompt.newWeightKg, weightUnit)

    val titleRes = if (prompt.isInitialSave) {
        R.string.weight_dialog_profile_title_initial
    } else {
        R.string.weight_dialog_profile_title
    }
    val bodyText = when {
        prompt.isInitialSave && prompt.showKcalLine && prompt.calculatedNewTargetKcal != null ->
            stringResource(
                R.string.weight_dialog_profile_save_kcal,
                weightStr,
                unitLabel,
                prompt.calculatedNewTargetKcal
            )
        prompt.isInitialSave ->
            stringResource(
                R.string.weight_dialog_profile_save_only,
                weightStr,
                unitLabel
            )
        prompt.showKcalLine && prompt.storedTargetKcal != null && prompt.calculatedNewTargetKcal != null ->
            stringResource(
                R.string.weight_dialog_profile_update_kcal,
                weightStr,
                unitLabel,
                prompt.storedTargetKcal,
                prompt.calculatedNewTargetKcal
            )
        else ->
            stringResource(
                R.string.weight_dialog_profile_update_only,
                weightStr,
                unitLabel
            )
    }
    val confirmRes = if (prompt.isInitialSave) {
        R.string.weight_dialog_profile_confirm_save
    } else {
        R.string.weight_dialog_profile_confirm_update
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("weight_profile_link_dialog"),
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("weight_profile_dialog_message")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .testTag("weight_profile_confirm_button")
            ) {
                Text(text = stringResource(confirmRes))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .testTag("weight_profile_dismiss_button")
            ) {
                Text(text = stringResource(R.string.weight_dialog_profile_dismiss))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeightUtcDatePickerDialog(
    initialDate: LocalDate,
    todayEpochDay: Long,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val initialUtcMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val selectableDates = remember(todayEpochDay) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val pickedDay = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                return pickedDay <= todayEpochDay
            }
        }
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMillis,
        selectableDates = selectableDates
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
                .testTag("weight_date_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing12)
            ) {
                Text(
                    text = stringResource(R.string.date_picker_select_date),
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
                            .testTag("weight_date_picker_cancel")
                    ) {
                        Text(text = stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(Spacing8))
                    Button(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { millis ->
                                val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                onConfirm(picked)
                            }
                        },
                        enabled = datePickerState.selectedDateMillis != null,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("weight_date_picker_confirm")
                    ) {
                        Text(text = stringResource(R.string.export_action_ok))
                    }
                }
            }
        }
    }
}
