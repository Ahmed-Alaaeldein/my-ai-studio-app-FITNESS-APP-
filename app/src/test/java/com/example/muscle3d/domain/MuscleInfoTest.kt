package com.example.muscle3d.domain

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MuscleInfoTest {

    private fun loadRealMeshNames(): Set<String> {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("muscle3d/mesh_names.txt")
        ) { "Missing test resource muscle3d/mesh_names.txt" }
        return stream.bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
    }

    @Test
    fun `structural test - real muscle_info asset parses and conforms to schema without pinning counts or hashes`() {
        val context = RuntimeEnvironment.getApplication()
        val source = AssetManagerMuscleInfoSource(context)
        val loaded = runBlocking { withTimeout(10_000L) { source.readMuscleInfoJson() } }
        assertTrue("Expected muscle_info.json asset to be found, got $loaded", loaded is MuscleInfoLoadResult.Found)

        val parsed = MuscleInfoParser.parse((loaded as MuscleInfoLoadResult.Found).jsonText)
        assertTrue("Expected muscle_info.json to parse cleanly, got $parsed", parsed is MuscleInfoResult.Success)
        val map = (parsed as MuscleInfoResult.Success).map

        assertTrue("Version must be positive", map.version > 0)
        assertTrue("Note must not be blank", map.note.isNotBlank())
        assertTrue("Muscles map must not be empty", map.muscles.isNotEmpty())

        val realMeshNames = loadRealMeshNames()
        val missingStems = mutableListOf<String>()

        for ((stem, entry) in map.muscles) {
            assertTrue("Stem '$stem' must not be blank", stem.isNotBlank())
            assertTrue("Entry for '$stem' must have non-blank name", entry.name.isNotBlank())
            assertTrue("Entry for '$stem' must have non-blank origin", entry.origin.isNotBlank())
            assertTrue("Entry for '$stem' must have non-blank insertion", entry.insertion.isNotBlank())
            assertTrue("Entry for '$stem' must have non-blank action", entry.action.isNotBlank())

            // Every stem in muscle_info must map to at least one real mesh node in mesh_names.txt
            val stemMatchesMesh = stem in realMeshNames ||
                "$stem.l" in realMeshNames ||
                "$stem.r" in realMeshNames
            if (!stemMatchesMesh) {
                missingStems.add(stem)
            }
        }

        assertTrue("All stems in muscle_info.json must exist in mesh_names.txt. Missing: $missingStems", missingStems.isEmpty())
    }

    @Test
    fun `stemOf extracts stems stripping trailing dot l and dot r while preserving parentheses`() {
        assertEquals("Biceps brachii", MuscleInfo.stemOf("Biceps brachii.l"))
        assertEquals("Biceps brachii", MuscleInfo.stemOf("Biceps brachii.r"))
        assertEquals("(Adductor minimus)", MuscleInfo.stemOf("(Adductor minimus).l"))
        assertEquals("(Adductor minimus)", MuscleInfo.stemOf("(Adductor minimus).r"))
        assertEquals("(Adductor minimus)", MuscleInfo.stemOf("(Adductor minimus)"))
        assertEquals("Latissimus dorsi muscle", MuscleInfo.stemOf("Latissimus dorsi muscle"))
        assertEquals("Muscle.custom", MuscleInfo.stemOf("Muscle.custom"))
    }

    @Test
    fun `entryForMesh resolves correctly with dot l dot r and parenthesis meshes`() {
        val inlineMap = MuscleInfoMap(
            version = 1,
            note = "Test note",
            muscles = mapOf(
                "Biceps brachii" to MuscleInfoEntry(
                    name = "Biceps brachii",
                    origin = "Scapula",
                    insertion = "Radius",
                    action = "Flexes elbow"
                ),
                "(Adductor minimus)" to MuscleInfoEntry(
                    name = "Adductor minimus",
                    origin = "Inferior pubic ramus",
                    insertion = "Femur",
                    action = "Adducts thigh"
                )
            )
        )

        val bicepsLeft = inlineMap.entryForMesh("Biceps brachii.l")
        assertNotNull(bicepsLeft)
        assertEquals("Biceps brachii", bicepsLeft?.name)

        val bicepsRight = inlineMap.entryForMesh("Biceps brachii.r")
        assertNotNull(bicepsRight)
        assertEquals("Biceps brachii", bicepsRight?.name)

        val adductorLeft = inlineMap.entryForMesh("(Adductor minimus).l")
        assertNotNull(adductorLeft)
        assertEquals("Adductor minimus", adductorLeft?.name)

        val unknown = inlineMap.entryForMesh("Unknown mesh.l")
        assertNull(unknown)
    }

    @Test
    fun `parser rejects corrupt or malformed JSON with MalformedJson failure`() {
        val resultSyntax = MuscleInfoParser.parse("{ not json")
        assertTrue(resultSyntax is MuscleInfoResult.Failure && resultSyntax.error is MuscleInfoError.MalformedJson)

        val resultEmpty = MuscleInfoParser.parse("")
        assertTrue(resultEmpty is MuscleInfoResult.Failure && resultEmpty.error is MuscleInfoError.MalformedJson)

        val resultMissingMuscles = MuscleInfoParser.parse("""{"version": 1, "note": "missing muscles"}""")
        assertTrue(resultMissingMuscles is MuscleInfoResult.Failure && resultMissingMuscles.error is MuscleInfoError.MalformedJson)
    }

    @Test
    fun `loader returns Missing failure when asset does not exist`() {
        val fakeSource = object : MuscleInfoSource {
            override val assetPath: String = "muscles/non_existent.json"
            override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult =
                MuscleInfoLoadResult.Missing("muscles/non_existent.json")
        }
        val provider = CachedMuscleInfoProvider(fakeSource)
        val result = runBlocking { withTimeout(10_000L) { provider.getMuscleInfo() } }
        assertTrue(result is MuscleInfoResult.Failure && result.error is MuscleInfoError.Missing)
    }

    @Test
    fun `provider caches result and calls source only once on multiple invocations`() {
        val sourceReadCount = AtomicInteger(0)
        val fakeSource = object : MuscleInfoSource {
            override val assetPath: String = "muscles/cached_test.json"
            override suspend fun readMuscleInfoJson(): MuscleInfoLoadResult {
                sourceReadCount.incrementAndGet()
                return MuscleInfoLoadResult.Found(
                    """
                    {
                      "version": 1,
                      "note": "Cached test",
                      "muscles": {
                        "Deltoid": {
                          "name": "Deltoid",
                          "origin": "Clavicle and scapula",
                          "insertion": "Humerus",
                          "action": "Abducts arm"
                        }
                      }
                    }
                    """.trimIndent()
                )
            }
        }

        val provider = CachedMuscleInfoProvider(fakeSource)
        val firstResult = runBlocking { withTimeout(10_000L) { provider.getMuscleInfo() } }
        val secondResult = runBlocking { withTimeout(10_000L) { provider.getMuscleInfo() } }

        assertEquals(1, sourceReadCount.get())
        assertTrue(firstResult is MuscleInfoResult.Success)
        assertTrue(secondResult is MuscleInfoResult.Success)
        assertSame((firstResult as MuscleInfoResult.Success).map, (secondResult as MuscleInfoResult.Success).map)
    }
}
