package com.example.workoutlog.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.UserDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserDatabaseMigrationTest {

    private lateinit var context: Context
    private val dbName = "test_user_db_migration.db"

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
    fun autoMigration_1_to_2_preservesDiaryData_andEnablesWorkoutTables() = runBlocking {
        // Step 1: Create a database at Version 1 using raw SQLite with v1 schema matching 1.json
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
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
                    db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                    db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'fa228a71f337662dbac80d881abb28e3')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v1Db = helper.writableDatabase

        // Insert 3 diary entries with required conditions:
        // 1) Apostrophe in food name: "Trader Joe's Oats"
        // 2) Fractional grams: 123.45
        // 3) Zero value: serving_amount = 0.0
        v1Db.execSQL(
            """
            INSERT INTO diary_entries (`id`, `date`, `meal`, `food_id`, `food_name`, `grams`, `serving_label`, `serving_amount`, `logged_at`)
            VALUES (1, 19800, 'Breakfast', 'food_1', 'Trader Joe''s Oats', 123.45, 'serving', 1.0, 1000)
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO diary_entries (`id`, `date`, `meal`, `food_id`, `food_name`, `grams`, `serving_label`, `serving_amount`, `logged_at`)
            VALUES (2, 19800, 'Lunch', 'food_2', 'Chicken Breast', 200.0, 'grams', 0.0, 2000)
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO diary_entries (`id`, `date`, `meal`, `food_id`, `food_name`, `grams`, `serving_label`, `serving_amount`, `logged_at`)
            VALUES (3, 19801, 'Dinner', 'food_3', 'Greek Yogurt', 150.75, 'cup', 0.75, 3000)
            """.trimIndent()
        )
        v1Db.close()
        helper.close()

        // Step 2: Open with v2 Room database using Room.databaseBuilder and DB_CALLBACK
        val v2Db = Room.databaseBuilder(context, UserDatabase::class.java, dbName)
            .addCallback(UserDatabase.DB_CALLBACK)
            .build()

        val diaryDao = v2Db.diaryDao()
        val workoutDao = v2Db.workoutLogDao()

        // Assert all 3 existing diary rows survived intact with exact column values
        val diaryEntries = diaryDao.getEntriesForDate(19800).first()
        assertEquals(2, diaryEntries.size)

        val entry1 = diaryEntries.find { it.id == 1L }
        assertNotNull(entry1)
        assertEquals("Trader Joe's Oats", entry1?.foodName)
        assertEquals(123.45, entry1?.grams ?: 0.0, 0.0001)
        assertEquals(1.0, entry1?.servingAmount ?: 0.0, 0.0001)
        assertEquals("Breakfast", entry1?.meal)
        assertEquals("food_1", entry1?.foodId)
        assertEquals("serving", entry1?.servingLabel)
        assertEquals(1000L, entry1?.loggedAt)

        val entry2 = diaryEntries.find { it.id == 2L }
        assertNotNull(entry2)
        assertEquals("Chicken Breast", entry2?.foodName)
        assertEquals(200.0, entry2?.grams ?: 0.0, 0.0001)
        assertEquals(0.0, entry2?.servingAmount ?: 1.0, 0.0001)
        assertEquals("Lunch", entry2?.meal)
        assertEquals("food_2", entry2?.foodId)

        val day2Entries = diaryDao.getEntriesForDate(19801).first()
        assertEquals(1, day2Entries.size)
        val entry3 = day2Entries[0]
        assertEquals(3L, entry3.id)
        assertEquals("Greek Yogurt", entry3.foodName)
        assertEquals(150.75, entry3.grams, 0.0001)
        assertEquals(0.75, entry3.servingAmount, 0.0001)

        // Insert a NEW diary entry through v2 database
        val newEntry = DiaryEntryEntity(
            date = 19802,
            meal = "Snacks",
            foodId = "food_new",
            foodName = "Apple",
            grams = 182.0,
            servingLabel = "medium",
            servingAmount = 1.0,
            loggedAt = 4000
        )
        val newId = diaryDao.insertEntry(newEntry)
        assertTrue("New diary entry id ($newId) must be higher than old ids (3)", newId > 3)

        // Assert new workout tables exist and are empty
        val sessionBefore = workoutDao.getSessionByDate(19800)
        assertEquals(null, sessionBefore)

        // Assert unique date index works
        val session1 = WorkoutSessionEntity(date = 19800, note = "Leg Day")
        val session1Id = workoutDao.insertSession(session1)
        try {
            val duplicateSession = WorkoutSessionEntity(date = 19800, note = "Duplicate Day")
            workoutDao.insertSession(duplicateSession)
            fail("Inserting duplicate workout session on same date must throw SQLiteConstraintException")
        } catch (_: SQLiteConstraintException) {
            // Expected unique constraint violation
        }

        // Assert cascade delete works
        val exerciseId = workoutDao.insertExercise(
            WorkoutExerciseEntity(
                sessionId = session1Id,
                exerciseKey = "ex_squat",
                exerciseName = "Barbell Squat",
                position = 0
            )
        )
        workoutDao.insertSet(
            WorkoutSetEntity(
                workoutExerciseId = exerciseId,
                position = 0,
                weightKg = 100.0,
                reps = 5
            )
        )
        val setsBefore = workoutDao.getSetsForExercise(exerciseId)
        assertEquals(1, setsBefore.size)

        // Delete session, verify exercise and sets are cascaded
        workoutDao.deleteSession(session1Id)
        val exerciseAfter = workoutDao.getExerciseById(exerciseId)
        val setsAfter = workoutDao.getSetsForExercise(exerciseId)
        assertEquals(null, exerciseAfter)
        assertTrue(setsAfter.isEmpty())

        v2Db.close()
    }
}
