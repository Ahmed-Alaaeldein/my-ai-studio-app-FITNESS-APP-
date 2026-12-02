package com.example.workouts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class PackFolderImportTest {

    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        dao = database.exerciseDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun test_importPersistsPackFolderDifferingFromSourceKey_andBuildsPathWithoutLowercase() = runBlocking {
        val fakeReader = object : AssetPackReader {
            override fun listPackFolders(): List<String> = listOf("my_pack_folder")

            override fun readManifest(folder: String): String? {
                if (folder == "my_pack_folder") {
                    return """
                        {
                            "dataVersion": 1,
                            "sourceKey": "XYZ",
                            "displayName": "Custom Pack",
                            "mediaType": "PHOTOS",
                            "mediaFolder": "images"
                        }
                    """.trimIndent()
                }
                return null
            }

            override fun openExercisesStream(folder: String): InputStream? {
                if (folder == "my_pack_folder") {
                    val line = """{"id":"0001","name":"Custom Press","equipment":"dumbbell","primary":["chest"],"images":["press_01.jpg"]}"""
                    return ByteArrayInputStream(line.toByteArray(Charsets.UTF_8))
                }
                return null
            }

            override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean {
                return folder == "my_pack_folder" && mediaFolder == "images" && fileName == "press_01.jpg"
            }
        }

        val importer = ExerciseImporter(dao, fakeReader)
        val reports = importer.importAllPacks()
        assertEquals(1, reports.size)
        assertEquals(1, reports[0].imported)

        val meta = dao.getPackMeta("XYZ")
        assertNotNull(meta)
        assertEquals("XYZ", meta!!.source)
        assertEquals("my_pack_folder", meta.packFolder)
        assertEquals("images", meta.mediaFolder)

        val items = dao.getExercisesFiltered("", "ALL", "ALL", "ALL").first()
        assertEquals(1, items.size)
        val item = items[0]
        assertEquals("XYZ", item.source)
        assertEquals("my_pack_folder", item.packFolder)
        assertEquals("images", item.mediaFolder)
        assertEquals("press_01.jpg", item.firstMediaFile)

        // Validate asset path construction using buildMediaAssetPath without lowercase
        val assetPath = com.example.workouts.domain.buildMediaAssetPath(item.packFolder, item.mediaFolder.orEmpty(), item.firstMediaFile!!)
        assertEquals("exercises/my_pack_folder/images/press_01.jpg", assetPath)
    }

    @Test
    fun test_databaseVersionIs2_andOpensWithDestructiveMigration() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        assertEquals(
            readLatestSchemaVersion("com.example.workouts.data.ExerciseDatabase"),
            db.openHelper.readableDatabase.version
        )
        db.close()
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
