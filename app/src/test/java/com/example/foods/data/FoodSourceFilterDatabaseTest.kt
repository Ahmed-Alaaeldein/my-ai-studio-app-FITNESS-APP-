package com.example.foods.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoodSourceFilterDatabaseTest {

    private lateinit var database: FoodDatabase
    private lateinit var dao: FoodDao
    private lateinit var repository: DefaultFoodsRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.foodDao()
        repository = DefaultFoodsRepository(context, database)
    }

    @After
    fun closeDb() {
        database.close()
    }

    @Test
    fun getFoodSourceCounts_groups_and_orders_by_count_descending() = runBlocking {
        dao.insertFoods(
            listOf(
                FoodEntity(id = "1", description = "Butter, salted", category = "Dairy", source = "USDA_SR_LEGACY"),
                FoodEntity(id = "2", description = "Butter, unsalted", category = "Dairy", source = "USDA_SR_LEGACY"),
                FoodEntity(id = "3", description = "Butter oil", category = "Dairy", source = "USDA_SR_LEGACY"),
                FoodEntity(id = "4", description = "Foundation Butter", category = "Dairy", source = "USDA_FOUNDATION")
            )
        )

        val counts = dao.getFoodSourceCounts().first()
        assertEquals(2, counts.size)
        assertEquals("USDA_SR_LEGACY", counts[0].source)
        assertEquals(3, counts[0].count)
        assertEquals("USDA_FOUNDATION", counts[1].source)
        assertEquals(1, counts[1].count)
    }

    @Test
    fun searchFoods_with_sourceFilter_returns_only_matching_source() = runBlocking {
        dao.insertFoods(
            listOf(
                FoodEntity(id = "1", description = "Butter, salted", category = "Dairy", source = "USDA_SR_LEGACY"),
                FoodEntity(id = "2", description = "Butter, unsalted", category = "Dairy", source = "USDA_SR_LEGACY"),
                FoodEntity(id = "3", description = "Butter, foundation", category = "Dairy", source = "USDA_FOUNDATION")
            )
        )
        dao.insertFoodsFts(
            listOf(
                FoodFtsEntity(foodId = "1", description = "Butter, salted"),
                FoodFtsEntity(foodId = "2", description = "Butter, unsalted"),
                FoodFtsEntity(foodId = "3", description = "Butter, foundation")
            )
        )

        // Search with USDA_FOUNDATION filter
        val foundationResults = repository.searchFoods("butter", "USDA_FOUNDATION").first()
        assertEquals(1, foundationResults.size)
        assertEquals("3", foundationResults[0].id)
        assertEquals("USDA_FOUNDATION", foundationResults[0].source)

        // Search with USDA_SR_LEGACY filter
        val legacyResults = repository.searchFoods("butter", "USDA_SR_LEGACY").first()
        assertEquals(2, legacyResults.size)
        assertTrue(legacyResults.all { it.source == "USDA_SR_LEGACY" })

        // Search with ALL filter returns all matching foods
        val allResults = repository.searchFoods("butter", "ALL").first()
        assertEquals(3, allResults.size)

        // Search with blank query returns empty list
        val blankResults = repository.searchFoods("", "ALL").first()
        assertTrue(blankResults.isEmpty())
    }
}
