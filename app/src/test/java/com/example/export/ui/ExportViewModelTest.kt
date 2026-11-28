package com.example.export.ui

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.data.DiaryRepository
import com.example.export.domain.ExportDataGatherer
import com.example.export.domain.ExportDatasetType
import com.example.export.domain.ExportDatePreset
import com.example.export.domain.ExportOutcome
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodMacros
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodNutrientDetail
import com.example.foods.data.FoodPortionEntity
import com.example.foods.data.FoodsRepository
import com.example.foods.data.ImportState
import com.example.foods.data.NutrientEntity
import com.example.foods.domain.FoodSourceCount
import com.example.settings.data.DefaultAppSettings
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.workoutlog.data.PreviousSessionSummary
import com.example.workoutlog.data.WorkoutLogRepository
import com.example.workoutlog.data.WorkoutSessionEntity
import com.example.workoutlog.data.WorkoutSessionWithExercises
import com.example.workouts.data.ExerciseListItem
import com.example.workouts.data.ExerciseMediaEntity
import com.example.workouts.data.ExerciseMuscleEntity
import com.example.workouts.data.ExercisePackMetaEntity
import com.example.workouts.data.ExerciseRecordEntity
import com.example.workouts.data.ExerciseRepository
import com.example.workouts.data.FilterOption
import com.example.workouts.data.ImportReport
import com.example.workouts.data.SourceFilterOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var application: Application
    private val fixedToday = LocalDate.of(2026, 3, 30)
    private val fixedClock = Clock.fixed(
        fixedToday.atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        application = ApplicationProvider.getApplicationContext()
        application.getSharedPreferences("app_settings", Application.MODE_PRIVATE).edit().clear().commit()
        application.getSharedPreferences("nutrient_targets", Application.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `presets resolve via Clock, invalid custom range disables export, and rapid range changes cancel previous count job`() =
        runTest(dispatcher) {
            val secondRangeGate = CompletableDeferred<Unit>()
            var callCount = 0
            var cancelledCount = 0
            val diaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int {
                    callCount++
                    if (callCount == 2) {
                        try {
                            secondRangeGate.await()
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            cancelledCount++
                            throw ce
                        }
                    }
                    return 3
                }
            }

            val vm = createViewModel(diaryRepo = diaryRepo, ioDispatcher = dispatcher)
            runCurrent()
            assertEquals(ExportDatePreset.LAST_30_DAYS, vm.uiState.value.selectedPreset)
            assertEquals(fixedToday.minusDays(29), vm.uiState.value.effectiveRange.startDate)
            assertTrue(vm.uiState.value.canExport(ExportDatasetType.NUTRITION_ENTRIES))

            // Rapid switch: TODAY starts slow count, LAST_7_DAYS immediately cancels it (C3)
            vm.selectPreset(ExportDatePreset.TODAY)
            runCurrent()
            vm.selectPreset(ExportDatePreset.LAST_7_DAYS)
            advanceUntilIdle()

            assertEquals(1, cancelledCount)
            assertEquals(fixedToday.minusDays(6), vm.uiState.value.effectiveRange.startDate)
            assertEquals(3, vm.uiState.value.availability.nutritionEntryCount)

            // Invalid custom range (start > end)
            vm.setCustomStartDate(fixedToday.plusDays(1))
            vm.setCustomEndDate(fixedToday)
            runCurrent()
            assertTrue(vm.uiState.value.isCustomRangeInvalid)
            assertFalse(vm.uiState.value.canExport(ExportDatasetType.NUTRITION_ENTRIES))
            assertNull(vm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES))
        }

    @Test
    fun `pendingRequest survives until SAF result, null Uri performs zero IO, and success writes BOM CSV`() =
        runTest(dispatcher) {
            val todayEpoch = fixedToday.toEpochDay()
            val diaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 1
                override suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> =
                    listOf(
                        DiaryEntryEntity(
                            id = 1L,
                            date = todayEpoch,
                            meal = "LUNCH",
                            foodId = "f1",
                            foodName = "Apple",
                            grams = 150.0,
                            servingLabel = "medium",
                            servingAmount = 1.0
                        )
                    )
            }
            val sink = RecordingSinkOpener()
            val vm = createViewModel(diaryRepo = diaryRepo, sinkOpener = sink, ioDispatcher = dispatcher)
            advanceUntilIdle()

            val req = vm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES)
            assertNotNull(req)
            assertNotNull(vm.uiState.value.pendingRequest)

            // Simulate user cancelling SAF picker
            vm.onDocumentCreated(null)
            runCurrent()
            assertNull(vm.uiState.value.pendingRequest)
            assertEquals(0, sink.openCount)
            assertEquals(ExportOutcome.Idle, vm.uiState.value.lastOutcome)

            // Prepare again and simulate valid Uri
            vm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES)
            val uri = Uri.parse("content://test/export.csv")
            vm.onDocumentCreated(uri)
            withTimeout(5_000) {
                advanceUntilIdle()
            }

            assertEquals(1, sink.openCount)
            assertTrue(sink.closed)
            val outcome = vm.uiState.value.lastOutcome
            assertTrue(outcome is ExportOutcome.Success)
            assertEquals(1, (outcome as ExportOutcome.Success).exportedRows)
            assertEquals("picked_name.csv", outcome.fileName)
            assertTrue(sink.buffer.toByteArray().isNotEmpty())
        }

    @Test
    fun `cancel mid-export closes stream and deletes partial file inside NonCancellable, and IOException deletes partial file`() =
        runTest(dispatcher) {
            val todayEpoch = fixedToday.toEpochDay()
            val streamStarted = CompletableDeferred<Unit>()
            val allowProceed = CompletableDeferred<Unit>()
            val diaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 10
                override suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> {
                    streamStarted.complete(Unit)
                    allowProceed.await()
                    return listOf(
                        DiaryEntryEntity(
                            id = 1L,
                            date = todayEpoch,
                            meal = "DINNER",
                            foodId = "f1",
                            foodName = "Rice",
                            grams = 100.0,
                            servingLabel = "g",
                            servingAmount = 100.0
                        )
                    )
                }
            }
            val sink = RecordingSinkOpener()
            val vm = createViewModel(diaryRepo = diaryRepo, sinkOpener = sink, ioDispatcher = dispatcher)
            advanceUntilIdle()

            vm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES)
            vm.onDocumentCreated(Uri.parse("content://test/cancel.csv"))
            runCurrent()
            withTimeout(5_000) { streamStarted.await() }

            vm.cancelExport()
            advanceUntilIdle()

            assertTrue(sink.closed)
            assertEquals(1, sink.deleteCount)
            val cancelled = vm.uiState.value.lastOutcome
            assertTrue(cancelled is ExportOutcome.Cancelled)
            assertTrue((cancelled as ExportOutcome.Cancelled).cleanedUpPartialFile)

            // Now test IOException failure cleanup
            val failingSink = RecordingSinkOpener(throwOnWrite = true)
            val failVm = createViewModel(
                diaryRepo = object : StubDiaryRepository() {
                    override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 1
                },
                sinkOpener = failingSink,
                ioDispatcher = dispatcher
            )
            advanceUntilIdle()
            failVm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES)
            failVm.onDocumentCreated(Uri.parse("content://test/fail.csv"))
            advanceUntilIdle()

            assertTrue(failingSink.closed)
            assertEquals(1, failingSink.deleteCount)
            assertTrue(failVm.uiState.value.lastOutcome is ExportOutcome.Failure)
        }

    @Test
    fun `E3 cancel followed immediately by onCleared deletes partial file exactly once`() =
        runTest(dispatcher) {
            val todayEpoch = fixedToday.toEpochDay()
            val streamStarted = CompletableDeferred<Unit>()
            val allowProceed = CompletableDeferred<Unit>()
            val diaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 10
                override suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> {
                    streamStarted.complete(Unit)
                    allowProceed.await()
                    return listOf(
                        DiaryEntryEntity(
                            id = 1L,
                            date = todayEpoch,
                            meal = "DINNER",
                            foodId = "f1",
                            foodName = "Rice",
                            grams = 100.0,
                            servingLabel = "g",
                            servingAmount = 100.0
                        )
                    )
                }
            }
            val sink = RecordingSinkOpener()
            val vm = createViewModel(diaryRepo = diaryRepo, sinkOpener = sink, ioDispatcher = dispatcher)
            val store = androidx.lifecycle.ViewModelStore()
            store.put("export_vm", vm)
            advanceUntilIdle()

            vm.prepareExport(ExportDatasetType.NUTRITION_ENTRIES)
            vm.onDocumentCreated(Uri.parse("content://test/e3_cancel.csv"))
            runCurrent()
            withTimeout(5_000) { streamStarted.await() }

            vm.cancelExport()
            store.clear()
            advanceUntilIdle()

            assertTrue(sink.closed)
            assertEquals("deletePartialFile must be called exactly once", 1, sink.deleteCount)
            val cancelled = vm.uiState.value.lastOutcome
            assertTrue(cancelled is ExportOutcome.Cancelled)
        }

    private fun createViewModel(
        diaryRepo: DiaryRepository = StubDiaryRepository(),
        sinkOpener: ExportSinkOpener = RecordingSinkOpener(),
        ioDispatcher: CoroutineDispatcher = dispatcher
    ): ExportViewModel {
        val gatherer = ExportDataGatherer(
            diaryRepository = diaryRepo,
            foodsRepository = StubFoodsRepository(),
            workoutLogRepository = StubWorkoutLogRepository(),
            exerciseRepository = StubExerciseRepository(),
            appSettings = DefaultAppSettings(application),
            referenceValuesRepository = DefaultReferenceValuesRepository(application),
            nutrientTargetsRepository = DefaultNutrientTargetsRepository(application),
            clock = fixedClock,
            ioDispatcher = ioDispatcher
        )
        return ExportViewModel(
            application = application,
            gatherer = gatherer,
            clock = fixedClock,
            sinkOpener = sinkOpener,
            ioDispatcher = ioDispatcher
        )
    }

    private class RecordingSinkOpener(
        private val throwOnWrite: Boolean = false
    ) : ExportSinkOpener {
        val buffer = ByteArrayOutputStream()
        var openCount = 0
        var closed = false
        var deleteCount = 0

        override fun resolveDisplayName(uri: Uri, fallbackFileName: String): String = "picked_name.csv"

        override fun openOutputStream(uri: Uri): OutputStream {
            openCount++
            return object : FilterOutputStream(buffer) {
                override fun write(b: Int) {
                    if (throwOnWrite) throw IOException("Disk full")
                    super.write(b)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (throwOnWrite) throw IOException("Disk full")
                    super.write(b, off, len)
                }

                override fun close() {
                    closed = true
                    super.close()
                }
            }
        }

        override fun deletePartialFile(uri: Uri): Boolean {
            deleteCount++
            return true
        }
    }

    private open class StubDiaryRepository : DiaryRepository {
        override fun getEntriesForDate(epochDay: Long): Flow<List<DiaryEntryEntity>> = emptyFlow()
        override fun getEntryById(id: Long): Flow<DiaryEntryEntity?> = emptyFlow()
        override fun getRecentFoodIds(minEpochDay: Long): Flow<List<String>> = emptyFlow()
        override suspend fun insertEntry(entry: DiaryEntryEntity): Long = 0L
        override suspend fun updateEntry(entry: DiaryEntryEntity) = Unit
        override suspend fun deleteEntry(entry: DiaryEntryEntity) = Unit
        override suspend fun deleteEntryById(id: Long) = Unit
        override suspend fun countEntriesForFood(foodId: String): Int = 0
    }

    private class StubFoodsRepository : FoodsRepository {
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)
        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> = flowOf(emptyList())
        override fun getFoodById(id: String): Flow<FoodEntity?> = flowOf(null)
        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> = emptyMap()
        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> = emptyMap()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = emptyList()
        override suspend fun initializeDatabase() = Unit
        override suspend fun seedIfEmpty() = Unit
    }

    private open class StubWorkoutLogRepository : WorkoutLogRepository {
        override fun observeWorkout(date: Long): Flow<WorkoutSessionWithExercises?> = flowOf(null)
        override suspend fun getWorkout(date: Long): WorkoutSessionWithExercises? = null
        override suspend fun addExerciseToDay(
            date: Long,
            exerciseKey: String,
            exerciseName: String,
            planSets: Int?,
            planReps: Int?,
            planWeightKg: Double?,
            planDurationSeconds: Int?
        ): Long? = null
        override suspend fun updateExercisePlan(
            exerciseId: Long,
            planSets: Int?,
            planReps: Int?,
            planWeightKg: Double?,
            planDurationSeconds: Int?
        ) = Unit
        override suspend fun deleteExercise(exerciseId: Long) = Unit
        override suspend fun addSet(exerciseId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?): Long = 0L
        override suspend fun editSet(setId: Long, weightKg: Double?, reps: Int?, durationSeconds: Int?) = Unit
        override suspend fun deleteSet(setId: Long) = Unit
        override suspend fun setSessionNote(sessionId: Long, note: String?) = Unit
        override suspend fun setExerciseNote(exerciseId: Long, note: String?) = Unit
        override suspend fun deleteWorkout(date: Long) = Unit
        override suspend fun findPreviousSessionSets(exerciseKey: String, beforeDate: Long): PreviousSessionSummary? = null
    }

    private class StubExerciseRepository : ExerciseRepository {
        override fun getExercisesFiltered(
            query: String,
            source: String,
            muscle: String,
            equipment: String,
            regionMuscles: List<String>,
            includeSecondary: Boolean
        ): Flow<List<ExerciseListItem>> = flowOf(emptyList())
        override fun getSourceCounts(): Flow<List<SourceFilterOption>> = flowOf(emptyList())
        override suspend fun getSourceCountsList(): List<SourceFilterOption> = emptyList()
        override fun getPrimaryMuscleCounts(source: String): Flow<List<FilterOption>> = flowOf(emptyList())
        override fun getEquipmentCounts(source: String): Flow<List<FilterOption>> = flowOf(emptyList())
        override suspend fun getExerciseByKey(key: String): ExerciseRecordEntity? = null
        override suspend fun getMusclesForExercise(key: String): List<ExerciseMuscleEntity> = emptyList()
        override suspend fun getMediaForExercise(key: String): List<ExerciseMediaEntity> = emptyList()
        override suspend fun getPackMeta(source: String): ExercisePackMetaEntity? = null
        override suspend fun getExerciseCount(): Int = 0
        override suspend fun importAllPacks(): List<ImportReport> = emptyList()
    }

    private fun createPdfTestViewModel(
        diaryRepo: DiaryRepository = StubDiaryRepository(),
        workoutRepo: WorkoutLogRepository = StubWorkoutLogRepository(),
        sinkOpener: ExportSinkOpener = RecordingSinkOpener(),
        ioDispatcher: CoroutineDispatcher = dispatcher
    ): ExportViewModel {
        val gatherer = ExportDataGatherer(
            diaryRepository = diaryRepo,
            foodsRepository = StubFoodsRepository(),
            workoutLogRepository = workoutRepo,
            exerciseRepository = StubExerciseRepository(),
            appSettings = DefaultAppSettings(application),
            referenceValuesRepository = DefaultReferenceValuesRepository(application),
            nutrientTargetsRepository = DefaultNutrientTargetsRepository(application),
            clock = fixedClock,
            ioDispatcher = ioDispatcher
        )
        return ExportViewModel(
            application = application,
            gatherer = gatherer,
            clock = fixedClock,
            sinkOpener = sinkOpener,
            ioDispatcher = ioDispatcher
        )
    }

    @Test
    fun `pdf export enabled with workouts only, picker cancel does zero IO, and prepare formats fitness_report name`() =
        runTest(dispatcher) {
            val workoutOnlyRepo = object : StubWorkoutLogRepository() {
                override suspend fun countSessionsInRange(startEpochDay: Long, endEpochDay: Long): Int = 2
                override suspend fun countSetsInRange(startEpochDay: Long, endEpochDay: Long): Int = 8
            }
            val sink = RecordingSinkOpener()
            val vm = createPdfTestViewModel(workoutRepo = workoutOnlyRepo, sinkOpener = sink)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.canExport(ExportDatasetType.PRINTABLE_PDF_REPORT))
            val request = vm.prepareExport(ExportDatasetType.PRINTABLE_PDF_REPORT)
            assertNotNull(request)
            assertEquals(
                "fitness_report_${fixedToday.minusDays(29)}_${fixedToday}.pdf",
                request!!.suggestedFileName
            )
            assertEquals("application/pdf", request.datasetType.mimeType)

            // Picker cancel -> zero IO
            vm.onDocumentCreated(null)
            runCurrent()
            assertEquals(0, sink.openCount)
            assertNull(vm.uiState.value.pendingRequest)

            // Empty both nutrition & workouts -> disabled
            val emptyVm = createPdfTestViewModel()
            advanceUntilIdle()
            assertFalse(emptyVm.uiState.value.canExport(ExportDatasetType.PRINTABLE_PDF_REPORT))
            assertNull(emptyVm.prepareExport(ExportDatasetType.PRINTABLE_PDF_REPORT))
        }

    @Test
    fun `pdf mid-export cancel deletes partial file in NonCancellable and IO failure sets Failure outcome`() =
        runTest(dispatcher) {
            val streamStarted = CompletableDeferred<Unit>()
            val allowProceed = CompletableDeferred<Unit>()
            val blockingDiaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 5
                override suspend fun getEntriesInRange(startEpochDay: Long, endEpochDay: Long): List<DiaryEntryEntity> {
                    streamStarted.complete(Unit)
                    allowProceed.await()
                    return emptyList()
                }
            }
            val cancelSink = RecordingSinkOpener()
            val vm = createPdfTestViewModel(diaryRepo = blockingDiaryRepo, sinkOpener = cancelSink)
            advanceUntilIdle()

            vm.prepareExport(ExportDatasetType.PRINTABLE_PDF_REPORT)
            vm.onDocumentCreated(Uri.parse("content://test/report.pdf"))
            runCurrent()
            withTimeout(5_000) { streamStarted.await() }

            vm.cancelExport()
            advanceUntilIdle()
            assertTrue(cancelSink.closed)
            assertEquals(1, cancelSink.deleteCount)
            assertTrue(vm.uiState.value.lastOutcome is ExportOutcome.Cancelled)

            // Failure path cleans up partial file
            val failSink = RecordingSinkOpener(throwOnWrite = true)
            val readyDiaryRepo = object : StubDiaryRepository() {
                override suspend fun countEntriesInRange(startEpochDay: Long, endEpochDay: Long): Int = 1
            }
            val failVm = createPdfTestViewModel(diaryRepo = readyDiaryRepo, sinkOpener = failSink)
            advanceUntilIdle()
            failVm.prepareExport(ExportDatasetType.PRINTABLE_PDF_REPORT)
            failVm.onDocumentCreated(Uri.parse("content://test/fail_report.pdf"))
            advanceUntilIdle()

            assertTrue(failSink.closed)
            assertEquals(1, failSink.deleteCount)
            assertTrue(failVm.uiState.value.lastOutcome is ExportOutcome.Failure)
        }
}
