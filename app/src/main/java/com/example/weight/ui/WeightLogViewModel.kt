package com.example.weight.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.settings.data.AppSettings
import com.example.settings.domain.WeightUnit
import com.example.weight.data.WeightEntryEntity
import com.example.weight.data.WeightEntryRepository
import com.example.weight.domain.ChartScale
import com.example.weight.domain.ProfileWeightPrompt
import com.example.weight.domain.SmoothedWeightPoint
import com.example.weight.domain.WeightChartRange
import com.example.weight.domain.WeightChartScaleCalculator
import com.example.weight.domain.WeightChartSummary
import com.example.weight.domain.WeightFormatter
import com.example.weight.domain.WeightInputError
import com.example.weight.domain.WeightPoint
import com.example.weight.domain.WeightProfileLinkHelper
import com.example.weight.domain.WeightTrendCalculator
import com.example.weight.domain.WeightValidationResult
import com.example.weight.domain.WeightValidator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

private data class WeightFormState(
    val weightInput: String = "",
    val selectedEpochDay: Long = 0L,
    val noteInput: String = "",
    val editingEntry: WeightEntryEntity? = null,
    val weightError: WeightInputError? = null,
    val dateError: WeightInputError? = null
)

data class WeightLogUiState(
    val weightUnit: WeightUnit = WeightUnit.KG,
    val todayEpochDay: Long = 0L,
    val weightInput: String = "",
    val selectedEpochDay: Long = 0L,
    val noteInput: String = "",
    val editingEntry: WeightEntryEntity? = null,
    val weightError: WeightInputError? = null,
    val dateError: WeightInputError? = null,
    val selectedRange: WeightChartRange = WeightChartRange.DAYS_30,
    val visibleChartPoints: List<SmoothedWeightPoint> = emptyList(),
    val chartScale: ChartScale = WeightChartScaleCalculator.computeChartScale(emptyList()),
    val chartSummary: WeightChartSummary? = null,
    val historyEntries: List<WeightEntryEntity> = emptyList(),
    val profilePrompt: ProfileWeightPrompt? = null
) {
    val isEditing: Boolean get() = editingEntry != null
}

sealed interface WeightLogEvent {
    data class Saved(val epochDay: Long) : WeightLogEvent
    data object Updated : WeightLogEvent
    data class Deleted(val entry: WeightEntryEntity) : WeightLogEvent
    data object Restored : WeightLogEvent
}

