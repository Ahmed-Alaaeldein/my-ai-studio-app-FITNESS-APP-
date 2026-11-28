package com.example.customfoods.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodCascadeDeleteTest {

    private lateinit var database: CustomFoodDatabase
    private lateinit var dao: CustomFoodDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        dao = database.customFoodDao()
    }

    @After
    fun closeDb() {
        database.close()
    }

    @Test
    fun deleteCustomFood_cascadesDeletionToPortionsAndNutrients() = runBlocking {
        val foodId = "CUSTOM:granola-bar-1"

        val food = CustomFoodEntity(
            id = foodId,
            name = "Granola Bar",
            category = "Snacks"
        )
        val portions = listOf(
            CustomFoodPortionEntity(
                foodId = foodId,
                label = "1 bar",
                gramWeight = 40.0,
                sortOrder = 0
            ),
            CustomFoodPortionEntity(
                foodId = foodId,
                label = "1 box (5 bars)",
                gramWeight = 200.0,
                sortOrder = 1
            )
        )
        val nutrients = listOf(
            CustomFoodNutrientEntity(
                foodId = foodId,
                nutrientKey = "energy_kcal",
                amountPer100g = 450.0
            ),
            CustomFoodNutrientEntity(
                foodId = foodId,
                nutrientKey = "protein_g",
                amountPer100g = 10.0
            ),
            CustomFoodNutrientEntity(
                foodId = foodId,
                nutrientKey = "carbs_g",
                amountPer100g = 65.0
            )
        )

        dao.saveCustomFoodWithDetails(food, portions, nutrients)

        // Verify rows exist before deletion
        assertEquals(1, dao.getFoodCount())
        assertEquals(2, dao.getPortionCount())
        assertEquals(3, dao.getNutrientCount())

        // Delete parent custom food
        dao.deleteCustomFood(foodId)

        // Verify foreign key CASCADE wiped both child tables
        assertEquals(0, dao.getFoodCount())
        assertEquals(0, dao.getPortionCount())
        assertEquals(0, dao.getNutrientCount())
    }

    @Test
    fun saveCustomFood_on_edit_preserves_createdAt_and_updates_updatedAt() = runBlocking {
        val repository = DefaultCustomFoodsRepository(dao)
        val foodId = "CUSTOM:my-test-food"
        val initialFood = CustomFoodEntity(
            id = foodId,
            name = "Initial Name",
            category = "Custom",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        dao.saveCustomFoodWithDetails(initialFood, emptyList(), emptyList())

        val draft = com.example.customfoods.domain.CustomFoodDraft(
            name = "Updated Name",
            category = "Snacks",
            servingGrams = 100.0,
            enteredNutrients = mapOf("energy_kcal" to 250.0),
            portions = emptyList()
        )

        repository.saveCustomFood(draft, existingId = foodId)

        val updatedEntity = dao.getCustomFoodByIdDirect(foodId)
        assertNotNull(updatedEntity)
        assertEquals(1000L, updatedEntity!!.createdAt)
        assertTrue("updatedAt should be greater than initial 1000L", updatedEntity.updatedAt > 1000L)
        assertEquals("Updated Name", updatedEntity.name)
        assertEquals("Snacks", updatedEntity.category)
    }
}
