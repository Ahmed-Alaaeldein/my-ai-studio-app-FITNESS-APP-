package com.example.progress.domain

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DarkColorScheme
import com.example.ui.theme.LightColorScheme
import com.example.ui.theme.Muscle3dVolumeBand1Color
import com.example.ui.theme.Muscle3dVolumeBand2Color
import com.example.ui.theme.Muscle3dVolumeBand3Color
import com.example.ui.theme.Muscle3dVolumeBand4Color
import com.example.workouts.ui.bodymap.BodyMapStrokeRole
import com.example.workouts.ui.bodymap.bodyMapSelectedOutlineEdgeColor
import com.example.workouts.ui.bodymap.bodyMapStrokeColor
import com.example.workouts.ui.bodymap.bodyMapStrokeWidthDp
import com.example.workouts.ui.bodymap.computeBodyMapPalette
import com.example.workouts.ui.bodymap.contrastRatio
import com.example.workouts.ui.bodymap.planBodyMapDrawOrder
import com.example.workouts.ui.bodymap.selectBodyMapStrokeRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for Phase 14B 2D stroke selection, default vs Progress draw order (H2, H5),
 * and WCAG 3:1 contrast verification against all figure fills in Light & Dark themes (H6).
 */
class ProgressBodyMapContrastAndStrokeTest {

    private fun hexOf(color: Color): String =
        String.format("#%06X", color.toArgb() and 0xFFFFFF)

    @Test
    fun defaultPathPreservesOld125DpTappableStroke225DpSelectedStrokeAndOriginalDrawOrder() {
        val isSelected = listOf(false, true, false, false)
        val isTappable = listOf(true, true, true, false)

        val steps = planBodyMapDrawOrder(
            regionIsSelected = isSelected,
            regionIsTappable = isTappable,
            emphasizeSelection = false
        )

        assertEquals(4, steps.size)
        assertEquals(listOf(0, 1, 2, 3), steps.map { it.regionIndex })
        assertTrue(steps.all { it.drawFill && it.drawStroke && !it.drawContrastEdge })

        assertEquals(BodyMapStrokeRole.TAPPABLE, steps[0].strokeRole)
        assertEquals(1.25.dp, bodyMapStrokeWidthDp(steps[0].strokeRole))

        assertEquals(BodyMapStrokeRole.SELECTED_STANDARD, steps[1].strokeRole)
        assertEquals(2.25.dp, bodyMapStrokeWidthDp(steps[1].strokeRole))

        assertEquals(BodyMapStrokeRole.TAPPABLE, steps[2].strokeRole)
        assertEquals(1.25.dp, bodyMapStrokeWidthDp(steps[2].strokeRole))

        assertEquals(BodyMapStrokeRole.NON_MUSCLE, steps[3].strokeRole)
        assertEquals(1.0.dp, bodyMapStrokeWidthDp(steps[3].strokeRole))
    }

    @Test
    fun progressEmphasizedPathUses275DpStrokeAndDrawsSelectedOverlayPassLast() {
        val isSelected = listOf(false, true, false, false)
        val isTappable = listOf(true, true, true, false)

        val steps = planBodyMapDrawOrder(
            regionIsSelected = isSelected,
            regionIsTappable = isTappable,
            emphasizeSelection = true
        )

        // 4 pass-1 items + 1 overlay pass for index 1
        assertEquals(5, steps.size)

        // Pass 1 keeps fills in original order, defers selected stroke
        assertEquals(listOf(0, 1, 2, 3), steps.take(4).map { it.regionIndex })
        assertTrue(steps[0].drawFill && steps[0].drawStroke && !steps[0].drawContrastEdge)
        assertTrue(steps[1].drawFill && !steps[1].drawStroke)
        assertTrue(steps[2].drawFill && steps[2].drawStroke && !steps[2].drawContrastEdge)
        assertTrue(steps[3].drawFill && steps[3].drawStroke && !steps[3].drawContrastEdge)

        // Unselected tappable remains 1.25 dp
        assertEquals(1.25.dp, bodyMapStrokeWidthDp(steps[0].strokeRole))

        // Pass 2 draws selected outline (2.75 dp + contrast edge) on top of everything
        val overlayStep = steps[4]
        assertEquals(1, overlayStep.regionIndex)
        assertFalse(overlayStep.drawFill)
        assertTrue(overlayStep.drawStroke)
        assertTrue(overlayStep.drawContrastEdge)
        assertEquals(BodyMapStrokeRole.SELECTED_EMPHASIZED, overlayStep.strokeRole)
        assertEquals(2.75.dp, bodyMapStrokeWidthDp(overlayStep.strokeRole))
    }

