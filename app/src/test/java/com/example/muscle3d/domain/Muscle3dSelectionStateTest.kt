package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Muscle3dSelectionStateTest {

    private val sampleMeshes = listOf(
        GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Pectoralis_L", triangleCount = 120),
        GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "Biceps", triangleCount = 80),
        GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "Biceps", triangleCount = 80),
        GlbMeshNode(nodeIndex = 5, meshIndex = 3, rawName = "Deltoid_R", triangleCount = 100)
    )

    @Test
    fun `Check C - initial state shows all meshes and ignores isolate or hide with no selection`() {
        val state = Muscle3dSelectionState(meshes = sampleMeshes)

        assertNull(state.selectedNodeIndex)
        assertNull(state.selectedMesh)
        assertFalse(state.isIsolated)
        assertFalse(state.isSelectedHidden)
        assertFalse(state.hasHiddenOrIsolated)
        assertEquals(setOf(0, 1, 2, 5), state.visibleNodeIndices())

        assertEquals(state, state.toggleIsolateSelected())
        assertEquals(state, state.toggleHideSelected())
        // Unknown nodeIndex is ignored safely
        assertEquals(state, state.selectMesh(99))
    }

    @Test
    fun `Check C - select, deselect, reselect, and duplicate-name disambiguation by nodeIndex`() {
        val initial = Muscle3dSelectionState(meshes = sampleMeshes)

        // Select first duplicate "Biceps" (nodeIndex = 1)
        val s1 = initial.selectMesh(1)
        assertEquals(1, s1.selectedNodeIndex)
        assertEquals("Biceps", s1.selectedMesh?.rawName)

        // Reselect second duplicate "Biceps" (nodeIndex = 2)
        val s2 = s1.selectMesh(2)
        assertEquals(2, s2.selectedNodeIndex)
        assertEquals(2, s2.selectedMesh?.nodeIndex)

        // Viewport pick keeps selection without toggling off
        val s2Kept = s2.selectOrKeep(2)
        assertEquals(2, s2Kept.selectedNodeIndex)

        // Re-tapping the selected mesh in list deselects it
        val sDeselected = s2Kept.selectMesh(2)
        assertNull(sDeselected.selectedNodeIndex)

        // Reselecting node 0 works cleanly
        val sReselected = sDeselected.selectMesh(0)
        assertEquals(0, sReselected.selectedNodeIndex)
        assertEquals("Pectoralis_L", sReselected.selectedMesh?.rawName)
    }

    @Test
    fun `Check C - isolate selected hides all others and follows reselect until toggled off or showAll`() {
        val s1 = Muscle3dSelectionState(meshes = sampleMeshes)
            .selectMesh(1)
            .toggleIsolateSelected()

        assertTrue(s1.isIsolated)
        assertTrue(s1.hasHiddenOrIsolated)
        assertEquals(setOf(1), s1.visibleNodeIndices())

        // Reselecting node 2 (duplicate raw name) while isolated isolates ONLY node 2
        val s2 = s1.selectMesh(2)
        assertTrue(s2.isIsolated)
        assertEquals(2, s2.selectedNodeIndex)
        assertEquals(setOf(2), s2.visibleNodeIndices())

        // Deselecting while isolated clears isolation so viewport does not go blank
        val sCleared = s2.selectMesh(2)
        assertNull(sCleared.selectedNodeIndex)
        assertFalse(sCleared.isIsolated)
        assertEquals(setOf(0, 1, 2, 5), sCleared.visibleNodeIndices())

        // Re-isolate node 5 then turn off with toggleIsolateSelected
        val s5Iso = sCleared.selectMesh(5).toggleIsolateSelected()
        assertEquals(setOf(5), s5Iso.visibleNodeIndices())
        val s5Restored = s5Iso.toggleIsolateSelected()
        assertFalse(s5Restored.isIsolated)
        assertEquals(setOf(0, 1, 2, 5), s5Restored.visibleNodeIndices())
    }

    @Test
    fun `Check C - hide selected, unhide via toggle or reselect, and show all restores everything`() {
        val base = Muscle3dSelectionState(meshes = sampleMeshes)

        // Hide node 0
        val h0 = base.selectMesh(0).toggleHideSelected()
        assertTrue(h0.isSelectedHidden)
        assertFalse(h0.isIsolated)
        assertEquals(setOf(1, 2, 5), h0.visibleNodeIndices())

        // Toggle hide selected again -> unhides node 0
        val unhidden = h0.toggleHideSelected()
        assertFalse(unhidden.isSelectedHidden)
        assertEquals(setOf(0, 1, 2, 5), unhidden.visibleNodeIndices())

        // Hide node 0 and node 5, then select node 0 from list -> automatically unhides node 0
        val twoHidden = unhidden
            .toggleHideSelected() // hides 0
            .selectMesh(5)
            .toggleHideSelected() // hides 5
        assertEquals(setOf(1, 2), twoHidden.visibleNodeIndices())

        val reselectedZero = twoHidden.selectMesh(0)
        assertEquals(0, reselectedZero.selectedNodeIndex)
        assertFalse(reselectedZero.isSelectedHidden)
        assertEquals(setOf(0, 1, 2), reselectedZero.visibleNodeIndices())

        // Hide selected while isolated disables isolation instead of leaving empty scene
        val isolatedThenHidden = reselectedZero.toggleIsolateSelected().toggleHideSelected()
        assertFalse(isolatedThenHidden.isIsolated)
        assertEquals(setOf(1, 2), isolatedThenHidden.visibleNodeIndices())

        // Show all restores every mesh while preserving selection
        val restored = isolatedThenHidden.showAll()
        assertFalse(restored.isIsolated)
        assertFalse(restored.hasHiddenOrIsolated)
        assertEquals(0, restored.selectedNodeIndex)
        assertEquals(setOf(0, 1, 2, 5), restored.visibleNodeIndices())
    }
}
