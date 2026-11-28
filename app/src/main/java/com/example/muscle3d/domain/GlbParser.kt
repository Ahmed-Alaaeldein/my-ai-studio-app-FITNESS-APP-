package com.example.muscle3d.domain

import java.nio.charset.StandardCharsets

/**
 * A single glTF node that references a renderable mesh.
 *
 * [nodeIndex] is the 0-based index in the glTF `nodes` array (unique even when two nodes
 * share the same [rawName]).
 */
data class GlbMeshNode(
    val nodeIndex: Int,
    val meshIndex: Int,
    val rawName: String,
    val triangleCount: Int
)

/**
 * Parsed metadata extracted purely from a binary GLB's JSON chunk without Filament or Android APIs.
 */
data class GlbMetadata(
    val meshNodes: List<GlbMeshNode>,
    val meshCount: Int,
    val triangleCount: Int,
    val extensionsRequired: List<String>,
    val extensionsUsed: List<String>
) {
    val nodeNames: List<String>
        get() = meshNodes.map { it.rawName }
}

sealed interface GlbParseError {
    data object EmptyInput : GlbParseError
    data object TruncatedHeader : GlbParseError
    data class WrongMagic(val actualMagic: Int) : GlbParseError
    data class UnsupportedVersion(val version: Int) : GlbParseError
    data object TruncatedChunk : GlbParseError
    data object MissingJsonChunk : GlbParseError
    data object MalformedJson : GlbParseError
    data class UnsupportedCompression(
        val unsupportedExtensions: List<String>,
        val extensionsRequired: List<String>,
        val extensionsUsed: List<String>
    ) : GlbParseError
}

sealed interface GlbParseResult {
    data class Success(val metadata: GlbMetadata) : GlbParseResult
    data class Failure(val error: GlbParseError) : GlbParseResult
}

/**
 * Pure Kotlin GLB (glTF 2.0 binary container) metadata parser.
 * Has zero dependency on Filament or Android framework classes.
 */
object GlbParser {
    const val GLB_MAGIC: Int = 0x46546C67 // "glTF" little-endian
    const val GLB_VERSION_2: Int = 2
    const val CHUNK_TYPE_JSON: Int = 0x4E4F534A // "JSON" little-endian
    const val HEADER_BYTES: Int = 12
    const val CHUNK_HEADER_BYTES: Int = 8

    const val EXT_DRACO: String = "KHR_draco_mesh_compression"
    const val EXT_MESHOPT: String = "EXT_meshopt_compression"

    val UNSUPPORTED_COMPRESSION_EXTENSIONS: Set<String> = setOf(
        EXT_DRACO,
        EXT_MESHOPT
    )

    private const val MODE_TRIANGLES = 4
    private const val MODE_TRIANGLE_STRIP = 5
    private const val MODE_TRIANGLE_FAN = 6

