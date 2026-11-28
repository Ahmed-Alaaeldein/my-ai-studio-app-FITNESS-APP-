package com.example.export.domain

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.example.progress.domain.VolumeBand
import com.example.ui.theme.Muscle3dVolumeBand1Color
import com.example.ui.theme.Muscle3dVolumeBand2Color
import com.example.ui.theme.Muscle3dVolumeBand3Color
import com.example.ui.theme.Muscle3dVolumeBand4Color
import com.example.workouts.domain.BodyFigureParseResult
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.workouts.domain.parseBodyFigure
import com.example.workouts.ui.bodymap.PreparedFigure
import com.example.workouts.ui.bodymap.computeFigureTransform
import com.example.workouts.ui.bodymap.prepareFigure

/**
 * Pure-vector Android Canvas renderer for 2D muscle figures using the app's colour
 * VolumeBand fills alongside hatch patterns and stroke weights for B&W print readability
 * (zero Bitmap allocations).
 */
class PdfMuscleFigureRenderer(
    private val figureJsonLoader: (FigureGender, FigureSide) -> String?
) {
    private val cache = HashMap<Pair<FigureGender, FigureSide>, PreparedFigure?>()

    fun loadPreparedFigure(gender: FigureGender, side: FigureSide): PreparedFigure? {
        return cache.getOrPut(gender to side) {
            val json = figureJsonLoader(gender, side) ?: return@getOrPut null
            when (val parsed = parseBodyFigure(json)) {
                is BodyFigureParseResult.Success -> prepareFigure(parsed.figure)
                else -> null
            }
        }
    }

    fun drawFigure(
        canvas: Canvas,
        gender: FigureGender,
        side: FigureSide,
        bandByRegion: Map<MuscleRegion, VolumeBand>,
        left: Float,
        top: Float,
        widthPt: Float,
        heightPt: Float
    ) {
        val prepared = loadPreparedFigure(gender, side) ?: return
        val viewBox = prepared.figure.viewBox
        val transform = computeFigureTransform(widthPt, heightPt, viewBox)
        if (transform.scale <= 0f) return

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val hatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        val bounds = RectF()

        canvas.save()
        canvas.translate(left + transform.offsetX, top + transform.offsetY)
        canvas.scale(transform.scale, transform.scale)
        canvas.translate(-viewBox.minX, -viewBox.minY)

        for (region in prepared.preparedRegions) {
            val band = if (region.isTappable) {
                region.muscleRegion?.let { bandByRegion[it] } ?: VolumeBand.NONE
            } else {
                null
            }

            for (preparedPath in region.paths) {
                val path = preparedPath.androidPath
                if (band == null) {
                    // Non-muscle anatomy (head, hands, feet, knees)
                    fillPaint.color = NON_MUSCLE_FILL_ARGB
                    canvas.drawPath(path, fillPaint)
                    strokePaint.color = NON_MUSCLE_STROKE_ARGB
                    strokePaint.strokeWidth = 0.7f / transform.scale
                    canvas.drawPath(path, strokePaint)
                } else {
                    drawBandFilledPath(
                        canvas = canvas,
                        path = path,
                        bounds = bounds,
                        band = band,
                        scale = transform.scale,
                        fillPaint = fillPaint,
                        hatchPaint = hatchPaint,
                        strokePaint = strokePaint
                    )
                }
            }
        }

        canvas.restore()
    }

    fun drawLegendSwatch(
        canvas: Canvas,
        left: Float,
        top: Float,
        sizePt: Float,
        band: VolumeBand
    ) {
        val rectPath = Path().apply {
            addRect(left, top, left + sizePt, top + sizePt, Path.Direction.CW)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val hatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val bounds = RectF(left, top, left + sizePt, top + sizePt)

        drawBandFilledPath(
            canvas = canvas,
            path = rectPath,
            bounds = bounds,
            band = band,
            scale = 1f,
            fillPaint = fillPaint,
            hatchPaint = hatchPaint,
            strokePaint = strokePaint
        )
    }

    private fun drawBandFilledPath(
        canvas: Canvas,
        path: Path,
        bounds: RectF,
        band: VolumeBand,
        scale: Float,
        fillPaint: Paint,
        hatchPaint: Paint,
        strokePaint: Paint
    ) {
        val style = bandStyle(band)
        fillPaint.color = style.fillArgb
        canvas.drawPath(path, fillPaint)

        if (style.hatchMode != HatchMode.NONE) {
            path.computeBounds(bounds, true)
            if (bounds.width() > 0f && bounds.height() > 0f) {
                val step = style.hatchSpacingPt / scale
                hatchPaint.color = style.hatchArgb
                hatchPaint.strokeWidth = style.hatchWidthPt / scale

                canvas.save()
                canvas.clipPath(path)

                // Forward +45 deg diagonal lines
                var x = bounds.left - bounds.height()
                while (x <= bounds.right + bounds.height()) {
                    canvas.drawLine(
                        x,
                        bounds.bottom,
                        x + bounds.height(),
                        bounds.top,
                        hatchPaint
                    )
                    x += step
                }

                // Reverse -45 deg crosshatch for Band 3
                if (style.hatchMode == HatchMode.CROSS_HATCH) {
                    var rx = bounds.left - bounds.height()
                    while (rx <= bounds.right + bounds.height()) {
                        canvas.drawLine(
                            rx,
                            bounds.top,
                            rx + bounds.height(),
                            bounds.bottom,
                            hatchPaint
                        )
                        rx += step
                    }
                }

                canvas.restore()
            }
        }

        strokePaint.color = style.strokeArgb
        strokePaint.strokeWidth = style.strokeWidthPt / scale
        canvas.drawPath(path, strokePaint)
    }

    internal enum class HatchMode {
        NONE,
        DIAGONAL,
        CROSS_HATCH
    }

    internal data class BandVisualStyle(
        val fillArgb: Int,
        val strokeArgb: Int,
        val strokeWidthPt: Float,
        val hatchMode: HatchMode,
        val hatchArgb: Int = 0,
        val hatchSpacingPt: Float = 4f,
        val hatchWidthPt: Float = 0.6f
    )

    companion object {
        private const val NON_MUSCLE_FILL_ARGB = 0xFFF7F7F7.toInt()
        private const val NON_MUSCLE_STROKE_ARGB = 0xFFAAAAAA.toInt()

        internal fun describeBandStyle(band: VolumeBand): BandVisualStyle = bandStyle(band)

        private fun bandStyle(band: VolumeBand): BandVisualStyle = when (band) {
            VolumeBand.NONE -> BandVisualStyle(
                fillArgb = 0xFFFFFFFF.toInt(),
                strokeArgb = 0xFF777777.toInt(),
                strokeWidthPt = 0.75f,
                hatchMode = HatchMode.NONE
            )
            VolumeBand.BAND_1 -> BandVisualStyle(
                fillArgb = Muscle3dVolumeBand1Color.toArgb(),
                strokeArgb = 0xFF443600.toInt(),
                strokeWidthPt = 0.85f,
                hatchMode = HatchMode.DIAGONAL,
                hatchArgb = 0xFF705800.toInt(),
                hatchSpacingPt = 5.5f,
                hatchWidthPt = 0.55f
            )
            VolumeBand.BAND_2 -> BandVisualStyle(
                fillArgb = Muscle3dVolumeBand2Color.toArgb(),
                strokeArgb = 0xFF2B1A00.toInt(),
                strokeWidthPt = 0.9f,
                hatchMode = HatchMode.DIAGONAL,
                hatchArgb = 0xFF5A3200.toInt(),
                hatchSpacingPt = 3.5f,
                hatchWidthPt = 0.65f
            )
            VolumeBand.BAND_3 -> BandVisualStyle(
                fillArgb = Muscle3dVolumeBand3Color.toArgb(),
                strokeArgb = 0xFF1A0800.toInt(),
                strokeWidthPt = 0.95f,
                hatchMode = HatchMode.CROSS_HATCH,
                hatchArgb = 0xFF441200.toInt(),
                hatchSpacingPt = 3.5f,
                hatchWidthPt = 0.65f
            )
            VolumeBand.BAND_4 -> BandVisualStyle(
                fillArgb = Muscle3dVolumeBand4Color.toArgb(),
                strokeArgb = 0xFF000000.toInt(),
                strokeWidthPt = 1.0f,
                hatchMode = HatchMode.NONE
            )
        }
    }
}
