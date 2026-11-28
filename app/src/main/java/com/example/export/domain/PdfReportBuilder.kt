package com.example.export.domain

import com.example.diary.data.DiaryEntryEntity
import com.example.diary.domain.CATEGORY_SORT_ORDER
import com.example.diary.domain.aggregateDayMacros
import com.example.diary.domain.aggregateDayNutrients
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.NutrientEntity
import com.example.progress.domain.VolumeBand
import com.example.progress.domain.WeeklyMuscleVolumeSummary
import com.example.progress.ui.formatWeightedSets
import com.example.settings.domain.EffectiveProfile
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightUnit
import com.example.targets.domain.MacroCalculationResult
import com.example.targets.domain.NutrientStatus
import com.example.targets.domain.ReferenceValuesData
import com.example.targets.domain.ResolvedNutrientTarget
import com.example.targets.domain.TargetStorageData
import com.example.targets.domain.evaluateNutrient
import com.example.targets.domain.resolveEffectiveNutrientTarget
import com.example.workoutlog.data.WorkoutSessionWithExercises
import com.example.workoutlog.domain.calculateExerciseSummary
import com.example.workoutlog.domain.calculateWorkoutSummary
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.toDisplayExerciseName
import java.time.LocalDate

/**
 * Single-pass streaming accumulator for nutrition summary and micronutrient daily averages.
 * Computes daily totals, reporting-day averages, and per-day over-max counters inside one
 * pass over each day's entries (zero second pass over diary data).
 */
