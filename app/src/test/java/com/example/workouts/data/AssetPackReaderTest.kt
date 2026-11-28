package com.example.workouts.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssetPackReaderTest {

    @Test
    fun test_mediaFolderListedOnce_for1000Files_andPreservesCaseSensitivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var listCallCount = 0

        val fakeFiles = (0 until 1000).map { "img_$it.jpg" }.toTypedArray()

        val fakeLister: (String) -> Array<String>? = { path ->
            if (path == "exercises/test_pack/media") {
                listCallCount++
                fakeFiles
            } else {
                null
            }
        }

        // Test injects the lister via constructor parameter fileLister of AndroidAssetPackReader
        val reader = AndroidAssetPackReader(context.assets, fileLister = fakeLister)

        // Query 1,000 existing files
        for (i in 0 until 1000) {
            val exists = reader.mediaExists("test_pack", "media", "img_$i.jpg")
            assertTrue("Expected img_$i.jpg to exist", exists)
        }

        // Verify folder was listed exactly ONCE
        assertEquals(1, listCallCount)

        // Query missing file
        val missingExists = reader.mediaExists("test_pack", "media", "nonexistent.jpg")
        assertFalse("Expected nonexistent.jpg not to exist", missingExists)

        // Query different-case name
        val differentCaseExists = reader.mediaExists("test_pack", "media", "IMG_0.JPG")
        assertFalse("Expected different-case IMG_0.JPG not to exist", differentCaseExists)

        // Still listed only once because result was cached
        assertEquals(1, listCallCount)
    }
}
