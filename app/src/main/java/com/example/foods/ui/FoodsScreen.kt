package com.example.foods.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.diary.data.MealType
import com.example.diary.domain.RecentFrequentFoodUiItem
import com.example.foods.data.FoodEntity
import com.example.foods.data.ImportState
import com.example.foods.domain.FoodSourceFilterLogic
import com.example.foods.domain.SourceMenuItem
import com.example.ui.components.EmptyStateCard
import com.example.ui.isLandscapeCompactWindow
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing2
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing32
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun getSourceDisplayName(key: String): String {
    return when (key) {
        FoodSourceFilterLogic.FILTER_ALL -> stringResource(R.string.source_filter_all)
        "USDA_FOUNDATION" -> stringResource(R.string.source_foundation_foods)
        "USDA_SR_LEGACY" -> stringResource(R.string.source_sr_legacy)
        FoodSourceFilterLogic.FILTER_CUSTOM -> stringResource(R.string.source_custom_foods_menu)
        else -> key
    }
}

@Composable
fun FoodsScreen(
    viewModel: FoodsViewModel,
    onFoodSelected: (String) -> Unit,
    onFoodSelectedWithPrefill: ((String, Double, String) -> Unit)? = null,
    onCreateFood: () -> Unit = {},
    onMyFoodsClick: () -> Unit = {},
    addToMeal: MealType? = null,
    addToEpochDay: Long? = null,
    modifier: Modifier = Modifier
) {
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val recentFoods by viewModel.recentFoods.collectAsStateWithLifecycle()
    val frequentFoods by viewModel.frequentFoods.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val customFoodsCount by viewModel.customFoodsCount.collectAsStateWithLifecycle()
    val sourceFilter by viewModel.sourceFilter.collectAsStateWithLifecycle()
    val sourceMenuItems by viewModel.sourceMenuItems.collectAsStateWithLifecycle()
    val supplementFoodIds by viewModel.supplementFoodIds.collectAsStateWithLifecycle()

    var isFilterMenuExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscapeCompact = isLandscapeCompactWindow(maxWidth = maxWidth, maxHeight = maxHeight)
        if (!isLandscapeCompact) {
            FoodsPortraitContent(
                searchQuery = searchQuery,
                searchResults = searchResults,
                recentFoods = recentFoods,
                frequentFoods = frequentFoods,
                importState = importState,
                customFoodsCount = customFoodsCount,
                sourceFilter = sourceFilter,
                sourceMenuItems = sourceMenuItems,
                supplementFoodIds = supplementFoodIds,
                isFilterMenuExpanded = isFilterMenuExpanded,
                onFilterMenuExpandedChange = { isFilterMenuExpanded = it },
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                onClearSearch = viewModel::clearSearch,
                onSourceSelected = viewModel::setSourceFilter,
                onResetFilterToAll = viewModel::resetFilterToAll,
                onRetryImport = viewModel::retryImport,
                onFoodSelected = onFoodSelected,
                onFoodSelectedWithPrefill = onFoodSelectedWithPrefill,
                onCreateFood = onCreateFood,
                onMyFoodsClick = onMyFoodsClick,
                addToMeal = addToMeal,
                addToEpochDay = addToEpochDay
            )
        } else {
            FoodsLandscapeCompactContent(
                searchQuery = searchQuery,
                searchResults = searchResults,
                recentFoods = recentFoods,
                frequentFoods = frequentFoods,
                importState = importState,
                customFoodsCount = customFoodsCount,
                sourceFilter = sourceFilter,
                sourceMenuItems = sourceMenuItems,
                supplementFoodIds = supplementFoodIds,
                isFilterMenuExpanded = isFilterMenuExpanded,
                onFilterMenuExpandedChange = { isFilterMenuExpanded = it },
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                onClearSearch = viewModel::clearSearch,
                onSourceSelected = viewModel::setSourceFilter,
                onResetFilterToAll = viewModel::resetFilterToAll,
                onRetryImport = viewModel::retryImport,
                onFoodSelected = onFoodSelected,
                onFoodSelectedWithPrefill = onFoodSelectedWithPrefill,
                onCreateFood = onCreateFood,
                onMyFoodsClick = onMyFoodsClick,
                addToMeal = addToMeal,
                addToEpochDay = addToEpochDay
            )
        }
    }
}

