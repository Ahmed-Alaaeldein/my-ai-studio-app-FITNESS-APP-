package com.example.workouts.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.example.muscle3d.domain.AssetManagerMeshMapSource
import com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMapTest
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseRowChipLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var exerciseDb: ExerciseDatabase
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings

    private val shortKey = "SRC1:bench_short"
    private val longKey = "SRC1:cardio_long"

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        WorkoutsViewModel.hasImportedInProcess = true
        appSettings = DefaultAppSettings(context)
        appSettings.setMuscleMapDisplayMode(MuscleMapDisplayMode.MODE_3D)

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
                seedExercises()
            }
        }
    }

    @After
    fun tearDown() {
        exerciseDb.close()
        Dispatchers.resetMain()
    }

    private suspend fun seedExercises() {
        val dao = exerciseDb.exerciseDao()
        dao.insertPackMeta(
            ExercisePackMetaEntity("SRC1", 1, "Source 1", "GIF", "media", "src1")
        )
        dao.insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = shortKey,
                    source = "SRC1",
                    sourceId = "bench_short",
                    name = "Bench Press",
                    nameSearch = "bench press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = "beginner",
                    bodyPart = "chest",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[]",
                    mediaType = "GIF"
                ),
                ExerciseRecordEntity(
                    key = longKey,
                    source = "SRC1",
                    sourceId = "cardio_long",
                    name = "Rowing Ergometer",
                    nameSearch = "rowing ergometer",
                    equipment = "leverage machine",
                    equipmentRaw = "leverage machine",
                    category = "cardio",
                    level = "beginner",
                    bodyPart = "cardio",
                    force = "pull",
                    mechanic = "compound",
                    instructions = "[]",
                    mediaType = "GIF"
                )
            )
        )
        dao.insertMuscles(
            listOf(
                ExerciseMuscleEntity(shortKey, "chest", "PRIMARY"),
                ExerciseMuscleEntity(longKey, "cardiovascular system", "PRIMARY")
            )
        )
    }

    private fun createViewModel(): WorkoutsViewModel {
        val context = RuntimeEnvironment.getApplication()
        val glbBytes = Muscle3dMeshMapTest.buildSyntheticGlb(listOf("Long head of biceps brachii.l"))
        val glbSource = object : GlbAssetSource {
            override val assetPath: String = "models/muscles_male.glb"
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        return WorkoutsViewModel(
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            glbAssetSource = glbSource,
            meshMapProvider = CachedMuscle3dMeshMapProvider(
                source = AssetManagerMeshMapSource(context),
                ioDispatcher = Dispatchers.Unconfined
            ),
            ioDispatcher = Dispatchers.Unconfined,
            muscleInfoProvider = object : MuscleInfoProvider {
                override suspend fun getMuscleInfo(): MuscleInfoResult =
                    MuscleInfoResult.Success(MuscleInfoMap(1, "test", emptyMap()))
            }
        )
    }

    private fun assertFitsRowCard(key: String, contextLabel: String) {
        val cardBounds = composeRule.onNodeWithTag("exercise_row_$key")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val muscleBounds = composeRule.onNodeWithTag("exercise_row_muscle_$key", useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val equipBounds = composeRule.onNodeWithTag("exercise_row_equipment_$key", useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue("$contextLabel muscle right (${muscleBounds.right}) exceeds card right (${cardBounds.right})", muscleBounds.right <= cardBounds.right + 1f)
        assertTrue("$contextLabel equip right (${equipBounds.right}) exceeds card right (${cardBounds.right})", equipBounds.right <= cardBounds.right + 1f)
        assertTrue("$contextLabel muscle left (${muscleBounds.left}) outside card left (${cardBounds.left})", muscleBounds.left >= cardBounds.left - 1f)
        assertTrue("$contextLabel equip left (${equipBounds.left}) outside card left (${cardBounds.left})", equipBounds.left >= cardBounds.left - 1f)
    }

    @Test
    fun `portrait 360x800 short chips share line at 1_0x while Cardiovascular System plus Leverage Machine wraps left-aligned at 1_3x and 2_0x`() {
        val vm = createViewModel()
        val fakeViewport = Muscle3dViewportFactory { _, _, mod -> Box(mod) }
        var fontScaleState by mutableStateOf(1.0f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    Box(modifier = Modifier.width(360.dp).height(800.dp)) {
                        WorkoutsScreen(
                            viewModel = vm,
                            onExerciseClick = {},
                            viewportFactory = fakeViewport
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.exercises.size == 2
        }
        composeRule.waitForIdle()

        // Check short label pair shares single row at 1.0f Light
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(shortKey)
        composeRule.waitForIdle()
        assertFitsRowCard(shortKey, "portrait_short_1.0f")
        val shortMuscle = composeRule.onNodeWithTag("exercise_row_muscle_$shortKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val shortEquip = composeRule.onNodeWithTag("exercise_row_equipment_$shortKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Short muscle+equipment should stay on one line at 1.0f", shortEquip.left > shortMuscle.right)
        assertTrue("Short pair vertical alignment", abs(shortEquip.top - shortMuscle.top) <= 4f)

        // Check Cardiovascular System + Leverage Machine at 1.3f (Dark) and 2.0f (Light) wraps cleanly onto line 2 left-aligned
        listOf(1.3f to ThemeMode.DARK, 2.0f to ThemeMode.LIGHT).forEach { (fs, theme) ->
            composeRule.runOnIdle {
                fontScaleState = fs
                themeState = theme
            }
            composeRule.waitForIdle()

            composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(longKey)
            composeRule.waitForIdle()
            assertFitsRowCard(longKey, "portrait_long_${fs}_$theme")

            val longMuscle = composeRule.onNodeWithTag("exercise_row_muscle_$longKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val longEquip = composeRule.onNodeWithTag("exercise_row_equipment_$longKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Long equipment should wrap below muscle at portrait fs=$fs (equip.top=${longEquip.top}, muscle.bottom=${longMuscle.bottom})",
                longEquip.top >= longMuscle.bottom - 1f
            )
            assertEquals(
                "Wrapped equipment must align left under muscle at portrait fs=$fs",
                longMuscle.left,
                longEquip.left,
                2f
            )
        }
    }

    @Test
    fun `landscape right pane 800x360 and 915x412 and pick mode wrap long chips cleanly across fontScale 1_0 1_3 2_0 in Light and Dark`() {
        val vm = createViewModel()
        val fakeViewport = Muscle3dViewportFactory { _, _, mod -> Box(mod) }
        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)
        var fontScaleState by mutableStateOf(1.3f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)
        var pickDateState by mutableStateOf<Long?>(null)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                        WorkoutsScreen(
                            viewModel = vm,
                            pickDate = pickDateState,
                            onExerciseClick = {},
                            onExercisePicked = { _, _ -> },
                            viewportFactory = fakeViewport
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(3_000L) {
            vm.uiState.value.muscle3dBundleState is Muscle3dBundleState.Ready &&
                vm.uiState.value.exercises.size == 2
        }
        composeRule.waitForIdle()

        val matrix = listOf(
            listOf(720.dp, 360.dp, 1.3f, ThemeMode.LIGHT, null, true),   // 800dp landscape with 80dp rail
            listOf(800.dp, 360.dp, 1.3f, ThemeMode.LIGHT, null, false),  // fits or wraps cleanly inside right pane
            listOf(800.dp, 360.dp, 2.0f, ThemeMode.DARK, null, true),
            listOf(915.dp, 412.dp, 1.3f, ThemeMode.DARK, null, false),
            listOf(915.dp, 412.dp, 2.0f, ThemeMode.LIGHT, null, true),
            listOf(800.dp, 360.dp, 2.0f, ThemeMode.LIGHT, 20000L, true),
            listOf(360.dp, 800.dp, 1.3f, ThemeMode.DARK, 20000L, true)
        )

        matrix.forEach { entry ->
            val w = entry[0] as androidx.compose.ui.unit.Dp
            val h = entry[1] as androidx.compose.ui.unit.Dp
            val fs = entry[2] as Float
            val theme = entry[3] as ThemeMode
            val pick = entry[4] as Long?
            val requireWrap = entry[5] as Boolean

            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
                themeState = theme
                pickDateState = pick
            }
            composeRule.waitForIdle()

            if (w >= 480.dp && h < 480.dp) {
                composeRule.onNodeWithTag("workouts_library_right_list").performScrollToKey(longKey)
            } else {
                composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(longKey)
            }
            composeRule.waitForIdle()

            val label = "${w}x${h}_fs${fs}_${theme}_pick=${pick != null}"
            assertFitsRowCard(longKey, label)

            val longMuscle = composeRule.onNodeWithTag("exercise_row_muscle_$longKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val longEquip = composeRule.onNodeWithTag("exercise_row_equipment_$longKey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val wrapped = longEquip.top >= longMuscle.bottom - 1f
            if (requireWrap) {
                assertTrue(
                    "$label equipment should wrap cleanly onto second line (equip.top=${longEquip.top}, muscle.bottom=${longMuscle.bottom})",
                    wrapped
                )
            }
            if (wrapped) {
                assertEquals("$label wrapped equipment left alignment", longMuscle.left, longEquip.left, 2f)
            } else {
                assertTrue("$label same-line equipment must not overlap muscle", longEquip.left >= longMuscle.right)
                assertTrue("$label same-line vertical alignment", abs(longEquip.top - longMuscle.top) <= 4f)
            }
        }
    }
}
