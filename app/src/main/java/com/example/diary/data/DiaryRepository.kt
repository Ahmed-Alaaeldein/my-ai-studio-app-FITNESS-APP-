package com.example.diary.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

interface DiaryRepository {
    fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>>
    fun getEntryById(id: Long): Flow<DiaryEntryEntity?>
    fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>>
    suspend fun insertEntry(entry: DiaryEntryEntity): Long
    suspend fun updateEntry(entry: DiaryEntryEntity)
    suspend fun deleteEntry(entry: DiaryEntryEntity)
    suspend fun deleteEntryById(id: Long)
    suspend fun countEntriesForFood(foodId: String): Int
    suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 0
    suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> = emptyList()
    suspend fun getEarliestEntryEpochDay(): Long? = null
    suspend fun getLatestEntryEpochDay(): Long? = null

    suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity> = emptyList()
    suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity> = emptyList()

    fun observeRecentEntries(maxEpochDay: Long, limit: Int = 200): Flow<List<DiaryEntryEntity>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeFrequentFoodCounts(
        minEpochDay: Long,
        maxEpochDay: Long,
        limit: Int = 100
    ): Flow<List<com.example.diary.domain.FoodCountTuple>> = kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getLatestEntryForFood(foodId: String, maxEpochDay: Long): DiaryEntryEntity? = null
    suspend fun insertEntries(entries: List<DiaryEntryEntity>): List<Long> = emptyList()
    suspend fun deleteEntriesByIds(ids: List<Long>) {}
    suspend fun copyEntries(entries: List<DiaryEntryEntity>): List<Long> = emptyList()
}

class DefaultDiaryRepository(
    private val diaryDao: DiaryDao,
    private val userDatabase: UserDatabase? = null
) : DiaryRepository {

    override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> {
        return diaryDao.getEntriesForDate(epochDay)
    }

    override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> {
        return diaryDao.getEntryById(id)
    }

    override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> {
        return diaryDao.getRecentFoodIds(minEpochDay)
    }

    override suspend fun insertEntry(entry: DiaryEntryEntity): Long {
        return diaryDao.insertEntry(entry)
    }

    override suspend fun updateEntry(entry: DiaryEntryEntity) {
        diaryDao.updateEntry(entry)
    }

    override suspend fun deleteEntry(entry: DiaryEntryEntity) {
        diaryDao.deleteEntry(entry)
    }

    override suspend fun deleteEntryById(id: Long) {
        diaryDao.deleteEntryById(id)
    }

    override suspend fun countEntriesForFood(foodId: String): Int {
        return diaryDao.countEntriesForFood(foodId)
    }

    override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int {
        return diaryDao.countEntriesInRange(startEpochDay, endEpochDay)
    }

    override suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> {
        return diaryDao.getEntriesInRange(startEpochDay, endEpochDay)
    }

    override suspend fun getEarliestEntryEpochDay(): Long? {
        return diaryDao.getEarliestEntryEpochDay()
    }

    override suspend fun getLatestEntryEpochDay(): Long? {
        return diaryDao.getLatestEntryEpochDay()
    }

    override suspend fun getEntriesForDateSync(epochDay: Long): List<DiaryEntryEntity> {
        return diaryDao.getEntriesForDateSync(epochDay)
    }

    override suspend fun getEntriesForDateAndMealSync(epochDay: Long, meal: String): List<DiaryEntryEntity> {
        return diaryDao.getEntriesForDateAndMealSync(epochDay, meal)
    }

    override fun observeRecentEntries(maxEpochDay: Long, limit: Int): Flow<List<DiaryEntryEntity>> {
        return diaryDao.observeRecentEntries(maxEpochDay, limit)
    }

    override fun observeFrequentFoodCounts(
        minEpochDay: Long,
        maxEpochDay: Long,
        limit: Int
    ): Flow<List<com.example.diary.domain.FoodCountTuple>> {
        return diaryDao.observeFrequentFoodCounts(minEpochDay, maxEpochDay, limit)
    }

    override suspend fun getLatestEntryForFood(foodId: String, maxEpochDay: Long): DiaryEntryEntity? {
        return diaryDao.getLatestEntryForFood(foodId, maxEpochDay)
    }

    override suspend fun insertEntries(entries: List<DiaryEntryEntity>): List<Long> {
        return diaryDao.insertEntries(entries)
    }

    override suspend fun deleteEntriesByIds(ids: List<Long>) {
        if (ids.isNotEmpty()) {
            diaryDao.deleteEntriesByIds(ids)
        }
    }

    override suspend fun copyEntries(entries: List<DiaryEntryEntity>): List<Long> {
        if (entries.isEmpty()) return emptyList()
        val db = userDatabase
        return if (db != null) {
            db.withTransaction {
                diaryDao.insertEntries(entries)
            }
        } else {
            diaryDao.insertEntries(entries)
        }
    }
}
