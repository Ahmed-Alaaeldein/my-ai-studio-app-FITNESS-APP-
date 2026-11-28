package com.example.workouts.domain

fun normalizeEquipment(raw: String?): String {
    if (raw == null || raw.isBlank()) {
        return "none specified"
    }
    val cleaned = raw.trim().lowercase()
    return when (cleaned) {
        "body weight", "body only" -> "body weight"
        "cable" -> "cable"
        "leverage machine" -> "leverage machine"
        "assisted" -> "assisted"
        "medicine ball" -> "medicine ball"
        "stability ball", "exercise ball" -> "exercise ball"
        "band", "bands", "resistance band" -> "resistance band"
        "barbell", "olympic barbell" -> "barbell"
        "rope" -> "rope"
        "dumbbell" -> "dumbbell"
        "ez barbell", "e-z curl bar" -> "ez barbell"
        "sled machine" -> "sled machine"
        "kettlebell", "kettlebells" -> "kettlebell"
        "weighted" -> "weighted"
        "bosu ball" -> "bosu ball"
        "roller", "foam roll" -> "foam roller"
        "wheel roller" -> "wheel roller"
        "smith machine" -> "smith machine"
        "machine" -> "machine"
        "other" -> "other"
        else -> cleaned
    }
}
