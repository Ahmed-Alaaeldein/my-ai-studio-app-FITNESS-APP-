package com.example.recipes.data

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
import com.example.backup.domain.BackupManifest
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupPrefsManifest
import com.example.backup.domain.BackupZipCodec
import com.example.backup.domain.PrefStore
import com.example.backup.domain.StartupRestoreResult
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.diary.data.UserDatabase
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import com.example.recipes.bundled.data.BundledImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BundledBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val openedDbs = mutableListOf<RoomDatabase>()
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC)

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
    fun v4BackupRestoresIntoV5AppAndMigrates() = runBlocking {
        val archiveFile = buildV4CustomFitbakArchive()
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()

        val uri = Uri.fromFile(archiveFile)
        val engine = newEngine(TestDocAccessor(uri to archiveFile), liveUser, liveCustom)

        val summary = engine.validateBackup(uri, "v4_custom.fitbak") {}
        assertEquals(4, summary.customFoodsDbVersion)
        assertEquals(1L, summary.customFoodsCount)

        engine.stageValidatedRestore(summary) {}
        liveUser.close()
        liveCustom.close()
        openedDbs.clear()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, engine.consumeStartupRestoreResult())

        val restoredCustom = openCustomDb()
        assertEquals("V4 Dish", restoredCustom.customFoodDao().getCustomFoodByIdDirect("CUSTOM:v4_dish")?.name)
        assertNotNull(restoredCustom.recipeDao().getRecipeByFoodId("CUSTOM:v4_dish"))
        assertEquals(0, restoredCustom.bundledRecipeDao().getLogCount())
    }

    @Test
    fun v5BackupCountsAndRetainsBundledLogOnRestore() = runBlocking {
        val liveUser = openUserDb()
        val liveCustom = openCustomDb()
        val foodDb = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { openedDbs.add(it) }

        val foodDao = foodDb.foodDao()
        foodDao.insertNutrients(listOf(NutrientEntity(NUTRIENT_KEY_ENERGY_KCAL, "Energy", "kcal", "General", 1, true)))
        foodDao.insertFoods(listOf(FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA")))
        foodDao.insertFoodNutrients(listOf(FoodNutrientEntity("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 380.0)))

        val customRepo = DefaultCustomFoodsRepository(liveCustom.customFoodDao(), fixedClock)
        val routingFoods = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customRepo,
            foodDao = foodDao
        )
        val files = mapOf(
            "recipes/egypt/manifest.json" to """{"packId":"egypt","dataVersion":1}""",
            "recipes/egypt/recipes.jsonl" to """{"key":"oat_bowl","name":"Oat Bowl","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        )
        val importer = BundledImporter(
            database = liveCustom,
            recipeDao = liveCustom.recipeDao(),
            bundledRecipeDao = liveCustom.bundledRecipeDao(),
            customFoodsRepository = customRepo,
            foodsRepository = routingFoods,
            listPacks = { listOf("egypt") },
            openAsset = { path -> files[path]?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) } },
            clock = fixedClock,
            ioDispatcher = Dispatchers.Unconfined
        )
        val report = importer.importAllPacks()
        assertEquals(1, report.created)

        val archiveFile = tempFolder.newFile("v5_bundled.fitbak")
        val uri = Uri.fromFile(archiveFile)
        val engine = newEngine(TestDocAccessor(uri to archiveFile), liveUser, liveCustom)

        val outcome = engine.createBackup(uri) {}
        assertTrue(outcome is BackupOutcome.BackupSuccess)

        val extractDir = tempFolder.newFolder("v5_extract")
        val manifest = BackupZipCodec.extractAndVerifyArchive(
            archiveFile = archiveFile,
            destDir = extractDir,
            expectedAppId = BuildConfig.APPLICATION_ID
        )
        val customManifest = manifest.databases.getValue(BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)
        assertEquals(
            readLatestSchemaVersion("com.example.customfoods.data.CustomFoodDatabase"),
            customManifest.schemaVersion
        )
        assertEquals(1L, customManifest.tableRowCounts["bundled_recipe_log"])
        assertEquals(1L, customManifest.tableRowCounts["recipes"])

        // Clear live custom DB, then restore v5 backup and confirm log + recipe survive
        liveCustom.bundledRecipeDao().let { dao ->
            assertEquals(1, dao.getLogCount())
        }
        val summary = engine.validateBackup(uri, "v5_bundled.fitbak") {}
        engine.stageValidatedRestore(summary) {}
        liveUser.close()
        liveCustom.close()
        openedDbs.clear()

        StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(context)
        assertEquals(StartupRestoreResult.RESTORED, engine.consumeStartupRestoreResult())

        val restoredCustom = openCustomDb()
        assertEquals(1, restoredCustom.bundledRecipeDao().getLogCount())
        val restoredLog = restoredCustom.bundledRecipeDao().getLogByKey("oat_bowl")
        assertNotNull(restoredLog)
        assertEquals("custom_bundled_oat_bowl", restoredLog!!.foodId)
        assertEquals("BUNDLED", restoredCustom.recipeDao().getRecipeByFoodId("custom_bundled_oat_bowl")?.source)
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
            clock = fixedClock,
            userDbProvider = { userDb },
            customFoodDbProvider = { customDb }
        )
    }

    private fun buildV4CustomFitbakArchive(): File {
        val dir = tempFolder.newFolder("v4_src")
        val userDbFile = File(dir, BackupArchiveSpec.ENTRY_USER_DB)
        val customDbFile = File(dir, BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB)

        val root = resolveProjectRoot()
        val userV5Hash = buildDbFromSchema(
            schemaFile = File(root, "app/schemas/com.example.diary.data.UserDatabase/5.json"),
            dbFile = userDbFile
        ) {}

        val customV4Hash = buildDbFromSchema(
            schemaFile = File(root, "app/schemas/com.example.customfoods.data.CustomFoodDatabase/4.json"),
            dbFile = customDbFile
        ) { db ->
            db.execSQL(
                "INSERT INTO custom_foods (id, name, category, note, barcode, is_supplement, supplement_form, created_at, updated_at) " +
                    "VALUES ('CUSTOM:v4_dish', 'V4 Dish', 'Recipe', NULL, NULL, 0, NULL, 100, 100)"
            )
            db.execSQL(
                "INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g) " +
                    "VALUES ('CUSTOM:v4_dish', 'energy_kcal', 300.0)"
            )
            db.execSQL(
                "INSERT INTO recipes (food_id, servings, cooked_weight_g, source, is_estimate, created_at, updated_at) " +
                    "VALUES ('CUSTOM:v4_dish', 2, NULL, 'USER', 0, 100, 100)"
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
            createdUtc = "2026-12-01T12:00:00Z",
            databases = mapOf(
                BackupArchiveSpec.ENTRY_USER_DB to BackupDatabaseManifest(
                    schemaVersion = 5,
                    identityHash = userV5Hash,
                    sha256 = BackupZipCodec.sha256Hex(userDbFile),
                    byteSize = userDbFile.length(),
                    tableRowCounts = mapOf(
                        "diary_entries" to 0L,
                        "routine_exercises" to 0L,
                        "routines" to 0L,
                        "saved_meal_items" to 0L,
                        "saved_meals" to 0L,
                        "weight_entries" to 0L,
                        "workout_exercises" to 0L,
                        "workout_sessions" to 0L,
                        "workout_sets" to 0L
                    )
                ),
                BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB to BackupDatabaseManifest(
                    schemaVersion = 4,
                    identityHash = customV4Hash,
                    sha256 = BackupZipCodec.sha256Hex(customDbFile),
                    byteSize = customDbFile.length(),
                    tableRowCounts = mapOf(
                        "custom_food_nutrients" to 1L,
                        "custom_food_portions" to 0L,
                        "custom_foods" to 1L,
                        "recipe_ingredients" to 0L,
                        "recipes" to 1L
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
        val outArchive = tempFolder.newFile("bak_v4.fitbak")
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
        populate: (SQLiteDatabase) -> Unit
    ): String {
        val dbObj = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val version = dbObj.getInt("version")
        val actualHash = dbObj.getString("identityHash")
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
