package com.example.workouts.ui.bodymap

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.workouts.domain.BodyFigureParseResult
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.parseBodyFigure

fun loadFigureAsset(context: Context, gender: FigureGender, side: FigureSide): String? {
    val genderName = if (gender == FigureGender.FEMALE) "female" else "male"
    val sideName = if (side == FigureSide.BACK) "back" else "front"
    val path = "bodymap/${genderName}_$sideName.json"
    return try {
        context.assets.open(path).bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun BodyMapFigure(
    gender: FigureGender,
    side: FigureSide,
    selectedRegion: MuscleRegion?,
    onRegionSelected: (MuscleRegion) -> Unit,
    modifier: Modifier = Modifier,
    regionFillOverrides: Map<MuscleRegion, Color> = emptyMap(),
    preserveOverrideFillWhenSelected: Boolean = false,
    emphasizeSelection: Boolean = false
) {
    val context = LocalContext.current

    val preparedFigure: PreparedFigure? = remember(gender, side) {
        val json = loadFigureAsset(context, gender, side)
        if (json != null) {
            when (val parseResult = parseBodyFigure(json)) {
                is BodyFigureParseResult.Success -> prepareFigure(parseResult.figure)
                else -> null
            }
        } else {
            null
        }
    }

    if (preparedFigure == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(24.dp)
                .testTag("muscle_map_fallback"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.error_figure_load_fallback),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val viewBox = preparedFigure.figure.viewBox
    val aspect = viewBox.aspectRatio
    val palette = computeBodyMapPalette(MaterialTheme.colorScheme)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val drawSteps = remember(preparedFigure, selectedRegion, emphasizeSelection) {
        val regionIsSelected = preparedFigure.preparedRegions.map {
            it.muscleRegion != null && it.muscleRegion == selectedRegion
        }
        val regionIsTappable = preparedFigure.preparedRegions.map { it.isTappable }
        planBodyMapDrawOrder(
            regionIsSelected = regionIsSelected,
            regionIsTappable = regionIsTappable,
            emphasizeSelection = emphasizeSelection
        )
    }

    val viewDesc = stringResource(
        if (side == FigureSide.FRONT) R.string.content_desc_muscle_map_front else R.string.content_desc_muscle_map_back
    )
    val fullDesc = if (selectedRegion != null) {
        val regName = stringResource(selectedRegion.titleRes)
        stringResource(R.string.content_desc_muscle_map_selected, viewDesc, regName)
    } else {
        viewDesc
    }

    Box(
        modifier = modifier
            .aspectRatio(aspect, matchHeightConstraintsFirst = true)
            .semantics { contentDescription = fullDesc }
            .testTag("muscle_map_figure")
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(preparedFigure) {
                    detectTapGestures { offset ->
                        val (vx, vy) = preparedFigure.screenToViewBox(
                            offset.x,
                            offset.y,
                            size.width.toFloat(),
                            size.height.toFloat()
                        )
                        val transform = computeFigureTransform(
                            size.width.toFloat(),
                            size.height.toFloat(),
                            viewBox
                        )
                        val toleranceViewBox = dpToViewBoxRadius(
                            toleranceDp = BODY_MAP_TAP_TOLERANCE_DP,
                            density = density,
                            figureScale = transform.scale
                        )
                        val hit = preparedFigure.hitTestWithTolerance(vx, vy, toleranceViewBox)
                        if (hit != null) {
                            onRegionSelected(hit)
                        }
                    }
                }
        ) {
            val transform = computeFigureTransform(size.width, size.height, viewBox)
            if (transform.scale <= 0f) return@Canvas

            val contrastEdgeColor = bodyMapSelectedOutlineEdgeColor(isDark)
            val contrastEdgeExtraPx = 1.5.dp.toPx() / transform.scale

            translate(left = transform.offsetX, top = transform.offsetY) {
                scale(transform.scale, transform.scale, pivot = Offset.Zero) {
                    translate(left = -viewBox.minX, top = -viewBox.minY) {
                        for (step in drawSteps) {
                            val region = preparedFigure.preparedRegions[step.regionIndex]
                            val isSelected = region.muscleRegion != null && region.muscleRegion == selectedRegion
                            val overrideFill = region.muscleRegion?.let { regionFillOverrides[it] }
                            val fillColor = when {
                                isSelected && preserveOverrideFillWhenSelected && overrideFill != null -> overrideFill
                                isSelected && preserveOverrideFillWhenSelected -> palette.neutralFill
                                isSelected -> palette.selectedFill
                                overrideFill != null -> overrideFill
                                region.isTappable -> palette.neutralFill
                                else -> palette.nonMuscleFill
                            }
                            val strokeColor = bodyMapStrokeColor(step.strokeRole, palette)
                            val strokeWidth = bodyMapStrokeWidthDp(step.strokeRole).toPx() / transform.scale

                            for (path in region.paths) {
                                if (step.drawFill) {
                                    drawPath(
                                        path = path.composePath,
                                        color = fillColor,
                                        style = Fill
                                    )
                                }
                                if (step.drawStroke && step.drawContrastEdge) {
                                    drawPath(
                                        path = path.composePath,
                                        color = contrastEdgeColor,
                                        style = Stroke(width = strokeWidth + contrastEdgeExtraPx)
                                    )
                                }
                                if (step.drawStroke) {
                                    drawPath(
                                        path = path.composePath,
                                        color = strokeColor,
                                        style = Stroke(width = strokeWidth)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
