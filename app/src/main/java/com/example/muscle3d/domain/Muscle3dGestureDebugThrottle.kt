package com.example.muscle3d.domain

/**
 * Reason a 3D renderer gesture debug snapshot is being published.
 *
 * Only [TOUCH_STREAM] (DOWN / POINTER_DOWN / MOVE / POINTER_UP stream events) is rate-limited;
 * all discrete lifecycle/terminal events bypass throttling so the Lab debug line always settles on
 * the exact final state.
 */
enum class Muscle3dGesturePublishReason(val bypassesThrottle: Boolean) {
    TOUCH_STREAM(bypassesThrottle = false),
    TOUCH_END(bypassesThrottle = true),
    CAMERA_RESET(bypassesThrottle = true),
    INIT(bypassesThrottle = true),
    ASSET_LOAD(bypassesThrottle = true),
    MAPPED_COUNT_UPDATE(bypassesThrottle = true)
}

/**
 * Pure-Kotlin telemetry gate for 3D gesture debug publishing (zero Filament or Android imports).
 *
 * Rules:
 * - In `RegionStyled` mode (`isLabHighlightMode == false`), publishing is always skipped regardless
 *   of [Muscle3dGesturePublishReason] because no screen consumes gesture telemetry outside the Lab.
 * - In `LabHighlight` mode (`isLabHighlightMode == true`):
 *   - Bypass reasons ([Muscle3dGesturePublishReason.TOUCH_END], `CAMERA_RESET`, `INIT`,
 *     `ASSET_LOAD`, `MAPPED_COUNT_UPDATE`) always publish immediately and refresh the throttle mark.
 *   - [Muscle3dGesturePublishReason.TOUCH_STREAM] publishes at most once per [minIntervalMs]
 *     (default 100 ms -> <= 10 Hz).
 */
class Muscle3dGestureDebugThrottle(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    init {
        require(minIntervalMs >= 0L) { "minIntervalMs must be non-negative" }
    }

    private var lastPublishedMs: Long = UNSET_TIME_MS

    fun shouldPublish(
        isLabHighlightMode: Boolean,
        reason: Muscle3dGesturePublishReason
    ): Boolean {
        if (!isLabHighlightMode) return false

        val nowMs = clockMs()
        if (reason.bypassesThrottle) {
            lastPublishedMs = nowMs
            return true
        }

        val last = lastPublishedMs
        if (last == UNSET_TIME_MS || nowMs < last || (nowMs - last) >= minIntervalMs) {
            lastPublishedMs = nowMs
            return true
        }
        return false
    }

    fun reset() {
        lastPublishedMs = UNSET_TIME_MS
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 100L // <= 10 Hz
        private const val UNSET_TIME_MS = Long.MIN_VALUE
    }
}
