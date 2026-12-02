package com.example.workoutlog.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class RestTimerFormatTest {

    @Test
    fun formatsZeroSeconds() {
        assertEquals("0:00", formatRestTime(0))
    }

    @Test
    fun formatsFiveSeconds() {
        assertEquals("0:05", formatRestTime(5))
    }

    @Test
    fun formatsFiftyNineSeconds() {
        assertEquals("0:59", formatRestTime(59))
    }

    @Test
    fun formatsSixtySeconds() {
        assertEquals("1:00", formatRestTime(60))
    }

    @Test
    fun formatsNinetySeconds() {
        assertEquals("1:30", formatRestTime(90))
    }

    @Test
    fun formatsSixHundredSeconds() {
        assertEquals("10:00", formatRestTime(600))
    }
}
