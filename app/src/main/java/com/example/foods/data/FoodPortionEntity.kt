package com.example.foods.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "food_portions",
    indices = [Index("food_id")]
)
data class FoodPortionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "label")
    val label: String,

    @ColumnInfo(name = "gram_weight")
    val gramWeight: Double,

    @ColumnInfo(name = "sort_order")
    val sortOrder: Int
)
