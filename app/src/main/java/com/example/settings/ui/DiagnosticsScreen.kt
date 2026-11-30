package com.example.settings.ui

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import android.view.FrameMetrics
import android.view.Window
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Nanosecond breakdown of a single frame's 8 pipeline stages plus total duration.
 */
data class FrameBreakdownNs(
    val totalDurationNs: Long,
    val inputHandlingNs: Long = 0L,
    val animationNs: Long = 0L,
    val layoutMeasureNs: Long = 0L,
    val drawNs: Long = 0L,
    val syncNs: Long = 0L,
    val commandIssueNs: Long = 0L,
    val swapBuffersNs: Long = 0L,
    val unknownDelayNs: Long = 0L
)

/**
 * Millisecond breakdown of the worst frame inside the 1000 ms after-tap window.
 */
data class FrameBreakdownMs(
    val inputHandlingMs: Long,
    val animationMs: Long,
    val layoutMeasureMs: Long,
    val drawMs: Long,
    val syncMs: Long,
    val commandIssueMs: Long,
    val swapBuffersMs: Long,
    val unknownDelayMs: Long
)

/**
 * Summary of a slow (> 16 ms) main-thread Looper message captured while recording is ON.
 * Contains only target/callback class names (never message payload) and is capped at 80 chars.
 */
data class SlowMainMessage(
    val label: String,
    val durationMs: Long,
    val finishUptimeMs: Long
)

/**
 * Interface abstracting FrameMetrics collection so tests can supply synthetic frame metrics
 * without requiring real hardware window frames in Robolectric.
 */
interface FrameMetricsSource {
    fun start(onFrameDurationNs: (durationNs: Long) -> Unit)
    fun stop()
}

/**
 * Extended [FrameMetricsSource] providing the 8-stage FrameMetrics breakdown per frame.
 */
interface FrameMetricsBreakdownSource : FrameMetricsSource {
    fun startWithBreakdown(onFrameMetrics: (FrameBreakdownNs) -> Unit)

    override fun start(onFrameDurationNs: (durationNs: Long) -> Unit) {
        startWithBreakdown { breakdown ->
            onFrameDurationNs(breakdown.totalDurationNs)
        }
    }
}

/**
 * Interface abstracting main-thread Looper slow-message monitoring for testability.
 */
interface MainLooperMessageSource {
    fun start(onSlowMessage: (label: String, durationMs: Long, startUptimeMs: Long, finishUptimeMs: Long) -> Unit)
    fun stop()
}

/**
 * Production [MainLooperMessageSource] using public [Looper.setMessageLogging].
 * - Idempotent [start]: never attaches two printers concurrently.
 * - Zero-allocation fast path when a message takes <= 16 ms.
 * - Slow (> 16 ms) path formats ONLY target and callback simple class names (<= 80 chars, no payload).
 *
 * Note: While recording is ON, Android's [Looper] formats dispatch/finish strings per message,
 * so ON-mode timings can be slightly higher than Phase 14E.
 */
