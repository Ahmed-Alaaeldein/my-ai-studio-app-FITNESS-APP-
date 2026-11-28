package com.example.targets.domain

import com.example.settings.domain.Sex

const val DEFAULT_PROTEIN_RDA_ADULT = 0.8
const val DEFAULT_PROTEIN_RDA_TEEN = 0.85
const val DEFAULT_FAT_PERCENT = 30.0
const val FALLBACK_PROTEIN_PERCENT = 15.0
const val MIN_CARBOHYDRATE_RDA_GRAMS = 130.0

const val CALORIES_PER_GRAM_PROTEIN = 4.0
const val CALORIES_PER_GRAM_CARBS = 4.0
const val CALORIES_PER_GRAM_FAT = 9.0

fun ageToBand(ageYears: Int): String {
    return when {
        ageYears <= 18 -> "14-18"
        ageYears in 19..30 -> "19-30"
        ageYears in 31..50 -> "31-50"
        ageYears in 51..70 -> "51-70"
        else -> "70+"
    }
}

fun calculateNutrientDefault(
    key: String,
    referenceData: ReferenceValuesData,
    sex: Sex?,
    ageYears: Int?,
    weightKg: Double?
): NutrientDefaultResult? {
    val metCysVal = referenceData.aminoAcidPairsMgPerKg["methionine_g+cystine_g"]?.toInt() ?: 19
    val pheTyrVal = referenceData.aminoAcidPairsMgPerKg["phenylalanine_g+tyrosine_g"]?.toInt() ?: 33

    if (sex == null || ageYears == null) {
        // Pair amino acids check
        if (key == "methionine_g" || key == "cystine_g") {
            return NutrientDefaultResult(
                defaultTarget = null,
                defaultMax = null,
                targetType = null,
                maxName = null,
                ulScope = null,
                band = null,
                note = "Combined RDA (Methionine + Cystine): $metCysVal mg/kg (no single RDA for either alone)."
            )
        }
        if (key == "phenylalanine_g" || key == "tyrosine_g") {
            return NutrientDefaultResult(
                defaultTarget = null,
                defaultMax = null,
                targetType = null,
                maxName = null,
                ulScope = null,
                band = null,
                note = "Combined RDA (Phenylalanine + Tyrosine): $pheTyrVal mg/kg (no single RDA for either alone)."
            )
        }
        val ref = referenceData.nutrients[key]
        return ref?.let {
            NutrientDefaultResult(
                defaultTarget = null,
                defaultMax = null,
                targetType = if (it.type != "none") it.type else null,
                maxName = it.ulName,
                ulScope = it.ulScope,
                band = null,
                note = it.note
            )
        }
    }

    val band = ageToBand(ageYears)

    // Pair amino acids
    if (key == "methionine_g" || key == "cystine_g") {
        return NutrientDefaultResult(
            defaultTarget = null,
            defaultMax = null,
            targetType = null,
            maxName = null,
            ulScope = null,
            band = band,
            note = "Combined RDA (Methionine + Cystine): $metCysVal mg/kg (no single RDA for either alone)."
        )
    }
    if (key == "phenylalanine_g" || key == "tyrosine_g") {
        return NutrientDefaultResult(
            defaultTarget = null,
            defaultMax = null,
            targetType = null,
            maxName = null,
            ulScope = null,
            band = band,
            note = "Combined RDA (Phenylalanine + Tyrosine): $pheTyrVal mg/kg (no single RDA for either alone)."
        )
    }

    // Single amino acids in aminoAcidRdaMgPerKg
    val aminoAcidMgPerKg = referenceData.aminoAcidRdaMgPerKg[key]
    if (aminoAcidMgPerKg != null) {
        val targetG = if (weightKg != null) {
            (aminoAcidMgPerKg * weightKg) / 1000.0
        } else {
            null
        }
        return NutrientDefaultResult(
            defaultTarget = targetG,
            defaultMax = null,
            targetType = "RDA",
            maxName = null,
            ulScope = null,
            band = band,
            note = "RDA: ${aminoAcidMgPerKg.toInt()} mg/kg/day"
        )
    }

    val ref = referenceData.nutrients[key] ?: return null
    val targetMap = if (sex == Sex.MALE) ref.maleValues else ref.femaleValues
    val ulMap = if (sex == Sex.MALE) ref.maleUl else ref.femaleUl

    val defaultTarget = targetMap[band]
    val defaultMax = ulMap?.get(band)

    return NutrientDefaultResult(
        defaultTarget = defaultTarget,
        defaultMax = defaultMax,
        targetType = if (ref.type != "none") ref.type else null,
        maxName = ref.ulName,
        ulScope = ref.ulScope,
        band = band,
        note = ref.note
    )
}

