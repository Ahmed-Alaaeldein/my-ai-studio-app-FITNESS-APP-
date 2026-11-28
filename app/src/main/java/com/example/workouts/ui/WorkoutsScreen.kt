package com.example.workouts.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.bodymap.BodyMapFigure
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dFacingRule
import com.example.muscle3d.domain.Muscle3dStyleResolver
import com.example.muscle3d.domain.SubmuscleDropdownSection
import com.example.muscle3d.domain.SubmuscleGroup
import com.example.muscle3d.ui.FilamentMuscleViewportFactory
import com.example.muscle3d.ui.Muscle3dRenderMode
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.muscle3d.ui.ResumedOnly3dViewportHost
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.ui.COMPACT_HEIGHT_BREAKPOINT
import com.example.ui.WORKOUTS_TWO_PANE_GAP
import com.example.ui.WORKOUTS_TWO_PANE_LEFT_FRACTION
import com.example.ui.WORKOUTS_TWO_PANE_RIGHT_FRACTION
import com.example.ui.computeWorkoutsLandscapeViewportHeight
import com.example.ui.isLandscapeCompactWindow
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workouts.data.ExerciseListItem
import com.example.workouts.domain.FilterKind
import com.example.workouts.domain.buildFilterButtonState
import com.example.workouts.domain.buildMediaAssetPath
import com.example.workouts.domain.toDisplayExerciseName
import com.example.workouts.domain.toDisplayLabel
import com.example.workouts.ui.bodymap.Muscle3dFallbackErrorLine
import com.example.workouts.ui.bodymap.Muscle3dLayerPeelRow
import com.example.workouts.ui.bodymap.Muscle3dRegionVisibilityControls
import com.example.workouts.ui.bodymap.MuscleMapModeSwitch
import com.example.workouts.ui.bodymap.computeMuscle3dStylePalette
import com.example.workouts.ui.bodymap.computeMuscle3dViewportHeight

