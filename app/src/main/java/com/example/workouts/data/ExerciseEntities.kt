package com.example.workouts.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "exercises",
    indices = [
        Index(value = ["source"], name = "index_exercises_source"),
        Index(value = ["name_search"], name = "index_exercises_name_search")
    ]
)
data class ExerciseRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String, // sourceKey:id
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "source_id")
    val sourceId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "name_search")
    val nameSearch: String,
    @ColumnInfo(name = "equipment")
    val equipment: String,
    @ColumnInfo(name = "equipment_raw")
    val equipmentRaw: String?,
    @ColumnInfo(name = "category")
    val category: String?,
    @ColumnInfo(name = "level")
    val level: String?,
    @ColumnInfo(name = "body_part")
    val bodyPart: String?,
    @ColumnInfo(name = "force")
    val force: String?,
    @ColumnInfo(name = "mechanic")
    val mechanic: String?,
    @ColumnInfo(name = "instructions")
    val instructions: String, // JSON array string
    @ColumnInfo(name = "media_type")
    val mediaType: String // "GIF", "PHOTOS", "NONE"
)

@Entity(
    tableName = "exercise_muscles",
    primaryKeys = ["exercise_key", "muscle", "role"],
    foreignKeys = [
        ForeignKey(
            entity = ExerciseRecordEntity::class,
            parentColumns = ["key"],
            childColumns = ["exercise_key"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["muscle", "role"], name = "index_exercise_muscles_muscle_role"),
        Index(value = ["exercise_key"], name = "index_exercise_muscles_exercise_key")
    ]
)
data class ExerciseMuscleEntity(
    @ColumnInfo(name = "exercise_key")
    val exerciseKey: String,
    @ColumnInfo(name = "muscle")
    val muscle: String,
    @ColumnInfo(name = "role")
    val role: String // "PRIMARY" or "SECONDARY"
)

@Entity(
    tableName = "exercise_media",
    primaryKeys = ["exercise_key", "position"],
    foreignKeys = [
        ForeignKey(
            entity = ExerciseRecordEntity::class,
            parentColumns = ["key"],
            childColumns = ["exercise_key"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["exercise_key"], name = "index_exercise_media_exercise_key")
    ]
)
data class ExerciseMediaEntity(
    @ColumnInfo(name = "exercise_key")
    val exerciseKey: String,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "file")
    val file: String
)

@Entity(tableName = "exercise_pack_meta")
data class ExercisePackMetaEntity(
    @PrimaryKey
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "data_version")
    val dataVersion: Int,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "media_type")
    val mediaType: String,
    @ColumnInfo(name = "media_folder")
    val mediaFolder: String,
    @ColumnInfo(name = "pack_folder")
    val packFolder: String
)

data class ExerciseListItem(
    val key: String,
    val source: String,
    val name: String,
    val equipment: String,
    val mediaType: String,
    val firstMediaFile: String?,
    val mediaFolder: String?,
    val packFolder: String,
    val primaryMuscle: String?
)

data class SourceFilterOption(
    val source: String,
    val displayName: String,
    val count: Int
)

data class FilterOption(
    val value: String,
    val count: Int
)
