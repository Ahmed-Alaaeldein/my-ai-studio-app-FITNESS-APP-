package com.example.recipes.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodEntity
import com.example.recipes.domain.RECIPE_CATEGORY
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CustomDbMig3To4Test {

    private var migratedDb: CustomFoodDatabase? = null

    @After
    fun tearDown() {
        migratedDb?.close()
        migratedDb = null
    }

    @Test
    fun v3DataSurvivesAndNewTablesExistAndEmpty() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "custom_mig_3_4.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-journal").delete()

        createRealV3DatabaseWithRows(dbFile)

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
        assertTrue("Expected migrated version >= 4, got $version", version >= 4)

        val customFoodDao = db.customFoodDao()
        val preserved = customFoodDao.getCustomFoodByIdDirect("CUSTOM:v3_item")
        assertNotNull(preserved)
        assertEquals("V3 Whey", preserved!!.name)
        assertEquals("0012345678905", preserved.barcode)
        assertEquals(1, customFoodDao.getNutrientsForFoodDirect("CUSTOM:v3_item").size)
        assertEquals(1, customFoodDao.getPortionsForFoodDirect("CUSTOM:v3_item").size)

        val recipesExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='recipes'"
        ).use { it.moveToFirst() }
        val ingredientsExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='recipe_ingredients'"
        ).use { it.moveToFirst() }
        val ingredientsIndexExists = writable.query(
            "SELECT 1 FROM sqlite_master WHERE type='index' AND name='index_recipe_ingredients_recipe_food_id'"
        ).use { it.moveToFirst() }
        assertTrue(recipesExists)
        assertTrue(ingredientsExists)
        assertTrue(ingredientsIndexExists)

        val recipeDao = db.recipeDao()
        assertEquals(0, recipeDao.getRecipeCount())
        assertEquals(0, recipeDao.getIngredientCount())

        customFoodDao.insertCustomFood(
            CustomFoodEntity(
                id = "CUSTOM:post_mig_rec",
                name = "Post Migration Recipe",
                category = RECIPE_CATEGORY,
                createdAt = 5_000L,
                updatedAt = 5_000L
            )
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                foodId = "CUSTOM:post_mig_rec",
                servings = 2,
                createdAt = 5_000L,
                updatedAt = 5_000L
            )
        )
        assertEquals(1, recipeDao.getRecipeCount())
    }

    private fun createRealV3DatabaseWithRows(dbFile: File) {
        val root = resolveProjectRoot()
        val schemaFile = File(root, "app/schemas/com.example.customfoods.data.CustomFoodDatabase/3.json")
        assertTrue("Missing 3.json schema fixture", schemaFile.isFile)
        val dbJson = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = dbJson.getJSONArray("entities")
        val setupQueries = dbJson.getJSONArray("setupQueries")

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                db.execSQL(createSql)
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        val idxSql = indices.getJSONObject(j).getString("createSql")
                            .replace("\${TABLE_NAME}", tableName)
                        db.execSQL(idxSql)
                    }
                }
            }
            for (i in 0 until setupQueries.length()) {
                db.execSQL(setupQueries.getString(i))
            }

            db.execSQL(
                "INSERT INTO custom_foods (id, name, category, note, barcode, is_supplement, supplement_form, created_at, updated_at) " +
                    "VALUES ('CUSTOM:v3_item', 'V3 Whey', 'Supplement', 'Scoop', '0012345678905', 1, 'powder', 1000, 2000)"
            )
            db.execSQL(
                "INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g) " +
                    "VALUES ('CUSTOM:v3_item', 'energy_kcal', 390.0)"
            )
            db.execSQL(
                "INSERT INTO custom_food_portions (id, food_id, label, gram_weight, sort_order) " +
                    "VALUES (1, 'CUSTOM:v3_item', '1 scoop', 30.0, 0)"
            )
            db.version = 3
        }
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