@Composable
private fun FoodsPortraitContent(
    searchQuery: String,
    searchResults: List<FoodEntity>,
    recentFoods: List<RecentFrequentFoodUiItem>,
    frequentFoods: List<RecentFrequentFoodUiItem>,
    importState: ImportState,
    customFoodsCount: Int,
    sourceFilter: String,
    sourceMenuItems: List<SourceMenuItem>,
    supplementFoodIds: Set<String>,
    isFilterMenuExpanded: Boolean,
    onFilterMenuExpandedChange: (Boolean) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSourceSelected: (String) -> Unit,
    onResetFilterToAll: () -> Unit,
    onRetryImport: () -> Unit,
    onFoodSelected: (String) -> Unit,
    onFoodSelectedWithPrefill: ((String, Double, String) -> Unit)? = null,
    onCreateFood: () -> Unit,
    onMyFoodsClick: () -> Unit,
    addToMeal: MealType?,
    addToEpochDay: Long?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing16),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = ScreenMaxWidth)
        ) {
            Spacer(modifier = Modifier.height(Spacing16))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.title_foods),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("foods_screen_title")
                )

                Button(
                    onClick = onCreateFood,
                    modifier = Modifier.testTag("custom_food_create_button")
                ) {
                    Text(stringResource(R.string.action_create_food))
                }
            }

            if (addToMeal != null) {
                Spacer(modifier = Modifier.height(Spacing8))
                FoodsAddModeBanner(addToMeal = addToMeal, addToEpochDay = addToEpochDay)
            }

            Spacer(modifier = Modifier.height(Spacing12))

            FoodsSearchField(
                searchQuery = searchQuery,
                enabled = importState !is ImportState.Importing && importState !is ImportState.Error,
                onSearchQueryChanged = onSearchQueryChanged,
                onClearSearch = onClearSearch
            )

            Spacer(modifier = Modifier.height(Spacing8))

            FoodsSourceFilterBox(
                sourceFilter = sourceFilter,
                sourceMenuItems = sourceMenuItems,
                enabled = importState !is ImportState.Importing && importState !is ImportState.Error,
                expanded = isFilterMenuExpanded,
                onExpandedChange = onFilterMenuExpandedChange,
                onSourceSelected = onSourceSelected,
                dropdownMaxHeight = null
            )

            Spacer(modifier = Modifier.height(Spacing8))
        }

        // Gate Foods tab during import or error
        if (importState is ImportState.Importing) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                FoodsImportingContent(importState = importState)
            }
        } else if (importState is ImportState.Error) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                FoodsImportErrorContent(onRetryImport = onRetryImport)
            }
        } else if (searchQuery.isBlank()) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = Spacing24),
                verticalArrangement = Arrangement.spacedBy(Spacing12),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth)
                    .testTag("recent_foods_list")
            ) {
                if (sourceFilter != FoodSourceFilterLogic.FILTER_ALL) {
                    // One-line hint above recent foods for specific DB source
                    item(key = "search_in_source_hint") {
                        Text(
                            text = stringResource(R.string.hint_search_in_source, getSourceDisplayName(sourceFilter)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(vertical = Spacing8)
                                .testTag("search_in_source_hint")
                        )
                    }
                } else {
                    // My Foods entry row or empty hint (only when filter is ALL)
                    item(key = "my_foods_section_card") {
                        FoodsMyFoodsSectionCard(
                            customFoodsCount = customFoodsCount,
                            onMyFoodsClick = onMyFoodsClick,
                            onCreateFood = onCreateFood
                        )
                    }
                }

                if (recentFoods.isNotEmpty()) {
                    item(key = "recent_foods_header") {
                        Text(
                            text = stringResource(R.string.foods_recent_header),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .padding(vertical = Spacing8)
                                .testTag("recent_foods_header")
                        )
                    }
                    items(
                        items = recentFoods,
                        key = { "recent_${it.food.id}" }
                    ) { item ->
                        RecentFrequentFoodCardItem(
                            item = item,
                            isSupplement = item.food.id in supplementFoodIds,
                            onFoodSelected = onFoodSelected,
                            onFoodSelectedWithPrefill = onFoodSelectedWithPrefill
                        )
                    }
                }

                if (frequentFoods.isNotEmpty()) {
                    item(key = "frequent_foods_header") {
                        Text(
                            text = stringResource(R.string.foods_frequent_header),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .padding(vertical = Spacing8)
                                .testTag("frequent_foods_header")
                        )
                    }
                    items(
                        items = frequentFoods,
                        key = { "frequent_${it.food.id}" }
                    ) { item ->
                        RecentFrequentFoodCardItem(
                            item = item,
                            isSupplement = item.food.id in supplementFoodIds,
                            onFoodSelected = onFoodSelected,
                            onFoodSelectedWithPrefill = onFoodSelectedWithPrefill
                        )
                    }
                }

                if (recentFoods.isEmpty() && frequentFoods.isEmpty()) {
                    item(key = "foods_empty_prompt_card") {
                        EmptyStateCard(
                            title = stringResource(R.string.foods_search_hint),
                            subtitle = stringResource(R.string.foods_search_prompt),
                            icon = painterResource(R.drawable.ic_tab_foods),
                            testTag = "foods_prompt_card"
                        )
                    }
                }
            }
        } else {
            // Search query is non-blank OR sourceFilter is CUSTOM with blank query
            if (searchResults.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = ScreenMaxWidth)
                        .padding(top = Spacing24)
                ) {
                    FoodsEmptySearchContent(
                        sourceFilter = sourceFilter,
                        onResetFilterToAll = onResetFilterToAll
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = Spacing24),
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = ScreenMaxWidth)
                        .testTag("foods_results_list")
                ) {
                    items(
                        items = searchResults,
                        key = { it.id }
                    ) { food ->
                        FoodCardItem(
                            food = food,
                            isSupplement = food.id in supplementFoodIds,
                            onFoodSelected = onFoodSelected
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodsLandscapeCompactContent(
    searchQuery: String,
    searchResults: List<FoodEntity>,
    recentFoods: List<RecentFrequentFoodUiItem>,
    frequentFoods: List<RecentFrequentFoodUiItem>,
    importState: ImportState,
    customFoodsCount: Int,
    sourceFilter: String,
    sourceMenuItems: List<SourceMenuItem>,
    supplementFoodIds: Set<String>,
    isFilterMenuExpanded: Boolean,
    onFilterMenuExpandedChange: (Boolean) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSourceSelected: (String) -> Unit,
    onResetFilterToAll: () -> Unit,
    onRetryImport: () -> Unit,
    onFoodSelected: (String) -> Unit,
    onFoodSelectedWithPrefill: ((String, Double, String) -> Unit)? = null,
    onCreateFood: () -> Unit,
    onMyFoodsClick: () -> Unit,
    addToMeal: MealType?,
    addToEpochDay: Long?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = Spacing16),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = ScreenMaxWidth)
                .padding(top = Spacing8, bottom = Spacing8)
        ) {
            FoodsSearchField(
                searchQuery = searchQuery,
                enabled = importState !is ImportState.Importing && importState !is ImportState.Error,
                onSearchQueryChanged = onSearchQueryChanged,
                onClearSearch = onClearSearch,
                modifier = Modifier.heightIn(min = MinTouchTarget)
            )
        }

        when (importState) {
            is ImportState.Importing -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = ScreenMaxWidth)
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    FoodsImportingContent(importState = importState)
                }
            }
            is ImportState.Error -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = ScreenMaxWidth)
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    FoodsImportErrorContent(onRetryImport = onRetryImport)
                }
            }
            else -> {
                val showRecentBranch = searchQuery.isBlank()
                val listTag = when {
                    showRecentBranch -> "recent_foods_list"
                    searchResults.isNotEmpty() -> "foods_results_list"
                    else -> "foods_empty_list"
                }

                LazyColumn(
                    contentPadding = PaddingValues(top = Spacing4, bottom = Spacing24),
                    verticalArrangement = Arrangement.spacedBy(Spacing12),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = ScreenMaxWidth)
                        .weight(1f)
                        .testTag(listTag)
                ) {
                    item(key = "foods_header_title_row") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(Spacing8)
                        ) {
                            Text(
                                text = stringResource(R.string.title_foods),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .padding(end = Spacing8)
                                    .testTag("foods_screen_title")
                            )

                            Button(
                                onClick = onCreateFood,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("custom_food_create_button")
                            ) {
                                Text(stringResource(R.string.action_create_food))
                            }
                        }
                    }

                    if (addToMeal != null) {
                        item(key = "foods_add_mode_banner") {
                            FoodsAddModeBanner(addToMeal = addToMeal, addToEpochDay = addToEpochDay)
                        }
                    }

                    item(key = "foods_source_filter_row") {
                        FoodsSourceFilterBox(
                            sourceFilter = sourceFilter,
                            sourceMenuItems = sourceMenuItems,
                            enabled = true,
                            expanded = isFilterMenuExpanded,
                            onExpandedChange = onFilterMenuExpandedChange,
                            onSourceSelected = onSourceSelected,
                            dropdownMaxHeight = 220.dp
                        )
                    }

                    if (showRecentBranch) {
                        if (sourceFilter != FoodSourceFilterLogic.FILTER_ALL) {
                            item(key = "search_in_source_hint") {
                                Text(
                                    text = stringResource(R.string.hint_search_in_source, getSourceDisplayName(sourceFilter)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(vertical = Spacing4)
                                        .testTag("search_in_source_hint")
                                )
                            }
                        } else {
                            item(key = "my_foods_row_item") {
                                FoodsMyFoodsSectionCard(
                                    customFoodsCount = customFoodsCount,
                                    onMyFoodsClick = onMyFoodsClick,
                                    onCreateFood = onCreateFood
                                )
                            }
                        }

                        if (recentFoods.isNotEmpty()) {
                            item(key = "recent_foods_header") {
                                Text(
                                    text = stringResource(R.string.foods_recent_header),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .padding(vertical = Spacing4)
                                        .testTag("recent_foods_header")
                                )
                            }
                            items(
                                items = recentFoods,
                                key = { "recent_${it.food.id}" }
                            ) { item ->
                                RecentFrequentFoodCardItem(
                                    item = item,
                                    isSupplement = item.food.id in supplementFoodIds,
                                    onFoodSelected = onFoodSelected,
                                    onFoodSelectedWithPrefill = onFoodSelectedWithPrefill
                                )
                            }
                        }

                        if (frequentFoods.isNotEmpty()) {
                            item(key = "frequent_foods_header") {
                                Text(
                                    text = stringResource(R.string.foods_frequent_header),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .padding(vertical = Spacing4)
                                        .testTag("frequent_foods_header")
                                )
                            }
                            items(
                                items = frequentFoods,
                                key = { "frequent_${it.food.id}" }
                            ) { item ->
                                RecentFrequentFoodCardItem(
                                    item = item,
                                    isSupplement = item.food.id in supplementFoodIds,
                                    onFoodSelected = onFoodSelected,
                                    onFoodSelectedWithPrefill = onFoodSelectedWithPrefill
                                )
                            }
                        }

                        if (recentFoods.isEmpty() && frequentFoods.isEmpty()) {
                            item(key = "foods_prompt_card") {
                                EmptyStateCard(
                                    title = stringResource(R.string.foods_search_hint),
                                    subtitle = stringResource(R.string.foods_search_prompt),
                                    icon = painterResource(R.drawable.ic_tab_foods),
                                    testTag = "foods_prompt_card"
                                )
                            }
                        }
                    } else if (searchResults.isEmpty()) {
                        item(key = "foods_empty_search_card") {
                            FoodsEmptySearchContent(
                                sourceFilter = sourceFilter,
                                onResetFilterToAll = onResetFilterToAll
                            )
                        }
                    } else {
                        items(
                            items = searchResults,
                            key = { it.id }
                        ) { food ->
                            FoodCardItem(
                                food = food,
                                isSupplement = food.id in supplementFoodIds,
                                onFoodSelected = onFoodSelected
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodsAddModeBanner(
    addToMeal: MealType,
    addToEpochDay: Long?
) {
    val mealLabel = stringResource(addToMeal.labelRes)
    val bannerText = if (addToEpochDay != null) {
        val formattedDate = LocalDate.ofEpochDay(addToEpochDay)
            .format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
        stringResource(R.string.foods_add_mode_banner, mealLabel, formattedDate)
    } else {
        stringResource(R.string.foods_add_mode_meal_only, mealLabel)
    }
    Surface(
        shape = RoundedCornerShape(Spacing8),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("foods_add_mode_banner")
    ) {
        Text(
            text = bannerText,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing8)
        )
    }
}

@Composable
private fun FoodsSearchField(
    searchQuery: String,
    enabled: Boolean,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChanged,
        placeholder = {
            Text(
                text = stringResource(R.string.foods_search_placeholder),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Spacing24)
            )
        },
        trailingIcon = {
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = onClearSearch,
                    modifier = Modifier.testTag("clear_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.action_clear_filter),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        enabled = enabled,
        singleLine = true,
        shape = CardShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("foods_search_field")
    )
}

@Composable
private fun FoodsSourceFilterBox(
    sourceFilter: String,
    sourceMenuItems: List<SourceMenuItem>,
    enabled: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSourceSelected: (String) -> Unit,
    dropdownMaxHeight: androidx.compose.ui.unit.Dp?
) {
    Box(modifier = Modifier.padding(bottom = Spacing8)) {
        Surface(
            shape = RoundedCornerShape(Spacing8),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .clickable(enabled = enabled) {
                    onExpandedChange(true)
                }
                .testTag("food_source_filter_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing8)
            ) {
                Text(
                    text = stringResource(R.string.source_filter_prefix, getSourceDisplayName(sourceFilter)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(Spacing4))
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = stringResource(R.string.content_desc_source_filter),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier
                .let { mod ->
                    if (dropdownMaxHeight != null) mod.heightIn(max = dropdownMaxHeight) else mod
                }
                .testTag("food_source_filter_dropdown")
        ) {
            sourceMenuItems.forEach { item ->
                val countStr = item.count?.let { NumberFormat.getNumberInstance(Locale.US).format(it) }
                val itemLabel = if (item.key == FoodSourceFilterLogic.FILTER_ALL) {
                    stringResource(R.string.source_menu_all_sources)
                } else if (countStr != null) {
                    stringResource(R.string.source_item_with_count, getSourceDisplayName(item.key), countStr)
                } else {
                    getSourceDisplayName(item.key)
                }

                DropdownMenuItem(
                    text = {
                        Text(
                            text = itemLabel,
                            fontWeight = if (item.key == sourceFilter) FontWeight.Bold else FontWeight.Normal,
                            color = if (item.key == sourceFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        onSourceSelected(item.key)
                        onExpandedChange(false)
                    },
                    modifier = Modifier.testTag("source_filter_item_${item.key}")
                )
            }
        }
    }
}

@Composable
private fun FoodsImportingContent(importState: ImportState.Importing) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(horizontal = Spacing32, vertical = Spacing16)
    ) {
        val progress = importState.progress
        if (progress != null) {
            val percent = (progress * 100f).roundToInt()
            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Spacing8)
                    .testTag("foods_import_progress_bar")
            )
            Spacer(modifier = Modifier.height(Spacing16))
            Text(
                text = stringResource(R.string.foods_preparing_database_progress, percent),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("foods_import_progress_text")
            )
        } else {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Spacing8)
                    .testTag("foods_import_progress_bar")
            )
            Spacer(modifier = Modifier.height(Spacing16))
            Text(
                text = stringResource(R.string.foods_preparing_database),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("foods_import_progress_text")
            )
        }
    }
}

@Composable
private fun FoodsImportErrorContent(onRetryImport: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(Spacing16)
    ) {
        Text(
            text = stringResource(R.string.food_import_error),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("food_import_error_message")
        )
        Spacer(modifier = Modifier.height(Spacing16))
        Button(
            onClick = onRetryImport,
            modifier = Modifier.testTag("retry_import_button")
        ) {
            Text(text = stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun FoodsMyFoodsSectionCard(
    customFoodsCount: Int,
    onMyFoodsClick: () -> Unit,
    onCreateFood: () -> Unit
) {
    if (customFoodsCount > 0) {
        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onMyFoodsClick() }
                .testTag("my_foods_row")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing16),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.my_foods_row_label, customFoodsCount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.foods_my_foods_arrow),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    } else {
        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("my_foods_empty_hint_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing16),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.my_foods_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(Spacing8))
                Button(
                    onClick = onCreateFood,
                    modifier = Modifier.testTag("custom_food_create_button_hint")
                ) {
                    Text(stringResource(R.string.action_create_food))
                }
            }
        }
    }
}

