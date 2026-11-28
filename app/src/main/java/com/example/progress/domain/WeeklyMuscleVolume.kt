package com.example.progress.domain

import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.regionsOf

/**
 * Heuristic weekly volume band thresholds (weighted hard sets across a 7-day inclusive window).
 *
 * These thresholds are **heuristic, not clinical**: they partition weekly volume into four
 * glanceable visual bands from low/maintenance work up to high weekly workload.
 */
object VolumeBandThresholds {
    const val WINDOW_DAYS: Long = 7L
    const val PRIMARY_SET_WEIGHT: Double = 1.0
    const val SECONDARY_SET_WEIGHT: Double = 0.5

    /** Heuristic, not clinical: lower bound (inclusive) for Band 2 (light / base weekly volume). */
    const val BAND_2_MIN_SETS: Double = 4.0

    /** Heuristic, not clinical: lower bound (inclusive) for Band 3 (moderate weekly volume). */
    const val BAND_3_MIN_SETS: Double = 10.0

    /** Heuristic, not clinical: lower bound (inclusive) for Band 4 (high weekly volume). */
    const val BAND_4_MIN_SETS: Double = 16.0

    const val TOP_CONTRIBUTING_EXERCISES_LIMIT: Int = 3
}

/**
 * Discrete weekly volume shading tier for a [MuscleRegion].
 */
enum class VolumeBand {
    NONE,
    BAND_1,
    BAND_2,
    BAND_3,
    BAND_4;

    fun toMeshStyle(): Muscle3dMeshStyle = when (this) {
        NONE -> Muscle3dMeshStyle.NEUTRAL
        BAND_1 -> Muscle3dMeshStyle.VOLUME_BAND_1
        BAND_2 -> Muscle3dMeshStyle.VOLUME_BAND_2
        BAND_3 -> Muscle3dMeshStyle.VOLUME_BAND_3
        BAND_4 -> Muscle3dMeshStyle.VOLUME_BAND_4
    }

    companion object {
        fun fromWeightedSets(weightedSets: Double): VolumeBand = when {
            weightedSets <= 0.0 -> NONE
            weightedSets < VolumeBandThresholds.BAND_2_MIN_SETS -> BAND_1
            weightedSets < VolumeBandThresholds.BAND_3_MIN_SETS -> BAND_2
            weightedSets < VolumeBandThresholds.BAND_4_MIN_SETS -> BAND_3
            else -> BAND_4
        }
    }
}

/**
 * Inclusive 7-day epoch-day window `[startEpochDay, endEpochDay]`.
 * Contains no `System` or wall-clock calls; callers supply `todayEpochDay` from an injected provider.
 */
data class WeeklyVolumeWindow(
    val startEpochDay: Long,
    val endEpochDay: Long
) {
    fun contains(epochDay: Long): Boolean = epochDay in startEpochDay..endEpochDay

    companion object {
        fun last7Days(todayEpochDay: Long): WeeklyVolumeWindow = WeeklyVolumeWindow(
            startEpochDay = todayEpochDay - (VolumeBandThresholds.WINDOW_DAYS - 1L),
            endEpochDay = todayEpochDay
        )
    }
}

/**
 * Pure domain input representing total hard sets logged for one exercise key inside the 7-day window.
 */
data class LoggedExerciseSets(
    val exerciseKey: String,
    val exerciseName: String,
    val setCount: Int
)

/**
 * Pure domain muscle-role entry mirroring `exercise_muscles(muscle, role)`.
 */
data class ExerciseMuscleLink(
    val muscle: String,
    val role: String
)

/**
 * Weighted-set contribution of a single exercise to a specific [MuscleRegion].
 */
data class ExerciseVolumeContribution(
    val exerciseKey: String,
    val exerciseName: String,
    val weightedSets: Double
)

/**
 * Aggregated weekly volume metrics for one [MuscleRegion].
 */
data class RegionVolumeSummary(
    val region: MuscleRegion,
    val weightedSets: Double,
    val band: VolumeBand,
    val topExercises: List<ExerciseVolumeContribution>
)

/**
 * Complete immutable weekly muscle volume report for the Progress tab.
 */
data class WeeklyMuscleVolumeSummary(
    val window: WeeklyVolumeWindow,
    val regionVolumes: List<RegionVolumeSummary>,
    val totalHardSets: Int,
    val unattributedSets: Int
) {
    val isEmpty: Boolean
        get() = totalHardSets == 0

    fun regionSummary(region: MuscleRegion): RegionVolumeSummary? =
        regionVolumes.firstOrNull { it.region == region }

    fun regionMeshStyles(): Map<MuscleRegion, Muscle3dMeshStyle> =
        regionVolumes.associate { it.region to it.band.toMeshStyle() }

    companion object {
        fun empty(window: WeeklyVolumeWindow): WeeklyMuscleVolumeSummary = WeeklyMuscleVolumeSummary(
            window = window,
            regionVolumes = MuscleRegion.entries.map { region ->
                RegionVolumeSummary(
                    region = region,
                    weightedSets = 0.0,
                    band = VolumeBand.NONE,
                    topExercises = emptyList()
                )
            },
            totalHardSets = 0,
            unattributedSets = 0
        )
    }
}

