package com.example.workouts.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ExerciseDatabaseFileUpgradeTest {

    private lateinit var context: Context
    private lateinit var dbFile: File
    private var roomDb: ExerciseDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = context.getDatabasePath("test_upgrade_exercise.db")
        if (dbFile.exists()) {
            dbFile.delete()
        }
        dbFile.parentFile?.mkdirs()
    }

    @After
    fun tearDown() {
        roomDb?.close()
        roomDb = null
        if (dbFile.exists()) {
            dbFile.delete()
        }
    }

    @Test
    fun test_realOnDiskV1Database_wipedAndRecreatedAtV2_byRoomDestructiveMigration() = runBlocking {
        // Step 1: Create a genuine v1 SQLite database on disk matching ExerciseDatabase 1.json
        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1Db.version = 1

        // Schema without pack_folder (v1 format)
        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `exercise_pack_meta` (
                `source` TEXT NOT NULL,
                `data_version` INTEGER NOT NULL,
                `display_name` TEXT NOT NULL,
                `media_type` TEXT NOT NULL,
                `media_folder` TEXT NOT NULL,
                PRIMARY KEY(`source`)
            )
            """.trimIndent()
        )

        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `exercises` (
                `key` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                `source_id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `name_search` TEXT NOT NULL,
                `equipment` TEXT NOT NULL,
                `equipment_raw` TEXT,
                `category` TEXT,
                `level` TEXT,
                `body_part` TEXT,
                `force` TEXT,
                `mechanic` TEXT,
                `instructions` TEXT NOT NULL,
                `media_type` TEXT NOT NULL,
                PRIMARY KEY(`key`)
            )
            """.trimIndent()
        )

        // Insert legacy row
        v1Db.execSQL(
            "INSERT INTO `exercise_pack_meta` (`source`, `data_version`, `display_name`, `media_type`, `media_folder`) " +
            "VALUES ('LEGACY_SRC', 1, 'Legacy Pack', 'GIF', 'gifs')"
        )
        v1Db.close()

        // Step 2: Open the existing on-disk file using Room configured with fallbackToDestructiveMigration
        val db = Room.databaseBuilder(context, ExerciseDatabase::class.java, "test_upgrade_exercise.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        roomDb = db

        val dao = db.exerciseDao()

        // Verify version upgraded to latest exported schema on disk
        val currentVersion = db.openHelper.readableDatabase.version
        assertEquals(readLatestSchemaVersion("com.example.workouts.data.ExerciseDatabase"), currentVersion)

        // Verify old v1 data was cleanly dropped during destructive migration
        val oldMeta = dao.getPackMeta("LEGACY_SRC")
        assertNull(oldMeta)

        // Verify new v2 schema works and includes pack_folder column
        val newMeta = ExercisePackMetaEntity(
            source = "SRC_V2",
            displayName = "Version 2 Pack",
            mediaType = "GIF",
            mediaFolder = "gifs",
            packFolder = "custom_pack_folder",
            dataVersion = 2
        )
        dao.insertPackMeta(newMeta)

        val retrievedMeta = dao.getPackMeta("SRC_V2")
        assertNotNull(retrievedMeta)
        assertEquals("SRC_V2", retrievedMeta!!.source)
        assertEquals("custom_pack_folder", retrievedMeta.packFolder)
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
