package com.example.recipes.bundled.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface BundledRecipeDao {
    @Query("SELECT * FROM bundled_recipe_log WHERE recipe_key = :key LIMIT 1")
    suspend fun getLogByKey(key: String): BundledRecipeLogEntity?

    @Query("SELECT * FROM bundled_recipe_log WHERE pack_id = :packId")
    suspend fun getLogsForPack(packId: String): List<BundledRecipeLogEntity>

    @Query("SELECT * FROM bundled_recipe_log")
    suspend fun getAllLogs(): List<BundledRecipeLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: BundledRecipeLogEntity)

    @Query("SELECT COUNT(*) FROM bundled_recipe_log")
    suspend fun getLogCount(): Int
}
