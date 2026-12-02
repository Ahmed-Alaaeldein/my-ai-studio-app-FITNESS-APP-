package com.example.workoutlog.timer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect

@Composable
fun rememberRestTimerResumedState(
    restTimer: RestTimerController?,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
): State<Boolean> {
    val isResumedState = remember(restTimer, lifecycleOwner) {
        mutableStateOf(false)
    }

    DisposableEffect(restTimer, lifecycleOwner) {
        restTimer?.syncExpired(allowVibrate = false)
        isResumedState.value = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> isResumedState.value = false
                Lifecycle.Event.ON_RESUME -> {
                    restTimer?.syncExpired(allowVibrate = false)
                    isResumedState.value = true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isResumedState.value = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return isResumedState
}

@Composable
fun RestTimerAlertHost(
    restTimer: RestTimerController?,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
) {
    if (restTimer == null) return
    val isResumed by rememberRestTimerResumedState(restTimer, lifecycleOwner)
    LaunchedEffect(restTimer, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            restTimer.observeCountdown(isResumed = { isResumed }).collect()
        }
    }
}
