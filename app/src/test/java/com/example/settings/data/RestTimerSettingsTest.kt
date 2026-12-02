package com.example.settings.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestTimerSettingsTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var cleared = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                cleared = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (cleared) data.clear()
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    @Test
    fun restTimerSettingsHaveExpectedDefaults() {
        val settings = DefaultAppSettings(InMemorySharedPreferences())
        assertTrue(settings.restTimerAutoStart.value)
        assertEquals(90, settings.restTimerDefaultSeconds.value)
        assertTrue(settings.restTimerVibrate.value)
    }

    @Test
    fun defaultDurationClampedAndRoundedOnRead() {
        val cases = listOf(7 to 15, 22 to 15, 23 to 30, 700 to 600, -50 to 15)
        for ((raw, expected) in cases) {
            val prefs = InMemorySharedPreferences()
            prefs.edit().putInt("rest_timer_default_seconds", raw).commit()
            val settings = DefaultAppSettings(prefs)
            assertEquals("raw=$raw", expected, settings.restTimerDefaultSeconds.value)
        }
    }

    @Test
    fun defaultDurationClampedAndRoundedOnWrite() {
        val settings = DefaultAppSettings(InMemorySharedPreferences())
        settings.setRestTimerDefaultSeconds(7)
        assertEquals(15, settings.restTimerDefaultSeconds.value)
        settings.setRestTimerDefaultSeconds(22)
        assertEquals(15, settings.restTimerDefaultSeconds.value)
        settings.setRestTimerDefaultSeconds(23)
        assertEquals(30, settings.restTimerDefaultSeconds.value)
        settings.setRestTimerDefaultSeconds(700)
        assertEquals(600, settings.restTimerDefaultSeconds.value)
    }

    @Test
    fun restTimerSettingsRoundTripAcrossInstances() {
        val prefs = InMemorySharedPreferences()
        val settings1 = DefaultAppSettings(prefs)
        settings1.setRestTimerAutoStart(false)
        settings1.setRestTimerDefaultSeconds(150)
        settings1.setRestTimerVibrate(false)

        val settings2 = DefaultAppSettings(prefs)
        assertEquals(false, settings2.restTimerAutoStart.value)
        assertEquals(150, settings2.restTimerDefaultSeconds.value)
        assertEquals(false, settings2.restTimerVibrate.value)
    }
}
