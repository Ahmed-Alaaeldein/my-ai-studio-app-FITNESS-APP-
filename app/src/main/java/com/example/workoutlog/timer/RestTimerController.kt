package com.example.workoutlog.timer

import com.example.settings.data.AppSettings
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil

interface RestTimerController {
    val state: StateFlow<RestTimerState>

    fun start(seconds: Int? = null)

    fun addSeconds(deltaSeconds: Int, allowVibrate: Boolean = true)

    fun stop()

    fun dismissFinished()

    fun syncExpired(allowVibrate: Boolean = false): RestTimerState

    fun observeCountdown(
        isResumed: () -> Boolean = { true },
        tickMillis: Long = DEFAULT_TICK_MILLIS
    ): Flow<RestTimerUiSnapshot>

    companion object {
        const val MIN_SECONDS = 5
        const val MAX_SECONDS = 600
        const val DEFAULT_TICK_MILLIS = 250L
    }
}

class DefaultRestTimerController(
    private val appSettings: AppSettings,
    private val timeSource: TimeSource = SystemTimeSource,
    private val vibrator: RestTimerVibrator = NoOpRestTimerVibrator
) : RestTimerController {

    private val lock = Any()
    private val _state = MutableStateFlow<RestTimerState>(RestTimerState.Idle)
    override val state: StateFlow<RestTimerState> = _state.asStateFlow()

    override fun start(seconds: Int?) {
        val targetSeconds = (seconds ?: appSettings.restTimerDefaultSeconds.value)
            .coerceIn(RestTimerController.MIN_SECONDS, RestTimerController.MAX_SECONDS)
        val endsAtMillis = timeSource.elapsedRealtime() + targetSeconds * 1000L
        synchronized(lock) {
            _state.value = RestTimerState.Running(
                endsAtMillis = endsAtMillis,
                totalSeconds = targetSeconds
            )
        }
    }

    override fun addSeconds(deltaSeconds: Int, allowVibrate: Boolean) {
        var shouldVibrate = false
        synchronized(lock) {
            val current = _state.value as? RestTimerState.Running ?: return
            val now = timeSource.elapsedRealtime()
            val currentRemainingMillis = current.endsAtMillis - now
            if (currentRemainingMillis <= 0L) {
                _state.value = RestTimerState.Finished
                shouldVibrate = allowVibrate && appSettings.restTimerVibrate.value
            } else {
                val minMillis = RestTimerController.MIN_SECONDS * 1000L
                val maxMillis = RestTimerController.MAX_SECONDS * 1000L
                val candidateRemainingMillis = currentRemainingMillis + deltaSeconds * 1000L
                if ((deltaSeconds <= -15 && candidateRemainingMillis < minMillis) ||
                    candidateRemainingMillis <= 0L
                ) {
                    _state.value = RestTimerState.Finished
                    shouldVibrate = allowVibrate && appSettings.restTimerVibrate.value
                } else {
                    val clampedRemainingMillis = candidateRemainingMillis.coerceIn(minMillis, maxMillis)
                    val newEndsAtMillis = now + clampedRemainingMillis
                    val remainingSecCeiling = ceil(clampedRemainingMillis / 1000.0).toInt()
                    val newTotalSeconds = (current.totalSeconds + deltaSeconds)
                        .coerceAtLeast(remainingSecCeiling)
                        .coerceIn(RestTimerController.MIN_SECONDS, RestTimerController.MAX_SECONDS)
                    _state.value = RestTimerState.Running(
                        endsAtMillis = newEndsAtMillis,
                        totalSeconds = newTotalSeconds
                    )
                }
            }
        }
        if (shouldVibrate) {
            vibrator.vibrateRestOver()
        }
    }

    override fun stop() {
        synchronized(lock) {
            _state.value = RestTimerState.Idle
        }
    }

    override fun dismissFinished() {
        synchronized(lock) {
            if (_state.value is RestTimerState.Finished) {
                _state.value = RestTimerState.Idle
            }
        }
    }

    override fun syncExpired(allowVibrate: Boolean): RestTimerState {
        var shouldVibrate = false
        val result = synchronized(lock) {
            val current = _state.value
            if (current is RestTimerState.Running && timeSource.elapsedRealtime() >= current.endsAtMillis) {
                _state.value = RestTimerState.Finished
                shouldVibrate = allowVibrate && appSettings.restTimerVibrate.value
            }
            _state.value
        }
        if (shouldVibrate) {
            vibrator.vibrateRestOver()
        }
        return result
    }

    override fun observeCountdown(
        isResumed: () -> Boolean,
        tickMillis: Long
    ): Flow<RestTimerUiSnapshot> = flow {
        while (currentCoroutineContext().isActive) {
            val current = syncExpired(allowVibrate = isResumed())
            when (current) {
                RestTimerState.Idle -> {
                    emit(RestTimerUiSnapshot.Idle)
                    _state.first { it !== current }
                }
                RestTimerState.Finished -> {
                    emit(RestTimerUiSnapshot.Finished)
                    _state.first { it !== current }
                }
                is RestTimerState.Running -> {
                    val remainingMillis = (current.endsAtMillis - timeSource.elapsedRealtime()).coerceAtLeast(1L)
                    val remainingSeconds = ceil(remainingMillis / 1000.0).toInt().coerceAtLeast(1)
                    emit(
                        RestTimerUiSnapshot.Running(
                            remainingSeconds = remainingSeconds,
                            totalSeconds = current.totalSeconds
                        )
                    )
                    withTimeoutOrNull(tickMillis) {
                        _state.first { it !== current }
                    }
                }
            }
        }
    }.distinctUntilChanged()
}
