package com.example.settings.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.settings.data.DefaultAppSettings
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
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
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestTimerSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val showContent = mutableStateOf(true)
    private var mounted = false
    private lateinit var appSettings: DefaultAppSettings

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        appSettings = DefaultAppSettings(context)
        showContent.value = true
        mounted = false
    }

    @After
    fun tearDown() {
        if (mounted) {
            composeRule.runOnIdle { showContent.value = false }
            composeRule.waitForIdle()
        }
        Dispatchers.resetMain()
    }

    private fun mountSettings(widthDp: Dp, heightDp: Dp, fontScale: Float): SettingsViewModel {
        val vm = SettingsViewModel(appSettings)
        mounted = true
        composeRule.setContent {
            if (showContent.value) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    WorkoutFitnessTheme {
                        Box(modifier = Modifier.width(widthDp).height(heightDp)) {
                            SettingsScreen(
                                viewModel = vm,
                                onNavigateBack = {},
                                onNavigateToProfile = {},
                                onNavigateToTargets = {}
                            )
                        }
                    }
                }
            }
        }
        return vm
    }

    private fun assertRestTimerCardFits(widthDp: Dp) {
        composeRule.onNodeWithTag("settings_rest_timer_card").performScrollTo().assertIsDisplayed()
        val maxRight = widthDp + 1.dp
        val tags = listOf(
            "settings_rest_timer_auto_start_row",
            "settings_rest_timer_minus_15",
            "settings_rest_timer_duration_value",
            "settings_rest_timer_plus_15",
            "settings_rest_timer_vibrate_row"
        )
        for (tag in tags) {
            val bounds = composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag right clipped at $widthDp: $bounds", bounds.right <= maxRight)
            assertTrue("$tag left clipped at $widthDp: $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag collapsed at $widthDp: $bounds", bounds.bottom > bounds.top)
        }
    }

    @Test
    fun restTimerSectionFitsPortraitAt320dpScale2() {
        mountSettings(widthDp = 320.dp, heightDp = 640.dp, fontScale = 2.0f)
        composeRule.waitForIdle()
        assertRestTimerCardFits(320.dp)
    }

    @Test
    fun restTimerSectionFitsLandscapeAtScale2() {
        mountSettings(widthDp = 640.dp, heightDp = 320.dp, fontScale = 2.0f)
        composeRule.waitForIdle()
        assertRestTimerCardFits(640.dp)
    }

    @Test
    fun restTimerControlsUpdateSettings() {
        mountSettings(widthDp = 360.dp, heightDp = 700.dp, fontScale = 1.0f)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_rest_timer_duration_value")
            .performScrollTo()
            .assertTextEquals("90 s")

        composeRule.onNodeWithTag("settings_rest_timer_plus_15").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_rest_timer_duration_value").assertTextEquals("105 s")

        composeRule.onNodeWithTag("settings_rest_timer_minus_15").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_rest_timer_duration_value").assertTextEquals("90 s")

        composeRule.onNodeWithTag("settings_rest_timer_auto_start_row").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(appSettings.restTimerAutoStart.value)

        composeRule.onNodeWithTag("settings_rest_timer_vibrate_row").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(appSettings.restTimerVibrate.value)
    }
}
