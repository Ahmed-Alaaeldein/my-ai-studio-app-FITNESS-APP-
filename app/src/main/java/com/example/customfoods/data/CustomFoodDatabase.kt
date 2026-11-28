package com.example.customfoods.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CustomFoodEntity::class,
        CustomFoodNutrientEntity::class,
        CustomFoodPortionEntity::class
    ],
    version = 3,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3)
    ],
    exportSchema = true
)
abstract class CustomFoodDatabase : RoomDatabase() {

    abstract fun customFoodDao(): CustomFoodDao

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
