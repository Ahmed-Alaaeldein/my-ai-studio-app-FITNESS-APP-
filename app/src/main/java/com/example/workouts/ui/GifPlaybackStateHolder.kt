package com.example.workouts.ui

import androidx.lifecycle.Lifecycle

/**
 * Controller interface abstracting actual GIF animation playback operations.
 * Allows decoupling Compose/Robolectric lifecycle unit tests from platform drawable objects.
 */
interface GifPlaybackController {
    fun start()
    fun stop()
    fun clear()
}

/**
 * Single source of truth for GIF playback lifecycle and controller delegation.
 */
class GifPlaybackStateHolder(
    private var controller: GifPlaybackController? = null
) {
    var isPlaying: Boolean = false
        private set

    var isDisposed: Boolean = false
        private set

    fun attachController(controller: GifPlaybackController?) {
        this.controller = controller
        if (isPlaying && !isDisposed) {
            this.controller?.start()
        }
    }

    fun onLifecycleEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_RESUME -> {
                if (!isDisposed) {
                    isPlaying = true
                    controller?.start()
                }
            }
            Lifecycle.Event.ON_PAUSE -> {
                isPlaying = false
                controller?.stop()
            }
            Lifecycle.Event.ON_DESTROY -> {
                isPlaying = false
                isDisposed = true
                controller?.stop()
                controller?.clear()
            }
            else -> {}
        }
    }

    fun dispose() {
        isPlaying = false
        isDisposed = true
        controller?.stop()
        controller?.clear()
    }
}
