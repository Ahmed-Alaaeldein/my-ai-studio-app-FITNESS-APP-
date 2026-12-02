package com.example.savedmeals.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.backup.data.AppRestarter
import com.example.backup.data.BackupDocumentAccessor
import com.example.backup.data.BackupRestoreEngine
import com.example.backup.data.BackupRestorePaths
import com.example.backup.data.StartupRestoreApplier
import com.example.backup.data.StorageSpaceChecker
import com.example.backup.domain.BackupArchiveSpec
import com.example.backup.domain.BackupDatabaseManifest
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupManifest
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupPrefsManifest
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupZipCodec
import com.example.backup.domain.PrefStore
import com.example.backup.domain.StartupRestoreResult
import com.example.customfoods.data.CustomFoodDatabase
import com.example.diary.data.UserDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SavedMealsBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val openedDbs = mutableListOf<RoomDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cleanupStorage()
    }

    @After
    fun tearDown() {
        openedDbs.forEach { if (it.isOpen) it.close() }
        openedDbs.clear()
        cleanupStorage()
    }

    private fun cleanupStorage() {
        context.deleteDatabase(BackupArchiveSpec.ENTRY_USER_DB)
        context.deleteDatabase(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        BackupRestorePaths.safetyRoot(context).deleteRecursively()
        BackupRestorePaths.pendingRoot(context).deleteRecursively()
        BackupRestorePaths.pendingStagingDir(context).deleteRecursively()
        BackupRestorePaths.cacheCreateDir(context).deleteRecursively()
        BackupRestorePaths.cacheValidateDir(context).deleteRecursively()
        File(context.cacheDir, "startup_verify").deleteRecursively()
        File(context.cacheDir, "startup_rollback_verify").deleteRecursively()
    }

    @Test
    fun v4BackupValidatesAndRestoresToV5() = runBlocking {
        val archiveFile = buildV4FitbakArchive(overrideUserHash = null)
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()

        val uri = Uri.fromFile(archiveFile)
        val accessor = TestDocAccessor(uri to archiveFile)
        val engine = newEngine(accessor, liveUser, liveCustom)

        val summary = engine.validateBackup(uri, "v4.fitbak") {}
        assertEquals(4, summary.userDbVersion)
        assertEquals(1L, summary.diaryEntriesCount)
        assertEquals(1L, summary.workoutSessionsCount)
        assertEquals(1L, summary.routinesCount)

        engine.stageValidatedRestore(summary) {}
        liveUser.close()
        liveCustom.close()
        openedDbs.clear()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, engine.consumeStartupRestoreResult())

        val restoredUser = openUserDb()
        assertEquals(1, restoredUser.diaryDao().getEntriesForDateSync(20050L).size)
        assertEquals(1, restoredUser.workoutLogDao().getSessionsWithExercisesInRange(20000L, 20100L).size)
        assertEquals(74.2, restoredUser.weightEntryDao().getByDateSync(20050L)!!.weightKg, 0.0001)
        val savedMealsExists = restoredUser.openHelper.readableDatabase.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='saved_meals'"
        ).use { it.moveToFirst() }
        val savedItemsExists = restoredUser.openHelper.readableDatabase.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='saved_meal_items'"
        ).use { it.moveToFirst() }
        assertTrue(savedMealsExists)
        assertTrue(savedItemsExists)
        assertTrue(restoredUser.savedMealDao().getAllWithItemsSync().isEmpty())
    }

    @Test
    fun v5BackupManifestCountsSavedMealTables() = runBlocking {
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()
        liveUser.savedMealDao().insertMealWithItems(
            SavedMealEntity(name = "Morning Oats", createdAt = 100L),
            listOf(
                SavedMealItemEntity(0L, 0L, 0, "f1", "Oats", 1.0, "cup", 80.0),
                SavedMealItemEntity(0L, 0L, 1, "f2", "Milk", 1.0, "cup", 240.0)
            )
        )

        val outFile = tempFolder.newFile("v5_backup.fitbak")
        val uri = Uri.fromFile(outFile)
        val accessor = TestDocAccessor(uri to outFile)
        val engine = newEngine(accessor, liveUser, liveCustom)

        val outcome = engine.createBackup(uri) {}
        assertTrue("Expected BackupSuccess, got $outcome", outcome is BackupOutcome.BackupSuccess)

        val entryNames = ZipFile(outFile).use { zip -> zip.entries().toList().map { it.name }.toSet() }
        assertEquals(BackupArchiveSpec.REQUIRED_PAYLOAD_ENTRIES + BackupArchiveSpec.ENTRY_MANIFEST, entryNames)

        val extractDir = tempFolder.newFolder("v5_extract")
        val manifest = BackupZipCodec.extractAndVerifyArchive(
            archiveFile = outFile,
            destDir = extractDir,
            expectedAppId = BuildConfig.APPLICATION_ID
        )
        val userManifest = manifest.databases.getValue(BackupArchiveSpec.ENTRY_USER_DB)
        assertEquals(
            readLatestSchemaVersion("com.example.diary.data.UserDatabase"),
            userManifest.schemaVersion
        )
        assertEquals(1L, userManifest.tableRowCounts["saved_meals"])
        assertEquals(2L, userManifest.tableRowCounts["saved_meal_items"])
    }

    @Test
    fun v5RoundTripRestoresSavedMealsAndItems() = runBlocking {
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()
        liveUser.savedMealDao().insertMealWithItems(
            SavedMealEntity(name = "Power Lunch", createdAt = 1_000L, lastUsedAt = 2_000L),
            listOf(
                SavedMealItemEntity(0L, 0L, 0, "f1", "Chicken", 150.0, "g", 150.0),
                SavedMealItemEntity(0L, 0L, 1, "f2", "Rice", 200.0, "g", 200.0)
            )
        )

        val outFile = tempFolder.newFile("v5_roundtrip.fitbak")
        val uri = Uri.fromFile(outFile)
        val accessor = TestDocAccessor(uri to outFile)
        val engine = newEngine(accessor, liveUser, liveCustom)

        assertTrue(engine.createBackup(uri) {} is BackupOutcome.BackupSuccess)

        // Wipe saved meals before restore
        liveUser.openHelper.writableDatabase.execSQL("DELETE FROM saved_meals")
        assertTrue(liveUser.savedMealDao().getAllWithItemsSync().isEmpty())

        val summary = engine.validateBackup(uri, "v5_roundtrip.fitbak") {}
        engine.stageValidatedRestore(summary) {}
        liveUser.close()
        liveCustom.close()
        openedDbs.clear()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, engine.consumeStartupRestoreResult())

        val restoredUser = openUserDb()
        val meals = restoredUser.savedMealDao().getAllWithItemsSync()
        assertEquals(1, meals.size)
        assertEquals("Power Lunch", meals[0].meal.name)
        assertEquals(2_000L, meals[0].meal.lastUsedAt)
        assertEquals(2, meals[0].items.size)
        assertEquals(listOf("f1", "f2"), meals[0].items.sortedBy { it.position }.map { it.foodId })
    }

    @Test
    fun unknownV4SchemaHashIsRejected() = runBlocking {
        val tamperedArchive = buildV4FitbakArchive(overrideUserHash = "tampered_unknown_v4_hash")
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()
        val uri = Uri.fromFile(tamperedArchive)
        val accessor = TestDocAccessor(uri to tamperedArchive)
        val engine = newEngine(accessor, liveUser, liveCustom)

        try {
            engine.validateBackup(uri, "bad_v4.fitbak") {}
            fail("Expected CORRUPT_OR_TAMPERED for unknown v4 identityHash")
        } catch (bre: BackupRestoreException) {
            assertEquals(BackupErrorReason.CORRUPT_OR_TAMPERED, bre.reason)
        }
    }

    private fun openUserDb(): UserDatabase {
        return Room.databaseBuilder(context, UserDatabase::class.java, BackupArchiveSpec.ENTRY_USER_DB)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
            .also { openedDbs.add(it) }
    }

    private fun openCustomDb(): CustomFoodDatabase {
        return Room.databaseBuilder(context, CustomFoodDatabase::class.java, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
            .also { openedDbs.add(it) }
    }

    private fun newEngine(
        accessor: BackupDocumentAccessor,
        userDb: UserDatabase,
        customDb: CustomFoodDatabase
    ): BackupRestoreEngine {
        return BackupRestoreEngine(
            context = context,
            documentAccessor = accessor,
            storageSpaceChecker = StorageSpaceChecker { 512L * 1024L * 1024L },
            appRestarter = AppRestarter {},
            clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC),
            userDbProvider = { userDb },
            customFoodDbProvider = { customDb }
        )
    }

    private fun buildV4FitbakArchive(overrideUserHash: String?): File {
        val dir = tempFolder.newFolder("v4_src_${overrideUserHash ?: "valid"}")
        val userDbFile = File(dir, BackupArchiveSpec.ENTRY_USER_DB)
        val customDbFile = File(dir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)

        val root = resolveProjectRoot()
        val userV4Hash = buildDbFromSchema(
            schemaFile = File(root, "app/schemas/com.example.diary.data.UserDatabase/4.json"),
            dbFile = userDbFile,
            overrideHash = overrideUserHash
        ) { db ->
            db.execSQL(
                "INSERT INTO diary_entries (id, date, meal, food_id, food_name, grams, serving_label, serving_amount, logged_at) " +
                    "VALUES (1, 20050, 'LUNCH', 'f1', 'Rice', 150.0, 'g', 150.0, 1732800000000)"
            )
            db.execSQL("INSERT INTO workout_sessions (id, date, created_at) VALUES (1, 20050, 1732800000000)")
            db.execSQL(
                "INSERT INTO workout_exercises (id, session_id, exercise_key, exercise_name, position) " +
                    "VALUES (1, 1, 'squat', 'Squat', 0)"
            )
            db.execSQL(
                "INSERT INTO workout_sets (id, workout_exercise_id, position, weight_kg, reps, created_at) " +
                    "VALUES (1, 1, 0, 100.0, 5, 1732800000000)"
            )
            db.execSQL("INSERT INTO routines (id, name, created_at, updated_at) VALUES (1, 'Legs', 1732800000000, 1732800000000)")
            db.execSQL(
                "INSERT INTO routine_exercises (id, routine_id, exercise_key, exercise_name, position, planned_sets) " +
                    "VALUES (1, 1, 'squat', 'Squat', 0, 3)"
            )
            db.execSQL(
                "INSERT INTO weight_entries (id, date, weight_kg, note, created_at) VALUES (1, 20050, 74.2, 'am', 1732800000000)"
            )
        }

        val customV1Hash = buildDbFromSchema(
            schemaFile = File(root, "app/schemas/com.example.customfoods.data.CustomFoodDatabase/1.json"),
            dbFile = customDbFile,
            overrideHash = null
        ) { db ->
            db.execSQL(
                "INSERT INTO custom_foods (id, name, category, created_at, updated_at) " +
                    "VALUES ('cf_1', 'Whey', 'Supplement', 100, 100)"
            )
        }

        val appPrefsFile = File(dir, BackupArchiveSpec.ENTRY_APP_SETTINGS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.APP_SETTINGS, mapOf("theme_mode" to "LIGHT")).first)
        }
        val targetsFile = File(dir, BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS).apply {
            writeText(BackupZipCodec.serializePreferences(PrefStore.NUTRIENT_TARGETS, mapOf("targets_data" to "{}")).first)
        }

        val manifest = BackupManifest(
            formatVersion = BackupArchiveSpec.FORMAT_VERSION,
            appId = BuildConfig.APPLICATION_ID,
            appVersionName = "1.0",
            appVersionCode = 1,
            createdUtc = "2026-11-30T10:00:00Z",
            databases = mapOf(
                BackupArchiveSpec.ENTRY_USER_DB to BackupDatabaseManifest(
                    schemaVersion = 4,
                    identityHash = userV4Hash,
                    sha256 = BackupZipCodec.sha256Hex(userDbFile),
                    byteSize = userDbFile.length(),
                    tableRowCounts = mapOf(
                        "diary_entries" to 1L,
                        "routine_exercises" to 1L,
                        "routines" to 1L,
                        "weight_entries" to 1L,
                        "workout_exercises" to 1L,
                        "workout_sessions" to 1L,
                        "workout_sets" to 1L
                    )
                ),
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to BackupDatabaseManifest(
                    schemaVersion = 1,
                    identityHash = customV1Hash,
                    sha256 = BackupZipCodec.sha256Hex(customDbFile),
                    byteSize = customDbFile.length(),
                    tableRowCounts = mapOf(
                        "custom_food_nutrients" to 0L,
                        "custom_food_portions" to 0L,
                        "custom_foods" to 1L
                    )
                )
            ),
            preferences = mapOf(
                BackupArchiveSpec.ENTRY_APP_SETTINGS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(appPrefsFile),
                    byteSize = appPrefsFile.length(),
                    keys = listOf("theme_mode")
                ),
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to BackupPrefsManifest(
                    sha256 = BackupZipCodec.sha256Hex(targetsFile),
                    byteSize = targetsFile.length(),
                    keys = listOf("targets_data")
                )
            )
        )
        val manifestFile = File(dir, BackupArchiveSpec.ENTRY_MANIFEST).apply {
            writeText(BackupZipCodec.serializeManifest(manifest))
        }
        val outArchive = tempFolder.newFile("bak_${overrideUserHash ?: "v4"}.fitbak")
        BackupZipCodec.writeZip(
            outputFile = outArchive,
            entries = mapOf(
                BackupArchiveSpec.ENTRY_MANIFEST to manifestFile,
                BackupArchiveSpec.ENTRY_USER_DB to userDbFile,
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to customDbFile,
                BackupArchiveSpec.ENTRY_APP_SETTINGS to appPrefsFile,
                BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS to targetsFile
            )
        )
        return outArchive
    }

    private fun buildDbFromSchema(
        schemaFile: File,
        dbFile: File,
        overrideHash: String?,
        populate: (SQLiteDatabase) -> Unit
    ): String {
        val dbObj = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val version = dbObj.getInt("version")
        val actualHash = overrideHash ?: dbObj.getString("identityHash")
        val entities = dbObj.getJSONArray("entities")
        val setupQueries = dbObj.getJSONArray("setupQueries")

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName))
                    }
                }
            }
            for (i in 0 until setupQueries.length()) {
                db.execSQL(setupQueries.getString(i))
            }
            if (overrideHash != null) {
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$overrideHash')")
            }
            populate(db)
            db.version = version
        }
        return actualHash
    }

    private fun readLatestSchemaVersion(dbClassFqn: String): Int {
        val schemaDir = File(resolveProjectRoot(), "app/schemas/$dbClassFqn")
        assertTrue("Missing schema dir: ${schemaDir.absolutePath}", schemaDir.isDirectory)
        val latestFile = schemaDir.listFiles { file ->
            file.isFile && file.extension == "json" && file.nameWithoutExtension.toIntOrNull() != null
        }?.maxByOrNull { it.nameWithoutExtension.toInt() }
        requireNotNull(latestFile) { "No numbered schema JSON found in ${schemaDir.absolutePath}" }
        return JSONObject(latestFile.readText(Charsets.UTF_8))
            .getJSONObject("database")
            .getInt("version")
    }

    private fun resolveProjectRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            if (File(cur, "app/schemas").isDirectory) return cur
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    private class TestDocAccessor(vararg pairs: Pair<Uri, File>) : BackupDocumentAccessor {
        private val map = pairs.toMap()
        override fun resolveDisplayName(uri: Uri, fallbackName: String): String =
            map[uri]?.name ?: fallbackName
        override fun openInputStream(uri: Uri): InputStream? =
            map[uri]?.let { FileInputStream(it) }
        override fun openOutputStream(uri: Uri): OutputStream? =
            map[uri]?.let { FileOutputStream(it) }
        override fun deletePartialFile(uri: Uri): Boolean =
            map[uri]?.delete() ?: false
    }
}
