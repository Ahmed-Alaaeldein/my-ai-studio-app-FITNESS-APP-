package com.example.diary.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "diary_entries")
data class DiaryEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "date")
    val date: Long, // Epoch day (java.time.LocalDate.toEpochDay())

    @ColumnInfo(name = "meal")
    val meal: String, // BREAKFAST, LUNCH, DINNER, SNACKS

    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "food_name")
    val foodName: String,

    @ColumnInfo(name = "grams")
    val grams: Double,

    @ColumnInfo(name = "serving_label")
    val servingLabel: String,

    @ColumnInfo(name = "serving_amount")
    val servingAmount: Double,

    @ColumnInfo(name = "logged_at")
    val loggedAt: Long = System.currentTimeMillis()
)
