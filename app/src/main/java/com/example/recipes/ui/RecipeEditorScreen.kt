package com.example.recipes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.recipes.domain.MAX_RECIPE_INGREDIENTS
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing6
import com.example.ui.theme.Spacing8
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(
    viewModel: RecipeEditorViewModel,
    onNavigateBack: () -> Unit,
    onSaved: (foodId: String, isEditMode: Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RecipeEditorEvent.Saved -> onSaved(event.foodId, event.isEditMode)
                RecipeEditorEvent.NavigateBack -> onNavigateBack()
            }
        }
    }

    BackHandler(
        enabled = !uiState.isPickerOpen && !uiState.showDiscardDialog && !uiState.showEditConfirmDialog
    ) {
        viewModel.onBackClicked()
    }

    if (uiState.showDiscardDialog) {
        RecipeScrollableConfirmDialog(
            title = stringResource(R.string.recipe_dialog_discard_title),
            message = stringResource(R.string.recipe_dialog_discard_message),
            confirmLabel = stringResource(R.string.action_discard),
            dismissLabel = stringResource(R.string.action_keep_editing),
            isDestructiveConfirm = true,
            dialogTag = "recipe_discard_dialog",
            confirmTag = "recipe_discard_confirm_button",
            dismissTag = "recipe_discard_keep_button",
            onConfirm = viewModel::confirmDiscard,
            onDismiss = viewModel::dismissDiscardDialog
        )
    }

    if (uiState.showEditConfirmDialog) {
        RecipeScrollableConfirmDialog(
            title = stringResource(R.string.recipe_dialog_edit_confirm_title),
            message = stringResource(R.string.recipe_dialog_edit_confirm_message),
            confirmLabel = stringResource(R.string.recipe_action_save_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            isDestructiveConfirm = false,
            dialogTag = "recipe_edit_confirm_dialog",
            confirmTag = "recipe_edit_confirm_button",
            dismissTag = "recipe_edit_cancel_button",
            onConfirm = viewModel::confirmEditSave,
            onDismiss = viewModel::dismissEditConfirmDialog
        )
    }

    if (uiState.isPickerOpen) {
        RecipePickerDialog(
            query = uiState.pickerQuery,
            results = uiState.pickerResults,
            onQueryChange = viewModel::onPickerQueryChange,
            onDismiss = viewModel::closeIngredientPicker,
            onSelectFood = { item -> viewModel.onIngredientPicked(item.food) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (uiState.isEditMode) R.string.recipe_title_edit else R.string.recipe_title_new
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = viewModel::onBackClicked,
                        enabled = !uiState.isSaving,
                        modifier = Modifier.testTag("recipe_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = viewModel::onSaveClicked,
                        enabled = uiState.isSaveButtonEnabled,
                        modifier = Modifier
                            .padding(end = Spacing8)
                            .testTag("recipe_save_button")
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
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.isNotFound -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = ScreenMaxWidth)
                            .padding(Spacing16),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateCard(
                            title = stringResource(R.string.recipe_not_found_title),
                            subtitle = stringResource(R.string.recipe_not_found_message),
                            icon = painterResource(R.drawable.ic_tab_foods),
                            modifier = Modifier.testTag("recipe_not_found_card")
                        )
                    }
                }
                else -> {
                    RecipeEditorContent(
                        uiState = uiState,
                        onNameChange = viewModel::onNameChange,
                        onServingsChange = viewModel::onServingsChange,
                        onCookedWeightChange = viewModel::onCookedWeightChange,
                        onOpenPicker = viewModel::openIngredientPicker,
                        onIngredientGramsChange = viewModel::onIngredientGramsChange,
                        onRemoveIngredient = viewModel::onRemoveIngredient,
                        onConsumePendingFocus = viewModel::consumePendingFocus
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipeEditorContent(
    uiState: RecipeEditorUiState,
    onNameChange: (String) -> Unit,
    onServingsChange: (String) -> Unit,
    onCookedWeightChange: (String) -> Unit,
    onOpenPicker: () -> Unit,
    onIngredientGramsChange: (String, String) -> Unit,
    onRemoveIngredient: (String) -> Unit,
    onConsumePendingFocus: () -> Unit
) {
    val listState = rememberLazyListState()
    val displayedError = uiState.blockingError ?: uiState.saveErrorMessage
    var headerItemsCount = 4
    if (uiState.showBundledNotice) headerItemsCount++
    if (uiState.isEditMode) headerItemsCount++
    if (displayedError != null) headerItemsCount++
    if (uiState.hasUnavailableIngredients) headerItemsCount++
    if (uiState.isIngredientLimitReached) headerItemsCount++

    var pendingFocusScrollDoneForId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.pendingFocusFoodId) {
        val targetFoodId = uiState.pendingFocusFoodId
        if (targetFoodId == null) {
            pendingFocusScrollDoneForId = null
            return@LaunchedEffect
        }
        val ingredientIndex = uiState.ingredients.indexOfFirst { it.foodId == targetFoodId }
        if (ingredientIndex >= 0) {
            val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.key == targetFoodId }
            if (!alreadyVisible) {
                listState.animateScrollToItem(headerItemsCount + ingredientIndex)
            }
            pendingFocusScrollDoneForId = targetFoodId
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = ScreenMaxWidth)
            .imePadding()
            .padding(horizontal = Spacing16)
            .testTag("recipe_editor_list"),
        verticalArrangement = Arrangement.spacedBy(Spacing12),
        contentPadding = PaddingValues(top = Spacing8, bottom = Spacing24)
    ) {
        if (uiState.showBundledNotice) {
            item(key = "recipe_bundled_notice") {
                RecipeNoticeBanner(
                    text = stringResource(R.string.recipe_editor_bundled_notice),
                    isError = false,
                    modifier = Modifier.testTag("recipe_editor_bundled_notice")
                )
            }
        }

        if (uiState.isEditMode) {
            item(key = "recipe_history_notice") {
                RecipeNoticeBanner(
                    text = stringResource(R.string.recipe_edit_history_notice),
                    isError = false,
                    modifier = Modifier.testTag("recipe_edit_history_notice")
                )
            }
        }

        if (displayedError != null) {
            item(key = "recipe_error_banner") {
                RecipeNoticeBanner(
                    text = resolveRecipeErrorText(displayedError),
                    isError = true,
                    modifier = Modifier.testTag("recipe_error_banner")
                )
            }
        }

        if (uiState.hasUnavailableIngredients) {
            item(key = "recipe_unavailable_warning") {
                RecipeNoticeBanner(
                    text = stringResource(R.string.recipe_warning_unavailable_ingredients),
                    isError = true,
                    modifier = Modifier.testTag("recipe_unavailable_warning")
                )
            }
        }

        item(key = "recipe_name") {
            OutlinedTextField(
                value = uiState.name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.recipe_label_name)) },
                enabled = !uiState.isSaving,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recipe_name_input")
            )
        }

        item(key = "recipe_servings_and_cooked_weight") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing12)
            ) {
                OutlinedTextField(
                    value = uiState.servingsText,
                    onValueChange = onServingsChange,
                    label = { Text(stringResource(R.string.recipe_label_servings)) },
                    placeholder = { Text(stringResource(R.string.recipe_hint_servings)) },
                    enabled = !uiState.isSaving,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recipe_servings_input")
                )
                OutlinedTextField(
                    value = uiState.cookedWeightText,
                    onValueChange = onCookedWeightChange,
                    label = { Text(stringResource(R.string.recipe_label_cooked_weight)) },
                    placeholder = { Text(stringResource(R.string.recipe_hint_cooked_weight)) },
                    enabled = !uiState.isSaving,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recipe_cooked_weight_input")
                )
            }
        }

        item(key = "recipe_preview_card") {
            RecipePreviewCard(uiState = uiState)
        }

        item(key = "recipe_ingredients_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.recipe_section_ingredients),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                FilledTonalButton(
                    onClick = onOpenPicker,
                    enabled = !uiState.isSaving && !uiState.isIngredientLimitReached,
                    modifier = Modifier.testTag("recipe_add_ingredient_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.padding(end = Spacing4)
                    )
                    Text(stringResource(R.string.recipe_action_add_ingredient))
                }
            }
        }

        if (uiState.isIngredientLimitReached) {
            item(key = "recipe_limit_notice") {
                Text(
                    text = stringResource(R.string.recipe_ingredients_limit_reached, MAX_RECIPE_INGREDIENTS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("recipe_ingredients_limit_notice")
                )
            }
        }

        if (uiState.ingredients.isEmpty()) {
            item(key = "recipe_empty_ingredients") {
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.recipe_empty_ingredients),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Spacing16)
                    )
                }
            }
        } else {
            items(uiState.ingredients, key = { it.foodId }) { ingredient ->
                RecipeIngredientRow(
                    ingredient = ingredient,
                    enabled = !uiState.isSaving,
                    shouldFocusAndSelect = uiState.pendingFocusFoodId == ingredient.foodId &&
                        pendingFocusScrollDoneForId == ingredient.foodId,
                    onGramsChange = { text -> onIngredientGramsChange(ingredient.foodId, text) },
                    onRemove = { onRemoveIngredient(ingredient.foodId) },
                    onFocusConsumed = onConsumePendingFocus
                )
            }
        }
    }
}

