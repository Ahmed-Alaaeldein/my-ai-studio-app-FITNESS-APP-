package com.example.settings.ui

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.ui.TabSwitchWrapper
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

class FakeFrameMetricsSource : FrameMetricsSource {
    var isStarted = false
    var isStopped = false
    var startCount = 0
    var stopCount = 0
    var callback: ((Long) -> Unit)? = null

    override fun start(onFrameDurationNs: (durationNs: Long) -> Unit) {
        isStarted = true
        isStopped = false
        startCount++
        callback = onFrameDurationNs
    }

    override fun stop() {
        isStopped = true
        isStarted = false
        stopCount++
        callback = null
    }

    fun emitFrame(durationNs: Long) {
        callback?.invoke(durationNs)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    @After
    fun tearDown() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    // --- TRACKER & STATE MACHINE LOGIC TESTS ---

    @Test
    fun testTracker_whenDisabled_noStateChangeNoListenerNoCallback() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)

        assertFalse(TabSwitchDiagnosticsTracker.isEnabled)
        assertFalse(fakeSource.isStarted)
        assertEquals(0, fakeSource.startCount)

        // Exercise all tracker hooks while disabled
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        val startNano = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods")
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Foods", 1000L)
        TabSwitchDiagnosticsTracker.onScreenDisposed("Diary")
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", 2000L)
        TabSwitchDiagnosticsTracker.onFrameDuration(100_000_000L)

        // Also render wrapper while disabled
        var contentCalls = 0
        composeTestRule.setContent {
            WorkoutFitnessTheme {
                TabSwitchWrapper(tabName = "Foods") {
                    contentCalls++
                    Text("Foods")
                }
            }
        }
        composeTestRule.waitForIdle()