@Composable
fun WorkoutsScreen(
    viewModel: WorkoutsViewModel,
    onExerciseClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToWorkout: () -> Unit = {},
    onTabSelected: (com.example.settings.data.WorkoutsTabMode) -> Unit = {},
    pickDate: Long? = null,
    pickRoutineId: Long? = null,
    onExercisePicked: ((key: String, name: String) -> Unit)? = null,
    viewportFactory: Muscle3dViewportFactory = FilamentMuscleViewportFactory
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val thumbnailCache = remember { ThumbnailCache() }
    val isPickMode = pickDate != null || pickRoutineId != null
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        viewModel.setScreenVisible(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setScreenVisible(true)
                Lifecycle.Event.ON_STOP -> viewModel.setScreenVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setScreenVisible(false)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val fontScale = LocalDensity.current.fontScale
        val isCompactHeight = maxHeight < COMPACT_HEIGHT_BREAKPOINT
        val isTwoPaneLandscape = isLandscapeCompactWindow(maxWidth, maxHeight)
        val screenPenalty = (560.dp - maxHeight).coerceAtLeast(0.dp)
        val fontPenalty = (((fontScale - 1.2f).coerceAtLeast(0f)) * 200f).dp
        val figureHeight = if (isCompactHeight) {
            (320.dp - screenPenalty - fontPenalty).coerceIn(140.dp, 260.dp)
        } else {
            (320.dp - screenPenalty - fontPenalty).coerceIn(200.dp, 320.dp)
        }
        val dropdownMaxHeight = if (isCompactHeight) 220.dp else 320.dp
        val viewportHeight3d = computeMuscle3dViewportHeight(maxHeight)
        val libraryListState = rememberLazyListState()
        var isMuscleInfoExpanded by rememberSaveable { mutableStateOf(false) }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Switch: "Library | Workout | Routines" (shown when not in pick mode)
            if (!isPickMode) {
                WorkoutsTabSwitch(
                    currentTab = com.example.settings.data.WorkoutsTabMode.LIBRARY,
                    onTabSelected = { mode ->
                        if (mode == com.example.settings.data.WorkoutsTabMode.WORKOUT) {
                            onNavigateToWorkout()
                        }
                        onTabSelected(mode)
                    }
                )
            }

            if (isTwoPaneLandscape) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val twoPaneViewportHeight = computeWorkoutsLandscapeViewportHeight(maxHeight)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(WORKOUTS_TWO_PANE_GAP),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Spacing16, vertical = Spacing4)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(WORKOUTS_TWO_PANE_LEFT_FRACTION)
                                .fillMaxHeight()
                                .testTag("workouts_library_left_pane")
                        ) {
                            MuscleMapSection(
                                uiState = uiState,
                                figureHeight = twoPaneViewportHeight,
                                viewportHeight3d = twoPaneViewportHeight,
                                viewportFactory = viewportFactory,
                                onRegionSelected = viewModel::selectRegion,
                                onClearRegion = { viewModel.selectRegion(null) },
                                onToggleSide = viewModel::setFigureSide,
                                onDisplayModeSelected = viewModel::setMuscleMapDisplayMode,
                                on3dMeshPicked = viewModel::on3dMeshPicked,
                                on3dRendererError = viewModel::on3dRendererError,
                                onToggle3dLayerPeel = viewModel::setLayerPeelActive,
                                on3dToggleIsolate = viewModel::on3dToggleIsolateSelectedRegion,
                                on3dToggleHide = viewModel::on3dToggleHideSelectedRegion,
                                on3dShowAll = viewModel::on3dShowAllRegions,
                                onToggleIncludeSecondary = viewModel::setIncludeSecondary,
                                onToggleCollapse = viewModel::toggleMuscleMapCollapsed,
                                isMuscleInfoExpanded = isMuscleInfoExpanded,
                                onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded },
                                isTwoPaneLandscape = true
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(WORKOUTS_TWO_PANE_RIGHT_FRACTION)
                                .fillMaxHeight()
                                .testTag("workouts_library_right_pane")
                        ) {
                            LazyColumn(
                                state = libraryListState,
                                contentPadding = PaddingValues(top = Spacing4, bottom = Spacing16),
                                verticalArrangement = Arrangement.spacedBy(Spacing8),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("workouts_library_right_list")
                            ) {
                                workoutsLibraryListItems(
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    dropdownMaxHeight = dropdownMaxHeight,
                                    thumbnailCache = thumbnailCache,
                                    isPickMode = isPickMode,
                                    onExercisePicked = onExercisePicked,
                                    onExerciseClick = onExerciseClick,
                                    itemHorizontalPadding = 0.dp
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = libraryListState,
                    contentPadding = PaddingValues(top = Spacing8, bottom = Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // Collapsible Muscle Map section at the top of Library
                    item(key = "muscle_map") {
                        MuscleMapSection(
                            uiState = uiState,
                            figureHeight = figureHeight,
                            viewportHeight3d = viewportHeight3d,
                            viewportFactory = viewportFactory,
                            onRegionSelected = viewModel::selectRegion,
                            onClearRegion = { viewModel.selectRegion(null) },
                            onToggleSide = viewModel::setFigureSide,
                            onDisplayModeSelected = viewModel::setMuscleMapDisplayMode,
                            on3dMeshPicked = viewModel::on3dMeshPicked,
                            on3dRendererError = viewModel::on3dRendererError,
                            onToggle3dLayerPeel = viewModel::setLayerPeelActive,
                            on3dToggleIsolate = viewModel::on3dToggleIsolateSelectedRegion,
                            on3dToggleHide = viewModel::on3dToggleHideSelectedRegion,
                            on3dShowAll = viewModel::on3dShowAllRegions,
                            onToggleIncludeSecondary = viewModel::setIncludeSecondary,
                            onToggleCollapse = viewModel::toggleMuscleMapCollapsed,
                            isMuscleInfoExpanded = isMuscleInfoExpanded,
                            onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded },
                            isTwoPaneLandscape = false,
                            modifier = Modifier.padding(horizontal = Spacing16)
                        )
                    }

                    workoutsLibraryListItems(
                        uiState = uiState,
                        viewModel = viewModel,
                        dropdownMaxHeight = dropdownMaxHeight,
                        thumbnailCache = thumbnailCache,
                        isPickMode = isPickMode,
                        onExercisePicked = onExercisePicked,
                        onExerciseClick = onExerciseClick,
                        itemHorizontalPadding = Spacing16
                    )
                }
            }
        }
    }
}

