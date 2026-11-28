package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Muscle3dStyleAndFacingTest {

    private val sampleMap = Muscle3dMeshMap(
        version = 1,
        model = "muscles_male.glb",
        source = "test",
        note = "",
        regionToMeshes = mapOf(
            MuscleRegion.CHEST to listOf("Pectoralis major.l"),
            MuscleRegion.BICEPS to listOf("Long head of biceps brachii.l"),
            MuscleRegion.TRICEPS to listOf("Long head of triceps brachii.r"),
            MuscleRegion.UPPER_BACK to listOf("Latissimus dorsi.l"),
            MuscleRegion.TRAPEZIUS to listOf("Trapezius.l"),
            MuscleRegion.LOWER_BACK to listOf("Erector spinae.l"),
            MuscleRegion.DELTOIDS to listOf("Deltoid.l"),
            MuscleRegion.FOREARM to listOf("Brachioradialis.l"),
            MuscleRegion.ABS to listOf("Rectus abdominis.l"),
            MuscleRegion.OBLIQUES to listOf("External oblique.l"),
            MuscleRegion.GLUTEAL to listOf("Gluteus maximus.l"),
            MuscleRegion.QUADRICEPS to listOf("Rectus femoris.l"),
            MuscleRegion.HAMSTRING to listOf("Biceps femoris.l"),
            MuscleRegion.ADDUCTORS to listOf("Adductor longus.l"),
            MuscleRegion.CALVES to listOf("Gastrocnemius.l"),
            MuscleRegion.TIBIALIS to listOf("Tibialis anterior.l"),
            MuscleRegion.NECK to listOf("Sternocleidomastoid.l"),
            MuscleRegion.HIP_FLEXORS to listOf("Iliacus muscle.l")
        ),
        meshToRegion = mapOf(
            "Pectoralis major.l" to MuscleRegion.CHEST,
            "Long head of biceps brachii.l" to MuscleRegion.BICEPS,
            "Long head of triceps brachii.r" to MuscleRegion.TRICEPS,
            "Latissimus dorsi.l" to MuscleRegion.UPPER_BACK,
            "Trapezius.l" to MuscleRegion.TRAPEZIUS,
            "Erector spinae.l" to MuscleRegion.LOWER_BACK,
            "Deltoid.l" to MuscleRegion.DELTOIDS,
            "Brachioradialis.l" to MuscleRegion.FOREARM,
            "Rectus abdominis.l" to MuscleRegion.ABS,
            "External oblique.l" to MuscleRegion.OBLIQUES,
            "Gluteus maximus.l" to MuscleRegion.GLUTEAL,
            "Rectus femoris.l" to MuscleRegion.QUADRICEPS,
            "Biceps femoris.l" to MuscleRegion.HAMSTRING,
            "Adductor longus.l" to MuscleRegion.ADDUCTORS,
            "Gastrocnemius.l" to MuscleRegion.CALVES,
            "Tibialis anterior.l" to MuscleRegion.TIBIALIS,
            "Sternocleidomastoid.l" to MuscleRegion.NECK,
            "Iliacus muscle.l" to MuscleRegion.HIP_FLEXORS
        ),
        unmappedNames = listOf("Masseter.l", "Temporalis.r")
    )

    @Test
    fun `Check B - style precedence is SELECTED over PRIMARY over SECONDARY over NEUTRAL`() {
        val allIn = setOf(MuscleRegion.CHEST)

        // SELECTED beats PRIMARY and SECONDARY
        assertEquals(
            Muscle3dMeshStyle.SELECTED,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Pectoralis major.l",
                meshMap = sampleMap,
                primaryRegions = allIn,
                secondaryRegions = allIn,
                selectedRegions = allIn
            )
        )

        // PRIMARY beats SECONDARY
        assertEquals(
            Muscle3dMeshStyle.PRIMARY,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Pectoralis major.l",
                meshMap = sampleMap,
                primaryRegions = allIn,
                secondaryRegions = allIn,
                selectedRegions = emptySet()
            )
        )

        // SECONDARY beats NEUTRAL
        assertEquals(
            Muscle3dMeshStyle.SECONDARY,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Pectoralis major.l",
                meshMap = sampleMap,
                primaryRegions = emptySet(),
                secondaryRegions = allIn,
                selectedRegions = emptySet()
            )
        )

        // Default is NEUTRAL
        assertEquals(
            Muscle3dMeshStyle.NEUTRAL,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Pectoralis major.l",
                meshMap = sampleMap
            )
        )
    }

    @Test
    fun `Check B - unmapped meshes always stay NEUTRAL regardless of active regions`() {
        val allRegions = MuscleRegion.entries.toSet()
        assertEquals(
            Muscle3dMeshStyle.NEUTRAL,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Masseter.l",
                meshMap = sampleMap,
                primaryRegions = allRegions,
                secondaryRegions = allRegions,
                selectedRegions = allRegions
            )
        )
        assertEquals(
            Muscle3dMeshStyle.NEUTRAL,
            Muscle3dStyleResolver.resolveMeshStyle(
                meshName = "Unknown mesh.r",
                meshMap = sampleMap,
                primaryRegions = allRegions,
                secondaryRegions = allRegions,
                selectedRegions = allRegions
            )
        )
    }

    @Test
    fun `Check B - resolveForExerciseMuscles normalizes raw exercise strings via existing regionsOf table`() {
        val nodes = listOf(
            GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Latissimus dorsi.l", triangleCount = 10),
            GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "Long head of biceps brachii.l", triangleCount = 10),
            GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "Pectoralis major.l", triangleCount = 10),
            GlbMeshNode(nodeIndex = 3, meshIndex = 3, rawName = "Masseter.l", triangleCount = 10)
        )

        // Pull-up: primary "lats", secondary "biceps"
        val styles = Muscle3dStyleResolver.resolveForExerciseMuscles(
            meshes = nodes,
            meshMap = sampleMap,
            primaryMuscles = listOf("lats", "middle back"),
            secondaryMuscles = listOf("biceps")
        )

        assertEquals(Muscle3dMeshStyle.PRIMARY, styles[0])
        assertEquals(Muscle3dMeshStyle.SECONDARY, styles[1])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, styles[2])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, styles[3])
    }

    @Test
    fun `Check B - facingOf classifies all 18 regions accurately`() {
        val frontRegions = setOf(
            MuscleRegion.CHEST,
            MuscleRegion.ABS,
            MuscleRegion.OBLIQUES,
            MuscleRegion.BICEPS,
            MuscleRegion.QUADRICEPS,
            MuscleRegion.ADDUCTORS,
            MuscleRegion.TIBIALIS,
            MuscleRegion.NECK,
            MuscleRegion.HIP_FLEXORS
        )
        val backRegions = setOf(
            MuscleRegion.TRAPEZIUS,
            MuscleRegion.UPPER_BACK,
            MuscleRegion.LOWER_BACK,
            MuscleRegion.TRICEPS,
            MuscleRegion.GLUTEAL,
            MuscleRegion.HAMSTRING,
            MuscleRegion.CALVES
        )
        val eitherRegions = setOf(
            MuscleRegion.DELTOIDS,
            MuscleRegion.FOREARM
        )

        assertEquals(18, frontRegions.size + backRegions.size + eitherRegions.size)
        frontRegions.forEach { assertEquals(MuscleRegionFacing.FRONT, Muscle3dFacingRule.facingOf(it)) }
        backRegions.forEach { assertEquals(MuscleRegionFacing.BACK, Muscle3dFacingRule.facingOf(it)) }
        eitherRegions.forEach { assertEquals(MuscleRegionFacing.EITHER, Muscle3dFacingRule.facingOf(it)) }
    }

    @Test
    fun `Check B - initialYawRad faces BACK only when strictly more primary BACK than FRONT`() {
        // Front exercises -> FRONT (0.0)
        assertEquals(0.0, Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.CHEST)), 1e-9)
        assertEquals(0.0, Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.QUADRICEPS)), 1e-9)
        assertEquals(0.0, Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.BICEPS, MuscleRegion.ABS)), 1e-9)
        assertEquals(0.0, Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.HIP_FLEXORS)), 1e-9)

        // Back exercises -> BACK (π)
        assertEquals(Math.PI, Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.UPPER_BACK)), 1e-9)
        assertEquals(
            Math.PI,
            Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.GLUTEAL, MuscleRegion.HAMSTRING, MuscleRegion.LOWER_BACK)),
            1e-9
        )
        assertEquals(
            Math.PI,
            Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.CHEST, MuscleRegion.UPPER_BACK, MuscleRegion.TRAPEZIUS)),
            1e-9
        )

        // Ties -> FRONT (0.0)
        assertEquals(
            0.0,
            Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.CHEST, MuscleRegion.UPPER_BACK)),
            1e-9
        )

        // EITHER-only -> FRONT (0.0)
        assertEquals(
            0.0,
            Muscle3dFacingRule.initialYawRad(setOf(MuscleRegion.DELTOIDS, MuscleRegion.FOREARM)),
            1e-9
        )

        // Empty -> FRONT (0.0)
        assertEquals(0.0, Muscle3dFacingRule.initialYawRad(emptySet()), 1e-9)
    }

    @Test
    fun `Check B Condition 5 - session coordinator destroys stale session before activating new one and never throws`() {
        val coordinator = Muscle3dSessionCoordinator()
        val events = mutableListOf<String>()

        val session1 = Managed3dSession { events.add("destroy_1") }
        val session2 = Managed3dSession { events.add("destroy_2") }
        val throwingStale = Managed3dSession {
            events.add("destroy_throwing")
            throw IllegalStateException("simulated native teardown failure")
        }
        val session3 = Managed3dSession { events.add("destroy_3") }

        coordinator.activate(session1)
        assertTrue(coordinator.hasActiveSession())
        assertSame(session1, coordinator.activeSessionOrNull())

        // Activating session2 while session1 is still registered destroys session1 first
        coordinator.activate(session2)
        assertEquals(listOf("destroy_1"), events)
        assertSame(session2, coordinator.activeSessionOrNull())

        // Deactivating stale session1 does not clear session2
        coordinator.deactivate(session1)
        assertSame(session2, coordinator.activeSessionOrNull())

        // Throwing stale session never propagates exception
        coordinator.activate(throwingStale)
        assertEquals(listOf("destroy_1", "destroy_2"), events)
        coordinator.activate(session3)
        assertEquals(listOf("destroy_1", "destroy_2", "destroy_throwing"), events)
        assertSame(session3, coordinator.activeSessionOrNull())

        coordinator.deactivate(session3)
        assertFalse(coordinator.hasActiveSession())
        assertNull(coordinator.activeSessionOrNull())
    }
}
