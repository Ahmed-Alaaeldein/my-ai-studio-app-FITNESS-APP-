package com.example.workoutlog.timer

import android.os.SystemClock

interface TimeSource {
    fun elapsedRealtime(): Long
}

object SystemTimeSource : TimeSource {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}
