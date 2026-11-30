package com.example.nutritiontrend

import com.example.nutritiontrend.data.NutritionTrendRepository
import com.example.nutritiontrend.domain.DailyNutritionTotals
import com.example.nutritiontrend.ui.NutritionTrendUiState
import com.example.nutritiontrend.ui.NutritionTrendViewModel
import com.example.nutritiontrend.ui.TrendWindow
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.settings.domain.ActivityLevel
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionTrendVmTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val fixedToday = LocalDate.of(2026, 11, 20)
    private val fixedEpochDay = fixedToday.toEpochDay()
    private val fixedClock: Clock = Clock.fixed(
        fixedToday.atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class CountingFakeNutritionTrendRepository(
        var delayMs: Long = 0L,
        var shouldFail: Boolean = false,
        var cancellationException: kotlinx.coroutines.CancellationException? = null,
        var totalsToReturn: List<DailyNutritionTotals> = emptyList()
    ) : NutritionTrendRepository {
        var callCount = 0
        var lastStartEpochDay: Long? = null
        var lastEndEpochDay: Long? = null

        override suspend fun loadDailyTotals(startEpochDay: Long, endEpochDay: Long): List<DailyNutritionTotals> {
            callCount++
            lastStartEpochDay = startEpochDay
            lastEndEpochDay = endEpochDay
            if (cancellationException != null) throw cancellationException!!
            if (delayMs > 0) delay(delayMs)
            if (shouldFail) throw RuntimeException("Simulated load failure")
            return totalsToReturn
        }
    }

    private class FakeAppSettings : AppSettings {
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) {}
        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) {}
        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) {}
        val _profileSettings = MutableStateFlow(ProfileSettings())
        override val profileSettings: StateFlow<ProfileSettings> = _profileSettings
        override fun updateProfileSettings(settings: ProfileSettings) { _profileSettings.value = settings }
        val _profileSaved = MutableStateFlow(false)
        override val profileSaved: StateFlow<Boolean> = _profileSaved
        override fun setProfileSaved(saved: Boolean) { _profileSaved.value = saved }
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setFirstRunDone(done: Boolean) {}
        override fun isFirstRunDoneSync(): Boolean = true
        val _calorieTargetKcal = MutableStateFlow<Double?>(null)
        override val calorieTargetKcal: StateFlow<Double?> = _calorieTargetKcal
        override fun setCalorieTargetKcal(target: Double?) { _calorieTargetKcal.value = target }
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setEnergyMigrationPromptDone(done: Boolean) {}
        override val workoutsTabMode: StateFlow<WorkoutsTabMode> = MutableStateFlow(WorkoutsTabMode.LIBRARY)
        override fun setWorkoutsTabMode(mode: WorkoutsTabMode) {}
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) {}
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {}
        override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
        override fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {}
        override val muscleMappingMode: StateFlow<MuscleMappingMode> = MutableStateFlow(MuscleMappingMode.GROUPS)
        override fun setMuscleMappingMode(mode: MuscleMappingMode) {}
    }

    @Test
    fun `init loads 30d range once for both windows`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(
            totalsToReturn = listOf(
                DailyNutritionTotals(fixedEpochDay - 5L, 2000.0, 100.0, 200.0, 50.0, 25.0, 0),
                DailyNutritionTotals(fixedEpochDay - 15L, 2200.0, 110.0, 220.0, 55.0, 30.0, 0)
            )
        )
        val settings = FakeAppSettings()
        val vm = NutritionTrendViewModel(repo, settings, fixedClock)

        val state = vm.uiState.value
        assertTrue("State should be Ready but was $state", state is NutritionTrendUiState.Ready)
        val ready = state as NutritionTrendUiState.Ready

        // Condition D4: exact arguments to loadDailyTotals
        assertEquals(1, repo.callCount)
        assertEquals(fixedEpochDay - 30L, repo.lastStartEpochDay)
        assertEquals(fixedEpochDay - 1L, repo.lastEndEpochDay)

        // Both windows available
        assertEquals(7, ready.trend7.windowDays)
        assertEquals(30, ready.trend30.windowDays)
        assertEquals(1, ready.trend7.loggedDays) // only day -5 is inside 7d window
        assertEquals(2, ready.trend30.loggedDays) // both day -5 and day -15 are inside 30d window
    }

    @Test
    fun `toggling window does not reload repository`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository()
        val settings = FakeAppSettings()
        val vm = NutritionTrendViewModel(repo, settings, fixedClock)

        assertEquals(1, repo.callCount)
        assertEquals(TrendWindow.DAYS_7, (vm.uiState.value as NutritionTrendUiState.Ready).selectedWindow)

        vm.onSelectWindow(TrendWindow.DAYS_30)
        assertEquals(TrendWindow.DAYS_30, (vm.uiState.value as NutritionTrendUiState.Ready).selectedWindow)
        assertEquals(1, repo.callCount) // No second query

        vm.onSelectWindow(TrendWindow.DAYS_7)
        assertEquals(TrendWindow.DAYS_7, (vm.uiState.value as NutritionTrendUiState.Ready).selectedWindow)
        assertEquals(1, repo.callCount) // Still no second query
    }

    @Test
    fun `error state allows retry to reload data`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(shouldFail = true)
        val settings = FakeAppSettings()
        val vm = NutritionTrendViewModel(repo, settings, fixedClock)

        assertTrue(vm.uiState.value is NutritionTrendUiState.Error)
        assertEquals(1, repo.callCount)

        repo.shouldFail = false
        vm.retry()

        assertTrue(vm.uiState.value is NutritionTrendUiState.Ready)
        assertEquals(2, repo.callCount)
    }

    @Test
    fun `cancelling scope leaves no error state`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(
            cancellationException = kotlinx.coroutines.CancellationException("Simulated cancellation")
        )
        val settings = FakeAppSettings()
        val vm = NutritionTrendViewModel(repo, settings, fixedClock)

        // CancellationException was rethrown and must NOT put the UI in Error state
        assertFalse(vm.uiState.value is NutritionTrendUiState.Error)
        assertEquals(NutritionTrendUiState.Loading, vm.uiState.value)
    }

    @Test
    fun `target absent gives null delta and no line`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(
            totalsToReturn = listOf(
                DailyNutritionTotals(fixedEpochDay - 1L, 2100.0, 100.0, 200.0, 50.0, 20.0, 0)
            )
        )
        val settings = FakeAppSettings()
        settings._calorieTargetKcal.value = null
        settings._profileSaved.value = false

        val vm = NutritionTrendViewModel(repo, settings, fixedClock)
        val ready = vm.uiState.value as NutritionTrendUiState.Ready

        assertNull(ready.targetKcal)
        assertNull(ready.activeTrend.targetDeltaKcal)
    }

    @Test
    fun `custom target present calculates target delta`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(
            totalsToReturn = listOf(
                DailyNutritionTotals(fixedEpochDay - 1L, 2100.0, 100.0, 200.0, 50.0, 20.0, 0)
            )
        )
        val settings = FakeAppSettings()
        settings._calorieTargetKcal.value = 2000.0 // Custom target

        val vm = NutritionTrendViewModel(repo, settings, fixedClock)
        val ready = vm.uiState.value as NutritionTrendUiState.Ready

        assertEquals(2000, ready.targetKcal)
        // 2100 - 2000 = +100
        assertEquals(100, ready.activeTrend.targetDeltaKcal)
        assertEquals(1, ready.activeTrend.daysAboveTarget)
    }

    @Test
    fun `profile target derived when custom target null`() = runTest(testDispatcher) {
        val repo = CountingFakeNutritionTrendRepository(
            totalsToReturn = listOf(
                DailyNutritionTotals(fixedEpochDay - 1L, 2500.0, 100.0, 200.0, 50.0, 20.0, 0)
            )
        )
        val settings = FakeAppSettings()
        settings._calorieTargetKcal.value = null
        settings._profileSaved.value = true
        settings._profileSettings.value = ProfileSettings(
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 30,
            sex = Sex.MALE,
            activityLevel = ActivityLevel.MODERATELY_ACTIVE,
            weightUnit = WeightUnit.KG
        )

        val vm = NutritionTrendViewModel(repo, settings, fixedClock)
        val ready = vm.uiState.value as NutritionTrendUiState.Ready

        assertNotNull(ready.targetKcal)
        assertTrue(ready.targetKcal!! > 0)
        assertNotNull(ready.activeTrend.targetDeltaKcal)
    }
}
