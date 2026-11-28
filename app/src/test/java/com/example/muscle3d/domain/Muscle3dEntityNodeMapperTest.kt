package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Muscle3dEntityNodeMapperTest {

    private fun mesh(nodeIndex: Int, name: String) = GlbMeshNode(
        nodeIndex = nodeIndex,
        meshIndex = nodeIndex,
        rawName = name,
        triangleCount = 100
    )

    @Test
    fun `Check A - maps shuffled renderable entities to exact glTF nodes by name`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Clavicular head of pectoralis major muscle.l"),
            mesh(2, "Rectus femoris muscle.r"),
            mesh(3, "Long head of triceps brachii.r"),
            mesh(4, "Sternocleidomastoid muscle.l")
        )
        // Deliberately reversed/shuffled entity order relative to glTF nodes[]
        val shuffledEntities = listOf(
            903 to "Long head of triceps brachii.r",
            900 to "Long head of biceps brachii.l",
            904 to "Sternocleidomastoid muscle.l",
            902 to "Rectus femoris muscle.r",
            901 to "Clavicular head of pectoralis major muscle.l"
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(shuffledEntities, meshes)
        assertTrue("Expected Success, got $result", result is Muscle3dEntityMappingResult.Success)
        val success = result as Muscle3dEntityMappingResult.Success

        assertEquals(mapOf(0 to 900, 1 to 901, 2 to 902, 3 to 903, 4 to 904), success.nodeIndexToEntity)
        assertEquals(mapOf(900 to 0, 901 to 1, 902 to 2, 903 to 3, 904 to 4), success.entityToNodeIndex)
        assertEquals(5, success.diagnostics.entityCount)
        assertEquals(5, success.diagnostics.meshCount)
        assertEquals(5, success.diagnostics.matchedCount)
        assertEquals(0, success.diagnostics.namelessEntityCount)
        assertNull(success.diagnostics.firstUnmatchedMeshName)
    }

    @Test
    fun `Check A - fails loudly when an entity name is missing for a parsed mesh`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Rectus femoris muscle.r"),
            mesh(2, "Sternocleidomastoid muscle.l")
        )
        val entities = listOf(
            10 to "Long head of biceps brachii.l",
            11 to "Some other node.r",
            12 to "Sternocleidomastoid muscle.l"
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(entities, meshes)
        assertTrue("Expected Failure, got $result", result is Muscle3dEntityMappingResult.Failure)
        val failure = result as Muscle3dEntityMappingResult.Failure

        assertEquals(
            Muscle3dEntityMappingFailureReason.UnmatchedMeshes(
                missingCount = 1,
                firstUnmatchedMeshName = "Rectus femoris muscle.r"
            ),
            failure.reason
        )
        assertEquals(3, failure.diagnostics.entityCount)
        assertEquals(3, failure.diagnostics.meshCount)
        assertEquals(2, failure.diagnostics.matchedCount)
        assertEquals(0, failure.diagnostics.namelessEntityCount)
        assertEquals("Rectus femoris muscle.r", failure.diagnostics.firstUnmatchedMeshName)
    }

    @Test
    fun `Check A - fails loudly when there are extra unmatched renderable entities`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Rectus femoris muscle.r")
        )
        val entities = listOf(
            10 to "Rectus femoris muscle.r",
            11 to "Long head of biceps brachii.l",
            12 to "Extra unexpected mesh.l"
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(entities, meshes)
        assertTrue("Expected Failure, got $result", result is Muscle3dEntityMappingResult.Failure)
        val failure = result as Muscle3dEntityMappingResult.Failure

        assertEquals(Muscle3dEntityMappingFailureReason.UnmatchedEntities(extraCount = 1), failure.reason)
        assertEquals(3, failure.diagnostics.entityCount)
        assertEquals(2, failure.diagnostics.meshCount)
        assertEquals(2, failure.diagnostics.matchedCount)
        assertEquals(0, failure.diagnostics.namelessEntityCount)
        assertNull(failure.diagnostics.firstUnmatchedMeshName)
    }

    @Test
    fun `Check A - fails loudly when duplicate entity names exist`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Rectus femoris muscle.r")
        )
        val entities = listOf(
            10 to "Long head of biceps brachii.l",
            11 to "Long head of biceps brachii.l"
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(entities, meshes)
        assertTrue("Expected Failure, got $result", result is Muscle3dEntityMappingResult.Failure)
        val failure = result as Muscle3dEntityMappingResult.Failure

        assertEquals(
            Muscle3dEntityMappingFailureReason.DuplicateEntityName("Long head of biceps brachii.l"),
            failure.reason
        )
        assertEquals(2, failure.diagnostics.entityCount)
        assertEquals(2, failure.diagnostics.meshCount)
        assertEquals(1, failure.diagnostics.matchedCount)
        assertEquals(0, failure.diagnostics.namelessEntityCount)
        assertEquals("Rectus femoris muscle.r", failure.diagnostics.firstUnmatchedMeshName)
    }

    @Test
    fun `Check A - fails loudly when duplicate parsed mesh names exist`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Long head of biceps brachii.l")
        )
        val entities = listOf(
            10 to "Long head of biceps brachii.l",
            11 to "Rectus femoris muscle.r"
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(entities, meshes)
        assertTrue("Expected Failure, got $result", result is Muscle3dEntityMappingResult.Failure)
        val failure = result as Muscle3dEntityMappingResult.Failure

        assertEquals(
            Muscle3dEntityMappingFailureReason.DuplicateMeshName("Long head of biceps brachii.l"),
            failure.reason
        )
        assertEquals(2, failure.diagnostics.entityCount)
        assertEquals(2, failure.diagnostics.meshCount)
        assertEquals(1, failure.diagnostics.matchedCount)
        assertEquals(0, failure.diagnostics.namelessEntityCount)
    }

    @Test
    fun `Check A Condition 2 - counts null and blank nameless entities and reports diagnostics`() {
        val meshes = listOf(
            mesh(0, "Long head of biceps brachii.l"),
            mesh(1, "Rectus femoris muscle.r"),
            mesh(2, "Sternocleidomastoid muscle.l")
        )
        val entities = listOf(
            100 to "Long head of biceps brachii.l",
            101 to null,
            102 to "   "
        )

        val result = Muscle3dEntityNodeMapper.mapByExactName(entities, meshes)
        assertTrue("Expected Failure, got $result", result is Muscle3dEntityMappingResult.Failure)
        val failure = result as Muscle3dEntityMappingResult.Failure

        assertEquals(Muscle3dEntityMappingFailureReason.NamelessEntities(count = 2), failure.reason)
        assertEquals(3, failure.diagnostics.entityCount)
        assertEquals(3, failure.diagnostics.meshCount)
        assertEquals(1, failure.diagnostics.matchedCount)
        assertEquals(2, failure.diagnostics.namelessEntityCount)
        assertEquals("Rectus femoris muscle.r", failure.diagnostics.firstUnmatchedMeshName)
    }
}
