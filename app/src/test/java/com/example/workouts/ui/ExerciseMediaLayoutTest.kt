package com.example.workouts.ui

import android.content.Context
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import com.example.R
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileNotFoundException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseMediaLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private class FakeLayoutPlayer(
        private val throwFileNotFound: Boolean = false,
        private val videoWidth: Int = 1280,
        private val videoHeight: Int = 720
    ) : VideoPlayerHandle {
        private var sizeListener: ((Int, Int) -> Unit)? = null
        private var preparedListener: (() -> Unit)? = null

        override fun setAssetDataSource(context: Context, assetPath: String) {
            if (throwFileNotFound) {
                throw FileNotFoundException("Missing asset: $assetPath")
            }
        }

        override fun setSurface(surface: Surface?) = Unit
        override fun setVolume(leftVolume: Float, rightVolume: Float) = Unit
        override fun setLooping(looping: Boolean) = Unit
        override fun setOnPreparedListener(listener: () -> Unit) {
            preparedListener = listener
        }

        override fun setOnVideoSizeChangedListener(listener: (width: Int, height: Int) -> Unit) {
            sizeListener = listener
        }

        override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean) = Unit

        override fun prepareAsync() {
            sizeListener?.invoke(videoWidth, videoHeight)
            preparedListener?.invoke()
        }

        override fun start() = Unit
        override fun pause() = Unit
        override fun release() = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        ExerciseMediaAspectCache.clear()
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)

        exerciseDb = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
            .build()
        val noopReader = object : AssetPackReader {
            override fun listPackFolders(): List<String> = emptyList()
            override fun readManifest(folder: String): String? = null
            override fun openExercisesStream(folder: String): java.io.InputStream? = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean = false
        }
        exerciseRepository = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        runBlocking { seedExercises() }
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        ExerciseMediaAspectCache.clear()
        Dispatchers.resetMain()
    }

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity(
                source = "photoset",
                dataVersion = 1,
                displayName = "Photoset",
                mediaType = "PHOTOS",
                mediaFolder = "images",
                packFolder = "photoset"
            )
        )
        dao.insertPackMeta(
            ExercisePackMetaEntity(
                source = "gifset",
                dataVersion = 1,
                displayName = "Gifset",
                mediaType = "GIF",
                mediaFolder = "media",
                packFolder = "gifset"
            )
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "gifset:vid1",
                    source = "gifset",
                    sourceId = "vid1",
                    name = "Video Push Up",
                    nameSearch = "video push up",
                    equipment = "body weight",
                    equipmentRaw = "body weight",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "chest",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Lower body and push.\"]",
                    mediaType = "VIDEO"
                ),
                ExerciseRecordEntity(
                    key = "gifset:0007",
                    source = "gifset",
                    sourceId = "0007",
                    name = "Alternate Lateral Pulldown",
                    nameSearch = "alternate lateral pulldown",
                    equipment = "cable",
                    equipmentRaw = "cable",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "back",
                    force = "pull",
                    mechanic = "compound",
                    instructions = "[\"Pull smoothly.\"]",
                    mediaType = "GIF"
                ),
                ExerciseRecordEntity(
                    key = "photoset:3_4_Sit-Up",
                    source = "photoset",
                    sourceId = "3_4_Sit-Up",
                    name = "3/4 Sit-Up",
                    nameSearch = "3 4 sit up",
                    equipment = "body only",
                    equipmentRaw = "body only",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "waist",
                    force = "pull",
                    mechanic = "compound",
                    instructions = "[\"Sit up cleanly.\"]",
                    mediaType = "PHOTOS"
                ),
                ExerciseRecordEntity(
                    key = "gifset:none1",
                    source = "gifset",
                    sourceId = "none1",
                    name = "No Media Squat",
                    nameSearch = "no media squat",
                    equipment = "body weight",
                    equipmentRaw = "body weight",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "legs",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[\"Squat down.\"]",
                    mediaType = "NONE"
                )
            )
        )
        dao.insertMedia(
            listOf(
                ExerciseMediaEntity(exerciseKey = "gifset:vid1", position = 0, file = "vid1.mp4"),
                ExerciseMediaEntity(exerciseKey = "gifset:0007", position = 0, file = "0007.gif"),
                ExerciseMediaEntity(exerciseKey = "photoset:3_4_Sit-Up", position = 0, file = "3_4_Sit-Up_0.webp"),
                ExerciseMediaEntity(exerciseKey = "photoset:3_4_Sit-Up", position = 1, file = "3_4_Sit-Up_1.webp")
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("gifset:vid1", "chest", "PRIMARY"),
                ExerciseMuscleEntity("gifset:0007", "lats", "PRIMARY"),
                ExerciseMuscleEntity("photoset:3_4_Sit-Up", "abdominals", "PRIMARY"),
                ExerciseMuscleEntity("gifset:none1", "quadriceps", "PRIMARY")
            )
        )
    }

    private fun createDetailViewModel(key: String): ExerciseDetailViewModel {
        val context = RuntimeEnvironment.getApplication()
        val glbBytes = Muscle3dMeshMapTest.buildSyntheticGlb(listOf("Rectus abdominis muscle.l"))
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        val meshMapProvider = CachedMuscle3dMeshMapProvider(
            source = AssetManagerMeshMapSource(context),
            ioDispatcher = Dispatchers.Unconfined
        )
        return ExerciseDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("key" to key)),
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = meshMapProvider,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    private fun renderAt320dpFont2x(
        key: String,
        playerFactory: () -> VideoPlayerHandle = { FakeLayoutPlayer() },
        assertions: (ThemeMode) -> Unit
    ) {
        val vm = createDetailViewModel(key)
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, 2.0f)) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                        ExerciseDetailScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            ioDispatcher = Dispatchers.Unconfined,
                            videoPlayerFactory = playerFactory
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertions(ThemeMode.LIGHT)

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        assertions(ThemeMode.DARK)
    }

    @Test
    fun videoMediaAreaRendersAt320dpFont2x() {
        renderAt320dpFont2x(
            key = "gifset:vid1",
            playerFactory = { FakeLayoutPlayer(videoWidth = 1280, videoHeight = 720) }
        ) {
            composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed()
            composeRule.onNodeWithTag("exercise_detail_video_view").assertIsDisplayed()
            val containerBounds = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
            val videoBounds = composeRule.onNodeWithTag("exercise_detail_video_view").getUnclippedBoundsInRoot()
            assertEquals(
                (containerBounds.right - containerBounds.left).value,
                (containerBounds.bottom - containerBounds.top).value,
                2.0f
            )
            assertTrue(
                (videoBounds.right - videoBounds.left).value <= (containerBounds.right - containerBounds.left).value + 1f
            )
            assertTrue(
                (videoBounds.bottom - videoBounds.top).value < (containerBounds.bottom - containerBounds.top).value
            )
        }
    }

    @Test
    fun gifMediaAreaRendersAt320dpFont2x() {
        renderAt320dpFont2x(key = "gifset:0007") {
            composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed()
            val bounds = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
            assertEquals(
                (bounds.right - bounds.left).value,
                (bounds.bottom - bounds.top).value,
                2.0f
            )
        }
    }

    @Test
    fun photoSetMediaAreaRendersAt320dpFont2x() {
        renderAt320dpFont2x(key = "photoset:3_4_Sit-Up") {
            composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed()
            val bounds = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
            assertTrue((bounds.right - bounds.left).value > (bounds.bottom - bounds.top).value)
        }
    }

    @Test
    fun noMediaPlaceholderRendersAt320dpFont2x() {
        val noMediaLabel = RuntimeEnvironment.getApplication().getString(R.string.exercise_no_animation)
        renderAt320dpFont2x(key = "gifset:none1") {
            composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed()
            composeRule.onNodeWithText(noMediaLabel).assertIsDisplayed()
        }
    }

    @Test
    fun videoErrorRendersFallbackPlaceholder() {
        val noMediaLabel = RuntimeEnvironment.getApplication().getString(R.string.exercise_no_animation)
        renderAt320dpFont2x(
            key = "gifset:vid1",
            playerFactory = { FakeLayoutPlayer(throwFileNotFound = true) }
        ) {
            composeRule.onNodeWithTag("exercise_detail_media").assertIsDisplayed()
            composeRule.onNodeWithText(noMediaLabel).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("exercise_detail_video_view").fetchSemanticsNodes().size
            )
        }
    }
}
