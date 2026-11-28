package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterButtonLabelsTest {

    @Test
    fun buildFilterButtonState_sourceAll() {
        val state = buildFilterButtonState(
            kind = FilterKind.SOURCE,
            selectedValue = null,
            count = 1324
        )
        assertEquals(FilterKind.SOURCE, state.kind)
        assertTrue(state.isAll)
        assertEquals("", state.value)
        assertEquals(1324, state.count)
    }

    @Test
    fun buildFilterButtonState_sourceExplicitAllString() {
        val state = buildFilterButtonState(
            kind = FilterKind.SOURCE,
            selectedValue = "All",
            count = 2200
        )
        assertEquals(FilterKind.SOURCE, state.kind)
        assertTrue(state.isAll)
        assertEquals("", state.value)
        assertEquals(2200, state.count)
    }

    @Test
    fun buildFilterButtonState_sourceSpecificWithCount() {
        val state = buildFilterButtonState(
            kind = FilterKind.SOURCE,
            selectedValue = "GIF Set",
            count = 1324
        )
        assertEquals(FilterKind.SOURCE, state.kind)
        assertFalse(state.isAll)
        assertEquals("GIF Set", state.value)
        assertEquals(1324, state.count)
    }

    @Test
    fun buildFilterButtonState_muscleSpecific() {
        val state = buildFilterButtonState(
            kind = FilterKind.MUSCLE,
            selectedValue = "chest",
            count = 45
        )
        assertEquals(FilterKind.MUSCLE, state.kind)
        assertFalse(state.isAll)
        assertEquals("chest", state.value)
        assertEquals(45, state.count)
    }

    @Test
    fun buildFilterButtonState_equipmentLongValueHandling() {
        val longEquipment = "dumbbell bench press with neutral grip on stability ball"
        val state = buildFilterButtonState(
            kind = FilterKind.EQUIPMENT,
            selectedValue = longEquipment,
            count = 3
        )
        assertEquals(FilterKind.EQUIPMENT, state.kind)
        assertFalse(state.isAll)
        assertEquals(longEquipment, state.value)
        assertEquals(3, state.count)
    }

    @Test
    fun buildFilterButtonState_emptyOrBlankIsAll() {
        val state = buildFilterButtonState(
            kind = FilterKind.EQUIPMENT,
            selectedValue = "   ",
            count = 10
        )
        assertTrue(state.isAll)
        assertEquals("", state.value)
    }
}
