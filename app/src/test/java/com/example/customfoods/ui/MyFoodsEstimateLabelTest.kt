package com.example.customfoods.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.foods.data.FoodMacros
import com.example.recipes.data.LoadedRecipe
import com.example.recipes.data.RecipeDraft
import com.example.recipes.data.RecipeRepository
import com.example.recipes.data.SaveRecipeResult
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
class MyFoodsEstimateLabelTest {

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
    fun estimateLabelShownForEstimateIdsAtScale2() {
        val bundledId = "custom_bundled_ful"
        val userRecipeId = "CUSTOM:user_recipe"
        val plainId = "CUSTOM:plain_food"

        val items = listOf(
            CustomFoodEntity(bundledId, "Ful Medames", "Recipe", null, createdAt = 1L, updatedAt = 1L),
            CustomFoodEntity(userRecipeId, "My Oats", "Recipe", null, createdAt = 2L, updatedAt = 2L),
            CustomFoodEntity(plainId, "Plain Yogurt", "Dairy", null, createdAt = 3L, updatedAt = 3L)
        )

        val vm = MyFoodsViewModel(
            customFoodsRepository = FakeCustomFoodsRepo(items),
            diaryRepository = FakeDiaryRepo(),
            recipeRepository = FakeRecipeRepo(
                recipeIds = setOf(bundledId, userRecipeId),
                estimateIds = setOf(bundledId)
            )
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(composeRule.density.density, 2.0f)) {
                WorkoutFitnessTheme {
                    Box(modifier = Modifier.width(360.dp).height(720.dp)) {
                        MyFoodsScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            onCreateFood = {},
                            onEditFood = {},
                            onFoodClick = {},
                            onCreateRecipe = {},
                            onEditRecipe = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val estimateBadge = composeRule.onNodeWithTag(
            "custom_food_estimate_badge_$bundledId",
            useUnmergedTree = true
        )
        estimateBadge.performScrollTo().assertIsDisplayed()

        val estimateLabel = composeRule.activity.getString(R.string.recipe_label_estimate)
        val estimateTextNode = composeRule.onNode(
            hasText(estimateLabel) and hasAnyAncestor(hasTestTag("custom_food_estimate_badge_$bundledId")),
            useUnmergedTree = true
        )
        estimateTextNode.assertIsDisplayed()

        val badgeBounds = estimateBadge.fetchSemanticsNode().boundsInRoot
        val textBounds = estimateTextNode.fetchSemanticsNode().boundsInRoot
        println("MY_FOODS_ESTIMATE_BOUNDS badge=$badgeBounds text=$textBounds")
        val editBounds = composeRule.onNodeWithTag(
            "custom_food_item_edit_$bundledId",
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val containerWidthPx = with(composeRule.density) { 360.dp.toPx() }

        assertTrue("Estimate badge must have positive size", badgeBounds.width > 0f && badgeBounds.height > 0f)
        assertTrue("Estimate text must have positive size", textBounds.width > 0f && textBounds.height > 0f)
        assertTrue(
            "Estimate badge ($badgeBounds) must not clip text ($textBounds)",
            badgeBounds.width >= textBounds.width - 0.5f && badgeBounds.height >= textBounds.height - 0.5f
        )
        assertTrue("Estimate badge right (${badgeBounds.right}) must fit in 360dp", badgeBounds.right <= containerWidthPx + 1f)
        assertTrue("Estimate badge must not overlap edit icon", badgeBounds.right <= editBounds.left + 1f)

        composeRule.onNodeWithTag("custom_food_estimate_badge_$userRecipeId", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("custom_food_estimate_badge_$plainId", useUnmergedTree = true)
            .assertDoesNotExist()
    }
}
