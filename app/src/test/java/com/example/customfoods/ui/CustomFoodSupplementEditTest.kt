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
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.customfoods.domain.DEFAULT_CATEGORY_SUPPLEMENT
import com.example.customfoods.domain.PORTION_LABEL_ONE_SERVING
import com.example.customfoods.domain.ServingBasis
import com.example.customfoods.domain.per100g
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
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.UUID
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodSupplementEditTest {

    private class TestCustomFoodsRepository : CustomFoodsRepository {
        val foods = mutableMapOf<String, CustomFoodEntity>()
        val foodsFlow = MutableStateFlow<List<CustomFoodEntity>>(emptyList())
        val nutrients = mutableMapOf<String, MutableList<CustomFoodNutrientEntity>>()
        val portions = mutableMapOf<String, MutableList<CustomFoodPortionEntity>>()

        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = foodsFlow

        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> {
            return flowOf(foods.values.filter { it.name.contains(query, ignoreCase = true) })
        }

        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> = flowOf(foods[id])

        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? = foods[id]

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
            portions.remove(id)
            nutrients.remove(id)
        }
    }

    private class TestFoodsRepository : FoodsRepository {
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

    private class TestFoodDao : FoodDao {
        val catalog = listOf(
            NutrientEntity(key = "energy_kcal", name = "Energy", unit = "kcal", group = "General", displayOrder = 1, hasData = true),
            NutrientEntity(key = "protein_g", name = "Protein", unit = "g", group = "General", displayOrder = 2, hasData = true),
            NutrientEntity(key = "carbs_g", name = "Carbohydrates", unit = "g", group = "General", displayOrder = 3, hasData = true),
            NutrientEntity(key = "fat_g", name = "Fat", unit = "g", group = "General", displayOrder = 4, hasData = true),
            NutrientEntity(key = "magnesium_mg", name = "Magnesium", unit = "mg", group = "Minerals", displayOrder = 5, hasData = true),
            NutrientEntity(key = "iron_mg", name = "Iron", unit = "mg", group = "Minerals", displayOrder = 6, hasData = true),
            NutrientEntity(key = "vitamin_c_mg", name = "Vitamin C", unit = "mg", group = "Vitamins", displayOrder = 7, hasData = true)
        )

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

    private lateinit var app: Application
    private lateinit var fakeCustom: TestCustomFoodsRepository
    private lateinit var fakeFoods: TestFoodsRepository
    private lateinit var fakeDao: TestFoodDao

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        fakeCustom = TestCustomFoodsRepository()
        fakeFoods = TestFoodsRepository()
        fakeDao = TestFoodDao()
    }

    @Test
    fun test_a_create_supplement_through_form() {
        // a. Create a supplement through the form with serving 1.2 g and 100 mg magnesium, save;
        // assert stored 8333.33 mg/100 g and one portion "1 serving" = 1.2 g.
        val vm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        vm.onNameChange("Magnesium Glycinate 500mg")
        vm.onIsSupplementChanged(true)
        vm.onServingGramsChange("1.2")
        vm.onMicronutrientChange("magnesium_mg", "100")
        vm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = vm.uiState.value.saveSuccessFoodId
        assertNotNull("Save should succeed and return foodId", foodId)

        // Verify stored portions: exactly one "1 serving" = 1.2 g
        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals("Must have exactly 1 portion", 1, portions.size)
        assertEquals("1 serving", portions[0].label)
        assertEquals(1.2, portions[0].gramWeight, 1e-4)

        // Verify stored nutrients: 100 / 1.2 * 100 = 8333.33 mg/100g
        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        assertEquals(8333.33, nutrients["magnesium_mg"] ?: 0.0, 0.01)
    }

    @Test
    fun test_b_open_for_edit_change_only_name() {
        // b. Open it for edit via ViewModel, change ONLY the name, save;
        // assert magnesium is still 8333.33 mg/100 g (tolerance 0.01) and portion is still 1.2 g.
        val createVm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()
        createVm.onNameChange("Magnesium Glycinate")
        createVm.onIsSupplementChanged(true)
        createVm.onServingGramsChange("1.2")
        createVm.onMicronutrientChange("magnesium_mg", "100")
        createVm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = createVm.uiState.value.saveSuccessFoodId!!

        // Open in edit mode via ViewModel
        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        // Assert loaded state shows converted per-serving amount for magnesium (100) and basis PER_SERVING
        val loadedState = editVm.uiState.value
        assertTrue("Must be in edit mode", loadedState.isEditMode)
        assertTrue("Must be a supplement", loadedState.isSupplement)
        assertEquals(ServingBasis.PER_SERVING, loadedState.servingBasis)
        assertEquals("1.2", loadedState.servingGramsText)
        assertEquals("100", loadedState.micronutrientValues["magnesium_mg"])

        // Change ONLY the name
        editVm.onNameChange("Magnesium Glycinate Updated")
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        // Assert magnesium is still 8333.33 mg/100 g and portion is still 1.2 g
        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        assertEquals(8333.33, nutrients["magnesium_mg"] ?: 0.0, 0.01)

        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals("Must still have exactly 1 portion", 1, portions.size)
        assertEquals("1 serving", portions[0].label)
        assertEquals(1.2, portions[0].gramWeight, 1e-4)
    }

    @Test
    fun test_c_open_for_edit_change_serving_to_1_5g_keep_field_at_100mg() {
        // c. Open it for edit, change serving to 1.5 g, keep field at 100 mg, save;
        // assert 6666.67 mg/100 g and one portion at 1.5 g.
        val createVm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()
        createVm.onNameChange("Magnesium Test")
        createVm.onIsSupplementChanged(true)
        createVm.onServingGramsChange("1.2")
        createVm.onMicronutrientChange("magnesium_mg", "100")
        createVm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = createVm.uiState.value.saveSuccessFoodId!!

        // Open in edit mode via ViewModel
        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        // Change serving from 1.2 g to 1.5 g, keeping magnesium at 100 mg
        editVm.onServingGramsChange("1.5")
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        // 100 / 1.5 * 100 = 6666.67 mg/100g
        assertEquals(6666.67, nutrients["magnesium_mg"] ?: 0.0, 0.01)

        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals("Must have exactly 1 portion", 1, portions.size)
        assertEquals("1 serving", portions[0].label)
        assertEquals(1.5, portions[0].gramWeight, 1e-4)
    }

    @Test
    fun test_d_supplement_with_no_1_serving_portion() {
        // d. Supplement with no "1 serving" portion: edit, change name, save;
        // nutrients unchanged, no portion created.
        val foodId = "CUSTOM:supp-no-portion"
        fakeCustom.foods[foodId] = CustomFoodEntity(
            id = foodId,
            name = "Bulk Supplement Powder",
            category = "Supplement",
            isSupplement = true,
            supplementForm = "powder"
        )
        fakeCustom.portions[foodId] = mutableListOf(
            CustomFoodPortionEntity(id = 1L, foodId = foodId, label = "1 scoop", gramWeight = 5.0, sortOrder = 0)
        )
        fakeCustom.nutrients[foodId] = mutableListOf(
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "magnesium_mg", amountPer100g = 4000.0)
        )

        // Open in edit mode via ViewModel
        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        val state = editVm.uiState.value
        // Because no "1 serving" portion exists, basis must be PER_100G with serving 100
        assertEquals(ServingBasis.PER_100G, state.servingBasis)
        assertEquals("100", state.servingGramsText)
        assertEquals("4000", state.micronutrientValues["magnesium_mg"])

        // Edit name and save
        editVm.onNameChange("Bulk Supplement Powder Renamed")
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        // Assert nutrients unchanged
        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        assertEquals(4000.0, nutrients["magnesium_mg"] ?: 0.0, 1e-4)

        // Assert portions unchanged (only "1 scoop", NO "1 serving" created)
        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals("Must still have only 1 portion", 1, portions.size)
        assertEquals("1 scoop", portions[0].label)
        assertEquals(5.0, portions[0].gramWeight, 1e-4)
    }

    @Test
    fun test_e_non_supplement_food_edit_and_save_unchanged() {
        // e. Non-supplement food: edit and save unchanged; all values kept (regression test).
        val foodId = "CUSTOM:oatmeal"
        fakeCustom.foods[foodId] = CustomFoodEntity(
            id = foodId,
            name = "Rolled Oats",
            category = "Custom",
            isSupplement = false
        )
        fakeCustom.portions[foodId] = mutableListOf(
            CustomFoodPortionEntity(id = 1L, foodId = foodId, label = "1 cup", gramWeight = 81.0, sortOrder = 0)
        )
        fakeCustom.nutrients[foodId] = mutableListOf(
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "energy_kcal", amountPer100g = 389.0),
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "protein_g", amountPer100g = 16.9),
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "carbs_g", amountPer100g = 66.3),
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "fat_g", amountPer100g = 6.9),
            CustomFoodNutrientEntity(foodId = foodId, nutrientKey = "iron_mg", amountPer100g = 2.0)
        )

        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        // Save immediately without making any edits
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        assertEquals(389.0, nutrients["energy_kcal"] ?: 0.0, 1e-4)
        assertEquals(16.9, nutrients["protein_g"] ?: 0.0, 1e-4)
        assertEquals(66.3, nutrients["carbs_g"] ?: 0.0, 1e-4)
        assertEquals(6.9, nutrients["fat_g"] ?: 0.0, 1e-4)
        assertEquals(2.0, nutrients["iron_mg"] ?: 0.0, 1e-4)

        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals(1, portions.size)
        assertEquals("1 cup", portions[0].label)
        assertEquals(81.0, portions[0].gramWeight, 1e-4)
    }

    @Test
    fun test_f_energy_macros_micronutrients_round_trip_through_edit_without_change() {
        // f. Energy, protein, carbs, fat, and micronutrient all round-trip through edit without change.
        val createVm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()
        createVm.onNameChange("Complete Supplement")
        createVm.onIsSupplementChanged(true)
        createVm.onServingGramsChange("5.0")
        createVm.onEnergyChange("15")
        createVm.onProteinChange("1.0")
        createVm.onCarbsChange("2.5")
        createVm.onFatChange("0.2")
        createVm.onMicronutrientChange("magnesium_mg", "150")
        createVm.onMicronutrientChange("vitamin_c_mg", "60")
        createVm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = createVm.uiState.value.saveSuccessFoodId!!
        val origNutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()

        // Open in edit mode via ViewModel
        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        // Change only note, keep all nutrients untouched
        editVm.onNoteChange("New note added")
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        val updatedNutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        assertEquals(origNutrients["energy_kcal"], updatedNutrients["energy_kcal"])
        assertEquals(origNutrients["protein_g"], updatedNutrients["protein_g"])
        assertEquals(origNutrients["carbs_g"], updatedNutrients["carbs_g"])
        assertEquals(origNutrients["fat_g"], updatedNutrients["fat_g"])
        assertEquals(origNutrients["magnesium_mg"], updatedNutrients["magnesium_mg"])
        assertEquals(origNutrients["vitamin_c_mg"], updatedNutrients["vitamin_c_mg"])
    }

    @Test
    fun test_g_repeating_decimal_round_trip_three_times_in_a_row() {
        // g. Repeating-decimal round trip: create a supplement with serving 1.2 g and 100 mg magnesium;
        // open for edit and save (changing nothing) three times in a row;
        // after each save assert the stored per-100 g value equals the original within 1e-9 and the portion stays 1.2 g.
        val createVm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()
        createVm.onNameChange("Magnesium 100mg")
        createVm.onIsSupplementChanged(true)
        createVm.onServingGramsChange("1.2")
        createVm.onMicronutrientChange("magnesium_mg", "100")
        createVm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = createVm.uiState.value.saveSuccessFoodId!!
        val originalStoredValue = fakeCustom.nutrients[foodId]!!.first { it.nutrientKey == "magnesium_mg" }.amountPer100g
        assertEquals("Original stored must be 8333.333333333334", 8333.333333333334, originalStoredValue, 1e-9)

        // Save 3 times in a row through ViewModel without changing anything
        for (i in 1..3) {
            val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
            ShadowLooper.idleMainLooper()

            editVm.onSave()
            ShadowLooper.idleMainLooper()

            val currentStoredValue = fakeCustom.nutrients[foodId]!!.first { it.nutrientKey == "magnesium_mg" }.amountPer100g
            assertEquals(
                "Pass $i: stored per-100g value must equal original within 1e-9",
                originalStoredValue,
                currentStoredValue,
                1e-9
            )

            val portions = fakeCustom.portions[foodId] ?: emptyList()
            assertEquals("Pass $i: must have exactly 1 portion", 1, portions.size)
            assertEquals("1 serving", portions[0].label)
            assertEquals(1.2, portions[0].gramWeight, 1e-9)
        }
    }

    @Test
    fun test_h_typed_value_change_magnesium_to_200mg() {
        // h. Typed value: open that supplement for edit, change magnesium to 200 mg with the serving still 1.2 g, save;
        // assert 16666.67 mg/100 g (tolerance 0.01) and the portion still 1.2 g.
        val createVm = CustomFoodFormViewModel(SavedStateHandle(), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()
        createVm.onNameChange("Magnesium 100mg")
        createVm.onIsSupplementChanged(true)
        createVm.onServingGramsChange("1.2")
        createVm.onMicronutrientChange("magnesium_mg", "100")
        createVm.onSave()
        ShadowLooper.idleMainLooper()

        val foodId = createVm.uiState.value.saveSuccessFoodId!!

        val editVm = CustomFoodFormViewModel(SavedStateHandle(mapOf("foodId" to foodId)), fakeCustom, fakeFoods, fakeDao, app)
        ShadowLooper.idleMainLooper()

        // Edit magnesium to 200 mg, serving remains 1.2 g
        editVm.onMicronutrientChange("magnesium_mg", "200")
        editVm.onSave()
        ShadowLooper.idleMainLooper()

        val nutrients = fakeCustom.nutrients[foodId]?.associate { it.nutrientKey to it.amountPer100g } ?: emptyMap()
        // 200 / 1.2 * 100 = 16666.6666... -> 16666.67
        assertEquals(16666.67, nutrients["magnesium_mg"] ?: 0.0, 0.01)

        val portions = fakeCustom.portions[foodId] ?: emptyList()
        assertEquals("Must have exactly 1 portion", 1, portions.size)
        assertEquals("1 serving", portions[0].label)
        assertEquals(1.2, portions[0].gramWeight, 1e-4)
    }
}
