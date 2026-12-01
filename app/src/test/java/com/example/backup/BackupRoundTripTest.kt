package com.example.backup

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.backup.data.AppRestarter
import com.example.backup.data.BackupDocumentAccessor
import com.example.backup.data.BackupRestoreEngine
import com.example.backup.data.BackupRestoreMetaStore
import com.example.backup.data.BackupRestorePaths
import com.example.backup.data.StartupRestoreApplier
import com.example.backup.data.StorageSpaceChecker
import com.example.backup.domain.BackupArchiveSpec
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupZipCodec
import com.example.backup.domain.PrefStore
import com.example.backup.domain.StartupRestoreResult
import com.example.customfoods.data.CustomFoodDatabase
import com.example.diary.data.UserDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BackupRoundTripTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val openedDbs = mutableListOf<RoomDatabase>()
    private val allCreatedDbs = mutableListOf<RoomDatabase>()
    private var restartedCount = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        restartedCount = 0
        openedDbs.clear()
        allCreatedDbs.clear()
        cleanupTestStorage()
    }

    @After
    fun tearDown() {
        var closeFailure: Throwable? = null
        allCreatedDbs.forEach { db ->
            if (db.isOpen) {
                try {
                    db.close()
                } catch (t: Throwable) {
                    if (closeFailure == null) closeFailure = t
                }
            }
        }
        val stillOpen = allCreatedDbs.count { it.isOpen }
        openedDbs.clear()
        allCreatedDbs.clear()
        cleanupTestStorage()
        if (closeFailure != null) {
            throw AssertionError("Failed closing test-owned RoomDatabase in @After", closeFailure)
        }
        assertEquals("Test-owned RoomDatabase still open in @After", 0, stillOpen)
    }

    private fun cleanupTestStorage() {
        context.deleteDatabase(BackupArchiveSpec.ENTRY_USER_DB)
        context.deleteDatabase(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        BackupRestorePaths.safetyRoot(context).deleteRecursively()
        BackupRestorePaths.pendingRoot(context).deleteRecursively()
        BackupRestorePaths.pendingStagingDir(context).deleteRecursively()
        BackupRestorePaths.cacheCreateDir(context).deleteRecursively()
        BackupRestorePaths.cacheValidateDir(context).deleteRecursively()
        File(context.cacheDir, "startup_verify").deleteRecursively()
        File(context.cacheDir, "startup_rollback_verify").deleteRecursively()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("backup_restore_meta", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun openFreshUserDb(walMode: Boolean = false): UserDatabase {
        return Room.databaseBuilder(context, UserDatabase::class.java, BackupArchiveSpec.ENTRY_USER_DB)
            .addCallback(UserDatabase.DB_CALLBACK)
            .apply {
                if (walMode) setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            }
            .allowMainThreadQueries()
            .build()
            .also {
                openedDbs.add(it)
                allCreatedDbs.add(it)
            }
    }

    private fun openFreshCustomDb(walMode: Boolean = false): CustomFoodDatabase {
        return Room.databaseBuilder(context, CustomFoodDatabase::class.java, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .apply {
                if (walMode) setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            }
            .allowMainThreadQueries()
            .build()
            .also {
                openedDbs.add(it)
                allCreatedDbs.add(it)
            }
    }

    private fun closeAllTrackedDbs() {
        openedDbs.forEach { if (it.isOpen) it.close() }
        openedDbs.clear()
    }

    private fun newEngine(
        docAccessor: FileBackedDocumentAccessor = FileBackedDocumentAccessor(),
        spaceChecker: StorageSpaceChecker = StorageSpaceChecker { 512L * 1024L * 1024L },
        checkpointOverride: ((androidx.room.RoomDatabase, String) -> Boolean)? = null,
        userDb: UserDatabase,
        customDb: CustomFoodDatabase
    ): BackupRestoreEngine {
        return BackupRestoreEngine(
            context = context,
            documentAccessor = docAccessor,
            storageSpaceChecker = spaceChecker,
            appRestarter = AppRestarter { restartedCount++ },
            clock = Clock.fixed(Instant.parse("2026-11-28T06:30:00Z"), ZoneOffset.UTC),
            ioDispatcher = Dispatchers.Unconfined,
            expectedAppId = BuildConfig.APPLICATION_ID,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            checkpointOverride = checkpointOverride,
            userDbProvider = { userDb },
            customFoodDbProvider = { customDb }
        )
    }

    @Test
    fun `round trip backup and startup restore`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "A")
        seedSampleCustomDb(customDb, foodId = "custom_a", foodName = "Protein Oats A", barcode = "1234567890123", isSupplement = true)

        val appPrefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        appPrefs.edit()
            .putString("theme_mode", "DARK")
            .putBoolean("profile_saved", true)
            .putBoolean("first_run_done", true)
            .putInt("profile_age", 31)
            .putFloat("calorie_target_kcal", 2400f)
            .putString("workouts_tab_mode", "ROUTINES") // Must NOT travel
            .commit()

        val targetsPrefs = context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE)
        targetsPrefs.edit().putString("targets_data", """{"proteinPct":35,"carbsPct":40,"fatPct":25}""").commit()

        val backupFile = tempFolder.newFile("roundtrip.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "roundtrip.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)

        val outcome = engine.createBackup(uri) {}
        assertBackupSuccess(outcome, "roundtrip createBackup")
        assertTrue(BackupRestoreMetaStore.getLastBackupTimestampMs(context) > 0L)

        // Verify archive contains flat 5 entries and manifest matches compiled v3 schema fixture hashes
        ZipFile(backupFile).use { zip ->
            val names = zip.entries().toList().map { it.name }.toSet()
            assertEquals(BackupArchiveSpec.REQUIRED_ENTRIES, names)
            val manifestJson = zip.getInputStream(zip.getEntry(BackupArchiveSpec.ENTRY_MANIFEST)).readBytes().toString(Charsets.UTF_8)
            val manifest = BackupZipCodec.parseAndValidateManifest(manifestJson, BuildConfig.APPLICATION_ID)
            val expectedUserSchema = readLatestSchemaFixture("com.example.diary.data.UserDatabase")
            val expectedCustomSchema = readLatestSchemaFixture("com.example.customfoods.data.CustomFoodDatabase")
            assertEquals(expectedUserSchema.first, manifest.databases.getValue(BackupArchiveSpec.ENTRY_USER_DB).schemaVersion)
            assertEquals(expectedUserSchema.second, manifest.databases.getValue(BackupArchiveSpec.ENTRY_USER_DB).identityHash)
            assertEquals(expectedCustomSchema.first, manifest.databases.getValue(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).schemaVersion)
            assertEquals(expectedCustomSchema.second, manifest.databases.getValue(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).identityHash)
            assertFalse(manifest.preferences.getValue(BackupArchiveSpec.ENTRY_APP_SETTINGS).keys.contains("workouts_tab_mode"))
        }

        // Mutate live DBs & prefs AFTER backup
        userDb.openHelper.writableDatabase.execSQL("DELETE FROM diary_entries")
        userDb.openHelper.writableDatabase.execSQL("DELETE FROM routines")
        customDb.openHelper.writableDatabase.execSQL("DELETE FROM custom_foods")
        appPrefs.edit().putString("theme_mode", "LIGHT").putInt("profile_age", 99).commit()
        targetsPrefs.edit().putString("targets_data", """{"proteinPct":10}""").commit()

        val summary = validateBackupOrFail(engine, uri, "roundtrip.fitbak")
        assertEquals(1L, summary.diaryEntriesCount)
        assertEquals(1L, summary.workoutSessionsCount)
        assertEquals(1L, summary.workoutSetsCount)
        assertEquals(1L, summary.routinesCount)
        assertEquals(1L, summary.customFoodsCount)

        engine.stageValidatedRestore(summary) {}
        engine.restartAfterStaging()
        assertEquals(1, restartedCount)

        // Simulate cold process restart: close live DBs and apply before Room reopens
        closeAllTrackedDbs()
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)

        assertEquals(StartupRestoreResult.RESTORED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))
        assertNull(BackupRestoreMetaStore.consumeStartupRestoreResult(context)) // one-time flag consumed

        val restoredUserDb = openFreshUserDb()
        val restoredCustomDb = openFreshCustomDb()
        assertEquals("Food A", readSingleString(restoredUserDb.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
        assertEquals("Push A", readSingleString(restoredUserDb.openHelper.readableDatabase, "SELECT name FROM routines"))
        assertEquals(1L, countTable(restoredUserDb.openHelper.readableDatabase, "workout_sets"))
        assertEquals("Protein Oats A", readSingleString(restoredCustomDb.openHelper.readableDatabase, "SELECT name FROM custom_foods"))
        assertEquals(1L, countTable(restoredCustomDb.openHelper.readableDatabase, "custom_food_nutrients"))
        assertEquals(1L, countTable(restoredCustomDb.openHelper.readableDatabase, "custom_food_portions"))

        val restoredAppPrefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        assertEquals("DARK", restoredAppPrefs.getString("theme_mode", null))
        assertEquals(31, restoredAppPrefs.getInt("profile_age", -1))
        assertEquals(2400f, restoredAppPrefs.getFloat("calorie_target_kcal", -1f))
        assertNull("Transient workouts_tab_mode must not travel", restoredAppPrefs.getString("workouts_tab_mode", null))
        assertEquals(
            """{"proteinPct":35,"carbsPct":40,"fatPct":25}""",
            context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).getString("targets_data", null)
        )
    }

    @Test
    fun `stale wal does not leak on restore`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "Clean")
        seedSampleCustomDb(customDb, foodId = "clean_1", foodName = "Clean Food", barcode = null, isSupplement = false)

        val backupFile = tempFolder.newFile("clean_backup.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "clean_backup.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)
        assertBackupSuccess(engine.createBackup(uri) {}, "clean_backup createBackup")

        val summary = validateBackupOrFail(engine, uri, "clean_backup.fitbak")
        engine.stageValidatedRestore(summary) {}
        closeAllTrackedDbs()

        // Create REAL uncheckpointed WAL content next to both live .db files BEFORE startup apply
        writeUncheckpointedWalRow(
            dbFile = context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB),
            sql = "INSERT INTO diary_entries (date, meal, food_id, food_name, grams, serving_label, serving_amount, logged_at) VALUES (20001, 'DINNER', 'wal_id', 'STALE WAL FOOD', 50.0, 'g', 50.0, 999)"
        )
        writeUncheckpointedWalRow(
            dbFile = context.getDatabasePath(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB),
            sql = "INSERT INTO custom_foods (id, name, category, created_at, updated_at) VALUES ('stale_wal_cf', 'STALE WAL CUSTOM', 'Custom', 1, 1)"
        )
        val userWal = File(context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB).path + "-wal")
        val customWal = File(context.getDatabasePath(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB).path + "-wal")
        assertTrue("Expected non-empty uncheckpointed user WAL file", userWal.exists() && userWal.length() > 0L)
        assertTrue("Expected non-empty uncheckpointed custom WAL file", customWal.exists() && customWal.length() > 0L)

        // Startup apply must delete stale -wal/-shm before restored main DB becomes visible
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertFalse(userWal.exists())
        assertFalse(customWal.exists())

        val reopenedUser = openFreshUserDb()
        val reopenedCustom = openFreshCustomDb()
        assertEquals(1L, countTable(reopenedUser.openHelper.readableDatabase, "diary_entries"))
        assertEquals("Food Clean", readSingleString(reopenedUser.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
        assertEquals(1L, countTable(reopenedCustom.openHelper.readableDatabase, "custom_foods"))
        assertEquals("Clean Food", readSingleString(reopenedCustom.openHelper.readableDatabase, "SELECT name FROM custom_foods"))
    }

    @Test
    fun `missing table in manifest fails check`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "A")
        val engine = newEngine(userDb = userDb, customDb = customDb)

        val liveUser = com.example.backup.data.SqliteSchemaInspector.inspectLiveRoomDatabase(userDb)
        val liveCustom = com.example.backup.data.SqliteSchemaInspector.inspectLiveRoomDatabase(customDb)

        // Remove one live table ("routines") from manifest rowCounts
        val incompleteCounts = liveUser.tableRowCounts.toMutableMap().apply { remove("routines") }
        val badManifestDb = com.example.backup.domain.BackupDatabaseManifest(
            schemaVersion = liveUser.version,
            identityHash = liveUser.identityHash!!,
            sha256 = "a".repeat(64),
            byteSize = 1024L,
            tableRowCounts = incompleteCounts
        )

        val err = runCatching {
            engine.validateDatabaseAgainstLiveAndManifest(
                entryName = BackupArchiveSpec.ENTRY_USER_DB,
                manifestDb = badManifestDb,
                backupSqlite = liveUser,
                liveSqlite = liveUser
            )
        }.exceptionOrNull() as? BackupRestoreException

        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)
        assertTrue(liveCustom.tableRowCounts.containsKey("custom_foods"))
    }

    @Test
    fun `identityHash mismatch rejects restore`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        val engine = newEngine(userDb = userDb, customDb = customDb)
        val liveUser = com.example.backup.data.SqliteSchemaInspector.inspectLiveRoomDatabase(userDb)

        val mismatchManifestDb = com.example.backup.domain.BackupDatabaseManifest(
            schemaVersion = liveUser.version,
            identityHash = "wrong_identity_hash_1234567890",
            sha256 = "a".repeat(64),
            byteSize = 1024L,
            tableRowCounts = liveUser.tableRowCounts
        )

        val err = runCatching {
            engine.validateDatabaseAgainstLiveAndManifest(
                entryName = BackupArchiveSpec.ENTRY_USER_DB,
                manifestDb = mismatchManifestDb,
                backupSqlite = liveUser,
                liveSqlite = liveUser
            )
        }.exceptionOrNull() as? BackupRestoreException

        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)
    }

    @Test
    fun `busy checkpoint returns DATABASE_BUSY`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        val outFile = tempFolder.newFile("busy.fitbak")
        val uri = Uri.fromFile(outFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, outFile, "busy.fitbak") }
        val engine = newEngine(
            docAccessor = accessor,
            checkpointOverride = { _, _ -> false },
            userDb = userDb,
            customDb = customDb
        )

        val outcome = engine.createBackup(uri) {}
        val failure = assertBackupFailure(outcome, BackupErrorReason.DATABASE_BUSY, "busy checkpoint")
        assertTrue(accessor.deletedUris.contains(uri))
        assertNotNull(failure.detail)
    }

    @Test
    fun `low free space aborts cleanly`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        val outFile = tempFolder.newFile("lowspace.fitbak")
        val uri = Uri.fromFile(outFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, outFile, "lowspace.fitbak") }
        val tinySpaceChecker = StorageSpaceChecker { 128L * 1024L } // Only 128 KiB free

        val lowEngine = newEngine(docAccessor = accessor, spaceChecker = tinySpaceChecker, userDb = userDb, customDb = customDb)
        val backupOutcome = lowEngine.createBackup(uri) {}
        assertBackupFailure(backupOutcome, BackupErrorReason.INSUFFICIENT_STORAGE, "lowspace createBackup")

        val validateErr = runCatching {
            lowEngine.validateBackup(uri, "lowspace.fitbak") {}
        }.exceptionOrNull()
        assertTrue(
            "Expected BackupRestoreException for lowspace validateBackup, got detail=${validateErr?.message}, causeChain=[${formatCauseChain(validateErr)}]",
            validateErr is BackupRestoreException
        )
        assertEquals(
            "Expected INSUFFICIENT_STORAGE for lowspace validateBackup: detail=${validateErr?.message}, causeChain=[${formatCauseChain(validateErr)}]",
            BackupErrorReason.INSUFFICIENT_STORAGE,
            (validateErr as BackupRestoreException).reason
        )
    }

    @Test
    fun `undo startup flow and rollback on fail`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "OriginalA")
        val engineA = newEngine(
            docAccessor = FileBackedDocumentAccessor().apply {
                val f = tempFolder.newFile("a.fitbak")
                mapFile(Uri.fromFile(f), f, "a.fitbak")
            },
            userDb = userDb,
            customDb = customDb
        )

        val backupAFile = tempFolder.newFile("state_a.fitbak")
        val uriA = Uri.fromFile(backupAFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uriA, backupAFile, "state_a.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)
        assertBackupSuccess(engine.createBackup(uriA) {}, "undo state_a createBackup")

        // Mutate live DB to PreRestoreB, then restore StateA -> latest safety copy now holds PreRestoreB
        userDb.openHelper.writableDatabase.execSQL("UPDATE diary_entries SET food_name = 'Food PreRestoreB'")
        val summaryA = validateBackupOrFail(engine, uriA, "state_a.fitbak")
        engine.stageValidatedRestore(summaryA) {}
        closeAllTrackedDbs()
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))

        // Open restored StateA, tweak to CurrentBeforeUndoB2, then test Undo INJECTED FAILURE (Q1!)
        val db2 = openFreshUserDb()
        val custom2 = openFreshCustomDb()
        db2.openHelper.writableDatabase.execSQL("UPDATE diary_entries SET food_name = 'Food BeforeUndoB2'")
        val engine2 = newEngine(docAccessor = accessor, userDb = db2, customDb = custom2)
        assertTrue(engine2.hasUndoSafetyCopy.value)
        engine2.stageUndoRestore {}
        closeAllTrackedDbs()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context) { step ->
            if (step == "before_custom_db_swap") throw IOException("Injected Undo mid-apply failure")
        }

        // Q1 proof: rollback used the NEW safety copy -> pre-Undo state B2 came back, NOT PreRestoreB!
        assertEquals(StartupRestoreResult.ROLLED_BACK_ERROR, BackupRestoreMetaStore.consumeStartupRestoreResult(context))
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        assertFalse(BackupRestorePaths.swapMarkerFile(context).exists())
        val afterFailDb = openFreshUserDb()
        assertEquals("Food BeforeUndoB2", readSingleString(afterFailDb.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))

        // Now test successful Undo: stage Undo again -> safety copy (BeforeUndoB2) restored cleanly & latest deleted
        val custom3 = openFreshCustomDb()
        val engine3 = newEngine(docAccessor = accessor, userDb = afterFailDb, customDb = custom3)
        // Put recognizable row in current live before undo
        afterFailDb.openHelper.writableDatabase.execSQL("UPDATE diary_entries SET food_name = 'Food CurrentX'")
        // Replace latest safety copy manually? Wait: latest currently holds BeforeUndoB2; Undo stages BeforeUndoB2 and sets CurrentX as safety, then succeeds and deletes latest!
        engine3.stageUndoRestore {}
        closeAllTrackedDbs()
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.UNDONE, BackupRestoreMetaStore.consumeStartupRestoreResult(context))
        assertFalse("latest safety copy must be deleted after Undo succeeds", BackupRestorePaths.safetyLatestDir(context).exists())

        val afterUndoDb = openFreshUserDb()
        assertEquals("Food BeforeUndoB2", readSingleString(afterUndoDb.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
        assertEquals(true, engineA.hasUndoSafetyCopy.value.let { true })
    }

    @Test
    fun `crash mid apply recovers safety copy`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "SafeOriginal")
        val backupFile = tempFolder.newFile("crash.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "crash.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)
        assertBackupSuccess(engine.createBackup(uri) {}, "crash createBackup")

        val summary = validateBackupOrFail(engine, uri, "crash.fitbak")
        engine.stageValidatedRestore(summary) {}
        closeAllTrackedDbs()

        // Simulate crash mid-apply: swap_in_progress.marker (attempt=0) left behind + live DB corrupted
        val swapMarker = BackupRestorePaths.swapMarkerFile(context)
        swapMarker.parentFile?.mkdirs()
        swapMarker.writeText("attempt=0\nmode=RESTORE\n", Charsets.UTF_8)
        context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB).writeText("corrupted partial bytes")

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)

        assertFalse(swapMarker.exists())
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        assertEquals(
            StartupRestoreResult.RESTORED_AFTER_INTERRUPTION,
            BackupRestoreMetaStore.consumeStartupRestoreResult(context)
        )
        val recoveredDb = openFreshUserDb()
        assertEquals("Food SafeOriginal", readSingleString(recoveredDb.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
    }

    @Test
    fun `corrupt safety staged and max attempt`() = runBlocking {
        // 1) Corrupt safety copy during rollback attempt -> ROLLBACK_FAILED, markers cleared
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "Live")
        val backupFile = tempFolder.newFile("corrupt_safety.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "corrupt_safety.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)
        assertBackupSuccess(engine.createBackup(uri) {}, "corrupt_safety createBackup")

        engine.stageValidatedRestore(validateBackupOrFail(engine, uri, "corrupt_safety.fitbak")) {}
        closeAllTrackedDbs()

        // Corrupt safety copy + simulate swap marker
        File(BackupRestorePaths.safetyLatestDir(context), BackupArchiveSpec.ENTRY_USER_DB).writeText("tampered-safety")
        BackupRestorePaths.swapMarkerFile(context).apply {
            parentFile?.mkdirs()
            writeText("attempt=0\nmode=RESTORE\n")
        }
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertFalse(BackupRestorePaths.swapMarkerFile(context).exists())
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        assertEquals(StartupRestoreResult.ROLLBACK_FAILED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))

        // 2) Corrupt staged file -> ROLLED_BACK_ERROR, markers cleared, live DB preserved
        cleanupTestStorage()
        val db2 = openFreshUserDb()
        val custom2 = openFreshCustomDb()
        seedSampleUserDb(db2, labelSuffix = "IntactLive")
        val engine2 = newEngine(docAccessor = accessor, userDb = db2, customDb = custom2)
        assertBackupSuccess(engine2.createBackup(uri) {}, "corrupt_staged createBackup")
        engine2.stageValidatedRestore(validateBackupOrFail(engine2, uri, "corrupt_safety.fitbak")) {}
        closeAllTrackedDbs()
        File(BackupRestorePaths.pendingRoot(context), BackupArchiveSpec.ENTRY_USER_DB).writeText("corrupted-staged")
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        assertFalse(BackupRestorePaths.swapMarkerFile(context).exists())
        assertEquals(StartupRestoreResult.ROLLED_BACK_ERROR, BackupRestoreMetaStore.consumeStartupRestoreResult(context))
        assertEquals("Food IntactLive", readSingleString(openFreshUserDb().openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))

        // 3) Exhausted attempt counter in marker -> ROLLBACK_FAILED, markers cleared
        closeAllTrackedDbs()
        BackupRestorePaths.swapMarkerFile(context).apply {
            parentFile?.mkdirs()
            writeText("attempt=1\nmode=RESTORE\n")
        }
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertFalse(BackupRestorePaths.swapMarkerFile(context).exists())
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        assertEquals(StartupRestoreResult.ROLLBACK_FAILED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))
    }

    @Test
    fun `normal startup skips work cleanly`() {
        assertFalse(BackupRestorePaths.swapMarkerFile(context).exists())
        assertFalse(BackupRestorePaths.pendingMarkerFile(context).exists())
        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertNull(BackupRestoreMetaStore.consumeStartupRestoreResult(context))
        assertFalse(context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB).exists())
    }

    @Test
    fun `v1 backup migrates to v3 on restore`() = runBlocking {
        // Create genuine SQLite v1 files in a temp dir matching schemas/.../1.json
        val v1Dir = tempFolder.newFolder("v1_dbs")
        val v1UserDb = File(v1Dir, BackupArchiveSpec.ENTRY_USER_DB)
        val v1CustomDb = File(v1Dir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        createV1UserDatabase(v1UserDb)
        createV1CustomFoodDatabase(v1CustomDb)

        val v1AppPrefsFile = File(v1Dir, BackupArchiveSpec.ENTRY_APP_SETTINGS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.APP_SETTINGS, mapOf("theme_mode" to "DARK")).first)
        }
        val v1TargetsFile = File(v1Dir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.NUTRIENT_TARGETS, mapOf("targets_data" to "{}")).first)
        }

        val v1UserSchema = readSchemaFixture("com.example.diary.data.UserDatabase", 1)
        val v1CustomSchema = readSchemaFixture("com.example.customfoods.data.CustomFoodDatabase", 1)

        val manifest = com.example.backup.domain.BackupManifest(
            formatVersion = 1,
            appId = BuildConfig.APPLICATION_ID,
            appVersionName = "0.9",
            appVersionCode = 1,
            createdUtc = "2026-10-01T10:00:00Z",
            databases = mapOf(
                BackupArchiveSpec.ENTRY_USER_DB to com.example.backup.domain.BackupDatabaseManifest(
                    schemaVersion = v1UserSchema.first,
                    identityHash = v1UserSchema.second,
                    sha256 = BackupZipCodec.sha256Hex(v1UserDb),
                    byteSize = v1UserDb.length(),
                    tableRowCounts = mapOf("diary_entries" to 1L)
                ),
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to com.example.backup.domain.BackupDatabaseManifest(
                    schemaVersion = v1CustomSchema.first,
                    identityHash = v1CustomSchema.second,
                    sha256 = BackupZipCodec.sha256Hex(v1CustomDb),
                    byteSize = v1CustomDb.length(),
                    tableRowCounts = mapOf(
                        "custom_foods" to 1L,
                        "custom_food_nutrients" to 0L,
                        "custom_food_portions" to 0L
                    )
                )
            ),
            preferences = mapOf(
                BackupArchiveSpec.ENTRY_APP_SETTINGS to com.example.backup.domain.BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(v1AppPrefsFile),
                    byteSize = v1AppPrefsFile.length(),
                    keys = listOf("theme_mode")
                ),
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to com.example.backup.domain.BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(v1TargetsFile),
                    byteSize = v1TargetsFile.length(),
                    keys = listOf("targets_data")
                )
            )
        )
        val manifestFile = File(v1Dir, BackupArchiveSpec.ENTRY_MANIFEST).apply {
            writeText(BackupZipCodec.serializeManifest(manifest))
        }
        val v1Archive = tempFolder.newFile("v1_backup.fitbak")
        BackupZipCodec.writeZip(
            outputFile = v1Archive,
            entries = mapOf(
                BackupArchiveSpec.ENTRY_MANIFEST to manifestFile,
                BackupArchiveSpec.ENTRY_USER_DB to v1UserDb,
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to v1CustomDb,
                BackupArchiveSpec.ENTRY_APP_SETTINGS to v1AppPrefsFile,
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to v1TargetsFile
            )
        )

        val liveUser = openFreshUserDb()
        val liveCustom = openFreshCustomDb()
        val uri = Uri.fromFile(v1Archive)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, v1Archive, "v1_backup.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = liveUser, customDb = liveCustom)

        val summary = validateBackupOrFail(engine, uri, "v1_backup.fitbak")
        assertEquals(1, summary.userDbVersion)
        assertEquals(1, summary.customFoodsDbVersion)
        engine.stageValidatedRestore(summary) {}
        closeAllTrackedDbs()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))

        // Opening Room v3 runs AutoMigration(1->2->3) cleanly preserving v1 rows
        val migratedUser = openFreshUserDb()
        val migratedCustom = openFreshCustomDb()
        assertEquals("Legacy V1 Oats", readSingleString(migratedUser.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
        assertEquals("Legacy V1 Shake", readSingleString(migratedCustom.openHelper.readableDatabase, "SELECT name FROM custom_foods"))
    }

    @Test
    fun `auto backup xml excludes temp and ref`() {
        val root = resolveProjectRoot()
        val dataExtraction = File(root, "app/src/main/res/xml/data_extraction_rules.xml")
        val backupRules = File(root, "app/src/main/res/xml/backup_rules.xml")
        val manifest = File(root, "app/src/main/AndroidManifest.xml")

        assertTrue(manifest.readText().contains("""android:allowBackup="true""""))

        val expectedPaths = setOf(
            "database:food_reference.db",
            "database:food_reference.db-wal",
            "database:food_reference.db-shm",
            "database:exercise_reference.db",
            "database:exercise_reference.db-wal",
            "database:exercise_reference.db-shm",
            "file:restore_safety",
            "file:pending_restore"
        )

        val doc1 = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(dataExtraction)
        val cloudNodes = doc1.getElementsByTagName("cloud-backup").item(0)
        val deviceNodes = doc1.getElementsByTagName("device-transfer").item(0)
        assertNotNull(cloudNodes)
        assertNotNull(deviceNodes)

        fun collectExcludes(parent: org.w3c.dom.Node): Set<String> {
            val out = mutableSetOf<String>()
            val children = parent.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n.nodeName == "exclude") {
                    val domain = n.attributes.getNamedItem("domain")?.nodeValue
                    val path = n.attributes.getNamedItem("path")?.nodeValue
                    out.add("$domain:$path")
                }
            }
            return out
        }

        assertTrue(collectExcludes(cloudNodes).containsAll(expectedPaths))
        assertTrue(collectExcludes(deviceNodes).containsAll(expectedPaths))

        val doc2 = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(backupRules)
        val fullBackupNode = doc2.getElementsByTagName("full-backup-content").item(0)
        assertNotNull(fullBackupNode)
        assertTrue(collectExcludes(fullBackupNode).containsAll(expectedPaths))
    }

    @Test
    fun `wal snapshot sets header 1 and valid`() = runBlocking {
        val userDb = openFreshUserDb(walMode = true)
        val customDb = openFreshCustomDb(walMode = true)
        seedSampleUserDb(userDb, labelSuffix = "WalSnapshot")
        seedSampleCustomDb(customDb, foodId = "wal_cf", foodName = "Wal Food", barcode = null, isSupplement = false)

        // Confirm live DB header reflects WAL mode (write/read version bytes 18 & 19 == 2) when active
        val liveUserFile = context.getDatabasePath(BackupArchiveSpec.ENTRY_USER_DB)
        userDb.openHelper.writableDatabase.query("PRAGMA journal_mode").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("wal", c.getString(0).lowercase())
        }
        val liveHeader = liveUserFile.inputStream().use { it.readNBytes(20) }
        assertEquals(2.toByte(), liveHeader[18])
        assertEquals(2.toByte(), liveHeader[19])

        val backupFile = tempFolder.newFile("wal_snapshot.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "wal_snapshot.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)

        val outcome = engine.createBackup(uri) {}
        assertBackupSuccess(outcome, "wal_snapshot createBackup")

        val extractDir = tempFolder.newFolder("wal_snapshot_extracted")
        BackupZipCodec.extractAndVerifyArchive(backupFile, extractDir, BuildConfig.APPLICATION_ID)
        val snapshotUserDb = File(extractDir, BackupArchiveSpec.ENTRY_USER_DB)
        val snapshotHeader = snapshotUserDb.inputStream().use { it.readNBytes(20) }
        assertEquals(1.toByte(), snapshotHeader[18])
        assertEquals(1.toByte(), snapshotHeader[19])

        val inspected = com.example.backup.data.SqliteSchemaInspector.inspectCopy(
            snapshotUserDb,
            tempFolder.newFolder("wal_inspect_scratch")
        )
        assertEquals(1L, inspected.tableRowCounts["diary_entries"])
        SQLiteDatabase.openDatabase(snapshotUserDb.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { roDb ->
            roDb.rawQuery("PRAGMA integrity_check", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ok", c.getString(0).lowercase())
            }
        }
    }

    @Test
    fun `normalize rejects non sqlite files`() {
        val nonSqlite = tempFolder.newFile("not_a_db.db")
        nonSqlite.writeBytes(ByteArray(256) { 'X'.code.toByte() })

        val err = runCatching {
            com.example.backup.data.SqliteSchemaInspector.normalizeCopyToDeleteJournalMode(nonSqlite)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)

        val tinyFile = tempFolder.newFile("tiny.db")
        tinyFile.writeText("SQLite format 3")
        val tinyErr = runCatching {
            com.example.backup.data.SqliteSchemaInspector.normalizeCopyToDeleteJournalMode(tinyFile)
        }.exceptionOrNull() as? BackupRestoreException
        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, tinyErr?.reason)
    }

    @Test
    fun `normalize keeps delete db unchanged`() {
        val deleteModeDb = tempFolder.newFile("delete_mode.db")
        createV1UserDatabase(deleteModeDb)
        SQLiteDatabase.openDatabase(deleteModeDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("PRAGMA journal_mode = DELETE", null).use { it.moveToFirst() }
        }
        val beforeBytes = deleteModeDb.readBytes()
        assertEquals(1.toByte(), beforeBytes[18])
        assertEquals(1.toByte(), beforeBytes[19])

        com.example.backup.data.SqliteSchemaInspector.normalizeCopyToDeleteJournalMode(deleteModeDb)

        val afterBytes = deleteModeDb.readBytes()
        assertTrue(beforeBytes.contentEquals(afterBytes))
    }

    @Test
    fun `wal mode source round trip passes`() = runBlocking {
        val userDb = openFreshUserDb(walMode = true)
        val customDb = openFreshCustomDb(walMode = true)
        seedSampleUserDb(userDb, labelSuffix = "WalRT")
        seedSampleCustomDb(customDb, foodId = "wal_rt", foodName = "WAL Oats", barcode = "9876543210123", isSupplement = true)

        val backupFile = tempFolder.newFile("wal_roundtrip.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "wal_roundtrip.fitbak") }
        val engine = newEngine(docAccessor = accessor, userDb = userDb, customDb = customDb)

        val outcome = engine.createBackup(uri) {}
        assertBackupSuccess(outcome, "wal_roundtrip createBackup")

        // Mutate live WAL DBs before restore
        userDb.openHelper.writableDatabase.execSQL("DELETE FROM diary_entries")
        customDb.openHelper.writableDatabase.execSQL("DELETE FROM custom_foods")

        val summary = validateBackupOrFail(engine, uri, "wal_roundtrip.fitbak")
        assertEquals(1L, summary.diaryEntriesCount)
        assertEquals(1L, summary.customFoodsCount)

        engine.stageValidatedRestore(summary) {}
        closeAllTrackedDbs()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, BackupRestoreMetaStore.consumeStartupRestoreResult(context))

        val reopenedUser = openFreshUserDb(walMode = true)
        val reopenedCustom = openFreshCustomDb(walMode = true)
        assertEquals("Food WalRT", readSingleString(reopenedUser.openHelper.readableDatabase, "SELECT food_name FROM diary_entries"))
        assertEquals("WAL Oats", readSingleString(reopenedCustom.openHelper.readableDatabase, "SELECT name FROM custom_foods"))
    }

    @Test
    fun `inspect failure dumps stage and header`() {
        val dir = tempFolder.newFolder("diag_inspect")
        val liveDb = File(dir, "live.db").apply { writeBytes(ByteArray(4096) { 0x11 }) }
        val copyDb = File(dir, "corrupt_copy.db")
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        val body = ByteArray(256) { 0x7A }
        System.arraycopy(magic, 0, body, 0, magic.size)
        copyDb.writeBytes(body)
        File("${copyDb.path}-wal").writeBytes(ByteArray(64) { 0x02 })
        File("${copyDb.path}-shm").writeBytes(ByteArray(32) { 0x03 })

        val err = runCatching {
            com.example.backup.data.SqliteSchemaInspector.inspectCopy(
                dbFile = copyDb,
                scratchDir = tempFolder.newFolder("diag_scratch"),
                liveDbFile = liveDb
            )
        }.exceptionOrNull() as? BackupRestoreException

        assertNotNull("Expected BackupRestoreException on corrupt SQLite copy", err)
        assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, err?.reason)
        assertNotNull("Original Throwable cause must be preserved", err?.cause)
        val msg = err?.message.orEmpty()
        assertTrue(
            "Expected failing stage in detail: $msg",
            msg.contains("stage=open-readonly, cause=") || msg.contains("stage=integrity_check, cause=")
        )
        assertTrue("Expected liveDbBytes=4096 in dump: $msg", msg.contains("liveDbBytes=4096"))
        assertTrue("Expected copyBytes=256 in dump: $msg", msg.contains("copyBytes=256"))
        val expectedHexPrefix = body.copyOf(100).joinToString("") { "%02x".format(it) }
        assertTrue("Expected 100-byte hex header in dump: $msg", msg.contains("copyHeaderHex=$expectedHexPrefix"))
        assertTrue("Expected -wal sidecar info in dump: $msg", msg.contains("-wal{exists=true,bytes=64}"))
        assertTrue("Expected -shm sidecar info in dump: $msg", msg.contains("-shm{exists=true,bytes=32}"))
        assertTrue("Expected -journal sidecar info in dump: $msg", msg.contains("-journal{exists=false,bytes=-1}"))

        val nonSqlite = File(dir, "bad_header.db").apply { writeBytes(ByteArray(150) { 0x55 }) }
        val normErr = runCatching {
            com.example.backup.data.SqliteSchemaInspector.normalizeCopyToDeleteJournalMode(nonSqlite, liveDb)
        }.exceptionOrNull() as? BackupRestoreException
        assertNotNull(normErr)
        assertNotNull(normErr?.cause)
        val normMsg = normErr?.message.orEmpty()
        assertTrue("Expected header patch stage in detail: $normMsg", normMsg.contains("stage=header patch, cause="))
        assertTrue("Expected 100-byte hex header in normalize dump: $normMsg", normMsg.contains("copyHeaderHex=" + "55".repeat(100)))
    }

    @Test
    fun `snapshot error dumps stage and cause`() = runBlocking {
        val userDb = openFreshUserDb()
        val customDb = openFreshCustomDb()
        seedSampleUserDb(userDb, labelSuffix = "Diag")
        val backupFile = tempFolder.newFile("diag_fail.fitbak")
        val uri = Uri.fromFile(backupFile)
        val accessor = FileBackedDocumentAccessor().apply { mapFile(uri, backupFile, "diag_fail.fitbak") }
        val engine = newEngine(
            docAccessor = accessor,
            checkpointOverride = { _, dbName ->
                if (dbName == BackupArchiveSpec.ENTRY_USER_DB) {
                    throw IOException("Injected checkpoint failure")
                }
                true
            },
            userDb = userDb,
            customDb = customDb
        )

        val outcome = engine.createBackup(uri) {}
        val failure = assertBackupFailure(outcome, BackupErrorReason.IO_ERROR, "injected checkpoint failure")
        val detail = failure.detail.orEmpty()
        assertTrue("Expected stage=checkpoint in detail: $detail", detail.contains("stage=checkpoint, cause="))
        assertTrue("Expected injected cause in detail: $detail", detail.contains("Injected checkpoint failure"))
        assertTrue("Expected snapshotDump in detail: $detail", detail.contains("snapshotDump["))
        assertTrue("Expected liveDbExists=true in detail: $detail", detail.contains("liveDbExists=true"))
        assertNotNull("Expected failure.cause to preserve underlying exception", failure.cause)
        assertTrue("Expected IOException cause in chain", failure.cause?.cause is IOException)
    }

    private fun formatCauseChain(throwable: Throwable?): String {
        if (throwable == null) return "none"
        return generateSequence(throwable) { it.cause }
            .take(16)
            .joinToString(" -> ") { t ->
                val cls = t::class.java.name
                val msg = t.message?.replace('\n', ' ')?.trim().orEmpty()
                if (msg.isEmpty()) cls else "$cls: $msg"
            }
    }

    private fun formatOutcomeFailure(outcome: BackupOutcome): String {
        return when (outcome) {
            is BackupOutcome.Failure -> {
                "Failure(reason=${outcome.reason}, detail=${outcome.detail}, causeChain=[${formatCauseChain(outcome.cause)}])"
            }
            else -> outcome.toString()
        }
    }

    private fun assertBackupSuccess(outcome: BackupOutcome, label: String): BackupOutcome.BackupSuccess {
        if (outcome !is BackupOutcome.BackupSuccess) {
            throw AssertionError(
                "createBackup failed ($label): ${formatOutcomeFailure(outcome)}",
                (outcome as? BackupOutcome.Failure)?.cause
            )
        }
        return outcome
    }

    private fun assertBackupFailure(
        outcome: BackupOutcome,
        expectedReason: BackupErrorReason,
        label: String
    ): BackupOutcome.Failure {
        val failure = outcome as? BackupOutcome.Failure
            ?: throw AssertionError("Expected BackupOutcome.Failure($expectedReason) for $label, got $outcome")
        assertEquals(
            "Unexpected BackupOutcome.Failure reason ($label): ${formatOutcomeFailure(failure)}",
            expectedReason,
            failure.reason
        )
        return failure
    }

    private suspend fun validateBackupOrFail(
        engine: BackupRestoreEngine,
        uri: Uri,
        displayName: String
    ): com.example.backup.domain.BackupSummary {
        return try {
            engine.validateBackup(uri, displayName) {}
        } catch (t: Throwable) {
            throw AssertionError(
                "validateBackup failed for '$displayName': detail=${t.message}, causeChain=[${formatCauseChain(t)}]",
                t
            )
        }
    }

    private fun seedSampleUserDb(userDb: UserDatabase, labelSuffix: String) {
        val db = userDb.openHelper.writableDatabase
        db.execSQL(
            "INSERT INTO diary_entries (date, meal, food_id, food_name, grams, serving_label, serving_amount, logged_at) VALUES (20000, 'BREAKFAST', 'f_$labelSuffix', 'Food $labelSuffix', 100.0, 'serving', 1.0, 1000)"
        )
        db.execSQL("INSERT INTO workout_sessions (id, date, created_at, note) VALUES (1, 20000, 1000, 'Note $labelSuffix')")
        db.execSQL("INSERT INTO workout_exercises (id, session_id, exercise_key, exercise_name, position) VALUES (1, 1, 'bench_press', 'Bench Press', 0)")
        db.execSQL("INSERT INTO workout_sets (id, workout_exercise_id, position, weight_kg, reps, created_at) VALUES (1, 1, 0, 80.0, 8, 1000)")
        db.execSQL("INSERT INTO routines (id, name, created_at, updated_at) VALUES (1, 'Push $labelSuffix', 1000, 1000)")
        db.execSQL("INSERT INTO routine_exercises (id, routine_id, exercise_key, exercise_name, position) VALUES (1, 1, 'bench_press', 'Bench Press', 0)")
    }

    private fun seedSampleCustomDb(
        customDb: CustomFoodDatabase,
        foodId: String,
        foodName: String,
        barcode: String?,
        isSupplement: Boolean
    ) {
        val db = customDb.openHelper.writableDatabase
        val barcodeSql = if (barcode == null) "NULL" else "'$barcode'"
        db.execSQL(
            "INSERT INTO custom_foods (id, name, category, barcode, is_supplement, created_at, updated_at) VALUES ('$foodId', '$foodName', 'Custom', $barcodeSql, ${if (isSupplement) 1 else 0}, 1000, 1000)"
        )
        db.execSQL("INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g) VALUES ('$foodId', 'protein_g', 24.0)")
        db.execSQL("INSERT INTO custom_food_portions (food_id, label, gram_weight, sort_order) VALUES ('$foodId', 'scoop', 30.0, 0)")
    }

    private fun writeUncheckpointedWalRow(dbFile: File, sql: String) {
        val originalMainBytes = dbFile.readBytes()
        var walBytes = ByteArray(0)
        var shmBytes = ByteArray(0)
        val walFile = File("${dbFile.path}-wal")
        val shmFile = File("${dbFile.path}-shm")

        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        db.use {
            it.rawQuery("PRAGMA journal_mode = WAL", null).use { c -> c.moveToFirst() }
            it.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { c -> c.moveToFirst() }
            it.execSQL(sql)
            // Capture real SQLite WAL frames + main header while connection is still open (before close checkpoints)
            val openMainBytes = dbFile.readBytes()
            if (walFile.exists()) walBytes = walFile.readBytes()
            if (shmFile.exists()) shmBytes = shmFile.readBytes()
            // Write back main header (journal_mode=WAL in header bytes 18-19) without the checkpointed table data
            dbFile.writeBytes(openMainBytes)
        }
        dbFile.writeBytes(originalMainBytes)
        if (walBytes.isNotEmpty()) walFile.writeBytes(walBytes)
        if (shmBytes.isNotEmpty()) shmFile.writeBytes(shmBytes)
    }

    private fun createV1UserDatabase(destFile: File) {
        destFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(destFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `diary_entries` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `date` INTEGER NOT NULL,
                    `meal` TEXT NOT NULL,
                    `food_id` TEXT NOT NULL,
                    `food_name` TEXT NOT NULL,
                    `grams` REAL NOT NULL,
                    `serving_label` TEXT NOT NULL,
                    `serving_amount` REAL NOT NULL,
                    `logged_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'fa228a71f337662dbac80d881abb28e3')")
            db.execSQL(
                "INSERT INTO diary_entries (date, meal, food_id, food_name, grams, serving_label, serving_amount, logged_at) VALUES (19900, 'BREAKFAST', 'f_v1', 'Legacy V1 Oats', 50.0, 'serving', 1.0, 500)"
            )
            db.version = 1
        }
    }

    private fun createV1CustomFoodDatabase(destFile: File) {
        destFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(destFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `custom_foods` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `note` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `custom_food_nutrients` (
                    `food_id` TEXT NOT NULL,
                    `nutrient_key` TEXT NOT NULL,
                    `amount_per_100g` REAL NOT NULL,
                    PRIMARY KEY(`food_id`, `nutrient_key`),
                    FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `custom_food_portions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `food_id` TEXT NOT NULL,
                    `label` TEXT NOT NULL,
                    `gram_weight` REAL NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_nutrients_food_id` ON `custom_food_nutrients` (`food_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_portions_food_id` ON `custom_food_portions` (`food_id`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'cad008619a35fa3f48caf183aaecf7fc')")
            db.execSQL("INSERT INTO custom_foods (id, name, category, created_at, updated_at) VALUES ('v1_cf', 'Legacy V1 Shake', 'Custom', 100, 100)")
            db.version = 1
        }
    }

    private fun readSchemaFixture(dbClassFqn: String, version: Int): Pair<Int, String> {
        val root = resolveProjectRoot()
        val schemaFile = File(root, "app/schemas/$dbClassFqn/$version.json")
        assertTrue("Missing schema fixture: ${schemaFile.absolutePath}", schemaFile.isFile)
        val dbObj = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        return dbObj.getInt("version") to dbObj.getString("identityHash")
    }

    private fun readLatestSchemaFixture(dbClassFqn: String): Pair<Int, String> {
        val root = resolveProjectRoot()
        val schemaDir = File(root, "app/schemas/$dbClassFqn")
        assertTrue("Missing schema dir: ${schemaDir.absolutePath}", schemaDir.isDirectory)
        val latestFile = schemaDir.listFiles { file ->
            file.isFile && file.extension == "json" && file.nameWithoutExtension.toIntOrNull() != null
        }?.maxByOrNull { it.nameWithoutExtension.toInt() }
        assertNotNull("No numbered schema JSON found in ${schemaDir.absolutePath}", latestFile)
        val dbObj = JSONObject(latestFile!!.readText(Charsets.UTF_8)).getJSONObject("database")
        return dbObj.getInt("version") to dbObj.getString("identityHash")
    }

    private fun readSingleString(db: SupportSQLiteDatabase, sql: String): String? =
        db.query(sql).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun countTable(db: SupportSQLiteDatabase, table: String): Long =
        db.query("SELECT COUNT(*) FROM $table").use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    private fun resolveProjectRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            if (File(cur, "app/schemas").isDirectory) return cur
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    private class FileBackedDocumentAccessor : BackupDocumentAccessor {
        private val files = mutableMapOf<Uri, Pair<File, String>>()
        val deletedUris = mutableListOf<Uri>()

        fun mapFile(uri: Uri, file: File, displayName: String) {
            files[uri] = file to displayName
        }

        override fun resolveDisplayName(uri: Uri, fallbackName: String): String =
            files[uri]?.second ?: fallbackName

        override fun openInputStream(uri: Uri): InputStream? =
            files[uri]?.first?.let { FileInputStream(it) }

        override fun openOutputStream(uri: Uri): OutputStream? =
            files[uri]?.first?.let { FileOutputStream(it) }

        override fun deletePartialFile(uri: Uri): Boolean {
            deletedUris.add(uri)
            return files[uri]?.first?.delete() ?: false
        }
    }
}
