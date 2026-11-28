package com.example.settings.domain

enum class Sex {
    MALE,
    FEMALE
}

enum class BmrFormula {
    MIFFLIN_ST_JEOR,
    KATCH_MCARDLE
}

enum class ActivityLevel {
    NO_ACTIVITY,
    SEDENTARY,
    LIGHTLY_ACTIVE,
    MODERATELY_ACTIVE,
    VERY_ACTIVE,
    CUSTOM
}

enum class WeightGoal {
    MAINTAIN,
    GAIN,
    LOSE
}

enum class WeightUnit {
    KG,
    LB
}

enum class HeightUnit {
    CM,
    FT_IN
}

object EnergyValidationConstants {
    const val AGE_MIN = 18
    const val AGE_MAX = 100
    const val HEIGHT_CM_MIN = 120.0
    const val HEIGHT_CM_MAX = 230.0
    const val WEIGHT_KG_MIN = 30.0
    const val WEIGHT_KG_MAX = 300.0
    const val BODY_FAT_MIN = 3.0
    const val BODY_FAT_MAX = 60.0
    const val CUSTOM_ACTIVITY_MIN = 0.0
    const val CUSTOM_ACTIVITY_MAX = 5000.0
    const val KCAL_PER_KG_FAT = 7700.0
    const val DAYS_PER_WEEK = 7.0
    val GOAL_RATES_KG_PER_WEEK = listOf(0.125, 0.25, 0.375, 0.5, 0.625, 0.75, 0.875, 1.0)
}

data class ProfileData(
    val sex: Sex = Sex.MALE,
    val ageYears: Int? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val bmrFormula: BmrFormula = BmrFormula.MIFFLIN_ST_JEOR,
    val activityLevel: ActivityLevel = ActivityLevel.SEDENTARY,
    val customActivityKcal: Double? = null,
    val goal: WeightGoal = WeightGoal.MAINTAIN,
    val goalRateKgPerWeek: Double = 0.5
)

data class EnergyResult(
    val bmr: Double,
    val activityKcal: Double,
    val tdee: Double,
    val multiplier: Double,
    // Filled later by Health Connect sync; when a tracker is synced, the user should choose No Activity to avoid double counting.
    val trackerSyncedCalories: Double = 0.0
)

data class DailyTargetResult(
    val bmr: Double,
    val tdee: Double,
    val goalAdjustmentKcal: Double,
    val dailyTargetKcal: Double,
    val isBelowBmr: Boolean
)

object UnitConverters {
    private const val LB_PER_KG = 2.20462262185
    private const val CM_PER_INCH = 2.54

    fun kgToLb(kg: Double): Double = kg * LB_PER_KG

    fun lbToKg(lb: Double): Double = lb / LB_PER_KG

    fun cmToInches(cm: Double): Double = cm / CM_PER_INCH

    fun inchesToCm(inches: Double): Double = inches * CM_PER_INCH

    fun cmToFtIn(cm: Double): Pair<Int, Double> {
        val totalInches = cmToInches(cm)
        val feet = (totalInches / 12.0).toInt()
        val inches = totalInches - (feet * 12.0)
        return Pair(feet, inches)
    }

    fun ftInToCm(feet: Int, inches: Double): Double {
        val totalInches = (feet * 12.0) + inches
        return inchesToCm(totalInches)
    }
}

/**
 * Pure function computing BMR (Basal Metabolic Rate).
 *
 * Formulas:
 * - Mifflin-St Jeor:
 *   Male: (10 x weightKg) + (6.25 x heightCm) - (5 x ageYears) + 5
 *   Female: (10 x weightKg) + (6.25 x heightCm) - (5 x ageYears) - 161
 *
 * - Katch-McArdle:
 *   Selectable ONLY when a valid bodyFatPercent (3..60) is provided; sex is not used.
 *   LBM = weightKg x (1 - bodyFatPercent / 100)
 *   BMR = 370 + (21.6 x LBM)
 *
 * Validation:
 * - age: 18..100
 * - height: 120..230 cm
 * - weight: 30..300 kg
 * - bodyFat: 3..60% (required if Katch-McArdle, optional for Mifflin)
 */
fun calculateBmr(
    formula: BmrFormula,
    sex: Sex,
    weightKg: Double,
    heightCm: Double,
    ageYears: Int,
    bodyFatPercent: Double? = null
): Double? {
    if (ageYears < EnergyValidationConstants.AGE_MIN || ageYears > EnergyValidationConstants.AGE_MAX) {
        return null
    }
    if (heightCm < EnergyValidationConstants.HEIGHT_CM_MIN || heightCm > EnergyValidationConstants.HEIGHT_CM_MAX) {
        return null
    }
    if (weightKg < EnergyValidationConstants.WEIGHT_KG_MIN || weightKg > EnergyValidationConstants.WEIGHT_KG_MAX) {
        return null
    }

    return when (formula) {
        BmrFormula.MIFFLIN_ST_JEOR -> {
            val base = (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * ageYears)
            if (sex == Sex.MALE) base + 5.0 else base - 161.0
        }
        BmrFormula.KATCH_MCARDLE -> {
            if (bodyFatPercent == null ||
                bodyFatPercent < EnergyValidationConstants.BODY_FAT_MIN ||
                bodyFatPercent > EnergyValidationConstants.BODY_FAT_MAX
            ) {
                return null
            }
            val lbm = weightKg * (1.0 - (bodyFatPercent / 100.0))
            370.0 + (21.6 * lbm)
        }
    }
}

