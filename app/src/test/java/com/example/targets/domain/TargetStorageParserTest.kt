package com.example.targets.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TargetStorageParserTest {

    @Test
    fun roundTrip_preservesAllValues() {
        val original = TargetStorageData(
            macro = MacroTargetSettings(
                mode = MacroMode.GRAMS,
                proteinCustom = true,
                proteinValue = 120.0,
                proteinUnitIsGrams = true,
                fatPercent = 25.0,
                gramsModeValues = GramsMacros(proteinG = 120.0, carbsG = 250.0, fatG = 60.0)
            ),
            highlighted = listOf("fiber_g", "calcium_mg", "iron_mg"),
            nutrients = mapOf(
                "fiber_g" to NutrientTargetSetting(
                    key = "fiber_g",
                    targetCustom = true,
                    target = 40.0,
                    maxCustom = false,
                    max = null,
                    visible = true
                ),
                "sodium_mg" to NutrientTargetSetting(
                    key = "sodium_mg",
                    targetCustom = false,
                    target = null,
                    maxCustom = true,
                    max = 2000.0,
                    visible = false
                )
            )
        )

        val json = TargetStorageParser.serialize(original)
        val parsed = TargetStorageParser.parse(json)

        assertEquals(MacroMode.GRAMS, parsed.macro.mode)
        assertTrue(parsed.macro.proteinCustom)
        assertEquals(120.0, parsed.macro.proteinValue!!, 0.001)
        assertTrue(parsed.macro.proteinUnitIsGrams)
        assertEquals(25.0, parsed.macro.fatPercent, 0.001)
        assertEquals(120.0, parsed.macro.gramsModeValues.proteinG, 0.001)
        assertEquals(250.0, parsed.macro.gramsModeValues.carbsG, 0.001)
        assertEquals(60.0, parsed.macro.gramsModeValues.fatG, 0.001)

        assertEquals(listOf("fiber_g", "calcium_mg", "iron_mg"), parsed.highlighted)

        val fiber = parsed.nutrients["fiber_g"]
        assertNotNull(fiber)
        assertTrue(fiber!!.targetCustom)
        assertEquals(40.0, fiber.target!!, 0.001)
        assertFalse(fiber.maxCustom)
        assertNull(fiber.max)
        assertTrue(fiber.visible)

        val sodium = parsed.nutrients["sodium_mg"]
        assertNotNull(sodium)
        assertFalse(sodium!!.targetCustom)
        assertNull(sodium.target)
        assertTrue(sodium.maxCustom)
        assertEquals(2000.0, sodium.max!!, 0.001)
        assertFalse(sodium.visible)
    }

    @Test
    fun corruptOrNullJson_fallsBackToDefaults() {
        val fromNull = TargetStorageParser.parse(null)
        assertEquals(MacroMode.PERCENT, fromNull.macro.mode)
        assertEquals(8, fromNull.highlighted.size)

        val fromEmpty = TargetStorageParser.parse("")
        assertEquals(MacroMode.PERCENT, fromEmpty.macro.mode)

        val fromCorrupt = TargetStorageParser.parse("{invalid json!@#$")
        assertEquals(MacroMode.PERCENT, fromCorrupt.macro.mode)
        assertEquals(8, fromCorrupt.highlighted.size)
    }

    @Test
    fun unknownKeys_ignoredSafely() {
        val jsonWithUnknownKeys = """
            {
                "macro": {
                    "mode": "PERCENT",
                    "fatPercent": 32.0,
                    "futureFeatureFlag": true,
                    "unrecognizedField": 999
                },
                "unknownTopLevel": "abc",
                "highlighted": ["iron_mg", "magnesium_mg"],
                "nutrients": {
                    "iron_mg": {
                        "targetCustom": true,
                        "target": 25.0,
                        "futureNutrientProperty": "foo"
                    }
                }
            }
        """.trimIndent()

        val parsed = TargetStorageParser.parse(jsonWithUnknownKeys)
        assertEquals(MacroMode.PERCENT, parsed.macro.mode)
        assertEquals(32.0, parsed.macro.fatPercent, 0.001)
        assertEquals(listOf("iron_mg", "magnesium_mg"), parsed.highlighted)
        val iron = parsed.nutrients["iron_mg"]
        assertNotNull(iron)
        assertTrue(iron!!.targetCustom)
        assertEquals(25.0, iron.target!!, 0.001)
    }
}
