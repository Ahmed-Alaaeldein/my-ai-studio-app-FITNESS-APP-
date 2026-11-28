package com.example.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ==========================================
// Dark theme tokens (unchanged existing tokens)
// ==========================================
val DarkBackground = Color(0xFF0F1115)
val DarkSurface = Color(0xFF171A21)
val DarkPrimaryAccent = Color(0xFF4ADE80)
val DarkSecondaryAccent = Color(0xFF60A5FA)

val DarkSurfaceVariant = Color(0xFF222733)
val DarkSurfaceContainer = Color(0xFF1C2029)
val DarkSurfaceContainerHigh = Color(0xFF272C38)
val DarkOutline = Color(0xFF333A48)
val DarkOutlineVariant = Color(0xFF262C37)

val DarkOnPrimary = Color(0xFF003915)
val DarkPrimaryContainer = Color(0xFF005322)
val DarkOnPrimaryContainer = Color(0xFF6DFDB6)

val DarkOnSecondary = Color(0xFF003258)
val DarkSecondaryContainer = Color(0xFF00497D)
val DarkOnSecondaryContainer = Color(0xFFD1E4FF)

val DarkOnBackground = Color(0xFFF3F4F6)
val DarkOnSurface = Color(0xFFE5E7EB)
val DarkOnSurfaceVariant = Color(0xFF9CA3AF)

val DarkError = Color(0xFFF87171)
val DarkOnError = Color(0xFF450A0A)
val DarkErrorContainer = Color(0xFF7F1D1D)
val DarkOnErrorContainer = Color(0xFFFEE2E2)

// Additional dark theme tokens to cover all M3 color roles
val DarkTertiary = Color(0xFFF59E0B)
val DarkOnTertiary = Color(0xFF451A03)
val DarkTertiaryContainer = Color(0xFF78350F)
val DarkOnTertiaryContainer = Color(0xFFFEF3C7)

val DarkSurfaceContainerLowest = Color(0xFF0F1115)
val DarkSurfaceContainerLow = Color(0xFF171A21)
val DarkSurfaceContainerHighest = Color(0xFF333A48)
val DarkSurfaceDim = Color(0xFF0F1115)
val DarkSurfaceBright = Color(0xFF272C38)

val DarkInverseSurface = Color(0xFFE5E7EB)
val DarkInverseOnSurface = Color(0xFF171A21)
val DarkInversePrimary = Color(0xFF15803D)
val DarkScrim = Color(0xFF000000)
val DarkSurfaceTint = DarkPrimaryAccent

// ==========================================
// Light theme tokens (named LightXxx)
// ==========================================
val LightBackground = Color(0xFFF3F4F6)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEF2F6)
val LightSurfaceContainer = Color(0xFFF8F9FB)
val LightSurfaceContainerHigh = Color(0xFFE9ECF1)

val LightOnBackground = Color(0xFF0F1115)
val LightOnSurface = Color(0xFF0F1115)
val LightOnSurfaceVariant = Color(0xFF4B5563)

val LightOutline = Color(0xFFD5DAE1)
val LightOutlineVariant = Color(0xFFE5E7EB)

val LightPrimary = Color(0xFF15803D)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFDCFCE7)
val LightOnPrimaryContainer = Color(0xFF14532D)

val LightSecondary = Color(0xFF2563EB)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFDBEAFE)
val LightOnSecondaryContainer = Color(0xFF1E3A8A)

val LightError = Color(0xFFDC2626)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFEE2E2)
val LightOnErrorContainer = Color(0xFF7F1D1D)

// Additional light theme tokens to cover all M3 color roles
val LightTertiary = Color(0xFFD97706)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFFEF3C7)
val LightOnTertiaryContainer = Color(0xFF78350F)

val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF8F9FB)
val LightSurfaceContainerHighest = Color(0xFFDFE3E8)
val LightSurfaceDim = Color(0xFFD9DCE2)
val LightSurfaceBright = Color(0xFFFFFFFF)

