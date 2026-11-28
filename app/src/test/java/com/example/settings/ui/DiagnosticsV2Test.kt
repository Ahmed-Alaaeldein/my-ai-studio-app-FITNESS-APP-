package com.example.settings.ui

import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration

class FakeBreakdownFrameSource : FrameMetricsBreakdownSource {
    var isStarted = false
    var isStopped = false
    var startCount = 0
    var stopCount = 0
    var callback: ((FrameBreakdownNs) -> Unit)? = null

    override fun startWithBreakdown(onFrameMetrics: (FrameBreakdownNs) -> Unit) {
        isStarted = true
        isStopped = false
        startCount++
        callback = onFrameMetrics
    }

    override fun stop() {
        isStarted = false
        isStopped = true
        stopCount++
        callback = null
    }

    fun emit(breakdown: FrameBreakdownNs) {
        callback?.invoke(breakdown)
    }
}

class FakeLooperMessageSource : MainLooperMessageSource {
    var isStarted = false
    var isStopped = false
    var startCount = 0
    var stopCount = 0
    var callback: ((String, Long, Long, Long) -> Unit)? = null

    override fun start(onSlowMessage: (label: String, durationMs: Long, startUptimeMs: Long, finishUptimeMs: Long) -> Unit) {
        isStarted = true
        isStopped = false
        startCount++
        callback = onSlowMessage
    }

    override fun stop() {
        isStarted = false
        isStopped = true
        stopCount++
        callback = null
    }

    fun emit(label: String, durationMs: Long, startUptimeMs: Long, finishUptimeMs: Long) {
        callback?.invoke(label, durationMs, startUptimeMs, finishUptimeMs)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsV2Test {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    @After
    fun tearDown() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    @Test
    fun `disabled tracker attaches neither frame breakdown nor looper source and ignores all v2 hooks`() {
        val frameSource = FakeBreakdownFrameSource()
        val looperSource = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(frameSource)
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(looperSource)

        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onNavigateReturned("Foods")
        assertNull(TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods"))
        TabSwitchDiagnosticsTracker.onFrameBreakdown(FrameBreakdownNs(totalDurationNs = 150_000_000L, layoutMeasureNs = 80_000_000L))
        TabSwitchDiagnosticsTracker.onSlowMainMessage("FakeTarget (FakeCallback)", 120L, 100L, 220L)

        assertEquals(0, frameSource.startCount)
        assertEquals(0, looperSource.startCount)
        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
    }

    @Test
    fun `AndroidMainLooperMessageSource start is idempotent and stops cleanly on OFF, ON_STOP, and reset`() {
        val attachedPrinters = mutableListOf<Printer?>()
        val looperSource = AndroidMainLooperMessageSource(
            setLooperPrinter = { attachedPrinters.add(it) }
        )

        // Idempotent double start attaches exactly once
        looperSource.start { _, _, _, _ -> }
        looperSource.start { _, _, _, _ -> }
        assertEquals(1, attachedPrinters.size)
        assertNotNull(attachedPrinters[0])

        // Stop restores null once; repeated stop is no-op
        looperSource.stop()
        looperSource.stop()
        assertEquals(2, attachedPrinters.size)
        assertNull(attachedPrinters[1])

        // Tracker lifecycle: ON starts both sources, ON_STOP (setWindow(null)) & OFF stop them
        val fakeFrame = FakeBreakdownFrameSource()
        val fakeLooper = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeFrame)
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(fakeLooper)

        TabSwitchDiagnosticsTracker.setEnabled(true)
        assertTrue(fakeFrame.isStarted)
        assertTrue(fakeLooper.isStarted)

        // Simulate ON_STOP / destroy
        TabSwitchDiagnosticsTracker.setWindow(null)
        assertFalse(fakeFrame.isStarted)
        assertFalse(fakeLooper.isStarted)
        assertTrue(fakeLooper.isStopped)

        // Simulate ON_START then toggle OFF
        TabSwitchDiagnosticsTracker.setWindow(composeRule.activity.window)
        assertTrue(fakeLooper.isStarted)
        TabSwitchDiagnosticsTracker.setEnabled(false)
        assertFalse(fakeLooper.isStarted)
    }

    @Test
    fun `AndroidMainLooperMessageSource fast path ignores messages at or below 16ms and formats slow labels safely`() {
        var currentUptime = 1000L
        var activePrinter: Printer? = null
        val captured = mutableListOf<Triple<String, Long, Long>>()

        val source = AndroidMainLooperMessageSource(
            setLooperPrinter = { activePrinter = it },
            uptimeProvider = { currentUptime }
        )
        source.start { label, durationMs, _, finishMs ->
            captured.add(Triple(label, durationMs, finishMs))
        }

        // Fast message: exactly 16 ms -> ignored without callback
        currentUptime = 1000L
        activePrinter!!.println(">>>>> Dispatching to Handler (android.view.Choreographer\$FrameHandler) {abc} android.view.Choreographer\$FrameDisplayEventReceiver@123: 0")
        currentUptime = 1016L
        activePrinter!!.println("<<<<< Finished to Handler (android.view.Choreographer\$FrameHandler) {abc} android.view.Choreographer\$FrameDisplayEventReceiver@123")
        assertTrue(captured.isEmpty())

        // Slow message: 48 ms with sensitive payload after ": " -> formatted to class names only
        currentUptime = 2000L
        activePrinter!!.println(">>>>> Dispatching to Handler (androidx.room.InvalidationTracker\$1) {deadbeef} com.example.diary.DiaryWorker\$SyncRunnable@cafebabe: 99 secret_user_payload")
        currentUptime = 2048L
        activePrinter!!.println("<<<<< Finished to Handler (androidx.room.InvalidationTracker\$1) {deadbeef} com.example.diary.DiaryWorker\$SyncRunnable@cafebabe")

        assertEquals(1, captured.size)
        val (label1, dur1, fin1) = captured[0]
        assertEquals("InvalidationTracker\$1 (DiaryWorker\$SyncRunnable)", label1)
        assertEquals(48L, dur1)
        assertEquals(2048L, fin1)
        assertFalse(label1.contains("secret_user_payload"))
        assertFalse(label1.contains("androidx.room"))
        assertFalse(label1.contains("deadbeef"))
        assertTrue(label1.length <= 80)

        // Null callback omits parentheses; long names are capped at 80 chars
        currentUptime = 3000L
        activePrinter!!.println(">>>>> Dispatching to Handler (com.example.VeryLongHandlerNameThatExceedsLimitsWhenCombinedWithAnEvenLongerTargetPackageAndClass\$SubHandler) {11} null: 7")
        currentUptime = 3030L
        activePrinter!!.println("<<<<< Finished to Handler (com.example.SubHandler) {11} null")

        assertEquals(2, captured.size)
        assertTrue(captured[1].first.length <= 80)
        assertFalse(captured[1].first.contains("(null)"))

        source.stop()
    }

    @Test
    fun `N3 splits 1000ms frame window from firstFrame plus 1000ms slow message window and captures worst frame breakdown`() {
        val frameSource = FakeBreakdownFrameSource()
        val looperSource = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(frameSource)
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(looperSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        val tapTime = SystemClock.uptimeMillis()
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Diary")

        // 5ms navigate return
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5))
        TabSwitchDiagnosticsTracker.onNavigateReturned("Diary")

        // 150ms comp start + comp end
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(145))
        val startNano = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Diary")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Diary", startNano)

