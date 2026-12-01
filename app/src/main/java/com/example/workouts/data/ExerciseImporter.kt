package com.example.workouts.data

import com.example.workouts.domain.ExerciseMediaKind
import com.example.workouts.domain.normalizeEquipment
import com.example.workouts.domain.resolveAnimatedMediaKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

data class ParsedManifest(
    val dataVersion: Int,
    val sourceKey: String,
    val displayName: String,
    val mediaType: String,
    val mediaFolder: String,
    val attributionNote: String?
)

data class ParsedMuscle(
    val name: String,
    val role: String // "PRIMARY" or "SECONDARY"
)

data class ParsedExercise(
    val sourceKey: String,
    val id: String,
    val name: String,
    val equipmentRaw: String?,
    val category: String?,
    val level: String?,
    val bodyPart: String?,
    val force: String?,
    val mechanic: String?,
    val instructions: List<String>,
    val mediaType: String, // "GIF", "VIDEO", "PHOTOS", "NONE"
    val mediaFiles: List<String>,
    val muscles: List<ParsedMuscle>
)

object ExerciseParser {

    fun parseManifest(json: String): ParsedManifest {
        val obj = JSONObject(json)
        return ParsedManifest(
            dataVersion = obj.getInt("dataVersion"),
            sourceKey = obj.getString("sourceKey"),
            displayName = obj.getString("displayName"),
            mediaType = obj.getString("mediaType"),
            mediaFolder = obj.getString("mediaFolder"),
            attributionNote = if (obj.has("attributionNote") && !obj.isNull("attributionNote")) {
                obj.getString("attributionNote")
            } else null
        )
    }

    fun parseExerciseLine(
        line: String,
        sourceKey: String,
        defaultMediaType: String,
        mediaFolder: String,
        mediaExists: (String) -> Boolean
    ): ParsedExercise? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null

        return try {
            val obj = JSONObject(trimmed)
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (id.isEmpty() || name.isEmpty()) {
                return null
            }

            val instructions = mutableListOf<String>()
            if (obj.has("instructions") && !obj.isNull("instructions")) {
                val instArray = obj.getJSONArray("instructions")
                for (i in 0 until instArray.length()) {
                    val step = instArray.optString(i, "").trim()
                    if (step.isNotEmpty()) {
                        instructions.add(step)
                    }
                }
            }

            val muscles = mutableListOf<ParsedMuscle>()
            val mediaFiles = mutableListOf<String>()
            var resolvedMediaType = "NONE"

            val category = if (obj.has("category") && !obj.isNull("category")) obj.getString("category") else null
            val level = if (obj.has("level") && !obj.isNull("level")) obj.getString("level") else null
            val bodyPart = if (obj.has("bodyPart") && !obj.isNull("bodyPart")) obj.getString("bodyPart") else null
            val force = if (obj.has("force") && !obj.isNull("force")) obj.getString("force") else null
            val mechanic = if (obj.has("mechanic") && !obj.isNull("mechanic")) obj.getString("mechanic") else null
            val equipmentRaw = if (obj.has("equipment") && !obj.isNull("equipment")) obj.getString("equipment") else null

            if (defaultMediaType.equals("GIF", ignoreCase = true)) {
                // GIF media format
                if (obj.has("target") && !obj.isNull("target")) {
                    val target = obj.getString("target").trim().lowercase()
                    if (target.isNotEmpty()) {
                        muscles.add(ParsedMuscle(name = target, role = "PRIMARY"))
                    }
                }
                if (obj.has("secondary") && !obj.isNull("secondary")) {
                    val secArray = obj.getJSONArray("secondary")
                    for (i in 0 until secArray.length()) {
                        val m = secArray.optString(i, "").trim().lowercase()
                        if (m.isNotEmpty()) {
                            muscles.add(ParsedMuscle(name = m, role = "SECONDARY"))
                        }
                    }
                }

                val mediaFileName = if (obj.has("media") && !obj.isNull("media")) {
                    obj.getString("media").trim()
                } else null

                val kind = resolveAnimatedMediaKind(mediaFileName)
                if (kind != ExerciseMediaKind.NONE && !mediaFileName.isNullOrEmpty() && mediaExists(mediaFileName)) {
                    resolvedMediaType = kind.dbValue
                    mediaFiles.add(mediaFileName)
                } else {
                    resolvedMediaType = "NONE"
                }
            } else {
                // PHOTOS media format (or other media)
                if (obj.has("primary") && !obj.isNull("primary")) {
                    val primArray = obj.getJSONArray("primary")
                    for (i in 0 until primArray.length()) {
                        val m = primArray.optString(i, "").trim().lowercase()
                        if (m.isNotEmpty()) {
                            muscles.add(ParsedMuscle(name = m, role = "PRIMARY"))
                        }
                    }
                }
                if (obj.has("secondary") && !obj.isNull("secondary")) {
                    val secArray = obj.getJSONArray("secondary")
                    for (i in 0 until secArray.length()) {
                        val m = secArray.optString(i, "").trim().lowercase()
                        if (m.isNotEmpty()) {
                            muscles.add(ParsedMuscle(name = m, role = "SECONDARY"))
                        }
                    }
                }

                if (obj.has("images") && !obj.isNull("images")) {
                    val imgArray = obj.getJSONArray("images")
                    for (i in 0 until imgArray.length()) {
                        val img = imgArray.optString(i, "").trim()
                        if (img.isNotEmpty() && mediaExists(img)) {
                            mediaFiles.add(img)
                        }
                    }
                }

                if (mediaFiles.isNotEmpty()) {
                    resolvedMediaType = "PHOTOS"
                } else {
                    resolvedMediaType = "NONE"
                }
            }

            ParsedExercise(
                sourceKey = sourceKey,
                id = id,
                name = name,
                equipmentRaw = equipmentRaw,
                category = category,
                level = level,
                bodyPart = bodyPart,
                force = force,
                mechanic = mechanic,
                instructions = instructions,
                mediaType = resolvedMediaType,
                mediaFiles = mediaFiles,
                muscles = muscles
            )
        } catch (_: Exception) {
            null
        }
    }
}

