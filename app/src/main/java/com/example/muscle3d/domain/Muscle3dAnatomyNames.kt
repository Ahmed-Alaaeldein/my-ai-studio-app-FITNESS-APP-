package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion

const val ANATOMY_GROUP_INITIAL_CAP: Int = 8

/**
 * Anatomical muscles belonging to a [MuscleRegion] group shown in Exercise Detail.
 * Represents the anatomy of the muscle group itself, NOT per-exercise head activation.
 */
data class MuscleRegionAnatomyGroup(
    val region: MuscleRegion,
    val isPrimary: Boolean,
    val names: List<String>
)

/**
 * Pure formatter and de-duplicator turning raw glTF node names from `muscle3d_mesh_map.json`
 * into clean, human-readable anatomical muscle names.
 */
object Muscle3dAnatomyNames {

    private val SIDE_SUFFIX_REGEX = Regex("\\.[lr]$", RegexOption.IGNORE_CASE)
    private val TENDON_HYPHEN_REGEX = Regex("-tendon\\b", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun formatAnatomicalName(rawMeshName: String): String {
        var cleaned = rawMeshName.trim()
        if (cleaned.isEmpty()) return ""
        cleaned = SIDE_SUFFIX_REGEX.replace(cleaned, "").trim()
        if (cleaned.startsWith("(") && cleaned.endsWith(")") && cleaned.length >= 2) {
            cleaned = cleaned.substring(1, cleaned.length - 1).trim()
        }
        cleaned = TENDON_HYPHEN_REGEX.replace(cleaned, " tendon")
        cleaned = MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
        return cleaned
    }

    fun anatomicalNamesForRegion(
        region: MuscleRegion,
        meshMap: Muscle3dMeshMap
    ): List<String> {
        val rawNames = meshMap.meshesOf(region)
        if (rawNames.isEmpty()) return emptyList()
        val deduped = LinkedHashMap<String, String>(rawNames.size)
        for (raw in rawNames) {
            val formatted = formatAnatomicalName(raw)
            if (formatted.isNotEmpty()) {
                val key = formatted.lowercase()
                if (!deduped.containsKey(key)) {
                    deduped[key] = formatted
                }
            }
        }
        return deduped.values.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    fun buildAnatomyGroups(
        primaryRegions: Set<MuscleRegion>,
        secondaryRegions: Set<MuscleRegion>,
        meshMap: Muscle3dMeshMap
    ): List<MuscleRegionAnatomyGroup> {
        val groups = ArrayList<MuscleRegionAnatomyGroup>()
        for (region in MuscleRegion.entries) {
            if (region in primaryRegions) {
                val names = anatomicalNamesForRegion(region, meshMap)
                if (names.isNotEmpty()) {
                    groups.add(MuscleRegionAnatomyGroup(region = region, isPrimary = true, names = names))
                }
            }
        }
        for (region in MuscleRegion.entries) {
            if (region in secondaryRegions && region !in primaryRegions) {
                val names = anatomicalNamesForRegion(region, meshMap)
                if (names.isNotEmpty()) {
                    groups.add(MuscleRegionAnatomyGroup(region = region, isPrimary = false, names = names))
                }
            }
        }
        return groups
    }
}
