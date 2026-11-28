package com.example.progress.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.DarkMuscle3dBackground
import com.example.ui.theme.LightMuscle3dBackground
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE
import com.example.ui.theme.ModelBodyBaseColor
import com.example.ui.theme.Muscle3dPrimaryColor
import com.example.ui.theme.Muscle3dSecondaryColor
import com.example.ui.theme.Muscle3dVolumeBand1Color
import com.example.ui.theme.Muscle3dVolumeBand2Color
import com.example.ui.theme.Muscle3dVolumeBand3Color
import com.example.ui.theme.Muscle3dVolumeBand4Color
import com.example.workouts.ui.bodymap.computeMuscle3dStylePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Verifies live CIE76 ΔE76 perceptual separation for the four Weekly Muscle Volume color bands.
 * All ΔE76 values are computed at test runtime from the single-source Color.kt tokens.
 */
class VolumeBandContrastTest {

    private data class LabColor(val l: Double, val a: Double, val b: Double)

    private fun srgbChannelToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun colorToLab(color: Color): LabColor {
        val r = srgbChannelToLinear(color.red.toDouble())
        val g = srgbChannelToLinear(color.green.toDouble())
        val b = srgbChannelToLinear(color.blue.toDouble())

        // sRGB D65 -> CIE XYZ
        val x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047
        val y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750) / 1.00000
        val z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883

        fun f(t: Double): Double =
            if (t > 0.008856) cbrt(t) else (7.787 * t) + (16.0 / 116.0)

        val fx = f(x)
        val fy = f(y)
        val fz = f(z)

        return LabColor(
            l = 116.0 * fy - 16.0,
            a = 500.0 * (fx - fy),
            b = 200.0 * (fy - fz)
        )
    }

    private fun deltaE76(c1: Color, c2: Color): Double {
        val lab1 = colorToLab(c1)
        val lab2 = colorToLab(c2)
        val dl = lab1.l - lab2.l
        val da = lab1.a - lab2.a
        val db = lab1.b - lab2.b
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun hexOf(color: Color): String =
        String.format("#%06X", color.toArgb() and 0xFFFFFF)

    private fun expectedSrgbLerp(start: Color, stop: Color, t: Float): Color = Color(
        red = start.red + (stop.red - start.red) * t,
        green = start.green + (stop.green - start.green) * t,
        blue = start.blue + (stop.blue - start.blue) * t,
        alpha = start.alpha + (stop.alpha - start.alpha) * t
    )

    @Test
    fun volumeBandTokensAreDerivedFromExistingSecondaryToPrimaryRamp() {
        assertEquals(
            expectedSrgbLerp(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 0f).toArgb(),
            Muscle3dVolumeBand1Color.toArgb()
        )
        assertEquals(
            expectedSrgbLerp(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 1f / 3f).toArgb(),
            Muscle3dVolumeBand2Color.toArgb()
        )
        assertEquals(
            expectedSrgbLerp(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 2f / 3f).toArgb(),
            Muscle3dVolumeBand3Color.toArgb()
        )
        assertEquals(
            expectedSrgbLerp(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 1f).toArgb(),
            Muscle3dVolumeBand4Color.toArgb()
        )

        val lightPalette = computeMuscle3dStylePalette(isDark = false)
        assertEquals(Muscle3dVolumeBand1Color.toArgb(), lightPalette.volumeBand1Argb)
        assertEquals(Muscle3dVolumeBand2Color.toArgb(), lightPalette.volumeBand2Argb)
        assertEquals(Muscle3dVolumeBand3Color.toArgb(), lightPalette.volumeBand3Argb)
        assertEquals(Muscle3dVolumeBand4Color.toArgb(), lightPalette.volumeBand4Argb)
        assertEquals(MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE, lightPalette.volumeBand1EmissiveScale, 1e-6f)
        assertEquals(MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE, lightPalette.volumeBand2EmissiveScale, 1e-6f)
        assertEquals(MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE, lightPalette.volumeBand3EmissiveScale, 1e-6f)
        assertEquals(MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE, lightPalette.volumeBand4EmissiveScale, 1e-6f)
    }

    @Test
    fun adjacentVolumeBandsAndModelBaseMeetDeltaE76Thresholds() {
        val bands = listOf(
            "BAND_1" to Muscle3dVolumeBand1Color,
            "BAND_2" to Muscle3dVolumeBand2Color,
            "BAND_3" to Muscle3dVolumeBand3Color,
            "BAND_4" to Muscle3dVolumeBand4Color
        )

        println("VOLUME_BAND_HEX: " + bands.joinToString(", ") { "${it.first}=${hexOf(it.second)}" })

        for (i in 0 until bands.size - 1) {
            val (nameA, colorA) = bands[i]
            val (nameB, colorB) = bands[i + 1]
            val de = deltaE76(colorA, colorB)
            println(String.format("DELTA_E76_ADJACENT: %s vs %s = %.2f", nameA, nameB, de))
            assertTrue(
                "Expected ΔE76($nameA, $nameB) >= 15.0 but was $de",
                de >= 15.0
            )
        }

        for ((name, color) in bands) {
            val deBase = deltaE76(color, ModelBodyBaseColor)
            val deLightBg = deltaE76(color, LightMuscle3dBackground)
            val deDarkBg = deltaE76(color, DarkMuscle3dBackground)
            println(
                String.format(
                    "DELTA_E76_VS_ENV: %s vs ModelBodyBase(%s)=%.2f, vs LightBg(%s)=%.2f, vs DarkBg(%s)=%.2f",
                    name,
                    hexOf(ModelBodyBaseColor),
                    deBase,
                    hexOf(LightMuscle3dBackground),
                    deLightBg,
                    hexOf(DarkMuscle3dBackground),
                    deDarkBg
                )
            )
            assertTrue(
                "Expected ΔE76($name, ModelBodyBaseColor) >= 45.0 but was $deBase",
                deBase >= 45.0
            )
            assertTrue(
                "Expected ΔE76($name, LightMuscle3dBackground) >= 40.0 but was $deLightBg",
                deLightBg >= 40.0
            )
            assertTrue(
                "Expected ΔE76($name, DarkMuscle3dBackground) >= 40.0 but was $deDarkBg",
                deDarkBg >= 40.0
            )
        }
    }
}
