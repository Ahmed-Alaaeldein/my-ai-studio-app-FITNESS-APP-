package com.example.muscle3d.domain

/**
 * Anatomical side filter for GLB mesh names using `.l` (left) and `.r` (right) suffixes.
 */
enum class MeshSideFilter {
    ALL,
    LEFT,
    RIGHT
}

/**
 * Pure filter for 3D mesh lists:
 * - [sideFilter] matches trailing `.l` (LEFT) or `.r` (RIGHT) case-insensitively.
 *   Unsuffixed midline muscles (e.g. "Iliocostalis colli muscle", "Diaphragm") appear in ALL
 *   and are excluded from LEFT and RIGHT.
 * - [query] matches a case-insensitive substring of [GlbMeshNode.rawName] after trimming.
 */
object Muscle3dMeshFilter {
    fun filter(
        meshes: List<GlbMeshNode>,
        query: String,
        sideFilter: MeshSideFilter
    ): List<GlbMeshNode> {
        val trimmedQuery = query.trim()
        return meshes.filter { mesh ->
            matchesSide(mesh.rawName, sideFilter) &&
                (trimmedQuery.isEmpty() || mesh.rawName.contains(trimmedQuery, ignoreCase = true))
        }
    }

    private fun matchesSide(rawName: String, sideFilter: MeshSideFilter): Boolean {
        val trimmedEnd = rawName.trimEnd()
        return when (sideFilter) {
            MeshSideFilter.ALL -> true
            MeshSideFilter.LEFT -> trimmedEnd.endsWith(".l", ignoreCase = true)
            MeshSideFilter.RIGHT -> trimmedEnd.endsWith(".r", ignoreCase = true)
        }
    }
}
