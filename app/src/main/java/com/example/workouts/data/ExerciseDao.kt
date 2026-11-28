package com.example.workouts.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {

    @Query("SELECT * FROM exercise_pack_meta")
    suspend fun getAllPackMeta(): List<ExercisePackMetaEntity>

    @Query("SELECT * FROM exercise_pack_meta WHERE source = :source LIMIT 1")
    suspend fun getPackMeta(source: String): ExercisePackMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPackMeta(meta: ExercisePackMetaEntity)

    @Query("DELETE FROM exercise_pack_meta WHERE source = :source")
    suspend fun deletePackMeta(source: String)

    @Query("DELETE FROM exercises WHERE source = :source")
    suspend fun deleteExercisesBySource(source: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercises(exercises: List<ExerciseRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMuscles(muscles: List<ExerciseMuscleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedia(media: List<ExerciseMediaEntity>)

    @Transaction
    suspend fun replaceSourcePack(
        meta: ExercisePackMetaEntity,
        exercises: List<ExerciseRecordEntity>,
        muscles: List<ExerciseMuscleEntity>,
        media: List<ExerciseMediaEntity>
    ) {
        deleteExercisesBySource(meta.source)
        deletePackMeta(meta.source)
        insertPackMeta(meta)
        if (exercises.isNotEmpty()) {
            insertExercises(exercises)
        }
        if (muscles.isNotEmpty()) {
            insertMuscles(muscles)
        }
        if (media.isNotEmpty()) {
            insertMedia(media)
        }
    }

    @Transaction
    suspend fun deleteSourcePack(source: String) {
        deleteExercisesBySource(source)
        deletePackMeta(source)
    }

    @Query("SELECT * FROM exercises WHERE `key` = :key LIMIT 1")
    suspend fun getExerciseByKey(key: String): ExerciseRecordEntity?

    @Query("SELECT * FROM exercises WHERE `key` IN (:keys)")
    suspend fun getExercisesByKeys(keys: List<String>): List<ExerciseRecordEntity>

    @Query("SELECT * FROM exercise_muscles WHERE exercise_key = :key")
    suspend fun getMusclesForExercise(key: String): List<ExerciseMuscleEntity>

    @Query("SELECT * FROM exercise_media WHERE exercise_key = :key ORDER BY position ASC")
    suspend fun getMediaForExercise(key: String): List<ExerciseMediaEntity>

    @Query(
        """
        SELECT 
            e.`key` AS `key`,
            e.source AS source,
            e.name AS name,
            e.equipment AS equipment,
            e.media_type AS mediaType,
            (SELECT em.file FROM exercise_media em WHERE em.exercise_key = e.`key` ORDER BY em.position ASC LIMIT 1) AS firstMediaFile,
            (SELECT pm.media_folder FROM exercise_pack_meta pm WHERE pm.source = e.source LIMIT 1) AS mediaFolder,
            (SELECT pm.pack_folder FROM exercise_pack_meta pm WHERE pm.source = e.source LIMIT 1) AS packFolder,
            (SELECT emu.muscle FROM exercise_muscles emu WHERE emu.exercise_key = e.`key` AND emu.role = 'PRIMARY' LIMIT 1) AS primaryMuscle
        FROM exercises e
        WHERE 
            (:source = 'ALL' OR e.source = :source)
            AND (:query = '' OR e.name_search LIKE '%' || :query || '%')
            AND (:muscle = 'ALL' OR EXISTS (
                SELECT 1 FROM exercise_muscles m 
                WHERE m.exercise_key = e.`key` AND m.role = 'PRIMARY' AND m.muscle = :muscle
            ))
            AND (:equipment = 'ALL' OR e.equipment = :equipment)
            AND (:hasRegionFilter = 0 OR EXISTS (
                SELECT 1 FROM exercise_muscles rm
                WHERE rm.exercise_key = e.`key`
                  AND (:includeSecondary = 1 OR rm.role = 'PRIMARY')
                  AND rm.muscle IN (:regionMuscles)
            ))
        ORDER BY e.name COLLATE NOCASE ASC, e.source ASC
        """
    )
    fun getExercisesFiltered(
        query: String,
        source: String,
        muscle: String,
        equipment: String,
        hasRegionFilter: Int = 0,
        regionMuscles: List<String> = emptyList(),
        includeSecondary: Int = 0
    ): Flow<List<ExerciseListItem>>

    @Query(
        """
        SELECT 
            e.source AS source,
            COALESCE(m.display_name, e.source) AS displayName,
            COUNT(e.`key`) AS count
        FROM exercises e
        LEFT JOIN exercise_pack_meta m ON e.source = m.source
        GROUP BY e.source
        ORDER BY displayName ASC
        """
    )
    suspend fun getSourceCountsList(): List<SourceFilterOption>

    @Query(
        """
        SELECT 
            e.source AS source,
            COALESCE(m.display_name, e.source) AS displayName,
            COUNT(e.`key`) AS count
        FROM exercises e
        LEFT JOIN exercise_pack_meta m ON e.source = m.source
        GROUP BY e.source
        ORDER BY displayName ASC
        """
    )
    fun getSourceCounts(): Flow<List<SourceFilterOption>>

    @Query(
        """
        SELECT 
            m.muscle AS value,
            COUNT(DISTINCT m.exercise_key) AS count
        FROM exercise_muscles m
        JOIN exercises e ON m.exercise_key = e.`key`
        WHERE m.role = 'PRIMARY'
          AND (:source = 'ALL' OR e.source = :source)
        GROUP BY m.muscle
        ORDER BY m.muscle ASC
        """
    )
    fun getPrimaryMuscleCounts(source: String): Flow<List<FilterOption>>

    @Query(
        """
        SELECT 
            e.equipment AS value,
            COUNT(e.`key`) AS count
        FROM exercises e
        WHERE (:source = 'ALL' OR e.source = :source)
        GROUP BY e.equipment
        ORDER BY e.equipment ASC
        """
    )
    fun getEquipmentCounts(source: String): Flow<List<FilterOption>>

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun getExerciseCount(): Int

    @Query("SELECT * FROM exercise_muscles")
    suspend fun getAllExerciseMuscles(): List<ExerciseMuscleEntity>

    @Query("SELECT `key` FROM exercises ORDER BY `key` ASC")
    fun observeAllExerciseKeys(): Flow<List<String>>
}
