package com.example.muscle3d.domain

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException

data class MuscleInfoEntry(
    val name: String,
    val origin: String,
    val insertion: String,
    val action: String
)

data class MuscleInfoMap(
    val version: Int,
    val note: String,
    val muscles: Map<String, MuscleInfoEntry>
) {
    fun infoForMesh(rawMeshName: String): MuscleInfoEntry? {
        val stem = MuscleInfo.stemOf(rawMeshName)
        return muscles[stem]
    }

    fun entryForMesh(rawMeshName: String): MuscleInfoEntry? = infoForMesh(rawMeshName)

    fun infoForStem(stem: String): MuscleInfoEntry? = muscles[stem]
}

sealed interface MuscleInfoError {
    data class Missing(val assetPath: String) : MuscleInfoError
    data object ReadFailed : MuscleInfoError
    data class MalformedJson(val message: String) : MuscleInfoError
}

sealed interface MuscleInfoResult {
    data class Success(val map: MuscleInfoMap) : MuscleInfoResult
    data class Failure(val error: MuscleInfoError) : MuscleInfoResult
}

sealed interface MuscleInfoLoadResult {
    data class Found(val jsonText: String) : MuscleInfoLoadResult
    data class Missing(val assetPath: String) : MuscleInfoLoadResult
    data class Failed(val cause: Throwable) : MuscleInfoLoadResult
}

interface MuscleInfoSource {
    val assetPath: String
    suspend fun readMuscleInfoJson(): MuscleInfoLoadResult
}

class AssetManagerMuscleInfoSource(
    private val context: Context,
    override val assetPath: String = DEFAULT_ASSET_PATH,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : MuscleInfoSource {

    override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult = withContext(ioDispatcher) {
        try {
            val text = context.assets.open(assetPath).bufferedReader().use { it.readText() }
            MuscleInfoLoadResult.Found(text)
        } catch (_: FileNotFoundException) {
            MuscleInfoLoadResult.Missing(assetPath)
        } catch (t: Throwable) {
            MuscleInfoLoadResult.Failed(t)
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH: String = "muscles/muscle_info.json"
    }
}

object MuscleInfoParser {

    fun parse(jsonText: String): MuscleInfoResult {
        return try {
            val root = JSONObject(jsonText)
            val version = root.optInt("version", -1)
            val note = root.optString("note", "")
            val musclesObj = root.optJSONObject("muscles")
                ?: return MuscleInfoResult.Failure(MuscleInfoError.MalformedJson("Missing 'muscles' object"))

            val musclesMap = LinkedHashMap<String, MuscleInfoEntry>()
            val keys = musclesObj.keys()
            while (keys.hasNext()) {
                val stem = keys.next()
                val entryObj = musclesObj.optJSONObject(stem) ?: continue
                val name = entryObj.optString("name", "").trim()
                val origin = entryObj.optString("origin", "").trim()
                val insertion = entryObj.optString("insertion", "").trim()
                val action = entryObj.optString("action", "").trim()
                if (name.isNotEmpty() && origin.isNotEmpty() && insertion.isNotEmpty() && action.isNotEmpty()) {
                    musclesMap[stem] = MuscleInfoEntry(
                        name = name,
                        origin = origin,
                        insertion = insertion,
                        action = action
                    )
                }
            }

            MuscleInfoResult.Success(
                MuscleInfoMap(
                    version = version,
                    note = note,
                    muscles = musclesMap
                )
            )
        } catch (e: JSONException) {
            MuscleInfoResult.Failure(MuscleInfoError.MalformedJson(e.message ?: "Invalid JSON"))
        } catch (t: Throwable) {
            MuscleInfoResult.Failure(MuscleInfoError.MalformedJson(t.message ?: "Parse error"))
        }
    }
}

interface MuscleInfoProvider {
    suspend fun getMuscleInfo(): MuscleInfoResult
}

class CachedMuscleInfoProvider(
    private val source: MuscleInfoSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : MuscleInfoProvider {

    private val mutex = Mutex()

    @Volatile
    private var cachedSuccess: MuscleInfoResult.Success? = null

    override suspend fun getMuscleInfo(): MuscleInfoResult {
        cachedSuccess?.let { return it }
        return mutex.withLock {
            cachedSuccess?.let { return it }
            val result = withContext(ioDispatcher) {
                when (val loaded = source.readMuscleInfoJson()) {
                    is MuscleInfoLoadResult.Found -> MuscleInfoParser.parse(loaded.jsonText)
                    is MuscleInfoLoadResult.Missing ->
                        MuscleInfoResult.Failure(MuscleInfoError.Missing(loaded.assetPath))
                    is MuscleInfoLoadResult.Failed ->
                        MuscleInfoResult.Failure(MuscleInfoError.ReadFailed)
                }
            }
            if (result is MuscleInfoResult.Success) {
                cachedSuccess = result
            }
            result
        }
    }
}

object MuscleInfo {

    fun stemOf(rawMeshName: String): String = when {
        rawMeshName.endsWith(".l") || rawMeshName.endsWith(".r") -> rawMeshName.dropLast(2)
        else -> rawMeshName
    }
}
