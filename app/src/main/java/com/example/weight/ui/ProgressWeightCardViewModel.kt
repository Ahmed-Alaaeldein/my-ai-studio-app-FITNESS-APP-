package com.example.weight.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.settings.data.AppSettings
import com.example.settings.domain.WeightUnit
import com.example.weight.data.WeightEntryRepository
import com.example.weight.domain.WeightPoint
import com.example.weight.domain.WeightTrendCalculator
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

data class ProgressWeightCardUiState(
    val latestWeightKg: Double? = null,
    val latestEpochDay: Long? = null,
    val sevenDayChangeKg: Double? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val todayEpochDay: Long = LocalDate.now().toEpochDay()
)

class ProgressWeightCardViewModel(
    repository: WeightEntryRepository,
    appSettings: AppSettings,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {

    val uiState: StateFlow<ProgressWeightCardUiState> = combine(
        repository.observeAllAsc(),
        appSettings.profileSettings
    ) { entries, profile ->
        val points = entries.map { WeightPoint(epochDay = it.date, weightKg = it.weightKg) }
        val latest = points.maxByOrNull { it.epochDay }
        val sevenDayChange = WeightTrendCalculator.compute7DayChange(latest, points)
        ProgressWeightCardUiState(
            latestWeightKg = latest?.weightKg,
            latestEpochDay = latest?.epochDay,
            sevenDayChangeKg = sevenDayChange,
            weightUnit = profile.weightUnit,
            todayEpochDay = LocalDate.now(clock).toEpochDay()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProgressWeightCardUiState(
            weightUnit = appSettings.profileSettings.value.weightUnit,
            todayEpochDay = LocalDate.now(clock).toEpochDay()
        )
    )
}
