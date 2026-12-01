package com.example.diary.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.diary.data.MealType
import com.example.diary.domain.CopyDayRequest
import com.example.diary.domain.CopyMealRequest
import com.example.diary.ui.components.CalorieRingCanvas
import com.example.diary.ui.components.EditEntryDialog
import com.example.foods.data.ImportState
import com.example.foods.domain.ServingCalculator
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.CardStackBreakpoint
import com.example.ui.theme.LocalMacroColors
import com.example.ui.theme.MacroBarHeight
import com.example.ui.theme.MacroColorDotSize
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import androidx.compose.runtime.rememberCoroutineScope
import com.example.savedmeals.ui.SaveMealDialog
import com.example.savedmeals.ui.SavedMealsBottomSheet
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryScreen(
    viewModel: DiaryViewModel,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToWeightLog: () -> Unit = {},
    onNavigateToDayReport: (Long) -> Unit = {},
    onNavigateToFoodDetail: (String) -> Unit = {},
    onAddFoodToMeal: (MealType, Long) -> Unit = { _, _ -> },
    snackbarHostState: SnackbarHostState? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingEntry by remember { mutableStateOf<DiaryEntryUiItem?>(null) }
    var showDayMenu by remember { mutableStateOf(false) }
    var expandedMealMenu by remember { mutableStateOf<MealType?>(null) }
    var copyMealTarget by remember { mutableStateOf<MealType?>(null) }
    var showCopyDayDialog by remember { mutableStateOf(false) }
    var saveMealTarget by remember { mutableStateOf<MealType?>(null) }
    var addSavedMealTarget by remember { mutableStateOf<MealType?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val fallbackSnackbarHostState = remember { SnackbarHostState() }
    val activeSnackbarHostState = snackbarHostState ?: fallbackSnackbarHostState

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is DiaryUiEvent.ShowMessage -> {
                    Toast.makeText(context, context.getString(event.messageResId), Toast.LENGTH_SHORT).show()
                }
                is DiaryUiEvent.ShowCopyResult -> {
                    val message = if (event.source == CopySource.SAVED_MEAL) {
                        when {
                            event.copiedCount == 0 && event.skippedCount > 0 -> {
                                if (event.skippedCount == 1) {
                                    context.getString(R.string.saved_meal_added_skipped_all_single)
                                } else {
                                    context.getString(R.string.saved_meal_added_skipped_all, event.skippedCount)
                                }
                            }
                            event.copiedCount > 0 && event.skippedCount == 0 -> {
                                if (event.copiedCount == 1) {
                                    context.getString(R.string.saved_meal_added_success_single)
                                } else {
                                    context.getString(R.string.saved_meal_added_success, event.copiedCount)
                                }
                            }
                            event.copiedCount == 1 -> {
                                context.getString(R.string.saved_meal_added_with_skips_single_add, event.skippedCount)
                            }
                            else -> {
                                context.getString(R.string.saved_meal_added_with_skips, event.copiedCount, event.skippedCount)
                            }
                        }
                    } else {
                        when {
                            event.copiedCount == 0 && event.skippedCount > 0 -> {
                                if (event.skippedCount == 1) {
                                    context.getString(R.string.copy_snackbar_skipped_all_single)
                                } else {
                                    context.getString(R.string.copy_snackbar_skipped_all, event.skippedCount)
                                }
                            }
                            event.copiedCount > 0 && event.skippedCount == 0 -> {
                                if (event.copiedCount == 1) {
                                    context.getString(R.string.copy_snackbar_success_single)
                                } else {
                                    context.getString(R.string.copy_snackbar_success, event.copiedCount)
                                }
                            }
                            event.copiedCount == 1 && event.skippedCount == 1 -> {
                                context.getString(R.string.copy_snackbar_with_skips_single_both)
                            }
                            event.copiedCount == 1 -> {
                                context.getString(R.string.copy_snackbar_with_skips_single_copy, event.skippedCount)
                            }
                            event.skippedCount == 1 -> {
                                context.getString(R.string.copy_snackbar_with_skips_single_skip, event.copiedCount)
                            }
                            else -> {
                                context.getString(R.string.copy_snackbar_with_skips, event.copiedCount, event.skippedCount)
                            }
                        }
                    }
                    val actionLabel = if (event.canUndo) context.getString(R.string.action_undo) else null
                    activeSnackbarHostState.currentSnackbarData?.dismiss()
                    val result = activeSnackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = actionLabel,
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoCopy()
                    }
                }
            }
        }
    }

    editingEntry?.let { entry ->
        EditEntryDialog(
            entry = entry,
            onDismiss = { editingEntry = null },
            onSaveAmount = { newAmount ->
                viewModel.updateEntryAmount(entry.id, newAmount)
                editingEntry = null
            },
            onDelete = {
                viewModel.deleteEntry(entry.id)
                editingEntry = null
            }
        )
    }

    copyMealTarget?.let { sourceMeal ->
        val entryCount = uiState.meals.firstOrNull { it.mealType == sourceMeal }?.entries?.size ?: 0
        val sourceDate = LocalDate.ofEpochDay(uiState.epochDay)
        CopyMealDialog(
            sourceMeal = sourceMeal,
            sourceDate = sourceDate,
            entryCount = entryCount,
            today = viewModel.currentLocalDate(),
            onDismiss = { copyMealTarget = null },
            onConfirm = { destMeal, destDate ->
                viewModel.copyMeal(
                    CopyMealRequest(
                        sourceMeal = sourceMeal,
                        sourceDate = sourceDate,
                        destMeal = destMeal,
                        destDate = destDate
                    )
                )
                copyMealTarget = null
            }
        )
    }

    if (showCopyDayDialog) {
        val totalDayEntries = uiState.meals.sumOf { it.entries.size }
        val sourceDate = LocalDate.ofEpochDay(uiState.epochDay)
        CopyDayDialog(
            sourceDate = sourceDate,
            entryCount = totalDayEntries,
            today = viewModel.currentLocalDate(),
            onDismiss = { showCopyDayDialog = false },
            onConfirm = { destDate ->
                viewModel.copyDay(
                    CopyDayRequest(
                        sourceDate = sourceDate,
                        destDate = destDate
                    )
                )
                showCopyDayDialog = false
            }
        )
    }

    saveMealTarget?.let { sourceMeal ->
        val entries = uiState.meals.firstOrNull { it.mealType == sourceMeal }?.entries.orEmpty()
        SaveMealDialog(
            entries = entries,
            onDismiss = { saveMealTarget = null },
            onSaved = { savedName ->
                saveMealTarget = null
                coroutineScope.launch {
                    activeSnackbarHostState.currentSnackbarData?.dismiss()
                    activeSnackbarHostState.showSnackbar(
                        message = context.getString(R.string.msg_saved_meal_saved, savedName)
                    )
                }
            }
        )
    }

    addSavedMealTarget?.let { destMeal ->
        SavedMealsBottomSheet(
            onDismiss = { addSavedMealTarget = null },
            onSelectMeal = { items ->
                viewModel.addSavedMealEntries(destMeal, items)
                addSavedMealTarget = null
            }
        )
    }

    uiState.migrationPromptTarget?.let { target ->
        val targetStr = target.roundToInt().toString()
        AlertDialog(
            onDismissRequest = { viewModel.onConfirmEnergyMigration(false) },
            title = {
                Text(
                    text = stringResource(R.string.dialog_update_target_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.dialog_update_target_message, targetStr),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onConfirmEnergyMigration(true) },
                    modifier = Modifier.testTag("dialog_update_button")
                ) {
                    Text(text = stringResource(R.string.action_update))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.onConfirmEnergyMigration(false) },
                    modifier = Modifier.testTag("dialog_keep_current_button")
                ) {
                    Text(text = stringResource(R.string.action_keep_current))
                }
            }
        )
    }

    val currentImportState = importState
    if (currentImportState is ImportState.Importing) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = Spacing32)
            ) {
                val progress = currentImportState.progress
                if (progress != null) {
                    val percent = (progress * 100f).roundToInt()
                    LinearProgressIndicator(
                        progress = { progress },
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Spacing8)
                            .testTag("diary_import_progress_bar")
                    )
                    Spacer(modifier = Modifier.height(Spacing16))
                    Text(
                        text = stringResource(R.string.foods_preparing_database_progress, percent),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("diary_import_progress_text")
                    )
                } else {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Spacing8)
                            .testTag("diary_import_progress_bar")
                    )
                    Spacer(modifier = Modifier.height(Spacing16))
                    Text(
                        text = stringResource(R.string.foods_preparing_database),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("diary_import_progress_text")
                    )
                }
            }
        }
        return
    }

    if (currentImportState is ImportState.Error) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(Spacing16)
            ) {
                Text(
                    text = stringResource(R.string.food_import_error),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("food_import_error_message")
                )
                Spacer(modifier = Modifier.height(Spacing16))
                Button(
                    onClick = viewModel::retryImport,
                    modifier = Modifier.testTag("retry_import_button")
                ) {
                    Text(text = stringResource(R.string.action_retry))
                }
            }
        }
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing16, vertical = Spacing8),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth)
            ) {
                // Row 1: Title, Diary Overflow & Settings Gear Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diary_title_header")
                ) {
                    Text(
                        text = stringResource(R.string.title_diary),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("diary_screen_title")
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val totalDayEntries = uiState.meals.sumOf { it.entries.size }
                        Box {
                            IconButton(
                                onClick = { showDayMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(MinTouchTarget)
                                    .testTag("diary_overflow_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.diary_actions_content_description),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showDayMenu,
                                onDismissRequest = { showDayMenu = false },
                                modifier = Modifier.testTag("diary_overflow_menu")
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(text = stringResource(R.string.action_copy_day))
                                            if (totalDayEntries == 0) {
                                                Text(
                                                    text = stringResource(R.string.copy_day_disabled_empty),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    enabled = totalDayEntries > 0,
                                    onClick = {
                                        showDayMenu = false
                                        showCopyDayDialog = true
                                    },
                                    modifier = Modifier.testTag("menu_item_copy_day")
                                )
                            }
                        }

                        IconButton(
                            onClick = onNavigateToSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(MinTouchTarget)
                                .testTag("settings_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings_gear),
                                contentDescription = stringResource(R.string.title_settings),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

            Spacer(modifier = Modifier.height(Spacing12))

            // Row 2: Date Navigation (Left arrow at left, date centered, right arrow at right)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("date_navigation_header")
            ) {
                IconButton(
                    onClick = viewModel::previousDay,
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("previous_day_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_prev_day),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { viewModel.goToToday() }
                ) {
                    Text(
                        text = uiState.formattedDate,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (uiState.isToday) {
                        Text(
                            text = stringResource(R.string.label_today),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(
                    onClick = viewModel::nextDay,
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("next_day_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.action_next_day),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Profile prompt card (when !profileSaved and not dismissed this session)
            if (uiState.showProfilePromptCard) {
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Spacing16)
                        .testTag("profile_prompt_card")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Text(
                            text = stringResource(R.string.diary_prompt_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(Spacing4))
                        Text(
                            text = stringResource(R.string.diary_prompt_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(Spacing12))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            verticalArrangement = Arrangement.spacedBy(Spacing4),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = onNavigateToProfile,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("enter_details_button")
                            ) {
                                Text(text = stringResource(R.string.action_enter_details))
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = onNavigateToWeightLog,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("diary_prompt_log_weight_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.diary_prompt_action_log_weight),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            TextButton(
                                onClick = viewModel::dismissProfilePromptThisSession,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("not_now_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.action_not_now),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Daily Nutrition Summary Card (Click target for Day Report)
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .let { baseModifier ->
                        val openDayReportDesc = stringResource(R.string.action_open_day_report)
                        baseModifier
                            .clickable(
                                role = Role.Button,
                                onClickLabel = openDayReportDesc
                            ) {
                                onNavigateToDayReport(uiState.epochDay)
                            }
                            .semantics {
                                contentDescription = openDayReportDesc
                            }
                    }
                    .testTag("diary_summary_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val fontScale = LocalDensity.current.fontScale
                        val effectiveBreakpoint = CardStackBreakpoint * maxOf(1f, fontScale)
                        // Note: maxWidth is the card's inner width (after screen padding 16dp and card padding 16dp each side).
                        if (maxWidth < effectiveBreakpoint) {
                            // Stacked layout for narrow widths / small screens
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CalorieRingCanvas(
                                    consumedCalories = uiState.totalCalories,
                                    targetCalories = uiState.calorieTarget,
                                    proteinG = uiState.totalProtein,
                                    carbsG = uiState.totalCarbs,
                                    fatG = uiState.totalFat
                                )

                                Spacer(modifier = Modifier.height(Spacing16))

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(Spacing12),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_protein),
                                        currentG = uiState.totalProtein,
                                        targetG = uiState.proteinTarget,
                                        color = LocalMacroColors.current.protein,
                                        testTag = "protein_progress"
                                    )
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_carbs),
                                        currentG = uiState.totalCarbs,
                                        targetG = uiState.carbsTarget,
                                        color = LocalMacroColors.current.carbs,
                                        testTag = "carbs_progress"
                                    )
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_fat),
                                        currentG = uiState.totalFat,
                                        targetG = uiState.fatTarget,
                                        color = LocalMacroColors.current.fat,
                                        testTag = "fat_progress"
                                    )
                                }
                            }
                        } else {
                            // Side-by-side layout: ring on left, macro blocks on right
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CalorieRingCanvas(
                                    consumedCalories = uiState.totalCalories,
                                    targetCalories = uiState.calorieTarget,
                                    proteinG = uiState.totalProtein,
                                    carbsG = uiState.totalCarbs,
                                    fatG = uiState.totalFat
                                )

                                Spacer(modifier = Modifier.width(Spacing16))

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(Spacing12),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_protein),
                                        currentG = uiState.totalProtein,
                                        targetG = uiState.proteinTarget,
                                        color = LocalMacroColors.current.protein,
                                        testTag = "protein_progress"
                                    )
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_carbs),
                                        currentG = uiState.totalCarbs,
                                        targetG = uiState.carbsTarget,
                                        color = LocalMacroColors.current.carbs,
                                        testTag = "carbs_progress"
                                    )
                                    MacroBlockItem(
                                        label = stringResource(R.string.label_fat),
                                        currentG = uiState.totalFat,
                                        targetG = uiState.fatTarget,
                                        color = LocalMacroColors.current.fat,
                                        testTag = "fat_progress"
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing12))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(Spacing8))

                    // Trailing discoverable row for Day Report
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().testTag("day_report_cta_row")
                    ) {
                        Text(
                            text = stringResource(R.string.action_full_day_report),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.rotate(-90f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing24))

            // 4 Meal Sections (Breakfast, Lunch, Dinner, Snacks)
            uiState.meals.forEach { mealSection ->
                val mealTitle = stringResource(mealSection.mealType.labelRes)
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Spacing16)
                        .testTag("meal_section_${mealSection.mealType.name.lowercase()}")
                ) {
                    Column(modifier = Modifier.padding(Spacing16)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = mealTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(Spacing8))
                            Text(
                                text = stringResource(R.string.format_meal_calories, String.format(Locale.US, "%.0f", mealSection.totalCaloriesKcal)),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            val mealHasEntries = mealSection.entries.isNotEmpty()
                            val mealTagSuffix = mealSection.mealType.name.lowercase()
                            Box {
                                IconButton(
                                    onClick = { expandedMealMenu = mealSection.mealType },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(MinTouchTarget)
                                        .testTag("meal_actions_$mealTagSuffix")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = stringResource(R.string.meal_actions_content_description),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DropdownMenu(
                                    expanded = expandedMealMenu == mealSection.mealType,
                                    onDismissRequest = { expandedMealMenu = null },
                                    modifier = Modifier.testTag("meal_menu_$mealTagSuffix")
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(text = stringResource(R.string.action_copy_meal))
                                                if (!mealHasEntries) {
                                                    Text(
                                                        text = stringResource(R.string.copy_meal_disabled_empty),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        },
                                        enabled = mealHasEntries,
                                        onClick = {
                                            expandedMealMenu = null
                                            copyMealTarget = mealSection.mealType
                                        },
                                        modifier = Modifier.testTag("menu_item_copy_meal_$mealTagSuffix")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(text = stringResource(R.string.action_save_as_meal))
                                                if (!mealHasEntries) {
                                                    Text(
                                                        text = stringResource(R.string.save_meal_disabled_empty),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        },
                                        enabled = mealHasEntries,
                                        onClick = {
                                            expandedMealMenu = null
                                            saveMealTarget = mealSection.mealType
                                        },
                                        modifier = Modifier.testTag("menu_item_save_meal_$mealTagSuffix")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(text = stringResource(R.string.action_add_saved_meal))
                                        },
                                        onClick = {
                                            expandedMealMenu = null
                                            addSavedMealTarget = mealSection.mealType
                                        },
                                        modifier = Modifier.testTag("menu_item_add_saved_meal_$mealTagSuffix")
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(Spacing8))

                        if (mealSection.entries.isEmpty()) {
                            Text(
                                text = stringResource(R.string.empty_meal),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = Spacing8)
                            )
                        } else {
                            mealSection.entries.forEach { entry ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.onEntryClicked(entry) {
                                                editingEntry = entry
                                            }
                                        }
                                        .padding(vertical = Spacing8)
                                        .testTag("diary_entry_${entry.id}")
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.foodName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.format_serving_detail,
                                                ServingCalculator.formatForDisplay("amount", entry.servingAmount),
                                                entry.servingLabel,
                                                ServingCalculator.formatGramsDisplay(entry.grams)
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(Spacing8))

                                    val caloriesText = if (entry.displayCalories == "–") {
                                        "–"
                                    } else {
                                        stringResource(R.string.format_kcal, entry.displayCalories)
                                    }
                                    Text(
                                        text = caloriesText,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(Spacing4))

                        TextButton(
                            onClick = { onAddFoodToMeal(mealSection.mealType, uiState.epochDay) },
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("add_food_${mealSection.mealType.name.lowercase()}")
                        ) {
                            Text(
                                text = stringResource(R.string.action_add_food_meal),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing32))
        }
    }

        if (snackbarHostState == null) {
            SnackbarHost(
                hostState = activeSnackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .testTag("diary_snackbar_host")
            )
        }
    }
}

@Composable
private fun MacroBlockItem(
    label: String,
    currentG: Double,
    targetG: Double,
    color: Color,
    testTag: String
) {
    val fraction = if (targetG > 0.0) (currentG / targetG).coerceIn(0.0, 1.0).toFloat() else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(MacroColorDotSize)
                        .background(color = color, shape = CircleShape)
                )
                Spacer(modifier = Modifier.width(Spacing8))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(
                    R.string.format_macro_ratio,
                    String.format(Locale.US, "%.0f", currentG),
                    String.format(Locale.US, "%.0f", targetG)
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(Spacing4))
        // Rounded track (calorieTrack color, 8 dp high) and rounded fill without end-of-track dots
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MacroBarHeight)
                .background(
                    color = LocalMacroColors.current.calorieTrack,
                    shape = CircleShape
                )
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(
                            color = color,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}
