package com.example.export.domain

import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.NutrientEntity
import com.example.progress.domain.ExerciseMuscleLink
import com.example.progress.domain.LoggedExerciseSets
import com.example.progress.domain.VolumeBand
import com.example.progress.domain.WeeklyMuscleVolumeCalculator
import com.example.progress.domain.WeeklyMuscleVolumeSummary
import com.example.progress.domain.WeeklyVolumeWindow
import com.example.settings.domain.EffectiveProfile
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightUnit
import com.example.targets.domain.MacroCalculationResult
import com.example.targets.domain.MacroTargetSettings
import com.example.targets.domain.ReferenceNutrient
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.ReferenceValuesData
import com.example.targets.domain.TargetStorageData
import com.example.workoutlog.data.WorkoutExerciseEntity
import com.example.workoutlog.data.WorkoutExerciseWithSets
import com.example.workoutlog.data.WorkoutSessionEntity
import com.example.workoutlog.data.WorkoutSessionWithExercises
import com.example.workoutlog.data.WorkoutSetEntity
import com.example.workouts.domain.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.ceil

class PdfReportPaginatorAndBuilderTest {

    private val baseDate = LocalDate.of(2026, 3, 15)
    private val defaultRange = ExportDateRange(baseDate.minusDays(6), baseDate)

    /**
     * Deterministic pure-JVM text measurer mimicking line wrapping (~5pt per average character,
     * expanding height when strings wrap or contain RTL characters).
     */
    private val fakeMeasurer = object : PdfTextMeasurer {
        override fun measureHeight(
            text: String,
            maxWidthPt: Float,
            textSizePt: Float,
            isBold: Boolean
        ): Float {
            if (text.isEmpty()) return textSizePt + 2f
            val avgCharWidth = textSizePt * 0.54f
            val charsPerLine = (maxWidthPt / avgCharWidth).toInt().coerceAtLeast(1)
            val lines = text.split('\n').sumOf { line ->
                if (line.isEmpty()) 1 else ceil(line.length.toDouble() / charsPerLine).toInt()
            }.coerceAtLeast(1)
            return lines * (textSizePt + 2.5f)
        }
    }

    private fun defaultMacroResult(): MacroCalculationResult = MacroCalculationResult(
        proteinGrams = 150.0,
        proteinPercent = 30.0,
        carbsGrams = 200.0,
        carbsPercent = 40.0,
        fatGrams = 67.0,
        fatPercent = 30.0,
        totalCalories = 2000.0,
        targetCalories = 2000.0,
        isProteinCustom = false,
        amdrWarnings = emptyList(),
        isCarbsBelowRda = false,
        carbsRdaGrams = 130.0
    )

    private fun sampleReferenceData(): ReferenceValuesData = ReferenceValuesData(
        nutrients = mapOf(
            "vitamin_c_mg" to ReferenceNutrient(
                key = "vitamin_c_mg",
                type = "RDA",
                maleValues = mapOf("19-30" to 90.0),
                femaleValues = mapOf("19-30" to 75.0),
                maleUl = mapOf("19-30" to 2000.0),
                femaleUl = mapOf("19-30" to 2000.0),
                note = "",
                ulScope = null,
                ulName = "UL"
            ),
            "sodium_mg" to ReferenceNutrient(
                key = "sodium_mg",
                type = "AI",
                maleValues = mapOf("19-30" to 1500.0),
                femaleValues = mapOf("19-30" to 1500.0),
                maleUl = mapOf("19-30" to 2300.0),
                femaleUl = mapOf("19-30" to 2300.0),
                note = "",
                ulScope = null,
                ulName = "CDRR"
            ),
            "magnesium_mg" to ReferenceNutrient(
                key = "magnesium_mg",
                type = "RDA",
                maleValues = mapOf("19-30" to 400.0),
                femaleValues = mapOf("19-30" to 310.0),
                maleUl = mapOf("19-30" to 350.0),
                femaleUl = mapOf("19-30" to 350.0),
                note = "",
                ulScope = "supplement_only",
                ulName = "UL"
            )
        )
    )