        assertEquals(1, contentCalls)
        assertNull(startNano)
        assertFalse(TabSwitchDiagnosticsTracker.isPendingSwitchTo("Foods"))
        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
        assertEquals(0, fakeSource.startCount)
        assertEquals(0, TabSwitchDiagnosticsTracker.compositionEndCallsForTesting)
    }

    @Test
    fun testTracker_whenToggledOn_registersFrameMetricsSource() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)

        assertFalse(fakeSource.isStarted)
        TabSwitchDiagnosticsTracker.setEnabled(true)
        assertTrue(fakeSource.isStarted)
        assertEquals(1, fakeSource.startCount)
        assertTrue(TabSwitchDiagnosticsTracker.isEnabled)
    }

    @Test
    fun testTracker_whenToggledOff_unregistersSourceAndClearsPending() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)

        TabSwitchDiagnosticsTracker.setEnabled(true)
        assertTrue(fakeSource.isStarted)

        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        assertTrue(TabSwitchDiagnosticsTracker.isPendingSwitchTo("Foods"))

        TabSwitchDiagnosticsTracker.setEnabled(false)
        assertFalse(TabSwitchDiagnosticsTracker.isEnabled)
        assertTrue(fakeSource.isStopped)
        assertEquals(1, fakeSource.stopCount)
        assertFalse(TabSwitchDiagnosticsTracker.isPendingSwitchTo("Foods"))
    }

    @Test
    fun testTracker_whenWindowStopped_unregistersFrameMetricsSource() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)
        assertTrue(fakeSource.isStarted)

        // Simulates activity ON_STOP / detach calling setWindow(null)
        TabSwitchDiagnosticsTracker.setWindow(null)
        assertTrue(fakeSource.isStopped)
        assertFalse(fakeSource.isStarted)
    }

    @Test
    fun testWrapper_firstComposition_recordedOnlyOnceOnThreeRecompositions() {
        TabSwitchDiagnosticsTracker.setEnabled(true)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")

        var recomposeTrigger by mutableIntStateOf(0)
        var contentCount = 0

        composeTestRule.setContent {
            val tick = recomposeTrigger
            WorkoutFitnessTheme {
                TabSwitchWrapper(tabName = "Foods") {
                    contentCount++
                    Text("Foods tick=$tick")
                }
            }
        }
        composeTestRule.waitForIdle()

        // Force 2nd and 3rd recompositions of the same wrapper
        composeTestRule.runOnUiThread { recomposeTrigger = 1 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnUiThread { recomposeTrigger = 2 }
        composeTestRule.waitForIdle()

        assertEquals(3, contentCount)
        // SideEffect must invoke onScreenCompositionEnd strictly once (not 3 times)
        assertEquals(1, TabSwitchDiagnosticsTracker.compositionEndCallsForTesting)

        // Finalize pending switch and verify single recorded firstCompositionMs
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")
        val records = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(1, records.size)
        assertNotNull(records[0].firstCompositionMs)
    }

    @Test
    fun testWrapper_composesContentExactlyOnceWhenSwitchPending() {
        TabSwitchDiagnosticsTracker.setEnabled(true)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")

        var contentInvocations = 0

        composeTestRule.setContent {
            WorkoutFitnessTheme {
                TabSwitchWrapper(tabName = "Foods") {
                    contentInvocations++
                    Text("Foods Screen Content")
                }
            }
        }
        composeTestRule.waitForIdle()

        // Must compose strictly once (1, not 2 — no extra recomposition from gating flag)
        assertEquals(1, contentInvocations)
    }

    @Test
    fun testTracker_diarySettingsDiagnosticsBack_recordsNothing() {
        TabSwitchDiagnosticsTracker.setEnabled(true)

        // Simulate Diary -> Settings -> Diagnostics -> back to Diary:
        // Opening Settings disposes Diary without a bottom-tab tap
        assertNull(TabSwitchDiagnosticsTracker.resolveMainTabName("settings"))
        assertNull(TabSwitchDiagnosticsTracker.resolveMainTabName("diagnostics"))
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "settings")
        TabSwitchDiagnosticsTracker.onScreenDisposed("Diary")

        // Diagnostics opens and closes
        TabSwitchDiagnosticsTracker.onTabTap("settings", "diagnostics")
        TabSwitchDiagnosticsTracker.onScreenDisposed("settings")

        // Navigate back to Diary
        TabSwitchDiagnosticsTracker.onScreenDisposed("diagnostics")
        val startNano = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Diary")
        assertNull(startNano)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))
        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
    }

    @Test
    fun testTracker_quickTaps_truncatesPreviousWindowAndProducesTwoRecords() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        // Tap 1: Diary -> Foods
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())
        fakeSource.emitFrame(40_000_000L) // 40ms (>32ms)

        // Quick tap 2 before 1000ms window finishes: Foods -> Workouts
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")
        TabSwitchDiagnosticsTracker.onFirstFrame("Workouts", SystemClock.uptimeMillis())
        fakeSource.emitFrame(115_000_000L) // 115ms (>32ms and >100ms)

        // Advance main looper past 1000ms so the second switch window also closes naturally
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))

        val records = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(2, records.size)

        val first = records[0]
        assertEquals("Diary", first.fromTab)
        assertEquals("Foods", first.toTab)
        assertTrue(first.isWindowTruncated)
        assertEquals(40L, first.worstFrameMs)
        assertEquals(1, first.framesOver32ms)
        assertEquals(0, first.framesOver100ms)

        val second = records[1]
        assertEquals("Foods", second.fromTab)
        assertEquals("Workouts", second.toTab)
        assertFalse(second.isWindowTruncated)
        assertEquals(115L, second.worstFrameMs)
        assertEquals(1, second.framesOver32ms)
        assertEquals(1, second.framesOver100ms)
    }

    @Test
    fun testTracker_whenEnabled_recordsTimingAndFrameMetricsCorrectly() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onScreenDisposed("Diary")

        val startNano = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods")
        assertNotNull(startNano)
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Foods", startNano!!)
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())

        // Emit 3 frames: 16ms, 45ms, 120ms
        fakeSource.emitFrame(16_000_000L)
        fakeSource.emitFrame(45_000_000L)
        fakeSource.emitFrame(120_000_000L)

        // Next tap finalizes the record
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")

        val records = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(1, records.size)
        val record = records[0]
        assertEquals("Diary", record.fromTab)
        assertEquals("Foods", record.toTab)
        assertNotNull(record.oldScreenLeftCompositionMs)
        assertNotNull(record.firstCompositionMs)
        assertEquals(120L, record.worstFrameMs)
        assertEquals(2, record.framesOver32ms)
        assertEquals(1, record.framesOver100ms)
    }

    @Test
    fun testTracker_bufferCappedAt10() {
        TabSwitchDiagnosticsTracker.setEnabled(true)

        val tabs = listOf("Diary", "Foods", "Workouts", "Progress")
        for (i in 0 until 15) {
            val from = tabs[i % tabs.size]
            val to = tabs[(i + 1) % tabs.size]
            TabSwitchDiagnosticsTracker.onTabTap(from, to)
        }
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")

        val records = TabSwitchDiagnosticsTracker.getRecords()
        assertEquals(10, records.size)
    }

    @Test
    fun testTracker_clear_resetsRecords() {
        TabSwitchDiagnosticsTracker.setEnabled(true)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")
        assertEquals(1, TabSwitchDiagnosticsTracker.getRecords().size)

        TabSwitchDiagnosticsTracker.clear()
        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
    }

    @Test
    fun testTracker_copyFormatting_withAveragesAndFrameMetrics() {
        val fakeSource = FakeFrameMetricsSource()
        TabSwitchDiagnosticsTracker.setFrameMetricsSourceForTesting(fakeSource)
        TabSwitchDiagnosticsTracker.setEnabled(true)

        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onScreenDisposed("Diary")
        val s1 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Foods")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Foods", s1)
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())
        fakeSource.emitFrame(42_000_000L)
        fakeSource.emitFrame(110_000_000L)

        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")
        TabSwitchDiagnosticsTracker.onScreenDisposed("Foods")
        val s2 = TabSwitchDiagnosticsTracker.onScreenCompositionStart("Workouts")!!
        TabSwitchDiagnosticsTracker.onScreenCompositionEnd("Workouts", s2)
        TabSwitchDiagnosticsTracker.onFirstFrame("Workouts", SystemClock.uptimeMillis())
        fakeSource.emitFrame(18_000_000L)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))

        val text = TabSwitchDiagnosticsTracker.formatForClipboard()
        println("COPY_RESULTS_OUTPUT_START\n$text\nCOPY_RESULTS_OUTPUT_END")
        assertTrue(text.contains("=== Tab-Switch Timings (Last 2) ==="))
        assertTrue(text.contains("Averages:"))
        assertTrue(text.contains("• Tap -> First Frame:"))
        assertTrue(text.contains("• Old Screen Left:"))
        assertTrue(text.contains("• First Composition:"))
        assertTrue(text.contains("• Worst Frame: 64 ms"))
        assertTrue(text.contains("• Frames > 32ms: 1.0"))
        assertTrue(text.contains("• Frames > 100ms: 0.5"))
        assertTrue(text.contains("1. Foods -> Workouts"))
        assertTrue(text.contains("2. Diary -> Foods (truncated)"))
    }

    @Test
    fun testTracker_filtersNonMainTabs() {
        TabSwitchDiagnosticsTracker.setEnabled(true)

        TabSwitchDiagnosticsTracker.onTabTap("Diary", "settings")
        assertFalse(TabSwitchDiagnosticsTracker.isPendingSwitchTo("settings"))

        TabSwitchDiagnosticsTracker.onTabTap("settings", "diagnostics")
        assertFalse(TabSwitchDiagnosticsTracker.isPendingSwitchTo("diagnostics"))

        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
    }

    // --- COMPOSE UI TESTS ---

    @Test
    fun testDiagnosticsScreen_initialState_switchOffAndEmpty() {
        composeTestRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }

        composeTestRule.onNodeWithTag("diagnostics_switch_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("diagnostics_record_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("diagnostics_empty_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("diagnostics_empty_label").assertIsDisplayed()
    }

    @Test
    fun testDiagnosticsScreen_toggleSwitch_enablesTracking() {
        composeTestRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }

        assertFalse(TabSwitchDiagnosticsTracker.isEnabled)
        composeTestRule.onNodeWithTag("diagnostics_record_switch").performClick()
        assertTrue(TabSwitchDiagnosticsTracker.isEnabled)
    }

    @Test
    fun testDiagnosticsScreen_displaysRecordedTimings() {
        TabSwitchDiagnosticsTracker.setEnabled(true)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onFirstFrame("Foods", SystemClock.uptimeMillis())
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts") // Finalizes first record

        composeTestRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }

        composeTestRule.onNodeWithTag("diagnostics_summary_card").assertIsDisplayed()
        val firstRecord = TabSwitchDiagnosticsTracker.getRecords().first()
        val itemTag = "diagnostics_record_item_${firstRecord.id}"
        composeTestRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasTestTag(itemTag))
        composeTestRule.onNodeWithTag(itemTag).assertIsDisplayed()
    }

    @Test
    fun testDiagnosticsScreen_clearButton_clearsList() {
        TabSwitchDiagnosticsTracker.setEnabled(true)
        TabSwitchDiagnosticsTracker.onTabTap("Diary", "Foods")
        TabSwitchDiagnosticsTracker.onTabTap("Foods", "Workouts")

        composeTestRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }

        composeTestRule.onNodeWithTag("diagnostics_clear_button").performClick()
        composeTestRule.onNodeWithTag("diagnostics_empty_card").assertIsDisplayed()
        assertTrue(TabSwitchDiagnosticsTracker.getRecords().isEmpty())
    }

    @Test
    fun testDiagnosticsScreen_touchTargetsAndSemantics() {
        composeTestRule.setContent {
            WorkoutFitnessTheme {
                DiagnosticsScreen(onNavigateBack = {})
            }
        }

        composeTestRule.onNodeWithTag("diagnostics_back_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("diagnostics_copy_button")
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("diagnostics_clear_button")
            .assertHeightIsAtLeast(48.dp)
    }
}
