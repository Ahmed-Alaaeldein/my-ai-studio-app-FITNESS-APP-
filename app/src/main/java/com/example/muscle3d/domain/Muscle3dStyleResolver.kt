package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.regionsOf

/**
 * Visual highlight tier for each mesh in styled 3D muscle views.
 * Precedence in exercise/filter views: [SELECTED] > [PRIMARY] > [SECONDARY] > [NEUTRAL].
 * Weekly volume views assign [VOLUME_BAND_1]..[VOLUME_BAND_4] for active bands and [NEUTRAL] for 0 sets.
 */
enum class Muscle3dMeshStyle {
    NEUTRAL,
    SECONDARY,
    PRIMARY,
    SELECTED,
    VOLUME_BAND_1,
    VOLUME_BAND_2,
    VOLUME_BAND_3,
    VOLUME_BAND_4,
    VOLUME_BAND_1_SELECTED,
    VOLUME_BAND_2_SELECTED,
    VOLUME_BAND_3_SELECTED,
    VOLUME_BAND_4_SELECTED
}

/**
 * Pure, Filament-free style resolver mapping glTF mesh nodes to [Muscle3dMeshStyle].
 * Delegates raw exercise muscle string normalization to the single existing [regionsOf] table.
 */
object Muscle3dStyleResolver {

    fun resolveMeshStyle(
        meshName: String,
        meshMap: Muscle3dMeshMap,
        primaryRegions: Set<MuscleRegion> = emptySet(),
        secondaryRegions: Set<MuscleRegion> = emptySet(),
        selectedRegions: Set<MuscleRegion> = emptySet()
    ): Muscle3dMeshStyle {
        val region = meshMap.regionOf(meshName) ?: return Muscle3dMeshStyle.NEUTRAL
        return when {
            region in selectedRegions -> Muscle3dMeshStyle.SELECTED
            region in primaryRegions -> Muscle3dMeshStyle.PRIMARY
            region in secondaryRegions -> Muscle3dMeshStyle.SECONDARY
            else -> Muscle3dMeshStyle.NEUTRAL
        }
    }

    fun resolveNodeStyles(
        meshes: List<GlbMeshNode>,
        meshMap: Muscle3dMeshMap,
        primaryRegions: Set<MuscleRegion> = emptySet(),
        secondaryRegions: Set<MuscleRegion> = emptySet(),
        selectedRegions: Set<MuscleRegion> = emptySet()
    ): Map<Int, Muscle3dMeshStyle> {
        val result = LinkedHashMap<Int, Muscle3dMeshStyle>(meshes.size)
        for (mesh in meshes) {
            result[mesh.nodeIndex] = resolveMeshStyle(
                meshName = mesh.rawName,
                meshMap = meshMap,
                primaryRegions = primaryRegions,
                secondaryRegions = secondaryRegions,
                selectedRegions = selectedRegions
            )
        }
        return result
    }

    fun resolveForExerciseMuscles(
        meshes: List<GlbMeshNode>,
        meshMap: Muscle3dMeshMap,
        primaryMuscles: List<String>,
        secondaryMuscles: List<String>,
        selectedRegions: Set<MuscleRegion> = emptySet()
    ): Map<Int, Muscle3dMeshStyle> {
        val resolvedRegions = regionsOf(primary = primaryMuscles, secondary = secondaryMuscles)
        return resolveNodeStyles(
            meshes = meshes,
            meshMap = meshMap,
            primaryRegions = resolvedRegions.primary,
            secondaryRegions = resolvedRegions.secondary,
            selectedRegions = selectedRegions
        )
    }

    /**
     * Maps each glTF mesh node to a per-region [Muscle3dMeshStyle] (e.g. weekly volume bands).
     * Unmapped meshes and regions absent from [regionStyles] remain [Muscle3dMeshStyle.NEUTRAL].
     */
    fun resolveForRegionStyles(
        meshes: List<GlbMeshNode>,
        meshMap: Muscle3dMeshMap,
        regionStyles: Map<MuscleRegion, Muscle3dMeshStyle>,
        selectedRegions: Set<MuscleRegion> = emptySet()
    ): Map<Int, Muscle3dMeshStyle> {
        val result = LinkedHashMap<Int, Muscle3dMeshStyle>(meshes.size)
        for (mesh in meshes) {
            val region = meshMap.regionOf(mesh.rawName)
            result[mesh.nodeIndex] = when {
                region == null -> Muscle3dMeshStyle.NEUTRAL
                region in selectedRegions -> when (regionStyles[region]) {
                    Muscle3dMeshStyle.VOLUME_BAND_1 -> Muscle3dMeshStyle.VOLUME_BAND_1_SELECTED
                    Muscle3dMeshStyle.VOLUME_BAND_2 -> Muscle3dMeshStyle.VOLUME_BAND_2_SELECTED
                    Muscle3dMeshStyle.VOLUME_BAND_3 -> Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED
                    Muscle3dMeshStyle.VOLUME_BAND_4 -> Muscle3dMeshStyle.VOLUME_BAND_4_SELECTED
                    else -> Muscle3dMeshStyle.SELECTED
                }
                else -> regionStyles[region] ?: Muscle3dMeshStyle.NEUTRAL
            }
        }
        return result
    }

    /**
     * Maps each glTF mesh node by exact mesh name (with optional bilateral stem matching via
     * [SubmuscleMap.matchesMeshInSet]) to [Muscle3dMeshStyle]. Precedence:
     * [SELECTED] > [PRIMARY] > [SECONDARY] > [NEUTRAL].
     */
    fun resolveForExactMeshes(
        meshes: List<GlbMeshNode>,
        primaryMeshes: Set<String> = emptySet(),
        secondaryMeshes: Set<String> = emptySet(),
        selectedMeshes: Set<String> = emptySet(),
        submuscleMap: SubmuscleMap? = null
    ): Map<Int, Muscle3dMeshStyle> {
        val result = LinkedHashMap<Int, Muscle3dMeshStyle>(meshes.size)
        for (mesh in meshes) {
            val inSelected = if (submuscleMap != null) {
                submuscleMap.matchesMeshInSet(mesh.rawName, selectedMeshes)
            } else {
                mesh.rawName in selectedMeshes
            }
            val inPrimary = if (submuscleMap != null) {
                submuscleMap.matchesMeshInSet(mesh.rawName, primaryMeshes)
            } else {
                mesh.rawName in primaryMeshes
            }
            val inSecondary = if (submuscleMap != null) {
                submuscleMap.matchesMeshInSet(mesh.rawName, secondaryMeshes)
            } else {
                mesh.rawName in secondaryMeshes
            }
            result[mesh.nodeIndex] = when {
                inSelected -> Muscle3dMeshStyle.SELECTED
                inPrimary -> Muscle3dMeshStyle.PRIMARY
                inSecondary -> Muscle3dMeshStyle.SECONDARY
                else -> Muscle3dMeshStyle.NEUTRAL
            }
        }
        return result
    }
}
