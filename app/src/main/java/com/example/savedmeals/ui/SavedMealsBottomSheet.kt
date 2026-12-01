package com.example.savedmeals.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.di.AppViewModelProvider
import com.example.savedmeals.data.SavedMealItemEntity
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing8
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedMealsBottomSheet(
    onDismiss: () -> Unit,
    onSelectMeal: (List<SavedMealItemEntity>) -> Unit,
    viewModel: SavedMealsViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uiState by viewModel.sheetState.collectAsStateWithLifecycle()
    val renameErrorResId by viewModel.renameErrorResId.collectAsStateWithLifecycle()
    val isRenaming by viewModel.isRenaming.collectAsStateWithLifecycle()

    var expandedMenuMealId by remember { mutableStateOf<Long?>(null) }
    var renameTarget by remember { mutableStateOf<SavedMealUiItem?>(null) }
    var deleteTarget by remember { mutableStateOf<SavedMealUiItem?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("saved_meals_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing24)
        ) {
            Text(
                text = stringResource(R.string.sheet_saved_meals_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = Spacing16, vertical = Spacing12)
            )
            HorizontalDivider()

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing24),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.testTag("saved_meals_loading")
                        )
                    }
                }

                uiState.meals.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(Spacing24),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.saved_meals_empty_state),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("saved_meals_empty_state")
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .testTag("saved_meals_list")
                    ) {
                        items(
                            items = uiState.meals,
                            key = { it.id }
                        ) { meal ->
                            SavedMealRow(
                                meal = meal,
                                isMenuExpanded = expandedMenuMealId == meal.id,
                                onToggleMenu = {
                                    expandedMenuMealId = if (expandedMenuMealId == meal.id) null else meal.id
                                },
                                onDismissMenu = { expandedMenuMealId = null },
                                onClickRow = {
                                    viewModel.markMealUsed(meal.id)
                                    onSelectMeal(meal.items)
                                },
                                onClickRename = {
                                    expandedMenuMealId = null
                                    renameTarget = meal
                                },
                                onClickDelete = {
                                    expandedMenuMealId = null
                                    deleteTarget = meal
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameSavedMealDialog(
            meal = target,
            errorResId = renameErrorResId,
            isRenaming = isRenaming,
            onClearError = viewModel::clearRenameError,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                viewModel.submitRenameMeal(
                    mealId = target.id,
                    rawNewName = newName,
                    onSuccess = { renameTarget = null }
                )
            }
        )
    }

    deleteTarget?.let { target ->
        DeleteSavedMealDialog(
            meal = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                viewModel.deleteMeal(target.id)
                deleteTarget = null
            }
        )
    }
}

@Composable
private fun SavedMealRow(
    meal: SavedMealUiItem,
    isMenuExpanded: Boolean,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onClickRow: () -> Unit,
    onClickRename: () -> Unit,
    onClickDelete: () -> Unit
) {
    val countText = pluralStringResource(R.plurals.saved_meal_item_count, meal.itemCount, meal.itemCount)
    val kcalText = String.format(Locale.getDefault(), "%.0f", meal.totalCaloriesKcal)
    val baseSummary = stringResource(R.string.saved_meal_summary, countText, kcalText)
    val summaryText = if (meal.unavailableCount > 0) {
        stringResource(R.string.saved_meal_summary_unavailable, baseSummary, meal.unavailableCount)
    } else {
        baseSummary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClickRow)
            .padding(start = Spacing16, end = Spacing8, top = Spacing12, bottom = Spacing12)
            .testTag("saved_meal_row_${meal.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = Spacing8)
        ) {
            Text(
                text = meal.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("saved_meal_summary_${meal.id}")
            )
        }

        Box {
            IconButton(
                onClick = onToggleMenu,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(MinTouchTarget)
                    .testTag("saved_meal_menu_btn_${meal.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.content_desc_saved_meal_menu),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = isMenuExpanded,
                onDismissRequest = onDismissMenu,
                modifier = Modifier.testTag("saved_meal_menu_${meal.id}")
            ) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.action_rename_saved_meal)) },
                    onClick = onClickRename,
                    modifier = Modifier.testTag("saved_meal_rename_${meal.id}")
                )
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.action_delete_saved_meal)) },
                    onClick = onClickDelete,
                    modifier = Modifier.testTag("saved_meal_delete_${meal.id}")
                )
            }
        }
    }
}

@Composable
private fun RenameSavedMealDialog(
    meal: SavedMealUiItem,
    errorResId: Int?,
    isRenaming: Boolean,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameInput by remember(meal.id) { mutableStateOf(meal.name) }

    LaunchedEffect(meal.id) {
        onClearError()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("rename_saved_meal_dialog"),
        title = {
            Text(
                text = stringResource(R.string.dialog_rename_saved_meal_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { updated ->
                        nameInput = updated
                        if (errorResId != null) {
                            onClearError()
                        }
                    },
                    label = { Text(text = stringResource(R.string.label_saved_meal_name)) },
                    isError = errorResId != null,
                    enabled = !isRenaming,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_saved_meal_input")
                )
                if (errorResId != null) {
                    Spacer(modifier = Modifier.height(Spacing8))
                    Text(
                        text = stringResource(errorResId),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("rename_saved_meal_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameInput) },
                enabled = !isRenaming,
                modifier = Modifier.testTag("rename_saved_meal_confirm")
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRenaming,
                modifier = Modifier.testTag("rename_saved_meal_cancel")
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun DeleteSavedMealDialog(
    meal: SavedMealUiItem,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete_saved_meal_dialog"),
        title = {
            Text(
                text = stringResource(R.string.dialog_delete_saved_meal_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.dialog_delete_saved_meal_message, meal.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("delete_saved_meal_confirm")
            ) {
                Text(text = stringResource(R.string.action_delete_saved_meal))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("delete_saved_meal_cancel")
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}
