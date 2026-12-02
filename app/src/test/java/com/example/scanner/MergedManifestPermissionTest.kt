package com.example.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class MergedManifestPermissionTest {

    private fun locateMergedManifest(): File {
        val candidates = listOf(
            File("build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml"),
            File("app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Merged debug AndroidManifest.xml is missing. Expected at one of: " +
                    candidates.joinToString { it.absolutePath }
            )
    }

    private fun locateMainJavaRoot(): File {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/java directory")
    }

    @Test
    fun `merged debug manifest contains CAMERA and INTERNET without ACCESS_WIFI_STATE or unexpected permissions`() {
        val manifestFile = locateMergedManifest()
        assertTrue("Merged manifest file must exist at ${manifestFile.path}", manifestFile.isFile)

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
        document.documentElement.normalize()

        val androidNs = "http://schemas.android.com/apk/res/android"
        val permissionNodes = document.getElementsByTagName("uses-permission")
        val mergedPermissions = mutableListOf<String>()
        for (i in 0 until permissionNodes.length) {
            val element = permissionNodes.item(i) as org.w3c.dom.Element
            val name = element.getAttributeNS(androidNs, "name").ifEmpty { element.getAttribute("android:name") }
            if (name.isNotEmpty()) {
                mergedPermissions.add(name)
            }
        }

        assertTrue(
            "Expected android.permission.CAMERA in $mergedPermissions",
            mergedPermissions.contains("android.permission.CAMERA")
        )
        assertTrue(
            "Expected android.permission.INTERNET in $mergedPermissions",
            mergedPermissions.contains("android.permission.INTERNET")
        )
        assertFalse(
            "ACCESS_WIFI_STATE must NOT be present in merged manifest: $mergedPermissions",
            mergedPermissions.contains("android.permission.ACCESS_WIFI_STATE")
        )

        val allowedPermissions = setOf(
            "android.permission.CAMERA",
            "android.permission.INTERNET",
            "android.permission.VIBRATE",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.health.READ_STEPS",
            "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
            "com.workoutfitness.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        val unexpected = mergedPermissions.filterNot { it in allowedPermissions }
        assertTrue(
            "Unexpected permissions found in merged manifest: $unexpected (all: $mergedPermissions)",
            unexpected.isEmpty()
        )

        val featureNodes = document.getElementsByTagName("uses-feature")
        var foundCameraFeature = false
        for (i in 0 until featureNodes.length) {
            val element = featureNodes.item(i) as org.w3c.dom.Element
            val name = element.getAttributeNS(androidNs, "name").ifEmpty { element.getAttribute("android:name") }
            if (name == "android.hardware.camera.any") {
                val required = element.getAttributeNS(androidNs, "required").ifEmpty { element.getAttribute("android:required") }
                assertNotNull(required)
                assertEquals("false", required)
                foundCameraFeature = true
            }
        }
        assertTrue(
            "Expected <uses-feature android:name=\"android.hardware.camera.any\" android:required=\"false\" />",
            foundCameraFeature
        )
    }

    @Test
    fun `app source code has zero http literals and only the single https Open Food Facts host constant`() {
        val mainJavaRoot = locateMainJavaRoot()
        val urlRegex = Regex("""https?://[^\s"']+""")
        val httpMatches = mutableListOf<String>()
        val httpsMatches = mutableListOf<String>()

        mainJavaRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    urlRegex.findAll(line).forEach { match ->
                        val url = match.value
                        val entry = "${file.name}:${idx + 1}: $url"
                        if (url.startsWith("http://", ignoreCase = true)) {
                            httpMatches.add(entry)
                        } else {
                            httpsMatches.add(entry)
                        }
                    }
                }
            }

        assertTrue("Zero http:// literals allowed in main source, found: $httpMatches", httpMatches.isEmpty())
        assertEquals(
            "Expected exactly 1 https host constant in HttpsOpenFoodFactsClient.kt, found: $httpsMatches",
            1,
            httpsMatches.size
        )
        assertTrue(
            "Expected single https literal to be HttpsOpenFoodFactsClient BASE_URL, got: $httpsMatches",
            httpsMatches.first().contains("HttpsOpenFoodFactsClient.kt") &&
                httpsMatches.first().contains("https://\$API_HOST")
        )
    }
}
