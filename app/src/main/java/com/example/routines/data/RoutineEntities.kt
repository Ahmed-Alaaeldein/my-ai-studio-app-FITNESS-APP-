package com.example.routines.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "routines",
    indices = [
        Index(value = ["name"], unique = true, name = "index_routines_name")
    ]
)
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "routine_exercises",
    foreignKeys = [
        ForeignKey(
            entity = RoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routine_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["routine_id"], name = "index_routine_exercises_routine_id"),
        Index(value = ["exercise_key"], name = "index_routine_exercises_exercise_key"),
        Index(value = ["routine_id", "exercise_key"], unique = true, name = "index_routine_exercises_routine_id_exercise_key")
    ]
)
data class RoutineExerciseEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "routine_id")
    val routineId: Long,
    @ColumnInfo(name = "exercise_key")
    val exerciseKey: String,
    @ColumnInfo(name = "exercise_name")
    val exerciseName: String,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "planned_sets")
    val plannedSets: Int? = null,
    @ColumnInfo(name = "planned_reps")
    val plannedReps: Int? = null,
    @ColumnInfo(name = "planned_weight_kg")
    val plannedWeightKg: Double? = null,
    @ColumnInfo(name = "planned_duration_seconds")
    val plannedDurationSeconds: Int? = null,
    @ColumnInfo(name = "note")
    val note: String? = null
)

data class RoutineWithExercises(
    @Embedded
    val routine: RoutineEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "routine_id"
    )
    val exercises: List<RoutineExerciseEntity>
)

data class RoutineSummary(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val updatedAt: Long
)