/**
 * Pure-Kotlin calculator computing weekly weighted hard sets per [MuscleRegion].
 *
 * Delegates all raw muscle string mapping strictly to the single existing [regionsOf] table.
 */
object WeeklyMuscleVolumeCalculator {

    private data class MutableExerciseAccum(
        val exerciseKey: String,
        val exerciseName: String,
        var weightedSets: Double = 0.0
    )

    fun compute(
        window: WeeklyVolumeWindow,
        loggedExercises: List<LoggedExerciseSets>,
        musclesByExerciseKey: Map<String, List<ExerciseMuscleLink>>
    ): WeeklyMuscleVolumeSummary {
        val regionTotals = LinkedHashMap<MuscleRegion, Double>(MuscleRegion.entries.size)
        val regionExerciseContribs = LinkedHashMap<MuscleRegion, LinkedHashMap<String, MutableExerciseAccum>>(
            MuscleRegion.entries.size
        )
        for (region in MuscleRegion.entries) {
            regionTotals[region] = 0.0
            regionExerciseContribs[region] = LinkedHashMap()
        }

        var totalHardSets = 0
        var unattributedSets = 0

        for (logged in loggedExercises) {
            if (logged.setCount <= 0) continue
            totalHardSets += logged.setCount

            val muscleRows = musclesByExerciseKey[logged.exerciseKey].orEmpty()
            if (muscleRows.isEmpty()) {
                unattributedSets += logged.setCount
                continue
            }

            val primaryMuscles = muscleRows
                .filter { it.role.equals("PRIMARY", ignoreCase = true) }
                .map { it.muscle }
            val secondaryMuscles = muscleRows
                .filter { it.role.equals("SECONDARY", ignoreCase = true) }
                .map { it.muscle }

            val resolved = regionsOf(primary = primaryMuscles, secondary = secondaryMuscles)
            if (resolved.primary.isEmpty() && resolved.secondary.isEmpty()) {
                unattributedSets += logged.setCount
                continue
            }

            val primaryWeight = logged.setCount * VolumeBandThresholds.PRIMARY_SET_WEIGHT
            for (region in resolved.primary) {
                regionTotals[region] = (regionTotals[region] ?: 0.0) + primaryWeight
                addContribution(regionExerciseContribs[region]!!, logged, primaryWeight)
            }

            val secondaryWeight = logged.setCount * VolumeBandThresholds.SECONDARY_SET_WEIGHT
            for (region in resolved.secondary) {
                regionTotals[region] = (regionTotals[region] ?: 0.0) + secondaryWeight
                addContribution(regionExerciseContribs[region]!!, logged, secondaryWeight)
            }
        }

        val summaries = MuscleRegion.entries
            .map { region ->
                val sets = regionTotals[region] ?: 0.0
                val topExercises = regionExerciseContribs[region]
                    .orEmpty()
                    .values
                    .sortedWith(
                        compareByDescending<MutableExerciseAccum> { it.weightedSets }
                            .thenBy { it.exerciseName.lowercase() }
                            .thenBy { it.exerciseKey }
                    )
                    .take(VolumeBandThresholds.TOP_CONTRIBUTING_EXERCISES_LIMIT)
                    .map { acc ->
                        ExerciseVolumeContribution(
                            exerciseKey = acc.exerciseKey,
                            exerciseName = acc.exerciseName,
                            weightedSets = acc.weightedSets
                        )
                    }
                RegionVolumeSummary(
                    region = region,
                    weightedSets = sets,
                    band = VolumeBand.fromWeightedSets(sets),
                    topExercises = topExercises
                )
            }
            .sortedWith(
                compareByDescending<RegionVolumeSummary> { it.weightedSets }
                    .thenBy { it.region.ordinal }
            )

        return WeeklyMuscleVolumeSummary(
            window = window,
            regionVolumes = summaries,
            totalHardSets = totalHardSets,
            unattributedSets = unattributedSets
        )
    }

    private fun addContribution(
        target: LinkedHashMap<String, MutableExerciseAccum>,
        logged: LoggedExerciseSets,
        addedWeightedSets: Double
    ) {
        val existing = target[logged.exerciseKey]
        if (existing == null) {
            target[logged.exerciseKey] = MutableExerciseAccum(
                exerciseKey = logged.exerciseKey,
                exerciseName = logged.exerciseName,
                weightedSets = addedWeightedSets
            )
        } else {
            existing.weightedSets += addedWeightedSets
        }
    }
}
