package com.example.savedmeals.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.di.AppViewModelProvider
import com.example.diary.ui.DiaryEntryUiItem
import com.example.savedmeals.domain.SavedMealItemDraft
import com.example.savedmeals.domain.SavedMealRules
import com.example.ui.theme.Spacing8

@Composable
fun SaveMealDialog(
    entries: List<DiaryEntryUiItem>,
    onDismiss: () -> Unit,
    onSaved: (savedName: String) -> Unit,
    viewModel: SavedMealsViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val errorResId by viewModel.saveErrorResId.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    var mealName by remember { mutableStateOf("") }

    val tooManyItems = entries.size > SavedMealRules.MAX_ITEMS_PER_MEAL

    LaunchedEffect(Unit) {
        viewModel.clearSaveError()
    }

    val effectiveErrorResId = if (tooManyItems) {
        R.string.error_saved_meal_too_many_items
    } else {
        errorResId
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("save_meal_dialog"),
        title = {
            Text(
                text = stringResource(R.string.dialog_save_meal_title),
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
                    value = mealName,
                    onValueChange = { updated ->
                        mealName = updated
                        if (errorResId != null) {
                            viewModel.clearSaveError()
                        }
                    },
                    label = {
                        Text(text = stringResource(R.string.label_saved_meal_name))
                    },
                    isError = effectiveErrorResId != null,
                    enabled = !tooManyItems && !isSaving,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_meal_name_input")
                )
                if (effectiveErrorResId != null) {
                    Spacer(modifier = Modifier.height(Spacing8))
                    Text(
                        text = stringResource(effectiveErrorResId),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("save_meal_error_text")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val drafts = entries.map { entry ->
                        SavedMealItemDraft(
                            foodId = entry.foodId,
                            foodName = entry.foodName,
                            servingAmount = entry.servingAmount,
                            servingLabel = entry.servingLabel,
                            grams = entry.grams
                        )
                    }
                    viewModel.submitSaveMeal(
                        rawName = mealName,
                        items = drafts,
                        onSuccess = onSaved
                    )
                },
                enabled = !tooManyItems && !isSaving,
                modifier = Modifier.testTag("save_meal_confirm_button")
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("save_meal_cancel_button")
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}
