package com.example.targets.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.settings.domain.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TargetEngineTest {

    private val tolerance = 0.01
    private lateinit var refData: ReferenceValuesData

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val jsonString = context.assets.open("reference/reference_values.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        refData = ReferenceValuesParser.parse(jsonString)
    }

    @Test
    fun ageToBand_allBoundaries() {
        assertEquals("14-18", ageToBand(14))
        assertEquals("14-18", ageToBand(18))
        assertEquals("19-30", ageToBand(19))
        assertEquals("19-30", ageToBand(30))
        assertEquals("31-50", ageToBand(31))
        assertEquals("31-50", ageToBand(50))
        assertEquals("51-70", ageToBand(51))
        assertEquals("51-70", ageToBand(70))
        assertEquals("70+", ageToBand(71))
        assertEquals("70+", ageToBand(85))
    }

    @Test
    fun handComputed_male30_70kg_2200kcal_defaults() {
        // Male 30 y, 70 kg, 2,200 kcal, defaults:
        // protein 56.0 g (224 kcal, 10.18%), fat 30% = 660 kcal = 73.33 g,
        // carbs = 2,200 - 224 - 660 = 1,316 kcal = 329.0 g (59.82%). All within AMDR.
        val settings = MacroTargetSettings(mode = MacroMode.PERCENT, fatPercent = 30.0)
        val res = calculateMacroTargets(
            calorieTarget = 2200.0,
            sex = Sex.MALE,
            ageYears = 30,
            weightKg = 70.0,
            macroSettings = settings,
            referenceData = refData
        )

        assertEquals(56.0, res.proteinGrams, tolerance)
        assertEquals(10.18, res.proteinPercent, tolerance)

        assertEquals(73.33, res.fatGrams, tolerance)
        assertEquals(30.0, res.fatPercent, tolerance)

        assertEquals(329.0, res.carbsGrams, tolerance)
        assertEquals(59.82, res.carbsPercent, tolerance)

        assertEquals(2200.0, res.totalCalories, tolerance)
        assertTrue(res.amdrWarnings.isEmpty())
        assertTrue(!res.isCarbsBelowRda)
    }

    @Test
    fun handComputed_female28_60kg_referenceDefaults() {
        // Female 28 y, 60 kg:
        // ageToBand 19-30; vitamin A 700; iron 18; magnesium 310; leucine 42 x 60 / 1000 = 2.52 g.
        assertEquals("19-30", ageToBand(28))

        val vitA = calculateNutrientDefault("vitamin_a_ug", refData, Sex.FEMALE, 28, 60.0)
        assertNotNull(vitA)
        assertEquals(700.0, vitA!!.defaultTarget!!, tolerance)
        assertEquals("RDA", vitA.targetType)

        val iron = calculateNutrientDefault("iron_mg", refData, Sex.FEMALE, 28, 60.0)
        assertNotNull(iron)
        assertEquals(18.0, iron!!.defaultTarget!!, tolerance)
        assertEquals("RDA", iron.targetType)

        val mag = calculateNutrientDefault("magnesium_mg", refData, Sex.FEMALE, 28, 60.0)
        assertNotNull(mag)
        assertEquals(310.0, mag!!.defaultTarget!!, tolerance)
        assertEquals("RDA", mag.targetType)

        val leu = calculateNutrientDefault("leucine_g", refData, Sex.FEMALE, 28, 60.0)
        assertNotNull(leu)
        assertEquals(2.52, leu!!.defaultTarget!!, tolerance)
        assertEquals("RDA", leu.targetType)
    }

    @Test
    fun teen18_proteinRdaIs085() {
        val settings = MacroTargetSettings(mode = MacroMode.PERCENT, fatPercent = 30.0)
        val res = calculateMacroTargets(
            calorieTarget = 2000.0,
            sex = Sex.MALE,
            ageYears = 18,
            weightKg = 70.0,
            macroSettings = settings,
            referenceData = refData
        )
        // 0.85 * 70.0 = 59.5 g protein
        assertEquals(59.5, res.proteinGrams, tolerance)
    }

    @Test
    fun missingSexOrAge_returnsNullDefaults() {
        val noSex = calculateNutrientDefault("vitamin_a_ug", refData, null, 30, 70.0)
        assertNull(noSex?.defaultTarget)

        val noAge = calculateNutrientDefault("vitamin_a_ug", refData, Sex.MALE, null, 70.0)
        assertNull(noAge?.defaultTarget)
    }

    @Test
    fun missingWeight_noAminoAcidDefaults_protein15Percent() {
        val leu = calculateNutrientDefault("leucine_g", refData, Sex.MALE, 30, null)
        assertNotNull(leu)
        assertNull(leu!!.defaultTarget)

        val settings = MacroTargetSettings(mode = MacroMode.PERCENT, fatPercent = 30.0)
        val res = calculateMacroTargets(
            calorieTarget = 2000.0,
            sex = Sex.MALE,
            ageYears = 30,
            weightKg = null,
            macroSettings = settings,
            referenceData = refData
        )
        // 15% of 2000 kcal = 300 kcal / 4 = 75 g protein
        assertEquals(15.0, res.proteinPercent, tolerance)
        assertEquals(75.0, res.proteinGrams, tolerance)
    }

    @Test
    fun unsavedProfile_passingNulls_givesNoNutrientDefaultsAndFallbackProtein15Percent() {
        // When profile is not saved or age is null, TargetsViewModel passes null for sex, age, weight
        val vitA = calculateNutrientDefault("vitamin_a_ug", refData, null, null, null)
        assertNotNull(vitA)
        assertNull(vitA!!.defaultTarget)
        assertNull(vitA.defaultMax)

        val leu = calculateNutrientDefault("leucine_g", refData, null, null, null)
        assertNull(leu)

        val macroRes = calculateMacroTargets(
            calorieTarget = 2000.0,
            sex = null,
            ageYears = null,
            weightKg = null,
            macroSettings = MacroTargetSettings(),
            referenceData = refData
        )
        // Fallback protein = 15% of 2000 kcal = 300 kcal = 75.0 g
        assertEquals(15.0, macroRes.proteinPercent, tolerance)
        assertEquals(75.0, macroRes.proteinGrams, tolerance)
        assertEquals(30.0, macroRes.fatPercent, tolerance)
        assertEquals(66.67, macroRes.fatGrams, tolerance)
        assertEquals(55.0, macroRes.carbsPercent, tolerance)
        assertEquals(275.0, macroRes.carbsGrams, tolerance)
    }

    @Test
    fun modeSwitchRoundTrip_percentToGramsToPercent() {
        val calorieTarget = 2200.0
        val pPercent = 10.18
        val fPercent = 30.0

        val grams = convertPercentToGrams(calorieTarget, pPercent, fPercent)
        assertEquals(56.0, grams.proteinG, 0.05)
        assertEquals(73.33, grams.fatG, 0.05)
        assertEquals(329.0, grams.carbsG, 0.05)

        val (backP, backF) = convertGramsToPercent(calorieTarget, grams)
        assertEquals(pPercent, backP, 0.01)
        assertEquals(fPercent, backF, 0.01)
    }

    @Test
    fun amdrWarnings_lowCarbsBelow130g() {
        // High fat (50%), low carbs (< 130g and < 45%)
        val settings = MacroTargetSettings(mode = MacroMode.PERCENT, fatPercent = 50.0)
        val res = calculateMacroTargets(
            calorieTarget = 1500.0,
            sex = Sex.MALE,
            ageYears = 30,
            weightKg = 70.0,
            macroSettings = settings,
            referenceData = refData
        )
        assertTrue(res.amdrWarnings.any { it.macro == MacroType.CARBS && it.isBelow && it.minPercent == 45.0 && it.maxPercent == 65.0 })
        assertTrue(res.amdrWarnings.any { it.macro == MacroType.FAT && !it.isBelow && it.minPercent == 20.0 && it.maxPercent == 35.0 })

        // Target where carbs grams < 130 g
        val settingsGrams = MacroTargetSettings(
            mode = MacroMode.GRAMS,
            gramsModeValues = GramsMacros(proteinG = 100.0, carbsG = 100.0, fatG = 50.0)
        )
        val resGrams = calculateMacroTargets(
            calorieTarget = 1500.0,
            sex = Sex.MALE,
            ageYears = 30,
            weightKg = 70.0,
            macroSettings = settingsGrams,
            referenceData = refData
        )
        assertTrue(resGrams.isCarbsBelowRda)
        assertEquals(130.0, resGrams.carbsRdaGrams, tolerance)
        assertEquals(100.0, resGrams.carbsGrams, tolerance)
    }

    @Test
    fun pairAminoAcids_noDefault_notePresent() {
        val met = calculateNutrientDefault("methionine_g", refData, Sex.MALE, 30, 70.0)
        assertNotNull(met)
        assertNull(met!!.defaultTarget)
        assertTrue(met.note.contains("Combined RDA"))
        assertTrue(met.note.contains("19 mg/kg"))

        val tyr = calculateNutrientDefault("tyrosine_g", refData, Sex.FEMALE, 25, 60.0)
        assertNotNull(tyr)
        assertNull(tyr!!.defaultTarget)
        assertTrue(tyr.note.contains("Combined RDA"))
        assertTrue(tyr.note.contains("33 mg/kg"))
    }

    @Test
    fun evaluateNutrient_belowTarget() {
        val eval = evaluateNutrient(
            total = 45.0,
            target = 90.0,
            max = 2000.0,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.BELOW_TARGET, eval.status)
        assertEquals(50.0, eval.percent!!, tolerance)
        assertEquals(false, eval.isMinimum)
    }

    @Test
    fun evaluateNutrient_exactly100Percent() {
        val eval = evaluateNutrient(
            total = 90.0,
            target = 90.0,
            max = 2000.0,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.MET, eval.status)
        assertEquals(100.0, eval.percent!!, tolerance)
        assertEquals(false, eval.isMinimum)
    }

    @Test
    fun evaluateNutrient_aboveTargetBelowMax() {
        val eval = evaluateNutrient(
            total = 120.0,
            target = 90.0,
            max = 2000.0,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.MET, eval.status)
        assertEquals(133.33, eval.percent!!, tolerance)
        assertEquals(false, eval.isMinimum)
    }

    @Test
    fun evaluateNutrient_aboveMax() {
        val eval = evaluateNutrient(
            total = 2500.0,
            target = 90.0,
            max = 2000.0,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.OVER_MAX, eval.status)
        assertEquals(false, eval.isMinimum)
    }

    @Test
    fun evaluateNutrient_supplementOnlyMaxIgnored() {
        // Food total 400 mg with default supplement-only max of 350 mg:
        // With target 320 mg: MET (never OVER_MAX)
        val evalMet = evaluateNutrient(
            total = 400.0,
            target = 320.0,
            max = 350.0,
            maxIsSupplementOnly = true,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.MET, evalMet.status)
        assertEquals(125.0, evalMet.percent!!, tolerance)

        // With target 500 mg: BELOW_TARGET (never OVER_MAX)
        val evalBelow = evaluateNutrient(
            total = 400.0,
            target = 500.0,
            max = 350.0,
            maxIsSupplementOnly = true,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.BELOW_TARGET, evalBelow.status)
        assertEquals(80.0, evalBelow.percent!!, tolerance)
    }

    @Test
    fun evaluateNutrient_customMaxEnforcesOverMax() {
        // When maxCustom = true, maxIsSupplementOnly is false, so custom max is evaluated
        val evalCustom = evaluateNutrient(
            total = 400.0,
            target = 320.0,
            max = 350.0,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.OVER_MAX, evalCustom.status)
    }

    @Test
    fun evaluateNutrient_partialCoverageMarksMinimum() {
        val eval = evaluateNutrient(
            total = 45.0,
            target = 90.0,
            max = null,
            maxIsSupplementOnly = false,
            partialCoverage = true
        )
        assertEquals(NutrientStatus.BELOW_TARGET, eval.status)
        assertEquals(50.0, eval.percent!!, tolerance)
        assertEquals(true, eval.isMinimum)
    }

    @Test
    fun evaluateNutrient_noTarget() {
        val eval = evaluateNutrient(
            total = 45.0,
            target = null,
            max = null,
            maxIsSupplementOnly = false,
            partialCoverage = false
        )
        assertEquals(NutrientStatus.NO_TARGET, eval.status)
        assertNull(eval.percent)
        assertEquals(false, eval.isMinimum)
    }
}

