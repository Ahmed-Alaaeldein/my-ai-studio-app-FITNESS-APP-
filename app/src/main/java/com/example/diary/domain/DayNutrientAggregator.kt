package com.example.diary.domain

import com.example.diary.data.DiaryEntryEntity
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.NutrientEntity
import java.util.Locale

data class DayMacrosSummary(
    val caloriesKcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double
)

fun aggregateDayMacros(
    entries: List<DiaryEntryEntity>,
    macroMap: Map<String, FoodMacros>
): DayMacrosSummary {
    var sumCalories = 0.0
    var sumProtein = 0.0
    var sumCarbs = 0.0
    var sumFat = 0.0

    for (entry in entries) {
        val macros = macroMap[entry.foodId]
        if (macros != null) {
            sumCalories += (macros.energyKcal * entry.grams / 100.0)
            sumProtein += (macros.proteinG * entry.grams / 100.0)
            sumCarbs += (macros.carbsG * entry.grams / 100.0)
            sumFat += (macros.fatG * entry.grams / 100.0)
        }
    }

    return DayMacrosSummary(
        caloriesKcal = sumCalories,
        proteinG = sumProtein,
        carbsG = sumCarbs,
        fatG = sumFat
    )
}

data class FoodNutrientContribution(
    val foodName: String,
    val loggedAmountDisplay: String,
    val contributionAmount: Double,
    val foodId: String = "",
    val servingAmount: Double = 0.0,
    val servingLabel: String = "",
    val grams: Double = 0.0
)

fun formatBreakdownGrams(grams: Double): String {
    return if (grams >= 100.0) {
        String.format(Locale.US, "%.0f", grams)
    } else {
        val formatted = String.format(Locale.US, "%.1f", grams)
        if (formatted.endsWith(".0")) {
            formatted.substringBefore(".0")
        } else {
            formatted
        }
    }
}

fun formatBreakdownPortion(
    quantity: Double,
    label: String,
    grams: Double,
    multiplierFormat: String,
    standardFormat: String
): String {
    val quantityStr = if (quantity % 1.0 == 0.0) {
        quantity.toInt().toString()
    } else {
        String.format(Locale.US, "%.4f", quantity).trimEnd('0').trimEnd('.')
    }
    val gramsStr = formatBreakdownGrams(grams)
    val startsWithDigit = label.trimStart().firstOrNull()?.isDigit() == true
    val pattern = if (startsWithDigit) multiplierFormat else standardFormat
    return String.format(Locale.US, pattern, quantityStr, label, gramsStr)
}

val SUPPLEMENT_UL_EXEMPT_KEYS = setOf("folate_ug")

enum class SupplementUlStatus {
    NOT_APPLICABLE,
    CUSTOM_MAX,
    NO_SUPPLEMENTS,
    FOLATE_EXEMPT,
    BELOW_UL,
    ABOVE_UL
}

data class SupplementUlResult(
    val status: SupplementUlStatus,
    val subtotal: Double,
    val ulAmount: Double?,
    val percentage: Double?,
    val isAboveUl: Boolean
)