        // 250ms first frame -> frame window stays [tap, tap+1000], slow message window extends to [tap, firstFrame+1000] = [tap, tap+1250]
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        val firstFrameTime = SystemClock.uptimeMillis()
        assertTrue(firstFrameTime - tapTime >= 250L)
        TabSwitchDiagnosticsTracker.onFirstFrame("Diary", firstFrameTime)

        // Frame 1 (50ms) inside 1000ms tap window
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 50_000_000L,
                inputHandlingNs = 1_000_000L,
                animationNs = 2_000_000L,
                layoutMeasureNs = 18_000_000L,
                drawNs = 14_000_000L,
                syncNs = 3_000_000L,
                commandIssueNs = 7_000_000L,
                swapBuffersNs = 2_000_000L,
                unknownDelayNs = 3_000_000L
            )
        )
        // Frame 2 (120ms - WORST) inside 1000ms tap window
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 120_000_000L,
                inputHandlingNs = 1_000_000L,
                animationNs = 3_000_000L,
                layoutMeasureNs = 42_000_000L,
                drawNs = 28_000_000L,
                syncNs = 6_000_000L,
                commandIssueNs = 22_000_000L,
                swapBuffersNs = 4_000_000L,
                unknownDelayNs = 14_000_000L
            )
        )
        // Frame 3 (20ms) must NOT overwrite the 120ms worst-frame breakdown
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 20_000_000L,
                inputHandlingNs = 9_000_000L,
                layoutMeasureNs = 2_000_000L
            )
        )

        // Advance to tap + 1050ms: PAST the 1000ms tap window, BEFORE firstFrame + 1000ms (tap + 1250ms)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
        // Frame after tap + 1000ms MUST be ignored for worstFrameMs, >32ms, >100ms, and breakdown (N3)
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 350_000_000L,
                layoutMeasureNs = 200_000_000L
            )
        )
        // Slow message at tap + 1050ms MUST STILL be captured because slow window extends to firstFrame + 1000ms (N3)
        val lateMsgTime = SystemClock.uptimeMillis()
        looperSource.emit("PostFirstFrameHandler (AsyncTask)", 65L, lateMsgTime - 65L, lateMsgTime)

        // Finish remaining window past firstFrame + 1000ms
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))

        val records = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(1, records.size)
        val rec = records[0]
        assertFalse(rec.isWindowTruncated)
        assertEquals(5L, rec.tapToNavigateReturnMs)
        assertEquals(150L, rec.tapToFirstCompStartMs)
        assertEquals(firstFrameTime - tapTime, rec.tapToFirstFrameMs)

        // 120ms frame kept; 350ms post-1000ms frame ignored
        assertEquals(120L, rec.worstFrameMs)
        assertEquals(2, rec.framesOver32ms)
        assertEquals(1, rec.framesOver100ms)
        val breakdown = rec.worstFrameBreakdownMs
        assertNotNull(breakdown)
        assertEquals(1L, breakdown!!.inputHandlingMs)
        assertEquals(3L, breakdown.animationMs)
        assertEquals(42L, breakdown.layoutMeasureMs)
        assertEquals(28L, breakdown.drawMs)
        assertEquals(6L, breakdown.syncMs)
        assertEquals(22L, breakdown.commandIssueMs)
        assertEquals(4L, breakdown.swapBuffersMs)
        assertEquals(14L, breakdown.unknownDelayMs)

        // Late slow message captured
        assertEquals(1, rec.slowMainMessages.size)
        assertEquals(65L, rec.slowMainMessages[0].durationMs)
    }

    @Test
    fun `slowMainMessages keeps top 3 descending inside window and filters out-of-window or 16ms messages`() {
        val looperSource = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(looperSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        val tap = SystemClock.uptimeMillis()
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Workouts")
        TabSwitchDiagnosticsTracker.onFirstFrame("Workouts", tap + 100L)

        // Boundary and multi-message emission
        looperSource.emit("IgnoredEqual16", 16L, tap + 10L, tap + 26L)
        looperSource.emit("HandlerA", 18L, tap + 20L, tap + 38L)
        looperSource.emit("HandlerB", 95L, tap + 30L, tap + 125L)
        looperSource.emit("HandlerC", 42L, tap + 40L, tap + 82L)
        looperSource.emit("HandlerD", 120L, tap + 50L, tap + 170L)
        // Out of window (starts well after firstFrame + 1000ms)
        looperSource.emit("OutOfWindow", 500L, tap + 1200L, tap + 1700L)

        TabSwitchDiagnosticsTracker.onTabTap("Workouts", "Progress")
        val rec = TabSwitchDiagnosticsTracker.getRecords().first()
        assertEquals(3, rec.slowMainMessages.size)
        assertEquals(listOf("HandlerD", "HandlerB", "HandlerC"), rec.slowMainMessages.map { it.label })
        assertEquals(listOf(120L, 95L, 42L), rec.slowMainMessages.map { it.durationMs })
    }

    @Test
    fun `copyResults includes v2 segments and breakdown and emits Slow main ONLY when slow messages exist`() {
        val frameSource = FakeBreakdownFrameSource()
        val looperSource = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(frameSource)
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(looperSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        // Switch 1: Foods -> Diary (WITH slow messages)
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Diary")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(4))
        TabSwitchDiagnosticsTracker.onNavigateReturned("Diary")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(124))
        val s1 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Diary")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Diary", s1)
        TabSwitchDiagnosticsTracker.onScreenDisposed("Foods")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        TabSwitchDiagnosticsTracker.onFirstFrame("Diary", SystemClock.uptimeMillis())
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 118_000_000L,
                inputHandlingNs = 0L,
                animationNs = 1_000_000L,
                layoutMeasureNs = 42_000_000L,
                drawNs = 28_000_000L,
                syncNs = 6_000_000L,
                commandIssueNs = 22_000_000L,
                swapBuffersNs = 4_000_000L,
                unknownDelayNs = 15_000_000L
            )
        )
        val now1 = SystemClock.uptimeMillis()
        looperSource.emit("Choreographer\$FrameHandler (FrameDisplayEventReceiver)", 118L, now1 - 118L, now1)
        looperSource.emit("Handler (RoomInvalidation)", 24L, now1 - 24L, now1)

        // Switch 2: Diary -> Foods (NO slow messages)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3))
        TabSwitchDiagnosticsTracker.onNavigateReturned("Foods")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        val s2 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Foods", s2)
        TabSwitchDiagnosticsTracker.onScreenDisposed("Diary")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(15))
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())
        frameSource.emit(
            FrameBreakdownNs(
                totalDurationNs = 78_000_000L,
                inputHandlingNs = 0L,
                animationNs = 0L,
                layoutMeasureNs = 24_000_000L,
                drawNs = 19_000_000L,
                syncNs = 5_000_000L,
                commandIssueNs = 18_000_000L,
                swapBuffersNs = 3_000_000L,
                unknownDelayNs = 9_000_000L
            )
        )

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))

        val clipboardText = TabSwitchDiagnosticsTracker.formatForClipboard()
        println("COPY_RESULTS_V2_OUTPUT_START\n$clipboardText\nCOPY_RESULTS_V2_OUTPUT_END")

        // Switch #1 in reversed output is Diary -> Foods (no slow messages!)
        val diaryToFoodsBlock = clipboardText.substringAfter("1. Diary -> Foods").substringBefore("2. Foods -> Diary")
        assertTrue(diaryToFoodsBlock.contains("Tap->Nav: 3 ms"))
        assertTrue(diaryToFoodsBlock.contains("Tap->CompStart: 43 ms"))
        assertTrue(diaryToFoodsBlock.contains("Breakdown (ms): input=0 anim=0 layout=24 draw=19 sync=5 cmd=18 swap=3 unknown=9"))
        assertFalse("N4: Slow main line must NOT be emitted when no slow message occurred", diaryToFoodsBlock.contains("Slow main (>16ms):"))

        // Switch #2 in reversed output is Foods -> Diary (has slow messages!)
        val foodsToDiaryBlock = clipboardText.substringAfter("2. Foods -> Diary (truncated)")
        assertTrue(foodsToDiaryBlock.contains("Tap->Nav: 4 ms"))
        assertTrue(foodsToDiaryBlock.contains("Tap->CompStart: 128 ms"))
        assertTrue(foodsToDiaryBlock.contains("Breakdown (ms): input=0 anim=1 layout=42 draw=28 sync=6 cmd=22 swap=4 unknown=15"))
        assertTrue(
            foodsToDiaryBlock.contains(
                "Slow main (>16ms): Choreographer\$FrameHandler (FrameDisplayEventReceiver) [118ms]; Handler (RoomInvalidation) [24ms]"
            )
        )
    }

    @Test
    fun `DiagnosticsScreen UI displays v2 segments and breakdown and omits slow main row when empty`() {
        val frameSource = FakeBreakdownFrameSource()
        val looperSource = FakeLooperMessageSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(frameSource)
        TabSwitchDiagnosticsTracker.setLooperMessageSourceForTesting(looperSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        // Switch 1 with slow message
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Diary")
        TabSwitchDiagnosticsTracker.onNavigateReturned("Diary")
        val s1 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Diary")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Diary", s1)
        TabSwitchDiagnosticsTracker.onFirstFrame("Diary", SystemClock.uptimeMillis())
        frameSource.emit(FrameBreakdownNs(totalDurationNs = 90_000_000L, layoutMeasureNs = 35_000_000L, drawNs = 20_000_000L))
        val now = SystemClock.uptimeMillis()
        looperSource.emit("MainHandler (DoWork)", 55L, now, now + 55L)

        // Switch 2 without slow message
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onNavigateReturned("Foods")
        val s2 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Foods", s2)
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())
        frameSource.emit(FrameBreakdownNs(totalDurationNs = 28_000_000L, layoutMeasureNs = 10_000_000L, drawNs = 8_000_000L))
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Progress")

        val recs = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(2, recs.size)
        val withSlow = recs[0]
        val withoutSlow = recs[1]

        composeRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        // Touch target guarantees (top bar & action row before scrolling LazyColumn down)
        composeRule.onNodeWithTag("diagnostics_back_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("diagnostics_copy_button")
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("diagnostics_clear_button")
            .assertHeightIsAtLeast(48.dp)

        // Scroll to recent (withoutSlow) card
        composeRule.onNodeWithTag("diagnostics_list")
            .performScrollToNode(hasTestTag("diagnostics_record_item_${withoutSlow.id}"))
        composeRule.onNodeWithTag("diagnostics_record_breakdown_${withoutSlow.id}")
            .assertIsDisplayed()
            .assertTextContains("layout=10", substring = true)
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("diagnostics_record_slow_main_${withoutSlow.id}").fetchSemanticsNodes().size
        )

        // Scroll to older (withSlow) card
        composeRule.onNodeWithTag("diagnostics_list")
            .performScrollToNode(hasTestTag("diagnostics_record_item_${withSlow.id}"))
        composeRule.onNodeWithTag("diagnostics_record_breakdown_${withSlow.id}")
            .assertIsDisplayed()
            .assertTextContains("layout=35", substring = true)
        composeRule.onNodeWithTag("diagnostics_record_slow_main_${withSlow.id}")
            .assertIsDisplayed()
            .assertTextContains("MainHandler (DoWork) [55ms]", substring = true)
    }
}