@Composable
private fun FoodsEmptySearchContent(
    sourceFilter: String,
    onResetFilterToAll: () -> Unit
) {
    if (sourceFilter != FoodSourceFilterLogic.FILTER_ALL) {
        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("empty_source_search_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing24),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.empty_search_in_source, getSourceDisplayName(sourceFilter)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Spacing16))
                Button(
                    onClick = onResetFilterToAll,
                    modifier = Modifier.testTag("search_all_sources_button")
                ) {
                    Text(text = stringResource(R.string.action_search_all_sources))
                }
            }
        }
    } else {
        EmptyStateCard(
            title = stringResource(R.string.foods_empty_search),
            subtitle = stringResource(R.string.foods_empty_search_desc),
            icon = painterResource(R.drawable.ic_tab_foods),
            testTag = "foods_empty_state_card"
        )
    }
}

@Composable
private fun FoodCardItem(
    food: FoodEntity,
    isSupplement: Boolean = false,
    onFoodSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onFoodSelected(food.id) }
            .testTag("food_item_${food.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing16, vertical = Spacing12)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = food.description,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Spacing4))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    val sourceLabel = when (food.source) {
                        "USDA_SR_LEGACY" -> stringResource(R.string.source_sr_legacy)
                        "USDA_FOUNDATION" -> stringResource(R.string.source_foundation)
                        "SAMPLE" -> stringResource(R.string.source_sample)
                        "CUSTOM" -> stringResource(R.string.source_custom)
                        else -> food.source
                    }

                    val subtitleText = if (food.category.isNotBlank()) {
                        stringResource(R.string.format_bullet_pair, sourceLabel, food.category)
                    } else {
                        sourceLabel
                    }

                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (food.source == "SAMPLE") {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(Spacing4)
                                )
                                .padding(horizontal = Spacing8, vertical = Spacing4)
                                .testTag("sample_badge_${food.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.badge_sample),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    if (isSupplement) {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(Spacing4)
                                )
                                .padding(horizontal = Spacing8, vertical = Spacing2)
                                .testTag("supplement_badge_${food.id}")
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
    }
}

