package com.example.workoutlog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.workoutlog.timer.RestTimerUiSnapshot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RestTimerBar(
    snapshot: RestTimerUiSnapshot,
    onAdjustSeconds: (Int) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (snapshot) {
        RestTimerUiSnapshot.Idle -> return
        is RestTimerUiSnapshot.Running -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                tonalElevation = 4.dp,
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("rest_timer_bar")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val minusDesc = stringResource(R.string.rest_timer_desc_minus_15)
                    val plusDesc = stringResource(R.string.rest_timer_desc_plus_15)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing8),
                        verticalArrangement = Arrangement.spacedBy(Spacing4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing12, vertical = Spacing8)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(end = Spacing4)
                        ) {
                            Text(
                                text = stringResource(R.string.rest_timer_bar_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = stringResource(
                                    R.string.rest_timer_remaining_format,
                                    snapshot.remainingSeconds / 60,
                                    snapshot.remainingSeconds % 60
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testTag("rest_timer_countdown")
                            )
                        }
                        OutlinedButton(
                            onClick = { onAdjustSeconds(-15) },
                            contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing4),
                            modifier = Modifier
                                .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                .semantics { contentDescription = minusDesc }
                                .testTag("rest_timer_minus_15")
                        ) {
                            Text(
                                text = stringResource(R.string.rest_timer_action_minus_15),
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = { onAdjustSeconds(15) },
                            contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing4),
                            modifier = Modifier
                                .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                .semantics { contentDescription = plusDesc }
                                .testTag("rest_timer_plus_15")
                        ) {
                            Text(
                                text = stringResource(R.string.rest_timer_action_plus_15),
                                maxLines = 1
                            )
                        }
                        TextButton(
                            onClick = onSkip,
                            contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing4),
                            modifier = Modifier
                                .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                .testTag("rest_timer_skip")
                        ) {
                            Text(
                                text = stringResource(R.string.rest_timer_action_skip),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        RestTimerUiSnapshot.Finished -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                tonalElevation = 4.dp,
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("rest_timer_bar")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(Spacing4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing12, vertical = Spacing8)
                    ) {
                        Text(
                            text = stringResource(R.string.rest_timer_status_finished),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .testTag("rest_timer_finished_text")
                        )
                        TextButton(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = Spacing12, vertical = Spacing4),
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                                .testTag("rest_timer_dismiss")
                        ) {
                            Text(
                                text = stringResource(R.string.rest_timer_action_dismiss),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
