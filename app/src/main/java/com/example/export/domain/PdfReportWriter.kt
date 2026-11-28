package com.example.export.domain

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.example.progress.domain.VolumeBand
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.OutputStream
import kotlin.math.ceil

class AndroidPdfTextMeasurer : PdfTextMeasurer {
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    override fun measureHeight(
        text: String,
        maxWidthPt: Float,
        textSizePt: Float,
        isBold: Boolean
    ): Float {
        if (text.isEmpty()) return textSizePt + 2f
        textPaint.textSize = textSizePt
        textPaint.typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val widthPx = ceil(maxWidthPt.coerceAtLeast(1f).toDouble()).toInt()
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, widthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false)
            .build()
        return layout.height.toFloat().coerceAtLeast(textSizePt + 1f)
    }
}

private class AndroidPdfPageCanvas(
    private val page: PdfDocument.Page,
    private val figureRenderer: PdfMuscleFigureRenderer
) : PdfPageCanvas {

    private val canvas: Canvas = page.canvas
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rectFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rectStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    val pdfPage: PdfDocument.Page get() = page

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
        if (text.isEmpty()) return
        textPaint.color = colorArgb
        textPaint.textSize = textSizePt
        textPaint.typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

        val widthPx = ceil(maxWidthPt.coerceAtLeast(1f).toDouble()).toInt()
        val alignment = if (alignRight) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, widthPx)
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false)
            .build()

        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    override fun drawLine(
        startX: Float,
        startY: Float,
        stopX: Float,
        stopY: Float,
        strokeWidthPt: Float,
        colorArgb: Int
    ) {
        linePaint.color = colorArgb
        linePaint.strokeWidth = strokeWidthPt
        canvas.drawLine(startX, startY, stopX, stopY, linePaint)
    }

    override fun drawRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        fillColorArgb: Int?,
        strokeColorArgb: Int?,
        strokeWidthPt: Float
    ) {
        if (fillColorArgb != null) {
            rectFillPaint.color = fillColorArgb
            canvas.drawRect(left, top, right, bottom, rectFillPaint)
        }
        if (strokeColorArgb != null) {
            rectStrokePaint.color = strokeColorArgb
            rectStrokePaint.strokeWidth = strokeWidthPt
            canvas.drawRect(left, top, right, bottom, rectStrokePaint)
        }
    }

    override fun drawBandLegendSwatch(
        left: Float,
        top: Float,
        sizePt: Float,
        band: VolumeBand
    ) {
        figureRenderer.drawLegendSwatch(canvas, left, top, sizePt, band)
    }

    override fun drawMuscleFigure(
        side: FigureSide,
        gender: FigureGender,
        bandByRegion: Map<MuscleRegion, VolumeBand>,
        left: Float,
        top: Float,
        widthPt: Float,
        heightPt: Float
    ) {
        figureRenderer.drawFigure(
            canvas = canvas,
            gender = gender,
            side = side,
            bandByRegion = bandByRegion,
            left = left,
            top = top,
            widthPt = widthPt,
            heightPt = heightPt
        )
    }
}

class AndroidPdfDocumentTarget(
    private val figureRenderer: PdfMuscleFigureRenderer
) : PdfDocumentTarget {

    private val document = PdfDocument()

    override fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas {
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, heightPt, pageNumber).create()
        val page = document.startPage(pageInfo)
        return AndroidPdfPageCanvas(page, figureRenderer)
    }

    override fun finishPage(page: PdfPageCanvas) {
        val androidPage = (page as AndroidPdfPageCanvas).pdfPage
        document.finishPage(androidPage)
    }

    override fun writeTo(outputStream: OutputStream) {
        document.writeTo(outputStream)
        outputStream.flush()
    }

    override fun close() {
        document.close()
    }
}

