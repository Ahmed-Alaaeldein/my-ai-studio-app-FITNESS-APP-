package com.example.customfoods.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "custom_food_nutrients",
    primaryKeys = ["food_id", "nutrient_key"],
    foreignKeys = [
        ForeignKey(
            entity = CustomFoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["food_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("food_id")]
)
data class CustomFoodNutrientEntity(
    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "nutrient_key")
    val nutrientKey: String,

    @ColumnInfo(name = "amount_per_100g")
    val amountPer100g: Double
)