    fun parse(bytes: ByteArray): GlbParseResult {
        if (bytes.isEmpty()) {
            return GlbParseResult.Failure(GlbParseError.EmptyInput)
        }
        if (bytes.size < HEADER_BYTES) {
            return GlbParseResult.Failure(GlbParseError.TruncatedHeader)
        }

        val magic = readUInt32LE(bytes, 0)
        if (magic != GLB_MAGIC) {
            return GlbParseResult.Failure(GlbParseError.WrongMagic(magic))
        }

        val version = readUInt32LE(bytes, 4)
        if (version != GLB_VERSION_2) {
            return GlbParseResult.Failure(GlbParseError.UnsupportedVersion(version))
        }

        val declaredLength = readUInt32LELong(bytes, 8)
        if (declaredLength < HEADER_BYTES + CHUNK_HEADER_BYTES || declaredLength > bytes.size.toLong()) {
            return GlbParseResult.Failure(GlbParseError.TruncatedChunk)
        }

        if (bytes.size < HEADER_BYTES + CHUNK_HEADER_BYTES) {
            return GlbParseResult.Failure(GlbParseError.TruncatedChunk)
        }

        val chunkLength = readUInt32LELong(bytes, HEADER_BYTES)
        val chunkType = readUInt32LE(bytes, HEADER_BYTES + 4)
        if (chunkType != CHUNK_TYPE_JSON) {
            return GlbParseResult.Failure(GlbParseError.MissingJsonChunk)
        }

        val jsonStart = HEADER_BYTES + CHUNK_HEADER_BYTES
        val jsonEnd = jsonStart.toLong() + chunkLength
        if (chunkLength <= 0L || jsonEnd > declaredLength || jsonEnd > bytes.size.toLong()) {
            return GlbParseResult.Failure(GlbParseError.TruncatedChunk)
        }

        val jsonText = String(bytes, jsonStart, chunkLength.toInt(), StandardCharsets.UTF_8).trim()
        if (jsonText.isEmpty()) {
            return GlbParseResult.Failure(GlbParseError.MalformedJson)
        }

        val root = try {
            SimpleJsonParser(jsonText).parseRootObject()
        } catch (_: Exception) {
            return GlbParseResult.Failure(GlbParseError.MalformedJson)
        } ?: return GlbParseResult.Failure(GlbParseError.MalformedJson)

        val extensionsRequired = extractStringList(root["extensionsRequired"])
        val extensionsUsed = extractStringList(root["extensionsUsed"])

        val unsupportedRequired = extensionsRequired.filter { it in UNSUPPORTED_COMPRESSION_EXTENSIONS }
        if (unsupportedRequired.isNotEmpty()) {
            return GlbParseResult.Failure(
                GlbParseError.UnsupportedCompression(
                    unsupportedExtensions = unsupportedRequired,
                    extensionsRequired = extensionsRequired,
                    extensionsUsed = extensionsUsed
                )
            )
        }

        val accessorCounts = extractAccessorCounts(root["accessors"])
        val meshTriangles = extractMeshTriangles(root["meshes"], accessorCounts)
        val meshNodes = extractMeshNodes(root["nodes"], meshTriangles)

        val totalTriangles = if (meshNodes.isNotEmpty()) {
            meshNodes.sumOf { it.triangleCount }
        } else {
            meshTriangles.sum()
        }

        return GlbParseResult.Success(
            GlbMetadata(
                meshNodes = meshNodes,
                meshCount = meshNodes.size,
                triangleCount = totalTriangles,
                extensionsRequired = extensionsRequired,
                extensionsUsed = extensionsUsed
            )
        )
    }

    private fun extractStringList(value: Any?): List<String> {
        val list = value as? List<*> ?: return emptyList()
        return list.mapNotNull { it as? String }
    }

