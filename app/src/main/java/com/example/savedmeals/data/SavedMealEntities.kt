package com.example.savedmeals.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "saved_meals",
    indices = [
        Index(value = ["name"], unique = true, name = "index_saved_meals_name")
    ]
)
data class SavedMealEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "last_used_at")
    val lastUsedAt: Long? = null
)

@Entity(
    tableName = "saved_meal_items",
    foreignKeys = [
        ForeignKey(
            entity = SavedMealEntity::class,
            parentColumns = ["id"],
            childColumns = ["meal_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["meal_id"], name = "index_saved_meal_items_meal_id")
    ]
)
data class SavedMealItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "meal_id")
    val mealId: Long,

    @ColumnInfo(name = "position")
    val position: Int,

    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "food_name")
    val foodName: String,

    @ColumnInfo(name = "serving_amount")
    val servingAmount: Double,

    @ColumnInfo(name = "serving_label")
    val servingLabel: String,

    @ColumnInfo(name = "grams")
    val grams: Double
)

data class SavedMealWithItems(
    @Embedded val meal: SavedMealEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "meal_id"
    )
    val items: List<SavedMealItemEntity>
)