data class ImportReport(
    val source: String,
    val imported: Int,
    val skipped: Int,
    val noMedia: Int
)

class ExerciseImporter(
    private val exerciseDao: ExerciseDao,
    private val assetPackReader: AssetPackReader
) {

    suspend fun importAllPacks(): List<ImportReport> {
        val packFolders = assetPackReader.listPackFolders()
        val existingMeta = exerciseDao.getAllPackMeta().associateBy { it.source }
        val reports = mutableListOf<ImportReport>()

        // Find manifest source keys to detect removed packs
        val discoveredSources = mutableSetOf<String>()

        for (folder in packFolders) {
            val manifestJson = assetPackReader.readManifest(folder) ?: continue
            val manifest = try {
                ExerciseParser.parseManifest(manifestJson)
            } catch (_: Exception) {
                continue
            }
            discoveredSources.add(manifest.sourceKey)

            val currentMeta = existingMeta[manifest.sourceKey]
            if (currentMeta != null && currentMeta.dataVersion == manifest.dataVersion) {
                // Pack is unchanged, do not re-import
                continue
            }

            // Version changed or new pack: perform import
            val stream = assetPackReader.openExercisesStream(folder) ?: continue
            val exerciseRecords = mutableListOf<ExerciseRecordEntity>()
            val muscleEntities = mutableListOf<ExerciseMuscleEntity>()
            val mediaEntities = mutableListOf<ExerciseMediaEntity>()

            var importedCount = 0
            var skippedCount = 0
            var noMediaCount = 0

            BufferedReader(InputStreamReader(stream)).use { reader ->
                reader.lineSequence().forEach { line ->
                    if (line.isBlank()) return@forEach
                    val parsed = ExerciseParser.parseExerciseLine(
                        line = line,
                        sourceKey = manifest.sourceKey,
                        defaultMediaType = manifest.mediaType,
                        mediaFolder = manifest.mediaFolder,
                        mediaExists = { file -> assetPackReader.mediaExists(folder, manifest.mediaFolder, file) }
                    )

                    if (parsed == null) {
                        skippedCount++
                    } else {
                        importedCount++
                        if (parsed.mediaType == "NONE") {
                            noMediaCount++
                        }

                        val key = "${parsed.sourceKey}:${parsed.id}"
                        val instructionsJson = JSONArray(parsed.instructions).toString()
                        val normalizedEq = normalizeEquipment(parsed.equipmentRaw)

                        exerciseRecords.add(
                            ExerciseRecordEntity(
                                key = key,
                                source = parsed.sourceKey,
                                sourceId = parsed.id,
                                name = parsed.name,
                                nameSearch = parsed.name.lowercase(),
                                equipment = normalizedEq,
                                equipmentRaw = parsed.equipmentRaw,
                                category = parsed.category,
                                level = parsed.level,
                                bodyPart = parsed.bodyPart,
                                force = parsed.force,
                                mechanic = parsed.mechanic,
                                instructions = instructionsJson,
                                mediaType = parsed.mediaType
                            )
                        )

                        parsed.muscles.forEach { muscle ->
                            muscleEntities.add(
                                ExerciseMuscleEntity(
                                    exerciseKey = key,
                                    muscle = muscle.name,
                                    role = muscle.role
                                )
                            )
                        }

                        parsed.mediaFiles.forEachIndexed { index, file ->
                            mediaEntities.add(
                                ExerciseMediaEntity(
                                    exerciseKey = key,
                                    position = index,
                                    file = file
                                )
                            )
                        }
                    }
                }
            }

            val packMetaEntity = ExercisePackMetaEntity(
                source = manifest.sourceKey,
                dataVersion = manifest.dataVersion,
                displayName = manifest.displayName,
                mediaType = manifest.mediaType,
                mediaFolder = manifest.mediaFolder,
                packFolder = folder
            )

            exerciseDao.replaceSourcePack(
                meta = packMetaEntity,
                exercises = exerciseRecords,
                muscles = muscleEntities,
                media = mediaEntities
            )

            reports.add(
                ImportReport(
                    source = manifest.sourceKey,
                    imported = importedCount,
                    skipped = skippedCount,
                    noMedia = noMediaCount
                )
            )
        }

        // Clean up removed packs
        for ((existingSource, _) in existingMeta) {
            if (!discoveredSources.contains(existingSource)) {
                exerciseDao.deleteSourcePack(existingSource)
            }
        }

        return reports
    }
}
