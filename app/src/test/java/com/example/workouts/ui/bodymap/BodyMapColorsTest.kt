package com.example.workouts.ui.bodymap

import androidx.compose.material3.ColorScheme
import com.example.ui.theme.DarkColorScheme
import com.example.ui.theme.LightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyMapColorsTest {

    private fun formatHex(color: androidx.compose.ui.graphics.Color): String {
        val a = (color.alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        val r = (color.red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (color.green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return "#%02X%02X%02X%02X".format(a, r, g, b)
    }

    private fun verifyPalette(name: String, scheme: ColorScheme) {
        val palette = computeBodyMapPalette(scheme)
        val surface = scheme.surface

        val neutralVsSurface = contrastRatio(palette.neutralFill, surface)
        val nonMuscleVsSurface = contrastRatio(palette.nonMuscleFill, surface)
        val outlineVsSurface = contrastRatio(palette.outlineStroke, surface)
        val outlineVsNeutral = contrastRatio(palette.outlineStroke, palette.neutralFill)
        val nonMuscleOutlineVsSurface = contrastRatio(palette.nonMuscleOutline, surface)
        val primaryVsSurface = contrastRatio(palette.selectedFill, surface)
        val secondaryVsSurface = contrastRatio(palette.secondaryFill, surface)
        val secondaryVsPrimaryContrast = contrastRatio(palette.secondaryFill, palette.selectedFill)
        val secondaryVsPrimaryHueDiff = hueDistanceDegrees(palette.secondaryFill, palette.selectedFill)

        println(
            (
                "[%s] surface=%s neutral=%s (%.2f:1 vs surf) " +
                    "nonMuscle=%s (%.2f:1 vs surf) " +
                    "outline=%s (%.2f:1 vs surf, %.2f:1 vs neutral) " +
                    "nonMuscleOutline=%s (%.2f:1 vs surf) " +
                    "primary=%s (%.2f:1 vs surf) " +
                    "secondary=%s (%.2f:1 vs surf) " +
                    "secVsPri=%.2f:1 hueDiff=%.1fdeg"
                ).format(
                    name,
                    formatHex(surface),
                    formatHex(palette.neutralFill), neutralVsSurface,
                    formatHex(palette.nonMuscleFill), nonMuscleVsSurface,
                    formatHex(palette.outlineStroke), outlineVsSurface, outlineVsNeutral,
                    formatHex(palette.nonMuscleOutline), nonMuscleOutlineVsSurface,
                    formatHex(palette.selectedFill), primaryVsSurface,
                    formatHex(palette.secondaryFill), secondaryVsSurface,
                    secondaryVsPrimaryContrast, secondaryVsPrimaryHueDiff
                )
        )

        assertTrue(
            "$name neutralFill vs surface contrast %.2f must be >= 1.30".format(neutralVsSurface),
            neutralVsSurface >= 1.30
        )
        assertTrue(
            "$name outlineStroke vs surface contrast %.2f must be >= 3.00".format(outlineVsSurface),
            outlineVsSurface >= 3.00
        )
        assertTrue(
            "$name outlineStroke vs neutralFill contrast %.2f must be >= 2.50".format(outlineVsNeutral),
            outlineVsNeutral >= 2.50
        )
        assertTrue(
            "$name nonMuscleOutline vs surface contrast %.2f must be >= 2.00".format(nonMuscleOutlineVsSurface),
            nonMuscleOutlineVsSurface >= 2.00
        )
        assertTrue(
            "$name primary vs surface contrast %.2f must be >= 3.00".format(primaryVsSurface),
            primaryVsSurface >= 3.00
        )
        assertTrue(
            "$name secondary vs surface contrast %.2f must be >= 2.00".format(secondaryVsSurface),
            secondaryVsSurface >= 2.00
        )
        assertTrue(
            "$name secondary vs primary must have contrast >= 1.50 (was %.2f) and hue diff >= 45deg (was %.1f)".format(
                secondaryVsPrimaryContrast,
                secondaryVsPrimaryHueDiff
            ),
            secondaryVsPrimaryContrast >= 1.50 && secondaryVsPrimaryHueDiff >= 45f
        )
    }

    @Test
    fun lightTheme_bodyMapPaletteContrast() {
        verifyPalette("LIGHT", LightColorScheme)
    }

    @Test
    fun darkTheme_bodyMapPaletteContrast() {
        verifyPalette("DARK", DarkColorScheme)
    }
}