private fun LazyListScope.workoutsLibraryListItems(
    uiState: WorkoutsUiState,
    viewModel: WorkoutsViewModel,
    dropdownMaxHeight: Dp,
    thumbnailCache: ThumbnailCache,
    isPickMode: Boolean,
    onExercisePicked: ((key: String, name: String) -> Unit)?,
    onExerciseClick: (String) -> Unit,
    itemHorizontalPadding: Dp
) {
    // Search Bar
    item(key = "search") {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = viewModel::onSearchQueryChanged,
            placeholder = { Text(stringResource(R.string.search_exercises_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null
                )
            },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = viewModel::onClearSearch,
                        modifier = Modifier.testTag("exercise_clear_search")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.action_clear_search)
                        )
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = itemHorizontalPadding)
                .testTag("exercise_search")
        )
    }

    // Filter Controls: 2 Distinct Rows (Row 1: Source full width; Row 2: Muscle & Equipment 50/50)
    item(key = "filters") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = itemHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            // Row 1: Source dropdown full width
            SourceFilterDropdown(
                selectedSource = uiState.selectedSource,
                options = uiState.sourceOptions,
                onSourceSelected = viewModel::onSourceSelected,
                dropdownMaxHeight = dropdownMaxHeight,
                modifier = Modifier.fillMaxWidth()
            )

            // Row 2: Muscle & Equipment dropdowns side-by-side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                MuscleFilterDropdown(
                    selectedMuscle = uiState.selectedMuscle,
                    options = uiState.muscleOptions,
                    detailedSections = uiState.detailedMuscleDropdownSections,
                    selectedSubmuscleGroups = uiState.selectedSubmuscleGroups,
                    onMuscleSelected = viewModel::onMuscleSelected,
                    onDetailedMuscleSelected = viewModel::onDetailedMuscleGroupSelected,
                    dropdownMaxHeight = dropdownMaxHeight,
                    modifier = Modifier.weight(1f)
                )
                EquipmentFilterDropdown(
                    selectedEquipment = uiState.selectedEquipment,
                    options = uiState.equipmentOptions,
                    onEquipmentSelected = viewModel::onEquipmentSelected,
                    dropdownMaxHeight = dropdownMaxHeight,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Result Count & Clear Filters Row
    if (!uiState.isImporting && !uiState.importError) {
        item(key = "count") {
            val count = uiState.exercises.size
            val countText = if (count == 1) {
                stringResource(R.string.exercise_count_singular, count)
            } else {
                stringResource(R.string.exercise_count_plural, count)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = itemHorizontalPadding)
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("exercise_count")
                )

                if (uiState.isAnyFilterActive) {
                    TextButton(
                        onClick = viewModel::onClearFilters,
                        modifier = Modifier.testTag("exercise_clear_filters")
                    ) {
                        Text(stringResource(R.string.action_clear_filters))
                    }
                }
            }
        }
    }

    // Body Content
    when {
        uiState.isImporting -> {
            item(key = "importing") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp)
                        .testTag("exercise_importing_indicator")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing16)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.exercise_importing_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        uiState.importError -> {
            item(key = "import_error") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing16)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing16)
                    ) {
                        Text(
                            text = stringResource(R.string.exercise_import_error),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Button(
                            onClick = viewModel::retryImport,
                            modifier = Modifier.testTag("exercise_retry_button")
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
        }
        uiState.exercises.isEmpty() -> {
            item(key = "empty_matches") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing16)
                        .testTag("exercise_empty_matches")
                ) {
                    Text(
                        text = stringResource(R.string.exercise_empty_matches),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        else -> {
            items(
                items = uiState.exercises,
                key = { it.key }
            ) { exercise ->
                ExerciseRowItem(
                    exercise = exercise,
                    thumbnailCache = thumbnailCache,
                    onClick = {
                        if (isPickMode && onExercisePicked != null) {
                            onExercisePicked(exercise.key, exercise.name)
                        } else {
                            onExerciseClick(exercise.key)
                        }
                    },
                    modifier = Modifier.padding(horizontal = itemHorizontalPadding)
                )
            }
        }
    }
}

@Composable
private fun SourceFilterDropdown(
    selectedSource: String,
    options: List<com.example.workouts.data.SourceFilterOption>,
    onSourceSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    dropdownMaxHeight: Dp = 320.dp
) {
    var expanded by remember { mutableStateOf(false) }

    val selectedOption = options.find { it.source == selectedSource }
    val totalCount = options.sumOf { it.count }
    val selectedValue = if (selectedSource == "ALL") null else (selectedOption?.displayName ?: selectedSource)
    val state = buildFilterButtonState(
        kind = FilterKind.SOURCE,
        selectedValue = selectedValue,
        count = if (selectedSource == "ALL") totalCount else (selectedOption?.count ?: 0)
    )

    val labelText = if (state.isAll) {
        if (state.count > 0) {
            stringResource(R.string.filter_source_all_with_count, state.count)
        } else {
            stringResource(R.string.filter_source_button_all)
        }
    } else {
        if (state.count > 0) {
            stringResource(R.string.filter_source_label_with_count, state.value, state.count)
        } else {
            stringResource(R.string.filter_source_label, state.value)
        }
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            color = if (!state.isAll) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("exercise_source_filter")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing12, vertical = Spacing8)
            ) {
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp)
                .heightIn(max = dropdownMaxHeight)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_source_all)) },
                onClick = {
                    onSourceSelected("ALL")
                    expanded = false
                }
            )
            options.forEach { opt ->
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.source_item_with_count, opt.displayName, opt.count.toString()))
                    },
                    onClick = {
                        onSourceSelected(opt.source)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun MuscleFilterDropdown(
    selectedMuscle: String,
    options: List<com.example.workouts.data.FilterOption>,
    detailedSections: List<SubmuscleDropdownSection>?,
    selectedSubmuscleGroups: List<SubmuscleGroup>,
    onMuscleSelected: (String) -> Unit,
    onDetailedMuscleSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    dropdownMaxHeight: Dp = 320.dp
) {
    var expanded by remember { mutableStateOf(false) }

    val useDetailed = detailedSections != null
    val coarseState = buildFilterButtonState(
        kind = FilterKind.MUSCLE,
        selectedValue = if (selectedMuscle == "ALL") null else selectedMuscle,
        count = options.find { it.value == selectedMuscle }?.count ?: 0
    )

    val labelText: String
    val isSelectedActive: Boolean
    val buttonContentDescription: String?

    if (useDetailed) {
        when (selectedSubmuscleGroups.size) {
            0 -> {
                labelText = stringResource(R.string.filter_muscle_button_all)
                isSelectedActive = false
                buttonContentDescription = null
            }
            1 -> {
                val singleLabel = selectedSubmuscleGroups.first().label
                labelText = stringResource(R.string.filter_muscle_label, singleLabel)
                isSelectedActive = true
                buttonContentDescription = stringResource(R.string.content_desc_filter_muscle_selected, singleLabel)
            }
            else -> {
                val firstLabel = selectedSubmuscleGroups.first().label
                val plusCount = selectedSubmuscleGroups.size - 1
                val compactLabel = stringResource(R.string.filter_muscle_group_plus_n, firstLabel, plusCount)
                labelText = stringResource(R.string.filter_muscle_label, compactLabel)
                isSelectedActive = true
                val joinedLabels = selectedSubmuscleGroups.joinToString(", ") { it.label }
                buttonContentDescription = stringResource(R.string.content_desc_filter_muscle_selected, joinedLabels)
            }
        }
    } else {
        labelText = if (coarseState.isAll) {
            stringResource(R.string.filter_muscle_button_all)
        } else {
            stringResource(R.string.filter_muscle_label, toDisplayLabel(coarseState.value))
        }
        isSelectedActive = !coarseState.isAll
        buttonContentDescription = null
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            color = if (isSelectedActive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .then(
                    if (buttonContentDescription != null) {
                        Modifier.semantics { contentDescription = buttonContentDescription }
                    } else {
                        Modifier
                    }
                )
                .testTag("exercise_muscle_filter")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing12, vertical = Spacing8)
            ) {
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("exercise_muscle_filter_label")
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp, max = 300.dp)
                .heightIn(max = dropdownMaxHeight)
                .testTag("exercise_muscle_menu")
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_muscle_all)) },
                onClick = {
                    if (useDetailed) {
                        onDetailedMuscleSelected(null)
                    } else {
                        onMuscleSelected("ALL")
                    }
                    expanded = false
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("exercise_muscle_option_all")
            )
            if (useDetailed) {
                val activeGroupIds = selectedSubmuscleGroups.mapTo(HashSet()) { it.id }
                detailedSections.forEach { section ->
                    val headerText = if (section.region != null) {
                        stringResource(section.region.titleRes)
                    } else {
                        stringResource(R.string.filter_muscle_region_other)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing12, vertical = Spacing8)
                            .semantics { heading() }
                            .testTag("exercise_muscle_region_header_${section.region?.name ?: "OTHER"}")
                    )
                    section.options.forEach { opt ->
                        val isOptionSelected = opt.groupId in activeGroupIds
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(
                                        R.string.source_item_with_count,
                                        opt.label,
                                        opt.count.toString()
                                    ),
                                    color = if (isOptionSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            },
                            onClick = {
                                onDetailedMuscleSelected(opt.groupId)
                                expanded = false
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("exercise_muscle_option_${opt.groupId}")
                        )
                    }
                }
            } else {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.source_item_with_count, toDisplayLabel(opt.value), opt.count.toString()))
                        },
                        onClick = {
                            onMuscleSelected(opt.value)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EquipmentFilterDropdown(
    selectedEquipment: String,
    options: List<com.example.workouts.data.FilterOption>,
    onEquipmentSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    dropdownMaxHeight: Dp = 320.dp
) {
    var expanded by remember { mutableStateOf(false) }

    val state = buildFilterButtonState(
        kind = FilterKind.EQUIPMENT,
        selectedValue = if (selectedEquipment == "ALL") null else selectedEquipment,
        count = options.find { it.value == selectedEquipment }?.count ?: 0
    )

    val labelText = if (state.isAll) {
        stringResource(R.string.filter_equipment_button_all)
    } else {
        stringResource(R.string.filter_equipment_label, toDisplayLabel(state.value))
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            color = if (!state.isAll) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("exercise_equipment_filter")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing12, vertical = Spacing8)
            ) {
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp)
                .heightIn(max = dropdownMaxHeight)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_equipment_all)) },
                onClick = {
                    onEquipmentSelected("ALL")
                    expanded = false
                }
            )
            options.forEach { opt ->
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.source_item_with_count, toDisplayLabel(opt.value), opt.count.toString()))
                    },
                    onClick = {
                        onEquipmentSelected(opt.value)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ExerciseRowItem(
    exercise: ExerciseListItem,
    thumbnailCache: ThumbnailCache,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("exercise_row_${exercise.key}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12)
        ) {
            // Still Thumbnail
            ExerciseThumbnailView(
                exercise = exercise,
                thumbnailCache = thumbnailCache,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
            )

            Spacer(modifier = Modifier.width(Spacing12))

            // Metadata Column
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = toDisplayExerciseName(exercise.name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Spacing4))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    if (!exercise.primaryMuscle.isNullOrEmpty()) {
                        Text(
                            text = toDisplayLabel(exercise.primaryMuscle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("exercise_row_muscle_${exercise.key}")
                        )
                    }
                    Text(
                        text = toDisplayLabel(exercise.equipment),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("exercise_row_equipment_${exercise.key}")
                    )
                }
            }
        }
    }
}

