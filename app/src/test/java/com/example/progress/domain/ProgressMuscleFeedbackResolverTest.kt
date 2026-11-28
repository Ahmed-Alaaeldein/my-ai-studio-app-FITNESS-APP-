package com.example.progress.domain

import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.domain.Muscle3dStyleResolver
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE
import com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.bodymap.computeMuscle3dStylePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for Phase 14B 3D volume-band tap feedback resolution and H7 emissive boost invariants.
 */
class ProgressMuscleFeedbackResolverTest {

    private val meshToRegion = mapOf(
        "pectoralis_l" to MuscleRegion.CHEST,
        "pectoralis_r" to MuscleRegion.CHEST,
        "biceps_l" to MuscleRegion.BICEPS,
        "triceps_l" to MuscleRegion.TRICEPS,
        "quads_l" to MuscleRegion.QUADRICEPS,
        "calves_l" to MuscleRegion.CALVES
    )

    private val meshMap = Muscle3dMeshMap(
        version = 1,
        model = "test.glb",
        source = "test",
        note = "phase 14B unit test",
        regionToMeshes = meshToRegion.entries.groupBy({ it.value }, { it.key }),
        meshToRegion = meshToRegion,
        unmappedNames = listOf("sternum_bone")
    )

    private val meshes = listOf(
        GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "pectoralis_l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "pectoralis_r", triangleCount = 100),
        GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "biceps_l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 3, meshIndex = 3, rawName = "triceps_l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 4, meshIndex = 4, rawName = "quads_l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 5, meshIndex = 5, rawName = "calves_l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 6, meshIndex = 6, rawName = "sternum_bone", triangleCount = 50)
    )

    private val regionStyles = mapOf(
        MuscleRegion.CALVES to Muscle3dMeshStyle.VOLUME_BAND_1,
        MuscleRegion.BICEPS to Muscle3dMeshStyle.VOLUME_BAND_2,
        MuscleRegion.CHEST to Muscle3dMeshStyle.VOLUME_BAND_3,
        MuscleRegion.QUADRICEPS to Muscle3dMeshStyle.VOLUME_BAND_4,
        MuscleRegion.TRICEPS to Muscle3dMeshStyle.NEUTRAL
    )

    @Test
    fun emptySelectionPreservesAllBaseBandsAndNeutral() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = emptySet()
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, resolved[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, resolved[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2, resolved[2])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[3])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, resolved[4])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_1, resolved[5])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[6])
    }

    @Test
    fun selectingBand1RegionProducesBand1Selected() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.CALVES)
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_1_SELECTED, resolved[5])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, resolved[0])
    }

    @Test
    fun selectingBand2RegionProducesBand2Selected() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.BICEPS)
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2_SELECTED, resolved[2])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, resolved[0])
    }

    @Test
    fun selectingBand3RegionProducesBand3SelectedBilaterally() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.CHEST)
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED, resolved[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED, resolved[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, resolved[4])
    }

    @Test
    fun selectingBand4RegionProducesBand4Selected() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.QUADRICEPS)
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4_SELECTED, resolved[4])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_1, resolved[5])
    }

    @Test
    fun selectingZeroSetNeutralRegionFallsBackToSelected() {
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.TRICEPS)
        )
        assertEquals(Muscle3dMeshStyle.SELECTED, resolved[3])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[6])
    }

    @Test
    fun selectingAbsentRegionFromMapFallsBackToSelected() {
        val sparseMap = regionStyles - MuscleRegion.TRICEPS
        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = sparseMap,
            selectedRegions = setOf(MuscleRegion.TRICEPS)
        )
        assertEquals(Muscle3dMeshStyle.SELECTED, resolved[3])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[6])
    }

    @Test
    fun clearingSelectionRestoresBaseStyles() {
        val selected = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = setOf(MuscleRegion.CHEST)
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED, selected[0])

        val cleared = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = emptySet()
        )
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, cleared[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, cleared[1])
    }

    @Test
    fun h7SingleBoostConstantStrictlyIncreasesAndStaysAscendingAcrossBands() {
        assertEquals(0.20f, MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST, 1e-6f)

        val pairs = listOf(
            MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE to MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE,
            MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE to MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE,
            MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE to MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE,
            MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE to MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE
        )
        for ((index, pair) in pairs.withIndex()) {
            val (base, selected) = pair
            assertTrue("Band ${index + 1}: base ($base) must be < selected ($selected)", base < selected)
            assertEquals(
                base + MUSCLE_3D_VOLUME_BAND_SELECTED_EMISSIVE_BOOST,
                selected,
                1e-6f
            )
        }

        assertTrue(MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE < MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE)
        assertTrue(MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE < MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE)
        assertTrue(MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE < MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE)

        for (isDark in listOf(false, true)) {
            val palette = computeMuscle3dStylePalette(isDark = isDark)
            assertEquals(MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE, palette.volumeBand1SelectedEmissiveScale, 1e-6f)
            assertEquals(MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE, palette.volumeBand2SelectedEmissiveScale, 1e-6f)
            assertEquals(MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE, palette.volumeBand3SelectedEmissiveScale, 1e-6f)
            assertEquals(MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE, palette.volumeBand4SelectedEmissiveScale, 1e-6f)
        }
    }
}
