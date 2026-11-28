package com.example.routines.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.routines.data.DefaultRoutineRepository
import com.example.routines.data.RoutineCreateResult
import com.example.routines.data.RoutineRepository
import com.example.settings.data.DefaultAppSettings
import com.example.workoutlog.data.DefaultWorkoutLogRepository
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
class RoutineEditorViewModelTest {

    private lateinit var database: UserDatabase
    private lateinit var routineRepository: RoutineRepository
    private lateinit var appSettings: DefaultAppSettings
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        appSettings = DefaultAppSettings(context)

        database = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        val workoutLogRepository = DefaultWorkoutLogRepository(database.workoutLogDao())
        routineRepository = DefaultRoutineRepository(database, workoutLogRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun testPlanDialogL1WithBackgroundCollector() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Chest") as RoutineCreateResult.Success
        val routineId = createRes.routineId
        routineRepository.addExerciseToRoutine(routineId, "bench", "Bench Press")

        val savedStateHandle = SavedStateHandle(mapOf("routineId" to routineId))
        val viewModel = RoutineEditorViewModel(savedStateHandle, routineRepository, appSettings)

        val collectedStates = mutableListOf<RoutineEditorUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }

        val routineWithEx = viewModel.uiState.first { it.isInitialized && it.routineWithExercises?.exercises?.isNotEmpty() == true }
        val exercise = routineWithEx.routineWithExercises!!.exercises.first()

        assertFalse(viewModel.uiState.value.showPlanDialog)
        assertNull(viewModel.uiState.value.editingExercise)

        // Request edit plan
        viewModel.requestEditPlan(exercise)
        val requestedState = viewModel.uiState.first { it.showPlanDialog }
        assertTrue(
            "Expected showPlanDialog to be true immediately without other state changes",
            requestedState.showPlanDialog
        )
        assertTrue(viewModel.uiState.value.showPlanDialog)
        assertEquals(exercise.id, viewModel.uiState.value.editingExercise?.id)

        // Cancel edit plan
        viewModel.cancelEditPlan()
        val cancelledState = viewModel.uiState.first { !it.showPlanDialog }
        assertFalse(
            "Expected showPlanDialog to be false immediately after cancel",
            cancelledState.showPlanDialog
        )
        assertFalse(viewModel.uiState.value.showPlanDialog)
        assertNull(viewModel.uiState.value.editingExercise)

        collectorJob.cancel()
    }

    @Test
    fun testRemoveDialogL1WithBackgroundCollector() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Arms") as RoutineCreateResult.Success
        val routineId = createRes.routineId
        routineRepository.addExerciseToRoutine(routineId, "curl", "Bicep Curl")

        val savedStateHandle = SavedStateHandle(mapOf("routineId" to routineId))
        val viewModel = RoutineEditorViewModel(savedStateHandle, routineRepository, appSettings)

        val collectedStates = mutableListOf<RoutineEditorUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }

        val routineWithEx = viewModel.uiState.first { it.isInitialized && it.routineWithExercises?.exercises?.isNotEmpty() == true }
        val exercise = routineWithEx.routineWithExercises!!.exercises.first()

        assertFalse(viewModel.uiState.value.showRemoveDialog)
        assertNull(viewModel.uiState.value.exercisePendingRemove)

        // Request remove exercise
        viewModel.requestRemoveExercise(exercise)
        val requestedState = viewModel.uiState.first { it.showRemoveDialog }
        assertTrue(
            "Expected showRemoveDialog to be true immediately without other state changes",
            requestedState.showRemoveDialog
        )
        assertTrue(viewModel.uiState.value.showRemoveDialog)
        assertEquals(exercise.id, viewModel.uiState.value.exercisePendingRemove?.id)

        // Cancel remove exercise
        viewModel.cancelRemoveExercise()
        val cancelledState = viewModel.uiState.first { !it.showRemoveDialog }
        assertFalse(
            "Expected showRemoveDialog to be false immediately after cancel",
            cancelledState.showRemoveDialog
        )
        assertFalse(viewModel.uiState.value.showRemoveDialog)
        assertNull(viewModel.uiState.value.exercisePendingRemove)

        collectorJob.cancel()
    }

    @Test
    fun testSaveAndClearPlanValues() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Legs") as RoutineCreateResult.Success
        val routineId = createRes.routineId
        val exId = routineRepository.addExerciseToRoutine(routineId, "squat", "Squat")

        val savedStateHandle = SavedStateHandle(mapOf("routineId" to routineId))
        val viewModel = RoutineEditorViewModel(savedStateHandle, routineRepository, appSettings)

        val routineWithEx = viewModel.uiState.first { it.routineWithExercises?.exercises?.isNotEmpty() == true }
        val exercise = routineWithEx.routineWithExercises!!.exercises.first()

        viewModel.requestEditPlan(exercise)

        // Invalid sets (>20) fails
        val failResult = viewModel.savePlan(
            setsText = "25",
            repsText = "5",
            weightText = "100",
            durationText = null,
            isWeightTouched = true
        )
        assertFalse(failResult)

        // Valid sets and reps saves
        val success = viewModel.savePlan(
            setsText = "5",
            repsText = "5",
            weightText = "120,5",
            durationText = null,
            isWeightTouched = true
        )
        assertTrue(success)

        val updated = viewModel.uiState.first {
            it.routineWithExercises?.exercises?.firstOrNull()?.plannedSets == 5
        }
        val updatedEx = updated.routineWithExercises!!.exercises.first()
        assertEquals(5, updatedEx.plannedSets)
        assertEquals(5, updatedEx.plannedReps)
        assertEquals(120.5, updatedEx.plannedWeightKg ?: 0.0, 0.0001)

        // Clear plan
        viewModel.requestEditPlan(updatedEx)
        viewModel.clearPlan()

        val cleared = viewModel.uiState.first {
            it.routineWithExercises?.exercises?.firstOrNull()?.plannedSets == null
        }
        val clearedEx = cleared.routineWithExercises!!.exercises.first()
        assertNull(clearedEx.plannedSets)
        assertNull(clearedEx.plannedReps)
        assertNull(clearedEx.plannedWeightKg)
    }
}
