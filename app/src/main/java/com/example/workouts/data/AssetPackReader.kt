package com.example.workouts.data

import android.content.res.AssetManager
import java.io.InputStream

interface AssetPackReader {
    fun listPackFolders(): List<String>
    fun readManifest(folder: String): String?
    fun openExercisesStream(folder: String): InputStream?
    fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean
}

class AndroidAssetPackReader(
    private val assetManager: AssetManager,
    private val fileLister: (String) -> Array<String>? = { path -> assetManager.list(path) }
) : AssetPackReader {

    private val mediaFolderCache = mutableMapOf<String, Set<String>>()

    override fun listPackFolders(): List<String> {
        val rootEntries = fileLister("exercises") ?: return emptyList()
        val candidateFolders = rootEntries
            .map { it.substringBefore('/') }
            .filter { it.isNotBlank() }
            .distinct()

        return candidateFolders.filter { folder ->
            try {
                // If it contains a manifest.json, it is an exercise pack folder
                assetManager.open("exercises/$folder/manifest.json").close()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun readManifest(folder: String): String? {
        return try {
            assetManager.open("exercises/$folder/manifest.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    override fun openExercisesStream(folder: String): InputStream? {
        return try {
            assetManager.open("exercises/$folder/exercises.jsonl")
        } catch (_: Exception) {
            null
        }
    }

    override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean {
        val cacheKey = "$folder/$mediaFolder"
        val files = mediaFolderCache.getOrPut(cacheKey) {
            fileLister("exercises/$folder/$mediaFolder")?.toSet() ?: emptySet()
        }
        return fileName in files
    }
}
