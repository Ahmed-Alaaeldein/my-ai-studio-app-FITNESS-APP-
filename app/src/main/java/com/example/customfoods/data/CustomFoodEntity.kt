package com.example.customfoods.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "custom_foods",
    indices = [Index(value = ["barcode"], unique = true)]
)
data class CustomFoodEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "category")
    val category: String = "Custom",

    @ColumnInfo(name = "note")
    val note: String? = null,

    @ColumnInfo(name = "barcode", defaultValue = "NULL")
    val barcode: String? = null,

    @ColumnInfo(name = "is_supplement", defaultValue = "0")
    val isSupplement: Boolean = false,

    @ColumnInfo(name = "supplement_form", defaultValue = "NULL")
    val supplementForm: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)
