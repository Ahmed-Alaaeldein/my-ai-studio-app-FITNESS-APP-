package com.example.foods.data

data class FoodNutrientDetail(
    val nutrientKey: String,
    val nutrientName: String,
    val unit: String,
    val group: String,
    val displayOrder: Int,
    val amountPer100g: Double?
)

data class FoodNutrientAmount(
    val foodId: String,
    val nutrientKey: String,
    val amountPer100g: Double
)

