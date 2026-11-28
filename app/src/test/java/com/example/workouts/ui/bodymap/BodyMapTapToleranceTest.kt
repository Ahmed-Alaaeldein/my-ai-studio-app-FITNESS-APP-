package com.example.workouts.ui.bodymap

import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.ParsedFigure
import com.example.workouts.domain.ParsedRegion
import com.example.workouts.domain.ViewBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BodyMapTapToleranceTest {

    private fun rectPath(left: Int, top: Int, right: Int, bottom: Int): String =
        "M$left $top L$right $top L$right $bottom L$left $bottom Z"

    private fun region(slug: String, vararg commonPaths: String): ParsedRegion =
        ParsedRegion(
            slug = slug,
            leftPaths = emptyList(),
            rightPaths = emptyList(),
            commonPaths = commonPaths.toList()
        )

    private fun syntheticFigure(vararg regions: ParsedRegion): PreparedFigure {
        return prepareFigure(
            ParsedFigure(
                gender = FigureGender.MALE,
                side = FigureSide.FRONT,
                viewBox = ViewBox(0f, 0f, 200f, 200f),
                regions = regions.toList()
            )
        )
    }

    @Test
    fun `dpToViewBoxRadius converts 12dp accurately across density and scale`() {
        // 12 dp * density 3.0 = 36 px; at figureScale = 0.5 px/viewBox -> 72 viewBox units
        val radius = dpToViewBoxRadius(
            toleranceDp = BODY_MAP_TAP_TOLERANCE_DP,
            density = 3.0f,
            figureScale = 0.5f
        )
        assertEquals(72f, radius, 1e-4f)
        assertEquals(0f, dpToViewBoxRadius(12f, density = 0f, figureScale = 1f), 1e-4f)
        assertEquals(0f, dpToViewBoxRadius(12f, density = 2f, figureScale = 0f), 1e-4f)
    }

    @Test
    fun `direct hit always wins over nearby regions`() {
        val prepared = syntheticFigure(
            region("neck", rectPath(40, 40, 60, 60)),
            region("trapezius", rectPath(62, 40, 90, 60))
        )

        // Point (59, 50) is inside neck and only 3 units away from trapezius
        assertEquals(MuscleRegion.NECK, prepared.hitTest(59f, 50f))
        assertEquals(MuscleRegion.NECK, prepared.hitTestWithTolerance(59f, 50f, maxRadiusViewBox = 24f))
    }

    @Test
    fun `near miss within 12dp tolerance selects small muscle while outside tolerance returns null`() {
        val prepared = syntheticFigure(
            region("neck", rectPath(90, 90, 110, 100))
        )
        // Assume density = 2.0, scale = 1.0 -> 12 dp = 24 viewBox units
        val tolerance = dpToViewBoxRadius(BODY_MAP_TAP_TOLERANCE_DP, density = 2f, figureScale = 1f)
        assertEquals(24f, tolerance, 1e-4f)

        // Exact hit misses at (100, 115) — 15 viewBox units below bottom edge (y=100)
        assertNull(prepared.hitTest(100f, 115f))
        assertEquals(MuscleRegion.NECK, prepared.hitTestWithTolerance(100f, 115f, tolerance))

        // Outside tolerance at (100, 130) — 30 viewBox units away (> 24)
        assertNull(prepared.hitTestWithTolerance(100f, 130f, tolerance))
    }

    @Test
    fun `tie on same ring selects region whose sample is nearest the touch point`() {
        // Touch at (100, 100) with maxRadius = 24 -> rings are 6, 12, 18, 24.
        // Place BICEPS edge at x = 86 (distance 14 left) and DELTOIDS edge at x = 117 (distance 17 right).
        // Ring 2 (r=12) misses both; Ring 3 (r=18) hits both on the same ring!
        // Nearest-sample tie-breaker must pick BICEPS (14 < 17).
        val prepared = syntheticFigure(
            region("deltoids", rectPath(117, 80, 150, 120)),
            region("biceps", rectPath(50, 80, 86, 120))
        )

        assertNull(prepared.hitTest(100f, 100f))
        assertEquals(MuscleRegion.BICEPS, prepared.hitTestWithTolerance(100f, 100f, maxRadiusViewBox = 24f))
    }

    @Test
    fun `non-tappable regions are never selected by exact hit or tolerance`() {
        val prepared = syntheticFigure(
            region("head", rectPath(10, 10, 30, 30)),
            region("hair", rectPath(35, 10, 55, 30)),
            region("hands", rectPath(60, 10, 80, 30)),
            region("feet", rectPath(85, 10, 105, 30)),
            region("ankles", rectPath(110, 10, 130, 30)),
            region("knees", rectPath(135, 10, 155, 30))
        )

        val centers = listOf(20f, 45f, 70f, 95f, 120f, 145f)
        for (cx in centers) {
            assertNull("Direct hit on non-tappable x=$cx must be null", prepared.hitTest(cx, 20f))
            assertNull(
                "Tolerance hit near non-tappable x=$cx must be null",
                prepared.hitTestWithTolerance(cx, 35f, maxRadiusViewBox = 24f)
            )
        }
    }

    @Test
    fun `tapping on non-tappable region next to small muscle resolves to nearby tappable muscle within tolerance`() {
        val prepared = syntheticFigure(
            region("head", rectPath(80, 40, 120, 80)),
            region("neck", rectPath(90, 82, 110, 96))
        )
        // Touch inside non-tappable head at (100, 76), just 6 units above tappable neck
        assertNull(prepared.hitTest(100f, 76f))
        assertEquals(MuscleRegion.NECK, prepared.hitTestWithTolerance(100f, 76f, maxRadiusViewBox = 24f))
    }
}
