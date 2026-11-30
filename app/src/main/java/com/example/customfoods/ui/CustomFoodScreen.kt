package com.example.customfoods.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.appSwitchColors
import com.example.ui.components.appSwitchThumbContent
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.ServingBasis
import com.example.foods.data.NutrientEntity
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomFoodScreen(
    viewModel: CustomFoodFormViewModel,
    onNavigateBack: () -> Unit,
    onFoodSaved: (String) -> Unit,
    onScanBarcodeClick: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.saveSuccessFoodId) {
        val savedId = uiState.saveSuccessFoodId
        if (savedId != null) {
            onFoodSaved(savedId)
        }
    }

    BackHandler {
        if (uiState.isDirty) {
            viewModel.showDiscardDialog()
        } else {
            onNavigateBack()
        }
    }

    if (uiState.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDiscardDialog() },
            title = { Text(stringResource(R.string.dialog_discard_custom_food_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.dialog_discard_custom_food_message))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissDiscardDialog()
                        onNavigateBack()
                    }
                ) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDiscardDialog() }) {
                    Text(stringResource(R.string.action_keep_editing))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (uiState.isEditMode) R.string.title_edit_custom_food else R.string.title_new_custom_food
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (uiState.isDirty) {
                                viewModel.showDiscardDialog()
                            } else {
                                onNavigateBack()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = { viewModel.onSave() },
                        enabled = uiState.isSaveEnabled,
                        modifier = Modifier
                            .padding(end = Spacing8)
                            .testTag("custom_food_save_button")
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = ScreenMaxWidth)
                    .imePadding()
                    .padding(horizontal = Spacing16)
                    .testTag("custom_food_list"),
                verticalArrangement = Arrangement.spacedBy(Spacing16)
            ) {
                item {
                    Spacer(modifier = Modifier.height(Spacing4))
                }

                // Edit Mode Warning Banner
                if (uiState.isEditMode) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            ),
                            shape = CardShape
                        ) {
                            Row(
                                modifier = Modifier.padding(Spacing16),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.warn_editing_past_days),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                // Section 1: Basics
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        shape = CardShape
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.section_basics),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            // Supplement Switch
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.label_is_supplement),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Switch(
                                    checked = uiState.isSupplement,
                                    onCheckedChange = { viewModel.onIsSupplementChanged(it) },
                                    colors = appSwitchColors(),
                                    thumbContent = appSwitchThumbContent(uiState.isSupplement),
                                    modifier = Modifier.testTag("supplement_switch")
                                )
                            }

                            // Food Name
                            val nameError = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_NAME) &&
                                uiState.validationResult.errors.contains(CustomFoodValidationError.EMPTY_NAME)

                            OutlinedTextField(
                                value = uiState.name,
                                onValueChange = { viewModel.onNameChange(it) },
                                label = { Text(stringResource(R.string.label_custom_food_name)) },
                                isError = nameError,
                                supportingText = if (nameError) {
                                    { Text(stringResource(R.string.custom_food_validation_empty_name)) }
                                } else null,
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_food_name_input")
                            )

                            // Category
                            OutlinedTextField(
                                value = uiState.category,
                                onValueChange = { viewModel.onCategoryChange(it) },
                                label = { Text(stringResource(R.string.label_custom_food_category)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_food_category_input")
                            )

                            // Supplement Form (only when supplement is checked)
                            if (uiState.isSupplement) {
                                OutlinedTextField(
                                    value = uiState.supplementForm,
                                    onValueChange = { viewModel.onSupplementFormChanged(it) },
                                    label = { Text(stringResource(R.string.label_supplement_form)) },
                                    placeholder = { Text(stringResource(R.string.hint_supplement_form)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supplement_form_field")
                                )
                            }

                            // Note
                            OutlinedTextField(
                                value = uiState.note,
                                onValueChange = { viewModel.onNoteChange(it) },
                                label = { Text(stringResource(R.string.label_custom_food_note)) },
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_food_note_input")
                            )

                            // Barcode (optional) + Scan button
                            val duplicateBarcodeError = uiState.duplicateBarcodeError
                            val barcodeSupportingText: (@Composable () -> Unit)? = if (duplicateBarcodeError != null) {
                                {
                                    Text(
                                        text = stringResource(
                                            R.string.error_duplicate_barcode,
                                            duplicateBarcodeError.existingFoodName
                                        ),
                                        modifier = Modifier.testTag("custom_food_barcode_error")
                                    )
                                }
                            } else null

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val fontScale = LocalDensity.current.fontScale
                                val stackVertically = maxWidth < 300.dp || fontScale >= 1.3f
                                val barcodeField: @Composable (Modifier) -> Unit = { fieldModifier ->
                                    OutlinedTextField(
                                        value = uiState.barcode,
                                        onValueChange = { viewModel.onBarcodeChange(it) },
                                        label = { Text(stringResource(R.string.label_custom_food_barcode)) },
                                        placeholder = { Text(stringResource(R.string.hint_custom_food_barcode)) },
                                        isError = duplicateBarcodeError != null,
                                        supportingText = barcodeSupportingText,
                                        trailingIcon = if (uiState.barcode.isNotEmpty()) {
                                            {
                                                IconButton(
                                                    onClick = { viewModel.onBarcodeChange("") },
                                                    modifier = Modifier.testTag("custom_food_clear_barcode_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Clear,
                                                        contentDescription = stringResource(R.string.action_clear_barcode)
                                                    )
                                                }
                                            }
                                        } else null,
                                        singleLine = true,
                                        modifier = fieldModifier.testTag("custom_food_barcode_input")
                                    )
                                }

                                if (stackVertically || onScanBarcodeClick == null) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(Spacing8)
                                    ) {
                                        barcodeField(Modifier.fillMaxWidth())
                                        if (onScanBarcodeClick != null) {
                                            OutlinedButton(
                                                onClick = onScanBarcodeClick,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = MinTouchTarget)
                                                    .testTag("custom_food_scan_barcode_button")
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_barcode_scanner),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(Spacing8))
                                                Text(
                                                    text = stringResource(R.string.action_scan_barcode),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        barcodeField(Modifier.weight(1f))
                                        OutlinedButton(
                                            onClick = onScanBarcodeClick,
                                            modifier = Modifier
                                                .padding(top = Spacing8)
                                                .heightIn(min = MinTouchTarget)
                                                .testTag("custom_food_scan_barcode_button")
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_barcode_scanner),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(Spacing4))
                                            Text(
                                                text = stringResource(R.string.action_scan_barcode),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            // Serving Basis (hidden when supplement)
                            if (!uiState.isSupplement) {
                                Text(
                                    text = stringResource(R.string.label_serving_basis),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                                ) {
                                    FilterChip(
                                        selected = uiState.servingBasis == ServingBasis.PER_100G,
                                        onClick = { viewModel.onServingBasisChange(ServingBasis.PER_100G) },
                                        label = { Text(stringResource(R.string.label_serving_basis_100g)) },
                                        enabled = !uiState.isEditMode,
                                        colors = FilterChipDefaults.filterChipColors(),
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = uiState.servingBasis == ServingBasis.PER_SERVING,
                                        onClick = { viewModel.onServingBasisChange(ServingBasis.PER_SERVING) },
                                        label = { Text(stringResource(R.string.label_serving_basis_serving)) },
                                        enabled = !uiState.isEditMode,
                                        colors = FilterChipDefaults.filterChipColors(),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Serving size (if per serving or supplement)
                            if (uiState.servingBasis == ServingBasis.PER_SERVING || uiState.isSupplement) {
                                val servingVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_SERVING)
                                val servingErrorText = when {
                                    !servingVisible -> null
                                    uiState.hasInvalidServingGrams -> stringResource(R.string.error_enter_valid_number)
                                    uiState.validationResult.errors.contains(CustomFoodValidationError.INVALID_SERVING) ||
                                        uiState.validationResult.errors.contains(CustomFoodValidationError.NEGATIVE_VALUE) ->
                                        stringResource(R.string.custom_food_validation_invalid_serving)
                                    else -> null
                                }

                                val servingLabel = if (uiState.isSupplement) {
                                    stringResource(R.string.label_serving_weight_supplement)
                                } else {
                                    stringResource(R.string.label_serving_size_g)
                                }

                                val supportingTextContent: (@Composable () -> Unit)? = if (servingErrorText != null) {
                                    { Text(servingErrorText) }
                                } else if (uiState.isSupplement) {
                                    { Text(stringResource(R.string.helper_serving_weight_supplement)) }
                                } else null

                                OutlinedTextField(
                                    value = uiState.servingGramsText,
                                    onValueChange = { viewModel.onServingGramsChange(it) },
                                    label = { Text(servingLabel) },
                                    isError = servingErrorText != null,
                                    supportingText = supportingTextContent,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("custom_food_serving_input")
                                )
                            }
                        }
                    }
                }

                // Section 2: Key Nutrition
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        shape = CardShape
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.section_nutrition),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            // Energy
                            val energyErrors = uiState.validationResult.errors
                            val energyVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_ENERGY)
                            val energyErrorText = when {
                                !energyVisible -> null
                                uiState.hasInvalidEnergy -> stringResource(R.string.error_enter_valid_number)
                                energyErrors.contains(CustomFoodValidationError.MISSING_ENERGY) ->
                                    stringResource(R.string.custom_food_validation_missing_energy)
                                energyErrors.contains(CustomFoodValidationError.ENERGY_EXCEEDS_MAXIMUM) ->
                                    stringResource(R.string.custom_food_validation_energy_exceeds_max)
                                energyErrors.contains(CustomFoodValidationError.NEGATIVE_VALUE) ->
                                    stringResource(R.string.custom_food_validation_negative_value)
                                else -> null
                            }

                            OutlinedTextField(
                                value = uiState.energyText,
                                onValueChange = { viewModel.onEnergyChange(it) },
                                label = { Text(stringResource(R.string.label_macro_energy_kcal)) },
                                isError = energyErrorText != null,
                                supportingText = energyErrorText?.let { { Text(it) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_food_energy_input")
                            )

                            // Macros Row 1: Protein & Carbs
                            val proteinVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_PROTEIN)
                            val proteinErrorText = if (proteinVisible && uiState.hasInvalidProtein) stringResource(R.string.error_enter_valid_number) else null

                            val carbsVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_CARBS)
                            val carbsErrorText = if (carbsVisible && uiState.hasInvalidCarbs) stringResource(R.string.error_enter_valid_number) else null

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing8)
                            ) {
                                OutlinedTextField(
                                    value = uiState.proteinText,
                                    onValueChange = { viewModel.onProteinChange(it) },
                                    label = { Text(stringResource(R.string.label_macro_protein_g)) },
                                    isError = proteinErrorText != null,
                                    supportingText = proteinErrorText?.let { { Text(it) } },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_food_protein_input")
                                )
                                OutlinedTextField(
                                    value = uiState.carbsText,
                                    onValueChange = { viewModel.onCarbsChange(it) },
                                    label = { Text(stringResource(R.string.label_macro_carbs_g)) },
                                    isError = carbsErrorText != null,
                                    supportingText = carbsErrorText?.let { { Text(it) } },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_food_carbs_input")
                                )
                            }

                            // Macros Row 2: Fat & Calculate Button
                            val fatVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_FAT)
                            val fatErrorText = if (fatVisible && uiState.hasInvalidFat) stringResource(R.string.error_enter_valid_number) else null

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = uiState.fatText,
                                    onValueChange = { viewModel.onFatChange(it) },
                                    label = { Text(stringResource(R.string.label_macro_fat_g)) },
                                    isError = fatErrorText != null,
                                    supportingText = fatErrorText?.let { { Text(it) } },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_food_fat_input")
                                )

                                OutlinedButton(
                                    onClick = { viewModel.calculateEnergyFromMacrosAction() },
                                    enabled = uiState.hasMacrosEntered,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp)
                                        .testTag("custom_food_calc_energy_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_calculate_energy_from_macros),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }

                            // Macros Exceed 100g Error
                            if (uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_MACROS) &&
                                uiState.validationResult.errors.contains(CustomFoodValidationError.MACROS_EXCEED_100G)
                            ) {
                                Text(
                                    text = stringResource(R.string.custom_food_validation_macros_exceed_100g),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            // Energy Mismatch Warning (>25%)
                            if (uiState.hasEnergyMacroMismatchWarning) {
                                val enteredE = uiState.parseFlexibleDouble(uiState.energyText) ?: 0.0
                                val calcE = uiState.calculatedEnergyFromMacros ?: 0.0
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                                    ),
                                    shape = RoundedCornerShape(Spacing8),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.custom_food_warning_energy_mismatch,
                                            calcE,
                                            enteredE
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(Spacing12)
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 3: Micronutrients (optional)
                val primaryMacroKeys = setOf("energy_kcal", "protein_g", "carbs_g", "fat_g")
                val micronutrients = uiState.catalogNutrients.filterNot { primaryMacroKeys.contains(it.key) }
                val query = uiState.micronutrientSearchQuery.trim().lowercase()
                val filteredMicros = if (query.isEmpty()) {
                    micronutrients
                } else {
                    micronutrients.filter { it.name.lowercase().contains(query) || it.group.lowercase().contains(query) }
                }

                val groupedMicros = filteredMicros.groupBy { it.group }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        shape = CardShape
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.section_micronutrients),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            if (uiState.isSupplement) {
                                Text(
                                    text = stringResource(R.string.helper_supplement_micronutrients),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("helper_supplement_micronutrients")
                                )
                            }

                            OutlinedTextField(
                                value = uiState.micronutrientSearchQuery,
                                onValueChange = { viewModel.onMicronutrientSearchQueryChange(it) },
                                placeholder = { Text(stringResource(R.string.search_micronutrients_placeholder)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null
                                    )
                                },
                                trailingIcon = {
                                    if (uiState.micronutrientSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.onMicronutrientSearchQueryChange("") }) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = stringResource(R.string.action_clear_filter)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_food_micronutrient_filter")
                            )

                            groupedMicros.forEach { (groupName, list) ->
                                val isExpanded = query.isNotEmpty() || uiState.expandedCategories.contains(groupName)
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    shape = RoundedCornerShape(Spacing8)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.toggleCategoryExpanded(groupName) }
                                                .padding(Spacing12),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = groupName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Icon(
                                                imageVector = Icons.Default.ArrowDropDown,
                                                contentDescription = stringResource(if (isExpanded) R.string.action_collapse else R.string.action_expand)
                                            )
                                        }

                                        AnimatedVisibility(visible = isExpanded) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = Spacing12, vertical = Spacing8),
                                                verticalArrangement = Arrangement.spacedBy(Spacing8)
                                            ) {
                                                list.forEach { nutrient ->
                                                    val currentValue = uiState.micronutrientValues[nutrient.key] ?: ""
                                                    val isMicroError = uiState.invalidMicronutrientKeys.contains(nutrient.key)
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.format_label_with_unit, nutrient.name, nutrient.unit),
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            OutlinedTextField(
                                                                value = currentValue,
                                                                onValueChange = { viewModel.onMicronutrientChange(nutrient.key, it) },
                                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                                singleLine = true,
                                                                isError = isMicroError,
                                                                modifier = Modifier
                                                                    .width(110.dp)
                                                                    .testTag("custom_nutrient_${nutrient.key}")
                                                            )
                                                        }
                                                        if (isMicroError) {
                                                            Text(
                                                                text = stringResource(R.string.error_enter_valid_number),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.error,
                                                                modifier = Modifier.padding(start = Spacing4, top = Spacing4)
                                                            )
                                                        }
                                                        if (nutrient.key == "sodium_mg" && !uiState.isSupplement) {
                                                            val limitText = uiState.maxSaltLabelGrams?.let { limit ->
                                                                if (limit % 1.0 == 0.0) {
                                                                    String.format(Locale.US, "%.0f", limit)
                                                                } else {
                                                                    String.format(Locale.US, "%.4f", limit).trimEnd('0').trimEnd('.')
                                                                }
                                                            } ?: ""
                                                            val saltErrorText = when (uiState.saltLabelError) {
                                                                SaltLabelError.NegativeValue -> stringResource(R.string.error_salt_label_negative)
                                                                SaltLabelError.InvalidNumber -> stringResource(R.string.error_salt_label_invalid_number)
                                                                SaltLabelError.TooLarge -> stringResource(R.string.error_salt_label_too_large, limitText)
                                                                null -> null
                                                            }
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(top = Spacing8)
                                                                    .testTag("custom_food_salt_label_container")
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.label_salt_from_label_g),
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(bottom = Spacing4)
                                                                )
                                                                OutlinedTextField(
                                                                    value = uiState.saltLabelText,
                                                                    onValueChange = { viewModel.onSaltLabelChange(it) },
                                                                    isError = saltErrorText != null,
                                                                    supportingText = {
                                                                        Text(
                                                                            text = saltErrorText ?: stringResource(R.string.helper_salt_from_label),
                                                                            modifier = Modifier.fillMaxWidth()
                                                                        )
                                                                    },
                                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                                    singleLine = true,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .testTag("custom_food_salt_label_input")
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 4: Portions
                item {
                    val portionErrors = uiState.validationResult.errors
                    val portionsVisible = uiState.isFieldVisibleError(CustomFoodFormUiState.FIELD_PORTIONS)
                    val portionErrorText = when {
                        !portionsVisible -> null
                        portionErrors.contains(CustomFoodValidationError.INVALID_PORTION) ->
                            stringResource(R.string.custom_food_validation_invalid_portion)
                        portionErrors.contains(CustomFoodValidationError.DUPLICATE_PORTION_LABEL) ->
                            stringResource(R.string.custom_food_validation_duplicate_portion)
                        else -> null
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        shape = CardShape
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.section_portions),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(
                                    onClick = { viewModel.addPortion() },
                                    modifier = Modifier.testTag("custom_food_add_portion_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(Spacing4))
                                    Text(stringResource(R.string.action_add_portion))
                                }
                            }

                            if (portionErrorText != null) {
                                Text(
                                    text = portionErrorText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            uiState.portions.forEachIndexed { index, portion ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = portion.label,
                                        onValueChange = { viewModel.updatePortion(portion.id, it, portion.gramsText) },
                                        label = { Text(stringResource(R.string.label_portion_name)) },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1.5f)
                                            .testTag("custom_food_portion_label_$index")
                                    )
                                    val isPortionGramInvalid = uiState.invalidPortionIds.contains(portion.id)
                                    val showPortionGramError = portionsVisible && isPortionGramInvalid
                                    OutlinedTextField(
                                        value = portion.gramsText,
                                        onValueChange = { viewModel.updatePortion(portion.id, portion.label, it) },
                                        label = { Text(stringResource(R.string.label_portion_grams)) },
                                        isError = showPortionGramError,
                                        supportingText = if (showPortionGramError) {
                                            { Text(stringResource(R.string.error_enter_valid_number)) }
                                        } else null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("custom_food_portion_grams_$index")
                                    )
                                    IconButton(
                                        onClick = { viewModel.removePortion(portion.id) },
                                        modifier = Modifier.testTag("custom_food_portion_delete_$index")
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_delete),
                                            contentDescription = stringResource(R.string.content_desc_delete_portion),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(Spacing24))
                }
            }
        }
    }
}