@Composable
private fun ExerciseThumbnailView(
    exercise: ExerciseListItem,
    thumbnailCache: ThumbnailCache,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var bitmap by remember(exercise.key) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(exercise.key, exercise.firstMediaFile) {
        val file = exercise.firstMediaFile
        val folder = exercise.mediaFolder
        if (file != null && folder != null) {
            val assetPath = buildMediaAssetPath(exercise.packFolder, folder, file)
            thumbnailCache.loadThumbnail(
                context = context,
                assetPath = assetPath,
                coroutineScope = coroutineScope,
                onLoaded = { loaded ->
                    bitmap = loaded
                }
            )
        } else {
            bitmap = null
        }
    }

    DisposableEffect(exercise.key) {
        onDispose {
            bitmap = null
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.content_desc_exercise_thumbnail),
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_tab_workouts),
                contentDescription = stringResource(R.string.content_desc_exercise_thumbnail),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun MuscleMapSection(
    uiState: WorkoutsUiState,
    figureHeight: Dp,
    viewportHeight3d: Dp,
    viewportFactory: Muscle3dViewportFactory,
    onRegionSelected: (MuscleRegion) -> Unit,
    onClearRegion: () -> Unit,
    onToggleSide: (FigureSide) -> Unit,
    onDisplayModeSelected: (MuscleMapDisplayMode) -> Unit,
    on3dMeshPicked: (Int) -> Unit,
    on3dRendererError: () -> Unit,
    onToggle3dLayerPeel: (Boolean) -> Unit,
    on3dToggleIsolate: () -> Unit,
    on3dToggleHide: () -> Unit,
    on3dShowAll: () -> Unit,
    onToggleIncludeSecondary: (Boolean) -> Unit,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    isMuscleInfoExpanded: Boolean = false,
    onToggleMuscleInfoExpanded: (() -> Unit)? = null,
    isTwoPaneLandscape: Boolean = false
) {
    var localMuscleInfoExpanded by rememberSaveable { mutableStateOf(false) }
    val expandedInfo = if (onToggleMuscleInfoExpanded != null) isMuscleInfoExpanded else localMuscleInfoExpanded
    val toggleInfo: () -> Unit = onToggleMuscleInfoExpanded ?: { localMuscleInfoExpanded = !localMuscleInfoExpanded }

    val show2dFallback = uiState.muscleMapDisplayMode == MuscleMapDisplayMode.MODE_3D &&
        uiState.muscle3dBundleState is Muscle3dBundleState.Error
    val show2dContent = uiState.muscleMapDisplayMode == MuscleMapDisplayMode.MODE_2D || show2dFallback

    if (isTwoPaneLandscape) {
        val cardModifier = if (uiState.isMuscleMapCollapsed) {
            modifier
                .fillMaxWidth()
                .testTag("muscle_map_card")
        } else {
            modifier
                .fillMaxSize()
                .testTag("muscle_map_card")
        }
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = cardModifier
        ) {
            if (uiState.isMuscleMapCollapsed) {
                MuscleMapCollapsedHeaderRow(
                    isCollapsed = true,
                    onToggleCollapse = onToggleCollapse,
                    modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing4)
                )
            } else {
                val leftControlsScrollState = rememberScrollState()
                val selectionBringIntoViewRequester = remember { BringIntoViewRequester() }
                LaunchedEffect(uiState.selectedRegion, uiState.selectedSubmuscleGroups) {
                    if (uiState.selectedRegion != null || uiState.selectedSubmuscleGroups.isNotEmpty()) {
                        withFrameNanos { }
                        selectionBringIntoViewRequester.bringIntoView()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = Spacing12, vertical = Spacing4)
                ) {
                    // Fixed non-scrolling viewport slot so vertical/diagonal drags go straight to Filament/2D
                    if (show2dContent) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(figureHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            BodyMapFigure(
                                gender = uiState.figureGender,
                                side = uiState.figureSide,
                                selectedRegion = uiState.selectedRegion,
                                onRegionSelected = onRegionSelected,
                                modifier = Modifier.height(figureHeight)
                            )
                        }
                    } else {
                        MuscleMap3dViewportBox(
                            uiState = uiState,
                            viewportHeight3d = viewportHeight3d,
                            viewportFactory = viewportFactory,
                            on3dMeshPicked = on3dMeshPicked,
                            on3dRendererError = on3dRendererError
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing4))

                    // Scrollable controls strip below viewport: mode toggle + collapse chevron always visible first
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(leftControlsScrollState)
                            .testTag("workouts_left_controls_scroll")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            MuscleMapModeSwitch(
                                mode = uiState.muscleMapDisplayMode,
                                onModeSelected = onDisplayModeSelected,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onToggleCollapse,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("muscle_map_collapse_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.content_desc_collapse_muscle_map),
                                    modifier = Modifier.testTag("muscle_map_collapse_chevron")
                                )
                            }
                        }

                        if (show2dFallback) {
                            val err = (uiState.muscle3dBundleState as Muscle3dBundleState.Error).error
                            Spacer(modifier = Modifier.height(Spacing8))
                            Muscle3dFallbackErrorLine(error = err)
                        }

                        if (show2dContent) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            MuscleMap2dSideSwitch(
                                figureSide = uiState.figureSide,
                                onToggleSide = onToggleSide
                            )
                        } else if (uiState.muscle3dBundleState is Muscle3dBundleState.Ready) {
                            MuscleMap3dPostViewportControls(
                                uiState = uiState,
                                onToggle3dLayerPeel = onToggle3dLayerPeel,
                                on3dToggleIsolate = on3dToggleIsolate,
                                on3dToggleHide = on3dToggleHide,
                                on3dShowAll = on3dShowAll
                            )
                        }

                        MuscleMapSelectionAndInfo(
                            uiState = uiState,
                            onClearRegion = onClearRegion,
                            onToggleIncludeSecondary = onToggleIncludeSecondary,
                            isMuscleInfoExpanded = expandedInfo,
                            onToggleMuscleInfoExpanded = toggleInfo,
                            selectionModifier = Modifier.bringIntoViewRequester(selectionBringIntoViewRequester)
                        )
                    }
                }
            }
        }
        return
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .testTag("muscle_map_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            MuscleMapCollapsedHeaderRow(
                isCollapsed = uiState.isMuscleMapCollapsed,
                onToggleCollapse = onToggleCollapse
            )

            if (!uiState.isMuscleMapCollapsed) {
                Spacer(modifier = Modifier.height(8.dp))

                MuscleMapModeSwitch(
                    mode = uiState.muscleMapDisplayMode,
                    onModeSelected = onDisplayModeSelected
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (show2dFallback) {
                    val err = (uiState.muscle3dBundleState as Muscle3dBundleState.Error).error
                    Muscle3dFallbackErrorLine(error = err)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (show2dContent) {
                    MuscleMap2dSideSwitch(
                        figureSide = uiState.figureSide,
                        onToggleSide = onToggleSide
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Centered height-driven figure (320dp on normal phones, >= 200dp on compact/large-font)
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        BodyMapFigure(
                            gender = uiState.figureGender,
                            side = uiState.figureSide,
                            selectedRegion = uiState.selectedRegion,
                            onRegionSelected = onRegionSelected,
                            modifier = Modifier.height(figureHeight)
                        )
                    }
                } else {
                    MuscleMap3dViewportBox(
                        uiState = uiState,
                        viewportHeight3d = viewportHeight3d,
                        viewportFactory = viewportFactory,
                        on3dMeshPicked = on3dMeshPicked,
                        on3dRendererError = on3dRendererError
                    )
                    if (uiState.muscle3dBundleState is Muscle3dBundleState.Ready) {
                        MuscleMap3dPostViewportControls(
                            uiState = uiState,
                            onToggle3dLayerPeel = onToggle3dLayerPeel,
                            on3dToggleIsolate = on3dToggleIsolate,
                            on3dToggleHide = on3dToggleHide,
                            on3dShowAll = on3dShowAll
                        )
                    }
                }

                MuscleMapSelectionAndInfo(
                    uiState = uiState,
                    onClearRegion = onClearRegion,
                    onToggleIncludeSecondary = onToggleIncludeSecondary,
                    isMuscleInfoExpanded = expandedInfo,
                    onToggleMuscleInfoExpanded = toggleInfo
                )
            }
        }
    }
}

