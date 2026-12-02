package com.example.recipes.bundled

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
import com.example.recipes.data.DefaultRecipeRepository
import com.example.recipes.data.RecipeDraft
import com.example.recipes.data.RecipeIngredientDraft
import com.example.recipes.data.SaveRecipeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
import java.io.ByteArrayInputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BundledImporterTest {

    private lateinit var context: Context
    private lateinit var customDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customFoodsRepo: DefaultCustomFoodsRepository
    private lateinit var routingFoodsRepo: RoutingFoodsRepository
    private lateinit var recipeRepo: DefaultRecipeRepository

    private var currentInstant = Instant.parse("2026-12-01T10:00:00Z")
    private val mutableClock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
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
                NutrientEntity(NUTRIENT_KEY_FAT_G, "Fat", "g", "Lipids", 4, true)
            )
        )
        foodDao.insertFoods(
            listOf(
                FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA"),
                FoodEntity("usda_milk", "Whole Milk", "Dairy", "USDA")
            )
        )
        foodDao.insertFoodNutrients(
            listOf(
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 380.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_PROTEIN_G, 13.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_CARBS_G, 68.0),
                FoodNutrientEntity("usda_oats", NUTRIENT_KEY_FAT_G, 7.0),
                FoodNutrientEntity("usda_milk", NUTRIENT_KEY_ENERGY_KCAL, 60.0),
                FoodNutrientEntity("usda_milk", NUTRIENT_KEY_PROTEIN_G, 3.2),
                FoodNutrientEntity("usda_milk", NUTRIENT_KEY_CARBS_G, 4.8),
                FoodNutrientEntity("usda_milk", NUTRIENT_KEY_FAT_G, 3.3)
            )
        )

        customFoodsRepo = DefaultCustomFoodsRepository(customDb.customFoodDao(), mutableClock)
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
            clock = mutableClock,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        customDb.close()
        foodDb.close()
    }

    private fun newImporter(
        files: Map<String, String>,
        packDirs: List<String> = listOf("egypt"),
        beforeCommitHook: ((String) -> Unit)? = null
    ): BundledImporter {
        return BundledImporter(
            database = customDb,
            recipeDao = customDb.recipeDao(),
            bundledRecipeDao = customDb.bundledRecipeDao(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = routingFoodsRepo,
            listPacks = { packDirs },
            openAsset = { path -> files[path]?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) } },
            clock = mutableClock,
            ioDispatcher = Dispatchers.Unconfined,
            beforeCommitHook = beforeCommitHook
        )
    }

    private fun packFiles(version: Int, jsonl: String): Map<String, String> = mapOf(
        "recipes/egypt/manifest.json" to """{"packId":"egypt","dataVersion":$version}""",
        "recipes/egypt/recipes.jsonl" to jsonl
    )

    @Test
    fun importerCreatesDishAndLogAtomically() = runBlocking {
        val jsonl = """{"key":"oat_bowl","name":"Oat Bowl","servings":2,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100},{"foodId":"usda_milk","name":"Whole Milk","grams":200}]}"""
        val importer = newImporter(packFiles(version = 1, jsonl = jsonl))

        val report = importer.importAllPacks()
        assertEquals(1, report.packsScanned)
        assertEquals(1, report.created)
        assertEquals(0, report.failed)

        val stableId = "custom_bundled_oat_bowl"
        val customFood = customFoodsRepo.getCustomFoodByIdDirect(stableId)
        assertNotNull(customFood)
        assertEquals("Oat Bowl", customFood!!.name)

        // Verify RoutingFoodsRepository resolves custom_bundled_* prefix
        val routed = routingFoodsRepo.getFoodById(stableId).first()
        assertNotNull(routed)
        assertEquals("Oat Bowl", routed!!.description)

        val recipe = customDb.recipeDao().getRecipeByFoodId(stableId)
        assertNotNull(recipe)
        assertEquals("BUNDLED", recipe!!.source)
        assertEquals(1, recipe.isEstimate)
        assertEquals(2, recipe.servings)
        assertEquals(2, customDb.recipeDao().getIngredientsForRecipe(stableId).size)
        assertEquals(1, customDb.customFoodDao().getPortionsForFoodDirect(stableId).size)
        assertTrue(customDb.customFoodDao().getNutrientsForFoodDirect(stableId).isNotEmpty())

        val logRow = customDb.bundledRecipeDao().getLogByKey("oat_bowl")
        assertNotNull(logRow)
        assertEquals("egypt", logRow!!.packId)
        assertEquals(stableId, logRow.foodId)
        assertEquals(1, logRow.importedVersion)
    }

    @Test
    fun importerIsIdempotentOnSecondRun() = runBlocking {
        val jsonl = """{"key":"oat_bowl","name":"Oat Bowl","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        val importer = newImporter(packFiles(version = 1, jsonl = jsonl))

        val first = importer.importAllPacks()
        assertEquals(1, first.created)

        currentInstant = Instant.parse("2026-12-01T11:00:00Z")
        val second = importer.importAllPacks()
        assertEquals(0, second.created)
        assertEquals(0, second.updated)
        assertEquals(1, second.skippedUpToDate)
        assertEquals(
            Instant.parse("2026-12-01T10:00:00Z").toEpochMilli(),
            customDb.recipeDao().getRecipeByFoodId("custom_bundled_oat_bowl")!!.updatedAt
        )
    }

    @Test
    fun importerUpdatesVersionPreservesCreatedAt() = runBlocking {
        val v1 = """{"key":"oat_bowl","name":"Oat Bowl V1","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        newImporter(packFiles(version = 1, jsonl = v1)).importAllPacks()
        val createdTime = currentInstant.toEpochMilli()

        currentInstant = Instant.parse("2026-12-02T10:00:00Z")
        val v2 = """{"key":"oat_bowl","name":"Oat Bowl V2","servings":3,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":150}]}"""
        val report = newImporter(packFiles(version = 2, jsonl = v2)).importAllPacks()

        assertEquals(1, report.updated)
        val stableId = "custom_bundled_oat_bowl"
        val recipe = customDb.recipeDao().getRecipeByFoodId(stableId)!!
        val food = customFoodsRepo.getCustomFoodByIdDirect(stableId)!!
        assertEquals("Oat Bowl V2", food.name)
        assertEquals(3, recipe.servings)
        assertEquals("BUNDLED", recipe.source)
        assertEquals(1, recipe.isEstimate)
        assertEquals(createdTime, recipe.createdAt)
        assertEquals(createdTime, food.createdAt)
        assertEquals(currentInstant.toEpochMilli(), recipe.updatedAt)
        assertEquals(2, customDb.bundledRecipeDao().getLogByKey("oat_bowl")!!.importedVersion)
    }

    @Test
    fun importerSkipsUserEditedDish() = runBlocking {
        val v1 = """{"key":"oat_bowl","name":"Oat Bowl V1","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        newImporter(packFiles(version = 1, jsonl = v1)).importAllPacks()

        val stableId = "custom_bundled_oat_bowl"
        val saveResult = recipeRepo.saveRecipe(
            RecipeDraft(
                name = "My Custom Oats",
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 120.0)),
                servings = 1
            ),
            existingFoodId = stableId
        )
        assertTrue(saveResult is SaveRecipeResult.Success)
        assertEquals("USER", customDb.recipeDao().getRecipeByFoodId(stableId)!!.source)

        val v2 = """{"key":"oat_bowl","name":"Oat Bowl V2","servings":2,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        val report = newImporter(packFiles(version = 2, jsonl = v2)).importAllPacks()
        assertEquals(1, report.skippedUserOwned)
        assertEquals(0, report.updated)
        assertEquals("My Custom Oats", customFoodsRepo.getCustomFoodByIdDirect(stableId)!!.name)
    }

    @Test
    fun importerNeverResurrectsDeletedDish() = runBlocking {
        val v1 = """{"key":"oat_bowl","name":"Oat Bowl","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        newImporter(packFiles(version = 1, jsonl = v1)).importAllPacks()

        val stableId = "custom_bundled_oat_bowl"
        assertTrue(recipeRepo.deleteRecipe(stableId))
        assertNull(customDb.recipeDao().getRecipeByFoodId(stableId))
        assertNotNull(customDb.bundledRecipeDao().getLogByKey("oat_bowl"))

        val v2 = """{"key":"oat_bowl","name":"Oat Bowl V2","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}"""
        val report = newImporter(packFiles(version = 2, jsonl = v2)).importAllPacks()
        assertEquals(1, report.skippedDeleted)
        assertEquals(0, report.created)
        assertNull(customDb.recipeDao().getRecipeByFoodId(stableId))
    }

    @Test
    fun importerRollsBackSingleFailureAndContinues() = runBlocking {
        val jsonl = """
            {"key":"first_fail","name":"First Fail","servings":1,"ingredients":[{"foodId":"usda_oats","name":"Rolled Oats","grams":100}]}
            {"key":"second_ok","name":"Second Ok","servings":1,"ingredients":[{"foodId":"usda_milk","name":"Whole Milk","grams":100}]}
        """.trimIndent()
        val importer = newImporter(
            files = packFiles(version = 1, jsonl = jsonl),
            beforeCommitHook = { key ->
                if (key == "first_fail") {
                    throw IllegalStateException("Simulated mid-tx failure")
                }
            }
        )

        val report = importer.importAllPacks()
        assertEquals(1, report.failed)
        assertEquals(1, report.created)

        // First dish must have rolled back across ALL tables
        assertNull(customFoodsRepo.getCustomFoodByIdDirect("custom_bundled_first_fail"))
        assertNull(customDb.recipeDao().getRecipeByFoodId("custom_bundled_first_fail"))
        assertNull(customDb.bundledRecipeDao().getLogByKey("first_fail"))

        // Second dish must be persisted completely
        assertNotNull(customFoodsRepo.getCustomFoodByIdDirect("custom_bundled_second_ok"))
        assertNotNull(customDb.recipeDao().getRecipeByFoodId("custom_bundled_second_ok"))
        assertNotNull(customDb.bundledRecipeDao().getLogByKey("second_ok"))
    }
}
