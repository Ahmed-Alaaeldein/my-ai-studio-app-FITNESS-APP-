package com.example.recipes.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodEntity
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
import com.example.recipes.domain.RECIPE_CATEGORY
import com.example.recipes.domain.RECIPE_PORTION_LABEL_ONE_SERVING
import com.example.recipes.domain.RecipeIngredientCalculationInput
import com.example.recipes.domain.calculateRecipeNutrients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class RecipeRepositoryTest {

    private lateinit var context: Context
    private lateinit var customDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var routingFoodsRepo: RoutingFoodsRepository

    private var currentInstant: Instant = Instant.parse("2026-12-01T10:00:00Z")
    private val mutableClock: Clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant(): Instant = currentInstant
    }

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
                NutrientEntity(NUTRIENT_KEY_FAT_G, "Fat", "g", "Lipids", 4, true),
                NutrientEntity("iron_mg", "Iron", "mg", "Minerals", 5, true)
            )
        )
        foodDao.insertFoods(
            listOf(
                FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA_SR_LEGACY"),
                FoodEntity("usda_water", "Tap Water", "Beverages", "USDA_SR_LEGACY"),
                FoodEntity("usda_sugar", "White Sugar", "Sweets", "USDA_SR_LEGACY")
            )
        )
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 389.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_PROTEIN_G, 16.9),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_CARBS_G, 66.3),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_FAT_G, 6.9),
                FoodNutrientEntity("usda_oats", "iron_mg", 4.7),
                // Nutrient without energy_kcal on usda_sugar variant / or fiber-only item below
                FoodNutrientEntity("usda_sugar", NUTRIENT_KEY_CARBS_G, 100.0)
            )
        )

        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        routingFoodsRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customFoodsRepo,
            foodDao = foodDao
        )
    }

    @After
    fun tearDown() {
        customDb.close()
        foodDb.close()
    }

    private fun newRepo(
        customFoodsRepo: CustomFoodsRepository = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock),
        beforeCommitHook: (() -> Unit)? = null
    ): RecipeRepository {
        return DefaultRecipeRepository(
            database = customDb,
            recipeDao = customDb.recipeDao(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = RoutingFoodsRepository(
                defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
                customFoodsRepository = customFoodsRepo,
                foodDao = foodDb.foodDao()
            ),
            clock = mutableClock,
            ioDispatcher = Dispatchers.Unconfined,
            beforeCommitHook = beforeCommitHook
        )
    }

    @Test
    fun saveRecipeProducesCustomFoodAndRecipeRows() = runBlocking {
        val repo = newRepo()
        val draft = RecipeDraft(
            name = "Simple Oats",
            ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
            servings = 2,
            cookedWeightG = 250.0
        )

        val result = repo.saveRecipe(draft)
        assertTrue(result is SaveRecipeResult.Success)
        val foodId = (result as SaveRecipeResult.Success).foodId

        val customFood = customDb.customFoodDao().getCustomFoodByIdDirect(foodId)
        assertNotNull(customFood)
        assertEquals("Simple Oats", customFood!!.name)
        assertEquals(RECIPE_CATEGORY, customFood.category)

        val portions = customDb.customFoodDao().getPortionsForFoodDirect(foodId)
        assertEquals(1, portions.size)
        assertEquals(RECIPE_PORTION_LABEL_ONE_SERVING, portions[0].label)
        assertEquals(125.0, portions[0].gramWeight, 0.0001)

        val loaded = repo.loadRecipe(foodId)
        assertNotNull(loaded)
        assertEquals(2, loaded!!.servings)
        assertEquals(250.0, loaded.cookedWeightG!!, 0.0001)
        assertEquals(1, loaded.ingredients.size)
        assertTrue(loaded.unavailableIngredientIds.isEmpty())
    }

    @Test
    fun updateRecipeKeepsIdAndCreatedAtAndReplaces() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        val initialResult = repo.saveRecipe(
            RecipeDraft(
                name = "Breakfast Bowl",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        ) as SaveRecipeResult.Success
        val foodId = initialResult.foodId
        val initialCreatedAt = currentInstant.toEpochMilli()

        currentInstant = Instant.parse("2026-12-01T15:00:00Z")
        val updatedResult = repo.saveRecipe(
            draft = RecipeDraft(
                name = "Breakfast Bowl v2",
                ingredients = listOf(
                    RecipeIngredientDraft("usda_oats", "Rolled Oats", 50.0),
                    RecipeIngredientDraft("usda_water", "Tap Water", 150.0)
                ),
                servings = 2
            ),
            existingFoodId = foodId
        )

        assertEquals(SaveRecipeResult.Success(foodId), updatedResult)
        val updatedCreatedAt = customDb.customFoodDao().getCustomFoodByIdDirect(foodId)!!
        val updatedRecipe = customDb.recipeDao().getRecipeByFoodId(foodId)!!
        val updatedTimestamp = currentInstant.toEpochMilli()

        assertEquals(initialCreatedAt, updatedCreatedAt.createdAt)
        assertEquals(updatedTimestamp, updatedCreatedAt.updatedAt)
        assertEquals(initialCreatedAt, updatedRecipe.createdAt)
        assertEquals(updatedTimestamp, updatedRecipe.updatedAt)
        assertEquals("Breakfast Bowl v2", updatedCreatedAt.name)

        val loaded = repo.loadRecipe(foodId)!!
        assertEquals(2, loaded.ingredients.size)
        assertEquals(listOf("usda_oats", "usda_water"), loaded.ingredients.map { it.foodId })
        val nutrients = customDb.customFoodDao().getNutrientsForFoodDirect(foodId).associate { it.nutrientKey to it.amountPer100g }
        // 50 g of oats (389 kcal/100g = 194.5 kcal) in 200 g total = 97.25 kcal/100 g
        assertEquals(97.25, nutrients.getValue(NUTRIENT_KEY_ENERGY_KCAL), 0.0001)
    }

    @Test
    fun updateMissingOrPlainCustomFoodReturnsNotFound() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        val plainCustomId = customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Plain Yogurt",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 60.0)
            )
        )

        val validDraft = RecipeDraft(
            name = "Hijack",
            ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
            servings = 1
        )

        assertEquals(
            SaveRecipeResult.RecipeNotFound,
            repo.saveRecipe(validDraft, existingFoodId = "CUSTOM:nonexistent")
        )
        assertEquals(
            SaveRecipeResult.RecipeNotFound,
            repo.saveRecipe(validDraft, existingFoodId = plainCustomId)
        )
        assertNull(customDb.recipeDao().getRecipeByFoodId(plainCustomId))
    }

    @Test
    fun nutrientsMatchCalculatorForMixedSources() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val wheyId = customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Whey Protein",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 400.0,
                    NUTRIENT_KEY_PROTEIN_G to 80.0,
                    NUTRIENT_KEY_CARBS_G to 8.0,
                    NUTRIENT_KEY_FAT_G to 5.0
                )
            )
        )

        val repo = newRepo(customFoodsRepo = customFoodsRepo)
        val draft = RecipeDraft(
            name = "Proats",
            ingredients = listOf(
                RecipeIngredientDraft("usda_oats", "Rolled Oats", 80.0),
                RecipeIngredientDraft(wheyId, "Whey Protein", 30.0)
            ),
            servings = 1,
            cookedWeightG = 220.0
        )

        val saveResult = repo.saveRecipe(draft) as SaveRecipeResult.Success
        val savedNutrients = customDb.customFoodDao()
            .getNutrientsForFoodDirect(saveResult.foodId)
            .associate { it.nutrientKey to it.amountPer100g }

        val expected = calculateRecipeNutrients(
            ingredients = listOf(
                RecipeIngredientCalculationInput(
                    "usda_oats",
                    80.0,
                    mapOf(
                        NUTRIENT_KEY_ENERGY_KCAL to 389.0,
                        NUTRIENT_KEY_PROTEIN_G to 16.9,
                        NUTRIENT_KEY_CARBS_G to 66.3,
                        NUTRIENT_KEY_FAT_G to 6.9,
                        "iron_mg" to 4.7
                    )
                ),
                RecipeIngredientCalculationInput(
                    wheyId,
                    30.0,
                    mapOf(
                        NUTRIENT_KEY_ENERGY_KCAL to 400.0,
                        NUTRIENT_KEY_PROTEIN_G to 80.0,
                        NUTRIENT_KEY_CARBS_G to 8.0,
                        NUTRIENT_KEY_FAT_G to 5.0
                    )
                )
            ),
            servings = 1,
            cookedWeightG = 220.0
        )

        assertEquals(expected.nutrientsPer100g, savedNutrients)
    }

    @Test
    fun unavailableIngredientRejectsAndWritesNothing() = runBlocking {
        val repo = newRepo()
        val result = repo.saveRecipe(
            RecipeDraft(
                name = "Missing Stuff",
                ingredients = listOf(
                    RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0),
                    RecipeIngredientDraft("CUSTOM:deleted_id", "Deleted", 50.0)
                ),
                servings = 1
            )
        )

        assertEquals(SaveRecipeResult.UnavailableIngredients(listOf("CUSTOM:deleted_id")), result)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun zeroEnergyOrExcessiveMacrosRejectedPreSave() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val pureCarbsFoodId = customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Low Cal Carb",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(
                    NUTRIENT_KEY_ENERGY_KCAL to 200.0,
                    NUTRIENT_KEY_CARBS_G to 80.0
                )
            )
        )
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        // Case 1: Ingredient with no energy_kcal -> NoEnergyData
        val noEnergy = repo.saveRecipe(
            RecipeDraft(
                name = "No Energy",
                ingredients = listOf(RecipeIngredientDraft("usda_sugar", "White Sugar", 50.0)),
                servings = 1
            )
        )
        assertEquals(SaveRecipeResult.NoEnergyData, noEnergy)

        // Case 2: Cooked weight far below ingredient sum -> > 900 kcal/100g -> EnergyTooHigh
        val tooHighEnergy = repo.saveRecipe(
            RecipeDraft(
                name = "Concentrate",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 500.0)),
                servings = 1,
                cookedWeightG = 100.0
            )
        )
        assertEquals(SaveRecipeResult.EnergyTooHigh, tooHighEnergy)

        // Case 3: Cooked weight below sum pushing macros > 100g/100g while kcal <= 900 -> MacrosExceed100g
        val macrosTooHigh = repo.saveRecipe(
            RecipeDraft(
                name = "Dense Carb",
                ingredients = listOf(RecipeIngredientDraft(pureCarbsFoodId, "Low Cal Carb", 200.0)),
                servings = 1,
                cookedWeightG = 100.0
            )
        )
        assertEquals(SaveRecipeResult.MacrosExceed100g, macrosTooHigh)

        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun injectedFailureRollsBackAllDatabaseWrites() = runBlocking {
        val repo = newRepo(beforeCommitHook = {
            throw IllegalStateException("Injected failure after custom food write")
        })

        var caught: IllegalStateException? = null
        try {
            repo.saveRecipe(
                RecipeDraft(
                    name = "Rollback Soup",
                    ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                    servings = 1
                )
            )
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.customFoodDao().getNutrientCount())
        assertEquals(0, customDb.customFoodDao().getPortionCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun customFoodFailureRollsBackAndReturnsRejected() = runBlocking {
        val delegate = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val failingCustomFoodsRepo = object : CustomFoodsRepository by delegate {
            override suspend fun saveCustomFoodWithResult(
                draft: CustomFoodDraft,
                existingId: String?
            ): SaveCustomFoodResult {
                return SaveCustomFoodResult.DuplicateBarcode("CUSTOM:other", "Other", "12345")
            }
        }
        val repo = newRepo(customFoodsRepo = failingCustomFoodsRepo)

        val result = repo.saveRecipe(
            RecipeDraft(
                name = "Rejected Recipe",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        )

        assertTrue(result is SaveRecipeResult.RejectedByCustomFoodRules)
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }

    @Test
    fun ingredientWithNoNutrientsCountsAsAvailable() = runBlocking {
        val customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
        val tempCustomId = customFoodsRepo.saveCustomFood(
            CustomFoodDraft(
                name = "Broth",
                servingBasis = ServingBasis.PER_100G,
                servingGrams = 100.0,
                enteredNutrients = mapOf(NUTRIENT_KEY_ENERGY_KCAL to 10.0)
            )
        )
        val repo = newRepo(customFoodsRepo = customFoodsRepo)

        val saved = repo.saveRecipe(
            RecipeDraft(
                name = "Watery Oats",
                ingredients = listOf(
                    RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0),
                    RecipeIngredientDraft("usda_water", "Tap Water", 100.0),
                    RecipeIngredientDraft(tempCustomId, "Broth", 100.0)
                ),
                servings = 1
            )
        ) as SaveRecipeResult.Success

        val loaded = repo.loadRecipe(saved.foodId)!!
        assertTrue(loaded.unavailableIngredientIds.isEmpty())

        customFoodsRepo.deleteCustomFood(tempCustomId)
        val reloadedAfterDelete = repo.loadRecipe(saved.foodId)!!
        assertEquals(setOf(tempCustomId), reloadedAfterDelete.unavailableIngredientIds)
    }

    @Test
    fun deleteRecipeRemovesFoodAndRecipeCascades() = runBlocking {
        val repo = newRepo()
        val saved = repo.saveRecipe(
            RecipeDraft(
                name = "Deletable Oats",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        ) as SaveRecipeResult.Success

        repo.deleteRecipe(saved.foodId)

        assertNull(repo.loadRecipe(saved.foodId))
        assertEquals(0, customDb.customFoodDao().getFoodCount())
        assertEquals(0, customDb.recipeDao().getRecipeCount())
        assertEquals(0, customDb.recipeDao().getIngredientCount())
    }
}
