package com.example.routines.domain

object RoutineNaming {

    fun computeDuplicateRoutineName(
        baseName: String,
        existingNames: List<String>,
        copyLabel: String = "copy"
    ): String {
        val trimmed = baseName.trim()
        val candidateFirst = "$trimmed $copyLabel"
        if (!existingNames.any { it.trim().equals(candidateFirst, ignoreCase = true) }) {
            return if (candidateFirst.length > 60) candidateFirst.take(60).trim() else candidateFirst
        }

        var counter = 2
        while (true) {
            val candidate = "$trimmed $copyLabel $counter"
            val effective = if (candidate.length > 60) candidate.take(60).trim() else candidate
            if (!existingNames.any { it.trim().equals(effective, ignoreCase = true) }) {
                return effective
            }
            counter++
        }
    }
}