    private fun buildAccumulator(
        profile: EffectiveProfile = EffectiveProfile(true, Sex.MALE, 28, 80.0),
        refData: ReferenceValuesData? = sampleReferenceData(),
        targets: TargetStorageData = TargetStorageData(),
        hasConfiguredMacroTargets: Boolean = true
    ): PdfNutritionAccumulator = PdfNutritionAccumulator(
        effectiveProfile = profile,
        referenceData = refData,
        storedTargets = targets,
        effectiveCalorieTarget = 2000.0,
        macroResult = defaultMacroResult(),
        hasConfiguredMacroTargets = hasConfiguredMacroTargets
    )

    private fun collectAllStrings(pages: List<PdfPlannedPage>): List<String> {
        val out = mutableListOf<String>()
        for (page in pages) {
            out.add(page.sectionContext)
            out.add(page.rangeFooterText)
            out.add("Page ${page.pageNumber} of ${page.totalPages}")
            for (placed in page.elements) {
                when (val el = placed.element) {
                    is PdfDrawElement.SectionTitle -> {
                        out.add(el.title)
                        el.subtitle?.let(out::add)
                    }
                    is PdfDrawElement.Paragraph -> out.add(el.text)
                    is PdfDrawElement.KeyValueLine -> {
                        out.add(el.label)
                        out.add(el.value)
                    }
                    is PdfDrawElement.CategoryHeader -> out.add(el.categoryName)
                    is PdfDrawElement.TableHeader -> out.addAll(el.columns.map { it.title })
                    is PdfDrawElement.TableRow -> out.addAll(el.cells.map { it.text })
                    is PdfDrawElement.MuscleFiguresAndLegend -> {
                        out.add(PdfReportConstants.MUSCLE_HEURISTIC_LABEL)
                        out.addAll(PdfReportConstants.BAND_LEGEND_ITEMS.map { it.second })
                    }
                    is PdfDrawElement.SpacerBlock -> Unit
                }
            }
        }
        return out
    }

    @Test
    fun `empty range produces honest no-data sections and zeroed 7-day muscle summary`() {
        val nutrition = buildAccumulator().build()
        val workouts = PdfWorkoutAccumulator(WeightUnit.KG).build(emptyMap())
        val window = WeeklyVolumeWindow.last7Days(baseDate.toEpochDay())
        val muscleSummary = WeeklyMuscleVolumeSummary.empty(window)

        val snapshot = PdfReportBuilder.assembleSnapshot(
            range = defaultRange,
            nutrition = nutrition,
            workouts = workouts,
            profileSex = Sex.MALE,
            muscleVolumeSummary = muscleSummary
        )
        assertTrue(snapshot.isCompletelyEmpty)

        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        val strings = collectAllStrings(pages).joinToString("\n")
        assertTrue(strings.contains(PdfReportConstants.NO_DATA_IN_RANGE))
        assertTrue(strings.contains(PdfReportConstants.NO_MUSCLE_SETS_WINDOW))
        assertTrue(snapshot.muscleRegionRows.all { it.band == VolumeBand.NONE })
    }

