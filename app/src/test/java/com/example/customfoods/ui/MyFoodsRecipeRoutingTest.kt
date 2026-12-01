package com.example.customfoods.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.foods.ui.FoodDetailScreen
import com.example.foods.ui.FoodDetailViewModel
import com.example.recipes.data.LoadedRecipe
import com.example.recipes.data.RecipeDraft
import com.example.recipes.data.RecipeRepository
import com.example.recipes.data.SaveRecipeResult
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MyFoodsRecipeRoutingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeCustomFoodsRepo(items: List<CustomFoodEntity>) : CustomFoodsRepository {
        private val itemsFlow = MutableStateFlow(items)
        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = itemsFlow
        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> = itemsFlow
        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> =
            flowOf(itemsFlow.value.firstOrNull { it.id == id })
        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? =
            itemsFlow.value.firstOrNull { it.id == id }
        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> =
            itemsFlow.value.filter { it.id in ids }.associateBy { it.id }
        override fun getPortions(foodId: String): Flow<List<CustomFoodPortionEntity>> = flowOf(emptyList())
        override suspend fun getPortionsDirect(foodId: String): List<CustomFoodPortionEntity> = emptyList()
        override fun getNutrients(foodId: String): Flow<List<CustomFoodNutrientEntity>> = flowOf(emptyList())
        override suspend fun getNutrientsDirect(foodId: String): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getSupplementFoodIds(ids: List<String>): Set<String> = emptySet()
        override suspend fun saveCustomFoodWithResult(draft: CustomFoodDraft, existingId: String?): SaveCustomFoodResult =
            SaveCustomFoodResult.Success("CUSTOM:new")
        override suspend fun saveCustomFood(draft: CustomFoodDraft, existingId: String?): String = "CUSTOM:new"
        override suspend fun deleteCustomFood(id: String) = Unit
        override suspend fun findByBarcode(barcode: String): CustomFoodEntity? = null
    }

    private class FakeDiaryRepo : DiaryRepository {
        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(emptyList())
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(null)
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(emptyList())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 1L
        override suspend fun updateEntry(entry: DiaryEntryEntity) = Unit
        override suspend fun deleteEntry(entry: DiaryEntryEntity) = Unit
        override suspend fun deleteEntryById(id: Long) = Unit
        override suspend fun countEntriesForFood(foodId: String): Int = 0
    }

    private class CountingRecipeRepo(recipeIds: Set<String>) : RecipeRepository {
        var observeSubscribeCount = 0
        private val flow = MutableStateFlow(recipeIds)
        override suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String?): SaveRecipeResult =
            SaveRecipeResult.Success("CUSTOM:r1")
        override suspend fun loadRecipe(foodId: String): LoadedRecipe? = null
        override suspend fun deleteRecipe(foodId: String): Boolean = false
        override fun observeRecipeFoodIds(): Flow<Set<String>> {
            observeSubscribeCount++
            return flow
        }
    }

    private class FakeFoodsRepo(private val foods: Map<String, FoodEntity>) : FoodsRepository {
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foods[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> = emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() = Unit
        override suspend fun seedIfEmpty() = Unit
    }

    private val customItems = listOf(
        CustomFoodEntity(
            id = "CUSTOM:recipe1",
            name = "Oatmeal Bowl",
            category = "Recipe",
            note = null,
            createdAt = 1L,
            updatedAt = 1L
        ),
        CustomFoodEntity(
            id = "CUSTOM:plain1",
            name = "Home Yogurt",
            category = "Recipe", // Even with "Recipe" category text, NOT in observeRecipeFoodIds!
            note = null,
            createdAt = 1L,
            updatedAt = 1L
        )
    )

    @Test
    fun createRecipeButtonOpensRecipeEditor() {
        val vm = MyFoodsViewModel(FakeCustomFoodsRepo(customItems), FakeDiaryRepo(), CountingRecipeRepo(emptySet()))
        var createRecipeCalled = false

        composeRule.setContent {
            WorkoutFitnessTheme {
                MyFoodsScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onCreateFood = {},
                    onEditFood = {},
                    onFoodClick = {},
                    onCreateRecipe = { createRecipeCalled = true },
                    onEditRecipe = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_foods_create_recipe_button").assertIsDisplayed().performClick()
        assertTrue(createRecipeCalled)
    }

    @Test
    fun editRecipeRoutesToRecipeEditorNotCustomFood() {
        val vm = MyFoodsViewModel(
            FakeCustomFoodsRepo(customItems),
            FakeDiaryRepo(),
            CountingRecipeRepo(setOf("CUSTOM:recipe1"))
        )
        var editedCustomId: String? = null
        var editedRecipeId: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme {
                MyFoodsScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onCreateFood = {},
                    onEditFood = { editedCustomId = it },
                    onFoodClick = {},
                    onCreateRecipe = {},
                    onEditRecipe = { editedRecipeId = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_food_item_edit_CUSTOM:recipe1").performScrollTo().performClick()

        assertEquals("CUSTOM:recipe1", editedRecipeId)
        assertEquals(null, editedCustomId)
    }

    @Test
    fun editPlainCustomFoodStillOpensCustomFoodEdit() {
        val vm = MyFoodsViewModel(
            FakeCustomFoodsRepo(customItems),
            FakeDiaryRepo(),
            CountingRecipeRepo(setOf("CUSTOM:recipe1"))
        )
        var editedCustomId: String? = null
        var editedRecipeId: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme {
                MyFoodsScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onCreateFood = {},
                    onEditFood = { editedCustomId = it },
                    onFoodClick = {},
                    onCreateRecipe = {},
                    onEditRecipe = { editedRecipeId = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_food_item_edit_CUSTOM:plain1").performScrollTo().performClick()

        assertEquals("CUSTOM:plain1", editedCustomId)
        assertEquals(null, editedRecipeId)
    }

    @Test
    fun foodDetailEditRoutesRecipeToRecipeEditor() {
        val food = FoodEntity("CUSTOM:recipe1", "Oatmeal Bowl", "Recipe", "CUSTOM")
        val recipeRepo = CountingRecipeRepo(setOf("CUSTOM:recipe1"))
        val detailVm = FoodDetailViewModel(
            SavedStateHandle(mapOf("foodId" to "CUSTOM:recipe1")),
            FakeFoodsRepo(mapOf(food.id to food)),
            FakeDiaryRepo(),
            FakeCustomFoodsRepo(customItems),
            recipeRepo
        )
        var routedAsRecipe = false
        var routedId: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme {
                FoodDetailScreen(
                    viewModel = detailVm,
                    onNavigateBack = {},
                    onEditCustomFood = { id ->
                        routedAsRecipe = detailVm.uiState.value.isRecipe
                        routedId = id
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_food_edit_button").performClick()

        assertEquals(1, recipeRepo.observeSubscribeCount)
        assertTrue(routedAsRecipe)
        assertEquals("CUSTOM:recipe1", routedId)
    }

    @Test
    fun foodDetailUsdaDoesNotSubscribeToRecipeIds() = runTest(testDispatcher) {
        val usdaFood = FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA")
        val recipeRepo = CountingRecipeRepo(setOf("CUSTOM:recipe1"))
        val detailVm = FoodDetailViewModel(
            SavedStateHandle(mapOf("foodId" to "usda_oats")),
            FakeFoodsRepo(mapOf(usdaFood.id to usdaFood)),
            FakeDiaryRepo(),
            FakeCustomFoodsRepo(emptyList()),
            recipeRepo
        )
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            detailVm.uiState.collect()
        }

        assertEquals(0, recipeRepo.observeSubscribeCount)
        assertEquals(false, detailVm.uiState.value.isRecipe)
        job.cancel()
    }
}
