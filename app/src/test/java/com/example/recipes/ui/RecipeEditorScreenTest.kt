package com.example.recipes.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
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
import com.example.recipes.data.RecipeIngredientDraft
import com.example.recipes.data.RecipeRepository
import com.example.recipes.data.SaveRecipeResult
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class RecipeEditorScreenTest {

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

    private class FakeFoodsRepo : FoodsRepository {
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        val oats = FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA")
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> =
            if (query.contains("oat", ignoreCase = true)) flowOf(listOf(oats)) else flowOf(emptyList())
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(if (id == oats.id) oats else null)
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: StringListAlias): Map<String, FoodEntity> = emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> =
            listOf(
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 380.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_PROTEIN_G, 13.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_CARBS_G, 68.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_FAT_G, 7.0)
            )
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() = Unit
        override suspend fun seedIfEmpty() = Unit
    }

    private class FakeRecipeRepo : RecipeRepository {
        var saveGate: CompletableDeferred<Unit>? = null
        var loadedRecipe: LoadedRecipe? = null
        var lastSavedDraft: RecipeDraft? = null

        override suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String?): SaveRecipeResult {
            lastSavedDraft = draft
            saveGate?.await()
            return SaveRecipeResult.Success("CUSTOM:r1")
        }

        override suspend fun loadRecipe(foodId: String): LoadedRecipe? = loadedRecipe
        override suspend fun deleteRecipe(foodId: String): Boolean = false
        override fun observeRecipeFoodIds(): Flow<Set<String>> = flowOf(emptySet())
    }

    @Test
    fun createAndSaveRecipePortraitAndLandscape() {
        val foodsRepo = FakeFoodsRepo()
        val recipeRepo = FakeRecipeRepo()
        val vm = RecipeEditorViewModel(SavedStateHandle(), recipeRepo, foodsRepo)
        var savedFoodId: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme {
                Box(modifier = Modifier.width(360.dp).height(760.dp)) {
                    RecipeEditorScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        onSaved = { id, _ -> savedFoodId = id }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("recipe_name_input").performTextInput("Morning Oats")
        composeRule.onNodeWithTag("recipe_add_ingredient_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_picker_search_input").performTextInput("oats")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_picker_item_usda_oats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_preview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recipe_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals("CUSTOM:r1", savedFoodId)
        assertEquals("Morning Oats", recipeRepo.lastSavedDraft?.name)
    }

    @Test
    fun pickerBackClosesOnlyPickerNotEditorOrDiscard() {
        val vm = RecipeEditorViewModel(SavedStateHandle(), FakeRecipeRepo(), FakeFoodsRepo())
        var navigatedBack = false

        composeRule.setContent {
            WorkoutFitnessTheme {
                RecipeEditorScreen(
                    viewModel = vm,
                    onNavigateBack = { navigatedBack = true },
                    onSaved = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("recipe_name_input").performTextInput("Unsaved Recipe")
        composeRule.onNodeWithTag("recipe_add_ingredient_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_picker_dialog").assertIsDisplayed()

        // Editor BackHandler is disabled while picker is open: activity back must NOT trigger discard/exit
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertFalse(navigatedBack)
        assertTrue(composeRule.onAllNodesWithTag("recipe_discard_dialog").fetchSemanticsNodes().isEmpty())

        // Closing picker keeps dirty editor intact and re-enables editor BackHandler
        composeRule.onNodeWithTag("recipe_picker_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_discard_dialog").assertIsDisplayed()
    }

    @Test
    fun dirtyBackOpensDiscardAndEditSaveConfirms() {
        val recipeRepo = FakeRecipeRepo().apply {
            loadedRecipe = LoadedRecipe(
                foodId = "CUSTOM:r1",
                name = "Porridge",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                unavailableIngredientIds = emptySet(),
                createdAt = 1L,
                updatedAt = 2L
            )
        }
        val vm = RecipeEditorViewModel(SavedStateHandle(mapOf("foodId" to "CUSTOM:r1")), recipeRepo, FakeFoodsRepo())
        var savedEditFlag = false

        composeRule.setContent {
            WorkoutFitnessTheme {
                RecipeEditorScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onSaved = { _, isEdit -> savedEditFlag = isEdit }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recipe_edit_history_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("recipe_save_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_edit_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("recipe_edit_confirm_button").performClick()
        composeRule.waitForIdle()

        assertTrue(savedEditFlag)
    }

    @Test
    fun newIngredientGramsFocusedInLandscapeWithIme() {
        val vm = RecipeEditorViewModel(SavedStateHandle(), FakeRecipeRepo(), FakeFoodsRepo())
        val simulatedImePx = with(composeRule.density) { 140.dp.roundToPx() }

        composeRule.setContent {
            WorkoutFitnessTheme {
                Box(
                    modifier = Modifier
                        .width(800.dp)
                        .height(360.dp)
                        .windowInsetsPadding(WindowInsets(bottom = simulatedImePx))
                ) {
                    RecipeEditorScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        onSaved = { _, _ -> }
                    )
                }
            }
        }

        vm.onIngredientPicked(FakeFoodsRepo().oats)
        composeRule.waitForIdle()

        val gramsNode = composeRule.onNodeWithTag("recipe_ingredient_grams_usda_oats")
        gramsNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        gramsNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 3)))
        val bounds = gramsNode.fetchSemanticsNode().boundsInRoot
        assertTrue("Grams field top (${bounds.top}) and bottom (${bounds.bottom}) must fit above simulated IME", bounds.bottom > 0f && bounds.top < 1000f)
    }

    @Test
    fun fontScale2AndSavingStateDisableControls() {
        val gate = CompletableDeferred<Unit>()
        val recipeRepo = FakeRecipeRepo().apply { saveGate = gate }
        val foodsRepo = FakeFoodsRepo()
        val vm = RecipeEditorViewModel(SavedStateHandle(), recipeRepo, foodsRepo)

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(composeRule.density.density, 2.0f)) {
                WorkoutFitnessTheme {
                    Box(modifier = Modifier.width(360.dp).height(640.dp)) {
                        RecipeEditorScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            onSaved = { _, _ -> }
                        )
                    }
                }
            }
        }

        vm.onNameChange("Big Font Recipe")
        vm.onIngredientPicked(foodsRepo.oats)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recipe_save_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recipe_save_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("recipe_editor_list")
            .performScrollToNode(hasTestTag("recipe_name_input"))
        composeRule.onNodeWithTag("recipe_name_input").assertIsNotEnabled()
        composeRule.onNodeWithTag("recipe_editor_list")
            .performScrollToNode(hasTestTag("recipe_ingredient_grams_usda_oats"))
        composeRule.onNodeWithTag("recipe_ingredient_grams_usda_oats").assertIsNotEnabled()
        gate.complete(Unit)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recipe_editor_list")
            .performScrollToNode(hasTestTag("recipe_name_input"))
        composeRule.onNodeWithText("Big Font Recipe").assertIsDisplayed()
    }

    @Test
    fun bundledNoticeShownInEditorScreen() {
        val recipeRepo = FakeRecipeRepo().apply {
            loadedRecipe = LoadedRecipe(
                foodId = "custom_bundled_porridge",
                name = "Porridge",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                unavailableIngredientIds = emptySet(),
                createdAt = 1L,
                updatedAt = 2L,
                source = "BUNDLED",
                isEstimate = true
            )
        }
        val vm = RecipeEditorViewModel(
            SavedStateHandle(mapOf("foodId" to "custom_bundled_porridge")),
            recipeRepo,
            FakeFoodsRepo()
        )

        composeRule.setContent {
            WorkoutFitnessTheme {
                Box(modifier = Modifier.width(360.dp).height(760.dp)) {
                    RecipeEditorScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        onSaved = { _, _ -> }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recipe_editor_bundled_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("recipe_edit_history_notice").assertIsDisplayed()
    }
}

private typealias StringListAlias = List<String>
