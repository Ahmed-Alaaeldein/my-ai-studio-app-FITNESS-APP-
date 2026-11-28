package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion

enum class SubmuscleMeshSortMode {
    BY_REGION,
    EXERCISES_DESC,
    NAME_ASC,
    UNMAPPED_FIRST
}

data class SubmusclePackCount(
    val pack: String,
    val primaryCount: Int,
    val secondaryCount: Int
)

data class SubmuscleGroupCoverageRow(
    val group: SubmuscleGroup,
    val packCounts: List<SubmusclePackCount>
)

data class SubmuscleConfidenceCounts(
    val high: Int,
    val medium: Int,
    val low: Int
)

data class SubmuscleMeshCoverageRow(
    val meshName: String,
    val region: MuscleRegion?,
    val groupIds: List<String>,
    val groupLabels: List<String>,
    val primaryExerciseCount: Int,
    val secondaryExerciseCount: Int
) {
    val inDetailedMap: Boolean
        get() = groupIds.isNotEmpty()

    val totalExerciseCount: Int
        get() = primaryExerciseCount + secondaryExerciseCount
}

data class SubmuscleMeshRegionSection(
    val regionKey: String,
    val region: MuscleRegion?,
    val mappedCount: Int,
    val totalCount: Int,
    val rows: List<SubmuscleMeshCoverageRow>
)

data class OrganizedSubmuscleMeshCoverage(
    val regionSections: List<SubmuscleMeshRegionSection>,
    val flatRows: List<SubmuscleMeshCoverageRow>
)

data class SubmuscleLabCoverageReport(
    val scope: String,
    val mapTotalExercises: Int,
    val unmatchedKeysCount: Int,
    val unmatchedKeysPreview: List<String>,
    val confidenceCounts: SubmuscleConfidenceCounts,
    val rows: List<SubmuscleGroupCoverageRow>,
    val mappedMeshCount: Int = 0,
    val totalMeshCount: Int = 0,
    val meshRows: List<SubmuscleMeshCoverageRow> = emptyList()
)

object SubmuscleLabCoverage {

    const val UNMATCHED_PREVIEW_LIMIT = 10
    const val UNASSIGNED_REGION_KEY = "UNASSIGNED"

    private val preferredPackOrder = listOf("PHOTOSET", "GIFSET")

    fun regionKeyOf(region: MuscleRegion?): String = region?.name ?: UNASSIGNED_REGION_KEY

    fun compute(
        submuscleMap: SubmuscleMap,
        importedExerciseKeys: Set<String>,
        allMeshNames: List<String> = emptyList(),
        meshMap: Muscle3dMeshMap? = null,
        precomputedMeshRows: List<SubmuscleMeshCoverageRow>? = null
    ): SubmuscleLabCoverageReport {
        val discoveredPacks = LinkedHashSet<String>(preferredPackOrder)
        for (exKey in submuscleMap.exercises.keys) {
            val pack = exKey.substringBefore(':', missingDelimiterValue = "")
            if (pack.isNotEmpty()) {
                discoveredPacks.add(pack)
            }
        }
        val orderedPacks = preferredPackOrder.filter { it in discoveredPacks } +
            discoveredPacks.filter { it !in preferredPackOrder }.sorted()

        val primaryByGroupPack = HashMap<Pair<String, String>, Int>()
        val secondaryByGroupPack = HashMap<Pair<String, String>, Int>()
        var highCount = 0
        var mediumCount = 0
        var lowCount = 0
        val unmatchedKeys = ArrayList<String>()

        for ((exKey, mapping) in submuscleMap.exercises) {
            if (exKey !in importedExerciseKeys) {
                unmatchedKeys.add(exKey)
            }
            when (mapping.confidence) {
                SubmuscleConfidence.HIGH -> highCount++
                SubmuscleConfidence.MEDIUM -> mediumCount++
                SubmuscleConfidence.LOW -> lowCount++
            }
            val pack = exKey.substringBefore(':', missingDelimiterValue = "")
            for (groupId in mapping.primaryGroupIds.distinct()) {
                val key = groupId to pack
                primaryByGroupPack[key] = (primaryByGroupPack[key] ?: 0) + 1
            }
            val primarySet = mapping.primaryGroupIds.toSet()
            for (groupId in mapping.secondaryGroupIds.distinct()) {
                if (groupId !in primarySet) {
                    val key = groupId to pack
                    secondaryByGroupPack[key] = (secondaryByGroupPack[key] ?: 0) + 1
                }
            }
        }

        val sortedUnmatched = unmatchedKeys.sorted()
        val rows = submuscleMap.groups.values.map { group ->
            SubmuscleGroupCoverageRow(
                group = group,
                packCounts = orderedPacks.map { pack ->
                    val k = group.id to pack
                    SubmusclePackCount(
                        pack = pack,
                        primaryCount = primaryByGroupPack[k] ?: 0,
                        secondaryCount = secondaryByGroupPack[k] ?: 0
                    )
                }
            )
        }

        val resolvedMeshRows = precomputedMeshRows ?: computeMeshRows(
            submuscleMap = submuscleMap,
            meshMap = meshMap,
            allMeshNames = allMeshNames
        )

        return SubmuscleLabCoverageReport(
            scope = submuscleMap.scope,
            mapTotalExercises = submuscleMap.exercises.size,
            unmatchedKeysCount = sortedUnmatched.size,
            unmatchedKeysPreview = sortedUnmatched.take(UNMATCHED_PREVIEW_LIMIT),
            confidenceCounts = SubmuscleConfidenceCounts(
                high = highCount,
                medium = mediumCount,
                low = lowCount
            ),
            rows = rows,
            mappedMeshCount = resolvedMeshRows.count { it.inDetailedMap },
            totalMeshCount = resolvedMeshRows.size,
            meshRows = resolvedMeshRows
        )
    }

