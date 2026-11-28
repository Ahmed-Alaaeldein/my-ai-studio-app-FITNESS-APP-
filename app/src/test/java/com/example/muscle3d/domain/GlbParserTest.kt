package com.example.muscle3d.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class GlbParserTest {

    private fun buildSyntheticGlb(
        json: String,
        magic: Int = GlbParser.GLB_MAGIC,
        version: Int = GlbParser.GLB_VERSION_2,
        chunkType: Int = GlbParser.CHUNK_TYPE_JSON,
        declaredLengthOverride: Int? = null,
        chunkLengthOverride: Int? = null
    ): ByteArray {
        val rawJsonBytes = json.toByteArray(StandardCharsets.UTF_8)
        val paddedLength = ((rawJsonBytes.size + 3) / 4) * 4
        val paddedJson = ByteArray(paddedLength) { idx ->
            if (idx < rawJsonBytes.size) rawJsonBytes[idx] else 0x20.toByte()
        }
        val totalLength = GlbParser.HEADER_BYTES + GlbParser.CHUNK_HEADER_BYTES + paddedLength
        val buffer = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(magic)
        buffer.putInt(version)
        buffer.putInt(declaredLengthOverride ?: totalLength)
        buffer.putInt(chunkLengthOverride ?: paddedLength)
        buffer.putInt(chunkType)
        buffer.put(paddedJson)
        return buffer.array()
    }

    @Test
    fun `Check A - parses valid multi-mesh GLB with indexed, non-indexed, and strip primitives`() {
        val json = """
            {
              "asset": { "version": "2.0" },
              "accessors": [
                { "count": 9 },
                { "count": 12 },
                { "count": 6 },
                { "count": 5 }
              ],
              "meshes": [
                {
                  "name": "MeshA",
                  "primitives": [
                    { "attributes": { "POSITION": 0 }, "indices": 1 }
                  ]
                },
                {
                  "name": "MeshB",
                  "primitives": [
                    { "attributes": { "POSITION": 2 } },
                    { "attributes": { "POSITION": 3 }, "mode": 5 }
                  ]
                }
              ],
              "nodes": [
                { "name": "RootContainer", "children": [1, 2] },
                { "name": "Pectoralis_Major_L", "mesh": 0 },
                { "name": "Deltoid_Anterior_R", "mesh": 1 }
              ]
            }
        """.trimIndent()

        val result = GlbParser.parse(buildSyntheticGlb(json))
        assertTrue("Expected Success, got $result", result is GlbParseResult.Success)
        val meta = (result as GlbParseResult.Success).metadata

        // RootContainer has no mesh -> only 2 renderable mesh nodes
        assertEquals(2, meta.meshCount)
        assertEquals(listOf("Pectoralis_Major_L", "Deltoid_Anterior_R"), meta.nodeNames)
        assertEquals(listOf(1, 2), meta.meshNodes.map { it.nodeIndex })
        // Mesh 0: 12 indices / 3 = 4 tris. Mesh 1: (6 / 3 = 2) + (5 - 2 = 3 strip) = 5 tris. Total = 9
        assertEquals(9, meta.triangleCount)
        assertTrue(meta.extensionsRequired.isEmpty())
        assertTrue(meta.extensionsUsed.isEmpty())
    }

    @Test
    fun `Check A - preserves duplicate raw node names, unicode names, and unnamed nodes verbatim`() {
        val json = """
            {
              "asset": { "version": "2.0" },
              "accessors": [
                { "count": 6 }
              ],
              "meshes": [
                { "primitives": [ { "attributes": { "POSITION": 0 } } ] }
              ],
              "nodes": [
                { "name": "Biceps_Brachii", "mesh": 0 },
                { "name": "Biceps_Brachii", "mesh": 0 },
                { "name": "عضلة الصدر \u2014 Pectoralis \u03b1", "mesh": 0 },
                { "name": "三角筋_R", "mesh": 0 },
                { "mesh": 0 }
              ]
            }
        """.trimIndent()

        val result = GlbParser.parse(buildSyntheticGlb(json))
        assertTrue("Expected Success, got $result", result is GlbParseResult.Success)
        val meta = (result as GlbParseResult.Success).metadata

        assertEquals(5, meta.meshCount)
        assertEquals(10, meta.triangleCount)
        assertEquals(
            listOf(
                "Biceps_Brachii",
                "Biceps_Brachii",
                "عضلة الصدر — Pectoralis α",
                "三角筋_R",
                ""
            ),
            meta.nodeNames
        )
        assertEquals(listOf(0, 1, 2, 3, 4), meta.meshNodes.map { it.nodeIndex })
    }

    @Test
    fun `Check A - empty, truncated, wrong magic, missing JSON chunk, and malformed JSON return typed errors`() {
        assertEquals(
            GlbParseResult.Failure(GlbParseError.EmptyInput),
            GlbParser.parse(ByteArray(0))
        )

        assertEquals(
            GlbParseResult.Failure(GlbParseError.TruncatedHeader),
            GlbParser.parse(byteArrayOf(0x67, 0x6C, 0x54, 0x46, 0x02))
        )

        val wrongMagic = buildSyntheticGlb("""{"asset":{"version":"2.0"}}""", magic = 0x12345678)
        assertEquals(
            GlbParseResult.Failure(GlbParseError.WrongMagic(0x12345678)),
            GlbParser.parse(wrongMagic)
        )

        val valid = buildSyntheticGlb("""{"asset":{"version":"2.0"},"nodes":[],"meshes":[]}""")
        val truncatedPayload = valid.copyOf(valid.size - 6)
        assertEquals(
            GlbParseResult.Failure(GlbParseError.TruncatedChunk),
            GlbParser.parse(truncatedPayload)
        )

        val badChunkLength = buildSyntheticGlb(
            """{"asset":{"version":"2.0"}}""",
            chunkLengthOverride = 9999
        )
        assertEquals(
            GlbParseResult.Failure(GlbParseError.TruncatedChunk),
            GlbParser.parse(badChunkLength)
        )

        val nonJsonChunk = buildSyntheticGlb(
            """{"asset":{"version":"2.0"}}""",
            chunkType = 0x004E4942 // BIN instead of JSON
        )
        assertEquals(
            GlbParseResult.Failure(GlbParseError.MissingJsonChunk),
            GlbParser.parse(nonJsonChunk)
        )

        val malformedJson = buildSyntheticGlb("""{"asset": [ broken """)
        assertEquals(
            GlbParseResult.Failure(GlbParseError.MalformedJson),
            GlbParser.parse(malformedJson)
        )
    }

    @Test
    fun `Check A - returns extensionsRequired and extensionsUsed and rejects Draco and meshopt compression`() {
        val benignJson = """
            {
              "asset": { "version": "2.0" },
              "extensionsUsed": ["KHR_materials_unlit", "KHR_materials_ior"],
              "extensionsRequired": ["KHR_materials_unlit"],
              "accessors": [{ "count": 3 }],
              "meshes": [{ "primitives": [{ "attributes": { "POSITION": 0 } }] }],
              "nodes": [{ "name": "Soleus_L", "mesh": 0 }]
            }
        """.trimIndent()

        val benignResult = GlbParser.parse(buildSyntheticGlb(benignJson))
        assertTrue(benignResult is GlbParseResult.Success)
        val meta = (benignResult as GlbParseResult.Success).metadata
        assertEquals(listOf("KHR_materials_unlit"), meta.extensionsRequired)
        assertEquals(listOf("KHR_materials_unlit", "KHR_materials_ior"), meta.extensionsUsed)

        val dracoJson = """
            {
              "asset": { "version": "2.0" },
              "extensionsUsed": ["KHR_draco_mesh_compression", "KHR_materials_unlit"],
              "extensionsRequired": ["KHR_draco_mesh_compression"]
            }
        """.trimIndent()
        val dracoResult = GlbParser.parse(buildSyntheticGlb(dracoJson))
        assertEquals(
            GlbParseResult.Failure(
                GlbParseError.UnsupportedCompression(
                    unsupportedExtensions = listOf(GlbParser.EXT_DRACO),
                    extensionsRequired = listOf(GlbParser.EXT_DRACO),
                    extensionsUsed = listOf(GlbParser.EXT_DRACO, "KHR_materials_unlit")
                )
            ),
            dracoResult
        )

        val meshoptJson = """
            {
              "asset": { "version": "2.0" },
              "extensionsUsed": ["EXT_meshopt_compression"],
              "extensionsRequired": ["EXT_meshopt_compression"]
            }
        """.trimIndent()
        val meshoptResult = GlbParser.parse(buildSyntheticGlb(meshoptJson))
        assertEquals(
            GlbParseResult.Failure(
                GlbParseError.UnsupportedCompression(
                    unsupportedExtensions = listOf(GlbParser.EXT_MESHOPT),
                    extensionsRequired = listOf(GlbParser.EXT_MESHOPT),
                    extensionsUsed = listOf(GlbParser.EXT_MESHOPT)
                )
            ),
            meshoptResult
        )
    }

    @Test
    fun `FrameTimeWindow computes rolling 120-frame average accurately`() {
        val window = FrameTimeWindow(windowSize = 120)
        assertEquals(null, window.averageMs())
        repeat(120) { window.recordFrameMs(16.0) }
        assertEquals(16.0, window.averageMs()!!, 1e-6)

        // Push 120 new frames of 8.0 ms -> old 16.0 ms samples evicted completely
        repeat(120) { window.recordFrameMs(8.0) }
        assertEquals(8.0, window.averageMs()!!, 1e-6)
    }
}
