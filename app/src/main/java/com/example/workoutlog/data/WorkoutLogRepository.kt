package com.example.workoutlog.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first

data class PreviousSessionSummary(
    val session: WorkoutSessionEntity,
    val sets: List<WorkoutSetEntity>
)

interface WorkoutLogRepository {
    fun observeWorkout(date: Long): Flow<WorkoutSessionWithExercises?>
    suspend fun getWorkout(date: Long): WorkoutSessionWithExercises?
    suspend fun addExerciseToDay(
        date: Long,
        exerciseKey: String,
        exerciseName: String,
        planSets: Int? = null,
        planReps: Int? = null,
        planWeightKg: Double? = null,
        planDurationSeconds: Int? = null
    ): Long?
    suspend fun updateExercisePlan(
        exerciseId: Long,
        planSets: Int?,
        planReps: Int?,
        planWeightKg: Double?,
        planDurationSeconds: Int?
    )
    suspend fun deleteExercise(exerciseId: Long)
    suspend fun addSet(exerciseId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?): Long
    suspend fun editSet(setId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?)
    suspend fun deleteSet(setId: Long)
    suspend fun setSessionNote(sessionId: Long, note: String?)
    suspend fun setExerciseNote(exerciseId: Long, note: String?)
    suspend fun deleteWorkout(date: Long)
    suspend fun findPreviousSessionSets(exerciseKey: String, beforeDate: Long): PreviousSessionSummary?
    fun observeExerciseSetCountsInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): Flow<List<LoggedExerciseSetCount>> = emptyFlow()

    suspend fun countSessionsInRange(startEpochDay: Long, endEpochDay: Long): Int = 0
    suspend fun countSetsInRange(startEpochDay: Long, endEpochDay: Long): Int = 0
    suspend fun getSessionsWithExercisesInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): List<WorkoutSessionWithExercises> = emptyList()
    suspend fun getEarliestSessionEpochDay(): Long? = null
    suspend fun getLatestSessionEpochDay(): Long? = null
}