    @Test
    fun `nutrient daily average divides only by days reporting that nutrient`() {
        val acc = buildAccumulator()
        val nutrients = listOf(
            NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 1, true, null),
            NutrientEntity("iron_mg", "Iron", "mg", "Minerals", 2, true, null)
        )
        val foods = mapOf(
            "f1" to FoodEntity("f1", "Orange", "Fruit", "CUSTOM"),
            "f2" to FoodEntity("f2", "White Rice", "Grain", "CUSTOM")
        )
        val macros = mapOf(
            "f1" to FoodMacros(50.0, 1.0, 12.0, 0.2),
            "f2" to FoodMacros(130.0, 2.5, 28.0, 0.3)
        )
        // Day 1: Orange reports Vitamin C = 60 mg (per 100g)
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(1, baseDate.minusDays(1).toEpochDay(), MealType.BREAKFAST.name, "f1", "Orange", 100.0, "g", 100.0)),
            existingFoods = foods,
            macroMap = macros,
            amountsByFood = listOf(FoodNutrientAmount("f1", "vitamin_c_mg", 60.0)),
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )
        // Day 2: White Rice does NOT report Vitamin C (unreported, not zero), and Iron is unreported on both days
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(2, baseDate.toEpochDay(), MealType.LUNCH.name, "f2", "White Rice", 100.0, "g", 100.0)),
            existingFoods = foods,
            macroMap = macros,
            amountsByFood = emptyList(),
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val result = acc.build()
        val allRows = result.nutrientGroups.flatMap { it.rows }
        val vitCRow = allRows.firstOrNull { it.nutrientKey == "vitamin_c_mg" }
        assertTrue(vitCRow != null)
        // Must average 60 / 1 day = 60.0 mg (1 d), NOT 60 / 2 = 30.0
        assertEquals("60.0 mg (1 d)", vitCRow!!.dailyAvgText)
        // Iron had 0 reporting days -> omitted
        assertFalse(allRows.any { it.nutrientKey == "iron_mg" })
    }

    @Test
    fun `orphan diary entries are excluded from nutrition averages and counted`() {
        val acc = buildAccumulator()
        val nutrients = listOf(
            NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 1, true, null)
        )
        val existingFoods = mapOf("f_real" to FoodEntity("f_real", "Kiwi", "Fruit", "CUSTOM"))
        val macros = mapOf("f_real" to FoodMacros(60.0, 1.0, 15.0, 0.5))

        acc.acceptDay(
            dayEntries = listOf(
                DiaryEntryEntity(1, baseDate.toEpochDay(), MealType.BREAKFAST.name, "f_real", "Kiwi", 100.0, "g", 100.0),
                DiaryEntryEntity(2, baseDate.toEpochDay(), MealType.LUNCH.name, "f_deleted", "Deleted Food", 200.0, "g", 200.0)
            ),
            existingFoods = existingFoods,
            macroMap = macros,
            amountsByFood = listOf(FoodNutrientAmount("f_real", "vitamin_c_mg", 80.0)),
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val result = acc.build()
        assertEquals(1, result.loggedNutritionDays)
        assertEquals(1, result.orphanNutritionEntries)
        assertEquals("60.0 kcal", result.macroRows.first { it.label == "Calories" }.avgText)
        assertEquals("80.0 mg (1 d)", result.nutrientGroups.single().rows.single().dailyAvgText)
    }

    @Test
    fun `F1 single day over max with average under max prints n of m days and Over max marker`() {
        val acc = buildAccumulator(
            targets = TargetStorageData(
                nutrients = mapOf(
                    "vitamin_c_mg" to NutrientTargetSetting(
                        key = "vitamin_c_mg",
                        target = 90.0,
                        targetCustom = true,
                        max = 2000.0,
                        maxCustom = true
                    )
                )
            )
        )
        val nutrients = listOf(NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 1, true, null))
        val foods = mapOf(
            "f_high" to FoodEntity("f_high", "Mega C", "Supp", "CUSTOM"),
            "f_low" to FoodEntity("f_low", "Orange", "Fruit", "CUSTOM")
        )
        val macros = mapOf("f_high" to FoodMacros(0.0, 0.0, 0.0, 0.0), "f_low" to FoodMacros(50.0, 1.0, 12.0, 0.2))
        val amounts = listOf(
            FoodNutrientAmount("f_high", "vitamin_c_mg", 3000.0),
            FoodNutrientAmount("f_low", "vitamin_c_mg", 500.0)
        )
        // Day 1: 3000 mg (> 2000 max), Day 2: 500 mg (<= 2000). Average = 1750 mg (< 2000).
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(1, baseDate.minusDays(1).toEpochDay(), MealType.SNACKS.name, "f_high", "Mega C", 100.0, "tab", 1.0)),
            existingFoods = foods,
            macroMap = macros,
            amountsByFood = amounts,
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(2, baseDate.toEpochDay(), MealType.BREAKFAST.name, "f_low", "Orange", 100.0, "g", 100.0)),
            existingFoods = foods,
            macroMap = macros,
            amountsByFood = amounts,
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val vitC = acc.build().nutrientGroups.single().rows.single()
        assertEquals("1750 mg (2 d)", vitC.dailyAvgText)
        assertEquals("1 of 2 days", vitC.daysOverMaxText)
        assertEquals(PdfReportConstants.FLAG_OVER_MAX, vitC.flagText)
    }

    @Test
    fun `nutrient formatting matches Day Report rounding rules without thousands separators`() {
        assertEquals("1200", PdfReportFormatter.formatDayReportNumber(1200.0))
        assertEquals("2646", PdfReportFormatter.formatDayReportNumber(2645.54))
        assertEquals("99.9", PdfReportFormatter.formatDayReportNumber(99.94))
        assertEquals("10.0", PdfReportFormatter.formatDayReportNumber(10.0))
        assertEquals("9.85", PdfReportFormatter.formatDayReportNumber(9.85))
        assertEquals("1200 kg (2646 lb)", PdfReportFormatter.formatVolumeKgAndDisplay(1200.0, WeightUnit.LB))
        assertFalse(PdfReportFormatter.formatVolumeKgAndDisplay(12500.0, WeightUnit.LB).contains(","))
    }

    @Test
    fun `UL flags distinguish Above CDRR vs Over max and supplement note is included`() {
        val acc = buildAccumulator()
        val nutrients = listOf(
            NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 1, true, null),
            NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 2, true, null)
        )
        val foods = mapOf("f1" to FoodEntity("f1", "Salty C", "Meal", "CUSTOM"))
        val macros = mapOf("f1" to FoodMacros(400.0, 20.0, 40.0, 10.0))
        val amounts = listOf(
            FoodNutrientAmount("f1", "sodium_mg", 2600.0),
            FoodNutrientAmount("f1", "vitamin_c_mg", 2500.0)
        )
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(1, baseDate.toEpochDay(), MealType.DINNER.name, "f1", "Salty C", 100.0, "g", 100.0)),
            existingFoods = foods,
            macroMap = macros,
            amountsByFood = amounts,
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val result = acc.build()
        val rowsByKey = result.nutrientGroups.flatMap { it.rows }.associateBy { it.nutrientKey }
        assertEquals(PdfReportConstants.FLAG_ABOVE_CDRR, rowsByKey["sodium_mg"]?.flagText)
        assertEquals(PdfReportConstants.FLAG_OVER_MAX, rowsByKey["vitamin_c_mg"]?.flagText)

        val snapshot = PdfReportBuilder.assembleSnapshot(
            range = defaultRange,
            nutrition = result,
            workouts = PdfWorkoutAccumulator(WeightUnit.KG).build(emptyMap()),
            profileSex = Sex.MALE,
            muscleVolumeSummary = WeeklyMuscleVolumeSummary.empty(WeeklyVolumeWindow.last7Days(baseDate.toEpochDay()))
        )
        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        val allText = collectAllStrings(pages).joinToString("\n")
        assertTrue(allText.contains(PdfReportConstants.SUPPLEMENT_NOTE))
    }

    @Test
    fun `unconfigured targets omit macro and nutrient target columns cleanly`() {
        val acc = buildAccumulator(
            profile = EffectiveProfile(false, null, null, null),
            hasConfiguredMacroTargets = false
        )
        val nutrients = listOf(NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 1, true, null))
        val foods = mapOf("f1" to FoodEntity("f1", "Apple", "Fruit", "CUSTOM"))
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(1, baseDate.toEpochDay(), MealType.SNACKS.name, "f1", "Apple", 100.0, "g", 100.0)),
            existingFoods = foods,
            macroMap = mapOf("f1" to FoodMacros(52.0, 0.3, 14.0, 0.2)),
            amountsByFood = listOf(FoodNutrientAmount("f1", "vitamin_c_mg", 5.0)),
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val result = acc.build()
        assertFalse(result.hasConfiguredMacroTargets)
        assertTrue(result.macroRows.all { it.targetText.isEmpty() && it.percentText.isEmpty() })
        val vitRow = result.nutrientGroups.single().rows.single()
        assertEquals("", vitRow.targetText)
        assertEquals("", vitRow.percentText)
        assertEquals("", vitRow.daysOverMaxText)
        assertEquals("", vitRow.flagText)
    }

    @Test
    fun `top exercises rank by volume descending, cap at 15, and format KG vs LB without commas`() {
        val sessions = listOf(
            WorkoutSessionWithExercises(
                session = WorkoutSessionEntity(id = 10L, date = baseDate.toEpochDay()),
                exercises = (1..18).map { i ->
                    WorkoutExerciseWithSets(
                        exercise = WorkoutExerciseEntity(id = i.toLong(), sessionId = 10L, exerciseKey = "k_$i", exerciseName = "Ex $i", position = i),
                        sets = listOf(
                            WorkoutSetEntity(id = i * 10L, workoutExerciseId = i.toLong(), position = 0, weightKg = (i * 10).toDouble(), reps = 10, durationSeconds = null)
                        )
                    )
                }
            )
        )

        val accumLb = PdfWorkoutAccumulator(WeightUnit.LB)
        accumLb.acceptSessions(sessions)
        val resLb = accumLb.build((1..18).associate { "k_$it" to "Exercise $it" })
        assertEquals(15, resLb.topExercises.size)
        assertEquals("Exercise 18", resLb.topExercises.first().exerciseName)
        assertEquals("Exercise 4", resLb.topExercises.last().exerciseName)
        // 18 * 10 * 10 = 1800 kg -> 3968 lb
        assertEquals("1800 kg (3968 lb)", resLb.topExercises.first().volumeText)
        assertFalse(resLb.workoutTotalVolumeText.contains(","))

        val accumKg = PdfWorkoutAccumulator(WeightUnit.KG)
        accumKg.acceptSessions(sessions)
        val resKg = accumKg.build(emptyMap())
        assertEquals("1800 kg", resKg.topExercises.first().volumeText)
    }

    @Test
    fun `F3 custom range ending in future clamps 7-day muscle figure window end to today`() {
        val futureRange = ExportDateRange(
            startDate = baseDate.minusDays(10),
            endDate = baseDate.plusDays(30)
        )
        val clampedEnd = PdfReportBuilder.resolveClampedMuscleWindowEnd(futureRange, baseDate)
        val window = WeeklyVolumeWindow.last7Days(clampedEnd)
        assertEquals(baseDate.toEpochDay(), window.endEpochDay)
        assertEquals(baseDate.minusDays(6).toEpochDay(), window.startEpochDay)

        val summary = WeeklyMuscleVolumeCalculator.compute(
            window = window,
            loggedExercises = listOf(LoggedExerciseSets("ex1", "Bench Press", 5)),
            musclesByExerciseKey = mapOf("ex1" to listOf(ExerciseMuscleLink("chest", "PRIMARY")))
        )
        val snapshot = PdfReportBuilder.assembleSnapshot(
            range = futureRange,
            nutrition = buildAccumulator().build(),
            workouts = PdfWorkoutAccumulator(WeightUnit.KG).build(emptyMap()),
            profileSex = Sex.FEMALE,
            muscleVolumeSummary = summary
        )
        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        val allText = collectAllStrings(pages).joinToString("\n")
        assertTrue(allText.contains("7-Day Window (${baseDate.minusDays(6)} to $baseDate)"))
        assertFalse(allText.contains(baseDate.plusDays(30).toString() + ")"))
    }

    @Test
    fun `privacy and tone guard ensures no profile PII or advice words appear in report text`() {
        val acc = buildAccumulator(
            profile = EffectiveProfile(true, Sex.FEMALE, 33, 64.5)
        )
        val nutrients = listOf(NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 1, true, null))
        acc.acceptDay(
            dayEntries = listOf(DiaryEntryEntity(1, baseDate.toEpochDay(), MealType.BREAKFAST.name, "f1", "Berry", 100.0, "g", 100.0)),
            existingFoods = mapOf("f1" to FoodEntity("f1", "Berry", "Fruit", "CUSTOM")),
            macroMap = mapOf("f1" to FoodMacros(50.0, 1.0, 12.0, 0.2)),
            amountsByFood = listOf(FoodNutrientAmount("f1", "vitamin_c_mg", 40.0)),
            supplementFoodIds = emptySet(),
            nutrientsForAggregation = nutrients
        )

        val snapshot = PdfReportBuilder.assembleSnapshot(
            range = defaultRange,
            nutrition = acc.build(),
            workouts = PdfWorkoutAccumulator(WeightUnit.KG).build(emptyMap()),
            profileSex = Sex.FEMALE,
            muscleVolumeSummary = WeeklyMuscleVolumeSummary.empty(WeeklyVolumeWindow.last7Days(baseDate.toEpochDay()))
        )
        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        val fullText = collectAllStrings(pages).joinToString("\n").lowercase()
        assertFalse("Must not leak profile body weight", fullText.contains("64.5"))
        assertFalse("Must not contain advice word 'should'", Regex("\\bshould\\b").containsMatchIn(fullText))
        assertFalse("Must not contain 'recommend'", fullText.contains("recommend"))
        assertFalse("Must not contain advice word 'high'", Regex("\\bhigh\\b").containsMatchIn(fullText))
        assertFalse("Must not contain advice word 'low'", Regex("\\blow\\b").containsMatchIn(fullText))
    }

    @Test
    fun `paginator keeps multi-page nutrient table free of split rows and orphan category headers`() {
        val groups = listOf("General", "Vitamins", "Minerals", "Carbohydrates", "Lipids", "Protein").mapIndexed { catIdx, catName ->
            PdfNutrientCategoryGroup(
                categoryName = catName,
                rows = (1..12).map { i ->
                    PdfNutrientRow(
                        nutrientKey = "k_${catIdx}_$i",
                        nameWithUnit = "$catName Nutrient Number $i with descriptive subtitle",
                        dailyAvgText = "${10 + i}.0 mg (5 d)",
                        targetText = "50.0 mg",
                        percentText = "30%",
                        daysOverMaxText = "0 of 5 days",
                        flagText = ""
                    )
                }
            )
        }
        val snapshot = PdfReportSnapshot(
            range = defaultRange,
            loggedNutritionDays = 5,
            totalNutritionEntries = 20,
            orphanNutritionEntries = 0,
            hasConfiguredMacroTargets = true,
            macroRows = listOf(PdfMacroSummaryRow("Calories", "2000 kcal", "2000 kcal", "100%")),
            nutrientGroups = groups,
            hasSupplementsInRange = false,
            workoutSessionCount = 2,
            workoutTotalSets = 10,
            workoutTotalVolumeText = "500 kg",
            topExercises = emptyList(),
            muscleWindow = WeeklyVolumeWindow.last7Days(baseDate.toEpochDay()),
            figureGender = com.example.workouts.domain.FigureGender.MALE,
            muscleVolumeSummary = WeeklyMuscleVolumeSummary.empty(WeeklyVolumeWindow.last7Days(baseDate.toEpochDay())),
            muscleRegionRows = MuscleRegion.entries.map {
                PdfMuscleRegionRow(it, it.pdfLabel(), "0", VolumeBand.NONE, "0")
            }
        )

        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        assertTrue("Expected >= 3 pages for 72 nutrients + figures, got ${pages.size}", pages.size >= 3)

        for (page in pages) {
            for (placed in page.elements) {
                assertTrue("Element topY above contentTop", placed.topY >= PdfPageSpec.CONTENT_TOP_PT)
                assertTrue(
                    "Element splits bottom boundary: ${placed.topY} + ${placed.element.heightPt} > ${PdfPageSpec.CONTENT_BOTTOM_PT}",
                    placed.topY + placed.element.heightPt <= PdfPageSpec.CONTENT_BOTTOM_PT
                )
            }
            val lastPlaced = page.elements.lastOrNull()?.element
            assertFalse("CategoryHeader must never be orphaned as last item on page", lastPlaced is PdfDrawElement.CategoryHeader)
            assertFalse("TableHeader must never be orphaned as last item on page", lastPlaced is PdfDrawElement.TableHeader)
            assertFalse("SectionTitle must never be orphaned as last item on page", lastPlaced is PdfDrawElement.SectionTitle)
        }
    }

    @Test
    fun `paginator numbers every page footer accurately as Page n of N`() {
        val snapshot = PdfReportSnapshot(
            range = defaultRange,
            loggedNutritionDays = 0,
            totalNutritionEntries = 0,
            orphanNutritionEntries = 0,
            hasConfiguredMacroTargets = false,
            macroRows = emptyList(),
            nutrientGroups = emptyList(),
            hasSupplementsInRange = false,
            workoutSessionCount = 0,
            workoutTotalSets = 0,
            workoutTotalVolumeText = "0 kg",
            topExercises = emptyList(),
            muscleWindow = WeeklyVolumeWindow.last7Days(baseDate.toEpochDay()),
            figureGender = com.example.workouts.domain.FigureGender.MALE,
            muscleVolumeSummary = WeeklyMuscleVolumeSummary.empty(WeeklyVolumeWindow.last7Days(baseDate.toEpochDay())),
            muscleRegionRows = MuscleRegion.entries.map {
                PdfMuscleRegionRow(it, it.pdfLabel(), "0", VolumeBand.NONE, "0")
            }
        )

        val pages = PdfReportPaginator.paginate(snapshot, fakeMeasurer)
        assertTrue(pages.size >= 2)
        val total = pages.size
        pages.forEachIndexed { idx, page ->
            assertEquals(idx + 1, page.pageNumber)
            assertEquals(total, page.totalPages)
            assertTrue(page.rangeFooterText.contains("${defaultRange.startDate} to ${defaultRange.endDate}"))
        }
    }

    @Test
    fun `Arabic and mixed-direction exercise names expand wrapped row height cleanly`() {
        val shortExercise = "Bench"
        val longMixedArabicExercise = "تمرين بنش صدر عالي بالبار Heavy Barbell Incline Press 120 kg"
        val snapshotShort = PdfReportSnapshot(
            range = defaultRange,
            loggedNutritionDays = 0,
            totalNutritionEntries = 0,
            orphanNutritionEntries = 0,
            hasConfiguredMacroTargets = false,
            macroRows = emptyList(),
            nutrientGroups = emptyList(),
            hasSupplementsInRange = false,
            workoutSessionCount = 1,
            workoutTotalSets = 3,
            workoutTotalVolumeText = "300 kg",
            topExercises = listOf(PdfExerciseVolumeRow(1, shortExercise, 1, 3, 300.0, "300 kg")),
            muscleWindow = WeeklyVolumeWindow.last7Days(baseDate.toEpochDay()),
            figureGender = com.example.workouts.domain.FigureGender.MALE,
            muscleVolumeSummary = WeeklyMuscleVolumeSummary.empty(WeeklyVolumeWindow.last7Days(baseDate.toEpochDay())),
            muscleRegionRows = emptyList()
        )
        val snapshotArabic = snapshotShort.copy(
            topExercises = listOf(PdfExerciseVolumeRow(1, longMixedArabicExercise, 1, 3, 300.0, "300 kg"))
        )

        val shortRow = PdfReportPaginator.paginate(snapshotShort, fakeMeasurer)
            .flatMap { it.elements }
            .map { it.element }
            .filterIsInstance<PdfDrawElement.TableRow>()
            .single()
        val arabicRow = PdfReportPaginator.paginate(snapshotArabic, fakeMeasurer)
            .flatMap { it.elements }
            .map { it.element }
            .filterIsInstance<PdfDrawElement.TableRow>()
            .single()

        assertTrue(
            "Wrapped Arabic/mixed row height (${arabicRow.heightPt}) must exceed single-line row height (${shortRow.heightPt})",
            arabicRow.heightPt > shortRow.heightPt
        )
    }
}