class PdfReportWriter(
    private val measurer: PdfTextMeasurer = AndroidPdfTextMeasurer(),
    private val targetFactory: () -> PdfDocumentTarget
) {
    constructor(figureJsonLoader: (FigureGender, FigureSide) -> String?) : this(
        measurer = AndroidPdfTextMeasurer(),
        targetFactory = { AndroidPdfDocumentTarget(PdfMuscleFigureRenderer(figureJsonLoader)) }
    )

    suspend fun write(
        snapshot: PdfReportSnapshot,
        outputStream: OutputStream,
        onPageProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): Int {
        currentCoroutineContext().ensureActive()
        val plannedPages = PdfReportPaginator.paginate(snapshot, measurer)
        val totalPages = plannedPages.size

        targetFactory().use { target ->
            for (plannedPage in plannedPages) {
                currentCoroutineContext().ensureActive()
                val pageCanvas = target.startPage(
                    pageNumber = plannedPage.pageNumber,
                    widthPt = PdfPageSpec.PAGE_WIDTH_PT,
                    heightPt = PdfPageSpec.PAGE_HEIGHT_PT
                )
                try {
                    drawPageHeader(pageCanvas, plannedPage)
                    for (placed in plannedPage.elements) {
                        drawElement(pageCanvas, placed)
                    }
                    drawPageFooter(pageCanvas, plannedPage)
                } finally {
                    target.finishPage(pageCanvas)
                }
                onPageProgress(plannedPage.pageNumber, totalPages)
            }

            currentCoroutineContext().ensureActive()
            target.writeTo(outputStream)
        }
        return totalPages
    }

    private fun drawPageHeader(
        canvas: PdfPageCanvas,
        page: PdfPlannedPage
    ) {
        val left = PdfPageSpec.CONTENT_LEFT_PT
        val right = PdfPageSpec.CONTENT_RIGHT_PT
        val top = PdfPageSpec.HEADER_TOP_PT

        if (page.pageNumber == 1) {
            canvas.drawText(
                text = PdfReportConstants.REPORT_TITLE,
                x = left,
                y = top,
                maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                textSizePt = 15f,
                isBold = true,
                colorArgb = COLOR_INK
            )
            canvas.drawText(
                text = "Date range: ${page.rangeFooterText.substringAfter(" · ")}",
                x = left,
                y = top + 20f,
                maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                textSizePt = 9f,
                isBold = false,
                colorArgb = COLOR_MUTED
            )
        } else {
            canvas.drawText(
                text = "${PdfReportConstants.REPORT_TITLE} — ${page.sectionContext}",
                x = left,
                y = top + 12f,
                maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                textSizePt = 9.5f,
                isBold = true,
                colorArgb = COLOR_MUTED
            )
        }

        canvas.drawLine(
            startX = left,
            startY = top + PdfPageSpec.HEADER_HEIGHT_PT,
            stopX = right,
            stopY = top + PdfPageSpec.HEADER_HEIGHT_PT,
            strokeWidthPt = 0.75f,
            colorArgb = COLOR_RULE
        )
    }

    private fun drawPageFooter(
        canvas: PdfPageCanvas,
        page: PdfPlannedPage
    ) {
        val left = PdfPageSpec.CONTENT_LEFT_PT
        val right = PdfPageSpec.CONTENT_RIGHT_PT
        val ruleY = PdfPageSpec.PAGE_HEIGHT_PT - PdfPageSpec.MARGIN_PT - PdfPageSpec.FOOTER_HEIGHT_PT
        canvas.drawLine(
            startX = left,
            startY = ruleY,
            stopX = right,
            stopY = ruleY,
            strokeWidthPt = 0.6f,
            colorArgb = COLOR_RULE
        )

        val textY = ruleY + 6f
        canvas.drawText(
            text = page.rangeFooterText,
            x = left,
            y = textY,
            maxWidthPt = 360f,
            textSizePt = 8f,
            isBold = false,
            colorArgb = COLOR_MUTED
        )
        canvas.drawText(
            text = "Page ${page.pageNumber} of ${page.totalPages}",
            x = right - 140f,
            y = textY,
            maxWidthPt = 140f,
            textSizePt = 8f,
            isBold = false,
            colorArgb = COLOR_MUTED,
            alignRight = true
        )
    }

    private fun drawElement(
        canvas: PdfPageCanvas,
        placed: PdfPlacedElement
    ) {
        val left = PdfPageSpec.CONTENT_LEFT_PT
        val right = PdfPageSpec.CONTENT_RIGHT_PT
        val y = placed.topY

        when (val el = placed.element) {
            is PdfDrawElement.SectionTitle -> {
                canvas.drawText(
                    text = el.title,
                    x = left,
                    y = y + 2f,
                    maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                    textSizePt = 12f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )
                if (el.subtitle != null) {
                    canvas.drawText(
                        text = el.subtitle,
                        x = left,
                        y = y + 18f,
                        maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                        textSizePt = 8f,
                        isBold = false,
                        colorArgb = COLOR_MUTED
                    )
                }
            }

            is PdfDrawElement.Paragraph -> {
                canvas.drawText(
                    text = el.text,
                    x = left,
                    y = y + 2f,
                    maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT,
                    textSizePt = 8f,
                    isBold = false,
                    colorArgb = if (el.isItalicOrMuted) COLOR_MUTED else COLOR_INK
                )
            }

            is PdfDrawElement.KeyValueLine -> {
                canvas.drawText(
                    text = el.label,
                    x = left,
                    y = y + 2f,
                    maxWidthPt = 180f,
                    textSizePt = 8.5f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )
                canvas.drawText(
                    text = el.value,
                    x = left + 186f,
                    y = y + 2f,
                    maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT - 186f,
                    textSizePt = 8.5f,
                    isBold = false,
                    colorArgb = COLOR_INK
                )
            }

            is PdfDrawElement.CategoryHeader -> {
                canvas.drawRect(
                    left = left,
                    top = y + 1f,
                    right = right,
                    bottom = y + el.heightPt - 1f,
                    fillColorArgb = COLOR_CATEGORY_BG
                )
                canvas.drawText(
                    text = el.categoryName,
                    x = left + 4f,
                    y = y + 3f,
                    maxWidthPt = PdfPageSpec.CONTENT_WIDTH_PT - 8f,
                    textSizePt = 9.5f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )
            }

            is PdfDrawElement.TableHeader -> {
                canvas.drawRect(
                    left = left,
                    top = y,
                    right = right,
                    bottom = y + el.heightPt,
                    fillColorArgb = COLOR_HEADER_BG
                )
                var colX = left
                for (col in el.columns) {
                    canvas.drawText(
                        text = col.title,
                        x = colX + 2.5f,
                        y = y + 4f,
                        maxWidthPt = (col.widthPt - 5f).coerceAtLeast(16f),
                        textSizePt = 8.5f,
                        isBold = true,
                        colorArgb = COLOR_INK,
                        alignRight = col.alignRight
                    )
                    colX += col.widthPt
                }
                canvas.drawLine(left, y + el.heightPt, right, y + el.heightPt, 0.75f, COLOR_INK)
            }

            is PdfDrawElement.TableRow -> {
                var colX = left
                val lastCellIndex = el.cells.lastIndex
                el.cells.forEachIndexed { index, cell ->
                    if (cell.text.isNotEmpty()) {
                        val cellColor = if (el.highlightFlag && index == lastCellIndex) {
                            COLOR_FLAG_HIGHLIGHT
                        } else {
                            COLOR_INK
                        }
                        canvas.drawText(
                            text = cell.text,
                            x = colX + 2.5f,
                            y = y + 3.5f,
                            maxWidthPt = (cell.widthPt - 5f).coerceAtLeast(16f),
                            textSizePt = 8.5f,
                            isBold = cell.isBold,
                            colorArgb = cellColor,
                            alignRight = cell.alignRight
                        )
                    }
                    colX += cell.widthPt
                }
                canvas.drawLine(left, y + el.heightPt, right, y + el.heightPt, 0.4f, COLOR_ROW_DIVIDER)
            }

            is PdfDrawElement.SpacerBlock -> Unit

            is PdfDrawElement.MuscleFiguresAndLegend -> {
                val colWidth = 240f
                val gap = PdfPageSpec.CONTENT_WIDTH_PT - (colWidth * 2f)
                val frontLeft = left
                val backLeft = left + colWidth + gap
                val figureTop = y + 16f
                val figureHeight = 282f

                canvas.drawText(
                    text = "Front",
                    x = frontLeft,
                    y = y + 2f,
                    maxWidthPt = colWidth,
                    textSizePt = 9f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )
                canvas.drawText(
                    text = "Back",
                    x = backLeft,
                    y = y + 2f,
                    maxWidthPt = colWidth,
                    textSizePt = 9f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )

                canvas.drawMuscleFigure(
                    side = FigureSide.FRONT,
                    gender = el.gender,
                    bandByRegion = el.bandByRegion,
                    left = frontLeft,
                    top = figureTop,
                    widthPt = colWidth,
                    heightPt = figureHeight
                )
                canvas.drawMuscleFigure(
                    side = FigureSide.BACK,
                    gender = el.gender,
                    bandByRegion = el.bandByRegion,
                    left = backLeft,
                    top = figureTop,
                    widthPt = colWidth,
                    heightPt = figureHeight
                )

                // Color + grayscale-safe legend bar below figures
                val legendY = figureTop + figureHeight + 8f
                canvas.drawText(
                    text = "Sets/wk:",
                    x = left,
                    y = legendY + 1f,
                    maxWidthPt = 48f,
                    textSizePt = 8f,
                    isBold = true,
                    colorArgb = COLOR_INK
                )
                var swatchX = left + 50f
                for ((band, label) in PdfReportConstants.BAND_LEGEND_ITEMS) {
                    canvas.drawBandLegendSwatch(
                        left = swatchX,
                        top = legendY,
                        sizePt = 10f,
                        band = band
                    )
                    canvas.drawText(
                        text = label,
                        x = swatchX + 13f,
                        y = legendY + 1f,
                        maxWidthPt = 44f,
                        textSizePt = 8f,
                        isBold = false,
                        colorArgb = COLOR_INK
                    )
                    swatchX += 60f
                }
                canvas.drawText(
                    text = PdfReportConstants.MUSCLE_HEURISTIC_LABEL,
                    x = right - 140f,
                    y = legendY + 1f,
                    maxWidthPt = 140f,
                    textSizePt = 8f,
                    isBold = false,
                    colorArgb = COLOR_MUTED,
                    alignRight = true
                )
            }
        }
    }

    companion object {
        internal const val COLOR_INK = 0xFF111111.toInt()
        internal const val COLOR_FLAG_HIGHLIGHT = 0xFFB91C1C.toInt()
        private const val COLOR_MUTED = 0xFF444444.toInt()
        private const val COLOR_RULE = 0xFFCCCCCC.toInt()
        private const val COLOR_ROW_DIVIDER = 0xFFE2E2E2.toInt()
        private const val COLOR_HEADER_BG = 0xFFEDEDED.toInt()
        private const val COLOR_CATEGORY_BG = 0xFFF4F4F4.toInt()
    }
}
