package com.example.foods.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.diary.data.MealType
import com.example.foods.domain.SaltEquivalent
import com.example.foods.domain.ServingCalculator
import com.example.ui.COMPACT_HEIGHT_BREAKPOINT
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.DividerThickness
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import kotlinx.coroutines.flow.collectLatest

private val CATEGORY_ORDER = listOf(
    "General",
    "Vitamins",
    "Minerals",
    "Carbohydrates",
    "Lipids",
    "Protein"
)

@StringRes
private fun getCategoryStringRes(category: String): Int {
    return when (category) {
        "General" -> R.string.category_general
        "Vitamins" -> R.string.category_vitamins
        "Minerals" -> R.string.category_minerals
        "Carbohydrates" -> R.string.category_carbohydrates
        "Lipids" -> R.string.category_lipids
        "Protein" -> R.string.category_protein
        else -> R.string.category_general
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodDetailScreen(
    viewModel: FoodDetailViewModel,
    onNavigateBack: () -> Unit,
    onCreateCustomFood: (String) -> Unit = {},
    onEditCustomFood: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var isUnitDropdownExpanded by remember { mutableStateOf(false) }
    var expandedCategories by rememberSaveable { mutableStateOf(listOf("General")) }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is FoodDetailEvent.AddedToDiary -> {
                    val mealLabel = context.getString(MealType.fromName(event.mealName).labelRes)
                    val message = context.getString(R.string.msg_added_to_diary, event.foodName, mealLabel)
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    onNavigateBack()
                }
                is FoodDetailEvent.Error -> {
                    Toast.makeText(context, context.getString(event.messageResId), Toast.LENGTH_SHORT).show()
                    onNavigateBack()
                }
            }
        }
    }

    val availableUnits = remember(uiState.portions) {
        val list = mutableListOf("g", "oz")
        uiState.portions.forEach { portion ->
            list.add(portion.label)
        }
        list
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < COMPACT_HEIGHT_BREAKPOINT
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing16, vertical = Spacing8),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth)
            ) {
            // Header with Back button, Title, and Action
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("food_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(
                        text = stringResource(R.string.title_food_detail),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (uiState.isCustomFood) {
                    Button(
                        onClick = { uiState.food?.id?.let { onEditCustomFood(it) } },
                        modifier = Modifier.testTag("custom_food_edit_button")
                    ) {
                        Text(stringResource(R.string.action_edit_food))
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing12))

            // Food Name & SAMPLE DATA Badge
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("food_detail_header_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiState.food?.description ?: "",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )

                        if (uiState.food?.source == "SAMPLE") {
                            Spacer(modifier = Modifier.width(Spacing8))
                            Box(
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(Spacing4)
                                    )
                                    .padding(horizontal = Spacing8, vertical = Spacing4)
                                    .testTag("sample_data_badge")
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_sample_data),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        } else if (uiState.isCustomFood) {
                            Spacer(modifier = Modifier.width(Spacing8))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing4)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(Spacing4)
                                        )
                                        .padding(horizontal = Spacing8, vertical = Spacing4)
                                        .testTag("custom_data_badge")
                                ) {
                                    Text(
                                        text = stringResource(R.string.badge_custom),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }

                                if (uiState.isSupplement) {
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(Spacing4)
                                            )
                                            .padding(horizontal = Spacing8, vertical = Spacing4)
                                            .testTag("supplement_detail_badge")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.badge_supplement),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.isCustomFood && uiState.isEstimateRecipe) {
                        Spacer(modifier = Modifier.height(Spacing4))
                        Text(
                            text = stringResource(R.string.recipe_detail_estimate_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("food_detail_estimate_note")
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing8))

                    val categoryText = if (uiState.isSupplement) {
                        val form = uiState.supplementForm
                        if (!form.isNullOrBlank()) {
                            stringResource(R.string.food_detail_source_supplement_format, form)
                        } else {
                            stringResource(R.string.food_detail_source_supplement_no_form)
                        }
                    } else {
                        uiState.food?.category ?: ""
                    }

                    Text(
                        text = categoryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("food_detail_category_text")
                    )
                }
            }

            if (!uiState.isCustomFood && uiState.food != null) {
                Spacer(modifier = Modifier.height(Spacing8))
                OutlinedButton(
                    onClick = { onCreateCustomFood(uiState.food?.id ?: "") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_custom_from_this_button")
                ) {
                    Text(stringResource(R.string.action_create_custom_from_this))
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Amount, Unit, and Grams calculation
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("serving_selection_card")
            ) {
                Column(modifier = Modifier.padding(Spacing16)) {
                    Text(
                        text = stringResource(R.string.label_amount),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = uiState.amountInput,
                            onValueChange = viewModel::onAmountChanged,
                            isError = !uiState.isAmountValid,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = CardShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("amount_input_field")
                        )

                        Spacer(modifier = Modifier.width(Spacing8))

                        // Unit Dropdown
                        Box {
                            OutlinedButton(
                                onClick = { isUnitDropdownExpanded = true },
                                shape = CardShape,
                                border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.testTag("unit_dropdown_button")
                            ) {
                                Text(
                                    text = uiState.selectedUnit,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(Spacing4))
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            DropdownMenu(
                                expanded = isUnitDropdownExpanded,
                                onDismissRequest = { isUnitDropdownExpanded = false },
                                modifier = if (isCompactHeight) Modifier.heightIn(max = 200.dp) else Modifier
                            ) {
                                availableUnits.forEach { unit ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = unit,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        onClick = {
                                            viewModel.onUnitSelected(unit)
                                            isUnitDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!uiState.isAmountValid) {
                        Spacer(modifier = Modifier.height(Spacing4))
                        Text(
                            text = stringResource(R.string.error_invalid_amount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing12))

                    // Calculated grams display with format string
                    Text(
                        text = stringResource(R.string.format_equals_grams, ServingCalculator.formatGramsDisplay(uiState.calculatedGrams)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("calculated_grams_text")
                    )

                    Spacer(modifier = Modifier.height(Spacing16))

                    // Meal Type selector
                    Text(
                        text = stringResource(R.string.label_meal),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        verticalArrangement = Arrangement.spacedBy(Spacing8),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("meal_chips_container")
                    ) {
                        MealType.entries.forEach { meal ->
                            val isSelected = uiState.selectedMeal == meal
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.onMealSelected(meal) },
                                label = { Text(stringResource(meal.labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outline,
                                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                                    borderWidth = CardBorderWidth
                                ),
                                modifier = Modifier.testTag("meal_chip_${meal.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            // Add to Diary button
            Button(
                onClick = viewModel::addToDiary,
                enabled = uiState.isAmountValid && uiState.food != null,
                shape = CardShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_to_diary_button")
            ) {
                Text(
                    text = stringResource(R.string.action_add_to_diary),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(Spacing24))

            // Live Nutrients table grouped by nutrient group
            Text(
                text = stringResource(R.string.section_nutrition_facts),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(Spacing12))

            CATEGORY_ORDER.forEach { category ->
                val items = uiState.groupedNutrients[category] ?: emptyList()
                if (items.isNotEmpty()) {
                    val isExpanded = category in expandedCategories
                    val reportedCount = items.count { it.amount != null }

                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Spacing12)
                            .testTag("nutrient_group_$category")
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedCategories = if (isExpanded) {
                                            expandedCategories - category
                                        } else {
                                            expandedCategories + category
                                        }
                                    }
                                    .padding(Spacing16)
                                    .testTag("nutrient_group_header_$category")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                                ) {
                                    Text(
                                        text = stringResource(getCategoryStringRes(category)),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.format_category_nutrient_count, reportedCount),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.rotate(if (isExpanded) 180f else 0f)
                                )
                            }

                            if (isExpanded) {
                                Column(
                                    modifier = Modifier.padding(
                                        start = Spacing16,
                                        end = Spacing16,
                                        bottom = Spacing16
                                    )
                                ) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        thickness = DividerThickness,
                                        modifier = Modifier.padding(bottom = Spacing8)
                                    )
                                    items.forEachIndexed { index, nutrient ->
                                        if (index > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                thickness = DividerThickness,
                                                modifier = Modifier.padding(vertical = Spacing8)
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = nutrient.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = Spacing8)
                                            )
                                            val valueText = if (nutrient.formattedDisplay == "–" || nutrient.amount == null) {
                                                "–"
                                            } else {
                                                stringResource(
                                                    R.string.format_nutrient_value,
                                                    nutrient.formattedDisplay,
                                                    nutrient.unit
                                                )
                                            }
                                            Text(
                                                text = valueText,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        val saltNum = if (nutrient.key == "sodium_mg") {
                                            SaltEquivalent.formatSaltGramsValue(nutrient.saltEquivalentGrams)
                                        } else {
                                            null
                                        }
                                        if (saltNum != null) {
                                            val saltValueText = stringResource(
                                                R.string.format_nutrient_value,
                                                saltNum,
                                                stringResource(R.string.unit_grams)
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = Spacing4)
                                                    .semantics(mergeDescendants = true) {}
                                                    .testTag("nutrient_salt_equivalent_row")
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.label_salt_equivalent),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = Spacing8)
                                                )
                                                Text(
                                                    text = saltValueText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

            Spacer(modifier = Modifier.height(Spacing24))

            // Source attribution footer
            if (uiState.isCustomFood) {
                Text(
                    text = stringResource(R.string.source_custom_food),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("food_detail_custom_source")
                )
            } else {
                Text(
                    text = stringResource(R.string.attribution_usda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(Spacing32))
        }
    }
    }
}
