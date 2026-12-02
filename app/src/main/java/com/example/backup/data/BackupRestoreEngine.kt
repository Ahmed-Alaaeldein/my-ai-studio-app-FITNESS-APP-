package com.example.backup.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room.RoomDatabase
import com.example.BuildConfig
import com.example.backup.domain.BackupArchiveSpec
import com.example.backup.domain.BackupDatabaseManifest
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupManifest
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupPreferenceRegistry
import com.example.backup.domain.BackupPrefsManifest
import com.example.backup.domain.BackupProgress
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupSummary
import com.example.backup.domain.BackupZipCodec
import com.example.backup.domain.PendingRestoreMode
import com.example.backup.domain.PrefStore
import com.example.backup.domain.SafetyFileInfo
import com.example.backup.domain.SafetyManifest
import com.example.backup.domain.StartupRestoreResult
import com.example.customfoods.data.CustomFoodDatabase
import com.example.diary.data.UserDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun interface AppRestarter {
    fun restartApp()
}

class AndroidAppRestarter(private val context: Context) : AppRestarter {
    override fun restartApp() {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val component = launchIntent?.component
        if (component != null) {
            val restartIntent = Intent.makeRestartActivityTask(component)
            restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(restartIntent)
        }
        Runtime.getRuntime().exit(0)
    }
}

fun interface StorageSpaceChecker {
    fun availableBytes(dir: File): Long
}

object AndroidStorageSpaceChecker : StorageSpaceChecker {
    override fun availableBytes(dir: File): Long {
        var current: File? = dir
        while (current != null && !current.exists()) {
            current = current.parentFile
        }
        val target = current ?: dir
        val statFs = StatFs(target.absolutePath)
        return statFs.availableBytes
    }
}

interface BackupDocumentAccessor {
    fun resolveDisplayName(uri: Uri, fallbackName: String): String
    fun openInputStream(uri: Uri): InputStream?
    fun openOutputStream(uri: Uri): OutputStream?
    fun deletePartialFile(uri: Uri): Boolean
}

class AndroidBackupDocumentAccessor(
    private val context: Context
) : BackupDocumentAccessor {

    override fun resolveDisplayName(uri: Uri, fallbackName: String): String {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            } ?: fallbackName
        } catch (_: Exception) {
            fallbackName
        }
    }

    override fun openInputStream(uri: Uri): InputStream? =
        context.contentResolver.openInputStream(uri)

    override fun openOutputStream(uri: Uri): OutputStream? =
        context.contentResolver.openOutputStream(uri, "wt")

    override fun deletePartialFile(uri: Uri): Boolean {
        return try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (_: Exception) {
            false
        }
    }
}

internal data class InspectedSqliteSchema(
    val version: Int,
    val identityHash: String?,
    val tableRowCounts: Map<String, Long>
)

internal object SnapshotDiagnosticDumper {

    fun formatCauseChain(throwable: Throwable?): String {
        if (throwable == null) return "none"
        return generateSequence(throwable) { it.cause }
            .take(16)
            .joinToString(" -> ") { t ->
                val cls = t::class.java.name
                val msg = t.message?.replace('\n', ' ')?.trim().orEmpty()
                if (msg.isEmpty()) cls else "$cls: $msg"
            }
    }

    fun buildStageFailureMessage(
        prefix: String,
        stage: String,
        cause: Throwable,
        copyFile: File,
        liveDbFile: File? = null
    ): String {
        val causeClass = cause::class.java.name
        val causeMessage = cause.message?.replace('\n', ' ')?.trim().orEmpty()
        val causeChain = formatCauseChain(cause)
        val dump = dumpSnapshotDiagnostics(copyFile = copyFile, liveDbFile = liveDbFile)
        return "$prefix: stage=$stage, cause=$causeClass: $causeMessage; causeChain=[$causeChain]; $dump"
    }

    fun dumpSnapshotDiagnostics(
        copyFile: File,
        liveDbFile: File? = null
    ): String {
        val liveDesc = if (liveDbFile == null) {
            "liveDb=n/a"
        } else {
            val liveExists = runCatching { liveDbFile.exists() }.getOrDefault(false)
            val liveBytes = if (liveExists) runCatching { liveDbFile.length() }.getOrDefault(-1L) else -1L
            "liveDbExists=$liveExists, liveDbBytes=$liveBytes"
        }

        val copyExists = runCatching { copyFile.exists() }.getOrDefault(false)
        val copyBytes = if (copyExists) runCatching { copyFile.length() }.getOrDefault(-1L) else -1L
        val headerHex = if (copyExists && copyFile.isFile) {
            runCatching {
                val buf = ByteArray(100)
                FileInputStream(copyFile).use { fis ->
                    var total = 0
                    while (total < buf.size) {
                        val read = fis.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    if (total == 0) {
                        "<empty>"
                    } else {
                        buf.copyOf(total).joinToString("") { "%02x".format(Locale.US, it) }
                    }
                }
            }.getOrElse { err -> "<read-error:${err::class.java.name}:${err.message}>" }
        } else {
            "<missing>"
        }

        fun sidecarDesc(suffix: String): String {
            val f = File(copyFile.path + suffix)
            val exists = runCatching { f.exists() }.getOrDefault(false)
            val len = if (exists) runCatching { f.length() }.getOrDefault(-1L) else -1L
            return "$suffix{exists=$exists,bytes=$len}"
        }

        return "snapshotDump[$liveDesc, copyPath=${copyFile.absolutePath}, copyExists=$copyExists, copyBytes=$copyBytes, " +
            "copyHeaderHex=$headerHex, sidecars=[${sidecarDesc("-wal")}, ${sidecarDesc("-shm")}, ${sidecarDesc("-journal")}]]"
    }
}

internal object SqliteSchemaInspector {

