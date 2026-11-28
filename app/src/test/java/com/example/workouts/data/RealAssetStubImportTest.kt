package com.example.workouts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealAssetStubImportTest {

    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.exerciseDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun importRealAssetPacks_dynamicallyCountsAndValidatesRecords() = runBlocking {
        val assetPackReader = AndroidAssetPackReader(context.assets)
        val discoveredFolders = assetPackReader.listPackFolders()
        assertTrue("Expected at least one exercise pack in assets/exercises", discoveredFolders.isNotEmpty())

        // Dynamically compute expected counts for each discovered pack by reading lines in its exercises.jsonl
        val expectedCounts = mutableMapOf<String, Int>()
        for (folder in discoveredFolders) {
            val manifestJson = assetPackReader.readManifest(folder)
            assertTrue("manifest.json must exist for folder: $folder", manifestJson != null)
            val manifest = ExerciseParser.parseManifest(manifestJson!!)
            val stream = assetPackReader.openExercisesStream(folder)
            assertTrue("exercises.jsonl must exist for folder: $folder", stream != null)

            var nonBlankCount = 0
            BufferedReader(InputStreamReader(stream!!)).use { reader ->
                reader.lineSequence().forEach { line ->
                    if (line.isNotBlank()) nonBlankCount++
                }
            }
            expectedCounts[manifest.sourceKey] = nonBlankCount
        }

        // Run the real import
        val importer = ExerciseImporter(dao, assetPackReader)
        val reports = importer.importAllPacks()

        var totalExpected = 0
        for (report in reports) {
            val expected = expectedCounts[report.source] ?: 0
            totalExpected += expected
            assertEquals("Imported count mismatch for pack ${report.source}", expected, report.imported)
            assertEquals("Skipped lines should be 0 for pack ${report.source}", 0, report.skipped)
        }

        assertEquals("Total database exercises should match expected total", totalExpected, dao.getExerciseCount())

        // Assert every exercise has at least one PRIMARY muscle
        val allPackMetas = dao.getAllPackMeta()
        for (meta in allPackMetas) {
            // Check exercises from this source
            val exercisesInPack = dao.getExercisesFiltered(
                query = "",
                source = meta.source,
                muscle = "ALL",
                equipment = "ALL"
            )
            // Get muscles for each
            val items = exercisesInPack.first()
            for (item in items) {
                val muscles = dao.getMusclesForExercise(item.key)
                val hasPrimary = muscles.any { it.role == "PRIMARY" }
                assertTrue("Exercise ${item.key} must have at least one PRIMARY muscle", hasPrimary)
            }
        }

        // Assert for id 0609: if present in any pack, its media_type must be NONE
        for (meta in allPackMetas) {
            val key0609 = "${meta.source}:0609"
            val ex0609 = dao.getExerciseByKey(key0609)
            if (ex0609 != null) {
                assertEquals("Exercise $key0609 must have media_type NONE when present", "NONE", ex0609.mediaType)
            }
        }
    }
}
