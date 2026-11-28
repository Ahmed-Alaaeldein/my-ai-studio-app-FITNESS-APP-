package com.example.workouts.domain

import androidx.room.Room
import com.example.workouts.data.AndroidAssetPackReader
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Unit + real bundled stub-pack verification for [MuscleRegionCoverage] (Check E).
 * Uses the existing unchanged [regionsOf] and [normalizeMuscleToRegion] rules.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MuscleRegionCoverageTest {

    @Test
    fun `Check E - pure compute respects primary-beats-secondary, deduplicates per exercise, and counts missing muscle data`() {
        val entries = listOf(
            // ex1: two raw muscles mapping to UPPER_BACK primary + one secondary that also maps to UPPER_BACK (primary wins)
            ExerciseMuscleEntry("ex1", "lats", "PRIMARY"),
            ExerciseMuscleEntry("ex1", "middle back", "PRIMARY"),
            ExerciseMuscleEntry("ex1", "rhomboids", "SECONDARY"),
            ExerciseMuscleEntry("ex1", "biceps", "SECONDARY"),
            // ex2: ABS primary + unmapped raw muscle
            ExerciseMuscleEntry("ex2", "abdominals", "PRIMARY"),
            ExerciseMuscleEntry("ex2", "mystery_muscle", "SECONDARY"),
            // ex3: blank muscle string only -> counts as without muscle data
            ExerciseMuscleEntry("ex3", "   ", "PRIMARY")
            // ex4: present in totalExerciseCount = 4, zero rows in entries -> counts as without muscle data
        )

        val report = MuscleRegionCoverage.compute(
            entries = entries,
            totalExerciseCount = 4
        )

        assertEquals(18, report.rows.size)
        assertEquals(MuscleRegion.entries, report.rows.map { it.region })
        assertEquals(4, report.totalExercises)
        assertEquals(2, report.exercisesWithoutMuscleData)
        assertEquals(setOf("mystery_muscle"), report.unmappedRawMuscles)

        val byRegion = report.rows.associateBy { it.region }
        assertEquals(1, byRegion.getValue(MuscleRegion.UPPER_BACK).primaryCount)
        assertEquals(0, byRegion.getValue(MuscleRegion.UPPER_BACK).secondaryCount)
        assertEquals(0, byRegion.getValue(MuscleRegion.BICEPS).primaryCount)
        assertEquals(1, byRegion.getValue(MuscleRegion.BICEPS).secondaryCount)
        assertEquals(1, byRegion.getValue(MuscleRegion.ABS).primaryCount)
        assertEquals(0, byRegion.getValue(MuscleRegion.TIBIALIS).primaryCount)
        assertEquals(0, byRegion.getValue(MuscleRegion.TIBIALIS).secondaryCount)
    }

    @Test
    fun `Check E - real bundled stub asset packs produce full 18-region coverage table`() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.exerciseDao()
            val importer = ExerciseImporter(
                exerciseDao = dao,
                assetPackReader = AndroidAssetPackReader(context.assets)
            )
            runBlocking {
                importer.importAllPacks()
                val totalExercises = dao.getExerciseCount()
                val muscleRows = dao.getAllExerciseMuscles().map {
                    ExerciseMuscleEntry(
                        exerciseKey = it.exerciseKey,
                        muscle = it.muscle,
                        role = it.role
                    )
                }
                val report = MuscleRegionCoverage.compute(
                    entries = muscleRows,
                    totalExerciseCount = totalExercises
                )

                println("PHASE_9H_STUB_COVERAGE_TABLE_START")
                println(MuscleRegionCoverage.formatLogTable(report))
                println("PHASE_9H_STUB_COVERAGE_TABLE_END")

                assertEquals(18, report.rows.size)
                assertTrue(report.rows.any { it.region == MuscleRegion.HIP_FLEXORS })
                assertTrue(
                    "hip flexors must no longer be unmapped",
                    "hip flexors" !in report.unmappedRawMuscles
                )
                assertTrue("Expected stub packs to import > 0 exercises, got $totalExercises", totalExercises > 0)
                assertEquals(totalExercises, report.totalExercises)
                assertTrue(
                    "exercisesWithoutMuscleData must be in 0..totalExercises",
                    report.exercisesWithoutMuscleData in 0..totalExercises
                )
            }
        } finally {
            db.close()
        }
    }
}
