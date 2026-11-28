package com.example.workouts.ui

import android.content.Context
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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.ui.PHOTO_PLACEHOLDER_ASPECT_RATIO
import com.example.ui.computeExerciseDetailMediaSizeOrNull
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
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseDetailPhotoFitTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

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
        runBlocking {
            withTimeout(10_000) {
                seedMediaExercises()
            }
        }
    }

    @After
    fun tearDown() {
        ExerciseMediaAspectCache.clear()
        exerciseDb.close()
        Muscle3dSessionCoordinator.shared.activeSessionOrNull()?.let {
            it.destroy()
            Muscle3dSessionCoordinator.shared.deactivate(it)
        }
        Dispatchers.resetMain()
    }

    private suspend fun seedMediaExercises() {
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
                    instructions = "[\"Pull bar smoothly.\"]",
                    mediaType = "GIF"
                )
            )
        )
        dao.insertMedia(
            listOf(
                ExerciseMediaEntity(exerciseKey = "photoset:3_4_Sit-Up", position = 0, file = "3_4_Sit-Up_0.webp"),
                ExerciseMediaEntity(exerciseKey = "photoset:3_4_Sit-Up", position = 1, file = "3_4_Sit-Up_1.webp"),
                ExerciseMediaEntity(exerciseKey = "gifset:0007", position = 0, file = "0007.gif")
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity("photoset:3_4_Sit-Up", "abdominals", "PRIMARY"),
                ExerciseMuscleEntity("gifset:0007", "lats", "PRIMARY")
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

    @Test
    fun `pure helper checks bounds math placeholder ratio and landscape two-pane photo dimensions`() {
        assertEquals(1.5f, PHOTO_PLACEHOLDER_ASPECT_RATIO, 0.0001f)
        assertEquals(1.5f, computeAssetAspectRatioFromBounds(300, 200)!!, 0.0001f)
        assertEquals(0.6667f, computeAssetAspectRatioFromBounds(200, 300)!!, 0.001f)
        assertNull(computeAssetAspectRatioFromBounds(0, 200))
        assertNull(computeAssetAspectRatioFromBounds(200, 0))
        assertNull(computeAssetAspectRatioFromBounds(-1, 200))

        // 800 x 296 (height below TopAppBar): GIF (1:1) stays 280 x 280 square
        val gifSize = computeExerciseDetailMediaSizeOrNull(800.dp, 296.dp, mediaAspectRatio = 1f)!!
        assertEquals(280f, gifSize.mediaWidth.value, 0.1f)
        assertEquals(280f, gifSize.mediaHeight.value, 0.1f)
        assertEquals(472f, gifSize.rightPaneWidth.value, 0.1f)

        // 3:2 landscape photo: fits 45% width = 360dp, height = 240dp (<= 280dp), rightPane >= 280dp
        val photo32Size = computeExerciseDetailMediaSizeOrNull(800.dp, 296.dp, mediaAspectRatio = 1.5f)!!
        assertEquals(360f, photo32Size.mediaWidth.value, 0.1f)
        assertEquals(240f, photo32Size.mediaHeight.value, 0.1f)
        assertEquals(392f, photo32Size.rightPaneWidth.value, 0.1f)

        // 2:3 portrait photo: height-limited = 280dp, width = 186.67dp
        val photo23Size = computeExerciseDetailMediaSizeOrNull(800.dp, 296.dp, mediaAspectRatio = 2f / 3f)!!
        assertEquals(186.67f, photo23Size.mediaWidth.value, 0.5f)
        assertEquals(280f, photo23Size.mediaHeight.value, 0.1f)
    }

    @Test
    fun `asset bounds decoder reads real bundled webp dimensions and misses return null cleanly`() {
        val context = RuntimeEnvironment.getApplication()
        val measured = readAssetImageAspectRatioOrNull(context, "exercises/photoset/images/3_4_Sit-Up_0.webp")
        assertNotNull("Expected real bundled photoset asset to decode bounds", measured)
        assertTrue("Expected landscape or valid positive aspect, got $measured", measured!! > 1.0f)

        assertNull(readAssetImageAspectRatioOrNull(context, "exercises/photoset/images/nonexistent_missing_999.webp"))
    }

    @Test
    fun `K2 portrait and landscape photo-set renders non-square photo aspect caches ratio and keeps zero height jump while GIF stays square`() {
        val context = RuntimeEnvironment.getApplication()
        val expectedPhotoAspect = readAssetImageAspectRatioOrNull(
            context,
            "exercises/photoset/images/3_4_Sit-Up_0.webp"
        )!!
        val photoVm = createDetailViewModel("photoset:3_4_Sit-Up")
        val gifVm = createDetailViewModel("gifset:0007")

        var activeVm by mutableStateOf(photoVm)
        var boxWidth by mutableStateOf(320.dp)
        var boxHeight by mutableStateOf(800.dp)
        var fontScaleState by mutableStateOf(1.0f)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                        ExerciseDetailScreen(
                            viewModel = activeVm,
                            onNavigateBack = {},
                            ioDispatcher = Dispatchers.Unconfined
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            photoVm.uiState.value is ExerciseDetailUiState.Success
        }
        composeRule.waitForIdle()

        // 1. Portrait 320x800: PHOTOS fits full width (320 - 32 = 288dp) and height = width / expectedPhotoAspect
        val portraitMedia = composeRule.onNodeWithTag("exercise_detail_media")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val portraitW = (portraitMedia.right - portraitMedia.left).value
        val portraitH = (portraitMedia.bottom - portraitMedia.top).value
        assertEquals(288f, portraitW, 2.0f)
        assertEquals(expectedPhotoAspect, portraitW / portraitH, 0.04f)
        assertTrue("Expected landscape photo height < width in portrait", portraitH < portraitW - 20f)

        // Verify in-memory cache was populated so reopening uses exact aspect immediately
        assertEquals(
            expectedPhotoAspect,
            ExerciseMediaAspectCache.get("exercises/photoset/images/3_4_Sit-Up_0.webp")!!,
            0.0001f
        )

        // Advance time > 1.5s to step across start -> end photo loop: box size stays identical (zero height jump)
        composeRule.mainClock.advanceTimeBy(1600L)
        composeRule.waitForIdle()
        val afterSwapMedia = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
        assertEquals(portraitH, (afterSwapMedia.bottom - afterSwapMedia.top).value, 0.5f)
        assertEquals(portraitW, (afterSwapMedia.right - afterSwapMedia.left).value, 0.5f)

        // 2. Landscape 800x360 and 915x412 (fontScale 2.0): PHOTOS fits two-pane left pane without cropping or bars
        listOf(
            Triple(800.dp, 360.dp, 1.0f),
            Triple(915.dp, 412.dp, 2.0f)
        ).forEach { (w, h, fs) ->
            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
            }
            composeRule.waitForIdle()
            val landscapeMedia = composeRule.onNodeWithTag("exercise_detail_media")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val mw = (landscapeMedia.right - landscapeMedia.left).value
            val mh = (landscapeMedia.bottom - landscapeMedia.top).value
            val leftPane = composeRule.onNodeWithTag("exercise_detail_left_pane")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertEquals(expectedPhotoAspect, mw / mh, 0.04f)
            assertTrue(landscapeMedia.left >= leftPane.left - 1.dp)
            assertTrue(landscapeMedia.right <= leftPane.right + 1.dp)
            assertTrue(landscapeMedia.top >= leftPane.top - 1.dp)
            assertTrue(landscapeMedia.bottom <= leftPane.bottom + 1.dp)
        }

        // 3. Switch to GIF exercise: stays 1:1 square in both landscape and portrait
        composeRule.runOnIdle {
            activeVm = gifVm
            boxWidth = 800.dp
            boxHeight = 360.dp
            fontScaleState = 1.0f
        }
        composeRule.waitUntil(3_000L) {
            gifVm.uiState.value is ExerciseDetailUiState.Success
        }
        composeRule.waitForIdle()

        val landscapeGif = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
        assertEquals(
            (landscapeGif.right - landscapeGif.left).value,
            (landscapeGif.bottom - landscapeGif.top).value,
            1.5f
        )

        composeRule.runOnIdle {
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        val portraitGif = composeRule.onNodeWithTag("exercise_detail_media").getUnclippedBoundsInRoot()
        assertEquals(
            (portraitGif.right - portraitGif.left).value,
            (portraitGif.bottom - portraitGif.top).value,
            1.5f
        )
    }

    @Test
    fun `K2 uncached photo shows 3 to 2 placeholder before IO finishes and cached aspect applies synchronously on reopen`() {
        ExerciseMediaAspectCache.clear()
        val pendingIo = kotlinx.coroutines.test.StandardTestDispatcher()
        val vm = createDetailViewModel("photoset:3_4_Sit-Up")

        var mountCount by mutableStateOf(0)
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(320.dp).height(800.dp)) {
                    androidx.compose.runtime.key(mountCount) {
                        ExerciseDetailScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            ioDispatcher = pendingIo
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value is ExerciseDetailUiState.Success
        }
        composeRule.waitForIdle()

        // Before IO dispatcher advances, uncached photo uses exact 3:2 placeholder (288dp x 192dp)
        val placeholderMedia = composeRule.onNodeWithTag("exercise_detail_media")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pw = (placeholderMedia.right - placeholderMedia.left).value
        val ph = (placeholderMedia.bottom - placeholderMedia.top).value
        assertEquals(288f, pw, 2.0f)
        assertEquals(PHOTO_PLACEHOLDER_ASPECT_RATIO, pw / ph, 0.04f)

        // Seed distinct cached aspect (e.g. 4:3 = 1.333f) and simulate re-opening the exercise
        val assetPath = "exercises/photoset/images/3_4_Sit-Up_0.webp"
        ExerciseMediaAspectCache.put(assetPath, 4f / 3f)
        composeRule.runOnIdle { mountCount++ }
        composeRule.waitForIdle()

        // Even before pendingIo advances, cached aspect (4:3) applies on frame 0 with zero jump
        val cachedMedia = composeRule.onNodeWithTag("exercise_detail_media")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val cw = (cachedMedia.right - cachedMedia.left).value
        val ch = (cachedMedia.bottom - cachedMedia.top).value
        assertEquals(288f, cw, 2.0f)
        assertEquals(4f / 3f, cw / ch, 0.04f)
    }
}