class DefaultWorkoutLogRepository(
    private val dao: WorkoutLogDao
) : WorkoutLogRepository {

    override fun observeWorkout(date: Long): Flow<WorkoutSessionWithExercises?> {
        return dao.observeSessionWithExercises(date)
    }

    override suspend fun getWorkout(date: Long): WorkoutSessionWithExercises? {
        return dao.observeSessionWithExercises(date).first()
    }

    override suspend fun addExerciseToDay(
        date: Long,
        exerciseKey: String,
        exerciseName: String,
        planSets: Int?,
        planReps: Int?,
        planWeightKg: Double?,
        planDurationSeconds: Int?
    ): Long? {
        val existingSession = dao.getSessionByDate(date)
        val sessionId = if (existingSession != null) {
            existingSession.id
        } else {
            val newSession = WorkoutSessionEntity(
                date = date,
                createdAt = System.currentTimeMillis()
            )
            dao.insertSession(newSession)
        }

        // Check if exercise already in this session
        val existingExercise = dao.getExerciseBySessionAndKey(sessionId, exerciseKey)
        if (existingExercise != null) {
            return null
        }

        val currentExercises = dao.getExercisesForSession(sessionId)
        val nextPosition = currentExercises.size
        val newExercise = WorkoutExerciseEntity(
            sessionId = sessionId,
            exerciseKey = exerciseKey,
            exerciseName = exerciseName,
            position = nextPosition,
            planSets = planSets,
            planReps = planReps,
            planWeightKg = planWeightKg,
            planDurationSeconds = planDurationSeconds
        )
        return dao.insertExercise(newExercise)
    }

    override suspend fun updateExercisePlan(
        exerciseId: Long,
        planSets: Int?,
        planReps: Int?,
        planWeightKg: Double?,
        planDurationSeconds: Int?
    ) {
        dao.updateExercisePlan(exerciseId, planSets, planReps, planWeightKg, planDurationSeconds)
    }

    override suspend fun deleteExercise(exerciseId: Long) {
        val exercise = dao.getExerciseById(exerciseId) ?: return
        val sessionId = exercise.sessionId
        dao.deleteExercise(exerciseId)

        // Renumber remaining exercises so positions stay contiguous (0, 1, 2...)
        val remaining = dao.getExercisesForSession(sessionId)
        remaining.forEachIndexed { index, item ->
            if (item.position != index) {
                dao.updateExercisePosition(item.id, index)
            }
        }
    }

    override suspend fun addSet(
        exerciseId: Long,
        weightKg: Double?,
        reps: Int?,
        durationSeconds: Int?
    ): Long {
        val currentSets = dao.getSetsForExercise(exerciseId)
        val nextPosition = currentSets.size
        val newSet = WorkoutSetEntity(
            workoutExerciseId = exerciseId,
            position = nextPosition,
            weightKg = weightKg,
            reps = reps,
            durationSeconds = durationSeconds,
            createdAt = System.currentTimeMillis()
        )
        return dao.insertSet(newSet)
    }

    override suspend fun editSet(
        setId: Long,
        weightKg: Double?,
        reps: Int?,
        durationSeconds: Int?
    ) {
        val existing = dao.getSetById(setId) ?: return
        val updated = existing.copy(
            weightKg = weightKg,
            reps = reps,
            durationSeconds = durationSeconds
        )
        dao.updateSet(updated)
    }

    override suspend fun deleteSet(setId: Long) {
        val set = dao.getSetById(setId) ?: return
        val exerciseId = set.workoutExerciseId
        dao.deleteSet(setId)

        // Renumber remaining sets so positions stay contiguous (0, 1, 2...)
        val remaining = dao.getSetsForExercise(exerciseId)
        remaining.forEachIndexed { index, item ->
            if (item.position != index) {
                dao.updateSetPosition(item.id, index)
            }
        }
    }

    override suspend fun setSessionNote(sessionId: Long, note: String?) {
        dao.updateSessionNote(sessionId, note?.trim()?.ifEmpty { null })
    }

    override suspend fun setExerciseNote(exerciseId: Long, note: String?) {
        dao.updateExerciseNote(exerciseId, note?.trim()?.ifEmpty { null })
    }

    override suspend fun deleteWorkout(date: Long) {
        dao.deleteSessionByDate(date)
    }

    override suspend fun findPreviousSessionSets(
        exerciseKey: String,
        beforeDate: Long
    ): PreviousSessionSummary? {
        val prevSession = dao.getPreviousSessionForExercise(exerciseKey, beforeDate) ?: return null
        val prevExercise = dao.getExerciseBySessionAndKey(prevSession.id, exerciseKey) ?: return null
        val sets = dao.getSetsForExercise(prevExercise.id)
        return PreviousSessionSummary(prevSession, sets)
    }

    override fun observeExerciseSetCountsInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): Flow<List<LoggedExerciseSetCount>> {
        return dao.observeExerciseSetCountsInRange(startEpochDay, endEpochDay)
    }

    override suspend fun countSessionsInRange(startEpochDay: Long, endEpochDay: Long): Int {
        return dao.countSessionsInRange(startEpochDay, endEpochDay)
    }

    override suspend fun countSetsInRange(startEpochDay: Long, endEpochDay: Long): Int {
        return dao.countSetsInRange(startEpochDay, endEpochDay)
    }

    override suspend fun getSessionsWithExercisesInRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): List<WorkoutSessionWithExercises> {
        return dao.getSessionsWithExercisesInRange(startEpochDay, endEpochDay)
    }

    override suspend fun getEarliestSessionEpochDay(): Long? {
        return dao.getEarliestSessionEpochDay()
    }

    override suspend fun getLatestSessionEpochDay(): Long? {
        return dao.getLatestSessionEpochDay()
    }
}
