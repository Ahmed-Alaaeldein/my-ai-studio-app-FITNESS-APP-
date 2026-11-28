package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion

/**
 * Pure, in-memory (non-persisted) region-level visibility state for Workouts 3D and Exercise
 * Detail 3D views. Maps region-level Isolate / Hide / Show all actions (plus optional auto-peeled
 * regions) to exact glTF `nodeIndex` sets via [Muscle3dMeshMap].
 */
data class Muscle3dRegionVisibilityState(
    val isolatedRegion: MuscleRegion? = null,
    val hiddenRegions: Set<MuscleRegion> = emptySet()
) {
    val hasOverrides: Boolean
        get() = isolatedRegion != null || hiddenRegions.isNotEmpty()

    fun isIsolated(region: MuscleRegion?): Boolean =
        region != null && isolatedRegion == region

    fun isHidden(region: MuscleRegion?): Boolean =
        region != null && region in hiddenRegions

    fun toggleIsolate(region: MuscleRegion): Muscle3dRegionVisibilityState {
        return if (isolatedRegion == region) {
            copy(isolatedRegion = null)
        } else {
            copy(
                isolatedRegion = region,
                hiddenRegions = hiddenRegions - region
            )
        }
    }

    fun toggleHide(region: MuscleRegion): Muscle3dRegionVisibilityState {
        return if (region in hiddenRegions) {
            copy(hiddenRegions = hiddenRegions - region)
        } else {
            copy(
                isolatedRegion = if (isolatedRegion == region) null else isolatedRegion,
                hiddenRegions = hiddenRegions + region
            )
        }
    }

    fun showAll(): Muscle3dRegionVisibilityState = Muscle3dRegionVisibilityState()

    /**
     * Computes the exact set of glTF `nodeIndex` values to render.
     *
     * - When [isolatedRegion] is set, only meshes mapped to that region are visible.
     * - Otherwise, all meshes except those mapped to [hiddenRegions] or [peeledRegions] are visible.
     */
    fun visibleNodeIndices(
        meshes: List<GlbMeshNode>,
        meshMap: Muscle3dMeshMap,
        peeledRegions: Set<MuscleRegion> = emptySet()
    ): Set<Int> {
        val isolated = isolatedRegion
        if (isolated != null) {
            val result = LinkedHashSet<Int>()
            for (mesh in meshes) {
                if (meshMap.regionOf(mesh.rawName) == isolated) {
                    result.add(mesh.nodeIndex)
                }
            }
            return result
        }

        val excluded = if (peeledRegions.isEmpty()) hiddenRegions else (hiddenRegions + peeledRegions)
        val result = LinkedHashSet<Int>(meshes.size)
        if (excluded.isEmpty()) {
            for (mesh in meshes) {
                result.add(mesh.nodeIndex)
            }
            return result
        }
        for (mesh in meshes) {
            val region = meshMap.regionOf(mesh.rawName)
            if (region == null || region !in excluded) {
                result.add(mesh.nodeIndex)
            }
        }
        return result
    }
}
