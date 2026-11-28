package com.example.scanner.domain

/**
 * Requires two consecutive analysed camera frames with the exact same normalized barcode within
 * [windowMs] (default 1.5 s) before accepting a scan, preventing single-frame misreads.
 */
class BarcodeFrameConfirmer(
    private val windowMs: Long = DEFAULT_CONFIRMATION_WINDOW_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastCandidate: String? = null
    private var lastTimestampMs: Long = 0L

    @Synchronized
    fun submit(normalizedValue: String): String? {
        val now = clockMs()
        val prev = lastCandidate
        val prevTime = lastTimestampMs
        val isMatchWithinWindow = prev == normalizedValue && (now - prevTime) in 0L..windowMs
        if (isMatchWithinWindow) {
            lastCandidate = null
            lastTimestampMs = 0L
            return normalizedValue
        }
        lastCandidate = normalizedValue
        lastTimestampMs = now
        return null
    }

    @Synchronized
    fun reset() {
        lastCandidate = null
        lastTimestampMs = 0L
    }

    companion object {
        const val DEFAULT_CONFIRMATION_WINDOW_MS = 1_500L
    }
}
