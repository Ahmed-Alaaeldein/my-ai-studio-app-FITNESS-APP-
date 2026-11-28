package com.example.workoutlog.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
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
class WorkoutLogRepositoryTest {

    private lateinit var database: UserDatabase
    private lateinit var repository: WorkoutLogRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        repository = DefaultWorkoutLogRepository(database.workoutLogDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun testAddExerciseAndDuplicatePrevention() = runBlocking {
        val date = 19800L
        // Add first exercise
        val id1 = repository.addExerciseToDay(date, "bench_press", "Barbell Bench Press")
        assertNotNull(id1)

        // Try adding the duplicate exercise on the same day -> must return null
        val duplicateId = repository.addExerciseToDay(date, "bench_press", "Barbell Bench Press")
        assertNull("Adding duplicate exercise on same day should return null", duplicateId)

        // Add a second, different exercise -> success
        val id2 = repository.addExerciseToDay(date, "squat", "Barbell Squat")
        assertNotNull(id2)

        val session = repository.observeWorkout(date).first()
        assertNotNull(session)
        assertEquals(2, session?.exercises?.size)
    }

    @Test
    fun testContiguousPositionRenumberingOnDelete() = runBlocking {
        val date = 19800L
        val ex1 = repository.addExerciseToDay(date, "ex1", "Exercise 1")!!
        val ex2 = repository.addExerciseToDay(date, "ex2", "Exercise 2")!!
        val ex3 = repository.addExerciseToDay(date, "ex3", "Exercise 3")!!

        val sessionBefore = repository.observeWorkout(date).first()
        assertEquals(listOf(0, 1, 2), sessionBefore?.exercises?.map { it.exercise.position })

        // Delete middle exercise (ex2)
        repository.deleteExercise(ex2)

        val sessionAfter = repository.observeWorkout(date).first()
        assertNotNull(sessionAfter)
        val remainingExercises = sessionAfter!!.exercises
        assertEquals(2, remainingExercises.size)
        assertEquals("ex1", remainingExercises[0].exercise.exerciseKey)
        assertEquals(0, remainingExercises[0].exercise.position)
        assertEquals("ex3", remainingExercises[1].exercise.exerciseKey)
        assertEquals(1, remainingExercises[1].exercise.position) // renumbered from 2 to 1
    }

    @Test
    fun testCascadeDeleteOnExerciseAndSession() = runBlocking {
        val date = 19800L
        val exId = repository.addExerciseToDay(date, "curl", "Bicep Curl")!!
        val setId1 = repository.addSet(exId, 20.0, 10, null)
        val setId2 = repository.addSet(exId, 25.0, 8, null)

        val session = repository.observeWorkout(date).first()
        assertEquals(2, session?.exercises?.first()?.sets?.size)

        // Delete entire day workout
        repository.deleteWorkout(date)
        val sessionAfter = repository.observeWorkout(date).first()
        assertNull(sessionAfter)

        // Verify sets are deleted by cascade
        val remainingSets = database.workoutLogDao().getSetsForExercise(exId)
        assertTrue(remainingSets.isEmpty())
    }

    @Test
    fun testUpdateNotes() = runBlocking {
        val date = 19800L
        val exId = repository.addExerciseToDay(date, "deadlift", "Deadlift")!!
        val session = repository.observeWorkout(date).first()!!

        repository.setSessionNote(session.session.id, "Great morning workout!")
        repository.setExerciseNote(exId, "Felt heavy on last set")

        val sessionAfter = repository.observeWorkout(date).first()
        assertEquals("Great morning workout!", sessionAfter?.session?.note)
        assertEquals("Felt heavy on last set", sessionAfter?.exercises?.first()?.exercise?.note)
    }

    @Test
    fun testPreviousSessionLookup() = runBlocking {
        // Exercise logged on day 100
        val day100 = 100L
        val exId100 = repository.addExerciseToDay(day100, "bench", "Bench")!!
        repository.addSet(exId100, 80.0, 8, null)
        repository.addSet(exId100, 80.0, 8, null)

        // Exercise logged on day 105
        val day105 = 105L
        val exId105 = repository.addExerciseToDay(day105, "bench", "Bench")!!
        repository.addSet(exId105, 85.0, 6, null)

        // Looking up previous session before day 110 should return day 105
        val prevBefore110 = repository.findPreviousSessionSets("bench", 110L)
        assertNotNull(prevBefore110)
        assertEquals(105L, prevBefore110?.session?.date)
        assertEquals(1, prevBefore110?.sets?.size)
        assertEquals(85.0, prevBefore110?.sets?.first()?.weightKg ?: 0.0, 0.0001)

        // Looking up previous session before day 105 should return day 100
        val prevBefore105 = repository.findPreviousSessionSets("bench", 105L)
        assertNotNull(prevBefore105)
        assertEquals(100L, prevBefore105?.session?.date)
        assertEquals(2, prevBefore105?.sets?.size)
        assertEquals(80.0, prevBefore105?.sets?.first()?.weightKg ?: 0.0, 0.0001)

        // Looking up previous session before day 100 should return null
        val prevBefore100 = repository.findPreviousSessionSets("bench", 100L)
        assertNull(prevBefore100)
    }
}
