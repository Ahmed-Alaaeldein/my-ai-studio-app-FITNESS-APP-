package com.example.muscle3d.domain

import android.content.Context
import android.os.Debug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * Typed domain errors for the 3D muscle lab screen (L4: never compare raw strings across files).
 */
sealed interface Muscle3dError {
    data class ModelFileMissing(val assetPath: String) : Muscle3dError
    data class InvalidGlbModel(val parseError: GlbParseError) : Muscle3dError
    data object LoadFailed : Muscle3dError
}

/**
 * Performance and geometry metrics shown in the lab screen.
 */
data class Muscle3dMetrics(
    val loadTimeMs: Long,
    val meshCount: Int,
    val triangleCount: Int,
    val avgFrameTimeMs: Double?,
    val memoryDeltaBytes: Long
)

/**
 * Live read-only gesture & camera telemetry rendered on the 3D lab debug line.
 */
data class Muscle3dGestureDebugState(
    val downCount: Int = 0,
    val moveCount: Int = 0,
    val upCount: Int = 0,
    val lastPointerCount: Int = 0,
    val yawDeg: Double = 0.0,
    val pitchDeg: Double = 6.9,
    val distance: Double = 2.7,
    val panX: Double = 0.0,
    val panY: Double = 0.0,
    val resetCount: Int = 0,
    val mappedEntityCount: Int = 0,
    val totalMeshCount: Int = 0
)

sealed interface GlbAssetLoadResult {
    data class Found(val bytes: ByteArray) : GlbAssetLoadResult
    data class Missing(val assetPath: String) : GlbAssetLoadResult
    data class Failed(val cause: Throwable) : GlbAssetLoadResult
}

/**
 * Source abstraction for loading the local `.glb` asset bytes without touching Filament.
 */
interface GlbAssetSource {
    val assetPath: String
    suspend fun readGlbBytes(): GlbAssetLoadResult
}

/**
 * Reads the `.glb` model strictly via [android.content.res.AssetManager.open] (stream),
 * never `openFd`, so compressed assets in any APK configuration load cleanly.
 */
class AssetManagerGlbAssetSource(
    private val context: Context,
    override val assetPath: String = DEFAULT_ASSET_PATH
) : GlbAssetSource {

    override suspend fun readGlbBytes(): GlbAssetLoadResult = withContext(Dispatchers.IO) {
        try {
            val bytes = context.assets.open(assetPath).use { input ->
                input.readBytes()
            }
            GlbAssetLoadResult.Found(bytes)
        } catch (_: FileNotFoundException) {
            GlbAssetLoadResult.Missing(assetPath)
        } catch (t: Throwable) {
            GlbAssetLoadResult.Failed(t)
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH: String = "models/muscles_male.glb"
    }
}

/**
 * Snapshot of Java heap + native heap allocated bytes for measuring load memory delta.
 */
fun interface MemorySnapshotProvider {
    fun currentAllocatedBytes(): Long
}

object AndroidMemorySnapshotProvider : MemorySnapshotProvider {
    override fun currentAllocatedBytes(): Long {
        val runtime = Runtime.getRuntime()
        val javaUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val nativeUsed = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)
        return javaUsed + nativeUsed
    }
}

/**
 * Pure rolling window tracker for the last [windowSize] frame durations (in milliseconds).
 */
class FrameTimeWindow(private val windowSize: Int = 120) {
    private val samples = DoubleArray(windowSize)
    private var count: Int = 0
    private var nextIndex: Int = 0
    private var sumMs: Double = 0.0

    fun recordFrameMs(frameTimeMs: Double): Double? {
        if (!frameTimeMs.isFinite() || frameTimeMs < 0.0) return averageMs()
        if (count == windowSize) {
            sumMs -= samples[nextIndex]
        } else {
            count++
        }
        samples[nextIndex] = frameTimeMs
        sumMs += frameTimeMs
        nextIndex = (nextIndex + 1) % windowSize
        return averageMs()
    }

    fun averageMs(): Double? = if (count == 0) null else (sumMs / count)

    fun reset() {
        count = 0
        nextIndex = 0
        sumMs = 0.0
    }
}
