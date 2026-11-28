package com.example.diary.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalMacroColors
import com.example.ui.theme.Spacing2
import com.example.ui.theme.Spacing4
import java.util.Locale
import kotlin.math.roundToInt

enum class MacroSegmentType {
    PROTEIN,
    CARBS,
    FAT
}

data class CalorieRingSegment(
    val type: MacroSegmentType,
    val startAngle: Float,
    val sweepAngle: Float,
    val percentageOfMacros: Int
)

data class OuterCalorieArc(
    val sweepAngle: Float,
    val isOverBudget: Boolean,
    val arcFraction: Float
)

/**
 * Pure function computing outer calorie arc progress against daily calorie goal.
 *
 * Rules:
 * - Arc = min(consumed / target, 1)
 * - Clockwise from top (-90 degrees)
 * - When consumed > target: arc is full (360 degrees) and marked isOverBudget
 */
fun calculateOuterCalorieArc(
    consumedKcal: Double,
    targetKcal: Double
): OuterCalorieArc {
    if (targetKcal <= 0.0 || consumedKcal <= 0.0) {
        return OuterCalorieArc(sweepAngle = 0f, isOverBudget = false, arcFraction = 0f)
    }
    val isOver = consumedKcal > targetKcal
    val fraction = if (isOver) 1f else (consumedKcal / targetKcal).toFloat().coerceIn(0f, 1f)
    val sweep = fraction * 360f
    return OuterCalorieArc(
        sweepAngle = sweep,
        isOverBudget = isOver,
        arcFraction = fraction
    )
}

/**
 * Pure function computing the inner macro composition ring covering the full circle (360 degrees).
 *
 * Rules:
 * - Protein (4 kcal/g), Carbs (4 kcal/g), Fat (9 kcal/g)
 * - Sized by share of macro calories
 * - Covers full circle (360 degrees minus 3 degree gaps)
 * - Segments under 1 degree are skipped and remaining re-evaluated
 * - Clockwise starting at 12 o'clock (-90 degrees), in order Protein, Carbs, Fat
 * - When no macros are eaten (total kcal <= 0), returns empty list (drawing neutral track)
 */
fun calculateMacroCompositionSegments(
    proteinG: Double,
    carbsG: Double,
    fatG: Double
): List<CalorieRingSegment> {
    val pG = maxOf(0.0, proteinG)
    val cG = maxOf(0.0, carbsG)
    val fG = maxOf(0.0, fatG)

    val rawMacros = listOfNotNull(
        if (pG > 0.0) MacroSegmentType.PROTEIN to (pG * 4.0) else null,
        if (cG > 0.0) MacroSegmentType.CARBS to (cG * 4.0) else null,
        if (fG > 0.0) MacroSegmentType.FAT to (fG * 9.0) else null
    )

    val totalMacroKcal = rawMacros.sumOf { it.second }
    if (totalMacroKcal <= 0.0) return emptyList()

    val totalArcDegrees = 360.0

    var activeMacros = rawMacros
    var filtered = true
    while (filtered && activeMacros.isNotEmpty()) {
        val n = activeMacros.size
        val gaps = if (n <= 1) 0 else n
        val totalGapDegrees = gaps * 3.0
        val availableArc = maxOf(0.0, totalArcDegrees - totalGapDegrees)

        val activeMacroKcalSum = activeMacros.sumOf { it.second }
        if (activeMacroKcalSum <= 0.0 || availableArc <= 0.0) {
            return emptyList()
        }

        val remaining = activeMacros.filter { (_, kcal) ->
            val sweep = (kcal / activeMacroKcalSum) * availableArc
            sweep >= 1.0
        }

        if (remaining.size == activeMacros.size) {
            filtered = false
        } else {
            activeMacros = remaining
        }
    }

    if (activeMacros.isEmpty()) return emptyList()

    val n = activeMacros.size
    val gaps = if (n <= 1) 0 else n
    val totalGapDegrees = gaps * 3.0
    val availableArc = maxOf(0.0, totalArcDegrees - totalGapDegrees)
    val activeKcalSum = activeMacros.sumOf { it.second }

    val segments = mutableListOf<CalorieRingSegment>()
    var currentAngle = -90.0 // 12 o'clock

    for (i in activeMacros.indices) {
        val (type, kcal) = activeMacros[i]
        val share = kcal / activeKcalSum
        val sweep = maxOf(0.0, share * availableArc)
        if (sweep < 1.0) continue

        val percent = ((kcal / totalMacroKcal) * 100.0).roundToInt()
        segments.add(
            CalorieRingSegment(
                type = type,
                startAngle = currentAngle.toFloat(),
                sweepAngle = sweep.toFloat(),
                percentageOfMacros = percent
            )
        )
        currentAngle += sweep + (if (n > 1) 3.0 else 0.0)
    }

    return segments
}