@Composable
private fun RecentFrequentFoodCardItem(
    item: RecentFrequentFoodUiItem,
    isSupplement: Boolean = false,
    onFoodSelected: (String) -> Unit,
    onFoodSelectedWithPrefill: ((String, Double, String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                if (onFoodSelectedWithPrefill != null) {
                    onFoodSelectedWithPrefill(item.food.id, item.lastServingAmount, item.lastServingLabel)
                } else {
                    onFoodSelected(item.food.id)
                }
            }
            .testTag("food_item_${item.food.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing16, vertical = Spacing12)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.food.description,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Spacing4))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    val sourceLabel = when (item.food.source) {
                        "USDA_SR_LEGACY" -> stringResource(R.string.source_sr_legacy)
                        "USDA_FOUNDATION" -> stringResource(R.string.source_foundation)
                        "SAMPLE" -> stringResource(R.string.source_sample)
                        "CUSTOM" -> stringResource(R.string.source_custom)
                        else -> item.food.source
                    }

                    val formattedAmount = if (item.lastServingAmount % 1.0 == 0.0) {
                        item.lastServingAmount.toLong().toString()
                    } else {
                        String.format(Locale.ROOT, "%.1f", item.lastServingAmount)
                    }
                    val lastServingText = stringResource(
                        R.string.foods_last_serving_format,
                        formattedAmount,
                        item.lastServingLabel
                    )

                    val subtitleText = if (item.food.category.isNotBlank()) {
                        stringResource(R.string.format_bullet_triple, sourceLabel, item.food.category, lastServingText)
                    } else {
                        stringResource(R.string.format_bullet_pair, sourceLabel, lastServingText)
                    }

                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (item.food.source == "SAMPLE") {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(Spacing4)
                                )
                                .padding(horizontal = Spacing8, vertical = Spacing4)
                                .testTag("sample_badge_${item.food.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.badge_sample),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    if (isSupplement || item.isSupplement) {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(Spacing4)
                                )
                                .padding(horizontal = Spacing8, vertical = Spacing2)
                                .testTag("supplement_badge_${item.food.id}")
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
    }
}

