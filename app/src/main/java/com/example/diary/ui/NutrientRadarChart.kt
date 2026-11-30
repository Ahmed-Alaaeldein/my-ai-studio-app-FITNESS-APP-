package com.example.diary.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.targets.domain.RadarAxis
import com.example.targets.domain.RadarAxisState
import com.example.targets.domain.RadarChartData
import com.example.targets.domain.axisAngleDegrees
import com.example.targets.domain.radiusFraction
import com.example.targets.domain.vertexCoordinates
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun NutrientRadarSection(
    radarData: RadarChartData,
    onNavigateToTargets: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (radarData) {
        is RadarChartData.NotEnoughAxes -> {
            RadarFallbackCard(
                onNavigateToTargets = onNavigateToTargets,
                modifier = modifier
            )
        }
        is RadarChartData.EmptyDay -> {
            RadarChartCard(
                axes = radarData.axes,
                isEmptyDay = true,
                onNavigateToTargets = onNavigateToTargets,
                modifier = modifier
            )
        }
        is RadarChartData.Ready -> {
            RadarChartCard(
                axes = radarData.axes,
                isEmptyDay = false,
                onNavigateToTargets = onNavigateToTargets,
                modifier = modifier
            )
        }
    }
}

@Composable
fun RadarFallbackCard(
    onNavigateToTargets: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("radar_fallback_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.radar_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.radar_fallback_message),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onNavigateToTargets,
                modifier = Modifier
                    .testTag("radar_choose_nutrients_button")
                    .height(48.dp)
            ) {
                Text(stringResource(R.string.radar_action_choose_nutrients))
            }
        }
    }
}

