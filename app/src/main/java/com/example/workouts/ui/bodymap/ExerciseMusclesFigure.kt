package com.example.workouts.ui.bodymap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dFacingRule
import com.example.muscle3d.domain.Muscle3dRegionVisibilityState
import com.example.muscle3d.domain.Muscle3dStyleResolver
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.SubmuscleMap
import com.example.workouts.ui.components.MuscleInfoCard
import com.example.muscle3d.ui.FilamentMuscleViewportFactory
import com.example.muscle3d.ui.Muscle3dRenderMode
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.muscle3d.ui.ResumedOnly3dViewportHost
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workouts.domain.BodyFigureParseResult
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.parseBodyFigure
import com.example.workouts.ui.Muscle3dTappedCaption

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseMusclesFigure(
    primaryRegions: Set<MuscleRegion>,
    secondaryRegions: Set<MuscleRegion>,
    gender: FigureGender = FigureGender.MALE,
    modifier: Modifier = Modifier,
    displayMode: MuscleMapDisplayMode = MuscleMapDisplayMode.MODE_2D,
    bundle3dState: Muscle3dBundleState = Muscle3dBundleState.Idle,
    initialYawRad: Double = Muscle3dFacingRule.FRONT_YAW_RAD,
    tappedMeshCaption: Muscle3dTappedCaption? = null,
    autoPeeledRegions: Set<MuscleRegion> = emptySet(),
    isLayerPeelActive: Boolean = true,
    regionVisibility: Muscle3dRegionVisibilityState = Muscle3dRegionVisibilityState(),
    viewportHeight3d: Dp = MUSCLE_3D_VIEWPORT_MAX_HEIGHT_DP,
    viewportFactory: Muscle3dViewportFactory = FilamentMuscleViewportFactory,
    onDisplayModeSelected: ((MuscleMapDisplayMode) -> Unit)? = null,
    on3dMeshPicked: (Int) -> Unit = {},
    on3dRendererError: () -> Unit = {},
    onToggleLayerPeel: (Boolean) -> Unit = {},
    on3dToggleIsolate: () -> Unit = {},
    on3dToggleHide: () -> Unit = {},
    on3dShowAll: () -> Unit = {},
    muscleMappingMode: MuscleMappingMode = MuscleMappingMode.GROUPS,
    usesDetailedExerciseHighlight: Boolean = false,
    detailedPrimaryMeshes: Set<String> = emptySet(),
    detailedSecondaryMeshes: Set<String> = emptySet(),
    tappedSubmuscleMeshes: Set<String> = emptySet(),
    submuscleMap: SubmuscleMap? = null,
    tappedMuscleInfo: MuscleInfoEntry? = null,
    isMuscleInfoExpanded: Boolean? = null,
    onToggleMuscleInfoExpanded: (() -> Unit)? = null
) {
    if (primaryRegions.isEmpty() && secondaryRegions.isEmpty()) {
        return
    }

    val internalExpanded = rememberSaveable { mutableStateOf(false) }
    val effectiveExpanded = isMuscleInfoExpanded ?: internalExpanded.value
    val effectiveOnToggle = onToggleMuscleInfoExpanded ?: { internalExpanded.value = !internalExpanded.value }

    val context = LocalContext.current

    val frontFigure: PreparedFigure? = remember(gender) {
        val json = loadFigureAsset(context, gender, FigureSide.FRONT)
        if (json != null) {
            when (val r = parseBodyFigure(json)) {
                is BodyFigureParseResult.Success -> prepareFigure(r.figure)
                else -> null
            }
        } else null
    }

    val backFigure: PreparedFigure? = remember(gender) {
        val json = loadFigureAsset(context, gender, FigureSide.BACK)
        if (json != null) {
            when (val r = parseBodyFigure(json)) {
                is BodyFigureParseResult.Success -> prepareFigure(r.figure)
                else -> null
            }
        } else null
    }

    val show2dFallback = displayMode == MuscleMapDisplayMode.MODE_3D &&
        bundle3dState is Muscle3dBundleState.Error
    val show2dFigures = displayMode == MuscleMapDisplayMode.MODE_2D || show2dFallback

    if (show2dFigures && frontFigure == null && backFigure == null) {
        return
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = computeBodyMapPalette(colorScheme)
    val stylePalette3d = remember(colorScheme) { computeMuscle3dStylePalette(colorScheme) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("exercise_trained_muscles_card"),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.title_trained_muscles),
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(Spacing12))

            if (show2dFallback) {
                Muscle3dFallbackErrorLine(error = (bundle3dState as Muscle3dBundleState.Error).error)
                Spacer(modifier = Modifier.height(Spacing8))
            }

            if (show2dFigures) {
                // Two figures side-by-side: Front and Back
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (frontFigure != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.action_toggle_front),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            StaticMiniFigure(
                                preparedFigure = frontFigure,
                                primaryRegions = primaryRegions,
                                secondaryRegions = secondaryRegions,
                                palette = palette,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .aspectRatio(
                                        frontFigure.figure.viewBox.aspectRatio,
                                        matchHeightConstraintsFirst = true
                                    )
                                    .testTag("exercise_muscles_front_figure")
                            )
                        }
                    }

                    if (backFigure != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.action_toggle_back),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            StaticMiniFigure(
                                preparedFigure = backFigure,
                                primaryRegions = primaryRegions,
                                secondaryRegions = secondaryRegions,
                                palette = palette,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .aspectRatio(
                                        backFigure.figure.viewBox.aspectRatio,
                                        matchHeightConstraintsFirst = true
                                    )
                                    .testTag("exercise_muscles_back_figure")
                            )
                        }
                    }
                }
            } else {
                when (bundle3dState) {
                    is Muscle3dBundleState.Idle,
                    is Muscle3dBundleState.Loading -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(stylePalette3d.backgroundArgb),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(viewportHeight3d)
                                .testTag("exercise_detail_muscle_3d_loading")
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
                        val tappedRegion = tappedMeshCaption?.region
                        val effectivePeeledRegions = if (isLayerPeelActive) autoPeeledRegions else emptySet()
                        val nodeStyles = remember(
                            bundle3dState.metadata,
                            bundle3dState.meshMap,
                            primaryRegions,
                            secondaryRegions,
                            tappedRegion,
                            muscleMappingMode,
                            usesDetailedExerciseHighlight,
                            detailedPrimaryMeshes,
                            detailedSecondaryMeshes,
                            tappedSubmuscleMeshes,
                            submuscleMap
                        ) {
                            if (muscleMappingMode == MuscleMappingMode.DETAILED) {
                                val resolvedSelectedMeshes = when {
                                    tappedSubmuscleMeshes.isNotEmpty() -> tappedSubmuscleMeshes
                                    tappedRegion != null -> bundle3dState.meshMap.meshesOf(tappedRegion).toSet()
                                    else -> emptySet()
                                }
                                val resolvedPrimaryMeshes = if (usesDetailedExerciseHighlight) {
                                    detailedPrimaryMeshes
                                } else {
                                    primaryRegions.flatMap { bundle3dState.meshMap.meshesOf(it) }.toSet()
                                }
                                val resolvedSecondaryMeshes = if (usesDetailedExerciseHighlight) {
                                    detailedSecondaryMeshes
                                } else {
                                    secondaryRegions.flatMap { bundle3dState.meshMap.meshesOf(it) }.toSet()
                                }
                                Muscle3dStyleResolver.resolveForExactMeshes(
                                    meshes = bundle3dState.metadata.meshNodes,
                                    primaryMeshes = resolvedPrimaryMeshes,
                                    secondaryMeshes = resolvedSecondaryMeshes,
                                    selectedMeshes = resolvedSelectedMeshes,
                                    submuscleMap = submuscleMap
                                )
                            } else {
                                Muscle3dStyleResolver.resolveNodeStyles(
                                    meshes = bundle3dState.metadata.meshNodes,
                                    meshMap = bundle3dState.meshMap,
                                    primaryRegions = primaryRegions,
                                    secondaryRegions = secondaryRegions,
                                    selectedRegions = setOfNotNull(tappedRegion)
                                )
                            }
                        }
                        val visibleIndices = remember(
                            bundle3dState.metadata,
                            bundle3dState.meshMap,
                            regionVisibility,
                            effectivePeeledRegions
                        ) {
                            regionVisibility.visibleNodeIndices(
                                meshes = bundle3dState.metadata.meshNodes,
                                meshMap = bundle3dState.meshMap,
                                peeledRegions = effectivePeeledRegions
                            )
                        }
                        val viewportState = Muscle3dViewportState(
                            glbPayload = null,
                            meshes = bundle3dState.metadata.meshNodes,
                            selectedNodeIndex = null,
                            visibleNodeIndices = visibleIndices,
                            backgroundColorArgb = stylePalette3d.backgroundArgb,
                            highlightColorArgb = stylePalette3d.primaryArgb,
                            resetCameraTrigger = 0,
                            glbAssetPath = bundle3dState.glbAssetPath,
                            renderMode = Muscle3dRenderMode.RegionStyled(
                                nodeStyles = nodeStyles,
                                palette = stylePalette3d
                            ),
                            initialYawRad = initialYawRad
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
                            color = Color(stylePalette3d.backgroundArgb),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(viewportHeight3d)
                                .clip(RoundedCornerShape(12.dp))
                                .semantics { contentDescription = viewportDesc }
                                .testTag("exercise_detail_muscle_3d_container")
                        ) {
                            ResumedOnly3dViewportHost(
                                viewportFactory = viewportFactory,
                                state = viewportState,
                                callbacks = callbacks,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (autoPeeledRegions.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            Muscle3dLayerPeelRow(
                                peeledRegions = autoPeeledRegions,
                                isPeelActive = isLayerPeelActive,
                                onTogglePeel = onToggleLayerPeel,
                                rowTestTag = "exercise_detail_3d_peel_row",
                                labelTestTag = "exercise_detail_3d_peel_label",
                                switchTestTag = "exercise_detail_3d_peel_switch"
                            )
                        }

                        if (tappedMeshCaption != null) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            val captionText = if (
                                muscleMappingMode == MuscleMappingMode.DETAILED &&
                                tappedMeshCaption.submuscleGroupLabels.isNotEmpty()
                            ) {
                                stringResource(
                                    R.string.muscle_3d_caption_mapped,
                                    tappedMeshCaption.rawMeshName,
                                    tappedMeshCaption.submuscleGroupLabels.joinToString(", ")
                                )
                            } else if (tappedMeshCaption.region != null) {
                                stringResource(
                                    R.string.muscle_3d_caption_mapped,
                                    tappedMeshCaption.rawMeshName,
                                    stringResource(tappedMeshCaption.region.titleRes)
                                )
                            } else {
                                stringResource(
                                    R.string.muscle_3d_caption_unmapped,
                                    tappedMeshCaption.rawMeshName
                                )
                            }
                            Text(
                                text = captionText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("exercise_detail_3d_caption")
                            )
                        }

                        if (tappedMuscleInfo != null) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            MuscleInfoCard(
                                info = tappedMuscleInfo,
                                isExpanded = effectiveExpanded,
                                onToggleExpanded = effectiveOnToggle,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (tappedRegion != null || regionVisibility.hasOverrides) {
                            Spacer(modifier = Modifier.height(Spacing8))
                            Muscle3dRegionVisibilityControls(
                                activeRegion = tappedRegion,
                                visibilityState = regionVisibility,
                                canShowAll = regionVisibility.hasOverrides || effectivePeeledRegions.isNotEmpty(),
                                onToggleIsolate = on3dToggleIsolate,
                                onToggleHide = on3dToggleHide,
                                onShowAll = on3dShowAll,
                                rowTestTag = "exercise_detail_3d_visibility_controls",
                                isolateTestTag = "exercise_detail_3d_action_isolate",
                                hideTestTag = "exercise_detail_3d_action_hide",
                                showAllTestTag = "exercise_detail_3d_action_show_all"
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.muscle_3d_detail_orbit_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("exercise_detail_3d_hint")
                        )
                    }
                    is Muscle3dBundleState.Error -> Unit
                }
            }

            Spacer(modifier = Modifier.height(Spacing12))

            // Legend (FlowRow wraps cleanly at 320 dp and fontScale 2.0)
            val legendPrimaryColor = if (show2dFigures) palette.selectedFill else Color(stylePalette3d.primaryArgb)
            val legendSecondaryColor = if (show2dFigures) palette.secondaryFill else Color(stylePalette3d.secondaryArgb)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exercise_muscles_legend"),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                if (primaryRegions.isNotEmpty()) {
                    LegendItem(
                        color = legendPrimaryColor,
                        label = stringResource(R.string.legend_primary_muscles)
                    )
                }

                if (secondaryRegions.isNotEmpty()) {
                    LegendItem(
                        color = legendSecondaryColor,
                        label = stringResource(R.string.legend_secondary_muscles)
                    )
                }
            }

            if (onDisplayModeSelected != null) {
                Spacer(modifier = Modifier.height(Spacing12))
                MuscleMapModeSwitch(
                    mode = displayMode,
                    onModeSelected = onDisplayModeSelected
                )
            }
        }
    }
}

