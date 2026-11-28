package com.example.customfoods.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.RoutingFoodsRepository
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class CustomFoodBarcodeFormTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var customFoodDb: CustomFoodDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customRepo: DefaultCustomFoodsRepository
    private lateinit var routingRepo: RoutingFoodsRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext<Context>() as Application
        viewModelStore = ViewModelStore()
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
        customRepo = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
        routingRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(application, foodDb),
            customFoodsRepository = customRepo,
            foodDao = foodDb.foodDao()
        )
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        ShadowLooper.idleMainLooper()
        customFoodDb.close()
        foodDb.close()
    }

    private fun createViewModel(
        key: String = "default",
        foodId: String? = null,
        barcode: String? = null
    ): CustomFoodFormViewModel {
        val args = mutableMapOf<String, Any?>()
        if (foodId != null) args["foodId"] = foodId
        if (barcode != null) args["barcode"] = barcode
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CustomFoodFormViewModel(
                    savedStateHandle = SavedStateHandle(args),
                    customFoodsRepository = customRepo,
                    foodsRepository = routingRepo,
                    foodDao = foodDb.foodDao(),
                    application = application
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[key, CustomFoodFormViewModel::class.java]
    }

    private fun scrollToTag(tag: String) {
        composeRule.onNodeWithTag("custom_food_list").performScrollToNode(hasTestTag(tag))
        composeRule.onNodeWithTag(tag).performScrollTo()
    }

    @Test
    fun `scan-to-fill from custom food form returns barcode and keeps every other typed field unchanged`() {
        val viewModel = createViewModel("scan_fill")

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                CustomFoodScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    onFoodSaved = {},
                    onScanBarcodeClick = {
                        // Simulates scanner returning raw 12-digit UPC-A back to form
                        viewModel.onBarcodeScanned("036000291452")
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // User types all form fields before tapping Scan
        scrollToTag("custom_food_name_input")
        composeRule.onNodeWithTag("custom_food_name_input").performTextInput("Greek Yogurt")
        scrollToTag("custom_food_category_input")
        composeRule.onNodeWithTag("custom_food_category_input").performTextClearance()
        composeRule.onNodeWithTag("custom_food_category_input").performTextInput("Dairy")
        scrollToTag("custom_food_note_input")
        composeRule.onNodeWithTag("custom_food_note_input").performTextInput("Plain high protein")

        scrollToTag("custom_food_energy_input")
        composeRule.onNodeWithTag("custom_food_energy_input").performTextInput("120")
        scrollToTag("custom_food_protein_input")
        composeRule.onNodeWithTag("custom_food_protein_input").performTextInput("15")
        scrollToTag("custom_food_carbs_input")
        composeRule.onNodeWithTag("custom_food_carbs_input").performTextInput("6")
        scrollToTag("custom_food_fat_input")
        composeRule.onNodeWithTag("custom_food_fat_input").performTextInput("3")

        composeRule.runOnIdle { viewModel.addPortion() }
        composeRule.waitForIdle()
        scrollToTag("custom_food_portion_label_0")
        composeRule.onNodeWithTag("custom_food_portion_label_0").performTextInput("1 tub")
        scrollToTag("custom_food_portion_grams_0")
        composeRule.onNodeWithTag("custom_food_portion_grams_0").performTextInput("170")

        // Tap Scan button -> returns normalized EAN-13 barcode
        scrollToTag("custom_food_scan_barcode_button")
        composeRule.onNodeWithTag("custom_food_scan_barcode_button").performClick()
        composeRule.waitForIdle()

        val state = viewModel.uiState.value
        assertEquals("0036000291452", state.barcode)
        assertEquals("Greek Yogurt", state.name)
        assertEquals("Dairy", state.category)
        assertEquals("Plain high protein", state.note)
        assertEquals("120", state.energyText)
        assertEquals("15", state.proteinText)
        assertEquals("6", state.carbsText)
        assertEquals("3", state.fatText)
        assertEquals(1, state.portions.size)
        assertEquals("1 tub", state.portions[0].label)
        assertEquals("170", state.portions[0].gramsText)
    }

    @Test
    fun `duplicate barcode shows inline error with existing food name and keeps form open until changed`() {
        runBlocking {
            customRepo.saveCustomFood(
                CustomFoodDraft(
                    name = "Granola Crunch",
                    barcode = "4006381333931",
                    enteredNutrients = mapOf("energy_kcal" to 420.0)
                )
            )
        }

        val viewModel = createViewModel("dup_error")
        var savedId: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                CustomFoodScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    onFoodSaved = { savedId = it },
                    onScanBarcodeClick = {}
                )
            }
        }
        composeRule.waitForIdle()

        scrollToTag("custom_food_name_input")
        composeRule.onNodeWithTag("custom_food_name_input").performTextInput("Copycat Cereal")
        scrollToTag("custom_food_barcode_input")
        composeRule.onNodeWithTag("custom_food_barcode_input").performTextInput("400-6381-333931")
        scrollToTag("custom_food_energy_input")
        composeRule.onNodeWithTag("custom_food_energy_input").performTextInput("380")
        composeRule.onNodeWithTag("custom_food_save_button").performClick()
        composeRule.waitUntil(2_000L) {
            viewModel.uiState.value.duplicateBarcodeError != null
        }

        assertNull("Save must not succeed on duplicate barcode", savedId)
        assertEquals("Granola Crunch", viewModel.uiState.value.duplicateBarcodeError?.existingFoodName)
        scrollToTag("custom_food_barcode_input")
        composeRule.onNodeWithTag("custom_food_barcode_error", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Granola Crunch", substring = true)

        // Updating barcode clears duplicate error and saves cleanly
        scrollToTag("custom_food_barcode_input")
        composeRule.onNodeWithTag("custom_food_barcode_input").performTextClearance()
        composeRule.onNodeWithTag("custom_food_barcode_input").performTextInput("4006381333932")
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.duplicateBarcodeError)

        composeRule.onNodeWithTag("custom_food_save_button").performClick()
        composeRule.waitUntil(2_000L) { savedId != null }
        assertNotNull(savedId)
        val saved = runBlocking { customRepo.getCustomFoodByIdDirect(savedId!!) }
        assertEquals("4006381333932", saved?.barcode)
    }

    @Test
    fun `barcode prefill from nav arg populates new form and edit mode preserves barcode`() {
        val prefillVm = createViewModel("prefill", barcode = "036000291452")
        val existingId = runBlocking {
            customRepo.saveCustomFood(
                CustomFoodDraft(
                    name = "Saved Bar",
                    barcode = "0036000291452",
                    enteredNutrients = mapOf("energy_kcal" to 210.0)
                )
            )
        }
        val editVm = createViewModel("edit", foodId = existingId)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                CustomFoodScreen(
                    viewModel = editVm,
                    onNavigateBack = {},
                    onFoodSaved = {}
                )
            }
        }
        composeRule.waitUntil(2_000L) { editVm.uiState.value.name == "Saved Bar" }

        // Prefill viewModel normalized raw UPC-A arg immediately
        assertEquals("0036000291452", prefillVm.uiState.value.barcode)

        // Edit viewModel loaded and preserved existing barcode across save
        assertEquals("0036000291452", editVm.uiState.value.barcode)
        composeRule.runOnIdle {
            editVm.onNameChange("Saved Bar v2")
            editVm.onSave()
        }
        composeRule.waitUntil(2_000L) { editVm.uiState.value.saveSuccessFoodId != null }
        val updated = runBlocking { customRepo.getCustomFoodByIdDirect(existingId) }
        assertEquals("Saved Bar v2", updated?.name)
        assertEquals("0036000291452", updated?.barcode)
    }

    @Test
    fun `barcode field and Scan button stay unclipped at 320dp width and fontScale 1_3`() {
        assertBarcodeRowUnclippedAt320dp(fontScale = 1.3f, key = "width_320_1_3")
    }

    @Test
    fun `barcode field and Scan button stay unclipped at 320dp width and fontScale 2_0`() {
        assertBarcodeRowUnclippedAt320dp(fontScale = 2.0f, key = "width_320_2_0")
    }

    private fun assertBarcodeRowUnclippedAt320dp(fontScale: Float, key: String) {
        val viewModel = createViewModel(key)
        var minTargetPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(baseDensity.density, fontScale)
            minTargetPx = with(scaledDensity) { 48.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(
                        modifier = Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                            .testTag("width_320_container")
                    ) {
                        CustomFoodScreen(
                            viewModel = viewModel,
                            onNavigateBack = {},
                            onFoodSaved = {},
                            onScanBarcodeClick = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val containerBounds = composeRule.onNodeWithTag("width_320_container")
            .fetchSemanticsNode()
            .boundsInRoot
        scrollToTag("custom_food_barcode_input")
        val fieldBounds = composeRule.onNodeWithTag("custom_food_barcode_input")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        scrollToTag("custom_food_scan_barcode_button")
        val scanBounds = composeRule.onNodeWithTag("custom_food_scan_barcode_button")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "Barcode input (${fieldBounds.left}..${fieldBounds.right}) must fit within 320dp (${containerBounds.left}..${containerBounds.right}) at fontScale=$fontScale",
            fieldBounds.left >= containerBounds.left - 1f && fieldBounds.right <= containerBounds.right + 1f
        )
        assertTrue(
            "Scan button (${scanBounds.left}..${scanBounds.right}) must fit within 320dp (${containerBounds.left}..${containerBounds.right}) and meet 48dp height (${scanBounds.height} >= $minTargetPx) at fontScale=$fontScale",
            scanBounds.left >= containerBounds.left - 1f &&
                scanBounds.right <= containerBounds.right + 1f &&
                scanBounds.height >= minTargetPx - 1f
        )
    }
}
