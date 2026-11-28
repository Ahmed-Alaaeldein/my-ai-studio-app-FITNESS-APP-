package com.example.export.domain

import com.example.progress.domain.VolumeBand
import com.example.progress.domain.WeeklyMuscleVolumeSummary
import com.example.progress.domain.WeeklyVolumeWindow
import com.example.settings.domain.WeightUnit
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.MuscleRegion
import java.util.Locale

object PdfPageSpec {
    const val PAGE_WIDTH_PT = 595
    const val PAGE_HEIGHT_PT = 842
    const val MARGIN_PT = 36f
    const val CONTENT_LEFT_PT = MARGIN_PT
    const val CONTENT_RIGHT_PT = PAGE_WIDTH_PT - MARGIN_PT
    const val CONTENT_WIDTH_PT = PAGE_WIDTH_PT - (2f * MARGIN_PT)
    const val HEADER_TOP_PT = MARGIN_PT
    const val HEADER_HEIGHT_PT = 40f
    const val CONTENT_TOP_PT = MARGIN_PT + HEADER_HEIGHT_PT + 8f
    const val FOOTER_HEIGHT_PT = 22f
    const val CONTENT_BOTTOM_PT = PAGE_HEIGHT_PT - MARGIN_PT - FOOTER_HEIGHT_PT - 6f
    const val FOOTER_BASELINE_OFFSET_PT = 12f
}

object PdfReportConstants {
    const val REPORT_TITLE = "Fitness & Nutrition Report"
    const val APP_NAME_FOOTER = "Workout & Fitness"

    const val SECTION_SUMMARY = "Summary"
    const val SECTION_NUTRITION_SUMMARY = "Nutrition Summary"
    const val SECTION_WORKOUT_SUMMARY = "Workout Summary"
    const val SECTION_NUTRIENT_AVERAGES = "Daily Nutrient Averages"
    const val SECTION_TOP_EXERCISES = "Workouts & Top Exercises"
    const val SECTION_MUSCLE_VOLUME = "Muscle Volume"

    const val NO_DATA_IN_RANGE = "No data in this range."
    const val NO_NUTRITION_DATA = "Nutrition: No data in this range."
    const val NO_WORKOUT_DATA = "Workouts: No data in this range."
    const val NO_REPORTABLE_NUTRIENTS = "No reportable nutrient data in this range."
    const val NO_MUSCLE_SETS_WINDOW = "No sets logged in this 7-day window."

    const val SUPPLEMENT_NOTE =
        "Totals include supplements; supplement-only upper limits are checked separately on the Day Report."
    const val MUSCLE_HEURISTIC_LABEL = "Heuristic, not clinical"

    const val FLAG_OVER_MAX = "Over max"
    const val FLAG_ABOVE_CDRR = "Above CDRR"

    val MACRO_SUMMARY_HEADERS = listOf("Metric", "Daily Avg", "Target", "%")
    val NUTRIENT_TABLE_HEADERS = listOf(
        "Nutrient",
        "Daily Avg",
        "Target",
        "%",
        "Days over max",
        "Flag"
    )
    val EXERCISE_TABLE_HEADERS = listOf("#", "Exercise", "Sessions", "Sets", "Volume")
    val MUSCLE_TABLE_HEADERS = listOf("Muscle Region", "Weighted Sets", "Band")

    val BAND_LEGEND_ITEMS: List<Pair<VolumeBand, String>> = listOf(
        VolumeBand.NONE to "0",
        VolumeBand.BAND_1 to "0.5-3.5",
        VolumeBand.BAND_2 to "4-9.5",
        VolumeBand.BAND_3 to "10-15.5",
        VolumeBand.BAND_4 to "16+"
    )
}

fun MuscleRegion.pdfLabel(): String = when (this) {
    MuscleRegion.CHEST -> "Chest"
    MuscleRegion.ABS -> "Abs"
    MuscleRegion.OBLIQUES -> "Obliques"
    MuscleRegion.BICEPS -> "Biceps"
    MuscleRegion.TRICEPS -> "Triceps"
    MuscleRegion.DELTOIDS -> "Shoulders"
    MuscleRegion.FOREARM -> "Forearms"
    MuscleRegion.TRAPEZIUS -> "Traps"
    MuscleRegion.UPPER_BACK -> "Upper Back"
    MuscleRegion.LOWER_BACK -> "Lower Back"
    MuscleRegion.GLUTEAL -> "Glutes"
    MuscleRegion.QUADRICEPS -> "Quads"
    MuscleRegion.HAMSTRING -> "Hamstrings"
    MuscleRegion.CALVES -> "Calves"
    MuscleRegion.ADDUCTORS -> "Adductors"
    MuscleRegion.TIBIALIS -> "Tibialis"
    MuscleRegion.NECK -> "Neck"
    MuscleRegion.HIP_FLEXORS -> "Hip Flexors"
}

fun VolumeBand.pdfBandRangeLabel(): String = when (this) {
    VolumeBand.NONE -> "0"
    VolumeBand.BAND_1 -> "0.5-3.5"
    VolumeBand.BAND_2 -> "4-9.5"
    VolumeBand.BAND_3 -> "10-15.5"
    VolumeBand.BAND_4 -> "16+"
}

