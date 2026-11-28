package com.example.workouts.ui.bodymap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.muscle3d.domain.Muscle3dBundleError
import com.example.muscle3d.domain.Muscle3dRegionVisibilityState
import com.example.muscle3d.ui.Muscle3dStylePalette
import com.example.settings.data.MuscleMapDisplayMode
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import com.example.ui.theme.DarkMuscle3dBackground
import com.example.ui.theme.LightMuscle3dBackground
import com.example.ui.theme.MUSCLE_3D_PRIMARY_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_SECONDARY_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Muscle3dPrimaryColor
import com.example.ui.theme.Muscle3dSecondaryColor
import com.example.ui.theme.Muscle3dSelectedColor
import com.example.ui.theme.Muscle3dVolumeBand1Color
import com.example.ui.theme.Muscle3dVolumeBand2Color
import com.example.ui.theme.Muscle3dVolumeBand3Color
import com.example.ui.theme.Muscle3dVolumeBand4Color
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing8
import com.example.workouts.domain.MuscleRegion

val MUSCLE_3D_VIEWPORT_MAX_HEIGHT_DP: Dp = 360.dp
val MUSCLE_3D_VIEWPORT_MIN_HEIGHT_DP: Dp = 200.dp
private val MUSCLE_3D_COMPACT_VIEWPORT_MAX_HEIGHT_DP: Dp = 200.dp
private val MUSCLE_3D_COMPACT_VIEWPORT_MIN_HEIGHT_DP: Dp = 140.dp
private val MUSCLE_3D_COMPACT_HEIGHT_BREAKPOINT_DP: Dp = 400.dp

/**
 * Fixed 3D viewport height capped at 360 dp on standard screens and proportionally smaller on short
 * screens so scrollable page area always remains outside the 3D surface (Condition 4).
 */
fun computeMuscle3dViewportHeight(availableHeight: Dp): Dp {
    return if (availableHeight < MUSCLE_3D_COMPACT_HEIGHT_BREAKPOINT_DP) {
        (availableHeight * 0.45f).coerceIn(
            minimumValue = MUSCLE_3D_COMPACT_VIEWPORT_MIN_HEIGHT_DP,
            maximumValue = MUSCLE_3D_COMPACT_VIEWPORT_MAX_HEIGHT_DP
        )
    } else {
        (availableHeight * 0.45f).coerceIn(
            minimumValue = MUSCLE_3D_VIEWPORT_MIN_HEIGHT_DP,
            maximumValue = MUSCLE_3D_VIEWPORT_MAX_HEIGHT_DP
        )
    }
}

/**
 * Fixed 3D studio palette backed by single-source tokens in `Color.kt`.
 * Non-targeted (NEUTRAL) meshes keep their native GLB materials untouched; only PRIMARY,
 * SECONDARY, and SELECTED receive tinted MaterialInstances with emissive glow.
 */
fun computeMuscle3dStylePalette(isDark: Boolean): Muscle3dStylePalette {
    val background = if (isDark) DarkMuscle3dBackground else LightMuscle3dBackground
    return Muscle3dStylePalette(
        backgroundArgb = background.toArgb(),
        secondaryArgb = Muscle3dSecondaryColor.toArgb(),
        primaryArgb = Muscle3dPrimaryColor.toArgb(),
        selectedArgb = Muscle3dSelectedColor.toArgb(),
        secondaryEmissiveScale = MUSCLE_3D_SECONDARY_EMISSIVE_SCALE,
        primaryEmissiveScale = MUSCLE_3D_PRIMARY_EMISSIVE_SCALE,
        selectedEmissiveScale = MUSCLE_3D_SELECTED_EMISSIVE_SCALE,
        volumeBand1Argb = Muscle3dVolumeBand1Color.toArgb(),
        volumeBand2Argb = Muscle3dVolumeBand2Color.toArgb(),
        volumeBand3Argb = Muscle3dVolumeBand3Color.toArgb(),
        volumeBand4Argb = Muscle3dVolumeBand4Color.toArgb(),
        volumeBand1EmissiveScale = MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE,
        volumeBand2EmissiveScale = MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE,
        volumeBand3EmissiveScale = MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE,
        volumeBand4EmissiveScale = MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE,
        volumeBand1SelectedEmissiveScale = MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE,
        volumeBand2SelectedEmissiveScale = MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE,
        volumeBand3SelectedEmissiveScale = MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE,
        volumeBand4SelectedEmissiveScale = MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE
    )
}

fun computeMuscle3dStylePalette(colorScheme: ColorScheme): Muscle3dStylePalette {
    return computeMuscle3dStylePalette(isDark = colorScheme.background.luminance() < 0.5f)
}

