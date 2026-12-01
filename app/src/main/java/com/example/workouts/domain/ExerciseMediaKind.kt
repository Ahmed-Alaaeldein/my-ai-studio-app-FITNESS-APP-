package com.example.workouts.domain

enum class ExerciseMediaKind(val dbValue: String) {
    GIF("GIF"),
    VIDEO("VIDEO"),
    PHOTOS("PHOTOS"),
    NONE("NONE")
}

fun resolveAnimatedMediaKind(filePath: String?): ExerciseMediaKind {
    if (filePath.isNullOrBlank()) return ExerciseMediaKind.NONE
    val trimmed = filePath.trim()
    val fileName = trimmed.substringAfterLast('/').substringAfterLast('\\')
    val dotIndex = fileName.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex >= fileName.length - 1) {
        return ExerciseMediaKind.NONE
    }
    return when (fileName.substring(dotIndex + 1).lowercase()) {
        "gif", "webp" -> ExerciseMediaKind.GIF
        "mp4" -> ExerciseMediaKind.VIDEO
        else -> ExerciseMediaKind.NONE
    }
}

fun resolveMediaKind(defaultMediaType: String?, fileName: String?): ExerciseMediaKind {
    if (fileName.isNullOrBlank()) return ExerciseMediaKind.NONE
    return when {
        defaultMediaType.equals("PHOTOS", ignoreCase = true) -> ExerciseMediaKind.PHOTOS
        defaultMediaType.equals("GIF", ignoreCase = true) -> resolveAnimatedMediaKind(fileName)
        else -> ExerciseMediaKind.NONE
    }
}

fun isVideoAssetPath(assetPath: String?): Boolean {
    return resolveAnimatedMediaKind(assetPath) == ExerciseMediaKind.VIDEO
}
