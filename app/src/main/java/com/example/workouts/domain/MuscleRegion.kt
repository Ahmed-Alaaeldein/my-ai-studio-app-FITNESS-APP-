package com.example.workouts.domain

import androidx.annotation.StringRes
import com.example.R

enum class MuscleRegion(
    val slugs: List<String>,
    @StringRes val titleRes: Int
) {
    CHEST(listOf("chest"), R.string.muscle_region_chest),
    ABS(listOf("abs"), R.string.muscle_region_abs),
    OBLIQUES(listOf("obliques"), R.string.muscle_region_obliques),
    BICEPS(listOf("biceps"), R.string.muscle_region_biceps),
    TRICEPS(listOf("triceps"), R.string.muscle_region_triceps),
    DELTOIDS(listOf("deltoids"), R.string.muscle_region_deltoids),
    FOREARM(listOf("forearm"), R.string.muscle_region_forearm),
    TRAPEZIUS(listOf("trapezius"), R.string.muscle_region_trapezius),
    UPPER_BACK(listOf("upper-back"), R.string.muscle_region_upper_back),
    LOWER_BACK(listOf("lower-back"), R.string.muscle_region_lower_back),
    GLUTEAL(listOf("gluteal"), R.string.muscle_region_gluteal),
    QUADRICEPS(listOf("quadriceps"), R.string.muscle_region_quadriceps),
    HAMSTRING(listOf("hamstring"), R.string.muscle_region_hamstring),
    CALVES(listOf("calves"), R.string.muscle_region_calves),
    ADDUCTORS(listOf("adductors"), R.string.muscle_region_adductors),
    TIBIALIS(listOf("tibialis"), R.string.muscle_region_tibialis),
    NECK(listOf("neck"), R.string.muscle_region_neck),
    HIP_FLEXORS(emptyList(), R.string.muscle_region_hip_flexors);

    companion object {
        fun fromSlug(slug: String): MuscleRegion? {
            return entries.firstOrNull { it.slugs.contains(slug) }
        }
    }
}

/**
 * Normalization table mapping raw muscle strings to MuscleRegion.
 * Unmapped values return null and are not shown on the map.
 * Note: serratus anterior is approximated to OBLIQUES as it is not drawn separately in the figure source.
 */
private val MUSCLE_TO_REGION_TABLE: Map<String, MuscleRegion> = mapOf(
    // ABS
    "abs" to MuscleRegion.ABS,
    "abdominals" to MuscleRegion.ABS,
    "core" to MuscleRegion.ABS,
    "lower abs" to MuscleRegion.ABS,

    // OBLIQUES (serratus anterior is approximated to obliques)
    "obliques" to MuscleRegion.OBLIQUES,
    "serratus anterior" to MuscleRegion.OBLIQUES,

    // CHEST
    "pectorals" to MuscleRegion.CHEST,
    "chest" to MuscleRegion.CHEST,
    "upper chest" to MuscleRegion.CHEST,

    // BICEPS
    "biceps" to MuscleRegion.BICEPS,
    "brachialis" to MuscleRegion.BICEPS,

    // TRICEPS
    "triceps" to MuscleRegion.TRICEPS,

    // DELTOIDS
    "delts" to MuscleRegion.DELTOIDS,
    "deltoids" to MuscleRegion.DELTOIDS,
    "shoulders" to MuscleRegion.DELTOIDS,
    "rear deltoids" to MuscleRegion.DELTOIDS,
    "rotator cuff" to MuscleRegion.DELTOIDS,

    // FOREARM
    "forearms" to MuscleRegion.FOREARM,
    "wrist flexors" to MuscleRegion.FOREARM,
    "wrist extensors" to MuscleRegion.FOREARM,
    "grip muscles" to MuscleRegion.FOREARM,
    "wrists" to MuscleRegion.FOREARM,

    // TRAPEZIUS
    "traps" to MuscleRegion.TRAPEZIUS,
    "trapezius" to MuscleRegion.TRAPEZIUS,

    // UPPER_BACK
    "upper back" to MuscleRegion.UPPER_BACK,
    "middle back" to MuscleRegion.UPPER_BACK,
    "rhomboids" to MuscleRegion.UPPER_BACK,
    "back" to MuscleRegion.UPPER_BACK,
    "lats" to MuscleRegion.UPPER_BACK,
    "latissimus dorsi" to MuscleRegion.UPPER_BACK,

    // LOWER_BACK
    "lower back" to MuscleRegion.LOWER_BACK,
    "spine" to MuscleRegion.LOWER_BACK,

    // GLUTEAL
    "glutes" to MuscleRegion.GLUTEAL,
    "abductors" to MuscleRegion.GLUTEAL,

    // QUADRICEPS
    "quads" to MuscleRegion.QUADRICEPS,
    "quadriceps" to MuscleRegion.QUADRICEPS,

    // HAMSTRING
    "hamstrings" to MuscleRegion.HAMSTRING,

    // CALVES
    "calves" to MuscleRegion.CALVES,
    "soleus" to MuscleRegion.CALVES,

    // ADDUCTORS
    "adductors" to MuscleRegion.ADDUCTORS,
    "groin" to MuscleRegion.ADDUCTORS,
    "inner thighs" to MuscleRegion.ADDUCTORS,

    // TIBIALIS
    "shins" to MuscleRegion.TIBIALIS,

    // NECK
    "neck" to MuscleRegion.NECK,
    "levator scapulae" to MuscleRegion.NECK,
    "sternocleidomastoid" to MuscleRegion.NECK,

    // HIP_FLEXORS (3D-only region; no 2D SVG shape)
    "hip flexors" to MuscleRegion.HIP_FLEXORS,
    "hip flexor" to MuscleRegion.HIP_FLEXORS,
    "psoas" to MuscleRegion.HIP_FLEXORS,
    "iliacus" to MuscleRegion.HIP_FLEXORS
)

/**
 * Trims, lower-cases, and normalizes raw muscle string to MuscleRegion using the authoritative mapping table.
 */
fun normalizeMuscleToRegion(raw: String): MuscleRegion? {
    val key = raw.trim().lowercase()
    return MUSCLE_TO_REGION_TABLE[key]
}

/**
 * Returns all raw lower-case muscle names from the mapping table that map to the given region.
 */
fun rawNamesFor(region: MuscleRegion): List<String> {
    return MUSCLE_TO_REGION_TABLE.filterValues { it == region }.keys.toList().sorted()
}

data class MuscleRegionsResult(
    val primary: Set<MuscleRegion>,
    val secondary: Set<MuscleRegion>
)

/**
 * Resolves primary and secondary regions. Any region that is primary stays primary and is removed from secondary.
 */
fun regionsOf(primary: List<String>, secondary: List<String>): MuscleRegionsResult {
    val primaryRegions = primary.mapNotNull { normalizeMuscleToRegion(it) }.toSet()
    val secondaryRegions = secondary.mapNotNull { normalizeMuscleToRegion(it) }.toSet() - primaryRegions
    return MuscleRegionsResult(primary = primaryRegions, secondary = secondaryRegions)
}