class WeightLogViewModel(
    private val repository: WeightEntryRepository,
    private val appSettings: AppSettings,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {

    private fun currentTodayEpochDay(): Long = LocalDate.now(clock).toEpochDay()

    private val _selectedRange = MutableStateFlow(WeightChartRange.DAYS_30)
    private val _formState = MutableStateFlow(
        WeightFormState(selectedEpochDay = currentTodayEpochDay())
    )
    private val _profilePrompt = MutableStateFlow<ProfileWeightPrompt?>(null)

    private val _events = Channel<WeightLogEvent>(Channel.BUFFERED)
    val events: Flow<WeightLogEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<WeightLogUiState> = combine(
        repository.observeAllAsc(),
        appSettings.profileSettings,
        _selectedRange,
        _formState,
        _profilePrompt
    ) { entries, profile, range, form, prompt ->
        val today = currentTodayEpochDay()
        val points = entries.map { WeightPoint(epochDay = it.date, weightKg = it.weightKg) }
        val allSmoothed = WeightTrendCalculator.calculate7DayMovingAverage(points)
        val visible = WeightTrendCalculator.filterSmoothedPointsForRange(
            allSmoothedPoints = allSmoothed,
            range = range,
            todayEpochDay = today
        )
        val scale = WeightChartScaleCalculator.computeChartScale(visible)
        val summary = WeightTrendCalculator.computeChartSummary(visible)
        WeightLogUiState(
            weightUnit = profile.weightUnit,
            todayEpochDay = today,
            weightInput = form.weightInput,
            selectedEpochDay = form.selectedEpochDay,
            noteInput = form.noteInput,
            editingEntry = form.editingEntry,
            weightError = form.weightError,
            dateError = form.dateError,
            selectedRange = range,
            visibleChartPoints = visible,
            chartScale = scale,
            chartSummary = summary,
            historyEntries = entries.sortedByDescending { it.date },
            profilePrompt = prompt
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WeightLogUiState(
            weightUnit = appSettings.profileSettings.value.weightUnit,
            todayEpochDay = currentTodayEpochDay(),
            selectedEpochDay = currentTodayEpochDay()
        )
    )

    fun onWeightInputChanged(value: String) {
        _formState.update {
            it.copy(
                weightInput = value,
                weightError = null
            )
        }
    }

    fun onDateSelected(epochDay: Long) {
        if (_formState.value.editingEntry != null) return
        val today = currentTodayEpochDay()
        val dateErr = if (WeightValidator.isFutureDate(epochDay, today)) {
            WeightInputError.FUTURE_DATE
        } else {
            null
        }
        _formState.update {
            it.copy(
                selectedEpochDay = epochDay,
                dateError = dateErr
            )
        }
    }

    fun onNoteInputChanged(value: String) {
        val capped = value.take(WeightValidator.MAX_NOTE_LENGTH)
        _formState.update { it.copy(noteInput = capped) }
    }

    fun onRangeSelected(range: WeightChartRange) {
        _selectedRange.value = range
    }

    fun startEditing(entry: WeightEntryEntity) {
        val unit = appSettings.profileSettings.value.weightUnit
        _formState.value = WeightFormState(
            weightInput = WeightFormatter.formatForEditInput(entry.weightKg, unit),
            selectedEpochDay = entry.date,
            noteInput = entry.note.orEmpty(),
            editingEntry = entry,
            weightError = null,
            dateError = null
        )
    }

    fun cancelEditing() {
        _formState.value = WeightFormState(selectedEpochDay = currentTodayEpochDay())
    }

    fun saveEntry() {
        val form = _formState.value
        val unit = appSettings.profileSettings.value.weightUnit
        val today = currentTodayEpochDay()
        val editing = form.editingEntry

        val weightResult = WeightValidator.validateWeightInput(form.weightInput, unit)
        val dateInvalid = editing == null && WeightValidator.isFutureDate(form.selectedEpochDay, today)

        if (weightResult is WeightValidationResult.Invalid || dateInvalid) {
            _formState.update {
                it.copy(
                    weightError = (weightResult as? WeightValidationResult.Invalid)?.error,
                    dateError = if (dateInvalid) WeightInputError.FUTURE_DATE else null
                )
            }
            return
        }

        val weightKg = (weightResult as WeightValidationResult.Valid).weightKg
        val sanitizedNote = WeightValidator.sanitizeNote(form.noteInput)

        viewModelScope.launch {
            val savedEpochDay = if (editing != null) {
                repository.updateWeightAndNote(editing.id, weightKg, sanitizedNote)
                editing.date
            } else {
                repository.upsertByDate(
                    date = form.selectedEpochDay,
                    weightKg = weightKg,
                    note = sanitizedNote,
                    createdAt = clock.millis()
                )
                form.selectedEpochDay
            }

            _formState.value = WeightFormState(selectedEpochDay = currentTodayEpochDay())

            val latestEntry = repository.getLatestSync()
            _profilePrompt.value = WeightProfileLinkHelper.evaluatePrompt(
                savedWeightKg = weightKg,
                savedEpochDay = savedEpochDay,
                latestEpochDay = latestEntry?.date,
                profileSettings = appSettings.profileSettings.value,
                storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
            )

            _events.send(
                if (editing != null) WeightLogEvent.Updated else WeightLogEvent.Saved(savedEpochDay)
            )
        }
    }

    fun deleteEntry(entry: WeightEntryEntity) {
        if (_formState.value.editingEntry?.id == entry.id) {
            cancelEditing()
        }
        viewModelScope.launch {
            repository.deleteById(entry.id)
            _events.send(WeightLogEvent.Deleted(entry))
        }
    }

    fun undoDelete(entry: WeightEntryEntity) {
        viewModelScope.launch {
            val restored = repository.restoreIfDateVacant(entry)
            if (restored) {
                _events.send(WeightLogEvent.Restored)
            }
        }
    }

    fun confirmProfileWeightUpdate() {
        val prompt = _profilePrompt.value ?: return
        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)
        _profilePrompt.value = null
    }

    fun dismissProfileWeightPrompt() {
        _profilePrompt.value = null
    }
}
