package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.settings.data.ThemeMode
import com.example.ui.theme.DarkColorScheme
import com.example.ui.theme.LightColorScheme
import com.example.ui.theme.WorkoutFitnessTheme
import com.example.workouts.ui.bodymap.contrastRatio
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppSwitchContrastAndLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun verifySchemeContrast(name: String, scheme: ColorScheme) {
        val tokens = computeAppSwitchColorTokens(scheme)
        val surfaceBg = scheme.surface
        val mapToggleBg = scheme.surfaceVariant.copy(alpha = 0.5f).compositeOver(surfaceBg)

        val offThumbVsTrack = contrastRatio(tokens.uncheckedThumbColor, tokens.uncheckedTrackColor)
        val offBorderVsSurface = contrastRatio(tokens.uncheckedBorderColor, surfaceBg)
        val offBorderVsToggleBg = contrastRatio(tokens.uncheckedBorderColor, mapToggleBg)

        val onThumbVsTrack = contrastRatio(tokens.checkedThumbColor, tokens.checkedTrackColor)
        val onIconVsThumb = contrastRatio(tokens.checkedIconColor, tokens.checkedThumbColor)

        println(
            "[$name] OFF thumb/track=${"%.2f".format(offThumbVsTrack)}:1, " +
                "OFF border/surface=${"%.2f".format(offBorderVsSurface)}:1, " +
                "OFF border/toggleBg=${"%.2f".format(offBorderVsToggleBg)}:1, " +
                "ON thumb/track=${"%.2f".format(onThumbVsTrack)}:1, " +
                "ON icon/thumb=${"%.2f".format(onIconVsThumb)}:1"
        )

        assertTrue(
            "[$name] OFF thumb vs OFF track contrast (${"%.2f".format(offThumbVsTrack)}) must be >= 3.0",
            offThumbVsTrack >= 3.0
        )
        assertTrue(
            "[$name] OFF border vs card surface contrast (${"%.2f".format(offBorderVsSurface)}) must be >= 3.0",
            offBorderVsSurface >= 3.0
        )
        assertTrue(
            "[$name] OFF border vs Muscle3dMapToggle surface contrast (${"%.2f".format(offBorderVsToggleBg)}) must be >= 3.0",
            offBorderVsToggleBg >= 3.0
        )
        assertTrue(
            "[$name] ON thumb (onPrimary) vs ON track (primary) contrast (${"%.2f".format(onThumbVsTrack)}) must be >= 3.0",
            onThumbVsTrack >= 3.0
        )
        assertTrue(
            "[$name] ON check icon vs ON thumb contrast (${"%.2f".format(onIconVsThumb)}) must be >= 3.0",
            onIconVsThumb >= 3.0
        )
    }

    @Test
    fun `Light and Dark switch colors satisfy WCAG 3_1 contrast for both OFF and ON states`() {
        verifySchemeContrast("LIGHT", LightColorScheme)
        verifySchemeContrast("DARK", DarkColorScheme)
    }

    @Test
    fun `Switch keeps footprint, bounds, and 48dp touch target in 320dp fontScale 2_0 and landscape when toggling OFF and ON`() {
        val themeState = mutableStateOf(ThemeMode.LIGHT)
        val widthState = mutableStateOf(320.dp)
        val heightState = mutableStateOf(800.dp)
        val fontScaleState = mutableStateOf(2.0f)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(baseDensity.density, fontScaleState.value)
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                WorkoutFitnessTheme(themeMode = themeState.value) {
                    Box(
                        modifier = Modifier
                            .width(widthState.value)
                            .height(heightState.value)
                    ) {
                        var checked by remember { mutableStateOf(false) }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                                .testTag("test_switch_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                                    .testTag("test_switch_row")
                            ) {
                                Text(
                                    text = "Include secondary muscles",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Switch(
                                    checked = checked,
                                    onCheckedChange = { checked = it },
                                    colors = appSwitchColors(),
                                    thumbContent = appSwitchThumbContent(checked),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("test_app_switch")
                                )
                            }
                        }
                    }
                }
            }
        }

        val configs = listOf(
            Triple(ThemeMode.LIGHT, 320.dp to 800.dp, 2.0f),
            Triple(ThemeMode.DARK, 320.dp to 800.dp, 2.0f),
            Triple(ThemeMode.LIGHT, 891.dp to 411.dp, 1.0f),
            Triple(ThemeMode.DARK, 891.dp to 411.dp, 1.0f)
        )

        for ((mode, dims, fScale) in configs) {
            composeRule.runOnUiThread {
                themeState.value = mode
                widthState.value = dims.first
                heightState.value = dims.second
                fontScaleState.value = fScale
            }
            composeRule.waitForIdle()

            val cardBounds = composeRule.onNodeWithTag("test_switch_card").fetchSemanticsNode().boundsInRoot
            val offNode = composeRule.onNodeWithTag("test_app_switch")
                .assertIsDisplayed()
                .assertIsOff()
                .fetchSemanticsNode()
            val offBounds = offNode.boundsInRoot
            val offTouch = offNode.touchBoundsInRoot

            assertTrue(
                "[$mode ${dims.first} fs=$fScale] OFF switch right (${offBounds.right}) <= card right (${cardBounds.right})",
                offBounds.right <= cardBounds.right + 1f
            )
            assertTrue(
                "[$mode ${dims.first} fs=$fScale] OFF switch touch >= 48dp",
                offTouch.width >= 47f && offTouch.height >= 47f
            )

            // Toggle ON and verify footprint does not expand or clip
            composeRule.onNodeWithTag("test_app_switch").performClick()
            composeRule.waitForIdle()
            val onNode = composeRule.onNodeWithTag("test_app_switch")
                .assertIsDisplayed()
                .assertIsOn()
                .fetchSemanticsNode()
            val onBounds = onNode.boundsInRoot
            assertTrue(
                "[$mode ${dims.first} fs=$fScale] ON switch width (${onBounds.width}) matches OFF (${offBounds.width})",
                kotlin.math.abs(onBounds.width - offBounds.width) <= 1f
            )
            assertTrue(
                "[$mode ${dims.first} fs=$fScale] ON switch right (${onBounds.right}) <= card right (${cardBounds.right})",
                onBounds.right <= cardBounds.right + 1f
            )

            // Reset back to OFF for next configuration
            composeRule.onNodeWithTag("test_app_switch").performClick()
            composeRule.waitForIdle()
        }
    }
}
