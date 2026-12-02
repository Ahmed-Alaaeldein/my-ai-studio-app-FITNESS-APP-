package com.example.settings.ui

import androidx.lifecycle.ViewModel
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.domain.HeightUnit
import com.example.settings.domain.WeightUnit
import kotlinx.coroutines.flow.StateFlow

class SettingsViewModel(
    private val appSettings: AppSettings,
    val lastBackupTimestampMs: StateFlow<Long> = kotlinx.coroutines.flow.MutableStateFlow(0L)
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = appSettings.themeMode
    val profileSettings: StateFlow<ProfileSettings> = appSettings.profileSettings
    val profileSaved: StateFlow<Boolean> = appSettings.profileSaved
    val calorieTargetKcal: StateFlow<Double?> = appSettings.calorieTargetKcal
    val onlineBarcodeLookupEnabled: StateFlow<Boolean> = appSettings.onlineBarcodeLookupEnabled
    val muscleMappingMode: StateFlow<MuscleMappingMode> = appSettings.muscleMappingMode
    val restTimerAutoStart: StateFlow<Boolean> = appSettings.restTimerAutoStart
    val restTimerDefaultSeconds: StateFlow<Int> = appSettings.restTimerDefaultSeconds
    val restTimerVibrate: StateFlow<Boolean> = appSettings.restTimerVibrate

    fun setThemeMode(mode: ThemeMode) {
        appSettings.setThemeMode(mode)
    }

    fun setMuscleMappingMode(mode: MuscleMappingMode) {
        appSettings.setMuscleMappingMode(mode)
    }

    fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {
        appSettings.setOnlineBarcodeLookupEnabled(enabled)
    }

    fun setRestTimerAutoStart(enabled: Boolean) {
        appSettings.setRestTimerAutoStart(enabled)
    }

    fun adjustRestTimerDefaultSeconds(deltaSeconds: Int) {
        val updated = AppSettings.normalizeRestTimerSeconds(
            appSettings.restTimerDefaultSeconds.value + deltaSeconds
        )
        appSettings.setRestTimerDefaultSeconds(updated)
    }

    fun setRestTimerVibrate(enabled: Boolean) {
        appSettings.setRestTimerVibrate(enabled)
    }

    fun setWeightUnit(unit: WeightUnit) {
        val current = profileSettings.value
        appSettings.updateProfileSettings(current.copy(weightUnit = unit))
    }

    fun setHeightUnit(unit: HeightUnit) {
        val current = profileSettings.value
        appSettings.updateProfileSettings(current.copy(heightUnit = unit))
    }

    fun resetCalorieTarget() {
        appSettings.setCalorieTargetKcal(null)
    }
}