class AndroidMainLooperMessageSource(
    private val setLooperPrinter: (Printer?) -> Unit = { printer ->
        Looper.getMainLooper().setMessageLogging(printer)
    },
    private val uptimeProvider: () -> Long = { SystemClock.uptimeMillis() }
) : MainLooperMessageSource {

    private var isStarted: Boolean = false
    private var activePrinter: Printer? = null

    override fun start(onSlowMessage: (label: String, durationMs: Long, startUptimeMs: Long, finishUptimeMs: Long) -> Unit) {
        if (isStarted) return
        isStarted = true

        var pendingStartMs = -1L
        var pendingDispatchLine: String? = null

        val printer = Printer { x ->
            if (x == null) return@Printer
            if (x.startsWith(">>>>>")) {
                pendingStartMs = uptimeProvider()
                pendingDispatchLine = x
                return@Printer
            }
            if (x.startsWith("<<<<<")) {
                val startMs = pendingStartMs
                val dispatchLine = pendingDispatchLine
                pendingStartMs = -1L
                pendingDispatchLine = null
                if (startMs < 0L || dispatchLine == null) return@Printer

                val finishMs = uptimeProvider()
                val durationMs = finishMs - startMs
                if (durationMs <= SLOW_MESSAGE_THRESHOLD_MS) return@Printer

                val label = formatLooperDispatchLabel(dispatchLine)
                onSlowMessage(label, durationMs, startMs, finishMs)
            }
        }
        activePrinter = printer
        setLooperPrinter(printer)
    }

    override fun stop() {
        if (!isStarted && activePrinter == null) return
        isStarted = false
        activePrinter = null
        setLooperPrinter(null)
    }

    companion object {
        const val SLOW_MESSAGE_THRESHOLD_MS = 16L
        const val MAX_LABEL_LENGTH = 80

        /**
         * Extracts ONLY target and callback simple class names from a Looper dispatch log line
         * (`">>>>> Dispatching to Handler (pkg.Target) {hex} pkg.Callback@hex: what"`),
         * stripping package prefixes, instance hashes, and `: what` payload, capped at 80 chars.
         */
        fun formatLooperDispatchLabel(dispatchLine: String): String {
            val prefix = ">>>>> Dispatching to "
            val bodyStart = if (dispatchLine.startsWith(prefix)) prefix.length else 0
            val payloadSepIdx = dispatchLine.indexOf(": ", startIndex = bodyStart)
            val body = if (payloadSepIdx >= 0) {
                dispatchLine.substring(bodyStart, payloadSepIdx)
            } else {
                dispatchLine.substring(bodyStart)
            }.trim()

            if (body.isEmpty()) return "Unknown"

            var targetSimple = "Unknown"
            var restAfterTarget = body

            val openParen = body.indexOf('(')
            val closeParen = if (openParen >= 0) body.indexOf(')', startIndex = openParen + 1) else -1
            if (openParen >= 0 && closeParen > openParen) {
                targetSimple = toSimpleClassName(body.substring(openParen + 1, closeParen))
                restAfterTarget = body.substring(closeParen + 1).trimStart()
            } else {
                val firstSpace = body.indexOf(' ')
                if (firstSpace > 0) {
                    targetSimple = toSimpleClassName(body.substring(0, firstSpace))
                    restAfterTarget = body.substring(firstSpace + 1).trimStart()
                } else {
                    targetSimple = toSimpleClassName(body)
                    restAfterTarget = ""
                }
            }

            if (restAfterTarget.startsWith("{")) {
                val closeBrace = restAfterTarget.indexOf('}')
                restAfterTarget = if (closeBrace >= 0) {
                    restAfterTarget.substring(closeBrace + 1).trimStart()
                } else {
                    ""
                }
            }

            val callbackToken = restAfterTarget.trim().let { raw ->
                val spaceIdx = raw.indexOf(' ')
                if (spaceIdx >= 0) raw.substring(0, spaceIdx) else raw
            }
            val callbackSimple = if (callbackToken.isEmpty() || callbackToken == "null") {
                null
            } else {
                toSimpleClassName(callbackToken)
            }

            val combined = if (callbackSimple != null) {
                "$targetSimple ($callbackSimple)"
            } else {
                targetSimple
            }
            return if (combined.length > MAX_LABEL_LENGTH) {
                combined.substring(0, MAX_LABEL_LENGTH)
            } else {
                combined
            }
        }

        private fun toSimpleClassName(rawClassToken: String): String {
            var token = rawClassToken.trim()
            val atIdx = token.indexOf('@')
            if (atIdx >= 0) token = token.substring(0, atIdx)
            val braceIdx = token.indexOf('{')
            if (braceIdx >= 0) token = token.substring(0, braceIdx)
            val dotIdx = token.lastIndexOf('.')
            val simple = if (dotIdx >= 0 && dotIdx + 1 < token.length) {
                token.substring(dotIdx + 1)
            } else {
                token
            }
            return simple.ifEmpty { "Unknown" }
        }
    }
}

/**
 * Production FrameMetricsSource registering [Window.OnFrameMetricsAvailableListener]
 * with a Handler running on a background [HandlerThread] so zero main-thread work is added.
 */
