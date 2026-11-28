package com.example.foods.data

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(
    tableName = "food_nutrients",
    primaryKeys = ["food_id", "nutrient_key"]
)
data class FoodNutrientEntity(
    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "nutrient_key")
    val nutrientKey: String,

    @ColumnInfo(name = "amount_per_100g")
    val amountPer100g: Double?
)
