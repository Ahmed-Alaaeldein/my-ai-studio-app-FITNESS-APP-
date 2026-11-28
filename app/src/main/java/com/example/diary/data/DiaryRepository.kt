package com.example.diary.data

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
}

class DefaultDiaryRepository(
    private val diaryDao: DiaryDao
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
}
