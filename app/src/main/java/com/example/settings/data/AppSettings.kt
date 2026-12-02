package com.example.settings.data

import android.content.Context
import android.content.SharedPreferences
import com.example.settings.domain.ActivityLevel
import com.example.settings.domain.BmrFormula
import com.example.settings.domain.HeightUnit
import com.example.settings.domain.ProfileData
import com.example.settings.domain.Sex
import com.example.settings.domain.WeightGoal
import com.example.settings.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    LIGHT,
    DARK
}

enum class WorkoutsTabMode {
    LIBRARY,
    WORKOUT,
    ROUTINES
}

enum class MuscleMapDisplayMode {
    MODE_2D,
    MODE_3D
}

enum class MuscleMappingMode {
    GROUPS,
    DETAILED
}


data class ProfileSettings(
    val sex: Sex = Sex.MALE,
    val ageYears: Int? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val bmrFormula: BmrFormula = BmrFormula.MIFFLIN_ST_JEOR,
    val activityLevel: ActivityLevel = ActivityLevel.SEDENTARY,
    val customActivityKcal: Double? = null,
    val goal: WeightGoal = WeightGoal.MAINTAIN,
    val goalRateKgPerWeek: Double = 0.5,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val heightUnit: HeightUnit = HeightUnit.CM
) {
    fun toProfileData(): ProfileData {
        return ProfileData(
            sex = sex,
            ageYears = ageYears,
            heightCm = heightCm,
            weightKg = weightKg,
            bodyFatPercent = bodyFatPercent,
            bmrFormula = bmrFormula,
            activityLevel = activityLevel,
            customActivityKcal = customActivityKcal,
            goal = goal,
            goalRateKgPerWeek = goalRateKgPerWeek
        )
    }
}

interface AppSettings {
    val themeMode: StateFlow<ThemeMode>
    fun setThemeMode(mode: ThemeMode)

    val profileSettings: StateFlow<ProfileSettings>
    fun updateProfileSettings(settings: ProfileSettings)

    val profileSaved: StateFlow<Boolean>
    fun setProfileSaved(saved: Boolean)

    val firstRunDone: StateFlow<Boolean>
    fun setFirstRunDone(done: Boolean)
    fun isFirstRunDoneSync(): Boolean

    val calorieTargetKcal: StateFlow<Double?>
    fun setCalorieTargetKcal(target: Double?)

    val energyMigrationPromptDone: StateFlow<Boolean>
    fun setEnergyMigrationPromptDone(done: Boolean)

    val foodSourceFilter: StateFlow<String>
    fun setFoodSourceFilter(source: String)

    val exerciseSourceFilter: StateFlow<String>
    fun setExerciseSourceFilter(source: String)

    val workoutsTabMode: StateFlow<WorkoutsTabMode>
    fun setWorkoutsTabMode(mode: WorkoutsTabMode)

    val muscleMapCollapsed: StateFlow<Boolean>
    fun setMuscleMapCollapsed(collapsed: Boolean)

    val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode>
        get() = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
    fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {}

    val onlineBarcodeLookupEnabled: StateFlow<Boolean>
    fun setOnlineBarcodeLookupEnabled(enabled: Boolean)

    val muscleMappingMode: StateFlow<MuscleMappingMode>
        get() = MutableStateFlow(MuscleMappingMode.GROUPS)
    fun setMuscleMappingMode(mode: MuscleMappingMode) {}

    val restTimerAutoStart: StateFlow<Boolean>
        get() = MutableStateFlow(true)
    fun setRestTimerAutoStart(enabled: Boolean) {}

    val restTimerDefaultSeconds: StateFlow<Int>
        get() = MutableStateFlow(DEFAULT_REST_TIMER_SECONDS)
    fun setRestTimerDefaultSeconds(seconds: Int) {}

    val restTimerVibrate: StateFlow<Boolean>
        get() = MutableStateFlow(true)
    fun setRestTimerVibrate(enabled: Boolean) {}

