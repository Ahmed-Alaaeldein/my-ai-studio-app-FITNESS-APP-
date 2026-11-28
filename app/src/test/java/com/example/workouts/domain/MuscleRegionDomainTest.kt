package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleRegionDomainTest {

    // Condition 1: Complete list of exactly 52 distinct muscle names found across both datasets
    private val full52MuscleList = listOf(
        "abductors",
        "abdominals",
        "abs",
        "adductors",
        "ankle stabilizers",
        "ankles",
        "back",
        "biceps",
        "brachialis",
        "calves",
        "cardiovascular system",
        "chest",
        "core",
        "delts",
        "deltoids",
        "feet",
        "forearms",
        "glutes",
        "grip muscles",
        "groin",
        "hamstrings",
        "hands",
        "hip flexors",
        "inner thighs",
        "latissimus dorsi",
        "lats",
        "levator scapulae",
        "lower abs",
        "lower back",
        "middle back",
        "neck",
        "obliques",
        "pectorals",
        "quadriceps",
        "quads",
        "rear deltoids",
        "rhomboids",
        "rotator cuff",
        "serratus anterior",
        "shins",
        "shoulders",
        "soleus",
        "spine",
        "sternocleidomastoid",
        "traps",
        "trapezius",
        "triceps",
        "upper back",
        "upper chest",
        "wrist extensors",
        "wrist flexors",
        "wrists"
    )

    private val explicitUnmappedList = setOf(
        "cardiovascular system",
        "ankle stabilizers",
        "ankles",
        "feet",
        "hands"
    )

    @Test
    fun testT1_completeListMuscleNormalizationAndUnmappedList() {
        // Assert count is exactly 52
        assertEquals(52, full52MuscleList.size)
        assertEquals(52, full52MuscleList.distinct().size)

        for (raw in full52MuscleList) {
            val region = normalizeMuscleToRegion(raw)
            if (explicitUnmappedList.contains(raw)) {
                assertNull("Expected '$raw' to be unmapped (null) but got $region", region)
            } else {
                assertNotNull("Expected '$raw' to be mapped to a MuscleRegion but got null", region)
                when (raw) {
                    "abs", "abdominals", "core", "lower abs" -> assertEquals(MuscleRegion.ABS, region)
                    "obliques", "serratus anterior" -> assertEquals(MuscleRegion.OBLIQUES, region)
                    "pectorals", "chest", "upper chest" -> assertEquals(MuscleRegion.CHEST, region)
                    "biceps", "brachialis" -> assertEquals(MuscleRegion.BICEPS, region)
                    "triceps" -> assertEquals(MuscleRegion.TRICEPS, region)
                    "delts", "deltoids", "shoulders", "rear deltoids", "rotator cuff" -> assertEquals(MuscleRegion.DELTOIDS, region)
                    "forearms", "wrist flexors", "wrist extensors", "grip muscles", "wrists" -> assertEquals(MuscleRegion.FOREARM, region)
                    "traps", "trapezius" -> assertEquals(MuscleRegion.TRAPEZIUS, region)
                    "upper back", "middle back", "rhomboids", "back", "lats", "latissimus dorsi" -> assertEquals(MuscleRegion.UPPER_BACK, region)
                    "lower back", "spine" -> assertEquals(MuscleRegion.LOWER_BACK, region)
                    "glutes", "abductors" -> assertEquals(MuscleRegion.GLUTEAL, region)
                    "quads", "quadriceps" -> assertEquals(MuscleRegion.QUADRICEPS, region)
                    "hamstrings" -> assertEquals(MuscleRegion.HAMSTRING, region)
                    "calves", "soleus" -> assertEquals(MuscleRegion.CALVES, region)
                    "adductors", "groin", "inner thighs" -> assertEquals(MuscleRegion.ADDUCTORS, region)
                    "shins" -> assertEquals(MuscleRegion.TIBIALIS, region)
                    "neck", "levator scapulae", "sternocleidomastoid" -> assertEquals(MuscleRegion.NECK, region)
                    "hip flexors" -> assertEquals(MuscleRegion.HIP_FLEXORS, region)
                }
            }
        }
    }

    @Test
    fun testT2_regionsOfAndRawNamesFor() {
        // Prompt hand-computed example: primary ["pectorals"], secondary ["triceps","shoulders","chest"]
        val result = regionsOf(
            primary = listOf("pectorals"),
            secondary = listOf("triceps", "shoulders", "chest")
        )
        // chest maps to CHEST which is primary -> must be removed from secondary
        assertEquals(setOf(MuscleRegion.CHEST), result.primary)
        assertEquals(setOf(MuscleRegion.TRICEPS, MuscleRegion.DELTOIDS), result.secondary)

        // rawNamesFor tests
        val quadNames = rawNamesFor(MuscleRegion.QUADRICEPS)
        assertTrue(quadNames.contains("quads"))
        assertTrue(quadNames.contains("quadriceps"))

        val chestNames = rawNamesFor(MuscleRegion.CHEST)
        assertTrue(chestNames.contains("chest"))
        assertTrue(chestNames.contains("pectorals"))
        assertTrue(chestNames.contains("upper chest"))

        val obliqueNames = rawNamesFor(MuscleRegion.OBLIQUES)
        assertTrue(obliqueNames.contains("obliques"))
        assertTrue(obliqueNames.contains("serratus anterior"))

        val hipFlexorNames = rawNamesFor(MuscleRegion.HIP_FLEXORS)
        assertTrue(hipFlexorNames.contains("hip flexors"))
        assertTrue(hipFlexorNames.contains("hip flexor"))
        assertTrue(hipFlexorNames.contains("psoas"))
        assertTrue(hipFlexorNames.contains("iliacus"))

        // Case- and whitespace-insensitive normalization for all HIP_FLEXORS aliases
        assertEquals(MuscleRegion.HIP_FLEXORS, normalizeMuscleToRegion("  Hip Flexors  "))
        assertEquals(MuscleRegion.HIP_FLEXORS, normalizeMuscleToRegion("HIP FLEXOR"))
        assertEquals(MuscleRegion.HIP_FLEXORS, normalizeMuscleToRegion("\tPsoas\n"))
        assertEquals(MuscleRegion.HIP_FLEXORS, normalizeMuscleToRegion("  ILIACUS "))
    }
}
