package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayFormattingTest {

    @Test
    fun test_threeFourthsSitUp_capitalizedTo_3_4_SitUp() {
        assertEquals("3/4 Sit-Up", toDisplayExerciseName("3/4 sit-up"))
    }

    @Test
    fun test_fortyFiveDegreeSideBend_capitalizedTo_45DegreeSideBend() {
        assertEquals("45° Side Bend", toDisplayExerciseName("45° side bend"))
    }

    @Test
    fun test_pushUpOnStabilityBall_capitalizedTo_PushUpOnStabilityBall() {
        assertEquals("Push-Up (On Stability Ball)", toDisplayExerciseName("push-up (on stability ball)"))
    }

    @Test
    fun test_barbellSeatedCalfRaise_capitalizedTo_BarbellSeatedCalfRaise() {
        assertEquals("Barbell Seated Calf Raise", toDisplayExerciseName("barbell seated calf raise"))
    }

    @Test
    fun test_dumbbellBenchPressWithNeutralGrip_capitalizedTo_DumbbellBenchPressWithNeutralGrip() {
        assertEquals("Dumbbell Bench Press with Neutral Grip", toDisplayExerciseName("dumbbell bench press with neutral grip"))
    }

    @Test
    fun test_label_ezCurlBar_capitalizedTo_EZCurlBar() {
        assertEquals("E-Z Curl Bar", toDisplayLabel("e-z curl bar"))
    }

    @Test
    fun test_barbellCurl_withExistingUpperCase_remainsUnchanged() {
        assertEquals("Barbell Curl", toDisplayExerciseName("Barbell Curl"))
    }

    @Test
    fun test_threeFourthsSitUp_withExistingUpperCase_remainsUnchanged() {
        assertEquals("3/4 Sit-Up", toDisplayExerciseName("3/4 Sit-Up"))
    }

    @Test
    fun test_emptyString_remainsEmpty() {
        assertEquals("", toDisplayExerciseName(""))
    }

    @Test
    fun test_label_upperBack_capitalizedTo_UpperBack() {
        assertEquals("Upper Back", toDisplayLabel("upper back"))
    }

    @Test
    fun test_label_abs_capitalizedTo_Abs() {
        assertEquals("Abs", toDisplayLabel("abs"))
    }

    @Test
    fun test_label_bodyWeight_capitalizedTo_BodyWeight() {
        assertEquals("Body Weight", toDisplayLabel("body weight"))
    }

    @Test
    fun test_label_noneSpecified_capitalizedTo_NoneSpecified() {
        assertEquals("None Specified", toDisplayLabel("none specified"))
    }
}
