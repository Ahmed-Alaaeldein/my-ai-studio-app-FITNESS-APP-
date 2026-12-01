package com.example.workouts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExerciseImporterMediaTest {

    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.exerciseDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private class FakeAssetPackReader : AssetPackReader {
        val folders = mutableListOf<String>()
        val manifests = mutableMapOf<String, String>()
        val jsonlData = mutableMapOf<String, String>()
        val mediaFiles = mutableSetOf<String>()

        override fun listPackFolders(): List<String> = folders

        override fun readManifest(folder: String): String? = manifests[folder]

        override fun openExercisesStream(folder: String): InputStream? {
            val content = jsonlData[folder] ?: return null
            return ByteArrayInputStream(content.toByteArray(Charsets.UTF_8))
        }

        override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean {
            return mediaFiles.contains("$folder/$mediaFolder/$fileName")
        }
    }

    @Test
    fun parseLineWithGifMediaReturnsGifType() {
        val line = """
            {"id":"g1","name":"Push Up","target":"chest","equipment":"body weight","media":"0001.gif"}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "MIX",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { it == "0001.gif" }
        )

        assertNotNull(parsed)
        assertEquals("GIF", parsed!!.mediaType)
        assertEquals(listOf("0001.gif"), parsed.mediaFiles)
    }

    @Test
    fun parseLineWithWebpMediaReturnsGifType() {
        val line = """
            {"id":"w1","name":"Pull Up","target":"lats","equipment":"body weight","media":"0002.webp"}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "MIX",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { it == "0002.webp" }
        )

        assertNotNull(parsed)
        assertEquals("GIF", parsed!!.mediaType)
        assertEquals(listOf("0002.webp"), parsed.mediaFiles)
    }

    @Test
    fun parseLineWithMp4MediaReturnsVideoType() {
        val line = """
            {"id":"v1","name":"Barbell Squat","target":"quads","equipment":"barbell","media":"0003.mp4"}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "MIX",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { it == "0003.mp4" }
        )

        assertNotNull(parsed)
        assertEquals("VIDEO", parsed!!.mediaType)
        assertEquals(listOf("0003.mp4"), parsed.mediaFiles)
    }

    @Test
    fun parseLineWithMissingMediaReturnsNoneType() {
        val line = """
            {"id":"m1","name":"Plank","target":"abs","equipment":"body weight","media":null}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "MIX",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { true }
        )

        assertNotNull(parsed)
        assertEquals("NONE", parsed!!.mediaType)
        assertEquals(emptyList<String>(), parsed.mediaFiles)
    }

    @Test
    fun parseLineWithNonExistentMediaReturnsNone() {
        val line = """
            {"id":"m2","name":"Row","target":"back","equipment":"dumbbell","media":"missing.mp4"}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "MIX",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { false }
        )

        assertNotNull(parsed)
        assertEquals("NONE", parsed!!.mediaType)
        assertEquals(emptyList<String>(), parsed.mediaFiles)
    }

    @Test
    fun importPackMixedGifWebpMp4CountsNoMedia() = runBlocking {
        val reader = FakeAssetPackReader().apply {
            folders.add("mixpack")
            manifests["mixpack"] = """{"dataVersion":1,"sourceKey":"MIX","displayName":"Mix Pack","mediaType":"GIF","mediaFolder":"media"}"""
            mediaFiles.addAll(
                listOf(
                    "mixpack/media/a.gif",
                    "mixpack/media/b.webp",
                    "mixpack/media/c.mp4",
                    "mixpack/media/d.mov"
                )
            )
            jsonlData["mixpack"] = listOf(
                """{"id":"1","name":"Gif Ex","target":"abs","media":"a.gif"}""",
                """{"id":"2","name":"Webp Ex","target":"chest","media":"b.webp"}""",
                """{"id":"3","name":"Mp4 Ex","target":"lats","media":"c.mp4"}""",
                """{"id":"4","name":"Bad Ext Ex","target":"quads","media":"d.mov"}"""
            ).joinToString("\n")
        }

        val reports = ExerciseImporter(dao, reader).importAllPacks()
        assertEquals(1, reports.size)
        assertEquals(4, reports[0].imported)
        assertEquals(1, reports[0].noMedia)

        assertEquals("GIF", dao.getExerciseByKey("MIX:1")?.mediaType)
        assertEquals("GIF", dao.getExerciseByKey("MIX:2")?.mediaType)
        assertEquals("VIDEO", dao.getExerciseByKey("MIX:3")?.mediaType)
        assertEquals("NONE", dao.getExerciseByKey("MIX:4")?.mediaType)
    }
}
