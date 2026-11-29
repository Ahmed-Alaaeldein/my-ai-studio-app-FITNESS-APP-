package com.example.weight.data

import kotlinx.coroutines.flow.Flow

interface WeightEntryRepository {
    fun observeLatest(): Flow<WeightEntryEntity?>
    fun observeAllAsc(): Flow<List<WeightEntryEntity>>
    fun observeAllDesc(): Flow<List<WeightEntryEntity>>
    suspend fun getById(id: Long): WeightEntryEntity?
    suspend fun getByDate(epochDay: Long): WeightEntryEntity?
    suspend fun getLatestSync(): WeightEntryEntity?
    suspend fun upsertByDate(
        date: Long,
        weightKg: Double,
        note: String?,
        createdAt: Long = System.currentTimeMillis()
    ): Long
    suspend fun updateWeightAndNote(id: Long, weightKg: Double, note: String?): Boolean
    suspend fun restoreIfDateVacant(entry: WeightEntryEntity): Boolean
    suspend fun deleteById(id: Long)
}

class DefaultWeightEntryRepository(
    private val dao: WeightEntryDao
) : WeightEntryRepository {

    override fun observeLatest(): Flow<WeightEntryEntity?> = dao.observeLatest()

    override fun observeAllAsc(): Flow<List<WeightEntryEntity>> = dao.observeAllAsc()

    override fun observeAllDesc(): Flow<List<WeightEntryEntity>> = dao.observeAllDesc()

    override suspend fun getById(id: Long): WeightEntryEntity? = dao.getById(id)

    override suspend fun getByDate(epochDay: Long): WeightEntryEntity? = dao.getByDateSync(epochDay)

    override suspend fun getLatestSync(): WeightEntryEntity? = dao.getLatestSync()

    override suspend fun upsertByDate(
        date: Long,
        weightKg: Double,
        note: String?,
        createdAt: Long
    ): Long {
        return dao.upsertByDate(
            WeightEntryEntity(
                date = date,
                weightKg = weightKg,
                note = note,
                createdAt = createdAt
            )
        )
    }

    override suspend fun updateWeightAndNote(id: Long, weightKg: Double, note: String?): Boolean {
        val existing = dao.getById(id) ?: return false
        dao.update(
            existing.copy(
                weightKg = weightKg,
                note = note
            )
        )
        return true
    }

    override suspend fun restoreIfDateVacant(entry: WeightEntryEntity): Boolean {
        val existingForDate = dao.getByDateSync(entry.date)
        if (existingForDate != null) {
            return false
        }
        dao.insert(entry.copy(id = 0L))
        return true
    }

    override suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }
}
