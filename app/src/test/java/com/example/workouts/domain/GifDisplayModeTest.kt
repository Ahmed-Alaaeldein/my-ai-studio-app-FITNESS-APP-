package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class GifDisplayModeTest {

    @Test
    fun resolvesAnimatedForApi28AndAbove_andStillForBelow() {
        assertEquals(GifDisplayMode.STILL, resolveGifDisplayMode(26))
        assertEquals(GifDisplayMode.STILL, resolveGifDisplayMode(27))
        assertEquals(GifDisplayMode.ANIMATED, resolveGifDisplayMode(28))
        assertEquals(GifDisplayMode.ANIMATED, resolveGifDisplayMode(34))
        assertEquals(GifDisplayMode.ANIMATED, resolveGifDisplayMode(36))
    }
}