class WindowFrameMetricsSource(
    private val windowRef: WeakReference<Window>
) : FrameMetricsBreakdownSource {

    private var handlerThread: HandlerThread? = null
    private var frameMetricsListener: Window.OnFrameMetricsAvailableListener? = null

    override fun startWithBreakdown(onFrameMetrics: (FrameBreakdownNs) -> Unit) {
        val window = windowRef.get() ?: return
        if (frameMetricsListener != null) return
        val thread = HandlerThread("FrameMetricsThread").apply { start() }
        handlerThread = thread
        val handler = Handler(thread.looper)

        val listener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
            val breakdown = FrameBreakdownNs(
                totalDurationNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION).coerceAtLeast(0L),
                inputHandlingNs = frameMetrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION).coerceAtLeast(0L),
                animationNs = frameMetrics.getMetric(FrameMetrics.ANIMATION_DURATION).coerceAtLeast(0L),
                layoutMeasureNs = frameMetrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION).coerceAtLeast(0L),
                drawNs = frameMetrics.getMetric(FrameMetrics.DRAW_DURATION).coerceAtLeast(0L),
                syncNs = frameMetrics.getMetric(FrameMetrics.SYNC_DURATION).coerceAtLeast(0L),
                commandIssueNs = frameMetrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION).coerceAtLeast(0L),
                swapBuffersNs = frameMetrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION).coerceAtLeast(0L),
                unknownDelayNs = frameMetrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION).coerceAtLeast(0L)
            )
            onFrameMetrics(breakdown)
        }
        frameMetricsListener = listener
        try {
            window.addOnFrameMetricsAvailableListener(listener, handler)
        } catch (_: Exception) {
            // Safe fallback if window is detached
        }
    }

    override fun stop() {
        val window = windowRef.get()
        val listener = frameMetricsListener
        if (window != null && listener != null) {
            try {
                window.removeOnFrameMetricsAvailableListener(listener)
            } catch (_: Exception) {
            }
        }
        frameMetricsListener = null
        handlerThread?.quitSafely()
        handlerThread = null
    }
}

/**
 * Record holding timings for a single tab switch event.
 */
data class TabSwitchTimingRecord(
    val id: Long,
    val timestampMillis: Long,
    val fromTab: String,
    val toTab: String,
    val tapToFirstFrameMs: Long,
    val oldScreenLeftCompositionMs: Long?,
    val firstCompositionMs: Long?,
    val worstFrameMs: Long,
    val framesOver32ms: Int,
    val framesOver100ms: Int,
    val isWindowTruncated: Boolean = false,
    val tapToNavigateReturnMs: Long? = null,
    val tapToFirstCompStartMs: Long? = null,
    val worstFrameBreakdownMs: FrameBreakdownMs? = null,
    val slowMainMessages: List<SlowMainMessage> = emptyList()
)

/**
 * Zero-dependency, thread-safe in-memory diagnostics tracker for tab-switch timings.
 * Strictly 0 cost when [isEnabled] is false (no listeners, no allocations, no callbacks).
 */
object TabSwitchDiagnosticsTracker {

    private val lock = Any()

    @Volatile
    var isEnabled: Boolean = false
        private set

    private var activeSource: FrameMetricsSource? = null
    private var customSourceForTesting: FrameMetricsSource? = null
    private var activeLooperSource: MainLooperMessageSource? = null
    private var customLooperSourceForTesting: MainLooperMessageSource? = null
    private var windowRef: WeakReference<Window>? = null

    private val records = ArrayDeque<TabSwitchTimingRecord>()
    private val _recordsStateFlow = MutableStateFlow<List<TabSwitchTimingRecord>>(emptyList())
    val recordsFlow: StateFlow<List<TabSwitchTimingRecord>> = _recordsStateFlow.asStateFlow()

    private val _enabledStateFlow = MutableStateFlow(false)
    val enabledFlow: StateFlow<Boolean> = _enabledStateFlow.asStateFlow()

    private var idSequence = 0L

    private class PendingSwitch(
        val id: Long,
        val fromTab: String,
        val toTab: String,
        val tapUptimeMs: Long,
        var tapToFirstFrameMs: Long? = null,
        var tapToNavigateReturnMs: Long? = null,
        var tapToFirstCompStartMs: Long? = null,
        var oldScreenLeftCompositionMs: Long? = null,
        var firstCompositionMs: Long? = null,
        var worstFrameDurationNs: Long = 0L,
        var worstFrameBreakdownMs: FrameBreakdownMs? = null,
        var framesOver32ms: Int = 0,
        var framesOver100ms: Int = 0,
        val slowMainMessages: MutableList<SlowMainMessage> = mutableListOf(),
        val frameWindowEndUptimeMs: Long = tapUptimeMs + 1000L,
        var slowMessageWindowEndUptimeMs: Long = tapUptimeMs + 1000L
    )

