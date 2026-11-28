package com.example.settings.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.settings.data.AppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.domain.ActivityLevel
import com.example.settings.domain.BmrFormula
import com.example.settings.domain.EnergyValidationConstants
import com.example.settings.domain.HeightUnit
import com.example.settings.domain.ProfileData
import com.example.settings.domain.ProfileEnergyBreakdownModel
import com.example.settings.domain.Sex
import com.example.settings.domain.UnitConverters
import com.example.settings.domain.WeightGoal
import com.example.settings.domain.WeightUnit
import com.example.settings.domain.calculateBmr
import com.example.settings.domain.calculateDailyTarget
import com.example.settings.domain.calculateEnergy
import com.example.settings.domain.getActivityMultiplier
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

data class ProfileEnergyUiState(
    val sex: Sex = Sex.MALE,
    val ageText: String = "",
    val heightText: String = "",
    val heightFeetText: String = "",
    val heightInchesText: String = "",
    val weightText: String = "",
    val bodyFatText: String = "",
    val bmrFormula: BmrFormula = BmrFormula.MIFFLIN_ST_JEOR,
    val activityLevel: ActivityLevel = ActivityLevel.SEDENTARY,
    val customActivityKcalText: String = "",
    val goal: WeightGoal = WeightGoal.MAINTAIN,
    val goalRateKgPerWeek: Double = 0.5,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val heightUnit: HeightUnit = HeightUnit.CM,
    val isBodyFatValid: Boolean = false,
    val calculatedBmr: Double? = null,
    val calculatedTdee: Double? = null,
    val calculatedTarget: Double? = null,
    val goalAdjustmentKcal: Double? = null,
    val isBelowBmr: Boolean = false,
    val confirmedBelowBmr: Boolean = false,
    val breakdownModel: ProfileEnergyBreakdownModel? = null,
    @StringRes val ageErrorRes: Int? = null,
    @StringRes val heightErrorRes: Int? = null,
    @StringRes val weightErrorRes: Int? = null,
    @StringRes val bodyFatErrorRes: Int? = null,
    @StringRes val customActivityErrorRes: Int? = null,
    val isValid: Boolean = false
)

sealed interface ProfileEnergyEvent {
    data class SaveSuccess(@StringRes val messageResId: Int, val formatArg: String? = null) : ProfileEnergyEvent
}

