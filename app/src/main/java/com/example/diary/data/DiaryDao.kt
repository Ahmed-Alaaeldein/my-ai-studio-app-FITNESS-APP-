package com.example.diary.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryDao {

    @Query("SELECT * FROM diary_entries WHERE date = :epochDay ORDER BY logged_at ASC")
    fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries WHERE id = :id LIMIT 1")
    fun getEntryById(id: Long): Flow<DiaryEntryEntity?>

    @Query("""
        SELECT food_id FROM diary_entries
        WHERE date >= :minEpochDay
        GROUP BY food_id
        ORDER BY MAX(date) DESC, MAX(logged_at) DESC
    """)
    fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: DiaryEntryEntity): Long

    @Update
    suspend fun updateEntry(entry: DiaryEntryEntity)

    @Delete
    suspend fun deleteEntry(entry: DiaryEntryEntity)

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun deleteEntryById(id: Long)

    @Query("SELECT COUNT(*) FROM diary_entries WHERE food_id = :foodId")
    suspend fun countEntriesForFood(foodId: String): Int

    @Query("SELECT COUNT(*) FROM diary_entries WHERE date BETWEEN :startEpochDay AND :endEpochDay")
    suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int

    @Query("SELECT * FROM diary_entries WHERE date BETWEEN :startEpochDay AND :endEpochDay ORDER BY date ASC, logged_at ASC, id ASC")
    suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity>

    @Query("SELECT MIN(date) FROM diary_entries")
    suspend fun getEarliestEntryEpochDay(): Long?

    @Query("SELECT MAX(date) FROM diary_entries")
    suspend fun getLatestEntryEpochDay(): Long?

    @Query("SELECT * FROM diary_entries WHERE date = :epochDay AND meal = :meal ORDER BY logged_at ASC, id ASC")
    fun getEntriesForDateAndMeal(epochDay: Long, meal: String): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries WHERE date = :epochDay AND meal = :meal ORDER BY logged_at ASC, id ASC")
    suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE date = :epochDay ORDER BY logged_at ASC, id ASC")
    suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE date <= :maxEpochDay ORDER BY logged_at DESC, id DESC LIMIT :limit")
    fun observeRecentEntries(maxEpochDay: Long, limit: Int = 200): Flow<List<DiaryEntryEntity>>

    @Query("""
        SELECT food_id, COUNT(*) AS log_count, MAX(logged_at) AS max_logged_at, MAX(id) AS max_id
        FROM diary_entries
        WHERE date BETWEEN :minEpochDay AND :maxEpochDay
        GROUP BY food_id
        ORDER BY log_count DESC, max_logged_at DESC, max_id DESC
        LIMIT :limit
    """)
    fun observeFrequentFoodCounts(
        minEpochDay: Long,
        maxEpochDay: Long,
        limit: Int = 100
    ): Flow<List<com.example.diary.domain.FoodCountTuple>>

    @Query("SELECT * FROM diary_entries WHERE food_id = :foodId AND date <= :maxEpochDay ORDER BY logged_at DESC, id DESC LIMIT 1")
    suspend fun getLatestEntryForFood(foodId: String, maxEpochDay: Long): DiaryEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<DiaryEntryEntity>): List<Long>

    @Query("DELETE FROM diary_entries WHERE id IN (:ids)")
    suspend fun deleteEntriesByIds(ids: List<Long>)
}
