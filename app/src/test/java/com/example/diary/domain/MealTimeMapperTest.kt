package com.example.diary.domain

import com.example.diary.data.MealType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class MealTimeMapperTest {

    @Test
    fun `mealForTime maps all 10 required boundary times to the expected MealType`() {
        assertEquals(MealType.SNACKS, MealTimeMapper.mealForTime(LocalTime.of(3, 59)))
        assertEquals(MealType.BREAKFAST, MealTimeMapper.mealForTime(LocalTime.of(4, 0)))
        assertEquals(MealType.BREAKFAST, MealTimeMapper.mealForTime(LocalTime.of(10, 59)))
        assertEquals(MealType.LUNCH, MealTimeMapper.mealForTime(LocalTime.of(11, 0)))
        assertEquals(MealType.LUNCH, MealTimeMapper.mealForTime(LocalTime.of(15, 59)))
        assertEquals(MealType.DINNER, MealTimeMapper.mealForTime(LocalTime.of(16, 0)))
        assertEquals(MealType.DINNER, MealTimeMapper.mealForTime(LocalTime.of(20, 59)))
        assertEquals(MealType.SNACKS, MealTimeMapper.mealForTime(LocalTime.of(21, 0)))
        assertEquals(MealType.SNACKS, MealTimeMapper.mealForTime(LocalTime.of(23, 59)))
        assertEquals(MealType.SNACKS, MealTimeMapper.mealForTime(LocalTime.of(0, 0)))
    }
}
