package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion

/**
 * Single data-driven rule describing when one or more superficial covering regions should be
 * peeled back to reveal an underlying targeted region in 3D views.
 */
data class Muscle3dPeelRule(
    val targetRegion: MuscleRegion,
    val coveringRegions: Set<MuscleRegion>
)

/**
 * Pure layer-peeling resolver shared by Workouts 3D and Exercise Detail 3D.
 */
object Muscle3dLayerPeeling {

    /**
     * Active data-driven peeling table:
     * - ABS -> peels OBLIQUES
     * - HIP_FLEXORS -> peels ABS and OBLIQUES
     */
    val DEFAULT_RULES: List<Muscle3dPeelRule> = listOf(
        Muscle3dPeelRule(
            targetRegion = MuscleRegion.ABS,
            coveringRegions = setOf(MuscleRegion.OBLIQUES)
        ),
        Muscle3dPeelRule(
            targetRegion = MuscleRegion.HIP_FLEXORS,
            coveringRegions = setOf(MuscleRegion.ABS, MuscleRegion.OBLIQUES)
        )
    )

    /**
     * Returns all covering regions that should be auto-peeled for the given targeted regions.
     * Each covering region in a triggered rule is peeled only when its [Muscle3dPeelRule.targetRegion]
     * is targeted (primary or secondary) and the covering region itself is NOT targeted.
     */
    fun autoPeeledRegions(
        primaryRegions: Set<MuscleRegion>,
        secondaryRegions: Set<MuscleRegion> = emptySet(),
        rules: List<Muscle3dPeelRule> = DEFAULT_RULES
    ): Set<MuscleRegion> {
        val targeted = primaryRegions + secondaryRegions
        if (targeted.isEmpty()) return emptySet()
        val peeled = LinkedHashSet<MuscleRegion>()
        for (rule in rules) {
            if (rule.targetRegion in targeted) {
                for (cover in rule.coveringRegions) {
                    if (cover !in targeted) {
                        peeled.add(cover)
                    }
                }
            }
        }
        return peeled
    }
}
