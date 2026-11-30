package com.example.nutritiontrend.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionTrendScreen(
    viewModel: NutritionTrendViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nutrition_trends_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("nutrition_trend_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nutrition_trend_back)
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (val state = uiState) {
                is NutritionTrendUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.testTag("nutrition_trend_loading")
                        )
                    }
                }
                is NutritionTrendUiState.Error -> {
                    NutritionTrendErrorContent(
                        onRetry = viewModel::retry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = ScreenMaxWidth)
                            .padding(Spacing16)
                    )
                }
                is NutritionTrendUiState.Ready -> {
                    NutritionTrendReadyContent(
                        state = state,
                        onSelectWindow = viewModel::onSelectWindow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = ScreenMaxWidth)
                            .padding(horizontal = Spacing16, vertical = Spacing8)
                    )
                }
            }
        }
    }
}

@Composable
private fun NutritionTrendErrorContent(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(Spacing16))
        Text(
            text = stringResource(R.string.nutrition_trend_error_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(Spacing16))
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag("retry_button")
        ) {
            Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.width(Spacing8))
            Text(stringResource(R.string.nutrition_trend_action_retry))
        }
    }
}

@Composable
private fun NutritionTrendReadyContent(
    state: NutritionTrendUiState.Ready,
    onSelectWindow: (TrendWindow) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val activeTrend = state.activeTrend
    val locale = Locale.getDefault()

    Column(
        modifier = modifier
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(Spacing16)
    ) {
        // Range Filter Chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            FilterChip(
                selected = state.selectedWindow == TrendWindow.DAYS_7,
                onClick = { onSelectWindow(TrendWindow.DAYS_7) },
                label = { Text(stringResource(R.string.nutrition_trend_range_7d)) },
                modifier = Modifier.testTag("range_chip_7")
            )
            FilterChip(
                selected = state.selectedWindow == TrendWindow.DAYS_30,
                onClick = { onSelectWindow(TrendWindow.DAYS_30) },
                label = { Text(stringResource(R.string.nutrition_trend_range_30d)) },
                modifier = Modifier.testTag("range_chip_30")
            )
        }

        // Empty state vs Data state
        if (activeTrend.loggedDays == 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    Text(
                        text = if (state.isCurrentWindowEmptyWithAlternateData) {
                            stringResource(R.string.nutrition_trend_empty_try_other)
                        } else {
                            stringResource(R.string.nutrition_trend_empty_both)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Summary Card
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing4)
                ) {
                    val avgKcalFormatted = String.format(locale, "%,d", activeTrend.avgKcal?.roundToInt() ?: 0)
                    Text(
                        text = stringResource(R.string.nutrition_trend_summary_kcal, avgKcalFormatted),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.nutrition_trend_summary_kcal_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(Spacing4))

                    Text(
                        text = stringResource(
                            R.string.nutrition_trend_days_logged,
                            activeTrend.loggedDays,
                            activeTrend.windowDays
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Target comparison line
                    if (state.targetKcal != null && activeTrend.targetDeltaKcal != null) {
                        val delta = activeTrend.targetDeltaKcal
                        val deltaText = when {
                            delta > 0 -> stringResource(R.string.nutrition_trend_target_above, delta)
                            delta < 0 -> stringResource(R.string.nutrition_trend_target_below, abs(delta))
                            else -> stringResource(R.string.nutrition_trend_target_on, state.targetKcal)
                        }
                        Text(
                            text = deltaText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    Text(
                        text = stringResource(R.string.nutrition_trend_today_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Bar Chart Card
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    if (state.targetKcal != null) {
                        Text(
                            text = stringResource(R.string.nutrition_trend_target_line_label, state.targetKcal),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    NutritionTrendBarChart(
                        trend = activeTrend,
                        targetKcal = state.targetKcal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                    )
                }
            }

            // Macros Card
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing16),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    Text(
                        text = stringResource(R.string.nutrition_trend_macros_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    val wholeSplit = NutritionTrendMath.roundMacroSplitToWholePercents(activeTrend.macroSplit)

                    if (wholeSplit != null) {
                        val proteinColor = MaterialTheme.colorScheme.primary
                        val carbsColor = MaterialTheme.colorScheme.secondary
                        val fatColor = MaterialTheme.colorScheme.tertiary

                        // Stacked horizontal split bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                        ) {
                            if (wholeSplit.proteinPct > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(wholeSplit.proteinPct.toFloat())
                                        .fillMaxHeight()
                                        .background(proteinColor)
                                )
                            }
                            if (wholeSplit.carbsPct > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(wholeSplit.carbsPct.toFloat())
                                        .fillMaxHeight()
                                        .background(carbsColor)
                                )
                            }
                            if (wholeSplit.fatPct > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(wholeSplit.fatPct.toFloat())
                                        .fillMaxHeight()
                                        .background(fatColor)
                                )
                            }
                        }

                        // Macro details row
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing4)
                        ) {
                            val proStr = String.format(locale, "%.1f", activeTrend.avgProteinG ?: 0.0)
                            val carbStr = String.format(locale, "%.1f", activeTrend.avgCarbsG ?: 0.0)
                            val fatStr = String.format(locale, "%.1f", activeTrend.avgFatG ?: 0.0)

                            Text(
                                text = stringResource(R.string.nutrition_trend_protein_format, proStr, wholeSplit.proteinPct),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.nutrition_trend_carbs_format, carbStr, wholeSplit.carbsPct),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.nutrition_trend_fat_format, fatStr, wholeSplit.fatPct),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Fiber Row
                    Spacer(modifier = Modifier.height(Spacing4))
                    if (activeTrend.fiberDaysWithData > 0) {
                        val fiberStr = String.format(locale, "%.1f", activeTrend.avgFiberG ?: 0.0)
                        Text(
                            text = stringResource(
                                R.string.nutrition_trend_fiber_coverage,
                                fiberStr,
                                activeTrend.fiberDaysWithData,
                                activeTrend.loggedDays
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.nutrition_trend_fiber_no_data),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Skipped entries note
            if (activeTrend.unresolvedEntryCount > 0) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing4),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing8))
                    Text(
                        text = stringResource(R.string.nutrition_trend_orphan_entries, activeTrend.unresolvedEntryCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun NutritionTrendBarChart(
    trend: com.example.nutritiontrend.domain.NutritionTrend,
    targetKcal: Int?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val locale = Locale.getDefault()
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }

    val barColor = MaterialTheme.colorScheme.primary
    val tickColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val targetLineColor = MaterialTheme.colorScheme.secondary

    val targetLabelText = targetKcal?.let { stringResource(R.string.nutrition_trend_target_line_label, it) }

    val accessibilityText = if (trend.loggedDays > 0) {
        val avgStr = String.format(locale, "%,d", trend.avgKcal?.roundToInt() ?: 0)
        stringResource(
            R.string.nutrition_trend_chart_accessibility,
            trend.windowDays,
            avgStr,
            trend.loggedDays
        )
    } else {
        stringResource(R.string.nutrition_trend_chart_accessibility_empty, trend.windowDays)
    }

    val tickLabelStyle = TextStyle(
        fontSize = 10.sp,
        color = labelColor
    )
    val targetTextStyle = TextStyle(
        fontSize = 10.sp,
        color = targetLineColor
    )

    Box(
        modifier = modifier
            .testTag("nutrition_trend_bar_chart")
            .semantics { contentDescription = accessibilityText }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
            .drawWithCache {
                val paddingStartPx = with(density) { 36.dp.toPx() }
                val paddingEndPx = with(density) { 12.dp.toPx() }
                val paddingTopPx = with(density) { 16.dp.toPx() }
                val paddingBottomPx = with(density) { 24.dp.toPx() }

                val layout = NutritionTrendMath.computeBarChartLayout(
                    series = trend.series,
                    targetKcal = targetKcal,
                    widthPx = size.width,
                    heightPx = size.height,
                    paddingStartPx = paddingStartPx,
                    paddingEndPx = paddingEndPx,
                    paddingTopPx = paddingTopPx,
                    paddingBottomPx = paddingBottomPx
                )

                val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)

                onDrawBehind {
                    // Draw horizontal Y tick lines and values
                    for (tick in layout.yTicks) {
                        drawLine(
                            color = tickColor,
                            start = Offset(layout.plotLeft, tick.y),
                            end = Offset(layout.plotRight, tick.y),
                            strokeWidth = 1f
                        )
                        val tickText = String.format(locale, "%.0f", tick.value)
                        val textLayoutResult = textMeasurer.measure(tickText, tickLabelStyle)
                        drawText(
                            textLayoutResult = textLayoutResult,
                            topLeft = Offset(
                                x = (layout.plotLeft - textLayoutResult.size.width - 6f).coerceAtLeast(0f),
                                y = tick.y - (textLayoutResult.size.height / 2f)
                            )
                        )
                    }

                    // Draw Target dashed line if present
                    if (layout.targetLineY != null) {
                        drawLine(
                            color = targetLineColor,
                            start = Offset(layout.plotLeft, layout.targetLineY),
                            end = Offset(layout.plotRight, layout.targetLineY),
                            strokeWidth = 2f,
                            pathEffect = dashedEffect
                        )
                        if (targetLabelText != null) {
                            val targetLayout = textMeasurer.measure(targetLabelText, targetTextStyle)
                            drawText(
                                textLayoutResult = targetLayout,
                                topLeft = Offset(
                                    x = layout.plotRight - targetLayout.size.width,
                                    y = layout.targetLineY - targetLayout.size.height - 2f
                                )
                            )
                        }
                    }

                    // Draw Bars
                    val cornerRadius = CornerRadius(4f, 4f)
                    for (bar in layout.bars) {
                        if (bar.isLogged) {
                            val barHeight = bar.bottom - bar.top
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(bar.left, bar.top),
                                size = Size(bar.right - bar.left, barHeight),
                                cornerRadius = cornerRadius
                            )
                        }
                    }

                    // Draw X-axis date labels
                    for (xLabel in layout.xLabels) {
                        val date = LocalDate.ofEpochDay(xLabel.epochDay)
                        val formattedDate = date.format(dateFormatter)
                        val xTextLayout = textMeasurer.measure(formattedDate, tickLabelStyle)
                        drawText(
                            textLayoutResult = xTextLayout,
                            topLeft = Offset(
                                x = xLabel.x - (xTextLayout.size.width / 2f),
                                y = layout.plotBottom + 4f
                            )
                        )
                    }
                }
            }
        ) {}
    }
}
