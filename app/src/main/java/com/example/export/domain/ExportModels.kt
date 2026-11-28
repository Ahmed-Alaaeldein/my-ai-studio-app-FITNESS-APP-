package com.example.export.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

enum class ExportDatasetType(
    val fileBaseName: String,
    val mimeType: String = "text/csv"
) {
    NUTRITION_ENTRIES("nutrition_entries"),
    NUTRITION_DAILY_TOTALS("nutrition_daily_totals"),
    WORKOUT_SESSIONS("workout_sessions"),
    WORKOUT_SETS("workout_sets"),
    PRINTABLE_PDF_REPORT("fitness_report", mimeType = "application/pdf");

    val isNutrition: Boolean
        get() = this == NUTRITION_ENTRIES || this == NUTRITION_DAILY_TOTALS

    val isWorkout: Boolean
        get() = this == WORKOUT_SESSIONS || this == WORKOUT_SETS

    val isPdf: Boolean
        get() = this == PRINTABLE_PDF_REPORT

    fun suggestedFileName(
        startDate: LocalDate,
        endDate: LocalDate
    ): String {
        if (this == PRINTABLE_PDF_REPORT) {
            return "${fileBaseName}_${startDate}_${endDate}.pdf"
        }
        val rangeSuffix = if (startDate == endDate) {
            startDate.toString()
        } else {
            "${startDate}_$endDate"
        }
        return "${fileBaseName}_$rangeSuffix.csv"
    }
}

enum class ExportDatePreset {
    TODAY,
    LAST_7_DAYS,
    LAST_30_DAYS,
    ALL_TIME,
    CUSTOM
}

data class ExportDateRange(
    val startDate: LocalDate,
    val endDate: LocalDate
) {
    val startEpochDay: Long get() = startDate.toEpochDay()
    val endEpochDay: Long get() = endDate.toEpochDay()
    val isValid: Boolean get() = !startDate.isAfter(endDate)
}

data class ExportAvailability(
    val nutritionEntryCount: Int = 0,
    val workoutSessionCount: Int = 0,
    val workoutSetCount: Int = 0,
    val earliestNutritionDate: LocalDate? = null,
    val latestNutritionDate: LocalDate? = null,
    val earliestWorkoutDate: LocalDate? = null,
    val latestWorkoutDate: LocalDate? = null,
    val isLoading: Boolean = false
) {
    val hasNutritionEntries: Boolean get() = nutritionEntryCount > 0
    val hasWorkoutSessions: Boolean get() = workoutSessionCount > 0
    val hasWorkoutSets: Boolean get() = workoutSetCount > 0
}

data class PendingExportRequest(
    val datasetType: ExportDatasetType,
    val resolvedRange: ExportDateRange,
    val includeEmptyDays: Boolean,
    val suggestedFileName: String
)

data class ExportProgress(
    val datasetType: ExportDatasetType,
    val fileName: String,
    val processedRows: Int,
    val totalEstimatedRows: Int
) {
    val fraction: Float
        get() = if (totalEstimatedRows <= 0) 0f else (processedRows.toFloat() / totalEstimatedRows.toFloat()).coerceIn(0f, 1f)
}

sealed interface ExportOutcome {
    data object Idle : ExportOutcome

    data class Success(
        val datasetType: ExportDatasetType,
        val fileName: String,
        val exportedRows: Int,
        val missingFoodEntriesCount: Int = 0
    ) : ExportOutcome

    data class Cancelled(
        val datasetType: ExportDatasetType,
        val fileName: String,
        val cleanedUpPartialFile: Boolean
    ) : ExportOutcome

    data class Failure(
        val datasetType: ExportDatasetType,
        val fileName: String,
        val errorMessage: String? = null,
        val cleanedUpPartialFile: Boolean = true
    ) : ExportOutcome
}

object ExportCsvConstants {
    val NUTRITION_ENTRIES_HEADER = listOf(
        "date",
        "meal",
        "food_name",
        "source_database",
        "grams",
        "serving_label",
        "serving_amount",
        "kcal",
        "protein (g)",
        "carbs (g)",
        "fat (g)",
        "is_supplement"
    )

    val WORKOUT_SESSIONS_HEADER = listOf(
        "date",
        "notes",
        "total_sets",
        "total_volume (kg)"
    )

    fun workoutSetsHeader(weightDisplayUnitLabel: String): List<String> = listOf(
        "date",
        "exercise_name",
        "exercise_source",
        "set_number",
        "reps",
        "weight (kg)",
        "weight_display ($weightDisplayUnitLabel)",
        "duration (s)"
    )

    fun nutritionDailyTotalsBaseHeaders(): List<String> = listOf(
        "date",
        "calorie_target (kcal)",
        "protein_target (g)",
        "carbs_target (g)",
        "fat_target (g)"
    )
}

/**
 * Converts Material 3 DatePicker UTC-midnight epoch milliseconds into a [LocalDate]
 * strictly in [ZoneOffset.UTC] so negative/positive device time zones never shift the picked calendar date.
 */
fun utcMillisToLocalDate(millis: Long): LocalDate {
    return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
}

fun localDateToUtcMillis(date: LocalDate): Long {
    return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}