fun evaluateSupplementUl(
    nutrientKey: String,
    supplementSubtotal: Double,
    ulAmount: Double?,
    ulScope: String?,
    isDefaultMax: Boolean
): SupplementUlResult {
    if (ulScope != "supplement_only" || ulAmount == null) {
        return SupplementUlResult(
            status = SupplementUlStatus.NOT_APPLICABLE,
            subtotal = supplementSubtotal,
            ulAmount = ulAmount,
            percentage = null,
            isAboveUl = false
        )
    }

    if (!isDefaultMax) {
        return SupplementUlResult(
            status = SupplementUlStatus.CUSTOM_MAX,
            subtotal = supplementSubtotal,
            ulAmount = ulAmount,
            percentage = null,
            isAboveUl = false
        )
    }

    if (supplementSubtotal <= 0.0) {
        return SupplementUlResult(
            status = SupplementUlStatus.NO_SUPPLEMENTS,
            subtotal = 0.0,
            ulAmount = ulAmount,
            percentage = null,
            isAboveUl = false
        )
    }

    if (nutrientKey in SUPPLEMENT_UL_EXEMPT_KEYS) {
        return SupplementUlResult(
            status = SupplementUlStatus.FOLATE_EXEMPT,
            subtotal = supplementSubtotal,
            ulAmount = ulAmount,
            percentage = null,
            isAboveUl = false
        )
    }

    val percentage = (supplementSubtotal / ulAmount) * 100.0
    val isAbove = supplementSubtotal > ulAmount

    return SupplementUlResult(
        status = if (isAbove) SupplementUlStatus.ABOVE_UL else SupplementUlStatus.BELOW_UL,
        subtotal = supplementSubtotal,
        ulAmount = ulAmount,
        percentage = percentage,
        isAboveUl = isAbove
    )
}

fun calculateSupplementSubtotal(
    contributions: List<FoodNutrientContribution>,
    supplementFoodIds: Set<String>
): Double {
    if (supplementFoodIds.isEmpty()) return 0.0
    return contributions
        .filter { it.foodId in supplementFoodIds }
        .sumOf { it.contributionAmount }
}

data class AggregatedNutrient(
    val nutrientKey: String,
    val name: String,
    val unit: String,
    val group: String,
    val displayOrder: Int,
    val totalAmount: Double,
    val reportingEntriesCount: Int,
    val totalAvailableEntriesCount: Int,
    val contributions: List<FoodNutrientContribution>,
    val noDataFoodNames: List<String>
)

data class DayCategoryNutrients(
    val group: String,
    val nutrients: List<AggregatedNutrient>
)

data class DayNutrientAggregateResult(
    val categories: List<DayCategoryNutrients>,
    val totalAvailableEntriesCount: Int,
    val orphanEntriesCount: Int
)

val CATEGORY_SORT_ORDER = listOf(
    "General",
    "Vitamins",
    "Minerals",
    "Carbohydrates",
    "Lipids",
    "Protein"
)

/**
 * Pure function aggregating day nutrients from logged entries and reference nutrient amounts.
 *
 * Rules:
 * - contribution = amount_per_100g * grams / 100.0
 * - total per nutrient = sum of contributions of entries that report that nutrient
 * - a nutrient appears in the list ONLY if at least one logged food reports it (non-null). Never list at 0 when no food reported it.
 * - coverage = reportingEntries of totalEntries (entries whose food still exists)
 * - entries whose food no longer exists in FoodDatabase are excluded from totals and counted as orphanEntriesCount
 * - per-entry contributions list (food name, amount shown as logged, contribution) kept for breakdown
 * - ordered by the six categories (General, Vitamins, Minerals, Carbohydrates, Lipids, Protein) then catalog display_order
 */
