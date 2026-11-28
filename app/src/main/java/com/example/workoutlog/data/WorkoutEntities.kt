package com.example.workoutlog.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "workout_sessions",
    indices = [
        Index(value = ["date"], unique = true, name = "index_workout_sessions_date")
    ]
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "date")
    val date: Long, // epoch day
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "note")
    val note: String? = null
)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["session_id"], name = "index_workout_exercises_session_id"),
        Index(value = ["exercise_key"], name = "index_workout_exercises_exercise_key")
    ]
)
data class WorkoutExerciseEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "session_id")
    val sessionId: Long,
    @ColumnInfo(name = "exercise_key")
    val exerciseKey: String,
    @ColumnInfo(name = "exercise_name")
    val exerciseName: String,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "plan_sets")
    val planSets: Int? = null,
    @ColumnInfo(name = "plan_reps")
    val planReps: Int? = null,
    @ColumnInfo(name = "plan_weight_kg")
    val planWeightKg: Double? = null,
    @ColumnInfo(name = "plan_duration_seconds")
    val planDurationSeconds: Int? = null
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["workout_exercise_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["workout_exercise_id"], name = "index_workout_sets_workout_exercise_id")
    ]
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "workout_exercise_id")
    val workoutExerciseId: Long,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "weight_kg")
    val weightKg: Double? = null,
    @ColumnInfo(name = "reps")
    val reps: Int? = null,
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Int? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

data class WorkoutExerciseWithSets(
    @Embedded
    val exercise: WorkoutExerciseEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "workout_exercise_id"
    )
    val sets: List<WorkoutSetEntity>
)

data class WorkoutSessionWithExercises(
    @Embedded
    val session: WorkoutSessionEntity,
    @Relation(
        entity = WorkoutExerciseEntity::class,
        parentColumn = "id",
        entityColumn = "session_id"
    )
    val exercises: List<WorkoutExerciseWithSets>
)
