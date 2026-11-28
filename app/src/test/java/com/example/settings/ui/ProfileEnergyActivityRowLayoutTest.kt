package com.example.settings.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.settings.data.ThemeMode
import com.example.settings.domain.ActivityLevel
import com.example.ui.theme.Spacing16
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileEnergyActivityRowLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun verifyActivityRowsAtFontScale(scale: Float) {
        var lineHeightPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = scale)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    val currentDensity = LocalDensity.current
                    lineHeightPx = with(currentDensity) { MaterialTheme.typography.titleSmall.lineHeight.toPx() }
                    Box(modifier = Modifier.width(320.dp)) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Card(modifier = Modifier.padding(Spacing16)) {
                                Column(modifier = Modifier.padding(Spacing16)) {
                                    ActivityLevel.entries.forEach { level ->
                                        ActivityLevelRow(
                                            level = level,
                                            isSelected = level == ActivityLevel.LIGHTLY_ACTIVE,
                                            calculatedBmr = 1619.0,
                                            customActivityKcal = 300.0,
                                            onClick = {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        ActivityLevel.entries.forEach { level ->
            val node = composeRule.onNodeWithTag("activity_kcal_${level.name.lowercase()}", useUnmergedTree = true)
            node.performScrollTo()
            node.assertIsDisplayed()
            val height = node.fetchSemanticsNode().boundsInRoot.height
            assertTrue(
                "fontScale=$scale level=$level height=$height >= 3*lineHeight=${3f * lineHeightPx}",
                height < 3f * lineHeightPx
            )
        }
        composeRule.onNodeWithTag("activity_kcal_moderately_active", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("2429 kcal/day")
        composeRule.onNodeWithTag("activity_kcal_lightly_active", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("2226 kcal/day")
    }

    @Test
    fun `activity rows at 320dp and fontScale 1_0`() = verifyActivityRowsAtFontScale(1.0f)

    @Test
    fun `activity rows at 320dp and fontScale 1_3`() = verifyActivityRowsAtFontScale(1.3f)

    @Test
    fun `activity rows at 320dp and fontScale 2_0`() = verifyActivityRowsAtFontScale(2.0f)

    @Test
    fun `unknown BMR renders zero kcal nodes and no blank gap between formula and description`() {
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(320.dp)) {
                    ActivityLevelRow(
                        level = ActivityLevel.MODERATELY_ACTIVE,
                        isSelected = false,
                        calculatedBmr = null,
                        customActivityKcal = null,
                        onClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_kcal_moderately_active", useUnmergedTree = true).assertDoesNotExist()
        val formulaBottom = composeRule.onNodeWithTag("activity_formula_moderately_active", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.bottom
        val descTop = composeRule.onNodeWithTag("activity_desc_moderately_active", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue("Expected formula bottom ($formulaBottom) to sit flush above desc top ($descTop)", kotlin.math.abs(descTop - formulaBottom) <= 1f)
    }
}
