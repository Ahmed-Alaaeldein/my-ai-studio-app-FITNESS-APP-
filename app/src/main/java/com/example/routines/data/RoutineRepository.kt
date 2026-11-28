package com.example.routines.data

import androidx.room.withTransaction
import com.example.diary.data.UserDatabase
import com.example.routines.domain.RoutineNameValidationResult
import com.example.routines.domain.RoutineNaming
import com.example.routines.domain.RoutineValidation
import com.example.workoutlog.data.WorkoutLogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed class RoutineCreateResult {
    data class Success(val routineId: Long) : RoutineCreateResult()
    object EmptyName : RoutineCreateResult()
    object TooLong : RoutineCreateResult()
    object DuplicateName : RoutineCreateResult()
    object EmptyWorkout : RoutineCreateResult()
}

sealed class RoutineRenameResult {
    object Success : RoutineRenameResult()
    object EmptyName : RoutineRenameResult()
    object TooLong : RoutineRenameResult()
    object DuplicateName : RoutineRenameResult()
    object NotFound : RoutineRenameResult()
}

enum class StartRoutineMode {
    ADD,
    REPLACE_UNLOGGED
}

data class RoutineStartResult(
    val routineId: Long,
    val routineName: String,
    val addedCount: Int,
    val updatedCount: Int,
    val unchangedCount: Int
)

interface RoutineRepository {
    fun observeAllRoutines(): Flow<List<RoutineSummary>>
    fun observeRoutine(id: Long): Flow<RoutineWithExercises?>
    suspend fun getRoutine(id: Long): RoutineWithExercises?
    suspend fun createRoutine(name: String, note: String? = null): RoutineCreateResult
    suspend fun renameRoutine(id: Long, newName: String): RoutineRenameResult
    suspend fun duplicateRoutine(id: Long): Result<Long>
    suspend fun deleteRoutine(id: Long)
    suspend fun addExerciseToRoutine(routineId: Long, exerciseKey: String, exerciseName: String): Long
    suspend fun removeExerciseFromRoutine(routineExerciseId: Long)
    suspend fun moveExerciseUp(routineExerciseId: Long)
    suspend fun moveExerciseDown(routineExerciseId: Long)
    suspend fun setExercisePlan(
        routineExerciseId: Long,
        sets: Int?,
        reps: Int?,
        weightKg: Double?,
        durationSec: Int?,
        note: String?
    )
    suspend fun setRoutineNote(routineId: Long, note: String?)
    suspend fun startRoutine(
        routineId: Long,
        epochDay: Long,
        mode: StartRoutineMode = StartRoutineMode.ADD
    ): RoutineStartResult
    suspend fun saveWorkoutAsRoutine(epochDay: Long, name: String): RoutineCreateResult
}

