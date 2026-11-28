package com.example.workouts.ui

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GifPlaybackStateHolderTest {

    private class FakeGifPlaybackController : GifPlaybackController {
        var startCalls = 0
        var stopCalls = 0
        var clearCalls = 0

        override fun start() {
            startCalls++
        }

        override fun stop() {
            stopCalls++
        }

        override fun clear() {
            clearCalls++
        }
    }

    @Test
    fun test_initialState_isNotPlayingAndNotDisposed() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        assertFalse(holder.isPlaying)
        assertFalse(holder.isDisposed)
        assertEquals(0, controller.startCalls)
    }

    @Test
    fun test_onResume_startsPlaybackAndCallsController() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(holder.isPlaying)
        assertEquals(1, controller.startCalls)
    }

    @Test
    fun test_onPause_stopsPlaybackAndCallsController() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(holder.isPlaying)

        holder.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertFalse(holder.isPlaying)
        assertEquals(1, controller.stopCalls)
    }

    @Test
    fun test_onResumeAfterPause_resumesPlaybackAndCallsController() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        holder.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(holder.isPlaying)
        assertEquals(2, controller.startCalls)
    }

    @Test
    fun test_onDestroy_stopsPlaybackAndDisposes() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        holder.onLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertFalse(holder.isPlaying)
        assertTrue(holder.isDisposed)
        assertEquals(1, controller.stopCalls)
        assertEquals(1, controller.clearCalls)

        // Resuming after destroy should not start
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertFalse(holder.isPlaying)
        assertEquals(1, controller.startCalls)
    }

    @Test
    fun test_dispose_stopsPlaybackAndDisposes() {
        val controller = FakeGifPlaybackController()
        val holder = GifPlaybackStateHolder(controller)
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        holder.dispose()
        assertFalse(holder.isPlaying)
        assertTrue(holder.isDisposed)
        assertEquals(1, controller.stopCalls)
        assertEquals(1, controller.clearCalls)
    }

    @Test
    fun test_attachControllerWhenAlreadyPlaying_startsController() {
        val holder = GifPlaybackStateHolder()
        holder.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(holder.isPlaying)

        val controller = FakeGifPlaybackController()
        holder.attachController(controller)
        assertEquals(1, controller.startCalls)
    }
}
