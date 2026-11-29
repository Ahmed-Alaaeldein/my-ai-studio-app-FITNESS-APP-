package com.example.weight.domain

import com.example.settings.data.AppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.domain.calculateDailyTarget
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ProfileTargetMode {
    DERIVED,
    CUSTOM,
    NONE
}

data class ProfileWeightPrompt(
    val newWeightKg: Double,
    val isInitialSave: Boolean,
    val targetMode: ProfileTargetMode,
    val storedTargetKcal: Int?,
    val calculatedNewTargetKcal: Int?,
    val showKcalLine: Boolean,
    val shouldWriteCalorieTargetOnConfirm: Boolean
)

object WeightProfileLinkHelper {
    const val WEIGHT_DIFF_THRESHOLD_KG = 0.5

    /**
     * Classifies the active calorie target and builds a profile-link confirmation prompt
     * if [savedEpochDay] is the latest logged date and the weight differs from the profile weight
     * by >= 0.5 kg (or profile weight is unset).
     */
    fun evaluatePrompt(
        savedWeightKg: Double,
        savedEpochDay: Long,
        latestEpochDay: Long?,
        profileSettings: ProfileSettings,
        storedCalorieTargetKcal: Double?
    ): ProfileWeightPrompt? {
        if (latestEpochDay != null && savedEpochDay < latestEpochDay) {
            return null
        }

        val currentProfileWeightKg = profileSettings.weightKg
        if (currentProfileWeightKg != null && abs(savedWeightKg - currentProfileWeightKg) < WEIGHT_DIFF_THRESHOLD_KG) {
            return null
        }

        val stored = storedCalorieTargetKcal
        val calcOld = calculateDailyTarget(profileSettings.toProfileData())?.dailyTargetKcal?.roundToInt()
        val calcNew = calculateDailyTarget(profileSettings.copy(weightKg = savedWeightKg).toProfileData())
            ?.dailyTargetKcal?.roundToInt()

        val targetMode = when {
            stored == null -> ProfileTargetMode.NONE
            calcOld != null && stored.roundToInt() == calcOld && abs(stored - calcOld.toDouble()) < 0.01 ->
                ProfileTargetMode.DERIVED
            else -> ProfileTargetMode.CUSTOM
        }

        return if (currentProfileWeightKg == null) {
            val showKcal = stored == null && calcNew != null
            ProfileWeightPrompt(
                newWeightKg = savedWeightKg,
                isInitialSave = true,
                targetMode = targetMode,
                storedTargetKcal = stored?.roundToInt(),
                calculatedNewTargetKcal = calcNew,
                showKcalLine = showKcal,
                shouldWriteCalorieTargetOnConfirm = false
            )
        } else {
            val showKcal = targetMode == ProfileTargetMode.DERIVED && calcNew != null
            val writeTarget = targetMode == ProfileTargetMode.DERIVED && calcNew != null
            ProfileWeightPrompt(
                newWeightKg = savedWeightKg,
                isInitialSave = false,
                targetMode = targetMode,
                storedTargetKcal = stored?.roundToInt(),
                calculatedNewTargetKcal = calcNew,
                showKcalLine = showKcal,
                shouldWriteCalorieTargetOnConfirm = writeTarget
            )
        }
    }

    /**
     * Applies the user-confirmed profile weight update according to W4 rules:
     * - DERIVED: updates profileSettings.weightKg, sets profileSaved(true) if false, and updates calorieTargetKcal.
     * - CUSTOM / NONE / initial-save: updates only profileSettings.weightKg; leaves calorieTargetKcal untouched.
     */
    fun applyConfirmedUpdate(
        prompt: ProfileWeightPrompt,
        appSettings: AppSettings
    ) {
        val current = appSettings.profileSettings.value
        appSettings.updateProfileSettings(current.copy(weightKg = prompt.newWeightKg))
        if (prompt.shouldWriteCalorieTargetOnConfirm && prompt.calculatedNewTargetKcal != null) {
            if (!appSettings.profileSaved.value) {
                appSettings.setProfileSaved(true)
            }
            appSettings.setCalorieTargetKcal(prompt.calculatedNewTargetKcal.toDouble())
        }
    }
}
