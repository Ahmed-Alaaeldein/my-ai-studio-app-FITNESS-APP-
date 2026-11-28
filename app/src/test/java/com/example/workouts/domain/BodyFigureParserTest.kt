package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BodyFigureParserTest {

    @Test
    fun testT3_parseBodyFigure_validAndStub() {
        val stubJson = """
            {
              "source": "test",
              "gender": "male",
              "side": "front",
              "viewBox": "0 0 724 1448",
              "regions": [
                {"slug": "chest", "left": ["M18 29h145v232h-145z"], "right": [], "common": []},
                {"slug": "abs", "left": ["M380 29h145v232h-145z"], "right": [], "common": []}
              ],
              "stub": true
            }
        """.trimIndent()

        val result = parseBodyFigure(stubJson)
        assertTrue(result is BodyFigureParseResult.Success)
        val success = result as BodyFigureParseResult.Success
        assertEquals(FigureGender.MALE, success.figure.gender)
        assertEquals(FigureSide.FRONT, success.figure.side)
        assertEquals(0f, success.figure.viewBox.minX)
        assertEquals(0f, success.figure.viewBox.minY)
        assertEquals(724f, success.figure.viewBox.width)
        assertEquals(1448f, success.figure.viewBox.height)
        assertEquals(2, success.figure.regions.size)
        assertEquals("chest", success.figure.regions[0].slug)
        assertEquals(listOf("M18 29h145v232h-145z"), success.figure.regions[0].leftPaths)
        assertTrue(success.figure.isStub)
    }

    @Test
    fun testT3_parseBodyFigure_femaleBackNegativeMinY() {
        val femaleFrontJson = """
            {
              "source": "test",
              "gender": "female",
              "side": "back",
              "viewBox": "-50 -40 734 1538",
              "regions": [
                {"slug": "gluteal", "left": ["M10 10h50v50h-50z"], "right": ["M70 10h50v50h-50z"], "common": []}
              ]
            }
        """.trimIndent()

        val result = parseBodyFigure(femaleFrontJson)
        assertTrue(result is BodyFigureParseResult.Success)
        val success = result as BodyFigureParseResult.Success
        assertEquals(FigureGender.FEMALE, success.figure.gender)
        assertEquals(FigureSide.BACK, success.figure.side)
        assertEquals(-50f, success.figure.viewBox.minX)
        assertEquals(-40f, success.figure.viewBox.minY)
        assertEquals(734f, success.figure.viewBox.width)
        assertEquals(1538f, success.figure.viewBox.height)
        assertEquals(2, success.figure.regions[0].allPaths.size)
        assertFalse(success.figure.isStub)
    }

    @Test
    fun testT3_parseBodyFigure_malformedJson() {
        val malformed = "{ this is not valid json } "
        val result = parseBodyFigure(malformed)
        assertTrue("Expected MalformedJson but got $result", result is BodyFigureParseResult.MalformedJson)
    }

    @Test
    fun testT3_parseBodyFigure_emptyString() {
        val result = parseBodyFigure("")
        assertTrue("Expected MalformedJson for blank input but got $result", result is BodyFigureParseResult.MalformedJson)
    }

    @Test
    fun testT3_parseBodyFigure_missingViewBox() {
        val noViewBox = """
            {
              "gender": "male",
              "side": "front",
              "regions": [{"slug": "chest", "left": ["M0 0h10v10z"]}]
            }
        """.trimIndent()
        val result = parseBodyFigure(noViewBox)
        assertTrue("Expected MissingViewBox but got $result", result is BodyFigureParseResult.MissingViewBox)
    }

    @Test
    fun testT3_parseBodyFigure_emptyRegions() {
        val emptyRegions = """
            {
              "gender": "male",
              "side": "front",
              "viewBox": "0 0 100 200",
              "regions": []
            }
        """.trimIndent()
        val result = parseBodyFigure(emptyRegions)
        assertTrue("Expected EmptyRegions but got $result", result is BodyFigureParseResult.EmptyRegions)
    }
}