@Composable
private fun RecipePreviewCard(uiState: RecipeEditorUiState) {
    val preview = uiState.preview
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recipe_preview_card")
    ) {
        Column(
            modifier = Modifier.padding(Spacing16),
            verticalArrangement = Arrangement.spacedBy(Spacing6)
        ) {
            Text(
                text = stringResource(R.string.recipe_preview_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!preview.hasCalculation) {
                Text(
                    text = stringResource(R.string.recipe_preview_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val servingSummary = if (preview.servings == 1) {
                    stringResource(
                        R.string.recipe_preview_single_serving_summary,
                        formatPreviewNumber(preview.servingGrams, decimals = 1)
                    )
                } else {
                    stringResource(
                        R.string.recipe_preview_serving_summary,
                        preview.servings,
                        formatPreviewNumber(preview.servingGrams, decimals = 1)
                    )
                }
                Text(
                    text = servingSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(
                        R.string.recipe_preview_per_serving_kcal,
                        formatPreviewNumber(preview.energyKcalPerServing, decimals = 0)
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(
                        R.string.recipe_preview_per_serving_macros,
                        formatPreviewNumber(preview.proteinGPerServing, decimals = 1),
                        formatPreviewNumber(preview.carbsGPerServing, decimals = 1),
                        formatPreviewNumber(preview.fatGPerServing, decimals = 1)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                preview.energyKcalPer100g?.let { per100 ->
                    Text(
                        text = stringResource(
                            R.string.recipe_preview_per_100g,
                            formatPreviewNumber(per100, decimals = 0)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiState.showPartialEnergyNotice) {
                RecipeNoticeBanner(
                    text = stringResource(R.string.recipe_warning_partial_energy),
                    isError = false,
                    modifier = Modifier.testTag("recipe_partial_energy_notice")
                )
            }

            if (uiState.showCookedWeightNotice &&
                uiState.cookedWeightNoticeEnteredG != null &&
                uiState.cookedWeightNoticeRawSumG != null
            ) {
                RecipeNoticeBanner(
                    text = stringResource(
                        R.string.recipe_warning_cooked_weight_adjusted,
                        formatPreviewNumber(uiState.cookedWeightNoticeEnteredG, decimals = 1),
                        formatPreviewNumber(uiState.cookedWeightNoticeRawSumG, decimals = 1)
                    ),
                    isError = false,
                    modifier = Modifier.testTag("recipe_cooked_weight_notice")
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecipeIngredientRow(
    ingredient: RecipeIngredientUiItem,
    enabled: Boolean,
    shouldFocusAndSelect: Boolean,
    onGramsChange: (String) -> Unit,
    onRemove: () -> Unit,
    onFocusConsumed: () -> Unit
) {
    val focusRequester = remember(ingredient.foodId) { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    var gramsFieldValue by remember(ingredient.foodId) {
        mutableStateOf(
            TextFieldValue(
                text = ingredient.gramsText,
                selection = TextRange(ingredient.gramsText.length)
            )
        )
    }

    LaunchedEffect(ingredient.gramsText) {
        if (gramsFieldValue.text != ingredient.gramsText) {
            gramsFieldValue = TextFieldValue(
                text = ingredient.gramsText,
                selection = TextRange(ingredient.gramsText.length)
            )
        }
    }

    LaunchedEffect(shouldFocusAndSelect) {
        if (shouldFocusAndSelect) {
            gramsFieldValue = TextFieldValue(
                text = ingredient.gramsText,
                selection = TextRange(0, ingredient.gramsText.length)
            )
            bringIntoViewRequester.bringIntoView()
            focusRequester.requestFocus()
            onFocusConsumed()
        }
    }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (ingredient.isUnavailable) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            CardBorderWidth,
            if (ingredient.isUnavailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .testTag("recipe_ingredient_row_${ingredient.foodId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                Text(
                    text = ingredient.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (ingredient.isUnavailable) {
                    Text(
                        text = stringResource(R.string.recipe_badge_unavailable_ingredient),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = gramsFieldValue,
                    onValueChange = { updated ->
                        gramsFieldValue = updated
                        if (updated.text != ingredient.gramsText) {
                            onGramsChange(updated.text)
                        }
                    },
                    label = { Text(stringResource(R.string.recipe_label_ingredient_grams)) },
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                coroutineScope.launch {
                                    bringIntoViewRequester.bringIntoView()
                                }
                            }
                        }
                        .testTag("recipe_ingredient_grams_${ingredient.foodId}")
                )
            }

            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("recipe_ingredient_remove_${ingredient.foodId}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.recipe_action_remove_ingredient),
                    tint = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun RecipeNoticeBanner(
    text: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CardShape,
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(Spacing12),
            horizontalArrangement = Arrangement.spacedBy(Spacing8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isError) Icons.Default.Warning else Icons.Default.Info,
                contentDescription = null,
                tint = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
        }
    }
}

@Composable
private fun RecipeScrollableConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    isDestructiveConfirm: Boolean,
    dialogTag: String,
    confirmTag: String,
    dismissTag: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = CardShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = Spacing6,
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .padding(Spacing16)
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag(dialogTag)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing16)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = Spacing8)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(Spacing16))
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag(dismissTag)
                    ) {
                        Text(text = dismissLabel)
                    }
                    Spacer(modifier = Modifier.width(Spacing8))
                    Button(
                        onClick = onConfirm,
                        colors = if (isDestructiveConfirm) {
                            androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            androidx.compose.material3.ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag(confirmTag)
                    ) {
                        Text(text = confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun resolveRecipeErrorText(error: RecipeErrorMessage): String {
    return when {
        error.argInt != null -> stringResource(error.messageRes, error.argInt)
        error.argStr != null -> stringResource(error.messageRes, error.argStr)
        else -> stringResource(error.messageRes)
    }
}

private fun formatPreviewNumber(value: Double, decimals: Int): String {
    if (!value.isFinite()) return "0"
    val formatted = String.format(Locale.US, "%.${decimals}f", value)
    return if (decimals > 0) formatted.removeSuffix(".0") else formatted
}
