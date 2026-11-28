package com.example.foods.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.MealType
import com.example.diary.data.UserDatabase
import com.example.diary.ui.DiaryScreen
import com.example.diary.ui.DiaryViewModel
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.settings.data.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.example.settings.data.DefaultAppSettings
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.navigation.Screen
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoodDiaryAddFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDatabase: UserDatabase
    private lateinit var foodDatabase: FoodDatabase
    private lateinit var diaryRepository: DefaultDiaryRepository
    private lateinit var foodsRepository: DefaultFoodsRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        userDatabase = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        foodDatabase = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        diaryRepository = DefaultDiaryRepository(userDatabase.diaryDao())
        foodsRepository = DefaultFoodsRepository(context, foodDatabase)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        userDatabase.close()
        foodDatabase.close()
    }

    @Test
    fun `route patterns stay distinct from createRoute and round trip all 4 meals and end of month date`() {
        assertEquals("foods?meal={meal}&epochDay={epochDay}", Screen.Foods.route)
        assertEquals("food_detail/{foodId}?meal={meal}&epochDay={epochDay}", Screen.FoodDetail.route)
        assertEquals("foods", Screen.Foods.createRoute())
        assertEquals("food_detail/apple%3A1", Screen.FoodDetail.createRoute("apple:1"))

        val endOfMonth = LocalDate.of(2026, 10, 31)
        val epochDay = endOfMonth.toEpochDay()

        MealType.entries.forEach { meal ->
            val foodsRoute = Screen.Foods.createRoute(meal, epochDay)
            assertEquals("foods?meal=${meal.name}&epochDay=$epochDay", foodsRoute)

            val detailRoute = Screen.FoodDetail.createRoute("TEST_1", meal, epochDay)
            assertEquals("food_detail/TEST_1?meal=${meal.name}&epochDay=$epochDay", detailRoute)

            val handle = SavedStateHandle(
                mapOf(
                    "foodId" to "TEST_1",
                    FoodDiaryNavArgs.ARG_MEAL to meal.name,
                    FoodDiaryNavArgs.ARG_EPOCH_DAY to epochDay
                )
            )
            val parsed = FoodDiaryNavArgs.readFromSavedStateHandle(handle)
            assertEquals(meal, parsed.first)
            assertEquals(endOfMonth, parsed.second)
        }
    }

    @Test
    fun `parser falls back cleanly on absent args and literal placeholder strings`() {
        val emptyHandle = SavedStateHandle(mapOf("foodId" to "SAMPLE_OATS"))
        val emptyParsed = FoodDiaryNavArgs.readFromSavedStateHandle(emptyHandle)
        assertNull(emptyParsed.first)
        assertNull(emptyParsed.second)

        val placeholderHandle = SavedStateHandle(
            mapOf(
                "foodId" to "SAMPLE_OATS",
                FoodDiaryNavArgs.ARG_MEAL to "{meal}",
                FoodDiaryNavArgs.ARG_EPOCH_DAY to "{epochDay}"
            )
        )
        val placeholderParsed = FoodDiaryNavArgs.readFromSavedStateHandle(placeholderHandle)
        assertNull(placeholderParsed.first)
        assertNull(placeholderParsed.second)

        val vmFromPlaceholders = FoodDetailViewModel(
            savedStateHandle = placeholderHandle,
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        assertEquals(MealType.BREAKFAST, vmFromPlaceholders.selectedMeal.value)
        assertEquals(LocalDate.now(), vmFromPlaceholders.selectedDate.value)
    }

    @Test
    fun `FoodDetailViewModel preselects meal and date and persists entry to real DiaryRepository`() = runBlocking {
        val dao = foodDatabase.foodDao()
        dao.insertNutrients(listOf(NutrientEntity("energy_kcal", "Energy", "kcal", "General", 1, true)))
        dao.insertFoods(
            listOf(
                FoodEntity(
                    id = "FOOD_SALMON",
                    description = "Wild Salmon",
                    category = "Fish",
                    source = "USDA_FOUNDATION"
                )
            )
        )
        dao.insertFoodNutrients(
            listOf(FoodNutrientEntity("FOOD_SALMON", "energy_kcal", 208.0))
        )

        val targetDate = LocalDate.of(2026, 11, 30)
        val preselectedVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    "foodId" to "FOOD_SALMON",
                    FoodDiaryNavArgs.ARG_MEAL to MealType.DINNER.name,
                    FoodDiaryNavArgs.ARG_EPOCH_DAY to targetDate.toEpochDay()
                )
            ),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )

        val collectJob = launch { preselectedVm.uiState.collect {} }
        withTimeout(5_000) {
            preselectedVm.uiState.first { it.food != null }
        }
        assertEquals(MealType.DINNER, preselectedVm.selectedMeal.value)
        assertEquals(targetDate, preselectedVm.selectedDate.value)

        preselectedVm.addToDiary()

        val savedEntries = withTimeout(5_000) {
            diaryRepository.getEntriesForDate(targetDate.toEpochDay()).first { it.isNotEmpty() }
        }
        assertEquals(1, savedEntries.size)
        assertEquals("FOOD_SALMON", savedEntries.first().foodId)
        assertEquals(MealType.DINNER.name, savedEntries.first().meal)
        assertEquals(targetDate.toEpochDay(), savedEntries.first().date)
        collectJob.cancel()

        val defaultVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "FOOD_SALMON")),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        assertEquals(MealType.BREAKFAST, defaultVm.selectedMeal.value)
        assertEquals(LocalDate.now(), defaultVm.selectedDate.value)
    }

    @Test
    fun `DiaryScreen displays Add food buttons for all 4 meals at 320dp and passes meal and selected date`() {
        val appSettings = DefaultAppSettings(context)
        val readyFoodsRepo = object : FoodsRepository by foodsRepository {
            override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        }
        val diaryVm = DiaryViewModel(
            diaryRepository = diaryRepository,
            foodsRepository = readyFoodsRepo,
            appSettings = appSettings,
            referenceValuesRepository = DefaultReferenceValuesRepository(context),
            nutrientTargetsRepository = DefaultNutrientTargetsRepository(context)
        )
        var capturedMeal: MealType? = null
        var capturedEpochDay: Long? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(320.dp)) {
                    DiaryScreen(
                        viewModel = diaryVm,
                        onAddFoodToMeal = { meal, day ->
                            capturedMeal = meal
                            capturedEpochDay = day
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        MealType.entries.forEach { meal ->
            val btn = composeRule.onNodeWithTag("add_food_${meal.name.lowercase()}")
            btn.performScrollTo()
            btn.assertIsDisplayed()
        }
        composeRule.onNodeWithTag("meal_section_dinner").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("0 kcal")
            .filterToOne(hasAnyAncestor(hasTestTag("meal_section_dinner")))
            .assertIsDisplayed()

        composeRule.onNodeWithTag("add_food_dinner").performScrollTo().performClick()
        assertEquals(MealType.DINNER, capturedMeal)
        assertEquals(diaryVm.selectedEpochDay.value, capturedEpochDay)
    }

    @Test
    fun `Check A fontScale 1_0 Light - FoodDetailScreen meal chips wrap cleanly without clipping at 320dp`() {
        verifyMealChipsForConfig(fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check A fontScale 1_3 Light - FoodDetailScreen meal chips never squeeze or clip and keep selection`() {
        verifyMealChipsForConfig(fontScale = 1.3f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check A fontScale 2_0 Dark - FoodDetailScreen meal chips wrap cleanly and select Snacks`() {
        verifyMealChipsForConfig(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyMealChipsForConfig(fontScale: Float, themeMode: ThemeMode) {
        runBlocking {
            val dao = foodDatabase.foodDao()
            dao.insertNutrients(listOf(NutrientEntity("energy_kcal", "Energy", "kcal", "General", 1, true)))
            dao.insertFoods(
                listOf(
                    FoodEntity(
                        id = "FOOD_OATS",
                        description = "Steel Cut Oats",
                        category = "Grains",
                        source = "USDA_FOUNDATION"
                    )
                )
            )
            dao.insertFoodNutrients(listOf(FoodNutrientEntity("FOOD_OATS", "energy_kcal", 379.0)))
        }
        val targetDate = LocalDate.of(2026, 11, 16)
        val detailVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    "foodId" to "FOOD_OATS",
                    FoodDiaryNavArgs.ARG_MEAL to MealType.DINNER.name,
                    FoodDiaryNavArgs.ARG_EPOCH_DAY to targetDate.toEpochDay()
                )
            ),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        verifyMealChipsLayoutConfig(detailVm, fontScale, themeMode)
    }

    private fun verifyMealChipsLayoutConfig(
        detailVm: FoodDetailViewModel,
        fontScale: Float,
        themeMode: ThemeMode
    ) {
        var maxRootPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxRootPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        FoodDetailScreen(
                            viewModel = detailVm,
                            onNavigateBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitUntil(3_000L) {
            detailVm.uiState.value.food != null
        }
        composeRule.waitForIdle()

        // Preselected meal (Dinner) stays selected
        composeRule.onNodeWithTag("meal_chip_dinner").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("meal_chip_snacks").performScrollTo().assertIsNotSelected()

        val expectedLabels = mapOf(
            MealType.BREAKFAST to "Breakfast",
            MealType.LUNCH to "Lunch",
            MealType.DINNER to "Dinner",
            MealType.SNACKS to "Snacks"
        )
        val chipBounds = MealType.entries.map { meal ->
            val chipNode = composeRule.onNodeWithTag("meal_chip_${meal.name.lowercase()}")
                .performScrollTo()
                .assertIsDisplayed()
                .fetchSemanticsNode()
            composeRule.onNodeWithText(expectedLabels.getValue(meal))
                .performScrollTo()
                .assertIsDisplayed()
            val rect = chipNode.boundsInRoot
            assertTrue(
                "${meal.name} chip width (${rect.width}) must be positive and fit inside 320dp ($maxRootPx) at fontScale=$fontScale",
                rect.width > 0f && rect.left >= 0f && rect.right <= maxRootPx + 1f
            )
            meal to rect
        }

        // Verify no two chips share colliding/squeezed bounds
        for (i in chipBounds.indices) {
            for (j in i + 1 until chipBounds.size) {
                val (m1, r1) = chipBounds[i]
                val (m2, r2) = chipBounds[j]
                val verticalOverlap = r1.top < r2.bottom - 1f && r2.top < r1.bottom - 1f
                if (verticalOverlap) {
                    assertTrue(
                        "$m1 (${r1}) and $m2 (${r2}) must not overlap horizontally at fontScale=$fontScale",
                        r1.right <= r2.left + 1f || r2.right <= r1.left + 1f
                    )
                }
            }
        }

        // Selecting Snacks works identically
        composeRule.onNodeWithTag("meal_chip_snacks").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(MealType.SNACKS, detailVm.selectedMeal.value)
        composeRule.onNodeWithTag("meal_chip_snacks").assertIsSelected()
        composeRule.onNodeWithTag("meal_chip_dinner").assertIsNotSelected()
    }

    @Test
    fun `Check B - FoodDetailScreen scales Sodium and Salt equivalent and hides salt when missing`() {
        runBlocking {
            val dao = foodDatabase.foodDao()
            dao.insertNutrients(
                listOf(
                    NutrientEntity("energy_kcal", "Calories", "kcal", "General", 1, true),
                    NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 8, true)
                )
            )
            dao.insertFoods(
                listOf(
                    FoodEntity("FOOD_CRACKER", "Salted Cracker", "Grains", "SAMPLE"),
                    FoodEntity("FOOD_NO_NA", "Plain Tea", "Drinks", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("FOOD_CRACKER", "energy_kcal", 400.0),
                    FoodNutrientEntity("FOOD_CRACKER", "sodium_mg", 106.0),
                    FoodNutrientEntity("FOOD_NO_NA", "energy_kcal", 1.0)
                )
            )
        }

        val vm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "FOOD_CRACKER")),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(320.dp)) {
                    FoodDetailScreen(viewModel = vm, onNavigateBack = {})
                }
            }
        }
        composeRule.waitUntil(3_000L) { vm.uiState.value.food != null }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nutrient_group_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Default 100g: Sodium 106.0 mg, Salt 0.27 g
        composeRule.onNodeWithTag("nutrient_salt_equivalent_row")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("0.27 g", substring = true)

        // Change amount to 200 g -> Sodium 212.0 mg, Salt 0.53 g
        composeRule.onNodeWithTag("amount_input_field").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("212.0 mg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nutrient_salt_equivalent_row")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("0.53 g", substring = true)

        // Food with missing sodium_mg -> saltEquivalentGrams is null
        val noSodiumVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "FOOD_NO_NA")),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        val noSodiumState = runBlocking { noSodiumVm.uiState.first { it.food != null } }
        val allItems = noSodiumState.groupedNutrients.values.flatten()
        assertTrue(allItems.none { it.saltEquivalentGrams != null })
    }

    @Test
    fun `Check B 1_0x Light - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_0x Dark - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 1_3x Light - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_3x Dark - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 2_0x Light - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 2_0x Dark - FoodDetailScreen salt normal and reported-0 render unclipped at 320dp`() {
        verifyFoodDetailSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyFoodDetailSaltLayout(fontScale: Float, themeMode: ThemeMode) {
        runBlocking {
            val dao = foodDatabase.foodDao()
            dao.insertNutrients(
                listOf(
                    NutrientEntity("energy_kcal", "Calories", "kcal", "General", 1, true),
                    NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 8, true)
                )
            )
            dao.insertFoods(
                listOf(
                    FoodEntity("FOOD_CRACKER", "Salted Cracker", "Grains", "SAMPLE"),
                    FoodEntity("FOOD_ZERO_NA", "Zero Sodium Water", "Drinks", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("FOOD_CRACKER", "energy_kcal", 400.0),
                    FoodNutrientEntity("FOOD_CRACKER", "sodium_mg", 106.0),
                    FoodNutrientEntity("FOOD_ZERO_NA", "energy_kcal", 0.0),
                    FoodNutrientEntity("FOOD_ZERO_NA", "sodium_mg", 0.0)
                )
            )
        }

        val normalVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "FOOD_CRACKER")),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )
        val zeroVm = FoodDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("foodId" to "FOOD_ZERO_NA")),
            foodsRepository = foodsRepository,
            diaryRepository = diaryRepository
        )

        var maxWidthPx = 0f
        var showZero by mutableStateOf(false)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        key(showZero) {
                            FoodDetailScreen(
                                viewModel = if (showZero) zeroVm else normalVm,
                                onNavigateBack = {}
                            )
                        }
                    }
                }
            }
        }

        // State 1: Normal reported sodium -> Salt (equivalent) 0.27 g
        composeRule.waitUntil(3_000L) { normalVm.uiState.value.food != null }
        composeRule.waitForIdle()
        assertFoodDetailSaltRowUnclipped(expectedValue = "0.27 g", maxWidthPx = maxWidthPx, fontScale = fontScale, themeMode = themeMode)

        // State 2: Reported 0 mg sodium -> Salt (equivalent) 0.00 g
        composeRule.runOnIdle { showZero = true }
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            ShadowLooper.idleMainLooper()
            zeroVm.uiState.value.food != null
        }
        composeRule.waitForIdle()
        assertFoodDetailSaltRowUnclipped(expectedValue = "0.00 g", maxWidthPx = maxWidthPx, fontScale = fontScale, themeMode = themeMode)
    }

    private fun assertFoodDetailSaltRowUnclipped(
        expectedValue: String,
        maxWidthPx: Float,
        fontScale: Float,
        themeMode: ThemeMode
    ) {
        composeRule.onNodeWithTag("nutrient_group_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()

        val row = composeRule.onNodeWithTag("nutrient_salt_equivalent_row")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains(expectedValue, substring = true)
            .fetchSemanticsNode()
        assertTrue(row.boundsInRoot.left >= 0f && row.boundsInRoot.right <= maxWidthPx + 1f)

        val unmergedText = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("nutrient_salt_equivalent_row")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue(unmergedText.isNotEmpty())
        unmergedText.forEach { n ->
            val layouts = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { l ->
                assertFalse("Height overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.didOverflowHeight)
                for (i in 0 until l.lineCount) {
                    assertFalse("Line $i ellipsized ($fontScale, $themeMode): ${l.layoutInput.text}", l.isLineEllipsized(i))
                    assertTrue(
                        "Line $i width overflow ($fontScale, $themeMode): ${l.layoutInput.text}",
                        (l.getLineRight(i) - l.getLineLeft(i)) <= l.size.width + 1f
                    )
                }
                if (l.lineCount == 1) {
                    assertTrue(
                        "Single-line intrinsic overflow ($fontScale, $themeMode): ${l.layoutInput.text}",
                        l.multiParagraph.maxIntrinsicWidth <= l.size.width + 1f
                    )
                }
                if (l.layoutInput.constraints.hasFixedWidth) {
                    assertFalse("Visual overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.hasVisualOverflow)
                    assertFalse("Width overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.didOverflowWidth)
                }
            }
        }
    }
}
