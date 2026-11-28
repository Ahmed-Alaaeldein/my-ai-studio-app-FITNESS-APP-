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

enum class SubmuscleConfidence(val wireValue: String) {
    HIGH("high"),
    MEDIUM("medium"),
    LOW("low");

    companion object {
        fun fromWire(raw: String): SubmuscleConfidence? = when (raw) {
            "high" -> HIGH
            "medium" -> MEDIUM
            "low" -> LOW
            else -> null
        }
    }
}

data class SubmuscleGroup(
    val id: String,
    val label: String,
    val meshes: List<String>
)

data class SubmuscleExerciseMapping(
    val key: String,
    val primaryGroupIds: List<String>,
    val secondaryGroupIds: List<String>,
    val confidence: SubmuscleConfidence
)

data class GroupExerciseMatches(
    val primaryKeys: List<String>,
    val secondaryKeys: List<String>
) {
    val allOrderedKeys: List<String>
        get() = if (secondaryKeys.isEmpty()) primaryKeys else primaryKeys + secondaryKeys
}

data class SubmuscleGroupDropdownOption(
    val groupId: String,
    val label: String,
    val region: MuscleRegion?,
    val count: Int
)

data class SubmuscleDropdownSection(
    val region: MuscleRegion?,
    val options: List<SubmuscleGroupDropdownOption>
)

data class SubmuscleMap(
    val version: Int,
    val scope: String,
    val note: String,
    val groups: Map<String, SubmuscleGroup>,
    val exercises: Map<String, SubmuscleExerciseMapping>
) {
    private val meshToGroupIds: Map<String, List<String>> = buildMeshIndex(groups)

    fun group(id: String): SubmuscleGroup? = groups[id]

    fun groupsForMesh(meshName: String): List<SubmuscleGroup> {
        val ids = groupIdsForMesh(meshName)
        return ids.mapNotNull { groups[it] }
    }

    fun groupIdsForMesh(meshName: String): List<String> {
        meshToGroupIds[meshName]?.takeIf { it.isNotEmpty() }?.let { return it }
        val stem = bilateralStemOf(meshName) ?: return emptyList()
        val combined = LinkedHashSet<String>()
        meshToGroupIds[stem]?.let { combined.addAll(it) }
        meshToGroupIds["$stem.l"]?.let { combined.addAll(it) }
        meshToGroupIds["$stem.r"]?.let { combined.addAll(it) }
        return combined.toList()
    }

    fun meshesForGroups(groupIds: Collection<String>): Set<String> {
        if (groupIds.isEmpty()) return emptySet()
        val result = LinkedHashSet<String>()
        for (id in groupIds) {
            val group = groups[id] ?: continue
            result.addAll(group.meshes)
        }
        return result
    }

    fun matchesMeshInSet(meshName: String, candidateMeshes: Set<String>): Boolean {
        if (candidateMeshes.isEmpty()) return false
        if (meshName in candidateMeshes) return true
        val stem = bilateralStemOf(meshName)
        return if (stem != null) {
            stem in candidateMeshes ||
                "$stem.l" in candidateMeshes ||
                "$stem.r" in candidateMeshes
        } else {
            "$meshName.l" in candidateMeshes ||
                "$meshName.r" in candidateMeshes
        }
    }

    fun exerciseEntry(exerciseKey: String): SubmuscleExerciseMapping? = exercises[exerciseKey]

    fun matchExercisesForGroups(
        groupIds: Set<String>,
        includeSecondary: Boolean
    ): GroupExerciseMatches {
        if (groupIds.isEmpty()) {
            return GroupExerciseMatches(emptyList(), emptyList())
        }
        val primary = ArrayList<String>()
        val primarySet = HashSet<String>()
        val secondary = ArrayList<String>()

        for ((key, mapping) in exercises) {
            if (mapping.primaryGroupIds.any { it in groupIds }) {
                primary.add(key)
                primarySet.add(key)
            }
        }
        if (includeSecondary) {
            for ((key, mapping) in exercises) {
                if (key !in primarySet && mapping.secondaryGroupIds.any { it in groupIds }) {
                    secondary.add(key)
                }
            }
        }
        return GroupExerciseMatches(
            primaryKeys = primary,
            secondaryKeys = secondary
        )
    }

    fun regionForGroup(
        groupId: String,
        meshMap: Muscle3dMeshMap?
    ): MuscleRegion? {
        if (meshMap == null) return null
        val group = groups[groupId] ?: return null
        return group.meshes.sorted().firstNotNullOfOrNull { meshMap.regionOf(it) }
    }

    fun buildDetailedDropdownSections(
        importedKeys: Set<String>,
        selectedSource: String,
        includeSecondary: Boolean,
        meshMap: Muscle3dMeshMap?
    ): List<SubmuscleDropdownSection> {
        if (importedKeys.isEmpty() || groups.isEmpty()) return emptyList()

        val countsByGroup = HashMap<String, Int>(groups.size)
        val sourcePrefix = if (selectedSource == "ALL") null else "$selectedSource:"

        for ((exKey, mapping) in exercises) {
            if (exKey !in importedKeys) continue
            if (sourcePrefix != null && !exKey.startsWith(sourcePrefix)) continue

            val seenForExercise = HashSet<String>(
                mapping.primaryGroupIds.size + if (includeSecondary) mapping.secondaryGroupIds.size else 0
            )
            for (gid in mapping.primaryGroupIds) {
                if (gid in groups && seenForExercise.add(gid)) {
                    countsByGroup[gid] = (countsByGroup[gid] ?: 0) + 1
                }
            }
            if (includeSecondary) {
                for (gid in mapping.secondaryGroupIds) {
                    if (gid in groups && seenForExercise.add(gid)) {
                        countsByGroup[gid] = (countsByGroup[gid] ?: 0) + 1
                    }
                }
            }
        }

        if (countsByGroup.isEmpty()) return emptyList()

        val byRegion = LinkedHashMap<MuscleRegion?, MutableList<SubmuscleGroupDropdownOption>>()
        for ((groupId, count) in countsByGroup) {
            if (count <= 0) continue
            val group = groups[groupId] ?: continue
            val region = regionForGroup(groupId, meshMap)
            byRegion.getOrPut(region) { ArrayList() }.add(
                SubmuscleGroupDropdownOption(
                    groupId = groupId,
                    label = group.label,
                    region = region,
                    count = count
                )
            )
        }

        return byRegion.entries
            .sortedBy { (region, _) -> region?.ordinal ?: Int.MAX_VALUE }
            .map { (region, list) ->
                SubmuscleDropdownSection(
                    region = region,
                    options = list.sortedWith(
                        compareBy<SubmuscleGroupDropdownOption, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
                            .thenBy { it.groupId }
                    )
                )
            }
    }

    companion object {
        private fun bilateralStemOf(meshName: String): String? = when {
            meshName.endsWith(".l") || meshName.endsWith(".r") -> meshName.dropLast(2)
            else -> null
        }

        private fun buildMeshIndex(groups: Map<String, SubmuscleGroup>): Map<String, List<String>> {
            val index = LinkedHashMap<String, MutableList<String>>()
            for ((groupId, group) in groups) {
                for (mesh in group.meshes) {
                    val list = index.getOrPut(mesh) { ArrayList(2) }
                    if (groupId !in list) {
                        list.add(groupId)
                    }
                }
            }
            return index
        }
    }
}

