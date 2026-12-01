package com.example.recipes.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.recipes.domain.RECIPE_CATEGORY
import com.example.recipes.domain.RECIPE_PORTION_LABEL_ONE_SERVING
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RecipeDaoTest {

    private lateinit var db: CustomFoodDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertRecipeAndIngredientsAndQueryDirectly() = runBlocking {
        val foodDao = db.customFoodDao()
        val recipeDao = db.recipeDao()

        foodDao.saveCustomFoodWithDetails(
            food = CustomFoodEntity(
                id = "CUSTOM:rec_1",
                name = "Oatmeal",
                category = RECIPE_CATEGORY,
                createdAt = 1_000L,
                updatedAt = 1_000L
            ),
            portions = listOf(
                CustomFoodPortionEntity(
                    foodId = "CUSTOM:rec_1",
                    label = RECIPE_PORTION_LABEL_ONE_SERVING,
                    gramWeight = 150.0,
                    sortOrder = 0
                )
            ),
            nutrients = listOf(
                CustomFoodNutrientEntity(
                    foodId = "CUSTOM:rec_1",
                    nutrientKey = NUTRIENT_KEY_ENERGY_KCAL,
                    amountPer100g = 120.0
                )
            )
        )

        recipeDao.insertRecipe(
            RecipeEntity(
                foodId = "CUSTOM:rec_1",
                servings = 2,
                cookedWeightG = 300.0,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(0L, "CUSTOM:rec_1", 0, "usda_oats", "Rolled Oats", 100.0),
                RecipeIngredientEntity(0L, "CUSTOM:rec_1", 1, "usda_milk", "Milk", 200.0)
            )
        )

        val loadedRecipe = recipeDao.getRecipeByFoodId("CUSTOM:rec_1")
        assertNotNull(loadedRecipe)
        assertEquals(2, loadedRecipe!!.servings)
        assertEquals(300.0, loadedRecipe.cookedWeightG!!, 0.0001)
        assertEquals("USER", loadedRecipe.source)
        assertEquals(0, loadedRecipe.isEstimate)

        val loadedIngredients = recipeDao.getIngredientsForRecipe("CUSTOM:rec_1")
        assertEquals(2, loadedIngredients.size)
        assertEquals(1, recipeDao.getRecipeCount())
        assertEquals(2, recipeDao.getIngredientCount())
    }

    @Test
    fun cascadeDeleteCustomFoodRemovesRecipeRows() = runBlocking {
        val foodDao = db.customFoodDao()
        val recipeDao = db.recipeDao()

        foodDao.insertCustomFood(
            CustomFoodEntity(
                id = "CUSTOM:rec_del",
                name = "Temp Recipe",
                category = RECIPE_CATEGORY,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                foodId = "CUSTOM:rec_del",
                servings = 1,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(0L, "CUSTOM:rec_del", 0, "usda_1", "Egg", 50.0)
            )
        )

        foodDao.deleteCustomFood("CUSTOM:rec_del")

        assertNull(foodDao.getCustomFoodByIdDirect("CUSTOM:rec_del"))
        assertNull(recipeDao.getRecipeByFoodId("CUSTOM:rec_del"))
        assertEquals(0, recipeDao.getRecipeCount())
        assertEquals(0, recipeDao.getIngredientCount())
    }

    @Test
    fun ingredientsAreLoadedInPositionOrder() = runBlocking {
        val foodDao = db.customFoodDao()
        val recipeDao = db.recipeDao()

        foodDao.insertCustomFood(
            CustomFoodEntity(
                id = "CUSTOM:rec_ord",
                name = "Ordered Mix",
                category = RECIPE_CATEGORY,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                foodId = "CUSTOM:rec_ord",
                servings = 1,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(0L, "CUSTOM:rec_ord", 2, "f3", "Third", 10.0),
                RecipeIngredientEntity(0L, "CUSTOM:rec_ord", 0, "f1", "First", 50.0),
                RecipeIngredientEntity(0L, "CUSTOM:rec_ord", 1, "f2", "Second", 20.0)
            )
        )

        val loaded = recipeDao.getIngredientsForRecipe("CUSTOM:rec_ord")
        assertEquals(listOf("f1", "f2", "f3"), loaded.map { it.ingredientFoodId })
        assertEquals(listOf(0, 1, 2), loaded.map { it.position })
    }
}
