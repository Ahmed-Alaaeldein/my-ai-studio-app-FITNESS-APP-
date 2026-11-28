package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Muscle3dMeshFilterTest {

    private val sampleMeshes = listOf(
        GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Long head of biceps brachii.l", triangleCount = 100),
        GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "Long head of biceps brachii.r", triangleCount = 100),
        GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "Short head of biceps brachii.L", triangleCount = 80),
        GlbMeshNode(nodeIndex = 3, meshIndex = 3, rawName = "Deltoid.r ", triangleCount = 120),
        GlbMeshNode(nodeIndex = 4, meshIndex = 4, rawName = "Iliocostalis colli muscle", triangleCount = 60),
        GlbMeshNode(nodeIndex = 5, meshIndex = 5, rawName = "Diaphragm", triangleCount = 90),
        GlbMeshNode(nodeIndex = 6, meshIndex = 6, rawName = "m.latissimus_mid", triangleCount = 50),
        GlbMeshNode(nodeIndex = 7, meshIndex = 7, rawName = "extensor.radialis", triangleCount = 50)
    )

    @Test
    fun `all filter with empty query returns full list in original order`() {
        val result = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.ALL)
        assertEquals(sampleMeshes, result)
    }

    @Test
    fun `whitespace-only query acts as no text filter`() {
        val result = Muscle3dMeshFilter.filter(sampleMeshes, query = "   \t  ", sideFilter = MeshSideFilter.ALL)
        assertEquals(sampleMeshes.size, result.size)
    }

    @Test
    fun `search query matches rawName case-insensitively as substring`() {
        val lower = Muscle3dMeshFilter.filter(sampleMeshes, query = "biceps", sideFilter = MeshSideFilter.ALL)
        val upper = Muscle3dMeshFilter.filter(sampleMeshes, query = "BICEPS", sideFilter = MeshSideFilter.ALL)
        val mixed = Muscle3dMeshFilter.filter(sampleMeshes, query = "  BrAcHiI ", sideFilter = MeshSideFilter.ALL)

        val expectedIndices = listOf(0, 1, 2)
        assertEquals(expectedIndices, lower.map { it.nodeIndex })
        assertEquals(expectedIndices, upper.map { it.nodeIndex })
        assertEquals(expectedIndices, mixed.map { it.nodeIndex })
    }

    @Test
    fun `left side filter returns only dot-l suffixed meshes and excludes unsuffixed or mid-name dots`() {
        val result = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.LEFT)
        assertEquals(listOf(0, 2), result.map { it.nodeIndex })
    }

    @Test
    fun `right side filter returns only dot-r suffixed meshes and trims trailing whitespace`() {
        val result = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.RIGHT)
        assertEquals(listOf(1, 3), result.map { it.nodeIndex })
    }

    @Test
    fun `unsuffixed muscles appear only under ALL filter`() {
        val allNames = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.ALL)
            .map { it.rawName }
        val leftNames = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.LEFT)
            .map { it.rawName }
        val rightNames = Muscle3dMeshFilter.filter(sampleMeshes, query = "", sideFilter = MeshSideFilter.RIGHT)
            .map { it.rawName }

        assertTrue("Iliocostalis colli muscle" in allNames)
        assertTrue("Diaphragm" in allNames)
        assertTrue("Iliocostalis colli muscle" !in leftNames)
        assertTrue("Diaphragm" !in leftNames)
        assertTrue("Iliocostalis colli muscle" !in rightNames)
        assertTrue("Diaphragm" !in rightNames)
    }

    @Test
    fun `combined substring query and side filter intersect cleanly`() {
        val leftBiceps = Muscle3dMeshFilter.filter(
            sampleMeshes,
            query = "biceps",
            sideFilter = MeshSideFilter.LEFT
        )
        assertEquals(listOf(0, 2), leftBiceps.map { it.nodeIndex })

        val rightBiceps = Muscle3dMeshFilter.filter(
            sampleMeshes,
            query = "biceps",
            sideFilter = MeshSideFilter.RIGHT
        )
        assertEquals(listOf(1), rightBiceps.map { it.nodeIndex })
    }

    @Test
    fun `non-matching query returns empty list`() {
        val result = Muscle3dMeshFilter.filter(
            sampleMeshes,
            query = "nonexistent_muscle_xyz",
            sideFilter = MeshSideFilter.ALL
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `empty mesh list returns empty list`() {
        assertTrue(Muscle3dMeshFilter.filter(emptyList(), "biceps", MeshSideFilter.LEFT).isEmpty())
    }
}
