package com.example.workouts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExerciseDaoTest {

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

    private suspend fun seedTestData() {
        dao.insertPackMeta(
            ExercisePackMetaEntity("SRC1", 1, "Source One", "GIF", "media", "src1")
        )
        dao.insertPackMeta(
            ExercisePackMetaEntity("SRC2", 1, "Source Two", "PHOTOS", "images", "src2")
        )

        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "SRC1:01",
                    source = "SRC1",
                    sourceId = "01",
                    name = "Bicep Curl",
                    nameSearch = "bicep curl",
                    equipment = "dumbbell",
                    equipmentRaw = "dumbbell",
                    category = null,
                    level = null,
                    bodyPart = "upper arms",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = "[\"Curl the weight.\"]",
                    mediaType = "GIF"
                ),
                ExerciseRecordEntity(
                    key = "SRC1:02",
                    source = "SRC1",
                    sourceId = "02",
                    name = "Ab Crunch",
                    nameSearch = "ab crunch",
                    equipment = "body weight",
                    equipmentRaw = "body weight",
                    category = null,
                    level = null,
                    bodyPart = "waist",
                    force = "pull",
                    mechanic = "isolation",
                    instructions = "[\"Crunch abs.\"]",
                    mediaType = "GIF"
                ),
                ExerciseRecordEntity(
                    key = "SRC2:01",
                    source = "SRC2",
                    sourceId = "01",
                    name = "Bench Press",
                    nameSearch = "bench press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = null,
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Press barbell.\"]",
                    mediaType = "PHOTOS"
                )
            )
        )

        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("SRC1:01", "biceps", "PRIMARY"),
                ExerciseMuscleEntity("SRC1:01", "forearms", "SECONDARY"),
                ExerciseMuscleEntity("SRC1:02", "abs", "PRIMARY"),
                ExerciseMuscleEntity("SRC2:01", "chest", "PRIMARY"),
                ExerciseMuscleEntity("SRC2:01", "triceps", "SECONDARY")
            )
        )

        dao.insertMedia(
            listOf(
                ExerciseMediaEntity("SRC1:01", 0, "01.gif"),
                ExerciseMediaEntity("SRC1:02", 0, "02.gif"),
                ExerciseMediaEntity("SRC2:01", 0, "bp_0.webp"),
                ExerciseMediaEntity("SRC2:01", 1, "bp_1.webp")
            )
        )
    }

    @Test
    fun insertMuscles_onConflict_ignoresDuplicate() = runBlocking {
        seedTestData()

        val initialMuscles = dao.getMusclesForExercise("SRC1:01")
        assertEquals(2, initialMuscles.size)

        // Attempt to insert duplicate muscle entry
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("SRC1:01", "biceps", "PRIMARY")
            )
        )

        // Count should remain 2 without crash or duplication
        val afterMuscles = dao.getMusclesForExercise("SRC1:01")
        assertEquals(2, afterMuscles.size)
    }

    @Test
    fun deleteExercise_cascadesToMusclesAndMedia() = runBlocking {
        seedTestData()
        assertNotNull(dao.getExerciseByKey("SRC1:01"))
        assertEquals(2, dao.getMusclesForExercise("SRC1:01").size)
        assertEquals(1, dao.getMediaForExercise("SRC1:01").size)

        dao.deleteExercisesBySource("SRC1")

        assertNull(dao.getExerciseByKey("SRC1:01"))
        assertEquals(0, dao.getMusclesForExercise("SRC1:01").size)
        assertEquals(0, dao.getMediaForExercise("SRC1:01").size)
    }

    @Test
    fun filter_search_matchesByName() = runBlocking {
        seedTestData()

        val results = dao.getExercisesFiltered(
            query = "bench",
            source = "ALL",
            muscle = "ALL",
            equipment = "ALL"
        ).first()

        assertEquals(1, results.size)
        assertEquals("Bench Press", results[0].name)
    }

    @Test
    fun filter_search_findsSitUp_typedAsSITUP_Situp_and_situp() = runBlocking {
        dao.insertPackMeta(
            ExercisePackMetaEntity("SRC3", 1, "Source Three", "GIF", "media", "src3")
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "SRC3:01",
                    source = "SRC3",
                    sourceId = "01",
                    name = "3/4 Sit-Up",
                    nameSearch = "3/4 sit-up",
                    equipment = "body weight",
                    equipmentRaw = "body weight",
                    category = null,
                    level = null,
                    bodyPart = "waist",
                    force = null,
                    mechanic = null,
                    instructions = "[]",
                    mediaType = "GIF"
                )
            )
        )

        // 1. "SIT-UP"
        val r1 = dao.getExercisesFiltered(
            query = "SIT-UP".lowercase(),
            source = "ALL",
            muscle = "ALL",
            equipment = "ALL"
        ).first()
        assertEquals(1, r1.size)
        assertEquals("3/4 Sit-Up", r1[0].name)

        // 2. "Sit-up"
        val r2 = dao.getExercisesFiltered(
            query = "Sit-up".lowercase(),
            source = "ALL",
            muscle = "ALL",
            equipment = "ALL"
        ).first()
        assertEquals(1, r2.size)
        assertEquals("3/4 Sit-Up", r2[0].name)

        // 3. "sit-up"
        val r3 = dao.getExercisesFiltered(
            query = "sit-up".lowercase(),
            source = "ALL",
            muscle = "ALL",
            equipment = "ALL"
        ).first()
        assertEquals(1, r3.size)
        assertEquals("3/4 Sit-Up", r3[0].name)
    }

    @Test
    fun filter_source_matchesExactSource() = runBlocking {
        seedTestData()

        val src1Results = dao.getExercisesFiltered(
            query = "",
            source = "SRC1",
            muscle = "ALL",
            equipment = "ALL"
        ).first()
        assertEquals(2, src1Results.size)

        val src2Results = dao.getExercisesFiltered(
            query = "",
            source = "SRC2",
            muscle = "ALL",
            equipment = "ALL"
        ).first()
        assertEquals(1, src2Results.size)
    }

    @Test
    fun filter_muscle_matchesPrimaryOnly() = runBlocking {
        seedTestData()

        // "triceps" is SECONDARY for SRC2:01
        val tricepsResults = dao.getExercisesFiltered(
            query = "",
            source = "ALL",
            muscle = "triceps",
            equipment = "ALL"
        ).first()
        assertEquals(0, tricepsResults.size)

        // "chest" is PRIMARY for SRC2:01
        val chestResults = dao.getExercisesFiltered(
            query = "",
            source = "ALL",
            muscle = "chest",
            equipment = "ALL"
        ).first()
        assertEquals(1, chestResults.size)
        assertEquals("Bench Press", chestResults[0].name)
    }

    @Test
    fun filter_equipment_matchesEquipment() = runBlocking {
        seedTestData()

        val dumbbellResults = dao.getExercisesFiltered(
            query = "",
            source = "ALL",
            muscle = "ALL",
            equipment = "dumbbell"
        ).first()
        assertEquals(1, dumbbellResults.size)
        assertEquals("Bicep Curl", dumbbellResults[0].name)
    }

    @Test
    fun filter_combined_matchesAllCriteria() = runBlocking {
        seedTestData()

        val match = dao.getExercisesFiltered(
            query = "curl",
            source = "SRC1",
            muscle = "biceps",
            equipment = "dumbbell"
        ).first()
        assertEquals(1, match.size)

        val noMatch = dao.getExercisesFiltered(
            query = "curl",
            source = "SRC2",
            muscle = "biceps",
            equipment = "dumbbell"
        ).first()
        assertEquals(0, noMatch.size)
    }

    @Test
    fun ordering_caseInsensitiveNameAscending() = runBlocking {
        seedTestData()

        val all = dao.getExercisesFiltered(
            query = "",
            source = "ALL",
            muscle = "ALL",
            equipment = "ALL"
        ).first()

        assertEquals(3, all.size)
        assertEquals("Ab Crunch", all[0].name)
        assertEquals("Bench Press", all[1].name)
        assertEquals("Bicep Curl", all[2].name)
    }

    @Test
    fun dropdown_counts() = runBlocking {
        seedTestData()

        val sourceCounts = dao.getSourceCounts().first()
        assertEquals(2, sourceCounts.size)
        assertEquals("SRC1", sourceCounts[0].source)
        assertEquals(2, sourceCounts[0].count)
        assertEquals("SRC2", sourceCounts[1].source)
        assertEquals(1, sourceCounts[1].count)

        val muscleCountsAll = dao.getPrimaryMuscleCounts("ALL").first()
        assertEquals(3, muscleCountsAll.size) // abs, biceps, chest

        val equipmentCountsAll = dao.getEquipmentCounts("ALL").first()
        assertEquals(3, equipmentCountsAll.size) // barbell, body weight, dumbbell
    }
}
