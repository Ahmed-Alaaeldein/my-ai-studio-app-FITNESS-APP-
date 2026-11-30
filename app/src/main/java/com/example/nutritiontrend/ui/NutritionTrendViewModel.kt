package com.example.nutritiontrend.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nutritiontrend.data.NutritionTrendRepository
import com.example.nutritiontrend.domain.NutritionTrend
import com.example.nutritiontrend.domain.NutritionTrendCalculator
import com.example.settings.data.AppSettings
import com.example.settings.domain.calculateDailyTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import kotlin.math.roundToInt

enum class TrendWindow(val days: Int) {
    DAYS_7(7),
    DAYS_30(30)
}

sealed interface NutritionTrendUiState {
    data object Loading : NutritionTrendUiState

    data class Ready(
        val trend7: NutritionTrend,
        val trend30: NutritionTrend,
        val selectedWindow: TrendWindow,
        val targetKcal: Int?
    ) : NutritionTrendUiState {
        val activeTrend: NutritionTrend
            get() = if (selectedWindow == TrendWindow.DAYS_7) trend7 else trend30

        val isCurrentWindowEmptyWithAlternateData: Boolean
            get() {
                val currentLogged = activeTrend.loggedDays
                val alternateLogged = if (selectedWindow == TrendWindow.DAYS_7) trend30.loggedDays else trend7.loggedDays
                return currentLogged == 0 && alternateLogged > 0
            }
    }

    data class Error(val message: String? = null) : NutritionTrendUiState
}

/**
 * ViewModel for the Nutrition Trends screen.
 * Calorie target is read once when the screen loads (no settings Flow).
 */
class NutritionTrendViewModel(
    private val repository: NutritionTrendRepository,
    private val appSettings: AppSettings,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {

    private val _uiState = MutableStateFlow<NutritionTrendUiState>(NutritionTrendUiState.Loading)
    val uiState: StateFlow<NutritionTrendUiState> = _uiState.asStateFlow()

    init {
        loadTrends()
    }

    fun retry() {
        loadTrends()
    }

    fun onSelectWindow(window: TrendWindow) {
        val current = _uiState.value
        if (current is NutritionTrendUiState.Ready && current.selectedWindow != window) {
            _uiState.value = current.copy(selectedWindow = window)
        }
    }

    private fun loadTrends() {
        _uiState.value = NutritionTrendUiState.Loading
        viewModelScope.launch {
            try {
                val today = LocalDate.now(clock).toEpochDay()
                val targetKcal = resolveTargetKcal()
                val startEpochDay = today - 30L
                val endEpochDay = today - 1L

                val dailyTotals = repository.loadDailyTotals(startEpochDay, endEpochDay)

                val trend7 = NutritionTrendCalculator.computeNutritionTrend(
                    dailyTotals = dailyTotals,
                    windowDays = 7,
                    todayEpochDay = today,
                    targetKcal = targetKcal
                )
                val trend30 = NutritionTrendCalculator.computeNutritionTrend(
                    dailyTotals = dailyTotals,
                    windowDays = 30,
                    todayEpochDay = today,
                    targetKcal = targetKcal
                )

                val currentSelected = (_uiState.value as? NutritionTrendUiState.Ready)?.selectedWindow
                    ?: TrendWindow.DAYS_7

                _uiState.value = NutritionTrendUiState.Ready(
                    trend7 = trend7,
                    trend30 = trend30,
                    selectedWindow = currentSelected,
                    targetKcal = targetKcal
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = NutritionTrendUiState.Error(e.message)
            }
        }
    }

    private fun resolveTargetKcal(): Int? {
        val custom = appSettings.calorieTargetKcal.value
        if (custom != null) {
            return custom.roundToInt()
        }
        if (appSettings.profileSaved.value) {
            return calculateDailyTarget(appSettings.profileSettings.value.toProfileData())
                ?.dailyTargetKcal
                ?.roundToInt()
        }
        return null
    }
}
