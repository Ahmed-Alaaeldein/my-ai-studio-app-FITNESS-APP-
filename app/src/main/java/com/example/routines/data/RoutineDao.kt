package com.example.routines.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RoutineDao {

    @Query(
        """
        SELECT r.id, r.name, COUNT(re.id) AS exerciseCount, r.updated_at AS updatedAt 
        FROM routines r 
        LEFT JOIN routine_exercises re ON r.id = re.routine_id 
        GROUP BY r.id 
        ORDER BY r.name COLLATE NOCASE ASC
        """
    )
    fun observeRoutineSummaries(): Flow<List<RoutineSummary>>

    @Transaction
    @Query("SELECT * FROM routines WHERE id = :id")
    fun observeRoutineWithExercises(id: Long): Flow<RoutineWithExercises?>

    @Transaction
    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun getRoutineWithExercises(id: Long): RoutineWithExercises?

    @Query("SELECT * FROM routines WHERE id = :id LIMIT 1")
    suspend fun getRoutineById(id: Long): RoutineEntity?

    @Query("SELECT * FROM routines WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun getRoutineByName(name: String): RoutineEntity?

    @Query("SELECT name FROM routines")
    suspend fun getAllRoutineNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRoutine(routine: RoutineEntity): Long

    @Update
    suspend fun updateRoutine(routine: RoutineEntity)

    @Query("UPDATE routines SET name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateRoutineName(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE routines SET note = :note, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateRoutineNote(id: Long, note: String?, updatedAt: Long)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun deleteRoutine(id: Long)

    @Query("SELECT * FROM routine_exercises WHERE routine_id = :routineId ORDER BY position ASC, id ASC")
    suspend fun getExercisesForRoutine(routineId: Long): List<RoutineExerciseEntity>

    @Query("SELECT * FROM routine_exercises WHERE id = :id LIMIT 1")
    suspend fun getExerciseById(id: Long): RoutineExerciseEntity?

    @Query("SELECT * FROM routine_exercises WHERE routine_id = :routineId AND exercise_key = :exerciseKey LIMIT 1")
    suspend fun getExerciseByRoutineAndKey(routineId: Long, exerciseKey: String): RoutineExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExercise(exercise: RoutineExerciseEntity): Long

    @Update
    suspend fun updateExercise(exercise: RoutineExerciseEntity)

    @Query(
        """
        UPDATE routine_exercises 
        SET planned_sets = :sets, planned_reps = :reps, planned_weight_kg = :weightKg, 
            planned_duration_seconds = :durationSec, note = :note 
        WHERE id = :id
        """
    )
    suspend fun updateExercisePlan(
        id: Long,
        sets: Int?,
        reps: Int?,
        weightKg: Double?,
        durationSec: Int?,
        note: String?
    )

    @Query("UPDATE routine_exercises SET position = :position WHERE id = :id")
    suspend fun updateExercisePosition(id: Long, position: Int)

    @Query("DELETE FROM routine_exercises WHERE id = :id")
    suspend fun deleteExercise(id: Long)
}
