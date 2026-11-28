package com.example.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val COMPACT_HEIGHT_BREAKPOINT: Dp = 480.dp
val COMPACT_RAIL_MIN_WIDTH: Dp = 480.dp
val TWO_PANE_MIN_WIDTH: Dp = 600.dp
val TWO_PANE_MIN_PANE_WIDTH: Dp = 280.dp
private val EXERCISE_DETAIL_MIN_MEDIA_SIDE: Dp = 120.dp

const val PHOTO_PLACEHOLDER_ASPECT_RATIO: Float = 1.5f
const val WORKOUTS_TWO_PANE_LEFT_FRACTION: Float = 0.45f
const val WORKOUTS_TWO_PANE_RIGHT_FRACTION: Float = 0.55f
val WORKOUTS_TWO_PANE_GAP: Dp = 12.dp
val WORKOUTS_TWO_PANE_RESERVED_CONTROLS_HEIGHT: Dp = 72.dp
val WORKOUTS_TWO_PANE_VIEWPORT_MIN_HEIGHT: Dp = 180.dp
val WORKOUTS_TWO_PANE_VIEWPORT_MAX_HEIGHT: Dp = 300.dp

data class ExerciseDetailTwoPaneMetrics(
    val mediaSide: Dp,
    val rightPaneWidth: Dp
)

data class ExerciseDetailTwoPaneSize(
    val mediaWidth: Dp,
    val mediaHeight: Dp,
    val rightPaneWidth: Dp
)

/**
 * Returns true only for compact-height, wide enough windows (e.g. phones in landscape or wide
 * short split-screen panes). Narrow split-screen panes (< 480 dp wide) and portrait screens
 * (>= 480 dp tall) return false so they preserve portrait bottom-bar and layout behavior.
 */
fun isLandscapeCompactWindow(maxWidth: Dp, maxHeight: Dp): Boolean {
    return maxHeight < COMPACT_HEIGHT_BREAKPOINT && maxWidth >= COMPACT_RAIL_MIN_WIDTH
}

/**
 * Computes fixed viewport/figure height for Workouts > Library landscape two-pane mode.
 * Leaves at least [WORKOUTS_TWO_PANE_RESERVED_CONTROLS_HEIGHT] for card padding and the
 * immediate 2D|3D mode switch + collapse bar while giving the 3D/2D body hero height.
 */
fun computeWorkoutsLandscapeViewportHeight(paneHeight: Dp): Dp {
    return (paneHeight - WORKOUTS_TWO_PANE_RESERVED_CONTROLS_HEIGHT).coerceIn(
        minimumValue = WORKOUTS_TWO_PANE_VIEWPORT_MIN_HEIGHT,
        maximumValue = WORKOUTS_TWO_PANE_VIEWPORT_MAX_HEIGHT
    )
}

/**
 * Computes square media side and remaining right-pane width for Exercise Detail two-pane mode.
 * Returns null if the content bounds do not allow a comfortable media square and a >= 280 dp right pane.
 */
fun computeExerciseDetailTwoPaneMetricsOrNull(
    contentMaxWidth: Dp,
    contentMaxHeight: Dp,
    horizontalPadding: Dp = 32.dp,
    paneGap: Dp = 16.dp,
    verticalPadding: Dp = 16.dp
): ExerciseDetailTwoPaneMetrics? {
    val size = computeExerciseDetailMediaSizeOrNull(
        contentMaxWidth = contentMaxWidth,
        contentMaxHeight = contentMaxHeight,
        mediaAspectRatio = 1f,
        horizontalPadding = horizontalPadding,
        paneGap = paneGap,
        verticalPadding = verticalPadding
    ) ?: return null
    return ExerciseDetailTwoPaneMetrics(
        mediaSide = size.mediaWidth,
        rightPaneWidth = size.rightPaneWidth
    )
}

/**
 * Computes media box dimensions matching [mediaAspectRatio] (width / height) fitted inside both
 * the left-pane width budget (45% of [contentMaxWidth]) and vertical budget
 * ([contentMaxHeight] - [verticalPadding]), returning null if either media axis is too small
 * or the remaining right pane would fall below [TWO_PANE_MIN_PANE_WIDTH].
 */
fun computeExerciseDetailMediaSizeOrNull(
    contentMaxWidth: Dp,
    contentMaxHeight: Dp,
    mediaAspectRatio: Float,
    horizontalPadding: Dp = 32.dp,
    paneGap: Dp = 16.dp,
    verticalPadding: Dp = 16.dp
): ExerciseDetailTwoPaneSize? {
    val safeAspect = mediaAspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
    val maxHeightForMedia = (contentMaxHeight - verticalPadding).coerceAtLeast(0.dp)
    val maxWidthForMedia = (contentMaxWidth * 0.45f).coerceAtLeast(0.dp)
    if (maxHeightForMedia <= 0.dp || maxWidthForMedia <= 0.dp) return null

    val maxWidthFromHeight = maxHeightForMedia * safeAspect
    val mediaWidth: Dp
    val mediaHeight: Dp
    if (maxWidthFromHeight <= maxWidthForMedia) {
        mediaHeight = maxHeightForMedia
        mediaWidth = maxWidthFromHeight
    } else {
        mediaWidth = maxWidthForMedia
        mediaHeight = maxWidthForMedia / safeAspect
    }

    val rightPaneWidth = contentMaxWidth - horizontalPadding - paneGap - mediaWidth
    return if (
        mediaWidth >= EXERCISE_DETAIL_MIN_MEDIA_SIDE &&
        mediaHeight >= EXERCISE_DETAIL_MIN_MEDIA_SIDE &&
        rightPaneWidth >= TWO_PANE_MIN_PANE_WIDTH
    ) {
        ExerciseDetailTwoPaneSize(
            mediaWidth = mediaWidth,
            mediaHeight = mediaHeight,
            rightPaneWidth = rightPaneWidth
        )
    } else {
        null
    }
}

/**
 * Computes left/right pane widths for fixed-split two-pane layouts (e.g. Muscle 3D Lab 45% / 55%).
 * Returns null if either pane would fall below [TWO_PANE_MIN_PANE_WIDTH] after gaps and padding.
 */
fun computeTwoPaneSplitWidthsOrNull(
    contentMaxWidth: Dp,
    horizontalPadding: Dp = 32.dp,
    paneGap: Dp = 12.dp,
    leftFraction: Float = 0.45f
): Pair<Dp, Dp>? {
    val usableWidth = (contentMaxWidth - horizontalPadding - paneGap).coerceAtLeast(0.dp)
    val leftWidth = usableWidth * leftFraction
    val rightWidth = usableWidth - leftWidth
    return if (leftWidth >= TWO_PANE_MIN_PANE_WIDTH && rightWidth >= TWO_PANE_MIN_PANE_WIDTH) {
        leftWidth to rightWidth
    } else {
        null
    }
}
