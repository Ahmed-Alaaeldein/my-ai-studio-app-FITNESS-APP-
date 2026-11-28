package com.example.backup

import com.example.backup.domain.BackupArchiveSpec
import com.example.backup.domain.BackupDatabaseManifest
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupManifest
import com.example.backup.domain.BackupPrefClassification
import com.example.backup.domain.BackupPreferenceRegistry
import com.example.backup.domain.BackupPrefsManifest
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupZipCodec
import com.example.backup.domain.PrefStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BackupZipCodecAndValidationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testAppId = "com.workoutfitness.app"

    @Test
    fun `valid 5-entry flat archive extracts cleanly and verifies real hashes and sizes`() {
        val archive = buildValidArchive()
        val destDir = tempFolder.newFolder("extract_ok")

        val manifest = BackupZipCodec.extractAndVerifyArchive(
            archiveFile = archive,
            destDir = destDir,
            expectedAppId = testAppId
        )

        assertEquals(testAppId, manifest.appId)
        assertEquals(BackupArchiveSpec.FORMAT_VERSION, manifest.formatVersion)
        BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES.forEach { entry ->
            assertTrue("Missing extracted $entry", File(destDir, entry).isFile)
        }
    }

    @Test
    fun `zip slip and path separator entry names are rejected`() {
        val badNames = listOf(
            "../evil.db",
            "sub/user_data.db",
            "sub\\user_data.db",
            "/abs/manifest.json",
            "C:manifest.json",
            ""
        )
        badNames.forEach { name ->
            assertFalse("Expected unsafe name to be rejected: '$name'", BackupZipCodec.isSafeFlatEntryName(name))
        }

        val badArchive = tempFolder.newFile("zipslip.fitbak")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(badArchive))).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.txt"))
            zos.write("pwn".toByteArray())
            zos.closeEntry()
        }

        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(badArchive, tempFolder.newFolder("out_slip"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.INVALID_FORMAT, err?.reason)
    }

    @Test
    fun `duplicate zip entry names are rejected`() {
        val dupArchive = tempFolder.newFile("dup.fitbak")
        val payload = "hello".toByteArray()
        val rawBaos = ByteArrayOutputStream()
        ZipOutputStream(rawBaos).use { zos ->
            zos.putNextEntry(ZipEntry(BackupArchiveSpec.ENTRY_USER_DB))
            zos.write(payload)
            zos.closeEntry()
            // Equal-length placeholder name, then byte-patched in both local header and central directory
            zos.putNextEntry(ZipEntry("user_data.dX"))
            zos.write(payload)
            zos.closeEntry()
        }
        val rawStr = String(rawBaos.toByteArray(), Charsets.ISO_8859_1)
            .replace("user_data.dX", BackupArchiveSpec.ENTRY_USER_DB)
        dupArchive.writeBytes(rawStr.toByteArray(Charsets.ISO_8859_1))

        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(dupArchive, tempFolder.newFolder("out_dup"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.INVALID_FORMAT, err?.reason)
    }

    @Test
    fun `unknown extra flat zip entries and unknown manifest json keys are safely ignored`() {
        val extraArchive = buildValidArchive(
            extraFlatEntries = mapOf("future_notes.txt" to "v2 metadata".toByteArray()),
            extraManifestField = "futureFeature" to "ignoredValue"
        )
        val destDir = tempFolder.newFolder("out_extra")

        val manifest = BackupZipCodec.extractAndVerifyArchive(extraArchive, destDir, testAppId)
        assertEquals(testAppId, manifest.appId)
        assertFalse("Unknown entry must not be extracted", File(destDir, "future_notes.txt").exists())
    }

    @Test
    fun `non-zip file such as renamed jpg is rejected as invalid format`() {
        val fakeJpg = tempFolder.newFile("photo.fitbak")
        fakeJpg.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10))

        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(fakeJpg, tempFolder.newFolder("out_jpg"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.INVALID_FORMAT, err?.reason)
    }

    @Test
    fun `truncated zip archive fails cleanly`() {
        val valid = buildValidArchive()
        val bytes = valid.readBytes()
        val truncated = tempFolder.newFile("truncated.fitbak")
        truncated.writeBytes(bytes.copyOf(bytes.size / 2))

        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(truncated, tempFolder.newFolder("out_trunc"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertTrue(
            err?.reason == BackupErrorReason.CORRUPT_OR_TAMPERED ||
                err?.reason == BackupErrorReason.INVALID_FORMAT
        )
    }

    @Test
    fun `missing manifest rejects archive cleanly`() {
        val noManifest = tempFolder.newFile("nomanifest.fitbak")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(noManifest))).use { zos ->
            zos.putNextEntry(ZipEntry(BackupArchiveSpec.ENTRY_USER_DB))
            zos.write("abc".toByteArray())
            zos.closeEntry()
        }

        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(noManifest, tempFolder.newFolder("out_noman"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.INVALID_FORMAT, err?.reason)
    }

    @Test
    fun `manifest with different appId is rejected with WRONG_APP`() {
        val wrongAppArchive = buildValidArchive(appId = "com.other.fitness")
        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(wrongAppArchive, tempFolder.newFolder("out_app"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.WRONG_APP, err?.reason)
    }

    @Test
    fun `manifest with newer formatVersion is rejected with NEWER_VERSION`() {
        val newerArchive = buildValidArchive(formatVersion = BackupArchiveSpec.FORMAT_VERSION + 1)
        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(newerArchive, tempFolder.newFolder("out_fmt"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.NEWER_VERSION, err?.reason)
    }

    @Test
    fun `sha256 mismatch in archive rejects cleanly`() {
        val archive = buildValidArchive(tamperUserHash = true)
        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(archive, tempFolder.newFolder("out_hash"), testAppId)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)
    }

    @Test
    fun `zip bomb exceeding declared byteSize aborts mid-stream without writing full overflow`() {
        val declaredSmallBytes = "small".toByteArray()
        val actualBombBytes = ByteArray(256 * 1024) { 'A'.code.toByte() } // 256 KiB > 5 bytes declared

        val customBytes = "custom-ok".toByteArray()
        val appPrefsBytes = """{"store":"app_settings","entries":{}}""".toByteArray()
        val targetsBytes = """{"store":"nutrient_targets","entries":{}}""".toByteArray()

        val manifest = BackupManifest(
            formatVersion = 1,
            appId = testAppId,
            appVersionName = "1.0",
            appVersionCode = 1,
            createdUtc = "2026-11-28T06:00:00Z",
            databases = mapOf(
                BackupArchiveSpec.ENTRY_USER_DB to BackupDatabaseManifest(
                    schemaVersion = 3,
                    identityHash = "dummyhash",
                    sha256 = BackupZipCodec.sha256Hex(declaredSmallBytes),
                    byteSize = declaredSmallBytes.size.toLong(),
                    tableRowCounts = mapOf("diary_entries" to 0L)
                ),
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to BackupDatabaseManifest(
                    schemaVersion = 3,
                    identityHash = "dummyhash2",
                    sha256 = BackupZipCodec.sha256Hex(customBytes),
                    byteSize = customBytes.size.toLong(),
                    tableRowCounts = mapOf("custom_foods" to 0L)
                )
            ),
            preferences = mapOf(
                BackupArchiveSpec.ENTRY_APP_SETTINGS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(appPrefsBytes),
                    byteSize = appPrefsBytes.size.toLong(),
                    keys = emptyList()
                ),
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(targetsBytes),
                    byteSize = targetsBytes.size.toLong(),
                    keys = emptyList()
                )
            )
        )

        val bombArchive = tempFolder.newFile("bomb.fitbak")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(bombArchive))).use { zos ->
            fun put(name: String, data: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
            put(BackupArchiveSpec.ENTRY_MANIFEST, BackupZipCodec.serializeManifest(manifest).toByteArray())
            put(BackupArchiveSpec.ENTRY_USER_DB, actualBombBytes)
            put(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB, customBytes)
            put(BackupArchiveSpec.ENTRY_APP_SETTINGS, appPrefsBytes)
            put(BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS, targetsBytes)
        }

        val destDir = tempFolder.newFolder("out_bomb")
        val err = runCatching {
            BackupZipCodec.extractAndVerifyArchive(bombArchive, destDir, testAppId)
        }.exceptionOrNull() as? BackupRestoreException

        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)
        assertTrue(err?.message?.contains("exceeded declared byteSize") == true)
        val extractedUserDb = File(destDir, BackupArchiveSpec.ENTRY_USER_DB)
        assertTrue(
            "Overflow must abort well before writing full 256 KiB payload",
            extractedUserDb.length() <= declaredSmallBytes.size.toLong()
        )
    }

    @Test
    fun `typed preferences codec preserves allow-listed values and excludes transient keys`() {
        val raw = mapOf<String, Any?>(
            "theme_mode" to "DARK",
            "profile_saved" to true,
            "profile_age" to 29,
            "calorie_target_kcal" to 2350.5f,
            "workouts_tab_mode" to "WORKOUT", // must be excluded
            "profile_activity_scale" to 1.55f, // obsolete must be excluded
            "last_backup_timestamp_ms" to 999999L // unknown/local must be excluded
        )
        val (json, exportedKeys) = BackupZipCodec.serializePreferences(PrefStore.APP_SETTINGS, raw)
        assertTrue("theme_mode" in exportedKeys)
        assertTrue("profile_saved" in exportedKeys)
        assertTrue("profile_age" in exportedKeys)
        assertTrue("calorie_target_kcal" in exportedKeys)
        assertFalse("workouts_tab_mode" in exportedKeys)
        assertFalse("profile_activity_scale" in exportedKeys)
        assertFalse("last_backup_timestamp_ms" in exportedKeys)

        val parsed = BackupZipCodec.parseValidatedPreferences(PrefStore.APP_SETTINGS, json)
        assertEquals("DARK", parsed["theme_mode"])
        assertEquals(true, parsed["profile_saved"])
        assertEquals(29, parsed["profile_age"])
        assertEquals(2350.5f, parsed["calorie_target_kcal"])
        assertNull(parsed["workouts_tab_mode"])
        assertNull(parsed["profile_activity_scale"])
        assertNull(parsed["last_backup_timestamp_ms"])
    }

    @Test
    fun `preferences restore drops unknown keys and wrong-typed values without failing`() {
        val maliciousJson = """
            {
              "store": "app_settings",
              "entries": {
                "theme_mode": { "type": "string", "value": "DARK" },
                "profile_age": { "type": "boolean", "value": true },
                "calorie_target_kcal": { "type": "string", "value": "2000" },
                "profile_saved": { "type": "int", "value": 1 },
                "profile_height_cm": { "type": "float", "value": "not-a-number" },
                "workouts_tab_mode": { "type": "string", "value": "ROUTINES" },
                "injected_unknown_key": { "type": "string", "value": "evil" }
              }
            }
        """.trimIndent()

        val parsed = BackupZipCodec.parseValidatedPreferences(PrefStore.APP_SETTINGS, maliciousJson)
        assertEquals(mapOf("theme_mode" to "DARK"), parsed)
    }

    @Test
    fun `every KEY constant in AppSettings and NutrientTargetsRepository is registered in BackupPreferenceRegistry`() {
        val projectRoot = resolveProjectRoot()
        val appSettingsFile = File(projectRoot, "app/src/main/java/com/example/settings/data/AppSettings.kt")
        val targetsRepoFile = File(projectRoot, "app/src/main/java/com/example/targets/data/NutrientTargetsRepository.kt")
        assertTrue("Could not find AppSettings.kt at ${appSettingsFile.absolutePath}", appSettingsFile.isFile)
        assertTrue("Could not find NutrientTargetsRepository.kt at ${targetsRepoFile.absolutePath}", targetsRepoFile.isFile)

        val keyPattern = Regex("""const\s+val\s+KEY_[A-Z0-9_]+\s*=\s*"([^"]+)"""")

        val appSettingsKeys = keyPattern.findAll(appSettingsFile.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }
            .toSet()
        assertTrue("Expected AppSettings KEY_* constants", appSettingsKeys.size >= 20)

        val missingAppKeys = appSettingsKeys - BackupPreferenceRegistry.allKeysFor(PrefStore.APP_SETTINGS)
        if (missingAppKeys.isNotEmpty()) {
            fail("Unclassified AppSettings preference key(s) missing from BackupPreferenceRegistry: $missingAppKeys")
        }

        val targetKeys = keyPattern.findAll(targetsRepoFile.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }
            .toSet()
        assertTrue("Expected NutrientTargetsRepository KEY_* constants", targetKeys.isNotEmpty())

        val missingTargetKeys = targetKeys - BackupPreferenceRegistry.allKeysFor(PrefStore.NUTRIENT_TARGETS)
        if (missingTargetKeys.isNotEmpty()) {
            fail("Unclassified NutrientTargetsRepository preference key(s) missing from BackupPreferenceRegistry: $missingTargetKeys")
        }

        // Also check registry contains no duplicate (store, key) pairs
        val seenPairs = BackupPreferenceRegistry.entries.map { it.store to it.key }
        assertEquals(seenPairs.size, seenPairs.toSet().size)
        assertTrue(
            BackupPreferenceRegistry.classify(PrefStore.APP_SETTINGS, "workouts_tab_mode") is BackupPrefClassification.Excluded
        )
        assertTrue(
            BackupPreferenceRegistry.classify(PrefStore.APP_SETTINGS, "profile_activity_scale") is BackupPrefClassification.Excluded
        )
    }

    private fun buildValidArchive(
        appId: String = testAppId,
        formatVersion: Int = BackupArchiveSpec.FORMAT_VERSION,
        tamperUserHash: Boolean = false,
        extraFlatEntries: Map<String, ByteArray> = emptyMap(),
        extraManifestField: Pair<String, Any>? = null
    ): File {
        val dir = tempFolder.newFolder()
        val userDbFile = File(dir, BackupArchiveSpec.ENTRY_USER_DB).apply { writeText("sqlite-user-placeholder") }
        val customDbFile = File(dir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).apply { writeText("sqlite-custom-placeholder") }
        val appSettingsFile = File(dir, BackupArchiveSpec.ENTRY_APP_SETTINGS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.APP_SETTINGS, mapOf("theme_mode" to "DARK")).first)
        }
        val targetsFile = File(dir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.NUTRIENT_TARGETS, mapOf("targets_data" to "{}")).first)
        }

        val userHash = if (tamperUserHash) {
            "0".repeat(64)
        } else {
            BackupZipCodec.sha256Hex(userDbFile)
        }

        val manifest = BackupManifest(
            formatVersion = formatVersion,
            appId = appId,
            appVersionName = "1.0",
            appVersionCode = 1,
            createdUtc = "2026-11-28T06:00:00Z",
            databases = mapOf(
                BackupArchiveSpec.ENTRY_USER_DB to BackupDatabaseManifest(
                    schemaVersion = 3,
                    identityHash = "userhash",
                    sha256 = userHash,
                    byteSize = userDbFile.length(),
                    tableRowCounts = mapOf("diary_entries" to 1L)
                ),
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to BackupDatabaseManifest(
                    schemaVersion = 3,
                    identityHash = "customhash",
                    sha256 = BackupZipCodec.sha256Hex(customDbFile),
                    byteSize = customDbFile.length(),
                    tableRowCounts = mapOf("custom_foods" to 1L)
                )
            ),
            preferences = mapOf(
                BackupArchiveSpec.ENTRY_APP_SETTINGS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(appSettingsFile),
                    byteSize = appSettingsFile.length(),
                    keys = listOf("theme_mode")
                ),
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(targetsFile),
                    byteSize = targetsFile.length(),
                    keys = listOf("targets_data")
                )
            )
        )

        var manifestJson = BackupZipCodec.serializeManifest(manifest)
        if (extraManifestField != null) {
            val obj = JSONObject(manifestJson)
            obj.put(extraManifestField.first, extraManifestField.second)
            manifestJson = obj.toString(2)
        }

        val outZip = File(dir, "test.fitbak")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
            fun writeBytes(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
            writeBytes(BackupArchiveSpec.ENTRY_MANIFEST, manifestJson.toByteArray(Charsets.UTF_8))
            writeBytes(BackupArchiveSpec.ENTRY_USER_DB, userDbFile.readBytes())
            writeBytes(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB, customDbFile.readBytes())
            writeBytes(BackupArchiveSpec.ENTRY_APP_SETTINGS, appSettingsFile.readBytes())
            writeBytes(BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS, targetsFile.readBytes())
            extraFlatEntries.forEach { (k, v) -> writeBytes(k, v) }
        }
        return outZip
    }

    private fun resolveProjectRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            if (File(cur, "app/src/main/java").isDirectory) return cur
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }
}