/**
 * Pure function retrieving the activity multiplier for a given activity level.
 *
 * Multipliers (Cronometer-style):
 * - NO_ACTIVITY: 1.0 (Total = BMR x 1.0)
 * - SEDENTARY: 1.2 (Total = BMR x 1.2)
 * - LIGHTLY_ACTIVE: 1.375 (Total = BMR x 1.375)
 * - MODERATELY_ACTIVE: 1.5 (Total = BMR x 1.5)
 * - VERY_ACTIVE: 1.9 (Total = BMR x 1.9)
 * - CUSTOM: null (Total = BMR + typed number)
 */
fun getActivityMultiplier(level: ActivityLevel): Double? {
    return when (level) {
        ActivityLevel.NO_ACTIVITY -> 1.0
        ActivityLevel.SEDENTARY -> 1.2
        ActivityLevel.LIGHTLY_ACTIVE -> 1.375
        ActivityLevel.MODERATELY_ACTIVE -> 1.5
        ActivityLevel.VERY_ACTIVE -> 1.9
        ActivityLevel.CUSTOM -> null
    }
}

/**
 * Pure function calculating BMR, activity energy, and Total Daily Energy Expenditure (TDEE).
 * Total daily energy = BMR x multiplier (or BMR + custom) + trackerSyncedCalories.
 */
fun calculateEnergy(profile: ProfileData, trackerSyncedCalories: Double = 0.0): EnergyResult? {
    val age = profile.ageYears ?: return null
    val height = profile.heightCm ?: return null
    val weight = profile.weightKg ?: return null

    val bmr = calculateBmr(
        formula = profile.bmrFormula,
        sex = profile.sex,
        weightKg = weight,
        heightCm = height,
        ageYears = age,
        bodyFatPercent = profile.bodyFatPercent
    ) ?: return null

    return if (profile.activityLevel == ActivityLevel.CUSTOM) {
        val customKcal = profile.customActivityKcal ?: return null
        if (customKcal < EnergyValidationConstants.CUSTOM_ACTIVITY_MIN || customKcal > EnergyValidationConstants.CUSTOM_ACTIVITY_MAX) {
            return null
        }
        val tdee = bmr + customKcal + trackerSyncedCalories
        val effectiveMultiplier = if (bmr > 0.0) (bmr + customKcal) / bmr else 1.0
        EnergyResult(
            bmr = bmr,
            activityKcal = customKcal,
            tdee = tdee,
            multiplier = effectiveMultiplier,
            trackerSyncedCalories = trackerSyncedCalories
        )
    } else {
        val multiplier = getActivityMultiplier(profile.activityLevel) ?: return null
        val tdee = (bmr * multiplier) + trackerSyncedCalories
        val activityKcal = (bmr * multiplier) - bmr
        EnergyResult(
            bmr = bmr,
            activityKcal = activityKcal,
            tdee = tdee,
            multiplier = multiplier,
            trackerSyncedCalories = trackerSyncedCalories
        )
    }
}

/**
 * Pure function calculating daily calorie target based on goal and rate per week.
 *
 * Daily adjustment = rateKgPerWeek x 7700 / 7 = rateKgPerWeek x 1100 kcal
 * - MAINTAIN: Target = TDEE
 * - GAIN: Target = TDEE + adjustment
 * - LOSE: Target = TDEE - adjustment
 *
 * Safety:
 * - isBelowBmr is true when goal == LOSE and dailyTargetKcal < bmr.
 */
fun calculateDailyTarget(
    profile: ProfileData,
    goal: WeightGoal = profile.goal,
    rateKgPerWeek: Double = profile.goalRateKgPerWeek,
    trackerSyncedCalories: Double = 0.0
): DailyTargetResult? {
    val energy = calculateEnergy(profile, trackerSyncedCalories) ?: return null
    val bmr = energy.bmr
    val tdee = energy.tdee

    val adjustment = when (goal) {
        WeightGoal.MAINTAIN -> 0.0
        WeightGoal.GAIN -> rateKgPerWeek * (EnergyValidationConstants.KCAL_PER_KG_FAT / EnergyValidationConstants.DAYS_PER_WEEK)
        WeightGoal.LOSE -> -1.0 * rateKgPerWeek * (EnergyValidationConstants.KCAL_PER_KG_FAT / EnergyValidationConstants.DAYS_PER_WEEK)
    }

    val dailyTarget = tdee + adjustment
    val isBelowBmr = goal == WeightGoal.LOSE && dailyTarget < bmr

    return DailyTargetResult(
        bmr = bmr,
        tdee = tdee,
        goalAdjustmentKcal = adjustment,
        dailyTargetKcal = dailyTarget,
        isBelowBmr = isBelowBmr
    )
}

/**
 * Pure function deciding whether the upgrade migration prompt should be shown.
 *
 * Rules:
 * - Shows ONLY IF:
 *   1) migrationAlreadyDone is false
 *   2) profileSaved is true
 *   3) savedCalorieTarget is not null
 *   4) freshCalculatedTarget is not null and round(freshCalculatedTarget) differs from
 *      round(savedCalorieTarget) by at least 1 kcal.
 */
fun shouldShowEnergyMigrationPrompt(
    migrationAlreadyDone: Boolean,
    profileSaved: Boolean,
    savedCalorieTarget: Double?,
    freshCalculatedTarget: Double?
): Boolean {
    if (migrationAlreadyDone || !profileSaved || savedCalorieTarget == null || freshCalculatedTarget == null) {
        return false
    }
    val savedRounded = kotlin.math.round(savedCalorieTarget).toLong()
    val freshRounded = kotlin.math.round(freshCalculatedTarget).toLong()
    return kotlin.math.abs(savedRounded - freshRounded) >= 1L
}