/**
 * Shared 2D | 3D segmented switch meeting >= 48 dp touch target and non-ellipsized text rules.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuscleMapModeSwitch(
    mode: MuscleMapDisplayMode,
    onModeSelected: (MuscleMapDisplayMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val segmentedColors = SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        inactiveContainerColor = MaterialTheme.colorScheme.surface,
        inactiveContentColor = MaterialTheme.colorScheme.onSurface,
        activeBorderColor = MaterialTheme.colorScheme.outline,
        inactiveBorderColor = MaterialTheme.colorScheme.outline
    )

    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("muscle_map_mode_switch")
    ) {
        SegmentedButton(
            selected = mode == MuscleMapDisplayMode.MODE_2D,
            onClick = { onModeSelected(MuscleMapDisplayMode.MODE_2D) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            colors = segmentedColors,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("muscle_map_mode_2d"),
            label = {
                Text(text = stringResource(R.string.muscle_map_mode_2d))
            }
        )
        SegmentedButton(
            selected = mode == MuscleMapDisplayMode.MODE_3D,
            onClick = { onModeSelected(MuscleMapDisplayMode.MODE_3D) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            colors = segmentedColors,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("muscle_map_mode_3d"),
            label = {
                Text(text = stringResource(R.string.muscle_map_mode_3d))
            }
        )
    }
}

/**
 * Shared layer-peeling note + restore switch used by both Workouts 3D and Exercise Detail 3D.
 * When [isPeelActive] is true, the covering region(s) in [peeledRegions] are hidden; toggling
 * the switch off immediately restores them in-memory.
 */
@Composable
fun Muscle3dLayerPeelRow(
    peeledRegions: Set<MuscleRegion>,
    isPeelActive: Boolean,
    onTogglePeel: (Boolean) -> Unit,
    rowTestTag: String,
    labelTestTag: String,
    switchTestTag: String,
    modifier: Modifier = Modifier
) {
    if (peeledRegions.isEmpty()) return
    val regionNames = peeledRegions.map { stringResource(it.titleRes) }.joinToString(", ")
    val switchDesc = stringResource(R.string.muscle_3d_peeled_switch_content_desc, regionNames)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = modifier
            .fillMaxWidth()
            .testTag(rowTestTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing12, vertical = Spacing8)
        ) {
            Text(
                text = stringResource(R.string.muscle_3d_peeled_note, regionNames),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .testTag(labelTestTag)
            )
            Spacer(modifier = Modifier.width(Spacing8))
            Switch(
                checked = isPeelActive,
                onCheckedChange = onTogglePeel,
                colors = appSwitchColors(),
                thumbContent = appSwitchThumbContent(isPeelActive),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = switchDesc }
                    .testTag(switchTestTag)
            )
        }
    }
}

/**
 * Shared region-level Isolate / Hide / Show all controls for Workouts 3D and Exercise Detail 3D.
 * Uses [FlowRow] so buttons wrap cleanly at 320 dp and fontScale 2.0 with >= 48 dp touch targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Muscle3dRegionVisibilityControls(
    activeRegion: MuscleRegion?,
    visibilityState: Muscle3dRegionVisibilityState,
    canShowAll: Boolean,
    onToggleIsolate: () -> Unit,
    onToggleHide: () -> Unit,
    onShowAll: () -> Unit,
    rowTestTag: String,
    isolateTestTag: String,
    hideTestTag: String,
    showAllTestTag: String,
    modifier: Modifier = Modifier
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing8),
        verticalArrangement = Arrangement.spacedBy(Spacing8),
        modifier = modifier
            .fillMaxWidth()
            .testTag(rowTestTag)
    ) {
        FilterChip(
            selected = visibilityState.isIsolated(activeRegion),
            enabled = activeRegion != null,
            onClick = onToggleIsolate,
            label = { Text(text = stringResource(R.string.muscle_3d_action_isolate)) },
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .testTag(isolateTestTag)
        )

        FilterChip(
            selected = visibilityState.isHidden(activeRegion),
            enabled = activeRegion != null,
            onClick = onToggleHide,
            label = { Text(text = stringResource(R.string.muscle_3d_action_hide)) },
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .testTag(hideTestTag)
        )

        OutlinedButton(
            onClick = onShowAll,
            enabled = canShowAll,
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .testTag(showAllTestTag)
        ) {
            Text(text = stringResource(R.string.muscle_3d_action_show_all))
        }
    }
}

/**
 * Inline fallback notice rendered above the 2D figure whenever 3D mode cannot load its assets.
 */
@Composable
fun Muscle3dFallbackErrorLine(
    error: Muscle3dBundleError,
    modifier: Modifier = Modifier
) {
    val message = when (error) {
        is Muscle3dBundleError.ModelMissing -> stringResource(R.string.muscle_3d_fallback_model_missing)
        is Muscle3dBundleError.ModelInvalid -> stringResource(R.string.muscle_3d_fallback_model_invalid)
        is Muscle3dBundleError.MapMissing -> stringResource(R.string.muscle_3d_fallback_map_missing)
        is Muscle3dBundleError.MapInvalid -> stringResource(R.string.muscle_3d_fallback_map_invalid)
        is Muscle3dBundleError.LoadFailed -> stringResource(R.string.muscle_3d_fallback_load_failed)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier
            .fillMaxWidth()
            .testTag("muscle_3d_fallback_message")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing8)
        )
    }
}
