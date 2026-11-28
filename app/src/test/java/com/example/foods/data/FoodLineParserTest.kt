package com.example.foods.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoodLineParserTest {

    private val sampleKeys = listOf(
        "energy_kcal",
        "alcohol_g",
        "ash_g",
        "caffeine_mg",
        "water_g"
    )

    @Test
    fun nullEntriesAreSkipped() {
        // Line with 5 values where indices 1, 3 are null -> only 3 FoodNutrientEntities should be returned
        val line = """{"id":"TEST:001","d":"Test Food","c":"Test Category","s":"TEST_SRC","n":[100.0,null,2.5,null,80.0],"p":[["cup",150.0]]}"""
        val parsed = parseFoodJsonLine(line, sampleKeys, valueCount = 5)

        assertNotNull(parsed)
        val nutrients = parsed!!.nutrients
        assertEquals(3, nutrients.size)
        assertEquals("energy_kcal", nutrients[0].nutrientKey)
        assertEquals(100.0, nutrients[0].amountPer100g!!, 0.001)
        assertEquals("ash_g", nutrients[1].nutrientKey)
        assertEquals(2.5, nutrients[1].amountPer100g!!, 0.001)
        assertEquals("water_g", nutrients[2].nutrientKey)
        assertEquals(80.0, nutrients[2].amountPer100g!!, 0.001)
    }

    @Test
    fun longerNArrayIsTruncated() {
        // Line has 7 values in n, but valueCount is 3 -> only the first 3 values should be processed
        val line = """{"id":"TEST:002","d":"Truncated Food","c":"Category","s":"SRC","n":[10.0,20.0,30.0,40.0,50.0,60.0,70.0],"p":[]}"""
        val parsed = parseFoodJsonLine(line, sampleKeys, valueCount = 3)

        assertNotNull(parsed)
        assertEquals(3, parsed!!.nutrients.size)
        assertEquals("energy_kcal", parsed.nutrients[0].nutrientKey)
        assertEquals("alcohol_g", parsed.nutrients[1].nutrientKey)
        assertEquals("ash_g", parsed.nutrients[2].nutrientKey)
    }

    @Test
    fun shorterNArrayIsAccepted() {
        // Line has only 2 values in n, while valueCount is 5 -> should accept and produce 2 nutrient entities
        val line = """{"id":"TEST:003","d":"Short Food","c":"Category","s":"SRC","n":[15.0,25.0],"p":[]}"""
        val parsed = parseFoodJsonLine(line, sampleKeys, valueCount = 5)

        assertNotNull(parsed)
        assertEquals(2, parsed!!.nutrients.size)
        assertEquals(15.0, parsed.nutrients[0].amountPer100g!!, 0.001)
        assertEquals(25.0, parsed.nutrients[1].amountPer100g!!, 0.001)
    }

    @Test
    fun malformedLineReturnsNull() {
        val brokenJson = """{"id":"TEST:004", "d": "Malformed"""
        val parsedBroken = parseFoodJsonLine(brokenJson, sampleKeys, valueCount = 5)
        assertNull(parsedBroken)

        val emptyLine = "   "
        val parsedEmpty = parseFoodJsonLine(emptyLine, sampleKeys, valueCount = 5)
        assertNull(parsedEmpty)

        val missingId = """{"d":"No ID","c":"Category","n":[1.0]}"""
        val parsedMissingId = parseFoodJsonLine(missingId, sampleKeys, valueCount = 5)
        assertNull(parsedMissingId)
    }

    @Test
    fun portionsParseCorrectly() {
        val line = """{"id":"TEST:005","d":"Portioned Food","c":"Category","s":"SRC","n":[50.0],"p":[["slice",28.0],["loaf",400.0]]}"""
        val parsed = parseFoodJsonLine(line, sampleKeys, valueCount = 5)

        assertNotNull(parsed)
        assertEquals("TEST:005", parsed!!.food.id)
        assertEquals("Portioned Food", parsed.food.description)
        assertEquals("Portioned Food", parsed.fts.description)

        val portions = parsed.portions
        assertEquals(2, portions.size)
        assertEquals("slice", portions[0].label)
        assertEquals(28.0, portions[0].gramWeight, 0.001)
        assertEquals(0, portions[0].sortOrder)

        assertEquals("loaf", portions[1].label)
        assertEquals(400.0, portions[1].gramWeight, 0.001)
        assertEquals(1, portions[1].sortOrder)
    }
}
