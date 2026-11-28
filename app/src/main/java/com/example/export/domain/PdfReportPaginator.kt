package com.example.export.domain

import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.MuscleRegion
import com.example.progress.domain.VolumeBand

sealed interface PdfDrawElement {
    val heightPt: Float

    data class SectionTitle(
        val title: String,
        val subtitle: String? = null,
        override val heightPt: Float
    ) : PdfDrawElement

    data class Paragraph(
        val text: String,
        val isItalicOrMuted: Boolean = false,
        override val heightPt: Float
    ) : PdfDrawElement

    data class TableHeader(
        val columns: List<PdfTableColumnSpec>,
        override val heightPt: Float
    ) : PdfDrawElement

    data class TableRow(
        val cells: List<PdfTableCell>,
        override val heightPt: Float,
        val highlightFlag: Boolean = false
    ) : PdfDrawElement

    data class CategoryHeader(
        val categoryName: String,
        override val heightPt: Float
    ) : PdfDrawElement

    data class KeyValueLine(
        val label: String,
        val value: String,
        override val heightPt: Float
    ) : PdfDrawElement

    data class SpacerBlock(
        override val heightPt: Float
    ) : PdfDrawElement

    data class MuscleFiguresAndLegend(
        val gender: FigureGender,
        val bandByRegion: Map<MuscleRegion, VolumeBand>,
        override val heightPt: Float
    ) : PdfDrawElement
}

data class PdfTableColumnSpec(
    val title: String,
    val widthPt: Float,
    val alignRight: Boolean = false
)

data class PdfTableCell(
    val text: String,
    val widthPt: Float,
    val alignRight: Boolean = false,
    val isBold: Boolean = false
)

data class PdfPlacedElement(
    val topY: Float,
    val element: PdfDrawElement
)

data class PdfPlannedPage(
    val pageNumber: Int,
    val totalPages: Int,
    val sectionContext: String,
    val rangeFooterText: String,
    val elements: List<PdfPlacedElement>
)

object PdfReportPaginator {

    private const val CELL_PAD_VERTICAL_PT = 5f
    private const val CELL_PAD_HORIZONTAL_PT = 5f
    private const val BODY_TEXT_PT = 8.5f
    private const val HEADER_TEXT_PT = 8.5f
    private const val SECTION_TITLE_PT = 12f
    private const val CATEGORY_TEXT_PT = 9.5f
    private const val NOTE_TEXT_PT = 8f
    private const val FIGURES_AND_LEGEND_HEIGHT_PT = 334f

    private val MACRO_COLS_WITH_TARGETS = listOf(
        PdfTableColumnSpec("Metric", 183f, alignRight = false),
        PdfTableColumnSpec("Daily Avg", 120f, alignRight = true),
        PdfTableColumnSpec("Target", 120f, alignRight = true),
        PdfTableColumnSpec("%", 100f, alignRight = true)
    )

    private val MACRO_COLS_NO_TARGETS = listOf(
        PdfTableColumnSpec("Metric", 260f, alignRight = false),
        PdfTableColumnSpec("Daily Avg", 263f, alignRight = true)
    )

    private val NUTRIENT_COLS = listOf(
        PdfTableColumnSpec("Nutrient", 165f, alignRight = false),
        PdfTableColumnSpec("Daily Avg", 94f, alignRight = true),
        PdfTableColumnSpec("Target", 76f, alignRight = true),
        PdfTableColumnSpec("%", 42f, alignRight = true),
        PdfTableColumnSpec("Days over max", 84f, alignRight = true),
        PdfTableColumnSpec("Flag", 62f, alignRight = true)
    )

    private val EXERCISE_COLS = listOf(
        PdfTableColumnSpec("#", 28f, alignRight = false),
        PdfTableColumnSpec("Exercise", 240f, alignRight = false),
        PdfTableColumnSpec("Sessions", 58f, alignRight = true),
        PdfTableColumnSpec("Sets", 52f, alignRight = true),
        PdfTableColumnSpec("Volume", 145f, alignRight = true)
    )

