package com.example.workouts.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThumbnailCacheTest {

    @Test
    fun byteLimitHolds_andBiggerBitmapEvictsSeveralSmallOnes() {
        // 10x10 ARGB_8888 bitmap = 10 * 10 * 4 = 400 bytes
        // 15x15 ARGB_8888 bitmap = 15 * 15 * 4 = 900 bytes
        // Cache limit = 1000 bytes
        val cache = ThumbnailCache(maxBytes = 1000)

        val small1 = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val small2 = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val big = Bitmap.createBitmap(15, 15, Bitmap.Config.ARGB_8888)

        assertEquals(400, small1.allocationByteCount)
        assertEquals(400, small2.allocationByteCount)
        assertEquals(900, big.allocationByteCount)

        cache.put("small1", small1)
        cache.put("small2", small2)
        assertEquals(800, cache.size())
        assertEquals(2, cache.itemCount())
        assertNotNull(cache.get("small1"))
        assertNotNull(cache.get("small2"))

        // Inserting 'big' (900 bytes) exceeds 1000 bytes, so it must evict both small1 and small2
        cache.put("big", big)
        assertEquals(900, cache.size())
        assertEquals(1, cache.itemCount())
        assertNull(cache.get("small1"))
        assertNull(cache.get("small2"))
        assertNotNull(cache.get("big"))
    }

    @Test
    fun decodingRunsOffMainThread() {
        val backgroundExecutor = Executors.newSingleThreadExecutor()
        val customDispatcher = backgroundExecutor.asCoroutineDispatcher()
        val cache = ThumbnailCache(maxBytes = 1024 * 1024, dispatcher = customDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()

        var decodingThread: Thread? = null
        val latch = CountDownLatch(1)

        val scope = CoroutineScope(Dispatchers.Unconfined)
        cache.loadThumbnail(
            context = context,
            assetPath = "exercises/gifset/media/0001.gif",
            coroutineScope = scope,
            onLoaded = {
                decodingThread = Thread.currentThread()
                latch.countDown()
            }
        )

        latch.await(3, TimeUnit.SECONDS)
        backgroundExecutor.shutdown()

        assertNotNull("Expected decoding task to run", decodingThread)
        val mainThread = Looper.getMainLooper().thread
        assertTrue(
            "Decoding thread must not be the main thread! main=$mainThread, decoding=$decodingThread",
            decodingThread != mainThread
        )
    }

    @Test
    fun cancelledJob_isNotCached() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = ThumbnailCache(maxBytes = 1024 * 1024, dispatcher = Dispatchers.IO)
        val scope = CoroutineScope(Dispatchers.IO)

        val job = cache.loadThumbnail(
            context = context,
            assetPath = "exercises/gifset/media/0001.gif",
            coroutineScope = scope,
            onLoaded = {}
        )
        job.cancel()
        job.join()

        assertNull(cache.get("exercises/gifset/media/0001.gif"))
    }
}
