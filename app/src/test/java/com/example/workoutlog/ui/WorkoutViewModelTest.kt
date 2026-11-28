package com.example.workoutlog.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.domain.WeightUnit
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workoutlog.data.WorkoutLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkoutViewModelTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: WorkoutLogRepository
    private lateinit var appSettings: DefaultAppSettings
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        appSettings = DefaultAppSettings(context)

        database = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        repository = DefaultWorkoutLogRepository(database.workoutLogDao())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun testEmptyDayState() = runTest(testDispatcher) {
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to 19800L))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val state = viewModel.uiState.first()
        assertEquals(19800L, state.epochDay)
        assertTrue(state.exercises.isEmpty())
        assertEquals(0, state.workoutSummary.totalSets)
        assertEquals(0.0, state.workoutSummary.totalVolumeKg, 0.0)
    }

    @Test
    fun testCommaDecimalsAcceptedAndStored() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "bench", "Barbell Bench Press")!!
        val setId = repository.addSet(exId, 0.0, 1, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        // Pass comma decimal "62,5" and reps "8"
        val success = viewModel.updateSet(
            setId = setId,
            weightText = "62,5",
            repsText = "8",
            durationText = null,
            originalWeightKg = null,
            isWeightTouched = true
        )
        assertTrue(success)

        // Wait for repository emission to reflect the updated set
        val updatedState = viewModel.uiState.first { state ->
            state.exercises.firstOrNull()?.sets?.firstOrNull()?.weightKg == 62.5
        }
        val set = updatedState.exercises[0].sets[0]
        assertEquals(62.5, set.weightKg ?: 0.0, 0.0001)
        assertEquals(8, set.reps)
    }

    @Test
    fun testUntouchedErrors() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "squat", "Squat")!!
        val setId = repository.addSet(exId, 50.0, 5, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        // Both reps and duration empty -> invalid, updateSet must return false
        val success = viewModel.updateSet(
            setId = setId,
            weightText = "100",
            repsText = "",
            durationText = "",
            originalWeightKg = 50.0,
            isWeightTouched = true
        )
        assertFalse(success)

        // Set in DB must remain untouched (50.0 kg, 5 reps)
        val sets = database.workoutLogDao().getSetsForExercise(exId)
        assertEquals(50.0, sets[0].weightKg ?: 0.0, 0.0001)
        assertEquals(5, sets[0].reps)
    }

    @Test
    fun testLbEntryStoredAsKg() = runTest(testDispatcher) {
        // Switch to LB unit
        appSettings.updateProfileSettings(ProfileSettings(weightUnit = WeightUnit.LB))

        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "curl", "Bicep Curl")!!
        val setId = repository.addSet(exId, 0.0, 1, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        // Enter 100 lb, 10 reps
        val success = viewModel.updateSet(
            setId = setId,
            weightText = "100",
            repsText = "10",
            durationText = null,
            originalWeightKg = null,
            isWeightTouched = true
        )
        assertTrue(success)

        // 100 lb must be stored as 45.359237 kg in database
        val updatedState = viewModel.uiState.first { state ->
            val w = state.exercises.firstOrNull()?.sets?.firstOrNull()?.weightKg
            w != null && w > 40.0
        }
        val set = updatedState.exercises[0].sets[0]
        assertEquals(45.359237, set.weightKg ?: 0.0, 0.000001)
    }

    @Test
    fun testUnitSwitchingChangesDisplayWithoutAlteringStoredValues() = runTest(testDispatcher) {
        // Start in KG
        appSettings.updateProfileSettings(ProfileSettings(weightUnit = WeightUnit.KG))

        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "deadlift", "Deadlift")!!
        repository.addSet(exId, 100.0, 5, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        // In KG mode: summary volume is 500 kg
        val stateKg = viewModel.uiState.first { it.workoutSummary.totalVolumeKg == 500.0 }
        assertEquals(500.0, stateKg.workoutSummary.totalVolumeKg, 0.01)
        assertEquals("500", stateKg.workoutSummary.displayVolume(WeightUnit.KG))

        // Switch setting to LB
        appSettings.updateProfileSettings(ProfileSettings(weightUnit = WeightUnit.LB))

        // In LB mode: summary volume displayed is ~1102.31 lb
        val stateLb = viewModel.uiState.first { it.weightUnit == WeightUnit.LB }
        assertEquals("1102.31", stateLb.workoutSummary.displayVolume(WeightUnit.LB))

        // Stored value in DB must remain exactly 100.0 kg
        val sets = database.workoutLogDao().getSetsForExercise(exId)
        assertEquals(100.0, sets[0].weightKg ?: 0.0, 0.0001)
    }

    @Test
    fun testOrphanExerciseKeyDisplaysCleanly() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        // Exercise key that does not exist in ExerciseDatabase
        repository.addExerciseToDay(date, "orphan_custom_key_999", "Custom Cable Fly")

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val state = viewModel.uiState.first { it.exercises.isNotEmpty() }
        assertEquals(1, state.exercises.size)
        assertEquals("Custom Cable Fly", state.exercises[0].exerciseName)
        assertEquals("orphan_custom_key_999", state.exercises[0].exerciseKey)
    }

    @Test
    fun testDuplicateAddReturnsExistingBlock() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))

        // First call to the exact repository method invoked by "Add to workout" in MainScreen:
        // app.container.workoutLogRepository.addExerciseToDay(today, key, name)
        val firstAddResult = repository.addExerciseToDay(date, "bench_press", "Bench Press")
        assertNotNull(firstAddResult)

        // Add a set to this exercise block
        repository.addSet(firstAddResult!!, 80.0, 8, null)

        // Second call with duplicate key on the same day: returns null (already added)
        val secondAddResult = repository.addExerciseToDay(date, "bench_press", "Bench Press")
        assertEquals(null, secondAddResult)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)
        val state = viewModel.uiState.first { it.exercises.isNotEmpty() }

        // Exactly 1 exercise block exists with its existing set intact
        assertEquals(1, state.exercises.size)
        assertEquals("bench_press", state.exercises[0].exerciseKey)
        assertEquals(firstAddResult, state.exercises[0].exerciseId)
        assertEquals(1, state.exercises[0].sets.size)
        assertEquals(80.0, state.exercises[0].sets[0].weightKg ?: 0.0, 0.001)
    }

    @Test
    fun testDeleteSet() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "squat", "Squat")!!
        val set1Id = repository.addSet(exId, 100.0, 5, null)
        val set2Id = repository.addSet(exId, 100.0, 5, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)
        val stateInitial = viewModel.uiState.first { it.exercises.firstOrNull()?.sets?.size == 2 }
        assertEquals(2, stateInitial.exercises[0].sets.size)
        assertEquals(1000.0, stateInitial.workoutSummary.totalVolumeKg, 0.01)

        // Delete set 1 via ViewModel
        viewModel.deleteSet(set1Id)

        val stateAfter = viewModel.uiState.first { it.exercises.firstOrNull()?.sets?.size == 1 }
        assertEquals(1, stateAfter.exercises[0].sets.size)
        assertEquals(set2Id, stateAfter.exercises[0].sets[0].id)
        assertEquals(500.0, stateAfter.workoutSummary.totalVolumeKg, 0.01)
    }

    @Test
    fun testDeleteExercise() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val ex1Id = repository.addExerciseToDay(date, "pull_up", "Pull Up")!!
        repository.addSet(ex1Id, null, 10, null)
        val ex2Id = repository.addExerciseToDay(date, "dip", "Dip")!!
        repository.addSet(ex2Id, null, 12, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)
        val stateInitial = viewModel.uiState.first { it.exercises.size == 2 }
        assertEquals(2, stateInitial.exercises.size)

        // Delete exercise 1 via ViewModel request + confirm flow
        viewModel.requestDeleteExercise(ex1Id)
        viewModel.confirmDeleteExercise()

        val stateAfter = viewModel.uiState.first { it.exercises.size == 1 }
        assertEquals("dip", stateAfter.exercises[0].exerciseKey)
        assertEquals(ex2Id, stateAfter.exercises[0].exerciseId)

        // Verify cascade delete: sets for ex1Id are removed from database
        assertTrue(database.workoutLogDao().getSetsForExercise(ex1Id).isEmpty())
    }

    @Test
    fun testDeleteDay() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val exId = repository.addExerciseToDay(date, "deadlift", "Deadlift")!!
        repository.addSet(exId, 120.0, 5, null)

        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)
        val stateWithSession = viewModel.uiState.first { it.session != null }
        val sessionId = stateWithSession.session!!.session.id

        viewModel.updateSessionNote(sessionId, "Heavy deadlift day")
        val stateInitial = viewModel.uiState.first { it.exercises.isNotEmpty() && it.session?.session?.note == "Heavy deadlift day" }
        assertEquals(1, stateInitial.exercises.size)

        // Delete entire day's workout via ViewModel request + confirm flow
        viewModel.requestDeleteWorkout()
        viewModel.confirmDeleteWorkout()

        val stateAfter = viewModel.uiState.first { it.exercises.isEmpty() && it.session == null }
        assertEquals(0, stateAfter.exercises.size)
        assertEquals(null, stateAfter.session)
        assertEquals(0, stateAfter.workoutSummary.totalSets)
        assertEquals(0.0, stateAfter.workoutSummary.totalVolumeKg, 0.001)

        val sessionInDb = database.workoutLogDao().getSessionByDate(date)
        assertEquals(null, sessionInDb)
    }

    @Test
    fun testRequestDeleteWorkoutUpdatesUiStateImmediatelyWithoutOtherChanges() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        assertFalse(viewModel.uiState.value.showDeleteDialog)

        // Request delete workout without any database or profile modification
        viewModel.requestDeleteWorkout()
        val updatedState = viewModel.uiState.first { it.showDeleteDialog }

        assertTrue(
            "Expected uiState.showDeleteDialog to be true immediately without other state changes",
            updatedState.showDeleteDialog
        )
        assertTrue(viewModel.uiState.value.showDeleteDialog)

        collectorJob.cancel()
    }

    @Test
    fun testCancelDeleteWorkoutUpdatesUiStateImmediately() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        viewModel.requestDeleteWorkout()
        val requestedState = viewModel.uiState.first { it.showDeleteDialog }
        assertTrue(
            "Expected uiState.showDeleteDialog to be true immediately after request",
            requestedState.showDeleteDialog
        )
        assertTrue(viewModel.uiState.value.showDeleteDialog)

        viewModel.cancelDeleteWorkout()
        val cancelledState = viewModel.uiState.first { !it.showDeleteDialog }
        assertFalse(
            "Expected uiState.showDeleteDialog to be false immediately after cancel",
            cancelledState.showDeleteDialog
        )
        assertFalse(viewModel.uiState.value.showDeleteDialog)

        collectorJob.cancel()
    }

    @Test
    fun testRequestDeleteExerciseUpdatesUiStateImmediatelyWithoutOtherChanges() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        assertNull(viewModel.uiState.value.exerciseToDelete)

        // Request delete exercise 42L without any database or profile modification
        viewModel.requestDeleteExercise(42L)
        val requestedState = viewModel.uiState.first { it.exerciseToDelete == 42L }

        assertEquals(
            "Expected uiState.exerciseToDelete to be 42L immediately without other state changes",
            42L,
            requestedState.exerciseToDelete
        )
        assertEquals(42L, viewModel.uiState.value.exerciseToDelete)

        collectorJob.cancel()
    }

    @Test
    fun testCancelDeleteExerciseUpdatesUiStateImmediately() = runTest(testDispatcher) {
        val date = 19800L
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        viewModel.requestDeleteExercise(42L)
        val requestedState = viewModel.uiState.first { it.exerciseToDelete == 42L }
        assertEquals(
            "Expected uiState.exerciseToDelete to be 42L immediately after request",
            42L,
            requestedState.exerciseToDelete
        )
        assertEquals(42L, viewModel.uiState.value.exerciseToDelete)

        viewModel.cancelDeleteExercise()
        val cancelledState = viewModel.uiState.first { it.exerciseToDelete == null }
        assertNull(
            "Expected uiState.exerciseToDelete to be null immediately after cancel",
            cancelledState.exerciseToDelete
        )
        assertNull(viewModel.uiState.value.exerciseToDelete)

        collectorJob.cancel()
    }

    @Test
    fun testRequestAndCancelStartRoutineUpdatesUiStateImmediately() = runTest(testDispatcher) {
        val date = 19800L
        val routineRepo = com.example.routines.data.DefaultRoutineRepository(database, repository)
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings, routineRepo)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        assertFalse(viewModel.uiState.value.showStartRoutineDialog)

        // Request start routine
        viewModel.requestStartRoutine()
        val requestedState = viewModel.uiState.first { it.showStartRoutineDialog }
        assertTrue(
            "Expected uiState.showStartRoutineDialog to be true immediately without other state changes",
            requestedState.showStartRoutineDialog
        )
        assertTrue(viewModel.uiState.value.showStartRoutineDialog)

        // Cancel start routine
        viewModel.cancelStartRoutine()
        val cancelledState = viewModel.uiState.first { !it.showStartRoutineDialog }
        assertFalse(
            "Expected uiState.showStartRoutineDialog to be false immediately after cancel",
            cancelledState.showStartRoutineDialog
        )
        assertFalse(viewModel.uiState.value.showStartRoutineDialog)

        collectorJob.cancel()
    }

    @Test
    fun testRequestAndCancelSaveRoutineUpdatesUiStateImmediately() = runTest(testDispatcher) {
        val date = 19800L
        val routineRepo = com.example.routines.data.DefaultRoutineRepository(database, repository)
        val savedStateHandle = SavedStateHandle(mapOf("epochDay" to date))
        val viewModel = WorkoutViewModel(savedStateHandle, repository, appSettings, routineRepo)

        val collectedStates = mutableListOf<WorkoutUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        assertFalse(viewModel.uiState.value.showSaveRoutineDialog)

        // Request save routine
        viewModel.requestSaveRoutine()
        val requestedState = viewModel.uiState.first { it.showSaveRoutineDialog }
        assertTrue(
            "Expected uiState.showSaveRoutineDialog to be true immediately without other state changes",
            requestedState.showSaveRoutineDialog
        )
        assertTrue(viewModel.uiState.value.showSaveRoutineDialog)

        // Cancel save routine
        viewModel.cancelSaveRoutine()
        val cancelledState = viewModel.uiState.first { !it.showSaveRoutineDialog }
        assertFalse(
            "Expected uiState.showSaveRoutineDialog to be false immediately after cancel",
            cancelledState.showSaveRoutineDialog
        )
        assertFalse(viewModel.uiState.value.showSaveRoutineDialog)

        collectorJob.cancel()
    }

    @Test
    fun testBothPickTargets_dayPickAddsToDay_routinePickAddsToRoutineAndTouchesNoWorkoutSession() = runTest(testDispatcher) {
        val day = 19850L
        val routineRepo = com.example.routines.data.DefaultRoutineRepository(database, repository)

        // Target 1: Day Pick adds to Day workout session
        val addedToDay = repository.addExerciseToDay(day, "bench", "Bench Press")
        assertNotNull(addedToDay)
        val dayWorkout = repository.getWorkout(day)
        assertNotNull(dayWorkout)
        assertEquals(1, dayWorkout?.exercises?.size)
        assertEquals("bench", dayWorkout?.exercises?.get(0)?.exercise?.exerciseKey)

        // Target 2: Routine Pick adds to Routine and does NOT touch any workout session on empty day
        val emptyDay = 19851L
        val createRes = routineRepo.createRoutine("Leg Day") as com.example.routines.data.RoutineCreateResult.Success
        val routineId = createRes.routineId

        val addedToRoutineId = routineRepo.addExerciseToRoutine(routineId, "squat", "Squat")
        assertTrue(addedToRoutineId > 0)

        // Verify routine has the exercise
        val routine = routineRepo.getRoutine(routineId)
        assertNotNull(routine)
        assertEquals(1, routine?.exercises?.size)
        assertEquals("squat", routine?.exercises?.get(0)?.exerciseKey)

        // Verify emptyDay has NO workout session created
        val emptyDayWorkout = repository.getWorkout(emptyDay)
        assertEquals(null, emptyDayWorkout)

        // Verify day 19850 still has only its 1 bench press exercise untouched
        val dayWorkoutAfter = repository.getWorkout(day)
        assertEquals(1, dayWorkoutAfter?.exercises?.size)
        assertEquals("bench", dayWorkoutAfter?.exercises?.get(0)?.exercise?.exerciseKey)
    }
}
