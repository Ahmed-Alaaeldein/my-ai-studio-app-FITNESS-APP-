package com.example.settings.domain

import android.content.Context

interface LicenseReader {
    fun readLicenseText(assetPath: String): String?
}

class AssetManagerLicenseReader(private val context: Context) : LicenseReader {
    override fun readLicenseText(assetPath: String): String? {
        return try {
            context.assets.open(assetPath).bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }
}
