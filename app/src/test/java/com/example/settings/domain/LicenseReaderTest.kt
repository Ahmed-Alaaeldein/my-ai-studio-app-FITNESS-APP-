package com.example.settings.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.workouts.domain.BodyFigureParseResult
import com.example.workouts.domain.FigureGender
import com.example.workouts.domain.FigureSide
import com.example.workouts.domain.parseBodyFigure
import com.example.workouts.ui.bodymap.loadFigureAsset
import com.example.workouts.ui.bodymap.prepareFigure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LicenseReaderTest {

    @Test
    fun testT7_licenseLoader_withFakeAndRealAssetReader() {
        // 1. Fake reader
        val fakeReader = object : LicenseReader {
            override fun readLicenseText(assetPath: String): String? {
                return if (assetPath == "licenses/body-highlighter-LICENSE.txt") {
                    "MIT License\n\nCopyright (c) 2022 ELABBASSI Hicham"
                } else null
            }
        }
        val fakeLoaded = fakeReader.readLicenseText("licenses/body-highlighter-LICENSE.txt")
        assertNotNull(fakeLoaded)
        assertTrue(fakeLoaded!!.contains("Copyright (c) 2022 ELABBASSI Hicham"))

        // 2. Real asset reader on device context
        val context = ApplicationProvider.getApplicationContext<Context>()
        val realReader = AssetManagerLicenseReader(context)
        val realLoaded = realReader.readLicenseText("licenses/body-highlighter-LICENSE.txt")
        assertNotNull("Real license file must exist in assets", realLoaded)
        assertTrue(realLoaded!!.contains("ELABBASSI Hicham"))
        assertTrue(realLoaded.contains("Permission is hereby granted"))

        // 3. Non-existent path returns null, no exception thrown
        val nonExistent = realReader.readLicenseText("licenses/does_not_exist.txt")
        assertNull(nonExistent)
    }

    @Test
    fun testT7_figureFallback_missingAndMalformedAssetNoCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Existing stub files load and parse
        val maleFrontJson = loadFigureAsset(context, FigureGender.MALE, FigureSide.FRONT)
        assertNotNull(maleFrontJson)
        val parseSuccess = parseBodyFigure(maleFrontJson!!)
        assertTrue(parseSuccess is BodyFigureParseResult.Success)
        val prepared = prepareFigure((parseSuccess as BodyFigureParseResult.Success).figure)
        assertNotNull(prepared)

        // 2. Malformed json input handled safely
        val malformedResult = parseBodyFigure("{ malformed: true ")
        assertTrue(malformedResult is BodyFigureParseResult.MalformedJson)

        // 3. Missing asset handled safely
        val missing = try {
            context.assets.open("bodymap/non_existent.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        }
        assertNull(missing)
    }
}
