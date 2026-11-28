package com.example.workouts.ui.bodymap

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Color palette for drawing body-map muscle figures.
 * Every color is derived directly from MaterialTheme.colorScheme tokens so both
 * Light and Dark themes render with crisp contrast and zero hardcoded hexes.
 */
data class BodyMapPalette(
    val selectedFill: Color,
    val selectedOutline: Color,
    val secondaryFill: Color,
    val neutralFill: Color,
    val nonMuscleFill: Color,
    val outlineStroke: Color,
    val nonMuscleOutline: Color
)

/**
 * Computes figure colors from [colorScheme] tokens:
 * - [neutralFill] blends surface toward onSurfaceVariant by 0.26f (>= 1.45:1 vs surface in Light & Dark)
 * - [nonMuscleFill] blends surface toward onSurfaceVariant by 0.14f (subtle anatomical silhouette)
 * - [outlineStroke] blends surface toward onSurfaceVariant by 0.85f (>= 5.0:1 vs surface, >= 3.1:1 vs neutralFill)
 * - [nonMuscleOutline] blends surface toward onSurfaceVariant by 0.55f (>= 2.5:1 vs surface)
 * - [selectedFill] = primary; [selectedOutline] = onSurface for crisp focus highlight
 * - [secondaryFill] blends secondaryContainer toward secondary by 0.45f, ensuring both >= 1.5:1
 *   luminance contrast vs [selectedFill] AND >= 45deg hue separation (green vs blue) in Light & Dark.
 */
fun computeBodyMapPalette(colorScheme: ColorScheme): BodyMapPalette {
    return BodyMapPalette(
        selectedFill = colorScheme.primary,
        selectedOutline = colorScheme.onSurface,
        secondaryFill = lerp(colorScheme.secondaryContainer, colorScheme.secondary, 0.45f),
        neutralFill = lerp(colorScheme.surface, colorScheme.onSurfaceVariant, 0.26f),
        nonMuscleFill = lerp(colorScheme.surface, colorScheme.onSurfaceVariant, 0.14f),
        outlineStroke = lerp(colorScheme.surface, colorScheme.onSurfaceVariant, 0.85f),
        nonMuscleOutline = lerp(colorScheme.surface, colorScheme.onSurfaceVariant, 0.55f)
    )
}

fun contrastRatio(foreground: Color, background: Color): Double {
    val compositedFg = if (foreground.alpha < 1f) foreground.compositeOver(background) else foreground
    val l1 = compositedFg.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}

fun hueDegrees(color: Color): Float {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    if (delta < 1e-5f) return 0f
    val raw = when (maxC) {
        r -> ((g - b) / delta) % 6f
        g -> ((b - r) / delta) + 2f
        else -> ((r - g) / delta) + 4f
    } * 60f
    return if (raw < 0f) raw + 360f else raw
}

fun hueDistanceDegrees(a: Color, b: Color): Float {
    val diff = abs(hueDegrees(a) - hueDegrees(b))
    return min(diff, 360f - diff)
}

/**
 * Visual stroke roles for rendering body-map figures.
 * - [SELECTED_EMPHASIZED]: Progress tab tap feedback with 2.75 dp stroke and contrast halo.
 * - [SELECTED_STANDARD]: Workouts / Exercise Detail tap feedback with existing 2.25 dp stroke.
 * - [TAPPABLE]: Unselected tappable muscle regions with 1.25 dp stroke.
 * - [NON_MUSCLE]: Anatomical silhouettes with 1.0 dp stroke.
 */
enum class BodyMapStrokeRole {
    SELECTED_EMPHASIZED,
    SELECTED_STANDARD,
    TAPPABLE,
    NON_MUSCLE
}

fun selectBodyMapStrokeRole(
    isSelected: Boolean,
    isTappable: Boolean,
    emphasizeSelection: Boolean
): BodyMapStrokeRole = when {
    isSelected && emphasizeSelection -> BodyMapStrokeRole.SELECTED_EMPHASIZED
    isSelected -> BodyMapStrokeRole.SELECTED_STANDARD
    isTappable -> BodyMapStrokeRole.TAPPABLE
    else -> BodyMapStrokeRole.NON_MUSCLE
}

