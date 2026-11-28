package com.example.muscle3d.domain

import com.example.workouts.domain.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailedMuscleDropdownTest {

    private fun buildSubmuscleMap(
        groups: Map<String, SubmuscleGroup>,
        exercises: Map<String, SubmuscleExerciseMapping> = emptyMap()
    ): SubmuscleMap = SubmuscleMap(
        version = 4,
        scope = "dropdown-unit-fixture",
        note = "inline unit fixture",
        groups = groups,
        exercises = exercises
    )

    private fun buildMeshMap(regionToMeshes: Map<MuscleRegion, List<String>>): Muscle3dMeshMap {
        val meshToRegion = LinkedHashMap<String, MuscleRegion>()
        for ((region, meshes) in regionToMeshes) {
            for (mesh in meshes) {
                meshToRegion[mesh] = region
            }
        }
        return Muscle3dMeshMap(
            version = 1,
            model = "test",
            source = "inline",
            note = "inline",
            regionToMeshes = regionToMeshes,
            meshToRegion = meshToRegion,
            unmappedNames = emptyList()
        )
    }

    private fun sampleSubmuscleMap(): SubmuscleMap = buildSubmuscleMap(
        groups = mapOf(
            "SOLEUS" to SubmuscleGroup(
                id = "SOLEUS",
                label = "Soleus",
                meshes = listOf("Soleus muscle.l", "Soleus muscle.r")
            ),
            "GASTROCNEMIUS" to SubmuscleGroup(
                id = "GASTROCNEMIUS",
                label = "Gastrocnemius",
                meshes = listOf("Lateral head of gastrocnemius.l", "Lateral head of gastrocnemius.r")
            ),
            "PEC_CLAVICULAR" to SubmuscleGroup(
                id = "PEC_CLAVICULAR",
                label = "Upper chest (clavicular head)",
                meshes = listOf("Clavicular head of pectoralis major muscle.l")
            ),
            "PEC_STERNAL" to SubmuscleGroup(
                id = "PEC_STERNAL",
                label = "Mid and lower chest (sternocostal and abdominal parts of pectoralis major)",
                meshes = listOf("Sternocostal head of pectoralis major muscle.l")
            ),
            "BICEPS_BRACHII" to SubmuscleGroup(
                id = "BICEPS_BRACHII",
                label = "Biceps brachii (both heads)",
                meshes = listOf("Long head of biceps brachii.l")
            ),
            "UNREFERENCED" to SubmuscleGroup(
                id = "UNREFERENCED",
                label = "Unreferenced group",
                meshes = listOf("Anconeus muscle.l")
            )
        ),
        exercises = mapOf(
            "PHOTOSET:001" to SubmuscleExerciseMapping(
                key = "PHOTOSET:001",
                primaryGroupIds = listOf("SOLEUS", "SOLEUS"),
                secondaryGroupIds = listOf("SOLEUS", "PEC_STERNAL"),
                confidence = SubmuscleConfidence.HIGH
            ),
            "PHOTOSET:002" to SubmuscleExerciseMapping(
                key = "PHOTOSET:002",
                primaryGroupIds = listOf("PEC_STERNAL"),
                secondaryGroupIds = listOf("PEC_CLAVICULAR"),
                confidence = SubmuscleConfidence.MEDIUM
            ),
            "GIFSET:001" to SubmuscleExerciseMapping(
                key = "GIFSET:001",
                primaryGroupIds = listOf("GASTROCNEMIUS"),
                secondaryGroupIds = listOf("SOLEUS"),
                confidence = SubmuscleConfidence.HIGH
            ),
            "GIFSET:002" to SubmuscleExerciseMapping(
                key = "GIFSET:002",
                primaryGroupIds = listOf("BICEPS_BRACHII"),
                secondaryGroupIds = emptyList(),
                confidence = SubmuscleConfidence.HIGH
            ),
            "GIFSET:999_NOT_IMPORTED" to SubmuscleExerciseMapping(
                key = "GIFSET:999_NOT_IMPORTED",
                primaryGroupIds = listOf("PEC_CLAVICULAR", "UNREFERENCED"),
                secondaryGroupIds = emptyList(),
                confidence = SubmuscleConfidence.LOW
            )
        )
    )

    private fun sampleMeshMap(): Muscle3dMeshMap = buildMeshMap(
        mapOf(
            MuscleRegion.CHEST to listOf(
                "Clavicular head of pectoralis major muscle.l",
                "Sternocostal head of pectoralis major muscle.l"
            ),
            MuscleRegion.BICEPS to listOf(
                "Long head of biceps brachii.l"
            ),
            MuscleRegion.TRICEPS to listOf(
                "Anconeus muscle.l"
            ),
            MuscleRegion.CALVES to listOf(
                "Soleus muscle.l",
                "Soleus muscle.r",
                "Lateral head of gastrocnemius.l",
                "Lateral head of gastrocnemius.r"
            )
        )
    )

    @Test
    fun primaryOnly_vs_includeSecondary_and_noDoubleCountWhenExerciseInBothPAndS() {
        val map = sampleSubmuscleMap()
        val meshMap = sampleMeshMap()
        val imported = setOf("PHOTOSET:001", "PHOTOSET:002", "GIFSET:001", "GIFSET:002")

        // includeSecondary = false:
        // SOLEUS -> only PHOTOSET:001 (even though listed twice in p and once in s -> count 1, not 2 or 3!)
        // PEC_STERNAL -> only PHOTOSET:002 (not PHOTOSET:001 where it is secondary)
        // PEC_CLAVICULAR -> 0 primary in imported (GIFSET:999 is not imported) -> hidden
        val primarySections = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "ALL",
            includeSecondary = false,
            meshMap = meshMap
        )
        val primaryById = primarySections.flatMap { it.options }.associateBy { it.groupId }
        assertEquals(1, primaryById["SOLEUS"]?.count)
        assertEquals(1, primaryById["GASTROCNEMIUS"]?.count)
        assertEquals(1, primaryById["PEC_STERNAL"]?.count)
        assertEquals(1, primaryById["BICEPS_BRACHII"]?.count)
        assertNull(primaryById["PEC_CLAVICULAR"])
        assertNull(primaryById["UNREFERENCED"])

        // includeSecondary = true:
        // SOLEUS -> PHOTOSET:001 (p) + GIFSET:001 (s) = 2
        // PEC_STERNAL -> PHOTOSET:002 (p) + PHOTOSET:001 (s) = 2
        // PEC_CLAVICULAR -> PHOTOSET:002 (s) = 1
        val withSecSections = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "ALL",
            includeSecondary = true,
            meshMap = meshMap
        )
        val withSecById = withSecSections.flatMap { it.options }.associateBy { it.groupId }
        assertEquals(2, withSecById["SOLEUS"]?.count)
        assertEquals(1, withSecById["GASTROCNEMIUS"]?.count)
        assertEquals(2, withSecById["PEC_STERNAL"]?.count)
        assertEquals(1, withSecById["PEC_CLAVICULAR"]?.count)
        assertEquals(1, withSecById["BICEPS_BRACHII"]?.count)
        assertNull(withSecById["UNREFERENCED"])
    }

    @Test
    fun sourceFiltering_all_photoset_and_gifset_hidesZeroCountGroups() {
        val map = sampleSubmuscleMap()
        val meshMap = sampleMeshMap()
        val imported = setOf("PHOTOSET:001", "PHOTOSET:002", "GIFSET:001", "GIFSET:002")

        val photoset = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "PHOTOSET",
            includeSecondary = true,
            meshMap = meshMap
        ).flatMap { it.options }.associateBy { it.groupId }
        assertEquals(setOf("SOLEUS", "PEC_STERNAL", "PEC_CLAVICULAR"), photoset.keys)
        assertEquals(1, photoset["SOLEUS"]?.count)
        assertEquals(2, photoset["PEC_STERNAL"]?.count)
        assertEquals(1, photoset["PEC_CLAVICULAR"]?.count)

        val gifset = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "GIFSET",
            includeSecondary = false,
            meshMap = meshMap
        ).flatMap { it.options }.associateBy { it.groupId }
        assertEquals(setOf("GASTROCNEMIUS", "BICEPS_BRACHII"), gifset.keys)
        assertEquals(1, gifset["GASTROCNEMIUS"]?.count)
        assertEquals(1, gifset["BICEPS_BRACHII"]?.count)
    }

    @Test
    fun ordering_byRegionOrdinalThenCaseInsensitiveLabel_andDeterministicMultiRegionResolution() {
        val map = sampleSubmuscleMap()
        val meshMap = sampleMeshMap()
        val imported = setOf("PHOTOSET:001", "PHOTOSET:002", "GIFSET:001", "GIFSET:002")

        val sections = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "ALL",
            includeSecondary = true,
            meshMap = meshMap
        )

        // Regions ordered by MuscleRegion.ordinal: CHEST, BICEPS, CALVES
        assertEquals(
            listOf(MuscleRegion.CHEST, MuscleRegion.BICEPS, MuscleRegion.CALVES),
            sections.map { it.region }
        )
        // Inside CHEST: "Mid and lower chest..." < "Upper chest..."
        assertEquals(
            listOf("PEC_STERNAL", "PEC_CLAVICULAR"),
            sections[0].options.map { it.groupId }
        )
        // Inside CALVES: "Gastrocnemius" < "Soleus"
        assertEquals(
            listOf("GASTROCNEMIUS", "SOLEUS"),
            sections[2].options.map { it.groupId }
        )

        // Multi-region group deterministically picks lexicographically first mapped mesh
        val mixedMap = buildSubmuscleMap(
            groups = mapOf(
                "MIXED_A" to SubmuscleGroup(
                    id = "MIXED_A",
                    label = "Mixed A",
                    meshes = listOf("Soleus muscle.l", "Clavicular head of pectoralis major muscle.l")
                ),
                "MIXED_B" to SubmuscleGroup(
                    id = "MIXED_B",
                    label = "Mixed B",
                    meshes = listOf("Clavicular head of pectoralis major muscle.l", "Soleus muscle.l")
                )
            )
        )
        assertEquals(MuscleRegion.CHEST, mixedMap.regionForGroup("MIXED_A", meshMap))
        assertEquals(MuscleRegion.CHEST, mixedMap.regionForGroup("MIXED_B", meshMap))
    }

    @Test
    fun nullMeshMap_and_emptyImportedKeys_handleGracefully() {
        val map = sampleSubmuscleMap()
        val imported = setOf("PHOTOSET:001", "PHOTOSET:002", "GIFSET:001")

        val noMeshSections = map.buildDetailedDropdownSections(
            importedKeys = imported,
            selectedSource = "ALL",
            includeSecondary = false,
            meshMap = null
        )
        assertEquals(1, noMeshSections.size)
        assertNull(noMeshSections[0].region)
        assertEquals(
            listOf("GASTROCNEMIUS", "PEC_STERNAL", "SOLEUS"),
            noMeshSections[0].options.map { it.groupId }
        )

        val emptySections = map.buildDetailedDropdownSections(
            importedKeys = emptySet(),
            selectedSource = "ALL",
            includeSecondary = true,
            meshMap = sampleMeshMap()
        )
        assertTrue(emptySections.isEmpty())
    }
}