@Composable
private fun LegendItem(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StaticMiniFigure(
    preparedFigure: PreparedFigure,
    primaryRegions: Set<MuscleRegion>,
    secondaryRegions: Set<MuscleRegion>,
    palette: BodyMapPalette,
    modifier: Modifier = Modifier
) {
    val viewBox = preparedFigure.figure.viewBox

    Canvas(modifier = modifier) {
        val transform = computeFigureTransform(size.width, size.height, viewBox)
        if (transform.scale <= 0f) return@Canvas

        val strokeWidth = 1.0.dp.toPx() / transform.scale

        translate(left = transform.offsetX, top = transform.offsetY) {
            scale(transform.scale, transform.scale, pivot = Offset.Zero) {
                translate(left = -viewBox.minX, top = -viewBox.minY) {
                    for (region in preparedFigure.preparedRegions) {
                        val muscle = region.muscleRegion
                        val isPrimary = muscle != null && primaryRegions.contains(muscle)
                        val isSecondary = muscle != null && secondaryRegions.contains(muscle)

                        val fillColor = when {
                            isPrimary -> palette.selectedFill
                            isSecondary -> palette.secondaryFill
                            region.isTappable -> palette.neutralFill
                            else -> palette.nonMuscleFill
                        }
                        val outlineColor = when {
                            isPrimary || isSecondary -> palette.selectedOutline
                            region.isTappable -> palette.outlineStroke
                            else -> palette.nonMuscleOutline
                        }

                        for (path in region.paths) {
                            drawPath(
                                path = path.composePath,
                                color = fillColor,
                                style = Fill
                            )
                            drawPath(
                                path = path.composePath,
                                color = outlineColor,
                                style = Stroke(width = strokeWidth)
                            )
                        }
                    }
                }
            }
        }
    }
}
