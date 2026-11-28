package com.example.targets.data

import android.content.Context
import android.content.SharedPreferences
import com.example.targets.domain.MacroTargetSettings
import com.example.targets.domain.NutrientTargetSetting
import com.example.targets.domain.TargetStorageData
import com.example.targets.domain.TargetStorageParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface NutrientTargetsRepository {
    val targetStorageData: StateFlow<TargetStorageData>
    fun saveTargetStorageData(data: TargetStorageData)
    fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting)
    fun updateMacroSettings(settings: MacroTargetSettings)
    fun updateHighlightedNutrients(keys: List<String>)
    fun resetAllTargetsToDefaults()
}

class DefaultNutrientTargetsRepository(
    private val context: Context
) : NutrientTargetsRepository {

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE)
    }

    private val _targetStorageData = MutableStateFlow(loadInitialData())
    override val targetStorageData: StateFlow<TargetStorageData> = _targetStorageData.asStateFlow()

    private fun loadInitialData(): TargetStorageData {
        val json = prefs.getString(KEY_TARGETS_DATA, null)
        return TargetStorageParser.parse(json)
    }

    override fun saveTargetStorageData(data: TargetStorageData) {
        val json = TargetStorageParser.serialize(data)
        prefs.edit().putString(KEY_TARGETS_DATA, json).apply()
        _targetStorageData.value = data
    }

    override fun updateNutrientTarget(key: String, update: (NutrientTargetSetting) -> NutrientTargetSetting) {
        val current = _targetStorageData.value
        val existing = current.nutrients[key] ?: NutrientTargetSetting(key = key)
        val updatedSetting = update(existing)
        val newMap = current.nutrients.toMutableMap()
        newMap[key] = updatedSetting
        saveTargetStorageData(current.copy(nutrients = newMap))
    }

    override fun updateMacroSettings(settings: MacroTargetSettings) {
        val current = _targetStorageData.value
        saveTargetStorageData(current.copy(macro = settings))
    }

    override fun updateHighlightedNutrients(keys: List<String>) {
        val current = _targetStorageData.value
        saveTargetStorageData(current.copy(highlighted = keys.take(8)))
    }

    override fun resetAllTargetsToDefaults() {
        saveTargetStorageData(
            TargetStorageData(
                macro = MacroTargetSettings(),
                highlighted = TargetStorageData().highlighted,
                nutrients = emptyMap()
            )
        )
    }

    companion object {
        private const val KEY_TARGETS_DATA = "targets_data"
    }
}