sealed interface SubmuscleMapError {
    data class Missing(val assetPath: String) : SubmuscleMapError
    data object MalformedJson : SubmuscleMapError
    data object InvalidSchema : SubmuscleMapError
    data class UnknownGroupId(val exerciseKey: String, val groupId: String) : SubmuscleMapError
    data class InvalidConfidence(val exerciseKey: String, val confidence: String) : SubmuscleMapError
    data class InvalidExerciseKey(val exerciseKey: String) : SubmuscleMapError
    data object ReadFailed : SubmuscleMapError
}

sealed interface SubmuscleMapResult {
    data class Success(val map: SubmuscleMap) : SubmuscleMapResult
    data class Failure(val error: SubmuscleMapError) : SubmuscleMapResult
}

object SubmuscleMapParser {

    private val EXERCISE_KEY_REGEX = Regex("^(PHOTOSET|GIFSET):.+$")

    fun parse(jsonText: String): SubmuscleMapResult {
        if (jsonText.isBlank()) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.MalformedJson)
        }

        val root = try {
            JSONObject(jsonText)
        } catch (_: JSONException) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.MalformedJson)
        }

        val rawVersion = root.opt("version")
        if (rawVersion !is Number || rawVersion.toInt() <= 0) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        }
        val version = rawVersion.toInt()

        val rawScope = root.opt("scope")
        if (rawScope !is String || rawScope.isBlank()) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        }

        val rawNote = root.opt("note")
        if (rawNote !is String) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        }

        val groupsObj = root.optJSONObject("groups")
            ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        val groupKeys = groupsObj.keys()
        if (!groupKeys.hasNext()) {
            return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        }

        val groups = LinkedHashMap<String, SubmuscleGroup>()
        while (groupKeys.hasNext()) {
            val groupId = groupKeys.next()
            if (groupId.isBlank()) {
                return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            }
            val groupObj = groupsObj.optJSONObject(groupId)
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            val label = groupObj.opt("label")
            if (label !is String || label.isBlank()) {
                return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            }
            val meshesArr = groupObj.opt("meshes") as? JSONArray
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            if (meshesArr.length() == 0) {
                return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            }
            val meshes = ArrayList<String>(meshesArr.length())
            for (i in 0 until meshesArr.length()) {
                val meshName = meshesArr.opt(i)
                if (meshName !is String || meshName.isBlank()) {
                    return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
                }
                meshes.add(meshName)
            }
            groups[groupId] = SubmuscleGroup(
                id = groupId,
                label = label,
                meshes = meshes
            )
        }

        val exercisesObj = root.optJSONObject("exercises")
            ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
        val exerciseKeys = exercisesObj.keys()
        val exercises = LinkedHashMap<String, SubmuscleExerciseMapping>()
        while (exerciseKeys.hasNext()) {
            val exKey = exerciseKeys.next()
            if (!EXERCISE_KEY_REGEX.matches(exKey)) {
                return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidExerciseKey(exKey))
            }
            val exObj = exercisesObj.optJSONObject(exKey)
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)

            val pArr = exObj.opt("p") as? JSONArray
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            val sArr = exObj.opt("s") as? JSONArray
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            val cRaw = exObj.opt("c") as? String
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema)
            val confidence = SubmuscleConfidence.fromWire(cRaw)
                ?: return SubmuscleMapResult.Failure(SubmuscleMapError.InvalidConfidence(exKey, cRaw))

            val primaryIds = parseGroupIdList(pArr, exKey, groups)
                ?: return SubmuscleMapResult.Failure(
                    findBadGroupError(pArr, exKey, groups)
                )
            val secondaryIds = parseGroupIdList(sArr, exKey, groups)
                ?: return SubmuscleMapResult.Failure(
                    findBadGroupError(sArr, exKey, groups)
                )

            exercises[exKey] = SubmuscleExerciseMapping(
                key = exKey,
                primaryGroupIds = primaryIds,
                secondaryGroupIds = secondaryIds,
                confidence = confidence
            )
        }

        return SubmuscleMapResult.Success(
            SubmuscleMap(
                version = version,
                scope = rawScope,
                note = rawNote,
                groups = groups,
                exercises = exercises
            )
        )
    }

    private fun parseGroupIdList(
        arr: JSONArray,
        exerciseKey: String,
        groups: Map<String, SubmuscleGroup>
    ): List<String>? {
        val result = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            if (raw !is String || raw.isBlank() || !groups.containsKey(raw)) {
                return null
            }
            result.add(raw)
        }
        return result
    }

    private fun findBadGroupError(
        arr: JSONArray,
        exerciseKey: String,
        groups: Map<String, SubmuscleGroup>
    ): SubmuscleMapError {
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            if (raw !is String || raw.isBlank()) {
                return SubmuscleMapError.InvalidSchema
            }
            if (!groups.containsKey(raw)) {
                return SubmuscleMapError.UnknownGroupId(exerciseKey, raw)
            }
        }
        return SubmuscleMapError.InvalidSchema
    }
}