class PdfNutritionAccumulator(
    private val effectiveProfile: EffectiveProfile,
    private val referenceData: ReferenceValuesData?,
    private val storedTargets: TargetStorageData,
    private val effectiveCalorieTarget: Double,
    private val macroResult: MacroCalculationResult,
    private val hasConfiguredMacroTargets: Boolean
) {
    private data class NutrientAccum(
        val key: String,
        val name: String,
        val unit: String,
        val group: String,
        val displayOrder: Int,
        var sumAmount: Double = 0.0,
        var reportedDays: Int = 0,
        var daysOverMax: Int = 0,
        var anyPartialCoverage: Boolean = false
    )

    private val resolvedTargetCache = HashMap<String, ResolvedNutrientTarget>()
    private val nutrientAccums = LinkedHashMap<String, NutrientAccum>()

    private var totalEntriesCount = 0
    private var orphanEntriesCount = 0
    private var loggedAvailableDays = 0
    private var hasSupplementsInRange = false

    private var sumCalories = 0.0
    private var sumProtein = 0.0
    private var sumCarbs = 0.0
    private var sumFat = 0.0

    private fun resolveTarget(key: String): ResolvedNutrientTarget {
        return resolvedTargetCache.getOrPut(key) {
            resolveEffectiveNutrientTarget(
                key = key,
                storedTargets = storedTargets,
                referenceData = referenceData,
                sex = effectiveProfile.sex,
                ageYears = effectiveProfile.ageYears,
                weightKg = effectiveProfile.weightKg,
                effectiveCalorieTarget = effectiveCalorieTarget,
                macroResult = macroResult
            )
        }
    }

    fun acceptDay(
        dayEntries: List<DiaryEntryEntity>,
        existingFoods: Map<String, FoodEntity>,
        macroMap: Map<String, FoodMacros>,
        amountsByFood: List<FoodNutrientAmount>,
        supplementFoodIds: Set<String>,
        nutrientsForAggregation: List<NutrientEntity>
    ) {
        if (dayEntries.isEmpty()) return
        totalEntriesCount += dayEntries.size

        val availableEntries = dayEntries.filter { existingFoods.containsKey(it.foodId) }
        val dayOrphans = dayEntries.size - availableEntries.size
        orphanEntriesCount += dayOrphans

        if (availableEntries.isEmpty()) return

        loggedAvailableDays++
        if (!hasSupplementsInRange && availableEntries.any { it.foodId in supplementFoodIds }) {
            hasSupplementsInRange = true
        }

        val dayMacros = aggregateDayMacros(availableEntries, macroMap)
        sumCalories += dayMacros.caloriesKcal
        sumProtein += dayMacros.proteinG
        sumCarbs += dayMacros.carbsG
        sumFat += dayMacros.fatG

        val dayResult = aggregateDayNutrients(
            entries = dayEntries,
            existingFoods = existingFoods,
            amountsByFood = amountsByFood,
            nutrients = nutrientsForAggregation
        )

        for (category in dayResult.categories) {
            for (nutrient in category.nutrients) {
                val acc = nutrientAccums.getOrPut(nutrient.nutrientKey) {
                    NutrientAccum(
                        key = nutrient.nutrientKey,
                        name = nutrient.name,
                        unit = nutrient.unit,
                        group = nutrient.group,
                        displayOrder = nutrient.displayOrder
                    )
                }
                acc.sumAmount += nutrient.totalAmount
                acc.reportedDays += 1
                val isPartialCoverage =
                    nutrient.reportingEntriesCount < nutrient.totalAvailableEntriesCount
                if (isPartialCoverage) {
                    acc.anyPartialCoverage = true
                }

                val resolved = resolveTarget(nutrient.nutrientKey)
                val maxIsSupplementOnly =
                    resolved.isDefaultMax && resolved.ulScope == "supplement_only"
                val dayEval = evaluateNutrient(
                    total = nutrient.totalAmount,
                    target = resolved.target,
                    max = resolved.max,
                    maxIsSupplementOnly = maxIsSupplementOnly,
                    partialCoverage = isPartialCoverage
                )
                if (dayEval.status == NutrientStatus.OVER_MAX) {
                    acc.daysOverMax += 1
                }
            }
        }
    }

    data class Result(
        val loggedNutritionDays: Int,
        val totalNutritionEntries: Int,
        val orphanNutritionEntries: Int,
        val hasConfiguredMacroTargets: Boolean,
        val macroRows: List<PdfMacroSummaryRow>,
        val nutrientGroups: List<PdfNutrientCategoryGroup>,
        val hasSupplementsInRange: Boolean
    )

    fun build(): Result {
        val macroRows = if (loggedAvailableDays <= 0) {
            emptyList()
        } else {
            val days = loggedAvailableDays.toDouble()
            val avgCal = sumCalories / days
            val avgPro = sumProtein / days
            val avgCarbs = sumCarbs / days
            val avgFat = sumFat / days

            listOf(
                buildMacroRow(
                    label = "Calories",
                    avgValue = avgCal,
                    unit = "kcal",
                    target = if (hasConfiguredMacroTargets) effectiveCalorieTarget else null
                ),
                buildMacroRow(
                    label = "Protein",
                    avgValue = avgPro,
                    unit = "g",
                    target = if (hasConfiguredMacroTargets) macroResult.proteinGrams else null
                ),
                buildMacroRow(
                    label = "Carbs",
                    avgValue = avgCarbs,
                    unit = "g",
                    target = if (hasConfiguredMacroTargets) macroResult.carbsGrams else null
                ),
                buildMacroRow(
                    label = "Fat",
                    avgValue = avgFat,
                    unit = "g",
                    target = if (hasConfiguredMacroTargets) macroResult.fatGrams else null
                )
            )
        }

        val rowsByGroup = LinkedHashMap<String, MutableList<Pair<Int, PdfNutrientRow>>>()
        for (acc in nutrientAccums.values) {
            if (acc.reportedDays <= 0) continue
            val avgAmount = acc.sumAmount / acc.reportedDays.toDouble()
            val resolved = resolveTarget(acc.key)
            val maxIsSupplementOnly =
                resolved.isDefaultMax && resolved.ulScope == "supplement_only"
            val avgEval = evaluateNutrient(
                total = avgAmount,
                target = resolved.target,
                max = resolved.max,
                maxIsSupplementOnly = maxIsSupplementOnly,
                partialCoverage = acc.anyPartialCoverage
            )

            val avgText = "${PdfReportFormatter.formatDayReportNumber(avgAmount)} ${acc.unit} (${acc.reportedDays} d)"
            val targetText = resolved.target?.let {
                "${PdfReportFormatter.formatDayReportNumber(it)} ${acc.unit}"
            } ?: ""
            val percentText = PdfReportFormatter.formatPercent(avgEval.percent)
            val daysOverMaxText = PdfReportFormatter.formatDaysOverMax(
                daysOverMax = acc.daysOverMax,
                reportedDays = acc.reportedDays,
                hasMax = resolved.max != null
            )
            val anyOverMax = avgEval.status == NutrientStatus.OVER_MAX || acc.daysOverMax >= 1
            val flagText = if (anyOverMax) {
                if (resolved.isCdrr) PdfReportConstants.FLAG_ABOVE_CDRR else PdfReportConstants.FLAG_OVER_MAX
            } else {
                ""
            }

            val row = PdfNutrientRow(
                nutrientKey = acc.key,
                nameWithUnit = acc.name,
                dailyAvgText = avgText,
                targetText = targetText,
                percentText = percentText,
                daysOverMaxText = daysOverMaxText,
                flagText = flagText
            )
            rowsByGroup.getOrPut(acc.group) { mutableListOf() }.add(acc.displayOrder to row)
        }

        val orderedGroups = mutableListOf<PdfNutrientCategoryGroup>()
        for (cat in CATEGORY_SORT_ORDER) {
            val items = rowsByGroup[cat]
            if (!items.isNullOrEmpty()) {
                orderedGroups.add(
                    PdfNutrientCategoryGroup(
                        categoryName = cat,
                        rows = items.sortedBy { it.first }.map { it.second }
                    )
                )
            }
        }
        val extraCategories = rowsByGroup.keys - CATEGORY_SORT_ORDER.toSet()
        for (cat in extraCategories.sorted()) {
            val items = rowsByGroup[cat]
            if (!items.isNullOrEmpty()) {
                orderedGroups.add(
                    PdfNutrientCategoryGroup(
                        categoryName = cat,
                        rows = items.sortedBy { it.first }.map { it.second }
                    )
                )
            }
        }

        return Result(
            loggedNutritionDays = loggedAvailableDays,
            totalNutritionEntries = totalEntriesCount,
            orphanNutritionEntries = orphanEntriesCount,
            hasConfiguredMacroTargets = hasConfiguredMacroTargets,
            macroRows = macroRows,
            nutrientGroups = orderedGroups,
            hasSupplementsInRange = hasSupplementsInRange
        )
    }

    private fun buildMacroRow(
        label: String,
        avgValue: Double,
        unit: String,
        target: Double?
    ): PdfMacroSummaryRow {
        val avgText = "${PdfReportFormatter.formatDayReportNumber(avgValue)} $unit"
        val targetText = target?.let { "${PdfReportFormatter.formatDayReportNumber(it)} $unit" } ?: ""
        val percentText = if (target != null && target > 0.0) {
            PdfReportFormatter.formatPercent((avgValue / target) * 100.0)
        } else {
            ""
        }
        return PdfMacroSummaryRow(
            label = label,
            avgText = avgText,
            targetText = targetText,
            percentText = percentText
        )
    }
}

