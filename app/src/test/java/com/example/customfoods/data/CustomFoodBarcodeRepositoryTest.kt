package com.example.customfoods.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.foods.data.FoodDatabase
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.RoutingFoodsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodBarcodeRepositoryTest {

    private lateinit var context: Context
    private lateinit var customFoodDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var dao: CustomFoodDao
    private lateinit var customRepo: DefaultCustomFoodsRepository
    private lateinit var routingRepo: RoutingFoodsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        customFoodDb = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        foodDb = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = customFoodDb.customFoodDao()
        customRepo = DefaultCustomFoodsRepository(dao)
        routingRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customRepo,
            foodDao = foodDb.foodDao()
        )
    }

    @After
    fun tearDown() {
        customFoodDb.close()
        foodDb.close()
    }

    private fun draft(name: String, barcode: String?): CustomFoodDraft {
        return CustomFoodDraft(
            name = name,
            barcode = barcode,
            enteredNutrients = mapOf("energy_kcal" to 250.0)
        )
    }

    @Test
    fun `routing findByBarcode normalizes UPC-A to EAN-13 and finds saved custom food`() = runBlocking {
        val result = customRepo.saveCustomFoodWithResult(draft("Protein Bar", "036000291452"))
        assertTrue(result is SaveCustomFoodResult.Success)
        val foodId = (result as SaveCustomFoodResult.Success).foodId

        // Stored normalized as 13-digit EAN-13
        assertEquals("0036000291452", dao.getCustomFoodByIdDirect(foodId)?.barcode)

        // Lookup by either 12-digit UPC-A or 13-digit EAN-13 finds the same custom food through RoutingFoodsRepository
        val foundUpcA = routingRepo.findByBarcode("036000291452")
        val foundEan13 = routingRepo.findByBarcode("0036000291452")
        assertNotNull(foundUpcA)
        assertEquals(foodId, foundUpcA!!.id)
        assertEquals("Protein Bar", foundUpcA.description)
        assertEquals("CUSTOM", foundUpcA.source)
        assertEquals(foundUpcA.id, foundEan13?.id)

        // Unknown barcode returns null
        assertNull(routingRepo.findByBarcode("9999999999999"))
    }

    @Test
    fun `duplicate barcode is blocked with typed error on create and edit while self-edit and delete-reuse work`() = runBlocking {
        val save1 = customRepo.saveCustomFoodWithResult(draft("Oat Milk", "4006381333931"))
        assertTrue(save1 is SaveCustomFoodResult.Success)
        val id1 = (save1 as SaveCustomFoodResult.Success).foodId

        // 1. Create with duplicate barcode -> blocked with DuplicateBarcode carrying id and name
        val dupCreate = customRepo.saveCustomFoodWithResult(draft("Almond Milk", "400-6381-33393 1"))
        assertTrue(dupCreate is SaveCustomFoodResult.DuplicateBarcode)
        val dupCreateErr = dupCreate as SaveCustomFoodResult.DuplicateBarcode
        assertEquals(id1, dupCreateErr.existingFoodId)
        assertEquals("Oat Milk", dupCreateErr.existingFoodName)
        assertEquals("4006381333931", dupCreateErr.barcode)

        // 2. Edit keeping own barcode -> succeeds
        val editSelf = customRepo.saveCustomFoodWithResult(
            draft("Oat Milk Unsweetened", "4006381333931"),
            existingId = id1
        )
        assertTrue(editSelf is SaveCustomFoodResult.Success)
        assertEquals("Oat Milk Unsweetened", dao.getCustomFoodByIdDirect(id1)?.name)
        assertEquals("4006381333931", dao.getCustomFoodByIdDirect(id1)?.barcode)

        // 3. Create second food with no barcode, then edit it to take first food's barcode -> blocked
        val save2 = customRepo.saveCustomFoodWithResult(draft("Soy Milk", null))
        val id2 = (save2 as SaveCustomFoodResult.Success).foodId

        val dupEdit = customRepo.saveCustomFoodWithResult(
            draft("Soy Milk", "4006381333931"),
            existingId = id2
        )
        assertTrue(dupEdit is SaveCustomFoodResult.DuplicateBarcode)
        val dupEditErr = dupEdit as SaveCustomFoodResult.DuplicateBarcode
        assertEquals(id1, dupEditErr.existingFoodId)
        assertEquals("Oat Milk Unsweetened", dupEditErr.existingFoodName)

        // 4. Delete first food -> frees barcode so second food can now reuse it
        customRepo.deleteCustomFood(id1)
        assertNull(routingRepo.findByBarcode("4006381333931"))

        val reuseAfterDelete = customRepo.saveCustomFoodWithResult(
            draft("Soy Milk", "4006381333931"),
            existingId = id2
        )
        assertTrue(reuseAfterDelete is SaveCustomFoodResult.Success)
        assertEquals(id2, routingRepo.findByBarcode("4006381333931")?.id)
    }

    @Test
    fun `direct DAO insert of duplicate non-null barcode fails at database level while multiple nulls succeed`() = runBlocking {
        // Multiple NULL barcodes must be permitted by SQLite UNIQUE index
        dao.insertCustomFood(CustomFoodEntity(id = "CUSTOM:null-1", name = "Null 1", barcode = null))
        dao.insertCustomFood(CustomFoodEntity(id = "CUSTOM:null-2", name = "Null 2", barcode = null))

        // First non-null barcode succeeds
        dao.insertCustomFood(CustomFoodEntity(id = "CUSTOM:bar-1", name = "Bar 1", barcode = "4006381333931"))

        // Direct DAO insert of duplicate non-null barcode fails with SQLiteConstraintException
        try {
            dao.insertCustomFood(CustomFoodEntity(id = "CUSTOM:bar-2", name = "Bar 2", barcode = "4006381333931"))
            fail("Expected SQLiteConstraintException when directly inserting duplicate non-null barcode")
        } catch (expected: SQLiteConstraintException) {
            // Expected database-level enforcement from UNIQUE index
        }
    }
}