val LightInverseSurface = Color(0xFF171A21)
val LightInverseOnSurface = Color(0xFFF3F4F6)
val LightInversePrimary = Color(0xFF4ADE80)
val LightScrim = Color(0xFF000000)
val LightSurfaceTint = LightPrimary

// ==========================================
// Macro colors (CompositionLocal)
// Note on accessibility: #C5AB79 (muted light gold) has about 2.2:1 contrast on white
// (and about 7.9:1 on the dark surface). Color must never be the only carrier of meaning:
// every macro value stays printed as text, and the 3-degree gaps between ring segments stay.
// ==========================================
data class MacroColors(
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val calorieTrack: Color
)

val LightMacroColors = MacroColors(
    protein = Color(0xFF2563EB),
    carbs = Color(0xFF0891B2),
    fat = Color(0xFFC5AB79),
    calorieTrack = Color(0xFFE5E7EB)
)

val DarkMacroColors = MacroColors(
    protein = Color(0xFF60A5FA),
    carbs = Color(0xFF4ADE80),
    fat = Color(0xFFC5AB79),
    calorieTrack = Color(0xFF272C38)
)

val LocalMacroColors = staticCompositionLocalOf { LightMacroColors }

// ==========================================
// 3D Muscle Viewport fixed studio palette (single source of truth)
// Non-targeted (NEUTRAL) meshes keep their native GLB materials untouched.
// ==========================================
val LightMuscle3dBackground = Color(0xFF243042)
val DarkMuscle3dBackground = Color(0xFF10151E)

// Reference colors mirroring the native Z-Anatomy GLB materials (used for contrast tests)
val ModelBodyBaseColor = Color(0xFFD47369)
val ModelTendonBaseColor = Color(0xFFF3EFDF)

// Highlight colors for the 3 shared tinted Filament MaterialInstances
val Muscle3dPrimaryColor = Color(0xFFE10B17)
val Muscle3dSecondaryColor = Color(0xFFFFD400)
val Muscle3dSelectedColor = Color(0xFFFF2A36)

// Starting emissiveFactor scales for subtle glow on targeted muscles
const val MUSCLE_3D_PRIMARY_EMISSIVE_SCALE: Float = 0.30f
const val MUSCLE_3D_SECONDARY_EMISSIVE_SCALE: Float = 0.18f
const val MUSCLE_3D_SELECTED_EMISSIVE_SCALE: Float = 0.40f

// Phase 11: 4 discrete weekly-volume bands interpolated strictly in sRGB from Secondary (yellow) to Primary (red)
private fun lerpSrgb(start: Color, stop: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (stop.red - start.red) * t,
        green = start.green + (stop.green - start.green) * t,
        blue = start.blue + (stop.blue - start.blue) * t,
        alpha = start.alpha + (stop.alpha - start.alpha) * t
    )
}

val Muscle3dVolumeBand1Color = lerpSrgb(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 0f)
val Muscle3dVolumeBand2Color = lerpSrgb(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 1f / 3f)
val Muscle3dVolumeBand3Color = lerpSrgb(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 2f / 3f)
val Muscle3dVolumeBand4Color = lerpSrgb(Muscle3dSecondaryColor, Muscle3dPrimaryColor, 1f)

const val MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE: Float = MUSCLE_3D_SECONDARY_EMISSIVE_SCALE
const val MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE: Float = 0.22f
const val MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE: Float = 0.26f
const val MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE: Float = MUSCLE_3D_PRIMARY_EMISSIVE_SCALE

// Phase 14B (H7): Single tuning constant for selected volume band emissive boost
const val MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST: Float = 0.20f

const val MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE: Float =
    MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE + MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST
const val MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE: Float =
    MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE + MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST
const val MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE: Float =
    MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE + MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST
const val MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE: Float =
    MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE + MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST


