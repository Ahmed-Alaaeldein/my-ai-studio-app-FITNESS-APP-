package com.example.foods.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import com.example.R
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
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
class FoodDetailEstimateNoteTest {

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

    private class FakeCustomFoodsRepo(items: List<CustomFoodEntity>) : CustomFoodsRepository {
        private val itemsFlow = MutableStateFlow(items)
        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = itemsFlow
        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> = itemsFlow
        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> =
            flowOf(itemsFlow.value.firstOrNull { it.id == id })
        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? =
            itemsFlow.value.firstOrNull { it.id == id }
        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> = emptyMap()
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

    private class FakeRecipeRepo(
        recipeIds: Set<String>,
        estimateIds: Set<String>
    ) : RecipeRepository {
        private val recipeIdsFlow = MutableStateFlow(recipeIds)
        private val estimateIdsFlow = MutableStateFlow(estimateIds)
        override suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String?): SaveRecipeResult =
            SaveRecipeResult.Success("CUSTOM:r1")
        override suspend fun loadRecipe(foodId: String): LoadedRecipe? = null
        override suspend fun deleteRecipe(foodId: String): Boolean = false
        override fun observeRecipeFoodIds(): Flow<Set<String>> = recipeIdsFlow
        override fun observeEstimateFoodIds(): Flow<Set<String>> = estimateIdsFlow
    }

    @Test
    fun estimateNoteShownForEstimateRecipeOnly() {
        val bundledId = "custom_bundled_ful"
        val foods = mapOf(
            bundledId to FoodEntity(bundledId, "Ful Medames", "Recipe", "CUSTOM")
        )
        val customItems = listOf(
            CustomFoodEntity(bundledId, "Ful Medames", "Recipe", null, createdAt = 1L, updatedAt = 1L)
        )
        val vm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to bundledId)),
            foodsRepository = FakeFoodsRepo(foods),
            diaryRepository = FakeDiaryRepo(),
            customFoodsRepository = FakeCustomFoodsRepo(customItems),
            recipeRepository = FakeRecipeRepo(setOf(bundledId), setOf(bundledId))
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(composeRule.density.density, 2.0f)) {
                WorkoutFitnessTheme {
                    Box(modifier = Modifier.width(360.dp).height(720.dp)) {
                        FoodDetailScreen(
                            viewModel = vm,
                            onNavigateBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val noteNode = composeRule.onNodeWithTag("food_detail_estimate_note")
        noteNode.assertIsDisplayed()
        noteNode.assertTextEquals(composeRule.activity.getString(R.string.recipe_detail_estimate_note))

        val noteBounds = noteNode.fetchSemanticsNode().boundsInRoot
        val containerWidthPx = with(composeRule.density) { 360.dp.toPx() }
        assertTrue("Note must have positive height", noteBounds.height > 0f)
        assertTrue("Note right (${noteBounds.right}) must fit in 360dp", noteBounds.right <= containerWidthPx + 1f)
    }

    @Test
    fun estimateNoteHiddenForUserAndUsda() {
        val userRecipeId = "CUSTOM:user_recipe"
        val usdaId = "usda_oats"
        val foods = mapOf(
            userRecipeId to FoodEntity(userRecipeId, "User Oats", "Recipe", "CUSTOM"),
            usdaId to FoodEntity(usdaId, "Rolled Oats", "Grains", "USDA")
        )
        val customItems = listOf(
            CustomFoodEntity(userRecipeId, "User Oats", "Recipe", null, createdAt = 1L, updatedAt = 1L)
        )
        val recipeRepo = FakeRecipeRepo(
            recipeIds = setOf(userRecipeId),
            estimateIds = setOf("custom_bundled_other")
        )

        val userVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to userRecipeId)),
            foodsRepository = FakeFoodsRepo(foods),
            diaryRepository = FakeDiaryRepo(),
            customFoodsRepository = FakeCustomFoodsRepo(customItems),
            recipeRepository = recipeRepo
        )

        composeRule.setContent {
            WorkoutFitnessTheme {
                FoodDetailScreen(viewModel = userVm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("food_detail_estimate_note").assertDoesNotExist()
    }
}