@Composable
private fun MuscleMapCollapsedHeaderRow(
    isCollapsed: Boolean,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onToggleCollapse)
            .testTag("muscle_map_collapse_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.title_muscle_map),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = Spacing8)
        )
        IconButton(
            onClick = onToggleCollapse,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("muscle_map_collapse_chevron")
        ) {
            Icon(
                imageVector = if (isCollapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(
                    if (isCollapsed) R.string.content_desc_expand_muscle_map else R.string.content_desc_collapse_muscle_map
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MuscleMap2dSideSwitch(
    figureSide: FigureSide,
    onToggleSide: (FigureSide) -> Unit
) {
    val segmentedColors = SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        inactiveContainerColor = MaterialTheme.colorScheme.surface,
        inactiveContentColor = MaterialTheme.colorScheme.onSurface,
        activeBorderColor = MaterialTheme.colorScheme.outline,
        inactiveBorderColor = MaterialTheme.colorScheme.outline
    )
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedButton(
            selected = figureSide == FigureSide.FRONT,
            onClick = { onToggleSide(FigureSide.FRONT) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            colors = segmentedColors,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("muscle_map_toggle_front"),
            label = {
                Text(
                    text = stringResource(R.string.action_toggle_front),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
        SegmentedButton(
            selected = figureSide == FigureSide.BACK,
            onClick = { onToggleSide(FigureSide.BACK) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            colors = segmentedColors,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("muscle_map_toggle_back"),
            label = {
                Text(
                    text = stringResource(R.string.action_toggle_back),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    }
}

@Composable
private fun MuscleMap3dViewportBox(
    uiState: WorkoutsUiState,
    viewportHeight3d: Dp,
    viewportFactory: Muscle3dViewportFactory,
    on3dMeshPicked: (Int) -> Unit,
    on3dRendererError: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val stylePalette = remember(colorScheme) {
        computeMuscle3dStylePalette(colorScheme)
    }
    when (val bundle = uiState.muscle3dBundleState) {
        is Muscle3dBundleState.Idle,
        is Muscle3dBundleState.Loading -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(stylePalette.backgroundArgb),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(viewportHeight3d)
                    .testTag("workouts_muscle_3d_loading")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    CircularProgressIndicator()
                }
            }
        }
        is Muscle3dBundleState.Ready -> {
            val selectedSubmuscleMeshes = remember(
                uiState.muscleMappingMode,
                uiState.submuscleMap,
                uiState.selectedSubmuscleGroups,
                uiState.selectedSubmuscleFallbackRegion
            ) {
                if (uiState.muscleMappingMode == MuscleMappingMode.DETAILED &&
                    uiState.selectedSubmuscleGroups.isNotEmpty() &&
                    uiState.selectedSubmuscleFallbackRegion == null
                ) {
                    uiState.submuscleMap?.meshesForGroups(
                        uiState.selectedSubmuscleGroups.map { it.id }
                    ).orEmpty()
                } else {
                    emptySet()
                }
            }
            val nodeStyles = remember(
                bundle.metadata,
                bundle.meshMap,
                uiState.selectedRegion,
                selectedSubmuscleMeshes,
                uiState.submuscleMap
            ) {
                if (selectedSubmuscleMeshes.isNotEmpty()) {
                    Muscle3dStyleResolver.resolveForExactMeshes(
                        meshes = bundle.metadata.meshNodes,
                        selectedMeshes = selectedSubmuscleMeshes,
                        submuscleMap = uiState.submuscleMap
                    )
                } else {
                    Muscle3dStyleResolver.resolveNodeStyles(
                        meshes = bundle.metadata.meshNodes,
                        meshMap = bundle.meshMap,
                        selectedRegions = setOfNotNull(uiState.selectedRegion)
                    )
                }
            }
            val visibleIndices = remember(
                bundle.metadata,
                bundle.meshMap,
                uiState.regionVisibility,
                uiState.effectivePeeledRegions
            ) {
                uiState.regionVisibility.visibleNodeIndices(
                    meshes = bundle.metadata.meshNodes,
                    meshMap = bundle.meshMap,
                    peeledRegions = uiState.effectivePeeledRegions
                )
            }
            val viewportState = Muscle3dViewportState(
                glbPayload = null,
                meshes = bundle.metadata.meshNodes,
                selectedNodeIndex = null,
                visibleNodeIndices = visibleIndices,
                backgroundColorArgb = stylePalette.backgroundArgb,
                highlightColorArgb = stylePalette.selectedArgb,
                resetCameraTrigger = 0,
                glbAssetPath = bundle.glbAssetPath,
                renderMode = Muscle3dRenderMode.RegionStyled(
                    nodeStyles = nodeStyles,
                    palette = stylePalette
                ),
                initialYawRad = Muscle3dFacingRule.FRONT_YAW_RAD
            )
            val callbacks = remember(on3dMeshPicked, on3dRendererError) {
                object : Muscle3dViewportCallbacks {
                    override fun onMeshPicked(nodeIndex: Int) = on3dMeshPicked(nodeIndex)
                    override fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double) {}
                    override fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long) {}
                    override fun onRendererError() = on3dRendererError()
                }
            }
            val viewportDesc = stringResource(R.string.content_desc_muscle_3d_view)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(stylePalette.backgroundArgb),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(viewportHeight3d)
                    .clip(RoundedCornerShape(12.dp))
                    .semantics { contentDescription = viewportDesc }
                    .testTag("workouts_muscle_3d_container")
            ) {
                ResumedOnly3dViewportHost(
                    viewportFactory = viewportFactory,
                    state = viewportState,
                    callbacks = callbacks,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        is Muscle3dBundleState.Error -> Unit
    }
}

@Composable
private fun MuscleMap3dPostViewportControls(
    uiState: WorkoutsUiState,
    onToggle3dLayerPeel: (Boolean) -> Unit,
    on3dToggleIsolate: () -> Unit,
    on3dToggleHide: () -> Unit,
    on3dShowAll: () -> Unit
) {
    if (uiState.autoPeeledRegions.isNotEmpty()) {
        Spacer(modifier = Modifier.height(Spacing8))
        Muscle3dLayerPeelRow(
            peeledRegions = uiState.autoPeeledRegions,
            isPeelActive = uiState.isLayerPeelActive,
            onTogglePeel = onToggle3dLayerPeel,
            rowTestTag = "workouts_3d_peel_row",
            labelTestTag = "workouts_3d_peel_label",
            switchTestTag = "workouts_3d_peel_switch"
        )
    }
    if (uiState.selectedRegion != null || uiState.regionVisibility.hasOverrides) {
        Spacer(modifier = Modifier.height(Spacing8))
        Muscle3dRegionVisibilityControls(
            activeRegion = uiState.selectedRegion,
            visibilityState = uiState.regionVisibility,
            canShowAll = uiState.regionVisibility.hasOverrides ||
                uiState.effectivePeeledRegions.isNotEmpty(),
            onToggleIsolate = on3dToggleIsolate,
            onToggleHide = on3dToggleHide,
            onShowAll = on3dShowAll,
            rowTestTag = "workouts_3d_visibility_controls",
            isolateTestTag = "workouts_3d_action_isolate",
            hideTestTag = "workouts_3d_action_hide",
            showAllTestTag = "workouts_3d_action_show_all"
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.muscle_3d_map_orbit_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("workouts_muscle_3d_hint")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuscleMapSelectionAndInfo(
    uiState: WorkoutsUiState,
    onClearRegion: () -> Unit,
    onToggleIncludeSecondary: (Boolean) -> Unit,
    isMuscleInfoExpanded: Boolean,
    onToggleMuscleInfoExpanded: () -> Unit,
    selectionModifier: Modifier = Modifier
) {
    // Selected Region / Submuscle Chip & Include Secondary Switch (FlowRow wraps cleanly at 320 dp / fontScale 2.0)
    val selRegion = uiState.selectedRegion
    val selSubmuscles = uiState.selectedSubmuscleGroups
    if (selRegion != null || selSubmuscles.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        val chipLabel = if (
            uiState.muscleMappingMode == MuscleMappingMode.DETAILED &&
            selSubmuscles.isNotEmpty()
        ) {
            selSubmuscles.joinToString(", ") { it.label }
        } else if (selRegion != null) {
            stringResource(selRegion.titleRes)
        } else {
            ""
        }
        FlowRow(
            modifier = selectionModifier
                .fillMaxWidth()
                .testTag("muscle_map_selection_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            InputChip(
                selected = true,
                onClick = onClearRegion,
                label = { Text(chipLabel) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.action_clear_region),
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("muscle_map_selected_chip")
            )

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.action_include_secondary_muscles),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("muscle_map_secondary_label")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Switch(
                    checked = uiState.includeSecondary,
                    onCheckedChange = onToggleIncludeSecondary,
                    colors = appSwitchColors(),
                    thumbContent = appSwitchThumbContent(uiState.includeSecondary),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("muscle_map_secondary_switch")
                )
            }
        }

        val fallbackRegion = uiState.selectedSubmuscleFallbackRegion
        if (uiState.muscleMappingMode == MuscleMappingMode.DETAILED && fallbackRegion != null) {
            Spacer(modifier = Modifier.height(Spacing4))
            Text(
                text = stringResource(
                    R.string.workouts_submuscle_fallback_notice,
                    stringResource(fallbackRegion.titleRes)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workouts_submuscle_fallback_notice")
            )
        }
    }

    if (uiState.tappedMuscleInfo != null) {
        Spacer(modifier = Modifier.height(Spacing8))
        com.example.workouts.ui.components.MuscleInfoCard(
            info = uiState.tappedMuscleInfo,
            isExpanded = isMuscleInfoExpanded,
            onToggleExpanded = onToggleMuscleInfoExpanded
        )
    }
}


