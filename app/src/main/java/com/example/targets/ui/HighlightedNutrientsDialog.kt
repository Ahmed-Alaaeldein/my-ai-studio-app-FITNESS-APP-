package com.example.targets.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.targets.domain.NutrientCatalogItem
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing8

@Composable
fun HighlightedNutrientsDialog(
    catalog: List<NutrientCatalogItem>,
    selectedKeys: List<String>,
    onToggleKey: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredCatalog = remember(searchQuery, catalog) {
        if (searchQuery.isBlank()) {
            catalog
        } else {
            catalog.filter { it.name.contains(searchQuery, ignoreCase = true) || it.group.contains(searchQuery, ignoreCase = true) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.highlighted_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(Spacing4Dp))
                Text(
                    text = stringResource(R.string.highlighted_count_format, selectedKeys.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selectedKeys.size >= 8) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.highlighted_filter_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("highlighted_search_field")
                )

                if (selectedKeys.size >= 8) {
                    Spacer(modifier = Modifier.height(Spacing8))
                    Text(
                        text = stringResource(R.string.highlighted_limit_reached),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("highlighted_limit_notice")
                    )
                }

                Spacer(modifier = Modifier.height(Spacing12))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 350.dp)
                        .testTag("highlighted_nutrients_list")
                ) {
                    items(filteredCatalog, key = { it.key }) { item ->
                        val isSelected = selectedKeys.contains(item.key)
                        val canSelectMore = selectedKeys.size < 8

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isSelected || canSelectMore) {
                                    onToggleKey(item.key)
                                }
                                .padding(vertical = 4.dp)
                                .testTag("highlighted_item_${item.key}")
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { onToggleKey(item.key) },
                                enabled = isSelected || canSelectMore
                            )
                            Spacer(modifier = Modifier.width(Spacing8))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected || canSelectMore) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                )
                                Text(
                                    text = stringResource(R.string.format_bullet_pair, item.group, item.unit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("highlighted_dialog_done_button")
            ) {
                Text(stringResource(R.string.action_done))
            }
        },
        modifier = modifier.testTag("highlighted_nutrients_dialog")
    )
}

private val Spacing4Dp = 4.dp