fun calculateMacroTargets(
    calorieTarget: Double,
    sex: Sex?,
    ageYears: Int?,
    weightKg: Double?,
    macroSettings: MacroTargetSettings,
    referenceData: ReferenceValuesData? = null
): MacroCalculationResult {
    val band = ageYears?.let { ageToBand(it) } ?: "adult"
    val isTeen = band == "14-18"

    val proteinGrams: Double
    val proteinPercent: Double
    val carbsGrams: Double
    val carbsPercent: Double
    val fatGrams: Double
    val fatPercent: Double
    val totalCalories: Double

    val proteinRdaPerKg = referenceData?.macro?.proteinRdaGPerKg?.get(band)
        ?: if (isTeen) DEFAULT_PROTEIN_RDA_TEEN else DEFAULT_PROTEIN_RDA_ADULT

    if (macroSettings.mode == MacroMode.PERCENT) {
        if (macroSettings.proteinCustom && macroSettings.proteinValue != null) {
            if (macroSettings.proteinUnitIsGrams) {
                proteinGrams = macroSettings.proteinValue
                proteinPercent = if (calorieTarget > 0) (proteinGrams * CALORIES_PER_GRAM_PROTEIN / calorieTarget) * 100.0 else 0.0
            } else {
                proteinPercent = macroSettings.proteinValue
                proteinGrams = (proteinPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_PROTEIN
            }
        } else {
            if (weightKg != null) {
                proteinGrams = proteinRdaPerKg * weightKg
                proteinPercent = if (calorieTarget > 0) (proteinGrams * CALORIES_PER_GRAM_PROTEIN / calorieTarget) * 100.0 else 0.0
            } else {
                proteinPercent = FALLBACK_PROTEIN_PERCENT
                proteinGrams = (proteinPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_PROTEIN
            }
        }

        fatPercent = macroSettings.fatPercent
        fatGrams = (fatPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_FAT

        carbsPercent = 100.0 - proteinPercent - fatPercent
        val remainingKcal = calorieTarget - (proteinGrams * CALORIES_PER_GRAM_PROTEIN) - (fatGrams * CALORIES_PER_GRAM_FAT)
        carbsGrams = remainingKcal / CALORIES_PER_GRAM_CARBS
        totalCalories = calorieTarget
    } else {
        proteinGrams = macroSettings.gramsModeValues.proteinG
        carbsGrams = macroSettings.gramsModeValues.carbsG
        fatGrams = macroSettings.gramsModeValues.fatG
        totalCalories = (proteinGrams * CALORIES_PER_GRAM_PROTEIN) +
                (carbsGrams * CALORIES_PER_GRAM_CARBS) +
                (fatGrams * CALORIES_PER_GRAM_FAT)

        proteinPercent = if (totalCalories > 0) (proteinGrams * CALORIES_PER_GRAM_PROTEIN / totalCalories) * 100.0 else 0.0
        carbsPercent = if (totalCalories > 0) (carbsGrams * CALORIES_PER_GRAM_CARBS / totalCalories) * 100.0 else 0.0
        fatPercent = if (totalCalories > 0) (fatGrams * CALORIES_PER_GRAM_FAT / totalCalories) * 100.0 else 0.0
    }

    // AMDR ranges from referenceData if present
    val amdrMap = if (isTeen) referenceData?.macro?.amdr1418 else referenceData?.macro?.amdrAdult
    val pRange = amdrMap?.get("protein") ?: listOf(10.0, if (isTeen) 30.0 else 35.0)
    val proteinMin = pRange[0]
    val proteinMax = pRange[1]

    val fRange = amdrMap?.get("fat") ?: listOf(if (isTeen) 25.0 else 20.0, 35.0)
    val fatMin = fRange[0]
    val fatMax = fRange[1]

    val cRange = amdrMap?.get("carbs") ?: listOf(45.0, 65.0)
    val carbsMin = cRange[0]
    val carbsMax = cRange[1]

    val carbsRdaGrams = referenceData?.nutrients?.get("carbs_g")?.let { c ->
        (if (sex == Sex.MALE) c.maleValues else c.femaleValues)[band]
    } ?: MIN_CARBOHYDRATE_RDA_GRAMS

    val warnings = mutableListOf<AmdrWarning>()

    if (proteinPercent < proteinMin) {
        warnings.add(AmdrWarning(MacroType.PROTEIN, isBelow = true, minPercent = proteinMin, maxPercent = proteinMax, currentPercent = proteinPercent))
    } else if (proteinPercent > proteinMax) {
        warnings.add(AmdrWarning(MacroType.PROTEIN, isBelow = false, minPercent = proteinMin, maxPercent = proteinMax, currentPercent = proteinPercent))
    }

    if (fatPercent < fatMin) {
        warnings.add(AmdrWarning(MacroType.FAT, isBelow = true, minPercent = fatMin, maxPercent = fatMax, currentPercent = fatPercent))
    } else if (fatPercent > fatMax) {
        warnings.add(AmdrWarning(MacroType.FAT, isBelow = false, minPercent = fatMin, maxPercent = fatMax, currentPercent = fatPercent))
    }

    if (carbsPercent < carbsMin) {
        warnings.add(AmdrWarning(MacroType.CARBS, isBelow = true, minPercent = carbsMin, maxPercent = carbsMax, currentPercent = carbsPercent))
    } else if (carbsPercent > carbsMax) {
        warnings.add(AmdrWarning(MacroType.CARBS, isBelow = false, minPercent = carbsMin, maxPercent = carbsMax, currentPercent = carbsPercent))
    }

    val isCarbsBelowRda = carbsGrams < carbsRdaGrams

    return MacroCalculationResult(
        proteinGrams = proteinGrams,
        proteinPercent = proteinPercent,
        carbsGrams = carbsGrams,
        carbsPercent = carbsPercent,
        fatGrams = fatGrams,
        fatPercent = fatPercent,
        totalCalories = totalCalories,
        targetCalories = calorieTarget,
        isProteinCustom = macroSettings.proteinCustom,
        amdrWarnings = warnings,
        isCarbsBelowRda = isCarbsBelowRda,
        carbsRdaGrams = carbsRdaGrams
    )
}

fun convertPercentToGrams(
    calorieTarget: Double,
    proteinPercent: Double,
    fatPercent: Double
): GramsMacros {
    val carbsPercent = 100.0 - proteinPercent - fatPercent
    val proteinG = (proteinPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_PROTEIN
    val fatG = (fatPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_FAT
    val carbsG = (carbsPercent / 100.0 * calorieTarget) / CALORIES_PER_GRAM_CARBS
    return GramsMacros(proteinG = proteinG, carbsG = carbsG, fatG = fatG)
}

fun convertGramsToPercent(
    calorieTarget: Double,
    grams: GramsMacros
): Pair<Double, Double> {
    val proteinPercent = if (calorieTarget > 0) (grams.proteinG * CALORIES_PER_GRAM_PROTEIN / calorieTarget) * 100.0 else 0.0
    val fatPercent = if (calorieTarget > 0) (grams.fatG * CALORIES_PER_GRAM_FAT / calorieTarget) * 100.0 else 0.0
    return Pair(proteinPercent, fatPercent)
}

/**
 * Pure evaluation function for nutrient totals against target and upper limit.
 *
 * Rules:
 * - percent: if target exists and is positive: (total / target) * 100.0, else null
 * - isMinimum: true if partialCoverage is true (some logged foods do not report this nutrient)
 * - status:
 *   - If max != null and not maxIsSupplementOnly and total > max: OVER_MAX
 *   - Else if target != null: if total >= target then MET else BELOW_TARGET
 *   - Else: NO_TARGET
 */
fun evaluateNutrient(
    total: Double,
    target: Double?,
    max: Double?,
    maxIsSupplementOnly: Boolean,
    partialCoverage: Boolean
): NutrientEvaluation {
    val percent = if (target != null && target > 0) {
        (total / target) * 100.0
    } else {
        null
    }

    val isOverMax = max != null && !maxIsSupplementOnly && total > max

    val status = when {
        isOverMax -> NutrientStatus.OVER_MAX
        target != null -> if (total >= target) NutrientStatus.MET else NutrientStatus.BELOW_TARGET
        else -> NutrientStatus.NO_TARGET
    }

    return NutrientEvaluation(
        status = status,
        percent = percent,
        isMinimum = partialCoverage
    )
}

data class ResolvedNutrientTarget(
    val target: Double?,
    val max: Double?,
    val ulName: String?,
    val ulScope: String?,
    val isDefaultMax: Boolean,
    val isCdrr: Boolean
)

/**
 * Shared helper resolving the effective target and upper limit for any nutrient key,
 * handling calorie and macro gram calculations, custom overrides, and reference defaults.
 */
fun resolveEffectiveNutrientTarget(
    key: String,
    storedTargets: TargetStorageData,
    referenceData: ReferenceValuesData?,
    sex: Sex?,
    ageYears: Int?,
    weightKg: Double?,
    effectiveCalorieTarget: Double,
    macroResult: MacroCalculationResult
): ResolvedNutrientTarget {
    val setting = storedTargets.nutrients[key] ?: NutrientTargetSetting(key = key)

    val isEnergy = key == "energy_kcal"
    val isProtein = key == "protein_g"
    val isCarbs = key == "carbs_g"
    val isFat = key == "fat_g"
    val isMacroOrEnergy = isEnergy || isProtein || isCarbs || isFat

    val defaultInfo = if (!isMacroOrEnergy && referenceData != null) {
        calculateNutrientDefault(
            key = key,
            referenceData = referenceData,
            sex = sex,
            ageYears = ageYears,
            weightKg = weightKg
        )
    } else null

    val target = when {
        isEnergy -> effectiveCalorieTarget
        isProtein -> macroResult.proteinGrams
        isCarbs -> macroResult.carbsGrams
        isFat -> macroResult.fatGrams
        setting.targetCustom && setting.target != null -> setting.target
        else -> defaultInfo?.defaultTarget
    }

    val isMaxCustom = setting.maxCustom && setting.max != null
    val max = if (isMaxCustom) {
        setting.max
    } else if (!isMacroOrEnergy) {
        defaultInfo?.defaultMax
    } else {
        null
    }

    val isDefaultMax = !isMaxCustom && max != null
    val ulScope = if (!isMacroOrEnergy) defaultInfo?.ulScope else null
    val ulName = if (!isMacroOrEnergy) defaultInfo?.maxName else null
    val isCdrr = ulName == "CDRR"

    return ResolvedNutrientTarget(
        target = target,
        max = max,
        ulName = ulName,
        ulScope = ulScope,
        isDefaultMax = isDefaultMax,
        isCdrr = isCdrr
    )
}