/**
 * Single-pass workout volume & Top-15 exercise accumulator.
 */
class PdfWorkoutAccumulator(
    private val weightUnit: WeightUnit
) {
    companion object {
        const val TOP_EXERCISES_LIMIT = 15
    }

    private data class ExerciseAccum(
        val exerciseKey: String,
        var fallbackName: String,
        val sessionIds: HashSet<Long> = HashSet(),
        var setsCount: Int = 0,
        var totalVolumeKg: Double = 0.0
    )

    private var sessionCount = 0
    private var totalSets = 0
    private var totalVolumeKg = 0.0
    private val exercises = LinkedHashMap<String, ExerciseAccum>()

    fun acceptSessions(sessions: List<WorkoutSessionWithExercises>) {
        for (sessionWithExercises in sessions) {
            sessionCount++
            val summary = calculateWorkoutSummary(sessionWithExercises.exercises)
            totalSets += summary.totalSets
            totalVolumeKg += summary.totalVolumeKg

            for (exerciseWithSets in sessionWithExercises.exercises) {
                val ex = exerciseWithSets.exercise
                val exSummary = calculateExerciseSummary(exerciseWithSets.sets)
                val acc = exercises.getOrPut(ex.exerciseKey) {
                    ExerciseAccum(
                        exerciseKey = ex.exerciseKey,
                        fallbackName = ex.exerciseName
                    )
                }
                if (acc.fallbackName.isBlank() && ex.exerciseName.isNotBlank()) {
                    acc.fallbackName = ex.exerciseName
                }
                acc.sessionIds.add(sessionWithExercises.session.id)
                acc.setsCount += exSummary.setsCount
                acc.totalVolumeKg += exSummary.volumeKg
            }
        }
    }

    fun exerciseKeys(): List<String> = exercises.keys.toList()

    data class Result(
        val workoutSessionCount: Int,
        val workoutTotalSets: Int,
        val workoutTotalVolumeText: String,
        val topExercises: List<PdfExerciseVolumeRow>
    )

    fun build(catalogNamesByKey: Map<String, String>): Result {
        val sorted = exercises.values
            .map { acc ->
                val rawName = catalogNamesByKey[acc.exerciseKey]?.takeIf { it.isNotBlank() }
                    ?: acc.fallbackName.takeIf { it.isNotBlank() }
                val displayName = if (rawName != null) {
                    toDisplayExerciseName(rawName)
                } else {
                    acc.exerciseKey.substringAfter(':', acc.exerciseKey)
                }
                Triple(acc, displayName, acc.totalVolumeKg)
            }
            .sortedWith(
                compareByDescending<Triple<ExerciseAccum, String, Double>> { it.third }
                    .thenByDescending { it.first.setsCount }
                    .thenBy { it.second.lowercase() }
                    .thenBy { it.first.exerciseKey }
            )
            .take(TOP_EXERCISES_LIMIT)

        val rows = sorted.mapIndexed { index, (acc, displayName, volumeKg) ->
            PdfExerciseVolumeRow(
                rank = index + 1,
                exerciseName = displayName,
                sessionsCount = acc.sessionIds.size,
                setsCount = acc.setsCount,
                volumeKg = volumeKg,
                volumeText = PdfReportFormatter.formatVolumeKgAndDisplay(volumeKg, weightUnit)
            )
        }

        return Result(
            workoutSessionCount = sessionCount,
            workoutTotalSets = totalSets,
            workoutTotalVolumeText = PdfReportFormatter.formatVolumeKgAndDisplay(totalVolumeKg, weightUnit),
            topExercises = rows
        )
    }
}

