package com.example.workouts.domain

private val MINOR_WORDS = setOf(
    "a", "an", "and", "at", "for", "in", "of", "on", "or", "the", "to", "vs", "with"
)

private val DELIMITERS = charArrayOf(' ', '-', '/', '(')

fun toDisplayExerciseName(name: String): String {
    if (name.isEmpty() || name.any { it.isUpperCase() }) {
        return name
    }
    return formatTitleCase(name, respectMinorWords = true)
}

fun toDisplayLabel(text: String): String {
    if (text.isEmpty()) {
        return text
    }
    return formatTitleCase(text, respectMinorWords = false)
}

private fun formatTitleCase(input: String, respectMinorWords: Boolean): String {
    val result = StringBuilder(input.length)
    var i = 0
    while (i < input.length) {
        val c = input[i]
        val isWordStart = (i == 0) || (input[i - 1] in DELIMITERS)
        if (isWordStart && c.isLetter()) {
            var end = i
            while (end < input.length && input[end] !in DELIMITERS && input[end] != ')' && input[end] != ',' && input[end] != '.') {
                end++
            }
            val word = input.substring(i, end)
            val isFirstWord = (i == 0)
            val isAfterParen = (i > 0 && input[i - 1] == '(')

            if (respectMinorWords && !isFirstWord && !isAfterParen && word.lowercase() in MINOR_WORDS) {
                result.append(word.lowercase())
            } else {
                result.append(word.replaceFirstChar { it.uppercaseChar() })
            }
            i = end
        } else {
            result.append(c)
            i++
        }
    }
    return result.toString()
}
