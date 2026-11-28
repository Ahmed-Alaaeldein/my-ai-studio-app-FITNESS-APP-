package com.example.healthconnect.domain

import java.text.NumberFormat
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

enum class HealthConnectMetric {
    STEPS,
    ACTIVE_CALORIES_BURNED
}

data class HealthConnectTodayTotals(
    val steps: Long?,
    val activeCaloriesKcal: Double?,
    val dataOrigins: List<String>,
    val readTimestamp: Instant
)

data class TodayTimeWindow(
    val startTime: Instant,
    val endTime: Instant
)

sealed interface HealthConnectUiState {
    data object NotAvailableOnDevice : HealthConnectUiState

    data object UpdateRequired : HealthConnectUiState

    data class NeedsPermission(
        val isLoading: Boolean = false
    ) : HealthConnectUiState

    data class PermissionDenied(
        val missingPermissions: Set<HealthConnectMetric>,
        val isLoading: Boolean = false
    ) : HealthConnectUiState

    data class LoadedWithData(
        val totals: HealthConnectTodayTotals,
        val isLoading: Boolean = false
    ) : HealthConnectUiState

    data class NoDataToday(
        val readTimestamp: Instant,
        val isLoading: Boolean = false
    ) : HealthConnectUiState

    data class ReadError(
        val isLoading: Boolean = false
    ) : HealthConnectUiState
}

fun HealthConnectUiState.withLoading(loading: Boolean): HealthConnectUiState = when (this) {
    HealthConnectUiState.NotAvailableOnDevice -> this
    HealthConnectUiState.UpdateRequired -> this
    is HealthConnectUiState.NeedsPermission -> copy(isLoading = loading)
    is HealthConnectUiState.PermissionDenied -> copy(isLoading = loading)
    is HealthConnectUiState.LoadedWithData -> copy(isLoading = loading)
    is HealthConnectUiState.NoDataToday -> copy(isLoading = loading)
    is HealthConnectUiState.ReadError -> copy(isLoading = loading)
}

fun HealthConnectUiState.isLoadingState(): Boolean = when (this) {
    HealthConnectUiState.NotAvailableOnDevice -> false
    HealthConnectUiState.UpdateRequired -> false
    is HealthConnectUiState.NeedsPermission -> isLoading
    is HealthConnectUiState.PermissionDenied -> isLoading
    is HealthConnectUiState.LoadedWithData -> isLoading
    is HealthConnectUiState.NoDataToday -> isLoading
    is HealthConnectUiState.ReadError -> isLoading
}

fun computeTodayTimeWindow(clock: Clock, zoneId: ZoneId): TodayTimeWindow {
    val nowInstant = clock.instant()
    val todayLocalDate = nowInstant.atZone(zoneId).toLocalDate()
    val startInstant = todayLocalDate.atStartOfDay(zoneId).toInstant()
    val safeEnd = if (nowInstant.isBefore(startInstant)) startInstant else nowInstant
    return TodayTimeWindow(startTime = startInstant, endTime = safeEnd)
}

fun formatStepsCount(steps: Long, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(steps)

fun formatActiveCaloriesNumber(kcal: Double, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(kcal.roundToLong())

fun formatUpdatedTime(
    instant: Instant,
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault()
): String = DateTimeFormatter.ofPattern("HH:mm", locale).format(instant.atZone(zoneId))

const val HEALTH_CONNECT_PLAY_STORE_URI =
    "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
