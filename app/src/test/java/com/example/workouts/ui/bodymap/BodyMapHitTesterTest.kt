package com.example.workouts.ui.bodymap

import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.ParsedFigure
import com.example.workouts.domain.ParsedRegion
import com.example.workouts.domain.ViewBox
import android.graphics.RectF
import android.graphics.Region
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
class BodyMapHitTesterTest {

    @Test
    fun testT6_hitTesting_rectangles_overlap_leftRight_andNonTappable() {
        val figure = ParsedFigure(
            gender = FigureGender.MALE,
            side = FigureSide.FRONT,
            viewBox = ViewBox(0f, 0f, 724f, 1448f),
            regions = listOf(
                // Region 1: Chest with separate left and right rectangle paths
                ParsedRegion(
                    slug = "chest",
                    leftPaths = listOf("M100 100h100v100h-100z"),
                    rightPaths = listOf("M300 100h100v100h-100z"),
                    commonPaths = emptyList()
                ),
                // Region 2: Abs overlapping chest slightly at (150, 150)
                ParsedRegion(
                    slug = "abs",
                    leftPaths = listOf("M150 150h100v100h-100z"),
                    rightPaths = emptyList(),
                    commonPaths = emptyList()
                ),
                // Region 3: Non-tappable head slug
                ParsedRegion(
                    slug = "head",
                    leftPaths = listOf("M0 0h50v50h-50z"),
                    rightPaths = emptyList(),
                    commonPaths = emptyList()
                )
            )
        )

        val prepared = prepareFigure(figure)


        // Point inside chest left (150, 120) -> CHEST
        assertEquals(MuscleRegion.CHEST, prepared.hitTest(150f, 120f))

        // Point inside chest right (350, 150) -> CHEST (proves left + right are one region)
        assertEquals(MuscleRegion.CHEST, prepared.hitTest(350f, 150f))

        // Overlap point (160, 160): chest was listed first in regions -> topmost wins (CHEST)
        assertEquals(MuscleRegion.CHEST, prepared.hitTest(160f, 160f))

        // Point exclusively inside abs (220, 220) -> ABS
        assertEquals(MuscleRegion.ABS, prepared.hitTest(220f, 220f))

        // Point inside head (25, 25): non-tappable non-muscle slug -> null
        assertNull(prepared.hitTest(25f, 25f))

        // Outside point (600, 600) -> null
        assertNull(prepared.hitTest(600f, 600f))
    }

    @Test
    fun testT6_hitTesting_realCurvedMultiSegmentSvgPath() {
        // Condition 4: Real multi-segment bezier curve chest path from react-native-body-highlighter male_front
        val realCurvedChestD = "M272.91 422.84c-18.95-17.19-22-57-12.64-78.79 5.57-12.99 26.54-24.37 39.97-25.87q20.36-2.26 37.02.75c9.74 1.76 16.13 15.64 18.41 25.04 3.99 16.48 3.23 31.38 1.67 48.06q-1.35 14.35-2.05 16.89c-6.52 23.5-38.08 29.23-58.28 24.53-9.12-2.12-17.24-4.38-24.1-10.61z"

        val figure = ParsedFigure(
            gender = FigureGender.MALE,
            side = FigureSide.FRONT,
            viewBox = ViewBox(0f, 0f, 724f, 1448f),
            regions = listOf(
                ParsedRegion(
                    slug = "chest",
                    leftPaths = listOf(realCurvedChestD),
                    rightPaths = emptyList(),
                    commonPaths = emptyList()
                )
            )
        )

        val prepared = prepareFigure(figure)

        // Point (320, 380) is inside the curved chest shape -> hits CHEST
        val insideHit = prepared.hitTest(320f, 380f)
        assertEquals(MuscleRegion.CHEST, insideHit)

        // Point (100, 100) is far outside -> misses (null)
        val outsideHit = prepared.hitTest(100f, 100f)
        assertNull(outsideHit)
    }

    @Test
    fun testT6_hitTesting_centeredUniformScaling_onWideContainer() {
        // Container is 400 x 240, viewBox is 724 x 1448 (aspect 0.5 -> drawn figure is 120 x 240 centered at x=[140..260])
        val figure = ParsedFigure(
            gender = FigureGender.MALE,
            side = FigureSide.FRONT,
            viewBox = ViewBox(0f, 0f, 724f, 1448f),
            regions = listOf(
                ParsedRegion(
                    slug = "chest",
                    leftPaths = listOf("M100 100h524v300h-524z"),
                    rightPaths = emptyList(),
                    commonPaths = emptyList()
                )
            )
        )
        val prepared = prepareFigure(figure)
        val transform = computeFigureTransform(400f, 240f, figure.viewBox)
        assertEquals(240f / 1448f, transform.scale, 1e-4f)
        assertEquals(140f, transform.offsetX, 0.5f)
        assertEquals(0f, transform.offsetY, 1e-4f)

        // Tap inside centered chest area (canvas X=200 -> vx=362, canvas Y=40 -> vy=241) -> hits CHEST
        val (hitVx, hitVy) = prepared.screenToViewBox(200f, 40f, 400f, 240f)
        assertEquals(MuscleRegion.CHEST, prepared.hitTest(hitVx, hitVy))

        // Tap in left letterbox margin (canvas X=50, canvas Y=40 -> vx < 0) -> misses (null)
        val (missVx, missVy) = prepared.screenToViewBox(50f, 40f, 400f, 240f)
        assertNull(prepared.hitTest(missVx, missVy))
    }
}
