package com.example.workouts.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.view.View
import android.widget.ImageView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.muscle3d.domain.ANATOMY_GROUP_INITIAL_CAP
import com.example.muscle3d.domain.MuscleRegionAnatomyGroup
import com.example.muscle3d.ui.FilamentMuscleViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.settings.data.MuscleMapDisplayMode
import com.example.ui.COMPACT_HEIGHT_BREAKPOINT
import com.example.ui.PHOTO_PLACEHOLDER_ASPECT_RATIO
import com.example.ui.TWO_PANE_MIN_WIDTH
import com.example.ui.computeExerciseDetailMediaSizeOrNull
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.buildMediaAssetPath
import com.example.workouts.domain.resolveGifDisplayMode
import com.example.workouts.domain.toDisplayExerciseName
import com.example.workouts.domain.toDisplayLabel
import com.example.workouts.ui.bodymap.computeMuscle3dViewportHeight
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

/**
 * Controller implementation wrapping native AnimatedImageDrawable.
 */
class AnimatedDrawablePlaybackController(
    private var drawable: AnimatedImageDrawable?
) : GifPlaybackController {
    override fun start() {
        drawable?.start()
    }

    override fun stop() {
        drawable?.stop()
    }

    override fun clear() {
        drawable?.stop()
        drawable = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(
    viewModel: ExerciseDetailViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToWorkout: (key: String, name: String) -> Unit = { _, _ -> },
    viewportFactory: Muscle3dViewportFactory = FilamentMuscleViewportFactory,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    videoPlayerFactory: () -> VideoPlayerHandle = { RealVideoPlayerHandle() }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactWindow = maxHeight < COMPACT_HEIGHT_BREAKPOINT
        val allowTwoPaneWindow = isCompactWindow && maxWidth >= TWO_PANE_MIN_WIDTH

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = (uiState as? ExerciseDetailUiState.Success)?.exercise?.name?.let { toDisplayExerciseName(it) } ?: "",
                            maxLines = 1
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("exercise_detail_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            when (val state = uiState) {
                is ExerciseDetailUiState.Loading -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is ExerciseDetailUiState.NotFound -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(Spacing16)
                    ) {
                        Text(
                            text = stringResource(R.string.exercise_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is ExerciseDetailUiState.Success -> {
                    DetailContent(
                        state = state,
                        isCompactWindow = isCompactWindow,
                        allowTwoPaneWindow = allowTwoPaneWindow,
                        viewportFactory = viewportFactory,
                        ioDispatcher = ioDispatcher,
                        onDisplayModeSelected = viewModel::setMuscleMapDisplayMode,
                        on3dMeshPicked = viewModel::on3dMeshPicked,
                        on3dRendererError = viewModel::on3dRendererError,
                        onToggleLayerPeel = viewModel::setLayerPeelActive,
                        on3dToggleIsolate = viewModel::on3dToggleIsolateTappedRegion,
                        on3dToggleHide = viewModel::on3dToggleHideTappedRegion,
                        on3dShowAll = viewModel::on3dShowAllRegions,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        onAddToWorkout = onAddToWorkout,
                        videoPlayerFactory = videoPlayerFactory
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailContent(
    state: ExerciseDetailUiState.Success,
    isCompactWindow: Boolean,
    allowTwoPaneWindow: Boolean,
    viewportFactory: Muscle3dViewportFactory,
    ioDispatcher: CoroutineDispatcher,
    onDisplayModeSelected: (MuscleMapDisplayMode) -> Unit,
    on3dMeshPicked: (Int) -> Unit,
    on3dRendererError: () -> Unit,
    onToggleLayerPeel: (Boolean) -> Unit,
    on3dToggleIsolate: () -> Unit,
    on3dToggleHide: () -> Unit,
    on3dShowAll: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToWorkout: (key: String, name: String) -> Unit = { _, _ -> },
    videoPlayerFactory: () -> VideoPlayerHandle = { RealVideoPlayerHandle() }
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var isMuscleInfoExpanded by rememberSaveable { mutableStateOf(false) }

    val isPhotoSet = state.exercise.mediaType != "GIF" &&
        state.exercise.mediaType != "VIDEO" &&
        state.exercise.mediaType != "NONE" &&
        state.mediaList.isNotEmpty()
    val packFolder = state.packMeta?.packFolder ?: state.exercise.source
    val mediaFolder = state.packMeta?.mediaFolder ?: "media"
    val firstPhotoAssetPath = if (isPhotoSet) {
        buildMediaAssetPath(packFolder, mediaFolder, state.mediaList.first().file)
    } else {
        null
    }

    var resolvedPhotoAspect by remember(firstPhotoAssetPath) {
        mutableStateOf(
            firstPhotoAssetPath?.let { ExerciseMediaAspectCache.get(it) }
                ?: PHOTO_PLACEHOLDER_ASPECT_RATIO
        )
    }
    LaunchedEffect(firstPhotoAssetPath, ioDispatcher) {
        val path = firstPhotoAssetPath ?: return@LaunchedEffect
        val cached = ExerciseMediaAspectCache.get(path)
        if (cached != null) {
            resolvedPhotoAspect = cached
            return@LaunchedEffect
        }
        val measured = withContext(ioDispatcher) {
            readAssetImageAspectRatioOrNull(context, path)
        }
        if (measured != null) {
            ExerciseMediaAspectCache.put(path, measured)
            resolvedPhotoAspect = measured
        }
    }

    val mediaAspectRatio = if (isPhotoSet) resolvedPhotoAspect else 1f

    BoxWithConstraints(modifier = modifier) {
        val viewportHeight3d = computeMuscle3dViewportHeight(maxHeight)
        val twoPaneSize = if (allowTwoPaneWindow) {
            computeExerciseDetailMediaSizeOrNull(
                contentMaxWidth = maxWidth,
                contentMaxHeight = maxHeight,
                mediaAspectRatio = mediaAspectRatio,
                horizontalPadding = Spacing16 * 2,
                paneGap = Spacing16,
                verticalPadding = Spacing8 * 2
            )
        } else {
            null
        }

        if (twoPaneSize != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing16),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Spacing16)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(twoPaneSize.mediaWidth)
                        .fillMaxHeight()
                        .padding(vertical = Spacing8)
                        .testTag("exercise_detail_left_pane")
                ) {
                    ExerciseMediaBox(
                        state = state,
                        ioDispatcher = ioDispatcher,
                        videoPlayerFactory = videoPlayerFactory,
                        modifier = Modifier.size(twoPaneSize.mediaWidth, twoPaneSize.mediaHeight)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(scrollState)
                        .padding(vertical = Spacing16)
                        .testTag("exercise_detail_right_pane")
                ) {
                    ExerciseAddToWorkoutButton(
                        state = state,
                        onAddToWorkout = onAddToWorkout
                    )

                    if (state.primaryRegions.isNotEmpty() || state.secondaryRegions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(Spacing16))
                        ExerciseDetailTrainedMusclesFigure(
                            state = state,
                            viewportHeight3d = viewportHeight3d,
                            viewportFactory = viewportFactory,
                            onDisplayModeSelected = onDisplayModeSelected,
                            on3dMeshPicked = on3dMeshPicked,
                            on3dRendererError = on3dRendererError,
                            onToggleLayerPeel = onToggleLayerPeel,
                            on3dToggleIsolate = on3dToggleIsolate,
                            on3dToggleHide = on3dToggleHide,
                            on3dShowAll = on3dShowAll,
                            isMuscleInfoExpanded = isMuscleInfoExpanded,
                            onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded }
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing16))

                    ExerciseMetadataCard(state = state)

                    Spacer(modifier = Modifier.height(Spacing24))

                    ExerciseInstructionsSection(state = state)

                    Spacer(modifier = Modifier.height(Spacing24))

                    ExerciseFooterNotice(modifier = Modifier.padding(bottom = Spacing16))
                }
            }
        } else {
            val singleColumnMediaMax = if (isCompactWindow && maxWidth > maxHeight) {
                (maxHeight * 0.60f).coerceIn(140.dp, 420.dp)
            } else {
                420.dp
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(Spacing16)
            ) {
                ExerciseMediaBox(
                    state = state,
                    ioDispatcher = ioDispatcher,
                    videoPlayerFactory = videoPlayerFactory,
                    modifier = Modifier
                        .widthIn(max = singleColumnMediaMax)
                        .fillMaxWidth()
                        .aspectRatio(mediaAspectRatio)
                )

                Spacer(modifier = Modifier.height(Spacing16))

                ExerciseAddToWorkoutButton(
                    state = state,
                    onAddToWorkout = onAddToWorkout
                )

                Spacer(modifier = Modifier.height(Spacing16))

                ExerciseMetadataCard(state = state)

                if (state.primaryRegions.isNotEmpty() || state.secondaryRegions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(Spacing16))
                    ExerciseDetailTrainedMusclesFigure(
                        state = state,
                        viewportHeight3d = viewportHeight3d,
                        viewportFactory = viewportFactory,
                        onDisplayModeSelected = onDisplayModeSelected,
                        on3dMeshPicked = on3dMeshPicked,
                        on3dRendererError = on3dRendererError,
                        onToggleLayerPeel = onToggleLayerPeel,
                        on3dToggleIsolate = on3dToggleIsolate,
                        on3dToggleHide = on3dToggleHide,
                        on3dShowAll = on3dShowAll,
                        isMuscleInfoExpanded = isMuscleInfoExpanded,
                        onToggleMuscleInfoExpanded = { isMuscleInfoExpanded = !isMuscleInfoExpanded }
                    )
                }

                Spacer(modifier = Modifier.height(Spacing24))

                ExerciseInstructionsSection(state = state)

                Spacer(modifier = Modifier.height(Spacing24))

                ExerciseFooterNotice(modifier = Modifier.padding(bottom = Spacing16))
            }
        }
    }
}

@Composable
private fun ExerciseMediaBox(
    state: ExerciseDetailUiState.Success,
    ioDispatcher: CoroutineDispatcher,
    videoPlayerFactory: () -> VideoPlayerHandle,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .testTag("exercise_detail_media")
    ) {
        ExerciseMediaDisplay(
            packFolder = state.packMeta?.packFolder ?: state.exercise.source,
            mediaType = state.exercise.mediaType,
            mediaFolder = state.packMeta?.mediaFolder ?: "media",
            mediaList = state.mediaList,
            ioDispatcher = ioDispatcher,
            videoPlayerFactory = videoPlayerFactory
        )
    }
}

@Composable
private fun ExerciseAddToWorkoutButton(
    state: ExerciseDetailUiState.Success,
    onAddToWorkout: (key: String, name: String) -> Unit
) {
    Button(
        onClick = { onAddToWorkout(state.exercise.key, state.exercise.name) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("exercise_detail_add_to_workout")
    ) {
        Text(text = stringResource(R.string.action_add_to_workout))
    }
}

@Composable
private fun ExerciseMetadataCard(
    state: ExerciseDetailUiState.Success
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("exercise_detail_metadata_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing8),
            modifier = Modifier.padding(Spacing16)
        ) {
            if (state.primaryMuscles.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.exercise_detail_primary_muscles,
                        state.primaryMuscles.joinToString(", ") { toDisplayLabel(it) }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (state.secondaryMuscles.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.exercise_detail_secondary_muscles,
                        state.secondaryMuscles.joinToString(", ") { toDisplayLabel(it) }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (state.usesDetailedExerciseHighlight) {
                if (state.detailedPrimaryGroups.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.exercise_detail_submuscle_primary,
                            state.detailedPrimaryGroups.joinToString(", ") { it.label }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("exercise_detail_submuscle_primary")
                    )
                }
                if (state.detailedSecondaryGroups.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.exercise_detail_submuscle_secondary,
                            state.detailedSecondaryGroups.joinToString(", ") { it.label }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("exercise_detail_submuscle_secondary")
                    )
                }
            }

            if (state.anatomyGroups.isNotEmpty()) {
                ExerciseDetailAnatomyGroupSection(
                    groups = state.anatomyGroups,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = stringResource(R.string.exercise_detail_equipment, toDisplayLabel(state.exercise.equipment)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            val rawEq = state.exercise.equipmentRaw
            if (!rawEq.isNullOrBlank() && !rawEq.equals(state.exercise.equipment, ignoreCase = true)) {
                Text(
                    text = stringResource(R.string.exercise_detail_equipment_raw, rawEq),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!state.exercise.category.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.exercise_detail_category, toDisplayLabel(state.exercise.category)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!state.exercise.level.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.exercise_detail_level, toDisplayLabel(state.exercise.level)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ExerciseDetailTrainedMusclesFigure(
    state: ExerciseDetailUiState.Success,
    viewportHeight3d: Dp,
    viewportFactory: Muscle3dViewportFactory,
    onDisplayModeSelected: (MuscleMapDisplayMode) -> Unit,
    on3dMeshPicked: (Int) -> Unit,
    on3dRendererError: () -> Unit,
    onToggleLayerPeel: (Boolean) -> Unit,
    on3dToggleIsolate: () -> Unit,
    on3dToggleHide: () -> Unit,
    on3dShowAll: () -> Unit,
    isMuscleInfoExpanded: Boolean,
    onToggleMuscleInfoExpanded: () -> Unit
) {
    com.example.workouts.ui.bodymap.ExerciseMusclesFigure(
        primaryRegions = state.primaryRegions,
        secondaryRegions = state.secondaryRegions,
        gender = state.figureGender,
        modifier = Modifier.fillMaxWidth(),
        displayMode = state.muscleMapDisplayMode,
        bundle3dState = state.muscle3dBundleState,
        initialYawRad = state.initialYawRad,
        tappedMeshCaption = state.tappedMeshCaption,
        autoPeeledRegions = state.autoPeeledRegions,
        isLayerPeelActive = state.isLayerPeelActive,
        regionVisibility = state.regionVisibility,
        viewportHeight3d = viewportHeight3d,
        viewportFactory = viewportFactory,
        onDisplayModeSelected = onDisplayModeSelected,
        on3dMeshPicked = on3dMeshPicked,
        on3dRendererError = on3dRendererError,
        onToggleLayerPeel = onToggleLayerPeel,
        on3dToggleIsolate = on3dToggleIsolate,
        on3dToggleHide = on3dToggleHide,
        on3dShowAll = on3dShowAll,
        muscleMappingMode = state.muscleMappingMode,
        usesDetailedExerciseHighlight = state.usesDetailedExerciseHighlight,
        detailedPrimaryMeshes = state.detailedPrimaryMeshes,
        detailedSecondaryMeshes = state.detailedSecondaryMeshes,
        tappedSubmuscleMeshes = state.tappedSubmuscleMeshes,
        submuscleMap = state.submuscleMap,
        tappedMuscleInfo = state.tappedMuscleInfo,
        isMuscleInfoExpanded = isMuscleInfoExpanded,
        onToggleMuscleInfoExpanded = onToggleMuscleInfoExpanded
    )
}

@Composable
private fun ExerciseInstructionsSection(
    state: ExerciseDetailUiState.Success
) {
    if (state.instructionsList.isNotEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.exercise_detail_instructions_header),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("exercise_detail_instructions_header")
            )
            Spacer(modifier = Modifier.height(Spacing8))
            state.instructionsList.forEachIndexed { index, step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing4)
                ) {
                    Text(
                        text = stringResource(R.string.exercise_detail_step_number, index + 1),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = step,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ExerciseFooterNotice(
    modifier: Modifier = Modifier
) {
    Text(
        text = stringResource(R.string.exercise_detail_footer_notice),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = modifier.testTag("exercise_detail_footer_notice")
    )
}

@Composable
private fun ExerciseDetailAnatomyGroupSection(
    groups: List<MuscleRegionAnatomyGroup>,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    var expandedRegions by remember { mutableStateOf(setOf<MuscleRegion>()) }

    Column(
        modifier = modifier.testTag("exercise_detail_anatomy_section")
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MinTouchTarget)
                .clickable { isExpanded = !isExpanded }
                .padding(vertical = Spacing4)
                .testTag("exercise_detail_anatomy_toggle")
        ) {
            Text(
                text = stringResource(R.string.exercise_detail_muscles_in_group_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = Spacing8)
            )
            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (isExpanded) {
                        R.string.content_desc_collapse_anatomy_group
                    } else {
                        R.string.content_desc_expand_anatomy_group
                    }
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isExpanded) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing8),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing8)
                    .testTag("exercise_detail_anatomy_content")
            ) {
                Text(
                    text = stringResource(R.string.exercise_detail_muscles_in_group_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exercise_detail_anatomy_note")
                )

                for (group in groups) {
                    val roleLabel = stringResource(
                        if (group.isPrimary) {
                            R.string.legend_primary_muscles
                        } else {
                            R.string.legend_secondary_muscles
                        }
                    )
                    val isRegionExpanded = group.region in expandedRegions
                    val visibleNames = if (isRegionExpanded || group.names.size <= ANATOMY_GROUP_INITIAL_CAP) {
                        group.names
                    } else {
                        group.names.take(ANATOMY_GROUP_INITIAL_CAP)
                    }
                    val remainingCount = (group.names.size - ANATOMY_GROUP_INITIAL_CAP).coerceAtLeast(0)

                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("exercise_detail_anatomy_group_${group.region.name}")
                    ) {
                        Text(
                            text = stringResource(
                                R.string.exercise_detail_anatomy_group_heading,
                                stringResource(group.region.titleRes),
                                roleLabel
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                        )

                        for (muscleName in visibleNames) {
                            Text(
                                text = muscleName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = Spacing8)
                            )
                        }

                        if (remainingCount > 0) {
                            val toggleTag = if (isRegionExpanded) {
                                "exercise_detail_anatomy_show_less_${group.region.name}"
                            } else {
                                "exercise_detail_anatomy_show_more_${group.region.name}"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = MinTouchTarget)
                                    .clickable {
                                        expandedRegions = if (isRegionExpanded) {
                                            expandedRegions - group.region
                                        } else {
                                            expandedRegions + group.region
                                        }
                                    }
                                    .padding(start = Spacing8, top = Spacing4, bottom = Spacing4)
                                    .testTag(toggleTag)
                            ) {
                                Text(
                                    text = if (isRegionExpanded) {
                                        stringResource(R.string.exercise_detail_show_less_muscles)
                                    } else {
                                        stringResource(R.string.exercise_detail_show_more_muscles, remainingCount)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

internal object ExerciseMediaAspectCache {
    private const val MAX_ENTRIES = 512
    private val map = LinkedHashMap<String, Float>(64, 0.75f, true)

    @Synchronized
    fun get(assetPath: String): Float? = map[assetPath]

    @Synchronized
    fun put(assetPath: String, aspectRatio: Float) {
        if (!aspectRatio.isFinite() || aspectRatio <= 0f) return
        if (map.size >= MAX_ENTRIES && !map.containsKey(assetPath)) {
            val oldest = map.entries.iterator().next().key
            map.remove(oldest)
        }
        map[assetPath] = aspectRatio
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

internal fun computeAssetAspectRatioFromBounds(width: Int, height: Int): Float? {
    if (width <= 0 || height <= 0) return null
    val ratio = width.toFloat() / height.toFloat()
    return ratio.takeIf { it.isFinite() && it > 0f }
}

internal fun readAssetImageAspectRatioOrNull(context: Context, assetPath: String): Float? {
    return try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(assetPath).use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
        computeAssetAspectRatioFromBounds(options.outWidth, options.outHeight)
    } catch (_: Exception) {
        null
    }
}

internal fun decodeAssetImageBitmapOrNull(context: Context, assetPath: String): Bitmap? {
    return try {
        context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun ExerciseMediaDisplay(
    packFolder: String,
    mediaType: String,
    mediaFolder: String,
    mediaList: List<ExerciseMediaEntity>,
    ioDispatcher: CoroutineDispatcher,
    videoPlayerFactory: () -> VideoPlayerHandle = { RealVideoPlayerHandle() }
) {
    val context = LocalContext.current

    if (mediaList.isEmpty() || mediaType == "NONE") {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            NoMediaPlaceholder()
        }
        return
    }

    if (mediaType == "VIDEO") {
        val fileName = mediaList.first().file
        val assetPath = buildMediaAssetPath(packFolder, mediaFolder, fileName)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            VideoMediaDisplay(
                assetPath = assetPath,
                modifier = Modifier.fillMaxSize(),
                playerFactory = videoPlayerFactory
            )
        }
        return
    }

    if (mediaType == "GIF") {
        val fileName = mediaList.first().file
        val assetPath = buildMediaAssetPath(packFolder, mediaFolder, fileName)
        val displayMode = resolveGifDisplayMode(Build.VERSION.SDK_INT)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {

        if (displayMode == com.example.workouts.domain.GifDisplayMode.ANIMATED && Build.VERSION.SDK_INT >= 28) {
            var animatedDrawable by remember { mutableStateOf<AnimatedImageDrawable?>(null) }
            val lifecycleOwner = LocalLifecycleOwner.current
            val playbackHolder = remember { GifPlaybackStateHolder() }

            // Lifecycle management wired to GifPlaybackStateHolder
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    playbackHolder.onLifecycleEvent(event)
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    playbackHolder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
                }
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    playbackHolder.dispose()
                }
            }

            LaunchedEffect(assetPath) {
                val drawable = try {
                    // Read asset bytes on IO dispatcher
                    val bytes = withContext(Dispatchers.IO) {
                        context.assets.open(assetPath).use { it.readBytes() }
                    }

                    // Decode and configure source on main thread
                    val byteBuffer = ByteBuffer.wrap(bytes)
                    val source = ImageDecoder.createSource(byteBuffer)
                    val decoded = ImageDecoder.decodeDrawable(source)

                    if (decoded is AnimatedImageDrawable) {
                        decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    }
                    decoded
                } catch (_: Exception) {
                    null
                }

                val anim = drawable as? AnimatedImageDrawable
                animatedDrawable = anim

                val controller = anim?.let { AnimatedDrawablePlaybackController(it) }
                playbackHolder.attachController(controller)
            }

            val currentDrawable = animatedDrawable
            if (currentDrawable != null) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setImageDrawable(currentDrawable)
                            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                                override fun onViewAttachedToWindow(v: View) {
                                    if (playbackHolder.isPlaying) {
                                        currentDrawable.start()
                                    }
                                }
                                override fun onViewDetachedFromWindow(v: View) {}
                            })
                        }
                    },
                    update = { view ->
                        if (view.drawable != currentDrawable) {
                            view.setImageDrawable(currentDrawable)
                        }
                        if (playbackHolder.isPlaying && !currentDrawable.isRunning) {
                            currentDrawable.start()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val stillBitmap = remember(assetPath) {
                    try {
                        context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (stillBitmap != null) {
                    Image(
                        bitmap = stillBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.content_desc_exercise_media),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    NoMediaPlaceholder()
                }
            }
        } else {
            // Android 26-27 still frame fallback
            val bitmap = remember(assetPath) {
                try {
                    context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
                } catch (_: Exception) {
                    null
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.content_desc_exercise_media),
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                NoMediaPlaceholder()
            }
        }
        }
    } else {
        // PHOTOS: cross-fade loop between images every 1.5s without blocking the main thread
        val mediaKey = remember(packFolder, mediaFolder, mediaList) {
            mediaList.joinToString("|") { it.file }
        }
        var currentIndex by remember(mediaKey) { mutableIntStateOf(0) }
        var displayedBitmap by remember(mediaKey) { mutableStateOf<Bitmap?>(null) }
        var hasFinishedInitialLoad by remember(mediaKey) { mutableStateOf(false) }

        LaunchedEffect(mediaKey) {
            if (mediaList.size > 1) {
                while (true) {
                    delay(1500)
                    currentIndex = (currentIndex + 1) % mediaList.size
                }
            }
        }

        val currentFile = mediaList.getOrNull(currentIndex)?.file
        LaunchedEffect(packFolder, mediaFolder, currentFile, ioDispatcher) {
            if (currentFile != null) {
                val assetPath = buildMediaAssetPath(packFolder, mediaFolder, currentFile)
                val decoded = withContext(ioDispatcher) {
                    decodeAssetImageBitmapOrNull(context, assetPath)
                }
                if (decoded != null) {
                    displayedBitmap = decoded
                } else if (!hasFinishedInitialLoad) {
                    displayedBitmap = null
                }
                hasFinishedInitialLoad = true
            } else {
                displayedBitmap = null
                hasFinishedInitialLoad = true
            }
        }

        when {
            displayedBitmap != null -> {
                Crossfade(
                    targetState = displayedBitmap,
                    animationSpec = tween(400),
                    label = "ExercisePhotoCrossfade"
                ) { bmp ->
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.content_desc_exercise_media),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            hasFinishedInitialLoad -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    NoMediaPlaceholder()
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {}
            }
        }
    }
}

@Composable
internal fun NoMediaPlaceholder() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing8)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_tab_workouts),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(64.dp)
        )
        Text(
            text = stringResource(R.string.exercise_no_animation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}
