package com.example.workouts.domain

/**
 * Builds the relative asset path for an exercise media asset.
 *
 * Example:
 *   packFolder: "my_pack_folder"
 *   mediaFolder: "images"
 *   file: "press_01.jpg"
 *   result: "exercises/my_pack_folder/images/press_01.jpg"
 */
fun buildMediaAssetPath(packFolder: String, mediaFolder: String, file: String): String {
    val cleanPack = packFolder.trim().trim('/')
    val cleanMedia = mediaFolder.trim().trim('/')
    val cleanFile = file.trim().trim('/')
    return if (cleanMedia.isEmpty()) {
        "exercises/$cleanPack/$cleanFile"
    } else {
        "exercises/$cleanPack/$cleanMedia/$cleanFile"
    }
}
