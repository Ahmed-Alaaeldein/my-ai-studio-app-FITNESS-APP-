package com.example.recipes.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import com.example.recipes.bundled.data.BundledImporter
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
import java.io.ByteArrayInputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RecipeEstimateRepoTest {

    private lateinit var context: Context
    private lateinit var customDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customFoodsRepo: DefaultCustomFoodsRepository
    private lateinit var routingFoodsRepo: RoutingFoodsRepository
    private lateinit var recipeRepo: DefaultRecipeRepository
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

        customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), fixedClock)
        routingFoodsRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(context, foodDb),
            customFoodsRepository = customFoodsRepo,
            foodDao = foodDao
        )
        recipeRepo = DefaultRecipeRepository(
            database = customDb,
            recipeDao = customDb.recipeDao(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = routingFoodsRepo,
            clock = fixedClock,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        customDb.close()
        foodDb.close()
    }

    @Test
    fun observeEstimateFoodIdsEmitsAfterImportAndEdit() = runBlocking {
        assertEquals(emptySet<String>(), recipeRepo.observeEstimateFoodIds().first())

        val packFiles = mapOf(
            "recipes/egypt/manifest.json" to """{"packId":"egypt","dataVersion":1}""",
            "recipes/egypt/recipes.jsonl" to """{"key":"oat_bowl","name":"Oat Bowl","servings":2,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        )
        val importer = BundledImporter(
            database = customDb,
            recipeDao = customDb.recipeDao(),
            bundledRecipeDao = customDb.bundledRecipeDao(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = routingFoodsRepo,
            listPacks = { listOf("egypt") },
            openAsset = { path -> packFiles[path]?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) } },
            clock = fixedClock,
            ioDispatcher = Dispatchers.Unconfined
        )

        importer.importAllPacks()

        val bundledId = "custom_bundled_oat_bowl"
        assertEquals(setOf(bundledId), recipeRepo.observeEstimateFoodIds().first())

        val loadedBundled = recipeRepo.loadRecipe(bundledId)
        assertNotNull(loadedBundled)
        assertEquals("BUNDLED", loadedBundled!!.source)
        assertTrue(loadedBundled.isEstimate)

        // Adding a regular user recipe must NOT appear in estimate IDs
        val userSave = recipeRepo.saveRecipe(
            RecipeDraft(
                name = "User Oats",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                servings = 1
            )
        ) as SaveRecipeResult.Success
        assertEquals(setOf(bundledId), recipeRepo.observeEstimateFoodIds().first())

        // Editing the bundled recipe converts it to USER non-estimate and clears it from estimate IDs
        val editedSave = recipeRepo.saveRecipe(
            RecipeDraft(
                name = "My Oat Bowl",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 150.0)),
                servings = 2
            ),
            existingFoodId = bundledId
        )
        assertEquals(SaveRecipeResult.Success(bundledId), editedSave)
        assertEquals(emptySet<String>(), recipeRepo.observeEstimateFoodIds().first())
        assertEquals(setOf(bundledId, userSave.foodId), recipeRepo.observeRecipeFoodIds().first())

        val loadedEdited = recipeRepo.loadRecipe(bundledId)!!
        assertEquals("USER", loadedEdited.source)
        assertFalse(loadedEdited.isEstimate)
    }
}
