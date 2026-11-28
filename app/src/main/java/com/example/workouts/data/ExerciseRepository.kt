package com.example.workouts.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface ExerciseRepository {
    fun getExercisesFiltered(
        query: String,
        source: String,
        muscle: String,
        equipment: String,
        regionMuscles: List<String> = emptyList(),
        includeSecondary: Boolean = false
    ): Flow<List<ExerciseListItem>>

    fun getSourceCounts(): Flow<List<SourceFilterOption>>
    suspend fun getSourceCountsList(): List<SourceFilterOption>
    fun getPrimaryMuscleCounts(source: String): Flow<List<FilterOption>>
    fun getEquipmentCounts(source: String): Flow<List<FilterOption>>

    suspend fun getExerciseByKey(key: String): ExerciseRecordEntity?
    suspend fun getExercisesByKeys(keys: List<String>): List<ExerciseRecordEntity> = emptyList()
    suspend fun getAllPackMeta(): List<ExercisePackMetaEntity> = emptyList()
    suspend fun getMusclesForExercise(key: String): List<ExerciseMuscleEntity>
    suspend fun getMediaForExercise(key: String): List<ExerciseMediaEntity>
    suspend fun getPackMeta(source: String): ExercisePackMetaEntity?
    suspend fun getExerciseCount(): Int
    suspend fun getAllExerciseMuscles(): List<ExerciseMuscleEntity> = emptyList()
    fun observeAllExerciseKeys(): Flow<List<String>> = emptyFlow()
    suspend fun importAllPacks(): List<ImportReport>
}

class DefaultExerciseRepository(
    private val exerciseDao: ExerciseDao,
    private val importer: ExerciseImporter
) : ExerciseRepository {

    override fun getExercisesFiltered(
        query: String,
        source: String,
        muscle: String,
        equipment: String,
        regionMuscles: List<String>,
        includeSecondary: Boolean
    ): Flow<List<ExerciseListItem>> {
        val hasRegion = if (regionMuscles.isNotEmpty()) 1 else 0
        val safeMuscles = if (regionMuscles.isNotEmpty()) regionMuscles else listOf("")
        val incSec = if (includeSecondary) 1 else 0
        return exerciseDao.getExercisesFiltered(
            query = query,
            source = source,
            muscle = muscle,
            equipment = equipment,
            hasRegionFilter = hasRegion,
            regionMuscles = safeMuscles,
            includeSecondary = incSec
        )
    }

    override fun getSourceCounts(): Flow<List<SourceFilterOption>> {
        return exerciseDao.getSourceCounts()
    }

    override suspend fun getSourceCountsList(): List<SourceFilterOption> {
        return exerciseDao.getSourceCountsList()
    }

    override fun getPrimaryMuscleCounts(source: String): Flow<List<FilterOption>> {
        return exerciseDao.getPrimaryMuscleCounts(source)
    }

    override fun getEquipmentCounts(source: String): Flow<List<FilterOption>> {
        return exerciseDao.getEquipmentCounts(source)
    }

    override suspend fun getExerciseByKey(key: String): ExerciseRecordEntity? {
        return exerciseDao.getExerciseByKey(key)
    }

    override suspend fun getExercisesByKeys(keys: List<String>): List<ExerciseRecordEntity> {
        val distinct = keys.distinct()
        if (distinct.isEmpty()) return emptyList()
        return distinct.chunked(500).flatMap { chunk ->
            exerciseDao.getExercisesByKeys(chunk)
        }
    }

    override suspend fun getAllPackMeta(): List<ExercisePackMetaEntity> {
        return exerciseDao.getAllPackMeta()
    }

    override suspend fun getMusclesForExercise(key: String): List<ExerciseMuscleEntity> {
        return exerciseDao.getMusclesForExercise(key)
    }

    override suspend fun getMediaForExercise(key: String): List<ExerciseMediaEntity> {
        return exerciseDao.getMediaForExercise(key)
    }

    override suspend fun getPackMeta(source: String): ExercisePackMetaEntity? {
        return exerciseDao.getPackMeta(source)
    }

    override suspend fun getExerciseCount(): Int {
        return exerciseDao.getExerciseCount()
    }

    override suspend fun getAllExerciseMuscles(): List<ExerciseMuscleEntity> {
        return exerciseDao.getAllExerciseMuscles()
    }

    override fun observeAllExerciseKeys(): Flow<List<String>> {
        return exerciseDao.observeAllExerciseKeys()
    }

    override suspend fun importAllPacks(): List<ImportReport> {
        return importer.importAllPacks()
    }
}
