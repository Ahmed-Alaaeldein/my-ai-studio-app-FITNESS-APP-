package com.example.workoutlog.timer

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

interface RestTimerVibrator {
    fun vibrateRestOver()
}

object NoOpRestTimerVibrator : RestTimerVibrator {
    override fun vibrateRestOver() = Unit
}

class AndroidRestTimerVibrator(private val context: Context) : RestTimerVibrator {
    @Suppress("DEPRECATION")
    override fun vibrateRestOver() {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(
            longArrayOf(0L, 250L, 120L, 250L),
            -1
        )
        vibrator.vibrate(effect)
    }
}
