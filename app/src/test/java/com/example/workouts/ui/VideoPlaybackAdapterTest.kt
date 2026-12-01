package com.example.workouts.ui

import android.content.Context
import android.view.Surface
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPlaybackAdapterTest {

    private class FakeVideoPlayerHandle : VideoPlayerHandle {
        var preparedListener: (() -> Unit)? = null
        var sizeListener: ((Int, Int) -> Unit)? = null
        var errorListener: ((Int, Int) -> Boolean)? = null

        var prepareAsyncCalls = 0
        var startCalls = 0
        var pauseCalls = 0
        var releaseCalls = 0
        var surfaceCalls = 0
        var lastLeftVol: Float? = null
        var lastRightVol: Float? = null
        var lastLooping: Boolean? = null
        var throwOnStart: Boolean = false

        override fun setAssetDataSource(context: Context, assetPath: String) = Unit

        override fun setSurface(surface: Surface?) {
            surfaceCalls++
        }

        override fun setVolume(leftVolume: Float, rightVolume: Float) {
            lastLeftVol = leftVolume
            lastRightVol = rightVolume
        }

        override fun setLooping(looping: Boolean) {
            lastLooping = looping
        }

        override fun setOnPreparedListener(listener: () -> Unit) {
            preparedListener = listener
        }

        override fun setOnVideoSizeChangedListener(listener: (width: Int, height: Int) -> Unit) {
            sizeListener = listener
        }

        override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean) {
            errorListener = listener
        }

        override fun prepareAsync() {
            prepareAsyncCalls++
        }

        override fun start() {
            if (throwOnStart) throw IllegalStateException("bad state")
            startCalls++
        }

        override fun pause() {
            pauseCalls++
        }

        override fun release() {
            releaseCalls++
        }
    }

    @Test
    fun resumeBeforePreparedDoesNotStart() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)

        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)

        assertTrue(adapter.resumed)
        assertFalse(adapter.prepared)
        assertFalse(adapter.playing)
        assertEquals(0, player.startCalls)
        assertEquals(1, player.prepareAsyncCalls)
        assertEquals(0f, player.lastLeftVol)
        assertEquals(0f, player.lastRightVol)
        assertEquals(true, player.lastLooping)
    }

    @Test
    fun preparedThenResumedStartsPlayback() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)
        player.preparedListener?.invoke()

        assertTrue(adapter.prepared)
        assertEquals(0, player.startCalls)

        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)

        assertTrue(adapter.playing)
        assertEquals(1, player.startCalls)
    }

    @Test
    fun resumedBeforePreparedStartsOnPrepared() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertEquals(0, player.startCalls)

        player.preparedListener?.invoke()

        assertTrue(adapter.playing)
        assertEquals(1, player.startCalls)
    }

    @Test
    fun pauseBeforePreparedIsNoOp() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)

        adapter.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)

        assertFalse(adapter.playing)
        assertEquals(0, player.pauseCalls)
    }

    @Test
    fun pauseWhenPreparedAndPlayingPauses() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)
        player.preparedListener?.invoke()
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertEquals(1, player.startCalls)

        adapter.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)

        assertFalse(adapter.playing)
        assertEquals(1, player.pauseCalls)
    }

    @Test
    fun destroyReleasesOnceAndIgnoresLater() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)
        player.preparedListener?.invoke()
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)

        adapter.onLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertTrue(adapter.released)
        assertEquals(1, player.releaseCalls)

        // Subsequent events and dispose must be ignored
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        adapter.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        adapter.onSurfaceAvailable(null)
        player.preparedListener?.invoke()
        adapter.dispose()

        assertEquals(1, player.releaseCalls)
        assertEquals(1, player.startCalls)
        assertEquals(0, player.pauseCalls)
    }

    @Test
    fun errorMovesToErrorStateAndReleasesOnce() {
        val player = FakeVideoPlayerHandle()
        var errorNotified = 0
        val adapter = VideoPlaybackAdapter(
            player = player,
            onError = { errorNotified++ }
        )
        adapter.prepareAsyncOnly()

        val handled = player.errorListener?.invoke(1, -1004)
        assertEquals(true, handled)
        assertTrue(adapter.hasError)
        assertTrue(adapter.released)
        assertEquals(1, errorNotified)
        assertEquals(1, player.releaseCalls)

        // Further events ignored after error
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        adapter.dispose()
        assertEquals(1, player.releaseCalls)
        assertEquals(0, player.startCalls)
    }

    @Test
    fun surfaceDestroyedPausesAndResetsFlag() {
        val player = FakeVideoPlayerHandle()
        val adapter = VideoPlaybackAdapter(player)
        adapter.prepareAsyncOnly()
        adapter.onSurfaceAvailable(null)
        player.preparedListener?.invoke()
        adapter.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(adapter.playing)

        adapter.onSurfaceDestroyed()

        assertFalse(adapter.surfaceReady)
        assertFalse(adapter.playing)
        assertEquals(1, player.pauseCalls)
    }

    @Test
    fun fitInsideWideVideoPreservesAspectRatio() {
        val result = fitInside(containerW = 400, containerH = 400, videoW = 1920, videoH = 1080)
        assertEquals(400f, result.width, 0.01f)
        assertEquals(225f, result.height, 0.01f)
        assertTrue(result.width <= 400f && result.height <= 400f)
    }

    @Test
    fun fitInsideTallVideoPreservesAspectRatio() {
        val result = fitInside(containerW = 400, containerH = 400, videoW = 1080, videoH = 1920)
        assertEquals(225f, result.width, 0.01f)
        assertEquals(400f, result.height, 0.01f)
        assertTrue(result.width <= 400f && result.height <= 400f)
    }

    @Test
    fun fitInsideSquareVideoFillsSquareContainer() {
        val result = fitInside(containerW = 400, containerH = 400, videoW = 720, videoH = 720)
        assertEquals(400f, result.width, 0.01f)
        assertEquals(400f, result.height, 0.01f)
    }

    @Test
    fun fitInsideZeroOrNegativeReturnsContainer() {
        val zeroVideo = fitInside(containerW = 400, containerH = 400, videoW = 0, videoH = 0)
        assertEquals(400f, zeroVideo.width, 0.01f)
        assertEquals(400f, zeroVideo.height, 0.01f)

        val negativeWidth = fitInside(containerW = 360, containerH = 360, videoW = -640, videoH = 480)
        assertEquals(360f, negativeWidth.width, 0.01f)
        assertEquals(360f, negativeWidth.height, 0.01f)

        val zeroHeight = fitInside(containerW = 360, containerH = 240, videoW = 640, videoH = 0)
        assertEquals(360f, zeroHeight.width, 0.01f)
        assertEquals(240f, zeroHeight.height, 0.01f)
    }
}