/**
 * Backward-compatible function for Phase 4B partial ring tests.
 */
fun calculateCalorieRingSegments(
    proteinG: Double,
    carbsG: Double,
    fatG: Double,
    consumedKcal: Double,
    targetKcal: Double
): List<CalorieRingSegment> {
    if (targetKcal <= 0.0 || consumedKcal <= 0.0) return emptyList()

    val pG = maxOf(0.0, proteinG)
    val cG = maxOf(0.0, carbsG)
    val fG = maxOf(0.0, fatG)

    val rawMacros = listOfNotNull(
        if (pG > 0.0) MacroSegmentType.PROTEIN to (pG * 4.0) else null,
        if (cG > 0.0) MacroSegmentType.CARBS to (cG * 4.0) else null,
        if (fG > 0.0) MacroSegmentType.FAT to (fG * 9.0) else null
    )

    val totalMacroKcal = rawMacros.sumOf { it.second }
    if (totalMacroKcal <= 0.0) return emptyList()

    val arcFraction = (consumedKcal / targetKcal).coerceIn(0.0, 1.0)
    val totalArcDegrees = arcFraction * 360.0

    var activeMacros = rawMacros
    var filtered = true
    while (filtered && activeMacros.isNotEmpty()) {
        val n = activeMacros.size
        val gaps = if (n <= 1 || totalArcDegrees <= 0.0) 0 else if (totalArcDegrees >= 360.0) n else (n - 1)
        val totalGapDegrees = gaps * 3.0
        val availableArc = maxOf(0.0, totalArcDegrees - totalGapDegrees)

        val activeMacroKcalSum = activeMacros.sumOf { it.second }
        if (activeMacroKcalSum <= 0.0 || availableArc <= 0.0) {
            return emptyList()
        }

        val remaining = activeMacros.filter { (_, kcal) ->
            val sweep = (kcal / activeMacroKcalSum) * availableArc
            sweep >= 1.0
        }

        if (remaining.size == activeMacros.size) {
            filtered = false
        } else {
            activeMacros = remaining
        }
    }

    if (activeMacros.isEmpty()) return emptyList()

    val n = activeMacros.size
    val gaps = if (n <= 1 || totalArcDegrees <= 0.0) 0 else if (totalArcDegrees >= 360.0) n else (n - 1)
    val totalGapDegrees = gaps * 3.0
    val availableArc = maxOf(0.0, totalArcDegrees - totalGapDegrees)
    val activeKcalSum = activeMacros.sumOf { it.second }

    val segments = mutableListOf<CalorieRingSegment>()
    var currentAngle = -90.0

    for (i in activeMacros.indices) {
        val (type, kcal) = activeMacros[i]
        val share = kcal / activeKcalSum
        val sweep = maxOf(0.0, share * availableArc)
        if (sweep < 1.0) continue

        val percent = ((kcal / totalMacroKcal) * 100.0).roundToInt()
        segments.add(
            CalorieRingSegment(
                type = type,
                startAngle = currentAngle.toFloat(),
                sweepAngle = sweep.toFloat(),
                percentageOfMacros = percent
            )
        )
        currentAngle += sweep + (if (n > 1) 3.0 else 0.0)
    }

    return segments
}

fun shouldDrawNeutralCalorieArc(
    consumedKcal: Double,
    targetKcal: Double,
    isSegmentsEmpty: Boolean
): Boolean {
    return consumedKcal > 0.0 && targetKcal > 0.0 && isSegmentsEmpty
}

fun shouldDrawNeutralCalorieArc(
    consumedKcal: Double,
    targetKcal: Double,
    segments: List<CalorieRingSegment>
): Boolean = shouldDrawNeutralCalorieArc(consumedKcal, targetKcal, segments.isEmpty())

/**
 * Two-ring concentric summary Canvas:
 * - Outer ring (10 dp stroke): calorie progress vs target (primary, error when over)
 * - Inner ring (8 dp stroke, 6 dp gap inside outer): macro composition (P/C/F)
 * - Center text: consumed kcal, "of {target} kcal", Remaining/Over line
 */
