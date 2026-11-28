package com.example.customfoods.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodSaltHelperTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var customFoodDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customRepo: DefaultCustomFoodsRepository
    private lateinit var routingRepo: RoutingFoodsRepository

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
        runBlocking {
            foodDb.foodDao().insertNutrients(
                listOf(
                    NutrientEntity("energy_kcal", "Calories", "kcal", "General", 1, hasData = true),
                    NutrientEntity("protein_g", "Protein", "g", "Protein", 2, hasData = true),
                    NutrientEntity("carbs_g", "Carbohydrates", "g", "Carbohydrates", 3, hasData = true),
                    NutrientEntity("fat_g", "Total Fat", "g", "Lipids", 4, hasData = true),
                    NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 8, hasData = true)
                )
            )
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
    fun `Check D - salt helper fills sodium live, survives re-entrancy, clears on sodium edit, persists only sodium_mg, and reopens empty`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()

        vm.onNameChange("Salted Olive Bread")
        vm.onEnergyChange("250")

        // Empty helper leaves sodium untouched
        vm.onSaltLabelChange("")
        assertNull(vm.uiState.value.micronutrientValues["sodium_mg"])
        assertNull(vm.uiState.value.saltLabelError)

        // Typing salt 0.265 sets sodium_mg to "106", keeps saltLabelText "0.265" (re-entrancy), and passes validation
        vm.onSaltLabelChange("0.265")
        val stateAfterSalt = vm.uiState.value
        assertEquals("0.265", stateAfterSalt.saltLabelText)
        assertNull(stateAfterSalt.saltLabelError)
        assertEquals("106", stateAfterSalt.micronutrientValues["sodium_mg"])
        assertTrue(stateAfterSalt.isValidNonNegativeFinite("106"))
        assertTrue(stateAfterSalt.isSaveEnabled)

        // Editing sodium afterwards clears the helper
        vm.onMicronutrientChange("sodium_mg", "200")
        assertEquals("", vm.uiState.value.saltLabelText)
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("200", vm.uiState.value.micronutrientValues["sodium_mg"])

        // Re-fill via salt 0.265 and save
        vm.onSaltLabelChange("0.265")
        assertEquals("106", vm.uiState.value.micronutrientValues["sodium_mg"])
        vm.onSave()
        ShadowLooper.idleMainLooper()

        val savedId = vm.uiState.value.saveSuccessFoodId
        assertTrue(!savedId.isNullOrBlank())

        // Stored DB rows contain sodium_mg = 106.0 and NO salt nutrient key
        val storedNutrients = runBlocking { customRepo.getNutrientsDirect(savedId!!) }
        assertEquals(106.0, storedNutrients.first { it.nutrientKey == "sodium_mg" }.amountPer100g, 0.0)
        assertTrue(storedNutrients.none { it.nutrientKey.contains("salt", ignoreCase = true) })

        // Reopening in edit mode shows sodium 106 and empty helper
        val reopenVm = createVm(foodId = savedId)
        ShadowLooper.idleMainLooper()
        assertEquals("106", reopenVm.uiState.value.micronutrientValues["sodium_mg"])
        assertEquals("", reopenVm.uiState.value.saltLabelText)
        assertNull(reopenVm.uiState.value.saltLabelError)
    }

    @Test
    fun `Check D - salt parser handles all 10 required inputs plus negative and valid-then-invalid state cleanly`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()

        val invalidTokens = listOf("NaN", "Infinity", "1e3", "1d")
        invalidTokens.forEach { token ->
            vm.onSaltLabelChange(token)
            assertEquals(
                "Expected InvalidNumber for '$token'",
                SaltLabelError.InvalidNumber,
                vm.uiState.value.saltLabelError
            )
            assertNull("Sodium must stay untouched on invalid '$token'", vm.uiState.value.micronutrientValues["sodium_mg"])
        }

        vm.onSaltLabelChange("-1")
        assertEquals(SaltLabelError.NegativeValue, vm.uiState.value.saltLabelError)
        assertNull(vm.uiState.value.micronutrientValues["sodium_mg"])

        // Valid comma/leading-dot/trailing-dot/whitespace inputs
        val validCases = listOf(
            "0,5" to "200",
            ".5" to "200",
            "5." to "2000",
            " 0.5 " to "200",
            "0" to "0"
        )
        validCases.forEach { (input, expectedSodium) ->
            vm.onSaltLabelChange(input)
            assertNull("Expected no error for '$input'", vm.uiState.value.saltLabelError)
            assertEquals(input, vm.uiState.value.saltLabelText)
            assertEquals(expectedSodium, vm.uiState.value.micronutrientValues["sodium_mg"])
            assertTrue(vm.uiState.value.isValidNonNegativeFinite(expectedSodium))
        }

        // Empty clears error without altering previously computed sodium ("0")
        vm.onSaltLabelChange("0.265")
        assertEquals("106", vm.uiState.value.micronutrientValues["sodium_mg"])
        vm.onSaltLabelChange("")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("106", vm.uiState.value.micronutrientValues["sodium_mg"])

        // Valid-then-invalid: keeps last valid sodium "106", disables save cleanly until fixed or cleared
        vm.onNameChange("Salted Snack")
        vm.onEnergyChange("150")
        vm.onSaltLabelChange("0.265")
        assertTrue(vm.uiState.value.isSaveEnabled)
        vm.onSaltLabelChange("0.265x")
        assertEquals(SaltLabelError.InvalidNumber, vm.uiState.value.saltLabelError)
        assertEquals("106", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.hasAnyNumericFormatError)
        assertFalse(vm.uiState.value.isSaveEnabled)
    }

    @Test
    fun `Check A - basis-aware salt cap enforces 100g per-100g and serving grams per-serving, keeps sodium and blocks save`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()
        vm.onNameChange("Salted Snack")
        vm.onEnergyChange("200")

        // 1. Per-100g basis: limit is 100 g
        assertEquals(100.0, vm.uiState.value.maxSaltLabelGrams ?: -1.0, 0.0)

        vm.onSaltLabelChange("0")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("0", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("100")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("40000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("100.01")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("40000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.hasAnyNumericFormatError)
        assertFalse(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("99999999999")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("40000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertFalse(vm.uiState.value.isSaveEnabled)

        // Fixing back within limit clears error and updates sodium
        vm.onSaltLabelChange("0.5")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("200", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        // Trigger TooLarge again, then clear to blank -> error clears, last valid sodium remains
        vm.onSaltLabelChange("100.01")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertFalse(vm.uiState.value.isSaveEnabled)
        vm.onSaltLabelChange("")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("200", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        // 2. Per-serving basis: limit is serving grams (test both < 100 g and > 100 g)
        vm.onServingBasisChange(com.example.customfoods.domain.ServingBasis.PER_SERVING)
        vm.onServingGramsChange("40")
        assertEquals(40.0, vm.uiState.value.maxSaltLabelGrams ?: -1.0, 0.0)

        vm.onSaltLabelChange("0")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("0", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("40")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("16000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("40.01")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("16000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.hasAnyNumericFormatError)
        assertFalse(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("99999999999")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("16000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertFalse(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("16000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        // Serving grams > 100 g (250 g) lifts the cap to 250 g
        vm.onServingGramsChange("250")
        assertEquals(250.0, vm.uiState.value.maxSaltLabelGrams ?: -1.0, 0.0)
        vm.onSaltLabelChange("250")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("100000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertTrue(vm.uiState.value.isSaveEnabled)

        vm.onSaltLabelChange("250.01")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("100000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertFalse(vm.uiState.value.isSaveEnabled)

        // Lowering serving grams while a previously valid salt value is entered re-evaluates cap
        vm.onSaltLabelChange("150")
        assertNull(vm.uiState.value.saltLabelError)
        assertEquals("60000", vm.uiState.value.micronutrientValues["sodium_mg"])
        vm.onServingGramsChange("100")
        assertEquals(SaltLabelError.TooLarge, vm.uiState.value.saltLabelError)
        assertEquals("60000", vm.uiState.value.micronutrientValues["sodium_mg"])
        assertFalse(vm.uiState.value.isSaveEnabled)
    }

    @Test
    fun `Supplement mode hides Salt from label helper field completely`() {
        val vm = createVm()
        ShadowLooper.idleMainLooper()
        vm.onIsSupplementChanged(true)
        vm.toggleCategoryExpanded("Minerals")

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                CustomFoodScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onFoodSaved = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("custom_food_list").performScrollToNode(hasTestTag("custom_nutrient_sodium_mg"))
        composeRule.onNodeWithTag("custom_nutrient_sodium_mg").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasTestTag("custom_food_salt_label_input")).fetchSemanticsNodes().size)
    }

    @Test
    fun `Check B 1_0x Light - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_0x Dark - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 1.0f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 1_3x Light - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 1.3f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_3x Dark - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 1.3f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 2_0x Light - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 2.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 2_0x Dark - CustomFoodScreen salt helper at rest and error render unclipped at 320dp`() {
        verifyHelperLayoutAt(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyHelperLayoutAt(fontScale: Float, themeMode: ThemeMode) {
        val vm = createVm()
        ShadowLooper.idleMainLooper()
        vm.toggleCategoryExpanded("Minerals")

        var maxWidthPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp).fillMaxHeight()) {
                        CustomFoodScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            onFoodSaved = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // State 1: Helper at rest (empty salt input)
        assertSaltHelperContainerUnclipped(fontScale, themeMode, maxWidthPx, expectedTextSubstring = "Fills Sodium automatically; only Sodium is saved")

        // State 2: TooLarge error state (> 100 g per 100 g)
        composeRule.runOnIdle {
            vm.onSaltLabelChange("100.01")
        }
        composeRule.waitForIdle()
        assertSaltHelperContainerUnclipped(fontScale, themeMode, maxWidthPx, expectedTextSubstring = "Salt amount cannot exceed 100 g")
    }

    private fun assertSaltHelperContainerUnclipped(
        fontScale: Float,
        themeMode: ThemeMode,
        maxWidthPx: Float,
        expectedTextSubstring: String
    ) {
        composeRule.onNodeWithTag("custom_food_list").performScrollToNode(hasTestTag("custom_food_salt_label_container"))
        val containerNode = composeRule.onNodeWithTag("custom_food_salt_label_container")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val rect = containerNode.boundsInRoot
        assertTrue(rect.left >= 0f && rect.right <= maxWidthPx + 1f)

        composeRule.onNodeWithTag("custom_food_salt_label_input").performScrollTo().assertIsDisplayed()

        val textNodes = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("custom_food_salt_label_container")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue(textNodes.isNotEmpty())
        val combinedText = textNodes.flatMap { it.config[SemanticsProperties.Text] }.joinToString(" ") { it.text }
        assertTrue("Expected '$expectedTextSubstring' in '$combinedText'", combinedText.contains(expectedTextSubstring))
        textNodes.forEach { semanticsNode ->
            val layouts = mutableListOf<TextLayoutResult>()
            semanticsNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.forEach { layout ->
                assertFalse("Height overflow at $fontScale ($themeMode): ${layout.layoutInput.text}", layout.didOverflowHeight)
                for (i in 0 until layout.lineCount) {
                    assertFalse("Ellipsized line $i at $fontScale: ${layout.layoutInput.text}", layout.isLineEllipsized(i))
                    assertTrue(
                        "Line $i width overflow at $fontScale: ${layout.layoutInput.text}",
                        (layout.getLineRight(i) - layout.getLineLeft(i)) <= layout.size.width + 1f
                    )
                }
                if (layout.lineCount == 1) {
                    assertTrue(
                        "Single-line intrinsic overflow at $fontScale ($themeMode): ${layout.layoutInput.text}",
                        layout.multiParagraph.maxIntrinsicWidth <= layout.size.width + 1f
                    )
                }
                if (layout.layoutInput.constraints.hasFixedWidth) {
                    assertFalse("Visual overflow at $fontScale: ${layout.layoutInput.text}", layout.hasVisualOverflow)
                    assertFalse("Width overflow at $fontScale: ${layout.layoutInput.text}", layout.didOverflowWidth)
                }
            }
        }
    }
}
