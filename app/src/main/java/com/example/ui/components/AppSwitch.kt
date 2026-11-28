package com.example.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Token palette used by [appSwitchColors], exposed as pure data so unit tests
 * can verify Light and Dark WCAG contrast ratios directly without Composition overhead.
 */
data class AppSwitchColorTokens(
    val checkedThumbColor: Color,
    val checkedTrackColor: Color,
    val checkedBorderColor: Color,
    val checkedIconColor: Color,
    val uncheckedThumbColor: Color,
    val uncheckedTrackColor: Color,
    val uncheckedBorderColor: Color
)

fun computeAppSwitchColorTokens(colorScheme: ColorScheme): AppSwitchColorTokens =
    AppSwitchColorTokens(
        checkedThumbColor = colorScheme.onPrimary,
        checkedTrackColor = colorScheme.primary,
        checkedBorderColor = Color.Transparent,
        checkedIconColor = colorScheme.primary,
        uncheckedThumbColor = colorScheme.onSurfaceVariant,
        uncheckedTrackColor = colorScheme.surfaceContainerLow,
        uncheckedBorderColor = colorScheme.onSurfaceVariant
    )

@Composable
fun appSwitchColors(
    colorScheme: ColorScheme = MaterialTheme.colorScheme
): SwitchColors {
    val tokens = computeAppSwitchColorTokens(colorScheme)
    return SwitchDefaults.colors(
        checkedThumbColor = tokens.checkedThumbColor,
        checkedTrackColor = tokens.checkedTrackColor,
        checkedBorderColor = tokens.checkedBorderColor,
        checkedIconColor = tokens.checkedIconColor,
        uncheckedThumbColor = tokens.uncheckedThumbColor,
        uncheckedTrackColor = tokens.uncheckedTrackColor,
        uncheckedBorderColor = tokens.uncheckedBorderColor
    )
}

fun appSwitchThumbContent(checked: Boolean): (@Composable () -> Unit)? =
    if (checked) {
        {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize)
            )
        }
    } else {
        null
    }