    /**
     * Computes map-only deduplicated exercise counts for each mesh.
     * An exercise that is primary for one of the mesh's groups and secondary for another counts
     * once, as primary. Independent of the imported exercise DB.
     */
    fun computeMeshRows(
        submuscleMap: SubmuscleMap,
        meshMap: Muscle3dMeshMap?,
        allMeshNames: List<String>
    ): List<SubmuscleMeshCoverageRow> {
        if (allMeshNames.isEmpty()) return emptyList()

        val primaryByGroup = HashMap<String, MutableSet<String>>()
        val secondaryByGroup = HashMap<String, MutableSet<String>>()
        for ((exKey, mapping) in submuscleMap.exercises) {
            for (gid in mapping.primaryGroupIds) {
                primaryByGroup.getOrPut(gid) { HashSet() }.add(exKey)
            }
            for (gid in mapping.secondaryGroupIds) {
                secondaryByGroup.getOrPut(gid) { HashSet() }.add(exKey)
            }
        }

        val uniqueMeshes = LinkedHashSet<String>(allMeshNames.size)
        for (raw in allMeshNames) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                uniqueMeshes.add(trimmed)
            }
        }

        val countCache = HashMap<Set<String>, Pair<Int, Int>>()
        return uniqueMeshes.map { meshName ->
            val groupIds = submuscleMap.groupIdsForMesh(meshName)
            val groupLabels = groupIds.mapNotNull { submuscleMap.group(it)?.label }
            val region = meshMap?.regionOf(meshName)
            val (primaryCount, secondaryCount) = if (groupIds.isEmpty()) {
                0 to 0
            } else {
                val groupSet = groupIds.toSet()
                countCache.getOrPut(groupSet) {
                    val primaryKeys = HashSet<String>()
                    for (gid in groupIds) {
                        primaryByGroup[gid]?.let { primaryKeys.addAll(it) }
                    }
                    val secondaryKeys = HashSet<String>()
                    for (gid in groupIds) {
                        secondaryByGroup[gid]?.forEach { exKey ->
                            if (exKey !in primaryKeys) {
                                secondaryKeys.add(exKey)
                            }
                        }
                    }
                    primaryKeys.size to secondaryKeys.size
                }
            }
            SubmuscleMeshCoverageRow(
                meshName = meshName,
                region = region,
                groupIds = groupIds,
                groupLabels = groupLabels,
                primaryExerciseCount = primaryCount,
                secondaryExerciseCount = secondaryCount
            )
        }
    }

    fun organizeMeshCoverage(
        rows: List<SubmuscleMeshCoverageRow>,
        sortMode: SubmuscleMeshSortMode
    ): OrganizedSubmuscleMeshCoverage {
        if (rows.isEmpty()) {
            return OrganizedSubmuscleMeshCoverage(
                regionSections = emptyList(),
                flatRows = emptyList()
            )
        }
        return when (sortMode) {
            SubmuscleMeshSortMode.BY_REGION -> {
                val byRegion = LinkedHashMap<MuscleRegion?, MutableList<SubmuscleMeshCoverageRow>>()
                for (region in MuscleRegion.entries) {
                    byRegion[region] = ArrayList()
                }
                byRegion[null] = ArrayList()
                for (row in rows) {
                    byRegion.getValue(row.region).add(row)
                }
                val sections = byRegion.entries.mapNotNull { (region, list) ->
                    if (list.isEmpty()) {
                        null
                    } else {
                        val sorted = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.meshName })
                        SubmuscleMeshRegionSection(
                            regionKey = regionKeyOf(region),
                            region = region,
                            mappedCount = sorted.count { it.inDetailedMap },
                            totalCount = sorted.size,
                            rows = sorted
                        )
                    }
                }
                OrganizedSubmuscleMeshCoverage(
                    regionSections = sections,
                    flatRows = emptyList()
                )
            }
            SubmuscleMeshSortMode.EXERCISES_DESC -> {
                val sorted = rows.sortedWith(
                    compareByDescending<SubmuscleMeshCoverageRow> { it.totalExerciseCount }
                        .thenByDescending { it.primaryExerciseCount }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.meshName }
                )
                OrganizedSubmuscleMeshCoverage(
                    regionSections = emptyList(),
                    flatRows = sorted
                )
            }
            SubmuscleMeshSortMode.NAME_ASC -> {
                val sorted = rows.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.meshName })
                OrganizedSubmuscleMeshCoverage(
                    regionSections = emptyList(),
                    flatRows = sorted
                )
            }
            SubmuscleMeshSortMode.UNMAPPED_FIRST -> {
                val sorted = rows.sortedWith(
                    compareBy<SubmuscleMeshCoverageRow> { it.inDetailedMap }
                        .thenBy { it.region?.ordinal ?: Int.MAX_VALUE }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.meshName }
                )
                OrganizedSubmuscleMeshCoverage(
                    regionSections = emptyList(),
                    flatRows = sorted
                )
            }
        }
    }
}

