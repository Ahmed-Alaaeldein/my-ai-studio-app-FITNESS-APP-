package com.example.targets.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.targets.domain.MacroMode
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TargetsScreen(
    viewModel: TargetsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(uiState.snackbarMessageRes) {
        uiState.snackbarMessageRes?.let { resId ->
            snackbarHostState.showSnackbar(context.getString(resId))
            viewModel.clearSnackbarMessage()
        }
    }

    val categories = listOf("General", "Vitamins", "Minerals", "Carbohydrates", "Lipids", "Protein")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_nutrient_targets),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(MinTouchTarget)
                            .testTag("targets_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.showResetDialog(true) },
                        modifier = Modifier.testTag("reset_targets_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_reset),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.testTag("targets_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = Spacing16),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth),
                verticalArrangement = Arrangement.spacedBy(Spacing16)
            ) {
                // Banner if profile incomplete
                if (!uiState.isProfileComplete) {
                    item {
                        Card(
                            shape = CardShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Spacing8)
                                .testTag("targets_profile_prompt_banner")
                        ) {
                            Column(modifier = Modifier.padding(Spacing16)) {
                                Text(
                                    text = stringResource(R.string.targets_banner_missing_profile),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(Spacing8))
                                Button(
                                    onClick = onNavigateToProfile,
                                    shape = CardShape,
                                    modifier = Modifier.testTag("targets_profile_banner_button")
                                ) {
                                    Text(text = stringResource(R.string.action_profile_and_energy))
                                }
                            }
                        }
                    }
                }

                // Reference unavailable warning
                if (!uiState.isReferenceAvailable) {
                    item {
                        Card(
                            shape = CardShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("targets_ref_unavailable_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(Spacing16)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Text(
                                    text = stringResource(R.string.targets_reference_missing),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Card: Macro Targets
                item {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier.fillMaxWidth().testTag("macro_targets_card")
                    ) {
                        Column(modifier = Modifier.padding(Spacing16)) {
                            Text(
                                text = stringResource(R.string.targets_section_macro),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Spacer(modifier = Modifier.height(Spacing12))

                            // Segmented control: Percent vs Grams
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.fillMaxWidth().testTag("macro_mode_segmented_button")
                            ) {
                                SegmentedButton(
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    onClick = { viewModel.setMacroMode(MacroMode.PERCENT) },
                                    selected = uiState.macroSettings.mode == MacroMode.PERCENT,
                                    label = { Text(stringResource(R.string.macro_mode_percent)) },
                                    modifier = Modifier.testTag("macro_mode_percent_button")
                                )
                                SegmentedButton(
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    onClick = { viewModel.setMacroMode(MacroMode.GRAMS) },
                                    selected = uiState.macroSettings.mode == MacroMode.GRAMS,
                                    label = { Text(stringResource(R.string.macro_mode_grams)) },
                                    modifier = Modifier.testTag("macro_mode_grams_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(Spacing16))

                            // Macro rows (Protein, Carbs, Fat)
                            val macroRes = uiState.macroResult
                            if (macroRes != null) {
                                MacroRowsSection(
                                    mode = uiState.macroSettings.mode,
                                    macroSettings = uiState.macroSettings,
                                    macroResult = macroRes,
                                    calorieTarget = uiState.calorieTarget,
                                    onCustomProteinToggled = viewModel::setCustomProteinEnabled,
                                    onProteinChanged = viewModel::onProteinValueChanged,
                                    onFatChanged = viewModel::onFatValueChanged,
                                    onCarbsChanged = viewModel::onCarbsValueChanged
                                )

                                Spacer(modifier = Modifier.height(Spacing12))

                                // Total kcal line
                                val totalKcalStr = String.format(Locale.US, "%,.0f", macroRes.totalCalories)
                                val targetKcalStr = String.format(Locale.US, "%,.0f", uiState.calorieTarget)
                                val totalText = if (uiState.macroSettings.mode == MacroMode.GRAMS) {
                                    stringResource(R.string.macro_total_kcal_format, totalKcalStr, targetKcalStr)
                                } else {
                                    stringResource(R.string.macro_total_kcal_only_format, totalKcalStr)
                                }
                                Text(
                                    text = totalText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("macro_total_kcal_text")
                                )

                                // AMDR warnings
                                if (macroRes.amdrWarnings.isNotEmpty() || macroRes.isCarbsBelowRda) {
                                    Spacer(modifier = Modifier.height(Spacing8))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                        verticalArrangement = Arrangement.spacedBy(Spacing4),
                                        modifier = Modifier.fillMaxWidth().testTag("amdr_warnings_row")
                                    ) {
                                        macroRes.amdrWarnings.forEach { warning ->
                                            val macroName = when (warning.macro) {
                                                com.example.targets.domain.MacroType.PROTEIN -> stringResource(R.string.label_protein)
                                                com.example.targets.domain.MacroType.CARBS -> stringResource(R.string.label_carbs)
                                                com.example.targets.domain.MacroType.FAT -> stringResource(R.string.label_fat)
                                            }
                                            val warningText = if (warning.isBelow) {
                                                stringResource(
                                                    R.string.amdr_warning_below,
                                                    macroName,
                                                    warning.currentPercent,
                                                    warning.minPercent,
                                                    warning.maxPercent
                                                )
                                            } else {
                                                stringResource(
                                                    R.string.amdr_warning_above,
                                                    macroName,
                                                    warning.currentPercent,
                                                    warning.minPercent,
                                                    warning.maxPercent
                                                )
                                            }
                                            AssistChip(
                                                onClick = {},
                                                label = {
                                                    Text(
                                                        text = warningText,
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Default.Warning,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                colors = AssistChipDefaults.assistChipColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                                    labelColor = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            )
                                        }

                                        if (macroRes.isCarbsBelowRda) {
                                            val carbsWarningText = stringResource(
                                                R.string.amdr_warning_carbs_below_rda,
                                                macroRes.carbsGrams,
                                                macroRes.carbsRdaGrams
                                            )
                                            AssistChip(
                                                onClick = {},
                                                label = {
                                                    Text(
                                                        text = carbsWarningText,
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Default.Warning,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                colors = AssistChipDefaults.assistChipColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                                    labelColor = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(Spacing8))
                                Text(
                                    text = stringResource(R.string.macro_source_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Card: Highlighted Nutrients
                item {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier.fillMaxWidth().testTag("highlighted_nutrients_card")
                    ) {
                        Column(modifier = Modifier.padding(Spacing16)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.targets_section_highlighted),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.targets_highlighted_count, uiState.highlightedKeys.size, 8),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { viewModel.showHighlightedDialog(true) },
                                    modifier = Modifier.testTag("edit_highlighted_button")
                                ) {
                                    Text(stringResource(R.string.action_edit_highlighted))
                                }
                            }

                            Spacer(modifier = Modifier.height(Spacing8))

                            // Highlighted chips
                            val hlItems = uiState.nutrientRows.filter { uiState.highlightedKeys.contains(it.item.key) }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                verticalArrangement = Arrangement.spacedBy(Spacing8),
                                modifier = Modifier.fillMaxWidth().testTag("highlighted_chips_row")
                            ) {
                                hlItems.forEach { hl ->
                                    val targetStr = hl.effectiveTarget?.let { String.format(Locale.US, "%.1f %s", it, hl.item.unit) } ?: stringResource(R.string.targets_no_target)
                                    AssistChip(
                                        onClick = { viewModel.openHelpSheet(hl) },
                                        label = { Text(stringResource(R.string.targets_highlighted_chip_format, hl.item.name, targetStr)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Category Tabs
                item {
                    ScrollableTabRow(
                        selectedTabIndex = uiState.selectedTab,
                        edgePadding = 0.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().testTag("targets_category_tabs")
                    ) {
                        categories.forEachIndexed { index, cat ->
                            val catTitle = when (cat) {
                                "General" -> stringResource(R.string.category_general)
                                "Vitamins" -> stringResource(R.string.category_vitamins)
                                "Minerals" -> stringResource(R.string.category_minerals)
                                "Carbohydrates" -> stringResource(R.string.category_carbohydrates)
                                "Lipids" -> stringResource(R.string.category_lipids)
                                "Protein" -> stringResource(R.string.category_protein)
                                else -> cat
                            }
                            Tab(
                                selected = uiState.selectedTab == index,
                                onClick = { viewModel.setSelectedTab(index) },
                                text = { Text(catTitle) },
                                modifier = Modifier.testTag("tab_${cat.lowercase(Locale.US)}")
                            )
                        }
                    }
                }

                // Nutrient rows for the selected category tab
                val currentCategory = categories[uiState.selectedTab]
                val tabNutrients = uiState.nutrientRows.filter { it.item.group.equals(currentCategory, ignoreCase = true) }
                // Nutrients with hasData = true first, hasData = false at the bottom
                val sortedNutrients = tabNutrients.sortedWith(
                    compareBy<NutrientRowUiState> { !it.item.hasData }
                        .thenBy { it.item.displayOrder }
                )

                items(sortedNutrients, key = { it.item.key }) { rowState ->
                    NutrientRowCard(
                        row = rowState,
                        onTargetChanged = { text -> viewModel.onTargetValueChanged(rowState.item.key, text) },
                        onMaxChanged = { text -> viewModel.onMaxValueChanged(rowState.item.key, text) },
                        onCustomToggled = { enabled -> viewModel.onCustomToggled(rowState.item.key, enabled) },
                        onVisibleToggled = { viewModel.onVisibleToggled(rowState.item.key) },
                        onHelpClicked = { viewModel.openHelpSheet(rowState) },
                        onNavigateToProfile = onNavigateToProfile
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(Spacing24))
                }
            }
        }
    }

    // Help Bottom Sheet
    if (uiState.helpItem != null) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = viewModel::closeHelpSheet,
            sheetState = sheetState,
            modifier = Modifier.testTag("nutrient_help_bottom_sheet")
        ) {
            NutrientHelpSheetContent(
                row = uiState.helpItem!!,
                onDismiss = viewModel::closeHelpSheet
            )
        }
    }

    // Highlighted Nutrients Dialog
    if (uiState.showHighlightedDialog) {
        HighlightedNutrientsDialog(
            catalog = uiState.catalog,
            selectedKeys = uiState.highlightedKeys,
            onToggleKey = viewModel::toggleHighlightedNutrient,
            onDismiss = { viewModel.showHighlightedDialog(false) }
        )
    }

    // Reset Confirmation Dialog
    if (uiState.showResetDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.showResetDialog(false) },
            title = { Text(stringResource(R.string.reset_targets_confirm_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.reset_targets_confirm_message))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::resetAllTargets,
                    modifier = Modifier.testTag("confirm_reset_targets_button")
                ) {
                    Text(
                        stringResource(R.string.action_reset),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.showResetDialog(false) }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("reset_targets_confirm_dialog")
        )
    }
}

@Composable
fun MacroRowsSection(
    mode: MacroMode,
    macroSettings: com.example.targets.domain.MacroTargetSettings,
    macroResult: com.example.targets.domain.MacroCalculationResult,
    calorieTarget: Double,
    onCustomProteinToggled: (Boolean) -> Unit,
    onProteinChanged: (String) -> Unit,
    onFatChanged: (String) -> Unit,
    onCarbsChanged: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing12),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Protein Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_protein),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(
                        text = stringResource(
                            R.string.targets_macro_grams_percent,
                            String.format(Locale.US, "%.1f", macroResult.proteinGrams),
                            String.format(Locale.US, "%.0f", macroResult.proteinPercent)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = Spacing4)
                ) {
                    Text(
                        text = stringResource(R.string.macro_custom_protein),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    Switch(
                        checked = macroSettings.proteinCustom,
                        onCheckedChange = onCustomProteinToggled,
                        colors = appSwitchColors(),
                        thumbContent = appSwitchThumbContent(macroSettings.proteinCustom),
                        modifier = Modifier.testTag("custom_protein_switch")
                    )
                }
            }

            if (macroSettings.proteinCustom) {
                var textVal by remember(macroSettings.proteinValue, mode) {
                    mutableStateOf(
                        macroSettings.proteinValue?.let { String.format(Locale.US, "%.1f", it) } ?: ""
                    )
                }
                OutlinedTextField(
                    value = textVal,
                    onValueChange = {
                        textVal = it
                        onProteinChanged(it)
                    },
                    label = { Text(if (mode == MacroMode.PERCENT) stringResource(R.string.unit_percent) else stringResource(R.string.unit_grams)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.width(100.dp).testTag("custom_protein_input")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Carbs Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.category_carbohydrates),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(
                        R.string.targets_macro_grams_percent,
                        String.format(Locale.US, "%.1f", macroResult.carbsGrams),
                        String.format(Locale.US, "%.0f", macroResult.carbsPercent)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (mode == MacroMode.PERCENT) {
                    Text(
                        text = stringResource(R.string.macro_carbs_derived_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (mode == MacroMode.GRAMS) {
                var textVal by remember(macroSettings.gramsModeValues.carbsG) {
                    mutableStateOf(String.format(Locale.US, "%.1f", macroSettings.gramsModeValues.carbsG))
                }
                OutlinedTextField(
                    value = textVal,
                    onValueChange = {
                        textVal = it
                        onCarbsChanged(it)
                    },
                    label = { Text(stringResource(R.string.unit_grams)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.width(100.dp).testTag("carbs_grams_input")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Fat Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.label_fat),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(
                        R.string.targets_macro_grams_percent,
                        String.format(Locale.US, "%.1f", macroResult.fatGrams),
                        String.format(Locale.US, "%.0f", macroResult.fatPercent)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFC5AB79) // Fat token
                )
            }

            var fatTextVal by remember(macroSettings.fatPercent, macroSettings.gramsModeValues.fatG, mode) {
                mutableStateOf(
                    if (mode == MacroMode.PERCENT) {
                        String.format(Locale.US, "%.0f", macroSettings.fatPercent)
                    } else {
                        String.format(Locale.US, "%.1f", macroSettings.gramsModeValues.fatG)
                    }
                )
            }
            OutlinedTextField(
                value = fatTextVal,
                onValueChange = {
                    fatTextVal = it
                    onFatChanged(it)
                },
                label = { Text(if (mode == MacroMode.PERCENT) stringResource(R.string.unit_percent) else stringResource(R.string.unit_grams)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(100.dp).testTag("fat_input_field")
            )
        }
    }
}

@Composable
fun NutrientRowCard(
    row: NutrientRowUiState,
    onTargetChanged: (String) -> Unit,
    onMaxChanged: (String) -> Unit,
    onCustomToggled: (Boolean) -> Unit,
    onVisibleToggled: () -> Unit,
    onHelpClicked: () -> Unit,
    onNavigateToProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDimmed = !row.item.hasData
    val alphaModifier = if (isDimmed) Modifier.alpha(0.6f) else Modifier

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = modifier
            .fillMaxWidth()
            .then(alphaModifier)
            .testTag("nutrient_row_${row.item.key}")
    ) {
        Column(modifier = Modifier.padding(Spacing16)) {
            // Header: Name, Unit, Info icon
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = row.item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(
                        text = stringResource(R.string.format_parenthesized, row.item.unit),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onHelpClicked,
                    modifier = Modifier.size(MinTouchTarget).testTag("help_button_${row.item.key}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = stringResource(R.string.targets_help_for_nutrient, row.item.name),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (isDimmed) {
                Text(
                    text = stringResource(R.string.nutrient_no_database_values),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing8)
                )
            }

            // Energy read-only row
            if (row.isEnergyRow) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing8)
                ) {
                    Column {
                        Text(
                            text = stringResource(
                                R.string.targets_daily_target_kcal,
                                row.effectiveTarget?.roundToInt() ?: 2000
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.targets_calorie_configured_in_profile),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = onNavigateToProfile,
                        modifier = Modifier.testTag("set_in_profile_button")
                    ) {
                        Text(stringResource(R.string.action_set_in_profile))
                    }
                }
                return@Column
            }

            // Macro read-only row
            if (row.isMacroRow) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing8)
                ) {
                    Column {
                        val gStr = row.effectiveTarget?.let {
                            stringResource(R.string.format_nutrient_value, String.format(Locale.US, "%.1f", it), stringResource(R.string.unit_grams))
                        } ?: stringResource(R.string.placeholder_em_dash)
                        Text(
                            text = stringResource(R.string.targets_daily_target_value, gStr),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.macro_edit_in_macro_card),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                return@Column
            }

            // Regular nutrient: Target and Max fields
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing4)
            ) {
                // Daily Target field
                var targetText by remember(row.setting.target, row.effectiveTarget, row.setting.targetCustom) {
                    val v = if (row.setting.targetCustom) row.setting.target else row.effectiveTarget
                    mutableStateOf(v?.let { String.format(Locale.US, "%.1f", it) } ?: "")
                }

                OutlinedTextField(
                    value = targetText,
                    onValueChange = {
                        targetText = it
                        onTargetChanged(it)
                    },
                    label = { Text(stringResource(R.string.label_daily_target)) },
                    placeholder = {
                        if (row.defaultInfo?.defaultTarget == null) {
                            Text(stringResource(R.string.nutrient_no_published_reference), style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("target_input_${row.item.key}")
                )

                // Max Threshold field
                var maxText by remember(row.setting.max, row.effectiveMax, row.setting.maxCustom) {
                    val v = if (row.setting.maxCustom) row.setting.max else row.effectiveMax
                    mutableStateOf(v?.let { String.format(Locale.US, "%.1f", it) } ?: "")
                }

                val maxLabel = when {
                    row.setting.maxCustom -> stringResource(R.string.label_max_threshold)
                    row.item.key == "sodium_mg" -> stringResource(R.string.label_cdrr_max)
                    row.defaultInfo?.defaultMax != null -> stringResource(R.string.label_ul_max)
                    else -> stringResource(R.string.label_max_threshold)
                }

                OutlinedTextField(
                    value = maxText,
                    onValueChange = {
                        maxText = it
                        onMaxChanged(it)
                    },
                    label = { Text(maxLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("max_input_${row.item.key}")
                )
            }

            Spacer(modifier = Modifier.height(Spacing8))

            // Switches: Custom & Visible
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_custom),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    val isCustomOn = row.setting.targetCustom || row.setting.maxCustom
                    Switch(
                        checked = isCustomOn,
                        onCheckedChange = onCustomToggled,
                        colors = appSwitchColors(),
                        thumbContent = appSwitchThumbContent(isCustomOn),
                        modifier = Modifier.testTag("custom_switch_${row.item.key}")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_visible),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    Switch(
                        checked = row.setting.visible,
                        onCheckedChange = { onVisibleToggled() },
                        colors = appSwitchColors(),
                        thumbContent = appSwitchThumbContent(row.setting.visible),
                        modifier = Modifier.testTag("visible_switch_${row.item.key}")
                    )
                }
            }
        }
    }
}

@Composable
fun NutrientHelpSheetContent(
    row: NutrientRowUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(Spacing24)
            .testTag("help_sheet_content")
    ) {
        Text(
            text = row.item.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.help_unit_and_group, row.item.unit, row.item.group),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(Spacing16))

        // Reference type
        val refType = when (row.defaultInfo?.targetType) {
            "RDA" -> stringResource(R.string.help_type_rda)
            "AI" -> stringResource(R.string.help_type_ai)
            else -> stringResource(R.string.help_type_none)
        }
        Text(
            text = stringResource(R.string.help_reference_type, refType),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )

        // Band
        if (row.defaultInfo?.band != null) {
            Spacer(modifier = Modifier.height(Spacing4))
            Text(
                text = stringResource(R.string.help_reference_band_line, row.defaultInfo.band),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // Note
        if (!row.defaultInfo?.note.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(Spacing8))
            Text(
                text = stringResource(R.string.help_reference_notes, row.defaultInfo!!.note),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // UL scope notes
        if (row.defaultInfo?.ulScope == "supplement_only") {
            Spacer(modifier = Modifier.height(Spacing8))
            Text(
                text = stringResource(R.string.help_supplement_only_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        } else if (row.defaultInfo?.ulScope == "preformed_vitamin_A") {
            Spacer(modifier = Modifier.height(Spacing8))
            Text(
                text = stringResource(R.string.help_preformed_vitamin_a_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(Spacing24))

        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().testTag("help_sheet_close_button")
        ) {
            Text(stringResource(R.string.action_close))
        }
    }
}
