package com.example.settings.domain

import android.content.res.Resources
import com.example.R
import java.util.Locale
import kotlin.math.roundToInt

sealed interface ActivityFormulaModel {
    data class Multiplier(val factorText: String) : ActivityFormulaModel
    data class CustomFixed(val kcal: Int) : ActivityFormulaModel
    data object CustomPlaceholder : ActivityFormulaModel
}

data class ProfileEnergyBreakdownModel(
    val formula: BmrFormula,
    val sex: Sex,
    val ageYears: Int,
    val heightCm: Double,
    val weightKg: Double,
    val bodyFatPercent: Double?,
    val bmr: Double,
    val activityLevel: ActivityLevel,
    val customActivityKcal: Double?,
    val tdee: Double,
    val goal: WeightGoal,
    val goalAdjustmentKcal: Double,
    val dailyTargetKcal: Double
)

object ActivityLevelFormatter {

    fun multiplierText(level: ActivityLevel): String? {
        return when (level) {
            ActivityLevel.NO_ACTIVITY -> "1.0"
            ActivityLevel.SEDENTARY -> "1.2"
            ActivityLevel.LIGHTLY_ACTIVE -> "1.375"
            ActivityLevel.MODERATELY_ACTIVE -> "1.5"
            ActivityLevel.VERY_ACTIVE -> "1.9"
            ActivityLevel.CUSTOM -> null
        }
    }

    fun buildFormulaModel(
        level: ActivityLevel,
        customActivityKcal: Double?
    ): ActivityFormulaModel {
        val factor = multiplierText(level)
        if (factor != null) {
            return ActivityFormulaModel.Multiplier(factor)
        }
        return if (customActivityKcal != null) {
            ActivityFormulaModel.CustomFixed(customActivityKcal.roundToInt())
        } else {
            ActivityFormulaModel.CustomPlaceholder
        }
    }

    fun computeDailyKcal(
        level: ActivityLevel,
        bmr: Double?,
        customActivityKcal: Double?
    ): Int? {
        if (bmr == null) return null
        val multiplier = getActivityMultiplier(level)
        return when {
            multiplier != null -> (bmr * multiplier).roundToInt()
            level == ActivityLevel.CUSTOM && customActivityKcal != null -> (bmr + customActivityKcal).roundToInt()
            else -> null
        }
    }

    fun formatFormula(
        level: ActivityLevel,
        customActivityKcal: Double?,
        formatMultiplier: (String) -> String,
        formatCustomPlus: (Int) -> String,
        customPlaceholderText: String
    ): String {
        return when (val model = buildFormulaModel(level, customActivityKcal)) {
            is ActivityFormulaModel.Multiplier -> formatMultiplier(model.factorText)
            is ActivityFormulaModel.CustomFixed -> formatCustomPlus(model.kcal)
            ActivityFormulaModel.CustomPlaceholder -> customPlaceholderText
        }
    }

    fun formatFormula(
        resources: Resources,
        level: ActivityLevel,
        customActivityKcal: Double?
    ): String = formatFormula(
        level = level,
        customActivityKcal = customActivityKcal,
        formatMultiplier = { resources.getString(R.string.format_total_bmr_multiplier, it) },
        formatCustomPlus = { resources.getString(R.string.format_total_bmr_plus, it) },
        customPlaceholderText = resources.getString(R.string.format_total_bmr_plus_custom)
    )

    fun formatDailyKcal(
        level: ActivityLevel,
        bmr: Double?,
        customActivityKcal: Double?,
        formatKcalPerDay: (Int) -> String
    ): String? {
        val kcal = computeDailyKcal(level, bmr, customActivityKcal) ?: return null
        return formatKcalPerDay(kcal)
    }

    fun formatDailyKcal(
        resources: Resources,
        level: ActivityLevel,
        bmr: Double?,
        customActivityKcal: Double?
    ): String? = formatDailyKcal(
        level = level,
        bmr = bmr,
        customActivityKcal = customActivityKcal,
        formatKcalPerDay = { resources.getString(R.string.format_kcal_per_day, it) }
    )

    fun formatBreakdown(
        resources: Resources,
        model: ProfileEnergyBreakdownModel
    ): String {
        val lines = mutableListOf<String>()
        when (model.formula) {
            BmrFormula.MIFFLIN_ST_JEOR -> {
                val sexOffset = if (model.sex == Sex.MALE) "+ 5" else "- 161"
                val wStr = String.format(Locale.US, "%.1f", model.weightKg)
                val hStr = String.format(Locale.US, "%.1f", model.heightCm)
                val bmrStr = String.format(Locale.US, "%.0f", model.bmr)
                lines += resources.getString(
                    R.string.breakdown_bmr_mifflin,
                    wStr,
                    hStr,
                    model.ageYears,
                    sexOffset,
                    bmrStr
                )
            }
            BmrFormula.KATCH_MCARDLE -> {
                val bf = model.bodyFatPercent ?: 0.0
                val bfStr = String.format(Locale.US, "%.1f", bf)
                val lbmStr = String.format(Locale.US, "%.1f", model.weightKg * (1.0 - bf / 100.0))
                val bmrStr = String.format(Locale.US, "%.0f", model.bmr)
                lines += resources.getString(
                    R.string.breakdown_lbm_katch,
                    model.weightKg.toString(),
                    bfStr,
                    lbmStr
                )
                lines += resources.getString(
                    R.string.breakdown_bmr_katch,
                    lbmStr,
                    bmrStr
                )
            }
        }
        if (model.activityLevel == ActivityLevel.CUSTOM) {
            lines += resources.getString(
                R.string.breakdown_total_custom,
                model.customActivityKcal?.toInt() ?: 0,
                model.tdee.roundToInt()
            )
        } else {
            val multiplier = getActivityMultiplier(model.activityLevel) ?: 1.2
            lines += resources.getString(
                R.string.breakdown_total_multiplier,
                multiplier.toString(),
                model.tdee.roundToInt()
            )
        }
        lines += when (model.goal) {
            WeightGoal.MAINTAIN -> resources.getString(R.string.breakdown_goal_maintain)
            WeightGoal.GAIN -> resources.getString(
                R.string.breakdown_goal_gain,
                model.goalAdjustmentKcal.roundToInt()
            )
            WeightGoal.LOSE -> resources.getString(
                R.string.breakdown_goal_lose,
                model.goalAdjustmentKcal.roundToInt()
            )
        }
        lines += resources.getString(
            R.string.breakdown_daily_target,
            model.dailyTargetKcal.roundToInt()
        )
        return lines.joinToString("\n")
    }
}
