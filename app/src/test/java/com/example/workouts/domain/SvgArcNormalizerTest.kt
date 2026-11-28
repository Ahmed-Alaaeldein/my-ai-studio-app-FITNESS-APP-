package com.example.workouts.domain

import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SvgArcNormalizerTest {

    @Test
    fun `separates compact arc flags glued to following coordinates`() {
        val raw = "M10 20a910.025 910.025 0 0136.94-.25Z"
        val normalized = SvgArcNormalizer.normalizeArcFlags(raw)
        assertEquals("M10 20a910.025 910.025 0 0 1 36.94 -.25Z", normalized)
        // Verify Compose PathParser accepts the normalized string without throwing
        PathParser().parsePathString(normalized).toPath()
    }

    @Test
    fun `keeps already spaced arc flags valid and intact`() {
        val raw = "M0 0 a 10 20 0 0 1 30 40 L 50 60 Z"
        val normalized = SvgArcNormalizer.normalizeArcFlags(raw)
        assertEquals("M0 0 a 10 20 0 0 1 30 40 L 50 60 Z", normalized)
    }

    @Test
    fun `separates negative and leading-dot coordinates right after sweep flag`() {
        val negAfterFlag = "M0 0a5 5 0 10-12.5-3.4"
        assertEquals("M0 0a5 5 0 1 0 -12.5 -3.4", SvgArcNormalizer.normalizeArcFlags(negAfterFlag))

        val dotAfterFlag = "M0 0a5 5 0 01.5-.25"
        assertEquals("M0 0a5 5 0 0 1 .5 -.25", SvgArcNormalizer.normalizeArcFlags(dotAfterFlag))
    }

    @Test
    fun `normalizes multiple implicit arc tuples and both uppercase A and lowercase a`() {
        val raw = "M1 2a10 10 0 015 5 12 12 0 10-6-7L20 30A50,50,0,11100,200Z"
        val normalized = SvgArcNormalizer.normalizeArcFlags(raw)
        assertEquals(
            "M1 2a10 10 0 0 1 5 5 12 12 0 1 0 -6 -7L20 30A50 50 0 1 1 100 200Z",
            normalized
        )
        PathParser().parsePathString(normalized).toPath()
    }

    @Test
    fun `returns paths with no arc commands completely unchanged`() {
        val raw = "M10,20 L30,40 C50,60 70,80 90,100 H120 V140 Z"
        val normalized = SvgArcNormalizer.normalizeArcFlags(raw)
        assertSame(raw, normalized)
    }

    @Test
    fun `parseBodyFigure normalizes compact arc flags when parsing JSON figure`() {
        val json = """
            {
              "gender": "male",
              "side": "front",
              "viewBox": "0 0 100 100",
              "regions": [
                {
                  "slug": "chest",
                  "common": ["M0 0a910.025 910.025 0 0136.94-.25Z"],
                  "left": ["M5 5A10 10 0 1120 30Z"],
                  "right": []
                }
              ]
            }
        """.trimIndent()

        val result = parseBodyFigure(json)
        assertTrue("Expected Success, got $result", result is BodyFigureParseResult.Success)
        val region = (result as BodyFigureParseResult.Success).figure.regions.single()
        assertEquals(listOf("M0 0a910.025 910.025 0 0 1 36.94 -.25Z"), region.commonPaths)
        assertEquals(listOf("M5 5A10 10 0 1 1 20 30Z"), region.leftPaths)
    }
}