    private var currentPending: PendingSwitch? = null
    private var pendingTimeoutHandler: Handler? = null

    private val MAIN_TABS = setOf("Diary", "Foods", "Workouts", "Progress")
    private const val MAX_SLOW_MESSAGES = 3

    fun isMainTab(tab: String?): Boolean = tab != null && tab in MAIN_TABS

    fun resolveMainTabName(route: String?): String? {
        if (route == null) return null
        return when {
            route == "diary" -> "Diary"
            route.startsWith("foods") -> "Foods"
            route == "workouts" -> "Workouts"
            route == "progress" -> "Progress"
            else -> null
        }
    }

    fun setEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (isEnabled == enabled) return
            isEnabled = enabled
            _enabledStateFlow.value = enabled
            if (!enabled) {
                finalizePendingLocked(isTruncated = true)
                stopSourceLocked()
            } else {
                startSourceLocked()
            }
        }
    }

    @Volatile
    internal var compositionEndCallsForTesting: Int = 0
        private set

    fun setWindow(window: Window?) {
        synchronized(lock) {
            windowRef = if (window != null) WeakReference(window) else null
            if (window == null) {
                stopSourceLocked()
            } else if (isEnabled) {
                stopSourceLocked()
                startSourceLocked()
            }
        }
    }

    fun setFrameMetricsSourceForTesting(source: FrameMetricsSource?) {
        synchronized(lock) {
            customSourceForTesting = source
            if (isEnabled) {
                stopSourceLocked()
                startSourceLocked()
            }
        }
    }

    fun setLooperMessageSourceForTesting(source: MainLooperMessageSource?) {
        synchronized(lock) {
            customLooperSourceForTesting = source
            if (isEnabled) {
                stopSourceLocked()
                startSourceLocked()
            }
        }
    }

    private fun startSourceLocked() {
        val window = windowRef?.get()
        val source = customSourceForTesting ?: window?.let { WindowFrameMetricsSource(WeakReference(it)) }
        activeSource = source
        when (source) {
            is FrameMetricsBreakdownSource -> source.startWithBreakdown { breakdown ->
                onFrameBreakdown(breakdown)
            }
            else -> source?.start { durationNs ->
                onFrameDuration(durationNs)
            }
        }

        val looperSource = customLooperSourceForTesting ?: window?.let { AndroidMainLooperMessageSource() }
        activeLooperSource = looperSource
        looperSource?.start { label, durationMs, startUptimeMs, finishUptimeMs ->
            onSlowMainMessage(label, durationMs, startUptimeMs, finishUptimeMs)
        }
    }

    private fun stopSourceLocked() {
        activeSource?.stop()
        activeSource = null
        activeLooperSource?.stop()
        activeLooperSource = null
        cancelTimeoutTimerLocked()
    }

    fun onTabTap(fromTab: String, toTab: String) {
        if (!isEnabled) return
        if (!isMainTab(fromTab) || !isMainTab(toTab) || fromTab == toTab) return

        val nowMs = SystemClock.uptimeMillis()
        synchronized(lock) {
            if (!isEnabled) return
            // If prior window still open, finalize as truncated
            finalizePendingLocked(isTruncated = true)

            val pending = PendingSwitch(
                id = ++idSequence,
                fromTab = fromTab,
                toTab = toTab,
                tapUptimeMs = nowMs
            )
            currentPending = pending
            scheduleTimeoutTimerLocked(pending, 1000L)
        }
    }

    fun onNavigateReturned(tabName: String) {
        if (!isEnabled) return
        val nowMs = SystemClock.uptimeMillis()
        synchronized(lock) {
            val pending = currentPending ?: return
            if (pending.toTab == tabName && pending.tapToNavigateReturnMs == null) {
                pending.tapToNavigateReturnMs = (nowMs - pending.tapUptimeMs).coerceAtLeast(0L)
            }
        }
    }

    fun isPendingSwitchTo(tabName: String): Boolean {
        if (!isEnabled) return false
        return synchronized(lock) {
            isEnabled && currentPending?.toTab == tabName
        }
    }

    fun onScreenCompositionStart(tabName: String): Long? {
        if (!isEnabled) return null
        val nowMs = SystemClock.uptimeMillis()
        return synchronized(lock) {
            val pending = currentPending
            if (isEnabled && pending != null && pending.toTab == tabName) {
                if (pending.tapToFirstCompStartMs == null) {
                    pending.tapToFirstCompStartMs = (nowMs - pending.tapUptimeMs).coerceAtLeast(0L)
                }
                System.nanoTime()
            } else {
                null
            }
        }
    }

    fun onScreenCompositionEnd(tabName: String, startNano: Long) {
        if (!isEnabled) return
        synchronized(lock) {
            compositionEndCallsForTesting++
            val pending = currentPending ?: return
            if (pending.toTab == tabName && pending.firstCompositionMs == null) {
                val deltaMs = (System.nanoTime() - startNano) / 1_000_000L
                pending.firstCompositionMs = deltaMs.coerceAtLeast(0L)
            }
        }
    }

    fun onScreenDisposed(tabName: String) {
        if (!isEnabled) return
        val nowMs = SystemClock.uptimeMillis()
        synchronized(lock) {
            val pending = currentPending ?: return
            if (pending.fromTab == tabName && pending.oldScreenLeftCompositionMs == null) {
                val deltaMs = (nowMs - pending.tapUptimeMs).coerceAtLeast(0L)
                pending.oldScreenLeftCompositionMs = deltaMs
            }
        }
    }

    fun onFirstFrame(tabName: String, frameUptimeMs: Long) {
        if (!isEnabled) return
        synchronized(lock) {
            val pending = currentPending ?: return
            if (pending.toTab == tabName && pending.tapToFirstFrameMs == null) {
                val deltaMs = (frameUptimeMs - pending.tapUptimeMs).coerceAtLeast(0L)
                pending.tapToFirstFrameMs = deltaMs
                val desiredEnd = maxOf(pending.frameWindowEndUptimeMs, frameUptimeMs + 1000L)
                if (desiredEnd > pending.slowMessageWindowEndUptimeMs) {
                    pending.slowMessageWindowEndUptimeMs = desiredEnd
                    val delayMs = (desiredEnd - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                    scheduleTimeoutTimerLocked(pending, delayMs)
                }
            }
        }
    }

    fun onFrameDuration(durationNs: Long) {
        if (!isEnabled) return
        val nowMs = SystemClock.uptimeMillis()
        synchronized(lock) {
            val pending = currentPending ?: return
            if (nowMs <= pending.frameWindowEndUptimeMs) {
                if (durationNs > pending.worstFrameDurationNs) {
                    pending.worstFrameDurationNs = durationNs
                    pending.worstFrameBreakdownMs = null
                }
                val durationMs = durationNs / 1_000_000L
                if (durationMs > 32L) pending.framesOver32ms++
                if (durationMs > 100L) pending.framesOver100ms++
            }
        }
    }

    fun onFrameBreakdown(breakdown: FrameBreakdownNs) {
        if (!isEnabled) return
        val nowMs = SystemClock.uptimeMillis()
        synchronized(lock) {
            val pending = currentPending ?: return
            if (nowMs <= pending.frameWindowEndUptimeMs) {
                val totalNs = breakdown.totalDurationNs
                if (totalNs > pending.worstFrameDurationNs) {
                    pending.worstFrameDurationNs = totalNs
                    pending.worstFrameBreakdownMs = FrameBreakdownMs(
                        inputHandlingMs = breakdown.inputHandlingNs / 1_000_000L,
                        animationMs = breakdown.animationNs / 1_000_000L,
                        layoutMeasureMs = breakdown.layoutMeasureNs / 1_000_000L,
                        drawMs = breakdown.drawNs / 1_000_000L,
                        syncMs = breakdown.syncNs / 1_000_000L,
                        commandIssueMs = breakdown.commandIssueNs / 1_000_000L,
                        swapBuffersMs = breakdown.swapBuffersNs / 1_000_000L,
                        unknownDelayMs = breakdown.unknownDelayNs / 1_000_000L
                    )
                }
                val durationMs = totalNs / 1_000_000L
                if (durationMs > 32L) pending.framesOver32ms++
                if (durationMs > 100L) pending.framesOver100ms++
            }
        }
    }

    fun onSlowMainMessage(label: String, durationMs: Long, startUptimeMs: Long, finishUptimeMs: Long) {
        if (!isEnabled) return
        if (durationMs <= AndroidMainLooperMessageSource.SLOW_MESSAGE_THRESHOLD_MS) return
        synchronized(lock) {
            val pending = currentPending ?: return
            if (finishUptimeMs >= pending.tapUptimeMs && startUptimeMs <= pending.slowMessageWindowEndUptimeMs) {
                pending.slowMainMessages.add(
                    SlowMainMessage(
                        label = label,
                        durationMs = durationMs,
                        finishUptimeMs = finishUptimeMs
                    )
                )
                pending.slowMainMessages.sortByDescending { it.durationMs }
                if (pending.slowMainMessages.size > MAX_SLOW_MESSAGES) {
                    pending.slowMainMessages.removeAt(pending.slowMainMessages.lastIndex)
                }
            }
        }
    }

    private fun scheduleTimeoutTimerLocked(pending: PendingSwitch, delayMs: Long) {
        cancelTimeoutTimerLocked()
        val handler = Handler(Looper.getMainLooper())
        pendingTimeoutHandler = handler
        handler.postDelayed({
            synchronized(lock) {
                if (currentPending?.id == pending.id) {
                    finalizePendingLocked(isTruncated = false)
                }
            }
        }, delayMs)
    }

    private fun cancelTimeoutTimerLocked() {
        pendingTimeoutHandler?.removeCallbacksAndMessages(null)
        pendingTimeoutHandler = null
    }

    private fun finalizePendingLocked(isTruncated: Boolean) {
        val pending = currentPending ?: return
        currentPending = null
        cancelTimeoutTimerLocked()

        val worstMs = pending.worstFrameDurationNs / 1_000_000L
        val record = TabSwitchTimingRecord(
            id = pending.id,
            timestampMillis = System.currentTimeMillis(),
            fromTab = pending.fromTab,
            toTab = pending.toTab,
            tapToFirstFrameMs = pending.tapToFirstFrameMs ?: 0L,
            oldScreenLeftCompositionMs = pending.oldScreenLeftCompositionMs,
            firstCompositionMs = pending.firstCompositionMs,
            worstFrameMs = worstMs,
            framesOver32ms = pending.framesOver32ms,
            framesOver100ms = pending.framesOver100ms,
            isWindowTruncated = isTruncated,
            tapToNavigateReturnMs = pending.tapToNavigateReturnMs,
            tapToFirstCompStartMs = pending.tapToFirstCompStartMs,
            worstFrameBreakdownMs = pending.worstFrameBreakdownMs,
            slowMainMessages = pending.slowMainMessages.toList()
        )
        if (records.size >= 10) {
            records.removeFirst()
        }
        records.addLast(record)
        _recordsStateFlow.value = records.toList()
    }

    fun getRecords(): List<TabSwitchTimingRecord> = synchronized(lock) {
        records.toList()
    }

    fun clear() = synchronized(lock) {
        records.clear()
        currentPending = null
        cancelTimeoutTimerLocked()
        _recordsStateFlow.value = emptyList()
    }

    fun resetForTesting() = synchronized(lock) {
        stopSourceLocked()
        customSourceForTesting = null
        customLooperSourceForTesting = null
        windowRef = null
        isEnabled = false
        _enabledStateFlow.value = false
        records.clear()
        currentPending = null
        idSequence = 0L
        compositionEndCallsForTesting = 0
        cancelTimeoutTimerLocked()
        _recordsStateFlow.value = emptyList()
    }

    fun formatForClipboard(): String = synchronized(lock) {
        if (records.isEmpty()) {
            return "No tab switches recorded yet."
        }
        val items = records.toList()
        val count = items.size
        val avgTapToFrame = items.map { it.tapToFirstFrameMs }.average().toLong()
        val avgOldLeft = items.mapNotNull { it.oldScreenLeftCompositionMs }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
        val avgComp = items.mapNotNull { it.firstCompositionMs }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
        val avgWorstFrame = items.map { it.worstFrameMs }.average().toLong()
        val avgFrames32 = items.map { it.framesOver32ms }.average()
        val avgFrames100 = items.map { it.framesOver100ms }.average()

        val sb = StringBuilder()
        sb.append("=== Tab-Switch Timings (Last ").append(count).append(") ===\n")
        sb.append("Averages:\n")
        sb.append("• Tap -> First Frame: ").append(avgTapToFrame).append(" ms\n")
        sb.append("• Old Screen Left: ").append(avgOldLeft).append(" ms\n")
        sb.append("• First Composition: ").append(avgComp).append(" ms\n")
        sb.append("• Worst Frame: ").append(avgWorstFrame).append(" ms\n")
        sb.append(String.format(Locale.US, "• Frames > 32ms: %.1f\n", avgFrames32))
        sb.append(String.format(Locale.US, "• Frames > 100ms: %.1f\n\n", avgFrames100))
        sb.append("Recent Switches:\n")

        items.reversed().forEachIndexed { index, record ->
            sb.append(index + 1).append(". ").append(record.fromTab).append(" -> ").append(record.toTab)
            if (record.isWindowTruncated) sb.append(" (truncated)")
            sb.append("\n")
            sb.append("   Tap->Frame: ").append(record.tapToFirstFrameMs).append(" ms")
            record.tapToNavigateReturnMs?.let { sb.append(" | Tap->Nav: ").append(it).append(" ms") }
            record.tapToFirstCompStartMs?.let { sb.append(" | Tap->CompStart: ").append(it).append(" ms") }
            record.oldScreenLeftCompositionMs?.let { sb.append(" | Old left: ").append(it).append(" ms") }
            record.firstCompositionMs?.let { sb.append(" | First comp: ").append(it).append(" ms") }
            sb.append("\n")
            sb.append("   Worst frame: ").append(record.worstFrameMs).append(" ms")
            sb.append(" | >32ms: ").append(record.framesOver32ms)
            sb.append(" | >100ms: ").append(record.framesOver100ms)
            sb.append("\n")
            record.worstFrameBreakdownMs?.let { b ->
                sb.append("   Breakdown (ms): ")
                    .append("input=").append(b.inputHandlingMs)
                    .append(" anim=").append(b.animationMs)
                    .append(" layout=").append(b.layoutMeasureMs)
                    .append(" draw=").append(b.drawMs)
                    .append(" sync=").append(b.syncMs)
                    .append(" cmd=").append(b.commandIssueMs)
                    .append(" swap=").append(b.swapBuffersMs)
                    .append(" unknown=").append(b.unknownDelayMs)
                    .append("\n")
            }
            if (record.slowMainMessages.isNotEmpty()) {
                sb.append("   Slow main (>16ms): ")
                    .append(
                        record.slowMainMessages.joinToString("; ") { msg ->
                            "${msg.label} [${msg.durationMs}ms]"
                        }
                    )
                    .append("\n")
            }
        }
        sb.toString()
    }
}