    fun inspectCopy(
        dbFile: File,
        scratchDir: File,
        liveDbFile: File? = null
    ): InspectedSqliteSchema {
        val scratchFile = File(scratchDir, "inspect_${dbFile.name}")
        var stage = "copy-to-scratch"
        var primaryFailure: Throwable? = null
        return try {
            scratchDir.mkdirs()
            deleteDbAndSidecars(scratchFile)
            dbFile.copyTo(scratchFile, overwrite = true)

            stage = "open-readonly"
            val sqlite = SQLiteDatabase.openDatabase(
                scratchFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            sqlite.use { db ->
                stage = "integrity_check"
                val integrityRows = ArrayList<String>()
                db.rawQuery("PRAGMA integrity_check", null).use { c ->
                    while (c.moveToNext()) {
                        integrityRows.add(c.getString(0) ?: "<null>")
                    }
                }
                val integrityOk = integrityRows.firstOrNull()?.equals("ok", ignoreCase = true) == true
                if (!integrityOk) {
                    throw IllegalStateException(
                        "PRAGMA integrity_check returned: ${integrityRows.joinToString(" | ").ifBlank { "<empty>" }}"
                    )
                }

                stage = "user_version"
                val version = db.rawQuery("PRAGMA user_version", null).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }

                stage = "room_master_table"
                val hasMasterTable = db.rawQuery(
                    "SELECT 1 FROM sqlite_master WHERE type='table' AND name='room_master_table'",
                    null
                ).use { it.moveToFirst() }
                val identityHash = if (hasMasterTable) {
                    db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                } else {
                    null
                }

                stage = "table list"
                val tableNames = collectUserTableNames { sql ->
                    val list = ArrayList<Pair<String, String?>>()
                    db.rawQuery(sql, null).use { c ->
                        while (c.moveToNext()) {
                            list.add(c.getString(0) to (if (c.isNull(1)) null else c.getString(1)))
                        }
                    }
                    list
                }

                val counts = LinkedHashMap<String, Long>()
                for (table in tableNames) {
                    stage = "row count ($table)"
                    val quoted = table.replace("\"", "\"\"")
                    val count = db.rawQuery("SELECT COUNT(*) FROM \"$quoted\"", null).use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    }
                    counts[table] = count
                }
                InspectedSqliteSchema(
                    version = version,
                    identityHash = identityHash,
                    tableRowCounts = counts
                )
            }
        } catch (e: BackupRestoreException) {
            primaryFailure = e
            throw e
        } catch (e: Exception) {
            primaryFailure = e
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                SnapshotDiagnosticDumper.buildStageFailureMessage(
                    prefix = "Failed inspecting SQLite database ${dbFile.name}",
                    stage = stage,
                    cause = e,
                    copyFile = dbFile,
                    liveDbFile = liveDbFile
                ),
                e
            )
        } finally {
            if (primaryFailure == null) {
                try {
                    stage = "delete sidecars"
                    deleteDbAndSidecars(scratchFile)
                } catch (e: Exception) {
                    throw BackupRestoreException(
                        BackupErrorReason.IO_ERROR,
                        SnapshotDiagnosticDumper.buildStageFailureMessage(
                            prefix = "Failed inspecting SQLite database ${dbFile.name}",
                            stage = "delete sidecars",
                            cause = e,
                            copyFile = dbFile,
                            liveDbFile = liveDbFile
                        ),
                        e
                    )
                }
            } else {
                runCatching { deleteDbAndSidecars(scratchFile) }
            }
        }
    }

    fun inspectLiveRoomDatabase(roomDb: RoomDatabase): InspectedSqliteSchema {
        val db = roomDb.openHelper.readableDatabase
        val version = db.query("PRAGMA user_version").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val hasMaster = db.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='room_master_table'"
        ).use { it.moveToFirst() }
        val identityHash = if (hasMaster) {
            db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } else {
            null
        }
        val tableNames = collectUserTableNames { sql ->
            val list = ArrayList<Pair<String, String?>>()
            db.query(sql).use { c ->
                while (c.moveToNext()) {
                    list.add(c.getString(0) to (if (c.isNull(1)) null else c.getString(1)))
                }
            }
            list
        }
        val counts = LinkedHashMap<String, Long>()
        for (table in tableNames) {
            val quoted = table.replace("\"", "\"\"")
            val count = db.query("SELECT COUNT(*) FROM \"$quoted\"").use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            }
            counts[table] = count
        }
        return InspectedSqliteSchema(
            version = version,
            identityHash = identityHash,
            tableRowCounts = counts
        )
    }

    internal fun collectUserTableNames(
        queryRows: (String) -> List<Pair<String, String?>>
    ): List<String> {
        val rows = queryRows("SELECT name, sql FROM sqlite_master WHERE type='table'")
        val ftsBases = HashSet<String>()
        for ((name, sql) in rows) {
            if (sql != null && sql.contains("CREATE VIRTUAL TABLE", ignoreCase = true) &&
                sql.contains("fts", ignoreCase = true)
            ) {
                ftsBases.add(name)
            }
        }
        val ftsShadowSuffixes = listOf(
            "_content", "_segdir", "_segments", "_stat", "_docsize", "_data", "_idx", "_config"
        )
        return rows.map { it.first }
            .filter { name ->
                !name.startsWith("sqlite_") &&
                    name != "android_metadata" &&
                    name != "room_master_table" &&
                    ftsBases.none { base ->
                        ftsShadowSuffixes.any { suffix -> name == "$base$suffix" }
                    }
            }
            .sorted()
    }

    private val SQLITE_HEADER_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private const val SQLITE_HEADER_MIN_BYTES = 100L
    private const val OFFSET_WRITE_VERSION = 18
    private const val OFFSET_READ_VERSION = 19
    private const val JOURNAL_MODE_DELETE_BYTE: Byte = 1
    private const val JOURNAL_MODE_WAL_BYTE: Byte = 2

    /**
     * Normalizes a snapshot copy from WAL mode (`2`) to rollback-journal mode (`1`) via a
     * byte-level edit at SQLite header offsets 18 and 19 using [RandomAccessFile], avoiding any
     * SQLite connection or `PRAGMA journal_mode = DELETE` on the copied file.
     *
     * This is safe ONLY because [BackupRestoreEngine.snapshotRoomDatabase] has already executed
     * `PRAGMA wal_checkpoint(TRUNCATE)` and verified under a write-blocking SQLite lock that
     * the live `-wal` file has size 0, guaranteeing all committed database pages are already
     * present in the copied main file.
     */
    fun normalizeCopyToDeleteJournalMode(
        snapshotFile: File,
        liveDbFile: File? = null
    ) {
        var stage = "header patch"
        var primaryFailure: Throwable? = null
        try {
            if (!snapshotFile.isFile || snapshotFile.length() < SQLITE_HEADER_MIN_BYTES) {
                val cause = IllegalStateException(
                    "Snapshot ${snapshotFile.name} is missing or smaller than $SQLITE_HEADER_MIN_BYTES bytes (length=${snapshotFile.length()})."
                )
                throw BackupRestoreException(
                    BackupErrorReason.CORRUPT_OR_TAMPERED,
                    SnapshotDiagnosticDumper.buildStageFailureMessage(
                        prefix = "Failed normalizing SQLite header for ${snapshotFile.name}",
                        stage = stage,
                        cause = cause,
                        copyFile = snapshotFile,
                        liveDbFile = liveDbFile
                    ),
                    cause
                )
            }
            RandomAccessFile(snapshotFile, "rw").use { raf ->
                val headerBefore = ByteArray(20)
                raf.seek(0L)
                raf.readFully(headerBefore)
                if (!headerBefore.copyOfRange(0, SQLITE_HEADER_MAGIC.size).contentEquals(SQLITE_HEADER_MAGIC)) {
                    val cause = IllegalStateException("Invalid SQLite header magic before normalization.")
                    throw BackupRestoreException(
                        BackupErrorReason.CORRUPT_OR_TAMPERED,
                        SnapshotDiagnosticDumper.buildStageFailureMessage(
                            prefix = "Failed normalizing SQLite header for ${snapshotFile.name}",
                            stage = stage,
                            cause = cause,
                            copyFile = snapshotFile,
                            liveDbFile = liveDbFile
                        ),
                        cause
                    )
                }

                val writeVersion = headerBefore[OFFSET_WRITE_VERSION]
                val readVersion = headerBefore[OFFSET_READ_VERSION]
                if (writeVersion == JOURNAL_MODE_WAL_BYTE) {
                    raf.seek(OFFSET_WRITE_VERSION.toLong())
                    raf.writeByte(JOURNAL_MODE_DELETE_BYTE.toInt())
                }
                if (readVersion == JOURNAL_MODE_WAL_BYTE) {
                    raf.seek(OFFSET_READ_VERSION.toLong())
                    raf.writeByte(JOURNAL_MODE_DELETE_BYTE.toInt())
                }

                val headerAfter = ByteArray(20)
                raf.seek(0L)
                raf.readFully(headerAfter)
                if (!headerAfter.copyOfRange(0, SQLITE_HEADER_MAGIC.size).contentEquals(SQLITE_HEADER_MAGIC)) {
                    val cause = IllegalStateException("Invalid SQLite header magic after normalization.")
                    throw BackupRestoreException(
                        BackupErrorReason.CORRUPT_OR_TAMPERED,
                        SnapshotDiagnosticDumper.buildStageFailureMessage(
                            prefix = "Failed normalizing SQLite header for ${snapshotFile.name}",
                            stage = stage,
                            cause = cause,
                            copyFile = snapshotFile,
                            liveDbFile = liveDbFile
                        ),
                        cause
                    )
                }
            }
        } catch (e: BackupRestoreException) {
            primaryFailure = e
            throw e
        } catch (e: Exception) {
            primaryFailure = e
            val reason = if (e is IOException) BackupErrorReason.IO_ERROR else BackupErrorReason.CORRUPT_OR_TAMPERED
            throw BackupRestoreException(
                reason,
                SnapshotDiagnosticDumper.buildStageFailureMessage(
                    prefix = "Failed normalizing SQLite header for ${snapshotFile.name}",
                    stage = stage,
                    cause = e,
                    copyFile = snapshotFile,
                    liveDbFile = liveDbFile
                ),
                e
            )
        } finally {
            if (primaryFailure == null) {
                try {
                    stage = "delete sidecars"
                    deleteSidecarsOnly(snapshotFile)
                } catch (e: Exception) {
                    throw BackupRestoreException(
                        BackupErrorReason.IO_ERROR,
                        SnapshotDiagnosticDumper.buildStageFailureMessage(
                            prefix = "Failed normalizing SQLite header for ${snapshotFile.name}",
                            stage = "delete sidecars",
                            cause = e,
                            copyFile = snapshotFile,
                            liveDbFile = liveDbFile
                        ),
                        e
                    )
                }
            } else {
                runCatching { deleteSidecarsOnly(snapshotFile) }
            }
        }
    }

    fun deleteDbAndSidecars(dbFile: File) {
        dbFile.delete()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }

    fun deleteSidecarsOnly(dbFile: File) {
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }
}

