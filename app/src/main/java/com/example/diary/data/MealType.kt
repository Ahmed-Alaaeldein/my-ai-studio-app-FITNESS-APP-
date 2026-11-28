package com.example.diary.data

import androidx.annotation.StringRes
import com.example.R

enum class MealType(
    @StringRes val labelRes: Int,
    val sortOrder: Int
) {
    BREAKFAST(R.string.meal_breakfast, 1),
    LUNCH(R.string.meal_lunch, 2),
    DINNER(R.string.meal_dinner, 3),
    SNACKS(R.string.meal_snacks, 4);

    companion object {
        fun fromName(name: String): MealType {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: BREAKFAST
        }
    }
}