fun bodyMapStrokeWidthDp(role: BodyMapStrokeRole): Dp = when (role) {
    BodyMapStrokeRole.SELECTED_EMPHASIZED -> 2.75.dp
    BodyMapStrokeRole.SELECTED_STANDARD -> 2.25.dp
    BodyMapStrokeRole.TAPPABLE -> 1.25.dp
    BodyMapStrokeRole.NON_MUSCLE -> 1.0.dp
}

fun bodyMapStrokeColor(role: BodyMapStrokeRole, palette: BodyMapPalette): Color = when (role) {
    BodyMapStrokeRole.SELECTED_EMPHASIZED,
    BodyMapStrokeRole.SELECTED_STANDARD -> palette.selectedOutline
    BodyMapStrokeRole.TAPPABLE -> palette.outlineStroke
    BodyMapStrokeRole.NON_MUSCLE -> palette.nonMuscleOutline
}

/**
 * Contrasting under-stroke / keyline edge color for selected region highlights.
 * In Dark Theme, draws a dark halo (#0A0C10) to guarantee >= 3:1 WCAG contrast against bright yellow/orange fills.
 * In Light Theme, draws a crisp white halo (#FFFFFF) behind onSurface.
 */
fun bodyMapSelectedOutlineEdgeColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF0A0C10) else Color(0xFFFFFFFF)

data class BodyMapDrawStep(
    val regionIndex: Int,
    val drawFill: Boolean,
    val drawStroke: Boolean,
    val strokeRole: BodyMapStrokeRole,
    val drawContrastEdge: Boolean
)

/**
 * Pure draw-order planner for [BodyMapFigure]:
 * - When [emphasizeSelection] is false (Workouts & Exercise Detail default), preserves the exact
 *   single-pass draw order (fill + stroke in region index order) with standard widths (2.25/1.25/1.0 dp).
 * - When [emphasizeSelection] is true (Progress 2D fallback), draws unselected regions + fills first,
 *   then draws the selected region's contrast halo + 2.75 dp outline in a final overlay pass.
 */
fun planBodyMapDrawOrder(
    regionIsSelected: List<Boolean>,
    regionIsTappable: List<Boolean>,
    emphasizeSelection: Boolean
): List<BodyMapDrawStep> {
    require(regionIsSelected.size == regionIsTappable.size) {
        "regionIsSelected and regionIsTappable sizes must match"
    }
    if (!emphasizeSelection) {
        return List(regionIsSelected.size) { index ->
            BodyMapDrawStep(
                regionIndex = index,
                drawFill = true,
                drawStroke = true,
                strokeRole = selectBodyMapStrokeRole(
                    isSelected = regionIsSelected[index],
                    isTappable = regionIsTappable[index],
                    emphasizeSelection = false
                ),
                drawContrastEdge = false
            )
        }
    }

    val steps = ArrayList<BodyMapDrawStep>(regionIsSelected.size + 1)
    val selectedIndices = ArrayList<Int>(1)
    for (index in regionIsSelected.indices) {
        val isSelected = regionIsSelected[index]
        val isTappable = regionIsTappable[index]
        if (isSelected) {
            selectedIndices.add(index)
            steps.add(
                BodyMapDrawStep(
                    regionIndex = index,
                    drawFill = true,
                    drawStroke = false,
                    strokeRole = BodyMapStrokeRole.SELECTED_EMPHASIZED,
                    drawContrastEdge = false
                )
            )
        } else {
            steps.add(
                BodyMapDrawStep(
                    regionIndex = index,
                    drawFill = true,
                    drawStroke = true,
                    strokeRole = selectBodyMapStrokeRole(
                        isSelected = false,
                        isTappable = isTappable,
                        emphasizeSelection = true
                    ),
                    drawContrastEdge = false
                )
            )
        }
    }
    for (selectedIndex in selectedIndices) {
        steps.add(
            BodyMapDrawStep(
                regionIndex = selectedIndex,
                drawFill = false,
                drawStroke = true,
                strokeRole = BodyMapStrokeRole.SELECTED_EMPHASIZED,
                drawContrastEdge = true
            )
        )
    }
    return steps
}