internal object BackupRestorePaths {
    const val DIR_RESTORE_SAFETY = "restore_safety"
    const val DIR_LATEST = "latest"
    const val DIR_STAGING = "staging"
    const val DIR_PENDING_RESTORE = "pending_restore"
    const val DIR_CACHE_VALIDATE = "backup_validate_staging"
    const val DIR_CACHE_CREATE = "backup_create_staging"

    const val FILE_PENDING_MARKER = "pending_restore.marker"
    const val FILE_SWAP_MARKER = "swap_in_progress.marker"
    const val FILE_SAFETY_MANIFEST = "safety_manifest.json"
    const val FILE_PENDING_MANIFEST = "pending_manifest.json"

    fun safetyRoot(context: Context): File = File(context.filesDir, DIR_RESTORE_SAFETY)
    fun safetyLatestDir(context: Context): File = File(safetyRoot(context), DIR_LATEST)
    fun safetyStagingDir(context: Context): File = File(safetyRoot(context), DIR_STAGING)
    fun swapMarkerFile(context: Context): File = File(safetyRoot(context), FILE_SWAP_MARKER)

    fun pendingRoot(context: Context): File = File(context.filesDir, DIR_PENDING_RESTORE)
    fun pendingStagingDir(context: Context): File = File(context.filesDir, "${DIR_PENDING_RESTORE}_staging")
    fun pendingMarkerFile(context: Context): File = File(pendingRoot(context), FILE_PENDING_MARKER)

    fun cacheValidateDir(context: Context): File = File(context.cacheDir, DIR_CACHE_VALIDATE)
    fun cacheCreateDir(context: Context): File = File(context.cacheDir, DIR_CACHE_CREATE)
}

internal data class MarkerState(
    val attempt: Int,
    val mode: PendingRestoreMode
) {
    fun encode(): String = "attempt=$attempt\nmode=${mode.name}\n"

    companion object {
        fun parse(raw: String): MarkerState {
            var attempt = 0
            var mode = PendingRestoreMode.RESTORE
            raw.lineSequence().forEach { line ->
                val parts = line.split('=', limit = 2)
                if (parts.size == 2) {
                    when (parts[0].trim()) {
                        "attempt" -> attempt = parts[1].trim().toIntOrNull() ?: 1
                        "mode" -> mode = runCatching { PendingRestoreMode.valueOf(parts[1].trim()) }
                            .getOrDefault(PendingRestoreMode.RESTORE)
                    }
                }
            }
            return MarkerState(attempt = attempt, mode = mode)
        }
    }
}

object BackupRestoreMetaStore {
    private const val PREFS_NAME = "backup_restore_meta"
    private const val KEY_LAST_BACKUP_TIMESTAMP_MS = "last_backup_timestamp_ms"
    private const val KEY_STARTUP_RESTORE_RESULT = "startup_restore_result"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLastBackupTimestampMs(context: Context): Long =
        prefs(context).getLong(KEY_LAST_BACKUP_TIMESTAMP_MS, 0L)

    fun setLastBackupTimestampMs(context: Context, timestampMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_BACKUP_TIMESTAMP_MS, timestampMs).commit()
    }

    internal fun setStartupRestoreResult(context: Context, result: StartupRestoreResult) {
        prefs(context).edit().putString(KEY_STARTUP_RESTORE_RESULT, result.name).commit()
    }

    fun consumeStartupRestoreResult(context: Context): StartupRestoreResult? {
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        val prefsFile = File(prefsDir, "$PREFS_NAME.xml")
        if (!prefsFile.exists() && !prefs(context).contains(KEY_STARTUP_RESTORE_RESULT)) {
            return null
        }
        val raw = prefs(context).getString(KEY_STARTUP_RESTORE_RESULT, null) ?: return null
        prefs(context).edit().remove(KEY_STARTUP_RESTORE_RESULT).commit()
        return runCatching { StartupRestoreResult.valueOf(raw) }.getOrNull()
    }
}

/**
 * Runs at the very start of [com.example.WorkoutFitnessApplication.onCreate] BEFORE any Room database,
 * [com.example.di.AppContainer], or settings repository is initialized.
 *
 * Normal path overhead (when no marker exists): strictly two [File.exists] checks.
 */
object StartupRestoreApplier {

    const val MAX_APPLY_ATTEMPTS = 1