    private val MUSCLE_REGION_COLS = listOf(
        PdfTableColumnSpec("Muscle Region", 253f, alignRight = false),
        PdfTableColumnSpec("Weighted Sets", 135f, alignRight = true),
        PdfTableColumnSpec("Band", 135f, alignRight = true)
    )

    fun paginate(
        snapshot: PdfReportSnapshot,
        measurer: PdfTextMeasurer
    ): List<PdfPlannedPage> {
        val pages = mutableListOf<MutableList<PdfPlacedElement>>()
        val pageContexts = mutableListOf<String>()

        var currentElements = mutableListOf<PdfPlacedElement>()
        var currentContext = PdfReportConstants.SECTION_SUMMARY
        var cursorY = PdfPageSpec.CONTENT_TOP_PT

        fun startNewPage(nextContext: String) {
            if (currentElements.isNotEmpty() || pages.isEmpty()) {
                pages.add(currentElements)
                pageContexts.add(currentContext)
            }
            currentElements = mutableListOf()
            currentContext = nextContext
            cursorY = PdfPageSpec.CONTENT_TOP_PT
        }

        fun ensureSpace(neededHeight: Float, nextContext: String) {
            if (cursorY + neededHeight > PdfPageSpec.CONTENT_BOTTOM_PT && currentElements.isNotEmpty()) {
                startNewPage(nextContext)
            }
        }

        fun addElement(element: PdfDrawElement, contextOnNewPage: String = currentContext) {
            if (cursorY + element.heightPt > PdfPageSpec.CONTENT_BOTTOM_PT && currentElements.isNotEmpty()) {
                startNewPage(contextOnNewPage)
            }
            currentElements.add(PdfPlacedElement(cursorY, element))
            cursorY += element.heightPt
        }

        // ============================================================
        // 1. SUMMARY SECTION (Page 1)
        // ============================================================
        val summaryTitle = makeSectionTitle(
            title = PdfReportConstants.SECTION_SUMMARY,
            subtitle = "Range: ${PdfReportFormatter.formatDateRangeText(snapshot.range)}",
            measurer = measurer
        )
        addElement(summaryTitle, PdfReportConstants.SECTION_SUMMARY)

        if (snapshot.isCompletelyEmpty) {
            addElement(
                makeParagraph(PdfReportConstants.NO_DATA_IN_RANGE, false, measurer),
                PdfReportConstants.SECTION_SUMMARY
            )
        } else {
            // Nutrition Summary sub-block
            addElement(
                makeKeyValueLine(
                    label = PdfReportConstants.SECTION_NUTRITION_SUMMARY,
                    value = if (snapshot.hasNutritionData) {
                        "${snapshot.loggedNutritionDays} logged days"
                    } else {
                        PdfReportConstants.NO_NUTRITION_DATA
                    },
                    measurer = measurer
                )
            )

            if (snapshot.hasNutritionData && snapshot.macroRows.isNotEmpty()) {
                val macroCols = if (snapshot.hasConfiguredMacroTargets) {
                    MACRO_COLS_WITH_TARGETS
                } else {
                    MACRO_COLS_NO_TARGETS
                }
                val macroHeader = makeTableHeader(macroCols, measurer)
                val macroRowElements = snapshot.macroRows.map { row ->
                    val cells = if (snapshot.hasConfiguredMacroTargets) {
                        listOf(
                            PdfTableCell(row.label, macroCols[0].widthPt, alignRight = false, isBold = true),
                            PdfTableCell(row.avgText, macroCols[1].widthPt, alignRight = true),
                            PdfTableCell(row.targetText, macroCols[2].widthPt, alignRight = true),
                            PdfTableCell(row.percentText, macroCols[3].widthPt, alignRight = true)
                        )
                    } else {
                        listOf(
                            PdfTableCell(row.label, macroCols[0].widthPt, alignRight = false, isBold = true),
                            PdfTableCell(row.avgText, macroCols[1].widthPt, alignRight = true)
                        )
                    }
                    makeTableRow(cells, measurer, highlightFlag = false)
                }

                ensureSpace(
                    macroHeader.heightPt + (macroRowElements.firstOrNull()?.heightPt ?: 0f),
                    PdfReportConstants.SECTION_SUMMARY
                )
                addElement(macroHeader)
                for (r in macroRowElements) {
                    if (cursorY + r.heightPt > PdfPageSpec.CONTENT_BOTTOM_PT) {
                        startNewPage(PdfReportConstants.SECTION_SUMMARY)
                        addElement(macroHeader)
                    }
                    addElement(r)
                }
            }

            if (snapshot.orphanNutritionEntries > 0) {
                addElement(
                    makeParagraph(
                        "${snapshot.orphanNutritionEntries} logged entries reference deleted foods and were excluded from nutrition averages.",
                        isItalicOrMuted = true,
                        measurer = measurer
                    )
                )
            }

            addElement(PdfDrawElement.SpacerBlock(10f))

            // Workout Summary sub-block
            addElement(
                makeKeyValueLine(
                    label = PdfReportConstants.SECTION_WORKOUT_SUMMARY,
                    value = if (snapshot.hasWorkoutData) {
                        "${snapshot.workoutSessionCount} sessions · ${snapshot.workoutTotalSets} sets · ${snapshot.workoutTotalVolumeText}"
                    } else {
                        PdfReportConstants.NO_WORKOUT_DATA
                    },
                    measurer = measurer
                )
            )
        }

        // ============================================================
        // 2. DAILY NUTRIENT AVERAGES SECTION
        // ============================================================
        addElement(PdfDrawElement.SpacerBlock(12f))
        val nutrientSectionTitle = makeSectionTitle(
            title = PdfReportConstants.SECTION_NUTRIENT_AVERAGES,
            subtitle = "Daily average per reporting day across logged days",
            measurer = measurer
        )
        val nutrientTableHeader = makeTableHeader(NUTRIENT_COLS, measurer)

        if (!snapshot.hasNutritionData || snapshot.nutrientGroups.isEmpty()) {
            val emptyMsg = if (!snapshot.hasNutritionData) {
                PdfReportConstants.NO_NUTRITION_DATA
            } else {
                PdfReportConstants.NO_REPORTABLE_NUTRIENTS
            }
            val emptyPara = makeParagraph(emptyMsg, false, measurer)
            ensureSpace(
                nutrientSectionTitle.heightPt + emptyPara.heightPt,
                PdfReportConstants.SECTION_NUTRIENT_AVERAGES
            )
            currentContext = PdfReportConstants.SECTION_NUTRIENT_AVERAGES
            addElement(nutrientSectionTitle, PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
            addElement(emptyPara, PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
        } else {
            val firstGroup = snapshot.nutrientGroups.first()
            val firstGroupHeader = makeCategoryHeader(firstGroup.categoryName, measurer)
            val firstRowEl = makeNutrientRowElement(firstGroup.rows.first(), measurer)

            // Never orphan section title, table header, or category header without >= 1 row
            val minStartNeeded = nutrientSectionTitle.heightPt +
                nutrientTableHeader.heightPt +
                firstGroupHeader.heightPt +
                firstRowEl.heightPt

            ensureSpace(minStartNeeded, PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
            currentContext = PdfReportConstants.SECTION_NUTRIENT_AVERAGES
            addElement(nutrientSectionTitle, PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
            addElement(nutrientTableHeader, PdfReportConstants.SECTION_NUTRIENT_AVERAGES)

            for (group in snapshot.nutrientGroups) {
                if (group.rows.isEmpty()) continue
                val catHeader = makeCategoryHeader(group.categoryName, measurer)
                val rowElements = group.rows.map { makeNutrientRowElement(it, measurer) }

                // Category header must never be orphaned at page bottom without its first row
                if (cursorY + catHeader.heightPt + rowElements.first().heightPt > PdfPageSpec.CONTENT_BOTTOM_PT &&
                    currentElements.isNotEmpty()
                ) {
                    startNewPage(PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
                    addElement(nutrientTableHeader)
                }
                addElement(catHeader)

                for (rowEl in rowElements) {
                    if (cursorY + rowEl.heightPt > PdfPageSpec.CONTENT_BOTTOM_PT &&
                        currentElements.isNotEmpty()
                    ) {
                        startNewPage(PdfReportConstants.SECTION_NUTRIENT_AVERAGES)
                        addElement(nutrientTableHeader)
                    }
                    addElement(rowEl)
                }
            }

            addElement(PdfDrawElement.SpacerBlock(4f))
            addElement(
                makeParagraph(
                    text = PdfReportConstants.SUPPLEMENT_NOTE,
                    isItalicOrMuted = true,
                    measurer = measurer
                ),
                PdfReportConstants.SECTION_NUTRIENT_AVERAGES
            )
        }

        // ============================================================
        // 3. WORKOUTS & TOP 15 EXERCISES SECTION
        // ============================================================
        addElement(PdfDrawElement.SpacerBlock(14f))
        val workoutsTitle = makeSectionTitle(
            title = PdfReportConstants.SECTION_TOP_EXERCISES,
            subtitle = if (snapshot.hasWorkoutData) {
                "${snapshot.workoutSessionCount} sessions · ${snapshot.workoutTotalSets} sets · ${snapshot.workoutTotalVolumeText}"
            } else {
                null
            },
            measurer = measurer
        )

        if (!snapshot.hasWorkoutData || snapshot.topExercises.isEmpty()) {
            val emptyWorkoutPara = makeParagraph(PdfReportConstants.NO_WORKOUT_DATA, false, measurer)
            ensureSpace(
                workoutsTitle.heightPt + emptyWorkoutPara.heightPt,
                PdfReportConstants.SECTION_TOP_EXERCISES
            )
            currentContext = PdfReportConstants.SECTION_TOP_EXERCISES
            addElement(workoutsTitle, PdfReportConstants.SECTION_TOP_EXERCISES)
            addElement(emptyWorkoutPara, PdfReportConstants.SECTION_TOP_EXERCISES)
        } else {
            val exerciseHeader = makeTableHeader(EXERCISE_COLS, measurer)
            val exerciseRowElements = snapshot.topExercises.map { row ->
                makeTableRow(
                    cells = listOf(
                        PdfTableCell(row.rank.toString(), EXERCISE_COLS[0].widthPt, alignRight = false),
                        PdfTableCell(row.exerciseName, EXERCISE_COLS[1].widthPt, alignRight = false, isBold = true),
                        PdfTableCell(row.sessionsCount.toString(), EXERCISE_COLS[2].widthPt, alignRight = true),
                        PdfTableCell(row.setsCount.toString(), EXERCISE_COLS[3].widthPt, alignRight = true),
                        PdfTableCell(row.volumeText, EXERCISE_COLS[4].widthPt, alignRight = true)
                    ),
                    measurer = measurer,
                    highlightFlag = false
                )
            }

            ensureSpace(
                workoutsTitle.heightPt + exerciseHeader.heightPt + exerciseRowElements.first().heightPt,
                PdfReportConstants.SECTION_TOP_EXERCISES
            )
            currentContext = PdfReportConstants.SECTION_TOP_EXERCISES
            addElement(workoutsTitle, PdfReportConstants.SECTION_TOP_EXERCISES)
            addElement(exerciseHeader, PdfReportConstants.SECTION_TOP_EXERCISES)

            for (rowEl in exerciseRowElements) {
                if (cursorY + rowEl.heightPt > PdfPageSpec.CONTENT_BOTTOM_PT &&
                    currentElements.isNotEmpty()
                ) {
                    startNewPage(PdfReportConstants.SECTION_TOP_EXERCISES)
                    addElement(exerciseHeader)
                }
                addElement(rowEl)
            }
        }

        // ============================================================
        // 4. MUSCLE VOLUME & BODY FIGURES SECTION
        // ============================================================
        val windowStartDate = java.time.LocalDate.ofEpochDay(snapshot.muscleWindow.startEpochDay)
        val windowEndDate = java.time.LocalDate.ofEpochDay(snapshot.muscleWindow.endEpochDay)
        val muscleSubtitle = buildString {
            append("7-Day Window ($windowStartDate to $windowEndDate)")
            if (snapshot.muscleVolumeSummary.unattributedSets > 0) {
                append(" · ${snapshot.muscleVolumeSummary.unattributedSets} unattributed sets")
            }
        }
        val muscleTitle = makeSectionTitle(
            title = PdfReportConstants.SECTION_MUSCLE_VOLUME,
            subtitle = muscleSubtitle,
            measurer = measurer
        )
        val bandByRegion = snapshot.muscleVolumeSummary.regionVolumes.associate { it.region to it.band }
        val figuresBlock = PdfDrawElement.MuscleFiguresAndLegend(
            gender = snapshot.figureGender,
            bandByRegion = bandByRegion,
            heightPt = FIGURES_AND_LEGEND_HEIGHT_PT
        )
        val muscleTableHeader = makeTableHeader(MUSCLE_REGION_COLS, measurer)

        val muscleBlockMinHeight = muscleTitle.heightPt + figuresBlock.heightPt + muscleTableHeader.heightPt + 32f
        if (cursorY + muscleBlockMinHeight > PdfPageSpec.CONTENT_BOTTOM_PT && currentElements.isNotEmpty()) {
            startNewPage(PdfReportConstants.SECTION_MUSCLE_VOLUME)
        } else {
            addElement(PdfDrawElement.SpacerBlock(12f))
        }
        currentContext = PdfReportConstants.SECTION_MUSCLE_VOLUME
        addElement(muscleTitle, PdfReportConstants.SECTION_MUSCLE_VOLUME)

        if (snapshot.muscleVolumeSummary.isEmpty) {
            addElement(
                makeParagraph(PdfReportConstants.NO_MUSCLE_SETS_WINDOW, isItalicOrMuted = true, measurer = measurer),
                PdfReportConstants.SECTION_MUSCLE_VOLUME
            )
        }

        addElement(figuresBlock, PdfReportConstants.SECTION_MUSCLE_VOLUME)

        val muscleRows = snapshot.muscleRegionRows.map { row ->
            makeTableRow(
                cells = listOf(
                    PdfTableCell(row.label, MUSCLE_REGION_COLS[0].widthPt, alignRight = false, isBold = true),
                    PdfTableCell(row.weightedSetsText, MUSCLE_REGION_COLS[1].widthPt, alignRight = true),
                    PdfTableCell(row.bandLabel, MUSCLE_REGION_COLS[2].widthPt, alignRight = true)
                ),
                measurer = measurer,
                highlightFlag = false
            )
        }

        if (muscleRows.isNotEmpty()) {
            ensureSpace(muscleTableHeader.heightPt + muscleRows.first().heightPt, PdfReportConstants.SECTION_MUSCLE_VOLUME)
            addElement(muscleTableHeader, PdfReportConstants.SECTION_MUSCLE_VOLUME)
            for (rowEl in muscleRows) {
                if (cursorY + rowEl.heightPt > PdfPageSpec.CONTENT_BOTTOM_PT &&
                    currentElements.isNotEmpty()
                ) {
                    startNewPage(PdfReportConstants.SECTION_MUSCLE_VOLUME)
                    addElement(muscleTableHeader)
                }
                addElement(rowEl)
            }
        }

        if (currentElements.isNotEmpty() || pages.isEmpty()) {
            pages.add(currentElements)
            pageContexts.add(currentContext)
        }

        val totalPages = pages.size
        val footerRange = "${PdfReportConstants.APP_NAME_FOOTER} · ${PdfReportFormatter.formatDateRangeText(snapshot.range)}"
        return pages.mapIndexed { index, elements ->
            PdfPlannedPage(
                pageNumber = index + 1,
                totalPages = totalPages,
                sectionContext = pageContexts[index],
                rangeFooterText = footerRange,
                elements = elements
            )
        }
    }

    private fun makeSectionTitle(
        title: String,
        subtitle: String?,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.SectionTitle {
        val titleH = measurer.measureHeight(title, PdfPageSpec.CONTENT_WIDTH_PT, SECTION_TITLE_PT, isBold = true)
        val subH = if (subtitle != null) {
            measurer.measureHeight(subtitle, PdfPageSpec.CONTENT_WIDTH_PT, NOTE_TEXT_PT, isBold = false) + 2f
        } else {
            0f
        }
        return PdfDrawElement.SectionTitle(
            title = title,
            subtitle = subtitle,
            heightPt = titleH + subH + 8f
        )
    }

    private fun makeParagraph(
        text: String,
        isItalicOrMuted: Boolean,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.Paragraph {
        val h = measurer.measureHeight(text, PdfPageSpec.CONTENT_WIDTH_PT, NOTE_TEXT_PT, isBold = false)
        return PdfDrawElement.Paragraph(
            text = text,
            isItalicOrMuted = isItalicOrMuted,
            heightPt = h + 6f
        )
    }

    private fun makeKeyValueLine(
        label: String,
        value: String,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.KeyValueLine {
        val labelH = measurer.measureHeight(label, 180f, BODY_TEXT_PT, isBold = true)
        val valueH = measurer.measureHeight(value, PdfPageSpec.CONTENT_WIDTH_PT - 186f, BODY_TEXT_PT, isBold = false)
        return PdfDrawElement.KeyValueLine(
            label = label,
            value = value,
            heightPt = maxOf(labelH, valueH) + 6f
        )
    }

    private fun makeCategoryHeader(
        categoryName: String,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.CategoryHeader {
        val h = measurer.measureHeight(categoryName, PdfPageSpec.CONTENT_WIDTH_PT, CATEGORY_TEXT_PT, isBold = true)
        return PdfDrawElement.CategoryHeader(
            categoryName = categoryName,
            heightPt = h + 6f
        )
    }

    private fun makeTableHeader(
        columns: List<PdfTableColumnSpec>,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.TableHeader {
        val maxH = columns.maxOfOrNull { col ->
            measurer.measureHeight(
                col.title,
                (col.widthPt - CELL_PAD_HORIZONTAL_PT).coerceAtLeast(16f),
                HEADER_TEXT_PT,
                isBold = true
            )
        } ?: HEADER_TEXT_PT
        return PdfDrawElement.TableHeader(
            columns = columns,
            heightPt = maxH + CELL_PAD_VERTICAL_PT * 2f
        )
    }

    private fun makeTableRow(
        cells: List<PdfTableCell>,
        measurer: PdfTextMeasurer,
        highlightFlag: Boolean
    ): PdfDrawElement.TableRow {
        val maxH = cells.maxOfOrNull { cell ->
            if (cell.text.isEmpty()) {
                BODY_TEXT_PT
            } else {
                measurer.measureHeight(
                    cell.text,
                    (cell.widthPt - CELL_PAD_HORIZONTAL_PT).coerceAtLeast(16f),
                    BODY_TEXT_PT,
                    isBold = cell.isBold
                )
            }
        } ?: BODY_TEXT_PT
        return PdfDrawElement.TableRow(
            cells = cells,
            heightPt = maxH + CELL_PAD_VERTICAL_PT * 1.6f,
            highlightFlag = highlightFlag
        )
    }

    private fun makeNutrientRowElement(
        row: PdfNutrientRow,
        measurer: PdfTextMeasurer
    ): PdfDrawElement.TableRow {
        val hasFlag = row.flagText.isNotEmpty()
        return makeTableRow(
            cells = listOf(
                PdfTableCell(row.nameWithUnit, NUTRIENT_COLS[0].widthPt, alignRight = false),
                PdfTableCell(row.dailyAvgText, NUTRIENT_COLS[1].widthPt, alignRight = true),
                PdfTableCell(row.targetText, NUTRIENT_COLS[2].widthPt, alignRight = true),
                PdfTableCell(row.percentText, NUTRIENT_COLS[3].widthPt, alignRight = true),
                PdfTableCell(row.daysOverMaxText, NUTRIENT_COLS[4].widthPt, alignRight = true),
                PdfTableCell(row.flagText, NUTRIENT_COLS[5].widthPt, alignRight = true, isBold = hasFlag)
            ),
            measurer = measurer,
            highlightFlag = hasFlag
        )
    }
}
