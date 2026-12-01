package com.example.recipes.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.customfoods.data.CustomFoodEntity

@Entity(
    tableName = "recipes",
    foreignKeys = [
        ForeignKey(
            entity = CustomFoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["food_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class RecipeEntity(
    @PrimaryKey
    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "servings")
    val servings: Int,

    @ColumnInfo(name = "cooked_weight_g")
    val cookedWeightG: Double? = null,

    @ColumnInfo(name = "source", defaultValue = "'USER'")
    val source: String = "USER",

    @ColumnInfo(name = "is_estimate", defaultValue = "0")
    val isEstimate: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["food_id"],
            childColumns = ["recipe_food_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["recipe_food_id"], name = "index_recipe_ingredients_recipe_food_id")
    ]
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "recipe_food_id")
    val recipeFoodId: String,

    @ColumnInfo(name = "position")
    val position: Int,

    @ColumnInfo(name = "ingredient_food_id")
    val ingredientFoodId: String,

    @ColumnInfo(name = "ingredient_name")
    val ingredientName: String,

    @ColumnInfo(name = "grams")
    val grams: Double
)
