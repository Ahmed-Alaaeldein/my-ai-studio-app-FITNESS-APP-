package com.example.workoutlog.timer

import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class RestTimerControllerTest {

    private class FakeTimeSource(var nowMillis: Long = 10_000L) : TimeSource {
        override fun elapsedRealtime(): Long = nowMillis
    }

    private class FakeVibrator : RestTimerVibrator {
        private val _count = AtomicInteger(0)
        val count: Int get() = _count.get()
        override fun vibrateRestOver() {
            _count.incrementAndGet()
        }
    }

    private class FakeRestSettings(
        defaultSeconds: Int = 90,
        vibrate: Boolean = true
    ) : AppSettings {
        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) = Unit
        override val profileSettings: StateFlow<ProfileSettings> = MutableStateFlow(ProfileSettings())
        override fun updateProfileSettings(settings: ProfileSettings) = Unit
        override val profileSaved: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setProfileSaved(saved: Boolean) = Unit
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setFirstRunDone(done: Boolean) = Unit
        override fun isFirstRunDoneSync(): Boolean = false
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(null)
        override fun setCalorieTargetKcal(target: Double?) = Unit
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setEnergyMigrationPromptDone(done: Boolean) = Unit
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) = Unit
        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) = Unit
        override val workoutsTabMode: StateFlow<WorkoutsTabMode> = MutableStateFlow(WorkoutsTabMode.WORKOUT)
        override fun setWorkoutsTabMode(mode: WorkoutsTabMode) = Unit
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) = Unit
        override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
        override fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) = Unit
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) = Unit
        override val muscleMappingMode: StateFlow<MuscleMappingMode> = MutableStateFlow(MuscleMappingMode.GROUPS)
        override fun setMuscleMappingMode(mode: MuscleMappingMode) = Unit

        private val _defaultSeconds = MutableStateFlow(defaultSeconds)
        override val restTimerDefaultSeconds: StateFlow<Int> = _defaultSeconds
        override fun setRestTimerDefaultSeconds(seconds: Int) {
            _defaultSeconds.value = seconds
        }

        private val _vibrate = MutableStateFlow(vibrate)
        override val restTimerVibrate: StateFlow<Boolean> = _vibrate
        override fun setRestTimerVibrate(enabled: Boolean) {
            _vibrate.value = enabled
        }
    }

    @Test
    fun initialStateIsIdle() {
        val controller = DefaultRestTimerController(FakeRestSettings(), FakeTimeSource(), FakeVibrator())
        assertEquals(RestTimerState.Idle, controller.state.value)
    }

    @Test
    fun startRestartsActiveOrFinishedTimer() {
        val clock = FakeTimeSource(1_000L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())

        controller.start(60)
        assertEquals(RestTimerState.Running(endsAtMillis = 61_000L, totalSeconds = 60), controller.state.value)

        clock.nowMillis = 5_000L
        controller.start(45)
        assertEquals(RestTimerState.Running(endsAtMillis = 50_000L, totalSeconds = 45), controller.state.value)

        clock.nowMillis = 55_000L
        controller.syncExpired(allowVibrate = false)
        assertEquals(RestTimerState.Finished, controller.state.value)

        controller.start(30)
        assertEquals(RestTimerState.Running(endsAtMillis = 85_000L, totalSeconds = 30), controller.state.value)
    }

    @Test
    fun manualStartUsesDefaultFromSettings() {
        val clock = FakeTimeSource(2_000L)
        val settings = FakeRestSettings(defaultSeconds = 120)
        val controller = DefaultRestTimerController(settings, clock, FakeVibrator())

        controller.start()
        assertEquals(RestTimerState.Running(endsAtMillis = 122_000L, totalSeconds = 120), controller.state.value)
    }

    @Test
    fun invalidDurationClampedToFiveAndSixHundred() {
        val clock = FakeTimeSource(0L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())

        controller.start(1)
        assertEquals(RestTimerState.Running(endsAtMillis = 5_000L, totalSeconds = 5), controller.state.value)

        controller.start(-20)
        assertEquals(RestTimerState.Running(endsAtMillis = 5_000L, totalSeconds = 5), controller.state.value)

        controller.start(999)
        assertEquals(RestTimerState.Running(endsAtMillis = 600_000L, totalSeconds = 600), controller.state.value)
    }

    @Test
    fun plus15ClampsAtSixHundredSeconds() {
        val clock = FakeTimeSource(0L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())

        controller.start(590)
        controller.addSeconds(15)
        assertEquals(RestTimerState.Running(endsAtMillis = 600_000L, totalSeconds = 600), controller.state.value)
    }

    @Test
    fun minus15ClampsAtFiveSecondMinimum() {
        val clock = FakeTimeSource(0L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())

        controller.start(20)
        controller.addSeconds(-15)
        assertEquals(RestTimerState.Running(endsAtMillis = 5_000L, totalSeconds = 5), controller.state.value)

        controller.start(10)
        controller.addSeconds(-8)
        assertEquals(RestTimerState.Running(endsAtMillis = 5_000L, totalSeconds = 5), controller.state.value)
    }

    @Test
    fun minus15BelowMinimumFinishesTimer() {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, vibrator)

        controller.start(18)
        controller.addSeconds(-15, allowVibrate = true)
        assertEquals(RestTimerState.Finished, controller.state.value)
        assertEquals(1, vibrator.count)
    }

    @Test
    fun finishedEmittedOnceAndVibratesOnce() = runTest {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, vibrator)
        val states = mutableListOf<RestTimerState>()
        val job = launch { controller.state.collect { states.add(it) } }
        runCurrent()

        controller.start(10)
        runCurrent()

        clock.nowMillis = 10_000L
        controller.syncExpired(allowVibrate = true)
        controller.syncExpired(allowVibrate = true)
        controller.syncExpired(allowVibrate = true)
        runCurrent()

        assertEquals(1, states.count { it is RestTimerState.Finished })
        assertEquals(1, vibrator.count)
        job.cancel()
    }

    @Test
    fun longClockJumpResolvesToFinishedOnObserve() = runTest {
        val clock = FakeTimeSource(1_000L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, vibrator)

        controller.start(30)
        clock.nowMillis = 5_000_000L

        val snapshot = controller.observeCountdown(isResumed = { false }).first()
        assertEquals(RestTimerUiSnapshot.Finished, snapshot)
        assertEquals(RestTimerState.Finished, controller.state.value)
        assertEquals(0, vibrator.count)
    }

    @Test
    fun vibrateSkippedWhenSettingOffOrNotResumed() {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val settings = FakeRestSettings(vibrate = false)
        val controller = DefaultRestTimerController(settings, clock, vibrator)

        controller.start(10)
        clock.nowMillis = 10_000L
        controller.syncExpired(allowVibrate = true)
        assertEquals(0, vibrator.count)

        settings.setRestTimerVibrate(true)
        controller.start(10)
        clock.nowMillis = 20_000L
        controller.syncExpired(allowVibrate = false)
        assertEquals(0, vibrator.count)
    }

    @Test
    fun stopAndDismissResetStateToIdle() {
        val clock = FakeTimeSource(0L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())

        controller.start(60)
        controller.stop()
        assertEquals(RestTimerState.Idle, controller.state.value)

        controller.start(10)
        clock.nowMillis = 10_000L
        controller.syncExpired(allowVibrate = false)
        assertEquals(RestTimerState.Finished, controller.state.value)

        controller.dismissFinished()
        assertEquals(RestTimerState.Idle, controller.state.value)
    }

    @Test
    fun observeCountdownStopsWhenUnobserved() = runTest {
        val clock = FakeTimeSource(0L)
        val controller = DefaultRestTimerController(FakeRestSettings(), clock, FakeVibrator())
        controller.start(5)

        val snapshots = mutableListOf<RestTimerUiSnapshot>()
        val job = launch {
            controller.observeCountdown(isResumed = { true }, tickMillis = 250L)
                .take(2)
                .toList(snapshots)
        }
        runCurrent()
        clock.nowMillis += 1_000L
        advanceTimeBy(1_000L)
        runCurrent()
        job.join()

        assertEquals(
            listOf(
                RestTimerUiSnapshot.Running(5, 5),
                RestTimerUiSnapshot.Running(4, 5)
            ),
            snapshots
        )
        assertTrue(controller.state.value is RestTimerState.Running)
    }

    @Test
    fun backgroundExpiryThenResumeDoesNotVibrate() {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(vibrate = true), clock, vibrator)

        controller.start(10)
        clock.nowMillis = 15_000L

        assertEquals(RestTimerState.Finished, controller.syncExpired(allowVibrate = false))
        assertEquals(0, vibrator.count)

        assertEquals(RestTimerState.Finished, controller.syncExpired(allowVibrate = true))
        assertEquals(0, vibrator.count)
    }

    @Test
    fun expiryWithVibrateSettingOffDoesNotVibrate() {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val settings = FakeRestSettings(vibrate = false)
        val controller = DefaultRestTimerController(settings, clock, vibrator)

        controller.start(10)
        clock.nowMillis = 10_000L
        assertEquals(RestTimerState.Finished, controller.syncExpired(allowVibrate = true))
        assertEquals(0, vibrator.count)

        settings.setRestTimerVibrate(true)
        assertEquals(RestTimerState.Finished, controller.syncExpired(allowVibrate = true))
        assertEquals(0, vibrator.count)
    }

    @Test
    fun twoConcurrentSyncExpiredCallsVibrateOnce() {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(vibrate = true), clock, vibrator)

        controller.start(10)
        clock.nowMillis = 10_000L

        val ready = CountDownLatch(2)
        val startGate = CountDownLatch(1)
        val t1 = Thread {
            ready.countDown()
            startGate.await()
            controller.syncExpired(allowVibrate = true)
        }
        val t2 = Thread {
            ready.countDown()
            startGate.await()
            controller.syncExpired(allowVibrate = true)
        }
        t1.start()
        t2.start()
        ready.await()
        startGate.countDown()
        t1.join()
        t2.join()

        assertEquals(RestTimerState.Finished, controller.state.value)
        assertEquals(1, vibrator.count)
    }

    @Test
    fun twoCountdownCollectorsAtExpiryVibrateOnce() = runTest {
        val clock = FakeTimeSource(0L)
        val vibrator = FakeVibrator()
        val controller = DefaultRestTimerController(FakeRestSettings(vibrate = true), clock, vibrator)
        controller.start(5)

        val snapsA = mutableListOf<RestTimerUiSnapshot>()
        val snapsB = mutableListOf<RestTimerUiSnapshot>()
        val jobA = launch {
            controller.observeCountdown(isResumed = { true }, tickMillis = 250L).toList(snapsA)
        }
        val jobB = launch {
            controller.observeCountdown(isResumed = { true }, tickMillis = 250L).toList(snapsB)
        }
        runCurrent()

        clock.nowMillis = 5_000L
        advanceTimeBy(250L)
        runCurrent()

        assertEquals(RestTimerState.Finished, controller.state.value)
        assertEquals(1, vibrator.count)
        assertEquals(RestTimerUiSnapshot.Finished, snapsA.last())
        assertEquals(RestTimerUiSnapshot.Finished, snapsB.last())
        jobA.cancel()
        jobB.cancel()
    }
}
