package com.example.recipes.bundled.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Import & tombstone log for bundled recipe packs.
 *
 * Intentionally has NO foreign key to `recipes` or `custom_foods` so that when a user
 * deletes a bundled recipe, this row remains as a tombstone and prevents re-import on
 * future startups or pack upgrades.
 */
@Entity(tableName = "bundled_recipe_log")
data class BundledRecipeLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "recipe_key")
    val recipeKey: String,

    @ColumnInfo(name = "pack_id")
    val packId: String,

    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "imported_version")
    val importedVersion: Int,

    @ColumnInfo(name = "imported_at")
    val importedAt: Long
)