class DefaultRoutineRepository(
    private val database: UserDatabase,
    private val dao: RoutineDao,
    private val workoutLogRepository: WorkoutLogRepository
) : RoutineRepository {

    constructor(
        database: UserDatabase,
        workoutLogRepository: WorkoutLogRepository
    ) : this(database, database.routineDao(), workoutLogRepository)

    override fun observeAllRoutines(): Flow<List<RoutineSummary>> {
        return dao.observeRoutineSummaries()
    }

    override fun observeRoutine(id: Long): Flow<RoutineWithExercises?> {
        return dao.observeRoutineWithExercises(id).map { routineWithExercises ->
            routineWithExercises?.copy(exercises = routineWithExercises.exercises.sortedBy { it.position })
        }
    }

    override suspend fun getRoutine(id: Long): RoutineWithExercises? {
        val r = dao.getRoutineWithExercises(id) ?: return null
        return r.copy(exercises = r.exercises.sortedBy { it.position })
    }

    override suspend fun createRoutine(name: String, note: String?): RoutineCreateResult {
        val existingNames = dao.getAllRoutineNames()
        val validation = RoutineValidation.validateRoutineName(name, existingNames)
        return when (validation) {
            is RoutineNameValidationResult.EmptyName -> RoutineCreateResult.EmptyName
            is RoutineNameValidationResult.TooLong -> RoutineCreateResult.TooLong
            is RoutineNameValidationResult.DuplicateName -> RoutineCreateResult.DuplicateName
            is RoutineNameValidationResult.Valid -> {
                val now = System.currentTimeMillis()
                val id = dao.insertRoutine(
                    RoutineEntity(
                        name = validation.trimmedName,
                        note = note,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                RoutineCreateResult.Success(id)
            }
        }
    }

    override suspend fun renameRoutine(id: Long, newName: String): RoutineRenameResult {
        val routine = dao.getRoutineById(id) ?: return RoutineRenameResult.NotFound
        val existingNames = dao.getAllRoutineNames()
        val validation = RoutineValidation.validateRoutineName(newName, existingNames, routine.name)
        return when (validation) {
            is RoutineNameValidationResult.EmptyName -> RoutineRenameResult.EmptyName
            is RoutineNameValidationResult.TooLong -> RoutineRenameResult.TooLong
            is RoutineNameValidationResult.DuplicateName -> RoutineRenameResult.DuplicateName
            is RoutineNameValidationResult.Valid -> {
                dao.updateRoutineName(id, validation.trimmedName, System.currentTimeMillis())
                RoutineRenameResult.Success
            }
        }
    }

    override suspend fun duplicateRoutine(id: Long): Result<Long> = runCatching {
        val source = dao.getRoutineWithExercises(id) ?: throw IllegalArgumentException("Routine not found")
        val existingNames = dao.getAllRoutineNames()
        val copyName = RoutineNaming.computeDuplicateRoutineName(source.routine.name, existingNames)
        val now = System.currentTimeMillis()

        database.withTransaction {
            val newRoutineId = dao.insertRoutine(
                RoutineEntity(
                    name = copyName,
                    note = source.routine.note,
                    createdAt = now,
                    updatedAt = now
                )
            )
            for (ex in source.exercises) {
                dao.insertExercise(
                    RoutineExerciseEntity(
                        routineId = newRoutineId,
                        exerciseKey = ex.exerciseKey,
                        exerciseName = ex.exerciseName,
                        position = ex.position,
                        plannedSets = ex.plannedSets,
                        plannedReps = ex.plannedReps,
                        plannedWeightKg = ex.plannedWeightKg,
                        plannedDurationSeconds = ex.plannedDurationSeconds,
                        note = ex.note
                    )
                )
            }
            newRoutineId
        }
    }

    override suspend fun deleteRoutine(id: Long) {
        dao.deleteRoutine(id)
    }

    override suspend fun addExerciseToRoutine(
        routineId: Long,
        exerciseKey: String,
        exerciseName: String
    ): Long {
        val existing = dao.getExerciseByRoutineAndKey(routineId, exerciseKey)
        if (existing != null) {
            return existing.id
        }

        val current = dao.getExercisesForRoutine(routineId)
        val nextPosition = current.size
        val newEntity = RoutineExerciseEntity(
            routineId = routineId,
            exerciseKey = exerciseKey,
            exerciseName = exerciseName,
            position = nextPosition
        )
        val id = dao.insertExercise(newEntity)
        dao.updateRoutineNote(routineId, dao.getRoutineById(routineId)?.note, System.currentTimeMillis())
        return id
    }

    override suspend fun removeExerciseFromRoutine(routineExerciseId: Long) {
        val exercise = dao.getExerciseById(routineExerciseId) ?: return
        val routineId = exercise.routineId
        database.withTransaction {
            dao.deleteExercise(routineExerciseId)
            val remaining = dao.getExercisesForRoutine(routineId)
            remaining.forEachIndexed { index, ex ->
                if (ex.position != index) {
                    dao.updateExercisePosition(ex.id, index)
                }
            }
            dao.updateRoutineNote(routineId, dao.getRoutineById(routineId)?.note, System.currentTimeMillis())
        }
    }

    override suspend fun moveExerciseUp(routineExerciseId: Long) {
        val target = dao.getExerciseById(routineExerciseId) ?: return
        val exercises = dao.getExercisesForRoutine(target.routineId)
        val targetIndex = exercises.indexOfFirst { it.id == routineExerciseId }
        if (targetIndex > 0) {
            val prev = exercises[targetIndex - 1]
            database.withTransaction {
                dao.updateExercisePosition(target.id, prev.position)
                dao.updateExercisePosition(prev.id, target.position)
                dao.updateRoutineNote(target.routineId, dao.getRoutineById(target.routineId)?.note, System.currentTimeMillis())
            }
        }
    }

    override suspend fun moveExerciseDown(routineExerciseId: Long) {
        val target = dao.getExerciseById(routineExerciseId) ?: return
        val exercises = dao.getExercisesForRoutine(target.routineId)
        val targetIndex = exercises.indexOfFirst { it.id == routineExerciseId }
        if (targetIndex >= 0 && targetIndex < exercises.size - 1) {
            val next = exercises[targetIndex + 1]
            database.withTransaction {
                dao.updateExercisePosition(target.id, next.position)
                dao.updateExercisePosition(next.id, target.position)
                dao.updateRoutineNote(target.routineId, dao.getRoutineById(target.routineId)?.note, System.currentTimeMillis())
            }
        }
    }

    override suspend fun setExercisePlan(
        routineExerciseId: Long,
        sets: Int?,
        reps: Int?,
        weightKg: Double?,
        durationSec: Int?,
        note: String?
    ) {
        val ex = dao.getExerciseById(routineExerciseId) ?: return
        dao.updateExercisePlan(routineExerciseId, sets, reps, weightKg, durationSec, note)
        dao.updateRoutineNote(ex.routineId, dao.getRoutineById(ex.routineId)?.note, System.currentTimeMillis())
    }

    override suspend fun setRoutineNote(routineId: Long, note: String?) {
        dao.updateRoutineNote(routineId, note, System.currentTimeMillis())
    }

    override suspend fun startRoutine(
        routineId: Long,
        epochDay: Long,
        mode: StartRoutineMode
    ): RoutineStartResult {
        val routine = dao.getRoutineWithExercises(routineId)
            ?: throw IllegalArgumentException("Routine not found")

        var addedCount = 0
        var updatedCount = 0
        var unchangedCount = 0

        database.withTransaction {
            val session = database.workoutLogDao().getSessionByDate(epochDay)
            val sessionId = if (session != null) {
                session.id
            } else {
                database.workoutLogDao().insertSession(
                    com.example.workoutlog.data.WorkoutSessionEntity(
                        date = epochDay,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }

            val currentWorkout = workoutLogRepository.getWorkout(epochDay)
            val existingExercises = currentWorkout?.exercises.orEmpty()
            val routineKeys = routine.exercises.map { it.exerciseKey }.toSet()

            // If REPLACE_UNLOGGED, remove unlogged exercises that are NOT in the routine
            if (mode == StartRoutineMode.REPLACE_UNLOGGED) {
                for (item in existingExercises) {
                    val hasSets = item.sets.isNotEmpty()
                    val inRoutine = routineKeys.contains(item.exercise.exerciseKey)
                    if (!hasSets && !inRoutine) {
                        workoutLogRepository.deleteExercise(item.exercise.id)
                    }
                }
            }

            // Re-read exercises for session after removals
            val refreshedWorkout = workoutLogRepository.getWorkout(epochDay)
            val refreshedExercises = refreshedWorkout?.exercises.orEmpty()
            val existingByKey = refreshedExercises.associateBy { it.exercise.exerciseKey }

            val sortedRoutineExercises = routine.exercises.sortedBy { it.position }
            for (re in sortedRoutineExercises) {
                val existing = existingByKey[re.exerciseKey]
                if (existing != null) {
                    val ex = existing.exercise
                    val planMatches = ex.planSets == re.plannedSets &&
                            ex.planReps == re.plannedReps &&
                            (ex.planWeightKg == re.plannedWeightKg || (ex.planWeightKg != null && re.plannedWeightKg != null && Math.abs(ex.planWeightKg - re.plannedWeightKg) < 0.0001)) &&
                            ex.planDurationSeconds == re.plannedDurationSeconds

                    if (planMatches) {
                        unchangedCount++
                    } else {
                        workoutLogRepository.updateExercisePlan(
                            exerciseId = ex.id,
                            planSets = re.plannedSets,
                            planReps = re.plannedReps,
                            planWeightKg = re.plannedWeightKg,
                            planDurationSeconds = re.plannedDurationSeconds
                        )
                        updatedCount++
                    }
                } else {
                    workoutLogRepository.addExerciseToDay(
                        date = epochDay,
                        exerciseKey = re.exerciseKey,
                        exerciseName = re.exerciseName,
                        planSets = re.plannedSets,
                        planReps = re.plannedReps,
                        planWeightKg = re.plannedWeightKg,
                        planDurationSeconds = re.plannedDurationSeconds
                    )
                    addedCount++
                }
            }

            // Ensure contiguous positions 0, 1, 2...
            val finalExercises = database.workoutLogDao().getExercisesForSession(sessionId).sortedWith(compareBy({ it.position }, { it.id }))
            finalExercises.forEachIndexed { index, ex ->
                if (ex.position != index) {
                    database.workoutLogDao().updateExercisePosition(ex.id, index)
                }
            }
        }

        return RoutineStartResult(
            routineId = routineId,
            routineName = routine.routine.name,
            addedCount = addedCount,
            updatedCount = updatedCount,
            unchangedCount = unchangedCount
        )
    }

    override suspend fun saveWorkoutAsRoutine(epochDay: Long, name: String): RoutineCreateResult {
        val existingNames = dao.getAllRoutineNames()
        val validation = RoutineValidation.validateRoutineName(name, existingNames)
        if (validation !is RoutineNameValidationResult.Valid) {
            return when (validation) {
                is RoutineNameValidationResult.EmptyName -> RoutineCreateResult.EmptyName
                is RoutineNameValidationResult.TooLong -> RoutineCreateResult.TooLong
                is RoutineNameValidationResult.DuplicateName -> RoutineCreateResult.DuplicateName
                else -> RoutineCreateResult.EmptyName
            }
        }

        val workout = workoutLogRepository.getWorkout(epochDay)
        val exercises = workout?.exercises.orEmpty()
        if (exercises.isEmpty()) {
            return RoutineCreateResult.EmptyWorkout
        }

        val now = System.currentTimeMillis()
        val routineId = database.withTransaction {
            val newId = dao.insertRoutine(
                RoutineEntity(
                    name = validation.trimmedName,
                    note = workout?.session?.note,
                    createdAt = now,
                    updatedAt = now
                )
            )

            exercises.sortedBy { it.exercise.position }.forEachIndexed { index, item ->
                val lastSet = item.sets.maxByOrNull { it.position }
                dao.insertExercise(
                    RoutineExerciseEntity(
                        routineId = newId,
                        exerciseKey = item.exercise.exerciseKey,
                        exerciseName = item.exercise.exerciseName,
                        position = index,
                        plannedSets = if (item.sets.isNotEmpty()) item.sets.size else null,
                        plannedReps = lastSet?.reps,
                        plannedWeightKg = lastSet?.weightKg,
                        plannedDurationSeconds = lastSet?.durationSeconds,
                        note = item.exercise.note
                    )
                )
            }
            newId
        }

        return RoutineCreateResult.Success(routineId)
    }
}
