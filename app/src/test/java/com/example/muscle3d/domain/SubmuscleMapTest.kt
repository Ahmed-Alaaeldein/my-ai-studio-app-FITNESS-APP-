package com.example.muscle3d.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class SubmuscleMapTest {

    private fun loadRealMeshNames(): Set<String> {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("muscle3d/mesh_names.txt")
        ) { "Missing test resource muscle3d/mesh_names.txt" }
        return stream.bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
    }

    private fun meshExistsExactOrSideVariant(meshName: String, realMeshNames: Set<String>): Boolean {
        if (meshName in realMeshNames) return true
        if (meshName.endsWith(".l") || meshName.endsWith(".r")) {
            val stem = meshName.dropLast(2)
            return stem in realMeshNames
        }
        return "$meshName.l" in realMeshNames || "$meshName.r" in realMeshNames
    }

    @Test
    fun `Condition 1 - real submuscle_map asset passes structural validation without size or hash pins`() {
        val context = RuntimeEnvironment.getApplication()
        val source = AssetManagerSubmuscleMapSource(context)
        val loaded = runBlocking { source.readSubmuscleMapJson() }
        assertTrue("Expected real submuscle_map.json to be found, got $loaded", loaded is SubmuscleMapLoadResult.Found)

        val parsed = SubmuscleMapParser.parse((loaded as SubmuscleMapLoadResult.Found).jsonText)
        assertTrue("Expected real submuscle_map.json to parse cleanly, got $parsed", parsed is SubmuscleMapResult.Success)
        val map = (parsed as SubmuscleMapResult.Success).map

        assertTrue("version must be positive", map.version > 0)
        assertTrue("scope must not be blank", map.scope.isNotBlank())
        assertTrue("note must not be blank", map.note.isNotBlank())
        assertTrue("groups must not be empty", map.groups.isNotEmpty())
        assertTrue("exercises must not be empty", map.exercises.isNotEmpty())

        val realMeshNames = loadRealMeshNames()
        val missingMeshes = ArrayList<String>()
        for ((groupId, group) in map.groups) {
            assertTrue("Group $groupId must have a non-blank label", group.label.isNotBlank())
            assertTrue("Group $groupId must define at least one mesh", group.meshes.isNotEmpty())
            assertEquals(
                "Group $groupId must not contain duplicate meshes",
                group.meshes.size,
                group.meshes.distinct().size
            )
            for (mesh in group.meshes) {
                if (!meshExistsExactOrSideVariant(mesh, realMeshNames)) {
                    missingMeshes.add("$groupId:$mesh")
                }
            }
        }
        assertEquals(
            "Every mesh in submuscle_map.json must exist in mesh_names.txt (exact or .l/.r): $missingMeshes",
            emptyList<String>(),
            missingMeshes
        )

        val keyPattern = Regex("^(PHOTOSET|GIFSET):.+$")
        val allowedConfidences = setOf("high", "medium", "low")
        for ((key, mapping) in map.exercises) {
            assertTrue("Key '$key' must match ^(PHOTOSET|GIFSET):.+$", keyPattern.matches(key))
            assertTrue(
                "Confidence '${mapping.confidence.wireValue}' must be in high|medium|low",
                mapping.confidence.wireValue in allowedConfidences
            )
            assertEquals(
                "Primary groups on $key must not contain duplicates",
                mapping.primaryGroupIds.size,
                mapping.primaryGroupIds.distinct().size
            )
            assertEquals(
                "Secondary groups on $key must not contain duplicates",
                mapping.secondaryGroupIds.size,
                mapping.secondaryGroupIds.distinct().size
            )
            val overlap = mapping.primaryGroupIds.toSet() intersect mapping.secondaryGroupIds.toSet()
            assertTrue("Primary and secondary groups on $key must not overlap: $overlap", overlap.isEmpty())
            for (gid in mapping.primaryGroupIds) {
                assertTrue("Unknown primary group '$gid' on $key", gid in map.groups)
            }
            for (gid in mapping.secondaryGroupIds) {
                assertTrue("Unknown secondary group '$gid' on $key", gid in map.groups)
            }
        }
    }

    @Test
    fun `C4 - real asset puts triceps long-head mesh in both groups and inline multi-group match deduplicates primary before secondary`() {
        val context = RuntimeEnvironment.getApplication()
        val loaded = runBlocking { AssetManagerSubmuscleMapSource(context).readSubmuscleMapJson() }
        val realMap = (SubmuscleMapParser.parse((loaded as SubmuscleMapLoadResult.Found).jsonText) as SubmuscleMapResult.Success).map

        assertEquals(
            setOf("TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"),
            realMap.groupIdsForMesh("Long head of triceps brachii.l").toSet()
        )
        assertEquals(
            setOf("TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"),
            realMap.groupIdsForMesh("Long head of triceps brachii.r").toSet()
        )

        val inlineMap = (SubmuscleMapParser.parse(
            """
            {
              "version": 2,
              "scope": "inline-multi-group-fixture",
              "note": "fixture",
              "groups": {
                "TRICEPS_BRACHII": {
                  "label": "Triceps brachii (all heads)",
                  "meshes": [
                    "Lateral head of triceps brachii.l",
                    "Lateral head of triceps brachii.r",
                    "Long head of triceps brachii.l",
                    "Long head of triceps brachii.r",
                    "Medial head of triceps brachii.l",
                    "Medial head of triceps brachii.r"
                  ]
                },
                "TRICEPS_LONG_HEAD": {
                  "label": "Triceps long head",
                  "meshes": [
                    "Long head of triceps brachii.l",
                    "Long head of triceps brachii.r"
                  ]
                },
                "DELT_ANTERIOR": {
                  "label": "Front deltoid",
                  "meshes": ["Clavicular part of deltoid muscle.l", "Clavicular part of deltoid muscle.r"]
                }
              },
              "exercises": {
                "GIFSET:0018": { "p": ["TRICEPS_LONG_HEAD", "TRICEPS_BRACHII"], "s": [], "c": "medium" },
                "GIFSET:0030": { "p": ["TRICEPS_BRACHII"], "s": [], "c": "high" },
                "GIFSET:0019": { "p": ["TRICEPS_BRACHII"], "s": ["TRICEPS_LONG_HEAD"], "c": "medium" },
                "GIFSET:0086": { "p": ["DELT_ANTERIOR"], "s": ["TRICEPS_BRACHII"], "c": "high" }
              }
            }
            """.trimIndent()
        ) as SubmuscleMapResult.Success).map

        val tappedGroups = inlineMap.groupIdsForMesh("Long head of triceps brachii.l").toSet()
        assertEquals(setOf("TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"), tappedGroups)

        val primaryOnly = inlineMap.matchExercisesForGroups(tappedGroups, includeSecondary = false)
        assertEquals(listOf("GIFSET:0018", "GIFSET:0030", "GIFSET:0019"), primaryOnly.primaryKeys)
        assertTrue(primaryOnly.secondaryKeys.isEmpty())

        val withSecondary = inlineMap.matchExercisesForGroups(tappedGroups, includeSecondary = true)
        assertEquals(listOf("GIFSET:0018", "GIFSET:0030", "GIFSET:0019"), withSecondary.primaryKeys)
        assertEquals(listOf("GIFSET:0086"), withSecondary.secondaryKeys)
        assertEquals(
            listOf("GIFSET:0018", "GIFSET:0030", "GIFSET:0019", "GIFSET:0086"),
            withSecondary.allOrderedKeys
        )
        assertEquals(
            withSecondary.allOrderedKeys.size,
            withSecondary.allOrderedKeys.distinct().size
        )

        assertEquals(
            setOf(
                "Lateral head of triceps brachii.l",
                "Lateral head of triceps brachii.r",
                "Long head of triceps brachii.l",
                "Long head of triceps brachii.r",
                "Medial head of triceps brachii.l",
                "Medial head of triceps brachii.r"
            ),
            inlineMap.meshesForGroups(tappedGroups)
        )
    }

    @Test
    fun `parser returns typed errors for malformed JSON, invalid schema, bad keys, confidence, and unknown groups`() {
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.MalformedJson),
            SubmuscleMapParser.parse("{")
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.MalformedJson),
            SubmuscleMapParser.parse("   ")
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema),
            SubmuscleMapParser.parse("""{"version":1,"scope":"pilot"}""")
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.InvalidSchema),
            SubmuscleMapParser.parse("""{"version":0,"scope":"pilot","note":"","groups":{},"exercises":{}}""")
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.InvalidExerciseKey("CUSTOM:abc")),
            SubmuscleMapParser.parse(
                """{"version":1,"scope":"pilot","note":"n","groups":{"SOLEUS":{"label":"Soleus","meshes":["Soleus muscle.l"]}},"exercises":{"CUSTOM:abc":{"p":["SOLEUS"],"s":[],"c":"high"}}}"""
            )
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.InvalidConfidence("GIFSET:0088", "certain")),
            SubmuscleMapParser.parse(
                """{"version":1,"scope":"pilot","note":"n","groups":{"SOLEUS":{"label":"Soleus","meshes":["Soleus muscle.l"]}},"exercises":{"GIFSET:0088":{"p":["SOLEUS"],"s":[],"c":"certain"}}}"""
            )
        )
        assertEquals(
            SubmuscleMapResult.Failure(SubmuscleMapError.UnknownGroupId("GIFSET:0088", "NO_SUCH_GROUP")),
            SubmuscleMapParser.parse(
                """{"version":1,"scope":"pilot","note":"n","groups":{"SOLEUS":{"label":"Soleus","meshes":["Soleus muscle.l"]}},"exercises":{"GIFSET:0088":{"p":["NO_SUCH_GROUP"],"s":[],"c":"high"}}}"""
            )
        )
    }

    @Test
    fun `CachedSubmuscleMapProvider reads and parses only once and propagates missing asset without caching failure`() = runBlocking {
        val reads = AtomicInteger(0)
        var returnMissing = true
        val fakeSource = object : SubmuscleMapSource {
            override val assetPath: String = AssetManagerSubmuscleMapSource.DEFAULT_ASSET_PATH
            override suspend fun readSubmuscleMapJson(): SubmuscleMapLoadResult {
                reads.incrementAndGet()
                return if (returnMissing) {
                    SubmuscleMapLoadResult.Missing(assetPath)
                } else {
                    SubmuscleMapLoadResult.Found(
                        """{"version":1,"scope":"pilot","note":"n","groups":{"SOLEUS":{"label":"Soleus","meshes":["Soleus muscle.l","Soleus muscle.r"]}},"exercises":{"GIFSET:0088":{"p":["SOLEUS"],"s":[],"c":"high"}}}"""
                    )
                }
            }
        }
        val provider = CachedSubmuscleMapProvider(fakeSource)

        val missing = provider.getSubmuscleMap()
        assertTrue(missing is SubmuscleMapResult.Failure)
        assertEquals(SubmuscleMapError.Missing(AssetManagerSubmuscleMapSource.DEFAULT_ASSET_PATH), (missing as SubmuscleMapResult.Failure).error)

        returnMissing = false
        val first = provider.getSubmuscleMap() as SubmuscleMapResult.Success
        val second = provider.getSubmuscleMap() as SubmuscleMapResult.Success
        assertSame(first.map, second.map)
        assertEquals(2, reads.get())
    }

    @Test
    fun `bilateral stem lookup and resolveForExactMeshes precedence SELECTED gt PRIMARY gt SECONDARY gt NEUTRAL`() {
        val parsed = SubmuscleMapParser.parse(
            """
            {
              "version": 1,
              "scope": "pilot",
              "note": "n",
              "groups": {
                "SOLEUS": { "label": "Soleus", "meshes": ["Soleus muscle.l", "Soleus muscle.r"] },
                "FINGER_FLEXORS": { "label": "Finger flexors", "meshes": ["Flexor pollicis longus", "Flexor pollicis longus.l"] },
                "GASTROCNEMIUS": { "label": "Gastrocnemius", "meshes": ["Lateral head of gastrocnemius.l", "Lateral head of gastrocnemius.r"] }
              },
              "exercises": {
                "GIFSET:0088": { "p": ["SOLEUS"], "s": ["GASTROCNEMIUS"], "c": "high" }
              }
            }
            """.trimIndent()
        ) as SubmuscleMapResult.Success
        val map = parsed.map

        // Exact and bilateral stem matching
        assertEquals(listOf("FINGER_FLEXORS"), map.groupIdsForMesh("Flexor pollicis longus"))
        assertEquals(listOf("FINGER_FLEXORS"), map.groupIdsForMesh("Flexor pollicis longus.l"))
        assertEquals(listOf("FINGER_FLEXORS"), map.groupIdsForMesh("Flexor pollicis longus.r"))
        assertTrue(map.matchesMeshInSet("Soleus muscle", setOf("Soleus muscle.l")))
        assertTrue(map.matchesMeshInSet("Soleus muscle", setOf("Soleus muscle")))
        assertFalse(map.matchesMeshInSet("Deltoid.l", setOf("Soleus muscle.l")))
        assertTrue(map.matchesMeshInSet("Flexor pollicis longus.r", setOf("Flexor pollicis longus")))

        val meshes = listOf(
            GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Soleus muscle.l", triangleCount = 1),
            GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "Lateral head of gastrocnemius.l", triangleCount = 1),
            GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "Pronator quadratus.l", triangleCount = 1),
            GlbMeshNode(nodeIndex = 3, meshIndex = 3, rawName = "Deltoid.l", triangleCount = 1)
        )
        val styles = Muscle3dStyleResolver.resolveForExactMeshes(
            meshes = meshes,
            primaryMeshes = setOf("Soleus muscle.l", "Lateral head of gastrocnemius.l"),
            secondaryMeshes = setOf("Soleus muscle.l", "Lateral head of gastrocnemius.l", "Pronator quadratus.l"),
            selectedMeshes = setOf("Soleus muscle.l"),
            submuscleMap = map
        )
        assertEquals(Muscle3dMeshStyle.SELECTED, styles[0])
        assertEquals(Muscle3dMeshStyle.PRIMARY, styles[1])
        assertEquals(Muscle3dMeshStyle.SECONDARY, styles[2])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, styles[3])

        // Bilateral stem propagation highlights .r when .l is in selectedMeshes
        val bilateralStyles = Muscle3dStyleResolver.resolveForExactMeshes(
            meshes = listOf(GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Soleus muscle.r", triangleCount = 1)),
            selectedMeshes = setOf("Soleus muscle.l"),
            submuscleMap = map
        )
        assertEquals(Muscle3dMeshStyle.SELECTED, bilateralStyles[0])
    }

    @Test
    fun `12C C4 - real asset resolves parentheses pec mesh strictly to PEC_STERNAL without size or count pins`() {
        val context = RuntimeEnvironment.getApplication()
        val loaded = runBlocking { AssetManagerSubmuscleMapSource(context).readSubmuscleMapJson() }
        val realMap = (SubmuscleMapParser.parse((loaded as SubmuscleMapLoadResult.Found).jsonText) as SubmuscleMapResult.Success).map

        assertEquals(
            listOf("PEC_STERNAL"),
            realMap.groupIdsForMesh("(Abdominal part of pectoralis major muscle).l")
        )
        assertEquals(
            listOf("PEC_STERNAL"),
            realMap.groupIdsForMesh("(Abdominal part of pectoralis major muscle).r")
        )
        val pecMeshes = realMap.meshesForGroups(listOf("PEC_STERNAL"))
        assertTrue("(Abdominal part of pectoralis major muscle).l" in pecMeshes)
        assertTrue("(Abdominal part of pectoralis major muscle).r" in pecMeshes)
    }

    @Test
    fun `12C - inline fixture resolves parentheses mesh stem and deduplicates Pec cross-references primary before secondary`() {
        val inlineMap = (SubmuscleMapParser.parse(
            """
            {
              "version": 3,
              "scope": "inline-12c-chest-fixture",
              "note": "inline fixture",
              "groups": {
                "PEC_STERNAL": {
                  "label": "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
                  "meshes": [
                    "(Abdominal part of pectoralis major muscle).l",
                    "(Abdominal part of pectoralis major muscle).r",
                    "Sternocostal head of pectoralis major muscle.l",
                    "Sternocostal head of pectoralis major muscle.r"
                  ]
                },
                "PEC_CLAVICULAR": {
                  "label": "Upper chest (clavicular head of pectoralis major)",
                  "meshes": [
                    "Clavicular head of pectoralis major muscle.l",
                    "Clavicular head of pectoralis major muscle.r"
                  ]
                }
              },
              "exercises": {
                "GIFSET:0025": { "p": ["PEC_STERNAL"], "s": ["PEC_CLAVICULAR"], "c": "high" },
                "GIFSET:0047": { "p": ["PEC_CLAVICULAR"], "s": ["PEC_STERNAL"], "c": "high" },
                "GIFSET:0155": { "p": ["PEC_STERNAL", "PEC_CLAVICULAR"], "s": [], "c": "high" }
              }
            }
            """.trimIndent()
        ) as SubmuscleMapResult.Success).map

        // Parentheses mesh exact + bilateral .l/.r stem fallback
        assertEquals(listOf("PEC_STERNAL"), inlineMap.groupIdsForMesh("(Abdominal part of pectoralis major muscle).l"))
        assertEquals(listOf("PEC_STERNAL"), inlineMap.groupIdsForMesh("(Abdominal part of pectoralis major muscle).r"))
        val leftOnlyStemMap = (SubmuscleMapParser.parse(
            """
            {
              "version": 3,
              "scope": "inline-stem-only",
              "note": "stem fallback check",
              "groups": {
                "PEC_STERNAL": {
                  "label": "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
                  "meshes": ["(Abdominal part of pectoralis major muscle).l"]
                }
              },
              "exercises": {}
            }
            """.trimIndent()
        ) as SubmuscleMapResult.Success).map
        assertEquals(
            listOf("PEC_STERNAL"),
            leftOnlyStemMap.groupIdsForMesh("(Abdominal part of pectoralis major muscle).r")
        )
        assertTrue(
            inlineMap.matchesMeshInSet(
                "(Abdominal part of pectoralis major muscle).r",
                setOf("(Abdominal part of pectoralis major muscle).l")
            )
        )

        // Pec cross-reference ordering: tapping PEC_STERNAL returns primary-only without secondary when toggled off
        val primaryOnly = inlineMap.matchExercisesForGroups(setOf("PEC_STERNAL"), includeSecondary = false)
        assertEquals(listOf("GIFSET:0025", "GIFSET:0155"), primaryOnly.primaryKeys)
        assertTrue(primaryOnly.secondaryKeys.isEmpty())

        // With secondary toggled on: primary before secondary, zero duplicates
        val withSecondary = inlineMap.matchExercisesForGroups(setOf("PEC_STERNAL"), includeSecondary = true)
        assertEquals(listOf("GIFSET:0025", "GIFSET:0155"), withSecondary.primaryKeys)
        assertEquals(listOf("GIFSET:0047"), withSecondary.secondaryKeys)
        assertEquals(listOf("GIFSET:0025", "GIFSET:0155", "GIFSET:0047"), withSecondary.allOrderedKeys)
        assertEquals(withSecondary.allOrderedKeys.size, withSecondary.allOrderedKeys.distinct().size)

        // Multi-group tap across both pec groups keeps all 3 once in primary and empty secondary
        val bothGroups = inlineMap.matchExercisesForGroups(setOf("PEC_STERNAL", "PEC_CLAVICULAR"), includeSecondary = true)
        assertEquals(listOf("GIFSET:0025", "GIFSET:0047", "GIFSET:0155"), bothGroups.primaryKeys)
        assertTrue(bothGroups.secondaryKeys.isEmpty())
    }

    @Test
    fun `12D C7 - real asset resolves adductor minimus parentheses mesh, rectus femoris, and vasti without count pins`() {
        val context = RuntimeEnvironment.getApplication()
        val loaded = runBlocking { AssetManagerSubmuscleMapSource(context).readSubmuscleMapJson() }
        val realMap = (SubmuscleMapParser.parse((loaded as SubmuscleMapLoadResult.Found).jsonText) as SubmuscleMapResult.Success).map

        assertEquals(
            listOf("ADDUCTORS_GROUP"),
            realMap.groupIdsForMesh("(Adductor minimus).l")
        )
        assertEquals(
            listOf("ADDUCTORS_GROUP"),
            realMap.groupIdsForMesh("(Adductor minimus).r")
        )
        assertEquals(
            listOf("RECTUS_FEMORIS"),
            realMap.groupIdsForMesh("Rectus femoris muscle.l")
        )
        assertEquals(
            listOf("QUAD_VASTI"),
            realMap.groupIdsForMesh("Vastus lateralis muscle.l")
        )
    }

    @Test
    fun `12D C6 - inline per-mesh agreement fixture covers multi-group, parentheses, unassigned, unmapped region, and deduplication`() {
        val inlineSubmuscleMap = (SubmuscleMapParser.parse(
            """
            {
              "version": 4,
              "scope": "inline-12d-coverage-fixture",
              "note": "inline agreement fixture",
              "groups": {
                "TRICEPS_BRACHII": {
                  "label": "Triceps brachii (all heads)",
                  "meshes": ["Long head of triceps brachii.l", "Lateral head of triceps brachii.l"]
                },
                "TRICEPS_LONG_HEAD": {
                  "label": "Triceps long head",
                  "meshes": ["Long head of triceps brachii.l"]
                },
                "ADDUCTORS_GROUP": {
                  "label": "Hip adductors (adductor magnus, longus, brevis, gracilis, pectineus)",
                  "meshes": ["(Adductor minimus).l"]
                },
                "QUAD_VASTI": {
                  "label": "Vastus muscles (lateralis, medialis, intermedius)",
                  "meshes": ["Vastus lateralis muscle.l"]
                },
                "RECTUS_FEMORIS": {
                  "label": "Rectus femoris",
                  "meshes": ["Rectus femoris muscle.l"]
                }
              },
              "exercises": {
                "GIFSET:0019": { "p": ["TRICEPS_BRACHII"], "s": ["TRICEPS_LONG_HEAD"], "c": "medium" },
                "GIFSET:0018": { "p": ["TRICEPS_LONG_HEAD"], "s": [], "c": "high" },
                "GIFSET:0086": { "p": ["QUAD_VASTI"], "s": ["TRICEPS_BRACHII", "RECTUS_FEMORIS"], "c": "high" },
                "PHOTOSET:Squat": { "p": ["QUAD_VASTI"], "s": ["ADDUCTORS_GROUP", "RECTUS_FEMORIS"], "c": "high" },
                "PHOTOSET:Leg_Ext": { "p": ["RECTUS_FEMORIS"], "s": [], "c": "high" }
              }
            }
            """.trimIndent()
        ) as SubmuscleMapResult.Success).map

        val inlineMeshMap = (Muscle3dMeshMapParser.parse(
            """
            {
              "version": 1,
              "model": "inline",
              "source": "inline",
              "note": "inline",
              "regions": {
                "TRICEPS": ["Long head of triceps brachii.l", "Anconeus muscle.l"],
                "ADDUCTORS": ["(Adductor minimus).l"],
                "QUADRICEPS": ["Vastus lateralis muscle.l", "Rectus femoris muscle.l"]
              },
              "unmapped": ["Buccinator.l"]
            }
            """.trimIndent()
        ) as Muscle3dMeshMapResult.Success).meshMap

        val fixtureMeshes = listOf(
            "Long head of triceps brachii.l", // multi-group + primary/secondary overlap across its groups
            "(Adductor minimus).l",           // parentheses mesh
            "(Adductor minimus).r",           // stem fallback on parentheses mesh
            "Anconeus muscle.l",              // mapped region (TRICEPS), unmapped in detailed map
            "Buccinator.l",                   // unassigned region (null), unmapped in detailed map
            "Rectus femoris muscle.l"         // secondary in two primary groups (QUAD_VASTI + ...) + 1 primary
        )

        // Pass EMPTY importedExerciseKeys to confirm C3: counts are map-only and independent of DB
        val report = SubmuscleLabCoverage.compute(
            submuscleMap = inlineSubmuscleMap,
            importedExerciseKeys = emptySet(),
            allMeshNames = fixtureMeshes,
            meshMap = inlineMeshMap
        )

        assertEquals(fixtureMeshes.size, report.totalMeshCount)
        assertEquals(4, report.mappedMeshCount)

        val rowsByMesh = report.meshRows.associateBy { it.meshName }

        // 1. Multi-group mesh: GIFSET:0019 is p for TRICEPS_BRACHII and s for TRICEPS_LONG_HEAD -> counts ONCE as primary.
        val tricepsLong = rowsByMesh.getValue("Long head of triceps brachii.l")
        assertEquals(com.example.workouts.domain.MuscleRegion.TRICEPS, tricepsLong.region)
        assertTrue(tricepsLong.inDetailedMap)
        assertEquals(listOf("TRICEPS_BRACHII", "TRICEPS_LONG_HEAD"), tricepsLong.groupIds)
        assertEquals(2, tricepsLong.primaryExerciseCount)   // GIFSET:0019, GIFSET:0018
        assertEquals(1, tricepsLong.secondaryExerciseCount) // GIFSET:0086
        assertEquals(3, tricepsLong.totalExerciseCount)

        // 2. Parentheses mesh exact and .r stem fallback
        val addLeft = rowsByMesh.getValue("(Adductor minimus).l")
        assertEquals(com.example.workouts.domain.MuscleRegion.ADDUCTORS, addLeft.region)
        assertTrue(addLeft.inDetailedMap)
        assertEquals(listOf("ADDUCTORS_GROUP"), addLeft.groupIds)
        assertEquals(0, addLeft.primaryExerciseCount)
        assertEquals(1, addLeft.secondaryExerciseCount)

        val addRight = rowsByMesh.getValue("(Adductor minimus).r")
        assertTrue(addRight.inDetailedMap)
        assertEquals(listOf("ADDUCTORS_GROUP"), addRight.groupIds)

        // 3. Unmapped mesh inside a known region
        val anconeus = rowsByMesh.getValue("Anconeus muscle.l")
        assertEquals(com.example.workouts.domain.MuscleRegion.TRICEPS, anconeus.region)
        assertFalse(anconeus.inDetailedMap)
        assertTrue(anconeus.groupIds.isEmpty())
        assertEquals(0, anconeus.totalExerciseCount)

        // 4. Unassigned (no region) mesh
        val buccinator = rowsByMesh.getValue("Buccinator.l")
        assertEquals(null, buccinator.region)
        assertFalse(buccinator.inDetailedMap)
        assertEquals(0, buccinator.totalExerciseCount)

        // 5. Rectus femoris: 1 primary (PHOTOSET:Leg_Ext), 2 secondary (GIFSET:0086, PHOTOSET:Squat)
        val rectus = rowsByMesh.getValue("Rectus femoris muscle.l")
        assertEquals(1, rectus.primaryExerciseCount)
        assertEquals(2, rectus.secondaryExerciseCount)
        assertEquals(3, rectus.totalExerciseCount)

        // Sorting/grouping changes order only, never counts
        val byRegion = SubmuscleLabCoverage.organizeMeshCoverage(report.meshRows, SubmuscleMeshSortMode.BY_REGION)
        assertEquals(
            listOf(
                com.example.workouts.domain.MuscleRegion.TRICEPS.name,
                com.example.workouts.domain.MuscleRegion.QUADRICEPS.name,
                com.example.workouts.domain.MuscleRegion.ADDUCTORS.name,
                SubmuscleLabCoverage.UNASSIGNED_REGION_KEY
            ),
            byRegion.regionSections.map { it.regionKey }
        )
        val tricepsSection = byRegion.regionSections.first { it.regionKey == "TRICEPS" }
        assertEquals(1, tricepsSection.mappedCount)
        assertEquals(2, tricepsSection.totalCount)

        val unmappedFirst = SubmuscleLabCoverage.organizeMeshCoverage(report.meshRows, SubmuscleMeshSortMode.UNMAPPED_FIRST)
        assertFalse(unmappedFirst.flatRows.first().inDetailedMap)
        assertEquals(report.meshRows.toSet(), unmappedFirst.flatRows.toSet())
    }
}