    fun applyPendingOrRecoverBeforeDbInit(
        context: Context,
        stepFailureHook: ((String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext ?: context
        val swapMarker = BackupRestorePaths.swapMarkerFile(appContext)
        val pendingMarker = BackupRestorePaths.pendingMarkerFile(appContext)

        // Normal path: zero Room, zero SharedPreferences, zero allocations beyond two File handles.
        if (!swapMarker.exists() && !pendingMarker.exists()) {
            return
        }

        try {
            val safetyLatest = BackupRestorePaths.safetyLatestDir(appContext)
            val pendingRoot = BackupRestorePaths.pendingRoot(appContext)

            if (swapMarker.exists()) {
                val parsedSwap = runCatching { MarkerState.parse(swapMarker.readText(Charsets.UTF_8)) }
                    .getOrElse { MarkerState(attempt = MAX_APPLY_ATTEMPTS, mode = PendingRestoreMode.RESTORE) }
                if (parsedSwap.attempt >= MAX_APPLY_ATTEMPTS) {
                    clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                    BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.ROLLBACK_FAILED)
                    return
                }

                // Increment swap marker attempt before touching files for rollback.
                writeMarkerSync(swapMarker, parsedSwap.copy(attempt = parsedSwap.attempt + 1))

                val recovered = attemptRollbackFromSafetyCopy(appContext, safetyLatest)
                clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                BackupRestoreMetaStore.setStartupRestoreResult(
                    appContext,
                    if (recovered) StartupRestoreResult.RESTORED_AFTER_INTERRUPTION else StartupRestoreResult.ROLLBACK_FAILED
                )
                return
            }

            // pendingMarker exists and swapMarker does NOT exist.
            val parsedPending = runCatching { MarkerState.parse(pendingMarker.readText(Charsets.UTF_8)) }
                .getOrElse { MarkerState(attempt = MAX_APPLY_ATTEMPTS, mode = PendingRestoreMode.RESTORE) }
            if (parsedPending.attempt >= MAX_APPLY_ATTEMPTS) {
                clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.ROLLBACK_FAILED)
                return
            }

            // Re-verify staged files BEFORE writing swapMarker or touching live DBs.
            val stagedValid = verifyDirectoryAgainstManifest(
                dir = pendingRoot,
                manifestFileName = BackupRestorePaths.FILE_PENDING_MANIFEST,
                checkSqliteIntegrity = true,
                scratchDir = File(appContext.cacheDir, "startup_verify")
            )
            if (!stagedValid) {
                clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.ROLLED_BACK_ERROR)
                return
            }

            writeMarkerSync(pendingMarker, parsedPending.copy(attempt = parsedPending.attempt + 1))
            writeMarkerSync(swapMarker, MarkerState(attempt = 0, mode = parsedPending.mode))

            try {
                applyDirectoryAtomically(
                    context = appContext,
                    sourceDir = pendingRoot,
                    stepFailureHook = stepFailureHook
                )
                clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                if (parsedPending.mode == PendingRestoreMode.UNDO) {
                    safetyLatest.deleteRecursively()
                    BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.UNDONE)
                } else {
                    BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.RESTORED)
                }
            } catch (_: Throwable) {
                writeMarkerSync(swapMarker, MarkerState(attempt = 1, mode = parsedPending.mode))
                val rolledBack = attemptRollbackFromSafetyCopy(appContext, safetyLatest)
                clearMarkersAndPending(swapMarker, pendingMarker, pendingRoot)
                BackupRestoreMetaStore.setStartupRestoreResult(
                    appContext,
                    if (rolledBack) StartupRestoreResult.ROLLED_BACK_ERROR else StartupRestoreResult.ROLLBACK_FAILED
                )
            }
        } catch (_: Throwable) {
            runCatching {
                clearMarkersAndPending(swapMarker, pendingMarker, BackupRestorePaths.pendingRoot(appContext))
                BackupRestoreMetaStore.setStartupRestoreResult(appContext, StartupRestoreResult.ROLLBACK_FAILED)
            }
        }
    }

    private fun attemptRollbackFromSafetyCopy(context: Context, safetyLatest: File): Boolean {
        val scratchDir = File(context.cacheDir, "startup_rollback_verify")
        return try {
            val valid = verifyDirectoryAgainstManifest(
                dir = safetyLatest,
                manifestFileName = BackupRestorePaths.FILE_SAFETY_MANIFEST,
                checkSqliteIntegrity = true,
                scratchDir = scratchDir
            )
            if (!valid) return false
            applyDirectoryAtomically(context = context, sourceDir = safetyLatest, stepFailureHook = null)
            true
        } catch (_: Throwable) {
            false
        } finally {
            scratchDir.deleteRecursively()
        }
    }

    internal fun verifyDirectoryAgainstManifest(
        dir: File,
        manifestFileName: String,
        checkSqliteIntegrity: Boolean,
        scratchDir: File
    ): Boolean {
        if (!dir.isDirectory) return false
        val manifestFile = File(dir, manifestFileName)
        if (!manifestFile.isFile) return false
        val manifest = runCatching {
            BackupZipCodec.parseSafetyManifest(manifestFile.readText(Charsets.UTF_8))
        }.getOrNull() ?: return false

        if (!manifest.files.keys.containsAll(BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES)) return false
        for (entry in BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES) {
            val expected = manifest.files[entry] ?: return false
            val file = File(dir, entry)
            if (!file.isFile || file.length() != expected.byteSize) return false
            val actualHash = runCatching { BackupZipCodec.sha256Hex(file) }.getOrNull() ?: return false
            if (!actualHash.equals(expected.sha256, ignoreCase = true)) return false
        }
        if (checkSqliteIntegrity) {
            for (dbEntry in listOf(BackupArchiveSpec.ENTRY_USER_DB, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)) {
                val ok = runCatching {
                    SqliteSchemaInspector.inspectCopy(File(dir, dbEntry), scratchDir)
                    true
                }.getOrDefault(false)
                if (!ok) return false
            }
        }
        scratchDir.deleteRecursively()
        return true
    }

    private fun applyDirectoryAtomically(
        context: Context,
        sourceDir: File,
        stepFailureHook: ((String) -> Unit)?
    ) {
        val userDbDest = context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB)
        val customDbDest = context.getDatabasePath(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        userDbDest.parentFile?.mkdirs()

        val userTmp = File(userDbDest.parentFile, "${userDbDest.name}.restore_tmp")
        val customTmp = File(customDbDest.parentFile, "${customDbDest.name}.restore_tmp")
        userTmp.delete()
        customTmp.delete()

        File(sourceDir, BackupArchiveSpec.ENTRY_USER_DB).copyTo(userTmp, overwrite = true)
        File(sourceDir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).copyTo(customTmp, overwrite = true)

        stepFailureHook?.invoke("before_user_db_swap")
        // Delete stale WAL/SHM/journal sidecars BEFORE making restored main DB visible.
        SqliteSchemaInspector.deleteSidecarsOnly(userDbDest)
        if (userDbDest.exists()) userDbDest.delete()
        if (!userTmp.renameTo(userDbDest)) {
            userTmp.copyTo(userDbDest, overwrite = true)
            userTmp.delete()
        }

        stepFailureHook?.invoke("before_custom_db_swap")
        SqliteSchemaInspector.deleteSidecarsOnly(customDbDest)
        if (customDbDest.exists()) customDbDest.delete()
        if (!customTmp.renameTo(customDbDest)) {
            customTmp.copyTo(customDbDest, overwrite = true)
            customTmp.delete()
        }

        stepFailureHook?.invoke("before_prefs_swap")
        val appSettingsJson = File(sourceDir, BackupArchiveSpec.ENTRY_APP_SETTINGS).readText(Charsets.UTF_8)
        val appSettingsValues = BackupZipCodec.parseValidatedPreferences(PrefStore.APP_SETTINGS, appSettingsJson)
        applyValidatedPrefs(context, PrefStore.APP_SETTINGS, appSettingsValues)

        val nutrientTargetsJson = File(sourceDir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS).readText(Charsets.UTF_8)
        val nutrientTargetValues = BackupZipCodec.parseValidatedPreferences(PrefStore.NUTRIENT_TARGETS, nutrientTargetsJson)
        applyValidatedPrefs(context, PrefStore.NUTRIENT_TARGETS, nutrientTargetValues)
    }

    @Suppress("UNCHECKED_CAST")
    private fun applyValidatedPrefs(
        context: Context,
        store: PrefStore,
        validatedValues: Map<String, Any>
    ) {
        val prefs = context.getSharedPreferences(store.prefsName, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.clear()
        for ((key, value) in validatedValues) {
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value as Set<String>)
            }
        }
        editor.commit()
    }

    private fun writeMarkerSync(file: File, state: MarkerState) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { fos ->
            fos.write(state.encode().toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
    }

    private fun clearMarkersAndPending(
        swapMarker: File,
        pendingMarker: File,
        pendingRoot: File
    ) {
        swapMarker.delete()
        pendingMarker.delete()
        pendingRoot.deleteRecursively()
    }
}

interface BackupRestoreGateway {
    val lastBackupTimestampMs: StateFlow<Long>
    val hasUndoSafetyCopy: StateFlow<Boolean>
    fun suggestedBackupFileName(): String
    fun resolveDisplayName(uri: Uri, fallbackName: String): String
    fun consumeStartupRestoreResult(): StartupRestoreResult?
    suspend fun createBackup(
        uri: Uri,
        onProgress: (BackupProgress) -> Unit
    ): BackupOutcome
    suspend fun validateBackup(
        uri: Uri,
        displayName: String,
        onProgress: (BackupProgress) -> Unit
    ): BackupSummary
    suspend fun stageValidatedRestore(
        summary: BackupSummary,
        onProgress: (BackupProgress) -> Unit
    )
    suspend fun stageUndoRestore(
        onProgress: (BackupProgress) -> Unit
    )
    suspend fun clearUndoSafetyCopy()
    fun restartAfterStaging()
}

