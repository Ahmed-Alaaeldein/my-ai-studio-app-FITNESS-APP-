package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class Muscle3dPanMathTest {

    @Test
    fun `zero screen delta leaves target unchanged`() {
        val start = CameraTarget(0.15, -0.25, 0.05)
        val result = Muscle3dPanMath.applyScreenPan(
            currentTarget = start,
            deltaScreenX = 0.0,
            deltaScreenY = 0.0,
            yawRad = 0.3,
            pitchRad = 0.2,
            cameraDistance = 2.7,
            viewportHeightPx = 1000.0
        )
        assertEquals(start, result)
    }

    @Test
    fun `dragging right and down at front view moves target along negative X and positive Y`() {
        val draggedRight = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 50.0,
            deltaScreenY = 0.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 2.5,
            viewportHeightPx = 1000.0
        )
        assertTrue("Expected negative X when dragging fingers right, got $draggedRight", draggedRight.x < 0.0)
        assertEquals(0.0, draggedRight.y, 1e-9)
        assertEquals(0.0, draggedRight.z, 1e-9)

        val draggedDown = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 0.0,
            deltaScreenY = 50.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 2.5,
            viewportHeightPx = 1000.0
        )
        assertEquals(0.0, draggedDown.x, 1e-9)
        assertTrue("Expected positive Y when dragging fingers down, got $draggedDown", draggedDown.y > 0.0)
        assertEquals(0.0, draggedDown.z, 1e-9)
    }

    @Test
    fun `rotated camera pans in camera screen plane rather than world XY`() {
        // Yaw = +90 deg -> camera right vector is (0, 0, -1), so +deltaScreenX shifts target along +Z
        val yaw90 = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 40.0,
            deltaScreenY = 0.0,
            yawRad = PI / 2.0,
            pitchRad = 0.0,
            cameraDistance = 2.0,
            viewportHeightPx = 800.0
        )
        assertEquals(0.0, yaw90.x, 1e-9)
        assertEquals(0.0, yaw90.y, 1e-9)
        assertTrue("Expected +Z displacement at yaw=90 deg, got $yaw90", yaw90.z > 0.0)

        // Pitch = +45 deg, yaw = 0 -> camera up vector has +Y and -Z components
        val pitched = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 0.0,
            deltaScreenY = 40.0,
            yawRad = 0.0,
            pitchRad = PI / 4.0,
            cameraDistance = 2.0,
            viewportHeightPx = 800.0
        )
        assertEquals(0.0, pitched.x, 1e-9)
        assertTrue("Expected +Y at pitch=45 deg, got $pitched", pitched.y > 0.0)
        assertTrue("Expected -Z at pitch=45 deg, got $pitched", pitched.z < 0.0)
        assertEquals(abs(pitched.y), abs(pitched.z), 1e-9)
    }

    @Test
    fun `pan speed scales linearly with camera distance`() {
        val near = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 30.0,
            deltaScreenY = 20.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 1.5,
            viewportHeightPx = 1000.0
        )
        val far = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 30.0,
            deltaScreenY = 20.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 3.0,
            viewportHeightPx = 1000.0
        )
        assertEquals(near.x * 2.0, far.x, 1e-9)
        assertEquals(near.y * 2.0, far.y, 1e-9)
    }

    @Test
    fun `large pan deltas clamp to 60 percent of model half-extents on each axis`() {
        val extents = PanHalfExtents(x = 0.40, y = 1.00, z = 0.30)

        val clampedNegXPosY = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 50_000.0,
            deltaScreenY = 50_000.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 3.0,
            viewportHeightPx = 1000.0,
            modelHalfExtents = extents
        )
        assertEquals(-0.24, clampedNegXPosY.x, 1e-9)
        assertEquals(0.60, clampedNegXPosY.y, 1e-9)
        assertEquals(0.0, clampedNegXPosY.z, 1e-9)

        val clampedPosZ = Muscle3dPanMath.applyScreenPan(
            currentTarget = CameraTarget(),
            deltaScreenX = 50_000.0,
            deltaScreenY = -50_000.0,
            yawRad = PI / 2.0,
            pitchRad = 0.0,
            cameraDistance = 3.0,
            viewportHeightPx = 1000.0,
            modelHalfExtents = extents
        )
        assertEquals(0.0, clampedPosZ.x, 1e-9)
        assertEquals(-0.60, clampedPosZ.y, 1e-9)
        assertEquals(0.18, clampedPosZ.z, 1e-9)
    }

    @Test
    fun `non-finite inputs do not corrupt target and reset returns origin`() {
        val start = CameraTarget(0.1, -0.2, 0.05)
        val nanResult = Muscle3dPanMath.applyScreenPan(
            currentTarget = start,
            deltaScreenX = Double.NaN,
            deltaScreenY = 10.0,
            yawRad = 0.0,
            pitchRad = 0.0,
            cameraDistance = 2.7,
            viewportHeightPx = 1000.0
        )
        assertEquals(start, nanResult)
        assertEquals(CameraTarget(0.0, 0.0, 0.0), Muscle3dPanMath.reset())
    }
}
