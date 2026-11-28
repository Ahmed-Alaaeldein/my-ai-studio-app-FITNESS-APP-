package com.example.workouts.domain

/**
 * Filter kind identifier.
 */
enum class FilterKind {
    SOURCE,
    MUSCLE,
    EQUIPMENT
}

/**
 * Structured presentation state for filter button rendering.
 * Contains no user-visible localized English strings. Formatting is handled
 * at the UI layer using Android string resources.
 */
data class FilterButtonState(
    val kind: FilterKind,
    val value: String,
    val count: Int,
    val isAll: Boolean
)

/**
 * Pure function returning structured filter parts without hardcoded English labels.
 */
fun buildFilterButtonState(
    kind: FilterKind,
    selectedValue: String?,
    count: Int = 0
): FilterButtonState {
    val trimmed = selectedValue?.trim().orEmpty()
    val isAll = trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)
    return FilterButtonState(
        kind = kind,
        value = if (isAll) "" else trimmed,
        count = count,
        isAll = isAll
    )
}
