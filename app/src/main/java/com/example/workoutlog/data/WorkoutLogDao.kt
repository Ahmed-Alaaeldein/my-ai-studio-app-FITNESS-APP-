package com.example.workoutlog.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutLogDao {

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE date = :date")
    fun observeSessionWithExercises(date: Long): Flow<WorkoutSessionWithExercises?>

    @Query("SELECT * FROM workout_sessions WHERE date = :date LIMIT 1")
    suspend fun getSessionByDate(date: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): WorkoutSessionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Query("UPDATE workout_sessions SET note = :note WHERE id = :sessionId")
    suspend fun updateSessionNote(sessionId: Long, note: String?)

    @Query("DELETE FROM workout_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM workout_sessions WHERE date = :date")
    suspend fun deleteSessionByDate(date: Long)

    @Query("SELECT * FROM workout_exercises WHERE session_id = :sessionId ORDER BY position ASC, id ASC")
    suspend fun getExercisesForSession(sessionId: Long): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_exercises WHERE id = :exerciseId LIMIT 1")
    suspend fun getExerciseById(exerciseId: Long): WorkoutExerciseEntity?

    @Query("SELECT * FROM workout_exercises WHERE session_id = :sessionId AND exercise_key = :exerciseKey LIMIT 1")
    suspend fun getExerciseBySessionAndKey(sessionId: Long, exerciseKey: String): WorkoutExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercise(exercise: WorkoutExerciseEntity): Long

    @Query("UPDATE workout_exercises SET position = :position WHERE id = :exerciseId")
    suspend fun updateExercisePosition(exerciseId: Long, position: Int)

    @Query("UPDATE workout_exercises SET note = :note WHERE id = :exerciseId")
    suspend fun updateExerciseNote(exerciseId: Long, note: String?)

    @Query(
        """
        UPDATE workout_exercises 
        SET plan_sets = :planSets, plan_reps = :planReps, plan_weight_kg = :planWeightKg, plan_duration_seconds = :planDurationSeconds 
        WHERE id = :exerciseId
        """
    )
    suspend fun updateExercisePlan(
        exerciseId: Long,
        planSets: Int?,
        planReps: Int?,
        planWeightKg: Double?,
        planDurationSeconds: Int?
    )

    @Query("DELETE FROM workout_exercises WHERE id = :exerciseId")
    suspend fun deleteExercise(exerciseId: Long)

    @Query("SELECT * FROM workout_sets WHERE workout_exercise_id = :exerciseId ORDER BY position ASC, id ASC")
    suspend fun getSetsForExercise(exerciseId: Long): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE id = :setId LIMIT 1")
    suspend fun getSetById(setId: Long): WorkoutSetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSet(set: WorkoutSetEntity): Long

    @Update
    suspend fun updateSet(set: WorkoutSetEntity)

    @Query("UPDATE workout_sets SET position = :position WHERE id = :setId")
    suspend fun updateSetPosition(setId: Long, position: Int)

    @Query("DELETE FROM workout_sets WHERE id = :setId")
    suspend fun deleteSet(setId: Long)

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE date < :beforeDate
          AND id IN (SELECT session_id FROM workout_exercises WHERE exercise_key = :exerciseKey)
        ORDER BY date DESC
        LIMIT 1
        """
    )
    suspend fun getPreviousSessionForExercise(exerciseKey: String, beforeDate: Long): WorkoutSessionEntity?

    @Query(
        """
        SELECT
            we.exercise_key AS exerciseKey,
            MAX(we.exercise_name) AS exerciseName,
            COUNT(ws.id) AS setCount
        FROM workout_sessions s
        INNER JOIN workout_exercises we ON we.session_id = s.id
        INNER JOIN workout_sets ws ON ws.workout_exercise_id = we.id
        WHERE s.date BETWEEN :startEpochDay AND :endEpochDay
          AND (COALESCE(ws.reps, 0) > 0 OR COALESCE(ws.duration_seconds, 0) > 0)
        GROUP BY we.exercise_key
        """
    )
    fun observeExerciseSetCountsInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): Flow<List<LoggedExerciseSetCount>>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE date BETWEEN :startEpochDay AND :endEpochDay")
    suspend fun countSessionsInRange(startEpochDay: Long, endEpochDay: Long): Int

    @Query(
        """
        SELECT COUNT(ws.id)
        FROM workout_sets ws
        INNER JOIN workout_exercises we ON ws.workout_exercise_id = we.id
        INNER JOIN workout_sessions s ON we.session_id = s.id
        WHERE s.date BETWEEN :startEpochDay AND :endEpochDay
        """
    )
    suspend fun countSetsInRange(startEpochDay: Long, endEpochDay: Long): Int

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE date BETWEEN :startEpochDay AND :endEpochDay ORDER BY date ASC")
    suspend fun getSessionsWithExercisesInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): List<WorkoutSessionWithExercises>

    @Query("SELECT MIN(date) FROM workout_sessions")
    suspend fun getEarliestSessionEpochDay(): Long?

    @Query("SELECT MAX(date) FROM workout_sessions")
    suspend fun getLatestSessionEpochDay(): Long?
}

data class LoggedExerciseSetCount(
    val exerciseKey: String,
    val exerciseName: String,
    val setCount: Int
)