/**
 * Diagnostics sub-screen reachable via Settings > Diagnostics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isEnabled by TabSwitchDiagnosticsTracker.enabledFlow.collectAsState()
    val records by TabSwitchDiagnosticsTracker.recordsFlow.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_diagnostics)) },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .testTag("diagnostics_back_button")
                            .size(MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = Spacing16)
                .testTag("diagnostics_list"),
            verticalArrangement = Arrangement.spacedBy(Spacing16)
        ) {
            item {
                Spacer(modifier = Modifier.height(Spacing8))
                // Card 1: Toggle Switch
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_switch_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing16),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.diagnostics_switch_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.diagnostics_switch_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(Spacing16))
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { TabSwitchDiagnosticsTracker.setEnabled(it) },
                            modifier = Modifier.testTag("diagnostics_record_switch")
                        )
                    }
                }
            }

            item {
                // Card 2: Action Buttons (Copy / Clear)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing12)
                ) {
                    Button(
                        onClick = {
                            val text = TabSwitchDiagnosticsTracker.formatForClipboard()
                            clipboardManager.setText(AnnotatedString(text))
                            Toast.makeText(context, context.getString(R.string.diagnostics_copied_toast), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(MinTouchTarget)
                            .testTag("diagnostics_copy_button")
                    ) {
                        Text(stringResource(R.string.diagnostics_copy_button))
                    }

                    OutlinedButton(
                        onClick = { TabSwitchDiagnosticsTracker.clear() },
                        modifier = Modifier
                            .weight(1f)
                            .height(MinTouchTarget)
                            .testTag("diagnostics_clear_button")
                    ) {
                        Text(stringResource(R.string.diagnostics_clear_button))
                    }
                }
            }

            if (records.isEmpty()) {
                item {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diagnostics_empty_card")
                    ) {
                        Column(modifier = Modifier.padding(Spacing16)) {
                            Text(
                                text = stringResource(R.string.diagnostics_empty_label),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("diagnostics_empty_label")
                            )
                            Spacer(modifier = Modifier.height(Spacing8))
                            Text(
                                text = stringResource(R.string.diagnostics_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    // Summary averages card
                    val count = records.size
                    val avgTapToFrame = records.map { it.tapToFirstFrameMs }.average().toLong()
                    val avgOldLeft = records.mapNotNull { it.oldScreenLeftCompositionMs }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
                    val avgComp = records.mapNotNull { it.firstCompositionMs }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
                    val avgWorst = records.map { it.worstFrameMs }.average().toLong()
                    val avgF32 = records.map { it.framesOver32ms }.average()
                    val avgF100 = records.map { it.framesOver100ms }.average()

                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diagnostics_summary_card")
                    ) {
                        Column(modifier = Modifier.padding(Spacing16)) {
                            Text(
                                text = stringResource(R.string.diagnostics_summary_header),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(Spacing8))
                            Text(
                                text = stringResource(R.string.diagnostics_avg_tap_frame, avgTapToFrame),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_avg_old_left, avgOldLeft),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_avg_comp, avgComp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f),
                                modifier = Modifier.padding(vertical = Spacing8)
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_avg_worst_frame, avgWorst),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_avg_frames_32, avgF32),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_avg_frames_100, avgF100),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                items(records.reversed(), key = { it.id }) { record ->
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diagnostics_record_item_${record.id}")
                    ) {
                        Column(modifier = Modifier.padding(Spacing12)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.diagnostics_tab_transition, record.fromTab, record.toTab),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (record.isWindowTruncated) {
                                    Text(
                                        text = stringResource(R.string.diagnostics_truncated),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(Spacing4))
                            val pipe = stringResource(R.string.diagnostics_pipe_separator)
                            Text(
                                text = stringResource(R.string.diagnostics_tap_frame, record.tapToFirstFrameMs) +
                                    (record.tapToNavigateReturnMs?.let { pipe + stringResource(R.string.diagnostics_tap_nav, it) } ?: "") +
                                    (record.tapToFirstCompStartMs?.let { pipe + stringResource(R.string.diagnostics_tap_comp_start, it) } ?: "") +
                                    (record.oldScreenLeftCompositionMs?.let { pipe + stringResource(R.string.diagnostics_old_left, it) } ?: "") +
                                    (record.firstCompositionMs?.let { pipe + stringResource(R.string.diagnostics_first_comp, it) } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.diagnostics_worst_frame, record.worstFrameMs) +
                                    pipe + stringResource(R.string.diagnostics_frames_over_32, record.framesOver32ms) +
                                    pipe + stringResource(R.string.diagnostics_frames_over_100, record.framesOver100ms),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            record.worstFrameBreakdownMs?.let { b ->
                                Spacer(modifier = Modifier.height(Spacing4))
                                Text(
                                    text = stringResource(
                                        R.string.diagnostics_breakdown_line,
                                        b.inputHandlingMs,
                                        b.animationMs,
                                        b.layoutMeasureMs,
                                        b.drawMs,
                                        b.syncMs,
                                        b.commandIssueMs,
                                        b.swapBuffersMs,
                                        b.unknownDelayMs
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("diagnostics_record_breakdown_${record.id}")
                                )
                            }
                            if (record.slowMainMessages.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(Spacing4))
                                val slowPattern = stringResource(R.string.diagnostics_slow_msg_item)
                                val slowSummary = record.slowMainMessages.joinToString("; ") { msg ->
                                    String.format(slowPattern, msg.label, msg.durationMs)
                                }
                                Text(
                                    text = stringResource(R.string.diagnostics_slow_main_line, slowSummary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("diagnostics_record_slow_main_${record.id}")
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(Spacing16))
            }
        }
    }
}