object PdfReportFormatter {
    /**
     * Exact Day Report numeric rounding rule in Locale.US with zero thousands separators.
     */
    fun formatDayReportNumber(value: Double): String {
        val safe = if (value.isNaN() || value.isInfinite() || value == 0.0) 0.0 else value
        return when {
            safe >= 100.0 -> String.format(Locale.US, "%.0f", safe)
            safe >= 10.0 -> String.format(Locale.US, "%.1f", safe)
            else -> String.format(Locale.US, "%.2f", safe)
        }
    }

    fun formatPercent(percent: Double?): String {
        if (percent == null || percent.isNaN() || percent.isInfinite()) return ""
        return "${kotlin.math.round(percent).toInt()}%"
    }

    fun formatDaysOverMax(daysOverMax: Int, reportedDays: Int, hasMax: Boolean): String {
        if (!hasMax || reportedDays <= 0) return ""
        return "$daysOverMax of $reportedDays days"
    }

    fun formatVolumeKgAndDisplay(volumeKg: Double, weightUnit: WeightUnit): String {
        val safeKg = if (volumeKg.isNaN() || volumeKg.isInfinite() || volumeKg <= 0.0) 0.0 else volumeKg
        val kgText = if (safeKg <= 0.0) "0" else formatDayReportNumber(safeKg)
        return if (weightUnit == WeightUnit.LB) {
            val lbVal = com.example.workoutlog.domain.kgToDisplay(safeKg, WeightUnit.LB)
            val lbText = if (lbVal <= 0.0) "0" else formatDayReportNumber(lbVal)
            "$kgText kg ($lbText lb)"
        } else {
            "$kgText kg"
        }
    }

    fun formatDateRangeText(range: ExportDateRange): String {
        return if (range.startDate == range.endDate) {
            range.startDate.toString()
        } else {
            "${range.startDate} to ${range.endDate}"
        }
    }
}

data class PdfMacroSummaryRow(
    val label: String,
    val avgText: String,
    val targetText: String,
    val percentText: String
)

data class PdfNutrientRow(
    val nutrientKey: String,
    val nameWithUnit: String,
    val dailyAvgText: String,
    val targetText: String,
    val percentText: String,
    val daysOverMaxText: String,
    val flagText: String
)

data class PdfNutrientCategoryGroup(
    val categoryName: String,
    val rows: List<PdfNutrientRow>
)

data class PdfExerciseVolumeRow(
    val rank: Int,
    val exerciseName: String,
    val sessionsCount: Int,
    val setsCount: Int,
    val volumeKg: Double,
    val volumeText: String
)

data class PdfMuscleRegionRow(
    val region: MuscleRegion,
    val label: String,
    val weightedSetsText: String,
    val band: VolumeBand,
    val bandLabel: String
)

data class PdfReportSnapshot(
    val range: ExportDateRange,
    val loggedNutritionDays: Int,
    val totalNutritionEntries: Int,
    val orphanNutritionEntries: Int,
    val hasConfiguredMacroTargets: Boolean,
    val macroRows: List<PdfMacroSummaryRow>,
    val nutrientGroups: List<PdfNutrientCategoryGroup>,
    val hasSupplementsInRange: Boolean,
    val workoutSessionCount: Int,
    val workoutTotalSets: Int,
    val workoutTotalVolumeText: String,
    val topExercises: List<PdfExerciseVolumeRow>,
    val muscleWindow: WeeklyVolumeWindow,
    val figureGender: FigureGender,
    val muscleVolumeSummary: WeeklyMuscleVolumeSummary,
    val muscleRegionRows: List<PdfMuscleRegionRow>
) {
    val hasNutritionData: Boolean get() = loggedNutritionDays > 0
    val hasWorkoutData: Boolean get() = workoutSessionCount > 0
    val isCompletelyEmpty: Boolean get() = !hasNutritionData && !hasWorkoutData && totalNutritionEntries == 0
}

interface PdfTextMeasurer {
    fun measureHeight(
        text: String,
        maxWidthPt: Float,
        textSizePt: Float,
        isBold: Boolean = false
    ): Float
}

interface PdfPageCanvas {
    fun drawText(
        text: String,
        x: Float,
        y: Float,
        maxWidthPt: Float,
        textSizePt: Float,
        isBold: Boolean = false,
        colorArgb: Int = 0xFF111111.toInt(),
        alignRight: Boolean = false
    )

    fun drawLine(
        startX: Float,
        startY: Float,
        stopX: Float,
        stopY: Float,
        strokeWidthPt: Float = 0.75f,
        colorArgb: Int = 0xFFCCCCCC.toInt()
    )

    fun drawRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        fillColorArgb: Int? = null,
        strokeColorArgb: Int? = null,
        strokeWidthPt: Float = 0.75f
    )

    fun drawBandLegendSwatch(
        left: Float,
        top: Float,
        sizePt: Float,
        band: VolumeBand
    )

    fun drawMuscleFigure(
        side: com.example.workouts.domain.FigureSide,
        gender: FigureGender,
        bandByRegion: Map<MuscleRegion, VolumeBand>,
        left: Float,
        top: Float,
        widthPt: Float,
        heightPt: Float
    )
}

interface PdfDocumentTarget : AutoCloseable {
    fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas
    fun finishPage(page: PdfPageCanvas)
    fun writeTo(outputStream: java.io.OutputStream)
}
