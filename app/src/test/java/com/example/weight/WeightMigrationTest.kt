package com.example.weight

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
class WeightMigrationTest {

    private var migratedDb: UserDatabase? = null

    @After
    fun tearDown() {
        migratedDb?.close()
        migratedDb = null
    }

    @Test
    fun `v3 rows survive migration to v4`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "w_m34.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-journal").delete()

        createRealV3DatabaseWithRows(dbFile)

        val db = Room.databaseBuilder(context, UserDatabase::class.java, dbName)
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

        val weightTableExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='weight_entries'"
        ).use { it.moveToFirst() }
        assertTrue(weightTableExists)
        assertEquals(0, db.weightEntryDao().countAllSync())
    }

    private fun createRealV3DatabaseWithRows(dbFile: File) {
        val root = resolveProjectRoot()
        val schemaFile = File(root, "app/schemas/com.example.diary.data.UserDatabase/3.json")
        assertTrue("Missing 3.json schema fixture", schemaFile.isFile)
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
            db.version = 3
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
