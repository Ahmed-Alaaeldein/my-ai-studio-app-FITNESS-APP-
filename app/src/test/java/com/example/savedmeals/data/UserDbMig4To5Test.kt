package com.example.savedmeals.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UserDbMig4To5Test {

    private var migratedDb: UserDatabase? = null

    @After
    fun tearDown() {
        migratedDb?.close()
        migratedDb = null
    }

    @Test
    fun v4RowsSurviveAutoMigrationToV5() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "sm_m45.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-journal").delete()

        createRealV4DatabaseWithRows(dbFile)

        val db = Room.databaseBuilder(context, UserDatabase::class.java, dbName)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        migratedDb = db

        val writable = db.openHelper.writableDatabase
        val migratedVersion = writable.query("PRAGMA user_version").use { c ->
            assertTrue(c.moveToFirst())
            c.getInt(0)
        }
        assertEquals(readLatestSchemaVersion("com.example.diary.data.UserDatabase"), migratedVersion)

        val diaryEntries = db.diaryDao().getEntriesForDateSync(20050L)
        assertEquals(1, diaryEntries.size)
        assertEquals("Oats", diaryEntries[0].foodName)
        assertEquals(80.0, diaryEntries[0].grams, 0.0001)

        val sessions = db.workoutLogDao().getSessionsWithExercisesInRange(20000L, 20100L)
        assertEquals(1, sessions.size)
        assertEquals(1, sessions[0].exercises.size)
        assertEquals("Bench Press", sessions[0].exercises[0].exercise.exerciseName)
        assertEquals(1, sessions[0].exercises[0].sets.size)
        assertEquals(80.0, sessions[0].exercises[0].sets[0].weightKg!!, 0.0001)

        val routines = db.routineDao().observeRoutineSummaries().first()
        assertEquals(1, routines.size)
        assertEquals("Upper A", routines[0].name)
        val routineWithEx = db.routineDao().getRoutineWithExercises(40L)
        assertEquals(1, routineWithEx?.exercises?.size)

        val weights = db.weightEntryDao().getByDateSync(20050L)
        assertEquals(74.2, weights!!.weightKg, 0.0001)

        val savedMealsExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='saved_meals'"
        ).use { it.moveToFirst() }
        val savedMealItemsExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='saved_meal_items'"
        ).use { it.moveToFirst() }
        val savedMealsIndexExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='index' AND name='index_saved_meals_name'"
        ).use { it.moveToFirst() }
        assertTrue(savedMealsExists)
        assertTrue(savedMealItemsExists)
        assertTrue(savedMealsIndexExists)
        assertTrue(db.savedMealDao().getAllWithItemsSync().isEmpty())

        val newId = db.savedMealDao().insertMealWithItems(
            SavedMealEntity(name = "Post Migration Meal", createdAt = 1_732_900_000_000L),
            listOf(
                SavedMealItemEntity(
                    mealId = 0L,
                    position = 0,
                    foodId = "f1",
                    foodName = "Oats",
                    servingAmount = 1.0,
                    servingLabel = "cup",
                    grams = 80.0
                )
            )
        )
        assertEquals(1, db.savedMealDao().getByIdWithItems(newId)?.items?.size)
    }

    private fun createRealV4DatabaseWithRows(dbFile: File) {
        val root = resolveProjectRoot()
        val schemaFile = File(root, "app/schemas/com.example.diary.data.UserDatabase/4.json")
        assertTrue("Missing 4.json schema fixture", schemaFile.isFile)
        val dbJson = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = dbJson.getJSONArray("entities")
        val setupQueries = dbJson.getJSONArray("setupQueries")

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                db.execSQL(createSql)
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        val idxSql = indices.getJSONObject(j).getString("createSql")
                            .replace("\${TABLE_NAME}", tableName)
                        db.execSQL(idxSql)
                    }
                }
            }
            for (i in 0 until setupQueries.length()) {
                db.execSQL(setupQueries.getString(i))
            }

            db.execSQL(
                "INSERT INTO diary_entries (id, date, meal, food_id, food_name, grams, serving_label, serving_amount, logged_at) " +
                    "VALUES (1, 20050, 'BREAKFAST', 'f1', 'Oats', 80.0, 'g', 80.0, 1732800000000)"
            )
            db.execSQL(
                "INSERT INTO workout_sessions (id, date, created_at) VALUES (10, 20050, 1732800000000)"
            )
            db.execSQL(
                "INSERT INTO workout_exercises (id, session_id, exercise_key, exercise_name, position) " +
                    "VALUES (20, 10, 'bench_press', 'Bench Press', 0)"
            )
            db.execSQL(
                "INSERT INTO workout_sets (id, workout_exercise_id, position, weight_kg, reps, created_at) " +
                    "VALUES (30, 20, 0, 80.0, 8, 1732800000000)"
            )
            db.execSQL(
                "INSERT INTO routines (id, name, created_at, updated_at) VALUES (40, 'Upper A', 1732800000000, 1732800000000)"
            )
            db.execSQL(
                "INSERT INTO routine_exercises (id, routine_id, exercise_key, exercise_name, position, planned_sets) " +
                    "VALUES (50, 40, 'bench_press', 'Bench Press', 0, 3)"
            )
            db.execSQL(
                "INSERT INTO weight_entries (id, date, weight_kg, note, created_at) VALUES (60, 20050, 74.2, 'am', 1732800000000)"
            )
            db.version = 4
        }
    }

    private fun readLatestSchemaVersion(dbClassFqn: String): Int {
        val schemaDir = File(resolveProjectRoot(), "app/schemas/$dbClassFqn")
        assertTrue("Missing schema dir: ${schemaDir.absolutePath}", schemaDir.isDirectory)
        val latestFile = schemaDir.listFiles { file ->
            file.isFile && file.extension == "json" && file.nameWithoutExtension.toIntOrNull() != null
        }?.maxByOrNull { it.nameWithoutExtension.toInt() }
        requireNotNull(latestFile) { "No numbered schema JSON found in ${schemaDir.absolutePath}" }
        return JSONObject(latestFile.readText(Charsets.UTF_8))
            .getJSONObject("database")
            .getInt("version")
    }

    private fun resolveProjectRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            if (File(cur, "app/schemas").isDirectory) return cur
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }
}
