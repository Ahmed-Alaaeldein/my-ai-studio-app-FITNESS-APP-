package com.example.routines.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.UserDatabase
import com.example.workoutlog.data.WorkoutExerciseEntity
import com.example.workoutlog.data.WorkoutSessionEntity
import com.example.workoutlog.data.WorkoutSetEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserDatabaseMigration2To3Test {

    private lateinit var context: Context
    private val dbName = "test_user_db_migration_2_to_3.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun autoMigration_2_to_3_preservesDiaryAndWorkout_andAddsRoutineTablesWithPlans() = runBlocking {
        // Step 1: Create a database at Version 2 matching 2.json
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    // diary_entries (v1/v2)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `diary_entries` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `date` INTEGER NOT NULL,
                            `meal` TEXT NOT NULL,
                            `food_id` TEXT NOT NULL,
                            `food_name` TEXT NOT NULL,
                            `grams` REAL NOT NULL,
                            `serving_label` TEXT NOT NULL,
                            `serving_amount` REAL NOT NULL,
                            `logged_at` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    // workout_sessions (v2)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `workout_sessions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `date` INTEGER NOT NULL,
                            `created_at` INTEGER NOT NULL,
                            `note` TEXT
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_date` ON `workout_sessions` (`date`)")

                    // workout_exercises (v2 - without planned columns)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `workout_exercises` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `session_id` INTEGER NOT NULL,
                            `exercise_key` TEXT NOT NULL,
                            `exercise_name` TEXT NOT NULL,
                            `position` INTEGER NOT NULL,
                            `note` TEXT,
                            FOREIGN KEY(`session_id`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_exercises_session_id` ON `workout_exercises` (`session_id`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_exercises_exercise_key` ON `workout_exercises` (`exercise_key`)")

                    // workout_sets (v2)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `workout_sets` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `workout_exercise_id` INTEGER NOT NULL,
                            `position` INTEGER NOT NULL,
                            `weight_kg` REAL,
                            `reps` INTEGER,
                            `duration_seconds` INTEGER,
                            `created_at` INTEGER NOT NULL,
                            FOREIGN KEY(`workout_exercise_id`) REFERENCES `workout_exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_workout_exercise_id` ON `workout_sets` (`workout_exercise_id`)")

                    db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                    db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'bf370123533be0f658be4523fa9426f6')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v2Db = helper.writableDatabase

        // Insert Diary row with apostrophe, fractional grams, zero values
        v2Db.execSQL(
            """
            INSERT INTO diary_entries (`id`, `date`, `meal`, `food_id`, `food_name`, `grams`, `serving_label`, `serving_amount`, `logged_at`)
            VALUES (1, 19800, 'Breakfast', 'food_1', 'Trader Joe''s Rolled Oats', 123.45, 'serving', 0.0, 1000)
            """.trimIndent()
        )

        // Insert Workout Session, Exercise, and Set in v2
        v2Db.execSQL(
            """
            INSERT INTO workout_sessions (`id`, `date`, `created_at`, `note`)
            VALUES (10, 19800, 2000, 'Leg Day')
            """.trimIndent()
        )
        v2Db.execSQL(
            """
            INSERT INTO workout_exercises (`id`, `session_id`, `exercise_key`, `exercise_name`, `position`, `note`)
            VALUES (20, 10, 'squat', 'Barbell Squat', 0, 'Heavy day')
            """.trimIndent()
        )
        v2Db.execSQL(
            """
            INSERT INTO workout_sets (`id`, `workout_exercise_id`, `position`, `weight_kg`, `reps`, `duration_seconds`, `created_at`)
            VALUES (30, 20, 0, 100.0, 5, NULL, 3000)
            """.trimIndent()
        )

        v2Db.close()
        helper.close()

        // Step 2: Open with v3 UserDatabase
        val v3Db = Room.databaseBuilder(context, UserDatabase::class.java, dbName)
            .addCallback(UserDatabase.DB_CALLBACK)
            .build()

        val diaryDao = v3Db.diaryDao()
        val workoutDao = v3Db.workoutLogDao()
        val routineDao = v3Db.routineDao()

        // 1. Verify diary entry survived with exact data
        val diaryEntries = diaryDao.getEntriesForDate(19800).first()
        assertEquals(1, diaryEntries.size)
        val entry = diaryEntries[0]
        assertEquals(1L, entry.id)
        assertEquals("Trader Joe's Rolled Oats", entry.foodName)
        assertEquals(123.45, entry.grams, 0.0001)
        assertEquals(0.0, entry.servingAmount, 0.0001)

        // 2. Verify new diary row gets higher ID
        val newDiaryId = diaryDao.insertEntry(
            DiaryEntryEntity(
                date = 19800,
                meal = "Lunch",
                foodId = "f2",
                foodName = "Chicken",
                grams = 200.0,
                servingLabel = "g",
                servingAmount = 200.0,
                loggedAt = 3000
            )
        )
        assertTrue("New diary ID ($newDiaryId) must be higher than old ID (1)", newDiaryId > 1)

        // 3. Verify old workout row survived and plan columns are null
        val session = workoutDao.observeSessionWithExercises(19800).first()
        assertNotNull(session)
        assertEquals("Leg Day", session?.session?.note)
        assertEquals(1, session?.exercises?.size)
        val exercise = session?.exercises?.get(0)?.exercise
        assertNotNull(exercise)
        assertEquals("squat", exercise?.exerciseKey)
        assertNull("Old exercise planSets must be null", exercise?.planSets)
        assertNull("Old exercise planReps must be null", exercise?.planReps)
        assertNull("Old exercise planWeightKg must be null", exercise?.planWeightKg)
        assertNull("Old exercise planDurationSeconds must be null", exercise?.planDurationSeconds)

        // 4. Test new plan columns on new workout exercise
        val newExId = workoutDao.insertExercise(
            WorkoutExerciseEntity(
                sessionId = 10,
                exerciseKey = "bench",
                exerciseName = "Bench Press",
                position = 1,
                planSets = 3,
                planReps = 10,
                planWeightKg = 80.0,
                planDurationSeconds = null
            )
        )
        val retrievedEx = workoutDao.getExerciseById(newExId)
        assertNotNull(retrievedEx)
        assertEquals(3, retrievedEx?.planSets)
        assertEquals(10, retrievedEx?.planReps)
        assertEquals(80.0, retrievedEx?.planWeightKg ?: 0.0, 0.0001)

        // 5. Test routines table: NOCASE uniqueness
        val rId1 = routineDao.insertRoutine(RoutineEntity(name = "Push Day"))
        assertTrue(rId1 > 0)
        try {
            routineDao.insertRoutine(RoutineEntity(name = "push day"))
            fail("NOCASE unique index on routine name must reject duplicate with different case")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }

        // 6. Test routine_exercises table: composite uniqueness & plan columns
        val reId1 = routineDao.insertExercise(
            RoutineExerciseEntity(
                routineId = rId1,
                exerciseKey = "bench",
                exerciseName = "Bench Press",
                position = 0,
                plannedSets = 4,
                plannedReps = 8,
                plannedWeightKg = 75.0,
                plannedDurationSeconds = null
            )
        )
        assertTrue(reId1 > 0)

        try {
            routineDao.insertExercise(
                RoutineExerciseEntity(
                    routineId = rId1,
                    exerciseKey = "bench",
                    exerciseName = "Bench Press Duplicate",
                    position = 1
                )
            )
            fail("Composite index on (routine_id, exercise_key) must reject duplicate exercise in same routine")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }

        // 7. Test cascade delete from routine to routine_exercises
        val routineWithEx = routineDao.getRoutineWithExercises(rId1)
        assertNotNull(routineWithEx)
        assertEquals(1, routineWithEx?.exercises?.size)

        routineDao.deleteRoutine(rId1)
        val routineAfter = routineDao.getRoutineWithExercises(rId1)
        assertNull(routineAfter)
        val exercisesAfter = routineDao.getExercisesForRoutine(rId1)
        assertTrue(exercisesAfter.isEmpty())

        v3Db.close()
    }
}
