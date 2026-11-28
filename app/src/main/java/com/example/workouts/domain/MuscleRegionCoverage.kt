package com.example.workouts.domain

/**
 * Pure input tuple representing one row from `exercise_muscles`.
 */
data class ExerciseMuscleEntry(
    val exerciseKey: String,
    val muscle: String,
    val role: String
)

/**
 * Count of distinct exercises targeting [region] as primary vs secondary.
 */
data class MuscleRegionCoverageRow(
    val region: MuscleRegion,
    val primaryCount: Int,
    val secondaryCount: Int
)

/**
 * Complete data-transparency coverage snapshot across all 18 [MuscleRegion] entries.
 */
data class MuscleRegionCoverageReport(
    val totalExercises: Int,
    val exercisesWithoutMuscleData: Int,
    val rows: List<MuscleRegionCoverageRow>,
    val unmappedRawMuscles: Set<String>
)

/**
 * Pure coverage computation delegating strictly to the existing [regionsOf] and
 * [normalizeMuscleToRegion] mappings without modifying them.
 */
object MuscleRegionCoverage {

    fun compute(
        entries: List<ExerciseMuscleEntry>,
        totalExerciseCount: Int? = null
    ): MuscleRegionCoverageReport {
        val byExercise = LinkedHashMap<String, MutableList<ExerciseMuscleEntry>>()
        for (entry in entries) {
            byExercise.getOrPut(entry.exerciseKey) { ArrayList() }.add(entry)
        }

        val primaryCounts = LinkedHashMap<MuscleRegion, Int>(MuscleRegion.entries.size)
        val secondaryCounts = LinkedHashMap<MuscleRegion, Int>(MuscleRegion.entries.size)
        for (region in MuscleRegion.entries) {
            primaryCounts[region] = 0
            secondaryCounts[region] = 0
        }

        val unmappedRaw = LinkedHashSet<String>()
        var exercisesWithAnyMuscle = 0

        for ((_, muscleRows) in byExercise) {
            val primaryRaw = ArrayList<String>()
            val secondaryRaw = ArrayList<String>()
            var hasNonBlankMuscle = false

            for (row in muscleRows) {
                val trimmed = row.muscle.trim()
                if (trimmed.isEmpty()) continue
                hasNonBlankMuscle = true
                if (normalizeMuscleToRegion(trimmed) == null) {
                    unmappedRaw.add(trimmed.lowercase())
                }
                when {
                    row.role.equals("PRIMARY", ignoreCase = true) -> primaryRaw.add(trimmed)
                    row.role.equals("SECONDARY", ignoreCase = true) -> secondaryRaw.add(trimmed)
                }
            }

            if (hasNonBlankMuscle) {
                exercisesWithAnyMuscle++
            }

            val resolved = regionsOf(primary = primaryRaw, secondary = secondaryRaw)
            for (region in resolved.primary) {
                primaryCounts[region] = (primaryCounts[region] ?: 0) + 1
            }
            for (region in resolved.secondary) {
                secondaryCounts[region] = (secondaryCounts[region] ?: 0) + 1
            }
        }

        val resolvedTotal = maxOf(totalExerciseCount ?: byExercise.size, byExercise.size)
        val withoutMuscleData = (resolvedTotal - exercisesWithAnyMuscle).coerceAtLeast(0)

        val rows = MuscleRegion.entries.map { region ->
            MuscleRegionCoverageRow(
                region = region,
                primaryCount = primaryCounts[region] ?: 0,
                secondaryCount = secondaryCounts[region] ?: 0
            )
        }

        return MuscleRegionCoverageReport(
            totalExercises = resolvedTotal,
            exercisesWithoutMuscleData = withoutMuscleData,
            rows = rows,
            unmappedRawMuscles = unmappedRaw.sorted().toSet()
        )
    }

    fun formatLogTable(report: MuscleRegionCoverageReport): String {
        val sb = StringBuilder()
        sb.appendLine(
            "MuscleRegion coverage (total=${report.totalExercises}, noMuscleData=${report.exercisesWithoutMuscleData})"
        )
        for (row in report.rows) {
            sb.appendLine("  ${row.region.name}: primary=${row.primaryCount}, secondary=${row.secondaryCount}")
        }
        if (report.unmappedRawMuscles.isNotEmpty()) {
            sb.appendLine("  unmappedRaw=${report.unmappedRawMuscles.joinToString(", ")}")
        }
        return sb.toString().trimEnd()
    }
}
