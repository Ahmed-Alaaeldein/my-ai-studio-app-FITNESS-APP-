package com.example.weight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WeightEntryDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: WeightEntryEntity): Long

    @Update
    suspend fun update(entry: WeightEntryEntity)

    @Query("SELECT * FROM weight_entries WHERE date = :epochDay LIMIT 1")
    suspend fun getByDateSync(epochDay: Long): WeightEntryEntity?

    /**
     * Upserts by the unique `date` index while preserving the existing row's `id` and `created_at`.
     */
    @Transaction
    suspend fun upsertByDate(entry: WeightEntryEntity): Long {
        val existing = getByDateSync(entry.date)
        return if (existing != null) {
            val updated = entry.copy(
                id = existing.id,
                createdAt = existing.createdAt
            )
            update(updated)
            existing.id
        } else {
            insert(entry)
        }
    }

    @Query("SELECT * FROM weight_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WeightEntryEntity?

    @Query("DELETE FROM weight_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM weight_entries ORDER BY date DESC LIMIT 1")
    fun observeLatest(): Flow<WeightEntryEntity?>

    @Query("SELECT * FROM weight_entries ORDER BY date DESC LIMIT 1")
    suspend fun getLatestSync(): WeightEntryEntity?

    @Query("SELECT * FROM weight_entries ORDER BY date ASC")
    fun observeAllAsc(): Flow<List<WeightEntryEntity>>

    @Query("SELECT * FROM weight_entries ORDER BY date DESC")
    fun observeAllDesc(): Flow<List<WeightEntryEntity>>

    @Query("SELECT COUNT(*) FROM weight_entries WHERE date = :epochDay")
    suspend fun countByDateSync(epochDay: Long): Int

    @Query("SELECT COUNT(*) FROM weight_entries")
    suspend fun countAllSync(): Int
}
