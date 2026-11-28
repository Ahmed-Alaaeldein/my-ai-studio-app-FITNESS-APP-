package com.example.workouts.domain

fun calculateInSampleSize(width: Int, height: Int, targetPx: Int = 160): Int {
    if (width <= 0 || height <= 0 || targetPx <= 0) return 1
    var inSampleSize = 1
    while ((width / (inSampleSize * 2)) >= targetPx && (height / (inSampleSize * 2)) >= targetPx) {
        inSampleSize *= 2
    }
    return inSampleSize
}
