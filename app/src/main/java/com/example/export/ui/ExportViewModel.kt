package com.example.export.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.export.domain.ExportAvailability
import com.example.export.domain.ExportDataGatherer
import com.example.export.domain.ExportDatasetType
import com.example.export.domain.ExportDatePreset
import com.example.export.domain.ExportDateRange
import com.example.export.domain.ExportOutcome
import com.example.export.domain.ExportProgress
import com.example.export.domain.PendingExportRequest
import com.example.workouts.ui.bodymap.loadFigureAsset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate

interface ExportSinkOpener {
    fun resolveDisplayName(uri: Uri, fallbackFileName: String): String
    fun openOutputStream(uri: Uri): OutputStream?
    fun deletePartialFile(uri: Uri): Boolean
}

class AndroidExportSinkOpener(
    private val contentResolver: ContentResolver
) : ExportSinkOpener {

    override fun resolveDisplayName(uri: Uri, fallbackFileName: String): String {
        return try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                } else {
                    null
                }
            } ?: fallbackFileName
        } catch (_: Exception) {
            fallbackFileName
        }
    }

    override fun openOutputStream(uri: Uri): OutputStream? {
        return contentResolver.openOutputStream(uri, "wt")
    }

    override fun deletePartialFile(uri: Uri): Boolean {
        return try {
            DocumentsContract.deleteDocument(contentResolver, uri)
        } catch (_: Exception) {
            false
        }
    }
}

data class ExportUiState(
    val selectedPreset: ExportDatePreset = ExportDatePreset.LAST_30_DAYS,
    val customStartDate: LocalDate,
    val customEndDate: LocalDate,
    val effectiveRange: ExportDateRange,
    val isCustomRangeInvalid: Boolean = false,
    val includeEmptyDays: Boolean = false,
    val availability: ExportAvailability = ExportAvailability(isLoading = true),
    val activeProgress: ExportProgress? = null,
    val pendingRequest: PendingExportRequest? = null,
    val lastOutcome: ExportOutcome = ExportOutcome.Idle
) {
    val isExporting: Boolean
        get() = activeProgress != null

    fun canExport(datasetType: ExportDatasetType): Boolean {
        if (isExporting || isCustomRangeInvalid || availability.isLoading || !effectiveRange.isValid) {
            return false
        }
        return when (datasetType) {
            ExportDatasetType.NUTRITION_ENTRIES,
            ExportDatasetType.NUTRITION_DAILY_TOTALS -> availability.hasNutritionEntries
            ExportDatasetType.WORKOUT_SESSIONS -> availability.hasWorkoutSessions
            ExportDatasetType.WORKOUT_SETS -> availability.hasWorkoutSets
            ExportDatasetType.PRINTABLE_PDF_REPORT ->
                availability.hasNutritionEntries || availability.hasWorkoutSessions
        }
    }
}

