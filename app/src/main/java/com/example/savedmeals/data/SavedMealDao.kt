package com.example.savedmeals.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedMealDao {

    @Transaction
    @Query("SELECT * FROM saved_meals ORDER BY COALESCE(last_used_at, created_at) DESC, name COLLATE NOCASE ASC")
    fun observeAllWithItems(): Flow<List<SavedMealWithItems>>

    @Transaction
    @Query("SELECT * FROM saved_meals ORDER BY COALESCE(last_used_at, created_at) DESC, name COLLATE NOCASE ASC")
    suspend fun getAllWithItemsSync(): List<SavedMealWithItems>

    @Transaction
    @Query("SELECT * FROM saved_meals WHERE id = :id LIMIT 1")
    suspend fun getByIdWithItems(id: Long): SavedMealWithItems?

    @Query("SELECT * FROM saved_meals WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedMealEntity?

    @Query("SELECT name FROM saved_meals")
    suspend fun getAllNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMeal(meal: SavedMealEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<SavedMealItemEntity>): List<Long>

    @Transaction
    suspend fun insertMealWithItems(
        meal: SavedMealEntity,
        items: List<SavedMealItemEntity>
    ): Long {
        val mealId = insertMeal(meal)
        if (items.isNotEmpty()) {
            val attached = items.map { it.copy(id = 0L, mealId = mealId) }
            insertItems(attached)
        }
        return mealId
    }

    @Query("UPDATE saved_meals SET name = :newName WHERE id = :id")
    suspend fun updateName(id: Long, newName: String)

    @Query("UPDATE saved_meals SET last_used_at = :usedAt WHERE id = :id")
    suspend fun updateLastUsedAt(id: Long, usedAt: Long)

    @Query("DELETE FROM saved_meals WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM saved_meal_items WHERE meal_id = :mealId ORDER BY position ASC, id ASC")
    suspend fun getItemsForMeal(mealId: Long): List<SavedMealItemEntity>
}
