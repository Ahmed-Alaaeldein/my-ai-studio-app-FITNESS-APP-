package com.example.settings.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AppSettingsPersistenceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun foodSourceFilter_defaults_to_ALL() {
        val settings = DefaultAppSettings(context)
        assertEquals("ALL", settings.foodSourceFilter.value)
    }

    @Test
    fun foodSourceFilter_persists_across_instances() {
        val settings1 = DefaultAppSettings(context)
        settings1.setFoodSourceFilter("USDA_SR_LEGACY")
        assertEquals("USDA_SR_LEGACY", settings1.foodSourceFilter.value)

        val settings2 = DefaultAppSettings(context)
        assertEquals("USDA_SR_LEGACY", settings2.foodSourceFilter.value)

        settings2.setFoodSourceFilter("CUSTOM")
        assertEquals("CUSTOM", settings2.foodSourceFilter.value)

        val settings3 = DefaultAppSettings(context)
        assertEquals("CUSTOM", settings3.foodSourceFilter.value)
    }

    @Test
    fun onlineBarcodeLookupEnabled_defaults_to_true_and_persists_across_instances() {
        val settings1 = DefaultAppSettings(context)
        assertEquals(true, settings1.onlineBarcodeLookupEnabled.value)

        settings1.setOnlineBarcodeLookupEnabled(false)
        assertEquals(false, settings1.onlineBarcodeLookupEnabled.value)

        val settings2 = DefaultAppSettings(context)
        assertEquals(false, settings2.onlineBarcodeLookupEnabled.value)

        settings2.setOnlineBarcodeLookupEnabled(true)
        val settings3 = DefaultAppSettings(context)
        assertEquals(true, settings3.onlineBarcodeLookupEnabled.value)
    }
}
