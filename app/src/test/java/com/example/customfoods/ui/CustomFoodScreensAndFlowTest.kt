package com.example.customfoods.ui

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.CustomFoodValidationWarning
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.customfoods.domain.DEFAULT_CATEGORY_SUPPLEMENT
import com.example.customfoods.domain.PORTION_LABEL_ONE_SERVING
import com.example.customfoods.domain.ServingBasis
import com.example.customfoods.domain.energyFromMacros
import com.example.customfoods.domain.per100g
import com.example.diary.data.DiaryDao
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.foods.data.FoodDao
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodScreensAndFlowTest {

    private class FakeCustomFoodsRepository : CustomFoodsRepository {
        val foods = mutableMapOf<String, CustomFoodEntity>()
        val foodsFlow = MutableStateFlow<List<CustomFoodEntity>>(emptyList())
        val nutrients = mutableMapOf<String, MutableList<CustomFoodNutrientEntity>>()
        val portions = mutableMapOf<String, MutableList<CustomFoodPortionEntity>>()

        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> {
            return foodsFlow
        }

        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> {
            return flowOf(foods.values.filter { it.name.contains(query, ignoreCase = true) })
        }

        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> {
            return flowOf(foods[id])
        }

        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? {
            return foods[id]
        }

        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> {
            return foods.filterKeys { it in ids }
        }

        override fun getPortions(foodId: String): Flow<List<CustomFoodPortionEntity>> {
            return flowOf(portions[foodId] ?: emptyList())
        }

        override suspend fun getPortionsDirect(foodId: String): List<CustomFoodPortionEntity> {
            return portions[foodId] ?: emptyList()
        }

        override fun getNutrients(foodId: String): Flow<List<CustomFoodNutrientEntity>> {
            return flowOf(nutrients[foodId] ?: emptyList())
        }

        override suspend fun getNutrientsDirect(foodId: String): List<CustomFoodNutrientEntity> {
            return nutrients[foodId] ?: emptyList()
        }

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity> {
            return foodIds.flatMap { nutrients[it] ?: emptyList() }
        }

        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
            val result = mutableMapOf<String, FoodMacros>()
            foodIds.forEach { id ->
                val list = nutrients[id] ?: emptyList()
                val map = list.associate { it.nutrientKey to it.amountPer100g }
                result[id] = FoodMacros(
                    energyKcal = map["energy_kcal"] ?: 0.0,
                    proteinG = map["protein_g"] ?: 0.0,
                    carbsG = map["carbs_g"] ?: 0.0,
                    fatG = map["fat_g"] ?: 0.0
                )
            }
            return result
        }

        override suspend fun getSupplementFoodIds(ids: List<String>): Set<String> {
            return ids.filter { foods[it]?.isSupplement == true }.toSet()
        }

        override suspend fun saveCustomFood(draft: CustomFoodDraft, existingId: String?): String {
            val id = existingId ?: ("CUSTOM:" + UUID.randomUUID().toString())
            val defaultCat = if (draft.isSupplement) DEFAULT_CATEGORY_SUPPLEMENT else DEFAULT_CATEGORY_CUSTOM
            val food = CustomFoodEntity(
                id = id,
                name = draft.name,
                category = draft.category.ifEmpty { defaultCat },
                note = draft.note,
                isSupplement = draft.isSupplement,
                supplementForm = draft.supplementForm,
                createdAt = 1000L,
                updatedAt = 1000L
            )
            foods[id] = food
            foodsFlow.value = foods.values.toList()

            val convertedNutrients = draft.enteredNutrients.map { (k, v) ->
                CustomFoodNutrientEntity(
                    foodId = id,
                    nutrientKey = k,
                    amountPer100g = draft.exactPer100gNutrients[k] ?: per100g(v, draft.servingGrams)
                )
            }
            nutrients[id] = convertedNutrients.toMutableList()

            val effectivePortions = if (draft.isSupplement && draft.servingBasis == ServingBasis.PER_SERVING && draft.servingGrams > 0.0) {
                val servingLabel = PORTION_LABEL_ONE_SERVING
                val existingIndex = draft.portions.indexOfFirst { it.label.trim().equals(servingLabel, ignoreCase = true) }
                if (existingIndex >= 0) {
                    draft.portions.mapIndexed { index, p ->
                        if (index == existingIndex) p.copy(gramWeight = draft.servingGrams) else p
                    }
                } else {
                    listOf(CustomPortionInput(label = servingLabel, gramWeight = draft.servingGrams)) + draft.portions
                }
            } else {
                draft.portions
            }

            val portEntities = effectivePortions.mapIndexed { idx, p ->
                CustomFoodPortionEntity(
                    id = idx.toLong() + 1,
                    foodId = id,
                    label = p.label,
                    gramWeight = p.gramWeight,
                    sortOrder = idx
                )
            }
            portions[id] = portEntities.toMutableList()
            return id
        }

        override suspend fun deleteCustomFood(id: String) {
            foods.remove(id)
            foodsFlow.value = foods.values.toList()
            nutrients.remove(id)
            portions.remove(id)
        }
    }

    private class FakeDiaryRepository : DiaryRepository {
        val entries = mutableListOf<DiaryEntryEntity>()

        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = flowOf(entries)
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = flowOf(entries.firstOrNull { it.id == id })
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = flowOf(entries.map { it.foodId }.distinct())
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long {
            entries.add(entry)
            return entry.id
        }
        override suspend fun updateEntry(entry: DiaryEntryEntity) {}
        override suspend fun deleteEntry(entry: DiaryEntryEntity) { entries.remove(entry) }
        override suspend fun deleteEntryById(id: Long) { entries.removeIf { it.id == id } }
        override suspend fun countEntriesForFood(foodId: String): Int {
            return entries.count { it.foodId == foodId }
        }
    }

    private class FakeFoodDao(
        private val catalog: List<NutrientEntity>
    ) : FoodDao {
        override suspend fun getFoodCount(): Int = 0
        override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoodsFtsBySource(ftsQuery: String, prefixQuery: String, source: String): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getAllFoods(): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun searchFoodsFts(ftsQuery: String, prefixQuery: String): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(foodId: String): Flow<FoodEntity?> = flowOf(null)
        override suspend fun getFoodsByIds(foodIds: List<String>): List<FoodEntity> = emptyList()
        override fun getPortionsForFood(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrientsForFood(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): List<com.example.foods.data.FoodNutrientEntity> = emptyList()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<com.example.foods.data.FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = catalog
        override suspend fun getAllCatalogNutrients(): List<NutrientEntity> = catalog
        override suspend fun insertFoods(foods: List<FoodEntity>) {}
        override suspend fun insertFoodsFts(fts: List<com.example.foods.data.FoodFtsEntity>) {}
        override suspend fun insertNutrients(nutrients: List<NutrientEntity>) {}
        override suspend fun insertFoodNutrients(foodNutrients: List<com.example.foods.data.FoodNutrientEntity>) {}
        override suspend fun insertPortions(portions: List<FoodPortionEntity>) {}
        override suspend fun deleteAllFoods() {}
        override suspend fun deleteAllFoodsFts() {}
        override suspend fun deleteAllNutrients() {}
        override suspend fun deleteAllFoodNutrients() {}
        override suspend fun deleteAllFoodPortions() {}
        override suspend fun deleteAllDataMeta() {}
        override suspend fun getDataMeta(key: String): String? = null
        override suspend fun insertDataMeta(meta: com.example.foods.data.DataMetaEntity) {}
    }

    private class FakeFoodsRepository : FoodsRepository {
        val foodsMap = mutableMapOf<String, FoodEntity>()
        val portionsMap = mutableMapOf<String, List<FoodPortionEntity>>()
        val nutrientsMap = mutableMapOf<String, List<FoodNutrientDetail>>()

        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(foodsMap.values.toList())
        override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodsMap[id])
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(portionsMap[foodId] ?: emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(nutrientsMap[foodId] ?: emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> = emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<com.example.foods.data.FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    @Test
    fun rule1_freshEmptyForm_showsNoRedErrorsInitially() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        val state = viewModel.uiState.value

        // Form is invalid because name and energy are empty
        assertFalse(state.validationResult.isValid)
        assertTrue(state.validationResult.errors.contains(CustomFoodValidationError.EMPTY_NAME))
        assertTrue(state.validationResult.errors.contains(CustomFoodValidationError.MISSING_ENERGY))

        // Save must be disabled
        assertFalse(state.isSaveEnabled)

        // BUT neither touchedFields contains these fields nor has save been attempted
        assertFalse(state.saveAttempted)
        assertTrue(state.touchedFields.isEmpty())

        // Therefore, errors are NOT visible to the user on initial open!
        assertFalse(state.isFieldVisibleError(CustomFoodFormUiState.FIELD_NAME))
        assertFalse(state.isFieldVisibleError(CustomFoodFormUiState.FIELD_ENERGY))
        assertFalse(state.isFieldVisibleError(CustomFoodFormUiState.FIELD_SERVING))

        // Once the user touches name, it becomes visible
        viewModel.onNameChange("Apple")
        val touchedState = viewModel.uiState.value
        assertTrue(touchedState.isFieldVisibleError(CustomFoodFormUiState.FIELD_NAME))
        // Energy was not touched, still not visible
        assertFalse(touchedState.isFieldVisibleError(CustomFoodFormUiState.FIELD_ENERGY))

        // When save is attempted, all errors become visible
        viewModel.onSave()
        val saveAttemptedState = viewModel.uiState.value
        assertTrue(saveAttemptedState.saveAttempted)
        assertTrue(saveAttemptedState.isFieldVisibleError(CustomFoodFormUiState.FIELD_ENERGY))
    }

    @Test
    fun rule2_editExistingFood_loadsPer100gBasisAndNeverConvertsTwice() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())

        // Save initial food with 250 kcal, 10g protein, 5g fat per 100g
        val originalDraft = CustomFoodDraft(
            name = "Protein Bar",
            category = "Snacks",
            servingGrams = 100.0,
            enteredNutrients = mapOf(
                "energy_kcal" to 250.0,
                "protein_g" to 10.0,
                "fat_g" to 5.0
            )
        )
        val existingId = fakeCustom.saveCustomFood(originalDraft)

        // Verify stored in DB
        val storedNutrients = fakeCustom.getNutrientsDirect(existingId).associate { it.nutrientKey to it.amountPer100g }
        assertEquals(250.0, storedNutrients["energy_kcal"] ?: 0.0, 0.001)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle(mapOf("foodId" to existingId))
        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        val loadedState = viewModel.uiState.value
        assertEquals(ServingBasis.PER_100G, loadedState.servingBasis)
        assertEquals("100", loadedState.servingGramsText)
        assertEquals("250", loadedState.energyText)
        assertEquals("10", loadedState.proteinText)
        assertEquals("5", loadedState.fatText)

        // Attempting to change basis in edit mode is prevented
        viewModel.onServingBasisChange(ServingBasis.PER_SERVING)
        assertEquals(ServingBasis.PER_100G, viewModel.uiState.value.servingBasis)

        // Now save the edited food without modifying nutrients
        viewModel.onSave()
        ShadowLooper.idleMainLooper()

        val savedId = viewModel.uiState.value.saveSuccessFoodId
        assertEquals(existingId, savedId)

        // Verify that stored values were NEVER converted twice! (250 / 100 * 100 == 250)
        val updatedNutrients = fakeCustom.getNutrientsDirect(existingId).associate { it.nutrientKey to it.amountPer100g }
        assertEquals(250.0, updatedNutrients["energy_kcal"] ?: 0.0, 0.001)
        assertEquals(10.0, updatedNutrients["protein_g"] ?: 0.0, 0.001)
        assertEquals(5.0, updatedNutrients["fat_g"] ?: 0.0, 0.001)
    }

    @Test
    fun perServing_convertsNutrientsWithPer100gOnSave() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onNameChange("Special Cheese")
        viewModel.onServingBasisChange(ServingBasis.PER_SERVING)
        viewModel.onServingGramsChange("30") // 30g serving
        viewModel.onEnergyChange("120") // 120 kcal per 30g -> 400 kcal per 100g
        viewModel.onProteinChange("9") // 9g protein per 30g -> 30g per 100g

        viewModel.onSave()
        ShadowLooper.idleMainLooper()

        val savedId = viewModel.uiState.value.saveSuccessFoodId
        assertNotNull(savedId)

        val stored = fakeCustom.getNutrientsDirect(savedId!!).associate { it.nutrientKey to it.amountPer100g }
        // 120 / 30 * 100 = 400.0
        assertEquals(400.0, stored["energy_kcal"] ?: 0.0, 0.001)
        // 9 / 30 * 100 = 30.0
        assertEquals(30.0, stored["protein_g"] ?: 0.0, 0.001)
    }

    @Test
    fun flexibleNumberParsing_handlesCommaAndDot() {
        val state = CustomFoodFormUiState()
        assertEquals(12.5, state.parseFlexibleDouble("12.5") ?: 0.0, 0.001)
        assertEquals(12.5, state.parseFlexibleDouble("12,5") ?: 0.0, 0.001)
        assertEquals(100.0, state.parseFlexibleDouble("  100  ") ?: 0.0, 0.001)
        assertNull(state.parseFlexibleDouble(""))
        assertNull(state.parseFlexibleDouble("abc"))
    }

    @Test
    fun atwaterCalculation_calculatesAndWarnsOnMismatch() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onProteinChange("10")
        viewModel.onCarbsChange("20")
        viewModel.onFatChange("5")

        // 10*4 + 20*4 + 5*9 = 40 + 80 + 45 = 165
        assertEquals(165.0, viewModel.uiState.value.calculatedEnergyFromMacros ?: 0.0, 0.001)

        // Click calculate
        viewModel.calculateEnergyFromMacrosAction()
        assertEquals("165", viewModel.uiState.value.energyText)
        assertFalse(viewModel.uiState.value.hasEnergyMacroMismatchWarning)

        // If user manually changes energy to 300 kcal (>25% discrepancy with 165)
        viewModel.onEnergyChange("300")
        assertTrue(viewModel.uiState.value.hasEnergyMacroMismatchWarning)
    }

    @Test
    fun myFoodsViewModel_deleteFlowWithDiaryUsageCount() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDiary = FakeDiaryRepository()

        // Create custom food
        val foodId = fakeCustom.saveCustomFood(
            CustomFoodDraft(
                name = "Grandma's Pie",
                category = "Dessert",
                servingGrams = 100.0,
                enteredNutrients = mapOf("energy_kcal" to 350.0)
            )
        )

        // Log 3 diary entries using this food
        fakeDiary.insertEntry(DiaryEntryEntity(id = 1, date = 100L, meal = "LUNCH", foodId = foodId, foodName = "Grandma's Pie", grams = 100.0, servingLabel = "1 slice", servingAmount = 1.0))
        fakeDiary.insertEntry(DiaryEntryEntity(id = 2, date = 101L, meal = "DINNER", foodId = foodId, foodName = "Grandma's Pie", grams = 100.0, servingLabel = "1 slice", servingAmount = 1.0))
        fakeDiary.insertEntry(DiaryEntryEntity(id = 3, date = 102L, meal = "SNACK", foodId = foodId, foodName = "Grandma's Pie", grams = 50.0, servingLabel = "0.5 slice", servingAmount = 0.5))

        val viewModel = MyFoodsViewModel(fakeCustom, fakeDiary)
        // With WhileSubscribed(5000), collect state
        val job = launch { viewModel.uiState.collect {} }
        kotlinx.coroutines.yield()
        ShadowLooper.idleMainLooper()
        kotlinx.coroutines.yield()

        val state = viewModel.uiState.value
        assertEquals(1, state.foods.size)
        val foodItem = state.foods[0]
        assertEquals("Grandma's Pie", foodItem.name)
        assertEquals(350.0, foodItem.caloriesKcal, 0.001)

        // Click delete on foodItem
        viewModel.onDeleteClicked(foodItem)
        kotlinx.coroutines.yield()
        ShadowLooper.idleMainLooper()
        kotlinx.coroutines.yield()

        val dialogState = viewModel.uiState.value
        assertTrue(dialogState.showDeleteDialog)
        assertEquals(3, dialogState.diaryUsageCount)
        assertEquals(foodId, dialogState.foodToDelete?.id)

        // Confirm delete
        viewModel.confirmDelete()
        kotlinx.coroutines.yield()
        ShadowLooper.idleMainLooper()
        kotlinx.coroutines.yield()

        val afterDeleteState = viewModel.uiState.value
        assertEquals(0, afterDeleteState.foods.size)
        assertFalse(afterDeleteState.showDeleteDialog)
        assertNull(fakeCustom.getCustomFoodByIdDirect(foodId))
        job.cancel()
    }

    @Test
    fun newCustomFoodForm_starts_with_zero_portions() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        val state = viewModel.uiState.value
        assertEquals(0, state.portions.size)
        assertTrue(state.portions.isEmpty())
    }

    @Test
    fun editingCustomFood_with_no_portions_keeps_zero_portions() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()

        val draft = CustomFoodDraft(
            name = "No Portion Food",
            category = "Custom",
            servingGrams = 100.0,
            enteredNutrients = mapOf("energy_kcal" to 200.0),
            portions = emptyList()
        )
        val foodId = fakeCustom.saveCustomFood(draft)

        val handle = SavedStateHandle(mapOf("foodId" to foodId))
        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        val state = viewModel.uiState.value
        assertEquals(0, state.portions.size)
        assertTrue(state.portions.isEmpty())
    }

    @Test
    fun cloningFood_with_no_portions_gives_zero_portions() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()

        val sourceFood = FoodEntity(
            id = "SR:12345",
            description = "Oatmeal",
            category = "Breakfast",
            source = "USDA_SR_LEGACY"
        )
        fakeFoods.foodsMap["SR:12345"] = sourceFood
        fakeFoods.portionsMap["SR:12345"] = emptyList()

        val handle = SavedStateHandle(mapOf("sourceFoodId" to "SR:12345"))
        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        val state = viewModel.uiState.value
        assertEquals(0, state.portions.size)
        assertTrue(state.portions.isEmpty())
    }

    @Test
    fun cloningFood_sets_name_from_string_resource_with_real_application() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()

        val sourceFood = FoodEntity(
            id = "SR:9999",
            description = "Almond Butter",
            category = "Nuts & Seeds",
            source = "USDA_FOUNDATION"
        )
        fakeFoods.foodsMap["SR:9999"] = sourceFood

        val handle = SavedStateHandle(mapOf("sourceFoodId" to "SR:9999"))
        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        val state = viewModel.uiState.value
        assertEquals("Almond Butter (custom)", state.name)
    }

    @Test
    fun numeric_validation_protein_abc_shows_error_and_disables_save() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onNameChange("Valid Food")
        viewModel.onEnergyChange("200")
        assertTrue(viewModel.uiState.value.isSaveEnabled)

        // Type "abc" into protein
        viewModel.onProteinChange("abc")
        val state = viewModel.uiState.value
        assertTrue(state.hasInvalidProtein)
        assertTrue(state.hasAnyNumericFormatError)
        assertFalse(state.isSaveEnabled)

        // Clear to blank -> valid (not reported)
        viewModel.onProteinChange("")
        assertFalse(viewModel.uiState.value.hasInvalidProtein)
        assertFalse(viewModel.uiState.value.hasAnyNumericFormatError)
        assertTrue(viewModel.uiState.value.isSaveEnabled)
    }

    @Test
    fun numeric_validation_energy_infinity_shows_error_and_disables_save() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onNameChange("Valid Food")
        viewModel.onEnergyChange("Infinity")

        val state = viewModel.uiState.value
        assertTrue(state.hasInvalidEnergy)
        assertTrue(state.hasAnyNumericFormatError)
        assertFalse(state.isSaveEnabled)
    }

    @Test
    fun numeric_validation_portion_grams_nan_shows_error_and_disables_save() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onNameChange("Valid Food")
        viewModel.onEnergyChange("150")
        assertTrue(viewModel.uiState.value.isSaveEnabled)

        // Add portion with "NaN" grams
        viewModel.addPortion()
        val portionId = viewModel.uiState.value.portions.first().id
        viewModel.updatePortion(portionId, "1 piece", "NaN")

        val state = viewModel.uiState.value
        assertTrue(state.invalidPortionIds.contains(portionId))
        assertTrue(state.hasAnyNumericFormatError)
        assertFalse(state.isSaveEnabled)
    }

    @Test
    fun numeric_validation_micronutrient_1_2_3_shows_error_and_disables_save() {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeFoods = FakeFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()

        val viewModel = CustomFoodFormViewModel(handle, fakeCustom, fakeFoods, fakeDao, app)
        viewModel.onNameChange("Valid Food")
        viewModel.onEnergyChange("150")
        assertTrue(viewModel.uiState.value.isSaveEnabled)

        // Type "1.2.3" into vitamin_c_mg
        viewModel.onMicronutrientChange("vitamin_c_mg", "1.2.3")
        val state = viewModel.uiState.value
        assertTrue(state.invalidMicronutrientKeys.contains("vitamin_c_mg"))
        assertTrue(state.hasAnyNumericFormatError)
        assertFalse(state.isSaveEnabled)

        // Set to valid number
        viewModel.onMicronutrientChange("vitamin_c_mg", "12.5")
        val validState = viewModel.uiState.value
        assertFalse(validState.invalidMicronutrientKeys.contains("vitamin_c_mg"))
        assertFalse(validState.hasAnyNumericFormatError)
        assertTrue(validState.isSaveEnabled)
    }
}
