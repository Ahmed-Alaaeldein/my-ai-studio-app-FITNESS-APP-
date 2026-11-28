package com.example.foods.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "foods_fts")
@Fts4(notIndexed = ["food_id"])
data class FoodFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Int = 0,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "food_id")
    val foodId: String
)
