package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion

enum class MuscleRegionFacing {
    FRONT,
    BACK,
    EITHER
}

/**
 * Pure camera facing rule for exercise 3D views.
 * Faces BACK (π rad) when primary regions are strictly more BACK than FRONT; otherwise FRONT (0 rad).
 */
object Muscle3dFacingRule {
    const val FRONT_YAW_RAD: Double = 0.0
    const val BACK_YAW_RAD: Double = Math.PI

    fun facingOf(region: MuscleRegion): MuscleRegionFacing = when (region) {
        MuscleRegion.CHEST,
        MuscleRegion.ABS,
        MuscleRegion.OBLIQUES,
        MuscleRegion.BICEPS,
        MuscleRegion.QUADRICEPS,
        MuscleRegion.ADDUCTORS,
        MuscleRegion.TIBIALIS,
        MuscleRegion.NECK,
        MuscleRegion.HIP_FLEXORS -> MuscleRegionFacing.FRONT

        MuscleRegion.TRAPEZIUS,
        MuscleRegion.UPPER_BACK,
        MuscleRegion.LOWER_BACK,
        MuscleRegion.TRICEPS,
        MuscleRegion.GLUTEAL,
        MuscleRegion.HAMSTRING,
        MuscleRegion.CALVES -> MuscleRegionFacing.BACK

        MuscleRegion.DELTOIDS,
        MuscleRegion.FOREARM -> MuscleRegionFacing.EITHER
    }

    fun initialYawRad(primaryRegions: Set<MuscleRegion>): Double {
        if (primaryRegions.isEmpty()) return FRONT_YAW_RAD
        var frontCount = 0
        var backCount = 0
        for (region in primaryRegions) {
            when (facingOf(region)) {
                MuscleRegionFacing.FRONT -> frontCount++
                MuscleRegionFacing.BACK -> backCount++
                MuscleRegionFacing.EITHER -> Unit
            }
        }
        return if (backCount > frontCount) BACK_YAW_RAD else FRONT_YAW_RAD
    }
}
