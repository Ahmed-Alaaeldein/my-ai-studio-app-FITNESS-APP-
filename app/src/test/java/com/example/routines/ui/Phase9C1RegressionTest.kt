package com.example.routines.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.diary.data.UserDatabase
import com.example.routines.data.DefaultRoutineRepository
import com.example.routines.data.RoutineCreateResult
import com.example.routines.data.RoutineRepository
import com.example.routines.data.StartRoutineMode
import com.example.routines.domain.RoutineNameDraft
import com.example.routines.domain.RoutineNameError
import com.example.routines.domain.routineNameErrorMessageRes
import com.example.settings.data.DefaultAppSettings
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workoutlog.data.WorkoutLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class Phase9C1RegressionTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var workoutLogRepository: WorkoutLogRepository
    private lateinit var routineRepository: RoutineRepository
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
        workoutLogRepository = DefaultWorkoutLogRepository(database.workoutLogDao())
        routineRepository = DefaultRoutineRepository(database, workoutLogRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun testT1_regression_createButtonString_and_nameErrorVisibility() = runTest(testDispatcher) {
        // B1: Create routine dialog confirm button must use R.string.dialog_create_routine_confirm ("Create")
        val createConfirmRes = R.string.dialog_create_routine_confirm
        val deleteConfirmRes = R.string.dialog_delete_workout_confirm
        assertNotEquals(deleteConfirmRes, createConfirmRes)
        assertEquals("Create", context.getString(createConfirmRes))

        // B2: Shared mapping function for all three typed errors
        assertEquals(R.string.error_routine_name_empty, routineNameErrorMessageRes(RoutineNameError.EMPTY))
        assertEquals(R.string.error_routine_name_too_long, routineNameErrorMessageRes(RoutineNameError.TOO_LONG))
        assertEquals(R.string.error_routine_name_duplicate, routineNameErrorMessageRes(RoutineNameError.DUPLICATE))
        assertNull(routineNameErrorMessageRes(null))

        // Prepopulate a routine for duplicate check
        routineRepository.createRoutine("Leg Day")

        // 1. Test RoutinesViewModel create dialog error flow
        val routinesVm = RoutinesViewModel(routineRepository, workoutLogRepository)
        val rJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            routinesVm.uiState.collect {}
        }
        routinesVm.uiState.first { it.isInitialized }

        routinesVm.requestCreateRoutine()
        routinesVm.confirmCreateRoutine("") {}
        val emptyState = routinesVm.uiState.first { it.createNameError != null }
        assertEquals(RoutineNameError.EMPTY, emptyState.createNameError)
        assertEquals(R.string.error_routine_name_empty, routineNameErrorMessageRes(emptyState.createNameError))

        routinesVm.confirmCreateRoutine("A".repeat(61)) {}
        val tooLongState = routinesVm.uiState.first { it.createNameError == RoutineNameError.TOO_LONG }
        assertEquals(RoutineNameError.TOO_LONG, tooLongState.createNameError)
        assertEquals(R.string.error_routine_name_too_long, routineNameErrorMessageRes(tooLongState.createNameError))

        routinesVm.confirmCreateRoutine("leg day") {} // different case duplicate
        val dupState = routinesVm.uiState.first { it.createNameError == RoutineNameError.DUPLICATE }
        assertEquals(RoutineNameError.DUPLICATE, dupState.createNameError)
        assertEquals(R.string.error_routine_name_duplicate, routineNameErrorMessageRes(dupState.createNameError))

        // 2. Test RoutinesViewModel rename dialog error flow
        val legDaySummary = routinesVm.uiState.value.routines.first { it.name == "Leg Day" }
        routinesVm.requestRenameRoutine(legDaySummary)
        routinesVm.confirmRenameRoutine("")
        val renameEmpty = routinesVm.uiState.first { it.renameNameError == RoutineNameError.EMPTY }
        assertEquals(RoutineNameError.EMPTY, renameEmpty.renameNameError)

        // 3. Test RoutineEditorViewModel name error flow
        val savedStateHandle = SavedStateHandle(mapOf("routineId" to legDaySummary.id))
        val editorVm = RoutineEditorViewModel(savedStateHandle, routineRepository, appSettings)
        val eJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            editorVm.uiState.collect {}
        }
        editorVm.uiState.first { it.isInitialized }

        editorVm.onNameTextChanged("")
        editorVm.trySaveName()
        val editorEmpty = editorVm.uiState.first { it.nameError == RoutineNameError.EMPTY }
        assertEquals(RoutineNameError.EMPTY, editorEmpty.nameError)
        assertEquals(R.string.error_routine_name_empty, routineNameErrorMessageRes(editorEmpty.nameError))

        editorVm.onNameTextChanged("A".repeat(61))
        editorVm.trySaveName()
        val editorTooLong = editorVm.uiState.first { it.nameError == RoutineNameError.TOO_LONG }
        assertEquals(RoutineNameError.TOO_LONG, editorTooLong.nameError)

        rJob.cancel()
        eJob.cancel()
    }

    @Test
    fun testT2_regression_editorDraftPreservesTrailingSpaces_andDoesNotWritePerKeystroke() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Initial Name") as RoutineCreateResult.Success
        val routineId = createRes.routineId

        val savedStateHandle = SavedStateHandle(mapOf("routineId" to routineId))
        val viewModel = RoutineEditorViewModel(savedStateHandle, routineRepository, appSettings)

        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.uiState.first { it.isInitialized }

        // Drive character-by-character typing: "P", "Pu", "Pus", "Push", "Push ", "Push D", "Push Da", "Push Day"
        val keystrokes = listOf("P", "Pu", "Pus", "Push", "Push ", "Push D", "Push Da", "Push Day")
        for (text in keystrokes) {
            viewModel.onNameTextChanged(text)
            // Assert draft in ViewModel equals exact text at every step (including trailing space)
            assertEquals(text, viewModel.nameDraft.text)
            val currentState = viewModel.uiState.first { it.nameDraft == text }
            assertEquals(text, currentState.nameDraft)

            // Assert nothing is written to DB before explicit save
            val inDb = routineRepository.getRoutine(routineId)?.routine?.name
            assertEquals("Initial Name", inDb)
        }

        // Try save valid draft "Push Day"
        val saved = viewModel.saveNameDraft()
        assertTrue(saved)
        val storedInDb = routineRepository.getRoutine(routineId)?.routine?.name
        assertEquals("Push Day", storedInDb)
        assertNull(viewModel.uiState.value.nameError)

        // Invalid draft (empty): try save should fail, show error, and DB stays "Push Day"
        viewModel.onNameTextChanged("   ")
        val savedInvalid = viewModel.saveNameDraft()
        assertFalse(savedInvalid)
        val errorState = viewModel.uiState.first { it.nameError == RoutineNameError.EMPTY }
        assertEquals(RoutineNameError.EMPTY, errorState.nameError)
        assertEquals("Push Day", routineRepository.getRoutine(routineId)?.routine?.name)

        // Leaving with an INVALID draft must NOT trap the user: discard draft, previous name kept in DB
        viewModel.performLeave()
        assertEquals("Push Day", routineRepository.getRoutine(routineId)?.routine?.name)

        // Leaving with a VALID draft saves it:
        viewModel.onNameTextChanged("Chest and Arms")
        viewModel.performLeave()
        assertEquals("Chest and Arms", routineRepository.getRoutine(routineId)?.routine?.name)

        collectorJob.cancel()
    }

    @Test
    fun testT3_regression_startRoutineRefreshesPlanForExistingExercises() = runTest(testDispatcher) {
        val day = 19800L
        val createRes = routineRepository.createRoutine("Push Day") as RoutineCreateResult.Success
        val routineId = createRes.routineId

        val exId = routineRepository.addExerciseToRoutine(routineId, "bench", "Bench Press")
        routineRepository.setExercisePlan(exId, sets = 3, reps = 8, weightKg = 80.0, durationSec = null, note = null)

        // Start routine first time on empty day
        val res1 = routineRepository.startRoutine(routineId, day)
        assertEquals(1, res1.addedCount)
        assertEquals(0, res1.updatedCount)
        assertEquals(0, res1.unchangedCount)

        val dayWorkout1 = workoutLogRepository.getWorkout(day)
        val benchInDay1 = dayWorkout1?.exercises?.find { it.exercise.exerciseKey == "bench" }
        assertNotNull(benchInDay1)
        assertEquals(3, benchInDay1?.exercise?.planSets)
        assertEquals(80.0, benchInDay1?.exercise?.planWeightKg ?: 0.0, 0.001)

        // Log a set for Bench Press
        workoutLogRepository.addSet(benchInDay1!!.exercise.id, weightKg = 80.0, reps = 8, durationSeconds = null)

        // Now edit routine plan: sets = 4, reps = 6, weightKg = null (cleared!), duration = 45s
        routineRepository.setExercisePlan(exId, sets = 4, reps = 6, weightKg = null, durationSec = 45, note = null)

        // Start routine again on same day (C1: plan refresh)
        val res2 = routineRepository.startRoutine(routineId, day)
        assertEquals(0, res2.addedCount)
        assertEquals(1, res2.updatedCount)
        assertEquals(0, res2.unchangedCount)

        val dayWorkout2 = workoutLogRepository.getWorkout(day)
        val benchInDay2 = dayWorkout2?.exercises?.find { it.exercise.exerciseKey == "bench" }
        assertNotNull(benchInDay2)
        assertEquals(4, benchInDay2?.exercise?.planSets)
        assertNull(benchInDay2?.exercise?.planWeightKg) // Cleared to null
        assertEquals(45, benchInDay2?.exercise?.planDurationSeconds)
        assertEquals(1, benchInDay2?.sets?.size) // Logged set is preserved!

        // Condition 4 test: starting again with UNCHANGED plan values counts as unchanged
        val res3 = routineRepository.startRoutine(routineId, day)
        assertEquals(0, res3.addedCount)
        assertEquals(0, res3.updatedCount)
        assertEquals(1, res3.unchangedCount)
    }

    @Test
    fun testT4_conflictDialog_and_replaceUnloggedExercises() = runTest(testDispatcher) {
        val day = 19900L

        // Set up Routine R: has exercise B ("squat") and exercise C ("deadlift")
        val rRes = routineRepository.createRoutine("Leg & Back") as RoutineCreateResult.Success
        val rId = rRes.routineId
        val bExId = routineRepository.addExerciseToRoutine(rId, "squat", "Barbell Squat")
        routineRepository.setExercisePlan(bExId, sets = 5, reps = 5, weightKg = 100.0, durationSec = null, note = null)
        val cExId = routineRepository.addExerciseToRoutine(rId, "deadlift", "Deadlift")
        routineRepository.setExercisePlan(cExId, sets = 3, reps = 5, weightKg = 140.0, durationSec = null, note = null)

        // Set up Day: has exercise A ("bench", with logged set), exercise B ("squat", no logged sets), and exercise D ("curl", no logged sets)
        val aDayId = workoutLogRepository.addExerciseToDay(day, "bench", "Bench Press")!!
        workoutLogRepository.addSet(aDayId, weightKg = 75.0, reps = 10, durationSeconds = null)

        val bDayId = workoutLogRepository.addExerciseToDay(day, "squat", "Barbell Squat", planSets = 3, planReps = 10, planWeightKg = 80.0, planDurationSeconds = null)!!
        val dDayId = workoutLogRepository.addExerciseToDay(day, "curl", "Bicep Curl")!!

        // Check RoutinesViewModel conflict dialog flow (Rule L1 test)
        val viewModel = RoutinesViewModel(routineRepository, workoutLogRepository)
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.uiState.first { it.isInitialized }

        assertFalse(viewModel.uiState.value.showStartConflictDialog)
        assertNull(viewModel.uiState.value.pendingStartConflict)

        // Request starting routine R for day
        viewModel.startRoutine(rId, day) {}
        // Since day has 3 exercises, conflict dialog opens immediately
        val conflictState = viewModel.uiState.first { it.showStartConflictDialog }
        assertTrue(conflictState.showStartConflictDialog)
        val conflict = conflictState.pendingStartConflict
        assertNotNull(conflict)
        assertEquals(rId, conflict?.routineId)

        // Test C2 / C3 / Condition 3 with REPLACE_UNLOGGED:
        // A has logged sets -> KEPT
        // B is unlogged, but B is ALSO in routine R -> KEPT and plan updated
        // D is unlogged, NOT in routine R -> REMOVED
        // C is in routine R -> ADDED
        val startResult = routineRepository.startRoutine(rId, day, StartRoutineMode.REPLACE_UNLOGGED)

        val workoutAfter = workoutLogRepository.getWorkout(day)
        val exercisesAfter = workoutAfter?.exercises.orEmpty().sortedBy { it.exercise.position }
        val keysAfter = exercisesAfter.map { it.exercise.exerciseKey }

        // A is kept with its sets
        assertTrue(keysAfter.contains("bench"))
        val aEx = exercisesAfter.find { it.exercise.exerciseKey == "bench" }
        assertEquals(1, aEx?.sets?.size)

        // B was unlogged but is IN routine -> KEPT and updated
        assertTrue(keysAfter.contains("squat"))
        val bEx = exercisesAfter.find { it.exercise.exerciseKey == "squat" }
        assertEquals(5, bEx?.exercise?.planSets)
        assertEquals(100.0, bEx?.exercise?.planWeightKg ?: 0.0, 0.001)

        // D was unlogged and NOT in routine -> REMOVED
        assertFalse("D (curl) should have been removed", keysAfter.contains("curl"))

        // C was added
        assertTrue(keysAfter.contains("deadlift"))

        // C3: Contiguous positions 0, 1, 2...
        assertEquals(listOf(0, 1, 2), exercisesAfter.map { it.exercise.position })

        // Check empty day starts immediately with no dialog
        val emptyDay = 20000L
        val emptyResult = routineRepository.startRoutine(rId, emptyDay, StartRoutineMode.ADD)
        assertEquals(2, emptyResult.addedCount)
        val emptyWorkout = workoutLogRepository.getWorkout(emptyDay)
        assertEquals(2, emptyWorkout?.exercises?.size)

        collectorJob.cancel()
    }
}