@Composable
fun RadarChartCard(
    axes: List<RadarAxis>,
    isEmptyDay: Boolean,
    onNavigateToTargets: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentDesc = stringResource(R.string.radar_chart_content_desc)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("radar_chart_card")
            .semantics { this.contentDescription = contentDesc },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.radar_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // 100% Target Legend Indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp, 3.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(2.dp)
                            )
                    )
                    Text(
                        text = stringResource(R.string.radar_target_ring_legend),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Radar Canvas
            RadarCanvasView(
                axes = axes,
                isEmptyDay = isEmptyDay,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 300.dp)
                    .aspectRatio(1f)
                    .padding(8.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Highlighted Nutrients List Under Chart
            RadarNutrientsList(
                axes = axes,
                isEmptyDay = isEmptyDay,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun RadarCanvasView(
    axes: List<RadarAxis>,
    isEmptyDay: Boolean,
    modifier: Modifier = Modifier
) {
    val axisCount = axes.size
    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryFillColor = primaryColor.copy(alpha = 0.22f)
    val outlineVariantColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val targetRingColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
    val errorColor = MaterialTheme.colorScheme.error
    val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    val emptyMessage = stringResource(R.string.radar_empty_day_message)
    val notReportedPattern = stringResource(R.string.radar_axis_not_reported_label)
    val noTargetPattern = stringResource(R.string.radar_axis_no_target_label)
    val axisLabels = remember(axes, notReportedPattern, noTargetPattern) {
        axes.map { axis ->
            val baseName = if (axis.name.length > 12) {
                axis.name.take(11) + "…"
            } else {
                axis.name
            }
            when (axis.state) {
                RadarAxisState.NOT_REPORTED -> String.format(notReportedPattern, baseName)
                RadarAxisState.NO_TARGET -> String.format(noTargetPattern, baseName)
                else -> baseName
            }
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        color = onSurfaceVariantColor
    )
    val emptyDayStyle = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        color = onSurfaceVariantColor,
        textAlign = TextAlign.Center
    )

    Canvas(modifier = modifier) {
        val center = Pair(size.width / 2f, size.height / 2f)
        // Ample margin so outer labels don't get clipped
        val outerMargin = 38.dp.toPx()
        val radius = (min(size.width, size.height) / 2f) - outerMargin

        if (radius <= 0f) return@Canvas

        // 1. Draw concentric grid web rings:
        // Ring 1: 25% (fraction 0.20)
        // Ring 2: 50% (fraction 0.40)
        // Ring 3: 75% (fraction 0.60)
        // Ring 4: 100% Target ring (fraction 0.80) -> Bold / Accent
        // Ring 5: 125% Outer boundary (fraction 1.00)
        val fractions = listOf(0.2f, 0.4f, 0.6f, 0.8f, 1.0f)
        for (f in fractions) {
            val r = radius * f
            val isTargetRing = f == 0.8f
            drawCircle(
                color = if (isTargetRing) targetRingColor else outlineVariantColor,
                radius = r,
                center = Offset(center.first, center.second),
                style = Stroke(
                    width = if (isTargetRing) 2.dp.toPx() else 1.dp.toPx()
                )
            )
        }

        // 2. Draw radial spoke lines
        for (i in 0 until axisCount) {
            val axis = axes[i]
            val angle = axisAngleDegrees(i, axisCount)
            val outerPoint = vertexCoordinates(center, radius, angle, 1.0f)

            val isNoTarget = axis.state == RadarAxisState.NO_TARGET
            drawLine(
                color = if (isNoTarget) outlineVariantColor.copy(alpha = 0.4f) else outlineVariantColor,
                start = Offset(center.first, center.second),
                end = Offset(outerPoint.first, outerPoint.second),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (isNoTarget) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null
            )
        }

        // 3. Draw Data Polygon (only if not empty day)
        if (!isEmptyDay) {
            val validVertices = mutableListOf<Pair<Float, Float>>()
            val allAxisVertices = mutableListOf<Pair<Float, Float>?>()

            for (i in 0 until axisCount) {
                val axis = axes[i]
                if (axis.state == RadarAxisState.NO_TARGET) {
                    allAxisVertices.add(null)
                } else {
                    val angle = axisAngleDegrees(i, axisCount)
                    val percent = axis.percentOfTarget ?: 0.0
                    val fraction = radiusFraction(percent)
                    val pt = vertexCoordinates(center, radius, angle, fraction)
                    validVertices.add(pt)
                    allAxisVertices.add(pt)
                }
            }

            if (validVertices.size >= 3) {
                val polygonPath = Path().apply {
                    moveTo(validVertices[0].first, validVertices[0].second)
                    for (j in 1 until validVertices.size) {
                        lineTo(validVertices[j].first, validVertices[j].second)
                    }
                    close()
                }
                // Fill polygon
                drawPath(path = polygonPath, color = primaryFillColor)
                // Stroke polygon outline
                drawPath(
                    path = polygonPath,
                    color = primaryColor,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // 4. Draw markers on vertices
            for (i in 0 until axisCount) {
                val axis = axes[i]
                val angle = axisAngleDegrees(i, axisCount)
                when (axis.state) {
                    RadarAxisState.VALUE -> {
                        val percent = axis.percentOfTarget ?: 0.0
                        val fraction = radiusFraction(percent)
                        val pt = vertexCoordinates(center, radius, angle, fraction)
                        drawCircle(
                            color = primaryColor,
                            radius = 4.5.dp.toPx(),
                            center = Offset(pt.first, pt.second)
                        )
                    }
                    RadarAxisState.NOT_REPORTED -> {
                        // Hollow circle at center
                        drawCircle(
                            color = onSurfaceVariantColor,
                            radius = 4.dp.toPx(),
                            center = Offset(center.first, center.second),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    RadarAxisState.PARTIAL -> {
                        // Hollow ring marker at vertex
                        val percent = axis.percentOfTarget ?: 0.0
                        val fraction = radiusFraction(percent)
                        val pt = vertexCoordinates(center, radius, angle, fraction)
                        drawCircle(
                            color = primaryColor,
                            radius = 4.5.dp.toPx(),
                            center = Offset(pt.first, pt.second),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    RadarAxisState.OVER_MAX -> {
                        // Error colored solid circle
                        val percent = axis.percentOfTarget ?: 0.0
                        val fraction = radiusFraction(percent)
                        val pt = vertexCoordinates(center, radius, angle, fraction)
                        drawCircle(
                            color = errorColor,
                            radius = 5.5.dp.toPx(),
                            center = Offset(pt.first, pt.second)
                        )
                    }
                    RadarAxisState.NO_TARGET -> {
                        // Excluded / no vertex marker
                    }
                }
            }
        } else {
            // Empty Day overlay message in center
            val measuredText = textMeasurer.measure(
                text = AnnotatedString(emptyMessage),
                style = emptyDayStyle
            )
            drawText(
                textLayoutResult = measuredText,
                topLeft = Offset(
                    x = center.first - (measuredText.size.width / 2f),
                    y = center.second - (measuredText.size.height / 2f)
                )
            )
        }

        // 5. Draw Axis Labels around outer ring
        for (i in 0 until axisCount) {
            val axis = axes[i]
            val angle = axisAngleDegrees(i, axisCount)

            val labelText = axisLabels[i]

            val textColor = if (axis.state == RadarAxisState.OVER_MAX) errorColor else onSurfaceVariantColor
            val measured = textMeasurer.measure(
                text = AnnotatedString(labelText),
                style = labelStyle.copy(color = textColor)
            )

            // Position label outside the 125% ring (r = radius + offset)
            val labelRadius = radius + 14.dp.toPx()
            val rad = Math.toRadians(angle)
            val lx = center.first + (labelRadius * cos(rad)).toFloat()
            val ly = center.second + (labelRadius * sin(rad)).toFloat()

            // Center the text bounding box on (lx, ly)
            val drawX = lx - (measured.size.width / 2f)
            val drawY = ly - (measured.size.height / 2f)

            drawText(
                textLayoutResult = measured,
                topLeft = Offset(drawX, drawY)
            )
        }
    }
}

@Composable
fun RadarNutrientsList(
    axes: List<RadarAxis>,
    isEmptyDay: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        axes.forEach { axis ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Nutrient Name + Status Note
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = axis.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Status tag for special states
                        when (axis.state) {
                            RadarAxisState.NOT_REPORTED -> {
                                Text(
                                    text = stringResource(R.string.radar_status_not_reported_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            RadarAxisState.OVER_MAX -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = if (axis.isCdrr) {
                                            stringResource(R.string.radar_status_over_cdrr)
                                        } else {
                                            stringResource(R.string.radar_status_over_max)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            RadarAxisState.PARTIAL -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.radar_status_partial),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            RadarAxisState.NO_TARGET -> {
                                Text(
                                    text = stringResource(R.string.radar_status_no_target),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            RadarAxisState.VALUE -> {}
                        }
                    }

                    // Amounts: logged / target
                    val loggedText = if (isEmptyDay || axis.state == RadarAxisState.NOT_REPORTED) {
                        stringResource(R.string.format_nutrient_value, "0", axis.unit)
                    } else {
                        val roundedVal = if (axis.rawAmount >= 10.0) {
                            String.format("%.0f", axis.rawAmount)
                        } else {
                            String.format("%.1f", axis.rawAmount)
                        }
                        stringResource(R.string.format_nutrient_value, roundedVal, axis.unit)
                    }

                    val targetText = if (axis.targetAmount != null && axis.targetAmount > 0.0) {
                        val roundedTarget = if (axis.targetAmount >= 10.0) {
                            String.format("%.0f", axis.targetAmount)
                        } else {
                            String.format("%.1f", axis.targetAmount)
                        }
                        stringResource(R.string.radar_target_amount_format, roundedTarget, axis.unit)
                    } else {
                        stringResource(R.string.targets_no_target)
                    }

                    Text(
                        text = stringResource(R.string.format_bullet_pair, loggedText, targetText),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Percentage display
                val percentText = when {
                    isEmptyDay -> stringResource(R.string.format_percent_int, 0)
                    axis.state == RadarAxisState.NO_TARGET -> stringResource(R.string.placeholder_em_dash)
                    axis.state == RadarAxisState.NOT_REPORTED -> stringResource(R.string.radar_status_not_reported)
                    axis.percentOfTarget != null -> {
                        // True unrounded percentage displayed rounded to nearest integer
                        val roundedPercent = Math.round(axis.percentOfTarget).toInt()
                        if (axis.state == RadarAxisState.PARTIAL) {
                            stringResource(R.string.radar_percent_at_least, roundedPercent)
                        } else {
                            stringResource(R.string.format_percent_int, roundedPercent)
                        }
                    }
                    else -> stringResource(R.string.placeholder_em_dash)
                }

                val percentColor = when (axis.state) {
                    RadarAxisState.OVER_MAX -> MaterialTheme.colorScheme.error
                    RadarAxisState.NOT_REPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
                    RadarAxisState.NO_TARGET -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> if ((axis.percentOfTarget ?: 0.0) >= 100.0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                }

                Text(
                    text = percentText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = percentColor
                )
            }
        }
    }
}
