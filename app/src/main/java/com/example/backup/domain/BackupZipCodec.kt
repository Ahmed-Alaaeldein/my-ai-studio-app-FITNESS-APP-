package com.example.backup.domain

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure JVM ZIP, manifest, SHA-256, and typed-preference JSON codec for `.fitbak` backups.
 * Enforces flat 5-entry archive layout, path/duplicate-entry security, and streaming size bounds.
 */
object BackupZipCodec {

    private val ZIP_LOCAL_HEADER_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun isSafeFlatEntryName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (name.contains('/') || name.contains('\\')) return false
        if (name.contains("..")) return false
        if (name.contains(':')) return false
        if (name.indexOf('\u0000') >= 0) return false
        return true
    }

    fun sha256Hex(file: File): String =
        FileInputStream(file).use { sha256Hex(it) }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun writeZip(
        outputFile: File,
        entries: Map<String, File>
    ) {
        outputFile.parentFile?.mkdirs()
        for (name in entries.keys) {
            if (!isSafeFlatEntryName(name)) {
                throw BackupRestoreException(
                    BackupErrorReason.INVALID_FORMAT,
                    "Unsafe entry name: $name"
                )
            }
        }
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            val buffer = ByteArray(16 * 1024)
            // Always write manifest first in deterministic order
            val orderedNames = buildList {
                if (BackupArchiveSpec.ENTRY_MANIFEST in entries) add(BackupArchiveSpec.ENTRY_MANIFEST)
                entries.keys.sorted().filterTo(this) { it != BackupArchiveSpec.ENTRY_MANIFEST }
            }
            for (name in orderedNames) {
                val sourceFile = entries.getValue(name)
                val entry = ZipEntry(name)
                entry.size = sourceFile.length()
                zos.putNextEntry(entry)
                FileInputStream(sourceFile).use { fis ->
                    while (true) {
                        val read = fis.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    /**
     * Validates archive security rules and extracts the 5 required flat entries into [destDir] while
     * streaming-enforcing manifest [byteSize] limits so oversized entries abort before finishing.
     * Unknown extra flat entries outside the 5 required entries are ignored cleanly.
     */
    fun extractAndVerifyArchive(
        archiveFile: File,
        destDir: File,
        expectedAppId: String
    ): BackupManifest {
        if (!archiveFile.isFile || archiveFile.length() < 4) {
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "Backup file is missing or too small."
            )
        }
        val magic = ByteArray(4)
        FileInputStream(archiveFile).use { fis ->
            if (fis.read(magic) != 4 || !magic.contentEquals(ZIP_LOCAL_HEADER_MAGIC)) {
                throw BackupRestoreException(
                    BackupErrorReason.INVALID_FORMAT,
                    "File does not have a valid ZIP archive header."
                )
            }
        }

        // Pass 1: inspect ALL entry names for path safety & duplicates, and read manifest.json strictly bounded.
        var manifestBytes: ByteArray? = null
        val seenEntriesPass1 = HashSet<String>()
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (!isSafeFlatEntryName(name)) {
                        throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Rejected unsafe ZIP entry name: $name"
                        )
                    }
                    if (!seenEntriesPass1.add(name)) {
                        throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Duplicate ZIP entry detected: $name"
                        )
                    }
                    if (name == BackupArchiveSpec.ENTRY_MANIFEST) {
                        if (entry.isDirectory) {
                            throw BackupRestoreException(
                                BackupErrorReason.INVALID_FORMAT,
                                "manifest.json must not be a directory."
                            )
                        }
                        manifestBytes = readBoundedBytes(
                            input = zis,
                            maxBytes = BackupArchiveSpec.MAX_MANIFEST_BYTES,
                            limitErrorReason = BackupErrorReason.INVALID_FORMAT,
                            limitErrorMessage = "manifest.json exceeds size limit."
                        )
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: BackupRestoreException) {
            throw e
        } catch (e: Exception) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "Failed to read ZIP archive structure.",
                e
            )
        }

        val rawManifestBytes = manifestBytes ?: throw BackupRestoreException(
            BackupErrorReason.INVALID_FORMAT,
            "Backup archive does not contain manifest.json."
        )
        val manifest = parseAndValidateManifest(
            rawJson = rawManifestBytes.toString(Charsets.UTF_8),
            expectedAppId = expectedAppId
        )

        val expectedSizes = buildMap {
            manifest.databases.forEach { (k, v) -> put(k, v.byteSize) }
            manifest.preferences.forEach { (k, v) -> put(k, v.byteSize) }
        }
        val expectedHashes = buildMap {
            manifest.databases.forEach { (k, v) -> put(k, v.sha256) }
            manifest.preferences.forEach { (k, v) -> put(k, v.sha256) }
        }

        val totalDeclaredBytes = expectedSizes.values.fold(0L) { acc, v -> acc + v }
        if (totalDeclaredBytes <= 0L || totalDeclaredBytes > BackupArchiveSpec.MAX_TOTAL_PAYLOAD_BYTES) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "Declared backup payload size out of bounds: $totalDeclaredBytes"
            )
        }

        destDir.mkdirs()
        val canonicalRoot = destDir.canonicalPath + File.separator
        val extracted = HashSet<String>()

        // Pass 2: extract ONLY required payload files while streaming-enforcing declared byteSize & digest.
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (!isSafeFlatEntryName(name)) {
                        throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Unsafe ZIP entry: $name"
                        )
                    }
                    if (name !in BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES) {
                        // Ignore manifest (already parsed) and any unknown extra entries
                        zis.closeEntry()
                        continue
                    }
                    if (entry.isDirectory) {
                        throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Payload entry must be a file: $name"
                        )
                    }

                    val targetFile = File(destDir, name)
                    if (!targetFile.canonicalPath.startsWith(canonicalRoot)) {
                        throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Resolved path escapes destination root: $name"
                        )
                    }

                    val expectedSize = expectedSizes[name]
                        ?: throw BackupRestoreException(
                            BackupErrorReason.INVALID_FORMAT,
                            "Missing manifest byteSize for $name"
                        )
                    if (expectedSize < 0L || expectedSize > BackupArchiveSpec.MAX_TOTAL_PAYLOAD_BYTES) {
                        throw BackupRestoreException(
                            BackupErrorReason.CORRUPT_OR_TAMPERED,
                            "Invalid declared size for $name: $expectedSize"
                        )
                    }

                    val actualDigest = streamBoundedToFileWithSha256(
                        input = zis,
                        outFile = targetFile,
                        exactMaxBytes = expectedSize
                    )
                    if (actualDigest.bytesWritten != expectedSize) {
                        throw BackupRestoreException(
                            BackupErrorReason.CORRUPT_OR_TAMPERED,
                            "Entry $name size mismatch: expected=$expectedSize actual=${actualDigest.bytesWritten}"
                        )
                    }
                    val expectedHash = expectedHashes.getValue(name)
                    if (!actualDigest.sha256.equals(expectedHash, ignoreCase = true)) {
                        throw BackupRestoreException(
                            BackupErrorReason.CORRUPT_OR_TAMPERED,
                            "Checksum mismatch for $name"
                        )
                    }
                    extracted.add(name)
                    zis.closeEntry()
                }
            }
        } catch (e: BackupRestoreException) {
            throw e
        } catch (e: Exception) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "Failed extracting backup payload.",
                e
            )
        }

        if (extracted != BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES) {
            val missing = BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES - extracted
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "Missing required entries in archive: ${missing.joinToString()}"
            )
        }

        return manifest
    }

    fun parseAndValidateManifest(
        rawJson: String,
        expectedAppId: String
    ): BackupManifest {
        val root = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json is not valid JSON.",
                e
            )
        }

        val formatVersion = root.optInt("formatVersion", -1)
        if (formatVersion < 1) {
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "Missing or invalid manifest formatVersion."
            )
        }
        if (formatVersion > BackupArchiveSpec.FORMAT_VERSION) {
            throw BackupRestoreException(
                BackupErrorReason.NEWER_VERSION,
                "Backup formatVersion $formatVersion is newer than supported ${BackupArchiveSpec.FORMAT_VERSION}."
            )
        }

        val appId = root.optString("appId", "")
        if (appId.isBlank()) {
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json missing appId."
            )
        }
        if (appId != expectedAppId) {
            throw BackupRestoreException(
                BackupErrorReason.WRONG_APP,
                "Backup appId '$appId' does not match '$expectedAppId'."
            )
        }

        val appVersionName = root.optString("appVersionName", "unknown")
        val appVersionCode = root.optInt("appVersionCode", 0)
        val createdUtc = root.optString("createdUtc", "")
        if (createdUtc.isBlank()) {
            throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json missing createdUtc."
            )
        }

        val dbObj = root.optJSONObject("databases") ?: throw BackupRestoreException(
            BackupErrorReason.INVALID_FORMAT,
            "manifest.json missing databases section."
        )
        val requiredDbEntries = listOf(
            BackupArchiveSpec.ENTRY_USER_DB,
            BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB
        )
        val databases = LinkedHashMap<String, BackupDatabaseManifest>()
        for (dbName in requiredDbEntries) {
            val item = dbObj.optJSONObject(dbName) ?: throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json missing database entry '$dbName'."
            )
            val schemaVersion = item.optInt("schemaVersion", -1)
            val identityHash = item.optString("identityHash", "")
            val sha256 = item.optString("sha256", "")
            val byteSize = item.optLong("byteSize", -1L)
            if (schemaVersion < 1 || identityHash.isBlank() || !isHexSha256(sha256) || byteSize <= 0L) {
                throw BackupRestoreException(
                    BackupErrorReason.INVALID_FORMAT,
                    "Invalid manifest metadata for '$dbName'."
                )
            }
            val countsObj = item.optJSONObject("tableRowCounts") ?: throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json missing tableRowCounts for '$dbName'."
            )
            val counts = LinkedHashMap<String, Long>()
            val keyIter = countsObj.keys()
            while (keyIter.hasNext()) {
                val tableName = keyIter.next()
                val count = countsObj.optLong(tableName, -1L)
                if (count < 0L) {
                    throw BackupRestoreException(
                        BackupErrorReason.INVALID_FORMAT,
                        "Invalid negative row count for $dbName.$tableName"
                    )
                }
                counts[tableName] = count
            }
            databases[dbName] = BackupDatabaseManifest(
                schemaVersion = schemaVersion,
                identityHash = identityHash,
                sha256 = sha256,
                byteSize = byteSize,
                tableRowCounts = counts
            )
        }

        val prefsObj = root.optJSONObject("preferences") ?: throw BackupRestoreException(
            BackupErrorReason.INVALID_FORMAT,
            "manifest.json missing preferences section."
        )
        val requiredPrefEntries = listOf(
            BackupArchiveSpec.ENTRY_APP_SETTINGS,
            BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS
        )
        val preferences = LinkedHashMap<String, BackupPrefsManifest>()
        for (prefEntry in requiredPrefEntries) {
            val item = prefsObj.optJSONObject(prefEntry) ?: throw BackupRestoreException(
                BackupErrorReason.INVALID_FORMAT,
                "manifest.json missing preference entry '$prefEntry'."
            )
            val sha256 = item.optString("sha256", "")
            val byteSize = item.optLong("byteSize", -1L)
            if (!isHexSha256(sha256) || byteSize <= 0L) {
                throw BackupRestoreException(
                    BackupErrorReason.INVALID_FORMAT,
                    "Invalid manifest metadata for '$prefEntry'."
                )
            }
            val keysArr = item.optJSONArray("keys") ?: JSONArray()
            val keys = buildList {
                for (i in 0 until keysArr.length()) {
                    add(keysArr.getString(i))
                }
            }
            preferences[prefEntry] = BackupPrefsManifest(
                sha256 = sha256,
                byteSize = byteSize,
                keys = keys
            )
        }

        return BackupManifest(
            formatVersion = formatVersion,
            appId = appId,
            appVersionName = appVersionName,
            appVersionCode = appVersionCode,
            createdUtc = createdUtc,
            databases = databases,
            preferences = preferences
        )
    }

    fun serializeManifest(manifest: BackupManifest): String {
        val root = JSONObject()
        root.put("formatVersion", manifest.formatVersion)
        root.put("appId", manifest.appId)
        root.put("appVersionName", manifest.appVersionName)
        root.put("appVersionCode", manifest.appVersionCode)
        root.put("createdUtc", manifest.createdUtc)

        val dbsJson = JSONObject()
        manifest.databases.forEach { (name, db) ->
            val dbJson = JSONObject()
            dbJson.put("schemaVersion", db.schemaVersion)
            dbJson.put("identityHash", db.identityHash)
            dbJson.put("sha256", db.sha256)
            dbJson.put("byteSize", db.byteSize)
            val countsJson = JSONObject()
            db.tableRowCounts.forEach { (table, count) ->
                countsJson.put(table, count)
            }
            dbJson.put("tableRowCounts", countsJson)
            dbsJson.put(name, dbJson)
        }
        root.put("databases", dbsJson)

        val prefsJson = JSONObject()
        manifest.preferences.forEach { (name, pref) ->
            val pJson = JSONObject()
            pJson.put("sha256", pref.sha256)
            pJson.put("byteSize", pref.byteSize)
            val keysArr = JSONArray()
            pref.keys.forEach { keysArr.put(it) }
            pJson.put("keys", keysArr)
            prefsJson.put(name, pJson)
        }
        root.put("preferences", prefsJson)
        return root.toString(2)
    }

    fun serializeSafetyManifest(manifest: SafetyManifest): String {
        val root = JSONObject()
        root.put("createdEpochMs", manifest.createdEpochMs)
        val filesObj = JSONObject()
        manifest.files.forEach { (name, info) ->
            val obj = JSONObject()
            obj.put("byteSize", info.byteSize)
            obj.put("sha256", info.sha256)
            filesObj.put(name, obj)
        }
        root.put("files", filesObj)
        return root.toString(2)
    }

    fun parseSafetyManifest(rawJson: String): SafetyManifest {
        val root = JSONObject(rawJson)
        val created = root.getLong("createdEpochMs")
        val filesObj = root.getJSONObject("files")
        val files = LinkedHashMap<String, SafetyFileInfo>()
        val iter = filesObj.keys()
        while (iter.hasNext()) {
            val name = iter.next()
            val item = filesObj.getJSONObject(name)
            files[name] = SafetyFileInfo(
                byteSize = item.getLong("byteSize"),
                sha256 = item.getString("sha256")
            )
        }
        return SafetyManifest(createdEpochMs = created, files = files)
    }

    /**
     * Serializes strictly the allow-listed [PrefStore] entries into typed JSON, omitting excluded
     * or unknown keys.
     */
    fun serializePreferences(
        store: PrefStore,
        rawEntries: Map<String, Any?>
    ): Pair<String, List<String>> {
        val entriesObj = JSONObject()
        val exportedKeys = ArrayList<String>()

        for ((key, value) in rawEntries.toSortedMap()) {
            val expectedType = BackupPreferenceRegistry.expectedType(store, key) ?: continue
            val serializedValue = encodeTypedPrefValue(expectedType, value) ?: continue
            val item = JSONObject()
            item.put("type", expectedType.wireName)
            item.put("value", serializedValue)
            entriesObj.put(key, item)
            exportedKeys.add(key)
        }

        val root = JSONObject()
        root.put("store", store.prefsName)
        root.put("entries", entriesObj)
        return root.toString(2) to exportedKeys
    }

    /**
     * Parses typed preference JSON, keeping ONLY entries whose key is allow-listed in
     * [BackupPreferenceRegistry] and whose JSON wire type & runtime value match the expected type.
     * Unknown or wrongly typed entries are silently dropped.
     */
    fun parseValidatedPreferences(
        store: PrefStore,
        rawJson: String
    ): Map<String, Any> {
        val root = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "Invalid JSON in ${store.entryName}",
                e
            )
        }
        val entriesObj = root.optJSONObject("entries") ?: throw BackupRestoreException(
            BackupErrorReason.CORRUPT_OR_TAMPERED,
            "Missing entries object in ${store.entryName}"
        )

        val result = LinkedHashMap<String, Any>()
        val iter = entriesObj.keys()
        while (iter.hasNext()) {
            val key = iter.next()
            val expectedType = BackupPreferenceRegistry.expectedType(store, key) ?: continue
            val item = entriesObj.optJSONObject(key) ?: continue
            val wireType = PrefValueType.fromWireName(item.optString("type", ""))
            if (wireType != expectedType) continue
            val rawValue = item.opt("value") ?: continue
            if (rawValue === JSONObject.NULL) continue
            val decoded = decodeValidatedPrefValue(expectedType, rawValue) ?: continue
            result[key] = decoded
        }
        return result
    }

    private fun encodeTypedPrefValue(type: PrefValueType, value: Any?): Any? {
        return when (type) {
            PrefValueType.STRING -> value as? String
            PrefValueType.BOOLEAN -> value as? Boolean
            PrefValueType.INT -> (value as? Number)?.takeIf { value is Int }?.toInt()
            PrefValueType.LONG -> (value as? Number)?.takeIf { value is Long }?.toLong()
            PrefValueType.FLOAT -> {
                val f = (value as? Float) ?: return null
                if (!f.isFinite()) null else f.toDouble()
            }
            PrefValueType.STRING_SET -> {
                val set = value as? Set<*> ?: return null
                val arr = JSONArray()
                set.filterIsInstance<String>().sorted().forEach { arr.put(it) }
                arr
            }
        }
    }

    private fun decodeValidatedPrefValue(type: PrefValueType, rawValue: Any): Any? {
        return when (type) {
            PrefValueType.STRING -> rawValue as? String
            PrefValueType.BOOLEAN -> rawValue as? Boolean
            PrefValueType.INT -> when (rawValue) {
                is Int -> rawValue
                is Long -> if (rawValue in Int.MIN_VALUE..Int.MAX_VALUE) rawValue.toInt() else null
                else -> null
            }
            PrefValueType.LONG -> when (rawValue) {
                is Long -> rawValue
                is Int -> rawValue.toLong()
                else -> null
            }
            PrefValueType.FLOAT -> when (rawValue) {
                is Boolean -> null
                is String -> null
                is Number -> {
                    val d = rawValue.toDouble()
                    if (!d.isFinite()) null else d.toFloat().takeIf { it.isFinite() }
                }
                else -> null
            }
            PrefValueType.STRING_SET -> {
                val arr = rawValue as? JSONArray ?: return null
                val out = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i) as? String ?: return null
                    out.add(elem)
                }
                out
            }
        }
    }

    private fun isHexSha256(s: String): Boolean {
        if (s.length != 64) return false
        for (ch in s) {
            val isHex = (ch in '0'..'9') || (ch in 'a'..'f') || (ch in 'A'..'F')
            if (!isHex) return false
        }
        return true
    }

    private fun readBoundedBytes(
        input: InputStream,
        maxBytes: Long,
        limitErrorReason: BackupErrorReason,
        limitErrorMessage: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw BackupRestoreException(limitErrorReason, limitErrorMessage)
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private data class StreamedFileResult(val bytesWritten: Long, val sha256: String)

    private fun streamBoundedToFileWithSha256(
        input: InputStream,
        outFile: File,
        exactMaxBytes: Long
    ): StreamedFileResult {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        BufferedOutputStream(FileOutputStream(outFile)).use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > exactMaxBytes) {
                    throw BackupRestoreException(
                        BackupErrorReason.CORRUPT_OR_TAMPERED,
                        "Entry '${outFile.name}' exceeded declared byteSize ($exactMaxBytes)."
                    )
                }
                digest.update(buffer, 0, read)
                out.write(buffer, 0, read)
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return StreamedFileResult(bytesWritten = total, sha256 = hex)
    }
}
