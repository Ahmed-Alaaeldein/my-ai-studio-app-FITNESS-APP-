package com.example.settings.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ActivityLevelFormatterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `formatFormula formats all activity multipliers and custom values cleanly`() {
        assertEquals("Total = BMR × 1.0", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.NO_ACTIVITY, null))
        assertEquals("Total = BMR × 1.2", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.SEDENTARY, null))
        assertEquals("Total = BMR × 1.375", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.LIGHTLY_ACTIVE, null))
        assertEquals("Total = BMR × 1.5", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.MODERATELY_ACTIVE, null))
        assertEquals("Total = BMR × 1.9", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.VERY_ACTIVE, null))
        assertEquals("Total = BMR + 300", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.CUSTOM, 300.0))
        assertEquals("Total = BMR + custom", ActivityLevelFormatter.formatFormula(context.resources, ActivityLevel.CUSTOM, null))
    }

    @Test
    fun `formatDailyKcal matches hand computed rounding including Moderately Active`() {
        val bmr = 1619.0
        assertEquals("1619 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.NO_ACTIVITY, bmr, null))
        // 1619.0 * 1.2 = 1942.8 -> 1943 kcal/day
        assertEquals("1943 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.SEDENTARY, bmr, null))
        // 1619.0 * 1.375 = 2226.125 -> 2226 kcal/day
        assertEquals("2226 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.LIGHTLY_ACTIVE, bmr, null))
        // 1619.0 * 1.5 = 2428.5 -> 2429 kcal/day
        assertEquals("2429 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.MODERATELY_ACTIVE, bmr, null))
        // 1619.0 * 1.9 = 3076.1 -> 3076 kcal/day
        assertEquals("3076 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.VERY_ACTIVE, bmr, null))
        // 1619.0 + 300 = 1919 kcal/day
        assertEquals("1919 kcal/day", ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.CUSTOM, bmr, 300.0))
    }

    @Test
    fun `formatDailyKcal returns null when BMR is unknown or custom kcal is missing`() {
        ActivityLevel.entries.forEach { level ->
            assertNull(ActivityLevelFormatter.formatDailyKcal(context.resources, level, null, 300.0))
        }
        assertNull(ActivityLevelFormatter.formatDailyKcal(context.resources, ActivityLevel.CUSTOM, 1619.0, null))
    }

    @Test
    fun `formatBreakdown preserves exact legacy breakdown text for Mifflin St Jeor and Katch McArdle`() {
        val mifflinModel = ProfileEnergyBreakdownModel(
            formula = BmrFormula.MIFFLIN_ST_JEOR,
            sex = Sex.MALE,
            ageYears = 30,
            heightCm = 175.0,
            weightKg = 70.0,
            bodyFatPercent = null,
            bmr = 1648.75,
            activityLevel = ActivityLevel.LIGHTLY_ACTIVE,
            customActivityKcal = null,
            tdee = 2267.03125,
            goal = WeightGoal.MAINTAIN,
            goalAdjustmentKcal = 0.0,
            dailyTargetKcal = 2267.03125
        )
        val expectedMifflin = buildString {
            append("BMR = (10 × 70.0) + (6.25 × 175.0) - (5 × 30) + 5 = 1649 kcal\n")
            append("Total = BMR × 1.375 = 2267 kcal\n")
            append("Goal: Maintain (no adjustment)\n")
            append("Daily target = 2267 kcal")
        }
        assertEquals(expectedMifflin, ActivityLevelFormatter.formatBreakdown(context.resources, mifflinModel))

        val katchModel = ProfileEnergyBreakdownModel(
            formula = BmrFormula.KATCH_MCARDLE,
            sex = Sex.FEMALE,
            ageYears = 28,
            heightCm = 165.0,
            weightKg = 80.0,
            bodyFatPercent = 20.0,
            bmr = 1752.4,
            activityLevel = ActivityLevel.CUSTOM,
            customActivityKcal = 300.0,
            tdee = 2052.4,
            goal = WeightGoal.LOSE,
            goalAdjustmentKcal = -550.0,
            dailyTargetKcal = 1502.4
        )
        val expectedKatch = buildString {
            append("LBM = 80.0 × (1 - 20.0/100) = 64.0 kg\n")
            append("BMR = 370 + (21.6 × 64.0) = 1752 kcal\n")
            append("Total = BMR + 300 = 2052 kcal\n")
            append("Goal adjustment: -550 kcal\n")
            append("Daily target = 1502 kcal")
        }
        assertEquals(expectedKatch, ActivityLevelFormatter.formatBreakdown(context.resources, katchModel))

        val gainModel = katchModel.copy(
            goal = WeightGoal.GAIN,
            goalAdjustmentKcal = 550.0,
            dailyTargetKcal = 2602.4
        )
        val expectedGain = buildString {
            append("LBM = 80.0 × (1 - 20.0/100) = 64.0 kg\n")
            append("BMR = 370 + (21.6 × 64.0) = 1752 kcal\n")
            append("Total = BMR + 300 = 2052 kcal\n")
            append("Goal adjustment: +550 kcal\n")
            append("Daily target = 2602 kcal")
        }
        assertEquals(expectedGain, ActivityLevelFormatter.formatBreakdown(context.resources, gainModel))
    }
}