    companion object {
        const val REST_TIMER_MIN_SECONDS = 15
        const val REST_TIMER_MAX_SECONDS = 600
        const val REST_TIMER_STEP_SECONDS = 15
        const val DEFAULT_REST_TIMER_SECONDS = 90

        fun normalizeRestTimerSeconds(rawSeconds: Int): Int {
            val clamped = rawSeconds.coerceIn(REST_TIMER_MIN_SECONDS, REST_TIMER_MAX_SECONDS)
            return (((clamped + 7) / REST_TIMER_STEP_SECONDS) * REST_TIMER_STEP_SECONDS)
                .coerceIn(REST_TIMER_MIN_SECONDS, REST_TIMER_MAX_SECONDS)
        }
    }
}

class DefaultAppSettings internal constructor(
    private val prefs: SharedPreferences
) : AppSettings {
    constructor(context: Context) : this(
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    )

    private val initialTheme: ThemeMode = run {
        val saved = prefs.getString(KEY_THEME_MODE, ThemeMode.LIGHT.name)
        try {
            ThemeMode.valueOf(saved ?: ThemeMode.LIGHT.name)
        } catch (_: Exception) {
            ThemeMode.LIGHT
        }
    }

    private val _themeMode = MutableStateFlow(initialTheme)
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _profileSettings = MutableStateFlow(loadProfileSettings())
    override val profileSettings: StateFlow<ProfileSettings> = _profileSettings.asStateFlow()

    private val _profileSaved = MutableStateFlow(prefs.getBoolean(KEY_PROFILE_SAVED, false))
    override val profileSaved: StateFlow<Boolean> = _profileSaved.asStateFlow()

    private val _firstRunDone = MutableStateFlow(prefs.getBoolean(KEY_FIRST_RUN_DONE, false))
    override val firstRunDone: StateFlow<Boolean> = _firstRunDone.asStateFlow()

    private val _calorieTargetKcal = MutableStateFlow(loadCalorieTarget())
    override val calorieTargetKcal: StateFlow<Double?> = _calorieTargetKcal.asStateFlow()

    private val _energyMigrationPromptDone = MutableStateFlow(prefs.getBoolean(KEY_ENERGY_MIGRATION_PROMPT_DONE, false))
    override val energyMigrationPromptDone: StateFlow<Boolean> = _energyMigrationPromptDone.asStateFlow()

    private val _foodSourceFilter = MutableStateFlow(prefs.getString(KEY_FOOD_SOURCE_FILTER, "ALL") ?: "ALL")
    override val foodSourceFilter: StateFlow<String> = _foodSourceFilter.asStateFlow()

    override fun setFoodSourceFilter(source: String) {
        prefs.edit().putString(KEY_FOOD_SOURCE_FILTER, source).apply()
        _foodSourceFilter.value = source
    }

    private val _exerciseSourceFilter = MutableStateFlow(prefs.getString(KEY_EXERCISE_SOURCE_FILTER, "ALL") ?: "ALL")
    override val exerciseSourceFilter: StateFlow<String> = _exerciseSourceFilter.asStateFlow()

    override fun setExerciseSourceFilter(source: String) {
        prefs.edit().putString(KEY_EXERCISE_SOURCE_FILTER, source).apply()
        _exerciseSourceFilter.value = source
    }

    private val initialWorkoutsTabMode: WorkoutsTabMode = run {
        val saved = prefs.getString(KEY_WORKOUTS_TAB_MODE, WorkoutsTabMode.LIBRARY.name)
        try {
            WorkoutsTabMode.valueOf(saved ?: WorkoutsTabMode.LIBRARY.name)
        } catch (_: Exception) {
            WorkoutsTabMode.LIBRARY
        }
    }
    private val _workoutsTabMode = MutableStateFlow(initialWorkoutsTabMode)
    override val workoutsTabMode: StateFlow<WorkoutsTabMode> = _workoutsTabMode.asStateFlow()

    override fun setWorkoutsTabMode(mode: WorkoutsTabMode) {
        _workoutsTabMode.value = mode
        prefs.edit().putString(KEY_WORKOUTS_TAB_MODE, mode.name).apply()
    }

    private val _muscleMapCollapsed = MutableStateFlow(prefs.getBoolean(KEY_MUSCLE_MAP_COLLAPSED, false))
    override val muscleMapCollapsed: StateFlow<Boolean> = _muscleMapCollapsed.asStateFlow()

    override fun setMuscleMapCollapsed(collapsed: Boolean) {
        _muscleMapCollapsed.value = collapsed
        prefs.edit().putBoolean(KEY_MUSCLE_MAP_COLLAPSED, collapsed).apply()
    }

    private val initialMuscleMapDisplayMode: MuscleMapDisplayMode = run {
        val saved = prefs.getString(KEY_MUSCLE_MAP_DISPLAY_MODE, MuscleMapDisplayMode.MODE_2D.name)
        try {
            MuscleMapDisplayMode.valueOf(saved ?: MuscleMapDisplayMode.MODE_2D.name)
        } catch (_: Exception) {
            MuscleMapDisplayMode.MODE_2D
        }
    }
    private val _muscleMapDisplayMode = MutableStateFlow(initialMuscleMapDisplayMode)
    override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = _muscleMapDisplayMode.asStateFlow()

    override fun setMuscleMapDisplayMode(mode: MuscleMapDisplayMode) {
        if (_muscleMapDisplayMode.value == mode) return
        _muscleMapDisplayMode.value = mode
        prefs.edit().putString(KEY_MUSCLE_MAP_DISPLAY_MODE, mode.name).apply()
    }

    private val _onlineBarcodeLookupEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_ONLINE_BARCODE_LOOKUP_ENABLED, true)
    )
    override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = _onlineBarcodeLookupEnabled.asStateFlow()

    override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {
        _onlineBarcodeLookupEnabled.value = enabled
        prefs.edit().putBoolean(KEY_ONLINE_BARCODE_LOOKUP_ENABLED, enabled).apply()
    }

    private val initialMuscleMappingMode: MuscleMappingMode = run {
        val saved = prefs.getString(KEY_MUSCLE_MAPPING_MODE, MuscleMappingMode.GROUPS.name)
        try {
            MuscleMappingMode.valueOf(saved ?: MuscleMappingMode.GROUPS.name)
        } catch (_: Exception) {
            MuscleMappingMode.GROUPS
        }
    }
    private val _muscleMappingMode = MutableStateFlow(initialMuscleMappingMode)
    override val muscleMappingMode: StateFlow<MuscleMappingMode> = _muscleMappingMode.asStateFlow()

    override fun setMuscleMappingMode(mode: MuscleMappingMode) {
        if (_muscleMappingMode.value == mode) return
        _muscleMappingMode.value = mode
        prefs.edit().putString(KEY_MUSCLE_MAPPING_MODE, mode.name).apply()
    }

    private val _restTimerAutoStart = MutableStateFlow(
        prefs.getBoolean(KEY_REST_TIMER_AUTO_START, true)
    )
    override val restTimerAutoStart: StateFlow<Boolean> = _restTimerAutoStart.asStateFlow()

    override fun setRestTimerAutoStart(enabled: Boolean) {
        _restTimerAutoStart.value = enabled
        prefs.edit().putBoolean(KEY_REST_TIMER_AUTO_START, enabled).apply()
    }

    private val _restTimerDefaultSeconds = MutableStateFlow(
        AppSettings.normalizeRestTimerSeconds(
            prefs.getInt(KEY_REST_TIMER_DEFAULT_SECONDS, AppSettings.DEFAULT_REST_TIMER_SECONDS)
        )
    )
    override val restTimerDefaultSeconds: StateFlow<Int> = _restTimerDefaultSeconds.asStateFlow()

    override fun setRestTimerDefaultSeconds(seconds: Int) {
        val normalized = AppSettings.normalizeRestTimerSeconds(seconds)
        _restTimerDefaultSeconds.value = normalized
        prefs.edit().putInt(KEY_REST_TIMER_DEFAULT_SECONDS, normalized).apply()
    }

    private val _restTimerVibrate = MutableStateFlow(
        prefs.getBoolean(KEY_REST_TIMER_VIBRATE, true)
    )
    override val restTimerVibrate: StateFlow<Boolean> = _restTimerVibrate.asStateFlow()

    override fun setRestTimerVibrate(enabled: Boolean) {
        _restTimerVibrate.value = enabled
        prefs.edit().putBoolean(KEY_REST_TIMER_VIBRATE, enabled).apply()
    }

    override fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    override fun updateProfileSettings(settings: ProfileSettings) {
        _profileSettings.value = settings
        prefs.edit()
            .putString(KEY_SEX, settings.sex.name)
            .putInt(KEY_AGE, settings.ageYears ?: -1)
            .putFloat(KEY_HEIGHT_CM, settings.heightCm?.toFloat() ?: -1f)
            .putFloat(KEY_WEIGHT_KG, settings.weightKg?.toFloat() ?: -1f)
            .putFloat(KEY_BODY_FAT, settings.bodyFatPercent?.toFloat() ?: -1f)
            .putString(KEY_BMR_FORMULA, settings.bmrFormula.name)
            .putString(KEY_ACTIVITY_LEVEL, settings.activityLevel.name)
            .putFloat(KEY_CUSTOM_ACTIVITY_KCAL, settings.customActivityKcal?.toFloat() ?: -1f)
            .putString(KEY_GOAL, settings.goal.name)
            .putFloat(KEY_GOAL_RATE, settings.goalRateKgPerWeek.toFloat())
            .putString(KEY_WEIGHT_UNIT, settings.weightUnit.name)
            .putString(KEY_HEIGHT_UNIT, settings.heightUnit.name)
            .apply()
    }

    override fun setProfileSaved(saved: Boolean) {
        _profileSaved.value = saved
        prefs.edit().putBoolean(KEY_PROFILE_SAVED, saved).apply()
    }

    override fun setFirstRunDone(done: Boolean) {
        _firstRunDone.value = done
        prefs.edit().putBoolean(KEY_FIRST_RUN_DONE, done).apply()
    }

    override fun isFirstRunDoneSync(): Boolean {
        return prefs.getBoolean(KEY_FIRST_RUN_DONE, false)
    }

    override fun setCalorieTargetKcal(target: Double?) {
        _calorieTargetKcal.value = target
        if (target != null) {
            prefs.edit().putFloat(KEY_CALORIE_TARGET, target.toFloat()).apply()
        } else {
            prefs.edit().remove(KEY_CALORIE_TARGET).apply()
        }
    }

    override fun setEnergyMigrationPromptDone(done: Boolean) {
        _energyMigrationPromptDone.value = done
        prefs.edit().putBoolean(KEY_ENERGY_MIGRATION_PROMPT_DONE, done).apply()
    }

    private fun loadCalorieTarget(): Double? {
        return if (prefs.contains(KEY_CALORIE_TARGET)) {
            val v = prefs.getFloat(KEY_CALORIE_TARGET, -1f)
            if (v > 0f) v.toDouble() else null
        } else {
            null
        }
    }

    private fun loadProfileSettings(): ProfileSettings {
        // Remove legacy activity scale key if still present
        if (prefs.contains(KEY_LEGACY_ACTIVITY_SCALE)) {
            prefs.edit().remove(KEY_LEGACY_ACTIVITY_SCALE).apply()
        }

        val sexStr = prefs.getString(KEY_SEX, Sex.MALE.name)
        val sex = try { Sex.valueOf(sexStr ?: Sex.MALE.name) } catch (_: Exception) { Sex.MALE }

        val age = prefs.getInt(KEY_AGE, -1).let { if (it > 0) it else null }
        val height = prefs.getFloat(KEY_HEIGHT_CM, -1f).let { if (it > 0f) it.toDouble() else null }
        val weight = prefs.getFloat(KEY_WEIGHT_KG, -1f).let { if (it > 0f) it.toDouble() else null }
        val bodyFat = prefs.getFloat(KEY_BODY_FAT, -1f).let { if (it > 0f) it.toDouble() else null }

        val bmrStr = prefs.getString(KEY_BMR_FORMULA, BmrFormula.MIFFLIN_ST_JEOR.name)
        val bmr = try { BmrFormula.valueOf(bmrStr ?: BmrFormula.MIFFLIN_ST_JEOR.name) } catch (_: Exception) { BmrFormula.MIFFLIN_ST_JEOR }

        val levelStr = prefs.getString(KEY_ACTIVITY_LEVEL, ActivityLevel.SEDENTARY.name)
        val level = when (levelStr) {
            "NO_ACTIVITY" -> ActivityLevel.NO_ACTIVITY
            "SEDENTARY" -> ActivityLevel.SEDENTARY
            "LIGHTLY_ACTIVE" -> ActivityLevel.LIGHTLY_ACTIVE
            "MODERATELY_ACTIVE" -> ActivityLevel.MODERATELY_ACTIVE
            "VERY_ACTIVE", "EXTRA_ACTIVE" -> ActivityLevel.VERY_ACTIVE
            "CUSTOM" -> ActivityLevel.CUSTOM
            else -> ActivityLevel.SEDENTARY
        }

        val customKcal = prefs.getFloat(KEY_CUSTOM_ACTIVITY_KCAL, -1f).let { if (it >= 0f) it.toDouble() else null }

        val goalStr = prefs.getString(KEY_GOAL, WeightGoal.MAINTAIN.name)
        val goal = try { WeightGoal.valueOf(goalStr ?: WeightGoal.MAINTAIN.name) } catch (_: Exception) { WeightGoal.MAINTAIN }

        val goalRate = prefs.getFloat(KEY_GOAL_RATE, 0.5f).toDouble()

        val weightUnitStr = prefs.getString(KEY_WEIGHT_UNIT, WeightUnit.KG.name)
        val weightUnit = try { WeightUnit.valueOf(weightUnitStr ?: WeightUnit.KG.name) } catch (_: Exception) { WeightUnit.KG }

        val heightUnitStr = prefs.getString(KEY_HEIGHT_UNIT, HeightUnit.CM.name)
        val heightUnit = try { HeightUnit.valueOf(heightUnitStr ?: HeightUnit.CM.name) } catch (_: Exception) { HeightUnit.CM }

        return ProfileSettings(
            sex = sex,
            ageYears = age,
            heightCm = height,
            weightKg = weight,
            bodyFatPercent = bodyFat,
            bmrFormula = bmr,
            activityLevel = level,
            customActivityKcal = customKcal,
            goal = goal,
            goalRateKgPerWeek = goalRate,
            weightUnit = weightUnit,
            heightUnit = heightUnit
        )
    }

    companion object {
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PROFILE_SAVED = "profile_saved"
        private const val KEY_FIRST_RUN_DONE = "first_run_done"
        private const val KEY_CALORIE_TARGET = "calorie_target_kcal"
        private const val KEY_ENERGY_MIGRATION_PROMPT_DONE = "energy_migration_prompt_done"
        private const val KEY_FOOD_SOURCE_FILTER = "food_source_filter"
        private const val KEY_EXERCISE_SOURCE_FILTER = "exercise_source_filter"
        private const val KEY_WORKOUTS_TAB_MODE = "workouts_tab_mode"
        private const val KEY_MUSCLE_MAP_COLLAPSED = "muscle_map_collapsed"
        private const val KEY_MUSCLE_MAP_DISPLAY_MODE = "muscle_map_display_mode"
        private const val KEY_ONLINE_BARCODE_LOOKUP_ENABLED = "online_barcode_lookup_enabled"
        private const val KEY_MUSCLE_MAPPING_MODE = "muscle_mapping_mode"
        private const val KEY_REST_TIMER_AUTO_START = "rest_timer_auto_start"
        private const val KEY_REST_TIMER_DEFAULT_SECONDS = "rest_timer_default_seconds"
        private const val KEY_REST_TIMER_VIBRATE = "rest_timer_vibrate"

        private const val KEY_SEX = "profile_sex"
        private const val KEY_AGE = "profile_age"
        private const val KEY_HEIGHT_CM = "profile_height_cm"
        private const val KEY_WEIGHT_KG = "profile_weight_kg"
        private const val KEY_BODY_FAT = "profile_body_fat"
        private const val KEY_BMR_FORMULA = "profile_bmr_formula"
        private const val KEY_LEGACY_ACTIVITY_SCALE = "profile_activity_scale"
        private const val KEY_ACTIVITY_LEVEL = "profile_activity_level"
        private const val KEY_CUSTOM_ACTIVITY_KCAL = "profile_custom_activity_kcal"
        private const val KEY_GOAL = "profile_goal"
        private const val KEY_GOAL_RATE = "profile_goal_rate"
        private const val KEY_WEIGHT_UNIT = "profile_weight_unit"
        private const val KEY_HEIGHT_UNIT = "profile_height_unit"
    }
}
