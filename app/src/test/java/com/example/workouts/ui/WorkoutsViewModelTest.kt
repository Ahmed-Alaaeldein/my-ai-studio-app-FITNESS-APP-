package com.example.workouts.ui

import android.content.Context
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
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.data.ImportReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkoutsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        WorkoutsViewModel.hasImportedInProcess = false
        context = ApplicationProvider.getApplicationContext()
        DefaultAppSettings(context).setExerciseSourceFilter("ALL")
        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.exerciseDao()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    private suspend fun seedExercises() {
        dao.insertPackMeta(ExercisePackMetaEntity("SRC1", 1, "Source 1", "GIF", "media", "src1"))
        dao.insertPackMeta(ExercisePackMetaEntity("SRC2", 1, "Source 2", "PHOTOS", "images", "src2"))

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
                    bodyPart = "arms",
                    force = null,
                    mechanic = null,
                    instructions = "[]",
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
                    category = null,
                    level = null,
                    bodyPart = "chest",
                    force = null,
                    mechanic = null,
                    instructions = "[]",
                    mediaType = "PHOTOS"
                )
            )
        )

        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("SRC1:01", "biceps", "PRIMARY"),
                ExerciseMuscleEntity("SRC2:01", "chest", "PRIMARY")
            )
        )
    }

    @Test
    fun sourceChange_resetsMuscleAndEquipmentFilters() = runBlocking {
        seedExercises()
        val appSettings = DefaultAppSettings(context)
        val repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))

        val viewModel = WorkoutsViewModel(repository, appSettings)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSourceSelected("SRC1")
        viewModel.onMuscleSelected("biceps")
        viewModel.onEquipmentSelected("dumbbell")

        assertEquals("SRC1", viewModel.selectedSource.value)
        assertEquals("biceps", viewModel.selectedMuscle.value)
        assertEquals("dumbbell", viewModel.selectedEquipment.value)

        // Switching source must reset muscle and equipment to ALL
        viewModel.onSourceSelected("SRC2")
        assertEquals("SRC2", viewModel.selectedSource.value)
        assertEquals("ALL", viewModel.selectedMuscle.value)
        assertEquals("ALL", viewModel.selectedEquipment.value)
    }

    @Test
    fun sourceFilter_persistedInAppSettings_survivesNewInstance() = runBlocking {
        val appSettings1 = DefaultAppSettings(context)
        val repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))

        val viewModel1 = WorkoutsViewModel(repository, appSettings1)
        viewModel1.onSourceSelected("PHOTOSET")

        assertEquals("PHOTOSET", appSettings1.exerciseSourceFilter.value)

        // Create new AppSettings instance reading from same SharedPreferences
        val appSettings2 = DefaultAppSettings(context)
        assertEquals("PHOTOSET", appSettings2.exerciseSourceFilter.value)
    }

    @Test
    fun secondTabVisit_doesNotReimport() = runBlocking {
        var importCount = 0
        val fakeRepo = object : ExerciseRepository by DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        })) {
            override suspend fun importAllPacks(): List<ImportReport> {
                importCount++
                return emptyList()
            }
        }

        val appSettings = DefaultAppSettings(context)
        val viewModel1 = WorkoutsViewModel(fakeRepo, appSettings)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, importCount)
        assertTrue(WorkoutsViewModel.hasImportedInProcess)

        // Second view model created (simulating second tab visit in same process)
        val viewModel2 = WorkoutsViewModel(fakeRepo, appSettings)
        testDispatcher.scheduler.advanceUntilIdle()

        // Should still be 1 (did not re-import)
        assertEquals(1, importCount)
    }

    @Test
    fun importError_showsErrorAndRetryAction_andRetrySucceeds() = runBlocking {
        var shouldFail = true
        var importCalls = 0

        val fakeRepo = object : ExerciseRepository by DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        })) {
            override suspend fun importAllPacks(): List<ImportReport> {
                importCalls++
                if (shouldFail) {
                    throw RuntimeException("Network/IO failure")
                }
                return emptyList()
            }
        }

        val appSettings = DefaultAppSettings(context)
        val viewModel = WorkoutsViewModel(fakeRepo, appSettings)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, importCalls)
        assertTrue(viewModel.importError.value)
        assertFalse(viewModel.isImporting.value)

        // Retry succeeds
        shouldFail = false
        viewModel.retryImport()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, importCalls)
        assertFalse(viewModel.importError.value)
        assertFalse(viewModel.isImporting.value)
        assertTrue(WorkoutsViewModel.hasImportedInProcess)
    }

    @Test
    fun rememberedSource_noLongerExists_fallsBackToAll() = runBlocking {
        seedExercises()
        val appSettings = DefaultAppSettings(context)
        appSettings.setExerciseSourceFilter("DELETED_SOURCE")

        val repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))

        val viewModel = WorkoutsViewModel(repository, appSettings)
        for (i in 0 until 20) {
            testDispatcher.scheduler.advanceUntilIdle()
            if (viewModel.selectedSource.value == "ALL") break
            Thread.sleep(50)
        }

        // Fallback to ALL because "DELETED_SOURCE" does not exist in seed
        assertEquals("ALL", viewModel.selectedSource.value)
        assertEquals("ALL", appSettings.exerciseSourceFilter.value)
    }

    @Test
    fun clearFilters_resetsAllSelections() = runBlocking {
        seedExercises()
        val appSettings = DefaultAppSettings(context)
        val repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))

        val viewModel = WorkoutsViewModel(repository, appSettings)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSearchQueryChanged("bench")
        viewModel.onSourceSelected("SRC1")
        viewModel.onMuscleSelected("biceps")
        viewModel.onEquipmentSelected("dumbbell")

        viewModel.onClearFilters()

        assertEquals("", viewModel.searchQuery.value)
        assertEquals("ALL", viewModel.selectedSource.value)
        assertEquals("ALL", viewModel.selectedMuscle.value)
        assertEquals("ALL", viewModel.selectedEquipment.value)
        assertEquals("ALL", appSettings.exerciseSourceFilter.value)
    }

    @Test
    fun rememberedSource_notResetBeforeImportCompletes_whenDatabaseInitiallyEmpty() = runBlocking {
        val appSettings = DefaultAppSettings(context)
        appSettings.setExerciseSourceFilter("SAVED_SOURCE")

        var importExecuted = false
        val fakeRepo = object : ExerciseRepository by DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        })) {
            override suspend fun importAllPacks(): List<ImportReport> {
                dao.insertPackMeta(ExercisePackMetaEntity("SAVED_SOURCE", 1, "Saved Source", "GIF", "media", "folder"))
                importExecuted = true
                return emptyList()
            }
        }

        WorkoutsViewModel.hasImportedInProcess = false
        val viewModel = WorkoutsViewModel(fakeRepo, appSettings)

        // Before advancing scheduler, selectedSource is still "SAVED_SOURCE"
        assertEquals("SAVED_SOURCE", viewModel.selectedSource.value)

        for (i in 0 until 20) {
            testDispatcher.scheduler.advanceUntilIdle()
            if (importExecuted) break
            Thread.sleep(50)
        }
        assertTrue(importExecuted)
        // After import finishes, SAVED_SOURCE is verified and preserved
        assertEquals("SAVED_SOURCE", viewModel.selectedSource.value)
        assertEquals("SAVED_SOURCE", appSettings.exerciseSourceFilter.value)
    }

    @Test
    fun test_searchFindsSitUp_typedAsSITUP_Situp_and_situp() = runBlocking {
        dao.insertPackMeta(ExercisePackMetaEntity("SRC1", 1, "Source 1", "GIF", "media", "src1"))
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "SRC1:01",
                    source = "SRC1",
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
        val appSettings = DefaultAppSettings(context)
        appSettings.setExerciseSourceFilter("ALL")
        WorkoutsViewModel.hasImportedInProcess = true
        val repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))
        val viewModel = WorkoutsViewModel(repository, appSettings)
        for (i in 0 until 10) {
            testDispatcher.scheduler.advanceUntilIdle()
            Thread.sleep(20)
        }

        // 1. typed as SIT-UP
        viewModel.onSearchQueryChanged("SIT-UP")
        testDispatcher.scheduler.advanceUntilIdle()
        var results = repository.getExercisesFiltered("SIT-UP".lowercase(), "ALL", "ALL", "ALL").first()
        assertEquals(1, results.size)
        assertEquals("3/4 Sit-Up", results[0].name)

        // 2. typed as Sit-up
        viewModel.onSearchQueryChanged("Sit-up")
        testDispatcher.scheduler.advanceUntilIdle()
        results = repository.getExercisesFiltered("Sit-up".lowercase(), "ALL", "ALL", "ALL").first()
        assertEquals(1, results.size)
        assertEquals("3/4 Sit-Up", results[0].name)

        // 3. typed as sit-up
        viewModel.onSearchQueryChanged("sit-up")
        testDispatcher.scheduler.advanceUntilIdle()
        results = repository.getExercisesFiltered("sit-up".lowercase(), "ALL", "ALL", "ALL").first()
        assertEquals(1, results.size)
        assertEquals("3/4 Sit-Up", results[0].name)
    }
}
