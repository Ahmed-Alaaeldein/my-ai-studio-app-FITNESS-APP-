package com.example.recipes.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ServingBasis
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RecipeRepoFixesTest {

    private lateinit var context: Context
    private lateinit var customDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        customDb = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        foodDb = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val foodDao = foodDb.foodDao()
        foodDao.insertNutrients(
            listOf(
                NutrientEntity(NUTRIENT_KEY_ENERGY_KCAL, "Energy", "kcal", "General", 1, true),
                NutrientEntity(NUTRIENT_KEY_PROTEIN_G, "Protein", "g", "Protein", 2, true),
                NutrientEntity(NUTRIENT_KEY_CARBS_G, "Carbs", "g", "Carbohydrates", 3, true),
                NutrientEntity(NUTRIENT_KEY_FAT_G, "Fat", "g", "Lipids", 4, true)
            )
        )
        foodDao.insertFoods(listOf(FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA")))
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 380.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_PROTEIN_G, 13.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_CARBS_G, 68.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_FAT_G, 7.0)
            )
        )
    }

    @After
    fun tearDown() {
        customDb.close()
        foodDb.close()
    }

    private fun newRepo(
        customFoodsRepo: CustomFoodsRepository = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock),
        foodsRepo: com.example.foods.data.FoodsRepository = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customFoodsRepo,
            foodDao = foodDb.foodDao()
        ),
        beforeCommitHook: (() -> Unit)? = null
    ): RecipeRepository {
        return DefaultRecipeRepository(
            database = customDb,
            recipeDao = customDb.recipeDao(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = foodsRepo,
            clock = fixedClock,
            ioDispatcher = Dispatchers.Unconfined,
            beforeCommitHook = beforeCommitHook
        )
    }

    @Test
    fun deletePlainCustomFoodReturnsFalseKeepsRow() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val plainFoodId = customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Plain Yogurt",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 65.0)
            )
        )
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        val deleted = repo.deleteRecipe(plainFoodId)

        assertFalse(deleted)
        assertEquals(1, customDb.customFoodDao().getFoodCount())
        assertNotNull(customFoodsRepo.getCustomFoodByIdDirect(plainFoodId))
    }

    @Test
    fun unexpectedSaveFailureRollsBackReturnsSaveFailed() = runBlocking {
        val delegate = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val failingCustomFoods = object : CustomFoodsRepository by delegate {
            override suspend fun saveCustomFoodWithResult(
                draft: CustomFoodDraft,
                existingId: String?
            ): SaveCustomFoodResult {
                throw RuntimeException("Simulated DB write failure")
            }
        }
        val repo = newRepo(customFoodsRepo = failingCustomFoods)

        val result = repo.saveRecipe(
            RecipeDraft(
                name = "Fail Oats",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        )

        assertEquals(SaveRecipeResult.SaveFailed, result)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.customFoodDao().getNutrientCount())
        assertEquals(0, customDb.customFoodDao().getPortionCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun duplicateBarcodeRollsBackReturnsSaveFailed() = runBlocking {
        val delegate = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val failingCustomFoods = object : CustomFoodsRepository by delegate {
            override suspend fun saveCustomFoodWithResult(
                draft: CustomFoodDraft,
                existingId: String?
            ): SaveCustomFoodResult {
                return SaveCustomFoodResult.DuplicateBarcode("CUSTOM:other", "Other", "999")
            }
        }
        val repo = newRepo(customFoodsRepo = failingCustomFoods)

        val result = repo.saveRecipe(
            RecipeDraft(
                name = "Dup Barcode",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        )

        assertEquals(SaveRecipeResult.SaveFailed, result)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.customFoodDao().getNutrientCount())
        assertEquals(0, customDb.customFoodDao().getPortionCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun observeRecipeFoodIdsEmitsOnSaveAndDelete() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        assertEquals(emptySet<String>(), repo.observeRecipeFoodIds().first())

        val saved = repo.saveRecipe(
            RecipeDraft(
                name = "Oat Bowl",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        ) as SaveRecipeResult.Success

        // Plain custom food must NOT appear in observeRecipeFoodIds()
        customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Plain Snack",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 100.0)
            )
        )

        assertEquals(setOf(saved.foodId), repo.observeRecipeFoodIds().first())

        assertTrue(repo.deleteRecipe(saved.foodId))
        assertEquals(emptySet<String>(), repo.observeRecipeFoodIds().first())
    }

    @Test
    fun preTransactionLookupFailureReturnsSaveFailed() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val baseFoods = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customFoodsRepo,
            foodDao = foodDb.foodDao()
        )
        val failingFoods = object : com.example.foods.data.FoodsRepository by baseFoods {
            override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> {
                throw IllegalStateException("Simulated pre-tx lookup crash")
            }
        }
        val repo = newRepo(customFoodsRepo = customFoodsRepo, foodsRepo = failingFoods)

        val result = repo.saveRecipe(
            RecipeDraft(
                name = "Lookup Crash",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        )

        assertEquals(SaveRecipeResult.SaveFailed, result)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
    }

    @Test
    fun updateBundledRecipeConvertsToUserNonEstimate() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        val bundledId = "custom_bundled_ful"
        customDb.customFoodDao().insertCustomFood(
            com.example.customfoods.data.CustomFoodEntity(
                id = bundledId,
                name = "Ful Medames",
                category = "Recipe",
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        customDb.recipeDao().insertRecipe(
            RecipeEntity(
                foodId = bundledId,
                servings = 2,
                cookedWeightG = null,
                source = "BUNDLED",
                isEstimate = 1,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )

        val repo = newRepo(customFoodsRepo = customFoodsRepo)
        val result = repo.saveRecipe(
            RecipeDraft(
                name = "My Ful Medames",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 150.0)),
                servings = 2
            ),
            existingFoodId = bundledId
        )

        assertEquals(SaveRecipeResult.Success(bundledId), result)
        val updated = customDb.recipeDao().getRecipeByFoodId(bundledId)
        assertNotNull(updated)
        assertEquals("USER", updated!!.source)
        assertEquals(0, updated.isEstimate)
        assertEquals(1_000L, updated.createdAt)
    }
}