sealed interface SubmuscleMapLoadResult {
    data class Found(val jsonText: String) : SubmuscleMapLoadResult
    data class Missing(val assetPath: String) : SubmuscleMapLoadResult
    data class Failed(val cause: Throwable) : SubmuscleMapLoadResult
}

interface SubmuscleMapSource {
    val assetPath: String
    suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult
}

class AssetManagerSubmuscleMapSource(
    private val context: Context,
    override val assetPath: String = DEFAULT_ASSET_PATH
) : SubmuscleMapSource {

    override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult = withContext(Dispatchers.IO) {
        try {
            val text = context.assets.open(assetPath).bufferedReader().use { it.readText() }
            SubmuscleMapLoadResult.Found(text)
        } catch (_: FileNotFoundException) {
            SubmuscleMapLoadResult.Missing(assetPath)
        } catch (t: Throwable) {
            SubmuscleMapLoadResult.Failed(t)
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH: String = "exercises/submuscle_map.json"
    }
}

interface SubmuscleMapProvider {
    suspend fun getSubmuscleMap(): SubmuscleMapResult
}

class CachedSubmuscleMapProvider(
    private val source: SubmuscleMapSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SubmuscleMapProvider {

    private val mutex = Mutex()

    @Volatile
    private var cachedSuccess: SubmuscleMapResult.Success? = null

    override suspend fun getSubmuscleMap(): SubmuscleMapResult {
        cachedSuccess?.let { return it }
        return mutex.withLock {
            cachedSuccess?.let { return it }
            val result = withContext(ioDispatcher) {
                when (val loaded = source.readSubmuscleMapJson()) {
                    is SubmuscleMapLoadResult.Found -> SubmuscleMapParser.parse(loaded.jsonText)
                    is SubmuscleMapLoadResult.Missing ->
                        SubmuscleMapResult.Failure(SubmuscleMapError.Missing(loaded.assetPath))
                    is SubmuscleMapLoadResult.Failed ->
                        SubmuscleMapResult.Failure(SubmuscleMapError.ReadFailed)
                }
            }
            if (result is SubmuscleMapResult.Success) {
                cachedSuccess = result
            }
            result
        }
    }
}
