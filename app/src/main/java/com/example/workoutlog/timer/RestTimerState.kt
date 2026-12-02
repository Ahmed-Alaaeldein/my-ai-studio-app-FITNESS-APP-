package com.example.workoutlog.timer

import java.util.Locale

sealed class RestTimerState {
    data object Idle : RestTimerState()
    data class Running(val endsAtMillis: Long, val totalSeconds: Int) : RestTimerState()
    data object Finished : RestTimerState()
}

sealed class RestTimerUiSnapshot {
    data object Idle : RestTimerUiSnapshot()
    data class Running(val remainingSeconds: Int, val totalSeconds: Int) : RestTimerUiSnapshot()
    data object Finished : RestTimerUiSnapshot()
}

fun formatRestTime(totalSeconds: Int): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val minutes = safeSeconds / 60
    val seconds = safeSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}
