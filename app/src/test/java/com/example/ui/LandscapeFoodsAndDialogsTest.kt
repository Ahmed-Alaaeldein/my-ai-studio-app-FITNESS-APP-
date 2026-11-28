package com.example.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.DuplicateBarcodeError
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.customfoods.ui.CustomFoodFormViewModel
import com.example.customfoods.ui.CustomFoodScreen
import com.example.customfoods.ui.MyFoodsScreen
import com.example.customfoods.ui.MyFoodsViewModel
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.diary.data.UserDatabase
import com.example.diary.data.DefaultDiaryRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.foods.domain.FoodSourceFilterLogic
import com.example.foods.ui.FoodDetailScreen
import com.example.foods.ui.FoodDetailViewModel
import com.example.foods.ui.FoodsScreen
import com.example.foods.ui.FoodsViewModel
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OffNutritionBasisLabel
import com.example.scanner.domain.BarcodeResolver
import com.example.scanner.ui.BarcodeScanMode
import com.example.scanner.ui.BarcodeScannerScreen
import com.example.scanner.ui.BarcodeScannerViewModel
import com.example.scanner.ui.ScanLookupOutcome
import com.example.scanner.ui.OnlineFoodPreviewScreen
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class LandscapeFoodsAndDialogsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDatabase: UserDatabase
    private lateinit var foodDatabase: FoodDatabase
    private lateinit var diaryRepository: DefaultDiaryRepository
    private lateinit var appSettings: DefaultAppSettings

    private class FakeFoodsRepository(
        initialFoods: List<FoodEntity>,
        initialPortions: Map<String, List<FoodPortionEntity>> = emptyMap(),
        initialImportState: ImportState = ImportState.Success
    ) : FoodsRepository {
        private val foodsById = initialFoods.associateBy { it.id }.toMutableMap()
        private val portionsByFood = initialPortions.toMutableMap()
        private val _importState = MutableStateFlow(initialImportState)
        override val importState: StateFlow<ImportState> = _importState.asStateFlow()

        fun setImportState(state: ImportState) {
            _importState.value = state
        }

        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return flowOf(emptyList())
            val list = foodsById.values.filter {
                it.description.contains(trimmed, ignoreCase = true) &&
                    (sourceFilter == null || sourceFilter == FoodSourceFilterLogic.FILTER_ALL || it.source == sourceFilter)
            }
            return flowOf(list)
        }

        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> {
            val counts = foodsById.values.groupingBy { it.source }.eachCount()
                .map { (src, count) -> FoodSourceCount(source = src, count = count) }
            return flowOf(counts)
        }

        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(foodsById[id])

        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> =
            flowOf(portionsByFood[foodId].orEmpty())

        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())

        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> =
            foodIds.associateWith { FoodMacros(120.0, 10.0, 15.0, 2.0) }

        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> =
            foodsById.filterKeys { it in foodIds }

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()

        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()

        override suspend fun initializeDatabase() {}

        override suspend fun seedIfEmpty() {}
    }

    private class FakeCustomFoodsRepository(
        initialFoods: List<CustomFoodEntity> = emptyList()
    ) : CustomFoodsRepository {
        private val map = initialFoods.associateBy { it.id }.toMutableMap()
        private val flow = MutableStateFlow(initialFoods)

        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = flow
        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> =
            flowOf(map.values.filter { it.name.contains(query, ignoreCase = true) })
        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> = flowOf(map[id])
        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? = map[id]
        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> = map.filterKeys { it in ids }
        override fun getPortions(foodId: String): Flow<List<CustomFoodPortionEntity>> = flowOf(emptyList())
        override suspend fun getPortionsDirect(foodId: String): List<CustomFoodPortionEntity> = emptyList()
        override fun getNutrients(foodId: String): Flow<List<CustomFoodNutrientEntity>> = flowOf(emptyList())
        override suspend fun getNutrientsDirect(foodId: String): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity> = emptyList()
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> =
            foodIds.associateWith { FoodMacros(100.0, 5.0, 12.0, 3.0) }
        override suspend fun getSupplementFoodIds(ids: List<String>): Set<String> =
            map.values.filter { it.isSupplement }.map { it.id }.toSet()
        override suspend fun saveCustomFood(draft: CustomFoodDraft, existingId: String?): String {
            val id = existingId ?: ("CUSTOM:" + UUID.randomUUID())
            map[id] = CustomFoodEntity(id, draft.name, draft.category, draft.note, null, draft.isSupplement, draft.supplementForm, 1L, 1L)
            flow.value = map.values.toList()
            return id
        }
        override suspend fun deleteCustomFood(id: String) {
            map.remove(id)
            flow.value = map.values.toList()
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        userDatabase = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
            .build()
        foodDatabase = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor { it.run() }
            .setQueryExecutor { it.run() }
            .build()
        diaryRepository = DefaultDiaryRepository(userDatabase.diaryDao())
        appSettings = DefaultAppSettings(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        userDatabase.close()
        foodDatabase.close()
    }

    @Test
    fun `FoodsScreen landscape matrix keeps search pinned scrolls full list handles IME shrink and preserves portrait`(): Unit = runBlocking {
        val sampleFoods = (1..12).map { i ->
            FoodEntity(
                id = "FOOD_$i",
                description = "Sample Landscape Food Item $i",
                category = "General",
                source = if (i % 2 == 0) "USDA_FOUNDATION" else "USDA_SR_LEGACY"
            )
        }
        val todayEpoch = LocalDate.now().toEpochDay()
        sampleFoods.forEachIndexed { idx, food ->
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = todayEpoch,
                    meal = MealType.BREAKFAST.name,
                    foodId = food.id,
                    foodName = food.description,
                    grams = 100.0,
                    servingLabel = "g",
                    servingAmount = 100.0,
                    loggedAt = 1000L + idx
                )
            )
        }

        val fakeFoodsRepo = FakeFoodsRepository(sampleFoods)
        val fakeCustomRepo = FakeCustomFoodsRepository(
            listOf(
                CustomFoodEntity(
                    id = "CUSTOM:test_1",
                    name = "Landscape Custom 1",
                    category = "Custom",
                    note = "",
                    barcode = null,
                    isSupplement = false,
                    supplementForm = null,
                    createdAt = 1000L,
                    updatedAt = 1000L
                )
            )
        )
        val viewModel = FoodsViewModel(fakeFoodsRepo, diaryRepository, fakeCustomRepo, appSettings)

        var boxWidth by mutableStateOf(800.dp)
        var boxHeight by mutableStateOf(360.dp)
        var fontScaleState by mutableStateOf(1.0f)
        var themeState by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScaleState)) {
                WorkoutFitnessTheme(themeMode = themeState) {
                    Box(
                        modifier = Modifier
                            .width(boxWidth)
                            .height(boxHeight)
                            .testTag("foods_test_container")
                    ) {
                        FoodsScreen(
                            viewModel = viewModel,
                            onFoodSelected = {},
                            onCreateFood = {},
                            onMyFoodsClick = {},
                            addToMeal = MealType.LUNCH,
                            addToEpochDay = todayEpoch
                        )
                    }
                }
            }
        }
        withTimeout(10_000) { composeRule.waitForIdle() }

        val matrix = listOf(
            Triple(800.dp, 360.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(800.dp, 360.dp, Pair(2.0f, ThemeMode.DARK)),
            Triple(915.dp, 412.dp, Pair(1.0f, ThemeMode.LIGHT)),
            Triple(915.dp, 412.dp, Pair(2.0f, ThemeMode.DARK))
        )

        matrix.forEach { (w, h, style) ->
            val (fs, theme) = style
            composeRule.runOnIdle {
                boxWidth = w
                boxHeight = h
                fontScaleState = fs
                themeState = theme
                viewModel.onSearchQueryChanged("")
                viewModel.resetFilterToAll()
            }
            composeRule.waitForIdle()

            // Search bar sits above LazyColumn in a compact pinned header
            val searchNode = composeRule.onNodeWithTag("foods_search_field").assertIsDisplayed().fetchSemanticsNode()
            val listNode = composeRule.onNodeWithTag("recent_foods_list").assertIsDisplayed().fetchSemanticsNode()
            assertTrue(
                "Search field (${searchNode.boundsInRoot.bottom}) must be above recent_foods_list (${listNode.boundsInRoot.top})",
                searchNode.boundsInRoot.bottom <= listNode.boundsInRoot.top + 1f
            )

            // Scroll to last item -> item is reachable & clears bottom of container; pinned search stays displayed
            composeRule.onNodeWithTag("recent_foods_list").performScrollToNode(hasTestTag("food_item_FOOD_12"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("foods_search_field").assertIsDisplayed()
            val containerBounds = composeRule.onNodeWithTag("foods_test_container").fetchSemanticsNode().boundsInRoot
            val lastBounds = composeRule.onNodeWithTag("food_item_FOOD_12").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(lastBounds.bottom <= containerBounds.bottom + 1f)

            // Scroll back up -> title, create, banner, source filter, and my foods row are all reachable cleanly
            composeRule.onNodeWithTag("recent_foods_list").performScrollToIndex(0)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("foods_screen_title").assertIsDisplayed()
            composeRule.onNodeWithTag("custom_food_create_button").assertIsDisplayed()
            composeRule.onNodeWithTag("recent_foods_list").performScrollToNode(hasTestTag("foods_add_mode_banner"))
            composeRule.onNodeWithTag("foods_add_mode_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("recent_foods_list").performScrollToNode(hasTestTag("food_source_filter_button"))
            composeRule.onNodeWithTag("food_source_filter_button").assertIsDisplayed()
            composeRule.onNodeWithTag("recent_foods_list").performScrollToNode(hasTestTag("my_foods_row"))
            composeRule.onNodeWithTag("my_foods_row").assertIsDisplayed()
        }

        // Source dropdown opens in compact 800x360 cleanly, and empty results / search results / states work
        composeRule.runOnIdle {
            boxWidth = 800.dp
            boxHeight = 360.dp
            fontScaleState = 1.0f
            themeState = ThemeMode.LIGHT
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("food_source_filter_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("food_source_filter_dropdown").assertIsDisplayed()
        composeRule.onNodeWithTag("source_filter_item_USDA_FOUNDATION").performClick()
        composeRule.waitForIdle()

        // Non-empty search results list
        composeRule.runOnIdle {
            viewModel.resetFilterToAll()
            viewModel.onSearchQueryChanged("Sample")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_results_list").assertIsDisplayed()

        // Blank search results -> foods_empty_list
        composeRule.runOnIdle { viewModel.onSearchQueryChanged("ZZZ_NO_MATCH_999") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_empty_list").assertIsDisplayed()

        // Simulated IME shrink (360dp -> 200dp) still keeps pinned search field visible
        composeRule.runOnIdle { boxHeight = 200.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_search_field").assertIsDisplayed()

        // Importing & Error states in compact height
        composeRule.runOnIdle {
            boxHeight = 360.dp
            fakeFoodsRepo.setImportState(ImportState.Importing(0.45f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_import_progress_bar").assertIsDisplayed()

        composeRule.runOnIdle { fakeFoodsRepo.setImportState(ImportState.Error("boom")) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("retry_import_button").performScrollTo().assertIsDisplayed()

        // Portrait 320x800 uses FoodsPortraitContent cleanly
        composeRule.runOnIdle {
            fakeFoodsRepo.setImportState(ImportState.Success)
            viewModel.onSearchQueryChanged("")
            boxWidth = 320.dp
            boxHeight = 800.dp
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foods_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("foods_search_field").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_foods_list").assertIsDisplayed()
    }

    @Test
    fun `QuickAdd MyFoods CustomFood FoodDetail BarcodeScanner and OnlineFoodPreview work at 800x360 fontScale 2_0`(): Unit = runBlocking {
        // 1. QuickAddSheetContent bounded width & scrollable options
        var showQuickAdd by mutableStateOf(true)
        var showMyFoods by mutableStateOf(false)
        var showCustomFood by mutableStateOf(false)
        var showFoodDetail by mutableStateOf(false)
        var showScanner by mutableStateOf(false)
        var showPreview by mutableStateOf(false)

        val customFoods = (1..8).map { idx ->
            CustomFoodEntity(
                id = "CUSTOM:$idx",
                name = "Landscape Custom Food $idx",
                category = "Custom",
                note = "",
                barcode = null,
                isSupplement = idx % 2 == 0,
                supplementForm = null,
                createdAt = idx.toLong(),
                updatedAt = idx.toLong()
            )
        }
        val customFoodsRepo = FakeCustomFoodsRepository(customFoods)
        val myFoodsVm = MyFoodsViewModel(customFoodsRepo, diaryRepository)

        val testFoods = listOf(FoodEntity("DETAIL_1", "Capped Unit Food", "General", "USDA_SR_LEGACY"))
        val testPortions = mapOf(
            "DETAIL_1" to (1..10).map { i -> FoodPortionEntity(i.toLong(), "DETAIL_1", "Portion option $i", 25.0 * i, i) }
        )
        val foodsRepo = FakeFoodsRepository(testFoods, testPortions)
        val customFoodVm = CustomFoodFormViewModel(
            savedStateHandle = SavedStateHandle(),
            customFoodsRepository = customFoodsRepo,
            foodsRepository = foodsRepo,
            foodDao = foodDatabase.foodDao(),
            application = context as Application
        )
        customFoodVm.onNameChange("Dirty unsaved name")
        val detailVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "DETAIL_1")),
            foodsRepository = foodsRepo,
            diaryRepository = diaryRepository,
            customFoodsRepository = customFoodsRepo
        )

        val lookupGate = CompletableDeferred<FoodEntity?>()
        val scannerVm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
            barcodeResolver = object : BarcodeResolver {
                override suspend fun resolve(normalizedBarcode: String): FoodEntity? = lookupGate.await()
            }
        )
        scannerVm.syncInitialPermission(false)

        val product = MappedOpenFoodFactsProduct(
            barcode = "0036000291452",
            name = "Landscape Test Oats",
            brand = "Brand",
            quantity = "500 g",
            note = "Source: Open Food Facts",
            nutritionBasisLabel = OffNutritionBasisLabel.PER_100G,
            nutrientsPer100g = mapOf("energy_kcal" to 380.0, "protein_g" to 12.0, "carbs_g" to 65.0, "fat_g" to 7.0)
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, 2.0f)) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(800.dp).height(360.dp)) {
                        if (showQuickAdd) {
                            QuickAddSheetContent(
                                context = QuickAddContext(LocalTime.of(12, 0), 20000L, 20000L),
                                onActionSelected = {}
                            )
                        }
                        if (showMyFoods) {
                            MyFoodsScreen(myFoodsVm, {}, {}, {}, {})
                        }
                        if (showCustomFood) {
                            CustomFoodScreen(customFoodVm, {}, {})
                        }
                        if (showFoodDetail) {
                            FoodDetailScreen(detailVm, {})
                        }
                        if (showScanner) {
                            BarcodeScannerScreen(scannerVm, {}, { _, _, _ -> }, {}, {})
                        }
                        if (showPreview) {
                            OnlineFoodPreviewScreen(
                                product = product,
                                isSaving = false,
                                duplicateBarcodeError = null,
                                onSaveAndLog = {},
                                onOpenExistingDuplicate = {},
                                onScanAgain = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. QuickAddSheetContent <= 600dp wide, scan barcode scrollable & displayed
        val maxQuickAddPx = with(Density(composeRule.density.density, 2.0f)) { 600.dp.toPx() }
        val qaRect = composeRule.onNodeWithTag("quick_add_sheet_content").fetchSemanticsNode().boundsInRoot
        assertTrue("QuickAdd width ${qaRect.width} must be <= $maxQuickAddPx", qaRect.width <= maxQuickAddPx + 1f)
        composeRule.onNodeWithTag("quick_add_action_scan_barcode").performScrollTo().assertIsDisplayed()

        // 2. MyFoodsScreen landscape compact single list + delete dialog
        composeRule.runOnIdle { showQuickAdd = false; showMyFoods = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_foods_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("custom_food_item_delete_CUSTOM:1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_button").assertIsDisplayed()
        myFoodsVm.dismissDeleteDialog()

        // 3. CustomFoodScreen discard dialog
        composeRule.runOnIdle { showMyFoods = false; showCustomFood = true }
        composeRule.waitForIdle()
        customFoodVm.showDiscardDialog()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Discard").assertIsDisplayed()
        customFoodVm.dismissDiscardDialog()

        // 4. FoodDetailScreen unit DropdownMenu capped in compact height + Add to Diary reachable
        composeRule.runOnIdle { showCustomFood = false; showFoodDetail = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unit_dropdown_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Portion option 1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_to_diary_button").performScrollTo().assertIsDisplayed()

        // 5. BarcodeScannerScreen keeps manual input & lookup button side-by-side at 800x360 @ 2.0x; LookingUp modal cancel reachable
        composeRule.runOnIdle { showFoodDetail = false; showScanner = true }
        composeRule.waitForIdle()
        val inputRect = composeRule.onNodeWithTag("scanner_manual_input").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val submitRect = composeRule.onNodeWithTag("scanner_manual_submit_button").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected manual input (${inputRect.right}) beside submit (${submitRect.left}) at 800dp",
            submitRect.left >= inputRect.right - 2f
        )
        scannerVm.onManualBarcodeChanged("0036000291452")
        scannerVm.onManualSubmit()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_cancel_lookup_button").assertIsDisplayed().performClick()
        lookupGate.complete(null)

        // 6. OnlineFoodPreviewScreen bottomBar buttons stay horizontal at 800x360 @ 2.0x
        composeRule.runOnIdle { showScanner = false; showPreview = true }
        composeRule.waitForIdle()
        val discardRect = composeRule.onNodeWithTag("off_preview_discard_button").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val saveRect = composeRule.onNodeWithTag("off_preview_save_button").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected preview Discard (${discardRect.right}) beside Save (${saveRect.left}) at 800dp",
            saveRect.left >= discardRect.right - 2f
        )
    }
}
