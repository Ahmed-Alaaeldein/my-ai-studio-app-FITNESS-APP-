package com.example.muscle3d.domain

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Typed domain errors for loading the 3D muscle model metadata and mesh map (L4).
 */
sealed interface Muscle3dBundleError {
    data class ModelMissing(val assetPath: String) : Muscle3dBundleError
    data class ModelInvalid(val parseError: GlbParseError) : Muscle3dBundleError
    data class MapMissing(val assetPath: String) : Muscle3dBundleError
    data class MapInvalid(val mapError: Muscle3dMeshMapError) : Muscle3dBundleError
    data object LoadFailed : Muscle3dBundleError
}

/**
 * Load state for styled 3D muscle views.
 *
 * Condition 2: [Ready] carries ONLY parsed [GlbMetadata] and the shared [Muscle3dMeshMap],
 * never the raw GLB bytes (the renderer reads the GLB itself via `AssetManager.open`).
 */
sealed interface Muscle3dBundleState {
    data object Idle : Muscle3dBundleState
    data object Loading : Muscle3dBundleState
    data class Ready(
        val metadata: GlbMetadata,
        val meshMap: Muscle3dMeshMap,
        val glbAssetPath: String
    ) : Muscle3dBundleState
    data class Error(val error: Muscle3dBundleError) : Muscle3dBundleState
}

/**
 * Validates the local GLB metadata and retrieves the shared parsed [Muscle3dMeshMap] off the
 * main thread without retaining the multi-megabyte GLB byte array in ViewModel state.
 */
class Muscle3dBundleLoader(
    private val glbAssetSource: GlbAssetSource,
    private val meshMapProvider: Muscle3dMeshMapProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend fun load(): Muscle3dBundleState {
        val mapResult = meshMapProvider.getMeshMap()
        val meshMap = when (mapResult) {
            is Muscle3dMeshMapResult.Success -> mapResult.meshMap
            is Muscle3dMeshMapResult.Failure -> {
                val mappedError = when (val err = mapResult.error) {
                    is Muscle3dMeshMapError.Missing -> Muscle3dBundleError.MapMissing(err.assetPath)
                    else -> Muscle3dBundleError.MapInvalid(err)
                }
                return Muscle3dBundleState.Error(mappedError)
            }
        }

        val glbResult = withContext(ioDispatcher) {
            glbAssetSource.readGlbBytes()
        }
        return when (glbResult) {
            is GlbAssetLoadResult.Missing ->
                Muscle3dBundleState.Error(Muscle3dBundleError.ModelMissing(glbResult.assetPath))
            is GlbAssetLoadResult.Failed ->
                Muscle3dBundleState.Error(Muscle3dBundleError.LoadFailed)
            is GlbAssetLoadResult.Found -> {
                val parseResult = withContext(ioDispatcher) {
                    GlbParser.parse(glbResult.bytes)
                }
                when (parseResult) {
                    is GlbParseResult.Failure ->
                        Muscle3dBundleState.Error(Muscle3dBundleError.ModelInvalid(parseResult.error))
                    is GlbParseResult.Success ->
                        Muscle3dBundleState.Ready(
                            metadata = parseResult.metadata,
                            meshMap = meshMap,
                            glbAssetPath = glbAssetSource.assetPath
                        )
                }
            }
        }
    }
}
