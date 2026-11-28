package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SamplingUtilsTest {

    @Test
    fun test_360x360_withTarget160_returns2() {
        assertEquals(2, calculateInSampleSize(360, 360, 160))
    }

    @Test
    fun test_480x320_withTarget160_returns2() {
        assertEquals(2, calculateInSampleSize(480, 320, 160))
    }

    @Test
    fun test_100x100_withTarget160_returns1() {
        assertEquals(1, calculateInSampleSize(100, 100, 160))
    }

    @Test
    fun test_1000x800_withTarget160_returns4() {
        assertEquals(4, calculateInSampleSize(1000, 800, 160))
    }

    @Test
    fun test_320x320_withTarget160_returns2() {
        assertEquals(2, calculateInSampleSize(320, 320, 160))
    }

    @Test
    fun test_319x320_withTarget160_returns1() {
        assertEquals(1, calculateInSampleSize(319, 320, 160))
    }

    @Test
    fun test_640x480_withTarget160_returns2() {
        assertEquals(2, calculateInSampleSize(640, 480, 160))
    }

    @Test
    fun test_160x160_withTarget160_returns1() {
        assertEquals(1, calculateInSampleSize(160, 160, 160))
    }

    @Test
    fun test_80x80_withTarget160_returns1() {
        assertEquals(1, calculateInSampleSize(80, 80, 160))
    }
}
