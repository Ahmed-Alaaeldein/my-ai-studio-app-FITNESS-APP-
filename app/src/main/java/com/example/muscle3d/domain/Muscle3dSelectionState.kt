package com.example.muscle3d.domain

/**
 * Pure immutable state holder for 3D mesh selection, isolation, and hide/show visibility rules.
 *
 * Meshes are keyed by [GlbMeshNode.nodeIndex] so nodes sharing identical raw names can be
 * selected, isolated, hidden, and restored unambiguously.
 */
data class Muscle3dSelectionState(
    val meshes: List<GlbMeshNode> = emptyList(),
    val selectedNodeIndex: Int? = null,
    val isIsolated: Boolean = false,
    val hiddenNodeIndices: Set<Int> = emptySet()
) {
    val selectedMesh: GlbMeshNode?
        get() = selectedNodeIndex?.let { idx -> meshes.firstOrNull { it.nodeIndex == idx } }

    val isSelectedHidden: Boolean
        get() = selectedNodeIndex != null && selectedNodeIndex in hiddenNodeIndices

    val hasHiddenOrIsolated: Boolean
        get() = isIsolated || hiddenNodeIndices.isNotEmpty()

    /**
     * Exact set of glTF `nodeIndex` values that should currently be rendered in the 3D scene.
     */
    fun visibleNodeIndices(): Set<Int> {
        val allIndices = meshes.mapTo(LinkedHashSet()) { it.nodeIndex }
        val selected = selectedNodeIndex
        if (isIsolated && selected != null && selected in allIndices) {
            return setOf(selected)
        }
        return allIndices - hiddenNodeIndices
    }

    /**
     * Selects [nodeIndex], or deselects it if it is already selected.
     *
     * - Selecting a different mesh while isolated moves isolation onto the newly selected mesh.
     * - Selecting a hidden mesh automatically unhides it so the user immediately sees their choice.
     * - Deselecting clears isolation so the viewport does not go blank.
     */
    fun selectMesh(nodeIndex: Int): Muscle3dSelectionState {
        if (meshes.none { it.nodeIndex == nodeIndex }) return this
        return if (selectedNodeIndex == nodeIndex) {
            copy(
                selectedNodeIndex = null,
                isIsolated = false
            )
        } else {
            copy(
                selectedNodeIndex = nodeIndex,
                hiddenNodeIndices = hiddenNodeIndices - nodeIndex
            )
        }
    }

    /**
     * Explicitly selects [nodeIndex] without toggling off if already selected (used when picking
     * a mesh directly from the 3D viewport or reselecting).
     */
    fun selectOrKeep(nodeIndex: Int): Muscle3dSelectionState {
        if (meshes.none { it.nodeIndex == nodeIndex }) return this
        return copy(
            selectedNodeIndex = nodeIndex,
            hiddenNodeIndices = hiddenNodeIndices - nodeIndex
        )
    }

    /**
     * Toggles "Isolate selected". No-op when no mesh is selected.
     * Enabling isolation ensures the selected mesh is visible.
     */
    fun toggleIsolateSelected(): Muscle3dSelectionState {
        val selected = selectedNodeIndex ?: return this
        val nextIsolated = !isIsolated
        return copy(
            isIsolated = nextIsolated,
            hiddenNodeIndices = if (nextIsolated) hiddenNodeIndices - selected else hiddenNodeIndices
        )
    }

    /**
     * Toggles hiding the currently selected mesh. No-op when no mesh is selected.
     * Hiding the selected mesh turns off isolation so the scene does not go completely empty.
     */
    fun toggleHideSelected(): Muscle3dSelectionState {
        val selected = selectedNodeIndex ?: return this
        return if (selected in hiddenNodeIndices) {
            copy(hiddenNodeIndices = hiddenNodeIndices - selected)
        } else {
            copy(
                isIsolated = false,
                hiddenNodeIndices = hiddenNodeIndices + selected
            )
        }
    }

    /**
     * Restores every mesh to visible by clearing isolation and all hidden meshes while keeping
     * the current selection intact.
     */
    fun showAll(): Muscle3dSelectionState {
        return copy(
            isIsolated = false,
            hiddenNodeIndices = emptySet()
        )
    }

    companion object {
        fun fromMetadata(metadata: GlbMetadata): Muscle3dSelectionState =
            Muscle3dSelectionState(meshes = metadata.meshNodes)
    }
}
