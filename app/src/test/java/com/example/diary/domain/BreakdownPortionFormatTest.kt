package com.example.diary.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BreakdownPortionFormatTest {

    private lateinit var context: Context
    private lateinit var multiplierFormat: String
    private lateinit var standardFormat: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        multiplierFormat = context.getString(R.string.day_report_breakdown_portion_multiplier)
        standardFormat = context.getString(R.string.day_report_breakdown_portion_standard)
    }

    @Test
    fun formatBreakdownPortion_labelWithDigit_quantity4_1serving_4g() {
        // Assert: label "1 serving" with quantity 4 and grams 4.0 -> "4 × 1 serving (4 g)"
        val result = formatBreakdownPortion(
            quantity = 4.0,
            label = "1 serving",
            grams = 4.0,
            multiplierFormat = multiplierFormat,
            standardFormat = standardFormat
        )
        assertEquals("4 \u00d7 1 serving (4 g)", result)
    }

    @Test
    fun formatBreakdownPortion_labelWithDigit_quantity2_1patty4oz_227g() {
        // Assert: label "1 patty (4 oz)" with quantity 2 and grams 227.0 -> "2 × 1 patty (4 oz) (227 g)"
        val result = formatBreakdownPortion(
            quantity = 2.0,
            label = "1 patty (4 oz)",
            grams = 227.0,
            multiplierFormat = multiplierFormat,
            standardFormat = standardFormat
        )
        assertEquals("2 \u00d7 1 patty (4 oz) (227 g)", result)
    }

    @Test
    fun formatBreakdownPortion_labelStartingWithoutDigit_quantity2_cupChopped_50g() {
        // Assert: label "cup, chopped" with quantity 2 (unchanged format) -> "2 cup, chopped (50 g)"
        val result = formatBreakdownPortion(
            quantity = 2.0,
            label = "cup, chopped",
            grams = 50.0,
            multiplierFormat = multiplierFormat,
            standardFormat = standardFormat
        )
        assertEquals("2 cup, chopped (50 g)", result)
    }

    @Test
    fun formatBreakdownPortion_fractionalQuantity_quantity0_5_1slice_15g() {
        // Assert: quantity 0.5 with "1 slice" and grams 15.0 -> "0.5 × 1 slice (15 g)"
        val result = formatBreakdownPortion(
            quantity = 0.5,
            label = "1 slice",
            grams = 15.0,
            multiplierFormat = multiplierFormat,
            standardFormat = standardFormat
        )
        assertEquals("0.5 \u00d7 1 slice (15 g)", result)
    }

    @Test
    fun formatBreakdownGrams_testsPerApprovedSpec() {
        // Tests: 4.8 g -> "(4.8 g)", 0.3 g -> "(0.3 g)", 4.0 g -> "(4 g)", 227 g -> "(227 g)", 99.95 g -> "(100 g)"
        fun wrapGrams(grams: Double): String {
            val formatted = formatBreakdownGrams(grams)
            return "($formatted g)"
        }

        assertEquals("(4.8 g)", wrapGrams(4.8))
        assertEquals("(0.3 g)", wrapGrams(0.3))
        assertEquals("(4 g)", wrapGrams(4.0))
        assertEquals("(227 g)", wrapGrams(227.0))
        // 99.95 g: Standard 1-decimal rounding on grams < 100 rounds 99.95 to 100.0; removing trailing .0 consistently yields 100 g.
        assertEquals("(100 g)", wrapGrams(99.95))
    }

    @Test
    fun stringsXml_formatStringsVerifyMultiplierAndNoHardcodedText() {
        // Assert format strings come from strings.xml and contain the multiplication sign "×"
        assertTrue("multiplierFormat must contain \u00d7", multiplierFormat.contains("\u00d7"))
        assertTrue("multiplierFormat must take %1\$s, %2\$s, and %3\$s", multiplierFormat.contains("%1\$s") && multiplierFormat.contains("%2\$s") && multiplierFormat.contains("%3\$s"))
        assertTrue("multiplierFormat must include 'g'", multiplierFormat.contains("g"))

        assertTrue("standardFormat must take %1\$s, %2\$s, and %3\$s", standardFormat.contains("%1\$s") && standardFormat.contains("%2\$s") && standardFormat.contains("%3\$s"))
        assertTrue("standardFormat must include 'g'", standardFormat.contains("g"))
    }
}
