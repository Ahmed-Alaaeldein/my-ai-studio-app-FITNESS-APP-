package com.example.muscle3d.domain

import android.content.Context
import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException

/**
 * Typed domain errors when loading or parsing `muscle3d_mesh_map.json` (L4).
 */
sealed interface Muscle3dMeshMapError {
    data class Missing(val assetPath: String) : Muscle3dMeshMapError
    data object MalformedJson : Muscle3dMeshMapError
    data object InvalidSchema : Muscle3dMeshMapError
    data class UnknownRegion(val regionKey: String) : Muscle3dMeshMapError
    data class DuplicateMesh(val meshName: String) : Muscle3dMeshMapError
    data object ReadFailed : Muscle3dMeshMapError
}

sealed interface Muscle3dMeshMapResult {
    data class Success(val meshMap: Muscle3dMeshMap) : Muscle3dMeshMapResult
    data class Failure(val error: Muscle3dMeshMapError) : Muscle3dMeshMapResult
}

/**
 * Immutable bidirectional lookup between exact glTF node names and app [MuscleRegion] entries.
 */
data class Muscle3dMeshMap(
    val version: Int,
    val model: String,
    val source: String,
    val note: String,
    private val regionToMeshes: Map<MuscleRegion, List<String>>,
    private val meshToRegion: Map<String, MuscleRegion>,
    val unmappedNames: List<String>
) {
    fun regionOf(meshName: String): MuscleRegion? = meshToRegion[meshName]

    fun meshesOf(region: MuscleRegion): List<String> = regionToMeshes[region].orEmpty()

    val allMappedNames: Set<String>
        get() = meshToRegion.keys

    val mappedCount: Int
        get() = meshToRegion.size
}

/**
 * Parses `muscle3d_mesh_map.json` using `org.json` (Condition 1: no hand-written JSON parser).
 */
object Muscle3dMeshMapParser {
    fun parse(jsonText: String): Muscle3dMeshMapResult {
        if (jsonText.isBlank()) {
            return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.MalformedJson)
        }

        val root = try {
            JSONObject(jsonText)
        } catch (_: JSONException) {
            return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.MalformedJson)
        }

        val regionsObj = root.optJSONObject("regions")
            ?: return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)

        val keysIter = regionsObj.keys()
        if (!keysIter.hasNext()) {
            return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)
        }

        val regionToMeshes = LinkedHashMap<MuscleRegion, List<String>>()
        val meshToRegion = LinkedHashMap<String, MuscleRegion>()

        while (keysIter.hasNext()) {
            val regionKey = keysIter.next()
            val region = try {
                MuscleRegion.valueOf(regionKey)
            } catch (_: IllegalArgumentException) {
                return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.UnknownRegion(regionKey))
            }

            val rawVal = regionsObj.opt(regionKey)
            if (rawVal !is JSONArray) {
                return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)
            }

            val names = ArrayList<String>(rawVal.length())
            for (i in 0 until rawVal.length()) {
                val item = rawVal.opt(i)
                if (item !is String || item.isBlank()) {
                    return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)
                }
                if (meshToRegion.containsKey(item)) {
                    return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.DuplicateMesh(item))
                }
                meshToRegion[item] = region
                names.add(item)
            }
            regionToMeshes[region] = names
        }

        val unmappedList = ArrayList<String>()
        if (root.has("unmapped") && !root.isNull("unmapped")) {
            val rawUnmapped = root.opt("unmapped")
            if (rawUnmapped !is JSONArray) {
                return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)
            }
            val seenUnmapped = HashSet<String>(rawUnmapped.length())
            for (i in 0 until rawUnmapped.length()) {
                val item = rawUnmapped.opt(i)
                if (item !is String || item.isBlank()) {
                    return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema)
                }
                if (meshToRegion.containsKey(item) || !seenUnmapped.add(item)) {
                    return Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.DuplicateMesh(item))
                }
                unmappedList.add(item)
            }
        }

        return Muscle3dMeshMapResult.Success(
            Muscle3dMeshMap(
                version = root.optInt("version", 1),
                model = root.optString("model", ""),
                source = root.optString("source", ""),
                note = root.optString("note", ""),
                regionToMeshes = regionToMeshes,
                meshToRegion = meshToRegion,
                unmappedNames = unmappedList
            )
        )
    }
}

sealed interface Muscle3dMeshMapLoadResult {
    data class Found(val jsonText: String) : Muscle3dMeshMapLoadResult
    data class Missing(val assetPath: String) : Muscle3dMeshMapLoadResult
    data class Failed(val cause: Throwable) : Muscle3dMeshMapLoadResult
}

interface Muscle3dMeshMapSource {
    val assetPath: String
    suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult
}

class AssetManagerMeshMapSource(
    private val context: Context,
    override val assetPath: String = DEFAULT_ASSET_PATH
) : Muscle3dMeshMapSource {

    override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult = withContext(Dispatchers.IO) {
        try {
            val text = context.assets.open(assetPath).bufferedReader().use { it.readText() }
            Muscle3dMeshMapLoadResult.Found(text)
        } catch (_: FileNotFoundException) {
            Muscle3dMeshMapLoadResult.Missing(assetPath)
        } catch (t: Throwable) {
            Muscle3dMeshMapLoadResult.Failed(t)
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH: String = "models/muscle3d_mesh_map.json"
    }
}

/**
 * Shared provider so `muscle3d_mesh_map.json` is parsed once via `AppContainer` and reused across
 * ViewModels (Condition 2).
 */
interface Muscle3dMeshMapProvider {
    suspend fun getMeshMap(): Muscle3dMeshMapResult
}

class CachedMuscle3dMeshMapProvider(
    private val source: Muscle3dMeshMapSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : Muscle3dMeshMapProvider {

    private val mutex = Mutex()

    @Volatile
    private var cachedSuccess: Muscle3dMeshMapResult.Success? = null

    override suspend fun getMeshMap(): Muscle3dMeshMapResult {
        cachedSuccess?.let { return it }
        return mutex.withLock {
            cachedSuccess?.let { return it }
            val result = withContext(ioDispatcher) {
                when (val loaded = source.readMeshMapJson()) {
                    is Muscle3dMeshMapLoadResult.Found -> Muscle3dMeshMapParser.parse(loaded.jsonText)
                    is Muscle3dMeshMapLoadResult.Missing ->
                        Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.Missing(loaded.assetPath))
                    is Muscle3dMeshMapLoadResult.Failed ->
                        Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.ReadFailed)
                }
            }
            if (result is Muscle3dMeshMapResult.Success) {
                cachedSuccess = result
            }
            result
        }
    }
}
