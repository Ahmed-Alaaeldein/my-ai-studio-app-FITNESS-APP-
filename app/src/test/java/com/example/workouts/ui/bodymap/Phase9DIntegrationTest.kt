package com.example.workouts.ui.bodymap

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.settings.data.DefaultAppSettings
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDao
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.ExerciseDetailUiState
import com.example.workouts.ui.ExerciseDetailViewModel
import com.example.workouts.ui.WorkoutsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase9DIntegrationTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao
    private lateinit var repository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        appSettings = DefaultAppSettings(context)
        appSettings.setExerciseSourceFilter("ALL")

        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.exerciseDao()
        repository = DefaultExerciseRepository(
            dao,
            ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
                override fun listPackFolders() = emptyList<String>()
                override fun readManifest(folder: String) = null
                override fun openExercisesStream(folder: String) = null
                override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
            })
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    private suspend fun seedStubPacks() {
        dao.insertPackMeta(ExercisePackMetaEntity("SRC1", 1, "GIF Pack", "GIF", "media", "src1"))
        dao.insertPackMeta(ExercisePackMetaEntity("SRC2", 1, "Photo Pack", "PHOTOS", "images", "src2"))

        dao.insertExercises(
            listOf(
                // 1. Bench Press: GIF pack, barbell, primary pectorals, secondary triceps
                ExerciseRecordEntity(
                    key = "SRC1:bench",
                    source = "SRC1",
                    sourceId = "bench",
                    name = "Barbell Bench Press",
                    nameSearch = "barbell bench press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "chest",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Lie on bench\",\"Press\"]",
                    mediaType = "GIF"
                ),
                // 2. Pushup: Photo pack, body only, primary chest, secondary shoulders
                ExerciseRecordEntity(
                    key = "SRC2:pushup",
                    source = "SRC2",
                    sourceId = "pushup",
                    name = "Chest Pushup",
                    nameSearch = "chest pushup",
                    equipment = "body only",
                    equipmentRaw = "body weight",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "chest",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Get in plank\",\"Lower body\"]",
                    mediaType = "PHOTOS"
                ),
                // 3. Tricep Dip: GIF pack, body only, primary triceps, secondary upper chest
                ExerciseRecordEntity(
                    key = "SRC1:dip",
                    source = "SRC1",
                    sourceId = "dip",
                    name = "Tricep Dip",
                    nameSearch = "tricep dip",
                    equipment = "body only",
                    equipmentRaw = "body weight",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = "arms",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Hold bars\",\"Dip\"]",
                    mediaType = "GIF"
                ),
                // 4. Back Squat: Photo pack, barbell, primary quads, secondary glutes
                ExerciseRecordEntity(
                    key = "SRC2:squat",
                    source = "SRC2",
                    sourceId = "squat",
                    name = "Barbell Back Squat",
                    nameSearch = "barbell back squat",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "intermediate",
                    bodyPart = "legs",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Squat down\",\"Stand up\"]",
                    mediaType = "PHOTOS"
                )
            )
        )

        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("SRC1:bench", "pectorals", "PRIMARY"),
                ExerciseMuscleEntity("SRC1:bench", "triceps", "SECONDARY"),

                ExerciseMuscleEntity("SRC2:pushup", "chest", "PRIMARY"),
                ExerciseMuscleEntity("SRC2:pushup", "shoulders", "SECONDARY"),

                ExerciseMuscleEntity("SRC1:dip", "triceps", "PRIMARY"),
                ExerciseMuscleEntity("SRC1:dip", "upper chest", "SECONDARY"),

                ExerciseMuscleEntity("SRC2:squat", "quads", "PRIMARY"),
                ExerciseMuscleEntity("SRC2:squat", "glutes", "SECONDARY")
            )
        )
    }

    @Test
    fun testT4_regionFilter_realRepositoryAndDatabase() = runTest(testDispatcher) {
        seedStubPacks()

        val viewModel = WorkoutsViewModel(repository, appSettings)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.uiState.first { it.exercises.size == 4 }

        // (a) Default = primary muscles only:
        // Region CHEST raw names: chest, pectorals, upper chest
        // Primary matches: bench (pectorals), pushup (chest). Dip has upper chest as SECONDARY so excluded by default.
        viewModel.selectRegion(MuscleRegion.CHEST)
        val defaultChestState = viewModel.uiState.first {
            it.selectedRegion == MuscleRegion.CHEST && !it.includeSecondary && it.exercises.size != 4
        }
        val defaultKeys = defaultChestState.exercises.map { it.key }.toSet()
        assertEquals(setOf("SRC1:bench", "SRC2:pushup"), defaultKeys)

        // (b) include-secondary switch adds exercises whose secondary muscles match and never removes any:
        viewModel.toggleIncludeSecondary()
        val incSecState = viewModel.uiState.first {
            it.includeSecondary && it.exercises.size != defaultKeys.size
        }
        val incSecKeys = incSecState.exercises.map { it.key }.toSet()
        assertTrue(incSecKeys.containsAll(defaultKeys))
        assertEquals(setOf("SRC1:bench", "SRC2:pushup", "SRC1:dip"), incSecKeys)

        // (c) AND-combination:
        // Combined with Source:
        viewModel.onSourceSelected("SRC1")
        val src1State = viewModel.uiState.first {
            it.selectedSource == "SRC1" && it.exercises.size != incSecKeys.size
        }
        assertEquals(setOf("SRC1:bench", "SRC1:dip"), src1State.exercises.map { it.key }.toSet())
        viewModel.onSourceSelected("ALL")
        viewModel.uiState.first { it.selectedSource == "ALL" && it.exercises.size == 3 }

        // Combined with Equipment:
        viewModel.onEquipmentSelected("barbell")
        val barbellState = viewModel.uiState.first {
            it.selectedEquipment == "barbell" && it.exercises.size != 3
        }
        assertEquals(listOf("SRC1:bench"), barbellState.exercises.map { it.key })
        viewModel.onEquipmentSelected("ALL")
        viewModel.uiState.first { it.selectedEquipment == "ALL" && it.exercises.size == 3 }

        // Combined with Muscle dropdown:
        viewModel.onMuscleSelected("pectorals")
        val pectoralsState = viewModel.uiState.first {
            it.selectedMuscle == "pectorals" && it.exercises.size != 3
        }
        assertEquals(listOf("SRC1:bench"), pectoralsState.exercises.map { it.key })
        viewModel.onMuscleSelected("ALL")
        viewModel.uiState.first { it.selectedMuscle == "ALL" && it.exercises.size == 3 }

        // Combined with Search query:
        viewModel.onSearchQueryChanged("pushup")
        val searchState = viewModel.uiState.first {
            it.searchQuery == "pushup" && it.exercises.size != 3
        }
        assertEquals(listOf("SRC2:pushup"), searchState.exercises.map { it.key })
        viewModel.onClearSearch()
        viewModel.uiState.first { it.searchQuery == "" && it.exercises.size == 3 }

        // (d) Empty result:
        viewModel.onSearchQueryChanged("nonexistent")
        val emptyState = viewModel.uiState.first {
            it.searchQuery == "nonexistent" && it.exercises.isEmpty()
        }
        assertTrue(emptyState.exercises.isEmpty())

        // (e) Clear filters resets region and the switch:
        viewModel.onClearFilters()
        val clearedState = viewModel.uiState.first {
            it.selectedRegion == null && !it.includeSecondary && it.exercises.size == 4
        }
        assertNull(clearedState.selectedRegion)
        assertFalse(clearedState.includeSecondary)
        assertEquals("ALL", clearedState.selectedSource)
        assertEquals("ALL", clearedState.selectedMuscle)
        assertEquals("ALL", clearedState.selectedEquipment)
        assertEquals("", clearedState.searchQuery)
        assertEquals(4, clearedState.exercises.size)

        job.cancel()
    }

    @Test
    fun testT5_workoutsViewModel_stateTransitionsAndL1() = runTest(testDispatcher) {
        val viewModel = WorkoutsViewModel(repository, appSettings)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        // Initial state
        val s0 = viewModel.uiState.first()
        assertNull(s0.selectedRegion)
        assertFalse(s0.includeSecondary)
        assertEquals(FigureSide.FRONT, s0.figureSide)
        assertFalse(s0.isMuscleMapCollapsed)

        // Select region CHEST
        viewModel.selectRegion(MuscleRegion.CHEST)
        val s1 = viewModel.uiState.first { it.selectedRegion == MuscleRegion.CHEST }
        assertEquals(MuscleRegion.CHEST, s1.selectedRegion)

        // Tap same region again deselects it
        viewModel.selectRegion(MuscleRegion.CHEST)
        val s2 = viewModel.uiState.first { it.selectedRegion == null }
        assertNull(s2.selectedRegion)

        // Switching figure side
        viewModel.setFigureSide(FigureSide.BACK)
        val s3 = viewModel.uiState.first { it.figureSide == FigureSide.BACK }
        assertEquals(FigureSide.BACK, s3.figureSide)

        viewModel.toggleFigureSide()
        val s4 = viewModel.uiState.first { it.figureSide == FigureSide.FRONT }
        assertEquals(FigureSide.FRONT, s4.figureSide)

        // Secondary switch toggle
        viewModel.toggleIncludeSecondary()
        val s5 = viewModel.uiState.first { it.includeSecondary }
        assertTrue(s5.includeSecondary)

        // Collapsed state
        viewModel.setMuscleMapCollapsed(true)
        val s6 = viewModel.uiState.first { it.isMuscleMapCollapsed }
        assertTrue(s6.isMuscleMapCollapsed)
        assertTrue(appSettings.muscleMapCollapsed.value)

        viewModel.toggleMuscleMapCollapsed()
        val s7 = viewModel.uiState.first { !it.isMuscleMapCollapsed }
        assertFalse(s7.isMuscleMapCollapsed)
        assertFalse(appSettings.muscleMapCollapsed.value)

        job.cancel()
    }

    @Test
    fun testT8_exerciseDetail_primaryAndSecondaryRegions() = runTest(testDispatcher) {
        seedStubPacks()

        // 1. GIF-set exercise: "SRC1:bench" (primary pectorals -> CHEST, secondary triceps -> TRICEPS)
        val handle1 = SavedStateHandle(mapOf("key" to "SRC1:bench"))
        val vm1 = ExerciseDetailViewModel(handle1, repository, appSettings)
        val state1 = vm1.uiState.first { it is ExerciseDetailUiState.Success } as ExerciseDetailUiState.Success
        assertEquals(setOf(MuscleRegion.CHEST), state1.primaryRegions)
        assertEquals(setOf(MuscleRegion.TRICEPS), state1.secondaryRegions)

        // 2. Photo-set exercise: "SRC2:squat" (primary quads -> QUADRICEPS, secondary glutes -> GLUTEAL)
        val handle2 = SavedStateHandle(mapOf("key" to "SRC2:squat"))
        val vm2 = ExerciseDetailViewModel(handle2, repository, appSettings)
        val state2 = vm2.uiState.first { it is ExerciseDetailUiState.Success } as ExerciseDetailUiState.Success
        assertEquals(setOf(MuscleRegion.QUADRICEPS), state2.primaryRegions)
        assertEquals(setOf(MuscleRegion.GLUTEAL), state2.secondaryRegions)
    }
}
