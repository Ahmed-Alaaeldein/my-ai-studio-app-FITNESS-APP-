package com.example.weight

import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.settings.domain.ActivityLevel
import com.example.settings.domain.BmrFormula
import com.example.settings.domain.HeightUnit
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightGoal
import com.example.settings.domain.WeightUnit
import com.example.settings.domain.calculateDailyTarget
import com.example.settings.ui.ProfileEnergyViewModel
import com.example.weight.domain.ProfileTargetMode
import com.example.weight.domain.WeightProfileLinkHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class WeightProfileLinkTest {

    private val completeProfile = ProfileSettings(
        sex = Sex.MALE,
        ageYears = 30,
        heightCm = 180.0,
        weightKg = 80.0,
        bmrFormula = BmrFormula.MIFFLIN_ST_JEOR,
        activityLevel = ActivityLevel.MODERATELY_ACTIVE,
        goal = WeightGoal.MAINTAIN,
        goalRateKgPerWeek = 0.5,
        weightUnit = WeightUnit.KG,
        heightUnit = HeightUnit.CM
    )

    @Test
    fun `derived target updates weight and kcal target`() {
        val appSettings = FakeWeightAppSettings(completeProfile)
        val oldTarget = calculateDailyTarget(completeProfile.toProfileData())!!.dailyTargetKcal.roundToInt()
        appSettings.setCalorieTargetKcal(oldTarget.toDouble())
        appSettings.setProfileSaved(false)

        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 76.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertEquals(ProfileTargetMode.DERIVED, prompt!!.targetMode)
        assertTrue(prompt.showKcalLine)
        assertTrue(prompt.shouldWriteCalorieTargetOnConfirm)
        assertEquals(oldTarget, prompt.storedTargetKcal)

        val expectedNew = calculateDailyTarget(completeProfile.copy(weightKg = 76.0).toProfileData())!!
            .dailyTargetKcal.roundToInt()
        assertEquals(expectedNew, prompt.calculatedNewTargetKcal)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)

        assertEquals(76.0, appSettings.profileSettings.value.weightKg!!, 0.0001)
        assertEquals(expectedNew.toDouble(), appSettings.calorieTargetKcal.value!!, 0.0001)
        assertTrue(appSettings.profileSaved.value)
    }

    @Test
    fun `derived matches TargetsViewModel calculation`() {
        val appSettings = FakeWeightAppSettings(completeProfile)
        val profileVm = ProfileEnergyViewModel(appSettings)
        profileVm.onSaveTargetClicked()

        val savedByProfileVm = appSettings.calorieTargetKcal.value!!.roundToInt()
        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 75.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertEquals(ProfileTargetMode.DERIVED, prompt!!.targetMode)
        assertEquals(savedByProfileVm, prompt.storedTargetKcal)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)

        val reEvaluatedProfileVm = ProfileEnergyViewModel(appSettings)
        val expectedAfterProfileChange = reEvaluatedProfileVm.uiState.value.calculatedTarget!!.roundToInt()
        assertEquals(expectedAfterProfileChange, appSettings.calorieTargetKcal.value!!.roundToInt())
    }

    @Test
    fun `custom target updates weight leaves kcal alone`() {
        val appSettings = FakeWeightAppSettings(completeProfile)
        appSettings.setCalorieTargetKcal(2100.0)
        appSettings.setProfileSaved(true)

        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 76.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertEquals(ProfileTargetMode.CUSTOM, prompt!!.targetMode)
        assertFalse(prompt.showKcalLine)
        assertFalse(prompt.shouldWriteCalorieTargetOnConfirm)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)

        assertEquals(76.0, appSettings.profileSettings.value.weightKg!!, 0.0001)
        assertEquals(2100.0, appSettings.calorieTargetKcal.value!!, 0.0001)
    }

    @Test
    fun `none target updates weight leaves kcal null`() {
        val appSettings = FakeWeightAppSettings(completeProfile)
        appSettings.setCalorieTargetKcal(null)

        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 76.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertEquals(ProfileTargetMode.NONE, prompt!!.targetMode)
        assertFalse(prompt.showKcalLine)
        assertFalse(prompt.shouldWriteCalorieTargetOnConfirm)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)

        assertEquals(76.0, appSettings.profileSettings.value.weightKg!!, 0.0001)
        assertNull(appSettings.calorieTargetKcal.value)
    }

    @Test
    fun `null calculation shows weight only no crash`() {
        val incomplete = ProfileSettings(ageYears = null, heightCm = null, weightKg = 80.0)
        val appSettings = FakeWeightAppSettings(incomplete)
        appSettings.setCalorieTargetKcal(null)

        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 75.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertFalse(prompt!!.showKcalLine)
        assertNull(prompt.calculatedNewTargetKcal)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)
        assertEquals(75.0, appSettings.profileSettings.value.weightKg!!, 0.0001)
    }

    @Test
    fun `unset profile weight complete shows kcal`() {
        val unsetWeightProfile = completeProfile.copy(weightKg = null)
        val appSettings = FakeWeightAppSettings(unsetWeightProfile)
        appSettings.setCalorieTargetKcal(null)

        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 78.0,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = appSettings.profileSettings.value,
            storedCalorieTargetKcal = appSettings.calorieTargetKcal.value
        )

        assertNotNull(prompt)
        assertTrue(prompt!!.isInitialSave)
        assertTrue(prompt.showKcalLine)
        assertNotNull(prompt.calculatedNewTargetKcal)
        assertFalse(prompt.shouldWriteCalorieTargetOnConfirm)

        WeightProfileLinkHelper.applyConfirmedUpdate(prompt, appSettings)
        assertEquals(78.0, appSettings.profileSettings.value.weightKg!!, 0.0001)
        assertNull(appSettings.calorieTargetKcal.value)
    }

    @Test
    fun `diff under half kg skips profile prompt`() {
        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 80.49,
            savedEpochDay = 20050L,
            latestEpochDay = 20050L,
            profileSettings = completeProfile,
            storedCalorieTargetKcal = 2500.0
        )
        assertNull(prompt)
    }

    @Test
    fun `non latest date skips profile prompt`() {
        val prompt = WeightProfileLinkHelper.evaluatePrompt(
            savedWeightKg = 74.0,
            savedEpochDay = 20045L,
            latestEpochDay = 20050L,
            profileSettings = completeProfile,
            storedCalorieTargetKcal = 2500.0
        )
        assertNull(prompt)
    }
}

