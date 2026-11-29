package com.example.weight.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.WorkoutFitnessApplication
import com.example.di.AppViewModelProvider
import com.example.settings.domain.WeightUnit
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import com.example.weight.domain.WeightFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ProgressBodyWeightCard(
    onOpenWeightLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as? WorkoutFitnessApplication
    if (app != null) {
        val cardViewModel: ProgressWeightCardViewModel = viewModel(factory = AppViewModelProvider.Factory)
        val uiState by cardViewModel.uiState.collectAsStateWithLifecycle()
        ProgressBodyWeightCardContent(
            uiState = uiState,
            onOpenWeightLog = onOpenWeightLog,
            modifier = modifier
        )
    } else {
        ProgressBodyWeightCardContent(
            uiState = ProgressWeightCardUiState(),
            onOpenWeightLog = onOpenWeightLog,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressBodyWeightCardContent(
    uiState: ProgressWeightCardUiState,
    onOpenWeightLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unitLabel = stringResource(
        if (uiState.weightUnit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb
    )
    val cardDescription = stringResource(R.string.progress_weight_card_content_desc)
    val dateFormatter = remember(Locale.getDefault()) {
        DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                onClickLabel = cardDescription,
                onClick = onOpenWeightLog
            )
            .semantics { contentDescription = cardDescription }
            .testTag("progress_body_weight_card")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing12, vertical = Spacing8)
        ) {
            val fontScale = LocalDensity.current.fontScale
            val useStacked = fontScale >= 1.4f || maxWidth < 250.dp

            if (useStacked) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing8),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WeightCardMetricsColumn(
                        uiState = uiState,
                        unitLabel = unitLabel,
                        dateFormatter = dateFormatter,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = onOpenWeightLog,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("progress_log_weight_button")
                    ) {
                        Text(text = stringResource(R.string.progress_weight_action_log))
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WeightCardMetricsColumn(
                        uiState = uiState,
                        unitLabel = unitLabel,
                        dateFormatter = dateFormatter,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    OutlinedButton(
                        onClick = onOpenWeightLog,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("progress_log_weight_button")
                    ) {
                        Text(text = stringResource(R.string.progress_weight_action_log))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeightCardMetricsColumn(
    uiState: ProgressWeightCardUiState,
    unitLabel: String,
    dateFormatter: DateTimeFormatter,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing4),
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.progress_body_weight_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val latestKg = uiState.latestWeightKg
        val latestDay = uiState.latestEpochDay
        if (latestKg == null || latestDay == null) {
            Text(
                text = stringResource(R.string.progress_weight_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("progress_weight_empty_text")
            )
        } else {
            val weightText = stringResource(
                R.string.progress_weight_latest_format,
                WeightFormatter.formatWeightNumber(latestKg, uiState.weightUnit),
                unitLabel
            )
            val dateText = formatRelativeWeightDate(
                epochDay = latestDay,
                todayEpochDay = uiState.todayEpochDay,
                dateFormatter = dateFormatter
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing8),
                verticalArrangement = Arrangement.spacedBy(Spacing4),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = weightText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("progress_weight_latest_value")
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .testTag("progress_weight_latest_date")
                )
                uiState.sevenDayChangeKg?.let { deltaKg ->
                    val deltaStr = WeightFormatter.formatSignedDeltaNumber(deltaKg, uiState.weightUnit)
                    Text(
                        text = stringResource(R.string.progress_weight_7d_change, deltaStr, unitLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("progress_weight_7d_change")
                    )
                }
            }
        }
    }
}

@Composable
internal fun formatRelativeWeightDate(
    epochDay: Long,
    todayEpochDay: Long,
    dateFormatter: DateTimeFormatter
): String {
    return when (epochDay) {
        todayEpochDay -> stringResource(R.string.label_today)
        todayEpochDay - 1L -> stringResource(R.string.label_yesterday)
        else -> LocalDate.ofEpochDay(epochDay).format(dateFormatter)
    }
}
