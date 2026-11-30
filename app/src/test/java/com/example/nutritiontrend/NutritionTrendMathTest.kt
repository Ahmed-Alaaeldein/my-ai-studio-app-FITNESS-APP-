package com.example.nutritiontrend

import com.example.nutritiontrend.domain.MacroSplitPercent
import com.example.nutritiontrend.domain.NutritionTrendSeriesPoint
import com.example.nutritiontrend.ui.BarChartBar
import com.example.nutritiontrend.ui.BarChartLayout
import com.example.nutritiontrend.ui.BarChartXLabel
import com.example.nutritiontrend.ui.BarChartYTick
import com.example.nutritiontrend.ui.NutritionTrendMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NutritionTrendMathTest {

    @Test
    fun `chart layout computes nice max step from data`() {
        val series = listOf(
            NutritionTrendSeriesPoint(100L, 1850.0),
            NutritionTrendSeriesPoint(101L, 2150.0)
        )
        val layout = NutritionTrendMath.computeBarChartLayout(
            series = series,
            targetKcal = 2000,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )

        // Peak is max(2150, 2000) = 2150. 2150 * 1.1 = 2365 -> nice max is 2500.0 (step 250)
        assertEquals(2500.0, layout.maxY, 0.001)
        assertEquals(3, layout.yTicks.size)
        assertEquals(2500.0, layout.yTicks[0].value, 0.001)
        assertEquals(1250.0, layout.yTicks[1].value, 0.001)
        assertEquals(0.0, layout.yTicks[2].value, 0.001)
    }

    @Test
    fun `chart layout places target line above max data`() {
        val series = listOf(NutritionTrendSeriesPoint(100L, 1500.0))
        val layout = NutritionTrendMath.computeBarChartLayout(
            series = series,
            targetKcal = 2400,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )

        // Peak is target 2400. 2400 * 1.1 = 2640 -> nice max is 2750.0
        assertNotNull(layout.targetLineY)
        assertTrue(layout.targetLineY!! < layout.bars[0].top) // target line is higher (smaller Y) than bar
    }

    @Test
    fun `chart layout empty series handles zero safely`() {
        val layout = NutritionTrendMath.computeBarChartLayout(
            series = emptyList(),
            targetKcal = null,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )

        assertTrue(layout.bars.isEmpty())
        assertTrue(layout.xLabels.isEmpty())
        assertNull(layout.targetLineY)
        assertEquals(2000.0, layout.maxY, 0.001)
    }

    @Test
    fun `chart layout single bar calculates valid bounds`() {
        val series = listOf(NutritionTrendSeriesPoint(100L, 2000.0))
        val layout = NutritionTrendMath.computeBarChartLayout(
            series = series,
            targetKcal = null,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )

        assertEquals(1, layout.bars.size)
        val bar = layout.bars[0]
        assertTrue(bar.left < bar.right)
        assertTrue(bar.top < bar.bottom)
        assertTrue(bar.isLogged)
        assertEquals(100L, bar.epochDay)
    }

    @Test
    fun `largest remainder sums to 100 for equal thirds`() {
        // 33.333333333333336 each
        val split = MacroSplitPercent(100.0 / 3.0, 100.0 / 3.0, 100.0 / 3.0)
        val whole = NutritionTrendMath.roundMacroSplitToWholePercents(split)

        assertNotNull(whole)
        assertEquals(100, whole!!.proteinPct + whole.carbsPct + whole.fatPct)
        // Tie broken in order protein (0), carbs (1), fat (2) -> protein gets +1
        assertEquals(34, whole.proteinPct)
        assertEquals(33, whole.carbsPct)
        assertEquals(33, whole.fatPct)
    }

    @Test
    fun `largest remainder handles single full macro`() {
        val split = MacroSplitPercent(0.0, 0.0, 100.0)
        val whole = NutritionTrendMath.roundMacroSplitToWholePercents(split)

        assertNotNull(whole)
        assertEquals(0, whole!!.proteinPct)
        assertEquals(0, whole.carbsPct)
        assertEquals(100, whole.fatPct)
        assertEquals(100, whole.proteinPct + whole.carbsPct + whole.fatPct)
    }

    @Test
    fun `largest remainder preserves 100 for random splits`() {
        val rng = Random(42)
        for (i in 0 until 100) {
            val r1 = rng.nextDouble(1.0, 100.0)
            val r2 = rng.nextDouble(1.0, 100.0)
            val r3 = rng.nextDouble(1.0, 100.0)
            val total = r1 + r2 + r3
            val split = MacroSplitPercent(
                (r1 / total) * 100.0,
                (r2 / total) * 100.0,
                (r3 / total) * 100.0
            )
            val whole = NutritionTrendMath.roundMacroSplitToWholePercents(split)
            assertNotNull(whole)
            assertEquals(100, whole!!.proteinPct + whole.carbsPct + whole.fatPct)
        }
    }

    @Test
    fun `largest remainder breaks ties in fixed order`() {
        // Exact 50 / 25 / 25
        val split1 = MacroSplitPercent(50.0, 25.0, 25.0)
        val whole1 = NutritionTrendMath.roundMacroSplitToWholePercents(split1)
        assertNotNull(whole1)
        assertEquals(50, whole1!!.proteinPct)
        assertEquals(25, whole1.carbsPct)
        assertEquals(25, whole1.fatPct)

        // Exact tie with 1 remainder to distribute: 33.333, 33.333, 33.334
        val split2 = MacroSplitPercent(33.333, 33.333, 33.334)
        val whole2 = NutritionTrendMath.roundMacroSplitToWholePercents(split2)
        assertNotNull(whole2)
        assertEquals(33, whole2!!.proteinPct)
        assertEquals(33, whole2.carbsPct)
        assertEquals(34, whole2.fatPct) // 0.334 is strictly highest remainder
        assertEquals(100, whole2.proteinPct + whole2.carbsPct + whole2.fatPct)

        // Exact tie between carbs and fat: 50.0, 24.5, 24.5
        // Floored: 50, 24, 24 (sum 98, needed 2). Both remainders 0.5 get distributed.
        val split3 = MacroSplitPercent(50.0, 24.5, 24.5)
        val whole3 = NutritionTrendMath.roundMacroSplitToWholePercents(split3)
        assertNotNull(whole3)
        assertEquals(50, whole3!!.proteinPct)
        assertEquals(25, whole3.carbsPct)
        assertEquals(25, whole3.fatPct)
        assertEquals(100, whole3.proteinPct + whole3.carbsPct + whole3.fatPct)
    }

    @Test
    fun `chart layout result contains zero string fields`() {
        // Condition D1: layout result data classes must be strictly string-free
        val classesToCheck = listOf(
            BarChartLayout::class.java,
            BarChartBar::class.java,
            BarChartYTick::class.java,
            BarChartXLabel::class.java
        )

        for (cls in classesToCheck) {
            for (field in cls.declaredFields) {
                val fieldType = field.type
                assertTrue(
                    "Field ${cls.simpleName}.${field.name} has forbidden type $fieldType",
                    fieldType != String::class.java && !CharSequence::class.java.isAssignableFrom(fieldType)
                )
            }
        }
    }

    @Test
    fun `x labels density check selects 2 to 4 dates`() {
        // 7 days -> 3 labels
        val series7 = (100L..106L).map { NutritionTrendSeriesPoint(it, 2000.0) }
        val layout7 = NutritionTrendMath.computeBarChartLayout(
            series = series7,
            targetKcal = null,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )
        assertTrue(layout7.xLabels.size in 2..4)
        assertEquals(listOf(100L, 103L, 106L), layout7.xLabels.map { it.epochDay })

        // 30 days -> 4 labels
        val series30 = (100L..129L).map { NutritionTrendSeriesPoint(it, 2000.0) }
        val layout30 = NutritionTrendMath.computeBarChartLayout(
            series = series30,
            targetKcal = null,
            widthPx = 400f,
            heightPx = 200f,
            paddingStartPx = 40f,
            paddingEndPx = 16f,
            paddingTopPx = 16f,
            paddingBottomPx = 32f
        )
        assertTrue(layout30.xLabels.size in 2..4)
        assertEquals(listOf(100L, 110L, 120L, 129L), layout30.xLabels.map { it.epochDay })
    }
}