fun aggregateDayNutrients(
    entries: List<DiaryEntryEntity>,
    existingFoods: Map<String, FoodEntity>,
    amountsByFood: List<FoodNutrientAmount>,
    nutrients: List<NutrientEntity>
): DayNutrientAggregateResult {
    if (entries.isEmpty()) {
        return DayNutrientAggregateResult(
            categories = emptyList(),
            totalAvailableEntriesCount = 0,
            orphanEntriesCount = 0
        )
    }

    // Partition available vs orphan entries
    val availableEntries = ArrayList<DiaryEntryEntity>(entries.size)
    var orphanCount = 0
    for (entry in entries) {
        if (existingFoods.containsKey(entry.foodId)) {
            availableEntries.add(entry)
        } else {
            orphanCount++
        }
    }

    if (availableEntries.isEmpty()) {
        return DayNutrientAggregateResult(
            categories = emptyList(),
            totalAvailableEntriesCount = 0,
            orphanEntriesCount = orphanCount
        )
    }

    // Map: foodId -> (nutrientKey -> amountPer100g)
    val amountsMap = mutableMapOf<String, MutableMap<String, Double>>()
    for (amt in amountsByFood) {
        amountsMap.getOrPut(amt.foodId) { mutableMapOf() }[amt.nutrientKey] = amt.amountPer100g
    }

    val reportableNutrients = nutrients
        .sortedBy { it.displayOrder }

    val aggregatedNutrients = mutableListOf<AggregatedNutrient>()

    for (nutrient in reportableNutrients) {
        val reportingContributions = mutableListOf<FoodNutrientContribution>()
        val noDataFoods = mutableListOf<String>()

        for (entry in availableEntries) {
            val amountPer100g = amountsMap[entry.foodId]?.get(nutrient.key)
            val food = existingFoods[entry.foodId]
            val foodName = food?.description ?: entry.foodName

            if (amountPer100g != null) {
                val contribution = amountPer100g * entry.grams / 100.0
                val amountStr = if (entry.servingAmount % 1.0 == 0.0) {
                    entry.servingAmount.toInt().toString()
                } else {
                    String.format(Locale.US, "%.4f", entry.servingAmount).trimEnd('0').trimEnd('.')
                }
                val gramsStr = formatBreakdownGrams(entry.grams)
                val startsWithDigit = entry.servingLabel.trimStart().firstOrNull()?.isDigit() == true
                val loggedDisplay = if (startsWithDigit) {
                    "$amountStr \u00d7 ${entry.servingLabel} ($gramsStr g)"
                } else {
                    "$amountStr ${entry.servingLabel} ($gramsStr g)"
                }

                reportingContributions.add(
                    FoodNutrientContribution(
                        foodName = foodName,
                        loggedAmountDisplay = loggedDisplay,
                        contributionAmount = contribution,
                        foodId = entry.foodId,
                        servingAmount = entry.servingAmount,
                        servingLabel = entry.servingLabel,
                        grams = entry.grams
                    )
                )
            } else {
                noDataFoods.add(foodName)
            }
        }

        // Nutrient appears ONLY if at least one logged food reports it
        if (reportingContributions.isNotEmpty()) {
            val total = reportingContributions.sumOf { it.contributionAmount }
            aggregatedNutrients.add(
                AggregatedNutrient(
                    nutrientKey = nutrient.key,
                    name = nutrient.name,
                    unit = nutrient.unit,
                    group = nutrient.group,
                    displayOrder = nutrient.displayOrder,
                    totalAmount = total,
                    reportingEntriesCount = reportingContributions.size,
                    totalAvailableEntriesCount = availableEntries.size,
                    contributions = reportingContributions,
                    noDataFoodNames = noDataFoods.distinct()
                )
            )
        }
    }

    // Group into categories
    val categoryMap = aggregatedNutrients.groupBy { it.group }
    val resultCategories = mutableListOf<DayCategoryNutrients>()

    for (group in CATEGORY_SORT_ORDER) {
        val groupNutrients = categoryMap[group]
        if (!groupNutrients.isNullOrEmpty()) {
            resultCategories.add(
                DayCategoryNutrients(
                    group = group,
                    nutrients = groupNutrients.sortedBy { it.displayOrder }
                )
            )
        }
    }

    // Include any groups outside the standard 6 (e.g. custom or additional groups)
    val remainingGroups = categoryMap.keys - CATEGORY_SORT_ORDER.toSet()
    for (group in remainingGroups.sorted()) {
        val groupNutrients = categoryMap[group]
        if (!groupNutrients.isNullOrEmpty()) {
            resultCategories.add(
                DayCategoryNutrients(
                    group = group,
                    nutrients = groupNutrients.sortedBy { it.displayOrder }
                )
            )
        }
    }

    return DayNutrientAggregateResult(
        categories = resultCategories,
        totalAvailableEntriesCount = availableEntries.size,
        orphanEntriesCount = orphanCount
    )
}
