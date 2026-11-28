package com.example.export.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.progress.domain.VolumeBand
import com.example.progress.domain.WeeklyMuscleVolumeSummary
import com.example.progress.domain.WeeklyVolumeWindow
import com.example.ui.theme.Muscle3dVolumeBand1Color
import com.example.ui.theme.Muscle3dVolumeBand2Color
import com.example.ui.theme.Muscle3dVolumeBand3Color
import com.example.ui.theme.Muscle3dVolumeBand4Color
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.ui.bodymap.loadFigureAsset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.LocalDate
import kotlin.math.pow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfReportWriterAndFigureTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val baseDate = LocalDate.of(2026, 3, 30)

    private fun sampleSnapshot(gender: FigureGender = FigureGender.MALE): PdfReportSnapshot {
        val window = WeeklyVolumeWindow.last7Days(baseDate.toEpochDay())
        val baseSummary = WeeklyMuscleVolumeSummary.empty(window)
        val customRegions = baseSummary.regionVolumes.map { regionSummary ->
            when (regionSummary.region) {
                MuscleRegion.CHEST -> regionSummary.copy(weightedSets = 18.0, band = VolumeBand.BAND_4)
                MuscleRegion.QUADRICEPS -> regionSummary.copy(weightedSets = 12.0, band = VolumeBand.BAND_3)
                MuscleRegion.UPPER_BACK -> regionSummary.copy(weightedSets = 6.0, band = VolumeBand.BAND_2)
                MuscleRegion.BICEPS -> regionSummary.copy(weightedSets = 2.0, band = VolumeBand.BAND_1)
                else -> regionSummary
            }
        }
        val summary = baseSummary.copy(
            regionVolumes = customRegions,
            totalHardSets = 38
        )
        return PdfReportSnapshot(
            range = ExportDateRange(baseDate.minusDays(6), baseDate),
            loggedNutritionDays = 2,
            totalNutritionEntries = 4,
            orphanNutritionEntries = 0,
            hasConfiguredMacroTargets = true,
            macroRows = listOf(
                PdfMacroSummaryRow("Calories", "2100 kcal", "2000 kcal", "105%"),
                PdfMacroSummaryRow("Protein", "160 g", "150 g", "107%")
            ),
            nutrientGroups = listOf(
                PdfNutrientCategoryGroup(
                    categoryName = "Vitamins",
                    rows = listOf(
                        PdfNutrientRow("vitamin_c_mg", "Vitamin C", "95.0 mg (2 d)", "90.0 mg", "106%", "0 of 2 days", "")
                    )
                )
            ),
            hasSupplementsInRange = false,
            workoutSessionCount = 2,
            workoutTotalSets = 10,
            workoutTotalVolumeText = "1200 kg (2646 lb)",
            topExercises = listOf(
                PdfExerciseVolumeRow(1, "تمرين بنش Press 100 kg", 2, 10, 1200.0, "1200 kg (2646 lb)")
            ),
            muscleWindow = window,
            figureGender = gender,
            muscleVolumeSummary = summary,
            muscleRegionRows = customRegions.map {
                PdfMuscleRegionRow(
                    region = it.region,
                    label = it.region.pdfLabel(),
                    weightedSetsText = com.example.progress.ui.formatWeightedSets(it.weightedSets),
                    band = it.band,
                    bandLabel = it.band.pdfBandRangeLabel()
                )
            }
        )
    }

    @Test
    fun `writer produces exact A4 pages, figure draws, and output bytes via PdfDocumentTarget recorder`() = runBlocking {
        val snapshot = sampleSnapshot()

        val recordedPages = mutableListOf<Int>()
        var recordedFigureDraws = 0
        var recordedArabicDraw = false
        val figureRenderer = PdfMuscleFigureRenderer { g, s -> loadFigureAsset(context, g, s) }
        val recordingWriter = PdfReportWriter(
            measurer = AndroidPdfTextMeasurer(),
            targetFactory = {
                object : PdfDocumentTarget {
                    override fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas {
                        assertEquals(PdfPageSpec.PAGE_WIDTH_PT, widthPt)
                        assertEquals(PdfPageSpec.PAGE_HEIGHT_PT, heightPt)
                        recordedPages.add(pageNumber)
                        val offscreen = android.graphics.Canvas(
                            android.graphics.Bitmap.createBitmap(widthPt, heightPt, android.graphics.Bitmap.Config.ARGB_8888)
                        )
                        return object : PdfPageCanvas {
                            override fun drawText(
                                text: String,
                                x: Float,
                                y: Float,
                                maxWidthPt: Float,
                                textSizePt: Float,
                                isBold: Boolean,
                                colorArgb: Int,
                                alignRight: Boolean
                            ) {
                                if (text.contains("تمرين بنش")) recordedArabicDraw = true
                            }
                            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, strokeWidthPt: Float, colorArgb: Int) = Unit
                            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, fillColorArgb: Int?, strokeColorArgb: Int?, strokeWidthPt: Float) = Unit
                            override fun drawBandLegendSwatch(left: Float, top: Float, sizePt: Float, band: VolumeBand) = Unit
                            override fun drawMuscleFigure(side: FigureSide, gender: FigureGender, bandByRegion: Map<MuscleRegion, VolumeBand>, left: Float, top: Float, widthPt: Float, heightPt: Float) {
                                figureRenderer.drawFigure(offscreen, gender, side, bandByRegion, left, top, widthPt, heightPt)
                                recordedFigureDraws++
                            }
                        }
                    }
                    override fun finishPage(page: PdfPageCanvas) = Unit
                    override fun writeTo(outputStream: OutputStream) {
                        outputStream.write("%PDF-1.4\n".toByteArray(Charsets.US_ASCII))
                    }
                    override fun close() = Unit
                }
            }
        )
        val recordedOut = ByteArrayOutputStream()
        val progressPages = mutableListOf<Pair<Int, Int>>()
        val recordedPageCount = recordingWriter.write(snapshot, recordedOut) { page, total ->
            progressPages.add(page to total)
        }
        assertTrue(recordedPageCount >= 1)
        assertEquals((1..recordedPageCount).toList(), recordedPages)
        assertEquals(recordedPageCount, progressPages.size)
        assertEquals(recordedPageCount to recordedPageCount, progressPages.last())
        assertEquals(2, recordedFigureDraws)
        assertTrue(recordedArabicDraw)
        assertEquals("%PDF-", String(recordedOut.toByteArray().take(5).toByteArray(), Charsets.US_ASCII))
    }

    @Test
    fun `muscle figure renderer loads male and female front and back assets and draws all VolumeBands`() {
        val renderer = PdfMuscleFigureRenderer { g, s -> loadFigureAsset(context, g, s) }
        val bandMap = mapOf(
            MuscleRegion.CHEST to VolumeBand.BAND_4,
            MuscleRegion.QUADRICEPS to VolumeBand.BAND_3,
            MuscleRegion.UPPER_BACK to VolumeBand.BAND_2,
            MuscleRegion.BICEPS to VolumeBand.BAND_1
        )
        for (gender in FigureGender.entries) {
            for (side in FigureSide.entries) {
                val prepared = renderer.loadPreparedFigure(gender, side)
                assertNotNull("Missing prepared figure for $gender/$side", prepared)
                assertTrue("Expected non-empty regions for $gender/$side", prepared!!.preparedRegions.isNotEmpty())
                val canvas = android.graphics.Canvas(
                    android.graphics.Bitmap.createBitmap(240, 290, android.graphics.Bitmap.Config.ARGB_8888)
                )
                renderer.drawFigure(canvas, gender, side, bandMap, 0f, 0f, 240f, 290f)
            }
        }
    }

    @Test
    fun `writer handles Arabic and mixed-direction text measurement and rendering via StaticLayout`() = runBlocking {
        val measurer = AndroidPdfTextMeasurer()
        val singleLineHeight = measurer.measureHeight(
            text = "Bench",
            maxWidthPt = 140f,
            textSizePt = 8.5f,
            isBold = true
        )
        val arabicHeight = measurer.measureHeight(
            text = "تمرين بنش صدر عالي بالبار Heavy Barbell Incline Press 120 kg",
            maxWidthPt = 140f,
            textSizePt = 8.5f,
            isBold = true
        )
        assertTrue(arabicHeight > singleLineHeight)

        var drewFemaleFigures = 0
        val figureRenderer = PdfMuscleFigureRenderer { g, s -> loadFigureAsset(context, g, s) }
        val out = ByteArrayOutputStream()
        val pages = PdfReportWriter(
            measurer = measurer,
            targetFactory = {
                object : PdfDocumentTarget {
                    override fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas {
                        val offscreen = android.graphics.Canvas(
                            android.graphics.Bitmap.createBitmap(widthPt, heightPt, android.graphics.Bitmap.Config.ARGB_8888)
                        )
                        return object : PdfPageCanvas {
                            override fun drawText(text: String, x: Float, y: Float, maxWidthPt: Float, textSizePt: Float, isBold: Boolean, colorArgb: Int, alignRight: Boolean) = Unit
                            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, strokeWidthPt: Float, colorArgb: Int) = Unit
                            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, fillColorArgb: Int?, strokeColorArgb: Int?, strokeWidthPt: Float) = Unit
                            override fun drawBandLegendSwatch(left: Float, top: Float, sizePt: Float, band: VolumeBand) = Unit
                            override fun drawMuscleFigure(side: FigureSide, gender: FigureGender, bandByRegion: Map<MuscleRegion, VolumeBand>, left: Float, top: Float, widthPt: Float, heightPt: Float) {
                                assertEquals(FigureGender.FEMALE, gender)
                                figureRenderer.drawFigure(offscreen, gender, side, bandByRegion, left, top, widthPt, heightPt)
                                drewFemaleFigures++
                            }
                        }
                    }
                    override fun finishPage(page: PdfPageCanvas) = Unit
                    override fun writeTo(outputStream: OutputStream) {
                        outputStream.write("%PDF-1.4\n".toByteArray(Charsets.US_ASCII))
                    }
                    override fun close() = Unit
                }
            }
        ).write(sampleSnapshot(FigureGender.FEMALE), out)
        assertTrue(pages >= 1)
        assertEquals(2, drewFemaleFigures)
        assertEquals("%PDF-", String(out.toByteArray().take(5).toByteArray(), Charsets.US_ASCII))
    }

    @Test
    fun `band styles use theme yellow-to-red colors with strictly decreasing grayscale luminance and distinct hatches`() {
        fun bt601Luma(argb: Int): Double {
            val r = ((argb ushr 16) and 0xFF) / 255.0
            val g = ((argb ushr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0
            return 0.299 * r + 0.587 * g + 0.114 * b
        }

        fun wcagLuminance(argb: Int): Double {
            fun linearize(channel: Int): Double {
                val c = channel / 255.0
                return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            val r = linearize((argb ushr 16) and 0xFF)
            val g = linearize((argb ushr 8) and 0xFF)
            val b = linearize(argb and 0xFF)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        val orderedBands = listOf(
            VolumeBand.NONE,
            VolumeBand.BAND_1,
            VolumeBand.BAND_2,
            VolumeBand.BAND_3,
            VolumeBand.BAND_4
        )
        val styles = orderedBands.map { it to PdfMuscleFigureRenderer.describeBandStyle(it) }

        assertEquals(0xFFFFFFFF.toInt(), styles[0].second.fillArgb)
        assertEquals(Muscle3dVolumeBand1Color.toArgb(), styles[1].second.fillArgb)
        assertEquals(Muscle3dVolumeBand2Color.toArgb(), styles[2].second.fillArgb)
        assertEquals(Muscle3dVolumeBand3Color.toArgb(), styles[3].second.fillArgb)
        assertEquals(Muscle3dVolumeBand4Color.toArgb(), styles[4].second.fillArgb)

        val lumaReport = styles.joinToString(", ") { (band, st) ->
            "$band(fill=#${Integer.toHexString(st.fillArgb).uppercase()}, Y601=${"%.3f".format(bt601Luma(st.fillArgb))}, Lwcag=${"%.3f".format(wcagLuminance(st.fillArgb))})"
        }
        println("PDF band styles: $lumaReport")

        for (i in 0 until styles.lastIndex) {
            val (curBand, curStyle) = styles[i]
            val (nextBand, nextStyle) = styles[i + 1]
            val yGap = bt601Luma(curStyle.fillArgb) - bt601Luma(nextStyle.fillArgb)
            val lGap = wcagLuminance(curStyle.fillArgb) - wcagLuminance(nextStyle.fillArgb)

            assertTrue(
                "BT.601 luma must strictly decrease from $curBand to $nextBand with gap >= 0.15, got $yGap",
                yGap >= 0.15
            )
            assertTrue(
                "WCAG luminance must strictly decrease from $curBand to $nextBand with gap >= 0.06, got $lGap",
                lGap >= 0.06
            )
            val sameFillAndHatch = curStyle.fillArgb == nextStyle.fillArgb &&
                curStyle.hatchMode == nextStyle.hatchMode &&
                curStyle.hatchSpacingPt == nextStyle.hatchSpacingPt
            assertFalse(
                "Adjacent bands $curBand and $nextBand must never share both fill and hatch",
                sameFillAndHatch
            )
        }
    }

    @Test
    fun `native Bitmap rendering paints exact theme band fill colors and hatch strokes on legend swatches and muscle figure`() {
        val renderer = PdfMuscleFigureRenderer { g, s -> loadFigureAsset(context, g, s) }
        val expectedFillByBand = mapOf(
            VolumeBand.NONE to 0xFFFFFFFF.toInt(),
            VolumeBand.BAND_1 to Muscle3dVolumeBand1Color.toArgb(),
            VolumeBand.BAND_2 to Muscle3dVolumeBand2Color.toArgb(),
            VolumeBand.BAND_3 to Muscle3dVolumeBand3Color.toArgb(),
            VolumeBand.BAND_4 to Muscle3dVolumeBand4Color.toArgb()
        )

        // Legend swatch Bitmap pixel sampling under @GraphicsMode(NATIVE)
        for ((band, expectedFill) in expectedFillByBand) {
            val bmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            renderer.drawLegendSwatch(canvas, left = 4f, top = 4f, sizePt = 40f, band = band)

            val interiorColors = HashSet<Int>()
            for (y in 8..39) {
                for (x in 8..39) {
                    interiorColors.add(bmp.getPixel(x, y))
                }
            }
            assertTrue(
                "Legend swatch for $band must contain exact fill color #${Integer.toHexString(expectedFill)}",
                interiorColors.contains(expectedFill)
            )
            val style = PdfMuscleFigureRenderer.describeBandStyle(band)
            if (style.hatchMode == PdfMuscleFigureRenderer.HatchMode.NONE) {
                assertEquals("Solid $band swatch interior should be uniform fill", 1, interiorColors.size)
            } else {
                assertTrue(
                    "Hatched $band swatch interior must contain hatch stroke pixels distinct from fill",
                    interiorColors.size > 1
                )
            }
        }

        // Front male figure Bitmap pixel sampling with BAND_1..BAND_4 populated
        val figBmp = android.graphics.Bitmap.createBitmap(240, 290, android.graphics.Bitmap.Config.ARGB_8888)
        val figCanvas = android.graphics.Canvas(figBmp)
        figCanvas.drawColor(0xFFFFFFFF.toInt())
        val bandMap = mapOf(
            MuscleRegion.CHEST to VolumeBand.BAND_4,
            MuscleRegion.QUADRICEPS to VolumeBand.BAND_3,
            MuscleRegion.ABS to VolumeBand.BAND_2,
            MuscleRegion.BICEPS to VolumeBand.BAND_1
        )
        renderer.drawFigure(figCanvas, FigureGender.MALE, FigureSide.FRONT, bandMap, 0f, 0f, 240f, 290f)

        val figPixels = IntArray(figBmp.width * figBmp.height)
        figBmp.getPixels(figPixels, 0, figBmp.width, 0, 0, figBmp.width, figBmp.height)
        val distinctPixels = figPixels.toHashSet()
        for (band in listOf(VolumeBand.BAND_1, VolumeBand.BAND_2, VolumeBand.BAND_3, VolumeBand.BAND_4)) {
            val expected = expectedFillByBand.getValue(band)
            assertTrue(
                "Rendered front male figure must contain pixels matching $band fill #${Integer.toHexString(expected)}",
                distinctPixels.contains(expected)
            )
        }
    }

    @Test
    fun `writer preserves exact Over max and Above CDRR words while tinting only the flagged cell`() = runBlocking {
        data class DrawnTextCall(val text: String, val colorArgb: Int, val isBold: Boolean)

        val textCalls = mutableListOf<DrawnTextCall>()
        val base = sampleSnapshot()
        val snapshotWithFlags = base.copy(
            nutrientGroups = listOf(
                PdfNutrientCategoryGroup(
                    categoryName = "Vitamins & Minerals",
                    rows = listOf(
                        PdfNutrientRow("vitamin_c_mg", "Vitamin C (mg)", "2500 mg (2 d)", "90.0 mg", "2778%", "1 of 2 days", PdfReportConstants.FLAG_OVER_MAX),
                        PdfNutrientRow("sodium_mg", "Sodium (mg)", "2600 mg (2 d)", "1500 mg", "173%", "2 of 2 days", PdfReportConstants.FLAG_ABOVE_CDRR),
                        PdfNutrientRow("zinc_mg", "Zinc (mg)", "11.0 mg (2 d)", "11.0 mg", "100%", "0 of 2 days", "")
                    )
                )
            )
        )

        val writer = PdfReportWriter(
            measurer = AndroidPdfTextMeasurer(),
            targetFactory = {
                object : PdfDocumentTarget {
                    override fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas =
                        object : PdfPageCanvas {
                            override fun drawText(
                                text: String,
                                x: Float,
                                y: Float,
                                maxWidthPt: Float,
                                textSizePt: Float,
                                isBold: Boolean,
                                colorArgb: Int,
                                alignRight: Boolean
                            ) {
                                textCalls.add(DrawnTextCall(text, colorArgb, isBold))
                            }
                            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, strokeWidthPt: Float, colorArgb: Int) = Unit
                            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, fillColorArgb: Int?, strokeColorArgb: Int?, strokeWidthPt: Float) = Unit
                            override fun drawBandLegendSwatch(left: Float, top: Float, sizePt: Float, band: VolumeBand) = Unit
                            override fun drawMuscleFigure(side: FigureSide, gender: FigureGender, bandByRegion: Map<MuscleRegion, VolumeBand>, left: Float, top: Float, widthPt: Float, heightPt: Float) = Unit
                        }
                    override fun finishPage(page: PdfPageCanvas) = Unit
                    override fun writeTo(outputStream: OutputStream) {
                        outputStream.write("%PDF-1.4\n".toByteArray(Charsets.US_ASCII))
                    }
                    override fun close() = Unit
                }
            }
        )

        writer.write(snapshotWithFlags, ByteArrayOutputStream())

        val overMaxCall = textCalls.firstOrNull { it.text == PdfReportConstants.FLAG_OVER_MAX }
        val aboveCdrrCall = textCalls.firstOrNull { it.text == PdfReportConstants.FLAG_ABOVE_CDRR }
        assertNotNull("Expected exact '${PdfReportConstants.FLAG_OVER_MAX}' text call", overMaxCall)
        assertNotNull("Expected exact '${PdfReportConstants.FLAG_ABOVE_CDRR}' text call", aboveCdrrCall)
        assertEquals("Over max", overMaxCall!!.text)
        assertEquals("Above CDRR", aboveCdrrCall!!.text)
        assertEquals(PdfReportWriter.COLOR_FLAG_HIGHLIGHT, overMaxCall.colorArgb)
        assertEquals(PdfReportWriter.COLOR_FLAG_HIGHLIGHT, aboveCdrrCall.colorArgb)
        assertTrue(overMaxCall.isBold)
        assertTrue(aboveCdrrCall.isBold)

        val vitCNameCall = textCalls.first { it.text == "Vitamin C (mg)" }
        val vitCDaysCall = textCalls.first { it.text == "1 of 2 days" }
        val zincDaysCall = textCalls.first { it.text == "0 of 2 days" }
        assertEquals(PdfReportWriter.COLOR_INK, vitCNameCall.colorArgb)
        assertEquals(PdfReportWriter.COLOR_INK, vitCDaysCall.colorArgb)
        assertEquals(PdfReportWriter.COLOR_INK, zincDaysCall.colorArgb)
        assertNotEquals(PdfReportWriter.COLOR_INK, PdfReportWriter.COLOR_FLAG_HIGHLIGHT)
    }
}
