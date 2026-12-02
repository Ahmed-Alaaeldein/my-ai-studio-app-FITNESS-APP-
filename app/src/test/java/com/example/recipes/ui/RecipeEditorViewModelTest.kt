package com.example.recipes.ui

import androidx.lifecycle.SavedStateHandle
import com.example.R
import com.example.customfoods.domain.CustomFoodValidationError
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeEditorViewModelTest {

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
        val foods = linkedMapOf<String, FoodEntity>()
        val nutrients = mutableListOf<FoodNutrientAmount>()
        var nutrientFetchCalls = 0
        var lastFetchedFoodIds: List<String> = emptyList()

        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
            val trimmed = query.trim().lowercase()
            if (trimmed.isEmpty()) return flowOf(emptyList())
            return flowOf(foods.values.filter { it.description.lowercase().contains(trimmed) })
        }

        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foods[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodIds.mapNotNull { id -> foods[id]?.let { id to it } }.toMap()

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> {
            nutrientFetchCalls++
            lastFetchedFoodIds = foodIds
            val idSet = foodIds.toSet()
            return nutrients.filter { it.foodId in idSet }
        }

        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() = Unit
        override suspend fun seedIfEmpty() = Unit
    }

    private class FakeRecipeRepo : RecipeRepository {
        val loadedById = linkedMapOf<String, LoadedRecipe>()
        var saveCallCount = 0
        var lastSavedDraft: RecipeDraft? = null
        var lastExistingFoodId: String? = null
        var nextSaveResult: SaveRecipeResult = SaveRecipeResult.Success("CUSTOM:r1")
        var saveGate: CompletableDeferred<Unit>? = null
        var loadException: Throwable? = null
        private val recipeIdsFlow = MutableStateFlow<Set<String>>(emptySet())

        override suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String?): SaveRecipeResult {
            saveCallCount++
            lastSavedDraft = draft
            lastExistingFoodId = existingFoodId
            saveGate?.await()
            return nextSaveResult
        }

        override suspend fun loadRecipe(foodId: String): LoadedRecipe? {
            loadException?.let { throw it }
            return loadedById[foodId]
        }

        override suspend fun deleteRecipe(foodId: String): Boolean = false

        override fun observeRecipeFoodIds(): Flow<Set<String>> = recipeIdsFlow
    }

    private fun seedOatsAndMilk(foodsRepo: FakeFoodsRepo) {
        foodsRepo.foods["usda_oats"] = FoodEntity("usda_oats", "Rolled Oats", "Grains", "USDA")
        foodsRepo.foods["usda_milk"] = FoodEntity("usda_milk", "Whole Milk", "Dairy", "USDA")
        foodsRepo.foods["usda_water"] = FoodEntity("usda_water", "Tap Water", "Beverages", "USDA")
        foodsRepo.foods["usda_sugar"] = FoodEntity("usda_sugar", "Pure Carb Powder", "Sweets", "USDA")
        foodsRepo.foods["usda_oil"] = FoodEntity("usda_oil", "Olive Oil", "Fats", "USDA")

        foodsRepo.nutrients.addAll(
            listOf(
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_ENERGY_KCAL, 380.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_PROTEIN_G, 13.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_CARBS_G, 68.0),
                FoodNutrientAmount("usda_oats", NUTRIENT_KEY_FAT_G, 7.0),
                FoodNutrientAmount("usda_milk", NUTRIENT_KEY_ENERGY_KCAL, 60.0),
                FoodNutrientAmount("usda_milk", NUTRIENT_KEY_PROTEIN_G, 3.2),
                FoodNutrientAmount("usda_milk", NUTRIENT_KEY_CARBS_G, 4.8),
                FoodNutrientAmount("usda_milk", NUTRIENT_KEY_FAT_G, 3.3),
                // usda_water has NO energy_kcal
                FoodNutrientAmount("usda_sugar", NUTRIENT_KEY_ENERGY_KCAL, 350.0),
                FoodNutrientAmount("usda_sugar", NUTRIENT_KEY_CARBS_G, 90.0),
                FoodNutrientAmount("usda_oil", NUTRIENT_KEY_ENERGY_KCAL, 950.0),
                FoodNutrientAmount("usda_oil", NUTRIENT_KEY_FAT_G, 100.0)
            )
        )
    }

    private fun TestScope.attachVm(
        foodId: String? = null,
        foodsRepo: FakeFoodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk),
        recipeRepo: FakeRecipeRepo = FakeRecipeRepo()
    ): Triple<RecipeEditorViewModel, FakeFoodsRepo, FakeRecipeRepo> {
        val handle = if (foodId != null) SavedStateHandle(mapOf("foodId" to foodId)) else SavedStateHandle()
        val vm = RecipeEditorViewModel(handle, recipeRepo, foodsRepo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        return Triple(vm, foodsRepo, recipeRepo)
    }

    @Test
    fun newRecipeStartsCleanAndBlocksEmptySave() = runTest(testDispatcher) {
        val (vm, _, recipeRepo) = attachVm()
        val state = vm.uiState.value

        assertFalse(state.isEditMode)
        assertFalse(state.isDirty)
        assertEquals("", state.name)
        assertEquals("1", state.servingsText)
        assertTrue(state.ingredients.isEmpty())

        vm.onSaveClicked()

        assertEquals(0, recipeRepo.saveCallCount)
        assertEquals(R.string.recipe_error_invalid_name, vm.uiState.value.saveErrorMessage?.messageRes)
    }

    @Test
    fun addIngredientFetchesNutrientsOnceAndCaches() = runTest(testDispatcher) {
        val (vm, foodsRepo, _) = attachVm()
        val oats = foodsRepo.foods.getValue("usda_oats")

        vm.onIngredientPicked(oats)
        assertEquals(1, foodsRepo.nutrientFetchCalls)
        assertEquals(listOf("usda_oats"), foodsRepo.lastFetchedFoodIds)
        assertEquals(380.0, vm.uiState.value.preview.energyKcalPerServing, 0.01)

        // Removing and re-adding the same food reuses the in-memory nutrient cache
        vm.onRemoveIngredient("usda_oats")
        vm.onIngredientPicked(oats)
        assertEquals(1, foodsRepo.nutrientFetchCalls)
        assertEquals("usda_oats", vm.uiState.value.pendingFocusFoodId)
    }

    @Test
    fun gramsChangeRecomputesPreviewWithoutRepoCalls() = runTest(testDispatcher) {
        val (vm, foodsRepo, _) = attachVm()
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oats"))
        val callsAfterAdd = foodsRepo.nutrientFetchCalls

        // Supports decimal comma and point
        vm.onIngredientGramsChange("usda_oats", "50,5")
        val preview = vm.uiState.value.preview

        assertEquals(callsAfterAdd, foodsRepo.nutrientFetchCalls)
        assertEquals(50.5, preview.servingGrams, 0.001)
        assertEquals(191.9, preview.energyKcalPerServing, 0.2)

        vm.onIngredientGramsChange("usda_oats", "200.0")
        assertEquals(callsAfterAdd, foodsRepo.nutrientFetchCalls)
        assertEquals(760.0, vm.uiState.value.preview.energyKcalPerServing, 0.2)
    }

    @Test
    fun partialEnergyNoticeOnlyWhenSomeHaveEnergy() = runTest(testDispatcher) {
        val (vm, foodsRepo, _) = attachVm()

        // Only oats (all have energy) -> false
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oats"))
        assertFalse(vm.uiState.value.showPartialEnergyNotice)

        // Oats + water (some have energy, some do not) -> true
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_water"))
        assertTrue(vm.uiState.value.showPartialEnergyNotice)

        // Only water (none have energy) -> false (blocked by NoEnergyData instead)
        vm.onRemoveIngredient("usda_oats")
        assertFalse(vm.uiState.value.showPartialEnergyNotice)
    }

    @Test
    fun cookedWeightNoticeShownWhenSetAndValid() = runTest(testDispatcher) {
        val (vm, foodsRepo, _) = attachVm()
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oats"))
        assertFalse(vm.uiState.value.showCookedWeightNotice)

        // Cooked weight with decimal comma differing from 100 g raw sum -> shown
        vm.onCookedWeightChange("125,5")
        assertTrue(vm.uiState.value.showCookedWeightNotice)
        assertEquals(125.5, vm.uiState.value.preview.totalWeightG, 0.01)

        // Servings digits only rejects non-digit edits
        vm.onServingsChange("2a")
        assertEquals("1", vm.uiState.value.servingsText)
        vm.onServingsChange("2")
        assertEquals("2", vm.uiState.value.servingsText)
        assertEquals(62.75, vm.uiState.value.preview.servingGrams, 0.01)
    }

    @Test
    fun noEnergyDataBlocksSaveWithErrorMessage() = runTest(testDispatcher) {
        val (vm, foodsRepo, recipeRepo) = attachVm()
        vm.onNameChange("Plain Water")
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_water"))

        val state = vm.uiState.value
        assertEquals(R.string.recipe_error_no_energy_data, state.blockingError?.messageRes)
        assertFalse(state.isSaveButtonEnabled)

        vm.onSaveClicked()
        assertEquals(0, recipeRepo.saveCallCount)
    }

    @Test
    fun energyTooHighBlocksSaveWithErrorMessage() = runTest(testDispatcher) {
        val (vm, foodsRepo, recipeRepo) = attachVm()
        vm.onNameChange("Oil Concentrate")
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oil"))

        val state = vm.uiState.value
        assertEquals(R.string.recipe_error_energy_too_high, state.blockingError?.messageRes)
        assertFalse(state.isSaveButtonEnabled)

        vm.onSaveClicked()
        assertEquals(0, recipeRepo.saveCallCount)
    }

    @Test
    fun macrosExceed100gBlocksSaveWithErrorMessage() = runTest(testDispatcher) {
        val (vm, foodsRepo, recipeRepo) = attachVm()
        vm.onNameChange("Dense Sugar")
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_sugar"))
        vm.onIngredientGramsChange("usda_sugar", "200")
        vm.onCookedWeightChange("100")

        // 200g -> 100g gives 700 kcal/100g (<= 900) and 180g carbs/100g (> 100)
        val state = vm.uiState.value
        assertEquals(R.string.recipe_error_macros_exceed_100g, state.blockingError?.messageRes)
        assertFalse(state.isSaveButtonEnabled)

        vm.onSaveClicked()
        assertEquals(0, recipeRepo.saveCallCount)
    }

    @Test
    fun everySaveResultMapsToDistinctMessageKey() {
        val failures: List<SaveRecipeResult> = listOf(
            SaveRecipeResult.InvalidName,
            SaveRecipeResult.EmptyIngredients,
            SaveRecipeResult.TooManyIngredients,
            SaveRecipeResult.InvalidGrams("usda_oats", 0.0),
            SaveRecipeResult.InvalidServings(0),
            SaveRecipeResult.InvalidCookedWeight(0.2),
            SaveRecipeResult.DuplicateIngredient("usda_oats"),
            SaveRecipeResult.SelfReference("CUSTOM:r1"),
            SaveRecipeResult.UnavailableIngredients(listOf("usda_missing")),
            SaveRecipeResult.RecipeNotFound,
            SaveRecipeResult.NoEnergyData,
            SaveRecipeResult.EnergyTooHigh,
            SaveRecipeResult.MacrosExceed100g,
            SaveRecipeResult.RejectedByCustomFoodRules(listOf(CustomFoodValidationError.EMPTY_NAME)),
            SaveRecipeResult.SaveFailed
        )

        val keys = failures.map { result ->
            // Exhaustive check confirming every non-Success outcome has a message
            val msg = when (result) {
                is SaveRecipeResult.Success -> null
                SaveRecipeResult.InvalidName,
                SaveRecipeResult.EmptyIngredients,
                SaveRecipeResult.TooManyIngredients,
                is SaveRecipeResult.InvalidGrams,
                is SaveRecipeResult.InvalidServings,
                is SaveRecipeResult.InvalidCookedWeight,
                is SaveRecipeResult.DuplicateIngredient,
                is SaveRecipeResult.SelfReference,
                is SaveRecipeResult.UnavailableIngredients,
                SaveRecipeResult.RecipeNotFound,
                SaveRecipeResult.NoEnergyData,
                SaveRecipeResult.EnergyTooHigh,
                SaveRecipeResult.MacrosExceed100g,
                is SaveRecipeResult.RejectedByCustomFoodRules,
                SaveRecipeResult.SaveFailed -> mapSaveRecipeErrorToMessage(result)
            }
            assertNotNull("Missing message for $result", msg)
            msg!!.messageRes
        }

        assertEquals(failures.size, keys.toSet().size)
        assertNull(mapSaveRecipeErrorToMessage(SaveRecipeResult.Success("CUSTOM:r1")))
    }

    @Test
    fun saveBlockedWhileUnavailableIngredientsRemain() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadedById["CUSTOM:r1"] = LoadedRecipe(
                foodId = "CUSTOM:r1",
                name = "Breakfast Bowl",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(
                    RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0),
                    RecipeIngredientDraft("CUSTOM:deleted", "Old Syrup", 20.0)
                ),
                unavailableIngredientIds = setOf("CUSTOM:deleted"),
                createdAt = 1000L,
                updatedAt = 2000L
            )
        }
        val (vm, _, _) = attachVm(foodId = "CUSTOM:r1", foodsRepo = foodsRepo, recipeRepo = recipeRepo)

        assertTrue(vm.uiState.value.hasUnavailableIngredients)
        assertEquals(R.string.recipe_error_unavailable_ingredients, vm.uiState.value.blockingError?.messageRes)
        assertFalse(vm.uiState.value.isSaveButtonEnabled)

        vm.onSaveClicked()
        assertEquals(0, recipeRepo.saveCallCount)

        // Removing the unavailable ingredient unblocks saving
        vm.onRemoveIngredient("CUSTOM:deleted")
        assertNull(vm.uiState.value.blockingError)
        assertTrue(vm.uiState.value.isSaveButtonEnabled)
    }

    @Test
    fun doubleSaveTapCallsSaveRecipeOnce() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val gate = CompletableDeferred<Unit>()
        val recipeRepo = FakeRecipeRepo().apply { saveGate = gate }
        val (vm, _, _) = attachVm(foodsRepo = foodsRepo, recipeRepo = recipeRepo)

        vm.onNameChange("Overnight Oats")
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oats"))

        vm.onSaveClicked()
        assertTrue(vm.uiState.value.isSaving)
        vm.onSaveClicked()
        assertEquals(1, recipeRepo.saveCallCount)

        gate.complete(Unit)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun cleanBackNavigatesAndDirtyBackConfirms() = runTest(testDispatcher) {
        val (vm, _, _) = attachVm()
        val collected = mutableListOf<RecipeEditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { collected.add(it) }
        }

        // Clean back navigates immediately
        vm.onBackClicked()
        assertEquals(listOf(RecipeEditorEvent.NavigateBack), collected)

        // Dirty back opens discard dialog instead of navigating
        vm.onNameChange("Draft")
        assertTrue(vm.uiState.value.isDirty)
        vm.onBackClicked()
        assertTrue(vm.uiState.value.showDiscardDialog)
        assertEquals(1, collected.size)

        vm.confirmDiscard()
        assertFalse(vm.uiState.value.showDiscardDialog)
        assertEquals(2, collected.size)
        job.cancel()
    }

    @Test
    fun loadExistingRecipePopulatesAllFields() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadedById["CUSTOM:r1"] = LoadedRecipe(
                foodId = "CUSTOM:r1",
                name = "Porridge",
                servings = 4,
                cookedWeightG = 520.5,
                ingredients = listOf(
                    RecipeIngredientDraft("usda_oats", "Rolled Oats", 150.0),
                    RecipeIngredientDraft("usda_milk", "Whole Milk", 400.0)
                ),
                unavailableIngredientIds = emptySet(),
                createdAt = 1000L,
                updatedAt = 2000L
            )
        }

        val (vm, _, _) = attachVm(foodId = "CUSTOM:r1", foodsRepo = foodsRepo, recipeRepo = recipeRepo)
        val state = vm.uiState.value

        assertTrue(state.isEditMode)
        assertFalse(state.isLoading)
        assertFalse(state.isNotFound)
        assertFalse(state.isDirty)
        assertEquals("Porridge", state.name)
        assertEquals("4", state.servingsText)
        assertEquals("520.5", state.cookedWeightText)
        assertEquals(2, state.ingredients.size)
    }

    @Test
    fun loadMissingRecipeShowsNotFoundState() = runTest(testDispatcher) {
        val (vm, _, _) = attachVm(foodId = "CUSTOM:missing")
        val state = vm.uiState.value

        assertTrue(state.isEditMode)
        assertFalse(state.isLoading)
        assertTrue(state.isNotFound)
        assertFalse(state.isSaveButtonEnabled)
    }

    @Test
    fun editSaveRequiresConfirmationDialog() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadedById["CUSTOM:r1"] = LoadedRecipe(
                foodId = "CUSTOM:r1",
                name = "Porridge",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                unavailableIngredientIds = emptySet(),
                createdAt = 1000L,
                updatedAt = 2000L
            )
        }
        val (vm, _, _) = attachVm(foodId = "CUSTOM:r1", foodsRepo = foodsRepo, recipeRepo = recipeRepo)

        vm.onSaveClicked()
        assertTrue(vm.uiState.value.showEditConfirmDialog)
        assertEquals(0, recipeRepo.saveCallCount)

        vm.confirmEditSave()
        assertFalse(vm.uiState.value.showEditConfirmDialog)
        assertEquals(1, recipeRepo.saveCallCount)
        assertEquals("CUSTOM:r1", recipeRepo.lastExistingFoodId)
    }

    @Test
    fun saveFailedPreservesInputsAndReenablesSave() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply { nextSaveResult = SaveRecipeResult.SaveFailed }
        val (vm, _, _) = attachVm(foodsRepo = foodsRepo, recipeRepo = recipeRepo)

        vm.onNameChange("Morning Oats")
        vm.onServingsChange("2")
        vm.onCookedWeightChange("250,5")
        vm.onIngredientPicked(foodsRepo.foods.getValue("usda_oats"))
        vm.onIngredientGramsChange("usda_oats", "85,5")

        vm.onSaveClicked()

        val state = vm.uiState.value
        assertFalse(state.isSaving)
        assertTrue(state.isSaveButtonEnabled)
        assertEquals(R.string.recipe_error_save_failed, state.saveErrorMessage?.messageRes)
        assertEquals("Morning Oats", state.name)
        assertEquals("2", state.servingsText)
        assertEquals("250,5", state.cookedWeightText)
        assertEquals("85,5", state.ingredients.single().gramsText)
    }

    @Test
    fun loadExistingRecipeExceptionShowsNotFound() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadException = IllegalStateException("Simulated DB read error")
        }
        val (vm, _, _) = attachVm(foodId = "CUSTOM:broken", foodsRepo = foodsRepo, recipeRepo = recipeRepo)

        val state = vm.uiState.value
        assertTrue(state.isEditMode)
        assertFalse(state.isLoading)
        assertTrue(state.isNotFound)
        assertFalse(state.isSaveButtonEnabled)
    }

    @Test
    fun bundledRecipeSetsNoticeFlag() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadedById["custom_bundled_porridge"] = LoadedRecipe(
                foodId = "custom_bundled_porridge",
                name = "Porridge",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                unavailableIngredientIds = emptySet(),
                createdAt = 1000L,
                updatedAt = 2000L,
                source = "BUNDLED",
                isEstimate = true
            )
        }
        val (vm, _, _) = attachVm(
            foodId = "custom_bundled_porridge",
            foodsRepo = foodsRepo,
            recipeRepo = recipeRepo
        )

        assertTrue(vm.uiState.value.showBundledNotice)
        assertTrue(vm.uiState.value.isEditMode)

        // Editing fields preserves the bundled notice until saved
        vm.onNameChange("My Porridge")
        vm.onServingsChange("3")
        assertTrue(vm.uiState.value.showBundledNotice)
        assertTrue(vm.uiState.value.isDirty)
    }

    @Test
    fun userRecipeOmitsBundledNotice() = runTest(testDispatcher) {
        val foodsRepo = FakeFoodsRepo().also(::seedOatsAndMilk)
        val recipeRepo = FakeRecipeRepo().apply {
            loadedById["CUSTOM:r1"] = LoadedRecipe(
                foodId = "CUSTOM:r1",
                name = "User Porridge",
                servings = 2,
                cookedWeightG = null,
                ingredients = listOf(RecipeIngredientDraft("usda_oats", "Rolled Oats", 100.0)),
                unavailableIngredientIds = emptySet(),
                createdAt = 1000L,
                updatedAt = 2000L,
                source = "USER",
                isEstimate = false
            )
        }
        val (vmUser, _, _) = attachVm(
            foodId = "CUSTOM:r1",
            foodsRepo = foodsRepo,
            recipeRepo = recipeRepo
        )
        assertFalse(vmUser.uiState.value.showBundledNotice)

        val (vmNew, _, _) = attachVm(foodId = null, foodsRepo = foodsRepo, recipeRepo = recipeRepo)
        assertFalse(vmNew.uiState.value.showBundledNotice)
    }
}