class ProfileEnergyViewModel(
    private val appSettings: AppSettings
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileEnergyUiState())
    val uiState: StateFlow<ProfileEnergyUiState> = _uiState.asStateFlow()

    private val _events = Channel<ProfileEnergyEvent>(Channel.BUFFERED)
    val events: Flow<ProfileEnergyEvent> = _events.receiveAsFlow()

    init {
        val initial = appSettings.profileSettings.value
        loadFromSettings(initial)
    }

    private fun loadFromSettings(settings: ProfileSettings) {
        val ageStr = settings.ageYears?.toString() ?: ""
        val weightStr = if (settings.weightKg != null) {
            if (settings.weightUnit == WeightUnit.LB) {
                String.format(Locale.US, "%.1f", UnitConverters.kgToLb(settings.weightKg))
            } else {
                String.format(Locale.US, "%.1f", settings.weightKg)
            }
        } else ""

        var heightStr = ""
        var feetStr = ""
        var inchesStr = ""
        if (settings.heightCm != null) {
            if (settings.heightUnit == HeightUnit.FT_IN) {
                val (f, i) = UnitConverters.cmToFtIn(settings.heightCm)
                feetStr = f.toString()
                inchesStr = String.format(Locale.US, "%.1f", i)
            } else {
                heightStr = String.format(Locale.US, "%.1f", settings.heightCm)
            }
        }

        val bodyFatStr = settings.bodyFatPercent?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        val customActStr = settings.customActivityKcal?.let { String.format(Locale.US, "%.0f", it) } ?: ""

        _uiState.update {
            it.copy(
                sex = settings.sex,
                ageText = ageStr,
                heightText = heightStr,
                heightFeetText = feetStr,
                heightInchesText = inchesStr,
                weightText = weightStr,
                bodyFatText = bodyFatStr,
                bmrFormula = settings.bmrFormula,
                activityLevel = settings.activityLevel,
                customActivityKcalText = customActStr,
                goal = settings.goal,
                goalRateKgPerWeek = settings.goalRateKgPerWeek,
                weightUnit = settings.weightUnit,
                heightUnit = settings.heightUnit
            )
        }
        recalculate()
    }

    fun onSexChanged(sex: Sex) {
        _uiState.update { it.copy(sex = sex) }
        recalculate()
    }

    fun onAgeChanged(age: String) {
        _uiState.update { it.copy(ageText = age) }
        recalculate()
    }

    fun onHeightChanged(height: String) {
        _uiState.update { it.copy(heightText = height) }
        recalculate()
    }

    fun onHeightFeetChanged(feet: String) {
        _uiState.update { it.copy(heightFeetText = feet) }
        recalculate()
    }

    fun onHeightInchesChanged(inches: String) {
        _uiState.update { it.copy(heightInchesText = inches) }
        recalculate()
    }

    fun onWeightChanged(weight: String) {
        _uiState.update { it.copy(weightText = weight) }
        recalculate()
    }

    fun onBodyFatChanged(bodyFat: String) {
        _uiState.update { it.copy(bodyFatText = bodyFat) }
        recalculate()
    }

    fun onBmrFormulaChanged(formula: BmrFormula) {
        // Katch-McArdle is selectable ONLY when body fat is valid
        if (formula == BmrFormula.KATCH_MCARDLE && !_uiState.value.isBodyFatValid) {
            return
        }
        _uiState.update { it.copy(bmrFormula = formula) }
        recalculate()
    }

    fun onActivityLevelChanged(level: ActivityLevel) {
        _uiState.update { it.copy(activityLevel = level) }
        recalculate()
    }

    fun onCustomActivityChanged(kcal: String) {
        _uiState.update { it.copy(customActivityKcalText = kcal) }
        recalculate()
    }

    fun onGoalChanged(goal: WeightGoal) {
        _uiState.update { it.copy(goal = goal) }
        recalculate()
    }

    fun onGoalRateChanged(rate: Double) {
        _uiState.update { it.copy(goalRateKgPerWeek = rate) }
        recalculate()
    }

    fun onWeightUnitChanged(unit: WeightUnit) {
        val currentUnit = _uiState.value.weightUnit
        if (currentUnit == unit) return
        val currentWeight = _uiState.value.weightText.toDoubleOrNull()
        val newWeightStr = if (currentWeight != null) {
            if (unit == WeightUnit.LB) {
                String.format(Locale.US, "%.1f", UnitConverters.kgToLb(currentWeight))
            } else {
                String.format(Locale.US, "%.1f", UnitConverters.lbToKg(currentWeight))
            }
        } else ""
        _uiState.update { it.copy(weightUnit = unit, weightText = newWeightStr) }
        recalculate()
    }

    fun onHeightUnitChanged(unit: HeightUnit) {
        val currentUnit = _uiState.value.heightUnit
        if (currentUnit == unit) return
        if (unit == HeightUnit.FT_IN) {
            val cm = _uiState.value.heightText.toDoubleOrNull()
            if (cm != null) {
                val (f, i) = UnitConverters.cmToFtIn(cm)
                _uiState.update {
                    it.copy(
                        heightUnit = unit,
                        heightFeetText = f.toString(),
                        heightInchesText = String.format(Locale.US, "%.1f", i)
                    )
                }
            } else {
                _uiState.update { it.copy(heightUnit = unit) }
            }
        } else {
            val f = _uiState.value.heightFeetText.toIntOrNull() ?: 0
            val i = _uiState.value.heightInchesText.toDoubleOrNull() ?: 0.0
            val cm = if (f > 0 || i > 0.0) UnitConverters.ftInToCm(f, i) else null
            _uiState.update {
                it.copy(
                    heightUnit = unit,
                    heightText = cm?.let { c -> String.format(Locale.US, "%.1f", c) } ?: ""
                )
            }
        }
        recalculate()
    }

    fun onConfirmBelowBmrChanged(confirmed: Boolean) {
        _uiState.update { it.copy(confirmedBelowBmr = confirmed) }
    }

    private fun recalculate() {
        val state = _uiState.value

        // Validate Age
        val age = state.ageText.toIntOrNull()
        val ageError = if (state.ageText.isNotBlank()) {
            if (age == null || age < EnergyValidationConstants.AGE_MIN || age > EnergyValidationConstants.AGE_MAX) {
                R.string.error_age_range
            } else null
        } else null

        // Validate Height (convert to cm)
        val heightCm: Double? = if (state.heightUnit == HeightUnit.CM) {
            state.heightText.toDoubleOrNull()
        } else {
            val f = state.heightFeetText.toIntOrNull()
            val i = state.heightInchesText.toDoubleOrNull()
            if (f != null && i != null) UnitConverters.ftInToCm(f, i) else null
        }
        val heightError = if (heightCm != null) {
            if (heightCm < EnergyValidationConstants.HEIGHT_CM_MIN || heightCm > EnergyValidationConstants.HEIGHT_CM_MAX) {
                R.string.error_height_range
            } else null
        } else if (state.heightText.isNotBlank() || state.heightFeetText.isNotBlank()) {
            R.string.error_height_range
        } else null

        // Validate Weight (convert to kg)
        val weightKg: Double? = if (state.weightUnit == WeightUnit.KG) {
            state.weightText.toDoubleOrNull()
        } else {
            state.weightText.toDoubleOrNull()?.let { UnitConverters.lbToKg(it) }
        }
        val weightError = if (weightKg != null) {
            if (weightKg < EnergyValidationConstants.WEIGHT_KG_MIN || weightKg > EnergyValidationConstants.WEIGHT_KG_MAX) {
                R.string.error_weight_range
            } else null
        } else if (state.weightText.isNotBlank()) {
            R.string.error_weight_range
        } else null

        // Validate Body Fat (optional)
        val bodyFat = state.bodyFatText.toDoubleOrNull()
        val isBodyFatValid = bodyFat != null &&
            bodyFat >= EnergyValidationConstants.BODY_FAT_MIN &&
            bodyFat <= EnergyValidationConstants.BODY_FAT_MAX
        val bodyFatError = if (state.bodyFatText.isNotBlank() && !isBodyFatValid) {
            R.string.error_body_fat_range
        } else null

        // Check Katch-McArdle requirement
        val formula = state.bmrFormula
        val katchError = if (formula == BmrFormula.KATCH_MCARDLE && !isBodyFatValid) {
            R.string.error_katch_requires_body_fat
        } else null

        // Validate Custom Activity
        val customKcal = state.customActivityKcalText.toDoubleOrNull()
        val customError = if (state.activityLevel == ActivityLevel.CUSTOM) {
            if (customKcal == null || customKcal < EnergyValidationConstants.CUSTOM_ACTIVITY_MIN || customKcal > EnergyValidationConstants.CUSTOM_ACTIVITY_MAX) {
                R.string.error_custom_activity_range
            } else null
        } else null

        // If inputs are incomplete or invalid, calculate nothing
        val isInputsValid = age != null && ageError == null &&
            heightCm != null && heightError == null &&
            weightKg != null && weightError == null &&
            bodyFatError == null && katchError == null && customError == null

        if (!isInputsValid) {
            _uiState.update {
                it.copy(
                    isBodyFatValid = isBodyFatValid,
                    calculatedBmr = null,
                    calculatedTdee = null,
                    calculatedTarget = null,
                    goalAdjustmentKcal = null,
                    isBelowBmr = false,
                    breakdownModel = null,
                    ageErrorRes = ageError,
                    heightErrorRes = heightError,
                    weightErrorRes = weightError,
                    bodyFatErrorRes = bodyFatError ?: katchError,
                    customActivityErrorRes = customError,
                    isValid = false
                )
            }
            return
        }

        val profileData = ProfileData(
            sex = state.sex,
            ageYears = age,
            heightCm = heightCm,
            weightKg = weightKg,
            bodyFatPercent = if (isBodyFatValid) bodyFat else null,
            bmrFormula = formula,
            activityLevel = state.activityLevel,
            customActivityKcal = customKcal,
            goal = state.goal,
            goalRateKgPerWeek = state.goalRateKgPerWeek
        )

        val targetResult = calculateDailyTarget(profileData)
        if (targetResult == null) {
            _uiState.update { it.copy(isValid = false) }
            return
        }

        val breakdownModel = ProfileEnergyBreakdownModel(
            formula = formula,
            sex = state.sex,
            ageYears = age!!,
            heightCm = heightCm!!,
            weightKg = weightKg!!,
            bodyFatPercent = if (isBodyFatValid) bodyFat else null,
            bmr = targetResult.bmr,
            activityLevel = state.activityLevel,
            customActivityKcal = customKcal,
            tdee = targetResult.tdee,
            goal = state.goal,
            goalAdjustmentKcal = targetResult.goalAdjustmentKcal,
            dailyTargetKcal = targetResult.dailyTargetKcal
        )

        _uiState.update {
            it.copy(
                isBodyFatValid = isBodyFatValid,
                calculatedBmr = targetResult.bmr,
                calculatedTdee = targetResult.tdee,
                calculatedTarget = targetResult.dailyTargetKcal,
                goalAdjustmentKcal = targetResult.goalAdjustmentKcal,
                isBelowBmr = targetResult.isBelowBmr,
                breakdownModel = breakdownModel,
                ageErrorRes = null,
                heightErrorRes = null,
                weightErrorRes = null,
                bodyFatErrorRes = null,
                customActivityErrorRes = null,
                isValid = true
            )
        }
    }

    fun onSaveTargetClicked() {
        val state = _uiState.value
        val target = state.calculatedTarget ?: return
        if (state.isBelowBmr && !state.confirmedBelowBmr) return

        val roundedTarget = target.roundToInt()
        persistProfileAndTarget(target)
        viewModelScope.launch {
            _events.send(ProfileEnergyEvent.SaveSuccess(R.string.snackbar_target_set, roundedTarget.toString()))
        }
    }

    fun onResetToDefaultClicked() {
        appSettings.setCalorieTargetKcal(null)
        appSettings.setEnergyMigrationPromptDone(true)
        viewModelScope.launch {
            _events.send(ProfileEnergyEvent.SaveSuccess(R.string.snackbar_target_reset))
        }
    }

    private fun persistProfileAndTarget(target: Double) {
        persistProfileOnly()
        appSettings.setCalorieTargetKcal(target.roundToInt().toDouble())
        appSettings.setEnergyMigrationPromptDone(true)
    }

    private fun persistProfileOnly() {
        val state = _uiState.value
        val age = state.ageText.toIntOrNull()
        val heightCm: Double? = if (state.heightUnit == HeightUnit.CM) {
            state.heightText.toDoubleOrNull()
        } else {
            val f = state.heightFeetText.toIntOrNull()
            val i = state.heightInchesText.toDoubleOrNull()
            if (f != null && i != null) UnitConverters.ftInToCm(f, i) else null
        }
        val weightKg: Double? = if (state.weightUnit == WeightUnit.KG) {
            state.weightText.toDoubleOrNull()
        } else {
            state.weightText.toDoubleOrNull()?.let { UnitConverters.lbToKg(it) }
        }
        val bodyFat = state.bodyFatText.toDoubleOrNull()
        val customKcal = state.customActivityKcalText.toDoubleOrNull()

        val settings = ProfileSettings(
            sex = state.sex,
            ageYears = age,
            heightCm = heightCm,
            weightKg = weightKg,
            bodyFatPercent = if (state.isBodyFatValid) bodyFat else null,
            bmrFormula = state.bmrFormula,
            activityLevel = state.activityLevel,
            customActivityKcal = customKcal,
            goal = state.goal,
            goalRateKgPerWeek = state.goalRateKgPerWeek,
            weightUnit = state.weightUnit,
            heightUnit = state.heightUnit
        )

        appSettings.updateProfileSettings(settings)
        appSettings.setProfileSaved(true)
        appSettings.setFirstRunDone(true)
    }
}
