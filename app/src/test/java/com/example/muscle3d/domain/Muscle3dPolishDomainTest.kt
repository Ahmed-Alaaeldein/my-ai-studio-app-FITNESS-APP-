package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Unit tests for Phase 9G pure 3D polish domain modules:
 * - [Muscle3dLayerPeeling] (Check B)
 * - [Muscle3dRegionVisibilityState] (Check C)
 * - [Muscle3dAnatomyNames] (Check D)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Muscle3dPolishDomainTest {

    private fun loadRealAssetMeshMap(): Muscle3dMeshMap {
        val context = RuntimeEnvironment.getApplication()
        val loaded = runBlocking { AssetManagerMeshMapSource(context).readMeshMapJson() }
        assertTrue("Expected real mesh map asset to exist", loaded is Muscle3dMeshMapLoadResult.Found)
        val parsed = Muscle3dMeshMapParser.parse((loaded as Muscle3dMeshMapLoadResult.Found).jsonText)
        assertTrue("Expected real mesh map JSON to parse cleanly", parsed is Muscle3dMeshMapResult.Success)
        return (parsed as Muscle3dMeshMapResult.Success).meshMap
    }

    // -------------------------------------------------------------------------
    // CHECK B: Layer Peeling (pure data-driven table)
    // -------------------------------------------------------------------------

    @Test
    fun `Check B - ABS primary without OBLIQUES auto-peels OBLIQUES`() {
        val peeled = Muscle3dLayerPeeling.autoPeeledRegions(
            primaryRegions = setOf(MuscleRegion.ABS),
            secondaryRegions = emptySet()
        )
        assertEquals(setOf(MuscleRegion.OBLIQUES), peeled)
    }

    @Test
    fun `Check B - ABS secondary without OBLIQUES auto-peels OBLIQUES`() {
        val peeled = Muscle3dLayerPeeling.autoPeeledRegions(
            primaryRegions = setOf(MuscleRegion.CHEST),
            secondaryRegions = setOf(MuscleRegion.ABS)
        )
        assertEquals(setOf(MuscleRegion.OBLIQUES), peeled)
    }

    @Test
    fun `Check B - ABS with OBLIQUES also targeted does not peel OBLIQUES`() {
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.ABS, MuscleRegion.OBLIQUES),
                secondaryRegions = emptySet()
            )
        )
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.ABS),
                secondaryRegions = setOf(MuscleRegion.OBLIQUES)
            )
        )
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.OBLIQUES),
                secondaryRegions = setOf(MuscleRegion.ABS)
            )
        )
    }

    @Test
    fun `Check B - non-ABS targets peel nothing`() {
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = setOf(MuscleRegion.CHEST, MuscleRegion.TRICEPS),
                secondaryRegions = setOf(MuscleRegion.DELTOIDS)
            )
        )
        assertEquals(
            emptySet<MuscleRegion>(),
            Muscle3dLayerPeeling.autoPeeledRegions(
                primaryRegions = emptySet(),
                secondaryRegions = emptySet()
            )
        )
    }

    // -------------------------------------------------------------------------
    // CHECK C: Region-Level Isolate / Hide / Show All
    // -------------------------------------------------------------------------

    @Test
    fun `Check C - region visibility isolate, hide, showAll and composition with peeledRegions`() {
        val regionToMeshes = mapOf(
            MuscleRegion.ABS to listOf("Rectus abdominis.l", "Rectus abdominis.r"),
            MuscleRegion.OBLIQUES to listOf("External oblique.l", "External oblique.r"),
            MuscleRegion.CHEST to listOf("Pectoralis major.l")
        )
        val meshToRegion = buildMap {
            for ((region, names) in regionToMeshes) {
                for (name in names) {
                    put(name, region)
                }
            }
        }
        val meshMap = Muscle3dMeshMap(
            version = 1,
            model = "test.glb",
            source = "test",
            note = "",
            regionToMeshes = regionToMeshes,
            meshToRegion = meshToRegion,
            unmappedNames = listOf("Facial muscle.l")
        )
        val meshes = listOf(
            GlbMeshNode(0, 0, "Rectus abdominis.l", 10),
            GlbMeshNode(1, 1, "Rectus abdominis.r", 10),
            GlbMeshNode(2, 2, "External oblique.l", 10),
            GlbMeshNode(3, 3, "External oblique.r", 10),
            GlbMeshNode(4, 4, "Pectoralis major.l", 10),
            GlbMeshNode(5, 5, "Facial muscle.l", 10)
        )

        val initial = Muscle3dRegionVisibilityState()
        assertFalse(initial.hasOverrides)
        assertEquals(setOf(0, 1, 2, 3, 4, 5), initial.visibleNodeIndices(meshes, meshMap))

        // With auto-peeled OBLIQUES active, nodes 2 and 3 are excluded
        assertEquals(
            setOf(0, 1, 4, 5),
            initial.visibleNodeIndices(meshes, meshMap, peeledRegions = setOf(MuscleRegion.OBLIQUES))
        )

        // Isolate ABS -> only nodes 0 and 1 visible
        val isolatedAbs = initial.toggleIsolate(MuscleRegion.ABS)
        assertTrue(isolatedAbs.isIsolated(MuscleRegion.ABS))
        assertTrue(isolatedAbs.hasOverrides)
        assertEquals(setOf(0, 1), isolatedAbs.visibleNodeIndices(meshes, meshMap))

        // Toggling isolate on same region clears isolation
        val unIsolated = isolatedAbs.toggleIsolate(MuscleRegion.ABS)
        assertNull(unIsolated.isolatedRegion)
        assertEquals(setOf(0, 1, 2, 3, 4, 5), unIsolated.visibleNodeIndices(meshes, meshMap))

        // Hide CHEST + peel OBLIQUES -> excludes 2, 3, 4; keeps ABS (0,1) and unmapped (5)
        val hiddenChest = initial.toggleHide(MuscleRegion.CHEST)
        assertTrue(hiddenChest.isHidden(MuscleRegion.CHEST))
        assertEquals(
            setOf(0, 1, 5),
            hiddenChest.visibleNodeIndices(meshes, meshMap, peeledRegions = setOf(MuscleRegion.OBLIQUES))
        )

        // Hiding the currently isolated region clears isolation and hides it
        val hideIsolated = isolatedAbs.toggleHide(MuscleRegion.ABS)
        assertNull(hideIsolated.isolatedRegion)
        assertTrue(hideIsolated.isHidden(MuscleRegion.ABS))
        assertEquals(setOf(2, 3, 4, 5), hideIsolated.visibleNodeIndices(meshes, meshMap))

        // Show all resets both isolated and hidden overrides
        val reset = hideIsolated.showAll()
        assertFalse(reset.hasOverrides)
        assertEquals(setOf(0, 1, 2, 3, 4, 5), reset.visibleNodeIndices(meshes, meshMap))
    }

    // -------------------------------------------------------------------------
    // CHECK D: Anatomical Muscle Names Formatter & Real Asset Map Verification
    // -------------------------------------------------------------------------

    @Test
    fun `Check D - formatAnatomicalName strips side suffix, outer parens, and tendon hyphens`() {
        assertEquals(
            "Long head of biceps brachii",
            Muscle3dAnatomyNames.formatAnatomicalName("Long head of biceps brachii.l")
        )
        assertEquals(
            "Long head of biceps brachii",
            Muscle3dAnatomyNames.formatAnatomicalName("Long head of biceps brachii.R")
        )
        assertEquals(
            "Brachioradialis tendon",
            Muscle3dAnatomyNames.formatAnatomicalName("(Brachioradialis-tendon).l")
        )
        assertEquals(
            "Rectus femoris tendon",
            Muscle3dAnatomyNames.formatAnatomicalName("Rectus femoris-tendon.r")
        )
        assertEquals("", Muscle3dAnatomyNames.formatAnatomicalName("   "))
    }

    @Test
    fun `Check D - real bundled muscle3d_mesh_map produces non-empty deduped names for all 17 regions`() {
        val meshMap = loadRealAssetMeshMap()

        for (region in MuscleRegion.entries) {
            val names = Muscle3dAnatomyNames.anatomicalNamesForRegion(region, meshMap)
            assertTrue("Expected non-empty anatomical names for $region", names.isNotEmpty())
            assertEquals(
                "Expected de-duplicated names (case-insensitive) for $region",
                names.size,
                names.map { it.lowercase() }.toSet().size
            )
            for (name in names) {
                assertFalse("Side suffix .l should be stripped from '$name'", name.endsWith(".l", ignoreCase = true))
                assertFalse("Side suffix .r should be stripped from '$name'", name.endsWith(".r", ignoreCase = true))
                assertFalse("Outer parens should be stripped from '$name'", name.startsWith("(") && name.endsWith(")"))
                assertFalse("Hyphenated -tendon should be spaced in '$name'", name.contains("-tendon", ignoreCase = true))
            }
        }

        // Verify at least one large region exceeds ANATOMY_GROUP_INITIAL_CAP (8) to exercise Condition 4 cap
        val forearmNames = Muscle3dAnatomyNames.anatomicalNamesForRegion(MuscleRegion.FOREARM, meshMap)
        assertTrue(
            "Expected FOREARM to have > $ANATOMY_GROUP_INITIAL_CAP names, got ${forearmNames.size}",
            forearmNames.size > ANATOMY_GROUP_INITIAL_CAP
        )

        // Verify buildAnatomyGroups puts primary before secondary and never duplicates a region in both
        val groups = Muscle3dAnatomyNames.buildAnatomyGroups(
            primaryRegions = setOf(MuscleRegion.CHEST),
            secondaryRegions = setOf(MuscleRegion.CHEST, MuscleRegion.TRICEPS),
            meshMap = meshMap
        )
        assertEquals(listOf(MuscleRegion.CHEST, MuscleRegion.TRICEPS), groups.map { it.region })
        assertEquals(listOf(true, false), groups.map { it.isPrimary })
    }
}
