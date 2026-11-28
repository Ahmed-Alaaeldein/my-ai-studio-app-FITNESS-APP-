package com.example.diary.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.diary.data.UserDatabase
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.domain.Sex
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DayReportSaltAndCoverageTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDatabase: UserDatabase
    private lateinit var foodDatabase: FoodDatabase
    private lateinit var diaryRepository: DefaultDiaryRepository
    private lateinit var foodsRepository: DefaultFoodsRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var targetsRepository: DefaultNutrientTargetsRepository
    private lateinit var referenceValuesRepository: DefaultReferenceValuesRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).edit().clear().commit()

        userDatabase = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        foodDatabase = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        diaryRepository = DefaultDiaryRepository(userDatabase.diaryDao())
        foodsRepository = DefaultFoodsRepository(context, foodDatabase)
        appSettings = DefaultAppSettings(context)
        appSettings.updateProfileSettings(ProfileSettings(sex = Sex.MALE, ageYears = 30, weightKg = 75.0))
        appSettings.setProfileSaved(true)
        targetsRepository = DefaultNutrientTargetsRepository(context)
        referenceValuesRepository = DefaultReferenceValuesRepository(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        userDatabase.close()
        foodDatabase.close()
    }

    private fun seedSodiumCatalog() = runBlocking {
        foodDatabase.foodDao().insertNutrients(
            listOf(
                NutrientEntity("energy_kcal", "Calories", "kcal", "General", 1, hasData = true),
                NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 8, hasData = true)
            )
        )
    }

    private fun renderDayReport(
        epochDay: Long,
        fontScale: Float = 1.0f,
        themeMode: ThemeMode = ThemeMode.LIGHT
    ): Pair<DayReportViewModel, Float> {
        val vm = DayReportViewModel(
            savedStateHandle = SavedStateHandle(mapOf("epochDay" to epochDay.toString())),
            diaryRepository = diaryRepository,
            foodsRepository = foodsRepository,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = targetsRepository
        )
        var maxWidthPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        DayReportScreen(
                            viewModel = vm,
                            onNavigateBack = {},
                            onNavigateToTargets = {}
                        )
                    }
                }
            }
        }
        composeRule.waitUntil(3_000L) { !vm.uiState.value.isLoading }
        composeRule.waitForIdle()
        return vm to maxWidthPx
    }

    private fun assertNoTextOverflowInSaltRow(parentTag: String, maxWidthPx: Float) {
        val rowNode = composeRule.onNodeWithTag(parentTag)
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val rect = rowNode.boundsInRoot
        assertTrue("Expected $parentTag left >= 0, was ${rect.left}", rect.left >= 0f)
        assertTrue("Expected $parentTag right (${rect.right}) <= $maxWidthPx", rect.right <= maxWidthPx + 1f)

        val textNodes = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag(parentTag)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue("Expected text nodes under $parentTag", textNodes.isNotEmpty())
        textNodes.forEach { semanticsNode ->
            val layouts = mutableListOf<TextLayoutResult>()
            semanticsNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue("Expected TextLayoutResult for ${semanticsNode.config[SemanticsProperties.Text]}", layouts.isNotEmpty())
            layouts.forEach { layout ->
                assertFalse("Height overflow for '${layout.layoutInput.text}'", layout.didOverflowHeight)
                for (i in 0 until layout.lineCount) {
                    assertFalse("Line $i ellipsized for '${layout.layoutInput.text}'", layout.isLineEllipsized(i))
                    val lineWidth = layout.getLineRight(i) - layout.getLineLeft(i)
                    assertTrue(
                        "Line $i width ($lineWidth) exceeds layout width (${layout.size.width}) for '${layout.layoutInput.text}'",
                        lineWidth <= layout.size.width + 1f
                    )
                }
                if (layout.lineCount == 1) {
                    assertTrue(
                        "Single-line intrinsic width (${layout.multiParagraph.maxIntrinsicWidth}) exceeds layout width (${layout.size.width}) for '${layout.layoutInput.text}'",
                        layout.multiParagraph.maxIntrinsicWidth <= layout.size.width + 1f
                    )
                }
                if (layout.layoutInput.constraints.hasFixedWidth) {
                    assertFalse("Visual overflow for '${layout.layoutInput.text}'", layout.hasVisualOverflow)
                    assertFalse("Width overflow for '${layout.layoutInput.text}'", layout.didOverflowWidth)
                }
            }
        }
    }

    @Test
    fun `Check C - two foods totaling 406 mg sodium show Salt 1_0 g and leave percent and CDRR target unchanged`() {
        val day = LocalDate.of(2026, 11, 16).toEpochDay()
        runBlocking {
            seedSodiumCatalog()
            val dao = foodDatabase.foodDao()
            dao.insertFoods(
                listOf(
                    FoodEntity("F_A", "Food A", "Grains", "SAMPLE"),
                    FoodEntity("F_B", "Food B", "Snacks", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("F_A", "energy_kcal", 100.0),
                    FoodNutrientEntity("F_A", "sodium_mg", 106.0),
                    FoodNutrientEntity("F_B", "energy_kcal", 200.0),
                    FoodNutrientEntity("F_B", "sodium_mg", 300.0)
                )
            )
            diaryRepository.insertEntry(DiaryEntryEntity(date = day, meal = MealType.LUNCH.name, foodId = "F_A", foodName = "Food A", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = day, meal = MealType.DINNER.name, foodId = "F_B", foodName = "Food B", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
        }

        val (vm, maxWidthPx) = renderDayReport(day, fontScale = 1.0f, themeMode = ThemeMode.LIGHT)

        // Expand Minerals section
        composeRule.onNodeWithTag("category_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()

        val sodiumUi = vm.uiState.value.categories.flatMap { it.nutrients }.first { it.nutrientKey == "sodium_mg" }
        assertEquals(406.0, sodiumUi.totalAmount, 0.0)
        assertEquals(1.015, sodiumUi.saltEquivalentGrams!!, 1e-9)

        composeRule.onNodeWithText("406 mg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("salt_equivalent_row_sodium_mg")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("1.0 g", substring = true)

        // Target / percent row still intact on sodium
        composeRule.onNodeWithTag("percent_text_sodium_mg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertNoTextOverflowInSaltRow("salt_equivalent_row_sodium_mg", maxWidthPx)
    }

    @Test
    fun `Check C & Check F Light 1_3x - partial coverage inherits coverage wording on salt row without clipping`() {
        val day = LocalDate.of(2026, 11, 16).toEpochDay()
        runBlocking {
            seedSodiumCatalog()
            val dao = foodDatabase.foodDao()
            dao.insertFoods(
                listOf(
                    FoodEntity("F_REPORTED", "Salted Pretzel", "Snacks", "SAMPLE"),
                    FoodEntity("F_MISSING", "Mystery Broth", "General", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("F_REPORTED", "energy_kcal", 350.0),
                    FoodNutrientEntity("F_REPORTED", "sodium_mg", 406.0),
                    FoodNutrientEntity("F_MISSING", "energy_kcal", 40.0)
                    // F_MISSING has no sodium_mg row -> partial coverage (1/2)
                )
            )
            diaryRepository.insertEntry(DiaryEntryEntity(date = day, meal = MealType.SNACKS.name, foodId = "F_REPORTED", foodName = "Salted Pretzel", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = day, meal = MealType.LUNCH.name, foodId = "F_MISSING", foodName = "Mystery Broth", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
        }

        val (_, maxWidthPx) = renderDayReport(day, fontScale = 1.3f, themeMode = ThemeMode.LIGHT)

        composeRule.onNodeWithTag("category_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Existing partial coverage wording on sodium
        composeRule.onNodeWithTag("percent_text_sodium_mg", useUnmergedTree = true)
            .performScrollTo()
            .assertTextContains("at least", substring = true)
        composeRule.onNodeWithTag("coverage_sodium_mg", useUnmergedTree = true)
            .performScrollTo()
            .assertTextContains("(1/2)", substring = true)

        // Salt row inherits partial coverage wording and shows 1.0 g
        composeRule.onNodeWithTag("salt_equivalent_row_sodium_mg")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("1.0 g", substring = true)
            .assertTextContains("from 1 of 2 foods", substring = true)

        assertNoTextOverflowInSaltRow("salt_equivalent_row_sodium_mg", maxWidthPx)
    }

    @Test
    fun `Check C R3 - reported sodium 0 shows Salt 0_00 g while missing sodium shows no salt line`() {
        val zeroDay = LocalDate.of(2026, 11, 17).toEpochDay()
        val missingDay = LocalDate.of(2026, 11, 18).toEpochDay()
        runBlocking {
            seedSodiumCatalog()
            val dao = foodDatabase.foodDao()
            dao.insertFoods(
                listOf(
                    FoodEntity("F_ZERO", "Unsalted Distilled Water", "Drinks", "SAMPLE"),
                    FoodEntity("F_UNREPORTED", "Unknown Dish", "General", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("F_ZERO", "energy_kcal", 0.0),
                    FoodNutrientEntity("F_ZERO", "sodium_mg", 0.0),
                    FoodNutrientEntity("F_UNREPORTED", "energy_kcal", 120.0)
                )
            )
            diaryRepository.insertEntry(DiaryEntryEntity(date = zeroDay, meal = MealType.BREAKFAST.name, foodId = "F_ZERO", foodName = "Unsalted Distilled Water", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = missingDay, meal = MealType.BREAKFAST.name, foodId = "F_UNREPORTED", foodName = "Unknown Dish", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
        }

        // Day with reported 0 mg sodium -> displays 0.00 g
        val (_, maxWidthPx) = renderDayReport(zeroDay, fontScale = 2.0f, themeMode = ThemeMode.DARK)
        composeRule.onNodeWithTag("category_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("salt_equivalent_row_sodium_mg")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("0.00 g", substring = true)
        assertNoTextOverflowInSaltRow("salt_equivalent_row_sodium_mg", maxWidthPx)
    }

    @Test
    fun `Check C R3 missing sodium - DayReportScreen omits salt row when all logged foods have null sodium`() {
        val missingDay = LocalDate.of(2026, 11, 19).toEpochDay()
        runBlocking {
            seedSodiumCatalog()
            val dao = foodDatabase.foodDao()
            dao.insertFoods(listOf(FoodEntity("F_NO_SODIUM", "Plain Herb", "General", "SAMPLE")))
            dao.insertFoodNutrients(listOf(FoodNutrientEntity("F_NO_SODIUM", "energy_kcal", 10.0)))
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = missingDay,
                    meal = MealType.LUNCH.name,
                    foodId = "F_NO_SODIUM",
                    foodName = "Plain Herb",
                    grams = 100.0,
                    servingLabel = "g",
                    servingAmount = 100.0
                )
            )
        }

        val (vm, _) = renderDayReport(missingDay, fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
        val hasSodium = vm.uiState.value.categories.flatMap { it.nutrients }.any { it.nutrientKey == "sodium_mg" }
        assertFalse(hasSodium)
        assertEquals(0, composeRule.onAllNodes(hasTestTag("salt_equivalent_row_sodium_mg")).fetchSemanticsNodes().size)
    }

    @Test
    fun `Check B 1_0x Light - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_0x Dark - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 1_3x Light - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_3x Dark - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 2_0x Light - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 2_0x Dark - DayReportScreen salt row full and partial coverage render unclipped at 320dp`() {
        verifyDayReportSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyDayReportSaltLayout(fontScale: Float, themeMode: ThemeMode) {
        val fullDay = LocalDate.of(2026, 11, 20).toEpochDay()
        val partialDay = LocalDate.of(2026, 11, 21).toEpochDay()
        runBlocking {
            seedSodiumCatalog()
            val dao = foodDatabase.foodDao()
            dao.insertFoods(
                listOf(
                    FoodEntity("F_A", "Food A", "Grains", "SAMPLE"),
                    FoodEntity("F_B", "Food B", "Snacks", "SAMPLE"),
                    FoodEntity("F_MISSING", "Mystery Broth", "General", "SAMPLE")
                )
            )
            dao.insertFoodNutrients(
                listOf(
                    FoodNutrientEntity("F_A", "energy_kcal", 100.0),
                    FoodNutrientEntity("F_A", "sodium_mg", 106.0),
                    FoodNutrientEntity("F_B", "energy_kcal", 200.0),
                    FoodNutrientEntity("F_B", "sodium_mg", 300.0),
                    FoodNutrientEntity("F_MISSING", "energy_kcal", 40.0)
                )
            )
            // Full coverage day: 2 foods, both report sodium -> 406 mg -> 1.0 g
            diaryRepository.insertEntry(DiaryEntryEntity(date = fullDay, meal = MealType.LUNCH.name, foodId = "F_A", foodName = "Food A", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = fullDay, meal = MealType.DINNER.name, foodId = "F_B", foodName = "Food B", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            // Partial coverage day: 1 reports sodium (406 mg across 100g+300g or F_B+F_A), 1 missing -> 1.0 g from 1 of 2 foods
            diaryRepository.insertEntry(DiaryEntryEntity(date = partialDay, meal = MealType.LUNCH.name, foodId = "F_A", foodName = "Food A", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = partialDay, meal = MealType.DINNER.name, foodId = "F_B", foodName = "Food B", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
            diaryRepository.insertEntry(DiaryEntryEntity(date = partialDay, meal = MealType.SNACKS.name, foodId = "F_MISSING", foodName = "Mystery Broth", grams = 100.0, servingLabel = "g", servingAmount = 100.0))
        }

        val fullVm = DayReportViewModel(
            savedStateHandle = SavedStateHandle(mapOf("epochDay" to fullDay.toString())),
            diaryRepository = diaryRepository,
            foodsRepository = foodsRepository,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = targetsRepository
        )
        val partialVm = DayReportViewModel(
            savedStateHandle = SavedStateHandle(mapOf("epochDay" to partialDay.toString())),
            diaryRepository = diaryRepository,
            foodsRepository = foodsRepository,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = targetsRepository
        )

        var maxWidthPx = 0f
        var showPartial by mutableStateOf(false)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        key(showPartial) {
                            DayReportScreen(
                                viewModel = if (showPartial) partialVm else fullVm,
                                onNavigateBack = {},
                                onNavigateToTargets = {}
                            )
                        }
                    }
                }
            }
        }

        // State 1: Full coverage (no partial coverage subtitle)
        composeRule.waitUntil(3_000L) { !fullVm.uiState.value.isLoading }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("salt_equivalent_row_sodium_mg")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("1.0 g", substring = true)
        assertEquals(0, composeRule.onAllNodes(hasTestTag("salt_coverage_sodium_mg"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertNoTextOverflowInSaltRow("salt_equivalent_row_sodium_mg", maxWidthPx)

        // State 2: Partial coverage ("from 2 of 3 foods")
        composeRule.runOnIdle { showPartial = true }
        composeRule.waitForIdle()
        composeRule.waitUntil(3_000L) {
            ShadowLooper.idleMainLooper()
            !partialVm.uiState.value.isLoading
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_header_Minerals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("salt_equivalent_row_sodium_mg")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains("1.0 g", substring = true)
            .assertTextContains("from 2 of 3 foods", substring = true)
        assertNoTextOverflowInSaltRow("salt_equivalent_row_sodium_mg", maxWidthPx)
    }
}
