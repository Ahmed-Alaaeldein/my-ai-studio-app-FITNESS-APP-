package com.example.workouts.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.GlbMetadata
import com.example.muscle3d.domain.Muscle3dBundleState
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.MuscleInfoEntry
import com.example.muscle3d.ui.Muscle3dViewportFactory
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.ThemeMode
import com.example.settings.ui.LicensesScreen
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.components.MuscleInfoCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MuscleInfoUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val latissimusDorsiEntry = MuscleInfoEntry(
        name = "Latissimus dorsi muscle",
        origin = "Spinous processes of vertebrae T7-L5, thoracolumbar fascia, iliac crest, inferior 3 or 4 ribs, and inferior angle of scapula",
        insertion = "Floor of intertubercular sulcus of humerus",
        action = "Extends, adducts, and medially rotates the arm; draws shoulder downward and backward"
    )

    private fun setMountedContent(
        fontScale: Float = 1.0f,
        themeMode: ThemeMode = ThemeMode.LIGHT,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        content()
                    }
                }
            }
        }
    }

    @Test
    fun `C8 - MuscleInfoCard 320dp at fontScale 2_0 in Light mode with longest entry renders without clipping and wraps`() {
        verifyLongestEntryMatrix(fontScale = 2.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `C8 - MuscleInfoCard 320dp at fontScale 2_0 in Dark mode with longest entry renders without clipping and wraps`() {
        verifyLongestEntryMatrix(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyLongestEntryMatrix(fontScale: Float, themeMode: ThemeMode) {
        var expanded by mutableStateOf(true)

        setMountedContent(fontScale = fontScale, themeMode = themeMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                MuscleInfoCard(
                    info = latissimusDorsiEntry,
                    isExpanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        composeRule.waitForIdle()

        // 1. Check card bounds
        val cardBounds = composeRule.onNodeWithTag("muscle_info_card").getUnclippedBoundsInRoot()
        assertTrue("Card left clipped at $fontScale/$themeMode: $cardBounds", cardBounds.left >= (-1).dp)
        assertTrue("Card right clipped at $fontScale/$themeMode: $cardBounds", cardBounds.right <= 321.dp)
        assertTrue("Card height must not be collapsed: $cardBounds", cardBounds.bottom > cardBounds.top)

        // 2. Check header touch target >= 48 dp
        val headerBounds = composeRule.onNodeWithTag("muscle_info_header").getUnclippedBoundsInRoot()
        val headerHeight = headerBounds.bottom - headerBounds.top
        assertTrue("Header min height must be >= 48dp, got $headerHeight", headerHeight >= 48.dp)
        assertTrue("Header right clipped at $fontScale/$themeMode: $headerBounds", headerBounds.right <= 321.dp)

        // 3. Check title text is displayed and wraps (inside clickable header -> useUnmergedTree = true)
        composeRule.onNodeWithTag("muscle_info_name", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Latissimus dorsi muscle")

        // 4. Check details container & field contents
        composeRule.onNodeWithTag("muscle_info_body")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_info_origin_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(latissimusDorsiEntry.origin)
        composeRule.onNodeWithTag("muscle_info_insertion_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(latissimusDorsiEntry.insertion)
        composeRule.onNodeWithTag("muscle_info_action_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(latissimusDorsiEntry.action)
        composeRule.onNodeWithTag("muscle_info_disclaimer")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("General anatomy information, not medical advice.")
    }

    @Test
    fun `C2 and C3 - header click toggles expand and collapse and keeps state across muscle changes`() {
        var activeMuscle by mutableStateOf(latissimusDorsiEntry)
        var isExpanded by mutableStateOf(false)

        setMountedContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                MuscleInfoCard(
                    info = activeMuscle,
                    isExpanded = isExpanded,
                    onToggleExpanded = { isExpanded = !isExpanded },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Initially collapsed: details not displayed
        composeRule.onNodeWithTag("muscle_info_body").assertDoesNotExist()

        // Click header -> expands
        val headerNode = composeRule.onNodeWithTag("muscle_info_header")
        headerNode.assertHasClickAction()
        headerNode.performClick()
        composeRule.waitForIdle()

        assertTrue("isExpanded should now be true", isExpanded)
        composeRule.onNodeWithTag("muscle_info_body").assertIsDisplayed()

        // Condition C2: User taps a different muscle; isExpanded is NOT reset to collapsed
        val bicepsEntry = MuscleInfoEntry(
            name = "Biceps brachii",
            origin = "Scapula",
            insertion = "Radius",
            action = "Flexes elbow"
        )
        activeMuscle = bicepsEntry
        composeRule.waitForIdle()

        assertTrue("Expanded state must be preserved across muscle changes", isExpanded)
        composeRule.onNodeWithTag("muscle_info_body").assertIsDisplayed()
        composeRule.onNodeWithTag("muscle_info_name", useUnmergedTree = true).assertTextContains("Biceps brachii")
        composeRule.onNodeWithTag("muscle_info_origin_text").assertTextContains("Scapula")

        // Click header again -> collapses
        headerNode.performClick()
        composeRule.waitForIdle()

        assertTrue("isExpanded should now be false", !isExpanded)
        composeRule.onNodeWithTag("muscle_info_body").assertDoesNotExist()
    }

    @Test
    fun `C8 - Workouts 3D viewport height and position remain constant when info card appears and expands`() {
        val fakeMeshMap = Muscle3dMeshMap(
            version = 1,
            model = "test",
            source = "test",
            note = "test",
            regionToMeshes = mapOf(MuscleRegion.UPPER_BACK to listOf("Latissimus dorsi muscle.l")),
            meshToRegion = mapOf("Latissimus dorsi muscle.l" to MuscleRegion.UPPER_BACK),
            unmappedNames = emptyList()
        )
        val fakeBundleReady = Muscle3dBundleState.Ready(
            metadata = GlbMetadata(
                meshNodes = listOf(
                    GlbMeshNode(
                        nodeIndex = 0,
                        meshIndex = 0,
                        rawName = "Latissimus dorsi muscle.l",
                        triangleCount = 100
                    )
                ),
                meshCount = 1,
                triangleCount = 100,
                extensionsRequired = emptyList(),
                extensionsUsed = emptyList()
            ),
            meshMap = fakeMeshMap,
            glbAssetPath = "test.glb"
        )
        val fakeViewportFactory = Muscle3dViewportFactory { _, _, mod ->
            Box(modifier = mod.testTag("fake_3d_canvas"))
        }

        var currentUiState by mutableStateOf(
            WorkoutsUiState(
                muscleMapDisplayMode = MuscleMapDisplayMode.MODE_3D,
                muscle3dBundleState = fakeBundleReady,
                selectedRegion = null,
                tappedMuscleInfo = null
            )
        )

        lateinit var capturedScrollState: androidx.compose.foundation.ScrollState
        setMountedContent(fontScale = 2.0f, themeMode = ThemeMode.LIGHT) {
            val scrollState = rememberScrollState()
            capturedScrollState = scrollState
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                MuscleMapSection(
                    uiState = currentUiState,
                    figureHeight = 260.dp,
                    viewportHeight3d = 280.dp,
                    viewportFactory = fakeViewportFactory,
                    onRegionSelected = {},
                    onClearRegion = {},
                    onToggleSide = {},
                    onDisplayModeSelected = {},
                    on3dMeshPicked = {},
                    on3dRendererError = {},
                    onToggle3dLayerPeel = {},
                    on3dToggleIsolate = {},
                    on3dToggleHide = {},
                    on3dShowAll = {},
                    onToggleIncludeSecondary = {},
                    onToggleCollapse = {}
                )
            }
        }

        composeRule.waitForIdle()

        // 1. Baseline bounds of real Workouts 3D viewport container
        val baselineBounds = composeRule.onNodeWithTag("workouts_muscle_3d_container").getUnclippedBoundsInRoot()
        val baselineHeight = baselineBounds.bottom - baselineBounds.top
        assertEquals(280.dp, baselineHeight)

        // 2. Tapped muscle appears -> card renders collapsed below viewport
        currentUiState = currentUiState.copy(
            selectedRegion = MuscleRegion.UPPER_BACK,
            tappedMuscleInfo = latissimusDorsiEntry
        )
        composeRule.waitForIdle()

        val boundsWhenCardAppears = composeRule.onNodeWithTag("workouts_muscle_3d_container").getUnclippedBoundsInRoot()
        val heightWhenCardAppears = boundsWhenCardAppears.bottom - boundsWhenCardAppears.top
        assertEquals("Viewport top must remain unchanged when card appears", baselineBounds.top, boundsWhenCardAppears.top)
        assertEquals("Viewport height must remain unchanged when card appears", baselineHeight, heightWhenCardAppears)

        // 3. Expand the MuscleInfoCard with the longest entry
        composeRule.onNodeWithTag("muscle_info_header").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("muscle_info_body").performScrollTo().assertIsDisplayed()

        val boundsWhenCardExpands = composeRule.onNodeWithTag("workouts_muscle_3d_container").getUnclippedBoundsInRoot()
        val heightWhenCardExpands = boundsWhenCardExpands.bottom - boundsWhenCardExpands.top
        val scrollOffsetDp = with(composeRule.density) { capturedScrollState.value.toDp() }
        val layoutTopWhenCardExpands = boundsWhenCardExpands.top + scrollOffsetDp
        assertTrue(
            "Viewport layout top must remain unchanged when card expands (baseline=${baselineBounds.top}, actual=$layoutTopWhenCardExpands, scroll=$scrollOffsetDp)",
            kotlin.math.abs((baselineBounds.top - layoutTopWhenCardExpands).value) < 1f
        )
        assertEquals("Viewport height must remain unchanged when card expands", baselineHeight, heightWhenCardExpands)
    }

    @Test
    fun `LicensesScreen contains muscle descriptions attribution line`() {
        composeRule.setContent {
            WorkoutFitnessTheme {
                LicensesScreen(onNavigateBack = {})
            }
        }

        composeRule.onNodeWithTag("license_card_muscles_3d")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("Muscle descriptions were written for this app from standard anatomy references.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `null MuscleInfoEntry renders nothing and shows no disclaimer or error`() {
        setMountedContent {
            MuscleInfoCard(
                info = null,
                isExpanded = true,
                onToggleExpanded = {},
                modifier = Modifier.fillMaxWidth()
            )
        }

        composeRule.onNodeWithTag("muscle_info_card").assertDoesNotExist()
        composeRule.onNodeWithTag("muscle_info_disclaimer").assertDoesNotExist()
    }
}
