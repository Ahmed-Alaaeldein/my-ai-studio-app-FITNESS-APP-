package com.example.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.GlbAssetLoadResult
import com.example.muscle3d.domain.GlbAssetSource
import com.example.muscle3d.domain.GlbParser
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.domain.MuscleInfoMap
import com.example.muscle3d.domain.MuscleInfoProvider
import com.example.muscle3d.domain.MuscleInfoResult
import com.example.muscle3d.ui.Muscle3dLabScreen
import com.example.muscle3d.ui.Muscle3dLabUiState
import com.example.muscle3d.ui.Muscle3dLabViewModel
import com.example.muscle3d.ui.Muscle3dViewportCallbacks
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.muscle3d.ui.Muscle3dViewportState
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class LandscapeMuscle3dLabTwoPaneTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class DragConsumingFakeLabViewport : Muscle3dViewportFactory {
        var latestCallbacks: Muscle3dViewportCallbacks? = null
        var dragEventsConsumed: Int = 0

        @Composable
        override fun Render(
            state: Muscle3dViewportState,
            callbacks: Muscle3dViewportCallbacks,
            modifier: Modifier
        ) {
            latestCallbacks = callbacks
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { change ->
                                    if (change.position != change.previousPosition) {
                                        dragEventsConsumed++
                                    }
                                    change.consume()
                                }
                                if (event.changes.all { !it.pressed }) break
                            }
                        }
                    }
                    .testTag("fake_lab_3d_viewport")
            )
        }
    }

    private fun buildSyntheticGlb(nodeCount: Int = 10): ByteArray {
        val names = listOf(
            "Pectoralis major.l",
            "Pectoralis major.r",
            "Long head of biceps brachii.l",
            "Long head of biceps brachii.r",
            "Deltoid.l",
            "Deltoid.r",
            "Rectus abdominis.l",
            "Rectus abdominis.r",
            "External oblique.l",
            "External oblique.r"
        ).take(nodeCount)
        val nodesJson = names.joinToString(",") { """{ "name": "$it", "mesh": 0 }""" }
        val json = """
            {
              "asset": { "version": "2.0" },
              "extensionsUsed": ["KHR_materials_unlit"],
              "accessors": [{ "count": 9 }],
              "meshes": [{ "primitives": [{ "attributes": { "POSITION": 0 } }] }],
              "nodes": [$nodesJson]
            }
        """.trimIndent()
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

    private fun createViewModel(glbBytes: ByteArray): Muscle3dLabViewModel {
        val source = object : GlbAssetSource {
            override val assetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH
            override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
        }
        val infoProvider = object : MuscleInfoProvider {
            override suspend fun getMuscleInfo(): MuscleInfoResult = MuscleInfoResult.Success(
                MuscleInfoMap(
                    version = 1,
                    note = "test",
                    muscles = mapOf(
                        "Pectoralis major" to MuscleInfoEntry(
                            name = "Pectoralis major",
                            origin = "Clavicle and sternum",
                            insertion = "Greater tubercle of humerus",
                            action = "Adducts and medially rotates arm"
                        )
                    )
                )
            )
        }
        return Muscle3dLabViewModel(
            assetSource = source,
            memorySnapshotProvider = { 16_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { 30L },
            isDebugBuild = false,
            muscleInfoProvider = infoProvider
        )
    }

    @Test
    fun `two-pane landscape matrix 800x360 and 915x412 removes 600dp cap, isolates viewport drag, scrolls list and expands MuscleInfoCard`() {
        val vm = createViewModel(buildSyntheticGlb(10))
        val fakeViewport = DragConsumingFakeLabViewport()

        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)
        var fontScaleState by mutableStateOf(1.0f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    Box(
                        modifier = Modifier
                            .width(boxWidth)
                            .height(boxHeight)
                            .testTag("lab_root_box")
                    ) {
                        Muscle3dLabScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            viewportFactory = fakeViewport
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            vm.uiState.value is Muscle3dLabUiState.Ready
        }
        composeRule.waitForIdle()

        val configs = listOf(
            Triple(800.dp, 360.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.DARK)),
            Triple(915.dp, 412.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(915.dp, 412.dp, Pair(2.0f, ThemeMode.LIGHT))
        )

        configs.forEach { (w, h, style) ->
            val (fs, theme) = style
            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
                themeState = theme
            }
            composeRule.waitForIdle()

            val density = Density(composeRule.density.density, fs)
            val rootBounds = composeRule.onNodeWithTag("lab_root_box").fetchSemanticsNode().boundsInRoot
            val leftPane = composeRule.onNodeWithTag("muscle_3d_left_pane").assertIsDisplayed().fetchSemanticsNode()
            val rightPane = composeRule.onNodeWithTag("muscle_3d_right_pane").assertIsDisplayed().fetchSemanticsNode()

            // Side-by-side layout using full landscape width past 600dp ScreenMaxWidth cap
            assertTrue(
                "Expected left right (${leftPane.boundsInRoot.right}) <= right left (${rightPane.boundsInRoot.left}) in $w x $h",
                leftPane.boundsInRoot.right <= rightPane.boundsInRoot.left + 1f
            )
            val rightPaneRightDp = with(density) { rightPane.boundsInRoot.right.toDp() }
            assertTrue(
                "Expected two-pane right pane to extend past 600dp cap ($rightPaneRightDp) in $w x $h",
                rightPaneRightDp > 600.dp
            )
            assertTrue(
                "Expected right pane inside root bounds in $w x $h",
                rightPane.boundsInRoot.right <= rootBounds.right + 1f && rightPane.boundsInRoot.bottom <= rootBounds.bottom + 1f
            )

            // Left pane has no scroll action and viewport card fills left pane height
            assertFalse(
                "Left pane must not be scrollable",
                SemanticsActions.ScrollBy in leftPane.config
            )
            val viewportBounds = composeRule.onNodeWithTag("muscle_3d_viewport_container").assertIsDisplayed().getUnclippedBoundsInRoot()
            val viewportHeight = viewportBounds.bottom - viewportBounds.top
            assertTrue(
                "Expected viewport height ($viewportHeight) to fill compact pane (> ${h - 96.dp}) at $w x $h",
                viewportHeight >= h - 96.dp
            )

            // Dragging inside 3D viewport does not scroll right LazyColumn
            val listBefore = composeRule.onNodeWithTag("muscle_3d_ready_list").fetchSemanticsNode()
            val scrollBefore = listBefore.config[SemanticsProperties.VerticalScrollAxisRange].value()
            val consumedBefore = fakeViewport.dragEventsConsumed
            composeRule.onNodeWithTag("fake_lab_3d_viewport").performTouchInput { swipeUp() }
            composeRule.waitForIdle()
            val listAfter = composeRule.onNodeWithTag("muscle_3d_ready_list").fetchSemanticsNode()
            val scrollAfter = listAfter.config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("Expected viewport drag events consumed", fakeViewport.dragEventsConsumed > consumedBefore)
            assertEquals("Right list scroll must stay unchanged on left viewport drag", scrollBefore, scrollAfter, 0.5f)

            // Right LazyColumn scrolls cleanly to the last mesh item
            composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey(9)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("muscle_3d_mesh_item_9").assertIsDisplayed()

            // Min 48dp touch targets on TopAppBar actions & key controls
            val minPx = with(density) { 48.dp.toPx() }
            composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("selection_controls")
            composeRule.waitForIdle()
            listOf(
                "muscle_3d_back_button",
                "muscle_3d_reset_camera_button",
                "muscle_3d_toggle_isolate",
                "muscle_3d_toggle_hide",
                "muscle_3d_action_show_all"
            ).forEach { tag ->
                val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(
                    "Expected $tag touchHeight >= $minPx in $w x $h fs=$fs",
                    node.touchBoundsInRoot.height >= minPx - 1f
                )
            }
            composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("mesh_search_and_filter")
            composeRule.waitForIdle()
            listOf("muscle_3d_side_all", "muscle_3d_side_left", "muscle_3d_side_right").forEach { tag ->
                val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(
                    "Expected $tag touchHeight >= $minPx in $w x $h fs=$fs",
                    node.touchBoundsInRoot.height >= minPx - 1f
                )
            }
            composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("gesture_and_metrics")
            composeRule.waitForIdle()
        }

        // Select mesh 0 -> MuscleInfoCard appears and expands inside right pane without clipping
        composeRule.runOnIdle { fakeViewport.latestCallbacks?.onMeshPicked(0) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey("selection_controls")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_info_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_info_body").assertIsDisplayed()
        val infoBounds = composeRule.onNodeWithTag("muscle_info_card").getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("muscle_3d_right_pane").getUnclippedBoundsInRoot()
        assertTrue("MuscleInfoCard must stay inside right pane width", infoBounds.right <= rightBounds.right + 1.dp)
    }

    @Test
    fun `narrow 500x360 falls back to single column 42-58 split and 320x800 portrait stays bounded`() {
        val vm = createViewModel(buildSyntheticGlb(8))
        val fakeViewport = DragConsumingFakeLabViewport()

        var boxWidth by mutableStateOf(500.dp)
        var boxHeight by mutableStateOf(360.dp)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(
                    modifier = Modifier
                        .width(boxWidth)
                        .height(boxHeight)
                ) {
                    Muscle3dLabScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        viewportFactory = fakeViewport
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            vm.uiState.value is Muscle3dLabUiState.Ready
        }
        composeRule.waitForIdle()

        // 500x360 narrow fallback -> single-column 42%/58%, no two-pane tags
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_left_pane").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_right_pane").fetchSemanticsNodes().size)
        val vpBounds = composeRule.onNodeWithTag("muscle_3d_viewport_container").assertIsDisplayed().getUnclippedBoundsInRoot()
        val vpHeight = vpBounds.bottom - vpBounds.top
        assertTrue("Expected single-column viewport height < 180dp on 360dp tall window, got $vpHeight", vpHeight < 180.dp)
        composeRule.onNodeWithTag("muscle_3d_ready_list").performScrollToKey(7)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_3d_mesh_item_7").assertIsDisplayed()

        // 320x800 portrait unchanged
        composeRule.runOnIdle {
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_left_pane").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("muscle_3d_right_pane").fetchSemanticsNodes().size)
        val listBounds = composeRule.onNodeWithTag("muscle_3d_ready_list").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Expected portrait list right <= 321dp, got ${listBounds.right}", listBounds.right <= 321.dp)
    }
}
