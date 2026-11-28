package com.example.settings.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyCalculatorTest {

    private val tolerance = 0.01

    @Test
    fun mifflinStJeor_male_handComputedValue() {
        // Male: 70 kg, 175 cm, 30 years -> 10*70 + 6.25*175 - 5*30 + 5 = 1648.75
        val bmr = calculateBmr(
            formula = BmrFormula.MIFFLIN_ST_JEOR,
            sex = Sex.MALE,
            weightKg = 70.0,
            heightCm = 175.0,
            ageYears = 30
        )
        assertNotNull(bmr)
        assertEquals(1648.75, bmr!!, tolerance)
    }

    @Test
    fun mifflinStJeor_female_handComputedValue() {
        // Female: 60 kg, 165 cm, 28 years -> 10*60 + 6.25*165 - 5*28 - 161 = 1330.25
        val bmr = calculateBmr(
            formula = BmrFormula.MIFFLIN_ST_JEOR,
            sex = Sex.FEMALE,
            weightKg = 60.0,
            heightCm = 165.0,
            ageYears = 28
        )
        assertNotNull(bmr)
        assertEquals(1330.25, bmr!!, tolerance)
    }

    @Test
    fun katchMcArdle_validBodyFat_handComputedValues() {
        // 80 kg, 15% fat -> LBM = 68.0 kg -> 370 + 21.6*68 = 1838.80
        val bmr1 = calculateBmr(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.MALE,
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 25,
            bodyFatPercent = 15.0
        )
        assertNotNull(bmr1)
        assertEquals(1838.80, bmr1!!, tolerance)

        // 70 kg, 20% fat -> LBM = 56.0 kg -> 370 + 21.6*56 = 1579.60
        val bmr2 = calculateBmr(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.FEMALE, // sex ignored in Katch-McArdle
            weightKg = 70.0,
            heightCm = 170.0,
            ageYears = 35,
            bodyFatPercent = 20.0
        )
        assertNotNull(bmr2)
        assertEquals(1579.60, bmr2!!, tolerance)
    }

    @Test
    fun katchMcArdle_missingOrInvalidBodyFat_returnsNull() {
        // Missing body fat
        val bmrNull = calculateBmr(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.MALE,
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 25,
            bodyFatPercent = null
        )
        assertNull(bmrNull)

        // Below minimum (2.9%)
        val bmrLow = calculateBmr(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.MALE,
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 25,
            bodyFatPercent = 2.9
        )
        assertNull(bmrLow)

        // Above maximum (60.1%)
        val bmrHigh = calculateBmr(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.MALE,
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 25,
            bodyFatPercent = 60.1
        )
        assertNull(bmrHigh)
    }

    @Test
    fun sixActivityTiers_handComputedValues() {
        val baseProfile = ProfileData(
            sex = Sex.MALE,
            weightKg = 70.0,
            heightCm = 175.0,
            ageYears = 30 // BMR = 1648.75
        )

        // NO_ACTIVITY: 1648.75 * 1.0 = 1648.75
        val resNoAct = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.NO_ACTIVITY))!!
        assertEquals(1648.75, resNoAct.bmr, tolerance)
        assertEquals(1.0, resNoAct.multiplier, tolerance)
        assertEquals(1648.75, resNoAct.tdee, tolerance)
        assertEquals(0.0, resNoAct.activityKcal, tolerance)

        // SEDENTARY: 1648.75 * 1.2 = 1978.50
        val resSed = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.SEDENTARY))!!
        assertEquals(1648.75, resSed.bmr, tolerance)
        assertEquals(1.2, resSed.multiplier, tolerance)
        assertEquals(1978.50, resSed.tdee, tolerance)
        assertEquals(329.75, resSed.activityKcal, tolerance)

        // LIGHTLY_ACTIVE: 1648.75 * 1.375 = 2267.03125 -> 2267.03
        val resLight = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.LIGHTLY_ACTIVE))!!
        assertEquals(1.375, resLight.multiplier, tolerance)
        assertEquals(2267.03, resLight.tdee, tolerance)
        assertEquals(618.28, resLight.activityKcal, tolerance)

        // MODERATELY_ACTIVE: 1648.75 * 1.5 = 2473.125 -> 2473.13
        val resMod = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.MODERATELY_ACTIVE))!!
        assertEquals(1.5, resMod.multiplier, tolerance)
        assertEquals(2473.13, resMod.tdee, tolerance)
        assertEquals(824.38, resMod.activityKcal, tolerance)

        // VERY_ACTIVE: 1648.75 * 1.9 = 3132.625 -> 3132.63
        val resVery = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.VERY_ACTIVE))!!
        assertEquals(1.9, resVery.multiplier, tolerance)
        assertEquals(3132.63, resVery.tdee, tolerance)
        assertEquals(1483.88, resVery.activityKcal, tolerance)

        // CUSTOM 500: 1648.75 + 500 = 2148.75
        val resCustom = calculateEnergy(baseProfile.copy(activityLevel = ActivityLevel.CUSTOM, customActivityKcal = 500.0))!!
        assertEquals(1648.75, resCustom.bmr, tolerance)
        assertEquals(500.0, resCustom.activityKcal, tolerance)
        assertEquals(2148.75, resCustom.tdee, tolerance)
    }

    @Test
    fun trackerSyncedCalories_placeholderBehavior() {
        val baseProfile = ProfileData(
            sex = Sex.MALE,
            weightKg = 70.0,
            heightCm = 175.0,
            ageYears = 30, // BMR = 1648.75
            activityLevel = ActivityLevel.SEDENTARY
        )

        // Default 0.0 trackerSyncedCalories leaves result unchanged
        val resDefault = calculateEnergy(baseProfile)!!
        assertEquals(1978.50, resDefault.tdee, tolerance)
        assertEquals(0.0, resDefault.trackerSyncedCalories, tolerance)

        // Passing 300.0 adds on top of TDEE (1978.50 + 300.0 = 2278.50)
        val resWithTracker = calculateEnergy(baseProfile, trackerSyncedCalories = 300.0)!!
        assertEquals(2278.50, resWithTracker.tdee, tolerance)
        assertEquals(300.0, resWithTracker.trackerSyncedCalories, tolerance)

        // With Custom activity
        val customProfile = baseProfile.copy(activityLevel = ActivityLevel.CUSTOM, customActivityKcal = 400.0)
        val resCustomDefault = calculateEnergy(customProfile)!!
        assertEquals(2048.75, resCustomDefault.tdee, tolerance)

        val resCustomTracker = calculateEnergy(customProfile, trackerSyncedCalories = 250.0)!!
        assertEquals(2298.75, resCustomTracker.tdee, tolerance)
    }

    @Test
    fun migrationMapping_legacyValuesHandled() {
        // Pure mapping function mirroring AppSettings.loadProfileSettings
        fun mapActivityLevel(levelStr: String?): ActivityLevel {
            return when (levelStr) {
                "NO_ACTIVITY" -> ActivityLevel.NO_ACTIVITY
                "SEDENTARY" -> ActivityLevel.SEDENTARY
                "LIGHTLY_ACTIVE" -> ActivityLevel.LIGHTLY_ACTIVE
                "MODERATELY_ACTIVE" -> ActivityLevel.MODERATELY_ACTIVE
                "VERY_ACTIVE", "EXTRA_ACTIVE" -> ActivityLevel.VERY_ACTIVE
                "CUSTOM" -> ActivityLevel.CUSTOM
                else -> ActivityLevel.SEDENTARY
            }
        }

        assertEquals(ActivityLevel.VERY_ACTIVE, mapActivityLevel("EXTRA_ACTIVE"))
        assertEquals(ActivityLevel.VERY_ACTIVE, mapActivityLevel("VERY_ACTIVE"))
        assertEquals(ActivityLevel.SEDENTARY, mapActivityLevel("GARBAGE_VALUE"))
        assertEquals(ActivityLevel.SEDENTARY, mapActivityLevel(null))
        assertEquals(ActivityLevel.SEDENTARY, mapActivityLevel(""))
        assertEquals(ActivityLevel.NO_ACTIVITY, mapActivityLevel("NO_ACTIVITY"))
    }

    @Test
    fun shouldShowEnergyMigrationPrompt_decisionLogic() {
        // Already done -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = true,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2200.0
            )
        )

        // Profile not saved -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = false,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2200.0
            )
        )

        // Saved target is null -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = null,
                freshCalculatedTarget = 2200.0
            )
        )

        // Fresh calculated target is null -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = null
            )
        )

        // Exactly same target -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2000.0
            )
        )

        // Rounded difference < 1 kcal (e.g. 2000.0 vs 2000.4) -> false
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2000.4
            )
        )

        // Differs by >= 1 kcal -> true
        assertTrue(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2001.0
            )
        )

        // Differs downwards by >= 1 kcal -> true
        assertTrue(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = false,
                profileSaved = true,
                savedCalorieTarget = 2473.0,
                freshCalculatedTarget = 2390.0
            )
        )
    }

    @Test
    fun shouldShowEnergyMigrationPrompt_targetSavedOrReset_suppressesPrompt() {
        // When user saves or resets target in this build, migrationAlreadyDone is set to true.
        // Even if targets differ significantly (e.g. 2000 vs 2500), prompt is strictly suppressed.
        assertFalse(
            shouldShowEnergyMigrationPrompt(
                migrationAlreadyDone = true,
                profileSaved = true,
                savedCalorieTarget = 2000.0,
                freshCalculatedTarget = 2500.0
            )
        )
    }

    @Test
    fun customActivity_handComputedValueAndBoundaries() {
        val baseProfile = ProfileData(
            sex = Sex.MALE,
            weightKg = 70.0,
            heightCm = 175.0,
            ageYears = 30, // BMR = 1648.75
            activityLevel = ActivityLevel.CUSTOM,
            customActivityKcal = 500.0
        )

        val res = calculateEnergy(baseProfile)!!
        assertEquals(1648.75, res.bmr, tolerance)
        assertEquals(500.0, res.activityKcal, tolerance)
        assertEquals(2148.75, res.tdee, tolerance)

        // 0 kcal boundary
        val resZero = calculateEnergy(baseProfile.copy(customActivityKcal = 0.0))!!
        assertEquals(1648.75, resZero.tdee, tolerance)

        // 5000 kcal boundary
        val resMax = calculateEnergy(baseProfile.copy(customActivityKcal = 5000.0))!!
        assertEquals(6648.75, resMax.tdee, tolerance)

        // Negative -> null
        assertNull(calculateEnergy(baseProfile.copy(customActivityKcal = -1.0)))

        // Above 5000 -> null
        assertNull(calculateEnergy(baseProfile.copy(customActivityKcal = 5001.0)))
    }

    @Test
    fun calculateDailyTarget_allEightRates_gainAndLose() {
        // TDEE = 2200.0 kcal, BMR = 1600.0 kcal
        // We construct a profile with BMR = 1600 (e.g. Male: 70kg, 167.2cm, 30y -> 700 + 1045 - 150 + 5 = 1600)
        // with custom activity 600 kcal -> TDEE = 2200.0 kcal
        val profile = ProfileData(
            sex = Sex.MALE,
            weightKg = 70.0,
            heightCm = 167.2,
            ageYears = 30,
            activityLevel = ActivityLevel.CUSTOM,
            customActivityKcal = 600.0
        )

        val rates = listOf(0.125, 0.25, 0.375, 0.5, 0.625, 0.75, 0.875, 1.0)
        val expectedGain = listOf(2337.5, 2475.0, 2612.5, 2750.0, 2887.5, 3025.0, 3162.5, 3300.0)
        val expectedLose = listOf(2062.5, 1925.0, 1787.5, 1650.0, 1512.5, 1375.0, 1237.5, 1100.0)

        // MAINTAIN
        val maintainRes = calculateDailyTarget(profile, WeightGoal.MAINTAIN)!!
        assertEquals(2200.0, maintainRes.dailyTargetKcal, tolerance)
        assertEquals(0.0, maintainRes.goalAdjustmentKcal, tolerance)
        assertFalse(maintainRes.isBelowBmr)

        for (i in rates.indices) {
            val rate = rates[i]

            // GAIN
            val gainRes = calculateDailyTarget(profile, WeightGoal.GAIN, rate)!!
            assertEquals(expectedGain[i], gainRes.dailyTargetKcal, tolerance)
            assertEquals(rate * 1100.0, gainRes.goalAdjustmentKcal, tolerance)
            assertFalse(gainRes.isBelowBmr)

            // LOSE
            val loseRes = calculateDailyTarget(profile, WeightGoal.LOSE, rate)!!
            assertEquals(expectedLose[i], loseRes.dailyTargetKcal, tolerance)
            assertEquals(-1.0 * rate * 1100.0, loseRes.goalAdjustmentKcal, tolerance)

            // Safety check: BMR is 1600.0. Rates >= 0.625 result in targets < 1600.0
            if (loseRes.dailyTargetKcal < 1600.0) {
                assertTrue("Rate $rate should trigger isBelowBmr", loseRes.isBelowBmr)
            } else {
                assertFalse("Rate $rate should not trigger isBelowBmr", loseRes.isBelowBmr)
            }
        }
    }

    @Test
    fun validationBoundaries_preventInvalidCalculations() {
        // Underage: age 17 -> null
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 175.0, 17))
        // Age 18 -> valid
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 175.0, 18))
        // Age 100 -> valid
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 175.0, 100))
        // Age 101 -> null
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 175.0, 101))

        // Height bounds (120..230)
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 119.9, 30))
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 120.0, 30))
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 230.0, 30))
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 70.0, 230.1, 30))

        // Weight bounds (30..300)
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 29.9, 175.0, 30))
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 30.0, 175.0, 30))
        assertNotNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 300.0, 175.0, 30))
        assertNull(calculateBmr(BmrFormula.MIFFLIN_ST_JEOR, Sex.MALE, 300.1, 175.0, 30))
    }

    @Test
    fun unitConverters_bidirectionalAccuracy() {
        // Weight: 70 kg -> 154.32 lb
        val lb = UnitConverters.kgToLb(70.0)
        assertEquals(154.32, lb, 0.05)
        val kg = UnitConverters.lbToKg(lb)
        assertEquals(70.0, kg, tolerance)

        // Height: 175 cm -> 5 ft 8.89 in
        val (feet, inches) = UnitConverters.cmToFtIn(175.0)
        assertEquals(5, feet)
        assertEquals(8.897, inches, 0.05)
        val cm = UnitConverters.ftInToCm(feet, inches)
        assertEquals(175.0, cm, tolerance)
    }
}
