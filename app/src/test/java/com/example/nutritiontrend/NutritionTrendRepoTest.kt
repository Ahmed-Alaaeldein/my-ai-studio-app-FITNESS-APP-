package com.example.nutritiontrend

import com.example.nutritiontrend.data.DefaultNutritionTrendRepository
import com.example.nutritiontrend.domain.DailyNutritionTotals

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDao
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.DiaryDao
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.UserDatabase
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDao
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import kotlinx.coroutines.Dispatchers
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
@Config(sdk = [33], application = Application::class)
class NutritionTrendRepoTest {

    private lateinit var userDb: UserDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customFoodDb: CustomFoodDatabase

    private lateinit var diaryDao: DiaryDao
    private lateinit var foodDao: FoodDao
    private lateinit var customFoodDao: CustomFoodDao

    private lateinit var repository: DefaultNutritionTrendRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        userDb = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        foodDb = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        customFoodDb = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        diaryDao = userDb.diaryDao()
        foodDao = foodDb.foodDao()
        customFoodDao = customFoodDb.customFoodDao()

        // Seed standard catalog nutrients
        foodDao.insertNutrients(
            listOf(
                NutrientEntity(key = "energy_kcal", name = "Energy", unit = "kcal", group = "General", displayOrder = 1, hasData = true),
                NutrientEntity(key = "protein_g", name = "Protein", unit = "g", group = "General", displayOrder = 2, hasData = true),
                NutrientEntity(key = "carbs_g", name = "Carbohydrates", unit = "g", group = "General", displayOrder = 3, hasData = true),
                NutrientEntity(key = "fat_g", name = "Total Lipid (Fat)", unit = "g", group = "General", displayOrder = 4, hasData = true),
                NutrientEntity(key = "fiber_g", name = "Dietary Fiber", unit = "g", group = "Carbohydrates", displayOrder = 5, hasData = true)
            )
        )

        val defaultFoodsRepo = DefaultFoodsRepository(context, foodDb)
        val customFoodsRepo = DefaultCustomFoodsRepository(customFoodDao)
        val routingFoodsRepo = RoutingFoodsRepository(defaultFoodsRepo, customFoodsRepo, foodDao)
        val diaryRepo = DefaultDiaryRepository(diaryDao, userDb)

        repository = DefaultNutritionTrendRepository(
            diaryRepository = diaryRepo,
            foodsRepository = routingFoodsRepo,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        userDb.close()
        foodDb.close()
        customFoodDb.close()
    }

    @Test
    fun `empty range returns empty list`() = runBlocking {
        assertTrue(repository.loadDailyTotals(100L, 90L).isEmpty())
        assertTrue(repository.loadDailyTotals(100L, 105L).isEmpty())
    }

