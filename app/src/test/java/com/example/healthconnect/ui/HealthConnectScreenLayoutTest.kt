package com.example.healthconnect.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.healthconnect.domain.HealthConnectMetric
import com.example.healthconnect.domain.HealthConnectTodayTotals
import com.example.healthconnect.domain.HealthConnectUiState
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.MainShell
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HealthConnectScreenLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()
    private val fixedInstant = Instant.parse("2026-03-08T18:30:00Z")
    private val fixedZone = ZoneId.of("UTC")

    private fun renderStateAndAssertTargets(
        width: Dp,
        height: Dp,
        fontScale: Float,
        state: HealthConnectUiState,
        requiredTags: List<String>,
        expectedTexts: List<String> = emptyList(),
        absentTags: List<String> = emptyList()
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = width, height = height)) {
                        HealthConnectScreenContent(
                            uiState = state,
                            onNavigateBack = {},
                            onConnectClick = {},
                            onInstallOrUpdateClick = {},
                            onOpenSettingsClick = {},
                            onRefreshClick = {},
                            zoneId = fixedZone
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val maxRight = width + 1.dp
        for (tag in listOf("health_connect_back_button") + requiredTags) {
            val node = composeRule.onNodeWithTag(tag)
                .performScrollTo()
                .assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$tag clipped right at ${width}x${height} ($fontScale): $bounds", bounds.right <= maxRight)
            assertTrue("$tag clipped left at ${width}x${height} ($fontScale): $bounds", bounds.left >= (-1).dp)
            if (tag.endsWith("_button")) {
                assertTrue(
                    "$tag touch height < 48dp at ${width}x${height} ($fontScale): $bounds",
                    (bounds.bottom - bounds.top) >= 47.dp
                )
            }
        }

        for (text in expectedTexts) {
            composeRule.onNodeWithText(text, substring = true)
                .performScrollTo()
                .assertIsDisplayed()
        }

        for (absent in absentTags) {
            assertEquals(
                "Expected $absent to be absent",
                0,
                composeRule.onAllNodesWithTag(absent).fetchSemanticsNodes().size
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 1 - State 1 NotAvailable at 320x800 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.NotAvailableOnDevice,
                requiredTags = listOf("health_connect_not_available_card", "health_connect_privacy_card"),
                expectedTexts = listOf(context.getString(R.string.health_connect_unavailable_title)),
                absentTags = listOf("health_connect_connect_button", "health_connect_loading_indicator")
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 2 - State 2 UpdateRequired at 320x800 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.UpdateRequired,
                requiredTags = listOf(
                    "health_connect_update_required_card",
                    "health_connect_install_update_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf(context.getString(R.string.health_connect_update_required_title))
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 3 - State 3 NeedsPermission at 320x800 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.NeedsPermission(isLoading = false),
                requiredTags = listOf(
                    "health_connect_needs_permission_card",
                    "health_connect_connect_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf(
                    context.getString(R.string.health_connect_rationale_title),
                    context.getString(R.string.health_connect_rationale_body)
                )
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 4 - State 4 PermissionDenied partial at 320x800 fontScale 2_0 names missing and offers settings`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(HealthConnectMetric.ACTIVE_CALORIES_BURNED),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_permission_denied_card",
                    "health_connect_missing_permissions_text",
                    "health_connect_connect_again_button",
                    "health_connect_open_settings_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf(context.getString(R.string.health_connect_permission_active_calories))
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 5 - State 5 LoadedWithData zero origins at 320x800 fontScale 2_0 hides sources caption`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.LoadedWithData(
                    totals = HealthConnectTodayTotals(
                        steps = 7521L,
                        activeCaloriesKcal = 348.2,
                        dataOrigins = emptyList(),
                        readTimestamp = fixedInstant
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_summary_card",
                    "health_connect_steps_value",
                    "health_connect_calories_value",
                    "health_connect_updated_at",
                    "health_connect_refresh_button",
                    "health_connect_open_settings_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf("7,521", "348 kcal", "18:30"),
                absentTags = listOf("health_connect_sources_caption", "health_connect_loading_indicator")
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 6 - State 6 NoDataToday at 320x800 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.NoDataToday(
                    readTimestamp = fixedInstant,
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_no_data_card",
                    "health_connect_refresh_button",
                    "health_connect_open_settings_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf(context.getString(R.string.health_connect_no_data_title))
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 7 - State 7 ReadError at 320x800 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.ReadError(isLoading = false),
                requiredTags = listOf(
                    "health_connect_error_card",
                    "health_connect_retry_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf(context.getString(R.string.health_connect_error_title))
            )
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 8 - State 4 PermissionDenied at 800x360 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 800.dp,
                height = 360.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(
                        HealthConnectMetric.STEPS,
                        HealthConnectMetric.ACTIVE_CALORIES_BURNED
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_permission_denied_card",
                    "health_connect_missing_permissions_text",
                    "health_connect_connect_again_button",
                    "health_connect_open_settings_button"
                ),
                expectedTexts = listOf(
                    context.getString(R.string.health_connect_permission_steps),
                    context.getString(R.string.health_connect_permission_active_calories)
                )
            )
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 9 - State 5 LoadedWithData three origins at 800x360 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 800.dp,
                height = 360.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.LoadedWithData(
                    totals = HealthConnectTodayTotals(
                        steps = 12345L,
                        activeCaloriesKcal = 620.4,
                        dataOrigins = listOf("com.source.alpha", "com.source.beta", "com.source.gamma"),
                        readTimestamp = fixedInstant
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_summary_card",
                    "health_connect_sources_caption",
                    "health_connect_refresh_button",
                    "health_connect_open_settings_button"
                ),
                expectedTexts = listOf("com.source.alpha, com.source.beta, com.source.gamma")
            )
        }
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun `case 10 - State 4 PermissionDenied at 915x412 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 915.dp,
                height = 412.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(
                        HealthConnectMetric.STEPS,
                        HealthConnectMetric.ACTIVE_CALORIES_BURNED
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_permission_denied_card",
                    "health_connect_connect_again_button",
                    "health_connect_open_settings_button"
                )
            )
        }
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun `case 11 - State 5 LoadedWithData three origins at 915x412 fontScale 2_0 fits cleanly`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 915.dp,
                height = 412.dp,
                fontScale = 2.0f,
                state = HealthConnectUiState.LoadedWithData(
                    totals = HealthConnectTodayTotals(
                        steps = 10020L,
                        activeCaloriesKcal = 510.8,
                        dataOrigins = listOf("com.source.alpha", "com.source.beta", "com.source.gamma"),
                        readTimestamp = fixedInstant
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_summary_card",
                    "health_connect_sources_caption",
                    "health_connect_refresh_button",
                    "health_connect_open_settings_button"
                ),
                expectedTexts = listOf("com.source.alpha, com.source.beta, com.source.gamma")
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 12 - State 3 at 320x800 fontScale 1_0 fits cleanly and rationale screen uses identical strings`() = runBlocking {
        withTimeout(15_000) {
            var showRationale by mutableStateOf(false)
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = 320.dp, height = 800.dp)) {
                        if (!showRationale) {
                            HealthConnectScreenContent(
                                uiState = HealthConnectUiState.NeedsPermission(isLoading = false),
                                onNavigateBack = {},
                                onConnectClick = {},
                                onInstallOrUpdateClick = {},
                                onOpenSettingsClick = {},
                                onRefreshClick = {},
                                zoneId = fixedZone
                            )
                        } else {
                            PermissionsRationaleContent(
                                onOpenSettingsClick = {},
                                onDoneClick = {}
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()

            val rationaleTitle = context.getString(R.string.health_connect_rationale_title)
            val rationaleBody = context.getString(R.string.health_connect_rationale_body)

            for (tag in listOf(
                "health_connect_back_button",
                "health_connect_needs_permission_card",
                "health_connect_connect_button",
                "health_connect_privacy_card"
            )) {
                val bounds = composeRule.onNodeWithTag(tag)
                    .performScrollTo()
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
                assertTrue("$tag clipped right: $bounds", bounds.right <= 321.dp)
                assertTrue("$tag clipped left: $bounds", bounds.left >= (-1).dp)
                if (tag.endsWith("_button")) {
                    assertTrue("$tag touch height < 48dp: $bounds", (bounds.bottom - bounds.top) >= 47.dp)
                }
            }
            composeRule.onNodeWithText(rationaleTitle).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(rationaleBody).performScrollTo().assertIsDisplayed()

            // Switch to PermissionsRationaleContent and verify identical rationale & privacy strings
            composeRule.runOnIdle { showRationale = true }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(rationaleTitle).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(rationaleBody).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("health_connect_rationale_open_settings_button")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("health_connect_rationale_done_button")
                .performScrollTo()
                .assertIsDisplayed()
            Unit
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 13 - State 5 LoadedWithData single origin at 320x800 fontScale 1_0 shows sources caption`() = runBlocking {
        withTimeout(15_000) {
            renderStateAndAssertTargets(
                width = 320.dp,
                height = 800.dp,
                fontScale = 1.0f,
                state = HealthConnectUiState.LoadedWithData(
                    totals = HealthConnectTodayTotals(
                        steps = 4200L,
                        activeCaloriesKcal = 195.0,
                        dataOrigins = listOf("com.source.one"),
                        readTimestamp = fixedInstant
                    ),
                    isLoading = false
                ),
                requiredTags = listOf(
                    "health_connect_summary_card",
                    "health_connect_sources_caption",
                    "health_connect_refresh_button",
                    "health_connect_open_settings_button",
                    "health_connect_privacy_card"
                ),
                expectedTexts = listOf("4,200", "195 kcal", "Sources: com.source.one")
            )
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 14 - MainShell keeps HealthConnectScreenContent clear of 12G landscape rail`() = runBlocking {
        withTimeout(15_000) {
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val snackbarHostState = remember { SnackbarHostState() }
                    Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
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
                                startDestination = Screen.HealthConnect.route,
                                modifier = navModifier
                            ) {
                                composable(Screen.HealthConnect.route) {
                                    HealthConnectScreenContent(
                                        uiState = HealthConnectUiState.LoadedWithData(
                                            totals = HealthConnectTodayTotals(
                                                steps = 5432L,
                                                activeCaloriesKcal = 280.0,
                                                dataOrigins = listOf("com.source.one"),
                                                readTimestamp = fixedInstant
                                            ),
                                            isLoading = false
                                        ),
                                        onNavigateBack = {},
                                        onConnectClick = {},
                                        onInstallOrUpdateClick = {},
                                        onOpenSettingsClick = {},
                                        onRefreshClick = {},
                                        zoneId = fixedZone
                                    )
                                }
                            }
                        }
                    }
                }
            }
            composeRule.waitForIdle()

            val railBounds = composeRule.onNodeWithTag("landscape_navigation_rail")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("bottom_navigation_container").fetchSemanticsNodes().size
            )
            val contentBounds = composeRule.onNodeWithTag("health_connect_screen")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()

            assertTrue(
                "Health Connect content left (${contentBounds.left}) must clear rail right (${railBounds.right})",
                contentBounds.left >= railBounds.right - 0.5.dp
            )
            assertTrue(
                "Health Connect content right (${contentBounds.right}) must fit within 800dp",
                contentBounds.right <= 801.dp
            )
        }
    }
}
