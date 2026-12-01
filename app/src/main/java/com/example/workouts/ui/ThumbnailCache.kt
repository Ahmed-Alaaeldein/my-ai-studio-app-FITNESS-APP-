package com.example.workouts.ui

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Looper
import android.util.LruCache
import com.example.workouts.domain.calculateInSampleSize
import com.example.workouts.domain.isVideoAssetPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ThumbnailCache(
    val maxBytes: Int = 8 * 1024 * 1024,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val cache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.allocationByteCount
        }
    }

    fun get(key: String): Bitmap? = synchronized(cache) {
        cache.get(key)
    }

    fun put(key: String, bitmap: Bitmap) = synchronized(cache) {
        cache.put(key, bitmap)
    }

    fun size(): Int = synchronized(cache) {
        cache.size()
    }

    fun itemCount(): Int = synchronized(cache) {
        cache.snapshot().size
    }

    fun clear() = synchronized(cache) {
        cache.evictAll()
    }

    fun loadThumbnail(
        context: Context,
        assetPath: String,
        coroutineScope: CoroutineScope,
        onLoaded: (Bitmap?) -> Unit
    ): Job {
        val cached = get(assetPath)
        if (cached != null) {
            onLoaded(cached)
            return Job().apply { complete() }
        }

        return coroutineScope.launch {
            val bitmap = try {
                withContext(dispatcher) {
                    if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) {
                        throw IllegalStateException("Thumbnail decoding must run off the main thread")
                    }
                    decodeAssetBitmap(context, assetPath)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            coroutineContext.ensureActive()

            if (bitmap != null) {
                put(assetPath, bitmap)
            }
            onLoaded(bitmap)
        }
    }

    fun decodeAssetBitmap(context: Context, assetPath: String, targetPx: Int = 160): Bitmap? {
        if (isVideoAssetPath(assetPath)) {
            return decodeVideoFrameBitmap(context, assetPath, targetPx)
        }
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }

            val sampleSize = calculateInSampleSize(options.outWidth, options.outHeight, targetPx)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeVideoFrameBitmap(context: Context, assetPath: String, targetPx: Int): Bitmap? {
        var afd: AssetFileDescriptor? = null
        val retriever = MediaMetadataRetriever()
        return try {
            afd = context.assets.openFd(assetPath)
            retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            val rawFrame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val sampleSize = calculateInSampleSize(rawFrame.width, rawFrame.height, targetPx)
            if (sampleSize > 1) {
                val scaledWidth = (rawFrame.width / sampleSize).coerceAtLeast(1)
                val scaledHeight = (rawFrame.height / sampleSize).coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(rawFrame, scaledWidth, scaledHeight, true)
                if (scaled !== rawFrame) {
                    rawFrame.recycle()
                }
                scaled
            } else {
                rawFrame
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            try {
                afd?.close()
            } catch (_: Exception) {
            }
        }
    }
}