class BackupRestoreEngine(
    private val context: Context,
    private val documentAccessor: BackupDocumentAccessor = AndroidBackupDocumentAccessor(context),
    private val storageSpaceChecker: StorageSpaceChecker = AndroidStorageSpaceChecker,
    private val appRestarter: AppRestarter = AndroidAppRestarter(context),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val expectedAppId: String = BuildConfig.APPLICATION_ID,
    private val appVersionName: String = BuildConfig.VERSION_NAME,
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
    private val checkpointOverride: ((RoomDatabase, String) -> Boolean)? = null,
    private val userDbProvider: () -> RoomDatabase = { UserDatabase.getDatabase(context) },
    private val customFoodDbProvider: () -> RoomDatabase = { CustomFoodDatabase.getDatabase(context) }
) : BackupRestoreGateway {

    private val mutex = Mutex()

    private val _lastBackupTimestampMs = MutableStateFlow(BackupRestoreMetaStore.getLastBackupTimestampMs(context))
    override val lastBackupTimestampMs: StateFlow<Long> = _lastBackupTimestampMs.asStateFlow()

    private val _hasUndoSafetyCopy = MutableStateFlow(checkSafetyCopyExists())
    override val hasUndoSafetyCopy: StateFlow<Boolean> = _hasUndoSafetyCopy.asStateFlow()

    private fun checkSafetyCopyExists(): Boolean {
        val latest = BackupRestorePaths.safetyLatestDir(context)
        return File(latest, BackupRestorePaths.FILE_SAFETY_MANIFEST).isFile &&
            File(latest, BackupArchiveSpec.ENTRY_USER_DB).isFile &&
            File(latest, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).isFile
    }

    override fun suggestedBackupFileName(): String {
        val formatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)
            .withZone(clock.zone ?: ZoneId.systemDefault())
        return "fitapp-backup-${formatter.format(Instant.now(clock))}.${BackupArchiveSpec.FILE_EXTENSION}"
    }

    override fun resolveDisplayName(uri: Uri, fallbackName: String): String =
        documentAccessor.resolveDisplayName(uri, fallbackName)

    override fun consumeStartupRestoreResult(): StartupRestoreResult? =
        BackupRestoreMetaStore.consumeStartupRestoreResult(context)

    override suspend fun createBackup(
        uri: Uri,
        onProgress: (BackupProgress) -> Unit
    ): BackupOutcome = mutex.withLock {
        val displayName = withContext(ioDispatcher) {
            documentAccessor.resolveDisplayName(uri, suggestedBackupFileName())
        }
        val workDir = BackupRestorePaths.cacheCreateDir(context)
        var openedOut: OutputStream? = null
        var completed = false

        try {
            onProgress(BackupProgress.CreatingSnapshot)
            val archiveFile = withContext(ioDispatcher) {
                workDir.deleteRecursively()
                workDir.mkdirs()

                val estimatedNeeded = estimateLiveUserDbBytes() * 3L + MIN_FREE_SPACE_BUFFER_BYTES
                requireFreeSpace(context.cacheDir, estimatedNeeded)

                val userDbCopy = File(workDir, BackupArchiveSpec.ENTRY_USER_DB)
                val customDbCopy = File(workDir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)

                snapshotRoomDatabase(
                    roomDb = userDbProvider(),
                    dbFileName = BackupArchiveSpec.ENTRY_USER_DB,
                    destFile = userDbCopy
                )
                snapshotRoomDatabase(
                    roomDb = customFoodDbProvider(),
                    dbFileName = BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB,
                    destFile = customDbCopy
                )

                val userSchema = SqliteSchemaInspector.inspectCopy(
                    dbFile = userDbCopy,
                    scratchDir = File(workDir, "inspect"),
                    liveDbFile = context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB)
                )
                val customSchema = SqliteSchemaInspector.inspectCopy(
                    dbFile = customDbCopy,
                    scratchDir = File(workDir, "inspect"),
                    liveDbFile = context.getDatabasePath(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
                )

                val appSettingsFile = File(workDir, BackupArchiveSpec.ENTRY_APP_SETTINGS)
                val (appSettingsJson, appSettingsKeys) = exportPrefsJson(PrefStore.APP_SETTINGS)
                appSettingsFile.writeText(appSettingsJson, Charsets.UTF_8)

                val targetsFile = File(workDir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS)
                val (targetsJson, targetsKeys) = exportPrefsJson(PrefStore.NUTRIENT_TARGETS)
                targetsFile.writeText(targetsJson, Charsets.UTF_8)

                val manifest = BackupManifest(
                    formatVersion = BackupArchiveSpec.FORMAT_VERSION,
                    appId = expectedAppId,
                    appVersionName = appVersionName,
                    appVersionCode = appVersionCode,
                    createdUtc = Instant.now(clock).toString(),
                    databases = linkedMapOf(
                        BackupArchiveSpec.ENTRY_USER_DB to BackupDatabaseManifest(
                            schemaVersion = userSchema.version,
                            identityHash = userSchema.identityHash.orEmpty(),
                            sha256 = BackupZipCodec.sha256Hex(userDbCopy),
                            byteSize = userDbCopy.length(),
                            tableRowCounts = userSchema.tableRowCounts
                        ),
                        BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to BackupDatabaseManifest(
                            schemaVersion = customSchema.version,
                            identityHash = customSchema.identityHash.orEmpty(),
                            sha256 = BackupZipCodec.sha256Hex(customDbCopy),
                            byteSize = customDbCopy.length(),
                            tableRowCounts = customSchema.tableRowCounts
                        )
                    ),
                    preferences = linkedMapOf(
                        BackupArchiveSpec.ENTRY_APP_SETTINGS to BackupPrefsManifest(
                            sha256 = BackupZipCodec.sha256Hex(appSettingsFile),
                            byteSize = appSettingsFile.length(),
                            keys = appSettingsKeys
                        ),
                        BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to BackupPrefsManifest(
                            sha256 = BackupZipCodec.sha256Hex(targetsFile),
                            byteSize = targetsFile.length(),
                            keys = targetsKeys
                        )
                    )
                )

                val manifestFile = File(workDir, BackupArchiveSpec.ENTRY_MANIFEST)
                manifestFile.writeText(BackupZipCodec.serializeManifest(manifest), Charsets.UTF_8)

                val zipOutFile = File(workDir, "archive.${BackupArchiveSpec.FILE_EXTENSION}")
                BackupZipCodec.writeZip(
                    outputFile = zipOutFile,
                    entries = mapOf(
                        BackupArchiveSpec.ENTRY_MANIFEST to manifestFile,
                        BackupArchiveSpec.ENTRY_USER_DB to userDbCopy,
                        BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to customDbCopy,
                        BackupArchiveSpec.ENTRY_APP_SETTINGS to appSettingsFile,
                        BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to targetsFile
                    )
                )
                zipOutFile
            }

            onProgress(BackupProgress.WritingArchive(0))
            withContext(ioDispatcher) {
                val totalBytes = archiveFile.length().coerceAtLeast(1L)
                val out = documentAccessor.openOutputStream(uri)
                    ?: throw BackupRestoreException(
                        BackupErrorReason.IO_ERROR,
                        "Unable to open destination file for writing."
                    )
                openedOut = out
                val buffer = ByteArray(16 * 1024)
                var written = 0L
                var lastPct = -1
                BufferedInputStream(FileInputStream(archiveFile)).use { input ->
                    BufferedOutputStream(out).use { bufferedOut ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            bufferedOut.write(buffer, 0, read)
                            written += read
                            val pct = ((written * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(BackupProgress.WritingArchive(pct))
                            }
                        }
                        bufferedOut.flush()
                    }
                }
                openedOut = null
            }

            val nowMs = Instant.now(clock).toEpochMilli()
            withContext(ioDispatcher) {
                BackupRestoreMetaStore.setLastBackupTimestampMs(context, nowMs)
            }
            _lastBackupTimestampMs.value = nowMs
            completed = true
            BackupOutcome.BackupSuccess(fileName = displayName)
        } catch (ce: CancellationException) {
            val cleaned = withContext(NonCancellable + ioDispatcher) {
                runCatching { openedOut?.close() }
                openedOut = null
                documentAccessor.deletePartialFile(uri)
            }
            throw CancellationExceptionWithCleanup(ce, cleaned)
        } catch (bre: BackupRestoreException) {
            withContext(NonCancellable + ioDispatcher) {
                runCatching { openedOut?.close() }
                openedOut = null
                documentAccessor.deletePartialFile(uri)
            }
            BackupOutcome.Failure(reason = bre.reason, detail = bre.message, cause = bre)
        } catch (e: Exception) {
            withContext(NonCancellable + ioDispatcher) {
                runCatching { openedOut?.close() }
                openedOut = null
                documentAccessor.deletePartialFile(uri)
            }
            BackupOutcome.Failure(
                reason = BackupErrorReason.IO_ERROR,
                detail = "Backup failed: cause=${SnapshotDiagnosticDumper.formatCauseChain(e)}",
                cause = e
            )
        } finally {
            if (!completed) {
                withContext(NonCancellable + ioDispatcher) {
                    runCatching { openedOut?.close() }
                    openedOut = null
                }
            }
            withContext(NonCancellable + ioDispatcher) {
                workDir.deleteRecursively()
            }
        }
    }

    override suspend fun validateBackup(
        uri: Uri,
        displayName: String,
        onProgress: (BackupProgress) -> Unit
    ): BackupSummary = mutex.withLock {
        onProgress(BackupProgress.ReadingAndValidating)
        withContext(ioDispatcher) {
            val validateRoot = BackupRestorePaths.cacheValidateDir(context)
            validateRoot.deleteRecursively()
            validateRoot.mkdirs()

            requireFreeSpace(context.cacheDir, MIN_FREE_SPACE_BUFFER_BYTES * 2L)

            val incomingArchive = File(validateRoot, "incoming.${BackupArchiveSpec.FILE_EXTENSION}")
            val maxArchiveBytes = BackupArchiveSpec.MAX_TOTAL_PAYLOAD_BYTES + BackupArchiveSpec.MAX_MANIFEST_BYTES + (2L * 1024 * 1024)
            try {
                val input = documentAccessor.openInputStream(uri)
                    ?: throw BackupRestoreException(BackupErrorReason.IO_ERROR, "Could not open selected backup file.")
                input.use { stream ->
                    BufferedOutputStream(FileOutputStream(incomingArchive)).use { out ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxArchiveBytes) {
                                throw BackupRestoreException(
                                    BackupErrorReason.INVALID_FORMAT,
                                    "Backup file exceeds maximum supported size."
                                )
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
            } catch (e: BackupRestoreException) {
                validateRoot.deleteRecursively()
                throw e
            } catch (e: Exception) {
                validateRoot.deleteRecursively()
                throw BackupRestoreException(BackupErrorReason.IO_ERROR, "Could not read selected backup file.", e)
            }

            val extractedDir = File(validateRoot, "extracted")
            val scratchDir = File(validateRoot, "scratch")
            try {
                val manifest = BackupZipCodec.extractAndVerifyArchive(
                    archiveFile = incomingArchive,
                    destDir = extractedDir,
                    expectedAppId = expectedAppId
                )

                val liveUserSchema = SqliteSchemaInspector.inspectLiveRoomDatabase(userDbProvider())
                val liveCustomSchema = SqliteSchemaInspector.inspectLiveRoomDatabase(customFoodDbProvider())

                val backupUserSchema = SqliteSchemaInspector.inspectCopy(
                    File(extractedDir, BackupArchiveSpec.ENTRY_USER_DB),
                    scratchDir
                )
                val backupCustomSchema = SqliteSchemaInspector.inspectCopy(
                    File(extractedDir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB),
                    scratchDir
                )

                validateDatabaseAgainstLiveAndManifest(
                    entryName = BackupArchiveSpec.ENTRY_USER_DB,
                    manifestDb = manifest.databases.getValue(BackupArchiveSpec.ENTRY_USER_DB),
                    backupSqlite = backupUserSchema,
                    liveSqlite = liveUserSchema
                )
                validateDatabaseAgainstLiveAndManifest(
                    entryName = BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB,
                    manifestDb = manifest.databases.getValue(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB),
                    backupSqlite = backupCustomSchema,
                    liveSqlite = liveCustomSchema
                )

                BackupZipCodec.parseValidatedPreferences(
                    PrefStore.APP_SETTINGS,
                    File(extractedDir, BackupArchiveSpec.ENTRY_APP_SETTINGS).readText(Charsets.UTF_8)
                )
                BackupZipCodec.parseValidatedPreferences(
                    PrefStore.NUTRIENT_TARGETS,
                    File(extractedDir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS).readText(Charsets.UTF_8)
                )

                incomingArchive.delete()

                val userCounts = manifest.databases.getValue(BackupArchiveSpec.ENTRY_USER_DB).tableRowCounts
                val customCounts = manifest.databases.getValue(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).tableRowCounts

                BackupSummary(
                    fileName = displayName,
                    createdUtc = manifest.createdUtc,
                    appVersionName = manifest.appVersionName,
                    appVersionCode = manifest.appVersionCode,
                    diaryEntriesCount = userCounts["diary_entries"] ?: 0L,
                    workoutSessionsCount = userCounts["workout_sessions"] ?: 0L,
                    workoutSetsCount = userCounts["workout_sets"] ?: 0L,
                    routinesCount = userCounts["routines"] ?: 0L,
                    customFoodsCount = customCounts["custom_foods"] ?: 0L,
                    userDbVersion = backupUserSchema.version,
                    customFoodsDbVersion = backupCustomSchema.version,
                    stagedValidationId = extractedDir.absolutePath
                )
            } catch (e: BackupRestoreException) {
                validateRoot.deleteRecursively()
                throw e
            } catch (e: Exception) {
                validateRoot.deleteRecursively()
                throw BackupRestoreException(BackupErrorReason.CORRUPT_OR_TAMPERED, "Invalid backup archive.", e)
            }
        }
    }

    override suspend fun stageValidatedRestore(
        summary: BackupSummary,
        onProgress: (BackupProgress) -> Unit
    ) = mutex.withLock {
        val extractedDir = File(summary.stagedValidationId)
        withContext(ioDispatcher) {
            if (!extractedDir.isDirectory) {
                throw BackupRestoreException(BackupErrorReason.INVALID_FORMAT, "Validated backup session expired.")
            }

            val payloadSize = BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES.sumOf { File(extractedDir, it).length() }
            val liveSize = estimateLiveUserDbBytes()
            val requiredBytes = (payloadSize + liveSize) * 2L + MIN_FREE_SPACE_BUFFER_BYTES
            requireFreeSpace(context.filesDir, requiredBytes)
            requireFreeSpace(context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB).parentFile ?: context.filesDir, payloadSize + MIN_FREE_SPACE_BUFFER_BYTES)

            onProgress(BackupProgress.CreatingSafetyCopy)
            createAndPromoteLatestSafetyCopy()

            onProgress(BackupProgress.StagingRestore)
            stageDirectoryAsPendingRestore(
                sourceDir = extractedDir,
                mode = PendingRestoreMode.RESTORE
            )
            BackupRestorePaths.cacheValidateDir(context).deleteRecursively()
            Unit
        }
    }

    override suspend fun stageUndoRestore(
        onProgress: (BackupProgress) -> Unit
    ) = mutex.withLock {
        withContext(ioDispatcher) {
            val safetyLatest = BackupRestorePaths.safetyLatestDir(context)
            val valid = StartupRestoreApplier.verifyDirectoryAgainstManifest(
                dir = safetyLatest,
                manifestFileName = BackupRestorePaths.FILE_SAFETY_MANIFEST,
                checkSqliteIntegrity = true,
                scratchDir = File(context.cacheDir, "undo_verify_scratch")
            )
            if (!valid) {
                throw BackupRestoreException(
                    BackupErrorReason.SAFETY_MISSING,
                    "No valid undo safety copy is available."
                )
            }

            val safetyBytes = BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES.sumOf { File(safetyLatest, it).length() }
            val liveBytes = estimateLiveUserDbBytes()
            requireFreeSpace(context.filesDir, (safetyBytes + liveBytes) * 2L + MIN_FREE_SPACE_BUFFER_BYTES)
            requireFreeSpace(context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB).parentFile ?: context.filesDir, safetyBytes + MIN_FREE_SPACE_BUFFER_BYTES)

            // Q1: Stage pending_restore FROM safety_latest BEFORE overwriting safety_latest with current live data.
            onProgress(BackupProgress.PreparingUndo)
            stageDirectoryAsPendingRestore(
                sourceDir = safetyLatest,
                mode = PendingRestoreMode.UNDO
            )

            // Write a NEW safety copy of current live data so if Undo fails/crashes mid-apply, rollback restores pre-Undo state.
            onProgress(BackupProgress.CreatingSafetyCopy)
            createAndPromoteLatestSafetyCopy()
        }
    }

    override suspend fun clearUndoSafetyCopy() = mutex.withLock {
        withContext(ioDispatcher) {
            BackupRestorePaths.safetyLatestDir(context).deleteRecursively()
            BackupRestorePaths.safetyStagingDir(context).deleteRecursively()
        }
        _hasUndoSafetyCopy.value = false
    }

    override fun restartAfterStaging() {
        appRestarter.restartApp()
    }

    internal fun validateDatabaseAgainstLiveAndManifest(
        entryName: String,
        manifestDb: BackupDatabaseManifest,
        backupSqlite: InspectedSqliteSchema,
        liveSqlite: InspectedSqliteSchema
    ) {
        if (backupSqlite.version != manifestDb.schemaVersion) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "$entryName schema version (${backupSqlite.version}) does not match manifest (${manifestDb.schemaVersion})."
            )
        }
        if (backupSqlite.version < 1 || backupSqlite.version > liveSqlite.version) {
            throw BackupRestoreException(
                BackupErrorReason.NEWER_VERSION,
                "$entryName schema version ${backupSqlite.version} exceeds current version ${liveSqlite.version}."
            )
        }
        if (backupSqlite.version == liveSqlite.version) {
            val expectedHash = liveSqlite.identityHash
            if (expectedHash.isNullOrBlank() ||
                backupSqlite.identityHash != expectedHash ||
                manifestDb.identityHash != expectedHash
            ) {
                throw BackupRestoreException(
                    BackupErrorReason.CORRUPT_OR_TAMPERED,
                    "$entryName identityHash mismatch against current database schema."
                )
            }
            if (!backupSqlite.tableRowCounts.keys.containsAll(liveSqlite.tableRowCounts.keys)) {
                throw BackupRestoreException(
                    BackupErrorReason.CORRUPT_OR_TAMPERED,
                    "$entryName is missing required tables present in the current database."
                )
            }
        } else {
            val historicalHashes = when (entryName) {
                BackupArchiveSpec.ENTRY_USER_DB -> KNOWN_USER_DB_SCHEMA_HASHES
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB -> KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES
                else -> null
            }
            if (historicalHashes != null) {
                val expectedHistoricalHash = historicalHashes[backupSqlite.version]
                if (expectedHistoricalHash.isNullOrBlank() ||
                    backupSqlite.identityHash != expectedHistoricalHash ||
                    manifestDb.identityHash != expectedHistoricalHash
                ) {
                    throw BackupRestoreException(
                        BackupErrorReason.CORRUPT_OR_TAMPERED,
                        "$entryName identityHash mismatch for historical schema version ${backupSqlite.version}."
                    )
                }
            } else {
                val backupHash = backupSqlite.identityHash
                if (backupHash.isNullOrBlank() || backupHash != manifestDb.identityHash) {
                    throw BackupRestoreException(
                        BackupErrorReason.CORRUPT_OR_TAMPERED,
                        "$entryName identityHash does not match manifest."
                    )
                }
            }
        }
        if (backupSqlite.tableRowCounts.keys != manifestDb.tableRowCounts.keys) {
            throw BackupRestoreException(
                BackupErrorReason.CORRUPT_OR_TAMPERED,
                "$entryName table list differs from manifest tableRowCounts."
            )
        }
        for ((table, actualCount) in backupSqlite.tableRowCounts) {
            val expectedCount = manifestDb.tableRowCounts[table]
            if (expectedCount != actualCount) {
                throw BackupRestoreException(
                    BackupErrorReason.CORRUPT_OR_TAMPERED,
                    "$entryName.$table count ($actualCount) does not match manifest ($expectedCount)."
                )
            }
        }
    }

    private suspend fun createAndPromoteLatestSafetyCopy() {
        val staging = BackupRestorePaths.safetyStagingDir(context)
        val latest = BackupRestorePaths.safetyLatestDir(context)
        val backupOld = File(BackupRestorePaths.safetyRoot(context), "latest_old")
        staging.deleteRecursively()
        backupOld.deleteRecursively()
        staging.mkdirs()

        try {
            val userCopy = File(staging, BackupArchiveSpec.ENTRY_USER_DB)
            val customCopy = File(staging, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
            snapshotRoomDatabase(userDbProvider(), BackupArchiveSpec.ENTRY_USER_DB, userCopy)
            snapshotRoomDatabase(customFoodDbProvider(), BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB, customCopy)

            val appSettingsFile = File(staging, BackupArchiveSpec.ENTRY_APP_SETTINGS)
            appSettingsFile.writeText(exportPrefsJson(PrefStore.APP_SETTINGS).first, Charsets.UTF_8)

            val targetsFile = File(staging, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS)
            targetsFile.writeText(exportPrefsJson(PrefStore.NUTRIENT_TARGETS).first, Charsets.UTF_8)

            val fileInfos = linkedMapOf<String, SafetyFileInfo>()
            for (entry in BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES) {
                val f = File(staging, entry)
                fileInfos[entry] = SafetyFileInfo(
                    byteSize = f.length(),
                    sha256 = BackupZipCodec.sha256Hex(f)
                )
            }
            val manifestFile = File(staging, BackupRestorePaths.FILE_SAFETY_MANIFEST)
            manifestFile.writeText(
                BackupZipCodec.serializeSafetyManifest(
                    SafetyManifest(createdEpochMs = Instant.now(clock).toEpochMilli(), files = fileInfos)
                ),
                Charsets.UTF_8
            )

            // Promote atomically only after staging is completely verified
            if (latest.exists()) {
                if (!latest.renameTo(backupOld)) {
                    latest.deleteRecursively()
                }
            }
            if (!staging.renameTo(latest)) {
                latest.mkdirs()
                staging.copyRecursively(latest, overwrite = true)
                staging.deleteRecursively()
            }
            backupOld.deleteRecursively()
            _hasUndoSafetyCopy.value = true
        } catch (e: Exception) {
            staging.deleteRecursively()
            if (!latest.exists() && backupOld.exists()) {
                backupOld.renameTo(latest)
            }
            throw e
        }
    }

    private fun stageDirectoryAsPendingRestore(
        sourceDir: File,
        mode: PendingRestoreMode
    ) {
        val pendingStaging = BackupRestorePaths.pendingStagingDir(context)
        val pendingFinal = BackupRestorePaths.pendingRoot(context)
        pendingStaging.deleteRecursively()
        pendingStaging.mkdirs()

        try {
            val fileInfos = linkedMapOf<String, SafetyFileInfo>()
            for (entry in BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES) {
                val src = File(sourceDir, entry)
                val dst = File(pendingStaging, entry)
                src.copyTo(dst, overwrite = true)
                fileInfos[entry] = SafetyFileInfo(
                    byteSize = dst.length(),
                    sha256 = BackupZipCodec.sha256Hex(dst)
                )
            }
            File(pendingStaging, BackupRestorePaths.FILE_PENDING_MANIFEST).writeText(
                BackupZipCodec.serializeSafetyManifest(
                    SafetyManifest(createdEpochMs = Instant.now(clock).toEpochMilli(), files = fileInfos)
                ),
                Charsets.UTF_8
            )
            val markerFile = File(pendingStaging, BackupRestorePaths.FILE_PENDING_MARKER)
            markerFile.writeText(MarkerState(attempt = 0, mode = mode).encode(), Charsets.UTF_8)

            pendingFinal.deleteRecursively()
            if (!pendingStaging.renameTo(pendingFinal)) {
                pendingFinal.mkdirs()
                pendingStaging.copyRecursively(pendingFinal, overwrite = true)
                pendingStaging.deleteRecursively()
            }
        } catch (e: Exception) {
            pendingStaging.deleteRecursively()
            throw e
        }
    }

    private suspend fun snapshotRoomDatabase(
        roomDb: RoomDatabase,
        dbFileName: String,
        destFile: File
    ) {
        val liveFile = context.getDatabasePath(dbFileName)
        val liveWalFile = File(liveFile.path + "-wal")
        var stage = "open-writable"
        try {
            val sqliteDb = roomDb.openHelper.writableDatabase
            var copied = false
            for (attempt in 1..MAX_CHECKPOINT_RETRIES) {
                stage = "checkpoint"
                val checkpointOk = checkpointOverride?.invoke(roomDb, dbFileName) ?: run {
                    sqliteDb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
                        if (c.moveToFirst()) c.getInt(0) == 0 else true
                    }
                }
                if (!checkpointOk) {
                    delay(CHECKPOINT_RETRY_DELAY_MS)
                    continue
                }

                // Acquire write-blocking SQLite lock ONLY during fast file verification + local copy.
                var walEmptyDuringLock = false
                stage = "lock-db"
                sqliteDb.beginTransaction()
                try {
                    stage = "copy-live"
                    val walLength = if (liveWalFile.exists()) liveWalFile.length() else 0L
                    if (walLength == 0L) {
                        if (!liveFile.exists()) {
                            val cause = IOException("Live database $dbFileName does not exist on disk.")
                            throw BackupRestoreException(
                                BackupErrorReason.IO_ERROR,
                                SnapshotDiagnosticDumper.buildStageFailureMessage(
                                    prefix = "Snapshot failed for $dbFileName",
                                    stage = stage,
                                    cause = cause,
                                    copyFile = destFile,
                                    liveDbFile = liveFile
                                ),
                                cause
                            )
                        }
                        liveFile.copyTo(destFile, overwrite = true)
                        walEmptyDuringLock = true
                    }
                } finally {
                    sqliteDb.endTransaction()
                }

                if (walEmptyDuringLock) {
                    stage = "header patch"
                    SqliteSchemaInspector.normalizeCopyToDeleteJournalMode(destFile, liveFile)
                    copied = true
                    break
                }
                delay(CHECKPOINT_RETRY_DELAY_MS)
            }

            if (!copied) {
                val cause = IllegalStateException(
                    "Could not cleanly checkpoint $dbFileName after $MAX_CHECKPOINT_RETRIES attempts."
                )
                throw BackupRestoreException(
                    BackupErrorReason.DATABASE_BUSY,
                    SnapshotDiagnosticDumper.buildStageFailureMessage(
                        prefix = "Snapshot failed for $dbFileName",
                        stage = "checkpoint",
                        cause = cause,
                        copyFile = destFile,
                        liveDbFile = liveFile
                    ),
                    cause
                )
            }
        } catch (bre: BackupRestoreException) {
            throw bre
        } catch (e: Exception) {
            throw BackupRestoreException(
                BackupErrorReason.IO_ERROR,
                SnapshotDiagnosticDumper.buildStageFailureMessage(
                    prefix = "Snapshot failed for $dbFileName",
                    stage = stage,
                    cause = e,
                    copyFile = destFile,
                    liveDbFile = liveFile
                ),
                e
            )
        }
    }

    private fun exportPrefsJson(store: PrefStore): Pair<String, List<String>> {
        val prefs = context.getSharedPreferences(store.prefsName, Context.MODE_PRIVATE)
        return BackupZipCodec.serializePreferences(store, prefs.all)
    }

    private fun estimateLiveUserDbBytes(): Long {
        val userDb = context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB)
        val customDb = context.getDatabasePath(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        return (if (userDb.exists()) userDb.length() else 64L * 1024L) +
            (if (customDb.exists()) customDb.length() else 64L * 1024L)
    }

    private fun requireFreeSpace(dir: File, requiredBytes: Long) {
        val available = runCatching { storageSpaceChecker.availableBytes(dir) }.getOrDefault(0L)
        if (available < requiredBytes) {
            throw BackupRestoreException(
                BackupErrorReason.INSUFFICIENT_STORAGE,
                "Insufficient storage in ${dir.name}: need $requiredBytes bytes, available $available bytes."
            )
        }
    }

    companion object {
        const val MAX_CHECKPOINT_RETRIES = 5
        const val CHECKPOINT_RETRY_DELAY_MS = 30L
        const val MIN_FREE_SPACE_BUFFER_BYTES = 4L * 1024L * 1024L // 4 MiB safety headroom

        /**
         * Identity hashes from exported Room schemas in
         * `app/schemas/com.example.diary.data.UserDatabase/<version>.json`.
         */
        internal val KNOWN_USER_DB_SCHEMA_HASHES: Map<Int, String> = mapOf(
            1 to "fa228a71f337662dbac80d881abb28e3",
            2 to "80da8bb20091c8542df721916cd38a24",
            3 to "674f8962d1e214dac769fc40ad347fa7",
            4 to "c5ffa963ecd23e6db713531880ea8505",
            5 to "6b301ad8a6cbad3b9f60efa5a3e05dd0"
        )

        /**
         * Identity hashes from exported Room schemas in
         * `app/schemas/com.example.customfoods.data.CustomFoodDatabase/<version>.json`.
         */
        internal val KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES: Map<Int, String> = mapOf(
            1 to "cad008619a35fa3f48caf183aaecf7fc",
            2 to "1885d446bec44bb2476478166d2dc5c8",
            3 to "85949e1d60bbe1ac041275e5e67e2d37",
            4 to "e2584efde14507324d7f59d05daeca68",
            5 to "dd95cd34693395cd55566e4f56676609"
        )
    }
}

internal class CancellationExceptionWithCleanup(
    cause: CancellationException,
    val cleanedUpPartialFile: Boolean
) : CancellationException(cause.message) {
    init {
        initCause(cause)
    }
}
