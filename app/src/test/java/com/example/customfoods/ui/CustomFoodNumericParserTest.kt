package com.example.customfoods.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ServingBasis
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodNumericParserTest {

    private lateinit var application: Application
    private lateinit var customFoodDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customRepo: DefaultCustomFoodsRepository
    private lateinit var routingRepo: RoutingFoodsRepository
    private lateinit var catalogNutrients: List<NutrientEntity>

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext<Context>() as Application
        customFoodDb = Room.inMemoryDatabaseBuilder(application, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        foodDb = Room.inMemoryDatabaseBuilder(application, FoodDatabase::class.java)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()

        catalogNutrients = DefaultReferenceValuesRepository(application).getNutrientCatalog()
            .mapIndexed { idx, item ->
                NutrientEntity(
                    key = item.key,
                    name = item.name,
                    unit = item.unit,
                    group = item.group,
                    displayOrder = idx + 1,
                    hasData = item.hasData
                )
            }
        runBlocking {
            foodDb.foodDao().insertNutrients(catalogNutrients)
        }

        customRepo = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
        routingRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(application, foodDb),
            customFoodsRepository = customRepo,
            foodDao = foodDb.foodDao()
        )
    }

    @After
    fun tearDown() {
        ShadowLooper.idleMainLooper()
        customFoodDb.close()
        foodDb.close()
    }

    private fun createVm(foodId: String? = null): CustomFoodFormViewModel {
        val args = if (foodId != null) mapOf("foodId" to foodId) else emptyMap()
        return CustomFoodFormViewModel(
            savedStateHandle = SavedStateHandle(args),
            customFoodsRepository = customRepo,
            foodsRepository = routingRepo,
            foodDao = foodDb.foodDao(),
            application = application
        )
    }

    @Test
    fun `Check C - parseFlexibleDouble contract, 400-zero overflow safety, and documented 1_000 comma behavior`() {
        val state = CustomFoodFormUiState()

        val expectedValid = listOf(
            "0" to 0.0,
            "0,5" to 0.5,
            ".5" to 0.5,
            "5." to 5.0,
            " 0.5 " to 0.5,
            "12.345" to 12.345,
            // Existing comma-as-decimal rule (documented, not changed in 10E.1)
            "1,000" to 1.0
        )
        expectedValid.forEach { (raw, expected) ->
            val parsed = state.parseFlexibleDouble(raw)
            assertNotNull("Expected valid parse for '$raw'", parsed)
            assertEquals("Mismatch for '$raw'", expected, parsed!!, 1e-12)
        }

        val huge400Zeros = "1" + "0".repeat(400)
        val expectedRejected = listOf(
            "NaN",
            "Infinity",
            "-Infinity",
            "1e3",
            "1d",
            "-1",
            "1.2.3",
            "",
            "   ",
            huge400Zeros
        )
        expectedRejected.forEach { raw ->
            assertNull("Expected null parse for '$raw'", state.parseFlexibleDouble(raw))
        }

        // Verify salt helper handles "1" + 400 zeros gracefully as InvalidNumber (no crash, no Infinity)
        val vm = createVm()
        ShadowLooper.idleMainLooper()
        vm.onNameChange("Salt Overflow Check")
        vm.onEnergyChange("100")
        vm.onSaltLabelChange("0.5")
        assertEquals("200", vm.uiState.value.micronutrientValues["sodium_mg"])

        vm.onSaltLabelChange(huge400Zeros)
        assertEquals(SaltLabelError.InvalidNumber, vm.uiState.value.saltLabelError)
        assertEquals("200", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.hasAnyNumericFormatError)
        assertFalse(vm.uiState.value.isSaveEnabled)
    }

    @Test
    fun `Check C - blank handling per field preserves existing optional and required rules`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()
        assertNull(vm.uiState.value.parseFlexibleDouble(""))
        assertNull(vm.uiState.value.parseFlexibleDouble("   "))

        vm.onNameChange("Blank Field Test Food")
        vm.onEnergyChange("150")
        assertTrue(vm.uiState.value.isSaveEnabled)

        // Optional macros: blank = no format error, omitted from draft, save stays enabled
        vm.onProteinChange("")
        vm.onCarbsChange("   ")
        vm.onFatChange("")
        with(vm.uiState.value) {
            assertFalse(hasInvalidProtein)
            assertFalse(hasInvalidCarbs)
            assertFalse(hasInvalidFat)
            assertFalse(hasAnyNumericFormatError)
            assertTrue(isSaveEnabled)
            val draft = buildDraft()
            assertFalse(draft.enteredNutrients.containsKey("protein_g"))
            assertFalse(draft.enteredNutrients.containsKey("carbs_g"))
            assertFalse(draft.enteredNutrients.containsKey("fat_g"))
        }

        // Optional micronutrients: blank = no format error, omitted from draft, save stays enabled
        vm.onMicronutrientChange("calcium_mg", "25")
        vm.onMicronutrientChange("calcium_mg", "")
        vm.onMicronutrientChange("iron_mg", "   ")
        with(vm.uiState.value) {
            assertTrue(invalidMicronutrientKeys.isEmpty())
            assertFalse(hasAnyNumericFormatError)
            assertTrue(isSaveEnabled)
            assertFalse(buildDraft().enteredNutrients.containsKey("calcium_mg"))
            assertFalse(buildDraft().enteredNutrients.containsKey("iron_mg"))
        }

        // Portion grams: blank = no numeric format error, but domain rule INVALID_PORTION blocks save
        vm.addPortion()
        val portionId = vm.uiState.value.portions.first().id
        vm.updatePortion(portionId, "1 piece", "")
        with(vm.uiState.value) {
            assertFalse(invalidPortionIds.contains(portionId))
            assertFalse(hasAnyNumericFormatError)
            assertEquals(0.0, buildDraft().portions.first().gramWeight, 0.0)
            assertTrue(validationResult.errors.contains(CustomFoodValidationError.INVALID_PORTION))
            assertFalse(isSaveEnabled)
        }
        vm.removePortion(portionId)
        assertTrue(vm.uiState.value.isSaveEnabled)

        // Per-serving grams: blank = no numeric format error, but domain rule INVALID_SERVING blocks save
        vm.onServingBasisChange(ServingBasis.PER_SERVING)
        vm.onServingGramsChange("")
        with(vm.uiState.value) {
            assertFalse(hasInvalidServingGrams)
            assertFalse(hasAnyNumericFormatError)
            assertEquals(0.0, buildDraft().servingGrams, 0.0)
            assertTrue(validationResult.errors.contains(CustomFoodValidationError.INVALID_SERVING))
            assertFalse(isSaveEnabled)
        }
        vm.onServingGramsChange("50")
        assertTrue(vm.uiState.value.isSaveEnabled)

        // Energy: blank = no numeric format error, but required MISSING_ENERGY blocks save
        vm.onEnergyChange("")
        with(vm.uiState.value) {
            assertFalse(hasInvalidEnergy)
            assertFalse(hasAnyNumericFormatError)
            assertTrue(validationResult.errors.contains(CustomFoodValidationError.MISSING_ENERGY))
            assertFalse(isSaveEnabled)
        }

        // Salt helper: blank leaves sodium untouched and has no error
        vm.onEnergyChange("150")
        vm.onMicronutrientChange("sodium_mg", "120")
        vm.onSaltLabelChange("")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("120", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)
    }

    @Test
    fun `Check C - energy, macros, serving grams, and portion grams validate shared parser rules across all valid and invalid tokens`() {
        val validPositive = listOf("0,5", ".5", "5.", " 0.5 ", "12.345", "1,000")
        val huge400Zeros = "1" + "0".repeat(400)
        val invalidTokens = listOf("NaN", "Infinity", "-Infinity", "1e3", "1d", "-1", "1.2.3", huge400Zeros)

        // 1. energyText (accepts "0" and all valid positive tokens, rejects all invalid tokens)
        run {
            val vm = createVm()
            ShadowLooper.idleMainLooper()
            vm.onNameChange("Energy Field Food")

            (listOf("0") + validPositive).forEach { token ->
                vm.onEnergyChange(token)
                assertFalse("Expected valid energy for '$token'", vm.uiState.value.hasInvalidEnergy)
                assertFalse(vm.uiState.value.hasAnyNumericFormatError)
                assertTrue("Expected save enabled for energy '$token'", vm.uiState.value.isSaveEnabled)
            }
            invalidTokens.forEach { token ->
                vm.onEnergyChange(token)
                assertTrue("Expected invalid energy for '$token'", vm.uiState.value.hasInvalidEnergy)
                assertTrue(vm.uiState.value.hasAnyNumericFormatError)
                assertFalse("Expected save blocked for energy '$token'", vm.uiState.value.isSaveEnabled)
            }
        }

        // 2. proteinText, carbsText, fatText
        val macroSetters: List<Pair<String, CustomFoodFormViewModel.(String) -> Unit>> = listOf(
            "protein" to CustomFoodFormViewModel::onProteinChange,
            "carbs" to CustomFoodFormViewModel::onCarbsChange,
            "fat" to CustomFoodFormViewModel::onFatChange
        )
        macroSetters.forEach { (label, setter) ->
            val vm = createVm()
            ShadowLooper.idleMainLooper()
            vm.onNameChange("Macro Food")
            vm.onEnergyChange("200")

            (listOf("0") + validPositive).forEach { token ->
                vm.setter(token)
                assertFalse("Expected valid $label for '$token'", vm.uiState.value.hasAnyNumericFormatError)
                assertTrue("Expected save enabled for $label '$token'", vm.uiState.value.isSaveEnabled)
            }
            invalidTokens.forEach { token ->
                vm.setter(token)
                assertTrue("Expected format error for $label '$token'", vm.uiState.value.hasAnyNumericFormatError)
                assertFalse("Expected save blocked for $label '$token'", vm.uiState.value.isSaveEnabled)
            }
            vm.setter("")
        }

        // 3. servingGramsText in PER_SERVING mode ("0" passes format parser, blocked by INVALID_SERVING > 0 rule)
        run {
            val vm = createVm()
            ShadowLooper.idleMainLooper()
            vm.onNameChange("Serving Basis Food")
            vm.onServingBasisChange(ServingBasis.PER_SERVING)
            vm.onEnergyChange("100")

            vm.onServingGramsChange("0")
            assertFalse(vm.uiState.value.hasInvalidServingGrams)
            assertFalse(vm.uiState.value.hasAnyNumericFormatError)
            assertTrue(vm.uiState.value.validationResult.errors.contains(CustomFoodValidationError.INVALID_SERVING))
            assertFalse(vm.uiState.value.isSaveEnabled)

            // Wait: with 100 kcal per serving and 0.5 g serving, energy/100g > 900; use energy = 2 kcal so positive small servings pass energy_max!
            vm.onEnergyChange("2")
            validPositive.forEach { token ->
                vm.onServingGramsChange(token)
                assertFalse("Expected valid servingGrams for '$token'", vm.uiState.value.hasInvalidServingGrams)
                assertFalse(vm.uiState.value.hasAnyNumericFormatError)
                assertTrue("Expected save enabled for servingGrams '$token'", vm.uiState.value.isSaveEnabled)
            }
            invalidTokens.forEach { token ->
                vm.onServingGramsChange(token)
                assertTrue("Expected invalid servingGrams for '$token'", vm.uiState.value.hasInvalidServingGrams)
                assertTrue(vm.uiState.value.hasAnyNumericFormatError)
                assertFalse("Expected save blocked for servingGrams '$token'", vm.uiState.value.isSaveEnabled)
            }
        }

        // 4. portions[0].gramsText ("0" passes format parser, blocked by INVALID_PORTION > 0 rule)
        run {
            val vm = createVm()
            ShadowLooper.idleMainLooper()
            vm.onNameChange("Portion Food")
            vm.onEnergyChange("150")
            vm.addPortion()
            val portionId = vm.uiState.value.portions.first().id

            vm.updatePortion(portionId, "1 cup", "0")
            assertFalse(vm.uiState.value.invalidPortionIds.contains(portionId))
            assertFalse(vm.uiState.value.hasAnyNumericFormatError)
            assertTrue(vm.uiState.value.validationResult.errors.contains(CustomFoodValidationError.INVALID_PORTION))
            assertFalse(vm.uiState.value.isSaveEnabled)

            validPositive.forEach { token ->
                vm.updatePortion(portionId, "1 cup", token)
                assertFalse("Expected valid portion grams for '$token'", vm.uiState.value.invalidPortionIds.contains(portionId))
                assertFalse(vm.uiState.value.hasAnyNumericFormatError)
                assertTrue("Expected save enabled for portion grams '$token'", vm.uiState.value.isSaveEnabled)
            }
            invalidTokens.forEach { token ->
                vm.updatePortion(portionId, "1 cup", token)
                assertTrue("Expected invalid portion grams for '$token'", vm.uiState.value.invalidPortionIds.contains(portionId))
                assertTrue(vm.uiState.value.hasAnyNumericFormatError)
                assertFalse("Expected save blocked for portion grams '$token'", vm.uiState.value.isSaveEnabled)
            }
        }
    }

    @Test
    fun `Check C - every micronutrient in the 96-nutrient catalog enforces shared parser rules`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()

        val loadedCatalog = vm.uiState.value.catalogNutrients
        assertEquals(96, loadedCatalog.size)

        val macroKeys = setOf("energy_kcal", "protein_g", "carbs_g", "fat_g")
        val microKeys = loadedCatalog.map { it.key }.filterNot { it in macroKeys }
        assertEquals(92, microKeys.size)

        vm.onNameChange("All Micros Food")
        vm.onEnergyChange("100")
        assertTrue(vm.uiState.value.isSaveEnabled)

        val validInputs = listOf("0", "0,5", ".5", "5.", " 0.5 ", "12.345", "1,000")
        val invalidInputs = listOf("NaN", "Infinity", "-Infinity", "1e3", "1d", "-1", "1.2.3", "1" + "0".repeat(400))

        microKeys.forEach { key ->
            validInputs.forEach { token ->
                vm.onMicronutrientChange(key, token)
                assertFalse("Expected valid format for $key='$token'", vm.uiState.value.invalidMicronutrientKeys.contains(key))
                assertFalse(vm.uiState.value.hasAnyNumericFormatError)
                assertTrue("Expected save enabled for $key='$token'", vm.uiState.value.isSaveEnabled)
            }
            invalidInputs.forEach { token ->
                vm.onMicronutrientChange(key, token)
                assertTrue("Expected invalid format for $key='$token'", vm.uiState.value.invalidMicronutrientKeys.contains(key))
                assertTrue(vm.uiState.value.hasAnyNumericFormatError)
                assertFalse("Expected save blocked for $key='$token'", vm.uiState.value.isSaveEnabled)
            }
            // Clear back to blank before moving to the next nutrient
            vm.onMicronutrientChange(key, "")
            assertFalse(vm.uiState.value.invalidMicronutrientKeys.contains(key))
            assertFalse(vm.uiState.value.hasAnyNumericFormatError)
            assertTrue(vm.uiState.value.isSaveEnabled)
        }
    }

    @Test
    fun `Check C - edit mode reload from real CustomFoodDatabase parses all populated fields with save enabled`() {
        val foodSaveResult = runBlocking {
            customRepo.saveCustomFoodWithResult(
                CustomFoodDraft(
                    name = "Homemade Mineral Loaf",
                    category = "Grains",
                    note = "Real DB edit-mode test",
                    servingBasis = ServingBasis.PER_100G,
                    servingGrams = 100.0,
                    enteredNutrients = mapOf(
                        "energy_kcal" to 245.5,
                        "protein_g" to 12.25,
                        "carbs_g" to 30.0,
                        "fat_g" to 8.125,
                        "fiber_g" to 4.5,
                        "sodium_mg" to 320.0,
                        "calcium_mg" to 120.0,
                        "iron_mg" to 2.4,
                        "vitamin_c_mg" to 15.75
                    ),
                    exactPer100gNutrients = mapOf(
                        "energy_kcal" to 245.5,
                        "protein_g" to 12.25,
                        "carbs_g" to 30.0,
                        "fat_g" to 8.125,
                        "fiber_g" to 4.5,
                        "sodium_mg" to 320.0,
                        "calcium_mg" to 120.0,
                        "iron_mg" to 2.4,
                        "vitamin_c_mg" to 15.75
                    ),
                    portions = listOf(
                        CustomPortionInput("1 slice", 35.5),
                        CustomPortionInput("1 loaf", 284.0)
                    )
                )
            )
        }
        assertTrue(foodSaveResult is SaveCustomFoodResult.Success)
        val foodId = (foodSaveResult as SaveCustomFoodResult.Success).foodId

        val foodVm = createVm(foodId = foodId)
        ShadowLooper.idleMainLooper()

        with(foodVm.uiState.value) {
            assertTrue(isEditMode)
            assertFalse(hasAnyNumericFormatError)
            assertTrue(isSaveEnabled)
            assertNotNull(parseFlexibleDouble(energyText))
            assertNotNull(parseFlexibleDouble(proteinText))
            assertNotNull(parseFlexibleDouble(carbsText))
            assertNotNull(parseFlexibleDouble(fatText))
            assertEquals(2, portions.size)
            portions.forEach { assertNotNull(parseFlexibleDouble(it.gramsText)) }
            assertEquals(5, micronutrientValues.size)
            micronutrientValues.values.forEach { assertNotNull(parseFlexibleDouble(it)) }
        }

        // Also test a supplement saved with PER_SERVING and fractional serving weight
        val suppSaveResult = runBlocking {
            customRepo.saveCustomFoodWithResult(
                CustomFoodDraft(
                    name = "Magnesium Glycinate Capsule",
                    isSupplement = true,
                    supplementForm = "capsule",
                    servingBasis = ServingBasis.PER_SERVING,
                    servingGrams = 1.25,
                    enteredNutrients = mapOf(
                        "energy_kcal" to 0.0,
                        "magnesium_mg" to 200.0
                    )
                )
            )
        }
        assertTrue(suppSaveResult is SaveCustomFoodResult.Success)
        val suppId = (suppSaveResult as SaveCustomFoodResult.Success).foodId

        val suppVm = createVm(foodId = suppId)
        ShadowLooper.idleMainLooper()

        with(suppVm.uiState.value) {
            assertTrue(isEditMode)
            assertTrue(isSupplement)
            assertEquals(ServingBasis.PER_SERVING, servingBasis)
            assertEquals("1.25", servingGramsText)
            assertFalse(hasAnyNumericFormatError)
            assertTrue(isSaveEnabled)
            assertNotNull(parseFlexibleDouble(servingGramsText))
            assertNotNull(parseFlexibleDouble(energyText))
            assertEquals("200", micronutrientValues["magnesium_mg"])
        }
    }
}
