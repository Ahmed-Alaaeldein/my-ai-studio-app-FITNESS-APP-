package com.example.diary.domain

import com.example.diary.data.MealType
import com.example.foods.data.FoodEntity
import java.time.LocalDate

/**
 * UI representation of a recent or frequent food item displayed in the empty-search state.
 */
data class RecentFrequentFoodUiItem(
    val food: FoodEntity,
    val lastServingAmount: Double,
    val lastServingLabel: String,
    val isSupplement: Boolean,
    val logCount: Int? = null
)

/**
 * Lightweight tuple returned by Room for frequent food counting over a date range.
 */
data class FoodCountTuple(
    val food_id: String,
    val log_count: Int,
    val max_logged_at: Long,
    val max_id: Long
)

/**
 * Tracks an active copy operation to allow atomic undo of newly created entries.
 */
data class CopyUndoSession(
    val createdIds: List<Long>,
    val copiedCount: Int,
    val skippedCount: Int
)

/**
 * Parameters for copying a single meal.
 */
data class CopyMealRequest(
    val sourceMeal: MealType,
    val sourceDate: LocalDate,
    val destMeal: MealType,
    val destDate: LocalDate
)

/**
 * Parameters for copying an entire day.
 */
data class CopyDayRequest(
    val sourceDate: LocalDate,
    val destDate: LocalDate
)

/**
 * Result of a copy operation after filtering deleted custom foods.
 */
sealed interface CopyOperationResult {
    data class Success(
        val createdIds: List<Long>,
        val copiedCount: Int,
        val skippedCount: Int
    ) : CopyOperationResult

    data class SkippedAll(
        val skippedCount: Int
    ) : CopyOperationResult

    object EmptySource : CopyOperationResult
}
