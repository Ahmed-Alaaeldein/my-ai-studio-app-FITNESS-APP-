package com.example.diary.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieRingMathTest {

    @Test
    fun outerCalorieArc_zeroConsumed_returnsZeroSweep() {
        val arc = calculateOuterCalorieArc(consumedKcal = 0.0, targetKcal = 2000.0)
        assertEquals(0f, arc.sweepAngle, 0.01f)
        assertEquals(0f, arc.arcFraction, 0.01f)
        assertFalse(arc.isOverBudget)
    }

    @Test
    fun outerCalorieArc_partialProgress_calculatesCorrectSweep() {
        // 1000 / 2000 = 0.5 -> 180 degrees
        val arc = calculateOuterCalorieArc(consumedKcal = 1000.0, targetKcal = 2000.0)
        assertEquals(180f, arc.sweepAngle, 0.01f)
        assertEquals(0.5f, arc.arcFraction, 0.01f)
        assertFalse(arc.isOverBudget)
    }

    @Test
    fun outerCalorieArc_exactlyTarget_returnsFullCircle() {
        val arc = calculateOuterCalorieArc(consumedKcal = 2000.0, targetKcal = 2000.0)
        assertEquals(360f, arc.sweepAngle, 0.01f)
        assertEquals(1f, arc.arcFraction, 0.01f)
        assertFalse(arc.isOverBudget)
    }

    @Test
    fun outerCalorieArc_overTarget_returnsFullCircleAndIsOverBudget() {
        val arc = calculateOuterCalorieArc(consumedKcal = 2500.0, targetKcal = 2000.0)
        assertEquals(360f, arc.sweepAngle, 0.01f)
        assertEquals(1f, arc.arcFraction, 0.01f)
        assertTrue(arc.isOverBudget)
    }

    @Test
    fun macroCompositionSegments_threeMacros_sumsToFullCircleWithThreeGaps() {
        // P: 100g (400 kcal), C: 100g (400 kcal), F: 44.44g (400 kcal) -> equal shares (1/3 each)
        val segments = calculateMacroCompositionSegments(
            proteinG = 100.0,
            carbsG = 100.0,
            fatG = 44.444
        )
        assertEquals(3, segments.size)
        // 3 gaps of 3 deg = 9 deg. Available sweep = 351 deg.
        // Each gets 117 deg.
        val totalSweeps = segments.sumOf { it.sweepAngle.toDouble() }
        assertEquals(351.0, totalSweeps, 0.1)

        for (seg in segments) {
            assertEquals(117.0, seg.sweepAngle.toDouble(), 0.5)
        }
    }

    @Test
    fun macroCompositionSegments_zeroEaten_returnsEmpty() {
        val segments = calculateMacroCompositionSegments(0.0, 0.0, 0.0)
        assertTrue(segments.isEmpty())
    }

    @Test
    fun zeroConsumed_returnsEmptySegments() {
        val segments = calculateCalorieRingSegments(
            proteinG = 100.0,
            carbsG = 100.0,
            fatG = 30.0,
            consumedKcal = 0.0,
            targetKcal = 2000.0
        )
        assertTrue(segments.isEmpty())
    }

    @Test
    fun zeroTarget_doesNotCrashAndReturnsEmpty() {
        val segments = calculateCalorieRingSegments(
            proteinG = 150.0,
            carbsG = 150.0,
            fatG = 50.0,
            consumedKcal = 1500.0,
            targetKcal = 0.0
        )
        assertTrue(segments.isEmpty())
    }

    @Test
    fun negativeTargetOrConsumed_returnsEmpty() {
        val segments = calculateCalorieRingSegments(
            proteinG = 150.0,
            carbsG = 150.0,
            fatG = 50.0,
            consumedKcal = -100.0,
            targetKcal = 2000.0
        )
        assertTrue(segments.isEmpty())
    }

    @Test
    fun normalDay_calculatesSegmentsInOrderWithGaps() {
        val segments = calculateCalorieRingSegments(
            proteinG = 150.0,
            carbsG = 151.0,
            fatG = 51.0,
            consumedKcal = 1686.0,
            targetKcal = 2000.0
        )

        assertEquals(3, segments.size)
        assertEquals(MacroSegmentType.PROTEIN, segments[0].type)
        assertEquals(MacroSegmentType.CARBS, segments[1].type)
        assertEquals(MacroSegmentType.FAT, segments[2].type)

        assertEquals(-90f, segments[0].startAngle, 0.01f)

        val totalSegmentSweeps = segments.sumOf { it.sweepAngle.toDouble() }
        assertEquals(297.48, totalSegmentSweeps, 0.5)

        val gap1 = segments[1].startAngle - (segments[0].startAngle + segments[0].sweepAngle)
        assertEquals(3.0, gap1.toDouble(), 0.01)

        val gap2 = segments[2].startAngle - (segments[1].startAngle + segments[1].sweepAngle)
        assertEquals(3.0, gap2.toDouble(), 0.01)

        val endAngle = segments[2].startAngle + segments[2].sweepAngle
        assertEquals(213.48, endAngle.toDouble(), 0.5)
    }

    @Test
    fun oneMacroOnly_hasNoGaps() {
        val segments = calculateCalorieRingSegments(
            proteinG = 100.0,
            carbsG = 0.0,
            fatG = 0.0,
            consumedKcal = 400.0,
            targetKcal = 2000.0
        )

        assertEquals(1, segments.size)
        assertEquals(MacroSegmentType.PROTEIN, segments[0].type)
        assertEquals(-90f, segments[0].startAngle, 0.01f)

        assertEquals(72f, segments[0].sweepAngle, 0.01f)
    }

    @Test
    fun zeroGramMacro_isSkippedEntirely() {
        val segments = calculateCalorieRingSegments(
            proteinG = 50.0,
            carbsG = 0.0,
            fatG = 20.0,
            consumedKcal = 800.0,
            targetKcal = 2000.0
        )

        assertEquals(2, segments.size)
        assertEquals(MacroSegmentType.PROTEIN, segments[0].type)
        assertEquals(MacroSegmentType.FAT, segments[1].type)
        assertFalse(segments.any { it.type == MacroSegmentType.CARBS })

        val gap = segments[1].startAngle - (segments[0].startAngle + segments[0].sweepAngle)
        assertEquals(3.0, gap.toDouble(), 0.01)
    }

    @Test
    fun overTarget_capsAtFullRingWithThreeGaps() {
        val segments = calculateCalorieRingSegments(
            proteinG = 150.0,
            carbsG = 150.0,
            fatG = 100.0,
            consumedKcal = 2500.0,
            targetKcal = 2000.0
        )

        assertEquals(3, segments.size)
        val totalSweeps = segments.sumOf { it.sweepAngle.toDouble() }
        assertEquals(351.0, totalSweeps, 0.5)
    }

    @Test
    fun verySmallSegment_skippedIfBelowOneDegree() {
        val segments = calculateCalorieRingSegments(
            proteinG = 200.0,
            carbsG = 0.0,
            fatG = 0.44,
            consumedKcal = 400.0,
            targetKcal = 2000.0
        )

        assertEquals(1, segments.size)
        assertEquals(MacroSegmentType.PROTEIN, segments[0].type)
        assertEquals(72f, segments[0].sweepAngle, 0.01f)
    }

    @Test
    fun twoTinySegments_bothSkipped() {
        val segments = calculateCalorieRingSegments(
            proteinG = 0.1,
            carbsG = 1000.0,
            fatG = 0.1,
            consumedKcal = 400.0,
            targetKcal = 2000.0
        )

        assertEquals(1, segments.size)
        assertEquals(MacroSegmentType.CARBS, segments[0].type)
        assertEquals(72f, segments[0].sweepAngle, 0.01f)
    }

    @Test
    fun gapsNeverProduceNegativeSweep_whenConsumedIsTiny() {
        val segments = calculateCalorieRingSegments(
            proteinG = 10.0,
            carbsG = 10.0,
            fatG = 10.0,
            consumedKcal = 1.0,
            targetKcal = 2000.0
        )

        assertTrue(segments.isEmpty())
        for (segment in segments) {
            assertTrue(segment.sweepAngle >= 0f)
        }
    }

    @Test
    fun shouldDrawNeutralCalorieArc_returnsTrue_whenCaloriesLoggedWithoutMacroSegments() {
        val segments = calculateCalorieRingSegments(
            proteinG = 0.0,
            carbsG = 0.0,
            fatG = 0.0,
            consumedKcal = 500.0,
            targetKcal = 2000.0
        )
        assertTrue(segments.isEmpty())

        assertTrue(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = 2000.0, isSegmentsEmpty = true))
        assertTrue(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = 2000.0, segments = segments))
    }

    @Test
    fun shouldDrawNeutralCalorieArc_returnsFalse_whenSegmentsExistOrNoCalories() {
        val segmentsWithMacros = calculateCalorieRingSegments(
            proteinG = 50.0,
            carbsG = 50.0,
            fatG = 20.0,
            consumedKcal = 500.0,
            targetKcal = 2000.0
        )
        assertFalse(segmentsWithMacros.isEmpty())

        assertFalse(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = 2000.0, isSegmentsEmpty = false))
        assertFalse(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = 2000.0, segments = segmentsWithMacros))

        assertFalse(shouldDrawNeutralCalorieArc(consumedKcal = 0.0, targetKcal = 2000.0, isSegmentsEmpty = true))
        assertFalse(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = 0.0, isSegmentsEmpty = true))
        assertFalse(shouldDrawNeutralCalorieArc(consumedKcal = 500.0, targetKcal = -100.0, isSegmentsEmpty = true))
    }
}
