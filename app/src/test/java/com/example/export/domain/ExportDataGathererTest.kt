package com.example.export.domain

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.ServingBasis
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.MealType
import com.example.diary.data.UserDatabase
import com.example.diary.ui.DayReportUiState
import com.example.diary.ui.DayReportViewModel
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodFtsEntity
import com.example.foods.data.FoodNutrientEntity
import com.example.foods.data.NutrientEntity
import com.example.foods.data.RoutingFoodsRepository
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ProfileSettings
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightUnit
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.workoutlog.data.DefaultWorkoutLogRepository
import com.example.workouts.data.AssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportDataGathererTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var userDb: UserDatabase
    private lateinit var foodDb: FoodDatabase
    private lateinit var customFoodDb: CustomFoodDatabase
    private lateinit var exerciseDb: ExerciseDatabase

    private lateinit var diaryRepository: DefaultDiaryRepository
    private lateinit var customFoodsRepository: DefaultCustomFoodsRepository
    private lateinit var foodsRepository: RoutingFoodsRepository
    private lateinit var workoutLogRepository: DefaultWorkoutLogRepository
    private lateinit var exerciseRepository: DefaultExerciseRepository
    private lateinit var appSettings: DefaultAppSettings
    private lateinit var referenceValuesRepository: DefaultReferenceValuesRepository
    private lateinit var nutrientTargetsRepository: DefaultNutrientTargetsRepository

    private val fixedToday = LocalDate.of(2026, 3, 30)
    private val fixedClock = Clock.fixed(
        fixedToday.atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).edit().clear().commit()

        userDb = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        foodDb = Room.inMemoryDatabaseBuilder(context, FoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        customFoodDb = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exerciseDb = Room.inMemoryDatabaseBuilder(context, ExerciseDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        diaryRepository = DefaultDiaryRepository(userDb.diaryDao())
        customFoodsRepository = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
        val defaultFoodsRepo = DefaultFoodsRepository(context, foodDb)
        foodsRepository = RoutingFoodsRepository(
            defaultFoodsRepository = defaultFoodsRepo,
            customFoodsRepository = customFoodsRepository,
            foodDao = foodDb.foodDao()
        )
        workoutLogRepository = DefaultWorkoutLogRepository(userDb.workoutLogDao())
        val noopReader = object : AssetPackReader {
            override fun listPackFolders(): List<String> = emptyList()
            override fun readManifest(folder: String): String? = null
            override fun openExercisesStream(folder: String): InputStream? = null
            override fun mediaExists(folder: String, mediaFolder: String, fileName: String): Boolean = false
        }
        exerciseRepository = DefaultExerciseRepository(
            exerciseDao = exerciseDb.exerciseDao(),
            importer = ExerciseImporter(exerciseDb.exerciseDao(), noopReader)
        )
        appSettings = DefaultAppSettings(context)
        referenceValuesRepository = DefaultReferenceValuesRepository(context)
        nutrientTargetsRepository = DefaultNutrientTargetsRepository(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        userDb.close()
        foodDb.close()
        customFoodDb.close()
        exerciseDb.close()
    }

    private fun buildGatherer(): ExportDataGatherer = ExportDataGatherer(
        diaryRepository = diaryRepository,
        foodsRepository = foodsRepository,
        workoutLogRepository = workoutLogRepository,
        exerciseRepository = exerciseRepository,
        appSettings = appSettings,
        referenceValuesRepository = referenceValuesRepository,
        nutrientTargetsRepository = nutrientTargetsRepository,
        clock = fixedClock,
        ioDispatcher = Dispatchers.Unconfined
    )

    private suspend fun seedRealCatalogNutrients() {
        val items = referenceValuesRepository.getNutrientCatalog()
        foodDb.foodDao().insertNutrients(
            items.map {
                NutrientEntity(
                    key = it.key,
                    name = it.name,
                    unit = it.unit,
                    group = it.group,
                    displayOrder = it.displayOrder,
                    hasData = it.hasData,
                    note = it.note
                )
            }
        )
    }

    @Test
    fun `C1 parity - gatherer daily totals row equals DayReportViewModel across food, supplement, orphan, and unreported nutrient`() =
        runBlocking {
            seedRealCatalogNutrients()
            appSettings.updateProfileSettings(
                ProfileSettings(
                    sex = Sex.MALE,
                    ageYears = 30,
                    heightCm = 178.0,
                    weightKg = 75.0
                )
            )
            appSettings.setProfileSaved(true)
            appSettings.setCalorieTargetKcal(2400.0)

            // Normal USDA food (oats): reports energy, protein, carbs, fat, fiber_g, iron_mg — omits vitamin_c_mg
            val oatsId = "usda_oats_1"
            foodDb.foodDao().insertFoods(
                listOf(
                    FoodEntity(
                        id = oatsId,
                        description = "Rolled Oats",
                        category = "Grains",
                        source = "USDA_SR_LEGACY"
                    )
                )
            )
            foodDb.foodDao().insertFoodsFts(listOf(FoodFtsEntity(description = "Rolled Oats", foodId = oatsId)))
            foodDb.foodDao().insertFoodNutrients(
                listOf(
                    FoodNutrientEntity(oatsId, "energy_kcal", 380.0),
                    FoodNutrientEntity(oatsId, "protein_g", 13.0),
                    FoodNutrientEntity(oatsId, "carbs_g", 67.0),
                    FoodNutrientEntity(oatsId, "fat_g", 6.5),
                    FoodNutrientEntity(oatsId, "fiber_g", 10.0),
                    FoodNutrientEntity(oatsId, "iron_mg", 4.2)
                )
            )

            // Supplement (Magnesium + Vitamin D): reports magnesium_mg, vitamin_d_ug, energy_kcal
            val suppId = customFoodsRepository.saveCustomFood(
                CustomFoodDraft(
                    name = "Mag + D3",
                    isSupplement = true,
                    servingBasis = ServingBasis.PER_SERVING,
                    servingGrams = 2.0,
                    enteredNutrients = mapOf(
                        "energy_kcal" to 5.0,
                        "magnesium_mg" to 200.0,
                        "vitamin_d_ug" to 25.0
                    )
                )
            )

            val dayEpoch = fixedToday.toEpochDay()
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = dayEpoch,
                    meal = MealType.BREAKFAST.name,
                    foodId = oatsId,
                    foodName = "Rolled Oats",
                    grams = 50.0,
                    servingLabel = "g",
                    servingAmount = 50.0,
                    loggedAt = 1000L
                )
            )
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = dayEpoch,
                    meal = MealType.DINNER.name,
                    foodId = suppId,
                    foodName = "Mag + D3",
                    grams = 2.0,
                    servingLabel = "1 serving",
                    servingAmount = 1.0,
                    loggedAt = 2000L
                )
            )
            // Orphan food (deleted from FoodDatabase/CustomFoodDatabase)
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = dayEpoch,
                    meal = MealType.SNACKS.name,
                    foodId = "deleted_food_999",
                    foodName = "Deleted Snack",
                    grams = 100.0,
                    servingLabel = "bar",
                    servingAmount = 1.0,
                    loggedAt = 3000L
                )
            )

            val dayReportVm = DayReportViewModel(
                savedStateHandle = SavedStateHandle(mapOf("epochDay" to dayEpoch.toString())),
                diaryRepository = diaryRepository,
                foodsRepository = foodsRepository,
                appSettings = appSettings,
                referenceValuesRepository = referenceValuesRepository,
                nutrientTargetsRepository = nutrientTargetsRepository
            )
            val reportState: DayReportUiState = dayReportVm.uiState.first { !it.isLoading }

            val gatherer = buildGatherer()
            val out = ByteArrayOutputStream()
            val exec = gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                    resolvedRange = ExportDateRange(fixedToday, fixedToday),
                    includeEmptyDays = false,
                    suggestedFileName = "nutrition_daily_totals_$fixedToday.csv"
                ),
                out
            )

            assertEquals(1, exec.exportedRows)
            assertEquals(1, exec.missingFoodEntriesCount)

            val lines = stripBomAndSplitLines(out.toByteArray())
            assertEquals(2, lines.size)
            val headerCols = parseCsvLine(lines[0])
            val rowCols = parseCsvLine(lines[1])
            assertEquals(headerCols.size, rowCols.size)

            val byHeader = headerCols.zip(rowCols).toMap()
            assertEquals(fixedToday.toString(), byHeader["date"])
            assertEquals(reportState.calorieTarget, byHeader["calorie_target (kcal)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.proteinTarget, byHeader["protein_target (g)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.carbsTarget, byHeader["carbs_target (g)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.fatTarget, byHeader["fat_target (g)"]!!.toDouble(), 1e-4)

            assertEquals(reportState.totalCalories, byHeader["Energy (kcal)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.totalProtein, byHeader["Protein (g)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.totalCarbs, byHeader["Carbs (g)"]!!.toDouble(), 1e-4)
            assertEquals(reportState.totalFat, byHeader["Fat (g)"]!!.toDouble(), 1e-4)

            val reportNutrients = reportState.categories.flatMap { it.nutrients }.associateBy { "${it.name} (${it.unit})" }
            assertEquals(reportNutrients["Fiber (g)"]!!.totalAmount, byHeader["Fiber (g)"]!!.toDouble(), 1e-4)
            assertEquals(reportNutrients["Iron (mg)"]!!.totalAmount, byHeader["Iron (mg)"]!!.toDouble(), 1e-4)
            assertEquals(reportNutrients["Magnesium (mg)"]!!.totalAmount, byHeader["Magnesium (mg)"]!!.toDouble(), 1e-4)
            assertEquals(reportNutrients["Vitamin D (µg)"]!!.totalAmount, byHeader["Vitamin D (µg)"]!!.toDouble(), 1e-4)

            // Unreported nutrient must be empty string (never 0)
            assertFalse(reportNutrients.containsKey("Vitamin C (mg)"))
            assertEquals("", byHeader["Vitamin C (mg)"])
        }

    @Test
    fun `C2 real Room repositories override all export queries and return real rows`() = runBlocking {
        seedRealCatalogNutrients()
        val nutritionDay = fixedToday.minusDays(2)
        val workoutDay = fixedToday.minusDays(5)

        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = nutritionDay.toEpochDay(),
                meal = MealType.LUNCH.name,
                foodId = "orphan_id",
                foodName = "Orphan Lunch",
                grams = 100.0,
                servingLabel = "serving",
                servingAmount = 1.0
            )
        )

        exerciseDb.exerciseDao().insertPackMeta(
            ExercisePackMetaEntity("GIFSET", 1, "GIF Pack", "GIF", "media", "gif")
        )
        exerciseDb.exerciseDao().insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "GIFSET:001",
                    source = "GIFSET",
                    sourceId = "001",
                    name = "barbell squat",
                    nameSearch = "barbell squat",
                    equipment = "barbell",
                    equipmentRaw = null,
                    category = null,
                    level = null,
                    bodyPart = null,
                    force = null,
                    mechanic = null,
                    instructions = "[]",
                    mediaType = "NONE"
                )
            )
        )
        val exId = workoutLogRepository.addExerciseToDay(workoutDay.toEpochDay(), "GIFSET:001", "barbell squat")!!
        workoutLogRepository.addSet(exId, weightKg = 100.0, reps = 5, durationSeconds = null)
        workoutLogRepository.addSet(exId, weightKg = 100.0, reps = 5, durationSeconds = null)

        val gatherer = buildGatherer()
        val avail = gatherer.checkAvailability(ExportDatePreset.ALL_TIME, fixedToday, fixedToday)

        // Every one of these fails if DefaultDiaryRepository / DefaultWorkoutLogRepository / DefaultExerciseRepository fell back to default interface stubs
        assertEquals(1, avail.nutritionEntryCount)
        assertEquals(nutritionDay, avail.earliestNutritionDate)
        assertEquals(1, avail.workoutSessionCount)
        assertEquals(2, avail.workoutSetCount)
        assertEquals(workoutDay, avail.earliestWorkoutDate)

        // Dataset-specific ALL_TIME range check (C5)
        val nutritionRange = gatherer.resolveDatasetRange(
            ExportDatasetType.NUTRITION_ENTRIES,
            ExportDatePreset.ALL_TIME,
            fixedToday,
            fixedToday,
            avail
        )
        val workoutRange = gatherer.resolveDatasetRange(
            ExportDatasetType.WORKOUT_SETS,
            ExportDatePreset.ALL_TIME,
            fixedToday,
            fixedToday,
            avail
        )
        assertEquals(nutritionDay, nutritionRange.startDate)
        assertEquals(fixedToday, nutritionRange.endDate)
        assertEquals(workoutDay, workoutRange.startDate)
        assertEquals(fixedToday, workoutRange.endDate)
    }

    @Test
    fun `F1 and F2 cover missing foods, all-orphan days with includeEmptyDays off vs on, and fixed meal names`() =
        runBlocking {
            seedRealCatalogNutrients()
            val orphanOnlyDay = fixedToday.minusDays(1)
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = orphanOnlyDay.toEpochDay(),
                    meal = MealType.SNACKS.name,
                    foodId = "missing_123",
                    foodName = "Ghost Bar",
                    grams = 50.0,
                    servingLabel = "bar",
                    servingAmount = 1.0
                )
            )

            val suppId = customFoodsRepository.saveCustomFood(
                CustomFoodDraft(
                    name = "Omega 3",
                    isSupplement = true,
                    servingBasis = ServingBasis.PER_SERVING,
                    servingGrams = 1.0,
                    enteredNutrients = mapOf("energy_kcal" to 10.0)
                )
            )
            diaryRepository.insertEntry(
                DiaryEntryEntity(
                    date = fixedToday.toEpochDay(),
                    meal = MealType.BREAKFAST.name,
                    foodId = suppId,
                    foodName = "Omega 3",
                    grams = 1.0,
                    servingLabel = "1 serving",
                    servingAmount = 1.0
                )
            )

            val gatherer = buildGatherer()

            // F1 check
            val f1Out = ByteArrayOutputStream()
            val f1Res = gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.NUTRITION_ENTRIES,
                    resolvedRange = ExportDateRange(fixedToday.minusDays(1), fixedToday),
                    includeEmptyDays = false,
                    suggestedFileName = "nutrition_entries.csv"
                ),
                f1Out
            )
            assertEquals(2, f1Res.exportedRows)
            assertEquals(1, f1Res.missingFoodEntriesCount)
            val f1Lines = stripBomAndSplitLines(f1Out.toByteArray())
            assertEquals(3, f1Lines.size)
            val orphanRow = parseCsvLine(f1Lines[1])
            assertEquals("Snacks", orphanRow[1])
            assertEquals("Ghost Bar", orphanRow[2])
            assertEquals("", orphanRow[3])
            assertEquals("", orphanRow[7])
            assertEquals("false", orphanRow[11])

            val suppRow = parseCsvLine(f1Lines[2])
            assertEquals("Breakfast", suppRow[1])
            assertEquals("Custom", suppRow[3])
            assertEquals("10", suppRow[7])
            assertEquals("true", suppRow[11])

            // C6 check: all-orphan day STILL appears in F2 even when includeEmptyDays == false, with blank nutrients
            val f2OffOut = ByteArrayOutputStream()
            gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                    resolvedRange = ExportDateRange(fixedToday.minusDays(2), fixedToday),
                    includeEmptyDays = false,
                    suggestedFileName = "nutrition_daily_totals.csv"
                ),
                f2OffOut
            )
            val f2OffLines = stripBomAndSplitLines(f2OffOut.toByteArray())
            assertEquals(3, f2OffLines.size) // header + orphanOnlyDay + fixedToday
            val orphanDayCells = parseCsvLine(f2OffLines[1])
            assertEquals(orphanOnlyDay.toString(), orphanDayCells[0])
            assertTrue(orphanDayCells.drop(5).all { it.isEmpty() })

            // includeEmptyDays == true adds fixedToday.minusDays(2)
            val f2OnOut = ByteArrayOutputStream()
            gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                    resolvedRange = ExportDateRange(fixedToday.minusDays(2), fixedToday),
                    includeEmptyDays = true,
                    suggestedFileName = "nutrition_daily_totals.csv"
                ),
                f2OnOut
            )
            val f2OnLines = stripBomAndSplitLines(f2OnOut.toByteArray())
            assertEquals(4, f2OnLines.size)
            val emptyDayCells = parseCsvLine(f2OnLines[1])
            assertEquals(fixedToday.minusDays(2).toString(), emptyDayCells[0])
            assertTrue(emptyDayCells.drop(5).all { it.isEmpty() })
        }

    @Test
    fun `F3 and F4 cover session summaries, LB weight conversion, and C7 exercise_name fallback after colon`() =
        runBlocking {
            appSettings.updateProfileSettings(ProfileSettings(weightUnit = WeightUnit.LB))

            exerciseDb.exerciseDao().insertPackMeta(
                ExercisePackMetaEntity("WGER", 1, "Wger Pack", "PHOTOS", "img", "wger")
            )
            exerciseDb.exerciseDao().insertExercises(
                listOf(
                    ExerciseRecordEntity(
                        key = "WGER:bench_press",
                        source = "WGER",
                        sourceId = "bench_press",
                        name = "barbell bench press",
                        nameSearch = "barbell bench press",
                        equipment = "barbell",
                        equipmentRaw = null,
                        category = null,
                        level = null,
                        bodyPart = null,
                        force = null,
                        mechanic = null,
                        instructions = "[]",
                        mediaType = "NONE"
                    )
                )
            )

            val dayEpoch = fixedToday.toEpochDay()
            val exKnownId = workoutLogRepository.addExerciseToDay(dayEpoch, "WGER:bench_press", "bench press")!!
            workoutLogRepository.addSet(exKnownId, weightKg = 100.0, reps = 5, durationSeconds = null)

            // Unimported / deleted exercise with blank stored name -> C7 must fall back to text after ':'
            val exMissingId = workoutLogRepository.addExerciseToDay(dayEpoch, "GIFSET:deleted_plank_99", "")!!
            workoutLogRepository.addSet(exMissingId, weightKg = null, reps = null, durationSeconds = 45)

            val session = workoutLogRepository.getWorkout(dayEpoch)!!
            workoutLogRepository.setSessionNote(session.session.id, "Heavy push + core")

            val gatherer = buildGatherer()

            // Check F3
            val f3Out = ByteArrayOutputStream()
            gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.WORKOUT_SESSIONS,
                    resolvedRange = ExportDateRange(fixedToday, fixedToday),
                    includeEmptyDays = false,
                    suggestedFileName = "workout_sessions.csv"
                ),
                f3Out
            )
            val f3Lines = stripBomAndSplitLines(f3Out.toByteArray())
            assertEquals(2, f3Lines.size)
            val sRow = parseCsvLine(f3Lines[1])
            assertEquals(fixedToday.toString(), sRow[0])
            assertEquals("Heavy push + core", sRow[1])
            assertEquals("2", sRow[2])
            assertEquals("500", sRow[3])

            // Check F4
            val f4Out = ByteArrayOutputStream()
            gatherer.export(
                PendingExportRequest(
                    datasetType = ExportDatasetType.WORKOUT_SETS,
                    resolvedRange = ExportDateRange(fixedToday, fixedToday),
                    includeEmptyDays = false,
                    suggestedFileName = "workout_sets.csv"
                ),
                f4Out
            )
            val f4Lines = stripBomAndSplitLines(f4Out.toByteArray())
            assertEquals(3, f4Lines.size)
            assertTrue(f4Lines[0].contains("weight_display (lb)"))

            val row1 = parseCsvLine(f4Lines[1])
            assertEquals("Barbell Bench Press", row1[1])
            assertEquals("Wger Pack", row1[2])
            assertEquals("1", row1[3])
            assertEquals("5", row1[4])
            assertEquals("100", row1[5])
            assertEquals("220.46", row1[6])
            assertEquals("", row1[7])

            val row2 = parseCsvLine(f4Lines[2])
            assertEquals("deleted_plank_99", row2[1])
            assertEquals("GIFSET", row2[2])
            assertEquals("1", row2[3])
            assertEquals("", row2[4])
            assertEquals("", row2[5])
            assertEquals("", row2[6])
            assertEquals("45", row2[7])
        }

    @Test
    fun `C5 preset boundaries match 7-day and 30-day inclusive spans`() {
        val gatherer = buildGatherer()
        val last7 = gatherer.resolveFixedPresetRange(ExportDatePreset.LAST_7_DAYS, fixedToday, fixedToday)
        assertEquals(fixedToday.minusDays(6), last7.startDate)
        assertEquals(fixedToday, last7.endDate)

        val last30 = gatherer.resolveFixedPresetRange(ExportDatePreset.LAST_30_DAYS, fixedToday, fixedToday)
        assertEquals(fixedToday.minusDays(29), last30.startDate)
        assertEquals(fixedToday, last30.endDate)
    }

    @Test
    fun `F2 progress measures calendar days processed monotonically and ends at 100 percent with empty days off`() = runBlocking {
        seedRealCatalogNutrients()
        val rangeStart = fixedToday.minusDays(6)
        val rangeEnd = fixedToday
        val day2 = rangeStart.plusDays(1)
        val day5 = rangeStart.plusDays(4)

        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = day2.toEpochDay(),
                meal = MealType.BREAKFAST.name,
                foodId = "f1",
                foodName = "Toast",
                grams = 50.0,
                servingLabel = "slice",
                servingAmount = 1.0
            )
        )
        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = day5.toEpochDay(),
                meal = MealType.LUNCH.name,
                foodId = "f1",
                foodName = "Toast",
                grams = 50.0,
                servingLabel = "slice",
                servingAmount = 1.0
            )
        )

        val gatherer = buildGatherer()
        val out = ByteArrayOutputStream()
        val progressUpdates = mutableListOf<ExportProgress>()
        val result = gatherer.export(
            PendingExportRequest(
                datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                resolvedRange = ExportDateRange(rangeStart, rangeEnd),
                includeEmptyDays = false,
                suggestedFileName = "nutrition_daily_totals_test.csv"
            ),
            out,
            onProgress = { progressUpdates.add(it) }
        )

        assertEquals(2, result.exportedRows)
        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(0, progressUpdates.first().processedRows)
        assertEquals(7, progressUpdates.first().totalEstimatedRows)
        assertEquals(7, progressUpdates.last().processedRows)
        assertEquals(7, progressUpdates.last().totalEstimatedRows)
        assertEquals(1.0f, progressUpdates.last().fraction, 1e-4f)

        for (i in 1 until progressUpdates.size) {
            assertTrue(
                "Progress must be monotone: index $i (${progressUpdates[i].processedRows}) < index ${i - 1} (${progressUpdates[i - 1].processedRows})",
                progressUpdates[i].processedRows >= progressUpdates[i - 1].processedRows
            )
            assertEquals(7, progressUpdates[i].totalEstimatedRows)
        }
    }

    @Test
    fun `F2 progress measures calendar days processed monotonically across multi-chunk range with empty days on`() = runBlocking {
        seedRealCatalogNutrients()
        val rangeStart = fixedToday.minusDays(64)
        val rangeEnd = fixedToday

        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = rangeStart.plusDays(10).toEpochDay(),
                meal = MealType.BREAKFAST.name,
                foodId = "f1",
                foodName = "Oats",
                grams = 40.0,
                servingLabel = "bowl",
                servingAmount = 1.0
            )
        )
        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = rangeStart.plusDays(40).toEpochDay(),
                meal = MealType.DINNER.name,
                foodId = "f1",
                foodName = "Oats",
                grams = 40.0,
                servingLabel = "bowl",
                servingAmount = 1.0
            )
        )

        val gatherer = buildGatherer()
        val out = ByteArrayOutputStream()
        val progressUpdates = mutableListOf<ExportProgress>()
        val result = gatherer.export(
            PendingExportRequest(
                datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                resolvedRange = ExportDateRange(rangeStart, rangeEnd),
                includeEmptyDays = true,
                suggestedFileName = "nutrition_daily_totals_65days.csv"
            ),
            out,
            onProgress = { progressUpdates.add(it) }
        )

        assertEquals(65, result.exportedRows)
        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(0, progressUpdates.first().processedRows)
        assertEquals(65, progressUpdates.first().totalEstimatedRows)
        assertEquals(65, progressUpdates.last().processedRows)
        assertEquals(65, progressUpdates.last().totalEstimatedRows)
        assertEquals(1.0f, progressUpdates.last().fraction, 1e-4f)

        for (i in 1 until progressUpdates.size) {
            assertTrue(
                "Multi-chunk progress must be monotone: index $i (${progressUpdates[i].processedRows}) < index ${i - 1} (${progressUpdates[i - 1].processedRows})",
                progressUpdates[i].processedRows >= progressUpdates[i - 1].processedRows
            )
            assertEquals(65, progressUpdates[i].totalEstimatedRows)
        }
    }

    private fun stripBomAndSplitLines(bytes: ByteArray): List<String> {
        val raw = String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
        return raw.split("\r\n").filter { it.isNotEmpty() }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    current.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        result.add(current.toString())
                        current.clear()
                    }
                    else -> current.append(ch)
                }
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    @Test
    fun `pdf ALL_TIME range spans earliest nutrition or workout through latest or today`() {
        val gatherer = buildGatherer()
        val availability = ExportAvailability(
            earliestNutritionDate = LocalDate.of(2026, 1, 10),
            latestNutritionDate = LocalDate.of(2026, 3, 10),
            earliestWorkoutDate = LocalDate.of(2025, 12, 20),
            latestWorkoutDate = LocalDate.of(2026, 3, 25)
        )
        val range = gatherer.resolveDatasetRange(
            datasetType = ExportDatasetType.PRINTABLE_PDF_REPORT,
            preset = ExportDatePreset.ALL_TIME,
            customStart = fixedToday,
            customEnd = fixedToday,
            availability = availability
        )
        assertEquals(LocalDate.of(2025, 12, 20), range.startDate)
        assertEquals(fixedToday, range.endDate)
        assertEquals(
            "fitness_report_2025-12-20_2026-03-30.pdf",
            ExportDatasetType.PRINTABLE_PDF_REPORT.suggestedFileName(range.startDate, range.endDate)
        )
    }

    @Test
    fun `gatherPdfReportSnapshot verifies F1 single-day spike and F3 future window clamp against real repositories`() = runBlocking {
        seedRealCatalogNutrients()
        appSettings.updateProfileSettings(
            ProfileSettings(sex = Sex.MALE, ageYears = 30, weightKg = 75.0, weightUnit = WeightUnit.LB)
        )
        appSettings.setProfileSaved(true)

        foodDb.foodDao().insertFoods(
            listOf(
                FoodEntity("f_vitc_high", "High C Tablet", "Supplements", "CUSTOM"),
                FoodEntity("f_vitc_low", "Apple", "Fruits", "CUSTOM")
            )
        )
        foodDb.foodDao().insertFoodsFts(
            listOf(
                FoodFtsEntity(description = "High C Tablet", foodId = "f_vitc_high"),
                FoodFtsEntity(description = "Apple", foodId = "f_vitc_low")
            )
        )
        foodDb.foodDao().insertFoodNutrients(
            listOf(
                FoodNutrientEntity("f_vitc_high", "energy_kcal", 0.0),
                FoodNutrientEntity("f_vitc_high", "vitamin_c_mg", 3000.0),
                FoodNutrientEntity("f_vitc_low", "energy_kcal", 50.0),
                FoodNutrientEntity("f_vitc_low", "vitamin_c_mg", 500.0)
            )
        )

        val day1 = fixedToday.minusDays(2).toEpochDay()
        val day2 = fixedToday.minusDays(1).toEpochDay()
        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = day1,
                meal = MealType.BREAKFAST.name,
                foodId = "f_vitc_high",
                foodName = "High C Tablet",
                grams = 100.0,
                servingLabel = "tab",
                servingAmount = 1.0
            )
        )
        diaryRepository.insertEntry(
            DiaryEntryEntity(
                date = day2,
                meal = MealType.LUNCH.name,
                foodId = "f_vitc_low",
                foodName = "Apple",
                grams = 100.0,
                servingLabel = "g",
                servingAmount = 100.0
            )
        )

        exerciseDb.exerciseDao().insertExercises(
            listOf(
                ExerciseRecordEntity(
                    key = "ex:bench",
                    source = "CUSTOM",
                    sourceId = "bench",
                    name = "Barbell Bench Press",
                    nameSearch = "barbell bench press",
                    equipment = "barbell",
                    equipmentRaw = "barbell",
                    category = "strength",
                    level = null,
                    bodyPart = "chest",
                    force = "push",
                    mechanic = "compound",
                    instructions = "[]",
                    mediaType = "NONE"
                )
            )
        )
        val exId = workoutLogRepository.addExerciseToDay(day2, "ex:bench", "Barbell Bench Press")!!
        workoutLogRepository.addSet(exId, weightKg = 120.0, reps = 10, durationSeconds = null)

        val futureRange = ExportDateRange(fixedToday.minusDays(5), fixedToday.plusDays(14))
        val snapshot = buildGatherer().gatherPdfReportSnapshot(futureRange)

        // F1: Day 1 = 3000 (> 2000 UL), Day 2 = 500 (<= 2000). Avg = 1750 (< 2000), yet "1 of 2 days" + "Over max"
        val vitCRow = snapshot.nutrientGroups.flatMap { it.rows }.first { it.nutrientKey == "vitamin_c_mg" }
        assertEquals("1750 mg (2 d)", vitCRow.dailyAvgText)
        assertEquals("1 of 2 days", vitCRow.daysOverMaxText)
        assertEquals(PdfReportConstants.FLAG_OVER_MAX, vitCRow.flagText)

        // F2: 120 * 10 = 1200 kg (2646 lb), zero commas
        assertEquals("1200 kg (2646 lb)", snapshot.workoutTotalVolumeText)
        assertEquals(1, snapshot.topExercises.size)
        assertEquals("1200 kg (2646 lb)", snapshot.topExercises.first().volumeText)

        // F3: window clamped to today, not +14 days
        assertEquals(fixedToday.toEpochDay(), snapshot.muscleWindow.endEpochDay)
        assertEquals(fixedToday.minusDays(6).toEpochDay(), snapshot.muscleWindow.startEpochDay)

        // End-to-end PDF export streams monotonically via PdfDocumentTarget
        val out = ByteArrayOutputStream()
        val progress = mutableListOf<ExportProgress>()
        val recorderFactory: () -> PdfDocumentTarget = {
            object : PdfDocumentTarget {
                override fun startPage(pageNumber: Int, widthPt: Int, heightPt: Int): PdfPageCanvas =
                    object : PdfPageCanvas {
                        override fun drawText(text: String, x: Float, y: Float, maxWidthPt: Float, textSizePt: Float, isBold: Boolean, colorArgb: Int, alignRight: Boolean) = Unit
                        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, strokeWidthPt: Float, colorArgb: Int) = Unit
                        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, fillColorArgb: Int?, strokeColorArgb: Int?, strokeWidthPt: Float) = Unit
                        override fun drawBandLegendSwatch(left: Float, top: Float, sizePt: Float, band: com.example.progress.domain.VolumeBand) = Unit
                        override fun drawMuscleFigure(side: com.example.workouts.domain.FigureSide, gender: com.example.workouts.domain.FigureGender, bandByRegion: Map<com.example.workouts.domain.MuscleRegion, com.example.progress.domain.VolumeBand>, left: Float, top: Float, widthPt: Float, heightPt: Float) = Unit
                    }
                override fun finishPage(page: PdfPageCanvas) = Unit
                override fun writeTo(outputStream: java.io.OutputStream) {
                    outputStream.write("%PDF-1.4\n".toByteArray(StandardCharsets.US_ASCII))
                }
                override fun close() = Unit
            }
        }
        val result = buildGatherer().export(
            request = PendingExportRequest(
                datasetType = ExportDatasetType.PRINTABLE_PDF_REPORT,
                resolvedRange = futureRange,
                includeEmptyDays = false,
                suggestedFileName = "fitness_report.pdf"
            ),
            outputStream = out,
            figureJsonLoader = { g, s -> com.example.workouts.ui.bodymap.loadFigureAsset(context, g, s) },
            pdfTargetFactory = recorderFactory,
            onProgress = { progress.add(it) }
        )
        assertTrue(result.exportedRows >= 1)
        assertEquals(result.exportedRows, progress.last().processedRows)
        assertEquals(result.exportedRows, progress.last().totalEstimatedRows)
        assertEquals("%PDF-", String(out.toByteArray().take(5).toByteArray(), StandardCharsets.US_ASCII))
    }
}
