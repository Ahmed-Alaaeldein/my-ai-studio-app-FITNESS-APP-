package com.example.healthconnect.ui

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.healthconnect.domain.HealthConnectAvailability
import com.example.healthconnect.domain.HealthConnectGateway
import com.example.healthconnect.domain.HealthConnectMetric
import com.example.healthconnect.domain.HealthConnectUiState
import com.example.healthconnect.domain.computeTodayTimeWindow
import com.example.healthconnect.domain.withLoading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId

class HealthConnectViewModel(
    private val gateway: HealthConnectGateway,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
) : ViewModel() {

    private val _uiState = MutableStateFlow<HealthConnectUiState>(
        HealthConnectUiState.NeedsPermission(isLoading = false)
    )
    val uiState: StateFlow<HealthConnectUiState> = _uiState.asStateFlow()

    private var hasPermissionDenial = false
    private var refreshJob: Job? = null

    fun requiredPermissions(): Set<String> = gateway.requiredPermissions()

    fun createPermissionRequestContract(): ActivityResultContract<Set<String>, Set<String>> =
        gateway.createPermissionRequestContract()

    fun createHealthConnectSettingsIntent(): Intent =
        gateway.createHealthConnectSettingsIntent()

    fun onScreenActive() {
        refresh()
    }

    fun onPermissionResult(grantedPermissions: Set<String>) {
        val missing = computeMissingMetrics(grantedPermissions)
        if (missing.isNotEmpty()) {
            hasPermissionDenial = true
            refreshJob?.cancel()
            _uiState.value = HealthConnectUiState.PermissionDenied(
                missingPermissions = missing,
                isLoading = false
            )
            return
        }
        hasPermissionDenial = false
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        _uiState.value = _uiState.value.withLoading(true)
        refreshJob = viewModelScope.launch {
            try {
                when (gateway.getAvailability()) {
                    HealthConnectAvailability.UNAVAILABLE -> {
                        _uiState.value = HealthConnectUiState.NotAvailableOnDevice
                        return@launch
                    }
                    HealthConnectAvailability.UPDATE_REQUIRED -> {
                        _uiState.value = HealthConnectUiState.UpdateRequired
                        return@launch
                    }
                    HealthConnectAvailability.AVAILABLE -> Unit
                }

                val granted = try {
                    gateway.getGrantedPermissions()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    hasPermissionDenial = true
                    _uiState.value = HealthConnectUiState.PermissionDenied(
                        missingPermissions = setOf(
                            HealthConnectMetric.STEPS,
                            HealthConnectMetric.ACTIVE_CALORIES_BURNED
                        ),
                        isLoading = false
                    )
                    return@launch
                } catch (_: Exception) {
                    _uiState.value = HealthConnectUiState.ReadError(isLoading = false)
                    return@launch
                }

                val missing = computeMissingMetrics(granted)
                if (missing.isNotEmpty()) {
                    val partialGrant = granted.any { it in gateway.requiredPermissions() }
                    _uiState.value = if (partialGrant || hasPermissionDenial) {
                        HealthConnectUiState.PermissionDenied(
                            missingPermissions = missing,
                            isLoading = false
                        )
                    } else {
                        HealthConnectUiState.NeedsPermission(isLoading = false)
                    }
                    return@launch
                }

                hasPermissionDenial = false
                val window = computeTodayTimeWindow(clock = clock, zoneId = zoneIdProvider())
                val totals = gateway.readTodayTotals(
                    startTime = window.startTime,
                    endTime = window.endTime
                )
                val normalizedOrigins = totals.dataOrigins
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                if (totals.steps == null && totals.activeCaloriesKcal == null) {
                    _uiState.value = HealthConnectUiState.NoDataToday(
                        readTimestamp = totals.readTimestamp,
                        isLoading = false
                    )
                } else {
                    _uiState.value = HealthConnectUiState.LoadedWithData(
                        totals = totals.copy(dataOrigins = normalizedOrigins),
                        isLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                hasPermissionDenial = true
                val missingAfterError = runCatching {
                    computeMissingMetrics(gateway.getGrantedPermissions())
                }.getOrElse {
                    setOf(
                        HealthConnectMetric.STEPS,
                        HealthConnectMetric.ACTIVE_CALORIES_BURNED
                    )
                }.ifEmpty {
                    setOf(
                        HealthConnectMetric.STEPS,
                        HealthConnectMetric.ACTIVE_CALORIES_BURNED
                    )
                }
                _uiState.value = HealthConnectUiState.PermissionDenied(
                    missingPermissions = missingAfterError,
                    isLoading = false
                )
            } catch (_: Exception) {
                _uiState.value = HealthConnectUiState.ReadError(isLoading = false)
            }
        }
    }

    private fun computeMissingMetrics(grantedPermissions: Set<String>): Set<HealthConnectMetric> =
        buildSet {
            if (gateway.stepsPermission() !in grantedPermissions) {
                add(HealthConnectMetric.STEPS)
            }
            if (gateway.activeCaloriesPermission() !in grantedPermissions) {
                add(HealthConnectMetric.ACTIVE_CALORIES_BURNED)
            }
        }
}
