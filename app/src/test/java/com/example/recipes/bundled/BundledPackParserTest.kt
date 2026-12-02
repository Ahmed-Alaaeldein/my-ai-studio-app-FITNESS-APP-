package com.example.recipes.bundled

import com.example.customfoods.domain.isCustomId
import com.example.recipes.bundled.domain.BundledPackParser
import com.example.recipes.bundled.domain.MAX_BUNDLED_JSONL_LINES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledPackParserTest {

    @Test
    fun validManifestAndJsonlParsedCorrectly() {
        val manifest = BundledPackParser.parseManifest("""{"packId":"egypt","dataVersion":2}""")
        assertNotNull(manifest)
        assertEquals("egypt", manifest!!.packId)
        assertEquals(2, manifest.dataVersion)

        val jsonl = """
            {"key":"koshari_bowl","name":"  Koshari Bowl  ","servings":4,"cookedWeightG":850.5,"ingredients":[{"foodId":"usda_rice","name":"White Rice","grams":200},{"foodId":"usda_lentils","name":"Lentils","grams":150}]}
            
            {"key":"ful_medames","name":"Ful Medames","servings":2,"cookedWeightG":null,"ingredients":[{"foodId":"usda_fava","name":"Fava Beans","grams":250}]}
        """.trimIndent()

        val result = BundledPackParser.parseRecipesJsonl(jsonl)
        assertEquals(2, result.recipes.size)
        assertEquals(0, result.skippedCount)
        assertFalse(result.truncated)

        val first = result.recipes[0]
        assertEquals("koshari_bowl", first.key)
        assertEquals("custom_bundled_koshari_bowl", first.stableId)
        assertEquals("Koshari Bowl", first.name)
        assertEquals(4, first.servings)
        assertEquals(850.5, first.cookedWeightG!!, 0.001)
        assertEquals(2, first.ingredients.size)

        val second = result.recipes[1]
        assertEquals("ful_medames", second.key)
        assertNull(second.cookedWeightG)
    }

    @Test
    fun malformedManifestReturnsNull() {
        assertNull(BundledPackParser.parseManifest("{not json"))
        assertNull(BundledPackParser.parseManifest("""{"packId":"Egypt-Bad","dataVersion":1}"""))
        assertNull(BundledPackParser.parseManifest("""{"packId":"egypt","dataVersion":0}"""))
        assertNull(BundledPackParser.parseManifest("""{"packId":"egypt","dataVersion":1.5}"""))
        assertNull(BundledPackParser.parseManifest("""{"packId":"   ","dataVersion":1}"""))
    }

    @Test
    fun malformedJsonLineSkippedAndCounted() {
        val jsonl = """
            {"key":"good_dish","name":"Good Dish","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"broken_json","name":
            {"key":"blank_name","name":"   ","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"no_ing","name":"No Ing","servings":1,"ingredients":[]}
        """.trimIndent()

        val result = BundledPackParser.parseRecipesJsonl(jsonl)
        assertEquals(1, result.recipes.size)
        assertEquals("good_dish", result.recipes.single().key)
        assertEquals(3, result.invalidLineCount)
        assertEquals(0, result.duplicateKeyCount)
        assertEquals(3, result.skippedCount)
    }

    @Test
    fun invalidKeyFormatSkipped() {
        val longKey = "a".repeat(65)
        val jsonl = """
            {"key":"BadKey","name":"Upper","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"bad-key","name":"Hyphen","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"$longKey","name":"TooLong","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"valid_key_1","name":"Valid","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
        """.trimIndent()

        val result = BundledPackParser.parseRecipesJsonl(jsonl)
        assertEquals(1, result.recipes.size)
        assertEquals("valid_key_1", result.recipes.single().key)
        assertEquals(3, result.invalidLineCount)
    }

    @Test
    fun duplicateKeysSkippedKeepingFirst() {
        val jsonl = """
            {"key":"ful_medames","name":"First Ful","servings":2,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"ful_medames","name":"Second Ful","servings":4,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":200}]}
        """.trimIndent()

        val result = BundledPackParser.parseRecipesJsonl(jsonl)
        assertEquals(1, result.recipes.size)
        assertEquals("First Ful", result.recipes.single().name)
        assertEquals(1, result.duplicateKeyCount)
        assertEquals(0, result.invalidLineCount)
    }

    @Test
    fun zeroOrNegativeGramsAndCookedWeight() {
        val jsonl = """
            {"key":"zero_g","name":"Zero G","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":0}]}
            {"key":"neg_g","name":"Neg G","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":-10}]}
            {"key":"zero_cook","name":"Zero Cook","servings":1,"cookedWeightG":0,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"neg_cook","name":"Neg Cook","servings":1,"cookedWeightG":-50,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
            {"key":"ok_cook","name":"Ok Cook","servings":1,"cookedWeightG":120,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}
        """.trimIndent()

        val result = BundledPackParser.parseRecipesJsonl(jsonl)
        assertEquals(1, result.recipes.size)
        assertEquals("ok_cook", result.recipes.single().key)
        assertEquals(4, result.invalidLineCount)
    }

    @Test
    fun capsParsingAtMaxJsonlLines() {
        val lines = (1..(MAX_BUNDLED_JSONL_LINES + 10)).joinToString("\n") { idx ->
            """{"key":"dish_$idx","name":"Dish $idx","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Oats","grams":100}]}"""
        }

        val result = BundledPackParser.parseRecipesJsonl(lines)
        assertEquals(MAX_BUNDLED_JSONL_LINES, result.recipes.size)
        assertTrue(result.truncated)
    }

    @Test
    fun isCustomIdRecognizesBundledPrefix() {
        assertTrue(isCustomId("custom_bundled_koshari"))
        assertTrue(isCustomId("CUSTOM:123"))
        assertFalse(isCustomId("USDA_SR_LEGACY:171287"))
    }
}
