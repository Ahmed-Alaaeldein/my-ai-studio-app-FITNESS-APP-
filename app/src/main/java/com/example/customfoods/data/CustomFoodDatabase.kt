package com.example.customfoods.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

import com.example.recipes.bundled.data.BundledRecipeDao
import com.example.recipes.bundled.data.BundledRecipeLogEntity
import com.example.recipes.data.RecipeDao
import com.example.recipes.data.RecipeEntity
import com.example.recipes.data.RecipeIngredientEntity

@Database(
    entities = [
        CustomFoodEntity::class,
        CustomFoodNutrientEntity::class,
        CustomFoodPortionEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
        BundledRecipeLogEntity::class
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5)
    ],
    exportSchema = true
)
abstract class CustomFoodDatabase : RoomDatabase() {

    abstract fun customFoodDao(): CustomFoodDao
    abstract fun recipeDao(): RecipeDao
    abstract fun bundledRecipeDao(): BundledRecipeDao

    companion object {
        @Volatile
        private var INSTANCE: CustomFoodDatabase? = null

        val DB_CALLBACK = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL("PRAGMA foreign_keys = ON")
            }
        }

        fun getDatabase(context: Context): CustomFoodDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CustomFoodDatabase::class.java,
                    "custom_foods.db"
                )
                .addCallback(DB_CALLBACK)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
