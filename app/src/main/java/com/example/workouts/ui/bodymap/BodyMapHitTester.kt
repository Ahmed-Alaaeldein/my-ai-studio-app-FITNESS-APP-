package com.example.workouts.ui.bodymap

import android.graphics.RectF
import android.graphics.Region
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.ParsedFigure
import com.example.workouts.domain.ParsedRegion
import com.example.workouts.domain.ViewBox
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class PreparedPath(
    val composePath: Path,
    val androidPath: android.graphics.Path,
    val region: Region
)

class PreparedRegion(
    val slug: String,
    val muscleRegion: MuscleRegion?,
    val isTappable: Boolean,
    val paths: List<PreparedPath>
) {
    fun contains(x: Float, y: Float): Boolean {
        if (!isTappable) return false
        val ix = x.toInt()
        val iy = y.toInt()
        return paths.any { it.region.contains(ix, iy) }
    }
}

data class FigureTransform(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float
)

fun computeFigureTransform(
    canvasWidth: Float,
    canvasHeight: Float,
    viewBox: ViewBox
): FigureTransform {
    if (canvasWidth <= 0f || canvasHeight <= 0f || viewBox.width <= 0f || viewBox.height <= 0f) {
        return FigureTransform(scale = 1f, offsetX = 0f, offsetY = 0f)
    }
    val scale = minOf(canvasWidth / viewBox.width, canvasHeight / viewBox.height)
    val drawnWidth = viewBox.width * scale
    val drawnHeight = viewBox.height * scale
    val offsetX = (canvasWidth - drawnWidth) / 2f
    val offsetY = (canvasHeight - drawnHeight) / 2f
    return FigureTransform(scale = scale, offsetX = offsetX, offsetY = offsetY)
}

class PreparedFigure(
    val figure: ParsedFigure,
    val preparedRegions: List<PreparedRegion>
) {
    /**
     * Hit-tests point in viewBox coordinates (viewBoxX, viewBoxY).
     * Returns the matching MuscleRegion or null if no tappable muscle region contains the point.
     * Topmost region wins.
     */
    fun hitTest(viewBoxX: Float, viewBoxY: Float): MuscleRegion? {
        for (region in preparedRegions) {
            if (region.isTappable && region.contains(viewBoxX, viewBoxY)) {
                return region.muscleRegion
            }
        }
        return null
    }

    /**
     * Hit-tests with a circular tolerance radius in viewBox units.
     *
     * 1. A direct hit at ([viewBoxX], [viewBoxY]) always wins immediately.
     * 2. Otherwise samples 8 equally spaced directions across increasing rings up to
     *    [maxRadiusViewBox] and returns the first tappable region found.
     * 3. If multiple distinct tappable regions hit in the same ring, refines each winning ray
     *    toward the touch point and selects the region whose closest hit sample is nearest to
     *    ([viewBoxX], [viewBoxY]).
     * 4. Non-tappable regions (head, hair, hands, feet, ankles, knees) are never returned.
     */
    fun hitTestWithTolerance(
        viewBoxX: Float,
        viewBoxY: Float,
        maxRadiusViewBox: Float
    ): MuscleRegion? {
        hitTest(viewBoxX, viewBoxY)?.let { return it }
        if (!maxRadiusViewBox.isFinite() || maxRadiusViewBox <= 0f) return null

        var prevRadius = 0f
        for (ring in 1..TAP_TOLERANCE_RING_STEPS) {
            val radius = maxRadiusViewBox * (ring.toFloat() / TAP_TOLERANCE_RING_STEPS.toFloat())
            val ringHits = LinkedHashMap<MuscleRegion, Int>() // region -> first direction index hit
            for (dirIndex in 0 until TAP_TOLERANCE_DIRECTIONS) {
                val sx = viewBoxX + radius * RING_COS[dirIndex]
                val sy = viewBoxY + radius * RING_SIN[dirIndex]
                val region = hitTest(sx, sy)
                if (region != null && region !in ringHits) {
                    ringHits[region] = dirIndex
                }
            }

            if (ringHits.size == 1) {
                return ringHits.keys.first()
            }
            if (ringHits.size > 1) {
                var bestRegion: MuscleRegion? = null
                var bestDistSq = Float.POSITIVE_INFINITY
                for (dirIndex in 0 until TAP_TOLERANCE_DIRECTIONS) {
                    val cosA = RING_COS[dirIndex]
                    val sinA = RING_SIN[dirIndex]
                    val candidate = hitTest(viewBoxX + radius * cosA, viewBoxY + radius * sinA) ?: continue
                    // Binary search along this ray in [prevRadius, radius] to find the nearest hit sample
                    var lo = prevRadius
                    var hi = radius
                    repeat(TIE_BREAK_REFINE_STEPS) {
                        val mid = (lo + hi) * 0.5f
                        if (hitTest(viewBoxX + mid * cosA, viewBoxY + mid * sinA) == candidate) {
                            hi = mid
                        } else {
                            lo = mid
                        }
                    }
                    val dx = hi * cosA
                    val dy = hi * sinA
                    val distSq = dx * dx + dy * dy
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq
                        bestRegion = candidate
                    }
                }
                if (bestRegion != null) return bestRegion
            }
            prevRadius = radius
        }
        return null
    }

    /**
     * Converts touch coordinate from screen/canvas pixels to viewBox coordinates using centered
     * uniform scaling matching the rendered Canvas transform.
     */
    fun screenToViewBox(touchX: Float, touchY: Float, canvasWidth: Float, canvasHeight: Float): Pair<Float, Float> {
        val vb = figure.viewBox
        if (canvasWidth <= 0f || canvasHeight <= 0f || vb.width <= 0f || vb.height <= 0f) {
            return Pair(0f, 0f)
        }
        val transform = computeFigureTransform(canvasWidth, canvasHeight, vb)
        if (transform.scale <= 0f) return Pair(0f, 0f)
        val vx = vb.minX + (touchX - transform.offsetX) / transform.scale
        val vy = vb.minY + (touchY - transform.offsetY) / transform.scale
        return Pair(vx, vy)
    }
}

