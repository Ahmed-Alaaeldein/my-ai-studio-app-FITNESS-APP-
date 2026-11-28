package com.example.muscle3d.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.CameraTarget
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.GlbParseError
import com.example.muscle3d.domain.GlbParser
import com.example.muscle3d.domain.Muscle3dError
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dPanMath
import com.example.muscle3d.domain.PanHalfExtents
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.settings.ui.LicensesScreen
import com.example.settings.ui.SettingsScreen
import com.example.settings.ui.SettingsViewModel
import com.example.ui.theme.DarkMuscle3dBackground
import com.example.ui.theme.LightMuscle3dBackground
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Muscle3dLabViewModelAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeViewportFactory : Muscle3dViewportFactory {
        var createdCount = 0
        var disposedCount = 0
        var latestState: Muscle3dViewportState? = null
        var latestCallbacks: Muscle3dViewportCallbacks? = null

        var yawRad: Double = 0.0
        var pitchRad: Double = 0.12
        var distance: Double = 2.7
        var cameraTarget: CameraTarget = Muscle3dPanMath.reset()
        var resetCount: Int = 0
        private var lastResetTrigger: Int = 0

        fun simulateSimultaneousPinchAndPan(
            scaleFactor: Double,
            deltaScreenX: Double,
            deltaScreenY: Double,
            viewportHeightPx: Double = 1000.0,
            extents: PanHalfExtents = PanHalfExtents(0.5, 1.0, 0.4)
        ) {
            distance = (distance / scaleFactor).coerceIn(1.15, 6.5)
            cameraTarget = Muscle3dPanMath.applyScreenPan(
                currentTarget = cameraTarget,
                deltaScreenX = deltaScreenX,
                deltaScreenY = deltaScreenY,
                yawRad = yawRad,
                pitchRad = pitchRad,
                cameraDistance = distance,
                viewportHeightPx = viewportHeightPx,
                modelHalfExtents = extents
            )
            publishDebug(downCount = 2, moveCount = 5, upCount = 0, lastPointerCount = 2)
        }

        fun publishDebug(
            downCount: Int = 0,
            moveCount: Int = 0,
            upCount: Int = 0,
            lastPointerCount: Int = 0
        ) {
            latestCallbacks?.onGestureDebugUpdated(
                Muscle3dGestureDebugState(
                    downCount = downCount,
                    moveCount = moveCount,
                    upCount = upCount,
                    lastPointerCount = lastPointerCount,
                    yawDeg = Math.toDegrees(yawRad),
                    pitchDeg = Math.toDegrees(pitchRad),
                    distance = distance,
                    panX = cameraTarget.x,
                    panY = cameraTarget.y,
                    resetCount = resetCount
                )
            )
        }

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            latestState = state
            latestCallbacks = callbacks

            if (state.resetCameraTrigger != lastResetTrigger) {
                lastResetTrigger = state.resetCameraTrigger
                yawRad = 0.0
                pitchRad = 0.12
                distance = 2.7
                cameraTarget = Muscle3dPanMath.reset()
                resetCount++
                publishDebug(downCount = 2, moveCount = 5, upCount = 2, lastPointerCount = 1)
            }

            DisposableEffect(Unit) {
                createdCount++
                onDispose {
                    disposedCount++
                }
            }

            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("fake_3d_viewport")
            ) {
                Text(text = state.meshes.size.toString())
            }
        }
    }

    private fun buildSyntheticGlb(json: String): ByteArray {
        val raw = json.toByteArray(StandardCharsets.UTF_8)
        val paddedLen = ((raw.size + 3) / 4) * 4
        val padded = ByteArray(paddedLen) { idx -> if (idx < raw.size) raw[idx] else 0x20.toByte() }
        val total = GlbParser.HEADER_BYTES + GlbParser.CHUNK_HEADER_BYTES + paddedLen
        return ByteBuffer.allocate(total)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(GlbParser.GLB_MAGIC)
            .putInt(GlbParser.GLB_VERSION_2)
            .putInt(total)
            .putInt(paddedLen)
            .putInt(GlbParser.CHUNK_TYPE_JSON)
            .put(padded)
            .array()
    }

    private fun validMuscleGlb(): ByteArray = buildSyntheticGlb(
        """
        {
          "asset": { "version": "2.0" },
          "extensionsUsed": ["KHR_materials_unlit"],
          "accessors": [{ "count": 9 }, { "count": 6 }],
          "meshes": [
            { "primitives": [{ "attributes": { "POSITION": 0 } }] },
            { "primitives": [{ "attributes": { "POSITION": 1 } }] }
          ],
          "nodes": [
            { "name": "Pectoralis_Major_Left", "mesh": 0 },
            { "name": "Biceps_Brachii_Long_Head_Right", "mesh": 1 }
          ]
        }
        """.trimIndent()
    )

    private fun sidedMuscleGlb(): ByteArray = buildSyntheticGlb(
        """
        {
          "asset": { "version": "2.0" },
          "accessors": [{ "count": 3 }],
          "meshes": [
            { "primitives": [{ "attributes": { "POSITION": 0 } }] }
          ],
          "nodes": [
            { "name": "Long head of biceps brachii.l", "mesh": 0 },
            { "name": "Long head of biceps brachii.r", "mesh": 0 },
            { "name": "Deltoid.l", "mesh": 0 },
            { "name": "Diaphragm", "mesh": 0 }
          ]
        }
        """.trimIndent()
    )

    private fun dracoCompressedGlb(): ByteArray = buildSyntheticGlb(
        """
        {
          "asset": { "version": "2.0" },
          "extensionsRequired": ["KHR_draco_mesh_compression"],
          "extensionsUsed": ["KHR_draco_mesh_compression", "KHR_materials_unlit"]
        }
        """.trimIndent()
    )

    private fun fakeSource(result: GlbAssetLoadResult): GlbAssetSource = object : GlbAssetSource {
        override val assetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH
        override suspend fun readGlbBytes(): GlbAssetLoadResult = result
    }

    @Test
    fun `Check B - missing local GLB renders typed error screen without crashing using real AssetManager`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val missingPath = "models/nonexistent_missing_test.glb"
        val realSource = AssetManagerGlbAssetSource(context, missingPath)
        val viewModel = Muscle3dLabViewModel(
            assetSource = realSource,
            memorySnapshotProvider = { 10_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 100L }
        )
        val fakeViewport = FakeViewportFactory()

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Muscle3dLabScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_error_state").fetchSemanticsNodes().isNotEmpty()
        }

        val state = viewModel.uiState.value
        assertTrue("Expected Error state, got $state", state is Muscle3dLabUiState.Error)
        assertEquals(
            Muscle3dError.ModelFileMissing(missingPath),
            (state as Muscle3dLabUiState.Error).error
        )
        assertEquals("Fake viewport must not mount when model is missing", 0, fakeViewport.createdCount)

        composeRule.onNodeWithTag("muscle_3d_error_title").assertIsDisplayed()
        composeRule.onNodeWithText("3D model file not found").assertIsDisplayed()
        composeRule.onNodeWithText(missingPath, substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_3d_retry_button").assertIsDisplayed()
    }

    @Test
    fun `Check B & Condition 3 - Draco compressed GLB shows typed InvalidGlbModel error with extension list`() {
        val viewModel = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Found(dracoCompressedGlb())),
            memorySnapshotProvider = { 10_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 50L }
        )
        val fakeViewport = FakeViewportFactory()

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Muscle3dLabScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_error_state").fetchSemanticsNodes().isNotEmpty()
        }

        val state = viewModel.uiState.value as Muscle3dLabUiState.Error
        assertTrue(state.error is Muscle3dError.InvalidGlbModel)
        val parseErr = (state.error as Muscle3dError.InvalidGlbModel).parseError
        assertTrue(parseErr is GlbParseError.UnsupportedCompression)

        composeRule.onNodeWithTag("muscle_3d_error_title").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_3d_error_body")
            .assertIsDisplayed()
            .assertTextContains("KHR_draco_mesh_compression", substring = true)
        composeRule.onNodeWithTag("muscle_3d_error_extensions_required")
            .assertIsDisplayed()
            .assertTextContains("KHR_draco_mesh_compression", substring = true)
        composeRule.onNodeWithTag("muscle_3d_error_extensions_used")
            .assertIsDisplayed()
            .assertTextContains("KHR_materials_unlit", substring = true)
    }

    @Test
    fun `Condition 2 & 4 - fake viewport receives theme tokens, picking updates selection, and lifecycle tears down cleanly across 10 cycles`() {
        var nowMs = 1_000L
        var memBytes = 20_000_000L
        val viewModel = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Found(validMuscleGlb())),
            memorySnapshotProvider = {
                val value = memBytes
                memBytes += 2_097_152L // +2.0 MB
                value
            },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = {
                val value = nowMs
                nowMs += 45L
                value
            }
        )
        val fakeViewport = FakeViewportFactory()
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var showLab by mutableStateOf(true)
        var lightBg = 0
        var darkBg = 0
        var lightPrimary = 0
        var darkPrimary = 0

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = themeMode) {
                if (themeMode == ThemeMode.LIGHT) {
                    lightBg = LightMuscle3dBackground.toArgb()
                    lightPrimary = MaterialTheme.colorScheme.primary.toArgb()
                } else {
                    darkBg = DarkMuscle3dBackground.toArgb()
                    darkPrimary = MaterialTheme.colorScheme.primary.toArgb()
                }
                if (showLab) {
                    Muscle3dLabScreen(
                        viewModel = viewModel,
                        onNavigateBack = {},
                        viewportFactory = fakeViewport
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("fake_3d_viewport").fetchSemanticsNodes().isNotEmpty()
        }

        // Verify Light theme tokens passed into viewport
        assertEquals(lightBg, fakeViewport.latestState?.backgroundColorArgb)
        assertEquals(lightPrimary, fakeViewport.latestState?.highlightColorArgb)
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("selection_controls")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_toggle_isolate").assertIsNotEnabled()

        // Simulate 3D picking callback + frame metrics from fake viewport
        composeRule.runOnIdle {
            fakeViewport.latestCallbacks?.onMeshPicked(0)
            fakeViewport.latestCallbacks?.onFrameTimeAverageUpdated(16.6)
        }
        composeRule.waitForIdle()

        assertEquals(0, fakeViewport.latestState?.selectedNodeIndex)
        composeRule.onNodeWithTag("muscle_3d_toggle_isolate").assertIsEnabled()
        composeRule.onNodeWithTag("muscle_3d_selected_name")
            .assertIsDisplayed()
            .assertTextContains("Selected: Pectoralis_Major_Left")

        // Isolate selected -> only node 0 visible in viewport state
        composeRule.onNodeWithTag("muscle_3d_toggle_isolate").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(0), fakeViewport.latestState?.visibleNodeIndices)

        // Show all -> both nodes visible
        composeRule.onNodeWithTag("muscle_3d_action_show_all").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(0, 1), fakeViewport.latestState?.visibleNodeIndices)

        // Scroll back to metrics and verify 120-frame average text
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("gesture_and_metrics")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_metrics_line")
            .assertIsDisplayed()
            .assertTextContains("16.6 ms", substring = true)

        // Switch to Dark theme -> viewport background updates from theme tokens
        composeRule.runOnIdle { themeMode = ThemeMode.DARK }
        composeRule.waitForIdle()
        assertNotEquals(lightBg, darkBg)
        assertEquals(darkBg, fakeViewport.latestState?.backgroundColorArgb)
        assertEquals(darkPrimary, fakeViewport.latestState?.highlightColorArgb)

        // 10 enter/leave composition cycles -> balanced create/dispose with zero lingering instances
        // (1 cycle is already active; leave once + 9 more enter/leave cycles = 10 total)
        composeRule.runOnIdle { showLab = false }
        composeRule.waitForIdle()
        repeat(9) {
            composeRule.runOnIdle { showLab = true }
            composeRule.waitForIdle()
            composeRule.runOnIdle { showLab = false }
            composeRule.waitForIdle()
        }
        assertEquals(10, fakeViewport.createdCount)
        assertEquals(10, fakeViewport.disposedCount)
    }

    @Test
    fun `Check B & H - debug line shows live counters and pan survives applyState until reset trigger`() {
        val viewModel = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Found(sidedMuscleGlb())),
            memorySnapshotProvider = { 12_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 20L }
        )
        val fakeViewport = FakeViewportFactory()
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = themeMode) {
                Muscle3dLabScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_debug_line").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("muscle_3d_debug_line")
            .assertIsDisplayed()
            .assertTextContains("Touch D:0 M:0 U:0 P:0", substring = true)
            .assertTextContains("Pan:0.00,0.00", substring = true)
            .assertTextContains("Resets:0", substring = true)

        // Simultaneous pinch zoom + two-finger pan updates distance, pan target, and live debug line
        composeRule.runOnIdle {
            fakeViewport.simulateSimultaneousPinchAndPan(
                scaleFactor = 1.5,
                deltaScreenX = 80.0,
                deltaScreenY = 60.0
            )
        }
        composeRule.waitForIdle()

        val pannedTarget = fakeViewport.cameraTarget
        val zoomedDistance = fakeViewport.distance
        assertTrue("Expected non-zero panX after two-finger drag, got $pannedTarget", pannedTarget.x < 0.0)
        assertTrue("Expected non-zero panY after two-finger drag, got $pannedTarget", pannedTarget.y > 0.0)
        assertTrue("Expected zoomed-in distance < 2.7, got $zoomedDistance", zoomedDistance < 2.7)

        composeRule.onNodeWithTag("muscle_3d_debug_line")
            .assertTextContains("Touch D:2 M:5 U:0 P:2", substring = true)
            .assertTextContains("Dist:1.80", substring = true)
            .assertTextContains("Resets:0", substring = true)

        // Unrelated state updates (mesh selection, search, theme toggle) MUST NOT reset pan or zoom
        composeRule.runOnIdle {
            viewModel.onMeshListItemClick(0)
            viewModel.onSearchQueryChange("biceps")
            themeMode = ThemeMode.DARK
        }
        composeRule.waitForIdle()
        assertEquals(pannedTarget, fakeViewport.cameraTarget)
        assertEquals(zoomedDistance, fakeViewport.distance, 1e-9)

        // Reset camera button increments resetCameraTrigger -> resets pan + zoom and increments resetCount
        composeRule.onNodeWithTag("muscle_3d_reset_camera_button").performClick()
        composeRule.waitForIdle()

        assertEquals(CameraTarget(0.0, 0.0, 0.0), fakeViewport.cameraTarget)
        assertEquals(2.7, fakeViewport.distance, 1e-9)
        assertEquals(1, fakeViewport.resetCount)
        composeRule.onNodeWithTag("muscle_3d_debug_line")
            .assertTextContains("Pan:0.00,0.00", substring = true)
            .assertTextContains("Resets:1", substring = true)
    }

    @Test
    fun `Check C - mesh search, side filter, and shown-of-total counter filter and select meshes`() {
        val viewModel = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Found(sidedMuscleGlb())),
            memorySnapshotProvider = { 12_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 20L }
        )
        val fakeViewport = FakeViewportFactory()

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Muscle3dLabScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    viewportFactory = fakeViewport
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_count_header")
            .assertIsDisplayed()
            .assertTextContains("4 of 4 meshes")

        // Search "biceps" -> 2 of 4
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_search").performTextInput("biceps")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_count_header").assertTextContains("2 of 4 meshes")

        // Side filter Left (.l) -> 1 of 4, tap that filtered mesh -> selected updates
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_side_left").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_count_header").assertTextContains("1 of 4 meshes")

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_item_0").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("selection_controls")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_selected_name")
            .assertTextContains("Selected: Long head of biceps brachii.l")

        // Clear search + reset side filter to All -> back to 4 of 4
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_search_clear").performClick()
        composeRule.onNodeWithTag("muscle_3d_side_all").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_count_header").assertTextContains("4 of 4 meshes")

        // Non-matching query -> 0 of 4 + empty state text
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_search").performTextInput("no_such_muscle_999")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_no_matches")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_no_matches").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_count_header").assertTextContains("0 of 4 meshes")
    }

    private fun verifyLabLayoutAt(fontScale: Float, themeMode: ThemeMode) {
        val readyVm = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Found(validMuscleGlb())),
            memorySnapshotProvider = { 16_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 25L }
        )
        val missingVm = Muscle3dLabViewModel(
            assetSource = fakeSource(GlbAssetLoadResult.Missing(AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH)),
            memorySnapshotProvider = { 16_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 25L }
        )
        val fakeViewport = FakeViewportFactory()
        var showErrorMode by mutableStateOf(false)
        var stateKey by mutableIntStateOf(0)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        key(stateKey) {
                            Muscle3dLabScreen(
                                viewModel = if (showErrorMode) missingVm else readyVm,
                                onNavigateBack = {},
                                viewportFactory = fakeViewport
                            )
                        }
                    }
                }
            }
        }

        // State 1: Ready screen with metrics, controls, and mesh list at 320dp
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_ready_list").fetchSemanticsNodes().isNotEmpty()
        }

        val maxRightDp = 321.dp

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("gesture_and_metrics")
        composeRule.waitForIdle()
        for (tag in listOf("muscle_3d_metrics_line", "muscle_3d_debug_line")) {
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag clipped at $fontScale/$themeMode: $bounds", bounds.right <= maxRightDp)
            assertTrue("$tag clipped left at $fontScale/$themeMode: $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag empty height: $bounds", bounds.bottom > bounds.top)
        }

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("selection_controls")
        composeRule.waitForIdle()
        for (tag in listOf(
            "muscle_3d_selected_name",
            "muscle_3d_toggle_isolate",
            "muscle_3d_toggle_hide",
            "muscle_3d_action_show_all"
        )) {
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag clipped right at $fontScale/$themeMode: $bounds", bounds.right <= maxRightDp)
            assertTrue("$tag clipped left at $fontScale/$themeMode: $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag collapsed height: $bounds", bounds.bottom > bounds.top)
        }

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
        composeRule.waitForIdle()
        for (tag in listOf(
            "muscle_3d_mesh_search",
            "muscle_3d_side_all",
            "muscle_3d_side_left",
            "muscle_3d_side_right"
        )) {
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag clipped right at $fontScale/$themeMode: $bounds", bounds.right <= maxRightDp)
            assertTrue("$tag clipped left at $fontScale/$themeMode: $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag collapsed height: $bounds", bounds.bottom > bounds.top)
        }

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_list_header")
        composeRule.waitForIdle()
        val countHeaderBounds = composeRule.onNodeWithTag("muscle_3d_mesh_count_header").getUnclippedBoundsInRoot()
        assertTrue("Count header clipped at $fontScale/$themeMode: $countHeaderBounds", countHeaderBounds.right <= maxRightDp)
        assertTrue("Count header collapsed height: $countHeaderBounds", countHeaderBounds.bottom > countHeaderBounds.top)

        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey(0)
        composeRule.waitForIdle()
        val row0Bounds = composeRule.onNodeWithTag("muscle_3d_mesh_item_0").getUnclippedBoundsInRoot()
        assertTrue("Mesh row 0 clipped at $fontScale/$themeMode: $row0Bounds", row0Bounds.right <= maxRightDp)
        assertTrue("Mesh row 0 touch target < 48dp: $row0Bounds", (row0Bounds.bottom - row0Bounds.top) >= 47.dp)

        // State 2: Missing-file error screen at 320dp
        composeRule.runOnIdle {
            showErrorMode = true
            stateKey++
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("muscle_3d_error_state").fetchSemanticsNodes().isNotEmpty()
        }

        for (tag in listOf("muscle_3d_error_title", "muscle_3d_error_body", "muscle_3d_retry_button")) {
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag clipped at $fontScale/$themeMode: $bounds", bounds.right <= maxRightDp)
            assertTrue("$tag collapsed height: $bounds", bounds.bottom > bounds.top)
        }
    }

    @Test
    fun `Check D 1_0x Light - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(1.0f, ThemeMode.LIGHT)

    @Test
    fun `Check D 1_0x Dark - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(1.0f, ThemeMode.DARK)

    @Test
    fun `Check D 1_3x Light - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(1.3f, ThemeMode.LIGHT)

    @Test
    fun `Check D 1_3x Dark - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(1.3f, ThemeMode.DARK)

    @Test
    fun `Check D 2_0x Light - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(2.0f, ThemeMode.LIGHT)

    @Test
    fun `Check D 2_0x Dark - 3D lab ready and missing error states render unclipped at 320dp`() =
        verifyLabLayoutAt(2.0f, ThemeMode.DARK)

    @Test
    fun `Check G - Settings navigates to 3D lab and Licenses shows Z-Anatomy CC BY-SA 4_0 card without organui`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settingsVm = SettingsViewModel(DefaultAppSettings(context))
        var labNavigated = false
        var showLicenses by mutableStateOf(false)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                if (!showLicenses) {
                    SettingsScreen(
                        viewModel = settingsVm,
                        onNavigateBack = {},
                        onNavigateToProfile = {},
                        onNavigateToTargets = {},
                        onNavigateToLicenses = {},
                        onNavigateToMuscle3dLab = { labNavigated = true }
                    )
                } else {
                    LicensesScreen(onNavigateBack = {})
                }
            }
        }

        composeRule.onNodeWithTag("settings_row_muscle_3d_lab")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue("Expected Settings row to invoke onNavigateToMuscle3dLab", labNavigated)

        composeRule.runOnIdle { showLicenses = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("license_card_muscles_3d")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Z-Anatomy (MuscularSystem30)").assertIsDisplayed()
        composeRule.onNodeWithTag("license_text_muscles_3d")
            .assertIsDisplayed()
            .assertTextContains(
                "3D muscle model: Z-Anatomy (z-anatomy.com), file MuscularSystem30, licensed CC BY-SA 4.0, derived from BodyParts3D (CC BY-SA 2.1 Japan). Modified for this app: non-muscle parts removed, simplified, recoloured. Shared under the same licence if redistributed."
            )
        composeRule.onNodeWithText("organui", substring = true).assertDoesNotExist()
    }
}
