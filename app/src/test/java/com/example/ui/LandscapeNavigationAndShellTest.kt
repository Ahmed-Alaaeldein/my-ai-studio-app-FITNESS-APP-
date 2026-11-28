package com.example.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class LandscapeNavigationAndShellTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `isLandscapeCompactWindow enforces height under 480dp and width at least 480dp`() {
        assertFalse(isLandscapeCompactWindow(maxWidth = 320.dp, maxHeight = 800.dp))
        assertFalse(isLandscapeCompactWindow(maxWidth = 420.dp, maxHeight = 360.dp))
        assertFalse(isLandscapeCompactWindow(maxWidth = 479.dp, maxHeight = 479.dp))
        assertTrue(isLandscapeCompactWindow(maxWidth = 480.dp, maxHeight = 360.dp))
        assertTrue(isLandscapeCompactWindow(maxWidth = 800.dp, maxHeight = 360.dp))
        assertFalse(isLandscapeCompactWindow(maxWidth = 800.dp, maxHeight = 480.dp))
        assertTrue(isLandscapeCompactWindow(maxWidth = 915.dp, maxHeight = 412.dp))
    }

    @Test
    fun `MainShell renders NavigationRail matrix across compact landscape widths fontScales and themes`() {
        val configs = listOf(
            Triple(800.dp, 360.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.DARK)),
            Triple(915.dp, 412.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(915.dp, 412.dp, Pair(2.0f, ThemeMode.DARK))
        )

        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)
        var fontScaleState by mutableStateOf(1.0f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val snackbarHostState = remember { SnackbarHostState() }
                    Box(
                        modifier = Modifier
                            .width(boxWidth)
                            .height(boxHeight)
                            .testTag("shell_root_box")
                    ) {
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
                                composable(Screen.Diary.route) { Text("DiaryBody", modifier = Modifier.testTag("body_diary")) }
                                composable(Screen.Foods.route) { Text("FoodsBody", modifier = Modifier.testTag("body_foods")) }
                                composable(Screen.Workouts.route) { Text("WorkoutsBody", modifier = Modifier.testTag("body_workouts")) }
                                composable(Screen.Progress.route) { Text("ProgressBody", modifier = Modifier.testTag("body_progress")) }
                            }
                        }
                    }
                }
            }
        }

        configs.forEach { (w, h, style) ->
            val (fs, theme) = style
            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
                themeState = theme
            }
            composeRule.waitForIdle()

            assertEquals(1, composeRule.onAllNodesWithTag("landscape_navigation_rail").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)

            val railNode = composeRule.onNodeWithTag("landscape_navigation_rail").assertIsDisplayed().fetchSemanticsNode()
            assertFalse(
                "Rail must not be vertically scrollable in $w x $h fontScale=$fs",
                SemanticsActions.ScrollBy in railNode.config
            )

            val rootBounds = composeRule.onNodeWithTag("shell_root_box").fetchSemanticsNode().boundsInRoot
            val minTargetPx = with(Density(composeRule.density.density, fs)) { 48.dp.toPx() }
            val orderedTags = listOf("rail_add_button", "tab_diary", "tab_foods", "tab_workouts", "tab_progress")
            val boundsList = orderedTags.map { tag ->
                assertEquals("Expected exactly 1 node for $tag", 1, composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size)
                val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
                val rect = node.boundsInRoot
                assertTrue(
                    "$tag width=${rect.width} height=${rect.height} must be >= $minTargetPx px ($w x $h, fs=$fs)",
                    rect.width >= minTargetPx - 0.5f && rect.height >= minTargetPx - 0.5f
                )
                assertTrue(
                    "$tag bounds=$rect must fit inside rootBounds=$rootBounds ($w x $h, fs=$fs)",
                    rect.left >= rootBounds.left - 0.5f &&
                        rect.right <= rootBounds.right + 0.5f &&
                        rect.top >= rootBounds.top - 0.5f &&
                        rect.bottom <= rootBounds.bottom + 0.5f
                )
                tag to rect
            }

            for (i in 0 until boundsList.lastIndex) {
                val (upperTag, upperRect) = boundsList[i]
                val (lowerTag, lowerRect) = boundsList[i + 1]
                assertTrue(
                    "Expected $upperTag bottom (${upperRect.bottom}) <= $lowerTag top (${lowerRect.top}) in $w x $h, fs=$fs",
                    upperRect.bottom <= lowerRect.top + 0.5f
                )
            }
        }
    }

    @Test
    fun `MainNavigationRail shows labels at 915x412 fontScale 1_0 and switches single-pass to icon-only with semantics at 800x360 fontScale 2_0`() {
        var boxWidth by mutableStateOf(915.dp)
        var boxHeight by mutableStateOf(412.dp)
        var fontScaleState by mutableStateOf(1.0f)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                        MainNavigationRail(
                            navController = navController,
                            currentDestination = backStackEntry?.destination,
                            navBackStackEntry = backStackEntry,
                            workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                            onQuickAddClick = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 915x412 @ 1.0x: all 4 labels are rendered
        listOf("Diary", "Foods", "Workouts", "Progress").forEach { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }

        // Switch to 800x360 @ 2.0x -> too short/narrow for labeled items -> icon-only with preserved semantics
        composeRule.runOnIdle {
            boxWidth = 800.dp
            boxHeight = 360.dp
            fontScaleState = 2.0f
        }
        composeRule.waitForIdle()

        listOf("Diary", "Foods", "Workouts", "Progress").forEach { label ->
            assertEquals(
                "Label '$label' should be suppressed in icon-only mode at 800x360 fontScale 2.0",
                0,
                composeRule.onAllNodesWithText(label).fetchSemanticsNodes().size
            )
        }

        val expectedDescriptions = mapOf(
            "tab_diary" to "Diary",
            "tab_foods" to "Foods",
            "tab_workouts" to "Workouts",
            "tab_progress" to "Progress"
        )
        expectedDescriptions.forEach { (tag, expectedDesc) ->
            val nodes = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
            assertEquals("Expected single $tag node without probe duplicates", 1, nodes.size)
            val descriptions = nodes.first().config[SemanticsProperties.ContentDescription]
            assertTrue(
                "Expected semantic contentDescription '$expectedDesc' on $tag in icon-only mode, got $descriptions",
                expectedDesc in descriptions
            )
        }
    }

    @Test
    fun `MainShell keeps bottom bar on portrait 320x800 and narrow split-screen 420x360 and hides chrome when requested`() {
        var boxWidth by mutableStateOf(320.dp)
        var boxHeight by mutableStateOf(800.dp)
        var hideChrome by mutableStateOf(false)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val snackbarHostState = remember { SnackbarHostState() }
                Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                    MainShell(
                        navController = navController,
                        currentDestination = backStackEntry?.destination,
                        navBackStackEntry = backStackEntry,
                        workoutsTabModeProvider = { WorkoutsTabMode.LIBRARY },
                        hideNavChrome = hideChrome,
                        snackbarHostState = snackbarHostState,
                        onQuickAddClick = {}
                    ) { navModifier ->
                        Box(modifier = navModifier.fillMaxSize())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Portrait
        assertEquals(1, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("landscape_navigation_rail").fetchSemanticsNodes().size)

        // Short narrow split-screen (< 480dp wide) keeps bottom bar
        composeRule.runOnIdle {
            boxWidth = 420.dp
            boxHeight = 360.dp
        }
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("landscape_navigation_rail").fetchSemanticsNodes().size)

        // Wide short compact hides chrome when hideNavChrome = true
        composeRule.runOnIdle {
            boxWidth = 800.dp
            boxHeight = 360.dp
            hideChrome = true
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("landscape_navigation_rail").fetchSemanticsNodes().size)
    }

    @Test
    fun `MainShell single NavHost preserves active route and rememberSaveable state across portrait-landscape resize`() {
        var boxWidth by mutableStateOf(320.dp)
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
                            modifier = navModifier
                        ) {
                            composable(Screen.Diary.route) { Text("Diary", modifier = Modifier.testTag("dest_diary")) }
                            composable(Screen.Foods.route) {
                                var savedCounter by rememberSaveable { mutableStateOf(0) }
                                Button(
                                    onClick = { savedCounter++ },
                                    modifier = Modifier.testTag("foods_counter_button")
                                ) {
                                    Text("count=$savedCounter", modifier = Modifier.testTag("foods_counter_text"))
                                }
                            }
                            composable(Screen.Workouts.route) { Text("Workouts", modifier = Modifier.testTag("dest_workouts")) }
                            composable(Screen.Progress.route) { Text("Progress", modifier = Modifier.testTag("dest_progress")) }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Navigate to Foods in portrait and mutate rememberSaveable state
        composeRule.onNodeWithTag("tab_foods").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_counter_button").performClick()
        composeRule.onNodeWithTag("foods_counter_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_counter_text", useUnmergedTree = true).assertTextEquals("count=2")

        // Resize to landscape compact -> rail appears, same route & rememberSaveable preserved
        composeRule.runOnIdle {
            boxWidth = 800.dp
            boxHeight = 360.dp
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("landscape_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("foods_counter_text", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("count=2")
        assertEquals(Screen.Foods.route, navController.currentBackStackEntry?.destination?.route)

        // Tap rail tab_workouts and resize back to portrait -> Workouts stays active
        composeRule.onNodeWithTag("tab_workouts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dest_workouts").assertIsDisplayed()

        composeRule.runOnIdle {
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom_navigation_container").assertIsDisplayed()
        composeRule.onNodeWithTag("dest_workouts").assertIsDisplayed()
        assertEquals(Screen.Workouts.route, navController.currentBackStackEntry?.destination?.route)
    }

    @Test
    fun `MainShell consumes window insets only in landscape compact branch leaving portrait branch untouched`() {
        var boxWidth: Dp by mutableStateOf(800.dp)
        var boxHeight: Dp by mutableStateOf(360.dp)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                val navController = rememberNavController()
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
                        Box(
                            modifier = navModifier
                                .fillMaxSize()
                                .testTag("main_shell_nav_root")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                                    .testTag("nested_safe_drawing_top_box")
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Dispatch synthetic status-bar top inset of 40px to decorView
        val topInsetPx = 40
        composeRule.runOnUiThread {
            val compat = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, topInsetPx, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(composeRule.activity.window.decorView, compat)
        }
        composeRule.waitForIdle()

        // In landscape compact: MainShell consumed innerPadding, so nested top inset box has 0 extra top offset
        val landscapeNavRootTop = composeRule.onNodeWithTag("main_shell_nav_root").fetchSemanticsNode().boundsInRoot.top
        val landscapeNestedTop = composeRule.onNodeWithTag("nested_safe_drawing_top_box").fetchSemanticsNode().boundsInRoot.top
        assertEquals(landscapeNavRootTop, landscapeNestedTop, 1f)

        // In portrait: consumeWindowInsets is NOT applied (portrait untouched per A1), so nested box shifts down by topInsetPx
        composeRule.runOnIdle {
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val compat = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, topInsetPx, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(composeRule.activity.window.decorView, compat)
        }
        composeRule.waitForIdle()

        val portraitNavRootTop = composeRule.onNodeWithTag("main_shell_nav_root").fetchSemanticsNode().boundsInRoot.top
        val portraitNestedTop = composeRule.onNodeWithTag("nested_safe_drawing_top_box").fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Expected portrait branch to leave nested top inset unconsumed (nested=$portraitNestedTop > navRoot=$portraitNavRootTop)",
            portraitNestedTop >= portraitNavRootTop + topInsetPx - 2f
        )
    }
}
