package com.example.targets.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.settings.data.AppSettings
import com.example.targets.data.NutrientTargetsRepository
import com.example.targets.data.ReferenceValuesRepository
import com.example.targets.domain.GramsMacros
import com.example.targets.domain.MacroCalculationResult
import com.example.targets.domain.MacroMode
import com.example.targets.domain.MacroTargetSettings
import com.example.targets.domain.NutrientCatalogItem
import com.example.targets.domain.NutrientDefaultResult
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.calculateMacroTargets
import com.example.targets.domain.calculateNutrientDefault
import com.example.targets.domain.convertGramsToPercent
import com.example.targets.domain.convertPercentToGrams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NutrientRowUiState(
    val item: NutrientCatalogItem,
    val defaultInfo: NutrientDefaultResult?,
    val setting: NutrientTargetSetting,
    val effectiveTarget: Double?,
    val effectiveMax: Double?,
    val isMacroRow: Boolean,
    val isEnergyRow: Boolean
)

data class TargetsUiState(
    val isProfileComplete: Boolean = false,
    val isReferenceAvailable: Boolean = true,
    val calorieTarget: Double = 2000.0,
    val macroSettings: MacroTargetSettings = MacroTargetSettings(),
    val macroResult: MacroCalculationResult? = null,
    val highlightedKeys: List<String> = emptyList(),
    val catalog: List<NutrientCatalogItem> = emptyList(),
    val nutrientRows: List<NutrientRowUiState> = emptyList(),
    val selectedTab: Int = 0,
    val helpItem: NutrientRowUiState? = null,
    val showHighlightedDialog: Boolean = false,
    val showResetDialog: Boolean = false,
    val snackbarMessageRes: Int? = null
)

