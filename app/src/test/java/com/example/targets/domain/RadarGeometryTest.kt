package com.example.targets.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RadarGeometryTest {

    private val delta = 0.01

    @Test
    fun testRadiusFraction() {
        assertEquals(0.0, radiusFraction(0.0).toDouble(), delta)
        assertEquals(0.4, radiusFraction(50.0).toDouble(), delta)
        assertEquals(0.8, radiusFraction(100.0).toDouble(), delta)
        assertEquals(1.0, radiusFraction(125.0).toDouble(), delta)
        assertEquals(1.0, radiusFraction(200.0).toDouble(), delta)
        assertEquals(0.0, radiusFraction(-15.0).toDouble(), delta)
    }

    @Test
    fun testAxisAngleDegrees_8Axes() {
        val expected = listOf(-90.0, -45.0, 0.0, 45.0, 90.0, 135.0, 180.0, 225.0)
        for (i in expected.indices) {
            assertEquals("8 axes index $i", expected[i], axisAngleDegrees(i, 8), delta)
        }
    }

    @Test
    fun testAxisAngleDegrees_4Axes() {
        val expected = listOf(-90.0, 0.0, 90.0, 180.0)
        for (i in expected.indices) {
            assertEquals("4 axes index $i", expected[i], axisAngleDegrees(i, 4), delta)
        }
    }

    @Test
    fun testAxisAngleDegrees_3Axes() {
        val expected = listOf(-90.0, 30.0, 150.0)
        for (i in expected.indices) {
            assertEquals("3 axes index $i", expected[i], axisAngleDegrees(i, 3), delta)
        }
    }

    @Test
    fun testVertexCoordinates_4AxesAt100Percent() {
        val center = Pair(0.0f, 0.0f)
        val radius = 100.0f
        val fraction = radiusFraction(100.0) // 0.8f

        // Axis 0: angle -90° (top) -> (0.0, -80.0)
        val v0 = vertexCoordinates(center, radius, axisAngleDegrees(0, 4), fraction)
        assertEquals(0.0, v0.first.toDouble(), delta)
        assertEquals(-80.0, v0.second.toDouble(), delta)

        // Axis 1: angle 0° (right) -> (80.0, 0.0)
        val v1 = vertexCoordinates(center, radius, axisAngleDegrees(1, 4), fraction)
        assertEquals(80.0, v1.first.toDouble(), delta)
        assertEquals(0.0, v1.second.toDouble(), delta)

        // Axis 2: angle 90° (bottom) -> (0.0, 80.0)
        val v2 = vertexCoordinates(center, radius, axisAngleDegrees(2, 4), fraction)
        assertEquals(0.0, v2.first.toDouble(), delta)
        assertEquals(80.0, v2.second.toDouble(), delta)

        // Axis 3: angle 180° (left) -> (-80.0, 0.0)
        val v3 = vertexCoordinates(center, radius, axisAngleDegrees(3, 4), fraction)
        assertEquals(-80.0, v3.first.toDouble(), delta)
        assertEquals(0.0, v3.second.toDouble(), delta)
    }

    @Test
    fun testStatePriority_noTarget() {
        // Target is null -> NO_TARGET
        val state = classifyRadarAxisState(
            target = null,
            reportingCount = 2,
            totalEntriesCount = 2,
            totalAmount = 25.0,
            max = 50.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.NO_TARGET, state)
    }

    @Test
    fun testStatePriority_notReportedWithNoTarget() {
        // Combination: not reported AND no target -> NO_TARGET takes priority
        val state = classifyRadarAxisState(
            target = null,
            reportingCount = 0,
            totalEntriesCount = 3,
            totalAmount = 0.0,
            max = null,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.NO_TARGET, state)
    }

    @Test
    fun testStatePriority_noTargetOverMax() {
        // Combination: no target AND over max -> NO_TARGET takes priority
        val state = classifyRadarAxisState(
            target = null,
            reportingCount = 2,
            totalEntriesCount = 2,
            totalAmount = 100.0,
            max = 50.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.NO_TARGET, state)
    }

    @Test
    fun testStatePriority_notReported() {
        // Target present, total logged foods > 0, reporting count == 0 -> NOT_REPORTED
        val state = classifyRadarAxisState(
            target = 28.0,
            reportingCount = 0,
            totalEntriesCount = 4,
            totalAmount = 0.0,
            max = 100.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.NOT_REPORTED, state)
    }

    @Test
    fun testStatePriority_overMax() {
        // Target present, reported in all foods, total > max -> OVER_MAX
        val state = classifyRadarAxisState(
            target = 2300.0,
            reportingCount = 3,
            totalEntriesCount = 3,
            totalAmount = 2800.0,
            max = 2300.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.OVER_MAX, state)
    }

    @Test
    fun testStatePriority_partialAndOverMax() {
        // Combination: partial coverage AND over max -> OVER_MAX takes priority
        val state = classifyRadarAxisState(
            target = 1000.0,
            reportingCount = 1,
            totalEntriesCount = 3,
            totalAmount = 2500.0,
            max = 2000.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.OVER_MAX, state)
    }

    @Test
    fun testStatePriority_partial() {
        // Target present, reporting in some foods (1 of 3), under max -> PARTIAL
        val state = classifyRadarAxisState(
            target = 100.0,
            reportingCount = 1,
            totalEntriesCount = 3,
            totalAmount = 60.0,
            max = 200.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.PARTIAL, state)
    }

    @Test
    fun testStatePriority_value() {
        // Target present, full coverage, under max -> VALUE
        val state = classifyRadarAxisState(
            target = 100.0,
            reportingCount = 3,
            totalEntriesCount = 3,
            totalAmount = 90.0,
            max = 200.0,
            maxIsSupplementOnly = false
        )
        assertEquals(RadarAxisState.VALUE, state)
    }

    @Test
    fun testStatePriority_supplementOnlyMaxIgnoredForFoodTotals() {
        // Default max is supplement-only: total > max from food does NOT trigger OVER_MAX
        val state = classifyRadarAxisState(
            target = 400.0,
            reportingCount = 3,
            totalEntriesCount = 3,
            totalAmount = 600.0,
            max = 500.0,
            maxIsSupplementOnly = true
        )
        assertEquals(RadarAxisState.VALUE, state)
    }
}
