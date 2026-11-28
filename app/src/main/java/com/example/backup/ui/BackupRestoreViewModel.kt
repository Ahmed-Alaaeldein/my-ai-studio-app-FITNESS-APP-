package com.example.backup.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.backup.data.BackupRestoreGateway
import com.example.backup.data.CancellationExceptionWithCleanup
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupProgress
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BackupRestoreUiState(
    val lastBackupTimestampMs: Long = 0L,
    val hasUndoSafetyCopy: Boolean = false,
    val activeProgress: BackupProgress? = null,
    val pendingConfirmation: BackupSummary? = null,
    val showUndoConfirmDialog: Boolean = false,
    val lastOutcome: BackupOutcome = BackupOutcome.Idle
) {
    val isBusy: Boolean
        get() = activeProgress != null
}

class BackupRestoreViewModel(
    private val gateway: BackupRestoreGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BackupRestoreUiState(
            lastBackupTimestampMs = gateway.lastBackupTimestampMs.value,
            hasUndoSafetyCopy = gateway.hasUndoSafetyCopy.value
        )
    )
    val uiState: StateFlow<BackupRestoreUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            gateway.lastBackupTimestampMs.collect { ts ->
                _uiState.update { it.copy(lastBackupTimestampMs = ts) }
            }
        }
        viewModelScope.launch {
            gateway.hasUndoSafetyCopy.collect { hasCopy ->
                _uiState.update { it.copy(hasUndoSafetyCopy = hasCopy) }
            }
        }
    }

    fun suggestedBackupFileName(): String = gateway.suggestedBackupFileName()

    fun dismissOutcome() {
        _uiState.update { it.copy(lastOutcome = BackupOutcome.Idle) }
    }

    fun onCreateDocumentResult(uri: Uri?) {
        if (uri == null || _uiState.value.isBusy) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeProgress = BackupProgress.CreatingSnapshot,
                    lastOutcome = BackupOutcome.Idle
                )
            }
            try {
                val outcome = gateway.createBackup(uri) { progress ->
                    _uiState.update { it.copy(activeProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = outcome
                    )
                }
            } catch (ce: CancellationExceptionWithCleanup) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.BackupCancelled(ce.cleanedUpPartialFile)
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.BackupCancelled(cleanedUpPartialFile = false)
                    )
                }
            }
        }
    }

    fun onOpenDocumentResult(uri: Uri?) {
        if (uri == null || _uiState.value.isBusy) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeProgress = BackupProgress.ReadingAndValidating,
                    pendingConfirmation = null,
                    lastOutcome = BackupOutcome.Idle
                )
            }
            try {
                val fallback = gateway.suggestedBackupFileName()
                val displayName = gateway.resolveDisplayName(uri, fallback)
                val summary = gateway.validateBackup(uri, displayName) { progress ->
                    _uiState.update { it.copy(activeProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        pendingConfirmation = summary
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(activeProgress = null, pendingConfirmation = null) }
            } catch (bre: BackupRestoreException) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        pendingConfirmation = null,
                        lastOutcome = BackupOutcome.Failure(bre.reason, bre.message, bre)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        pendingConfirmation = null,
                        lastOutcome = BackupOutcome.Failure(BackupErrorReason.IO_ERROR, e.message, e)
                    )
                }
            }
        }
    }

    fun dismissRestoreConfirmation() {
        _uiState.update { it.copy(pendingConfirmation = null) }
    }

    fun confirmPendingRestore() {
        val summary = _uiState.value.pendingConfirmation ?: return
        if (_uiState.value.isBusy) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingConfirmation = null,
                    activeProgress = BackupProgress.CreatingSafetyCopy,
                    lastOutcome = BackupOutcome.Idle
                )
            }
            try {
                gateway.stageValidatedRestore(summary) { progress ->
                    _uiState.update { it.copy(activeProgress = progress) }
                }
                _uiState.update { it.copy(activeProgress = null) }
                gateway.restartAfterStaging()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(activeProgress = null) }
            } catch (bre: BackupRestoreException) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.Failure(bre.reason, bre.message, bre)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.Failure(BackupErrorReason.IO_ERROR, e.message, e)
                    )
                }
            }
        }
    }

    fun requestUndoConfirm() {
        if (_uiState.value.isBusy || !_uiState.value.hasUndoSafetyCopy) return
        _uiState.update { it.copy(showUndoConfirmDialog = true, lastOutcome = BackupOutcome.Idle) }
    }

    fun dismissUndoConfirm() {
        _uiState.update { it.copy(showUndoConfirmDialog = false) }
    }

    fun confirmUndoRestore() {
        if (_uiState.value.isBusy) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showUndoConfirmDialog = false,
                    activeProgress = BackupProgress.PreparingUndo,
                    lastOutcome = BackupOutcome.Idle
                )
            }
            try {
                gateway.stageUndoRestore { progress ->
                    _uiState.update { it.copy(activeProgress = progress) }
                }
                _uiState.update { it.copy(activeProgress = null) }
                gateway.restartAfterStaging()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(activeProgress = null) }
            } catch (bre: BackupRestoreException) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.Failure(bre.reason, bre.message, bre)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        activeProgress = null,
                        lastOutcome = BackupOutcome.Failure(BackupErrorReason.IO_ERROR, e.message, e)
                    )
                }
            }
        }
    }

    fun clearUndoSafetyCopy() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            gateway.clearUndoSafetyCopy()
            _uiState.update { it.copy(lastOutcome = BackupOutcome.UndoCopyCleared) }
        }
    }

    fun cancelActiveOperation() {
        activeJob?.cancel()
    }

    override fun onCleared() {
        activeJob?.cancel()
        super.onCleared()
    }
}
