package com.example.muscle3d.domain

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 3D orbit target point in normalized scene space (origin = centered model).
 */
data class CameraTarget(
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0
)

/**
 * Half-extents of the normalized model bounding box used to clamp panning.
 */
data class PanHalfExtents(
    val x: Double = 1.0,
    val y: Double = 1.0,
    val z: Double = 1.0
)

/**
 * Pure, Filament-free two-finger pan math translating 2D screen deltas into orbit target
 * displacement along the camera's screen plane (right and up vectors), scaled by camera distance
 * and clamped to a box around the model's bounds (~60% of half-extents).
 */
object Muscle3dPanMath {
    const val DEFAULT_CLAMP_FRACTION: Double = 0.60
    const val DEFAULT_FOV_Y_DEGREES: Double = 45.0
    private const val FALLBACK_WORLD_PER_PX_AT_UNIT_DIST: Double = 0.0022

    /**
     * Computes updated orbit target after dragging two fingers by ([deltaScreenX], [deltaScreenY])
     * in screen pixels (+X right, +Y down).
     *
     * Dragging fingers right moves the model right on screen (shifts camera/target along -right).
     * Dragging fingers down moves the model down on screen (shifts camera/target along +up).
     */
    fun applyScreenPan(
        currentTarget: CameraTarget,
        deltaScreenX: Double,
        deltaScreenY: Double,
        yawRad: Double,
        pitchRad: Double,
        cameraDistance: Double,
        viewportHeightPx: Double,
        modelHalfExtents: PanHalfExtents = PanHalfExtents(),
        fovYDegrees: Double = DEFAULT_FOV_Y_DEGREES,
        clampFraction: Double = DEFAULT_CLAMP_FRACTION
    ): CameraTarget {
        if (!deltaScreenX.isFinite() || !deltaScreenY.isFinite() ||
            !cameraDistance.isFinite() || cameraDistance <= 0.0
        ) {
            return clampTarget(currentTarget, modelHalfExtents, clampFraction)
        }
        if (deltaScreenX == 0.0 && deltaScreenY == 0.0) {
            return clampTarget(currentTarget, modelHalfExtents, clampFraction)
        }

        val worldUnitsPerPx = if (viewportHeightPx.isFinite() && viewportHeightPx > 0.0) {
            val halfFovRad = Math.toRadians(fovYDegrees) * 0.5
            (2.0 * cameraDistance * tan(halfFovRad)) / viewportHeightPx
        } else {
            cameraDistance * FALLBACK_WORLD_PER_PX_AT_UNIT_DIST
        }

        // Camera spherical eye offset is distance * (cos(pitch)*sin(yaw), sin(pitch), cos(pitch)*cos(yaw))
        // Forward F = -normalize(eyeOffset)
        // Right R = normalize(F x WorldUp) = (cos(yaw), 0, -sin(yaw))
        val rightX = cos(yawRad)
        val rightZ = -sin(yawRad)

        // Camera Up U = R x F = (-sin(yaw)*sin(pitch), cos(pitch), -cos(yaw)*sin(pitch))
        val upX = -sin(yawRad) * sin(pitchRad)
        val upY = cos(pitchRad)
        val upZ = -cos(yawRad) * sin(pitchRad)

        val moveRight = -deltaScreenX * worldUnitsPerPx
        val moveUp = deltaScreenY * worldUnitsPerPx

        val next = CameraTarget(
            x = currentTarget.x + rightX * moveRight + upX * moveUp,
            y = currentTarget.y + upY * moveUp,
            z = currentTarget.z + rightZ * moveRight + upZ * moveUp
        )
        return clampTarget(next, modelHalfExtents, clampFraction)
    }

    fun clampTarget(
        target: CameraTarget,
        modelHalfExtents: PanHalfExtents = PanHalfExtents(),
        clampFraction: Double = DEFAULT_CLAMP_FRACTION
    ): CameraTarget {
        val fraction = clampFraction.coerceAtLeast(0.0)
        val limitX = (kotlin.math.abs(modelHalfExtents.x) * fraction).coerceAtLeast(0.0)
        val limitY = (kotlin.math.abs(modelHalfExtents.y) * fraction).coerceAtLeast(0.0)
        val limitZ = (kotlin.math.abs(modelHalfExtents.z) * fraction).coerceAtLeast(0.0)
        return CameraTarget(
            x = target.x.coerceIn(-limitX, limitX),
            y = target.y.coerceIn(-limitY, limitY),
            z = target.z.coerceIn(-limitZ, limitZ)
        )
    }

    fun reset(): CameraTarget = CameraTarget(0.0, 0.0, 0.0)
}
