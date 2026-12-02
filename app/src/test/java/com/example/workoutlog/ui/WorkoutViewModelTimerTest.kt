package com.example.workoutlog.ui

import androidx.lifecycle.SavedStateHandle
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutLogRepository
import com.example.workoutlog.data.WorkoutSessionWithExercises
import com.example.workoutlog.domain.SuggestedSetValues
import com.example.workoutlog.timer.DefaultRestTimerController
import com.example.workoutlog.timer.NoOpRestTimerVibrator
import com.example.workoutlog.timer.RestTimerState
import com.example.workoutlog.timer.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutViewModelTimerTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeWorkoutLogRepository : WorkoutLogRepository {
        var nextAddSetResult: Long = 1L
        var shouldThrowOnAddSet: Boolean = false

        override fun observeWorkout(date: Long): Flow<WorkoutSessionWithExercises?> = flowOf(null)
        override suspend fun getWorkout(date: Long): WorkoutSessionWithExercises? = null
        override suspend fun addExerciseToDay(
            date: Long,
            exerciseKey: String,
            exerciseName: String,
            planSets: Int?,
            planReps: Int?,
            planWeightKg: Double?,
            planDurationSeconds: Int?
        ): Long? = 1L
        override suspend fun updateExercisePlan(
            exerciseId: Long,
            planSets: Int?,
            planReps: Int?,
            planWeightKg: Double?,
            planDurationSeconds: Int?
        ) = Unit
        override suspend fun deleteExercise(exerciseId: Long) = Unit
        override suspend fun addSet(exerciseId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?): Long {
            if (shouldThrowOnAddSet) throw IllegalStateException("DB write failed")
            return nextAddSetResult
        }
        override suspend fun editSet(setId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?) = Unit
        override suspend fun deleteSet(setId: Long) = Unit
        override suspend fun setSessionNote(sessionId: Long, note: String?) = Unit
        override suspend fun setExerciseNote(exerciseId: Long, note: String?) = Unit
        override suspend fun deleteWorkout(date: Long) = Unit
        override suspend fun findPreviousSessionSets(exerciseKey: String, beforeDate: Long): PreviousSessionSummary? = null
    }

    private class FakeAppSettings(
        autoStart: Boolean = true,
        defaultSeconds: Int = 90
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

        private val _autoStart = MutableStateFlow(autoStart)
        override val restTimerAutoStart: StateFlow<Boolean> = _autoStart
        override fun setRestTimerAutoStart(enabled: Boolean) {
            _autoStart.value = enabled
        }

        private val _defaultSeconds = MutableStateFlow(defaultSeconds)
        override val restTimerDefaultSeconds: StateFlow<Int> = _defaultSeconds
        override fun setRestTimerDefaultSeconds(seconds: Int) {
            _defaultSeconds.value = seconds
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildVm(
        repo: FakeWorkoutLogRepository = FakeWorkoutLogRepository(),
        settings: FakeAppSettings = FakeAppSettings(),
        logError: ((String, Throwable) -> Unit)? = null
    ): Pair<WorkoutViewModel, DefaultRestTimerController> {
        val controller = DefaultRestTimerController(
            appSettings = settings,
            timeSource = object : TimeSource {
                override fun elapsedRealtime(): Long = 5_000L
            },
            vibrator = NoOpRestTimerVibrator
        )
        val vm = if (logError != null) {
            WorkoutViewModel(
                savedStateHandle = SavedStateHandle(mapOf("epochDay" to 20_000L)),
                workoutLogRepository = repo,
                appSettings = settings,
                routineRepository = null,
                restTimer = controller,
                logError = logError
            )
        } else {
            WorkoutViewModel(
                savedStateHandle = SavedStateHandle(mapOf("epochDay" to 20_000L)),
                workoutLogRepository = repo,
                appSettings = settings,
                routineRepository = null,
                restTimer = controller
            )
        }
        return vm to controller
    }

    @Test
    fun addSetStartsTimerWhenAutoStartOn() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { nextAddSetResult = 42L }
        val settings = FakeAppSettings(autoStart = true, defaultSeconds = 75)
        val (vm, controller) = buildVm(repo, settings)

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertTrue(controller.state.value is RestTimerState.Running)
        assertEquals(
            RestTimerState.Running(endsAtMillis = 80_000L, totalSeconds = 75),
            controller.state.value
        )
    }

    @Test
    fun addSetSkipsTimerWhenAutoStartOff() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { nextAddSetResult = 42L }
        val settings = FakeAppSettings(autoStart = false)
        val (vm, controller) = buildVm(repo, settings)

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)
    }

    @Test
    fun addSetSkipsTimerWhenRepoThrows() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { shouldThrowOnAddSet = true }
        val settings = FakeAppSettings(autoStart = true)
        val recorded = mutableListOf<Pair<String, Throwable>>()
        val (vm, controller) = buildVm(repo, settings) { msg, t -> recorded.add(msg to t) }

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)
        assertEquals(1, recorded.size)
    }

    @Test
    fun addSetLogsFailureWhenRepoThrows() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { shouldThrowOnAddSet = true }
        val settings = FakeAppSettings(autoStart = true)
        val recorded = mutableListOf<Pair<String, Throwable>>()
        val (vm, controller) = buildVm(repo, settings) { msg, t -> recorded.add(msg to t) }

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)
        assertEquals(1, recorded.size)
        assertTrue(recorded[0].second is IllegalStateException)
        assertEquals("DB write failed", recorded[0].second.message)
    }

    @Test
    fun addSetDefaultLogDoesNotCrashOnJvm() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { shouldThrowOnAddSet = true }
        val settings = FakeAppSettings(autoStart = true)
        val (vm, controller) = buildVm(repo, settings)

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)
    }

    @Test
    fun addSetSkipsTimerWhenNonPositiveId() = runTest(testDispatcher) {
        val repo = FakeWorkoutLogRepository().apply { nextAddSetResult = 0L }
        val settings = FakeAppSettings(autoStart = true)
        val (vm, controller) = buildVm(repo, settings)

        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)

        repo.nextAddSetResult = -1L
        vm.addSet(1L, SuggestedSetValues(weightKg = 60.0, reps = 8, durationSeconds = null))
        assertEquals(RestTimerState.Idle, controller.state.value)
    }
}
