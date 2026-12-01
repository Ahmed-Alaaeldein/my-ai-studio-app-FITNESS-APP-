package com.example.workouts.ui

import android.content.Context
import android.media.MediaPlayer
import android.view.Surface
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.Lifecycle
import java.io.FileNotFoundException

/**
 * Computes the largest size fitting inside ([containerW], [containerH]) while preserving
 * the aspect ratio of ([videoW], [videoH]). Zero or negative inputs return the container size.
 */
fun fitInside(containerW: Int, containerH: Int, videoW: Int, videoH: Int): Size {
    if (containerW <= 0 || containerH <= 0 || videoW <= 0 || videoH <= 0) {
        return Size(containerW.toFloat(), containerH.toFloat())
    }
    val cw = containerW.toDouble()
    val ch = containerH.toDouble()
    val vw = videoW.toDouble()
    val vh = videoH.toDouble()
    val scale = minOf(cw / vw, ch / vh)
    val fittedW = (vw * scale).toFloat().coerceAtMost(containerW.toFloat())
    val fittedH = (vh * scale).toFloat().coerceAtMost(containerH.toFloat())
    return Size(fittedW, fittedH)
}

interface VideoPlayerHandle {
    fun setAssetDataSource(context: Context, assetPath: String)
    fun setSurface(surface: Surface?)
    fun setVolume(leftVolume: Float, rightVolume: Float)
    fun setLooping(looping: Boolean)
    fun setOnPreparedListener(listener: () -> Unit)
    fun setOnVideoSizeChangedListener(listener: (width: Int, height: Int) -> Unit)
    fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean)
    fun prepareAsync()
    fun start()
    fun pause()
    fun release()
}

class RealVideoPlayerHandle(
    private val mediaPlayer: MediaPlayer = MediaPlayer()
) : VideoPlayerHandle {

    override fun setAssetDataSource(context: Context, assetPath: String) {
        val afd = context.assets.openFd(assetPath)
        try {
            mediaPlayer.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        } finally {
            afd.close()
        }
    }

    override fun setSurface(surface: Surface?) {
        mediaPlayer.setSurface(surface)
    }

    override fun setVolume(leftVolume: Float, rightVolume: Float) {
        mediaPlayer.setVolume(leftVolume, rightVolume)
    }

    override fun setLooping(looping: Boolean) {
        mediaPlayer.isLooping = looping
    }

    override fun setOnPreparedListener(listener: () -> Unit) {
        mediaPlayer.setOnPreparedListener { listener() }
    }

    override fun setOnVideoSizeChangedListener(listener: (width: Int, height: Int) -> Unit) {
        mediaPlayer.setOnVideoSizeChangedListener { _, width, height ->
            listener(width, height)
        }
    }

    override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean) {
        mediaPlayer.setOnErrorListener { _, what, extra -> listener(what, extra) }
    }

    override fun prepareAsync() {
        mediaPlayer.prepareAsync()
    }

    override fun start() {
        mediaPlayer.start()
    }

    override fun pause() {
        mediaPlayer.pause()
    }

    override fun release() {
        mediaPlayer.release()
    }
}

class VideoPlaybackAdapter(
    private val player: VideoPlayerHandle,
    private val onVideoSizeChanged: (width: Int, height: Int) -> Unit = { _, _ -> },
    private val onError: () -> Unit = {}
) : GifPlaybackController {

    var prepared: Boolean = false
        private set

    var surfaceReady: Boolean = false
        private set

    var resumed: Boolean = false
        private set

    var playing: Boolean = false
        private set

    var released: Boolean = false
        private set

    var hasError: Boolean = false
        private set

    init {
        try {
            player.setOnPreparedListener { onPrepared() }
            player.setOnVideoSizeChangedListener { width, height ->
                if (!released && !hasError) {
                    onVideoSizeChanged(width, height)
                }
            }
            player.setOnErrorListener { _, _ ->
                failAndRelease()
                true
            }
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    fun prepare(context: Context, assetPath: String) {
        if (released || hasError) return
        try {
            player.setVolume(0f, 0f)
            player.setLooping(true)
            player.setAssetDataSource(context, assetPath)
            player.prepareAsync()
        } catch (_: FileNotFoundException) {
            failAndRelease()
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    fun prepareAsyncOnly() {
        if (released || hasError) return
        try {
            player.setVolume(0f, 0f)
            player.setLooping(true)
            player.prepareAsync()
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    fun onPrepared() {
        if (released || hasError) return
        prepared = true
        startIfReady()
    }

    fun onSurfaceAvailable(surface: Surface? = null) {
        if (released || hasError) return
        try {
            player.setSurface(surface)
            surfaceReady = true
            startIfReady()
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    fun onSurfaceDestroyed() {
        surfaceReady = false
        if (released || hasError) return
        try {
            if (prepared && playing) {
                player.pause()
                playing = false
            }
            player.setSurface(null)
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    fun onLifecycleEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_RESUME -> start()
            Lifecycle.Event.ON_PAUSE -> stop()
            Lifecycle.Event.ON_DESTROY -> clear()
            else -> Unit
        }
    }

    override fun start() {
        if (released || hasError) return
        resumed = true
        startIfReady()
    }

    override fun stop() {
        if (released || hasError) return
        resumed = false
        pauseIfPlaying()
    }

    override fun clear() {
        releaseOnce()
    }

    fun dispose() {
        releaseOnce()
    }

    private fun startIfReady() {
        if (released || hasError || !prepared || !surfaceReady || !resumed || playing) return
        try {
            player.start()
            playing = true
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    private fun pauseIfPlaying() {
        if (released || hasError || !prepared || !playing) return
        try {
            player.pause()
            playing = false
        } catch (_: IllegalStateException) {
            failAndRelease()
        } catch (_: Exception) {
            failAndRelease()
        }
    }

    private fun failAndRelease() {
        if (!hasError) {
            hasError = true
            onError()
        }
        releaseOnce()
    }

    private fun releaseOnce() {
        if (released) return
        released = true
        resumed = false
        playing = false
        prepared = false
        surfaceReady = false
        try {
            player.release()
        } catch (_: IllegalStateException) {
        } catch (_: Exception) {
        }
    }
}
