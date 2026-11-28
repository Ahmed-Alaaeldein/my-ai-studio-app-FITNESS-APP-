package com.example.routines.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workoutlog.data.WorkoutLogRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoutineRepositoryTest {

    private lateinit var database: UserDatabase
    private lateinit var workoutLogRepository: WorkoutLogRepository
    private lateinit var routineRepository: RoutineRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()

        workoutLogRepository = DefaultWorkoutLogRepository(database.workoutLogDao())
        routineRepository = DefaultRoutineRepository(database, workoutLogRepository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun routineCrud_createRenameDuplicateDelete() = runBlocking {
        // Create routine
        val createResult = routineRepository.createRoutine("Full Body")
        assertTrue(createResult is RoutineCreateResult.Success)
        val routineId = (createResult as RoutineCreateResult.Success).routineId

        val routine = routineRepository.getRoutine(routineId)
        assertNotNull(routine)
        assertEquals("Full Body", routine?.routine?.name)

        // Rename routine
        val renameResult = routineRepository.renameRoutine(routineId, "Upper Body")
        assertEquals(RoutineRenameResult.Success, renameResult)
        assertEquals("Upper Body", routineRepository.getRoutine(routineId)?.routine?.name)

        // Duplicate naming logic
        val dup1Result = routineRepository.duplicateRoutine(routineId)
        assertTrue(dup1Result.isSuccess)
        val dup1Id = dup1Result.getOrThrow()
        assertEquals("Upper Body copy", routineRepository.getRoutine(dup1Id)?.routine?.name)

        val dup2Result = routineRepository.duplicateRoutine(routineId)
        assertTrue(dup2Result.isSuccess)
        val dup2Id = dup2Result.getOrThrow()
        assertEquals("Upper Body copy 2", routineRepository.getRoutine(dup2Id)?.routine?.name)

        // Delete routine
        routineRepository.deleteRoutine(dup1Id)
        assertNull(routineRepository.getRoutine(dup1Id))
    }

    @Test
    fun routineExercises_reorderingAndContiguity() = runBlocking {
        val createRes = routineRepository.createRoutine("Leg Day") as RoutineCreateResult.Success
        val routineId = createRes.routineId

        val e1 = routineRepository.addExerciseToRoutine(routineId, "squat", "Squat")
        val e2 = routineRepository.addExerciseToRoutine(routineId, "lunge", "Lunge")
        val e3 = routineRepository.addExerciseToRoutine(routineId, "press", "Leg Press")

        // Duplicate exercise key returns existing row id without creating duplicate
        val e1Dup = routineRepository.addExerciseToRoutine(routineId, "squat", "Squat")
        assertEquals(e1, e1Dup)

        var exercises = routineRepository.getRoutine(routineId)?.exercises.orEmpty()
        assertEquals(3, exercises.size)
        assertEquals(listOf("squat", "lunge", "press"), exercises.map { it.exerciseKey })
        assertEquals(listOf(0, 1, 2), exercises.map { it.position })

        // Move e3 (Leg Press) UP -> position becomes 1
        routineRepository.moveExerciseUp(e3)
        exercises = routineRepository.getRoutine(routineId)?.exercises.orEmpty()
        assertEquals(listOf("squat", "press", "lunge"), exercises.map { it.exerciseKey })
        assertEquals(listOf(0, 1, 2), exercises.map { it.position })

        // Move e1 (Squat) DOWN -> position becomes 1
        routineRepository.moveExerciseDown(e1)
        exercises = routineRepository.getRoutine(routineId)?.exercises.orEmpty()
        assertEquals(listOf("press", "squat", "lunge"), exercises.map { it.exerciseKey })
        assertEquals(listOf(0, 1, 2), exercises.map { it.position })

        // Remove e1 (Squat) -> positions must stay contiguous 0, 1
        routineRepository.removeExerciseFromRoutine(e1)
        exercises = routineRepository.getRoutine(routineId)?.exercises.orEmpty()
        assertEquals(listOf("press", "lunge"), exercises.map { it.exerciseKey })
        assertEquals(listOf(0, 1), exercises.map { it.position })
    }

    @Test
    fun startRoutine_emptyDay_copiesPlanAndCreatesZeroSets() = runBlocking {
        val createRes = routineRepository.createRoutine("Chest Day") as RoutineCreateResult.Success
        val routineId = createRes.routineId

        val e1 = routineRepository.addExerciseToRoutine(routineId, "bench", "Bench Press")
        routineRepository.setExercisePlan(e1, sets = 4, reps = 10, weightKg = 80.0, durationSec = null, note = null)

        val targetDay = 20000L
        val startResult = routineRepository.startRoutine(routineId, targetDay)

        assertEquals(1, startResult.addedCount)
        assertEquals(0, startResult.updatedCount)
        assertEquals(0, startResult.unchangedCount)
        assertEquals("Chest Day", startResult.routineName)

        val workout = workoutLogRepository.getWorkout(targetDay)
        assertNotNull(workout)
        assertEquals(1, workout?.exercises?.size)
        val ex = workout?.exercises?.get(0)
        assertEquals("bench", ex?.exercise?.exerciseKey)
        assertEquals(4, ex?.exercise?.planSets)
        assertEquals(10, ex?.exercise?.planReps)
        assertEquals(80.0, ex?.exercise?.planWeightKg ?: 0.0, 0.0001)
        assertTrue("Newly started routine exercise must have 0 sets logged", ex?.sets.isNullOrEmpty())
    }

    @Test
    fun startRoutine_dayWithExistingWorkout_preservesExistingExercisesAndSets() = runBlocking {
        val day = 20001L

        // Day already has Deadlift with 2 sets
        val exDeadlift = workoutLogRepository.addExerciseToDay(day, "deadlift", "Deadlift")
        assertNotNull(exDeadlift)
        val deadliftId = exDeadlift!!
        workoutLogRepository.addSet(deadliftId, weightKg = 140.0, reps = 5, durationSeconds = null)
        workoutLogRepository.addSet(deadliftId, weightKg = 140.0, reps = 5, durationSeconds = null)

        // Routine has Deadlift (duplicate) and Pull-up (new)
        val createRes = routineRepository.createRoutine("Back Day") as RoutineCreateResult.Success
        val routineId = createRes.routineId
        routineRepository.addExerciseToRoutine(routineId, "deadlift", "Deadlift")
        val pullUpId = routineRepository.addExerciseToRoutine(routineId, "pullup", "Pull Up")
        routineRepository.setExercisePlan(pullUpId, sets = 3, reps = 8, weightKg = null, durationSec = null, note = null)

        val startResult = routineRepository.startRoutine(routineId, day)
        assertEquals(1, startResult.addedCount)
        assertEquals(1, startResult.unchangedCount) // Deadlift unchanged plan

        val workout = workoutLogRepository.getWorkout(day)
        assertNotNull(workout)
        assertEquals(2, workout?.exercises?.size)

        // Existing Deadlift remains at position 0 with its 2 sets intact
        val deadliftInWorkout = workout?.exercises?.find { it.exercise.exerciseKey == "deadlift" }
        assertNotNull(deadliftInWorkout)
        assertEquals(0, deadliftInWorkout?.exercise?.position)
        assertEquals(2, deadliftInWorkout?.sets?.size)

        // New Pull-up appended at position 1 with 0 sets and its plan
        val pullUpInWorkout = workout?.exercises?.find { it.exercise.exerciseKey == "pullup" }
        assertNotNull(pullUpInWorkout)
        assertEquals(1, pullUpInWorkout?.exercise?.position)
        assertEquals(3, pullUpInWorkout?.exercise?.planSets)
        assertEquals(8, pullUpInWorkout?.exercise?.planReps)
        assertTrue(pullUpInWorkout?.sets.isNullOrEmpty())
    }

    @Test
    fun saveWorkoutAsRoutine_createsRoutineWithPlannedValues() = runBlocking {
        val day = 20002L
        val ex1Id = workoutLogRepository.addExerciseToDay(day, "overhead_press", "Overhead Press")!!
        workoutLogRepository.addSet(ex1Id, weightKg = 50.0, reps = 8, durationSeconds = null)
        workoutLogRepository.addSet(ex1Id, weightKg = 50.0, reps = 8, durationSeconds = null)

        val saveResult = routineRepository.saveWorkoutAsRoutine(day, "Shoulder Day")
        assertTrue(saveResult is RoutineCreateResult.Success)
        val routineId = (saveResult as RoutineCreateResult.Success).routineId

        val routine = routineRepository.getRoutine(routineId)
        assertNotNull(routine)
        assertEquals("Shoulder Day", routine?.routine?.name)
        assertEquals(1, routine?.exercises?.size)
        val rEx = routine?.exercises?.get(0)
        assertEquals("overhead_press", rEx?.exerciseKey)
        assertEquals(2, rEx?.plannedSets)
        assertEquals(8, rEx?.plannedReps)
        assertEquals(50.0, rEx?.plannedWeightKg ?: 0.0, 0.0001)
    }
}
