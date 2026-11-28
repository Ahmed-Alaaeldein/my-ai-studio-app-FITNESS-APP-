package com.example.diary.domain

import com.example.diary.data.MealType
import java.time.LocalTime

object MealTimeMapper {
    fun mealForTime(time: LocalTime = LocalTime.now()): MealType {
        val hour = time.hour
        return when {
            hour in 4..10 -> MealType.BREAKFAST
            hour in 11..15 -> MealType.LUNCH
            hour in 16..20 -> MealType.DINNER
            else -> MealType.SNACKS
        }
    }
}
