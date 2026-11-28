package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [Muscle3dGestureDebugThrottle] using an injected clock (zero Filament
 * or Android framework imports).
 */
class Muscle3dGestureDebugThrottleTest {

    @Test
    fun `RegionStyled mode always skips publishing for touch stream and every bypass reason`() {
        var nowMs = 1_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        for (reason in Muscle3dGesturePublishReason.entries) {
            assertFalse(
                "RegionStyled must skip $reason",
                throttle.shouldPublish(isLabHighlightMode = false, reason = reason)
            )
            nowMs += 500L
        }

        // Switching to LabHighlight after suppressed RegionStyled calls publishes immediately
        assertTrue(
            throttle.shouldPublish(
                isLabHighlightMode = true,
                reason = Muscle3dGesturePublishReason.TOUCH_STREAM
            )
        )
    }

    @Test
    fun `LabHighlight 120 Hz touch stream publishes at most 10 times per second`() {
        var nowMs = 0L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        // Simulate a 120 Hz touch stream across 1,000 ms (step every ~8.33 ms using integer ms)
        var publishCount = 0
        for (i in 0 until 120) {
            nowMs = (i * 1_000L) / 120L
            if (throttle.shouldPublish(isLabHighlightMode = true, reason = Muscle3dGesturePublishReason.TOUCH_STREAM)) {
                publishCount++
            }
        }

        assertTrue(
            "Expected <= 10 publishes in a 1-second 120 Hz stream, got $publishCount",
            publishCount <= 10
        )
        assertEquals(10, publishCount)
    }

    @Test
    fun `LabHighlight touch stream enforces exact 100 ms boundary`() {
        var nowMs = 1_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 1_050L
        assertFalse(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 1_099L
        assertFalse(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 1_100L
        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))
    }

    @Test
    fun `Condition 3 - ACTION_UP or CANCEL bypasses throttle immediately after a touch stream publish`() {
        var nowMs = 5_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_008L // only 8 ms later (well below 100 ms interval)
        assertTrue(
            "TOUCH_END (ACTION_UP/CANCEL) must bypass throttle",
            throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_END)
        )
    }

    @Test
    fun `Condition 3 - camera reset bypasses throttle immediately`() {
        var nowMs = 5_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_010L
        assertTrue(
            "CAMERA_RESET must bypass throttle",
            throttle.shouldPublish(true, Muscle3dGesturePublishReason.CAMERA_RESET)
        )
    }

    @Test
    fun `Condition 3 - init bypasses throttle immediately`() {
        var nowMs = 5_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_005L
        assertTrue(
            "INIT must bypass throttle",
            throttle.shouldPublish(true, Muscle3dGesturePublishReason.INIT)
        )
    }

    @Test
    fun `Condition 3 - asset load bypasses throttle immediately`() {
        var nowMs = 5_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_012L
        assertTrue(
            "ASSET_LOAD must bypass throttle",
            throttle.shouldPublish(true, Muscle3dGesturePublishReason.ASSET_LOAD)
        )
    }

    @Test
    fun `Condition 3 - mapped-count update bypasses throttle immediately`() {
        var nowMs = 5_000L
        val throttle = Muscle3dGestureDebugThrottle(minIntervalMs = 100L, clockMs = { nowMs })

        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_002L
        assertTrue(
            "MAPPED_COUNT_UPDATE must bypass throttle",
            throttle.shouldPublish(true, Muscle3dGesturePublishReason.MAPPED_COUNT_UPDATE)
        )

        // Subsequent touch stream right after bypass still respects 100 ms throttle
        nowMs = 5_050L
        assertFalse(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))

        nowMs = 5_102L
        assertTrue(throttle.shouldPublish(true, Muscle3dGesturePublishReason.TOUCH_STREAM))
    }
}
