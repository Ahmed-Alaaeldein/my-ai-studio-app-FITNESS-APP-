package com.example.recipes.bundled.domain

import com.example.customfoods.domain.BUNDLED_FOOD_ID_PREFIX
import com.example.recipes.domain.RecipeRuleIngredient
import com.example.recipes.domain.validateRecipeDraft
import java.io.BufferedReader

const val MAX_BUNDLED_JSONL_LINES = 500
val BUNDLED_KEY_REGEX = Regex("^[a-z0-9_]{1,64}$")

data class BundledPackManifest(
    val packId: String,
    val dataVersion: Int
)

data class BundledIngredientInput(
    val foodId: String,
    val name: String,
    val grams: Double
)

data class BundledRecipeInput(
    val key: String,
    val name: String,
    val servings: Int,
    val cookedWeightG: Double?,
    val ingredients: List<BundledIngredientInput>
) {
    val stableId: String get() = BUNDLED_FOOD_ID_PREFIX + key
}

data class BundledPackParseResult(
    val recipes: List<BundledRecipeInput>,
    val invalidLineCount: Int = 0,
    val duplicateKeyCount: Int = 0,
    val truncated: Boolean = false
) {
    val skippedCount: Int get() = invalidLineCount + duplicateKeyCount
}

object BundledPackParser {

    fun parseManifest(jsonText: String): BundledPackManifest? {
        val root = SimpleJsonReader.parseObject(jsonText) ?: return null
        val packId = (root["packId"] as? String)?.trim() ?: return null
        if (!BUNDLED_KEY_REGEX.matches(packId)) return null

        val version = asStrictInt(root["dataVersion"]) ?: return null
        if (version <= 0) return null

        return BundledPackManifest(packId = packId, dataVersion = version)
    }

    fun parseRecipesJsonl(jsonlText: String): BundledPackParseResult =
        jsonlText.reader().buffered().use { parseRecipesJsonl(it) }

    fun parseRecipesJsonl(reader: BufferedReader): BundledPackParseResult {
        val recipes = ArrayList<BundledRecipeInput>()
        val seenKeys = HashSet<String>()
        var lineCount = 0
        var invalidLineCount = 0
        var duplicateKeyCount = 0
        var truncated = false

        while (true) {
            val line = reader.readLine() ?: break
            lineCount++
            if (lineCount > MAX_BUNDLED_JSONL_LINES) {
                truncated = true
                break
            }
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            val parsed = parseRecipeLine(trimmed)
            if (parsed == null) {
                invalidLineCount++
            } else if (!seenKeys.add(parsed.key)) {
                duplicateKeyCount++
            } else {
                recipes.add(parsed)
            }
        }

        return BundledPackParseResult(
            recipes = recipes,
            invalidLineCount = invalidLineCount,
            duplicateKeyCount = duplicateKeyCount,
            truncated = truncated
        )
    }

    fun parseRecipeLine(line: String): BundledRecipeInput? {
        val root = SimpleJsonReader.parseObject(line) ?: return null

        val key = root["key"] as? String ?: return null
        if (!BUNDLED_KEY_REGEX.matches(key)) return null

        val name = (root["name"] as? String)?.trim() ?: return null
        if (name.isEmpty()) return null

        val servings = asStrictInt(root["servings"]) ?: return null

        val cookedWeightG: Double? = if (!root.containsKey("cookedWeightG") || root["cookedWeightG"] == null) {
            null
        } else {
            val w = asFiniteDouble(root["cookedWeightG"]) ?: return null
            if (w <= 0.0) return null
            w
        }

        val rawIngredients = root["ingredients"] as? List<*> ?: return null
        if (rawIngredients.isEmpty()) return null

        val ingredients = ArrayList<BundledIngredientInput>(rawIngredients.size)
        for (item in rawIngredients) {
            val obj = item as? Map<*, *> ?: return null
            val foodId = (obj["foodId"] as? String)?.trim() ?: return null
            if (foodId.isEmpty()) return null

            val rawIngName = obj["name"]
            val ingName = when (rawIngName) {
                null -> ""
                is String -> rawIngName.trim()
                else -> return null
            }

            val grams = asFiniteDouble(obj["grams"]) ?: return null
            if (grams <= 0.0) return null

            ingredients.add(
                BundledIngredientInput(
                    foodId = foodId,
                    name = ingName,
                    grams = grams
                )
            )
        }

        val ruleErrors = validateRecipeDraft(
            name = name,
            ingredients = ingredients.map { RecipeRuleIngredient(it.foodId, it.grams) },
            servings = servings,
            cookedWeightG = cookedWeightG,
            selfFoodId = BUNDLED_FOOD_ID_PREFIX + key
        )
        if (ruleErrors.isNotEmpty()) return null

        return BundledRecipeInput(
            key = key,
            name = name,
            servings = servings,
            cookedWeightG = cookedWeightG,
            ingredients = ingredients
        )
    }

