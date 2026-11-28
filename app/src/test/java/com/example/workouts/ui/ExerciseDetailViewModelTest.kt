package com.example.workouts.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ui.navigation.Screen
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDao
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExerciseDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var database: ExerciseDatabase
    private lateinit var dao: ExerciseDao
    private lateinit var repository: DefaultExerciseRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.exerciseDao()
        repository = DefaultExerciseRepository(dao, ExerciseImporter(dao, object : com.example.workouts.data.AssetPackReader {
            override fun listPackFolders() = emptyList<String>()
            override fun readManifest(folder: String) = null
            override fun openExercisesStream(folder: String) = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String) = false
        }))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    private suspend fun seedExercise(key: String = "GIFSET:0001") {
        dao.insertPackMeta(ExercisePackMetaEntity("GIFSET", 1, "GIF Set", "GIF", "media", "gifset"))
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = key,
                    source = "GIFSET",
                    sourceId = "0001",
                    name = "3/4 Sit-up",
                    nameSearch = "3/4 sit-up",
                    equipment = "body weight",
                    equipmentRaw = "body weight",
                    category = null,
                    level = null,
                    bodyPart = "waist",
                    force = null,
                    mechanic = null,
                    instructions = "[\"Lie on your back.\",\"Perform sit-up.\"]",
                    mediaType = "GIF"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity(key, "abs", "PRIMARY"),
                ExerciseMuscleEntity(key, "hip flexors", "SECONDARY")
            )
        )
        dao.insertMedia(
            listOf(
                ExerciseMediaEntity(key, 0, "0001.gif")
            )
        )
    }

    @Test
    fun routeEncoding_roundTrip_keyWithColonDecodesCorrectly() = runBlocking {
        seedExercise("GIFSET:0001")

        // Screen.ExerciseDetail.createRoute uses URLEncoder
        val route = Screen.ExerciseDetail.createRoute("GIFSET:0001")
        assertEquals("exercise/GIFSET%3A0001", route)

        val encodedKeyFromRoute = route.removePrefix("exercise/")
        val savedStateHandle = SavedStateHandle(mapOf("key" to encodedKeyFromRoute))

        val viewModel = ExerciseDetailViewModel(savedStateHandle, repository)
        val state = viewModel.uiState.filter { it !is ExerciseDetailUiState.Loading }.first()

        assertTrue("Expected Success state, got $state", state is ExerciseDetailUiState.Success)
        val success = state as ExerciseDetailUiState.Success
        assertEquals("GIFSET:0001", success.exercise.key)
        assertEquals("3/4 Sit-up", success.exercise.name)
        assertEquals(listOf("abs"), success.primaryMuscles)
        assertEquals(listOf("hip flexors"), success.secondaryMuscles)
        assertEquals(2, success.instructionsList.size)
    }

    @Test
    fun nonExistentKey_emitsNotFoundState() = runBlocking {
        val savedStateHandle = SavedStateHandle(mapOf("key" to "UNKNOWN:9999"))
        val viewModel = ExerciseDetailViewModel(savedStateHandle, repository)

        val state = viewModel.uiState.filter { it !is ExerciseDetailUiState.Loading }.first()
        assertTrue("Expected NotFound state, got $state", state is ExerciseDetailUiState.NotFound)
    }
}