const val BODY_MAP_TAP_TOLERANCE_DP: Float = 12f
private const val TAP_TOLERANCE_RING_STEPS: Int = 4
private const val TAP_TOLERANCE_DIRECTIONS: Int = 8
private const val TIE_BREAK_REFINE_STEPS: Int = 6
private val RING_COS = FloatArray(TAP_TOLERANCE_DIRECTIONS) { idx ->
    cos(idx * (2.0 * PI / TAP_TOLERANCE_DIRECTIONS)).toFloat()
}
private val RING_SIN = FloatArray(TAP_TOLERANCE_DIRECTIONS) { idx ->
    sin(idx * (2.0 * PI / TAP_TOLERANCE_DIRECTIONS)).toFloat()
}

/**
 * Converts a tap tolerance radius in dp into SVG viewBox units using the display density
 * and the current [FigureTransform.scale].
 */
fun dpToViewBoxRadius(
    toleranceDp: Float,
    density: Float,
    figureScale: Float
): Float {
    if (!toleranceDp.isFinite() || toleranceDp <= 0f) return 0f
    if (!density.isFinite() || density <= 0f) return 0f
    if (!figureScale.isFinite() || figureScale <= 0f) return 0f
    return (toleranceDp * density) / figureScale
}

private val NON_TAPPABLE_SLUGS = setOf("head", "hair", "hands", "feet", "ankles", "knees")

/**
 * Prepares and caches Paths and android.graphics.Regions for a ParsedFigure.
 * Called once per figure, never per frame.
 */
fun prepareFigure(figure: ParsedFigure): PreparedFigure {
    val prepared = figure.regions.map { region ->
        val muscleRegion = MuscleRegion.fromSlug(region.slug)
        val isTappable = muscleRegion != null && !NON_TAPPABLE_SLUGS.contains(region.slug)
        val allPaths = region.allPaths

        val preparedPaths = allPaths.mapNotNull { d ->
            try {
                val composePath = PathParser().parsePathString(d).toPath()
                val androidPath = composePath.asAndroidPath()
                val bounds = RectF()
                androidPath.computeBounds(bounds, true)

                val clipRegion = Region(
                    bounds.left.toInt() - 2,
                    bounds.top.toInt() - 2,
                    bounds.right.toInt() + 2,
                    bounds.bottom.toInt() + 2
                )
                val regionObj = Region()
                regionObj.setPath(androidPath, clipRegion)

                PreparedPath(composePath, androidPath, regionObj)
            } catch (_: Exception) {
                null
            }
        }

        PreparedRegion(
            slug = region.slug,
            muscleRegion = muscleRegion,
            isTappable = isTappable,
            paths = preparedPaths
        )
    }

    return PreparedFigure(figure, prepared)
}
