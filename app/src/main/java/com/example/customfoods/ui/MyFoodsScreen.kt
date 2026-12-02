package com.example.customfoods.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.EmptyStateCard
import com.example.ui.isLandscapeCompactWindow
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MyFoodsScreen(
    viewModel: MyFoodsViewModel,
    onNavigateBack: () -> Unit,
    onCreateFood: () -> Unit,
    onEditFood: (String) -> Unit,
    onFoodClick: (String) -> Unit,
    onCreateRecipe: () -> Unit = {},
    onEditRecipe: (String) -> Unit = onEditFood
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(uiState.snackbarMessageRes) {
        val msgRes = uiState.snackbarMessageRes
        if (msgRes != null) {
            snackbarHostState.showSnackbar(context.getString(msgRes))
            viewModel.clearSnackbar()
        }
    }

    if (uiState.showDeleteDialog && uiState.foodToDelete != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDeleteDialog() },
            title = { Text(stringResource(R.string.dialog_delete_custom_food_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(
                            R.string.dialog_delete_custom_food_message,
                            uiState.diaryUsageCount
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmDelete() },
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(
                        stringResource(R.string.dialog_delete_custom_food_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDeleteDialog() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_my_foods)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val isLandscapeCompact = isLandscapeCompactWindow(maxWidth = maxWidth, maxHeight = maxHeight)
            val routeEdit: (String) -> Unit = { id ->
                if (id in uiState.recipeFoodIds) onEditRecipe(id) else onEditFood(id)
            }
            if (!isLandscapeCompact) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = ScreenMaxWidth)
                        .padding(horizontal = Spacing16)
                ) {
                    Spacer(modifier = Modifier.height(Spacing8))

                    MyFoodsCreateActionsRow(
                        onCreateFood = onCreateFood,
                        onCreateRecipe = onCreateRecipe
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.onSearchQueryChange(it) },
                        placeholder = { Text(stringResource(R.string.foods_search_placeholder)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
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
                            .testTag("my_foods_search_input")
                    )

                    Spacer(modifier = Modifier.height(Spacing8))

                    // All | Supplements filter toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing8)
                    ) {
                        FilterChip(
                            selected = uiState.filter == MyFoodsFilter.ALL,
                            onClick = { viewModel.setFilter(MyFoodsFilter.ALL) },
                            label = { Text(stringResource(R.string.filter_all_foods)) },
                            colors = FilterChipDefaults.filterChipColors(),
                            modifier = Modifier.testTag("my_foods_filter_all")
                        )
                        FilterChip(
                            selected = uiState.filter == MyFoodsFilter.SUPPLEMENTS_ONLY,
                            onClick = { viewModel.setFilter(MyFoodsFilter.SUPPLEMENTS_ONLY) },
                            label = { Text(stringResource(R.string.filter_supplements_only)) },
                            colors = FilterChipDefaults.filterChipColors(),
                            modifier = Modifier.testTag("my_foods_filter_supplements")
                        )
                    }

                    Spacer(modifier = Modifier.height(Spacing12))

                    if (uiState.foods.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStateCard(
                                title = stringResource(R.string.empty_my_foods_message),
                                subtitle = stringResource(R.string.my_foods_empty_hint),
                                icon = painterResource(R.drawable.ic_tab_foods),
                                modifier = Modifier.testTag("empty_my_foods_card")
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(Spacing8),
                            contentPadding = PaddingValues(bottom = Spacing24)
                        ) {
                            items(uiState.foods, key = { it.id }) { item ->
                                MyFoodItemCard(
                                    item = item,
                                    isEstimate = item.id in uiState.estimateFoodIds,
                                    onFoodClick = onFoodClick,
                                    onEditFood = routeEdit,
                                    onDeleteClick = { viewModel.onDeleteClicked(item) }
                                )
                            }
                        }
                    }
                }
            } else {
                MyFoodsLandscapeCompactContent(
                    uiState = uiState,
                    onCreateFood = onCreateFood,
                    onCreateRecipe = onCreateRecipe,
                    onSearchQueryChange = viewModel::onSearchQueryChange,
                    onFilterSelected = viewModel::setFilter,
                    onFoodClick = onFoodClick,
                    onEditFood = routeEdit,
                    onDeleteClick = viewModel::onDeleteClicked
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyFoodsCreateActionsRow(
    onCreateFood: () -> Unit,
    onCreateRecipe: () -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("my_foods_create_actions_row"),
        horizontalArrangement = Arrangement.spacedBy(Spacing8),
        verticalArrangement = Arrangement.spacedBy(Spacing8)
    ) {
        Button(
            onClick = onCreateFood,
            modifier = Modifier.testTag("custom_food_create_button_my_foods")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.padding(end = Spacing4)
            )
            Text(stringResource(R.string.action_create_food))
        }
        FilledTonalButton(
            onClick = onCreateRecipe,
            modifier = Modifier.testTag("my_foods_create_recipe_button")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.padding(end = Spacing4)
            )
            Text(stringResource(R.string.recipe_action_create))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyFoodsLandscapeCompactContent(
    uiState: MyFoodsUiState,
    onCreateFood: () -> Unit,
    onCreateRecipe: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterSelected: (MyFoodsFilter) -> Unit,
    onFoodClick: (String) -> Unit,
    onEditFood: (String) -> Unit,
    onDeleteClick: (CustomFoodItemUi) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = ScreenMaxWidth)
            .imePadding()
            .padding(horizontal = Spacing16),
        verticalArrangement = Arrangement.spacedBy(Spacing8),
        contentPadding = PaddingValues(top = Spacing8, bottom = Spacing24)
    ) {
        item(key = "my_foods_actions") {
            MyFoodsCreateActionsRow(
                onCreateFood = onCreateFood,
                onCreateRecipe = onCreateRecipe
            )
        }

        item(key = "my_foods_search") {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.foods_search_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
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
                    .testTag("my_foods_search_input")
            )
        }

        item(key = "my_foods_filters") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing8),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                FilterChip(
                    selected = uiState.filter == MyFoodsFilter.ALL,
                    onClick = { onFilterSelected(MyFoodsFilter.ALL) },
                    label = { Text(stringResource(R.string.filter_all_foods)) },
                    colors = FilterChipDefaults.filterChipColors(),
                    modifier = Modifier.testTag("my_foods_filter_all")
                )
                FilterChip(
                    selected = uiState.filter == MyFoodsFilter.SUPPLEMENTS_ONLY,
                    onClick = { onFilterSelected(MyFoodsFilter.SUPPLEMENTS_ONLY) },
                    label = { Text(stringResource(R.string.filter_supplements_only)) },
                    colors = FilterChipDefaults.filterChipColors(),
                    modifier = Modifier.testTag("my_foods_filter_supplements")
                )
            }
        }

        if (uiState.foods.isEmpty()) {
            item(key = "my_foods_empty") {
                EmptyStateCard(
                    title = stringResource(R.string.empty_my_foods_message),
                    subtitle = stringResource(R.string.my_foods_empty_hint),
                    icon = painterResource(R.drawable.ic_tab_foods),
                    modifier = Modifier.testTag("empty_my_foods_card")
                )
            }
        } else {
            items(uiState.foods, key = { it.id }) { item ->
                MyFoodItemCard(
                    item = item,
                    isEstimate = item.id in uiState.estimateFoodIds,
                    onFoodClick = onFoodClick,
                    onEditFood = onEditFood,
                    onDeleteClick = { onDeleteClick(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyFoodItemCard(
    item: CustomFoodItemUi,
    isEstimate: Boolean,
    onFoodClick: (String) -> Unit,
    onEditFood: (String) -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onFoodClick(item.id) }
            .testTag("my_food_item_${item.id}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        shape = CardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing4)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.badge_custom),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (item.isSupplement) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("custom_food_supplement_badge_${item.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.badge_supplement),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                val categorySubtitle = if (!item.supplementForm.isNullOrBlank()) {
                    stringResource(R.string.format_bullet_pair, item.category, item.supplementForm)
                } else {
                    item.category
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    Text(
                        text = categorySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (isEstimate) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .testTag("custom_food_estimate_badge_${item.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.recipe_label_estimate),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.format_kcal_per_100g, String.format(Locale.US, "%.0f", item.caloriesKcal)),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )

                if (!item.note.isNullOrBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onEditFood(item.id) },
                    modifier = Modifier.testTag("custom_food_item_edit_${item.id}")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.action_edit_food),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("custom_food_item_delete_${item.id}")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.content_desc_delete_food),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
