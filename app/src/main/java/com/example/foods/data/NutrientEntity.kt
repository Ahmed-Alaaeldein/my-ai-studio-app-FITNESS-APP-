package com.example.foods.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "nutrients")
data class NutrientEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "unit")
    val unit: String,

    @ColumnInfo(name = "group")
    val group: String, // General, Vitamins, Minerals, Carbohydrates, Lipids, Protein

    @ColumnInfo(name = "display_order")
    val displayOrder: Int,

    @ColumnInfo(name = "has_data")
    val hasData: Boolean,

    @ColumnInfo(name = "note")
    val note: String? = null
)