    private fun asStrictInt(value: Any?): Int? {
        return when (value) {
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
            is Int -> value
            is Double -> {
                if (value.isFinite() && value % 1.0 == 0.0 && value >= Int.MIN_VALUE && value <= Int.MAX_VALUE) {
                    value.toInt()
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun asFiniteDouble(value: Any?): Double? {
        val d = when (value) {
            is Double -> value
            is Long -> value.toDouble()
            is Int -> value.toDouble()
            else -> return null
        }
        return if (d.isFinite()) d else null
    }
}

/**
 * Minimal pure-Kotlin RFC 8259 JSON reader so [BundledPackParser] has zero Android `org.json`
 * dependencies and runs cleanly in pure-JVM unit tests.
 */
private class SimpleJsonReader(private val input: String) {
    private var pos = 0

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parseObject(text: String): Map<String, Any?>? {
            return try {
                val reader = SimpleJsonReader(text)
                reader.skipWhitespace()
                if (reader.peek() != '{') return null
                val obj = reader.readObject()
                reader.skipWhitespace()
                if (reader.pos != text.length) return null
                obj as Map<String, Any?>
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null

    private fun nextChar(): Char {
        if (pos >= input.length) throw IllegalArgumentException("Unexpected EOF")
        return input[pos++]
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) {
            pos++
        }
    }

    private fun readValue(): Any? {
        skipWhitespace()
        return when (val ch = peek() ?: throw IllegalArgumentException("Unexpected EOF")) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> {
                expectLiteral("true")
                true
            }
            'f' -> {
                expectLiteral("false")
                false
            }
            'n' -> {
                expectLiteral("null")
                null
            }
            '-', in '0'..'9' -> readNumber()
            else -> throw IllegalArgumentException("Unexpected char: $ch")
        }
    }

    private fun readObject(): Map<String, Any?> {
        if (nextChar() != '{') throw IllegalArgumentException("Expected {")
        val map = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') throw IllegalArgumentException("Expected string key")
            val key = readString()
            skipWhitespace()
            if (nextChar() != ':') throw IllegalArgumentException("Expected :")
            val value = readValue()
            map[key] = value
            skipWhitespace()
            when (nextChar()) {
                ',' -> continue
                '}' -> return map
                else -> throw IllegalArgumentException("Expected , or }")
            }
        }
    }

    private fun readArray(): List<Any?> {
        if (nextChar() != '[') throw IllegalArgumentException("Expected [")
        val list = ArrayList<Any?>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(readValue())
            skipWhitespace()
            when (nextChar()) {
                ',' -> continue
                ']' -> return list
                else -> throw IllegalArgumentException("Expected , or ]")
            }
        }
    }

    private fun readString(): String {
        if (nextChar() != '"') throw IllegalArgumentException("Expected \"")
        val sb = StringBuilder()
        while (true) {
            val ch = nextChar()
            if (ch == '"') return sb.toString()
            if (ch.code < 0x20) throw IllegalArgumentException("Unescaped control char")
            if (ch == '\\') {
                when (val esc = nextChar()) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (pos + 4 > input.length) throw IllegalArgumentException("Bad unicode escape")
                        val hex = input.substring(pos, pos + 4)
                        pos += 4
                        sb.append(hex.toInt(16).toChar())
                    }
                    else -> throw IllegalArgumentException("Invalid escape: \\$esc")
                }
            } else {
                sb.append(ch)
            }
        }
    }

    private fun readNumber(): Number {
        val start = pos
        if (peek() == '-') pos++
        val intStart = pos
        if (peek() == '0') {
            pos++
        } else if (peek() in '1'..'9') {
            while (peek() in '0'..'9') pos++
        } else {
            throw IllegalArgumentException("Invalid number")
        }
        if (pos == intStart) throw IllegalArgumentException("Invalid number")

        var isFloat = false
        if (peek() == '.') {
            isFloat = true
            pos++
            val fracStart = pos
            while (peek() in '0'..'9') pos++
            if (pos == fracStart) throw IllegalArgumentException("Invalid fraction")
        }
        if (peek() == 'e' || peek() == 'E') {
            isFloat = true
            pos++
            if (peek() == '+' || peek() == '-') pos++
            val expStart = pos
            while (peek() in '0'..'9') pos++
            if (pos == expStart) throw IllegalArgumentException("Invalid exponent")
        }
        val raw = input.substring(start, pos)
        return if (!isFloat) {
            raw.toLongOrNull() ?: raw.toDouble()
        } else {
            raw.toDouble()
        }
    }

    private fun expectLiteral(literal: String) {
        if (!input.startsWith(literal, pos)) {
            throw IllegalArgumentException("Expected $literal")
        }
        pos += literal.length
    }
}