internal class FakeWeightAppSettings(
    initialProfile: ProfileSettings = ProfileSettings()
) : AppSettings {
    private val _themeMode = MutableStateFlow(ThemeMode.LIGHT)
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    override fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }

    private val _profileSettings = MutableStateFlow(initialProfile)
    override val profileSettings: StateFlow<ProfileSettings> = _profileSettings.asStateFlow()
    override fun updateProfileSettings(settings: ProfileSettings) {
        _profileSettings.value = settings
    }

    private val _profileSaved = MutableStateFlow(false)
    override val profileSaved: StateFlow<Boolean> = _profileSaved.asStateFlow()
    override fun setProfileSaved(saved: Boolean) {
        _profileSaved.value = saved
    }

    private val _firstRunDone = MutableStateFlow(true)
    override val firstRunDone: StateFlow<Boolean> = _firstRunDone.asStateFlow()
    override fun setFirstRunDone(done: Boolean) {
        _firstRunDone.value = done
    }
    override fun isFirstRunDoneSync(): Boolean = _firstRunDone.value

    private val _calorieTargetKcal = MutableStateFlow<Double?>(null)
    override val calorieTargetKcal: StateFlow<Double?> = _calorieTargetKcal.asStateFlow()
    override fun setCalorieTargetKcal(target: Double?) {
        _calorieTargetKcal.value = target
    }

    private val _energyMigrationPromptDone = MutableStateFlow(false)
    override val energyMigrationPromptDone: StateFlow<Boolean> = _energyMigrationPromptDone.asStateFlow()
    override fun setEnergyMigrationPromptDone(done: Boolean) {
        _energyMigrationPromptDone.value = done
    }

    private val _foodSourceFilter = MutableStateFlow("ALL")
    override val foodSourceFilter: StateFlow<String> = _foodSourceFilter.asStateFlow()
    override fun setFoodSourceFilter(source: String) {
        _foodSourceFilter.value = source
    }

    private val _exerciseSourceFilter = MutableStateFlow("ALL")
    override val exerciseSourceFilter: StateFlow<String> = _exerciseSourceFilter.asStateFlow()
    override fun setExerciseSourceFilter(source: String) {
        _exerciseSourceFilter.value = source
    }

    private val _workoutsTabMode = MutableStateFlow(WorkoutsTabMode.LIBRARY)
    override val workoutsTabMode: StateFlow<WorkoutsTabMode> = _workoutsTabMode.asStateFlow()
    override fun setWorkoutsTabMode(mode: WorkoutsTabMode) {
        _workoutsTabMode.value = mode
    }

    private val _muscleMapCollapsed = MutableStateFlow(false)
    override val muscleMapCollapsed: StateFlow<Boolean> = _muscleMapCollapsed.asStateFlow()
    override fun setMuscleMapCollapsed(collapsed: Boolean) {
        _muscleMapCollapsed.value = collapsed
    }

    private val _muscleMapDisplayMode = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
    override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = _muscleMapDisplayMode.asStateFlow()
    override fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {
        _muscleMapDisplayMode.value = mode
    }

    private val _onlineBarcodeLookupEnabled = MutableStateFlow(true)
    override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = _onlineBarcodeLookupEnabled.asStateFlow()
    override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {
        _onlineBarcodeLookupEnabled.value = enabled
    }

    private val _muscleMappingMode = MutableStateFlow(MuscleMappingMode.GROUPS)
    override val muscleMappingMode: StateFlow<MuscleMappingMode> = _muscleMappingMode.asStateFlow()
    override fun setMuscleMappingMode(mode: MuscleMappingMode) {
        _muscleMappingMode.value = mode
    }
}