object PdfReportBuilder {

    /**
     * F3 rule: 7-day muscle volume window ends at min(range.endEpochDay, today.toEpochDay()),
     * never in the future.
     */
    fun resolveClampedMuscleWindowEnd(range: ExportDateRange, today: LocalDate): Long {
        return minOf(range.endEpochDay, today.toEpochDay())
    }

    fun assembleSnapshot(
        range: ExportDateRange,
        nutrition: PdfNutritionAccumulator.Result,
        workouts: PdfWorkoutAccumulator.Result,
        profileSex: Sex,
        muscleVolumeSummary: WeeklyMuscleVolumeSummary
    ): PdfReportSnapshot {
        val figureGender = if (profileSex == Sex.FEMALE) FigureGender.FEMALE else FigureGender.MALE
        val regionRows = muscleVolumeSummary.regionVolumes.map { regionSummary ->
            PdfMuscleRegionRow(
                region = regionSummary.region,
                label = regionSummary.region.pdfLabel(),
                weightedSetsText = formatWeightedSets(regionSummary.weightedSets),
                band = regionSummary.band,
                bandLabel = regionSummary.band.pdfBandRangeLabel()
            )
        }

        return PdfReportSnapshot(
            range = range,
            loggedNutritionDays = nutrition.loggedNutritionDays,
            totalNutritionEntries = nutrition.totalNutritionEntries,
            orphanNutritionEntries = nutrition.orphanNutritionEntries,
            hasConfiguredMacroTargets = nutrition.hasConfiguredMacroTargets,
            macroRows = nutrition.macroRows,
            nutrientGroups = nutrition.nutrientGroups,
            hasSupplementsInRange = nutrition.hasSupplementsInRange,
            workoutSessionCount = workouts.workoutSessionCount,
            workoutTotalSets = workouts.workoutTotalSets,
            workoutTotalVolumeText = workouts.workoutTotalVolumeText,
            topExercises = workouts.topExercises,
            muscleWindow = muscleVolumeSummary.window,
            figureGender = figureGender,
            muscleVolumeSummary = muscleVolumeSummary,
            muscleRegionRows = regionRows
        )
    }
}
