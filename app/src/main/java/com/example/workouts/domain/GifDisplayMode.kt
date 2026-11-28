package com.example.workouts.domain

enum class GifDisplayMode {
    ANIMATED,
    STILL
}

fun resolveGifDisplayMode(sdkInt: Int): GifDisplayMode {
    return if (sdkInt >= 28) {
        GifDisplayMode.ANIMATED
    } else {
        GifDisplayMode.STILL
    }
}
