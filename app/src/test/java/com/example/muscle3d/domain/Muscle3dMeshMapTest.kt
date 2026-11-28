package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.runBlocking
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Muscle3dMeshMapTest {

    private fun loadRealMeshNames(): Set<String> {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("muscle3d/mesh_names.txt")
        ) { "Missing test resource muscle3d/mesh_names.txt" }
        return stream.bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
    }

    private fun loadRealAssetMeshMap(): Muscle3dMeshMap {
        val context = RuntimeEnvironment.getApplication()
        val source = AssetManagerMeshMapSource(context)
        val loaded = runBlocking { source.readMeshMapJson() }
        assertTrue("Expected real asset to be found, got $loaded", loaded is Muscle3dMeshMapLoadResult.Found)
        val parsed = Muscle3dMeshMapParser.parse((loaded as Muscle3dMeshMapLoadResult.Found).jsonText)
        assertTrue("Expected real mesh map JSON to parse cleanly, got $parsed", parsed is Muscle3dMeshMapResult.Success)
        return (parsed as Muscle3dMeshMapResult.Success).meshMap
    }

    @Test
    fun `Check A - real asset JSON parses via org_json and matches all 18 regions and 476 mesh_names`() {
        val realMeshNames = loadRealMeshNames()
        assertEquals(476, realMeshNames.size)

        val meshMap = loadRealAssetMeshMap()
        assertEquals(1, meshMap.version)
        assertEquals("muscles_male.glb", meshMap.model)

        // Every one of the 18 MuscleRegion values is present with >= 1 mesh and both .l and .r sides
        assertEquals(18, MuscleRegion.entries.size)
        for (region in MuscleRegion.entries) {
            val meshes = meshMap.meshesOf(region)
            assertTrue("Region $region must have at least one mapped mesh", meshes.isNotEmpty())
            assertTrue(
                "Region $region should include left (.l) meshes",
                meshes.any { it.endsWith(".l") }
            )
            assertTrue(
                "Region $region should include right (.r) meshes",
                meshes.any { it.endsWith(".r") }
            )
        }

        // Every mapped name appears in mesh_names.txt (zero typos, zero stray names)
        assertEquals(300, meshMap.mappedCount)
        val missingMapped = meshMap.allMappedNames.filter { it !in realMeshNames }
        assertEquals("Mapped names missing from mesh_names.txt: $missingMapped", emptyList<String>(), missingMapped)

        // Every unmapped name appears in mesh_names.txt, zero overlap, full 476 partition
        assertEquals(176, meshMap.unmappedNames.size)
        val unmappedSet = meshMap.unmappedNames.toSet()
        assertEquals("Unmapped list must not contain duplicates", meshMap.unmappedNames.size, unmappedSet.size)
        assertTrue(
            "Mapped and unmapped must not overlap",
            meshMap.allMappedNames.intersect(unmappedSet).isEmpty()
        )
        assertEquals(realMeshNames, meshMap.allMappedNames + unmappedSet)
    }

    @Test
    fun `Check A - regionOf resolves representative mapped meshes and returns null for unmapped or unknown`() {
        val meshMap = loadRealAssetMeshMap()

        assertEquals(MuscleRegion.BICEPS, meshMap.regionOf("Long head of biceps brachii.l"))
        assertEquals(MuscleRegion.BICEPS, meshMap.regionOf("Short head of biceps brachii.r"))
        assertEquals(MuscleRegion.UPPER_BACK, meshMap.regionOf("Latissimus dorsi muscle.r"))
        assertEquals(MuscleRegion.GLUTEAL, meshMap.regionOf("Gluteus maximus muscle.l"))
        assertEquals(MuscleRegion.QUADRICEPS, meshMap.regionOf("Rectus femoris muscle.r"))
        assertEquals(MuscleRegion.CHEST, meshMap.regionOf("Clavicular head of pectoralis major muscle.l"))
        assertEquals(MuscleRegion.TRICEPS, meshMap.regionOf("Long head of triceps brachii.r"))
        assertEquals(MuscleRegion.HIP_FLEXORS, meshMap.regionOf("Iliacus muscle.l"))
        assertEquals(MuscleRegion.HIP_FLEXORS, meshMap.regionOf("Psoas major.r"))
        assertEquals(MuscleRegion.HIP_FLEXORS, meshMap.regionOf("Sartorius muscle.l"))

        val sampleUnmapped = meshMap.unmappedNames.first()
        assertNull("Unmapped mesh '$sampleUnmapped' must return null", meshMap.regionOf(sampleUnmapped))
        assertNull("Unknown mesh must return null", meshMap.regionOf("Does not exist.l"))
    }

    @Test
    fun `Check A - parser returns typed errors for malformed JSON, invalid schema, unknown region, and duplicates`() {
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.MalformedJson),
            Muscle3dMeshMapParser.parse("{ not valid json")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.MalformedJson),
            Muscle3dMeshMapParser.parse("   ")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema),
            Muscle3dMeshMapParser.parse("""{"version":1}""")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.InvalidSchema),
            Muscle3dMeshMapParser.parse("""{"regions":{}}""")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.UnknownRegion("NOT_A_REGION")),
            Muscle3dMeshMapParser.parse("""{"regions":{"NOT_A_REGION":["Foo.l"]}}""")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.DuplicateMesh("Shared.l")),
            Muscle3dMeshMapParser.parse("""{"regions":{"CHEST":["Shared.l"],"BICEPS":["Shared.l"]}}""")
        )
        assertEquals(
            Muscle3dMeshMapResult.Failure(Muscle3dMeshMapError.DuplicateMesh("Overlap.l")),
            Muscle3dMeshMapParser.parse("""{"regions":{"CHEST":["Overlap.l"]},"unmapped":["Overlap.l"]}""")
        )
    }

    @Test
    fun `Check A Condition 2 - CachedMuscle3dMeshMapProvider parses JSON only once and shares instance`() = runBlocking {
        val readCount = AtomicInteger(0)
        val fakeSource = object : Muscle3dMeshMapSource {
            override val assetPath: String = "models/muscle3d_mesh_map.json"
            override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult {
                readCount.incrementAndGet()
                return Muscle3dMeshMapLoadResult.Found("""{"version":1,"regions":{"BICEPS":["Biceps.l"]},"unmapped":["Other.l"]}""")
            }
        }
        val provider = CachedMuscle3dMeshMapProvider(fakeSource)

        val first = provider.getMeshMap() as Muscle3dMeshMapResult.Success
        val second = provider.getMeshMap() as Muscle3dMeshMapResult.Success
        val third = provider.getMeshMap() as Muscle3dMeshMapResult.Success

        assertEquals("Underlying mesh map source should be read and parsed only once", 1, readCount.get())
        assertSame(first.meshMap, second.meshMap)
        assertSame(second.meshMap, third.meshMap)
    }

    @Test
    fun `Check A Condition 2 - Muscle3dBundleLoader returns metadata-only Ready state and typed errors`() = runBlocking {
        val mapProvider = CachedMuscle3dMeshMapProvider(
            object : Muscle3dMeshMapSource {
                override val assetPath: String = "models/muscle3d_mesh_map.json"
                override suspend fun readMeshMapJson(): Muscle3dMeshMapLoadResult =
                    Muscle3dMeshMapLoadResult.Found("""{"version":1,"regions":{"BICEPS":["Long head of biceps brachii.l"]}}""")
            }
        )

        // Missing GLB
        val missingLoader = Muscle3dBundleLoader(
            glbAssetSource = object : GlbAssetSource {
                override val assetPath: String = "models/muscles_male.glb"
                override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Missing(assetPath)
            },
            meshMapProvider = mapProvider
        )
        val missingState = missingLoader.load()
        assertTrue(missingState is Muscle3dBundleState.Error)
        assertTrue((missingState as Muscle3dBundleState.Error).error is Muscle3dBundleError.ModelMissing)

        // Valid GLB -> Ready contains ONLY metadata + meshMap + asset path (zero ByteArray properties)
        val glbBytes = buildSyntheticGlb(listOf("Long head of biceps brachii.l"))
        val readyLoader = Muscle3dBundleLoader(
            glbAssetSource = object : GlbAssetSource {
                override val assetPath: String = "models/muscles_male.glb"
                override suspend fun readGlbBytes(): GlbAssetLoadResult = GlbAssetLoadResult.Found(glbBytes)
            },
            meshMapProvider = mapProvider
        )
        val readyState = readyLoader.load() as Muscle3dBundleState.Ready
        assertEquals(1, readyState.metadata.meshCount)
        assertEquals("models/muscles_male.glb", readyState.glbAssetPath)
        assertNotNull(readyState.meshMap.regionOf("Long head of biceps brachii.l"))

        // Verify Ready carries no ByteArray field (Condition 2 structural check)
        val hasByteArrayField = Muscle3dBundleState.Ready::class.java.declaredFields.any {
            it.type == ByteArray::class.java || it.type.simpleName == "GlbBytePayload"
        }
        assertTrue("Muscle3dBundleState.Ready must not carry raw GLB bytes", !hasByteArrayField)
    }

    companion object {
        fun buildSyntheticGlb(nodeNames: List<String>): ByteArray {
            val nodesJson = nodeNames.mapIndexed { idx, name ->
                """{"name":"$name","mesh":$idx}"""
            }.joinToString(",")
            val meshesJson = nodeNames.indices.joinToString(",") {
                """{"primitives":[{"attributes":{"POSITION":0}}]}"""
            }
            val json = """{"asset":{"version":"2.0"},"nodes":[$nodesJson],"meshes":[$meshesJson],"accessors":[{"count":3,"type":"VEC3"}]}"""
            val jsonBytes = json.toByteArray(Charsets.UTF_8)
            val paddedLen = (jsonBytes.size + 3) and 3.inv()
            val totalLen = 12 + 8 + paddedLen
            val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(0x46546C67) // glTF
            buf.putInt(2)          // version 2
            buf.putInt(totalLen)
            buf.putInt(paddedLen)
            buf.putInt(0x4E4F534A) // JSON
            buf.put(jsonBytes)
            repeat(paddedLen - jsonBytes.size) { buf.put(0x20.toByte()) }
            return buf.array()
        }
    }
}
