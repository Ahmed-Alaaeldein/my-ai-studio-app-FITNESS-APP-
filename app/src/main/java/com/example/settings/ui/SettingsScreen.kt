package com.example.settings.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ThemeMode
import com.example.settings.domain.ActivityLevel
import com.example.settings.domain.BmrFormula
import com.example.settings.domain.HeightUnit
import com.example.settings.domain.Sex
import com.example.settings.domain.UnitConverters
import com.example.settings.domain.WeightGoal
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToTargets: () -> Unit,
    onNavigateToLicenses: () -> Unit = {},
    onNavigateToMuscle3dLab: () -> Unit = {},
    onNavigateToExportData: () -> Unit = {},
    onNavigateToBackupRestore: () -> Unit = {},
    onNavigateToHealthConnect: () -> Unit = {},
    onNavigateToDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentTheme by viewModel.themeMode.collectAsStateWithLifecycle()
    val profileSettings by viewModel.profileSettings.collectAsStateWithLifecycle()
    val isProfileSaved by viewModel.profileSaved.collectAsStateWithLifecycle()
    val calorieTarget by viewModel.calorieTargetKcal.collectAsStateWithLifecycle()
    val onlineBarcodeLookupEnabled by viewModel.onlineBarcodeLookupEnabled.collectAsStateWithLifecycle()
    val muscleMappingMode by viewModel.muscleMappingMode.collectAsStateWithLifecycle()
    val restTimerAutoStart by viewModel.restTimerAutoStart.collectAsStateWithLifecycle()
    val restTimerDefaultSeconds by viewModel.restTimerDefaultSeconds.collectAsStateWithLifecycle()
    val restTimerVibrate by viewModel.restTimerVibrate.collectAsStateWithLifecycle()
    val lastBackupTimestampMs by viewModel.lastBackupTimestampMs.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing16, vertical = Spacing8),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = ScreenMaxWidth)
                .testTag("settings_screen")
        ) {
            // Header with back arrow and title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(Spacing8))

                Text(
                    text = stringResource(R.string.title_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 1: Appearance
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_theme_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing16)
                ) {
                    Text(
                        text = stringResource(R.string.settings_section_appearance),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup()
                    ) {
                        ThemeOptionRow(
                            title = stringResource(R.string.theme_light),
                            selected = currentTheme == ThemeMode.LIGHT,
                            onClick = { viewModel.setThemeMode(ThemeMode.LIGHT) },
                            testTag = "theme_option_light"
                        )

                        Spacer(modifier = Modifier.height(Spacing8))

                        ThemeOptionRow(
                            title = stringResource(R.string.theme_dark),
                            selected = currentTheme == ThemeMode.DARK,
                            onClick = { viewModel.setThemeMode(ThemeMode.DARK) },
                            testTag = "theme_option_dark"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 2: Profile
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_profile_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_profile),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    // Sex row
                    val sexStr = if (profileSettings.sex == Sex.MALE) stringResource(R.string.label_male) else stringResource(R.string.label_female)
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_sex),
                        subtitle = stringResource(R.string.sex_reason_note),
                        value = sexStr,
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_sex"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Age row
                    val ageStr = profileSettings.ageYears?.toString() ?: stringResource(R.string.placeholder_en_dash)
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_age),
                        value = ageStr,
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_age"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Height row
                    val heightStr = if (profileSettings.heightCm != null) {
                        if (profileSettings.heightUnit == HeightUnit.CM) {
                            stringResource(R.string.format_cm_value, String.format(Locale.US, "%.1f", profileSettings.heightCm))
                        } else {
                            val (f, i) = UnitConverters.cmToFtIn(profileSettings.heightCm!!)
                            stringResource(R.string.format_ft_in_value, f, String.format(Locale.US, "%.1f", i))
                        }
                    } else stringResource(R.string.placeholder_en_dash)
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_height),
                        value = heightStr,
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_height"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Weight row
                    val weightStr = if (profileSettings.weightKg != null) {
                        if (profileSettings.weightUnit == WeightUnit.KG) {
                            stringResource(R.string.format_kg_value, String.format(Locale.US, "%.1f", profileSettings.weightKg))
                        } else {
                            stringResource(R.string.format_lb_value, String.format(Locale.US, "%.1f", UnitConverters.kgToLb(profileSettings.weightKg!!)))
                        }
                    } else stringResource(R.string.placeholder_en_dash)
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_weight),
                        value = weightStr,
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_weight"
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 3: Activity and Goal
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_activity_goal_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_activity_goal),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    // Activity Level row
                    val levelTitleRes = when (profileSettings.activityLevel) {
                        ActivityLevel.NO_ACTIVITY -> R.string.activity_no_activity
                        ActivityLevel.SEDENTARY -> R.string.activity_sedentary
                        ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_light
                        ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_moderate
                        ActivityLevel.VERY_ACTIVE -> R.string.activity_very
                        ActivityLevel.CUSTOM -> R.string.activity_custom
                    }
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_activity_level),
                        value = stringResource(levelTitleRes),
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_activity_level"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // BMR Formula row
                    val formulaTitleRes = if (profileSettings.bmrFormula == BmrFormula.MIFFLIN_ST_JEOR) {
                        R.string.formula_mifflin
                    } else {
                        R.string.formula_katch
                    }
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_bmr_formula),
                        value = stringResource(formulaTitleRes),
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_bmr_formula"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Weight Goal row
                    val goalTitle = when (profileSettings.goal) {
                        WeightGoal.MAINTAIN -> stringResource(R.string.goal_maintain)
                        WeightGoal.GAIN -> stringResource(R.string.settings_goal_rate_kg_wk, stringResource(R.string.goal_gain), profileSettings.goalRateKgPerWeek)
                        WeightGoal.LOSE -> stringResource(R.string.settings_goal_rate_kg_wk, stringResource(R.string.goal_lose), profileSettings.goalRateKgPerWeek)
                    }
                    SettingsNavigationRow(
                        title = stringResource(R.string.label_weight_goal),
                        value = goalTitle,
                        onClick = onNavigateToProfile,
                        testTag = "settings_row_weight_goal"
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 4: Daily Calorie Target
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_calorie_target_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_daily_target),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    val targetValueStr = (calorieTarget?.roundToInt() ?: 2000).toString()
                    val targetNote = if (calorieTarget != null && isProfileSaved) {
                        stringResource(R.string.settings_target_calculated)
                    } else {
                        stringResource(R.string.settings_target_default)
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing8)
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.format_kcal, targetValueStr),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("settings_target_value_text")
                            )
                            Text(
                                text = targetNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onNavigateToProfile,
                            shape = CardShape,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_recalculate_button")
                        ) {
                            Text(text = stringResource(R.string.action_recalculate))
                        }
                        OutlinedButton(
                            onClick = viewModel::resetCalorieTarget,
                            shape = CardShape,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_reset_target_button")
                        ) {
                            Text(text = stringResource(R.string.action_reset_target))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION: Nutrient Targets
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_nutrient_targets_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_targets),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_nutrient_targets_title),
                        subtitle = stringResource(R.string.settings_nutrient_targets_subtitle),
                        value = "",
                        onClick = onNavigateToTargets,
                        testTag = "settings_row_nutrient_targets"
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 5: Units
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_units_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_units),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    // Weight unit row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing8)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_units_weight),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing8)) {
                            FilterChip(
                                selected = profileSettings.weightUnit == WeightUnit.KG,
                                onClick = { viewModel.setWeightUnit(WeightUnit.KG) },
                                label = { Text(stringResource(R.string.unit_kg)) },
                                modifier = Modifier.testTag("unit_kg_chip")
                            )
                            FilterChip(
                                selected = profileSettings.weightUnit == WeightUnit.LB,
                                onClick = { viewModel.setWeightUnit(WeightUnit.LB) },
                                label = { Text(stringResource(R.string.unit_lb)) },
                                modifier = Modifier.testTag("unit_lb_chip")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Height unit row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing8)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_units_height),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing8)) {
                            FilterChip(
                                selected = profileSettings.heightUnit == HeightUnit.CM,
                                onClick = { viewModel.setHeightUnit(HeightUnit.CM) },
                                label = { Text(stringResource(R.string.unit_cm)) },
                                modifier = Modifier.testTag("unit_cm_chip")
                            )
                            FilterChip(
                                selected = profileSettings.heightUnit == HeightUnit.FT_IN,
                                onClick = { viewModel.setHeightUnit(HeightUnit.FT_IN) },
                                label = { Text(stringResource(R.string.unit_ft_in)) },
                                modifier = Modifier.testTag("unit_ft_in_chip")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION: Barcode scanner
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_scanner_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_barcode_scanner),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .clickable {
                                viewModel.setOnlineBarcodeLookupEnabled(!onlineBarcodeLookupEnabled)
                            }
                            .padding(vertical = Spacing4)
                            .testTag("settings_online_barcode_row")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_online_barcode_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.settings_online_barcode_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = onlineBarcodeLookupEnabled,
                            onCheckedChange = viewModel::setOnlineBarcodeLookupEnabled,
                            colors = appSwitchColors(),
                            thumbContent = appSwitchThumbContent(onlineBarcodeLookupEnabled),
                            modifier = Modifier.testTag("settings_online_barcode_switch")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION: Muscle mapping
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_muscle_mapping_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing16)
                ) {
                    Text(
                        text = stringResource(R.string.settings_section_muscle_mapping),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing4))

                    Text(
                        text = stringResource(R.string.settings_muscle_mapping_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(Spacing12))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup()
                    ) {
                        MuscleMappingOptionRow(
                            title = stringResource(R.string.settings_muscle_mapping_groups),
                            selected = muscleMappingMode == MuscleMappingMode.GROUPS,
                            onClick = { viewModel.setMuscleMappingMode(MuscleMappingMode.GROUPS) },
                            testTag = "muscle_mapping_option_groups"
                        )

                        Spacer(modifier = Modifier.height(Spacing8))

                        MuscleMappingOptionRow(
                            title = stringResource(R.string.settings_muscle_mapping_detailed),
                            selected = muscleMappingMode == MuscleMappingMode.DETAILED,
                            onClick = { viewModel.setMuscleMappingMode(MuscleMappingMode.DETAILED) },
                            testTag = "muscle_mapping_option_detailed"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION: Rest timer
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_rest_timer_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.rest_timer_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .clickable { viewModel.setRestTimerAutoStart(!restTimerAutoStart) }
                            .padding(vertical = Spacing4)
                            .testTag("settings_rest_timer_auto_start_row")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.rest_timer_setting_auto_start),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.rest_timer_setting_auto_start_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = restTimerAutoStart,
                            onCheckedChange = viewModel::setRestTimerAutoStart,
                            colors = appSwitchColors(),
                            thumbContent = appSwitchThumbContent(restTimerAutoStart),
                            modifier = Modifier.testTag("settings_rest_timer_auto_start_switch")
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = Spacing8)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rest_timer_duration_section")
                    ) {
                        Text(
                            text = stringResource(R.string.rest_timer_setting_default_duration),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(Spacing8))
                        val decDesc = stringResource(R.string.rest_timer_setting_decrease)
                        val incDesc = stringResource(R.string.rest_timer_setting_increase)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.adjustRestTimerDefaultSeconds(
                                        -com.example.settings.data.AppSettings.REST_TIMER_STEP_SECONDS
                                    )
                                },
                                enabled = restTimerDefaultSeconds > com.example.settings.data.AppSettings.REST_TIMER_MIN_SECONDS,
                                contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing8),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                    .semantics { contentDescription = decDesc }
                                    .testTag("settings_rest_timer_minus_15")
                            ) {
                                Text(
                                    text = stringResource(R.string.rest_timer_action_minus_15),
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.rest_timer_setting_duration_seconds,
                                    restTimerDefaultSeconds
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_rest_timer_duration_value")
                            )
                            OutlinedButton(
                                onClick = {
                                    viewModel.adjustRestTimerDefaultSeconds(
                                        com.example.settings.data.AppSettings.REST_TIMER_STEP_SECONDS
                                    )
                                },
                                enabled = restTimerDefaultSeconds < com.example.settings.data.AppSettings.REST_TIMER_MAX_SECONDS,
                                contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing8),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                    .semantics { contentDescription = incDesc }
                                    .testTag("settings_rest_timer_plus_15")
                            ) {
                                Text(
                                    text = stringResource(R.string.rest_timer_action_plus_15),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = Spacing8)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing12),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .clickable { viewModel.setRestTimerVibrate(!restTimerVibrate) }
                            .padding(vertical = Spacing4)
                            .testTag("settings_rest_timer_vibrate_row")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.rest_timer_setting_vibrate),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = stringResource(R.string.rest_timer_setting_vibrate_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = restTimerVibrate,
                            onCheckedChange = viewModel::setRestTimerVibrate,
                            colors = appSwitchColors(),
                            thumbContent = appSwitchThumbContent(restTimerVibrate),
                            modifier = Modifier.testTag("settings_rest_timer_vibrate_switch")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION: Data / Export
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_data_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_data),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_export_data),
                        subtitle = stringResource(R.string.settings_row_export_data_subtitle),
                        value = "",
                        onClick = onNavigateToExportData,
                        testTag = "settings_row_export_data"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val formattedLastBackup = com.example.backup.ui.formatTimestampForDisplay(lastBackupTimestampMs)
                    val backupSubtitle = if (formattedLastBackup != null) {
                        stringResource(R.string.settings_row_backup_restore_last_backup, formattedLastBackup)
                    } else {
                        stringResource(R.string.settings_row_backup_restore_no_backup)
                    }
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_backup_restore),
                        subtitle = backupSubtitle,
                        value = "",
                        onClick = onNavigateToBackupRestore,
                        testTag = "settings_row_backup_restore"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_health_connect),
                        subtitle = stringResource(R.string.settings_row_health_connect_subtitle),
                        value = "",
                        onClick = onNavigateToHealthConnect,
                        testTag = "settings_row_health_connect"
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // SECTION 6: About
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_about_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.settings_section_about),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(Spacing8))
                    Text(
                        text = stringResource(R.string.about_app_version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(Spacing4))
                    Text(
                        text = stringResource(R.string.about_nutrition_source),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(Spacing8))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(Spacing8))
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_licenses),
                        value = "",
                        onClick = onNavigateToLicenses,
                        testTag = "open_source_licenses_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_muscle_3d_lab),
                        value = "",
                        onClick = onNavigateToMuscle3dLab,
                        testTag = "settings_row_muscle_3d_lab"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_row_diagnostics),
                        subtitle = stringResource(R.string.settings_row_diagnostics_subtitle),
                        value = "",
                        onClick = onNavigateToDiagnostics,
                        testTag = "settings_row_diagnostics"
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing32))
        }
    }
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    testTag: String,
    subtitle: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClick = onClick)
            .padding(vertical = Spacing8)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(Spacing8))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ThemeOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            )
            .padding(horizontal = Spacing8, vertical = Spacing8)
            .testTag(testTag)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
    }
}

@Composable
private fun MuscleMappingOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            )
            .padding(horizontal = Spacing8, vertical = Spacing8)
            .testTag(testTag)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = Spacing8)
        )

        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
    }
}
