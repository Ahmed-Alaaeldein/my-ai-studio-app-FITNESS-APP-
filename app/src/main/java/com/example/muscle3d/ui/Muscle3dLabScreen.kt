package com.example.muscle3d.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.workouts.ui.components.MuscleInfoCard
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.GlbParseError
import com.example.muscle3d.domain.MeshSideFilter
import com.example.muscle3d.domain.Muscle3dError
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dMetrics
import com.example.muscle3d.domain.SubmuscleLabCoverageReport
import com.example.muscle3d.domain.SubmuscleMeshCoverageRow
import com.example.muscle3d.domain.SubmuscleMeshRegionSection
import com.example.muscle3d.domain.SubmuscleMeshSortMode
import com.example.workouts.domain.MuscleRegionCoverageReport
import com.example.ui.COMPACT_HEIGHT_BREAKPOINT
import com.example.ui.TWO_PANE_MIN_WIDTH
import com.example.ui.computeTwoPaneSplitWidthsOrNull
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workouts.ui.bodymap.computeMuscle3dStylePalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Muscle3dLabScreen(
    viewModel: Muscle3dLabViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewportFactory: Muscle3dViewportFactory = FilamentMuscleViewportFactory
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val allowTwoPaneWindow = maxHeight < COMPACT_HEIGHT_BREAKPOINT && maxWidth >= TWO_PANE_MIN_WIDTH

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.title_muscle_3d_lab),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(MinTouchTarget)
                                .testTag("muscle_3d_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    actions = {
                        if (uiState is Muscle3dLabUiState.Ready) {
                            IconButton(
                                onClick = viewModel::onResetCamera,
                                modifier = Modifier
                                    .size(MinTouchTarget)
                                    .testTag("muscle_3d_reset_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.muscle_3d_action_reset_camera),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                when (val state = uiState) {
                    Muscle3dLabUiState.Loading -> {
                        Muscle3dLoadingContent(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = ScreenMaxWidth)
                        )
                    }

                    is Muscle3dLabUiState.Error -> {
                        Muscle3dErrorContent(
                            error = state.error,
                            onRetry = viewModel::loadModel,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = ScreenMaxWidth)
                        )
                    }

                    is Muscle3dLabUiState.Ready -> {
                        Muscle3dReadyContent(
                            state = state,
                            allowTwoPaneWindow = allowTwoPaneWindow,
                            viewportFactory = viewportFactory,
                            onMeshListItemClick = viewModel::onMeshListItemClick,
                            onViewportMeshPicked = viewModel::onViewportMeshPicked,
                            onToggleIsolate = viewModel::onToggleIsolateSelected,
                            onToggleHide = viewModel::onToggleHideSelected,
                            onShowAll = viewModel::onShowAll,
                            onSearchQueryChange = viewModel::onSearchQueryChange,
                            onSideFilterChange = viewModel::onSideFilterChange,
                            onFrameTimeAverageUpdated = viewModel::onFrameTimeAverageUpdated,
                            onGestureDebugUpdated = viewModel::onGestureDebugUpdated,
                            onRendererReady = viewModel::onRendererReady,
                            onRendererError = viewModel::onRendererError,
                            onToggleMeshCoverageExpanded = viewModel::onToggleMeshCoverageExpanded,
                            onMeshCoverageSortModeChange = viewModel::onMeshCoverageSortModeChange,
                            onToggleMeshCoverageRegion = viewModel::onToggleMeshCoverageRegion,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Muscle3dLoadingContent(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(Spacing16)
            .testTag("muscle_3d_loading_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(Spacing12))
        Text(
            text = stringResource(R.string.muscle_3d_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Muscle3dErrorContent(
    error: Muscle3dError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(Spacing16)
            .testTag("muscle_3d_error_state"),
        verticalArrangement = Arrangement.spacedBy(Spacing12)
    ) {
        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing16),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                val titleText = when (error) {
                    is Muscle3dError.ModelFileMissing -> stringResource(R.string.muscle_3d_error_missing_title)
                    is Muscle3dError.InvalidGlbModel -> {
                        if (error.parseError is GlbParseError.UnsupportedCompression) {
                            stringResource(R.string.muscle_3d_error_unsupported_compression_title)
                        } else {
                            stringResource(R.string.muscle_3d_error_invalid_title)
                        }
                    }
                    Muscle3dError.LoadFailed -> stringResource(R.string.muscle_3d_error_load_failed_title)
                }

                val bodyText = when (error) {
                    is Muscle3dError.ModelFileMissing -> stringResource(
                        R.string.muscle_3d_error_missing_body,
                        error.assetPath
                    )
                    is Muscle3dError.InvalidGlbModel -> when (val parseErr = error.parseError) {
                        is GlbParseError.UnsupportedCompression -> stringResource(
                            R.string.muscle_3d_error_unsupported_compression_body,
                            parseErr.unsupportedExtensions.joinToString(", ")
                        )
                        else -> stringResource(R.string.muscle_3d_error_invalid_body)
                    }
                    Muscle3dError.LoadFailed -> stringResource(R.string.muscle_3d_error_load_failed_body)
                }

                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("muscle_3d_error_title")
                )

                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("muscle_3d_error_body")
                )

                if (error is Muscle3dError.InvalidGlbModel &&
                    error.parseError is GlbParseError.UnsupportedCompression
                ) {
                    val comp = error.parseError
                    if (comp.extensionsRequired.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.muscle_3d_extensions_required_line,
                                comp.extensionsRequired.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("muscle_3d_error_extensions_required")
                        )
                    }
                    if (comp.extensionsUsed.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.muscle_3d_extensions_used_line,
                                comp.extensionsUsed.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("muscle_3d_error_extensions_used")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Spacing4))

                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("muscle_3d_retry_button")
                ) {
                    Text(text = stringResource(R.string.action_try_again))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscle3dReadyContent(
    state: Muscle3dLabUiState.Ready,
    allowTwoPaneWindow: Boolean,
    viewportFactory: Muscle3dViewportFactory,
    onMeshListItemClick: (Int) -> Unit,
    onViewportMeshPicked: (Int) -> Unit,
    onToggleIsolate: () -> Unit,
    onToggleHide: () -> Unit,
    onShowAll: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSideFilterChange: (MeshSideFilter) -> Unit,
    onFrameTimeAverageUpdated: (Double) -> Unit,
    onGestureDebugUpdated: (Muscle3dGestureDebugState) -> Unit,
    onRendererReady: (Long, Long) -> Unit,
    onRendererError: () -> Unit,
    onToggleMeshCoverageExpanded: () -> Unit,
    onMeshCoverageSortModeChange: (SubmuscleMeshSortMode) -> Unit,
    onToggleMeshCoverageRegion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var isMuscleInfoExpanded by rememberSaveable { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    val stylePalette = remember(colorScheme) { computeMuscle3dStylePalette(colorScheme) }
    val backgroundColor = Color(stylePalette.backgroundArgb)
    val highlightColor = MaterialTheme.colorScheme.primary
    val visibleNodes = remember(state.selection) { state.selection.visibleNodeIndices() }

    val viewportState = remember(
        state.glbPayload,
        state.selection.meshes,
        state.selection.selectedNodeIndex,
        visibleNodes,
        backgroundColor,
        highlightColor,
        state.resetCameraTrigger
    ) {
        Muscle3dViewportState(
            glbPayload = state.glbPayload,
            meshes = state.selection.meshes,
            selectedNodeIndex = state.selection.selectedNodeIndex,
            visibleNodeIndices = visibleNodes,
            backgroundColorArgb = backgroundColor.toArgb(),
            highlightColorArgb = highlightColor.toArgb(),
            resetCameraTrigger = state.resetCameraTrigger
        )
    }

    val viewportCallbacks = remember(
        onViewportMeshPicked,
        onFrameTimeAverageUpdated,
        onGestureDebugUpdated,
        onRendererReady,
        onRendererError
    ) {
        object : Muscle3dViewportCallbacks {
            override fun onMeshPicked(nodeIndex: Int) = onViewportMeshPicked(nodeIndex)
            override fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double) =
                onFrameTimeAverageUpdated(avgFrameTimeMs)
            override fun onGestureDebugUpdated(debug: Muscle3dGestureDebugState) =
                onGestureDebugUpdated(debug)
            override fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long) =
                onRendererReady(gpuLoadTimeMs, postLoadMemoryBytes)
            override fun onRendererError() = onRendererError()
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val twoPaneWidths = if (allowTwoPaneWindow) {
            computeTwoPaneSplitWidthsOrNull(
                contentMaxWidth = maxWidth,
                horizontalPadding = Spacing16 * 2,
                paneGap = Spacing12,
                leftFraction = 0.45f
            )
        } else {
            null
        }

        if (twoPaneWidths != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Spacing16, vertical = Spacing8)
            ) {
                Box(
                    modifier = Modifier
                        .width(twoPaneWidths.first)
                        .fillMaxHeight()
                        .testTag("muscle_3d_left_pane")
                ) {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = backgroundColor),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CardShape)
                            .testTag("muscle_3d_viewport_container")
                    ) {
                        ResumedOnly3dViewportHost(
                            viewportFactory = viewportFactory,
                            state = viewportState,
                            callbacks = viewportCallbacks,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("muscle_3d_right_pane")
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("muscle_3d_ready_list"),
                        contentPadding = PaddingValues(bottom = Spacing16),
                        verticalArrangement = Arrangement.spacedBy(Spacing12)
                    ) {
                        muscle3dRightPaneItems(
                            state = state,
                            visibleNodes = visibleNodes,
                            isMuscleInfoExpanded = isMuscleInfoExpanded,
                            onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded },
                            onMeshListItemClick = onMeshListItemClick,
                            onToggleIsolate = onToggleIsolate,
                            onToggleHide = onToggleHide,
                            onShowAll = onShowAll,
                            onSearchQueryChange = onSearchQueryChange,
                            onSideFilterChange = onSideFilterChange,
                            onToggleMeshCoverageExpanded = onToggleMeshCoverageExpanded,
                            onMeshCoverageSortModeChange = onMeshCoverageSortModeChange,
                            onToggleMeshCoverageRegion = onToggleMeshCoverageRegion
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = ScreenMaxWidth)
                    .padding(horizontal = Spacing16, vertical = Spacing8),
                verticalArrangement = Arrangement.spacedBy(Spacing12)
            ) {
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = backgroundColor),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.42f)
                        .clip(CardShape)
                        .testTag("muscle_3d_viewport_container")
                ) {
                    ResumedOnly3dViewportHost(
                        viewportFactory = viewportFactory,
                        state = viewportState,
                        callbacks = viewportCallbacks,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.58f)
                        .testTag("muscle_3d_ready_list"),
                    contentPadding = PaddingValues(bottom = Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing12)
                ) {
                    muscle3dRightPaneItems(
                        state = state,
                        visibleNodes = visibleNodes,
                        isMuscleInfoExpanded = isMuscleInfoExpanded,
                        onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded },
                        onMeshListItemClick = onMeshListItemClick,
                        onToggleIsolate = onToggleIsolate,
                        onToggleHide = onToggleHide,
                        onShowAll = onShowAll,
                        onSearchQueryChange = onSearchQueryChange,
                        onSideFilterChange = onSideFilterChange,
                        onToggleMeshCoverageExpanded = onToggleMeshCoverageExpanded,
                        onMeshCoverageSortModeChange = onMeshCoverageSortModeChange,
                        onToggleMeshCoverageRegion = onToggleMeshCoverageRegion
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.muscle3dRightPaneItems(
    state: Muscle3dLabUiState.Ready,
    visibleNodes: Set<Int>,
    isMuscleInfoExpanded: Boolean,
    onToggleMuscleInfoExpanded: () -> Unit,
    onMeshListItemClick: (Int) -> Unit,
    onToggleIsolate: () -> Unit,
    onToggleHide: () -> Unit,
    onShowAll: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSideFilterChange: (MeshSideFilter) -> Unit,
    onToggleMeshCoverageExpanded: () -> Unit,
    onMeshCoverageSortModeChange: (SubmuscleMeshSortMode) -> Unit,
    onToggleMeshCoverageRegion: (String) -> Unit
) {
            item(key = "gesture_and_metrics") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                Text(
                    text = stringResource(R.string.muscle_3d_gesture_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("muscle_3d_gesture_hint")
                )

                Text(
                    text = formatMetricsLine(state.metrics),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("muscle_3d_metrics_line")
                )

                Text(
                    text = formatDebugLine(
                        debug = state.gestureDebug,
                        fallbackTotalMeshes = state.metadata.meshCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("muscle_3d_debug_line")
                )

                if (state.metadata.extensionsUsed.isNotEmpty() || state.metadata.extensionsRequired.isNotEmpty()) {
                    val allExtensions = (state.metadata.extensionsRequired + state.metadata.extensionsUsed).distinct()
                    Text(
                        text = stringResource(
                            R.string.muscle_3d_extensions_summary_line,
                            allExtensions.joinToString(", ")
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("muscle_3d_extensions_line")
                    )
                }
            }
        }

        if (BuildConfig.DEBUG && state.coverageReport != null) {
            item(key = "debug_coverage") {
                Muscle3dDebugCoverageCard(
                    report = state.coverageReport,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (state.submuscleCoverageReport != null) {
            item(key = "submuscle_coverage") {
                Muscle3dSubmuscleCoverageCard(
                    report = state.submuscleCoverageReport,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        val meshCoverageUi = state.meshCoverageUi
        if (meshCoverageUi != null && meshCoverageUi.totalMeshCount > 0) {
            item(key = "submuscle_mesh_coverage_header") {
                Muscle3dPerMeshCoverageHeaderCard(
                    uiState = meshCoverageUi,
                    onToggleExpanded = onToggleMeshCoverageExpanded,
                    onSortModeChange = onMeshCoverageSortModeChange,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (meshCoverageUi.isExpanded) {
                if (meshCoverageUi.sortMode == SubmuscleMeshSortMode.BY_REGION) {
                    for (section in meshCoverageUi.regionSections) {
                        val isRegionExpanded = section.regionKey in meshCoverageUi.expandedRegionKeys
                        item(key = "mesh_cov_region_${section.regionKey}") {
                            SubmuscleMeshRegionHeaderItem(
                                section = section,
                                isExpanded = isRegionExpanded,
                                onToggle = { onToggleMeshCoverageRegion(section.regionKey) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (isRegionExpanded) {
                            items(
                                items = section.rows,
                                key = { row -> "mesh_cov_row_${row.meshName}" }
                            ) { row ->
                                SubmuscleMeshCoverageRowItem(
                                    row = row,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = meshCoverageUi.flatRows,
                        key = { row -> "mesh_cov_flat_${row.meshName}" }
                    ) { row ->
                        SubmuscleMeshCoverageRowItem(
                            row = row,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item(key = "selection_controls") {
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing12),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    val selectedNode = state.selection.selectedMesh
                    val selectedDisplay = if (selectedNode != null) {
                        selectedNode.rawName.ifEmpty {
                            stringResource(R.string.muscle_3d_unnamed_mesh, selectedNode.nodeIndex)
                        }
                    } else {
                        stringResource(R.string.muscle_3d_selected_none)
                    }

                    Text(
                        text = stringResource(R.string.muscle_3d_selected_label, selectedDisplay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("muscle_3d_selected_name")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        verticalArrangement = Arrangement.spacedBy(Spacing8),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("muscle_3d_controls_row")
                    ) {
                        FilterChip(
                            selected = state.selection.isIsolated,
                            enabled = selectedNode != null,
                            onClick = onToggleIsolate,
                            label = { Text(text = stringResource(R.string.muscle_3d_toggle_isolate)) },
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("muscle_3d_toggle_isolate")
                        )

                        FilterChip(
                            selected = state.selection.isSelectedHidden,
                            enabled = selectedNode != null,
                            onClick = onToggleHide,
                            label = { Text(text = stringResource(R.string.muscle_3d_toggle_hide)) },
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("muscle_3d_toggle_hide")
                        )

                        OutlinedButton(
                            onClick = onShowAll,
                            enabled = state.selection.hasHiddenOrIsolated,
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag("muscle_3d_action_show_all")
                        ) {
                            Text(text = stringResource(R.string.muscle_3d_action_show_all))
                        }
                    }

                    if (state.selectedMuscleInfo != null) {
                        MuscleInfoCard(
                            info = state.selectedMuscleInfo,
                            isExpanded = isMuscleInfoExpanded,
                            onToggleExpanded = onToggleMuscleInfoExpanded,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item(key = "mesh_search_and_filter") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text(text = stringResource(R.string.muscle_3d_mesh_search_label)) },
                    placeholder = { Text(text = stringResource(R.string.muscle_3d_mesh_search_hint)) },
                    singleLine = true,
                    trailingIcon = if (state.searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier
                                    .size(MinTouchTarget)
                                    .testTag("muscle_3d_mesh_search_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.muscle_3d_mesh_search_clear)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_mesh_search")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_side_filter_row")
                ) {
                    FilterChip(
                        selected = state.sideFilter == MeshSideFilter.ALL,
                        onClick = { onSideFilterChange(MeshSideFilter.ALL) },
                        label = { Text(text = stringResource(R.string.muscle_3d_side_all)) },
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("muscle_3d_side_all")
                    )
                    FilterChip(
                        selected = state.sideFilter == MeshSideFilter.LEFT,
                        onClick = { onSideFilterChange(MeshSideFilter.LEFT) },
                        label = { Text(text = stringResource(R.string.muscle_3d_side_left)) },
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("muscle_3d_side_left")
                    )
                    FilterChip(
                        selected = state.sideFilter == MeshSideFilter.RIGHT,
                        onClick = { onSideFilterChange(MeshSideFilter.RIGHT) },
                        label = { Text(text = stringResource(R.string.muscle_3d_side_right)) },
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("muscle_3d_side_right")
                    )
                }
            }
        }

        item(key = "mesh_list_header") {
            Text(
                text = stringResource(
                    R.string.muscle_3d_mesh_list_shown_of_total,
                    state.filteredMeshes.size,
                    state.selection.meshes.size
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("muscle_3d_mesh_count_header")
            )
        }

            if (state.filteredMeshes.isEmpty()) {
                item(key = "mesh_no_matches") {
                    Text(
                        text = stringResource(R.string.muscle_3d_mesh_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing8)
                            .testTag("muscle_3d_mesh_no_matches")
                    )
                }
            } else {
                items(
                    items = state.filteredMeshes,
                    key = { it.nodeIndex }
                ) { mesh ->
                    val isSelected = state.selection.selectedNodeIndex == mesh.nodeIndex
                    val isHidden = mesh.nodeIndex !in visibleNodes
                    MeshListRow(
                        mesh = mesh,
                        isSelected = isSelected,
                        isHidden = isHidden,
                        onClick = { onMeshListItemClick(mesh.nodeIndex) }
                    )
                }
            }
}

@Composable
private fun MeshListRow(
    mesh: GlbMeshNode,
    isSelected: Boolean,
    isHidden: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isHidden -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val displayName = mesh.rawName.ifEmpty {
        stringResource(R.string.muscle_3d_unnamed_mesh, mesh.nodeIndex)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .heightIn(min = MinTouchTarget)
            .padding(horizontal = Spacing12, vertical = Spacing8)
            .testTag("muscle_3d_mesh_item_${mesh.nodeIndex}"),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                modifier = Modifier.weight(1f)
            )
            if (isHidden) {
                Text(
                    text = stringResource(R.string.muscle_3d_mesh_hidden_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun formatMetricsLine(metrics: Muscle3dMetrics): String {
    val frameText = metrics.avgFrameTimeMs?.let {
        String.format(Locale.US, "%.1f", it)
    } ?: stringResource(R.string.muscle_3d_metric_pending)
    val memoryMb = String.format(Locale.US, "%.1f", metrics.memoryDeltaBytes / (1024.0 * 1024.0))
    return stringResource(
        R.string.muscle_3d_metrics_line,
        metrics.loadTimeMs,
        metrics.meshCount,
        metrics.triangleCount,
        frameText,
        memoryMb
    )
}

@Composable
private fun formatDebugLine(
    debug: Muscle3dGestureDebugState,
    fallbackTotalMeshes: Int
): String {
    val totalMeshes = if (debug.totalMeshCount > 0) debug.totalMeshCount else fallbackTotalMeshes
    return stringResource(
        R.string.muscle_3d_debug_line,
        debug.downCount,
        debug.moveCount,
        debug.upCount,
        debug.lastPointerCount,
        String.format(Locale.US, "%.0f", debug.yawDeg),
        String.format(Locale.US, "%.0f", debug.pitchDeg),
        String.format(Locale.US, "%.2f", debug.distance),
        String.format(Locale.US, "%.2f", debug.panX),
        String.format(Locale.US, "%.2f", debug.panY),
        debug.resetCount,
        debug.mappedEntityCount,
        totalMeshes
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscle3dDebugCoverageCard(
    report: MuscleRegionCoverageReport,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        modifier = modifier.testTag("muscle_3d_coverage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = MinTouchTarget)
                    .clickable { expanded = !expanded }
                    .testTag("muscle_3d_coverage_toggle")
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    Text(
                        text = stringResource(R.string.muscle_3d_coverage_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(
                            R.string.muscle_3d_coverage_summary,
                            report.totalExercises,
                            report.exercisesWithoutMuscleData
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("muscle_3d_coverage_summary")
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(
                        if (expanded) {
                            R.string.content_desc_collapse_coverage
                        } else {
                            R.string.content_desc_expand_coverage
                        }
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_coverage_table")
                ) {
                    for (row in report.rows) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing4),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("muscle_3d_coverage_row_${row.region.name}")
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                                verticalArrangement = Arrangement.spacedBy(Spacing4),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(row.region.titleRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        R.string.muscle_3d_coverage_primary_value,
                                        row.primaryCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(
                                        R.string.muscle_3d_coverage_secondary_value,
                                        row.secondaryCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscle3dSubmuscleCoverageCard(
    report: SubmuscleLabCoverageReport,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        modifier = modifier.testTag("muscle_3d_submuscle_coverage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = MinTouchTarget)
                    .clickable { expanded = !expanded }
                    .testTag("muscle_3d_submuscle_coverage_toggle")
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    Text(
                        text = stringResource(R.string.muscle_3d_submuscle_coverage_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(
                            R.string.muscle_3d_submuscle_coverage_summary,
                            report.scope,
                            report.mapTotalExercises
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("muscle_3d_submuscle_coverage_summary")
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(
                        if (expanded) {
                            R.string.content_desc_collapse_submuscle_coverage
                        } else {
                            R.string.content_desc_expand_submuscle_coverage
                        }
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_submuscle_coverage_table")
                ) {
                    Text(
                        text = stringResource(
                            R.string.muscle_3d_submuscle_coverage_unmatched,
                            report.unmatchedKeysCount,
                            report.mapTotalExercises
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (report.unmatchedKeysCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.testTag("muscle_3d_submuscle_unmatched_line")
                    )

                    if (report.unmatchedKeysPreview.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.muscle_3d_submuscle_coverage_unmatched_list,
                                report.unmatchedKeysPreview.size,
                                report.unmatchedKeysPreview.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("muscle_3d_submuscle_unmatched_list")
                        )
                    }

                    Text(
                        text = stringResource(
                            R.string.muscle_3d_submuscle_coverage_confidence,
                            report.confidenceCounts.high,
                            report.confidenceCounts.medium,
                            report.confidenceCounts.low
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("muscle_3d_submuscle_confidence_line")
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    for (row in report.rows) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing4),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("muscle_3d_submuscle_row_${row.group.id}")
                        ) {
                            Text(
                                text = row.group.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                                verticalArrangement = Arrangement.spacedBy(Spacing4),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                for (packCount in row.packCounts) {
                                    Text(
                                        text = stringResource(
                                            R.string.muscle_3d_submuscle_pack_counts,
                                            packCount.pack,
                                            packCount.primaryCount,
                                            packCount.secondaryCount
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscle3dPerMeshCoverageHeaderCard(
    uiState: SubmuscleMeshCoverageUiState,
    onToggleExpanded: () -> Unit,
    onSortModeChange: (SubmuscleMeshSortMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        modifier = modifier.testTag("muscle_3d_mesh_coverage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = MinTouchTarget)
                    .clickable(onClick = onToggleExpanded)
                    .testTag("muscle_3d_mesh_coverage_toggle")
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    Text(
                        text = stringResource(R.string.muscle_3d_mesh_coverage_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(
                            R.string.muscle_3d_mesh_coverage_summary,
                            uiState.mappedMeshCount,
                            uiState.totalMeshCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("muscle_3d_mesh_coverage_summary")
                    )
                }
                Icon(
                    imageVector = if (uiState.isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(
                        if (uiState.isExpanded) {
                            R.string.content_desc_collapse_mesh_coverage
                        } else {
                            R.string.content_desc_expand_mesh_coverage
                        }
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.isExpanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(R.string.muscle_3d_mesh_coverage_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_mesh_coverage_note")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("muscle_3d_mesh_coverage_sort_row")
                ) {
                    val sortChips = listOf(
                        Triple(
                            SubmuscleMeshSortMode.BY_REGION,
                            R.string.muscle_3d_mesh_sort_by_region,
                            "muscle_3d_mesh_sort_by_region"
                        ),
                        Triple(
                            SubmuscleMeshSortMode.EXERCISES_DESC,
                            R.string.muscle_3d_mesh_sort_exercises_desc,
                            "muscle_3d_mesh_sort_exercises_desc"
                        ),
                        Triple(
                            SubmuscleMeshSortMode.NAME_ASC,
                            R.string.muscle_3d_mesh_sort_name_asc,
                            "muscle_3d_mesh_sort_name_asc"
                        ),
                        Triple(
                            SubmuscleMeshSortMode.UNMAPPED_FIRST,
                            R.string.muscle_3d_mesh_sort_unmapped_first,
                            "muscle_3d_mesh_sort_unmapped_first"
                        )
                    )
                    for ((mode, labelRes, tag) in sortChips) {
                        FilterChip(
                            selected = uiState.sortMode == mode,
                            onClick = { onSortModeChange(mode) },
                            label = { Text(text = stringResource(labelRes)) },
                            modifier = Modifier
                                .heightIn(min = MinTouchTarget)
                                .testTag(tag)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubmuscleMeshRegionHeaderItem(
    section: SubmuscleMeshRegionSection,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val regionLabel = section.region?.let { stringResource(it.titleRes) }
        ?: stringResource(R.string.muscle_3d_mesh_region_unassigned)

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("muscle_3d_mesh_region_header_${section.regionKey}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MinTouchTarget)
                .clickable(onClick = onToggle)
                .padding(horizontal = Spacing12, vertical = Spacing8)
        ) {
            Text(
                text = stringResource(
                    R.string.muscle_3d_mesh_region_header_counts,
                    regionLabel,
                    section.mappedCount,
                    section.totalCount
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = Spacing8)
            )
            Icon(
                imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (isExpanded) {
                        R.string.content_desc_collapse_mesh_region
                    } else {
                        R.string.content_desc_expand_mesh_region
                    },
                    regionLabel
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SubmuscleMeshCoverageRowItem(
    row: SubmuscleMeshCoverageRow,
    modifier: Modifier = Modifier
) {
    val regionLabel = row.region?.let { stringResource(it.titleRes) }
        ?: stringResource(R.string.muscle_3d_mesh_region_unassigned)
    val statusText = stringResource(
        if (row.inDetailedMap) {
            R.string.muscle_3d_mesh_status_mapped
        } else {
            R.string.muscle_3d_mesh_status_unmapped
        }
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing4),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing8, vertical = Spacing4)
            .testTag("muscle_3d_mesh_cov_row_${row.meshName}")
    ) {
        Text(
            text = row.meshName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(
                R.string.muscle_3d_mesh_region_and_status,
                regionLabel,
                statusText
            ),
            style = MaterialTheme.typography.labelMedium,
            color = if (row.inDetailedMap) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (row.groupLabels.isNotEmpty()) {
            Text(
                text = row.groupLabels.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            text = stringResource(
                R.string.muscle_3d_mesh_exercise_counts,
                row.totalExerciseCount,
                row.primaryExerciseCount,
                row.secondaryExerciseCount
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

