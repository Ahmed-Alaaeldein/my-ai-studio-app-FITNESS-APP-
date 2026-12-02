package com.example.recipes.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.recipes.bundled.data.BundledRecipeLogEntity
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CustomDbMig4To5Test {

    private var migratedDb: CustomFoodDatabase? = null

    @After
    fun tearDown() {
        migratedDb?.close()
        migratedDb = null
    }

    @Test
    fun migratesV4ToV5PreservesRecipesAddsLogTable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "custom_mig_4_5.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-journal").delete()

        createRealV4DatabaseWithRows(dbFile)

        val db = Room.databaseBuilder(context, CustomFoodDatabase::class.java, dbName)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        migratedDb = db

        val writable = db.openHelper.writableDatabase
        val version = writable.query("PRAGMA user_version").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }
        assertEquals(readLatestSchemaVersion("com.example.customfoods.data.CustomFoodDatabase"), version)

        // Existing v4 custom_foods, recipes, and ingredients survive
        val customFoodDao = db.customFoodDao()
        val recipeDao = db.recipeDao()
        assertNotNull(customFoodDao.getCustomFoodByIdDirect("CUSTOM:v4_rec"))
        assertEquals("V4 Bowl", customFoodDao.getCustomFoodByIdDirect("CUSTOM:v4_rec")!!.name)
        assertNotNull(recipeDao.getRecipeByFoodId("CUSTOM:v4_rec"))
        assertEquals(1, recipeDao.getIngredientsForRecipe("CUSTOM:v4_rec").size)

        // bundled_recipe_log table exists and starts empty
        val logExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='bundled_recipe_log'"
        ).use { it.moveToFirst() }
        assertTrue(logExists)
        val bundledDao = db.bundledRecipeDao()
        assertEquals(0, bundledDao.getLogCount())

        // Tombstone has no FK: deleting custom food deletes recipe but keeps bundled_recipe_log
        customFoodDao.insertCustomFood(
            com.example.customfoods.data.CustomFoodEntity(
                id = "custom_bundled_test",
                name = "Test Dish",
                category = "Recipe",
                createdAt = 2_000L,
                updatedAt = 2_000L
            )
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                foodId = "custom_bundled_test",
                servings = 1,
                source = "BUNDLED",
                isEstimate = 1,
                createdAt = 2_000L,
                updatedAt = 2_000L
            )
        )
        bundledDao.upsertLog(
            BundledRecipeLogEntity(
                recipeKey = "test",
                packId = "egypt",
                foodId = "custom_bundled_test",
                importedVersion = 1,
                importedAt = 2_000L
            )
        )

        customFoodDao.deleteCustomFood("custom_bundled_test")
        assertNull(recipeDao.getRecipeByFoodId("custom_bundled_test"))
        assertNotNull(bundledDao.getLogByKey("test"))
    }

    private fun createRealV4DatabaseWithRows(dbFile: File) {
        val root = resolveProjectRoot()
        val schemaFile = File(root, "app/schemas/com.example.customfoods.data.CustomFoodDatabase/4.json")
        assertTrue("Missing 4.json schema fixture", schemaFile.isFile)
        val dbJson = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = dbJson.getJSONArray("entities")
        val setupQueries = dbJson.getJSONArray("setupQueries")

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

            db.execSQL(
                "INSERT INTO custom_foods (id, name, category, note, barcode, is_supplement, supplement_form, created_at, updated_at) " +
                    "VALUES ('CUSTOM:v4_rec', 'V4 Bowl', 'Recipe', NULL, NULL, 0, NULL, 1000, 1000)"
            )
            db.execSQL(
                "INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g) " +
                    "VALUES ('CUSTOM:v4_rec', 'energy_kcal', 250.0)"
            )
            db.execSQL(
                "INSERT INTO recipes (food_id, servings, cooked_weight_g, source, is_estimate, created_at, updated_at) " +
                    "VALUES ('CUSTOM:v4_rec', 2, 300.0, 'USER', 0, 1000, 1000)"
            )
            db.execSQL(
                "INSERT INTO recipe_ingredients (recipe_food_id, position, ingredient_food_id, ingredient_name, grams) " +
                    "VALUES ('CUSTOM:v4_rec', 0, 'usda_oats', 'Rolled Oats', 100.0)"
            )
            db.version = 4
        }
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
}
