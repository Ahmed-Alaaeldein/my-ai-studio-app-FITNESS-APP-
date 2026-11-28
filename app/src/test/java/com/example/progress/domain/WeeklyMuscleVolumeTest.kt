package com.example.progress.domain

import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.Muscle3dMeshMap
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.domain.Muscle3dStyleResolver
import com.example.progress.ui.formatWeightedSets
import com.example.workouts.domain.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyMuscleVolumeTest {

    @Test
    fun windowLast7DaysIsInclusiveAndExcludesDayMinus7AndTomorrow() {
        val window = WeeklyVolumeWindow.last7Days(todayEpochDay = 20_000L)

        assertEquals(19_994L, window.startEpochDay)
        assertEquals(20_000L, window.endEpochDay)
        assertFalse(window.contains(19_993L))
        assertTrue(window.contains(19_994L))
        assertTrue(window.contains(19_997L))
        assertTrue(window.contains(20_000L))
        assertFalse(window.contains(20_001L))
    }

    @Test
    fun volumeBandThresholdsMatchExactBoundaries() {
        assertEquals(VolumeBand.NONE, VolumeBand.fromWeightedSets(0.0))
        assertEquals(VolumeBand.NONE, VolumeBand.fromWeightedSets(-1.0))

        assertEquals(VolumeBand.BAND_1, VolumeBand.fromWeightedSets(0.5))
        assertEquals(VolumeBand.BAND_1, VolumeBand.fromWeightedSets(3.5))
        assertEquals(VolumeBand.BAND_1, VolumeBand.fromWeightedSets(3.99))

        assertEquals(VolumeBand.BAND_2, VolumeBand.fromWeightedSets(4.0))
        assertEquals(VolumeBand.BAND_2, VolumeBand.fromWeightedSets(9.5))

        assertEquals(VolumeBand.BAND_3, VolumeBand.fromWeightedSets(10.0))
        assertEquals(VolumeBand.BAND_3, VolumeBand.fromWeightedSets(15.5))

        assertEquals(VolumeBand.BAND_4, VolumeBand.fromWeightedSets(16.0))
        assertEquals(VolumeBand.BAND_4, VolumeBand.fromWeightedSets(24.0))
    }

    @Test
    fun primaryAndSecondaryWeightsMultiRegionAndDeduplication() {
        val window = WeeklyVolumeWindow.last7Days(20_000L)
        val logged = listOf(
            LoggedExerciseSets(exerciseKey = "bench", exerciseName = "Bench Press", setCount = 4),
            LoggedExerciseSets(exerciseKey = "incline", exerciseName = "Incline Press", setCount = 3),
            LoggedExerciseSets(exerciseKey = "lunge", exerciseName = "Walking Lunge", setCount = 2)
        )
        val muscles = mapOf(
            // Duplicate synonyms for CHEST ("chest" + "pectorals") must only count once as PRIMARY,
            // and CHEST in SECONDARY must not double-count over PRIMARY.
            "bench" to listOf(
                ExerciseMuscleLink("chest", "PRIMARY"),
                ExerciseMuscleLink("pectorals", "PRIMARY"),
                ExerciseMuscleLink("chest", "SECONDARY"),
                ExerciseMuscleLink("triceps", "SECONDARY"),
                ExerciseMuscleLink("shoulders", "SECONDARY")
            ),
            "incline" to listOf(
                ExerciseMuscleLink("chest", "PRIMARY"),
                ExerciseMuscleLink("triceps", "SECONDARY"),
                ExerciseMuscleLink("delts", "SECONDARY")
            ),
            "lunge" to listOf(
                ExerciseMuscleLink("quadriceps", "PRIMARY"),
                ExerciseMuscleLink("glutes", "PRIMARY"),
                ExerciseMuscleLink("hip flexors", "SECONDARY")
            )
        )

        val summary = WeeklyMuscleVolumeCalculator.compute(window, logged, muscles)

        assertEquals(9, summary.totalHardSets)
        assertEquals(0, summary.unattributedSets)
        assertEquals(MuscleRegion.entries.size, summary.regionVolumes.size)

        val chest = summary.regionSummary(MuscleRegion.CHEST)!!
        assertEquals(7.0, chest.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_2, chest.band)
        assertEquals(listOf("Bench Press", "Incline Press"), chest.topExercises.map { it.exerciseName })
        assertEquals(listOf(4.0, 3.0), chest.topExercises.map { it.weightedSets })

        val triceps = summary.regionSummary(MuscleRegion.TRICEPS)!!
        assertEquals(3.5, triceps.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_1, triceps.band)

        val deltoids = summary.regionSummary(MuscleRegion.DELTOIDS)!!
        assertEquals(3.5, deltoids.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_1, deltoids.band)

        val quads = summary.regionSummary(MuscleRegion.QUADRICEPS)!!
        assertEquals(2.0, quads.weightedSets, 1e-6)
        val glutes = summary.regionSummary(MuscleRegion.GLUTEAL)!!
        assertEquals(2.0, glutes.weightedSets, 1e-6)
        val hipFlexors = summary.regionSummary(MuscleRegion.HIP_FLEXORS)!!
        assertEquals(1.0, hipFlexors.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_1, hipFlexors.band)

        // Sorted descending by weightedSets: CHEST (7.0) must be first
        assertEquals(MuscleRegion.CHEST, summary.regionVolumes.first().region)
        assertEquals(0.0, summary.regionSummary(MuscleRegion.CALVES)!!.weightedSets, 1e-6)
        assertEquals(VolumeBand.NONE, summary.regionSummary(MuscleRegion.CALVES)!!.band)
    }

    @Test
    fun unattributedExercisesMissingOrUnmappedAreCountedSeparately() {
        val window = WeeklyVolumeWindow.last7Days(20_000L)
        val logged = listOf(
            LoggedExerciseSets("mapped_ex", "Bench Press", 4),
            LoggedExerciseSets("missing_ex", "Mystery Movement", 3),
            LoggedExerciseSets("unmapped_muscle_ex", "Ankle Mobility", 2),
            LoggedExerciseSets("zero_sets_ex", "Skipped", 0)
        )
        val muscles = mapOf(
            "mapped_ex" to listOf(ExerciseMuscleLink("chest", "PRIMARY")),
            "unmapped_muscle_ex" to listOf(ExerciseMuscleLink("ankle stabilizers", "PRIMARY"))
        )

        val summary = WeeklyMuscleVolumeCalculator.compute(window, logged, muscles)

        assertEquals(9, summary.totalHardSets)
        assertEquals(5, summary.unattributedSets)
        assertEquals(4.0, summary.regionSummary(MuscleRegion.CHEST)!!.weightedSets, 1e-6)
    }

    @Test
    fun topContributingExercisesCappedAtThreeAndSortedDescending() {
        val window = WeeklyVolumeWindow.last7Days(20_000L)
        val logged = listOf(
            LoggedExerciseSets("e1", "Cable Fly", 2),
            LoggedExerciseSets("e2", "Bench Press", 6),
            LoggedExerciseSets("e3", "Incline Dumbbell Press", 5),
            LoggedExerciseSets("e4", "Dips", 4),
            LoggedExerciseSets("e5", "Push-Up", 3)
        )
        val muscles = logged.associate { ex ->
            ex.exerciseKey to listOf(ExerciseMuscleLink("chest", "PRIMARY"))
        }

        val summary = WeeklyMuscleVolumeCalculator.compute(window, logged, muscles)
        val chest = summary.regionSummary(MuscleRegion.CHEST)!!

        assertEquals(20.0, chest.weightedSets, 1e-6)
        assertEquals(VolumeBand.BAND_4, chest.band)
        assertEquals(3, chest.topExercises.size)
        assertEquals(
            listOf("Bench Press", "Incline Dumbbell Press", "Dips"),
            chest.topExercises.map { it.exerciseName }
        )
        assertEquals(listOf(6.0, 5.0, 4.0), chest.topExercises.map { it.weightedSets })
    }

    @Test
    fun styleResolverMapsRegionVolumeBandsAndKeepsZeroAndUnmappedNeutral() {
        val meshes = listOf(
            GlbMeshNode(nodeIndex = 0, meshIndex = 0, rawName = "Pectoralis major.l", triangleCount = 100),
            GlbMeshNode(nodeIndex = 1, meshIndex = 1, rawName = "Triceps brachii.l", triangleCount = 100),
            GlbMeshNode(nodeIndex = 2, meshIndex = 2, rawName = "Rectus femoris.l", triangleCount = 100),
            GlbMeshNode(nodeIndex = 3, meshIndex = 3, rawName = "Biceps brachii.l", triangleCount = 100),
            GlbMeshNode(nodeIndex = 4, meshIndex = 4, rawName = "Gastrocnemius.l", triangleCount = 100),
            GlbMeshNode(nodeIndex = 5, meshIndex = 5, rawName = "Sternum_bone", triangleCount = 50)
        )
        val meshToRegion = mapOf(
            "Pectoralis major.l" to MuscleRegion.CHEST,
            "Triceps brachii.l" to MuscleRegion.TRICEPS,
            "Rectus femoris.l" to MuscleRegion.QUADRICEPS,
            "Biceps brachii.l" to MuscleRegion.BICEPS,
            "Gastrocnemius.l" to MuscleRegion.CALVES
        )
        val meshMap = Muscle3dMeshMap(
            version = 1,
            model = "test.glb",
            source = "test",
            note = "unit test",
            regionToMeshes = meshToRegion.entries.groupBy({ it.value }, { it.key }),
            meshToRegion = meshToRegion,
            unmappedNames = listOf("Sternum_bone")
        )
        val regionStyles = mapOf(
            MuscleRegion.CHEST to VolumeBand.BAND_4.toMeshStyle(),
            MuscleRegion.TRICEPS to VolumeBand.BAND_3.toMeshStyle(),
            MuscleRegion.QUADRICEPS to VolumeBand.BAND_2.toMeshStyle(),
            MuscleRegion.BICEPS to VolumeBand.BAND_1.toMeshStyle(),
            MuscleRegion.CALVES to VolumeBand.NONE.toMeshStyle()
        )

        val resolved = Muscle3dStyleResolver.resolveForRegionStyles(
            meshes = meshes,
            meshMap = meshMap,
            regionStyles = regionStyles,
            selectedRegions = emptySet()
        )

        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_4, resolved[0])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_3, resolved[1])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_2, resolved[2])
        assertEquals(Muscle3dMeshStyle.VOLUME_BAND_1, resolved[3])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[4])
        assertEquals(Muscle3dMeshStyle.NEUTRAL, resolved[5])
    }

    @Test
    fun formatWeightedSetsFormatsIntegersAndHalvesCleanly() {
        assertEquals("0", formatWeightedSets(0.0))
        assertEquals("0.5", formatWeightedSets(0.5))
        assertEquals("12", formatWeightedSets(12.0))
        assertEquals("12.5", formatWeightedSets(12.5))
    }
}