@Composable
fun CalorieRingCanvas(
    consumedCalories: Double,
    targetCalories: Double,
    proteinG: Double = 0.0,
    carbsG: Double = 0.0,
    fatG: Double = 0.0,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    trackColor: Color = LocalMacroColors.current.calorieTrack
) {
    val macroColors = LocalMacroColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    val outerArc = remember(consumedCalories, targetCalories) {
        calculateOuterCalorieArc(consumedCalories, targetCalories)
    }

    val innerSegments = remember(proteinG, carbsG, fatG) {
        calculateMacroCompositionSegments(proteinG, carbsG, fatG)
    }

    val isOverBudget = outerArc.isOverBudget
    val overBudgetCpu = if (isOverBudget) consumedCalories - targetCalories else 0.0
    val remainingKcal = if (!isOverBudget) maxOf(0.0, targetCalories - consumedCalories) else 0.0

    // Accessibility description
    val pKcal = maxOf(0.0, proteinG * 4.0)
    val cKcal = maxOf(0.0, carbsG * 4.0)
    val fKcal = maxOf(0.0, fatG * 9.0)
    val macroSum = pKcal + cKcal + fKcal
    val proteinPct = if (macroSum > 0.0) ((pKcal / macroSum) * 100.0).roundToInt() else 0
    val carbsPct = if (macroSum > 0.0) ((cKcal / macroSum) * 100.0).roundToInt() else 0
    val fatPct = if (macroSum > 0.0) maxOf(0, 100 - proteinPct - carbsPct) else 0

    val consumedStr = String.format(Locale.US, "%.0f", consumedCalories)
    val targetStr = String.format(Locale.US, "%.0f", targetCalories)
    val contentDesc = stringResource(
        R.string.calorie_ring_content_desc,
        consumedStr,
        targetStr,
        proteinPct,
        carbsPct,
        fatPct
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDesc }
            .testTag("calorie_ring_canvas")
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val outerStrokePx = 10.dp.toPx()
            val outerHalfStroke = outerStrokePx / 2f
            val outerArcSize = Size(this.size.width - outerStrokePx, this.size.height - outerStrokePx)
            val outerArcTopLeft = Offset(outerHalfStroke, outerHalfStroke)
            val outerStroke = Stroke(width = outerStrokePx, cap = StrokeCap.Butt)

            // 1. Draw outer background track
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = outerArcTopLeft,
                size = outerArcSize,
                style = outerStroke
            )

            // 2. Draw outer calorie progress arc
            if (outerArc.sweepAngle > 0f) {
                val outerColor = if (outerArc.isOverBudget) errorColor else primaryColor
                drawArc(
                    color = outerColor,
                    startAngle = -90f,
                    sweepAngle = outerArc.sweepAngle,
                    useCenter = false,
                    topLeft = outerArcTopLeft,
                    size = outerArcSize,
                    style = outerStroke
                )
            }

            // 3. Inner ring geometry (6 dp gap inside outer ring, 8 dp stroke)
            val gapPx = 6.dp.toPx()
            val innerStrokePx = 8.dp.toPx()
            val innerHalfStroke = innerStrokePx / 2f
            val innerOffset = outerStrokePx + gapPx + innerHalfStroke
            val innerDiameter = this.size.width - (2f * innerOffset)
            val innerArcSize = Size(innerDiameter, innerDiameter)
            val innerArcTopLeft = Offset(innerOffset, innerOffset)
            val innerStroke = Stroke(width = innerStrokePx, cap = StrokeCap.Butt)

            // 4. Draw inner background track
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = innerArcTopLeft,
                size = innerArcSize,
                style = innerStroke
            )

            // 5. Draw inner macro composition segments (or neutral if empty)
            if (innerSegments.isNotEmpty()) {
                for (segment in innerSegments) {
                    val color = when (segment.type) {
                        MacroSegmentType.PROTEIN -> macroColors.protein
                        MacroSegmentType.CARBS -> macroColors.carbs
                        MacroSegmentType.FAT -> macroColors.fat
                    }
                    drawArc(
                        color = color,
                        startAngle = segment.startAngle,
                        sweepAngle = segment.sweepAngle,
                        useCenter = false,
                        topLeft = innerArcTopLeft,
                        size = innerArcSize,
                        style = innerStroke
                    )
                }
            }
        }

        // Center display text
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = Spacing4)
        ) {
            Text(
                text = consumedStr,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("calorie_ring_consumed_text")
            )

            Text(
                text = stringResource(R.string.format_calorie_ratio, targetStr),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("calorie_ring_target_text")
            )

            if (isOverBudget) {
                Text(
                    text = stringResource(
                        R.string.format_over_budget_kcal,
                        String.format(Locale.US, "%.0f", overBudgetCpu)
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = Spacing2)
                        .testTag("calorie_ring_over_budget_text")
                )
            } else if (consumedCalories > 0.0) {
                Text(
                    text = stringResource(
                        R.string.format_remaining_budget_kcal,
                        String.format(Locale.US, "%.0f", remainingKcal)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = Spacing2)
                        .testTag("calorie_ring_remaining_text")
                )
            }
        }
    }
}