class ExportViewModel(
    private val application: Application,
    private val gatherer: ExportDataGatherer,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val sinkOpener: ExportSinkOpener = AndroidExportSinkOpener(application.contentResolver),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val initialToday: LocalDate = LocalDate.now(clock)

    private val _uiState = MutableStateFlow(
        ExportUiState(
            selectedPreset = ExportDatePreset.LAST_30_DAYS,
            customStartDate = initialToday.minusDays(29),
            customEndDate = initialToday,
            effectiveRange = ExportDateRange(initialToday.minusDays(29), initialToday),
            availability = ExportAvailability(isLoading = true)
        )
    )
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()

    private var availabilityJob: Job? = null
    private var exportJob: Job? = null

    init {
        refreshAvailability()
    }

    fun selectPreset(preset: ExportDatePreset) {
        val current = _uiState.value
        if (current.selectedPreset == preset && preset != ExportDatePreset.CUSTOM) return
        val newRange = if (preset == ExportDatePreset.ALL_TIME) {
            computeAllTimeDisplayRange(current.availability, LocalDate.now(clock))
        } else {
            gatherer.resolveFixedPresetRange(preset, current.customStartDate, current.customEndDate)
        }
        _uiState.update {
            it.copy(
                selectedPreset = preset,
                effectiveRange = newRange,
                isCustomRangeInvalid = !newRange.isValid
            )
        }
        refreshAvailability()
    }

    fun setCustomStartDate(startDate: LocalDate) {
        val current = _uiState.value
        val newRange = ExportDateRange(startDate, current.customEndDate)
        _uiState.update {
            it.copy(
                selectedPreset = ExportDatePreset.CUSTOM,
                customStartDate = startDate,
                effectiveRange = newRange,
                isCustomRangeInvalid = !newRange.isValid
            )
        }
        refreshAvailability()
    }

    fun setCustomEndDate(endDate: LocalDate) {
        val current = _uiState.value
        val newRange = ExportDateRange(current.customStartDate, endDate)
        _uiState.update {
            it.copy(
                selectedPreset = ExportDatePreset.CUSTOM,
                customEndDate = endDate,
                effectiveRange = newRange,
                isCustomRangeInvalid = !newRange.isValid
            )
        }
        refreshAvailability()
    }

    fun setIncludeEmptyDays(includeEmptyDays: Boolean) {
        _uiState.update { it.copy(includeEmptyDays = includeEmptyDays) }
    }

    fun dismissOutcome() {
        _uiState.update { it.copy(lastOutcome = ExportOutcome.Idle) }
    }

    fun refreshAvailability() {
        availabilityJob?.cancel()
        val snapshot = _uiState.value
        if (snapshot.selectedPreset == ExportDatePreset.CUSTOM && !snapshot.effectiveRange.isValid) {
            _uiState.update {
                it.copy(
                    isCustomRangeInvalid = true,
                    availability = ExportAvailability(isLoading = false)
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isCustomRangeInvalid = false,
                availability = it.availability.copy(isLoading = true)
            )
        }

        availabilityJob = viewModelScope.launch {
            val availability = gatherer.checkAvailability(
                preset = snapshot.selectedPreset,
                customStart = snapshot.customStartDate,
                customEnd = snapshot.customEndDate
            )
            _uiState.update { current ->
                val updatedRange = if (current.selectedPreset == ExportDatePreset.ALL_TIME) {
                    computeAllTimeDisplayRange(availability, LocalDate.now(clock))
                } else {
                    gatherer.resolveFixedPresetRange(
                        current.selectedPreset,
                        current.customStartDate,
                        current.customEndDate
                    )
                }
                current.copy(
                    effectiveRange = updatedRange,
                    isCustomRangeInvalid = !updatedRange.isValid,
                    availability = availability
                )
            }
        }
    }

    fun prepareExport(datasetType: ExportDatasetType): PendingExportRequest? {
        val state = _uiState.value
        if (!state.canExport(datasetType)) return null

        val resolvedRange = gatherer.resolveDatasetRange(
            datasetType = datasetType,
            preset = state.selectedPreset,
            customStart = state.customStartDate,
            customEnd = state.customEndDate,
            availability = state.availability
        )
        if (!resolvedRange.isValid) return null

        val request = PendingExportRequest(
            datasetType = datasetType,
            resolvedRange = resolvedRange,
            includeEmptyDays = if (datasetType == ExportDatasetType.NUTRITION_DAILY_TOTALS) {
                state.includeEmptyDays
            } else {
                false
            },
            suggestedFileName = datasetType.suggestedFileName(
                startDate = resolvedRange.startDate,
                endDate = resolvedRange.endDate
            )
        )
        _uiState.update {
            it.copy(
                pendingRequest = request,
                lastOutcome = ExportOutcome.Idle
            )
        }
        return request
    }

    fun onDocumentCreated(uri: Uri?) {
        val pending = _uiState.value.pendingRequest
        _uiState.update { it.copy(pendingRequest = null) }
        if (uri == null || pending == null) {
            return
        }

        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            val displayName = withContext(ioDispatcher) {
                sinkOpener.resolveDisplayName(uri, pending.suggestedFileName)
            }
            _uiState.update {
                it.copy(
                    activeProgress = ExportProgress(
                        datasetType = pending.datasetType,
                        fileName = displayName,
                        processedRows = 0,
                        totalEstimatedRows = 0
                    ),
                    lastOutcome = ExportOutcome.Idle
                )
            }

            var openedStream: OutputStream? = null
            var completed = false
            try {
                val result = withContext(ioDispatcher) {
                    val stream = sinkOpener.openOutputStream(uri)
                        ?: throw IOException("Unable to open destination file for writing")
                    openedStream = stream
                    gatherer.export(
                        request = pending,
                        outputStream = stream,
                        figureJsonLoader = { gender, side -> loadFigureAsset(application, gender, side) }
                    ) { progress ->
                        _uiState.update { current ->
                            current.copy(activeProgress = progress.copy(fileName = displayName))
                        }
                    }
                }
                withContext(NonCancellable + ioDispatcher) {
                    openedStream?.close()
                    openedStream = null
                }
                completed = true
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = ExportOutcome.Success(
                            datasetType = pending.datasetType,
                            fileName = displayName,
                            exportedRows = result.exportedRows,
                            missingFoodEntriesCount = result.missingFoodEntriesCount
                        )
                    )
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    val deleted = withContext(ioDispatcher) {
                        runCatching { openedStream?.close() }
                        openedStream = null
                        sinkOpener.deletePartialFile(uri)
                    }
                    _uiState.update {
                        it.copy(
                            activeProgress = null,
                            lastOutcome = ExportOutcome.Cancelled(
                                datasetType = pending.datasetType,
                                fileName = displayName,
                                cleanedUpPartialFile = deleted
                            )
                        )
                    }
                }
                throw ce
            } catch (e: Exception) {
                val deleted = withContext(NonCancellable + ioDispatcher) {
                    runCatching { openedStream?.close() }
                    openedStream = null
                    sinkOpener.deletePartialFile(uri)
                }
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = ExportOutcome.Failure(
                            datasetType = pending.datasetType,
                            fileName = displayName,
                            errorMessage = e.message,
                            cleanedUpPartialFile = deleted
                        )
                    )
                }
            } finally {
                if (!completed && openedStream != null) {
                    withContext(NonCancellable + ioDispatcher) {
                        runCatching { openedStream?.close() }
                        openedStream = null
                    }
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    private fun computeAllTimeDisplayRange(
        availability: ExportAvailability,
        today: LocalDate
    ): ExportDateRange {
        val earliestCandidates = listOfNotNull(
            availability.earliestNutritionDate,
            availability.earliestWorkoutDate
        )
        val latestCandidates = listOfNotNull(
            availability.latestNutritionDate,
            availability.latestWorkoutDate,
            today
        )
        val start = earliestCandidates.minOrNull() ?: today
        val end = latestCandidates.maxOrNull()?.let { maxOf(it, start) } ?: maxOf(today, start)
        return ExportDateRange(startDate = start, endDate = end)
    }

    override fun onCleared() {
        availabilityJob?.cancel()
        exportJob?.cancel()
        super.onCleared()
    }
}