    @Test
    fun emphasizedPathWithNoSelectionMatchesBaseTappableAndNonMuscleRoles() {
        val isSelected = listOf(false, false)
        val isTappable = listOf(true, false)

        val steps = planBodyMapDrawOrder(
            regionIsSelected = isSelected,
            regionIsTappable = isTappable,
            emphasizeSelection = true
        )

        assertEquals(2, steps.size)
        assertEquals(1.25.dp, bodyMapStrokeWidthDp(steps[0].strokeRole))
        assertEquals(1.0.dp, bodyMapStrokeWidthDp(steps[1].strokeRole))
        assertTrue(steps.none { it.drawContrastEdge })
    }

    @Test
    fun strokeRoleAndColorHelpersMapEveryRoleDeterministically() {
        val lightPalette = computeBodyMapPalette(LightColorScheme)
        val darkPalette = computeBodyMapPalette(DarkColorScheme)

        assertEquals(
            BodyMapStrokeRole.SELECTED_EMPHASIZED,
            selectBodyMapStrokeRole(isSelected = true, isTappable = true, emphasizeSelection = true)
        )
        assertEquals(
            BodyMapStrokeRole.SELECTED_STANDARD,
            selectBodyMapStrokeRole(isSelected = true, isTappable = true, emphasizeSelection = false)
        )
        assertEquals(
            BodyMapStrokeRole.TAPPABLE,
            selectBodyMapStrokeRole(isSelected = false, isTappable = true, emphasizeSelection = true)
        )
        assertEquals(
            BodyMapStrokeRole.NON_MUSCLE,
            selectBodyMapStrokeRole(isSelected = false, isTappable = false, emphasizeSelection = true)
        )

        assertEquals(lightPalette.selectedOutline, bodyMapStrokeColor(BodyMapStrokeRole.SELECTED_EMPHASIZED, lightPalette))
        assertEquals(darkPalette.selectedOutline, bodyMapStrokeColor(BodyMapStrokeRole.SELECTED_EMPHASIZED, darkPalette))
        assertEquals(lightPalette.outlineStroke, bodyMapStrokeColor(BodyMapStrokeRole.TAPPABLE, lightPalette))
        assertEquals(lightPalette.nonMuscleOutline, bodyMapStrokeColor(BodyMapStrokeRole.NON_MUSCLE, lightPalette))
    }

    @Test
    fun lightThemeSelectedOutlineAndContrastEdgeMeet3To1AgainstAllFigureFills() {
        verifyThemeOutlineContrast(
            themeLabel = "LIGHT",
            scheme = LightColorScheme,
            isDark = false
        )
    }

    @Test
    fun darkThemeSelectedOutlineWithContrastEdgeMeets3To1AgainstAllFigureFills() {
        verifyThemeOutlineContrast(
            themeLabel = "DARK",
            scheme = DarkColorScheme,
            isDark = true
        )
    }

    private fun verifyThemeOutlineContrast(
        themeLabel: String,
        scheme: ColorScheme,
        isDark: Boolean
    ) {
        val palette = computeBodyMapPalette(scheme)
        val outline = palette.selectedOutline
        val edge = bodyMapSelectedOutlineEdgeColor(isDark)
        val fills = listOf(
            "BAND_1" to Muscle3dVolumeBand1Color,
            "BAND_2" to Muscle3dVolumeBand2Color,
            "BAND_3" to Muscle3dVolumeBand3Color,
            "BAND_4" to Muscle3dVolumeBand4Color,
            "NEUTRAL" to palette.neutralFill
        )

        val edgeVsOutline = contrastRatio(edge, outline)
        println(
            "H6_OUTLINE[$themeLabel]: onSurface=${hexOf(outline)}, edge=${hexOf(edge)}, edgeVsOnSurface=${"%.2f".format(edgeVsOutline)}:1"
        )

        for ((fillName, fillColor) in fills) {
            val directContrast = contrastRatio(outline, fillColor)
            val edgeVsFillContrast = contrastRatio(edge, fillColor)
            println(
                "H6_FILL[$themeLabel][$fillName=${hexOf(fillColor)}]: onSurfaceVsFill=${"%.2f".format(directContrast)}:1, edgeVsFill=${"%.2f".format(edgeVsFillContrast)}:1"
            )
            val passesDirect = directContrast >= 3.0
            val passesViaContrastEdge = edgeVsFillContrast >= 3.0 && edgeVsOutline >= 3.0
            assertTrue(
                "$themeLabel $fillName failed 3:1 contrast (direct=$directContrast, edgeVsFill=$edgeVsFillContrast, edgeVsOutline=$edgeVsOutline)",
                passesDirect || passesViaContrastEdge
            )
        }
    }
}