class TargetsViewModel(
    private val appSettings: AppSettings,
    private val referenceValuesRepository: ReferenceValuesRepository,
    private val nutrientTargetsRepository: NutrientTargetsRepository
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(0)
    private val _helpItem = MutableStateFlow<NutrientRowUiState?>(null)
    private val _showHighlightedDialog = MutableStateFlow(false)
    private val _showResetDialog = MutableStateFlow(false)
    private val _snackbarMessageRes = MutableStateFlow<Int?>(null)

    val uiState: StateFlow<TargetsUiState> = combine(
        appSettings.profileSettings,
        appSettings.profileSaved,
        appSettings.calorieTargetKcal,
        nutrientTargetsRepository.targetStorageData,
        _selectedTab,
        _helpItem,
        _showHighlightedDialog,
        _showResetDialog,
        _snackbarMessageRes
    ) { args ->
        val profile = args[0] as com.example.settings.data.ProfileSettings
        val profileSaved = args[1] as Boolean
        val calTargetKcal = args[2] as Double?
        val targetData = args[3] as com.example.targets.domain.TargetStorageData
        val selectedTab = args[4] as Int
        val helpItem = args[5] as NutrientRowUiState?
        val showHl = args[6] as Boolean
        val showReset = args[7] as Boolean
        val snackbarMsgRes = args[8] as Int?

        val calTarget = calTargetKcal ?: 2000.0
        val effectiveProfile = com.example.settings.domain.resolveEffectiveProfile(profile, profileSaved)
        val isProfileComplete = effectiveProfile.isComplete
        val effectiveSex = effectiveProfile.sex
        val effectiveAge = effectiveProfile.ageYears
        val effectiveWeight = effectiveProfile.weightKg

        val refData = referenceValuesRepository.getReferenceValues()
        val isRefAvailable = referenceValuesRepository.isReferenceDataAvailable()
        val catalog = referenceValuesRepository.getNutrientCatalog()

        val macroResult = calculateMacroTargets(
            calorieTarget = calTarget,
            sex = effectiveSex,
            ageYears = effectiveAge,
            weightKg = effectiveWeight,
            macroSettings = targetData.macro,
            referenceData = refData
        )

        val rows = catalog.map { item ->
            val isEnergy = item.key == "energy_kcal"
            val isMacro = item.key == "protein_g" || item.key == "carbs_g" || item.key == "fat_g"

            val defaultInfo = calculateNutrientDefault(
                key = item.key,
                referenceData = refData,
                sex = effectiveSex,
                ageYears = effectiveAge,
                weightKg = effectiveWeight
            )

            val setting = targetData.nutrients[item.key] ?: NutrientTargetSetting(key = item.key)

            val effTarget = when {
                isEnergy -> calTarget
                item.key == "protein_g" -> macroResult.proteinGrams
                item.key == "carbs_g" -> macroResult.carbsGrams
                item.key == "fat_g" -> macroResult.fatGrams
                setting.targetCustom -> setting.target
                else -> defaultInfo?.defaultTarget
            }

            val effMax = if (setting.maxCustom) setting.max else defaultInfo?.defaultMax

            NutrientRowUiState(
                item = item,
                defaultInfo = defaultInfo,
                setting = setting,
                effectiveTarget = effTarget,
                effectiveMax = effMax,
                isMacroRow = isMacro,
                isEnergyRow = isEnergy
            )
        }

        TargetsUiState(
            isProfileComplete = isProfileComplete,
            isReferenceAvailable = isRefAvailable,
            calorieTarget = calTarget,
            macroSettings = targetData.macro,
            macroResult = macroResult,
            highlightedKeys = targetData.highlighted,
            catalog = catalog,
            nutrientRows = rows,
            selectedTab = selectedTab,
            helpItem = helpItem,
            showHighlightedDialog = showHl,
            showResetDialog = showReset,
            snackbarMessageRes = snackbarMsgRes
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TargetsUiState()
    )

    fun setSelectedTab(tabIndex: Int) {
        _selectedTab.value = tabIndex
    }

    fun openHelpSheet(item: NutrientRowUiState) {
        _helpItem.value = item
    }

    fun closeHelpSheet() {
        _helpItem.value = null
    }

    fun showHighlightedDialog(show: Boolean) {
        _showHighlightedDialog.value = show
    }

    fun showResetDialog(show: Boolean) {
        _showResetDialog.value = show
    }

    fun clearSnackbarMessage() {
        _snackbarMessageRes.value = null
    }

    fun onTargetValueChanged(key: String, text: String) {
        val num = text.toDoubleOrNull()
        nutrientTargetsRepository.updateNutrientTarget(key) { current ->
            current.copy(
                targetCustom = true,
                target = num
            )
        }
    }

    fun onMaxValueChanged(key: String, text: String) {
        val num = text.toDoubleOrNull()
        nutrientTargetsRepository.updateNutrientTarget(key) { current ->
            current.copy(
                maxCustom = true,
                max = num
            )
        }
    }

    fun onCustomToggled(key: String, enabled: Boolean) {
        nutrientTargetsRepository.updateNutrientTarget(key) { current ->
            if (enabled) {
                current.copy(targetCustom = true)
            } else {
                current.copy(
                    targetCustom = false,
                    target = null,
                    maxCustom = false,
                    max = null
                )
            }
        }
    }

    fun onVisibleToggled(key: String) {
        nutrientTargetsRepository.updateNutrientTarget(key) { current ->
            current.copy(visible = !current.visible)
        }
    }

    fun setMacroMode(mode: MacroMode) {
        val state = uiState.value
        val currentMacro = state.macroSettings
        if (mode == currentMacro.mode) return

        val calTarget = state.calorieTarget
        val macroRes = state.macroResult

        if (mode == MacroMode.GRAMS) {
            val pPct = macroRes?.proteinPercent ?: 15.0
            val fPct = macroRes?.fatPercent ?: 30.0
            val grams = convertPercentToGrams(calTarget, pPct, fPct)
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(mode = MacroMode.GRAMS, gramsModeValues = grams)
            )
        } else {
            val (pPct, fPct) = convertGramsToPercent(calTarget, currentMacro.gramsModeValues)
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    mode = MacroMode.PERCENT,
                    fatPercent = fPct,
                    proteinCustom = true,
                    proteinValue = pPct,
                    proteinUnitIsGrams = false
                )
            )
        }
    }

    fun setCustomProteinEnabled(enabled: Boolean) {
        val state = uiState.value
        val currentMacro = state.macroSettings
        val macroRes = state.macroResult
        if (enabled) {
            val defaultVal = if (currentMacro.mode == MacroMode.PERCENT) {
                macroRes?.proteinPercent ?: 15.0
            } else {
                macroRes?.proteinGrams ?: 75.0
            }
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    proteinCustom = true,
                    proteinValue = defaultVal,
                    proteinUnitIsGrams = currentMacro.mode == MacroMode.GRAMS
                )
            )
        } else {
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    proteinCustom = false,
                    proteinValue = null
                )
            )
        }
    }

    fun onProteinValueChanged(valueStr: String) {
        val num = valueStr.toDoubleOrNull()
        val currentMacro = uiState.value.macroSettings
        if (currentMacro.mode == MacroMode.PERCENT) {
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(proteinValue = num, proteinUnitIsGrams = false)
            )
        } else {
            val currentGrams = currentMacro.gramsModeValues
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    gramsModeValues = currentGrams.copy(proteinG = num ?: 0.0)
                )
            )
        }
    }

    fun onFatValueChanged(valueStr: String) {
        val num = valueStr.toDoubleOrNull() ?: 0.0
        val currentMacro = uiState.value.macroSettings
        if (currentMacro.mode == MacroMode.PERCENT) {
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(fatPercent = num)
            )
        } else {
            val currentGrams = currentMacro.gramsModeValues
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    gramsModeValues = currentGrams.copy(fatG = num)
                )
            )
        }
    }

    fun onCarbsValueChanged(valueStr: String) {
        val num = valueStr.toDoubleOrNull() ?: 0.0
        val currentMacro = uiState.value.macroSettings
        if (currentMacro.mode == MacroMode.GRAMS) {
            val currentGrams = currentMacro.gramsModeValues
            nutrientTargetsRepository.updateMacroSettings(
                currentMacro.copy(
                    gramsModeValues = currentGrams.copy(carbsG = num)
                )
            )
        }
    }

    fun toggleHighlightedNutrient(key: String) {
        val current = uiState.value.highlightedKeys
        if (current.contains(key)) {
            nutrientTargetsRepository.updateHighlightedNutrients(current - key)
        } else {
            if (current.size >= 8) {
                _snackbarMessageRes.value = R.string.targets_highlight_limit_reached
            } else {
                nutrientTargetsRepository.updateHighlightedNutrients(current + key)
            }
        }
    }

    fun resetAllTargets() {
        nutrientTargetsRepository.resetAllTargetsToDefaults()
        _showResetDialog.value = false
        _snackbarMessageRes.value = R.string.targets_reset_all_success
    }
}
