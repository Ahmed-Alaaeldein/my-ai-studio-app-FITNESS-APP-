package com.example.workouts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExerciseImporterTest {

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
    fun versionChange_replacesOnlyThatSource() = runBlocking {
        val reader = FakeAssetPackReader().apply {
            folders.addAll(listOf("packA", "packB"))
            manifests["packA"] = """{"dataVersion":1,"sourceKey":"A","displayName":"Pack A","mediaType":"GIF","mediaFolder":"media"}"""
            manifests["packB"] = """{"dataVersion":1,"sourceKey":"B","displayName":"Pack B","mediaType":"GIF","mediaFolder":"media"}"""
            jsonlData["packA"] = """{"id":"a1","name":"Exercise A1","target":"abs","equipment":"body weight"}"""
            jsonlData["packB"] = """{"id":"b1","name":"Exercise B1","target":"chest","equipment":"dumbbell"}"""
        }

        val importer = ExerciseImporter(dao, reader)
        val initialReports = importer.importAllPacks()
        assertEquals(2, initialReports.size)
        assertEquals(2, dao.getExerciseCount())

        // Update pack A version to 2, change exercise name
        reader.manifests["packA"] = """{"dataVersion":2,"sourceKey":"A","displayName":"Pack A v2","mediaType":"GIF","mediaFolder":"media"}"""
        reader.jsonlData["packA"] = """{"id":"a1","name":"Exercise A1 Updated","target":"abs","equipment":"body weight"}"""

        val updatedReports = importer.importAllPacks()
        assertEquals(1, updatedReports.size)
        assertEquals("A", updatedReports[0].source)

        val exerciseA1 = dao.getExerciseByKey("A:a1")
        assertNotNull(exerciseA1)
        assertEquals("Exercise A1 Updated", exerciseA1!!.name)

        // Pack B exercise remains unchanged
        val exerciseB1 = dao.getExerciseByKey("B:b1")
        assertNotNull(exerciseB1)
        assertEquals("Exercise B1", exerciseB1!!.name)
    }

    @Test
    fun removedPack_deleted() = runBlocking {
        val reader = FakeAssetPackReader().apply {
            folders.addAll(listOf("packA", "packB"))
            manifests["packA"] = """{"dataVersion":1,"sourceKey":"A","displayName":"Pack A","mediaType":"GIF","mediaFolder":"media"}"""
            manifests["packB"] = """{"dataVersion":1,"sourceKey":"B","displayName":"Pack B","mediaType":"GIF","mediaFolder":"media"}"""
            jsonlData["packA"] = """{"id":"a1","name":"Ex A","target":"abs"}"""
            jsonlData["packB"] = """{"id":"b1","name":"Ex B","target":"chest"}"""
        }

        val importer = ExerciseImporter(dao, reader)
        importer.importAllPacks()
        assertEquals(2, dao.getExerciseCount())

        // Remove packB from discovered folders
        reader.folders.remove("packB")
        importer.importAllPacks()

        assertEquals(1, dao.getExerciseCount())
        assertNotNull(dao.getExerciseByKey("A:a1"))
        assertNull(dao.getExerciseByKey("B:b1"))
        assertNull(dao.getPackMeta("B"))
    }

    @Test
    fun unchangedVersion_doesNotReimport() = runBlocking {
        val reader = FakeAssetPackReader().apply {
            folders.add("packA")
            manifests["packA"] = """{"dataVersion":1,"sourceKey":"A","displayName":"Pack A","mediaType":"GIF","mediaFolder":"media"}"""
            jsonlData["packA"] = """{"id":"a1","name":"Ex A","target":"abs"}"""
        }

        val importer = ExerciseImporter(dao, reader)
        val report1 = importer.importAllPacks()
        assertEquals(1, report1.size)

        // Second import without changes
        val report2 = importer.importAllPacks()
        assertEquals(0, report2.size)
    }

    @Test
    fun idsRepeatingAcrossTwoSets_doNotCollide() = runBlocking {
        val reader = FakeAssetPackReader().apply {
            folders.addAll(listOf("pack1", "pack2"))
            manifests["pack1"] = """{"dataVersion":1,"sourceKey":"P1","displayName":"Pack 1","mediaType":"GIF","mediaFolder":"media"}"""
            manifests["pack2"] = """{"dataVersion":1,"sourceKey":"P2","displayName":"Pack 2","mediaType":"GIF","mediaFolder":"media"}"""
            jsonlData["pack1"] = """{"id":"0001","name":"Exercise In P1","target":"abs"}"""
            jsonlData["pack2"] = """{"id":"0001","name":"Exercise In P2","target":"back"}"""
        }

        val importer = ExerciseImporter(dao, reader)
        importer.importAllPacks()

        val itemP1 = dao.getExerciseByKey("P1:0001")
        val itemP2 = dao.getExerciseByKey("P2:0001")

        assertNotNull(itemP1)
        assertNotNull(itemP2)
        assertEquals("Exercise In P1", itemP1!!.name)
        assertEquals("Exercise In P2", itemP2!!.name)
        assertEquals("P1:0001", itemP1.key)
        assertEquals("P2:0001", itemP2.key)
    }
}
