package com.example.customfoods.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodMigrationTest {

    private lateinit var context: Context
    private val dbName = "test_migration_custom_foods.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun autoMigration_1_to_2_preservesExistingData_andAppliesDefaults() = runBlocking {
        // Step 1: Create a database at Version 1 using raw SQLite with v1 schema
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_foods` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `note` TEXT,
                            `created_at` INTEGER NOT NULL,
                            `updated_at` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                    """.trimIndent())

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_food_nutrients` (
                            `food_id` TEXT NOT NULL,
                            `nutrient_key` TEXT NOT NULL,
                            `amount_per_100g` REAL NOT NULL,
                            PRIMARY KEY(`food_id`, `nutrient_key`),
                            FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_food_portions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `food_id` TEXT NOT NULL,
                            `label` TEXT NOT NULL,
                            `gram_weight` REAL NOT NULL,
                            `sort_order` INTEGER NOT NULL,
                            FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())

                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_nutrients_food_id` ON `custom_food_nutrients` (`food_id`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_portions_food_id` ON `custom_food_portions` (`food_id`)")
                }

                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v1Db = helper.writableDatabase

        // Insert a custom food created under v1
        v1Db.execSQL("""
            INSERT INTO custom_foods (id, name, category, note, created_at, updated_at)
            VALUES ('CUSTOM:apple-1', 'Honeycrisp Apple', 'Fruit', 'Crisp and sweet', 1000, 1000)
        """.trimIndent())

        v1Db.execSQL("""
            INSERT INTO custom_food_portions (food_id, label, gram_weight, sort_order)
            VALUES ('CUSTOM:apple-1', '1 medium', 182.0, 0)
        """.trimIndent())

        v1Db.execSQL("""
            INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g)
            VALUES ('CUSTOM:apple-1', 'energy_kcal', 52.0)
        """.trimIndent())

        v1Db.close()
        helper.close()

        // Step 2: Open with Room v2 (runs AutoMigration 1 -> 2)
        val v2RoomDb = Room.databaseBuilder(context, CustomFoodDatabase::class.java, dbName)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()

        val dao = v2RoomDb.customFoodDao()

        // Verify existing food migrated cleanly
        val migratedFood = dao.getCustomFoodByIdDirect("CUSTOM:apple-1")
        assertNotNull(migratedFood)
        assertEquals("CUSTOM:apple-1", migratedFood!!.id)
        assertEquals("Honeycrisp Apple", migratedFood.name)
        assertEquals("Fruit", migratedFood.category)
        assertEquals("Crisp and sweet", migratedFood.note)
        // Check new columns have default values
        assertFalse("isSupplement must default to false", migratedFood.isSupplement)
        assertNull("supplementForm must default to null", migratedFood.supplementForm)

        // Verify existing portions and nutrients still intact
        val portions = dao.getPortionsForFoodDirect("CUSTOM:apple-1")
        assertEquals(1, portions.size)
        assertEquals("1 medium", portions[0].label)
        assertEquals(182.0, portions[0].gramWeight, 0.001)

        val nutrients = dao.getNutrientsForFoodDirect("CUSTOM:apple-1")
        assertEquals(1, nutrients.size)
        assertEquals("energy_kcal", nutrients[0].nutrientKey)
        assertEquals(52.0, nutrients[0].amountPer100g, 0.001)

        // Step 3: Insert a new supplement food in v2
        val suppFood = CustomFoodEntity(
            id = "CUSTOM:magnesium-1",
            name = "Magnesium Glycinate",
            category = "Supplement",
            note = null,
            isSupplement = true,
            supplementForm = "glycinate"
        )
        dao.insertCustomFood(suppFood)

        // Test getSupplementFoodIds
        val supplementIds = dao.getSupplementFoodIds(listOf("CUSTOM:apple-1", "CUSTOM:magnesium-1"))
        assertEquals(1, supplementIds.size)
        assertTrue(supplementIds.contains("CUSTOM:magnesium-1"))
        assertFalse(supplementIds.contains("CUSTOM:apple-1"))

        // Step 4: Verify cascade delete works on v2 database
        dao.deleteCustomFood("CUSTOM:apple-1")
        assertNull(dao.getCustomFoodByIdDirect("CUSTOM:apple-1"))
        assertEquals(0, dao.getPortionsForFoodDirect("CUSTOM:apple-1").size)
        assertEquals(0, dao.getNutrientsForFoodDirect("CUSTOM:apple-1").size)

        v2RoomDb.close()
    }

    @Test
    fun autoMigration_2_to_3_preservesAllV2Rows_andAddsUniqueBarcodeIndex() = runBlocking {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_foods` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `note` TEXT,
                            `is_supplement` INTEGER NOT NULL DEFAULT 0,
                            `supplement_form` TEXT DEFAULT NULL,
                            `created_at` INTEGER NOT NULL,
                            `updated_at` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                    """.trimIndent())

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_food_nutrients` (
                            `food_id` TEXT NOT NULL,
                            `nutrient_key` TEXT NOT NULL,
                            `amount_per_100g` REAL NOT NULL,
                            PRIMARY KEY(`food_id`, `nutrient_key`),
                            FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `custom_food_portions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `food_id` TEXT NOT NULL,
                            `label` TEXT NOT NULL,
                            `gram_weight` REAL NOT NULL,
                            `sort_order` INTEGER NOT NULL,
                            FOREIGN KEY(`food_id`) REFERENCES `custom_foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())

                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_nutrients_food_id` ON `custom_food_nutrients` (`food_id`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_food_portions_food_id` ON `custom_food_portions` (`food_id`)")
                }

                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v2Db = helper.writableDatabase

        // Insert multiple v2 rows (both will become barcode = NULL under the new UNIQUE index)
        v2Db.execSQL("""
            INSERT INTO custom_foods (id, name, category, note, is_supplement, supplement_form, created_at, updated_at)
            VALUES ('CUSTOM:oats-v2', 'Rolled Oats', 'Grains', 'Morning oats', 0, NULL, 2000, 2500)
        """.trimIndent())
        v2Db.execSQL("""
            INSERT INTO custom_foods (id, name, category, note, is_supplement, supplement_form, created_at, updated_at)
            VALUES ('CUSTOM:zinc-v2', 'Zinc Picolinate', 'Supplement', NULL, 1, 'capsule', 3000, 3500)
        """.trimIndent())
        v2Db.execSQL("""
            INSERT INTO custom_food_portions (food_id, label, gram_weight, sort_order)
            VALUES ('CUSTOM:oats-v2', '1 cup', 81.0, 0)
        """.trimIndent())
        v2Db.execSQL("""
            INSERT INTO custom_food_nutrients (food_id, nutrient_key, amount_per_100g)
            VALUES ('CUSTOM:oats-v2', 'energy_kcal', 379.0)
        """.trimIndent())

        v2Db.close()
        helper.close()

        // Open with Room v3 -> runs AutoMigration(2 -> 3)
        val v3Db = Room.databaseBuilder(context, CustomFoodDatabase::class.java, dbName)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()

        val dao = v3Db.customFoodDao()
        val migratedOats = dao.getCustomFoodByIdDirect("CUSTOM:oats-v2")
        val migratedZinc = dao.getCustomFoodByIdDirect("CUSTOM:zinc-v2")
        assertNotNull(migratedOats)
        assertNotNull(migratedZinc)
        assertEquals("Rolled Oats", migratedOats!!.name)
        assertNull("v2 row must default barcode to null", migratedOats.barcode)
        assertEquals("Zinc Picolinate", migratedZinc!!.name)
        assertTrue(migratedZinc.isSupplement)
        assertEquals("capsule", migratedZinc.supplementForm)
        assertNull("second v2 row must also default barcode to null", migratedZinc.barcode)

        val portions = dao.getPortionsForFoodDirect("CUSTOM:oats-v2")
        assertEquals(1, portions.size)
        assertEquals("1 cup", portions[0].label)
        assertEquals(81.0, portions[0].gramWeight, 0.001)

        val nutrients = dao.getNutrientsForFoodDirect("CUSTOM:oats-v2")
        assertEquals(1, nutrients.size)
        assertEquals(379.0, nutrients[0].amountPer100g, 0.001)

        // Verify UNIQUE index on custom_foods(barcode) exists in SQLite metadata
        val sqliteDb = v3Db.openHelper.writableDatabase
        var hasUniqueBarcodeIndex = false
        sqliteDb.query("PRAGMA index_list('custom_foods')").use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val uniqueIdx = cursor.getColumnIndexOrThrow("unique")
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIdx) == "index_custom_foods_barcode" && cursor.getInt(uniqueIdx) == 1) {
                    hasUniqueBarcodeIndex = true
                }
            }
        }
        assertTrue("Expected UNIQUE index index_custom_foods_barcode after 2 -> 3 migration", hasUniqueBarcodeIndex)

        // Verify barcode lookup works on newly inserted v3 row
        dao.insertCustomFood(
            CustomFoodEntity(
                id = "CUSTOM:bar-v3",
                name = "Granola Bar",
                barcode = "0036000291452"
            )
        )
        assertEquals("CUSTOM:bar-v3", dao.findByBarcode("0036000291452")?.id)

        v3Db.close()
    }
}
