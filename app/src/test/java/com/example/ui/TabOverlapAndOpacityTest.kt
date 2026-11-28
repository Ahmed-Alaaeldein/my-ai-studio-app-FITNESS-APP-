package com.example.ui

import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.muscle3d.ui.ResumedOnly3dViewportHost
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.settings.ui.TabSwitchDiagnosticsTracker
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabOverlapAndOpacityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    @After
    fun tearDown() {
        TabSwitchDiagnosticsTracker.resetForTesting()
    }

    @Test
    fun `TabSwitchWrapper renders fully opaque background over red layer with recording ON and OFF in Light and Dark themes`() {
        var themeModeState by mutableStateOf(ThemeMode.LIGHT)
        var capturedBackgroundArgb = 0

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = themeModeState) {
                capturedBackgroundArgb = MaterialTheme.colorScheme.background.toArgb()
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .background(Color.Red)
                        .testTag("opacity_harness_root")
                ) {
                    TabSwitchWrapper(tabName = "Diary") {
                        // Intentionally transparent child content (simulates transparent screen root)
                        Box(modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }

        val configs = listOf(
            false to ThemeMode.LIGHT,
            true to ThemeMode.LIGHT,
            false to ThemeMode.DARK,
            true to ThemeMode.DARK
        )

        val redArgb = Color.Red.toArgb()

        configs.forEach { (recordingEnabled, themeMode) ->
            composeRule.runOnIdle {
                TabSwitchDiagnosticsTracker.setEnabled(recordingEnabled)
                if (recordingEnabled) {
                    TabSwitchDiagnosticsTracker.onTabTap("Foods", "Diary")
                }
                themeModeState = themeMode
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("tab_destination_container_diary").assertIsDisplayed()

            val rootBounds = composeRule.onNodeWithTag("opacity_harness_root")
                .fetchSemanticsNode()
                .boundsInRoot
            val decorView = composeRule.activity.window.decorView
            val fullBitmap = android.graphics.Bitmap.createBitmap(
                decorView.width.coerceAtLeast(1),
                decorView.height.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            composeRule.runOnIdle {
                decorView.draw(Canvas(fullBitmap))
            }

            val left = rootBounds.left.toInt().coerceIn(0, fullBitmap.width - 1)
            val top = rootBounds.top.toInt().coerceIn(0, fullBitmap.height - 1)
            val right = rootBounds.right.toInt().coerceIn(left + 1, fullBitmap.width)
            val bottom = rootBounds.bottom.toInt().coerceIn(top + 1, fullBitmap.height)
            val sampleW = right - left
            val sampleH = bottom - top
            assertTrue("Sampled harness region must have positive size", sampleW > 10 && sampleH > 10)

            val pixels = IntArray(sampleW * sampleH)
            fullBitmap.getPixels(pixels, 0, sampleW, left, top, sampleW, sampleH)

            val redPixelCount = pixels.count { it == redArgb }
            assertEquals(
                "Expected 0 red bleed-through pixels (recording=$recordingEnabled, theme=$themeMode), found $redPixelCount",
                0,
                redPixelCount
            )
            val centerPixel = fullBitmap.getPixel(left + sampleW / 2, top + sampleH / 2)
            assertEquals(
                "Expected opaque background color #${Integer.toHexString(capturedBackgroundArgb)} (recording=$recordingEnabled, theme=$themeMode)",
                capturedBackgroundArgb,
                centerPixel
            )
        }
    }

    @Test
    fun `TabSwitchWrapper keeps identical container tag and composes child once regardless of recording state`() {
        var offCount = 0
        var onCount = 0
        var useRecording by mutableStateOf(false)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(200.dp)) {
                    if (!useRecording) {
                        TabSwitchWrapper(tabName = "Foods") {
                            offCount++
                            Text("Foods OFF")
                        }
                    } else {
                        TabSwitchWrapper(tabName = "Progress") {
                            onCount++
                            Text("Progress ON")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_destination_container_foods").assertIsDisplayed()
        assertEquals(1, offCount)

        composeRule.runOnIdle {
            TabSwitchDiagnosticsTracker.setEnabled(true)
            TabSwitchDiagnosticsTracker.onTabTap("Foods", "Progress")
            useRecording = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_destination_container_progress").assertIsDisplayed()
        assertEquals(1, onCount)
    }

    @Test
    fun `MainShell navigation flow across four tabs preserves exact NavHost size in portrait and rail layouts`() {
        var boxWidth by mutableStateOf(360.dp)
        var boxHeight by mutableStateOf(800.dp)
        lateinit var navController: NavHostController

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val snackbarHostState = remember { SnackbarHostState() }
                Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                    MainShell(
                        navController = navController,
                        currentDestination = backStackEntry?.destination,
                        navBackStackEntry = backStackEntry,
                        workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                        hideNavChrome = false,
                        snackbarHostState = snackbarHostState,
                        onQuickAddClick = {}
                    ) { navModifier ->
                        NavHost(
                            navController = navController,
                            startDestination = Screen.Diary.route,
                            modifier = navModifier.testTag("main_nav_host")
                        ) {
                            composable(Screen.Diary.route) {
                                TabSwitchWrapper(tabName = "Diary") {
                                    Text("DiaryBody", modifier = Modifier.testTag("stub_diary_body"))
                                }
                            }
                            composable(Screen.Foods.route) {
                                TabSwitchWrapper(tabName = "Foods") {
                                    Text("FoodsBody", modifier = Modifier.testTag("stub_foods_body"))
                                }
                            }
                            composable(Screen.Workouts.route) {
                                TabSwitchWrapper(tabName = "Workouts") {
                                    Text("WorkoutsBody", modifier = Modifier.testTag("stub_workouts_body"))
                                }
                            }
                            composable(Screen.Progress.route) {
                                TabSwitchWrapper(tabName = "Progress") {
                                    Text("ProgressBody", modifier = Modifier.testTag("stub_progress_body"))
                                }
                            }
                        }
                    }
                }
            }
        }

        val tabs = listOf(
            Triple("tab_diary", "tab_destination_container_diary", "stub_diary_body"),
            Triple("tab_foods", "tab_destination_container_foods", "stub_foods_body"),
            Triple("tab_workouts", "tab_destination_container_workouts", "stub_workouts_body"),
            Triple("tab_progress", "tab_destination_container_progress", "stub_progress_body")
        )

        val layouts = listOf(
            "portrait_360x800" to (360.dp to 800.dp),
            "rail_800x360" to (800.dp to 360.dp)
        )

        layouts.forEach { (layoutLabel, sizePair) ->
            composeRule.runOnIdle {
                boxWidth = sizePair.first
                boxHeight = sizePair.second
            }
            composeRule.waitForIdle()

            tabs.forEach { (tabTag, containerTag, bodyTag) ->
                composeRule.onNodeWithTag(tabTag).performClick()
                composeRule.waitForIdle()

                composeRule.onNodeWithTag(bodyTag).assertIsDisplayed()
                val navHostBounds = composeRule.onNodeWithTag("main_nav_host").fetchSemanticsNode().boundsInRoot
                val containerBounds = composeRule.onNodeWithTag(containerTag)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot

                assertEquals(
                    "$layoutLabel $containerTag width must equal NavHost width",
                    navHostBounds.width,
                    containerBounds.width,
                    1f
                )
                assertEquals(
                    "$layoutLabel $containerTag height must equal NavHost height",
                    navHostBounds.height,
                    containerBounds.height,
                    1f
                )
                assertEquals("$layoutLabel $containerTag left alignment", navHostBounds.left, containerBounds.left, 1f)
                assertEquals("$layoutLabel $containerTag top alignment", navHostBounds.top, containerBounds.top, 1f)
            }
        }
    }

    @Test
    fun `TabSwitchWrapper preserves 9F1 ResumedOnly3dViewportHost lifecycle on tab switch`() {
        val activeSessions = AtomicInteger(0)
        val totalCreated = AtomicInteger(0)
        val totalDisposed = AtomicInteger(0)

        val fakeViewportFactory = Muscle3dViewportFactory { _, _, mod ->
            DisposableEffect(Unit) {
                activeSessions.incrementAndGet()
                totalCreated.incrementAndGet()
                onDispose {
                    activeSessions.decrementAndGet()
                    totalDisposed.incrementAndGet()
                }
            }
            Box(
                modifier = mod
                    .fillMaxSize()
                    .testTag("fake_3d_viewport_node")
            )
        }

        val dummyState = Muscle3dViewportState(
            glbPayload = null,
            meshes = emptyList<GlbMeshNode>(),
            selectedNodeIndex = null,
            visibleNodeIndices = emptySet(),
            backgroundColorArgb = 0xFF101010.toInt(),
            highlightColorArgb = 0xFFFF0000.toInt(),
            resetCameraTrigger = 0
        )
        val dummyCallbacks = object : Muscle3dViewportCallbacks {
            override fun onMeshPicked(nodeIndex: Int) {}
            override fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double) {}
            override fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long) {}
            override fun onRendererError() {}
        }

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val snackbarHostState = remember { SnackbarHostState() }
                Box(modifier = Modifier.width(360.dp).height(800.dp)) {
                    MainShell(
                        navController = navController,
                        currentDestination = backStackEntry?.destination,
                        navBackStackEntry = backStackEntry,
                        workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                        hideNavChrome = false,
                        snackbarHostState = snackbarHostState,
                        onQuickAddClick = {}
                    ) { navModifier ->
                        NavHost(
                            navController = navController,
                            startDestination = Screen.Diary.route,
                            modifier = navModifier
                        ) {
                            composable(Screen.Diary.route) {
                                TabSwitchWrapper(tabName = "Diary") {
                                    Text("DiaryTab", modifier = Modifier.testTag("lifecycle_diary"))
                                }
                            }
                            composable(Screen.Workouts.route) {
                                TabSwitchWrapper(tabName = "Workouts") {
                                    ResumedOnly3dViewportHost(
                                        viewportFactory = fakeViewportFactory,
                                        state = dummyState,
                                        callbacks = dummyCallbacks,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, activeSessions.get())

        // Switch to Workouts -> 3D viewport mounts once RESUMED
        composeRule.onNodeWithTag("tab_workouts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_3d_viewport_node").assertIsDisplayed()
        assertEquals(1, activeSessions.get())
        assertEquals(1, totalCreated.get())
        assertEquals(0, totalDisposed.get())

        // Switch back to Diary -> Workouts pauses/unmounts 3D viewport
        composeRule.onNodeWithTag("tab_diary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lifecycle_diary").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fake_3d_viewport_node").fetchSemanticsNodes().size)
        assertEquals(0, activeSessions.get())
        assertEquals(1, totalDisposed.get())

        // Switch back to Workouts -> remounts cleanly
        composeRule.onNodeWithTag("tab_workouts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_3d_viewport_node").assertIsDisplayed()
        assertEquals(1, activeSessions.get())
        assertEquals(2, totalCreated.get())
    }
}