    private fun extractAccessorCounts(value: Any?): List<Int> {
        val accessors = value as? List<*> ?: return emptyList()
        return accessors.map { entry ->
            val obj = entry as? Map<*, *>
            (obj?.get("count") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        }
    }

    private fun extractMeshTriangles(value: Any?, accessorCounts: List<Int>): List<Int> {
        val meshes = value as? List<*> ?: return emptyList()
        return meshes.map { meshEntry ->
            val meshObj = meshEntry as? Map<*, *> ?: return@map 0
            val primitives = meshObj["primitives"] as? List<*> ?: return@map 0
            var meshTriCount = 0
            for (primEntry in primitives) {
                val primObj = primEntry as? Map<*, *> ?: continue
                val mode = (primObj["mode"] as? Number)?.toInt() ?: MODE_TRIANGLES
                val indicesAccessor = (primObj["indices"] as? Number)?.toInt()
                val elementCount = if (indicesAccessor != null && indicesAccessor in accessorCounts.indices) {
                    accessorCounts[indicesAccessor]
                } else {
                    val attributes = primObj["attributes"] as? Map<*, *>
                    val posAccessor = (attributes?.get("POSITION") as? Number)?.toInt()
                    if (posAccessor != null && posAccessor in accessorCounts.indices) {
                        accessorCounts[posAccessor]
                    } else {
                        0
                    }
                }
                meshTriCount += when (mode) {
                    MODE_TRIANGLES -> elementCount / 3
                    MODE_TRIANGLE_STRIP, MODE_TRIANGLE_FAN -> (elementCount - 2).coerceAtLeast(0)
                    else -> 0
                }
            }
            meshTriCount
        }
    }

    private fun extractMeshNodes(value: Any?, meshTriangles: List<Int>): List<GlbMeshNode> {
        val nodes = value as? List<*> ?: return emptyList()
        val result = mutableListOf<GlbMeshNode>()
        nodes.forEachIndexed { nodeIndex, nodeEntry ->
            val nodeObj = nodeEntry as? Map<*, *> ?: return@forEachIndexed
            val meshIdx = (nodeObj["mesh"] as? Number)?.toInt() ?: return@forEachIndexed
            if (meshIdx !in meshTriangles.indices) return@forEachIndexed
            val rawName = nodeObj["name"] as? String ?: ""
            result.add(
                GlbMeshNode(
                    nodeIndex = nodeIndex,
                    meshIndex = meshIdx,
                    rawName = rawName,
                    triangleCount = meshTriangles[meshIdx]
                )
            )
        }
        return result
    }

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readUInt32LELong(bytes: ByteArray, offset: Int): Long {
        return readUInt32LE(bytes, offset).toLong() and 0xFFFFFFFFL
    }
}

/**
 * Minimal RFC 8259 JSON parser in pure Kotlin so [GlbParser] works in plain JVM unit tests
 * without Android `org.json` stubs or Robolectric.
 */
private class SimpleJsonParser(private val src: String) {
    private var pos: Int = 0

    fun parseRootObject(): Map<String, Any?>? {
        skipWhitespace()
        if (pos >= src.length || src[pos] != '{') return null
        val obj = parseObject()
        skipWhitespace()
        if (pos != src.length) return null
        return obj
    }

    private fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected char '${src[pos]}' at $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        expect('{')
        skipWhitespace()
        val result = LinkedHashMap<String, Any?>()
        if (peek('}')) {
            pos++
            return result
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            expect(':')
            val value = parseValue()
            result[key] = value
            skipWhitespace()
            if (peek(',')) {
                pos++
            } else if (peek('}')) {
                pos++
                return result
            } else {
                throw IllegalArgumentException("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        expect('[')
        skipWhitespace()
        val result = ArrayList<Any?>()
        if (peek(']')) {
            pos++
            return result
        }
        while (true) {
            result.add(parseValue())
            skipWhitespace()
            if (peek(',')) {
                pos++
            } else if (peek(']')) {
                pos++
                return result
            } else {
                throw IllegalArgumentException("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw IllegalArgumentException("Truncated unicode escape")
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                    }
                }
                else -> {
                    if (ch.code < 0x20) throw IllegalArgumentException("Unescaped control char")
                    sb.append(ch)
                }
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (peek('-')) pos++
        if (pos >= src.length || src[pos] !in '0'..'9') {
            throw IllegalArgumentException("Invalid number at $start")
        }
        if (src[pos] == '0') {
            pos++
        } else {
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        var isFloat = false
        if (peek('.')) {
            isFloat = true
            pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid fraction at $pos")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (peek('e') || peek('E')) {
            isFloat = true
            pos++
            if (peek('+') || peek('-')) pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid exponent at $pos")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val token = src.substring(start, pos)
        return if (isFloat) {
            token.toDouble()
        } else {
            token.toLongOrNull() ?: token.toDouble()
        }
    }

    private fun parseLiteral(literal: String, result: Any?): Any? {
        if (!src.startsWith(literal, pos)) {
            throw IllegalArgumentException("Expected '$literal' at $pos")
        }
        pos += literal.length
        return result
    }

    private fun skipWhitespace() {
        while (pos < src.length) {
            when (src[pos]) {
                ' ', '\t', '\r', '\n' -> pos++
                else -> return
            }
        }
    }

    private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

    private fun expect(expected: Char) {
        if (pos >= src.length || src[pos] != expected) {
            throw IllegalArgumentException("Expected '$expected' at $pos")
        }
        pos++
    }
}
