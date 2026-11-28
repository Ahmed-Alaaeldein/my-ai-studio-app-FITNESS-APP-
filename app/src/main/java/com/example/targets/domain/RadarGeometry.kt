package com.example.targets.domain

import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure geometry and state calculation functions for the Day Report nutrient radar chart.
 * No Android platform imports.
 */

/**
 * Maps a percentage of target (0% - 125%+) to a radial fraction [0.0f, 1.0f].
 * Clamped so:
 * - 0% -> 0.0f
 * - 50% -> 0.4f
 * - 100% (target line) -> 0.8f
 * - 125% (outer boundary) -> 1.0f
 * - >125% -> clamped to 1.0f
 * - <0% -> clamped to 0.0f
 */
fun radiusFraction(percent: Double): Float {
    val clamped = percent.coerceIn(0.0, 125.0)
    return (clamped / 125.0).toFloat()
}

/**
 * Calculates the angle in degrees for an axis, starting at 12 o'clock (-90°)
 * and proceeding clockwise around the radar chart.
 */
fun axisAngleDegrees(index: Int, count: Int): Double {
    require(count > 0) { "Axis count must be greater than zero" }
    return -90.0 + (index.toDouble() * 360.0 / count.toDouble())
}

/**
 * Calculates Cartesian vertex coordinates (x, y) for a point on an axis.
 */
fun vertexCoordinates(
    center: Pair<Float, Float>,
    radius: Float,
    angleDegrees: Double,
    fraction: Float
): Pair<Float, Float> {
    val r = radius * fraction
    val rad = Math.toRadians(angleDegrees)
    val x = center.first + (r * cos(rad)).toFloat()
    val y = center.second + (r * sin(rad)).toFloat()
    return Pair(x, y)
}

/**
 * Classifies the state of a single radar axis according to the strict priority rules:
 * 1. NO_TARGET (if target is null or <= 0)
 * 2. NOT_REPORTED (if food entries exist but none report this nutrient)
 * 3. OVER_MAX (if total exceeds upper limit, excluding supplement-only limits)
 * 4. PARTIAL (if some but not all logged foods report this nutrient)
 * 5. VALUE (normal reported value)
 */
fun classifyRadarAxisState(
    target: Double?,
    reportingCount: Int,
    totalEntriesCount: Int,
    totalAmount: Double,
    max: Double?,
    maxIsSupplementOnly: Boolean
): RadarAxisState {
    if (target == null || target <= 0.0) {
        return RadarAxisState.NO_TARGET
    }
    if (totalEntriesCount > 0 && reportingCount == 0) {
        return RadarAxisState.NOT_REPORTED
    }
    val isOverMax = max != null && !maxIsSupplementOnly && totalAmount > max
    if (isOverMax) {
        return RadarAxisState.OVER_MAX
    }
    if (totalEntriesCount > 0 && reportingCount < totalEntriesCount) {
        return RadarAxisState.PARTIAL
    }
    return RadarAxisState.VALUE
}
