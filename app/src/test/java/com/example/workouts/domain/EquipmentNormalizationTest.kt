package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class EquipmentNormalizationTest {

    @Test
    fun testAllRequiredEquipmentMappings() {
        assertEquals("body weight", normalizeEquipment("body weight"))
        assertEquals("body weight", normalizeEquipment("body only"))
        assertEquals("cable", normalizeEquipment("cable"))
        assertEquals("leverage machine", normalizeEquipment("leverage machine"))
        assertEquals("assisted", normalizeEquipment("assisted"))
        assertEquals("medicine ball", normalizeEquipment("medicine ball"))
        assertEquals("exercise ball", normalizeEquipment("stability ball"))
        assertEquals("exercise ball", normalizeEquipment("exercise ball"))
        assertEquals("resistance band", normalizeEquipment("band"))
        assertEquals("resistance band", normalizeEquipment("bands"))
        assertEquals("resistance band", normalizeEquipment("resistance band"))
        assertEquals("barbell", normalizeEquipment("barbell"))
        assertEquals("barbell", normalizeEquipment("olympic barbell"))
        assertEquals("rope", normalizeEquipment("rope"))
        assertEquals("dumbbell", normalizeEquipment("dumbbell"))
        assertEquals("ez barbell", normalizeEquipment("ez barbell"))
        assertEquals("ez barbell", normalizeEquipment("e-z curl bar"))
        assertEquals("sled machine", normalizeEquipment("sled machine"))
        assertEquals("kettlebell", normalizeEquipment("kettlebell"))
        assertEquals("kettlebell", normalizeEquipment("kettlebells"))
        assertEquals("weighted", normalizeEquipment("weighted"))
        assertEquals("bosu ball", normalizeEquipment("bosu ball"))
        assertEquals("foam roller", normalizeEquipment("roller"))
        assertEquals("foam roller", normalizeEquipment("foam roll"))
        assertEquals("wheel roller", normalizeEquipment("wheel roller"))
        assertEquals("smith machine", normalizeEquipment("smith machine"))
        assertEquals("machine", normalizeEquipment("machine"))
        assertEquals("other", normalizeEquipment("other"))
        assertEquals("none specified", normalizeEquipment(null))
        assertEquals("none specified", normalizeEquipment(""))
        assertEquals("none specified", normalizeEquipment("   "))
    }

    @Test
    fun testUnknownEquipment_isTrimmedAndLowercased() {
        assertEquals("suspension trainer", normalizeEquipment("  Suspension Trainer  "))
        assertEquals("sandbag", normalizeEquipment("SANDBAG"))
    }
}
