package com.example.muscle3d.domain

/**
 * Diagnostic summary emitted for every Filament renderable-entity <-> glTF node mapping attempt.
 */
data class Muscle3dEntityMappingDiagnostics(
    val entityCount: Int,
    val meshCount: Int,
    val matchedCount: Int,
    val namelessEntityCount: Int,
    val firstUnmatchedMeshName: String?
)

/**
 * Typed failure reasons when exact name-based entity <-> mesh pairing cannot be established 1:1.
 */
sealed interface Muscle3dEntityMappingFailureReason {
    data class NamelessEntities(val count: Int) : Muscle3dEntityMappingFailureReason
    data class DuplicateEntityName(val name: String) : Muscle3dEntityMappingFailureReason
    data class DuplicateMeshName(val name: String) : Muscle3dEntityMappingFailureReason
    data class BlankMeshName(val nodeIndex: Int) : Muscle3dEntityMappingFailureReason
    data class UnmatchedMeshes(val missingCount: Int, val firstUnmatchedMeshName: String) :
        Muscle3dEntityMappingFailureReason
    data class UnmatchedEntities(val extraCount: Int) : Muscle3dEntityMappingFailureReason
}

/**
 * Result of exact name-based pairing between Filament renderable entities and parsed glTF meshes.
 */
sealed interface Muscle3dEntityMappingResult {
    val diagnostics: Muscle3dEntityMappingDiagnostics

    data class Success(
        val nodeIndexToEntity: Map<Int, Int>,
        val entityToNodeIndex: Map<Int, Int>,
        override val diagnostics: Muscle3dEntityMappingDiagnostics
    ) : Muscle3dEntityMappingResult

    data class Failure(
        val reason: Muscle3dEntityMappingFailureReason,
        override val diagnostics: Muscle3dEntityMappingDiagnostics
    ) : Muscle3dEntityMappingResult
}

/**
 * Pure Kotlin mapper pairing Filament renderable entities `(entityId, asset.getName(entity))`
 * against parsed [GlbMeshNode] entries strictly by exact node name (`entityName == mesh.rawName`).
 *
 * Never falls back to index-order pairing: Filament's `renderableEntities` order is not guaranteed
 * to match glTF `nodes[]` order, and silent misalignment corrupts picking and region highlighting.
 */
object Muscle3dEntityNodeMapper {

    fun mapByExactName(
        entities: List<Pair<Int, String?>>,
        parsedMeshes: List<GlbMeshNode>
    ): Muscle3dEntityMappingResult {
        var namelessEntityCount = 0
        var duplicateEntityName: String? = null
        val entityByName = LinkedHashMap<String, Int>(entities.size)

        for ((entityId, rawEntityName) in entities) {
            if (rawEntityName.isNullOrBlank()) {
                namelessEntityCount++
                continue
            }
            if (entityByName.containsKey(rawEntityName)) {
                if (duplicateEntityName == null) {
                    duplicateEntityName = rawEntityName
                }
            } else {
                entityByName[rawEntityName] = entityId
            }
        }

        var blankMeshNodeIndex: Int? = null
        var duplicateMeshName: String? = null
        val seenMeshNames = LinkedHashSet<String>(parsedMeshes.size)

        val nodeIndexToEntity = LinkedHashMap<Int, Int>(parsedMeshes.size)
        val entityToNodeIndex = LinkedHashMap<Int, Int>(parsedMeshes.size)
        var firstUnmatchedMeshName: String? = null
        var missingMeshCount = 0

        for (mesh in parsedMeshes) {
            val meshName = mesh.rawName
            if (meshName.isBlank()) {
                if (blankMeshNodeIndex == null) {
                    blankMeshNodeIndex = mesh.nodeIndex
                }
                if (firstUnmatchedMeshName == null) {
                    firstUnmatchedMeshName = "<blank nodeIndex=${mesh.nodeIndex}>"
                }
                missingMeshCount++
                continue
            }
            if (!seenMeshNames.add(meshName)) {
                if (duplicateMeshName == null) {
                    duplicateMeshName = meshName
                }
                continue
            }
            val matchedEntity = entityByName[meshName]
            if (matchedEntity != null) {
                nodeIndexToEntity[mesh.nodeIndex] = matchedEntity
                entityToNodeIndex[matchedEntity] = mesh.nodeIndex
            } else {
                missingMeshCount++
                if (firstUnmatchedMeshName == null) {
                    firstUnmatchedMeshName = meshName
                }
            }
        }

        val matchedCount = nodeIndexToEntity.size
        val diagnostics = Muscle3dEntityMappingDiagnostics(
            entityCount = entities.size,
            meshCount = parsedMeshes.size,
            matchedCount = matchedCount,
            namelessEntityCount = namelessEntityCount,
            firstUnmatchedMeshName = firstUnmatchedMeshName
        )

        if (blankMeshNodeIndex != null) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.BlankMeshName(blankMeshNodeIndex),
                diagnostics = diagnostics
            )
        }
        if (duplicateMeshName != null) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.DuplicateMeshName(duplicateMeshName),
                diagnostics = diagnostics
            )
        }
        if (namelessEntityCount > 0) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.NamelessEntities(namelessEntityCount),
                diagnostics = diagnostics
            )
        }
        if (duplicateEntityName != null) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.DuplicateEntityName(duplicateEntityName),
                diagnostics = diagnostics
            )
        }
        if (missingMeshCount > 0) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.UnmatchedMeshes(
                    missingCount = missingMeshCount,
                    firstUnmatchedMeshName = firstUnmatchedMeshName.orEmpty()
                ),
                diagnostics = diagnostics
            )
        }
        val extraEntityCount = entities.size - matchedCount
        if (extraEntityCount > 0) {
            return Muscle3dEntityMappingResult.Failure(
                reason = Muscle3dEntityMappingFailureReason.UnmatchedEntities(extraEntityCount),
                diagnostics = diagnostics
            )
        }

        return Muscle3dEntityMappingResult.Success(
            nodeIndexToEntity = nodeIndexToEntity,
            entityToNodeIndex = entityToNodeIndex,
            diagnostics = diagnostics
        )
    }
}
