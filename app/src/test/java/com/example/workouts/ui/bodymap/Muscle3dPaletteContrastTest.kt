package com.example.workouts.ui.bodymap

import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.DarkMuscle3dBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.LightMuscle3dBackground
import com.example.ui.theme.LightSurface
import com.example.ui.theme.LightSurfaceVariant
import com.example.ui.theme.MUSCLE_3D_PRIMARY_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_SECONDARY_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.ModelBodyBaseColor
import com.example.ui.theme.ModelTendonBaseColor
import com.example.ui.theme.Muscle3dPrimaryColor
import com.example.ui.theme.Muscle3dSecondaryColor
import com.example.ui.theme.Muscle3dSelectedColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure JVM perceptual CIELAB (CIE76 Delta-E*ab) contrast and palette wiring verification
 * for the Phase 9G 3-material 3D muscle viewport palette.
 *
 * Reads all single-source color & emissive constants directly from `Color.kt`.
 */
class Muscle3dPaletteContrastTest {

    private data class LabColor(val l: Double, val a: Double, val b: Double)

    private fun srgbChannelToLinear(channel: Double): Double {
        return if (channel <= 0.04045) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun labF(t: Double): Double {
        val delta = 6.0 / 29.0
        val deltaCubed = delta * delta * delta
        return if (t > deltaCubed) {
            cbrt(t)
        } else {
            t / (3.0 * delta * delta) + 4.0 / 29.0
        }
    }

    /**
     * Converts an sRGB ARGB integer to CIE L*a*b* using D65 (2-degree observer) white point.
     */
    private fun argbToLab(argb: Int): LabColor {
        val r = srgbChannelToLinear(((argb ushr 16) and 0xFF) / 255.0)
        val g = srgbChannelToLinear(((argb ushr 8) and 0xFF) / 255.0)
        val b = srgbChannelToLinear((argb and 0xFF) / 255.0)

        // sRGB -> CIE XYZ (D65)
        val x = 0.4124564 * r + 0.3575761 * g + 0.1804375 * b
        val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
        val z = 0.0193339 * r + 0.1191920 * g + 0.9503041 * b

        // D65 reference white
        val fx = labF(x / 0.95047)
        val fy = labF(y / 1.00000)
        val fz = labF(z / 1.08883)

        val lStar = 116.0 * fy - 16.0
        val aStar = 500.0 * (fx - fy)
        val bStar = 200.0 * (fy - fz)
        return LabColor(lStar, aStar, bStar)
    }

    /**
     * CIE76 perceptual color distance Delta-E*ab.
     */
    private fun deltaE76(argbA: Int, argbB: Int): Double {
        val labA = argbToLab(argbA)
        val labB = argbToLab(argbB)
        val dl = labA.l - labB.l
        val da = labA.a - labB.a
        val db = labA.b - labB.b
        return sqrt(dl * dl + da * da + db * db)
    }

    @Test
    fun `Check A - Light and Dark 3D palettes use single-source Color tokens and named emissive scales`() {
        val light = computeMuscle3dStylePalette(isDark = false)
        assertEquals(LightMuscle3dBackground.toArgb(), light.backgroundArgb)
        assertEquals(Muscle3dPrimaryColor.toArgb(), light.primaryArgb)
        assertEquals(Muscle3dSecondaryColor.toArgb(), light.secondaryArgb)
        assertEquals(Muscle3dSelectedColor.toArgb(), light.selectedArgb)
        assertEquals(MUSCLE_3D_PRIMARY_EMISSIVE_SCALE, light.primaryEmissiveScale, 0.0001f)
        assertEquals(MUSCLE_3D_SECONDARY_EMISSIVE_SCALE, light.secondaryEmissiveScale, 0.0001f)
        assertEquals(MUSCLE_3D_SELECTED_EMISSIVE_SCALE, light.selectedEmissiveScale, 0.0001f)

        assertNotEquals(LightSurface.toArgb(), light.backgroundArgb)
        assertNotEquals(LightSurfaceVariant.toArgb(), light.backgroundArgb)

        val dark = computeMuscle3dStylePalette(isDark = true)
        assertEquals(DarkMuscle3dBackground.toArgb(), dark.backgroundArgb)
        assertEquals(Muscle3dPrimaryColor.toArgb(), dark.primaryArgb)
        assertEquals(Muscle3dSecondaryColor.toArgb(), dark.secondaryArgb)
        assertEquals(Muscle3dSelectedColor.toArgb(), dark.selectedArgb)
        assertEquals(MUSCLE_3D_PRIMARY_EMISSIVE_SCALE, dark.primaryEmissiveScale, 0.0001f)
        assertEquals(MUSCLE_3D_SECONDARY_EMISSIVE_SCALE, dark.secondaryEmissiveScale, 0.0001f)
        assertEquals(MUSCLE_3D_SELECTED_EMISSIVE_SCALE, dark.selectedEmissiveScale, 0.0001f)

        assertNotEquals(DarkSurface.toArgb(), dark.backgroundArgb)
        assertNotEquals(DarkSurfaceVariant.toArgb(), dark.backgroundArgb)
    }

    @Test
    fun `Check A - PRIMARY, SECONDARY, and SELECTED are three distinct colors`() {
        val primary = Muscle3dPrimaryColor.toArgb()
        val secondary = Muscle3dSecondaryColor.toArgb()
        val selected = Muscle3dSelectedColor.toArgb()

        assertNotEquals("PRIMARY and SECONDARY must differ", primary, secondary)
        assertNotEquals("PRIMARY and SELECTED must differ", primary, selected)
        assertNotEquals("SECONDARY and SELECTED must differ", secondary, selected)
    }

    @Test
    fun `Check A - CIELAB CIE76 Delta-E thresholds pass against native GLB materials and both studio backgrounds`() {
        val primary = Muscle3dPrimaryColor.toArgb()
        val secondary = Muscle3dSecondaryColor.toArgb()
        val selected = Muscle3dSelectedColor.toArgb()
        val body = ModelBodyBaseColor.toArgb()
        val tendon = ModelTendonBaseColor.toArgb()
        val lightBg = LightMuscle3dBackground.toArgb()
        val darkBg = DarkMuscle3dBackground.toArgb()

        val checks = listOf(
            Triple("PRIMARY vs ModelBodyBaseColor", deltaE76(primary, body), 45.0),
            Triple("SECONDARY vs ModelBodyBaseColor", deltaE76(secondary, body), 60.0),
            Triple("SECONDARY vs ModelTendonBaseColor", deltaE76(secondary, tendon), 60.0),
            Triple("PRIMARY vs SECONDARY", deltaE76(primary, secondary), 70.0),
            Triple("PRIMARY vs LightMuscle3dBackground", deltaE76(primary, lightBg), 40.0),
            Triple("PRIMARY vs DarkMuscle3dBackground", deltaE76(primary, darkBg), 40.0),
            Triple("SECONDARY vs LightMuscle3dBackground", deltaE76(secondary, lightBg), 40.0),
            Triple("SECONDARY vs DarkMuscle3dBackground", deltaE76(secondary, darkBg), 40.0),
            Triple("SELECTED vs LightMuscle3dBackground", deltaE76(selected, lightBg), 40.0),
            Triple("SELECTED vs DarkMuscle3dBackground", deltaE76(selected, darkBg), 40.0),
            Triple("SELECTED vs ModelBodyBaseColor", deltaE76(selected, body), 45.0)
        )

        val summary = buildString {
            appendLine("PHASE_9G_CIELAB_DELTA_E_REPORT_START")
            for ((label, value, minThreshold) in checks) {
                appendLine(
                    String.format(
                        Locale.US,
                        "  %s: dE=%.2f (min >= %.1f)",
                        label,
                        value,
                        minThreshold
                    )
                )
            }
            append("PHASE_9G_CIELAB_DELTA_E_REPORT_END")
        }
        println(summary)

        for ((label, value, minThreshold) in checks) {
            assertTrue(
                "$label Delta-E ($value) must be >= $minThreshold",
                value >= minThreshold
            )
        }
    }
}