    @Test
    fun `usda and custom foods summed per day`() = runBlocking {
        // USDA food
        foodDao.insertFoods(
            listOf(FoodEntity(id = "1001", description = "Oatmeal", category = "Cereal", source = "USDA_SR_LEGACY"))
        )
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity(foodId = "1001", nutrientKey = "energy_kcal", amountPer100g = 200.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "protein_g", amountPer100g = 10.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "carbs_g", amountPer100g = 20.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "fat_g", amountPer100g = 5.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "fiber_g", amountPer100g = 3.0)
            )
        )

        // Custom food
        customFoodDao.insertCustomFood(
            CustomFoodEntity(id = "CUSTOM:shake", name = "Protein Shake", category = "Custom", createdAt = 1L, updatedAt = 1L)
        )
        customFoodDao.insertNutrients(
            listOf(
                CustomFoodNutrientEntity(foodId = "CUSTOM:shake", nutrientKey = "energy_kcal", amountPer100g = 150.0),
                CustomFoodNutrientEntity(foodId = "CUSTOM:shake", nutrientKey = "protein_g", amountPer100g = 25.0),
                CustomFoodNutrientEntity(foodId = "CUSTOM:shake", nutrientKey = "carbs_g", amountPer100g = 5.0),
                CustomFoodNutrientEntity(foodId = "CUSTOM:shake", nutrientKey = "fat_g", amountPer100g = 2.0),
                CustomFoodNutrientEntity(foodId = "CUSTOM:shake", nutrientKey = "fiber_g", amountPer100g = 1.0)
            )
        )

        // Log both on day 100 (100g each)
        diaryDao.insertEntry(
            DiaryEntryEntity(date = 100L, meal = "BREAKFAST", foodId = "1001", foodName = "Oatmeal", grams = 100.0, servingLabel = "bowl", servingAmount = 1.0)
        )
        diaryDao.insertEntry(
            DiaryEntryEntity(date = 100L, meal = "SNACKS", foodId = "CUSTOM:shake", foodName = "Protein Shake", grams = 100.0, servingLabel = "shake", servingAmount = 1.0)
        )

        val totals = repository.loadDailyTotals(100L, 100L)
        assertEquals(1, totals.size)
        val day = totals[0]
        assertEquals(100L, day.epochDay)
        assertEquals(350.0, day.kcal, 0.001)
        assertEquals(35.0, day.proteinG, 0.001)
        assertEquals(25.0, day.carbsG, 0.001)
        assertEquals(7.0, day.fatG, 0.001)
        assertEquals(4.0, day.fiberG!!, 0.001)
        assertEquals(0, day.unresolvedEntries)
    }

    @Test
    fun `orphan food skipped and counted unresolved`() = runBlocking {
        foodDao.insertFoods(
            listOf(FoodEntity(id = "1001", description = "Apple", category = "Fruit", source = "USDA_SR_LEGACY"))
        )
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity(foodId = "1001", nutrientKey = "energy_kcal", amountPer100g = 52.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "protein_g", amountPer100g = 0.3),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "carbs_g", amountPer100g = 14.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "fat_g", amountPer100g = 0.2),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "fiber_g", amountPer100g = 2.4)
            )
        )

        // 1 valid food (100g) + 1 orphan food
        diaryDao.insertEntry(
            DiaryEntryEntity(date = 100L, meal = "SNACKS", foodId = "1001", foodName = "Apple", grams = 100.0, servingLabel = "medium", servingAmount = 1.0)
        )
        diaryDao.insertEntry(
            DiaryEntryEntity(date = 100L, meal = "SNACKS", foodId = "deleted-food-999", foodName = "Deleted Food", grams = 150.0, servingLabel = "bar", servingAmount = 1.0)
        )

        val totals = repository.loadDailyTotals(100L, 100L)
        assertEquals(1, totals.size)
        val day = totals[0]
        assertEquals(52.0, day.kcal, 0.001)
        assertEquals(1, day.unresolvedEntries)
    }

    @Test
    fun `entries outside date range excluded`() = runBlocking {
        foodDao.insertFoods(
            listOf(FoodEntity(id = "1001", description = "Bread", category = "Grain", source = "USDA_SR_LEGACY"))
        )
        foodDao.insertFoodNutrients(
            listOf(FoodNutrientEntity(foodId = "1001", nutrientKey = "energy_kcal", amountPer100g = 250.0))
        )

        diaryDao.insertEntry(DiaryEntryEntity(date = 99L, meal = "BREAKFAST", foodId = "1001", foodName = "Bread", grams = 100.0, servingLabel = "slice", servingAmount = 1.0))
        diaryDao.insertEntry(DiaryEntryEntity(date = 100L, meal = "BREAKFAST", foodId = "1001", foodName = "Bread", grams = 100.0, servingLabel = "slice", servingAmount = 1.0))
        diaryDao.insertEntry(DiaryEntryEntity(date = 101L, meal = "BREAKFAST", foodId = "1001", foodName = "Bread", grams = 100.0, servingLabel = "slice", servingAmount = 1.0))
        diaryDao.insertEntry(DiaryEntryEntity(date = 102L, meal = "BREAKFAST", foodId = "1001", foodName = "Bread", grams = 100.0, servingLabel = "slice", servingAmount = 1.0))

        val totals = repository.loadDailyTotals(100L, 101L)
        assertEquals(listOf(100L, 101L), totals.map { it.epochDay })
    }

    @Test
    fun `days ordered ascending and fiber summed`() = runBlocking {
        foodDao.insertFoods(
            listOf(FoodEntity(id = "1001", description = "Rice", category = "Grain", source = "USDA_SR_LEGACY"))
        )
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity(foodId = "1001", nutrientKey = "energy_kcal", amountPer100g = 130.0),
                FoodNutrientEntity(foodId = "1001", nutrientKey = "fiber_g", amountPer100g = 0.4)
            )
        )

        // Insert in non-chronological order
        diaryDao.insertEntry(DiaryEntryEntity(date = 105L, meal = "DINNER", foodId = "1001", foodName = "Rice", grams = 200.0, servingLabel = "cup", servingAmount = 1.0))
        diaryDao.insertEntry(DiaryEntryEntity(date = 101L, meal = "DINNER", foodId = "1001", foodName = "Rice", grams = 100.0, servingLabel = "cup", servingAmount = 0.5))
        diaryDao.insertEntry(DiaryEntryEntity(date = 103L, meal = "DINNER", foodId = "1001", foodName = "Rice", grams = 150.0, servingLabel = "cup", servingAmount = 0.75))

        val totals = repository.loadDailyTotals(100L, 110L)
        assertEquals(listOf(101L, 103L, 105L), totals.map { it.epochDay })
        assertEquals(0.4, totals[0].fiberG!!, 0.001)
        assertEquals(0.6, totals[1].fiberG!!, 0.001)
        assertEquals(0.8, totals[2].fiberG!!, 0.001)
    }

    @Test
    fun `chunked batch lookup handles over 500 foods`() = runBlocking {
        val totalFoods = 520
        val foods = (1..totalFoods).map { idx ->
            FoodEntity(id = "food_$idx", description = "Food $idx", category = "General", source = "USDA_SR_LEGACY")
        }
        val nutrients = (1..totalFoods).map { idx ->
            FoodNutrientEntity(foodId = "food_$idx", nutrientKey = "energy_kcal", amountPer100g = 100.0)
        }

        foodDao.insertFoods(foods)
        foodDao.insertFoodNutrients(nutrients)

        for (idx in 1..totalFoods) {
            val date = if (idx <= 260) 100L else 101L
            diaryDao.insertEntry(
                DiaryEntryEntity(date = date, meal = "SNACKS", foodId = "food_$idx", foodName = "Food $idx", grams = 100.0, servingLabel = "serving", servingAmount = 1.0)
            )
        }

        val totals = repository.loadDailyTotals(100L, 101L)
        assertEquals(2, totals.size)
        assertEquals(26000.0, totals[0].kcal, 0.001)
        assertEquals(26000.0, totals[1].kcal, 0.001)
    }
}
