package com.example.routines.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.routines.data.DefaultRoutineRepository
import com.example.routines.data.RoutineRepository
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
class RoutinesViewModelTest {

    private lateinit var database: UserDatabase
    private lateinit var routineRepository: RoutineRepository
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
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
    fun testCreateDialogL1WithBackgroundCollector() = runTest(testDispatcher) {
        val viewModel = RoutinesViewModel(routineRepository)
        val collectedStates = mutableListOf<RoutinesUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        assertFalse(viewModel.uiState.value.showCreateDialog)

        // Request create
        viewModel.requestCreateRoutine()
        val requestedState = viewModel.uiState.first { it.showCreateDialog }
        assertTrue(
            "Expected showCreateDialog to be true immediately without other state changes",
            requestedState.showCreateDialog
        )
        assertTrue(viewModel.uiState.value.showCreateDialog)

        // Cancel create
        viewModel.cancelCreateRoutine()
        val cancelledState = viewModel.uiState.first { !it.showCreateDialog }
        assertFalse(
            "Expected showCreateDialog to be false immediately after cancel",
            cancelledState.showCreateDialog
        )
        assertFalse(viewModel.uiState.value.showCreateDialog)

        collectorJob.cancel()
    }

    @Test
    fun testRenameDialogL1WithBackgroundCollector() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Legs") as com.example.routines.data.RoutineCreateResult.Success
        val viewModel = RoutinesViewModel(routineRepository)

        val collectedStates = mutableListOf<RoutinesUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }

        // Wait for routines emission
        val initial = viewModel.uiState.first { it.isInitialized && it.routines.isNotEmpty() }
        val routineSummary = initial.routines.first()

        assertFalse(viewModel.uiState.value.showRenameDialog)
        assertNull(viewModel.uiState.value.selectedRoutine)

        // Request rename
        viewModel.requestRenameRoutine(routineSummary)
        val requestedState = viewModel.uiState.first { it.showRenameDialog }
        assertTrue(
            "Expected showRenameDialog to be true immediately",
            requestedState.showRenameDialog
        )
        assertEquals(routineSummary.id, viewModel.uiState.value.selectedRoutine?.id)

        // Cancel rename
        viewModel.cancelRenameRoutine()
        val cancelledState = viewModel.uiState.first { !it.showRenameDialog }
        assertFalse(
            "Expected showRenameDialog to be false immediately after cancel",
            cancelledState.showRenameDialog
        )
        assertNull(viewModel.uiState.value.selectedRoutine)

        collectorJob.cancel()
    }

    @Test
    fun testDeleteDialogL1WithBackgroundCollector() = runTest(testDispatcher) {
        routineRepository.createRoutine("Back")
        val viewModel = RoutinesViewModel(routineRepository)

        val collectedStates = mutableListOf<RoutinesUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }

        val initial = viewModel.uiState.first { it.isInitialized && it.routines.isNotEmpty() }
        val routineSummary = initial.routines.first()

        assertFalse(viewModel.uiState.value.showDeleteDialog)
        assertNull(viewModel.uiState.value.routinePendingDelete)

        // Request delete
        viewModel.requestDeleteRoutine(routineSummary)
        val requestedState = viewModel.uiState.first { it.showDeleteDialog }
        assertTrue(
            "Expected showDeleteDialog to be true immediately",
            requestedState.showDeleteDialog
        )
        assertEquals(routineSummary.id, viewModel.uiState.value.routinePendingDelete?.id)

        // Cancel delete
        viewModel.cancelDeleteRoutine()
        val cancelledState = viewModel.uiState.first { !it.showDeleteDialog }
        assertFalse(
            "Expected showDeleteDialog to be false immediately after cancel",
            cancelledState.showDeleteDialog
        )
        assertNull(viewModel.uiState.value.routinePendingDelete)

        collectorJob.cancel()
    }

    @Test
    fun testCreateNameValidationErrors() = runTest(testDispatcher) {
        routineRepository.createRoutine("Existing Routine")
        val viewModel = RoutinesViewModel(routineRepository)

        val collectedStates = mutableListOf<RoutinesUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }
        viewModel.uiState.first { it.isInitialized }

        viewModel.requestCreateRoutine()
        viewModel.uiState.first { it.showCreateDialog }

        // Empty name
        viewModel.confirmCreateRoutine("") {}
        val err1State = viewModel.uiState.first { it.createNameError == com.example.routines.domain.RoutineNameError.EMPTY }
        assertEquals(com.example.routines.domain.RoutineNameError.EMPTY, err1State.createNameError)

        // Too long name (61 chars)
        viewModel.confirmCreateRoutine("A".repeat(61)) {}
        val err2State = viewModel.uiState.first { it.createNameError == com.example.routines.domain.RoutineNameError.TOO_LONG }
        assertEquals(com.example.routines.domain.RoutineNameError.TOO_LONG, err2State.createNameError)

        // Duplicate name
        viewModel.confirmCreateRoutine("existing routine") {}
        val err3State = viewModel.uiState.first { it.createNameError == com.example.routines.domain.RoutineNameError.DUPLICATE }
        assertEquals(com.example.routines.domain.RoutineNameError.DUPLICATE, err3State.createNameError)

        // Valid name
        var createdId = 0L
        viewModel.confirmCreateRoutine("Brand New Routine") { createdId = it }
        val successState = viewModel.uiState.first { !it.showCreateDialog && it.createNameError == null }
        assertTrue(createdId > 0)
        assertFalse(successState.showCreateDialog)
        assertNull(successState.createNameError)

        collectorJob.cancel()
    }

    @Test
    fun testDuplicateRoutineAction() = runTest(testDispatcher) {
        val createRes = routineRepository.createRoutine("Upper Body") as com.example.routines.data.RoutineCreateResult.Success
        val viewModel = RoutinesViewModel(routineRepository)

        val collectedStates = mutableListOf<RoutinesUiState>()
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { collectedStates.add(it) }
        }

        viewModel.duplicateRoutine(createRes.routineId)

        val updated = viewModel.uiState.first { it.routines.size == 2 }
        assertTrue(updated.routines.any { it.name == "Upper Body copy" })

        collectorJob.cancel()
    }
}
